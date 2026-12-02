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
        "qs_frame","qs_container","qs_scroll_view","expanded_qs_scroll_view","qqs_tile_layout",
        "qs_brightness_and_tiles","sec_qs_tile_layout","sec_quick_qs_panel","qs_pager","tile_page"));
    private static final Set<String> PAGERS=new HashSet<>(Arrays.asList(
        "tile_layout","qs_paged_tile_layout","sec_qs_tile_layout","qs_pager"));
    private static final int MAX_PAGE_MOVES=10;
    private static final Map<String,String[]> LABELS=new HashMap<>();
    static {
        LABELS.put("camera",new String[]{"camera access","πρόσβαση κάμερας","πρόσβαση στην κάμερα"});
        LABELS.put("mic",new String[]{"mic access","microphone access","πρόσβαση μικροφώνου","πρόσβαση στο μικρόφωνο"});
        LABELS.put("location",new String[]{"location","τοποθεσία"});
        LABELS.put("airplane",new String[]{"airplane mode","flight mode","λειτουργία πτήσης"});
        LABELS.put("wifi",new String[]{"wi-fi","wifi"});
        LABELS.put("internet",new String[]{"internet","διαδικτυο","ίντερνετ"});
        LABELS.put("bluetooth",new String[]{"bluetooth"});
    }
    interface Callback {void done(String result);}
    private final GhostAssistService service;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final SharedPreferences saved;
    private final LinkedHashMap<String,Boolean> wanted=new LinkedHashMap<>();
    private final LinkedHashMap<String,Boolean> original=new LinkedHashMap<>();
    private final Set<String> selected;
    private final Set<String> unavailable=new LinkedHashSet<>();
    private final boolean on;
    private final Callback callback;
    private long expires,stepDeadline,stepStarted;
    private int index,pageMoves;
    private boolean finished,clicked,forward,internetOpened,reopened;
    private final Map<String,Boolean> observed=new LinkedHashMap<>();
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
        expires=SystemClock.elapsedRealtime()+85000;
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
        beginScan(8500);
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
        if(on){
            Set<String> missing=scanStates();
            if(!missing.isEmpty()&&SystemClock.elapsedRealtime()<stepDeadline){
                handler.postDelayed(this::preflight, turnPage()?425:250);return;
            }
            Map<String,Boolean> states=observed;
            unavailable.addAll(missing);
            // Do not change airplane mode unless we can restore the radios
            // affected by it. Other selected controls can still proceed.
            if(wanted.containsKey("airplane")&&!Boolean.TRUE.equals(states.get("airplane"))
                    &&((!states.containsKey("wifi")&&!original.containsKey("wifi"))
                    ||(!states.containsKey("bluetooth")&&!original.containsKey("bluetooth")))){
                unavailable.add("airplane");
            }
            SharedPreferences.Editor editor=saved.edit();
            for(String key:states.keySet()){
                if(!original.containsKey(key)&&!unavailable.contains(key)){
                    original.put(key,states.get(key));
                    editor.putBoolean(key,states.get(key));
                }
            }
            wanted.entrySet().removeIf(entry->entry.getValue()==null||unavailable.contains(entry.getKey()));
            if(wanted.isEmpty()){finish(result("ON_READBACK"));return;}
            if(!editor.commit()){finish("SAVE_FAILED");return;}
        }
        order=new ArrayList<>();
        for(String key:on?ON_ORDER:OFF_ORDER)if(wanted.containsKey(key))order.add(key);
        index=0;next();
    }
    private void next(){
        if(!active())return;
        if(index>=order.size()){beginScan(8500);verifyFinal();return;}
        current=order.get(index);clicked=false;internetOpened=false;reopened=false;
        beginScan(8000);
        tick();
    }
    private void tick(){
        if(!active())return;
        boolean desired=wanted.get(current);
        Boolean independent=publicState(current);
        AccessibilityNodeInfo tile=internetOpened?internetControl("wifi_toggle",true):find(current);
        if("wifi".equals(current)&&tile==null&&independent!=null&&independent!=desired&&!internetOpened){
            AccessibilityNodeInfo internet=find("internet");
            if(internet!=null){
                try{internetOpened=internet.performAction(AccessibilityNodeInfo.ACTION_CLICK);}
                finally{internet.recycle();}
                if(internetOpened){handler.postDelayed(this::tick,425);return;}
            }
        }
        try{
            Boolean actual=tile==null?independent:tileState(tile);
            // The read-only Android API is authoritative for radio and location
            // state. A tile can reflect its previous page or animation briefly.
            if(Boolean.valueOf(desired).equals(independent==null?actual:independent)){
                closeInternet();
                index++;handler.postDelayed(this::next,250);return;
            }
            if(tile!=null&&actual!=null&&actual!=desired&&!clicked
                    &&(independent==null||independent==actual)){
                clicked=true;
                if(!tile.performAction(AccessibilityNodeInfo.ACTION_CLICK)){
                    closeInternet();
                    index++;handler.postDelayed(this::next,250);return;
                }
            }
        }finally{if(tile!=null)tile.recycle();}
        if(SystemClock.elapsedRealtime()>=stepDeadline){closeInternet();index++;handler.postDelayed(this::next,250);return;}
        if(tile==null&&!clicked&&!internetOpened){
            boolean moved=turnPage();
            // The shade may retain a page whose OEM accessibility tree
            // exposes no way back. Reopen it once, without touching editor UI.
            if(!reopened&&(!moved||pageMoves>=4)&&SystemClock.elapsedRealtime()-stepStarted>=1800
                    &&android.os.Build.VERSION.SDK_INT>=31){
                reopened=true;
                if(service.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)){
                    handler.postDelayed(()->{
                        if(!active())return;
                        GhostAssistService.showQuickSettings();
                        handler.postDelayed(this::tick,700);
                    },425);
                    return;
                }
            }
            if(moved){handler.postDelayed(this::tick,425);return;}
        }
        handler.postDelayed(this::tick,200);
    }
    private void verifyFinal(){
        if(!active())return;
        Set<String> unconfirmed=scanStates();
        for(Map.Entry<String,Boolean> target:wanted.entrySet())
            if(!target.getValue().equals(observed.get(target.getKey())))unconfirmed.add(target.getKey());
        if(!unconfirmed.isEmpty()&&SystemClock.elapsedRealtime()<stepDeadline){
            handler.postDelayed(this::verifyFinal,turnPage()?425:250);return;
        }
        unavailable.addAll(unconfirmed);
        if(!on){
            SharedPreferences.Editor editor=saved.edit();
            for(String key:wanted.keySet()){
                // Keep radio snapshots while airplane restoration is pending.
                if(!unconfirmed.contains(key)&&!(unconfirmed.contains("airplane")
                        &&("wifi".equals(key)||"bluetooth".equals(key))))editor.remove(key);
            }
            if(!editor.commit()){finish("SAVE_FAILED");return;}
        }
        finish(result(on?"ON_READBACK":"OFF_READBACK"));
    }
    private AccessibilityNodeInfo internetControl(String id,boolean checkable){
        AccessibilityNodeInfo root=service.getRootInActiveWindow();
        if(root==null)return null;
        try{
            if(!PKG.contentEquals(root.getPackageName()==null?"":root.getPackageName()))return null;
            List<AccessibilityNodeInfo> controls=root.findAccessibilityNodeInfosByViewId(PKG+":id/"+id);
            AccessibilityNodeInfo match=null;
            int count=0;
            for(AccessibilityNodeInfo control:controls){
                try{
                    if(control.isVisibleToUser()&&control.isEnabled()&&control.isClickable()
                        &&(!checkable||control.isCheckable())&&PKG.contentEquals(
                            control.getPackageName()==null?"":control.getPackageName())){
                        if(++count==1)match=AccessibilityNodeInfo.obtain(control);
                    }
                }finally{control.recycle();}
            }
            if(count==1)return match;
            if(match!=null)match.recycle();
            return null;
        }finally{root.recycle();}
    }
    private void closeInternet(){
        if(!internetOpened)return;
        internetOpened=false;
        AccessibilityNodeInfo wifi=internetControl("wifi_toggle",true);
        if(wifi==null)return;
        wifi.recycle();
        AccessibilityNodeInfo done=internetControl("done_button",false);
        if(done!=null){
            try{done.performAction(AccessibilityNodeInfo.ACTION_CLICK);}
            finally{done.recycle();}
        }
    }

    private void beginScan(long duration){
        observed.clear();
        pageMoves=0;
        forward=false;
        stepStarted=SystemClock.elapsedRealtime();
        stepDeadline=stepStarted+duration;
    }
    private Set<String> scanStates(){
        Set<String> missing=new LinkedHashSet<>();
        for(String key:wanted.keySet()){
            Boolean visible=state(key);
            if(visible!=null)observed.put(key,visible);
            if(!observed.containsKey(key))missing.add(key);
        }
        return missing;
    }
    private boolean turnPage(){
        if(pageMoves>=MAX_PAGE_MOVES)return false;
        AccessibilityNodeInfo pager=findPager();
        if(pager==null)return false;
        try{
            if(movePager(pager,forward)){
                pageMoves++;return true;
            }
            if(movePager(pager,!forward)){
                forward=!forward;pageMoves++;return true;
            }
            return false;
        }finally{pager.recycle();}
    }
    private static boolean movePager(AccessibilityNodeInfo pager,boolean forward){
        if(android.os.Build.VERSION.SDK_INT>=29){
            AccessibilityNodeInfo.AccessibilityAction page=forward
                ?AccessibilityNodeInfo.AccessibilityAction.ACTION_PAGE_RIGHT
                :AccessibilityNodeInfo.AccessibilityAction.ACTION_PAGE_LEFT;
            if(pager.getActionList().contains(page)&&pager.performAction(page.getId()))return true;
        }
        int scroll=forward?AccessibilityNodeInfo.ACTION_SCROLL_FORWARD:AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
        return (pager.getActions()&scroll)!=0&&pager.performAction(scroll);
    }
    private static boolean isPageControl(AccessibilityNodeInfo node){
        int scroll=AccessibilityNodeInfo.ACTION_SCROLL_FORWARD|AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
        if((node.getActions()&scroll)!=0)return true;
        return android.os.Build.VERSION.SDK_INT>=29
            &&(node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_PAGE_RIGHT)
                ||node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_PAGE_LEFT));
    }
    private AccessibilityNodeInfo findPager(){
        ArrayList<AccessibilityNodeInfo> pagers=new ArrayList<>();
        HashSet<Integer> inspected=new HashSet<>();
        int[] budget={360};
        try{
            for(AccessibilityWindowInfo window:service.getWindows()){
                try{
                    if(window.getType()!=AccessibilityWindowInfo.TYPE_SYSTEM)continue;
                    AccessibilityNodeInfo root=window.getRoot();
                    if(root==null)continue;
                    try{
                        if(inspected.add(root.getWindowId()))collectPagers(root,0,budget,pagers);
                    }finally{root.recycle();}
                }finally{window.recycle();}
            }
            AccessibilityNodeInfo active=service.getRootInActiveWindow();
            if(active!=null){
                try{
                    if(inspected.add(active.getWindowId()))collectPagers(active,0,budget,pagers);
                }finally{active.recycle();}
            }
            return pagers.size()==1?pagers.remove(0):null;
        }finally{for(AccessibilityNodeInfo pager:pagers)pager.recycle();}
    }
    private static void collectPagers(AccessibilityNodeInfo node,int depth,int[] budget,List<AccessibilityNodeInfo> matches){
        if(depth>18||budget[0]--<=0||matches.size()>1||!PKG.contentEquals(
            node.getPackageName()==null?"":node.getPackageName()))return;
        String id=node.getViewIdResourceName(),prefix=PKG+":id/";
        if(node.isVisibleToUser()&&id!=null&&id.startsWith(prefix)
                &&PAGERS.contains(id.substring(prefix.length()))&&isPageControl(node)){
            matches.add(AccessibilityNodeInfo.obtain(node));return;
        }
        for(int i=0;i<node.getChildCount()&&budget[0]>0;i++){
            AccessibilityNodeInfo child=node.getChild(i);if(child==null)continue;
            try{collectPagers(child,depth+1,budget,matches);}finally{child.recycle();}
        }
    }

    private String result(String complete){
        return unavailable.isEmpty()?complete:"PARTIAL:"+String.join(",",unavailable);
    }
    private Boolean state(String key){
        Boolean independent=publicState(key);
        return independent!=null?independent:read(key);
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
        try{return tileState(node);}finally{node.recycle();}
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
    private static Boolean tileState(AccessibilityNodeInfo node){
        if(node.isCheckable())return node.isChecked();
        if(android.os.Build.VERSION.SDK_INT<30)return null;
        switch(normalized(node.getStateDescription())){
            case "on":case "available":case "ενεργο":case "διαθεσιμο":return true;
            case "off":case "blocked":case "ανενεργο":case "αποκλεισμενο":return false;
            default:return null;
        }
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
        boolean internet="internet".equals(key);
        boolean nativeTile=(internet||"android.widget.Switch".contentEquals(node.getClassName()==null?"":node.getClassName()))
            &&nativeTileLabel(node,key,0);
        if(node.isVisibleToUser()&&node.isEnabled()&&node.isClickable()&&(internet||tileState(node)!=null)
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
        closeInternet();
        callback.done(result);
    }
}
