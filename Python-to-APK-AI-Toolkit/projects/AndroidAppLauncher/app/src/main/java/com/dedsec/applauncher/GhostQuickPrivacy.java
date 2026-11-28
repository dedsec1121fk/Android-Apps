package com.dedsec.applauncher;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.*;

/** A single, explicitly requested Quick Settings operation. No ADB, shell,
 * gestures, coordinate clicks, app inspection or permission-dialog actions.
 * SystemUI's visible, uniquely matched, checkable tiles are the only targets.
 */
final class GhostQuickPrivacy {
    private static final String PKG="com.android.systemui", PREF="ghost_qs_original_v1";
    private static final String[] ON_ORDER={"camera","mic","location","airplane","wifi","bluetooth"};
    private static final String[] OFF_ORDER={"airplane","wifi","bluetooth","location","mic","camera"};
    private static final Set<String> PANELS=new HashSet<>(Arrays.asList(
        "quick_settings_panel","quick_qs_panel","quick_settings_container","qs_panel",
        "qs_tile_layout","tile_layout","qs_paged_tile_layout","sec_qs_panel","quick_panel",
        "qs_frame","qs_container","qs_scroll_view","expanded_qs_scroll_view","qqs_tile_layout"));
    private static final Map<String,String[]> LABELS=new HashMap<>();
    static {
        LABELS.put("camera",new String[]{"camera access","πρόσβαση κάμερας","πρόσβαση στην κάμερα"});
        LABELS.put("mic",new String[]{"mic access","microphone access","πρόσβαση μικροφώνου","πρόσβαση στο μικρόφωνο"});
        LABELS.put("location",new String[]{"location","τοποθεσία"});
        LABELS.put("airplane",new String[]{"airplane mode","flight mode","λειτουργία πτήσης"});
        LABELS.put("wifi",new String[]{"wi-fi","wifi"});
        LABELS.put("bluetooth",new String[]{"bluetooth"});
    }
    interface Callback {void done(String result);}
    private final GhostAssistService service;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final SharedPreferences saved;
    private final LinkedHashMap<String,Boolean> wanted=new LinkedHashMap<>();
    private final LinkedHashMap<String,Boolean> original=new LinkedHashMap<>();
    private final Set<String> selected;
    private final boolean on;
    private final Callback callback;
    private long expires,stepDeadline;
    private int index;
    private boolean finished,clicked;
    private String current;
    private ArrayList<String> order;
    GhostQuickPrivacy(GhostAssistService service,boolean on,Set<String> selected,Callback cb){
        this.service=service;this.on=on;this.selected=new HashSet<>(selected);callback=cb;
        saved=service.getSharedPreferences(PREF,Context.MODE_PRIVATE);
    }
    static boolean hasSnapshot(Context context){return !context.getSharedPreferences(PREF,Context.MODE_PRIVATE).getAll().isEmpty();}
    private boolean unlocked(){
        KeyguardManager km=service.getSystemService(KeyguardManager.class);
        return km!=null&&!km.isDeviceLocked()&&!km.isKeyguardLocked();
    }
    void start(){
        if(!unlocked()){finish("LOCKED");return;}
        expires=SystemClock.elapsedRealtime()+42000;
        for(String key:ON_ORDER)if(saved.contains(key))original.put(key,saved.getBoolean(key,false));
        if(on){
            for(String key:ON_ORDER)if(selected.contains(key))wanted.put(key,"airplane".equals(key));
            // Snapshot radios affected by airplane mode for OFF. If not
            // explicitly selected, leave their ON behavior to Android.
            if(wanted.containsKey("airplane")){
                if(!wanted.containsKey("wifi"))wanted.put("wifi",null);
                if(!wanted.containsKey("bluetooth"))wanted.put("bluetooth",null);
            }
        }else{
            for(String key:OFF_ORDER)if(original.containsKey(key))wanted.put(key,original.get(key));
        }
        if(wanted.isEmpty()){finish("NO_CHANGES");return;}
        if(!GhostAssistService.showQuickSettings()){finish("OPEN_FAILED");return;}
        stepDeadline=SystemClock.elapsedRealtime()+7500;
        handler.postDelayed(this::preflight,650);
    }
    private boolean active(){
        if(finished)return false;
        if(!unlocked()){finish("LOCKED");return false;}
        if(SystemClock.elapsedRealtime()>expires){finish("TIMEOUT");return false;}
        return true;
    }
    private void preflight(){
        if(!active())return;
        Map<String,Boolean> states=new LinkedHashMap<>();
        for(String key:wanted.keySet()){
            Boolean value=read(key),independent=publicState(key);
            // Read-only snapshot of radios affected by airplane mode, or a radio
            // already at its requested state, does not require a clickable tile.
            // A real state change still requires an exact, unambiguous SystemUI tile.
            Boolean desired=wanted.get(key);
            if(value==null&&independent!=null&&(desired==null||desired.equals(independent)))value=independent;
            if(value==null||(independent!=null&&!independent.equals(value))){
                if(SystemClock.elapsedRealtime()<stepDeadline){handler.postDelayed(this::preflight,200);return;}
                finish("MISSING:"+key);return;
            }
            states.put(key,value);
        }
        if(on){
            // Atomic snapshot before the first mutation. Retrying ON never
            // replaces an original state already saved by a previous session.
            SharedPreferences.Editor editor=saved.edit();
            for(String key:states.keySet()){
                if(!original.containsKey(key)){
                    original.put(key,states.get(key));
                    editor.putBoolean(key,states.get(key));
                }
                // A null target is snapshot-only: do not re-enable a radio
                // while airplane mode is active.
            }
            if(!editor.commit()){finish("SAVE_FAILED");return;}
            wanted.entrySet().removeIf(entry->entry.getValue()==null);
        }
        order=new ArrayList<>();
        for(String key:on?ON_ORDER:OFF_ORDER)if(wanted.containsKey(key))order.add(key);
        index=0;next();
    }
    private void next(){
        if(!active())return;
        if(index>=order.size()){stepDeadline=SystemClock.elapsedRealtime()+4500;verifyFinal();return;}
        current=order.get(index);clicked=false;
        stepDeadline=SystemClock.elapsedRealtime()+4500;
        tick();
    }
    private void tick(){
        if(!active())return;
        AccessibilityNodeInfo tile=find(current);
        if(tile==null){
            Boolean independent=publicState(current);
            if(independent!=null&&independent.equals(wanted.get(current))){index++;handler.postDelayed(this::next,250);return;}
            if(SystemClock.elapsedRealtime()<stepDeadline){handler.postDelayed(this::tick,200);return;}
            finish("UNVERIFIED:"+current);return;
        }
        try{
            boolean desired=wanted.get(current);
            boolean actual=tile.isChecked();
            Boolean independent=publicState(current);
            if(actual==desired){
                // Public reads are an additional check where Android exposes them.
                if(independent==null||independent==desired){
                    index++;handler.postDelayed(this::next,250);return;
                }
            }else if(!clicked&&(independent==null||independent!=desired)){
                // Do not click a stale tile while Android is settling a radio.
                // Never click twice if the first action was ignored or a dialog appeared.
                clicked=true;
                if(!tile.performAction(AccessibilityNodeInfo.ACTION_CLICK)){finish("CLICK_FAILED:"+current);return;}
            }
        }finally{tile.recycle();}
        if(SystemClock.elapsedRealtime()>=stepDeadline){finish("UNVERIFIED:"+current);return;}
        handler.postDelayed(this::tick,200);
    }
    private void verifyFinal(){
        if(!active())return;
        for(String key:wanted.keySet()){
            Boolean value=read(key),independent=publicState(key);
            if(value==null&&independent!=null)value=independent;
            if(value==null||!value.equals(wanted.get(key))||(independent!=null&&!independent.equals(value))){
                if(SystemClock.elapsedRealtime()<stepDeadline){handler.postDelayed(this::verifyFinal,200);return;}
                finish("UNVERIFIED:"+key);return;
            }
        }
        if(!on&&!saved.edit().clear().commit()){finish("SAVE_FAILED");return;}
        finish(on?"ON_READBACK":"OFF_READBACK");
    }
    private Boolean publicState(String key){
        try{
            switch(key){
                case "location":
                    android.location.LocationManager lm=service.getSystemService(android.location.LocationManager.class);
                    if(lm==null)return null;
                    if(android.os.Build.VERSION.SDK_INT>=28)return lm.isLocationEnabled();
                    return lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)||lm.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER);
                case "airplane":
                    return android.provider.Settings.Global.getInt(service.getContentResolver(),android.provider.Settings.Global.AIRPLANE_MODE_ON,0)!=0;
                case "wifi":
                    android.net.wifi.WifiManager wm=service.getApplicationContext().getSystemService(android.net.wifi.WifiManager.class);
                    if(wm==null)return null;
                    int wifi=wm.getWifiState();
                    return wifi==android.net.wifi.WifiManager.WIFI_STATE_ENABLED?Boolean.TRUE:wifi==android.net.wifi.WifiManager.WIFI_STATE_DISABLED?Boolean.FALSE:null;
                case "bluetooth":
                    if(android.os.Build.VERSION.SDK_INT>=31&&service.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return null;
                    android.bluetooth.BluetoothManager bm=service.getSystemService(android.bluetooth.BluetoothManager.class);
                    if(bm==null||bm.getAdapter()==null)return null;
                    int bt=bm.getAdapter().getState();
                    return bt==android.bluetooth.BluetoothAdapter.STATE_ON?Boolean.TRUE:bt==android.bluetooth.BluetoothAdapter.STATE_OFF?Boolean.FALSE:null;
                default:return null;
            }
        }catch(RuntimeException denied){return null;}
    }
    private Boolean read(String key){
        AccessibilityNodeInfo node=find(key);
        if(node==null)return null;
        try{return node.isChecked();}finally{node.recycle();}
    }
    private static String normalized(CharSequence value){
        if(value==null)return "";
        return java.text.Normalizer.normalize(value.toString(),java.text.Normalizer.Form.NFD)
            .replaceAll("\\p{M}","").replace('\u2011','-').trim().toLowerCase(Locale.ROOT);
    }
    static boolean labelMatches(String key,CharSequence value){
        String label=normalized(value);
        String[] allowed=LABELS.get(key);if(allowed==null)return false;
        for(String candidate:allowed){
            String name=normalized(candidate);
            if(label.equals(name))return true;
            // Only a fixed state suffix, not arbitrary notifications or text.
            for(String suffix:new String[]{", on",", off",", available",", blocked",", ενεργο",", ανενεργο",", διαθεσιμο",", αποκλεισμενο"})
                if(label.equals(name+suffix))return true;
        }
        return false;
    }
    private static boolean isPanel(AccessibilityNodeInfo node){
        String id=node.getViewIdResourceName();
        return id!=null&&id.startsWith(PKG+":id/")&&PANELS.contains(id.substring((PKG+":id/").length()));
    }
    private static boolean labelInside(AccessibilityNodeInfo node,String key,int depth){
        if(depth>4||!node.isVisibleToUser()||!PKG.contentEquals(node.getPackageName()==null?"":node.getPackageName()))return false;
        if(labelMatches(key,node.getText())||labelMatches(key,node.getContentDescription()))return true;
        for(int i=0;i<Math.min(node.getChildCount(),12);i++){
            AccessibilityNodeInfo child=node.getChild(i);
            if(child==null)continue;
            try{if(labelInside(child,key,depth+1))return true;}finally{child.recycle();}
        }
        return false;
    }
    // AOSP may flatten the non-focusable panel in the accessibility tree.
    // In that case recognize only a real SystemUI Switch containing its exact
    // native tile_label resource. Do not accept arbitrary text or dialog buttons.
    private static boolean nativeTileLabel(AccessibilityNodeInfo node,String key,int depth){
        if(depth>4||!node.isVisibleToUser()||!PKG.contentEquals(node.getPackageName()==null?"":node.getPackageName()))return false;
        if((PKG+":id/tile_label").equals(node.getViewIdResourceName())&&labelMatches(key,node.getText()))return true;
        for(int i=0;i<Math.min(node.getChildCount(),12);i++){
            AccessibilityNodeInfo child=node.getChild(i);if(child==null)continue;
            try{if(nativeTileLabel(child,key,depth+1))return true;}finally{child.recycle();}
        }
        return false;
    }
    private static void collect(AccessibilityNodeInfo node,String key,boolean panel,int depth,int[] budget,List<AccessibilityNodeInfo> matches){
        if(depth>22||budget[0]--<=0||matches.size()>1||!PKG.contentEquals(node.getPackageName()==null?"":node.getPackageName()))return;
        boolean inside=panel||isPanel(node);
        boolean nativeTile="android.widget.Switch".contentEquals(node.getClassName()==null?"":node.getClassName())&&nativeTileLabel(node,key,0);
        if(node.isVisibleToUser()&&node.isEnabled()&&node.isClickable()&&node.isCheckable()
            &&((inside&&labelInside(node,key,0))||nativeTile)){
            matches.add(AccessibilityNodeInfo.obtain(node));return;
        }
        for(int i=0;i<node.getChildCount()&&budget[0]>0;i++){
            AccessibilityNodeInfo child=node.getChild(i);if(child==null)continue;
            try{collect(child,key,inside,depth+1,budget,matches);}finally{child.recycle();}
        }
    }
    private AccessibilityNodeInfo find(String key){
        ArrayList<AccessibilityNodeInfo> matches=new ArrayList<>();
        int[] budget={500};
        HashSet<Integer> windowsSeen=new HashSet<>();
        try{
            // QS can be a separate interactive SystemUI window while Android
            // still reports the underlying Activity as the active root.
            // Inspect system windows only, and never traverse app content.
            for(AccessibilityWindowInfo window:service.getWindows()){
                try{
                    if(window.getType()!=AccessibilityWindowInfo.TYPE_SYSTEM)continue;
                    AccessibilityNodeInfo root=window.getRoot();
                    if(root==null)continue;
                    try{
                        if(!PKG.contentEquals(root.getPackageName()==null?"":root.getPackageName()))continue;
                        if(windowsSeen.add(root.getWindowId()))collect(root,key,false,0,budget,matches);
                    }finally{root.recycle();}
                }finally{window.recycle();}
            }
            AccessibilityNodeInfo active=service.getRootInActiveWindow();
            if(active!=null){
                try{
                    if(PKG.contentEquals(active.getPackageName()==null?"":active.getPackageName())&&windowsSeen.add(active.getWindowId()))
                        collect(active,key,false,0,budget,matches);
                }finally{active.recycle();}
            }
            if(budget[0]>0&&matches.size()==1)return matches.remove(0);
            return null;
        }finally{for(AccessibilityNodeInfo node:matches)node.recycle();}
    }
    void cancel(){finish("CANCELLED");}
    private void finish(String result){
        if(finished)return;finished=true;handler.removeCallbacksAndMessages(null);
        callback.done(result);
    }
}
