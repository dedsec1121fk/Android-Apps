package com.dedsec.applauncher;

import java.util.ArrayDeque;

/** Bounded, per-editor reversible text deltas. No full note copies per keystroke. */
final class SmartNotesEditHistory {
    private static final int MAX_EDITS=100, MAX_CHARS=524288;
    private static final long GROUP_MS=650;
    static final class Edit {
        final int field,start,selectionStart,selectionEnd;
        final String removed,inserted;
        final long at;
        Edit(int field,int start,String removed,String inserted,int selectionStart,int selectionEnd,long at){
            this.field=field;this.start=start;this.removed=removed;this.inserted=inserted;
            this.selectionStart=selectionStart;this.selectionEnd=selectionEnd;this.at=at;
        }
        long size(){return (long)removed.length()+inserted.length();}
    }
    private final ArrayDeque<Edit> undo=new ArrayDeque<>(),redo=new ArrayDeque<>();
    private boolean allowMerge=true;
    boolean canUndo(){return !undo.isEmpty();}
    boolean canRedo(){return !redo.isEmpty();}
    void record(Edit edit){
        if(edit.removed.equals(edit.inserted))return;
        redo.clear();
        Edit previous=undo.peekLast();
        if(allowMerge&&previous!=null&&previous.field==edit.field&&edit.at>=previous.at&&edit.at-previous.at<=GROUP_MS
                &&previous.removed.isEmpty()&&edit.removed.isEmpty()
                &&previous.start+previous.inserted.length()==edit.start
                &&previous.size()+edit.size()<=MAX_CHARS){
            undo.removeLast();
            edit=new Edit(previous.field,previous.start,"",previous.inserted+edit.inserted,
                previous.selectionStart,previous.selectionEnd,edit.at);
        }
        undo.addLast(edit);allowMerge=true;
        long chars=0;for(Edit e:undo)chars+=e.size();
        // Always retain the newest edit, even if a single large paste exceeds
        // the normal history budget. Earlier changes are evicted first.
        while(undo.size()>1&&(undo.size()>MAX_EDITS||chars>MAX_CHARS))chars-=undo.removeFirst().size();
    }
    Edit takeUndo(){Edit edit=undo.pollLast();if(edit!=null)redo.addLast(edit);allowMerge=false;return edit;}
    Edit takeRedo(){Edit edit=redo.pollLast();if(edit!=null)undo.addLast(edit);allowMerge=false;return edit;}
    void breakGroup(){allowMerge=false;}
    void clear(){undo.clear();redo.clear();allowMerge=false;}
}
