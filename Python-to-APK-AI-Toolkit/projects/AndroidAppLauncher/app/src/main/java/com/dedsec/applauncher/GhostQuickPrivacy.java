package com.dedsec.applauncher;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A single, explicitly requested Quick Settings operation. Only visible,
 * identified SystemUI controls can be clicked. An identified, numbered tile
 * pager can also be swiped when its accessibility page action does not move.
 */
final class GhostQuickPrivacy {
    private static final String PKG="com.android.systemui", PREF="ghost_qs_original_v1";
    private static final String[] ON_ORDER={"camera","mic","location","airplane","wifi","bluetooth"};
    private static final String[] OFF_ORDER={"airplane","wifi","location","mic","camera","bluetooth"};
    private static final Set<String> PANELS=new HashSet<>(Arrays.asList(
        "quick_settings_panel","quick_qs_panel","quick_settings_container","qs_panel",
        "qs_tile_layout","tile_layout","qs_paged_tile_layout","sec_qs_panel","quick_panel",
        "qs_frame","qs_container","qs_scroll_view","expanded_qs_scroll_view","qqs_tile_layout",
        "qs_brightness_and_tiles","sec_qs_tile_layout","sec_quick_qs_panel","qs_pager","tile_page",
        "sec_qs_panel_view", "sec_paged_tile_layout"));
    private static final Set<String> EXPANDED=new HashSet<>(Arrays.asList(
        "qs_paged_tile_layout","sec_qs_tile_layout","qs_pager","tile_page","sec_paged_tile_layout"));
    private static final Set<String> PAGERS=new HashSet<>(Arrays.asList(
        "tile_layout","qs_paged_tile_layout","sec_qs_tile_layout","qs_pager","sec_paged_tile_layout"));
    private static final Set<String> SHADE_IDS=new HashSet<>(Arrays.asList(
        "notification_panel","notification_panel_view","quick_settings_panel","qs_pager","qs_frame",
        "sec_qs_panel","quick_panel","expanded_qs_scroll_view"));
    private static final Set<String> PAGE_INDICATORS=new HashSet<>(Arrays.asList(
        "footer_page_indicator","page_indicator","qs_page_indicator","sec_page_indicator"));
    private static final Pattern PAGE_NUMBER=Pattern.compile("^(?:page|σελιδα)\\s+(\\d{1,2})\\s*(?:of|απο|/)\\s*(\\d{1,2})$");
    private record Page(int number,int count) {}
    private static final int MAX_PAGE_MOVES=10;
    private static final Map<String,String[]> LABELS=new HashMap<>();
    static {
        LABELS.put("camera",new String[]{"camera access","πρόσβαση κάμερας","πρόσβαση στην κάμερα","πρόσβ. κάμερας"});
        LABELS.put("mic",new String[]{"mic access","microphone access","πρόσβαση μικροφώνου","πρόσβαση στο μικρόφωνο","πρόσβ. μικροφώνου"});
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
    private long expires,stepDeadline,stepStarted,bluetoothAutoRestoreUntil;
    // The adapter service can restart after Android exits airplane mode.
    private static final long BLUETOOTH_RESTART_GRACE_MS=20000;
    private int index,pageMoves;
    private boolean finished,clicked,forward,internetOpened,hasNavigated,reopened,openedShade;
    // An accepted SystemUI click is not proof that the panel appeared or the
    // radio changed. Require matching, stable readings before either attempt.
    static final class WifiStep {
        private int panels,taps;
        private long panelAt,earliestTap,oppositeSince=-1;
        boolean requestPanel(long now){
            if(panels>=2||taps!=0||(panels>0&&now-panelAt<2200))return false;
            panels++;panelAt=now;return true;
        }
        boolean allowTap(long now,boolean desired,Boolean radio,Boolean control){
            if(radio==null||radio==desired||!radio.equals(control)){
                oppositeSince=-1;return false;
            }
            if(oppositeSince<0)oppositeSince=now;
            if(taps>=2||now<earliestTap||now-oppositeSince<300)return false;
            taps++;earliestTap=now+3500;oppositeSince=-1;return true;
        }
        String counts(){return "panelRequests="+panels+" switchAttempts="+taps;}
    }
    private WifiStep wifiStep;
    private int shadeWindow=-1;
    private Integer pageBeforeAction;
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
    private boolean hasBluetoothHardware(){
        android.content.pm.PackageManager pm=service.getPackageManager();
        return pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_BLUETOOTH)
            ||pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_BLUETOOTH_LE);
    }
    void start(){
        if(!unlocked()){finish("LOCKED");return;}
        expires=SystemClock.elapsedRealtime()+105000;
        for(Map.Entry<String,?> entry:saved.getAll().entrySet())
            if(entry.getValue() instanceof Boolean)original.put(entry.getKey(),(Boolean)entry.getValue());
        SharedPreferences profile=service.getSharedPreferences("ghost_selected_controls",Context.MODE_PRIVATE);
        if(on){
            for(String key:ON_ORDER)if(selected.contains(key))wanted.put(key,profile.getBoolean("target:"+key,"airplane".equals(key)));
            for(String key:new TreeSet<>(selected))if(key.startsWith("tile:"))wanted.put(key,profile.getBoolean("target:"+key,false));
            if(profile.getBoolean("mock",false)&&selected.contains("location"))wanted.put("location",true);
            // Snapshot radios affected by airplane mode for OFF. If not
            // explicitly selected, leave their ON behavior to Android.
            if(wanted.containsKey("airplane")){
                if(!wanted.containsKey("wifi"))wanted.put("wifi",null);
                if(!wanted.containsKey("bluetooth")&&hasBluetoothHardware())wanted.put("bluetooth",null);
            }
        }else{
            for(String key:OFF_ORDER)if(original.containsKey(key))wanted.put(key,original.get(key));
            for(String key:new TreeSet<>(original.keySet()))if(key.startsWith("tile:"))wanted.put(key,original.get(key));
        }
        if(wanted.isEmpty()){finish("NO_CHANGES");return;}
        openedShade=GhostAssistService.showQuickSettings();
        if(!openedShade){finish("OPEN_FAILED");return;}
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
                handler.postDelayed(this::preflight, turnPage()?650:250);return;
            }
            Map<String,Boolean> states=observed;
            unavailable.addAll(missing);
            // Do not change airplane mode unless we can restore the radios
            // affected by it. Other selected controls can still proceed.
            if(wanted.containsKey("airplane")&&!Objects.equals(wanted.get("airplane"),states.get("airplane"))
                    &&((!states.containsKey("wifi")&&!original.containsKey("wifi"))
                    ||(hasBluetoothHardware()&&!states.containsKey("bluetooth")&&!original.containsKey("bluetooth")))){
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
        for(String key:new TreeSet<>(wanted.keySet()))if(!order.contains(key))order.add(key);
        index=0;next();
    }
    private void next(){
        if(!active())return;
        if(index>=order.size()){beginScan(8500);verifyFinal();return;}
        current=order.get(index);clicked=false;internetOpened=false;reopened=false;
        long graceRemaining="bluetooth".equals(current)
            ?Math.max(0,bluetoothAutoRestoreUntil-SystemClock.elapsedRealtime()):0;
        wifiStep="wifi".equals(current)?new WifiStep():null;
        beginScan((wifiStep!=null?12000:8000)+graceRemaining);
        tick();
    }
    private void tick(){
        if(!active())return;
        boolean desired=wanted.get(current);
        Boolean independent=publicState(current);
        if(clicked&&"bluetooth".equals(current)&&!internetOpened){
            AccessibilityNodeInfo toggle=internetControl("bluetooth_toggle",true,-1);
            if(toggle!=null){toggle.recycle();internetOpened=true;clicked=false;}
        }
        AccessibilityNodeInfo tile;
        if(wifiStep!=null){
            long now=SystemClock.elapsedRealtime();
            // The dialog can appear after a delayed animation, or already be
            // open when we regain the window. Prefer its exact SystemUI ID.
            tile=internetControl("wifi_toggle",true,-1);
            if(tile!=null)internetOpened=true;
            else if(!internetOpened)tile=find("wifi");
            if(tile==null&&independent!=null&&independent!=desired&&!clicked&&now<stepDeadline){
                AccessibilityNodeInfo internet=find("internet");
                if(internet!=null){
                    try{
                        if(wifiStep.requestPanel(now)&&internet.performAction(AccessibilityNodeInfo.ACTION_CLICK)){
                            internetOpened=true;
                            handler.postDelayed(this::tick,425);return;
                        }
                    }finally{internet.recycle();}
                }
            }
        }else tile=internetOpened?internetControl("bluetooth_toggle",true,-1):find(current);
        try{
            Boolean actual=tile==null?independent:tileState(tile);
            // The read-only Android API is authoritative for radio and location
            // state. A tile can reflect its previous page or animation briefly.
            if(Boolean.valueOf(desired).equals(independent==null&&wifiStep==null?actual:independent)){
                closeInternet();
                if(!on&&clicked&&"airplane".equals(current)&&!desired)
                    bluetoothAutoRestoreUntil=SystemClock.elapsedRealtime()+BLUETOOTH_RESTART_GRACE_MS;
                index++;
                // Android may still be reinstating Wi-Fi/Bluetooth policy after
                // airplane mode itself has already reported the new state.
                handler.postDelayed(this::next,"airplane".equals(current)&&clicked?1400:250);
                return;
            }
            if("bluetooth".equals(current)&&SystemClock.elapsedRealtime()<bluetoothAutoRestoreUntil){
                handler.postDelayed(this::tick,300);
                return;
            }
            if(actual==null&&"bluetooth".equals(current))actual=independent;
            if(wifiStep!=null){
                long now=SystemClock.elapsedRealtime();
                if(now<stepDeadline&&wifiStep.allowTap(now,desired,independent,tile==null?null:actual)
                        &&tile!=null&&tile.refresh()&&isSystemUi(tile)&&tile.isVisibleToUser()
                        &&tile.isEnabled()&&tile.isClickable()&&independent.equals(tileState(tile))
                        &&independent.equals(publicState("wifi"))){
                    clicked=tile.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                }
            }else if(tile!=null&&actual!=null&&actual!=desired&&!clicked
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
            if((hasNavigated||wifiStep!=null)&&!reopened&&!moved&&SystemClock.elapsedRealtime()-stepStarted>=2400
                    &&Build.VERSION.SDK_INT>=31){
                reopened=true;
                if((wifiStep==null||shadeFocused())&&service.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)){
                    handler.postDelayed(()->{
                        if(!active())return;
                        GhostAssistService.showQuickSettings();
                        handler.postDelayed(this::tick,700);
                    },425);
                    return;
                }
            }
            if(moved){handler.postDelayed(this::tick,650);return;}
        }
        handler.postDelayed(this::tick,200);
    }
    private void verifyFinal(){
        if(!active())return;
        Set<String> unconfirmed=scanStates();
        for(Map.Entry<String,Boolean> target:wanted.entrySet())
            if(!target.getValue().equals(observed.get(target.getKey())))unconfirmed.add(target.getKey());
        if(!unconfirmed.isEmpty()&&SystemClock.elapsedRealtime()<stepDeadline){
            handler.postDelayed(this::verifyFinal,turnPage()?650:250);return;
        }
        if(unconfirmed.contains("wifi")&&wifiStep!=null)
            android.util.Log.w("GhostQuickRadio","Wi-Fi unconfirmed: "+wifiStep.counts());
        if(unconfirmed.contains("bluetooth")&&android.util.Log.isLoggable("GhostQuickRadio",android.util.Log.DEBUG)){
            android.util.Log.d("GhostQuickRadio","Bluetooth target="+wanted.get("bluetooth")
                +" API="+publicState("bluetooth")+" tile="+read("bluetooth"));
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
    private AccessibilityNodeInfo internetControl(String id,boolean checkable,int windowId){
        ArrayList<AccessibilityNodeInfo> matches=new ArrayList<>();
        visitSystemRoots(root->{
            if(windowId>=0&&root.getWindowId()!=windowId)return;
            List<AccessibilityNodeInfo> controls=root.findAccessibilityNodeInfosByViewId(PKG+":id/"+id);
            for(AccessibilityNodeInfo control:controls){
                try{
                    if(control.isVisibleToUser()&&control.isEnabled()&&control.isClickable()
                        &&(!checkable||control.isCheckable())&&isSystemUi(control)){
                        matches.add(AccessibilityNodeInfo.obtain(control));
                    }
                }finally{control.recycle();}
            }
        });
        return unique(matches);
    }
    private void closeInternet(){
        if(!internetOpened)return;
        internetOpened=false;
        AccessibilityNodeInfo wifi=internetControl("bluetooth".equals(current)?"bluetooth_toggle":"wifi_toggle",true,-1);
        if(wifi==null)return;
        int windowId=wifi.getWindowId();
        wifi.recycle();
        AccessibilityNodeInfo done=internetControl("done_button",false,windowId);
        if(done!=null){
            try{done.performAction(AccessibilityNodeInfo.ACTION_CLICK);}
            finally{done.recycle();}
        }
    }

    private void beginScan(long duration){
        observed.clear();
        pageMoves=0;
        pageBeforeAction=null;
        forward=false;
        stepStarted=SystemClock.elapsedRealtime();
        stepDeadline=stepStarted+duration;
    }
    private Set<String> scanStates(){
        Set<String> missing=new LinkedHashSet<>();
        for(String key:wanted.keySet()){
            Boolean visible=state(key);
            if(visible!=null)observed.put(key,visible);
            else if("wifi".equals(key))observed.remove(key);
            if(!observed.containsKey(key))missing.add(key);
        }
        return missing;
    }
    private boolean turnPage(){
        if(pageMoves>=MAX_PAGE_MOVES)return false;
        Page page=readPage();
        AccessibilityNodeInfo pager=findPager(page!=null);
        if(pager==null)return false;
        try{
            if(page!=null){
                if(page.count()<2)return false;
                if(page.number()==1)forward=true;
                else if(page.number()==page.count())forward=false;
            }
            boolean stalled=page!=null&&Objects.equals(pageBeforeAction,page.number());
            boolean moved=stalled?swipePager(pager,forward):movePager(pager,forward);
            if(!moved&&page!=null&&!stalled)moved=swipePager(pager,forward);
            if(!moved&&page==null&&movePager(pager,!forward)){
                forward=!forward;
                moved=true;
            }
            if(!moved)return false;
            pageBeforeAction=page==null?null:page.number();
            pageMoves++;
            hasNavigated=true;
            return true;
        }finally{pager.recycle();}
    }

    private boolean swipePager(AccessibilityNodeInfo pager,boolean towardEnd){
        Rect bounds=new Rect();
        pager.getBoundsInScreen(bounds);
        android.util.DisplayMetrics screen=service.getResources().getDisplayMetrics();
        // Keep both ends inside the visible native tile pager, never the
        // navigation edges, notification list or other app windows.
        if(!bounds.intersect(0,0,screen.widthPixels,screen.heightPixels)
                ||bounds.width()<Math.min(screen.widthPixels,180)*.8f
                ||bounds.height()<80)return false;
        boolean rightToLeft=service.getResources().getConfiguration().getLayoutDirection()
            ==android.view.View.LAYOUT_DIRECTION_RTL;
        float start=towardEnd!=rightToLeft?.76f:.24f;
        Path path=new Path();
        path.moveTo(bounds.left+bounds.width()*start,bounds.exactCenterY());
        path.lineTo(bounds.left+bounds.width()*(1-start),bounds.exactCenterY());
        return service.dispatchGesture(new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(path,0,250)).build(),null,null);
    }

    private Page readPage(){
        ArrayList<AccessibilityNodeInfo> matches=new ArrayList<>();
        int[] budget={420};
        visitSystemRoots(root->collectNamed(root,PAGE_INDICATORS,false,0,budget,matches));
        AccessibilityNodeInfo indicator=unique(matches);
        if(indicator==null)return null;
        try{
            CharSequence description=indicator.getContentDescription();
            Matcher match=PAGE_NUMBER.matcher(normalized(description==null?indicator.getText():description));
            if(!match.matches())return null;
            int number=Integer.parseInt(match.group(1)),count=Integer.parseInt(match.group(2));
            return number>=1&&number<=count?new Page(number,count):null;
        }finally{indicator.recycle();}
    }

    private static boolean movePager(AccessibilityNodeInfo pager,boolean forward){
        int scroll=forward?AccessibilityNodeInfo.ACTION_SCROLL_FORWARD:AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
        if((pager.getActions()&scroll)!=0&&pager.performAction(scroll))return true;
        if(Build.VERSION.SDK_INT<29)return false;
        AccessibilityNodeInfo.AccessibilityAction page=forward
            ?AccessibilityNodeInfo.AccessibilityAction.ACTION_PAGE_RIGHT
            :AccessibilityNodeInfo.AccessibilityAction.ACTION_PAGE_LEFT;
        return pager.getActionList().contains(page)&&pager.performAction(page.getId());
    }
    private static boolean isPageControl(AccessibilityNodeInfo node){
        int scroll=AccessibilityNodeInfo.ACTION_SCROLL_FORWARD|AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
        if((node.getActions()&scroll)!=0)return true;
        return Build.VERSION.SDK_INT>=29
            &&(node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_PAGE_RIGHT)
                ||node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_PAGE_LEFT));
    }
    private AccessibilityNodeInfo findPager(boolean numbered){
        ArrayList<AccessibilityNodeInfo> pagers=new ArrayList<>();
        int[] budget={420};
        visitSystemRoots(root->collectNamed(root,PAGERS,!numbered,0,budget,pagers));
        return unique(pagers);
    }
    private static void collectNamed(AccessibilityNodeInfo node,Set<String> ids,boolean needsPageAction,
            int depth,int[] budget,List<AccessibilityNodeInfo> matches){
        if(depth>22||budget[0]--<=0||!isSystemUi(node))return;
        if(node.isVisibleToUser()&&ids.contains(nativeId(node))&&(!needsPageAction||isPageControl(node))){
            matches.add(AccessibilityNodeInfo.obtain(node));
            return;
        }
        for(int i=0;i<node.getChildCount()&&budget[0]>0;i++){
            AccessibilityNodeInfo child=node.getChild(i);if(child==null)continue;
            try{collectNamed(child,ids,needsPageAction,depth+1,budget,matches);}finally{child.recycle();}
        }
    }

    private String result(String complete){
        return unavailable.isEmpty()?complete:"PARTIAL:"+String.join(",",unavailable);
    }
    private Boolean state(String key){
        Boolean independent=publicState(key);
        return independent!=null||"wifi".equals(key)?independent:read(key);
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
        String[] allowed=key.startsWith("tile:")?new String[]{key.substring(5)}:LABELS.get(key);if(allowed==null)return false;
        for(String candidate:allowed){
            String name=normalized(candidate);
            if(label.equals(name))return true;
            for(String part:label.split("[,\n]"))if(part.trim().equals(name))return true;
            // Only a fixed state suffix, not arbitrary notifications or text.
            for(String suffix:new String[]{", on",", off",", available",", blocked",", ενεργο",", ανενεργο",", διαθεσιμο",", αποκλεισμενο",", ενεργοποιημενο",", απενεργοποιημενο"})
                if(label.equals(name+suffix))return true;
        }
        return false;
    }
    private static Boolean tileState(AccessibilityNodeInfo node){
        if(node.isCheckable())return node.isChecked();
        if(android.os.Build.VERSION.SDK_INT<30)return null;
        Boolean state=parseState(normalized(node.getStateDescription()));
        if(state!=null)return state;
        String description=normalized(node.getContentDescription());
        for(String part:description.split("[,\n]")){
            Boolean value=parseState(part.trim());
            if(value!=null)return value;
        }
        for(int i=0;i<Math.min(node.getChildCount(),12);i++){
            AccessibilityNodeInfo child=node.getChild(i);
            if(child==null)continue;
            try{
                if(isSystemUi(child)&&child.isVisibleToUser()&&
                    Arrays.asList("tile_secondary_label","secondary_label","qs_tile_secondary_label").contains(nativeId(child))){
                    Boolean value=parseState(normalized(child.getText()));if(value!=null)return value;
                }
            }finally{child.recycle();}
        }
        return null;
    }
    private static Boolean parseState(String state){
        switch(state){
            case "allowed":case "enabled":case "on":case "available":case "ενεργο":case "διαθεσιμο":case "ενεργοποιημενο":return true;
            case "disabled":case "off":case "blocked":case "ανενεργο":case "αποκλεισμενο":case "απενεργοποιημενο":return false;
            default:return null;
        }
    }
    private static boolean isSystemUi(AccessibilityNodeInfo node){
        return node.getPackageName()!=null&&PKG.contentEquals(node.getPackageName());
    }
    private static String nativeId(AccessibilityNodeInfo node){
        String id=node.getViewIdResourceName(),prefix=PKG+":id/";
        return id!=null&&id.startsWith(prefix)?id.substring(prefix.length()):"";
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
        if(Arrays.asList("tile_label","qs_tile_label","sec_qs_tile_label").contains(nativeId(node))&&labelMatches(key,node.getText()))return true;
        for(int i=0;i<Math.min(node.getChildCount(),12);i++){
            AccessibilityNodeInfo child=node.getChild(i);if(child==null)continue;
            try{if(nativeTileLabel(child,key,depth+1))return true;}finally{child.recycle();}
        }
        return false;
    }
    private static void collect(AccessibilityNodeInfo node,String key,int rank,int depth,int[] budget,
            List<AccessibilityNodeInfo> preferred,List<AccessibilityNodeInfo> other){
        if(depth>22||budget[0]--<=0||!isSystemUi(node))return;
        String id=nativeId(node);
        int nextRank=EXPANDED.contains(id)?2:PANELS.contains(id)?Math.max(rank,1):rank;
        boolean internet="internet".equals(key);
        boolean radio="bluetooth".equals(key);
        if(node.isVisibleToUser()&&node.isEnabled()&&node.isClickable()&&(internet||radio||tileState(node)!=null)){
            boolean nativeTile=nativeTileLabel(node,key,0);
            if(nativeTile||(nextRank>0&&labelInside(node,key,0))){
                (nextRank==2?preferred:other).add(AccessibilityNodeInfo.obtain(node));
                return;
            }
        }
        for(int i=0;i<node.getChildCount()&&budget[0]>0;i++){
            AccessibilityNodeInfo child=node.getChild(i);if(child==null)continue;
            try{collect(child,key,nextRank,depth+1,budget,preferred,other);}finally{child.recycle();}
        }
    }
    private AccessibilityNodeInfo find(String key){
        ArrayList<AccessibilityNodeInfo> preferred=new ArrayList<>(),other=new ArrayList<>();
        int[] budget={640};
        visitSystemRoots(root->collect(root,key,0,0,budget,preferred,other));
        if(!preferred.isEmpty()){
            for(AccessibilityNodeInfo node:other)node.recycle();
            return unique(preferred);
        }
        return unique(other);
    }
    private void visitSystemRoots(Consumer<AccessibilityNodeInfo> visitor){
        HashSet<Integer> inspected=new HashSet<>();
        for(AccessibilityWindowInfo window:service.getWindows()){
            try{
                if(window.getType()!=AccessibilityWindowInfo.TYPE_SYSTEM)continue;
                AccessibilityNodeInfo root=window.getRoot();
                if(root==null)continue;
                try{
                    if(isSystemUi(root)&&inspected.add(root.getWindowId())){
                        if(shadeWindow<0&&(window.isFocused()||window.isActive())&&hasShade(root,0,new int[]{140}))
                            shadeWindow=root.getWindowId();
                        visitor.accept(root);
                    }
                }finally{root.recycle();}
            }finally{window.recycle();}
        }
        AccessibilityNodeInfo root=service.getRootInActiveWindow();
        if(root!=null){
            try{
                if(isSystemUi(root)&&inspected.add(root.getWindowId()))visitor.accept(root);
            }finally{root.recycle();}
        }
    }
    private static AccessibilityNodeInfo unique(List<AccessibilityNodeInfo> matches){
        if(matches.size()==1)return matches.get(0);
        for(AccessibilityNodeInfo node:matches)node.recycle();
        return null;
    }
    private static boolean hasShade(AccessibilityNodeInfo root,int depth,int[] budget){
        if(depth>12||budget[0]--<=0||!isSystemUi(root))return false;
        if(root.isVisibleToUser()&&SHADE_IDS.contains(nativeId(root)))return true;
        for(int i=0;i<root.getChildCount()&&budget[0]>0;i++){
            AccessibilityNodeInfo child=root.getChild(i);if(child==null)continue;
            try{if(hasShade(child,depth+1,budget))return true;}finally{child.recycle();}
        }
        return false;
    }
    private boolean shadeFocused(){
        boolean focused=false;
        for(AccessibilityWindowInfo window:service.getWindows()){
            try{
                if(window.getType()!=AccessibilityWindowInfo.TYPE_SYSTEM||!window.isFocused())continue;
                AccessibilityNodeInfo root=window.getRoot();
                if(root==null)continue;
                try{
                    if(isSystemUi(root)&&(window.getId()==shadeWindow||hasShade(root,0,new int[]{140})))focused=true;
                }finally{root.recycle();}
            }finally{window.recycle();}
        }
        return focused;
    }
    private void finishHandback(String result,int backAttempts){
        if(!GhostAssistService.isConnected()||!unlocked()||backAttempts==0||!shadeFocused()){
            callback.done(result);
            return;
        }
        // BACK is only sent when Android still focuses the SystemUI shade we
        // opened. It must never navigate the launcher or another application.
        if(!service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)){
            callback.done(result);
            return;
        }
        handler.postDelayed(()->finishHandback(result,backAttempts-1),550);
    }
    void cancel(){finish("CANCELLED");}
    private void finish(String result){
        if(finished)return;finished=true;handler.removeCallbacksAndMessages(null);
        closeInternet();
        if(!openedShade||!GhostAssistService.isConnected()||!unlocked()){
            callback.done(result);return;
        }
        if(Build.VERSION.SDK_INT>=31)
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE);
        handler.postDelayed(()->finishHandback(result,2),650);
    }
}
