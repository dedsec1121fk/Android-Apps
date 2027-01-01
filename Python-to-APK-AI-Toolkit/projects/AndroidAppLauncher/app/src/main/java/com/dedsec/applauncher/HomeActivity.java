package com.dedsec.applauncher;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.WallpaperManager;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.graphics.drawable.GradientDrawable;
import android.widget.HorizontalScrollView;
import android.view.MotionEvent;
import android.view.GestureDetector;
import android.content.ClipData;
import android.view.DragEvent;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Collections;
import java.util.HashSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Set;

/** A real Android HOME launcher. Does not need root, accessibility or background services. */
public final class HomeActivity extends Activity {
    static final String PREF = "launcher";
    private static final int BG=LauncherHardwareSkin.BLACK, INK=0xFFFFFFFF, ACCENT=0xFF8B5CF6;
    private static final int HINT=0xFFDDD3EF;
    private final ArrayList<LaunchEntry> installed=new ArrayList<>();
    private final ArrayList<LaunchEntry> visible=new ArrayList<>();
    private final ArrayList<LaunchEntry> allHome=new ArrayList<>();
    private int homePage=0,homePageCount=1;
    private TextView pageStatus;
    private final LinkedHashSet<String> pinned=new LinkedHashSet<>();
    private SharedPreferences config;
    private boolean languageRequired;
    private FKWakeSession fkWake;
    private Button fkWakeButton;
    private final android.os.Handler homeEditHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean emptyHold,emptyHoldTriggered;
    private final Runnable homeEditHold=()->{
        if(emptyHold && hasWindowFocus()){
            emptyHold=false;emptyHoldTriggered=true;showHomeEditMenu();
        }
    };
    private String fkWakeLanguage="en-US";
    private boolean fkWakePending;
    private boolean fkWakeResumed;
    private static final int FK_WAKE_MIC=6419, FK_WAKE_NOTIFY=6420;
    private GridView homeGrid;
    private BaseAdapter gridAdapter;
    private EditText search;
    private TextView count, modeText;
    private ImageView wallpaperPreview;
    private DrawerDialog drawer;

    private class DrawerDialog extends Dialog {
        Runnable releaseViews,rememberPosition,restorePosition,restoreAfterLoad;
        java.util.function.Supplier<Bundle> captureState;
        boolean resumeAfterModule,filterPending;
        // A fast HOME press can skip onStop entirely. Dialog.hide() alone
        // leaves its full-screen input window attached above the HOME dock.
        // Use the same detachable window path for Back, HOME and task switches.
        @Override public void hide(){parkWindow();}
        // Release the task window without clearing the adapters or icon views.
        void parkWindow(){
            if(getWindow()==null||!getWindow().getDecorView().isAttachedToWindow())return;
            if(rememberPosition!=null)rememberPosition.run();
            super.dismiss();
            android.util.Log.i("DedSecDrawer","Parked drawer window");
        }
        void reattach(){
            View decor=getWindow().getDecorView();
            boolean detached=!decor.isAttachedToWindow();
            if(detached)decor.setVisibility(View.VISIBLE);
            show();
            if(detached&&restorePosition!=null)restorePosition.run();
        }
        DrawerDialog(){super(HomeActivity.this,android.R.style.Theme_Material_NoActionBar);}
        @Override public void dismiss(){
            super.dismiss();
            if(releaseViews!=null){
                releaseViews.run();
                releaseViews=null;
            }
        }
        @Override public void onBackPressed(){hideDrawer();}
    }
    private LaunchEntry movingApp;
    private boolean placementTouch, placementWasFree;
    private int placementOriginalPage;
    private LinearLayout placementBar;
    private TextView placementTitle;
    private View movingGhost;
    private long lastDragPageChange;
    private AlertDialog settingsDialog;
    private AlertDialog universalSearchDialog;
    private TextView updateSummary, updateNotes;
    private Button updateInstall, updateDiscard;
    private boolean updateReceiverRegistered=false;
    private final android.os.Handler updateHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable bootstrapUpdates=()->{if(!isDestroyed()&&!isFinishing()&&fkWakeResumed)LauncherUpdateManager.bootstrap(getApplicationContext());};
    private final BroadcastReceiver updateReceiver=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){refreshUpdateSettings();}
    };
    private int columns, rows, labelSize, wallpaper, iconSize, gridGap, drawerColumns;
    private int drawerIconSize,drawerLabelSize;
    private boolean drawerLabelsVisible;
    private int drawerSort, labelTint, wallpaperDim, swipeDownAction;
    private int themeMode, accentColor, backgroundColor, foregroundColor, hintTextColor;
    private int badgeStyle, widgetCornerRadius, drawerScrollMode;
    private boolean lightTheme;
    private long lastEmptyTap=0L;
    private float lastEmptyX=0f,lastEmptyY=0f;
    private float gesturePinchStart=0f,gestureTwoFingerY=0f;
    private boolean multiGestureTriggered=false;
    private boolean appRefreshRunning,packageReceiverRegistered,refreshDeferred,widgetsDeferred;
    private final LauncherRefreshPolicy refreshPolicy=new LauncherRefreshPolicy();
    private final android.os.Handler packageHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final HashSet<String> dirtyPackages=new HashSet<>();
    private Runnable drawerCatalogChanged,drawerResetSearch;
    private String drawerHomeState="";
    private final Runnable discoverChangedApps=this::refreshApps;
    private final BroadcastReceiver packageReceiver=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){
            if(intent.getData()==null)return;
            String pkg=intent.getData().getSchemeSpecificPart();
            if(pkg==null||pkg.equals(getPackageName()))return;
            if(Intent.ACTION_PACKAGE_REMOVED.equals(intent.getAction())&&
                intent.getBooleanExtra(Intent.EXTRA_REPLACING,false))return;
            refreshPolicy.reset();
            dirtyPackages.add(pkg);
            packageHandler.removeCallbacks(discoverChangedApps);
            packageHandler.postDelayed(discoverChangedApps,350);
        }
    };
    private void observePackages(){
        if(packageReceiverRegistered)return;
        IntentFilter changes=new IntentFilter();
        changes.addAction(Intent.ACTION_PACKAGE_ADDED);
        changes.addAction(Intent.ACTION_PACKAGE_REMOVED);
        changes.addAction(Intent.ACTION_PACKAGE_REPLACED);
        changes.addAction(Intent.ACTION_PACKAGE_CHANGED);
        changes.addDataScheme("package");
        if(Build.VERSION.SDK_INT>=33)registerReceiver(packageReceiver,changes,Context.RECEIVER_EXPORTED);
        else registerReceiver(packageReceiver,changes);
        packageReceiverRegistered=true;
    }
    private int homeRenderVersion;
    private final LinkedHashMap<String,View> homeTileCache=new LinkedHashMap<String,View>(32,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<String,View> e){return size()>(memoryConstrained?16:32);}
    };
    private final android.os.Handler geometryHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable stableHomeGeometry=()->{if(fkWakeResumed&&!this.returningFromApp&&!isDestroyed())updateHomeGridSizing();};
    private void scheduleHomeGeometry(){geometryHandler.removeCallbacks(stableHomeGeometry);if(fkWakeResumed&&!returningFromApp)geometryHandler.postDelayed(stableHomeGeometry,300);}
    private final HashMap<String,LaunchEntry> installedByPackage=new HashMap<>();
    private boolean drawerMode, firstLoad=true, labelsVisible, clockVisible, searchVisible, dockVisible, drawerButtonVisible, compactHome, freeLayout, layoutLocked;
    private static final int WIDGET_HOST=7843, PICK_WIDGET=9281, CONFIG_WIDGET=9282, PICK_ICON=9283, BIND_WIDGET=9284;
    private String pendingIconPkg;
    private Runnable drawerShown;
    private String drawerSelection="tab:0";
    private Bundle pendingDrawerState;
    private static final int DRAWER_RECENTS=4, DRAWER_USER_START=5;
    private boolean notificationDots, embeddedNotificationDots=true, dotReceiverRegistered=false;
    private final android.os.Handler badgeHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private int badgeIntervalMs=5000;
    private final Runnable ownBadgeTick=new Runnable(){
        @Override public void run(){
            if(!fkWakeResumed||!embeddedNotificationDots||isDestroyed())return;
            Window drawerWindow=drawer==null?null:drawer.getWindow();
            if((hasWindowFocus()||(drawerWindow!=null&&drawerWindow.getDecorView().hasWindowFocus()))
                &&LauncherNotificationDots.refreshOwn(HomeActivity.this)){
                updateBadgeViews();badgeIntervalMs=5000;
            }else badgeIntervalMs=Math.min(30000,badgeIntervalMs*2);
            badgeHandler.postDelayed(this,badgeIntervalMs);
        }
    };
    private final BroadcastReceiver dotReceiver=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){
            if(!notificationDots&&!embeddedNotificationDots)return;
            updateBadgeViews();
        }
    };
    private AppWidgetHost widgetHost;
    private AppWidgetManager widgetManager;
    private HorizontalScrollView widgetStrip;
    private LinearLayout widgetList;
    private FrameLayout homeWorkspaceFrame,homeWidgetLayer;
    private boolean widgetsOnHome;
    private View dockView, wallpaperScrim;
    private LinearLayout dockContent;
    private int dockPage, dockIconSize;
    private LaunchEntry movingDockApp;
    private int dockOriginalPage;
    private final Map<Integer,View> dockTargets=new HashMap<>();
    private boolean dockPlacementTouch;
    private int pendingWidget=-1;
    private static final int PICK_NATIVE_WALLPAPER=9285;
    private int pendingNativeWallpaperChoice=-1,pendingNativeWallpaperId=-1;
    private int homeContentRows=1;
    private int homeCellHeight=0;
    private float gestureStartY,gestureStartX;
    private final LinkedHashSet<String> hidden=new LinkedHashSet<>();
    private View clockView, dateView;
    private TextView defaultHomeStatus;
    private TextView rootSettingsStatus;
    private final ArrayList<Button> rootSettingsButtons=new ArrayList<>();
    private void refreshRootSettings(){
        boolean allowed=com.dedsec.fileexplorer.RootEntry.rootVerified();
        if(rootSettingsStatus!=null)rootSettingsStatus.setText(
            com.dedsec.fileexplorer.RootEntry.rootStatus(greek())+"\n"+
            (allowed?(greek()?"Εργαλεία root διαθέσιμα":"Root options unlocked"):
                (greek()?"Κλειδωμένα · απαιτείται επιβεβαιωμένη πρόσβαση root":"Locked · verified root access required")));
        for(Button control:rootSettingsButtons){
            control.setEnabled(allowed);control.setAlpha(allowed?1f:.45f);
        }
    }
    private void addRootSetting(LinearLayout body,Button control){
        rootSettingsButtons.add(control);body.addView(control);
    }
    private int refreshGeneration=0;
    private volatile LauncherIconPacks iconPackManager;
    // The installed-app catalog holds metadata, not hundreds of decoded icons.
    private android.util.LruCache<String,Bitmap> originalIcons;
    private static final int ORIGINAL_ICON_BUDGET=6*1024*1024;
    private static final int MAX_ICON_EDGE=104;
    private static final int LOW_RAM_ICON_EDGE=64;
    private static final int LOW_RAM_ICON_BUDGET=1536*1024;
    private final android.util.LruCache<String,Bitmap> logoPreviews=new android.util.LruCache<String,Bitmap>(768*1024){
        @Override protected int sizeOf(String key,Bitmap image){return image.getAllocationByteCount();}
    };
    private volatile int artworkEdge=96;
    private volatile int artworkBudget=ORIGINAL_ICON_BUDGET;
    private volatile int artworkRevision=0;
    private volatile String warmedArtworkSignature="";
    private boolean preloadIcons(){
        return !memoryConstrained&&config.getInt("performance_profile",1)==2;
    }
    private int iconBudgetForProfile(){
        if(memoryConstrained)return Math.min(LOW_RAM_ICON_BUDGET,1024*1024);
        int mode=config.getInt("performance_profile",1);
        return mode==2?ORIGINAL_ICON_BUDGET:mode==0?LOW_RAM_ICON_BUDGET:ORIGINAL_ICON_BUDGET/2;
    }
    private final java.util.concurrent.ExecutorService artworkWarmWorker=java.util.concurrent.Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"launcher-artwork-warm");t.setDaemon(true);return t;});
    private volatile int artworkWarmRequest=0;
    static int chooseArtworkEdge(int budget,int count,int preferred){
        // Reserve headroom for replacements; keep normal installed inventories resident.
        return Math.max(24,Math.min(preferred,(int)Math.sqrt((budget*7L/8)/(4L*Math.max(1,count)))));
    }
    private String artworkStyleSignature(){
        return artworkRevision+":"+iconPackGeneration+":"+artworkEdge+":"+config.getString("icon_pack","")+":"+
            config.getBoolean(LauncherThemeIconGenerator.ENABLED,false)+":"+config.getInt("theme_mode",0)+":"+
            config.getInt("accent_preset",0)+":"+config.getInt("generated_icon_shape",-1)+":"+
            config.getInt("icon_artwork_style",0)+":"+config.getBoolean("hardware_skin",true);
    }
    private String iconCacheKey(LaunchEntry entry,String style){
        return entry.pkg+"/"+entry.launcherClass+":"+entry.artworkBinding()+":"+style+":"+LauncherAdvanced.customIcon(this,entry.pkg);
    }
    private void warmArtwork(java.util.List<LaunchEntry> entries,java.util.Set<String> affected,boolean all,String style){
        for(LaunchEntry entry:entries){
            if(isDestroyed()||Thread.currentThread().isInterrupted()||!style.equals(artworkStyleSignature()))return;
            if(entry.launcherClass==null||(!all&&!affected.contains(entry.pkg)))continue;
            try{compactIcon(entry,iconCacheKey(entry,style));}catch(RuntimeException ignored){}
        }
    }
    private void warmChangedArtwork(){
        if(firstLoad||isDestroyed()||originalIcons==null||!preloadIcons())return;
        final String style=artworkStyleSignature();
        if(style.equals(warmedArtworkSignature))return;
        warmedArtworkSignature=style;
        final ArrayList<LaunchEntry> entries=new ArrayList<>(installed);
        final int request=++artworkWarmRequest;
        artworkWarmWorker.execute(()->{
            if(request!=artworkWarmRequest)return;
            warmArtwork(entries,java.util.Collections.emptySet(),true,style);
        });
    }
    private boolean memoryConstrained;
    private final java.util.concurrent.ThreadPoolExecutor iconLoader=new java.util.concurrent.ThreadPoolExecutor(
        1,1,15,java.util.concurrent.TimeUnit.SECONDS,new java.util.concurrent.ArrayBlockingQueue<>(64),
        task->{Thread t=new Thread(task,"launcher-icon-loader");t.setPriority(Thread.NORM_PRIORITY-1);return t;},
        new java.util.concurrent.ThreadPoolExecutor.AbortPolicy());
    private boolean defaultArtwork(){
        return config.getString("icon_pack","").isEmpty()&&!config.getBoolean(LauncherThemeIconGenerator.ENABLED,false);
    }
    private void bindDefaultIcon(ImageView view,LaunchEntry entry){
        requestedIcons.remove(view);
        if(entry.icon!=null){view.setImageDrawable(entry.icon);return;}
        if(entry.launcherClass==null&&!entry.pkg.startsWith("embedded:bundle.")){view.setImageResource(android.R.drawable.sym_def_app_icon);return;}
        String key=iconCacheKey(entry,artworkStyleSignature());
        Bitmap cached=originalIcons.get(key);
        if(cached!=null){view.setImageDrawable(new android.graphics.drawable.BitmapDrawable(getResources(),cached));return;}
        requestedIcons.put(view,key);
        loadDefaultIcon(view,entry,key,0);
    }
    // Multiple visible surfaces often request the same image on the same frame.
    // The main thread owns subscriptions. Pending work never holds detached tiles alive.
    private final HashMap<String,ArrayList<java.lang.ref.WeakReference<ImageView>>> iconWaiters=new HashMap<>();
    private final java.util.WeakHashMap<ImageView,String> requestedIcons=new java.util.WeakHashMap<>();
    private void loadDefaultIcon(ImageView view,LaunchEntry entry,String key,int attempt){
        if(isDestroyed()||!key.equals(requestedIcons.get(view)))return;
        ArrayList<java.lang.ref.WeakReference<ImageView>> pending=iconWaiters.get(key);
        if(pending!=null){pending.add(new java.lang.ref.WeakReference<>(view));return;}
        pending=new ArrayList<>();
        pending.add(new java.lang.ref.WeakReference<>(view));
        iconWaiters.put(key,pending);
        try{
            iconLoader.execute(()->{
                Bitmap loaded=null;
                try{loaded=compactIcon(entry,key);}catch(RuntimeException ignored){}
                final Bitmap ready=loaded;
                runOnUiThread(()->{
                    ArrayList<java.lang.ref.WeakReference<ImageView>> targets=iconWaiters.remove(key);
                    if(targets==null||isDestroyed()||!key.equals(iconCacheKey(entry,artworkStyleSignature())))return;
                    for(java.lang.ref.WeakReference<ImageView> ref:targets){
                        ImageView target=ref.get();
                        if(target==null||!key.equals(requestedIcons.get(target)))continue;
                        requestedIcons.remove(target);
                        if(ready!=null)target.setImageDrawable(new android.graphics.drawable.BitmapDrawable(getResources(),ready));
                        else target.setImageResource(android.R.drawable.sym_def_app_icon);
                    }
                });
            });
        }catch(java.util.concurrent.RejectedExecutionException ignored){
            iconWaiters.remove(key);
            if(attempt<8&&!isDestroyed())view.postDelayed(()->{
                if(view.isAttachedToWindow())loadDefaultIcon(view,entry,key,attempt+1);
            },120);
            else if(!isDestroyed())view.setImageResource(android.R.drawable.sym_def_app_icon);
        }
    }

    private Drawable originalIcon(LaunchEntry entry){
        if(entry.icon!=null)return entry.icon;
        if(entry.pkg.startsWith("embedded:bundle."))
            return companionArtwork(getPackageManager(),entry.pkg.substring("embedded:bundle.".length()));
        if(entry.launcherClass==null||entry.pkg.startsWith("embedded:"))return null;
        String key=entry.pkg+"/"+entry.launcherClass;
        try{
            PackageManager pm=getPackageManager();
            ComponentName component=new ComponentName(entry.pkg,entry.launcherClass);
            // Request a density-appropriate source on constrained devices before
            // rasterizing into the small cache. Avoid decoding xxxhdpi artwork
            // merely to shrink it to a 64-pixel tile.
            if(memoryConstrained){
                try{
                    android.content.pm.ActivityInfo info=pm.getActivityInfo(component,0);
                    int resource=info.getIconResource();
                    if(resource!=0){
                        android.content.res.Resources resources=pm.getResourcesForApplication(info.applicationInfo);
                        Drawable icon=resources.getDrawableForDensity(resource,DisplayMetrics.DENSITY_MEDIUM,null);
                        if(icon!=null)return icon;
                    }
                }catch(PackageManager.NameNotFoundException|RuntimeException ignored){}
            }
            return pm.getActivityIcon(component);
        }catch(PackageManager.NameNotFoundException|RuntimeException ignored){return null;}
    }
    // Default external icons retain their colors and aspect ratio. Keep only
    // display-sized bitmaps; do not retain arbitrary third-party bitmap resources.
    // Private, evictable disk cache. One slot per package and resource type.
    private String resourceStamp(String component,long updated){
        android.content.res.Configuration c=getResources().getConfiguration();
        return android.os.Build.FINGERPRINT+":"+component+":"+updated+":"+c.getLocales().toLanguageTags()+":"+c.uiMode+":"+c.densityDpi;
    }
    private java.io.DataInputStream readTile(String pkg,String type)throws java.io.IOException{
        return new java.io.DataInputStream(new java.io.BufferedInputStream(new java.io.FileInputStream(
            new java.io.File(getCacheDir(),"tile-v1-"+type+"-"+pkg))));
    }
    private void writeTile(String pkg,String type,String stamp,String label,Bitmap icon){
        try{
            android.util.AtomicFile file=new android.util.AtomicFile(new java.io.File(getCacheDir(),"tile-v1-"+type+"-"+pkg));
            java.io.FileOutputStream stream=file.startWrite();
            try{
                java.io.DataOutputStream out=new java.io.DataOutputStream(new java.io.BufferedOutputStream(stream));
                out.writeUTF(stamp);
                if(icon==null)out.writeUTF(label);
                else if(!icon.compress(Bitmap.CompressFormat.PNG,100,out))throw new java.io.IOException();
                out.flush();
                file.finishWrite(stream);
            }catch(java.io.IOException|RuntimeException failed){file.failWrite(stream);}
        }catch(java.io.IOException|RuntimeException ignored){}
    }
    private synchronized Bitmap compactIcon(LaunchEntry entry,String key){
        Bitmap cached=originalIcons.get(key);
        if(cached!=null)return cached;
        if(android.util.Log.isLoggable("DedSecIconDecode",android.util.Log.DEBUG))android.util.Log.d("DedSecIconDecode",entry.pkg);
        Drawable raw=LauncherIconOverrides.load(this,entry.pkg);
        String stamp=null;
        if(raw==null&&memoryConstrained&&defaultArtwork()&&entry.updatedAt>0&&entry.launcherClass!=null){
            stamp=resourceStamp(entry.launcherClass,entry.updatedAt)+":"+entry.artworkBinding()+":"+artworkEdge;
            try(java.io.DataInputStream in=readTile(entry.pkg,"icon")){
                if(stamp.equals(in.readUTF())){
                    Bitmap saved=BitmapFactory.decodeStream(in);
                    if(saved!=null){originalIcons.put(key,saved);return saved;}
                }
            }catch(java.io.IOException|RuntimeException ignored){}
        }
        if(raw==null){
            Drawable original=originalIcon(entry);
            if(original==null)stamp=null;
            if(!defaultArtwork()){
                raw=LauncherBuiltInIconStyles.wrap(config.getString("icon_pack",""),entry.pkg,original);
                LauncherIconPacks manager=iconPackManager;
                if(raw==null&&manager!=null)raw=manager.get(this,entry.pkg,entry.launcherClass,original);
                if(raw==null)raw=LauncherThemeIconGenerator.generate(this,config,entry.pkg,entry.label,original);
            }
            if(raw==null)raw=original;
        }
        if(raw==null)raw=getDrawable(android.R.drawable.sym_def_app_icon);
        if(raw==null)return null;
        int edge=artworkEdge;
        int w=raw.getIntrinsicWidth(),h=raw.getIntrinsicHeight();
        if(w<=0||h<=0){w=edge;h=edge;}
        float scale=Math.min(edge/(float)w,edge/(float)h);
        int width=Math.max(1,Math.round(w*scale)),height=Math.max(1,Math.round(h*scale));
        Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        try{raw.setBounds(0,0,width,height);raw.draw(new Canvas(image));}
        catch(RuntimeException badArtwork){
            stamp=null;
            Drawable fallback=getDrawable(android.R.drawable.sym_def_app_icon);
            if(fallback==null)return null;
            fallback.setBounds(0,0,width,height);fallback.draw(new Canvas(image));
        }
        if(stamp!=null)writeTile(entry.pkg,"icon",stamp,null,image);
        originalIcons.put(key,image);
        return image;
    }
    private Bitmap decodeLogo(int resource,int maxDecodeEdge){
        BitmapFactory.Options bounds=new BitmapFactory.Options();
        bounds.inJustDecodeBounds=true;
        BitmapFactory.decodeResource(getResources(),resource,bounds);
        BitmapFactory.Options options=new BitmapFactory.Options();
        options.inPreferredConfig=Bitmap.Config.RGB_565;
        options.inScaled=false;
        int edge=Math.max(bounds.outWidth,bounds.outHeight);
        options.inSampleSize=1;
        while(edge/options.inSampleSize>maxDecodeEdge)options.inSampleSize*=2;
        return BitmapFactory.decodeResource(getResources(),resource,options);
    }
    private Bitmap sampledLogo(int resource,int maxEdge){
        Bitmap image=decodeLogo(resource,maxEdge);
        if(image==null)return null;
        int actual=Math.max(image.getWidth(),image.getHeight());
        if(actual<=maxEdge)return image;
        Bitmap sized=Bitmap.createScaledBitmap(image,Math.max(1,image.getWidth()*maxEdge/actual),
            Math.max(1,image.getHeight()*maxEdge/actual),true);
        if(sized!=image)image.recycle();
        return sized;
    }
    private Bitmap previewLogo(int resource,int maxEdge){
        if(resource==0)return null;
        String key=resource+":"+maxEdge;
        Bitmap cached=logoPreviews.get(key);
        if(cached!=null)return cached;
        Bitmap image=sampledLogo(resource,maxEdge);
        if(image!=null)logoPreviews.put(key,image);
        return image;
    }
    private void trimArtwork(){
        logoPreviews.evictAll();
        warmedArtworkSignature="";
        if(originalIcons!=null)originalIcons.evictAll();
        if(iconPackManager!=null)iconPackManager.trimIcons();
        LauncherThemeIconGenerator.clearArtworkCache();
        LauncherIconOverrides.clearCache();
    }
    private CheckBox automaticThemeIconsCheck;

    static final class LaunchEntry {
        final String label, pkg, launcherClass;
        final Drawable icon;
        long installedAt,updatedAt;
        int iconResource,applicationIconResource;
        boolean sameCatalogEntry(LaunchEntry b){
            return pkg.equals(b.pkg)&&label.equals(b.label)&&java.util.Objects.equals(launcherClass,b.launcherClass)
                &&installedAt==b.installedAt&&updatedAt==b.updatedAt&&iconResource==b.iconResource&&applicationIconResource==b.applicationIconResource;
        }
        String artworkBinding(){return pkg+":"+updatedAt+":"+iconResource+":"+applicationIconResource;}
        final boolean placeholder;
        LaunchEntry(String label,String pkg,Drawable icon) {
            this(label,pkg,icon,false,null);
        }
        LaunchEntry(String label,String pkg,Drawable icon,String launcherClass){
            this(label,pkg,icon,false,launcherClass);
        }
        LaunchEntry(String label,String pkg,Drawable icon,boolean placeholder) {
            this(label,pkg,icon,placeholder,null);
        }
        LaunchEntry(String label,String pkg,Drawable icon,boolean placeholder,
                    String launcherClass) {
            this.label=label;this.pkg=pkg;this.icon=icon;
            this.placeholder=placeholder;this.launcherClass=launcherClass;
        }
    }

    @Override protected void attachBaseContext(Context base) {
        String language=base.getSharedPreferences("ui",MODE_PRIVATE).getString("language","");
        if (!"el".equals(language) && !"en".equals(language)) {
            super.attachBaseContext(base);
            return;
        }
        Configuration c=new Configuration(base.getResources().getConfiguration());
        c.setLocale(new Locale(language));
        super.attachBaseContext(base.createConfigurationContext(c));
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        android.util.Log.i("DedSecLifecycle","HOME created; restored="+(saved!=null));
        config=getSharedPreferences(PREF, MODE_PRIVATE);
        if(new java.io.File(getFilesDir(),".built-in-restore.pending").exists()){
            try{
                BuiltInDataBackup.recover(getFilesDir(),config.getString(BuiltInDataBackup.COMMIT_KEY,""));
            }catch(java.io.IOException|RuntimeException failure){
                android.util.Log.e("DedSecRestore","Interrupted restore needs recovery",failure);
                android.widget.Toast.makeText(this,"Recovery pending. Keep the backup and restart HOME.",android.widget.Toast.LENGTH_LONG).show();
            }
        }
        boolean restoringDisplay=applyDisplayRestore();
        android.app.ActivityManager am=(android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE);
        android.app.ActivityManager.MemoryInfo memory=new android.app.ActivityManager.MemoryInfo();
        if(am!=null)am.getMemoryInfo(memory);
        memoryConstrained=am!=null&&(am.isLowRamDevice()||memory.totalMem<5L*1024*1024*1024);
        artworkBudget=iconBudgetForProfile();
        artworkEdge=memoryConstrained?LOW_RAM_ICON_EDGE:96;
        originalIcons=new android.util.LruCache<String,Bitmap>(artworkBudget){
            @Override protected int sizeOf(String key,Bitmap icon){return icon.getAllocationByteCount();}
        };
        iconLoader.allowCoreThreadTimeOut(true);
        // Never restore the older continuous wake-listening preference.
        config.edit().remove("fk_wake_enabled").apply();
        languageRequired=!LauncherLanguage.chosen(this);
        if(languageRequired){showInitialLanguage();return;}
        if(!config.getBoolean("home_refresh_v334",false)){config.edit().putBoolean("home_refresh_v334",true).putBoolean("show_clock",false).putBoolean("show_search",false).putBoolean("drawer",true).putString("icon_pack","").putBoolean(LauncherThemeIconGenerator.ENABLED,false).apply();}
        fkWake=new FKWakeSession(this,this::refreshFkWakeButton);
        columns=clamp(config.getInt("columns",4),3,7);
        rows=clamp(config.getInt("rows",5),3,8);
        labelSize=clamp(config.getInt("text",12),10,20);
        drawerMode=config.getBoolean("drawer",true);
        wallpaper=clamp(config.getInt("wallpaper",0),0,5);
        iconSize=clamp(config.getInt("icon_size",54),32,76);
        gridGap=clamp(config.getInt("grid_gap",8),2,16);
        drawerColumns=clamp(config.getInt("drawer_columns",columns),3,7);
        drawerIconSize=clamp(config.getInt("drawer_icon_size",54),32,76);
        drawerLabelSize=clamp(config.getInt("drawer_label_size",12),10,20);
        drawerLabelsVisible=config.getBoolean("drawer_labels",true);
        dockPage=Math.max(0,config.getInt("dock_page",0));
        dockIconSize=clamp(config.getInt("dock_icon_size",42),28,56);
        dockVisible=config.getBoolean("show_dock",true);
        drawerButtonVisible=config.getBoolean("show_drawer_button",true);
        compactHome=config.getBoolean("compact_home",false);
        freeLayout=config.getBoolean("free_layout",false);
        layoutLocked=config.getBoolean("lock_layout",false);
        drawerSort=clamp(config.getInt("drawer_sort",0),0,7);
        labelTint=clamp(config.getInt("label_tint",0),0,3);
        wallpaperDim=clamp(config.getInt("wallpaper_dim",52),0,85);
        swipeDownAction=clamp(config.getInt("swipe_down_action",0),0,2);
        notificationDots=config.getBoolean("show_notification_dots",false);
        embeddedNotificationDots=config.getBoolean("show_embedded_notification_dots",true);
        themeMode=clamp(config.getInt("theme_mode",0),0,LauncherPersonalization.themeCount()-1);
        lightTheme=LauncherPersonalization.isLight(this,config);
        if(!config.getBoolean("theme_wallpaper_default_v1",false))config.edit().putBoolean("theme_wallpaper_default_v1",true).putBoolean("wallpaper_follow_theme",true).putBoolean("hardware_show_logo",true).remove("wallpaper_applied_choice").apply();
        if(config.getBoolean("wallpaper_follow_theme",true))wallpaper=lightTheme?1:0;
        accentColor=LauncherPersonalization.accent(this,config);
        backgroundColor=LauncherPersonalization.background(this,config);
        foregroundColor=LauncherPersonalization.foreground(this,config);
        hintTextColor=LauncherPersonalization.muted(this,config);
        badgeStyle=clamp(config.getInt("badge_style",0),0,1);
        widgetCornerRadius=clamp(config.getInt("widget_corner_radius",12),0,28);
        widgetsOnHome=config.getBoolean("widgets_on_home",true);
        drawerScrollMode=clamp(config.getInt("drawer_scroll_mode",0),0,1);
        if(saved!=null){pendingIconPkg=saved.getString("pending_icon_pkg");pendingWidget=saved.getInt("pending_widget",-1);
            homePage=saved.getInt("home_page",0);
            drawerSelection=saved.getString("drawer_selection","tab:0");
            pendingDrawerState=saved.getBundle("drawer_position_v1");
            pendingNativeWallpaperChoice=saved.getInt("native_wallpaper_choice",-1);
            pendingNativeWallpaperId=saved.getInt("native_wallpaper_id",-1);}
        if(config.getInt("wallpaper_scope",2)<1)config.edit().putInt("wallpaper_scope",2).remove("wallpaper_applied_choice").apply();
        if(!config.getBoolean("wallpaper_image_sync_v5",false))config.edit().putBoolean("wallpaper_image_sync_v5",true).putBoolean("wallpaper_system_sync_v4",true).putBoolean("wallpaper_system_sync_v3",true).putBoolean("wallpaper_system_sync_v2",true).remove("wallpaper_applied_choice").remove("wallpaper_system_id").remove("wallpaper_lock_id").apply();
        widgetHost=new AppWidgetHost(this,WIDGET_HOST){
            @Override protected void onProvidersChanged(){
                super.onProvidersChanged();
                if(isDestroyed()||isFinishing()||widgetList==null||widgetIds().isEmpty())return;
                if(fkWakeResumed)populateWidgets();else widgetsDeferred=true;
            }
        };
        widgetManager=AppWidgetManager.getInstance(this);
        loadIconPack(config.getString("icon_pack",""));
        labelsVisible=config.getBoolean("show_labels",true);
        clockVisible=config.getBoolean("show_clock",false);
        searchVisible=config.getBoolean("show_search",false);
        String savedHidden=config.getString("hidden","");
        if(!savedHidden.isEmpty())
            for(String pkg:savedHidden.split("\\|"))if(!pkg.isEmpty())hidden.add(pkg);
        // Never undo a user's explicit hide, removal or folder placement on upgrade.
        if(!config.getBoolean("explorer_visible_v386",false))
            config.edit().putBoolean("explorer_visible_v386",true).apply();
        String savedPins=config.getString("pinned","");
        if(!savedPins.isEmpty()) for(String p:savedPins.split("\\|")) if(!p.isEmpty()) pinned.add(p);
        reconcileBuiltInFavorites();
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        getWindow().setStatusBarColor(backgroundColor);
        getWindow().setNavigationBarColor(backgroundColor);
        if(lightTheme){
            getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
        buildHome();
        if(restoringDisplay)getWindow().getDecorView().postDelayed(()->{
            if(!isDestroyed()&&!isFinishing()&&getWindow().getDecorView().isShown())
                checkpoint("guard").edit().clear().apply();
        },5000);
        observePackages();
        refreshApps();
        processFkNavigation(getIntent());
        // First run, including the first launch after upgrading: open the
        // bilingual permission dashboard automatically. Android grants nothing
        // until the owner explicitly taps an individual permission action.
        // Sensitive SMS/Accessibility controls remain optional and protected.
        if(!getSharedPreferences("ui",MODE_PRIVATE).getBoolean("permission_review_v2_complete",false) &&
                (getIntent()==null || !getIntent().hasExtra("fk_open_embedded"))){
            config.edit().putBoolean("permission_dashboard_3_3_16_seen",true)
                .putBoolean("permissions_intro_seen",true).apply();
            getWindow().getDecorView().postDelayed(()->{
                if(!isFinishing() && !isDestroyed())
                    startActivity(localActivity("com.dedsec.applauncher.LauncherPermissionsActivity").putExtra("first_run_review",true));
            },260);
        }else if(!config.getBoolean("root_review_v386",false)
                &&com.dedsec.fileexplorer.RootEntry.suAvailable()
                &&(getIntent()==null||Intent.ACTION_MAIN.equals(getIntent().getAction()))
                &&(getIntent()==null||getIntent().getExtras()==null)){
            getWindow().getDecorView().postDelayed(()->{
                if(isFinishing()||isDestroyed()||!hasWindowFocus())return;
                config.edit().putBoolean("root_review_v386",true).apply();
                new AlertDialog.Builder(this).setTitle(greek()?"Πρόσβαση root":"Root access available")
                    .setMessage(greek()?"Εντοπίστηκε πιθανή πρόσβαση root. Θέλεις να ζητήσεις άδεια για τον Launcher μέσω Magisk;":"A superuser executable was detected. Request optional root access for DedSec Launcher through Magisk?")
                    .setNegativeButton(greek()?"Όχι τώρα":"Not now",null)
                    .setPositiveButton(greek()?"Αίτημα πρόσβασης root":"Request root access",(d,w)->com.dedsec.fileexplorer.RootEntry.request(this,greek())).show();
            },700);
        }
    }

    private void showInitialLanguage(){
        LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);page.setGravity(Gravity.CENTER);page.setPadding(dp(24),dp(24),dp(24),dp(24));page.setBackgroundColor(0xff100a1d);LauncherSafeInsets.apply(page);
        TextView title=new TextView(this);title.setText("DEDSEC LAUNCHER");title.setTextColor(0xffc99ef1);title.setTextSize(25);title.setGravity(Gravity.CENTER);page.addView(title);
        TextView prompt=new TextView(this);prompt.setText("Choose your language\nΕπίλεξε τη γλώσσα σου");prompt.setTextSize(19);prompt.setGravity(Gravity.CENTER);prompt.setTextColor(Color.WHITE);prompt.setPadding(0,dp(20),0,dp(24));page.addView(prompt);
        for(String lang:new String[]{"en","el"}){Button choice=new Button(this);choice.setAllCaps(false);choice.setText(lang.equals("en")?"English":"Ελληνικά");page.addView(choice,new LinearLayout.LayoutParams(-1,dp(60)));choice.setOnClickListener(v->{if(LauncherLanguage.save(this,lang)){startActivity(localActivity("com.dedsec.applauncher.LauncherPermissionsActivity").putExtra("first_run_review",true));}else Toast.makeText(this,"Could not save / Αποτυχία αποθήκευσης",Toast.LENGTH_LONG).show();});}
        setContentView(page);
    }
    private void processFkNavigation(Intent intent){
        if(languageRequired)return;
        if(intent==null)return;
        if(intent.getBooleanExtra("offline_check_launcher_update",false)){
            intent.removeExtra("offline_check_launcher_update");
            getWindow().getDecorView().post(()->{
                showSettings();
                LauncherUpdateManager.checkManually(this,()->{
                    if(isFinishing()||isDestroyed())return;
                    refreshUpdateSettings();
                    AlertDialog.Builder result=new AlertDialog.Builder(this).setTitle(R.string.updates_heading).setMessage(LauncherUpdateManager.describe(this));
                    if(LauncherUpdateManager.ready(this))result.setPositiveButton(R.string.updates_install,(d,w)->LauncherUpdateManager.install(this));
                    result.setNegativeButton(android.R.string.ok,null).show();
                });
            });
            return;
        }
        if(intent.getBooleanExtra("fk_launcher_settings",false)){intent.removeExtra("fk_launcher_settings");getWindow().getDecorView().post(()->showSettings());return;}
        String pkg=intent.getStringExtra("fk_open_embedded");
        if(pkg==null || DedSecCatalog.byPackage(pkg)==null)return;
        intent.removeExtra("fk_open_embedded");
        getWindow().getDecorView().post(()->openEmbedded(pkg));
    }

    private int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }
    private void updateWallpaperDim(){
        if(wallpaperScrim!=null)
            wallpaperScrim.setBackgroundColor(wallpaper>=3||(hardware()&&!config.getBoolean("hardware_show_logo",true))?Color.TRANSPARENT:Color.argb(
                (255*wallpaperDim)/100,lightTheme?255:0,lightTheme?255:0,lightTheme?255:0));
    }
    private int labelColor(){
        switch(labelTint){
            case 1:return lightTheme?0xFF6B21A8:0xFFCAAAFF;
            case 2:return lightTheme?0xFF895400:0xFFFFD88A;
            case 3:return 0xFF121015;
            default:return foregroundColor;
        }
    }
    private String[] drawerSortOptions(){
        return greek()?new String[]{"Α–Ω","Ω–Α","Αγαπημένα πρώτα","Συχνότερη χρήση","Νεότερες","Παλαιότερες","Τελευταία χρήση (Launcher)","Χειροκίνητη σειρά"}:
            new String[]{"A–Z","Z–A","Favorites First","Most Used","Newest Installed","Oldest Installed","Last Used (Launcher)","Manual order"};
    }
    private void sortDrawer(ArrayList<LaunchEntry> entries){
        Collator collator=Collator.getInstance();
        java.util.Map<String,Integer> ranks=new java.util.HashMap<>();
        if(drawerSort==7){
            for(String key:config.getString("drawer_manual_order","").split("\\|"))
                ranks.put(key,ranks.size());
        }
        Collections.sort(entries,(a,b)->{
            if(drawerSort==7){
                int order=Integer.compare(ranks.getOrDefault(a.pkg,Integer.MAX_VALUE),ranks.getOrDefault(b.pkg,Integer.MAX_VALUE));
                if(order!=0)return order;
            }
            if(drawerSort==2){
                boolean x=pinned.contains(a.pkg),y=pinned.contains(b.pkg);
                if(x!=y)return x?-1:1;
            }
            if(drawerSort==3){
                int x=config.getInt("opened_"+a.pkg,0);
                int y=config.getInt("opened_"+b.pkg,0);
                if(x!=y)return Integer.compare(y,x);
            }
            if(drawerSort==4||drawerSort==5){
                if(a.installedAt==0&&b.installedAt!=0)return 1;
                if(b.installedAt==0&&a.installedAt!=0)return -1;
                int date=Long.compare(a.installedAt,b.installedAt);
                if(date!=0)return drawerSort==4?-date:date;
            }
            if(drawerSort==6){
                int date=Long.compare(config.getLong("last_opened_"+b.pkg,0),config.getLong("last_opened_"+a.pkg,0));
                if(date!=0)return date;
            }
            int names=collator.compare(LauncherAdvanced.customLabel(this,a.pkg,a.label),
                LauncherAdvanced.customLabel(this,b.pkg,b.label));
            return drawerSort==1?-names:names;
        });
    }
    private int clamp(int n,int low,int high){return Math.max(low,Math.min(high,n));}
    private boolean greek(){return getResources().getConfiguration().getLocales().get(0).getLanguage().equals("el");}

    private TextView text(String text,int sp,boolean strong) {
        TextView v=new TextView(this);
        v.setText(text);
        v.setTextColor(foregroundColor);
        v.setTextSize(sp);
        v.setGravity(Gravity.CENTER_VERTICAL);
        if(strong)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        return v;
    }
    private boolean hardware(){return config!=null&&LauncherHardwareSkin.enabled(config);}
    private Button button(String value){
        Button b=new Button(this);
        b.setText(value);
        b.setTextColor(Color.luminance(accentColor)>0.48f?Color.BLACK:Color.WHITE);
        b.setTextSize(13);
        b.setAllCaps(false);
        if(hardware()){
            b.setBackground(LauncherHardwareSkin.plate(LauncherHardwareSkin.panel(lightTheme),LauncherHardwareSkin.line(lightTheme),false));
            b.setBackgroundTintList(null);b.setTextColor(foregroundColor);
        }else b.setBackgroundTintList(ColorStateList.valueOf(accentColor));
        return b;
    }

    private void buildHome() {
        homeTileCache.clear();geometryHandler.removeCallbacks(stableHomeGeometry);
        if(drawer!=null)drawer.dismiss();
        FrameLayout background=new FrameLayout(this);
        background.setBackgroundColor(config.getBoolean("hardware_show_logo",true)?wallpaperColor(wallpaper):backgroundColor);
        wallpaperPreview=new ImageView(this);
        if(!useSystemWallpaperSurface()&&(!hardware()||config.getBoolean("hardware_show_logo",true))&&wallpaperResource(wallpaper)!=0)
            wallpaperPreview.setImageBitmap(previewLogo(wallpaperResource(wallpaper),memoryConstrained?320:640));
        wallpaperPreview.setScaleType(wallpaperScale());
        if(hardware()&&!config.getBoolean("hardware_show_logo",true))wallpaperPreview.setVisibility(View.INVISIBLE);
        background.addView(wallpaperPreview,new FrameLayout.LayoutParams(-1,-1));
        updateHomeWallpaperSurface();
        View scrim=new View(this);
        wallpaperScrim=scrim;
        updateWallpaperDim();
        background.addView(scrim,new FrameLayout.LayoutParams(-1,-1));

        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        // Take initial HOME focus before the EditText is added: otherwise
        // Android 8 can open the keyboard on launch and cover the dock.
        root.setFocusableInTouchMode(true);
        root.setOrientation(LinearLayout.VERTICAL);
        final int margin=dp(clamp(config.getInt("home_outer_margin",14),0,28));
        final int vertical=dp(clamp(config.getInt("home_vertical_margin",14),0,28));
        root.setPadding(margin,vertical,margin,vertical);
        if(Build.VERSION.SDK_INT>=35)root.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets safe=insets.getInsets(android.view.WindowInsets.Type.systemBars());
            v.setPadding(margin+safe.left,vertical+safe.top,margin+safe.right,vertical+safe.bottom);
            return insets;
        });
        background.addView(root,new FrameLayout.LayoutParams(-1,-1));

        TextClock clock=new TextClock(this);
        int clockMode=clamp(config.getInt("clock_mode",0),0,3);
        clock.setFormat24Hour(clockMode==1?"h:mm a":clockMode==3?"HH:mm:ss":"HH:mm");
        clock.setFormat12Hour(clockMode==1?"h:mm a":clockMode==2?"HH:mm":clockMode==3?"h:mm:ss":"h:mm");
        clock.setAutoSizeTextTypeUniformWithConfiguration(16,compactHome?34:44,2,android.util.TypedValue.COMPLEX_UNIT_SP);
        clock.setSingleLine(true);
        clock.setTextColor(foregroundColor);
        clock.setMaxLines(1);
        clock.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        int dashboardStyle=clamp(config.getInt("dashboard_style",1),0,3);
        LinearLayout clockPanel=new LinearLayout(this);
        final int dashboardWidth=clamp(config.getInt("dashboard_width_percent",100),60,100);
        final int telemetryHeight=clamp(config.getInt("dashboard_telemetry_height",config.getBoolean("dashboard_extended",false)?205:125),84,240);
        final int butterflyHeight=clamp(config.getInt("butterfly_height",87),32,120);
        clockPanel.setOrientation(LinearLayout.VERTICAL);
        if(dashboardStyle!=0){
            clockPanel.setPadding(dp(14),dp(6),dp(14),dp(8));
            int ink=dashboardStyle==2?0xFF80E8B4:dashboardStyle==3?0xFFFFBC67:accentColor;
            GradientDrawable plate=new GradientDrawable();
            plate.setColor(Color.argb(clamp(config.getInt("dashboard_opacity",85),30,100)*255/100,10,17,23));
            plate.setCornerRadius(dp(dashboardStyle==2?4:12));plate.setStroke(dp(1),ink);
            if(hardware()){
                ink=LauncherHardwareSkin.line(lightTheme);
                clockPanel.setBackground(LauncherHardwareSkin.plate(LauncherHardwareSkin.frame(lightTheme),ink,true));
            }else clockPanel.setBackground(plate);
            clock.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);
            clock.setTextColor(hardware()?foregroundColor:ink);
            if(config.getBoolean("dashboard_status",true)){
                TextView brand=text("DedSec Project",hardware()?21:18,true);
                brand.setTypeface(Typeface.DEFAULT,Typeface.BOLD);brand.setTextColor(foregroundColor);brand.setGravity(Gravity.CENTER_VERTICAL|Gravity.LEFT);
                LinearLayout brandRow=new LinearLayout(this);brandRow.setGravity(Gravity.CENTER);brandRow.setOrientation(LinearLayout.HORIZONTAL);
                ImageView logo=new ImageView(this);
                logo.setImageBitmap(previewLogo(lightTheme?R.drawable.dedsec_wall_light:R.drawable.dedsec_wall_dark,Math.min(192,dp(35)*2)));
                logo.setScaleType(ImageView.ScaleType.FIT_CENTER);logo.setContentDescription("DedSec Project");
                logo.setOutlineProvider(new android.view.ViewOutlineProvider(){@Override public void getOutline(View v,android.graphics.Outline o){o.setOval(0,0,v.getWidth(),v.getHeight());}});logo.setClipToOutline(true);
                LinearLayout.LayoutParams logoParams=new LinearLayout.LayoutParams(dp(35),dp(35));logoParams.rightMargin=dp(8);brandRow.addView(logo,logoParams);
                brand.setSingleLine(true);brand.setEllipsize(TextUtils.TruncateAt.END);if(android.os.Build.VERSION.SDK_INT>=26)brand.setAutoSizeTextTypeUniformWithConfiguration(14,21,1,android.util.TypedValue.COMPLEX_UNIT_SP);
                brandRow.addView(brand,new LinearLayout.LayoutParams(0,dp(36),1));
                TextView stripes=text(" ▰▰▰",18,true);stripes.setTextColor(ink);brandRow.addView(stripes,new LinearLayout.LayoutParams(-2,dp(36)));stripes.setGravity(Gravity.CENTER_VERTICAL);

                TextView gear=text("⚙",25,true);
                gear.setGravity(Gravity.CENTER);gear.setTextColor(ink);
                gear.setContentDescription(getString(R.string.launcher_settings));
                gear.setOnClickListener(v->showSettings());
                brandRow.addView(gear,new LinearLayout.LayoutParams(dp(46),dp(40)));
                clockPanel.addView(brandRow,new LinearLayout.LayoutParams(-1,dp(40)));
                LauncherStatusStrip telemetry=new LauncherStatusStrip(this,ink);
                telemetry.setOnClickListener(v->startModule(localActivity("com.dedsec.applauncher.PhoneSpecsActivity")));
                clockPanel.addView(telemetry,new LinearLayout.LayoutParams(-1,dp(telemetryHeight)));
                telemetry.setOnLongClickListener(v->{showDashboardResize();return true;});
                brandRow.setOnLongClickListener(v->{showDashboardResize();return true;});
                brand.setOnLongClickListener(v->{showDashboardResize();return true;});
                stripes.setContentDescription(greek()?"Αλλαγή μεγέθους πληροφοριών συστήματος":"Resize system information");
                stripes.setOnClickListener(v->showDashboardResize());
                stripes.setOnTouchListener(new View.OnTouchListener(){
                    float startX,startY;
                    int width,height;
                    boolean moved;
                    public boolean onTouch(View v,MotionEvent event){
                        if(layoutLocked)return false;
                        switch(event.getActionMasked()){
                            case MotionEvent.ACTION_DOWN:
                                startX=event.getRawX();startY=event.getRawY();moved=false;
                                width=dashboardWidth;height=telemetryHeight;
                                v.getParent().requestDisallowInterceptTouchEvent(true);return true;
                            case MotionEvent.ACTION_MOVE:
                                float dx=event.getRawX()-startX,dy=event.getRawY()-startY;
                                if(!moved&&Math.hypot(dx,dy)<dp(6))return true;
                                moved=true;
                                width=clamp(dashboardWidth+Math.round(200*dx/Math.max(1,root.getWidth())),60,100);
                                height=clamp(telemetryHeight+Math.round(dy/getResources().getDisplayMetrics().density),84,240);
                                telemetry.getLayoutParams().height=dp(height);telemetry.requestLayout();
                                clockPanel.setScaleX(width/(float)dashboardWidth);
                                return true;
                            case MotionEvent.ACTION_UP:
                            case MotionEvent.ACTION_CANCEL:
                                v.getParent().requestDisallowInterceptTouchEvent(false);
                                clockPanel.setScaleX(1);
                                if(event.getActionMasked()==MotionEvent.ACTION_UP){
                                    if(!moved){v.performClick();return true;}
                                    config.edit().putInt("dashboard_width_percent",width).putInt("dashboard_telemetry_height",height).apply();
                                }
                                v.post(()->{buildHome();showHomeApps();});return true;
                        }
                        return true;
                    }
                });
            }
        }
        if(config.getBoolean("dashboard_butterfly",true)){
            ButterflyWidget butterfly=new ButterflyWidget(this,accentColor,
                config.getBoolean("performance_mode",memoryConstrained),
                config.getBoolean("continuous_butterfly_animation",false));
            clockPanel.addView(butterfly,new LinearLayout.LayoutParams(-1,dp(butterflyHeight)));
            butterfly.setOnLongClickListener(v->{showDashboardResize();return true;});
        }
        LinearLayout.LayoutParams dashboardParams=new LinearLayout.LayoutParams(-1,-2);
        dashboardParams.gravity=Gravity.CENTER_HORIZONTAL;
        if(!config.getBoolean("dashboard_bottom",false))root.addView(clockPanel,dashboardParams);
        clockPanel.setOnLongClickListener(v->{showDashboardResize();return true;});
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int available=r-l-root.getPaddingLeft()-root.getPaddingRight();
            int width=dashboardWidth==100?-1:Math.max(dp(120),available*dashboardWidth/100);
            if(available>0&&dashboardParams.width!=width){dashboardParams.width=width;clockPanel.setLayoutParams(dashboardParams);}
        });
        clockPanel.addView(clock,new LinearLayout.LayoutParams(-1,dp(compactHome?46:57)));
        clock.setGravity(Gravity.CENTER);
        clockView=clock;
        clockView.setVisibility(clockVisible?View.VISIBLE:View.GONE);
        TextClock date=new TextClock(this);
        int dateMode=clamp(config.getInt("date_mode",0),0,3);
        String pattern=new String[]{"EEEE, d MMMM","EEE, d MMM","yyyy-MM-dd","EEEE, d MMMM"}[dateMode];
        date.setFormat24Hour(pattern);
        date.setFormat12Hour(pattern);
        date.setTextColor(hintTextColor);
        date.setTextSize(15);
        if(dashboardStyle!=0){date.setTypeface(Typeface.MONOSPACE);date.setTextColor(hardware()?hintTextColor:0xFFCDDCE4);}
        clockPanel.addView(date,new LinearLayout.LayoutParams(-1,dp(compactHome?24:27)));
        dateView=date;
        dateView.setVisibility(clockVisible&&dateMode!=3?View.VISIBLE:View.GONE);
        date.setGravity(Gravity.CENTER);

        // No persistent shortcuts bar: empty-space long press opens the edit menu.
        fkWakeButton=button("FK ●");
        fkWakeButton.setTextSize(12);
        fkWakeButton.setOnClickListener(v->{if(fkWake!=null&&fkWake.active())fkWake.stop();else configureFkWake();});
        root.addView(fkWakeButton,new LinearLayout.LayoutParams(-1,dp(36)));
        refreshFkWakeButton();

        widgetStrip=new HorizontalScrollView(this);
        widgetStrip.setHorizontalScrollBarEnabled(false);
        widgetList=new LinearLayout(this);
        widgetList.setOrientation(LinearLayout.HORIZONTAL);
        widgetList.setGravity(Gravity.CENTER_VERTICAL);
        widgetStrip.addView(widgetList);
        root.addView(widgetStrip,new LinearLayout.LayoutParams(-1,dp(172)));
        if(!widgetsOnHome)populateWidgets();
        else widgetStrip.setVisibility(View.GONE);

        search=new EditText(this);
        search.setSingleLine(true);
        search.setTextColor(foregroundColor);
        search.setHintTextColor(hintTextColor);
        search.setTextSize(16);
        search.setHint(R.string.search);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v,action,event)->{
            if(action!=android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH&&(event==null||event.getKeyCode()!=android.view.KeyEvent.KEYCODE_ENTER||event.getAction()!=android.view.KeyEvent.ACTION_DOWN))return false;
            String raw=search.getText().toString();if(FKLocalIntents.wakeCommand(raw)==null)return false;
            Intent i=localActivity("com.dedsec.applauncher.FKAssistantActivity");i.putExtra("fk_typed_prompt",raw);search.setText("");startActivity(i);return true;
        });
        search.setBackgroundTintList(ColorStateList.valueOf(accentColor));
        LinearLayout.LayoutParams searchParams=new LinearLayout.LayoutParams(-1,dp(56));
        root.addView(search,searchParams);
        search.setVisibility(searchVisible?View.VISIBLE:View.GONE);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s,int st,int c,int a){}
            @Override public void onTextChanged(CharSequence s,int st,int before,int count){searchRenderHandler.removeCallbacks(renderSearchResults);homeSearchPending=true;searchRenderHandler.postDelayed(renderSearchResults,100); }
            @Override public void afterTextChanged(Editable e){}
        });

        LinearLayout head=new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        modeText=text(getString(drawerMode?R.string.pinned_apps:R.string.all_apps),16,true);
        head.addView(modeText,new LinearLayout.LayoutParams(0,dp(43),1));
        count=text("",12,false);
        count.setTextColor(hintTextColor);
        head.addView(count);
        head.setVisibility(compactHome?View.GONE:View.VISIBLE);
        root.addView(head);
        if(dashboardStyle!=0){modeText.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);modeText.setTextSize(13);}

        homeCellHeight=0;
        homeGrid=new GridView(this){
            @Override public boolean onInterceptTouchEvent(MotionEvent event){
                if(!homeCanScroll()&&event.getActionMasked()==MotionEvent.ACTION_MOVE)return false;
                return super.onInterceptTouchEvent(event);
            }
            @Override public boolean onTouchEvent(MotionEvent event){
                if(!homeCanScroll()&&event.getActionMasked()==MotionEvent.ACTION_MOVE)return true;
                return super.onTouchEvent(event);
            }
        };
        homeGrid.setNumColumns(columns);
        homeGrid.setHorizontalSpacing(dp(gridGap));
        homeGrid.setVerticalSpacing(dp(gridGap));
        homeGrid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        homeGrid.setSelector(android.R.color.transparent);
        homeGrid.setClipToPadding(false);
        homeGrid.setScrollingCacheEnabled(false);
        homeGrid.setSmoothScrollbarEnabled(true);
        homeGrid.setOverScrollMode(View.OVER_SCROLL_NEVER);
        homeGrid.setVerticalScrollBarEnabled(false);
        int side=dp(clamp(config.getInt("home_side_padding",6),0,24));
        homeGrid.setPadding(side,0,side,dp(3));
        gridAdapter=new BaseAdapter(){
            @Override public int getCount(){return visible.size();}
            @Override public Object getItem(int position){return visible.get(position);}
            @Override public long getItemId(int position){return position;}
            @Override public View getView(int position,View old,ViewGroup parent){
                LaunchEntry entry=visible.get(position);
                String binding=homeRenderVersion+":"+position+":"+entry.artworkBinding();
                if(old!=null&&binding.equals(old.getTag()))return old;
                View cached=homeTileCache.get(binding);
                if(cached!=null&&cached.getParent()==null)return cached;
                View result=tile(entry,false,position);
                result.setTag(binding);homeTileCache.put(binding,result);
                return result;
            }
        };
        homeGrid.setAdapter(gridAdapter);
        homeGrid.setOnItemClickListener((p,v,index,id)->{
            if(homeSearchPending||index<0||index>=visible.size())return;
            if(!visible.get(index).placeholder)open(visible.get(index));
        });
        homeGrid.setOnItemLongClickListener((p,v,index,id)->{
            if(homeSearchPending||index<0||index>=visible.size())return true;
            if(!visible.get(index).placeholder)showIconHoldMenu(visible.get(index));
            else if(!emptyHoldTriggered){homeEditHandler.removeCallbacks(homeEditHold);emptyHold=false;showHomeEditMenu();}
            return true;
        });
        homeWorkspaceFrame=new FrameLayout(this);
        homeWorkspaceFrame.addView(homeGrid,new FrameLayout.LayoutParams(-1,-1));
        homeWidgetLayer=new FrameLayout(this);
        homeWidgetLayer.setClipChildren(false);
        homeWorkspaceFrame.addView(homeWidgetLayer,new FrameLayout.LayoutParams(-1,-1));
        homeWorkspaceFrame.addOnLayoutChangeListener((v,left,top,right,bottom,
            oldLeft,oldTop,oldRight,oldBottom)->{
            if(widgetsOnHome && (right-left!=oldRight-oldLeft ||
                bottom-top!=oldBottom-oldTop))populateWidgets();
            if(right-left!=oldRight-oldLeft||bottom-top!=oldBottom-oldTop)
                scheduleHomeGeometry();
        });
        homeWorkspaceFrame.setOnDragListener((target,event)->{
            if(!widgetsOnHome || !(event.getLocalState() instanceof Integer))
                return false;
            if(event.getAction()==DragEvent.ACTION_DRAG_STARTED)return true;
            if(event.getAction()==DragEvent.ACTION_DROP){
                if(homeWorkspaceFrame.getWidth()<=0||homeWorkspaceFrame.getHeight()<=0)
                    return false;
                int x=clamp((int)(event.getX()/(homeWorkspaceFrame.getWidth()/
                    (float)(columns*2))),0,columns*2-1);
                int y=clamp((int)(event.getY()/(homeWorkspaceFrame.getHeight()/
                    (float)(rows*2))),0,rows*2-1);
                LauncherWidgetGrid.move(this,(Integer)event.getLocalState(),x,y,
                    columns,rows);
                populateWidgets();
                return true;
            }
            return true;
        });
        root.addView(homeWorkspaceFrame,new LinearLayout.LayoutParams(-1,0,1));
        if(config.getBoolean("dashboard_bottom",false))root.addView(clockPanel,dashboardParams);
        pageStatus=text("",12,false);
        pageStatus.setTextColor(hintTextColor);
        pageStatus.setGravity(Gravity.CENTER);
        root.addView(pageStatus,new LinearLayout.LayoutParams(-1,dp(24)));
        pageStatus.setVisibility(config.getBoolean("show_page_indicator",true)?
            View.VISIBLE:View.GONE);

        placementBar=new LinearLayout(this);
        placementBar.setOrientation(LinearLayout.VERTICAL);
        placementBar.setVisibility(View.GONE);
        placementTitle=text("",12,true);
        placementTitle.setGravity(Gravity.CENTER);
        placementBar.addView(placementTitle,new LinearLayout.LayoutParams(-1,dp(30)));
        LinearLayout placementControls=new LinearLayout(this);
        Button previous=button(greek()?"‹ Σελίδα":"‹ Page");
        Button next=button(greek()?"Σελίδα ›":"Page ›");
        Button cancel=button(greek()?"Ακύρωση":"Cancel");
        previous.setOnClickListener(v->placementPage(-1));
        next.setOnClickListener(v->placementPage(1));
        cancel.setOnClickListener(v->cancelPlacement());
        for(Button control:new Button[]{previous,next,cancel})placementControls.addView(control,new LinearLayout.LayoutParams(0,dp(44),1));
        placementBar.addView(placementControls);
        root.addView(placementBar,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout dock=new LinearLayout(this);
        dock.setGravity(Gravity.CENTER);
        dockContent=dock;
        dockView=dock;
        int dockOpacity=clamp(config.getInt("dock_bg_opacity",0),0,95);
        if(dashboardStyle!=0 && dockOpacity==0 && !hardware())dockOpacity=65;
        if(dockOpacity>0){
            GradientDrawable dockPlate=new GradientDrawable();
            dockPlate.setColor(Color.argb(Math.round(dockOpacity*255f/100f),
                Color.red(backgroundColor),Color.green(backgroundColor),
                Color.blue(backgroundColor)));
            dockPlate.setCornerRadius(dp(17));
            dock.setBackground(hardware()?null:dockPlate);
        }
        dock.setVisibility(dockVisible?View.VISIBLE:View.GONE);
        root.addView(dock,new LinearLayout.LayoutParams(-1,
            dp(clamp(config.getInt("dock_height",58),48,90))));
        renderDock();
        getWindow().setSoftInputMode(
            android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        setContentView(background);
        root.requestFocus();
    }

    private View builtInIcon(DedSecCatalog.Item item,int iconSizeDp){
        LaunchEntry app=installedByPackage.get("embedded:"+item.packageName);
        if(app!=null)return folderMemberArtwork(app);
        return new DedSecIconView(this,item.iconId,LauncherHardwareSkin.LAVENDER,
            hardware(),false,config.getBoolean("hardware_tile_frames",true));
    }

    private View tile(LaunchEntry entry,boolean isDrawer){
        return tile(entry,isDrawer,-1);
    }

    private void acceptHomeDrop(View target,int localSlot){
        if(localSlot<0 || !freeLayout || layoutLocked)return;
        target.setOnDragListener((view,drag)->{
            switch(drag.getAction()){
                case DragEvent.ACTION_DRAG_STARTED:
                    return drag.getLocalState() instanceof String;
                case DragEvent.ACTION_DRAG_ENTERED:
                    view.setAlpha(0.62f);return true;
                case DragEvent.ACTION_DRAG_EXITED:
                case DragEvent.ACTION_DRAG_ENDED:
                    view.setAlpha(1f);return true;
                case DragEvent.ACTION_DROP:
                    Object source=drag.getLocalState();
                    if(!(source instanceof String))return false;
                    boolean present=false;
                    for(LaunchEntry item:allHome)
                        if(item.pkg.equals(source)){present=true;break;}
                    if(!present)return false;
                    config.edit().putBoolean("manual_positions_v134",true).apply();
                    LauncherWorkspace.move(config,allHome,(String)source,
                        homePage*Math.max(1,columns*rows)+localSlot);
                    view.setAlpha(1f);
                    showHomeApps();
                    return true;
                default:return true;
            }
        });
    }

    private View tile(LaunchEntry entry,boolean isDrawer,int localSlot){
        if(android.util.Log.isLoggable("DedSecIconBind",android.util.Log.DEBUG))android.util.Log.d("DedSecIconBind",(isDrawer?"Drawer ":"Home ")+entry.pkg);
        LinearLayout tile=new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        int labelLines=clamp(config.getInt(isDrawer?"drawer_label_lines":"home_label_lines",2),1,3);
        int labelSp=isDrawer?drawerLabelSize:labelSize;
        boolean showLabels=isDrawer?drawerLabelsVisible:labelsVisible;
        int cellColumns=isDrawer?drawerColumns:columns;
        int gap=isDrawer?clamp(config.getInt("drawer_gap",8),0,24):gridGap;
        int available=getResources().getDisplayMetrics().widthPixels-dp(28+(isDrawer?0:clamp(config.getInt("home_side_padding",6),0,24)*2))-dp(gap)*(cellColumns-1);
        int cellWidth=Math.max(dp(36),available/cellColumns);
        if(!isDrawer && homeGrid!=null && homeGrid.getColumnWidth()>0)cellWidth=homeGrid.getColumnWidth();
        boolean square=hardware();
        int cellGap=dp(clamp(config.getInt("icon_label_gap",3),0,12));
        int labelHeight=showLabels?(int)Math.ceil(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,labelSp,getResources().getDisplayMetrics())*1.15f*labelLines)+dp(2):0;
        int padding=dp(6);
        int iconBudget=square?cellWidth-labelHeight-cellGap-padding:cellWidth-dp(8);
        if(square&&showLabels){labelHeight=Math.min(labelHeight,dp(labelLines==1?14:25));iconBudget=cellWidth-labelHeight-cellGap-padding;}
        int iconDp=clamp(Math.min(dp(isDrawer?drawerIconSize:iconSize),Math.min(iconBudget,Math.round(cellWidth*.70f))),dp(14),dp(76));
        int tileHeight=square?cellWidth:iconDp+labelHeight+cellGap+padding;
        if(!isDrawer&&homeCellHeight>0){
            tileHeight=movingApp!=null?homeCellHeight:Math.min(tileHeight,homeCellHeight);
            labelHeight=showLabels?Math.min(labelHeight,Math.max(dp(10),tileHeight/3)):0;
            iconDp=Math.max(dp(10),Math.min(iconDp,tileHeight-labelHeight-cellGap-dp(6)));
        }
        tile.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1,tileHeight));
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(dp(3),dp(3),dp(3),dp(3));
        if(entry.placeholder){
            // Empty workspace positions remain available for drops, without visible plus symbols.
            if(movingApp!=null&&!isDrawer){GradientDrawable target=new GradientDrawable();target.setColor(Color.TRANSPARENT);target.setCornerRadius(dp(5));target.setStroke(dp(1),hintTextColor,dp(3),dp(3));tile.setBackground(target);}
            tile.setContentDescription(getString(R.string.empty_workspace_slot));
            acceptHomeDrop(tile,localSlot);
            return tile;
        }
        if(!entry.pkg.startsWith("folder:")&&hardware()&&config.getBoolean("hardware_tile_frames",true))
            tile.setBackground(LauncherHardwareSkin.plate(LauncherHardwareSkin.panel(lightTheme),LauncherHardwareSkin.line(lightTheme),false));
        View artwork=folderMemberArtwork(entry);
        tile.addView(iconWithBadge(artwork,entry.pkg,iconDp),
            new LinearLayout.LayoutParams(iconDp,iconDp));
        tile.setContentDescription(LauncherAdvanced.customLabel(this,entry.pkg,entry.label));
        if(showLabels){
            TextView title=text(LauncherAdvanced.customLabel(this,entry.pkg,entry.label),
                isDrawer?drawerLabelSize:labelSize,true);
            title.setGravity(Gravity.CENTER);
            if(square)title.setText(title.getText().toString().replace("-", "\u2011"));
            title.setTextColor(labelColor());
            title.setMaxLines(labelLines);
            title.setIncludeFontPadding(false);
            if(square)title.setAutoSizeTextTypeUniformWithConfiguration(8,Math.min(12,Math.max(9,labelSp)),1,android.util.TypedValue.COMPLEX_UNIT_SP);
            title.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
            title.setEllipsize(TextUtils.TruncateAt.END);
            if(config.getBoolean("icon_label_shadows",false) &&
                    !config.getBoolean("performance_mode",memoryConstrained))
                title.setShadowLayer(lightTheme?0f:3f,0,1,0xFF000000);
            LinearLayout.LayoutParams labelParams=new LinearLayout.LayoutParams(-1,labelHeight);
            labelParams.topMargin=cellGap;
            tile.addView(title,labelParams);
        }
        if(!isDrawer){
            if(movingApp!=null&&movingApp.pkg.equals(entry.pkg))tile.setAlpha(.45f);
            tile.setOnClickListener(v->{if(tileReady(v,false))open(entry);});
            tile.setOnLongClickListener(v->{if(tileReady(v,false))showIconHoldMenu(entry);return true;});
            if(!entry.pkg.startsWith("result:"))bindTileGesture(tile,entry,false);
            if(freeLayout&&!layoutLocked&&drawerMode&&search!=null&&search.length()==0)acceptHomeDrop(tile,localSlot);
        }else{
            FrameLayout hitTarget=new FrameLayout(this);
            hitTarget.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1,tileHeight));
            hitTarget.addView(tile,new FrameLayout.LayoutParams(-1,-1));
            tile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            Button openTile=new Button(this);
            openTile.setAllCaps(false);
            openTile.setText("");
            openTile.setContentDescription(LauncherAdvanced.customLabel(this,entry.pkg,entry.label));
            openTile.setBackgroundColor(Color.TRANSPARENT);
            openTile.setPadding(0,0,0,0);
            openTile.setOnClickListener(v->{if(tileReady(v,true))open(entry);});
            openTile.setOnLongClickListener(v->{if(tileReady(v,true))showIconHoldMenu(entry);return true;});
            if(!entry.pkg.startsWith("result:"))bindTileGesture(openTile,entry,true);
            hitTarget.addView(openTile,new FrameLayout.LayoutParams(-1,-1));
            return hitTarget;
        }
        return tile;
    }

    private void showIconHoldMenu(LaunchEntry app){
        if(movingApp!=null||app.placeholder)return;
        if(app.pkg.startsWith("result:")){return;}
        if(app.pkg.startsWith("folder:")){
            String[] choices={greek()?"Μετακίνηση":"Move",greek()?"Όλες οι επιλογές":"All Options"};
            new AlertDialog.Builder(this).setTitle(app.label).setItems(choices,(d,index)->{
                if(index==0)startPlacement(app);else contextMenu(app);
            }).setNegativeButton(android.R.string.cancel,null).show();
            return;
        }
        String[] choices=greek()?new String[]{"Μετακίνηση","Πληροφορίες εφαρμογής","Απεγκατάσταση","Όλες οι επιλογές"}:
            new String[]{"Move","App Info","Uninstall","All Options"};
        new AlertDialog.Builder(this).setTitle(app.label).setItems(choices,(d,index)->{
            switch(index){
                case 0:startPlacement(app);break;
                case 1:quickAppInfo(app);break;
                case 2:quickUninstall(app);break;
                case 3:contextMenu(app);break;
            }
        }).setNegativeButton(android.R.string.cancel,null).show();
    }
    private void quickAppInfo(LaunchEntry app){
        if(app.pkg.startsWith("embedded:")){
            DedSecCatalog.Item item=DedSecCatalog.byPackage(app.pkg.substring(9));
            if(app.pkg.startsWith("embedded:bundle.")){
                String pkg=app.pkg.substring("embedded:bundle.".length());
                try{getPackageManager().getApplicationInfo(pkg,0);openSystemAppInfo(pkg);return;}
                catch(PackageManager.NameNotFoundException missing){
                    RepositoryApp optional=RepositoryApp.tile(app.pkg);
                    AlertDialog.Builder preview=new AlertDialog.Builder(this).setTitle(app.label)
                        .setMessage(pkg+"\n"+(greek()?"Δεν έχει εγκατασταθεί":"Not installed"))
                        .setPositiveButton(android.R.string.ok,null);
                    if(optional!=null)preview.setView(appComparison(optional));
                    preview.show();return;
                }
            }
            if(item==null){openSystemAppInfo(getPackageName());return;}
            String detail=item.detail(greek())+"\n\n"+item.packageName+"\n"+
                (greek()?"Ενσωματωμένη εφαρμογή · χρησιμοποιεί το πακέτο και τις άδειες του Launcher.":"Built-in app · shares the Launcher package and permissions.");
            new AlertDialog.Builder(this).setTitle(app.label).setMessage(detail)
                .setPositiveButton(android.R.string.ok,null)
                .setNeutralButton(greek()?"Πληροφορίες Launcher":"Launcher App Info",
                    (dialog,which)->openSystemAppInfo(getPackageName())).show();
            return;
        }
        openSystemAppInfo(app.pkg);
    }

    private void openSystemAppInfo(String packageName){
        returningFromApp=true;
        try{
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.fromParts("package",packageName,null)));
        }catch(RuntimeException error){
            returningFromApp=false;
            Toast.makeText(this,greek()?"Μη διαθέσιμο":"Unavailable",Toast.LENGTH_SHORT).show();
        }
    }

    private void quickUninstall(LaunchEntry app){
        if(app.pkg.startsWith("embedded:")){
            if("embedded:com.dedsec.archive".equals(app.pkg)){
                new AlertDialog.Builder(this).setTitle(app.label)
                    .setMessage(greek()?"Το Save DedSec Project προστατεύεται από την αφαίρεση.":"Save DedSec Project is protected from removal.")
                    .setPositiveButton(android.R.string.ok,null).show();return;
            }
            boolean shortcut=app.pkg.startsWith("embedded:bundle.");
            new AlertDialog.Builder(this).setTitle((shortcut?(greek()?"Αφαίρεση συντόμευσης για ":"Remove shortcut for "):
                    (greek()?"Απεγκατάσταση ":"Uninstall "))+app.label+"?")
                .setMessage(shortcut?(greek()?"Αφαιρείται μόνο η συντόμευση. Μπορείς να την επαναφέρεις στις ρυθμίσεις του launcher.":"Only this shortcut will be removed. You can restore it in launcher settings."):
                    (greek()?"Η ενσωματωμένη εφαρμογή θα αφαιρεθεί από τον Launcher, αλλά τα δεδομένα της θα διατηρηθούν. Μπορείς να την επαναφέρεις στις ρυθμίσεις.":"Remove this built-in app from the Launcher and keep its data. You can restore it in launcher settings."))
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(shortcut?(greek()?"Αφαίρεση":"Remove"):(greek()?"Απεγκατάσταση":"Uninstall"),(d,w)->{
                    config.edit().putBoolean("removed_module_"+app.pkg.substring(9),true).apply();
                    dirtyPackages.add(app.pkg);refreshApps();
                }).show();return;
        }
        boolean systemApp=false;
        try{
            android.content.pm.ApplicationInfo info=getPackageManager().getApplicationInfo(app.pkg,0);
            systemApp=(info.flags&(android.content.pm.ApplicationInfo.FLAG_SYSTEM|android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0;
        }catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
        if(systemApp){
            String[] choices=greek()?new String[]{"Ρυθμίσεις Android","Αφαίρεση ή απενεργοποίηση με root"}:
                new String[]{"Android App Info","Root uninstall / disable"};
            new AlertDialog.Builder(this).setTitle(app.label).setItems(choices,(d,n)->{
                if(n==0)quickAppInfo(app);
                else com.dedsec.fileexplorer.RootEntry.managePackage(this,greek(),app.pkg);
            }).setNegativeButton(android.R.string.cancel,null).show();return;
        }
        try{startActivity(new Intent(Intent.ACTION_DELETE,Uri.parse("package:"+app.pkg)));}
        catch(Exception error){Toast.makeText(this,greek()?"Μη διαθέσιμο":"Unavailable",Toast.LENGTH_SHORT).show();}
    }
    // A long press is only a menu gesture. Moving requires explicit selection,
    // so Android cannot open the options dialog midway through a drag.
    private boolean tileReady(View source,boolean fromDrawer){
        return source.isAttachedToWindow()&&(fromDrawer?drawer!=null&&!drawer.filterPending:!homeSearchPending);
    }
    private void bindTileGesture(View source,LaunchEntry app,boolean fromDrawer){
        source.setOnTouchListener(new View.OnTouchListener(){
            float x,y;boolean pressed,moved;
            final Runnable hold=()->{
                if(pressed&&!moved){pressed=false;source.setPressed(false);if(tileReady(source,fromDrawer))showIconHoldMenu(app);}
            };
            void clear(){pressed=false;source.removeCallbacks(hold);source.setPressed(false);}
            @Override public boolean onTouch(View view,MotionEvent event){
                switch(event.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:
                        x=event.getRawX();y=event.getRawY();pressed=true;moved=false;source.setPressed(true);
                        source.postDelayed(hold,android.view.ViewConfiguration.getLongPressTimeout());return true;
                    case MotionEvent.ACTION_MOVE:
                        if(Math.hypot(event.getRawX()-x,event.getRawY()-y)>dp(9)){
                            moved=true;source.removeCallbacks(hold);source.setPressed(false);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        boolean tap=pressed&&!moved;
                        float vertical=event.getRawY()-y;
                        boolean swipe=pressed&&moved&&!fromDrawer&&Math.abs(vertical)>dp(52)&&Math.abs(x-event.getRawX())<dp(80);
                        clear();if(tap)source.performClick();else if(swipe)launchIconSwipe(app,vertical>0);return true;
                    case MotionEvent.ACTION_CANCEL:clear();return true;
                    default:return true;
                }
            }
        });
    }
    private void chooseDrawerPosition(LaunchEntry source){
        ArrayList<LaunchEntry> order=visibleFolderApps();
        for(String name:LauncherFolders.read(this).keySet())
            order.add(new LaunchEntry(name,"folder:"+name,null));
        sortDrawer(order);
        ArrayList<LaunchEntry> targets=new ArrayList<>(order);
        java.util.Set<String> grouped=LauncherFolders.grouped(this);
        targets.removeIf(e->e.pkg.equals(source.pkg)||grouped.contains(e.pkg)
            ||(config.getBoolean("drawer_sections",true)&&preInstalled(source)!=preInstalled(e)));
        if(targets.isEmpty()){
            Toast.makeText(this,greek()?"Δεν υπάρχει άλλη θέση":"No other position available",Toast.LENGTH_SHORT).show();
            return;
        }
        android.widget.ArrayAdapter<LaunchEntry> adapter=new android.widget.ArrayAdapter<LaunchEntry>(this,android.R.layout.simple_list_item_1,targets){
            @Override public View getView(int position,View old,ViewGroup parent){
                LaunchEntry entry=getItem(position);
                LinearLayout row=new LinearLayout(HomeActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(12),dp(4),dp(12),dp(4));
                row.addView(folderMemberArtwork(entry),new LinearLayout.LayoutParams(dp(42),dp(42)));
                TextView name=new TextView(HomeActivity.this);
                name.setPadding(dp(12),0,0,0);
                name.setText(LauncherAdvanced.customLabel(HomeActivity.this,entry.pkg,entry.label));
                row.addView(name);
                return row;
            }
        };
        new AlertDialog.Builder(this).setTitle(greek()?"Μετακίνηση πριν από":"Move before")
            .setAdapter(adapter,(d,i)->moveInDrawer(order,source,targets.get(i)))
            .setNeutralButton(greek()?"Στο τέλος":"Move to end",(d,i)->moveInDrawer(order,source,null))
            .setNegativeButton(android.R.string.cancel,null).show();
    }

    private void moveInDrawer(ArrayList<LaunchEntry> order,LaunchEntry source,LaunchEntry before){
        order.removeIf(e->e.pkg.equals(source.pkg));
        order.add(before==null?order.size():order.indexOf(before),source);
        ArrayList<String> keys=new ArrayList<>();
        for(LaunchEntry entry:order)keys.add(entry.pkg);
        drawerSort=7;
        config.edit().putString("drawer_manual_order",TextUtils.join("|",keys)).putInt("drawer_sort",7).remove("manual_favorites_v134").remove("manual_positions_v134").apply();
        showHomeApps();
        if(drawerCatalogChanged!=null)drawerCatalogChanged.run();
    }
    private void startPlacement(LaunchEntry app){
        if(layoutLocked){Toast.makeText(this,R.string.layout_locked_tip,Toast.LENGTH_SHORT).show();return;}
        if(movingApp!=null)return;
        if(drawer!=null&&drawer.isShowing()){chooseDrawerPosition(app);return;}
        // Editing can change membership and geometry. Free the hidden drawer's
        // window and row hierarchy, but retain the shared decoded icon cache.
        if(drawer!=null)disposeDrawerForTaskTransition();
        placementOriginalPage=homePage;placementWasFree=freeLayout;
        movingApp=app;placementTouch=false;
        if(search!=null){searchRenderHandler.removeCallbacks(renderSearchResults);if(search.length()>0)search.setText("");search.clearFocus();searchRenderHandler.removeCallbacks(renderSearchResults);}
        freeLayout=true;
        collectHomeEntries("",false);
        placementBar.setVisibility(View.VISIBLE);
        placementTitle.setText((greek()?"Τοποθέτηση: ":"Place: ")+app.label+(greek()?" • πάτησε ή σύρε":" • tap or drag"));
        lastDragPageChange=android.os.SystemClock.uptimeMillis();
        showHomeApps(false);
        homeGrid.post(()->{if(movingApp!=null)updateHomeGridSizing();});
    }
    private void placementPage(int direction){
        if(movingApp==null)return;
        int next=clamp(homePage+direction,0,homePageCount-1);
        if(next==homePage)return;
        homePage=next;showHomeApps(false);homeGrid.setSelection(0);
    }
    private void removePlacementGhost(){
        if(movingGhost==null)return;
        ViewGroup parent=(ViewGroup)movingGhost.getParent();
        if(parent!=null)parent.removeView(movingGhost);
        movingGhost=null;
    }
    private void cancelPlacement(){
        if(movingApp==null)return;
        movingApp=null;placementTouch=false;removePlacementGhost();
        freeLayout=placementWasFree;homePage=placementOriginalPage;
        placementBar.setVisibility(View.GONE);showHomeApps();
    }
    private void commitPlacement(int slot){
        if(movingApp==null||slot<0||slot>=columns*rows)return;
        LaunchEntry app=movingApp;
        if(!app.pkg.startsWith("folder:")&&!hasInstalled(app.pkg)){cancelPlacement();return;}
        if(!app.pkg.startsWith("folder:")){
            LauncherFolders.detach(this,app.pkg);
            if(drawerMode){pinned.add(app.pkg);savePins();}
        }
        int destination=homePage;
        int absolute=destination*Math.max(1,columns*rows)+slot;
        if(absolute>=LauncherWorkspace.MAX_SLOTS){cancelPlacement();return;}
        config.edit().putBoolean("free_layout",true).putInt("workspace_pages",
            Math.max(destination+1,config.getInt("workspace_pages",1))).apply();
        // Refresh only the data before saving the destination, not the entire
        // dock, grid and widgets twice. Occupied destinations still swap.
        collectHomeEntries("",false);
        config.edit().putBoolean("manual_positions_v134",true).apply();
        LauncherWorkspace.move(config,allHome,app.pkg,absolute);
        movingApp=null;placementTouch=false;removePlacementGhost();
        placementBar.setVisibility(View.GONE);
        homePage=destination;showHomeApps();
    }
    private boolean routePlacementTouch(MotionEvent event){
        if(movingApp==null)return false;
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            if(!insideHomeGrid(event))return false;
            placementTouch=true;lastDragPageChange=android.os.SystemClock.uptimeMillis();
            View decor=getWindow().getDecorView();
            if(decor instanceof FrameLayout){
                movingGhost=folderMemberArtwork(movingApp);
                movingGhost.setContentDescription(movingApp.label);
                movingGhost.setBackground(LauncherHardwareSkin.plate(LauncherHardwareSkin.panel(lightTheme),LauncherHardwareSkin.line(lightTheme),true));
                ((FrameLayout)decor).addView(movingGhost,new FrameLayout.LayoutParams(dp(58),dp(58),Gravity.TOP|Gravity.LEFT));
            }
        }
        if(!placementTouch)return false;
        if(action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_MOVE){
            if(movingGhost!=null){
                int[] origin=new int[2];((View)movingGhost.getParent()).getLocationOnScreen(origin);
                movingGhost.setTranslationX(event.getRawX()-origin[0]-dp(29));
                movingGhost.setTranslationY(event.getRawY()-origin[1]-dp(29));
            }
            if(action==MotionEvent.ACTION_MOVE&&insideHomeGrid(event)){
                int[] loc=new int[2];homeGrid.getLocationOnScreen(loc);
                float x=event.getRawX()-loc[0];
                long now=android.os.SystemClock.uptimeMillis();
                if(now-lastDragPageChange>=650){
                    if(x<dp(18)&&homePage>0){placementPage(-1);lastDragPageChange=now;}
                    else if(x>homeGrid.getWidth()-dp(18)&&homePage+1<homePageCount){placementPage(1);lastDragPageChange=now;}
                }
            }
            return true;
        }
        if(action==MotionEvent.ACTION_UP){
            placementTouch=false;removePlacementGhost();
            if(insideHomeGrid(event)){
                int[] loc=new int[2];homeGrid.getLocationOnScreen(loc);
                int x=(int)event.getRawX()-loc[0],y=(int)event.getRawY()-loc[1];
                int slot=homeGrid.pointToPosition(x,y);
                if(slot==GridView.INVALID_POSITION){
                    int stride=Math.max(1,homeGrid.getColumnWidth()+dp(gridGap));
                    int col=clamp((x-homeGrid.getPaddingLeft())/stride,0,columns-1);
                    View first=homeGrid.getChildAt(0);
                    int rowHeight=first==null?stride:Math.max(1,first.getHeight()+dp(gridGap));
                    int top=first==null?homeGrid.getPaddingTop():first.getTop();
                    int row=clamp((y-top)/rowHeight,0,rows-1);
                    slot=clamp(homeGrid.getFirstVisiblePosition()+row*columns+col,0,columns*rows-1);
                }
                commitPlacement(slot);
            }
            return true;
        }
        if(action==MotionEvent.ACTION_CANCEL){placementTouch=false;removePlacementGhost();return true;}
        return true;
    }

    private static android.graphics.Path iconMask(int shape,int size){
        if(shape<=0||shape>5)return null;
        android.graphics.Path path=new android.graphics.Path();
        float middle=size/2f;
        android.graphics.RectF bounds=new android.graphics.RectF(0,0,size,size);
        switch(shape){
            case 1:path.addCircle(middle,middle,middle,android.graphics.Path.Direction.CW);break;
            case 2:path.addRect(bounds,android.graphics.Path.Direction.CW);break;
            case 3:path.addRoundRect(bounds,size*.22f,size*.22f,android.graphics.Path.Direction.CW);break;
            case 4:
                path.moveTo(middle,0);path.lineTo(size,middle);path.lineTo(middle,size);
                path.lineTo(0,middle);path.close();break;
            case 5:
                path.moveTo(size*.25f,0);path.lineTo(size*.75f,0);path.lineTo(size,middle);
                path.lineTo(size*.75f,size);path.lineTo(size*.25f,size);path.lineTo(0,middle);
                path.close();break;
        }
        return path;
    }

    private final class BadgeFrame extends FrameLayout {
        final String packageName;
        final android.graphics.Path shapePath;
        final android.graphics.Paint shapePaint;
        final android.graphics.Path borderPath;
        final int borderWidth;
        int shownNumber=-1;
        BadgeFrame(View icon,String pkg,int size){
            super(HomeActivity.this);packageName=pkg;
            int shape=pkg.startsWith("folder:")?0:config.getInt("app_icon_shape",0);
            shapePath=iconMask(shape,size);
            borderWidth=dp(clamp(config.getInt("icon_border_width",1),1,4));
            borderPath=!pkg.startsWith("folder:")&&config.getBoolean("hardware_tile_frames",true)
                ?(shapePath==null?iconMask(3,size):shapePath):null;
            shapePaint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            // The mask clips the original full-size artwork; transparent gaps use the plate fill.
            addView(icon,new FrameLayout.LayoutParams(size,size,Gravity.CENTER));
            refreshBadge();
        }
        @Override protected boolean drawChild(android.graphics.Canvas canvas,View child,long time){
            if(child!=getChildAt(0))return super.drawChild(canvas,child,time);
            if(shapePath==null){
                boolean more=super.drawChild(canvas,child,time);
                drawBorder(canvas);
                return more;
            }
            shapePaint.setColor(Color.BLACK);
            shapePaint.setStyle(android.graphics.Paint.Style.FILL);
            canvas.drawPath(shapePath,shapePaint);
            int save=canvas.save();
            canvas.clipPath(shapePath);
            boolean more=super.drawChild(canvas,child,time);
            canvas.restoreToCount(save);
            drawBorder(canvas);
            return more;
        }
        private void drawBorder(android.graphics.Canvas canvas){
            if(borderPath!=null){
                shapePaint.setStyle(android.graphics.Paint.Style.STROKE);
                shapePaint.setStrokeWidth(borderWidth*2f);
                int save=canvas.save();
                canvas.clipPath(borderPath);
                shapePaint.setColor(LauncherHardwareSkin.LAVENDER);
                canvas.drawPath(borderPath,shapePaint);
                canvas.restoreToCount(save);
            }
        }
        void refreshBadge(){
            int number=!packageName.isEmpty()&&(packageName.startsWith("embedded:")?embeddedNotificationDots:notificationDots)?LauncherNotificationDots.count(packageName):0;
            if(badgeStyle!=1&&number>0)number=1;
            if(number==shownNumber)return;
            shownNumber=number;
            if(getChildCount()>1)removeViewAt(1);
            if(number<=0)return;
            GradientDrawable background=new GradientDrawable();
            background.setShape(GradientDrawable.OVAL);
            background.setColor(0xFFFF647C);
            background.setStroke(dp(1),0xFF161020);
            if(badgeStyle==1){
                TextView numberBadge=text(number>99?"99+":String.valueOf(number),9,true);
                numberBadge.setGravity(Gravity.CENTER);
                numberBadge.setTextColor(Color.WHITE);
                numberBadge.setBackground(background);
                addView(numberBadge,new FrameLayout.LayoutParams(dp(25),dp(23),Gravity.TOP|Gravity.RIGHT));
            }else{
                View dot=new View(HomeActivity.this);
                dot.setBackground(background);
                addView(dot,new FrameLayout.LayoutParams(dp(12),dp(12),Gravity.TOP|Gravity.RIGHT));
            }
        }
        @Override protected void onAttachedToWindow(){super.onAttachedToWindow();refreshBadge();}
    }
    private void refreshBadgeTree(View view){
        if(view==null)return;
        if(view instanceof BadgeFrame){((BadgeFrame)view).refreshBadge();return;}
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)refreshBadgeTree(group.getChildAt(i));
        }
    }
    private void refreshVisibleBadges(){
        if(embeddedNotificationDots)LauncherNotificationDots.refreshOwn(this);
        updateBadgeViews();
    }
    private void updateBadgeViews(){
        refreshBadgeTree(homeGrid);refreshBadgeTree(dockContent);
        if(drawer!=null&&drawer.isShowing()&&drawer.getWindow()!=null)
            refreshBadgeTree(drawer.getWindow().getDecorView());
    }
    View iconWithBadge(View icon,String packageName,int size){
        return new BadgeFrame(icon,packageName,size);
    }
    private void chooseCustomIcon(LaunchEntry entry){
        pendingIconPkg=entry.pkg;
        Intent choose=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        choose.setType("image/*");
        choose.addCategory(Intent.CATEGORY_OPENABLE);
        choose.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
            |Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try{startActivityForResult(choose,PICK_ICON);}
        catch(Exception error){
            pendingIconPkg=null;
            Toast.makeText(this,getString(R.string.error,error.getMessage()),
                Toast.LENGTH_LONG).show();
        }
    }
    private void resetCustomIcon(LaunchEntry entry){
        config.edit().remove("custom_icon_"+entry.pkg).remove("icon_color_"+entry.pkg).apply();
        LauncherIconOverrides.clearCache();
        refreshFolderLayout();
    }

    private void launchIconSwipe(LaunchEntry original,boolean down){
        String target=LauncherAdvanced.swipe(this,original.pkg,down);
        if(target==null||target.isEmpty()){if(!down)open(original);return;}
        if("@drawer".equals(target)){showDrawer();return;}
        if("@info".equals(target)){
            if(original.pkg.startsWith("embedded:")||original.pkg.startsWith("folder:"))contextMenu(original);
            else startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:"+original.pkg)));
            return;
        }
        for(LaunchEntry app:installed)if(app.pkg.equals(target)){open(app);return;}
        Toast.makeText(this,R.string.not_found,Toast.LENGTH_SHORT).show();
    }

    View folderMemberArtwork(LaunchEntry app){
        View art=appArtwork(app);
        if(app.updatedAt==0&&RepositoryApp.tile(app.pkg)!=null){
            android.graphics.ColorMatrix gray=new android.graphics.ColorMatrix();
            gray.setSaturation(0);
            android.graphics.Paint paint=new android.graphics.Paint();
            paint.setColorFilter(new android.graphics.ColorMatrixColorFilter(gray));
            art.setLayerType(View.LAYER_TYPE_HARDWARE,paint);
            art.setAlpha(0.65f);
            art.setContentDescription(app.label+(greek()?" · Διαθέσιμο για εγκατάσταση":" · Available to install"));
        }
        return art;
    }
    private View appArtwork(LaunchEntry app){
        DedSecCatalog.Item item=DedSecCatalog.byPackage(
            app.pkg.startsWith("embedded:")?app.pkg.substring(9):app.pkg);
        View content;
        if(app.launcherClass!=null&&!app.pkg.startsWith("embedded:")){
            ImageView icon=new ImageView(this);
            bindDefaultIcon(icon,app);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int tint=LauncherAdvanced.iconColor(this,app.pkg,0);
            if(tint!=0)icon.setColorFilter(new android.graphics.LightingColorFilter(tint,0));
            return icon;
        }
        Drawable chosen=LauncherIconOverrides.load(this,app.pkg);
        if(app.pkg.startsWith("folder:")){
            content=LauncherFolders.icon(this,app.pkg.substring(7));
        }else if(chosen==null && item!=null && defaultArtwork() && LauncherAdvanced.iconColor(this,app.pkg,0)==0){
            if(app.pkg.startsWith("embedded:bundle.")){
                ImageView image=new ImageView(this);
                image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                image.setImageResource(android.R.drawable.sym_def_app_icon);
                bindDefaultIcon(image,app);
                return image;
            }
            if(app.icon!=null){
                ImageView image=new ImageView(this);
                image.setImageDrawable(app.icon.getConstantState()==null?app.icon:app.icon.getConstantState().newDrawable(getResources()));
                image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                return image;
            }
            content=new DedSecIconView(this,item.iconId,item.accent);
        }else if(chosen==null && item!=null){
            int tint=LauncherAdvanced.iconColor(this,app.pkg,LauncherHardwareSkin.LAVENDER);
            content=new DedSecIconView(this,item.iconId,tint,hardware(),false,
                config.getBoolean("hardware_tile_frames",true),config.getInt("app_icon_shape",0)==0);
        }else{
            ImageView icon=new ImageView(this);
            if(chosen==null&&defaultArtwork())bindDefaultIcon(icon,app);
            else{
            Drawable original=chosen==null?originalIcon(app):null;
            Drawable themed=LauncherBuiltInIconStyles.wrap(
                config.getString("icon_pack",""),app.pkg,original);
            if(themed==null && iconPackManager!=null)
                themed=iconPackManager.get(this,app.pkg,app.launcherClass,original);
            if(chosen==null && themed==null)
                themed=LauncherThemeIconGenerator.generate(this,config,
                    app.pkg,app.label,original);
            icon.setImageDrawable(chosen!=null?chosen:themed!=null?themed:original!=null?original:getDrawable(android.R.drawable.sym_def_app_icon));
            }
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int tint=LauncherAdvanced.iconColor(this,app.pkg,0);
            if(tint!=0)icon.setColorFilter(new android.graphics.LightingColorFilter(tint,0));
            content=icon;
        }
        return content;
    }

    private View dockIconTile(LaunchEntry app){
        LinearLayout area=new LinearLayout(this);
        area.setGravity(Gravity.CENTER);
        int size=dp(dockIconSize);
        View content=folderMemberArtwork(app);
        area.addView(iconWithBadge(content,app.pkg,size),
            new LinearLayout.LayoutParams(size,size));
        area.setContentDescription(LauncherAdvanced.customLabel(this,app.pkg,app.label));
        area.setOnClickListener(v->open(app));
        area.setOnLongClickListener(v->{showDockHoldMenu(app);return true;});
        return area;
    }

    private void showDockHoldMenu(LaunchEntry app){
        boolean folder=app.pkg.startsWith("folder:");
        String[] choices=folder?(greek()?new String[]{"Μετακίνηση στο Dock","Όλες οι επιλογές","Αφαίρεση από Dock"}:
            new String[]{"Move in Dock","All Options","Remove from Dock"}):
            (greek()?new String[]{"Μετακίνηση στο Dock","Πληροφορίες εφαρμογής","Απεγκατάσταση","Όλες οι επιλογές","Αφαίρεση από Dock"}:
            new String[]{"Move in Dock","App Info","Uninstall","All Options","Remove from Dock"});
        new AlertDialog.Builder(this).setTitle(app.label).setItems(choices,(d,index)->{
            if(index==0){
                if(layoutLocked){Toast.makeText(this,R.string.layout_locked_tip,Toast.LENGTH_SHORT).show();return;}
                movingDockApp=app;dockOriginalPage=dockPage;
                dockPlacementTouch=false;renderDock();
            }else if(folder){
                if(index==1)contextMenu(app);else LauncherAdvanced.toggleDock(this,app,this::renderDock);
            }else if(index==1)quickAppInfo(app);
            else if(index==2)quickUninstall(app);
            else if(index==3)contextMenu(app);
            else LauncherAdvanced.toggleDock(this,app,this::renderDock);
        }).setNegativeButton(android.R.string.cancel,null).show();
    }

    private void cancelDockPlacement(){
        if(movingDockApp==null)return;
        movingDockApp=null;dockPlacementTouch=false;dockPage=dockOriginalPage;renderDock();
    }
    private void commitDockPlacement(int slot){
        if(movingDockApp==null)return;
        LauncherAdvanced.moveDock(this,movingDockApp.pkg,slot);
        movingDockApp=null;dockPlacementTouch=false;
        dockPage=slot/4;config.edit().putInt("dock_page",dockPage).apply();renderDock();
    }
    private boolean routeDockPlacement(MotionEvent event){
        if(movingDockApp==null)return false;
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            dockPlacementTouch=dockSlotAt(event)>=0;
            return dockPlacementTouch;
        }
        if(!dockPlacementTouch)return false;
        if(action==MotionEvent.ACTION_MOVE){
            int slot=dockSlotAt(event);
            for(Map.Entry<Integer,View> target:dockTargets.entrySet())
                target.getValue().setAlpha(target.getKey()==slot?.55f:1f);
            return true;
        }
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
            dockPlacementTouch=false;
            for(View target:dockTargets.values())target.setAlpha(1f);
            int slot=dockSlotAt(event);
            if(action==MotionEvent.ACTION_UP&&slot>=0)commitDockPlacement(slot);
            return true;
        }
        return true;
    }
    private int dockSlotAt(MotionEvent event){
        int[] loc=new int[2];
        for(Map.Entry<Integer,View> target:dockTargets.entrySet()){
            View view=target.getValue();view.getLocationOnScreen(loc);
            if(event.getRawX()>=loc[0]&&event.getRawX()<loc[0]+view.getWidth()&&
               event.getRawY()>=loc[1]&&event.getRawY()<loc[1]+view.getHeight())return target.getKey();
        }
        return -1;
    }

    // Stable indexes are part of the portable layout format; append new options only.
    private static final String[] DOCK_DRAWER_GLYPHS={"☷","▦","⠿","▤","▲","◆","●","■","✦","＋","≡","⌘"};
    private String dockDrawerGlyph(){
        return DOCK_DRAWER_GLYPHS[clamp(config.getInt("dock_drawer_icon",0),0,DOCK_DRAWER_GLYPHS.length-1)];
    }
    private void addDockDrawerIconSetting(LinearLayout body){
        String title=greek()?"Εικονίδιο μενού dock":"Dock drawer icon";
        String[] names=greek()?new String[]{"Κλασικό","Πλέγμα","Κουκκίδες","Λίστα","Τρίγωνο","Ρόμβος","Κύκλος","Τετράγωνο","Αστέρι","Συν","Μενού","Σύμβολο"}:
            new String[]{"Classic","Grid","Dots","List","Triangle","Diamond","Circle","Square","Star","Plus","Menu","Command"};
        String[] options=new String[DOCK_DRAWER_GLYPHS.length];
        for(int i=0;i<options.length;i++)options[i]=DOCK_DRAWER_GLYPHS[i]+"   "+names[i];
        Button choose=button(title+": "+dockDrawerGlyph());
        choose.setOnClickListener(v->new AlertDialog.Builder(this).setTitle(title)
            .setSingleChoiceItems(options,clamp(config.getInt("dock_drawer_icon",0),0,options.length-1),(dialog,which)->{
                config.edit().putInt("dock_drawer_icon",which).apply();
                choose.setText(title+": "+dockDrawerGlyph());
                renderDock();dialog.dismiss();
            }).setNegativeButton(android.R.string.cancel,null).show());
        settingRow(body,choose,()->{
            config.edit().putInt("dock_drawer_icon",0).apply();
            choose.setText(title+": "+dockDrawerGlyph());renderDock();
        });
    }

    private void renderDock(){
        if(dockContent==null || config==null)return;
        dockContent.removeAllViews();dockTargets.clear();
        if(!dockVisible)return;
        Map<Integer,LaunchEntry> items=new HashMap<>();
        int highest=-1;
        if(config.getBoolean("show_dock_apps",true))for(Map.Entry<String,Integer> position:LauncherAdvanced.dockSlots(this).entrySet()){
            String pkg=position.getKey();
            LaunchEntry entry=null;
            if(pkg.startsWith("folder:")){
                String name=pkg.substring(7);
                if(LauncherFolders.read(this).containsKey(name))
                    entry=new LaunchEntry(name,pkg,getDrawable(android.R.drawable.ic_menu_agenda));
            }else if(!hidden.contains(pkg))entry=installedByPackage.get(pkg);
            if(entry!=null){items.put(position.getValue(),entry);highest=Math.max(highest,position.getValue());}
        }
        int pages=Math.max(1,highest/4+1);
        if(movingDockApp!=null)pages=Math.min(8,pages+1);
        dockPage=clamp(dockPage,0,pages-1);
        int dockSpace=dockContent.getWidth()>0?dockContent.getWidth():getResources().getDisplayMetrics().widthPixels-dp(28);
        int arrowWidth=clamp((dockSpace-(drawerButtonVisible?dp(60):0)-dp(4*44))/2,dp(34),dp(48));
        Button left=button("‹");
        left.setPadding(0,0,0,0);
        left.setContentDescription(getString(R.string.previous_dock_page));
        left.setTextSize(20);
        left.setEnabled(dockPage>0);
        left.setAlpha(dockPage>0?1f:0.20f);
        left.setOnClickListener(v->{dockPage--;config.edit().putInt("dock_page",dockPage).apply();renderDock();});
        if(pages>1)dockContent.addView(left,new LinearLayout.LayoutParams(arrowWidth,dp(50)));
        for(int side=0;side<2;side++){
            LinearLayout panel=new LinearLayout(this);panel.setGravity(Gravity.CENTER);
            for(int n=0;n<2;n++){
                int index=dockPage*4+side*2+n;
                View slot=items.containsKey(index)?dockIconTile(items.get(index)):new View(this);
                if(movingDockApp!=null){
                    GradientDrawable target=new GradientDrawable();
                    target.setColor(Color.TRANSPARENT);target.setCornerRadius(dp(6));
                    target.setStroke(dp(2),accentColor);
                    slot.setBackground(target);
                    String caption=(greek()?"Θέση dock ":"Dock slot ")+(index+1);
                    if(items.containsKey(index))caption+=": "+items.get(index).label;
                    slot.setContentDescription(caption);slot.setFocusable(true);
                    slot.setOnLongClickListener(null);slot.setLongClickable(false);
                    slot.setOnClickListener(v->commitDockPlacement(index));
                    dockTargets.put(index,slot);
                }
                panel.addView(slot,new LinearLayout.LayoutParams(0,dp(56),1));
            }
            dockContent.addView(panel,new LinearLayout.LayoutParams(0,dp(56),1));
            if(side==0 && drawerButtonVisible){
                Button drawerButton=button(dockDrawerGlyph());
                drawerButton.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,dockIconSize*.55f);
                drawerButton.setMinWidth(0);drawerButton.setMinHeight(0);
                drawerButton.setMinimumWidth(0);drawerButton.setMinimumHeight(0);
                drawerButton.setPadding(0,0,0,0);drawerButton.setIncludeFontPadding(false);
                drawerButton.setGravity(Gravity.CENTER);drawerButton.setBackgroundTintList(null);
                drawerButton.setTextColor(LauncherHardwareSkin.LAVENDER);
                drawerButton.setContentDescription(movingDockApp!=null?(greek()?"Ακύρωση μετακίνησης":"Cancel dock move"):getString(R.string.open_drawer));
                if(movingDockApp!=null)drawerButton.setText("×");
                drawerButton.setOnClickListener(v->{android.util.Log.i("DedSecDrawer","Dock drawer button clicked");if(movingDockApp!=null)cancelDockPlacement();else showDrawer();});
                drawerButton.setOnLongClickListener(v->{
                    showHomeEditMenu();return true;});
                // Use the same icon extent, mask, dark plate and border as dock apps.
                // With Original selected, native adaptive icon masks follow the phone.
                if(config.getInt("app_icon_shape",0)==0){
                    if(hardware()){
                        drawerButton.setBackground(LauncherHardwareSkin.plate(Color.BLACK,LauncherHardwareSkin.line(lightTheme),false));
                    }else{
                        drawerButton.setBackground(new android.graphics.drawable.AdaptiveIconDrawable(
                            new android.graphics.drawable.ColorDrawable(Color.BLACK),
                            new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)));
                    }
                }else drawerButton.setBackground(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
                int centerSize=dp(dockIconSize);
                FrameLayout centerSlot=new FrameLayout(this);
                centerSlot.addView(iconWithBadge(drawerButton,"",centerSize),
                    new FrameLayout.LayoutParams(centerSize,centerSize,Gravity.CENTER));
                dockContent.addView(centerSlot,new LinearLayout.LayoutParams(dp(60),dp(56)));
            }
        }
        Button right=button("›");
        right.setPadding(0,0,0,0);
        right.setContentDescription(getString(R.string.next_dock_page));
        right.setTextSize(20);
        right.setEnabled(dockPage+1<pages);
        right.setAlpha(dockPage+1<pages?1f:0.20f);
        right.setOnClickListener(v->{dockPage++;config.edit().putInt("dock_page",dockPage).apply();renderDock();});
        if(pages>1)dockContent.addView(right,new LinearLayout.LayoutParams(arrowWidth,dp(50)));
    }

    private Drawable resourceIcon(PackageManager pm,String pkg,String path,int edge)throws java.io.IOException{
        java.io.File file=java.io.File.createTempFile("companion-art-",".apk",getCacheDir());
        try{
            try(java.io.InputStream in=getAssets().open(path);java.io.FileOutputStream out=new java.io.FileOutputStream(file)){
                byte[] buffer=new byte[16384];
                for(int n;(n=in.read(buffer))!=-1;)out.write(buffer,0,n);
            }
            String local=file.getAbsolutePath();
            android.content.pm.PackageInfo info=pm.getPackageArchiveInfo(local,0);
            if(info==null||!pkg.equals(info.packageName)||info.applicationInfo==null)return null;
            android.content.pm.ApplicationInfo ai=info.applicationInfo;
            ai.sourceDir=local;ai.publicSourceDir=local;
            Drawable art=ai.loadIcon(pm);
            if(art==null)return null;
            Bitmap image=Bitmap.createBitmap(edge,edge,Bitmap.Config.ARGB_8888);
            art.setBounds(0,0,edge,edge);
            art.draw(new Canvas(image));
            return new android.graphics.drawable.BitmapDrawable(getResources(),image);
        }finally{if(!file.delete())file.deleteOnExit();}
    }
    // Catalog entries retain only installation state. Hidden shortcuts and
    // closed folders never need their package resources or archive artwork.
    private LaunchEntry embeddedEntry(PackageManager pm,DedSecCatalog.Item item){
        LaunchEntry entry=new LaunchEntry(item.name,"embedded:"+item.packageName,null);
        if(item.packageName.startsWith("bundle.")){
            try{
                entry.updatedAt=pm.getPackageInfo(item.packageName.substring(7),0).lastUpdateTime;
            }catch(PackageManager.NameNotFoundException|RuntimeException missing){
                entry.updatedAt=0;
            }
        }
        return entry;
    }
    // Called only by the bounded icon worker, once per uncached visible image.
    private Drawable companionArtwork(PackageManager pm,String pkg){
        Drawable icon=null;
        int edge=memoryConstrained?LOW_RAM_ICON_EDGE:MAX_ICON_EDGE;
        try{
            android.content.pm.PackageInfo info=pm.getPackageInfo(pkg,0);
            Drawable source=pm.getApplicationIcon(info.applicationInfo);
            Bitmap image=Bitmap.createBitmap(edge,edge,Bitmap.Config.ARGB_8888);
            source.setBounds(0,0,edge,edge);
            source.draw(new Canvas(image));
            icon=new android.graphics.drawable.BitmapDrawable(getResources(),image);

        }catch(PackageManager.NameNotFoundException|RuntimeException missing){
            RepositoryApp remote=RepositoryApp.find(pkg);
            String file=remote!=null?remote.file:companionInstaller(pkg);
            if(file!=null){
                String path=(remote!=null?"repository-icons/":"companion-icons/")+file.replace(".apk",".img");
                long revisionStamp=0;
                try{revisionStamp=pm.getPackageInfo(getPackageName(),0).lastUpdateTime;}
                catch(PackageManager.NameNotFoundException ignored){}
                String stamp=resourceStamp(path+":"+edge,revisionStamp);
                try(java.io.DataInputStream cached=readTile(pkg,"companion")){
                    if(stamp.equals(cached.readUTF())){
                        Bitmap saved=BitmapFactory.decodeStream(cached);
                        if(saved!=null&&saved.getWidth()<=2*edge&&saved.getHeight()<=2*edge)
                            icon=new android.graphics.drawable.BitmapDrawable(getResources(),saved);
                    }
                }catch(java.io.IOException|RuntimeException ignored){}
                if(icon==null)try{
                    // A ZIP resource icon needs PackageManager, never a bitmap decoder.
                    boolean archive;
                    try(java.io.InputStream in=getAssets().open(path)){archive=in.read()==80&&in.read()==75;}
                    if(!archive){
                        BitmapFactory.Options opts=new BitmapFactory.Options();
                        opts.inJustDecodeBounds=true;
                        try(java.io.InputStream in=getAssets().open(path)){BitmapFactory.decodeStream(in,null,opts);}
                        opts.inJustDecodeBounds=false;
                        opts.inSampleSize=1;
                        while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>edge)opts.inSampleSize*=2;
                        if(opts.outWidth>0&&opts.outHeight>0)try(java.io.InputStream in=getAssets().open(path)){
                            Bitmap bitmap=BitmapFactory.decodeStream(in,null,opts);
                            if(bitmap!=null)icon=new android.graphics.drawable.BitmapDrawable(getResources(),bitmap);
                        }
                    }
                    if(icon==null)icon=resourceIcon(pm,pkg,path,edge);
                    if(icon instanceof android.graphics.drawable.BitmapDrawable)
                        writeTile(pkg,"companion",stamp,null,((android.graphics.drawable.BitmapDrawable)icon).getBitmap());
                }catch(java.io.IOException|RuntimeException error){
                    android.util.Log.w("DedSecLayout","Unable to render "+pkg,error);
                }
            }
        }

        return icon;
    }
    private void refreshApps(){
        if(appRefreshRunning||(!firstLoad&&dirtyPackages.isEmpty()))return;
        packageHandler.removeCallbacks(discoverChangedApps);
        appRefreshRunning=true;refreshDeferred=false;
        final HashSet<String> affected=new HashSet<>(dirtyPackages);
        // Changing a bundled entry also changes whether its installed copy
        // belongs in the user-installed section.
        for(String key:dirtyPackages){
            if(isCompanionPackage(key))affected.add("embedded:bundle."+key);
            if(!key.startsWith("embedded:bundle."))continue;
            String packageName=key.substring("embedded:bundle.".length());
            if(isCompanionPackage(packageName))affected.add(packageName);
        }
        final HashMap<String,LaunchEntry> previous=new HashMap<>(installedByPackage);
        final boolean initial=firstLoad;
        dirtyPackages.clear();
        final int generation=++refreshGeneration;
        // Do not drop all artwork caches on every onResume. Rebuilding
        // hundreds of monochrome masks on the UI thread caused visible jank.
        new Thread(()->{
            ArrayList<LaunchEntry> found=new ArrayList<>();
            try {
                PackageManager pm=getPackageManager();
                Intent intent=new Intent(Intent.ACTION_MAIN);
                intent.addCategory(Intent.CATEGORY_LAUNCHER);
                DiscoveryResources resources=new DiscoveryResources();
                boolean fullDiscovery=initial||affected.size()>64;
                HashMap<String,LaunchEntry> catalog=fullDiscovery?new HashMap<>():new HashMap<>(previous);
                if(fullDiscovery){
                    for(ResolveInfo activity:pm.queryIntentActivities(intent,0))
                        addDiscoveredApp(pm,activity,catalog,resources);
                    long launcherInstalled=0;
                    try{launcherInstalled=pm.getPackageInfo(getPackageName(),0).firstInstallTime;}
                    catch(PackageManager.NameNotFoundException ignored){}
                    for(DedSecCatalog.Item item:DedSecCatalog.APPS){
                        if(moduleRemoved(item.packageName))continue;
                        LaunchEntry entry=embeddedEntry(pm,item);
                        entry.installedAt=launcherInstalled;
                        catalog.put(entry.pkg,entry);
                    }
                }else{
                    for(String pkg:affected){
                        catalog.remove(pkg);
                        if(pkg.startsWith("embedded:")){
                            String key=pkg.substring(9);
                            DedSecCatalog.Item item=DedSecCatalog.byPackage(key);
                            if(item!=null&&!moduleRemoved(key)){
                                LaunchEntry entry=embeddedEntry(pm,item);
                                entry.installedAt=pm.getPackageInfo(getPackageName(),0).firstInstallTime;
                                catalog.put(pkg,entry);
                            }
                            continue;
                        }
                        for(ResolveInfo activity:pm.queryIntentActivities(new Intent(intent).setPackage(pkg),0))
                            addDiscoveredApp(pm,activity,catalog,resources);
                    }
                }
                found.addAll(catalog.values());
                Collator collator=Collator.getInstance();
                Collections.sort(found,(a,b)->collator.compare(a.label,b.label));
                // PACKAGE_CHANGED also fires for dynamic component toggles,
                // services and other background maintenance. Only a changed
                // launchable component, label, icon or APK revision merits a redraw.
                HashSet<String> changedPackages=new HashSet<>();
                for(LaunchEntry entry:found){
                    LaunchEntry old=previous.get(entry.pkg);
                    if(old==null||!old.sameCatalogEntry(entry))changedPackages.add(entry.pkg);
                }
                for(String pkg:previous.keySet())if(!catalog.containsKey(pkg))changedPackages.add(pkg);
                final boolean changed=initial||!changedPackages.isEmpty()||previous.size()!=found.size();
                if(changed){
                    if(!initial)for(String key:originalIcons.snapshot().keySet()){
                        int end=key.indexOf('/');
                        if(end>0&&changedPackages.contains(key.substring(0,end)))originalIcons.remove(key);
                    }
                    int externalCount=0;
                    for(LaunchEntry entry:found)if(entry.launcherClass!=null)externalCount++;
                    int nextEdge=chooseArtworkEdge(artworkBudget,externalCount,memoryConstrained?LOW_RAM_ICON_EDGE:MAX_ICON_EDGE);
                    boolean resize=nextEdge!=artworkEdge;
                    if(resize){artworkEdge=nextEdge;originalIcons.evictAll();}
                    // Publish the first catalog immediately. Performance mode preloads
                    // in the background after publication. Only warm incremental updates here.
                    if(!initial&&!resize&&preloadIcons())
                        warmArtwork(found,changedPackages,initial||resize,artworkStyleSignature());
                }
                runOnUiThread(()->{
                    appRefreshRunning=false;
                    if(generation!=refreshGeneration || isDestroyed())return;
                    refreshPolicy.reset();
                    if(!dirtyPackages.isEmpty()){
                        packageHandler.removeCallbacks(discoverChangedApps);
                        packageHandler.postDelayed(discoverChangedApps,350);
                    }
                    if(!changed)return;
                    android.util.Log.i("DedSecLayout","Catalog changed: "+changedPackages.size()+" packages");
                    // Affected artwork was invalidated before preloading on the discovery worker.
                    installed.clear();
                    for(LaunchEntry entry:found){LaunchEntry old=previous.get(entry.pkg);installed.add(old!=null&&old.sameCatalogEntry(entry)?old:entry); }
                    installedByPackage.clear();for(LaunchEntry entry:installed)installedByPackage.put(entry.pkg,entry);
                    reconcileBuiltInFavorites();
                    LauncherFolders.seedRepositoryFolders(this);
                    firstLoad=false;
                    warmChangedArtwork();
                    if(drawerCatalogChanged!=null)drawerHomeState=drawerMembershipState();
                    showHomeApps();
                    if(drawerCatalogChanged!=null)drawerCatalogChanged.run();
                    if(drawer!=null&&drawer.restoreAfterLoad!=null)drawer.restoreAfterLoad.run();
                    if(initial)startLayoutUndo();
                });
                if(initial){
                    pruneLauncherCache(catalog.keySet());
                    // Loading labels can map dozens of APK resource tables on a
                    // fresh install. Only the resolved strings belong to Home.
                    // Give ART one opportunity to release the weakly referenced
                    // Resources after posting the catalog, off the UI thread.
                    if(memoryConstrained && resources.uncachedLabels>=8)
                        Runtime.getRuntime().gc();
                }
            }catch(Exception e){runOnUiThread(()->{
                if(isDestroyed()||isFinishing()||generation!=refreshGeneration)return;
                appRefreshRunning=false;
                dirtyPackages.addAll(affected);
                packageHandler.removeCallbacks(discoverChangedApps);
                long delay=refreshPolicy.failed();
                android.util.Log.w("DedSecLayout","App discovery failed, retry delay "+delay,e);
                if(!fkWakeResumed||delay<0){
                    refreshDeferred=true;
                    if(fkWakeResumed)Toast.makeText(this,greek()?"Η λίστα εφαρμογών δεν ενημερώθηκε. Νέα προσπάθεια στην επιστροφή.":"Could not refresh apps. Will retry on return.",Toast.LENGTH_LONG).show();
                }else packageHandler.postDelayed(discoverChangedApps,delay);
            });}
        },"launcher-app-discovery").start();
    }

    private static final class DiscoveryResources {
        int uncachedLabels;
    }
    private void addDiscoveredApp(PackageManager pm,ResolveInfo result,Map<String,LaunchEntry> catalog,
                                  DiscoveryResources resources){
        if(result.activityInfo==null)return;
        String pkg=result.activityInfo.packageName;
        if(pkg.equals(getPackageName())||catalog.containsKey(pkg))return;
        // These packages use the bundled catalog tile before and after install.
        // Fall back to the ordinary Android tile if the user removes the module.
        if(isCompanionPackage(pkg)&&!moduleRemoved("bundle."+pkg))return;
        android.content.pm.PackageInfo metadata;
        try{metadata=pm.getPackageInfo(pkg,0);}
        catch(PackageManager.NameNotFoundException ignored){return;}
        String stamp=resourceStamp(result.activityInfo.name,metadata.lastUpdateTime)+":"+result.labelRes;
        String label=null;
        if("com.dedsec.fileexplorer".equals(pkg))label=greek()?"File Explorer (αυτόνομο)":"File Explorer (standalone)";
        else if(memoryConstrained){
            try(java.io.DataInputStream in=readTile(pkg,"label")){
                if(stamp.equals(in.readUTF()))label=in.readUTF();
            }catch(java.io.IOException|RuntimeException ignored){}
        }
        if(label==null){
            CharSequence actual=result.nonLocalizedLabel;
            if(actual==null){
                resources.uncachedLabels++;
                actual=result.loadLabel(pm);
            }
            label=actual==null?pkg:actual.toString();
            if(memoryConstrained&&actual!=null)writeTile(pkg,"label",stamp,label,null);
        }
        LaunchEntry entry=new LaunchEntry(label,pkg,null,result.activityInfo.name);
        entry.installedAt=metadata.firstInstallTime;
        entry.updatedAt=metadata.lastUpdateTime;
        entry.iconResource=result.getIconResource();
        entry.applicationIconResource=result.activityInfo.applicationInfo.icon;
        catalog.put(pkg,entry);
    }

    private boolean hasInstalled(String pkg) {
        for(LaunchEntry e:installed)if(e.pkg.equals(pkg) && !e.placeholder)return true;
        return false;
    }
    private int widgetPageCount(){
        int pages=1;
        if(widgetsOnHome){
            for(int id:widgetIds())
                pages=Math.max(pages,LauncherWidgetGrid.get(this,id,"page",0)+1);
        }
        return clamp(pages,1,LauncherWorkspace.MAX_PAGES);
    }

    private final android.os.Handler searchRenderHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean homeSearchPending;
    private final Runnable renderSearchResults=()->{if(homeSearchPending)showHomeApps();};
    private void showHomeApps(){showHomeApps(true);}
    private void refreshFolderLayout(){
        if(drawerCatalogChanged!=null)drawerHomeState=drawerMembershipState();
        showHomeApps();
        if(drawerCatalogChanged!=null)drawerCatalogChanged.run();
    }
    private void collectHomeEntries(String needle,boolean searching){
        UniversalSearchData.Query filter=searching?new UniversalSearchData.Query(needle):null;
        allHome.clear();
        Set<String> grouped=searching?Collections.emptySet():LauncherFolders.grouped(this);
        if(searching || !drawerMode){
            for(LaunchEntry e:installed){
                if(hidden.contains(e.pkg)||grouped.contains(e.pkg))continue;
                if(!searching || filter.contains(e.label) || filter.contains(e.pkg)
                    || filter.contains(LauncherAdvanced.customLabel(this,e.pkg,e.label)))allHome.add(e);
            }
        }else{
            // Preserve pin order as the manual sort fallback.
            for(String key:pinned){LaunchEntry e=installedByPackage.get(key);if(e!=null&&!hidden.contains(key)&&!grouped.contains(key))allHome.add(e);}
        }
        for(String name:LauncherFolders.read(this).keySet()){
            if(!searching || filter.contains(LauncherAdvanced.customLabel(this,"folder:"+name,name)))
                allHome.add(new LaunchEntry(name,"folder:"+name,
                    getDrawable(android.R.drawable.ic_menu_agenda)));
        }
        if(!searching){
            if(!config.getBoolean("manual_favorites_v134",false))sortDrawer(allHome);
            // Stable partition keeps the selected order inside each group.
            allHome.sort((a,b)->Boolean.compare(b.pkg.startsWith("folder:"),a.pkg.startsWith("folder:")));
        }
    }
    private void showHomeApps(boolean refreshDock){
        if(search==null || homeGrid==null)return;
        homeSearchPending=false;
        warmChangedArtwork();
        android.util.Log.i("DedSecLayout","Home layout render");
        // A home layout refresh is not a drawer layout change. Preserve the
        // existing drawer hierarchy; update its data only for real membership changes.
        if(refreshDock&&drawerCatalogChanged!=null){
            String state=drawerMembershipState();
            if(!state.equals(drawerHomeState)){
                drawerHomeState=state;drawerCatalogChanged.run();
            }
        }
        String needle=search.getText().toString().toLowerCase(Locale.ROOT).trim();
        boolean searching=!needle.isEmpty();
        visible.clear();
        final boolean pageOnly=!refreshDock&&!searching;
        if(!pageOnly){
            collectHomeEntries(needle,searching);
        }
        if(searching){
            String micro=LauncherSearchTools.result(needle);
            if(micro!=null)allHome.add(0,new LaunchEntry(micro,"result:"+micro,
                getDrawable(android.R.drawable.ic_menu_info_details)));
            visible.addAll(allHome);
            if(pageStatus!=null)pageStatus.setVisibility(View.GONE);
        }else{
            int perPage=Math.max(1,columns*rows);
            if(freeLayout && (movingApp!=null || config.getBoolean("manual_positions_v134",false))){
                LinkedHashMap<String,Integer> places=LauncherWorkspace.read(config,allHome);
                homePageCount=Math.max(widgetPageCount(),
                    LauncherWorkspace.pageCount(config,places,perPage));
                if(movingApp!=null)homePageCount=Math.max(homePageCount,Math.min(LauncherWorkspace.MAX_PAGES,homePageCount+1));
                homePage=clamp(homePage,0,homePageCount-1);
                visible.addAll(LauncherWorkspace.page(places,allHome,homePage,perPage));
            }else{
                homePageCount=Math.max(widgetPageCount(),
                    Math.max(1,(allHome.size()+perPage-1)/perPage));
                homePage=clamp(homePage,0,homePageCount-1);
                int start=Math.min(allHome.size(),homePage*perPage);
                int end=Math.min(allHome.size(),start+perPage);
                visible.addAll(allHome.subList(start,end));
            }
            if(pageStatus!=null){
                pageStatus.setVisibility(homePageCount>1&&config.getBoolean("show_page_indicator",true)?View.VISIBLE:View.GONE);
                pageStatus.setText((homePage+1)+" / "+homePageCount);
            }
        }
        if(!searching&&movingApp==null&&freeLayout){
            while(!visible.isEmpty()&&visible.get(visible.size()-1).placeholder)visible.remove(visible.size()-1);
        }
        if(!pageOnly){
            homeGrid.setNumColumns(columns);
            homeGrid.setHorizontalSpacing(dp(gridGap));
            homeGrid.setVerticalSpacing(dp(gridGap));
        }
        updateHomeGridSizing(false);
        homeRenderVersion++;homeTileCache.clear();
        gridAdapter.notifyDataSetChanged();
        // Search typing never changes the dock. Rebuilding all dock views on
        // every character caused avoidable relayout/jank on low-end phones.
        if(!searching&&refreshDock)renderDock();
        if(widgetsOnHome&&homeWidgetLayer!=null){
            homeWidgetLayer.setVisibility(searching?View.GONE:View.VISIBLE);
            if(!searching&&homeWorkspaceFrame!=null&&homeWorkspaceFrame.getWidth()>0)populateWidgets();
        }
        if(!pageOnly){
            count.setText(String.valueOf(allHome.size()));
            modeText.setText(getString(searching||!drawerMode?R.string.all_apps:R.string.pinned_apps));
        }
    }

    private boolean homeCanScroll(){
        return movingApp!=null?homeContentRows>rows:homeContentRows>3;
    }
    private void updateHomeGridSizing(){updateHomeGridSizing(true);}
    private void updateHomeGridSizing(boolean notify){
        if(homeGrid==null||gridAdapter==null)return;
        homeContentRows=Math.max(1,(visible.size()+columns-1)/columns);
        int fitRows=movingApp!=null?Math.max(1,rows):Math.min(3,homeContentRows);
        int height=homeGrid.getHeight();
        if(height<=0)return;
        int next=Math.max(dp(20),(height-homeGrid.getPaddingTop()-homeGrid.getPaddingBottom()-dp(gridGap)*(fitRows-1))/fitRows);
        homeGrid.setVerticalScrollBarEnabled(homeCanScroll());
        // Insets, keyboard and task animation can briefly resize the HOME window.
        // Do not invalidate icon bindings for sub-pixel or tiny height changes.
        if(homeCellHeight==0||Math.abs(next-homeCellHeight)>dp(12)){
            homeCellHeight=next;
            if(notify){homeRenderVersion++;homeTileCache.clear();android.util.Log.i("DedSecLayout","Home geometry changed");gridAdapter.notifyDataSetChanged();}
        }
        if(!homeCanScroll()&&homeGrid.getFirstVisiblePosition()>0)homeGrid.setSelection(0);
    }

    private void chooseTimeStyle(boolean date){
        String[] options=date?(greek()?new String[]{"Ολόκληρη","Σύντομη","ISO","Χωρίς ημερομηνία"}:
                new String[]{"Full","Short","ISO","Hide date"}):
                (greek()?new String[]{"Σύστημα","12 ώρες","24 ώρες","Με δευτερόλεπτα"}:
                new String[]{"System","12 hour","24 hour","Show seconds"});
        String key=date?"date_mode":"clock_mode";
        new android.app.AlertDialog.Builder(this).setTitle(date?(greek()?"Ημερομηνία":"Date"):(greek()?"Ώρα":"Clock"))
            .setSingleChoiceItems(options,clamp(config.getInt(key,0),0,3),(dialog,which)->{
                dialog.dismiss();
                clockVisible=true;
                config.edit().putBoolean("show_clock",true).putInt(key,which).apply();
                buildHome();showHomeApps();
            }).setNegativeButton(android.R.string.cancel,null).show();
    }
    private void showDashboardResize(){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20),dp(12),dp(20),dp(12));
        CheckBox bottom=new CheckBox(this);
        bottom.setText(greek()?"Κάτω από τα εικονίδια":"Place below icons");
        bottom.setChecked(config.getBoolean("dashboard_bottom",false));panel.addView(bottom);
        SeekBar width=dashboardSlider(panel,greek()?"Πλάτος (%)":"Width (%)",60,100,config.getInt("dashboard_width_percent",100));
        SeekBar height=dashboardSlider(panel,greek()?"Ύψος πληροφοριών":"Information height",84,240,config.getInt("dashboard_telemetry_height",config.getBoolean("dashboard_extended",false)?205:125));
        SeekBar butterfly=dashboardSlider(panel,greek()?"Ύψος πεταλούδας":"Butterfly height",32,120,config.getInt("butterfly_height",87));
        new AlertDialog.Builder(this).setTitle(greek()?"Μέγεθος πληροφοριών συστήματος":"Resize system information")
            .setView(panel).setPositiveButton(R.string.save,(d,w)->{
                config.edit().putBoolean("dashboard_bottom",bottom.isChecked()).putInt("dashboard_width_percent",60+width.getProgress())
                    .putInt("dashboard_telemetry_height",84+height.getProgress())
                    .putInt("butterfly_height",32+butterfly.getProgress()).apply();
                buildHome();showHomeApps();
            }).setNeutralButton(greek()?"Επαναφορά":"Reset",(d,w)->{
                config.edit().remove("dashboard_bottom").remove("dashboard_width_percent").remove("dashboard_telemetry_height").remove("butterfly_height").apply();
                buildHome();showHomeApps();
            }).setNegativeButton(android.R.string.cancel,null).show();
    }
    private SeekBar dashboardSlider(LinearLayout parent,String label,int min,int max,int current){
        TextView caption=text(label+": "+clamp(current,min,max),14,false);
        parent.addView(caption);SeekBar bar=new SeekBar(this);bar.setMax(max-min);bar.setProgress(clamp(current,min,max)-min);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int progress,boolean user){caption.setText(label+": "+(min+progress));}
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
        });
        parent.addView(bar,new LinearLayout.LayoutParams(-1,-2));return bar;
    }

    private ScreenTime timeControls;
    private ScreenTime limits(){
        if(timeControls==null)timeControls=new ScreenTime(this,greek());
        return timeControls;
    }
    private void open(LaunchEntry e){
        if(e.pkg.startsWith("result:"))hideDrawer();
        if(e.pkg.startsWith("result:")){
            android.content.ClipboardManager clipboard=
                (android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            if(clipboard!=null)clipboard.setPrimaryClip(ClipData.newPlainText(
                "DedSec search result",e.pkg.substring(7)));
            Toast.makeText(this,R.string.search_result_copied,Toast.LENGTH_SHORT).show();
            return;
        }
        if(e.pkg.startsWith("folder:")){
            LauncherFolders.show(this,e.pkg.substring(7),visibleFolderApps(),this::open,
                this::refreshFolderLayout);
            return;
        }
        if(e.pkg.startsWith("embedded:")){openEmbedded(e.pkg.substring(9));return;}
        if(GhostAppLock.protect(this,e.pkg,()->launchUnlocked(e)))return;
        launchUnlocked(e);
    }
    private void launchUnlocked(LaunchEntry e){
        limits().check(e.pkg,()->launchAllowed(e));
    }
    private void launchAllowed(LaunchEntry e){
        try{
            Intent launch=null;
            if(e.launcherClass!=null){
                launch=new Intent(Intent.ACTION_MAIN);
                launch.addCategory(Intent.CATEGORY_LAUNCHER);
                launch.setClassName(e.pkg,e.launcherClass);
            }else launch=getPackageManager().getLaunchIntentForPackage(e.pkg);
            if(launch==null){
                Toast.makeText(this,R.string.cannot_launch,Toast.LENGTH_LONG).show();
                return;
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK |
                Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            // Let Android cover HOME before detaching the drawer to avoid a flash.
            returningFromApp=true;
            startActivity(launch);
            recordOpened(e.pkg);
        }catch(Exception error){returningFromApp=false;Toast.makeText(this,
            getString(R.string.error,error.getMessage()),Toast.LENGTH_LONG).show();}
    }
    private static final String HISTORY="record_open_history";
    private void clearOpenHistory(){
        new AlertDialog.Builder(this).setTitle(greek()?"Διαγραφή ιστορικού Launcher;":"Clear launcher history?")
            .setMessage(greek()?"Διαγράφει τα Πρόσφατα και τις μετρήσεις χρήσης του Launcher.":"Clears local Recents and launch counts. Android system history is unchanged.")
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(android.R.string.ok,(d,w)->{
                SharedPreferences.Editor change=config.edit();
                for(String key:config.getAll().keySet())
                    if(key.startsWith("last_opened_")||key.startsWith("opened_"))change.remove(key);
                change.apply();
                if(drawerCatalogChanged!=null)drawerCatalogChanged.run();
                Toast.makeText(this,greek()?"Το ιστορικό διαγράφηκε":"History cleared",Toast.LENGTH_SHORT).show();
            }).show();
    }
    private void recordOpened(String key){
        if(!config.getBoolean(HISTORY,true))return;
        config.edit().putLong("last_opened_"+key,System.currentTimeMillis())
            .putInt("opened_"+key,Math.min(2000000000,config.getInt("opened_"+key,0)+1)).apply();
    }

    private boolean returningFromApp;
    // Explicit, same-package components are resolved only when opened. Avoid
    // ART resolving unrelated large built-in activity classes while verifying HOME.
    private Intent localActivity(String className){
        return new Intent().setClassName(getPackageName(),className);
    }
    private void startModule(Intent intent){
        // Give each module an actual launcher-style task root, not HOME's
        // task. A stable document identity resumes the same task from Recents.
        ComponentName component=intent.getComponent();
        if(component==null)throw new IllegalArgumentException("Explicit module required");
        intent.setAction(Intent.ACTION_VIEW);
        if(intent.getData()==null)intent.setData(Uri.parse("dedsec-module:"+component.getClassName()));
        intent.setFlags((intent.getFlags()&~(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS|Intent.FLAG_ACTIVITY_NO_HISTORY|Intent.FLAG_ACTIVITY_CLEAR_TASK))|Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_RETAIN_IN_RECENTS);
        // Chaquopy runs a single interpreter in scriptconsole. Do not create
        // concurrent script activities which would overwrite its bridge.
        if(!component.getClassName().equals("com.dedsec.applauncher.OriginalScriptActivity"))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT);
        DrawerDialog source=drawer;
        if(source!=null)source.resumeAfterModule=source.isShowing()
            &&source.getWindow().getDecorView().getVisibility()==View.VISIBLE;
        // Detach before the external task takes focus, including a fast
        // launch -> HOME transition where onStop may never be delivered.
        boolean fromDrawer=source!=null&&source.resumeAfterModule;
        if(fromDrawer)source.parkWindow();
        returningFromApp=true;
        try{startActivity(intent);}catch(RuntimeException error){
            returningFromApp=false;
            if(source!=null)source.resumeAfterModule=false;
            if(fromDrawer&&drawer==source&&!isFinishing()&&!isDestroyed())source.reattach();
            throw error;
        }
    }

    private boolean moduleRemoved(String pkg){
        return !"com.dedsec.archive".equals(pkg)&&config.getBoolean("removed_module_"+pkg,false);
    }
    private void restoreStandalone(){
        try{
            String[] files=getAssets().list("restore");
            if(files==null||files.length==0)return;
            java.util.Arrays.sort(files);
            new AlertDialog.Builder(this).setTitle(greek()?"Εγκατάσταση εφαρμογής":"Install standalone app")
                .setItems(files,(d,index)->installBundledApk("restore",files[index])).show();
        }catch(java.io.IOException error){Toast.makeText(this,error.getLocalizedMessage(),Toast.LENGTH_LONG).show();}
    }

    private static final java.util.concurrent.atomic.AtomicBoolean BUNDLED_INSTALL_BUSY=new java.util.concurrent.atomic.AtomicBoolean();
    private static final long INSTALL_CACHE_AGE=24L*60*60*1000;
    // Discovery worker only. Restrict cleanup to launcher-generated cache entries.
    private void pruneLauncherCache(java.util.Set<String> packages){
        try{
            java.io.File cache=getCacheDir();
            long stamp=getPackageManager().getPackageInfo(getPackageName(),0).lastUpdateTime;
            java.io.File[] files=cache.listFiles();
            if(files!=null)for(java.io.File f:files){
                if(!f.isFile())continue;
                String name=f.getName();
                if(name.startsWith("site-copy-")&&name.endsWith(".partial")&&System.currentTimeMillis()-f.lastModified()>INSTALL_CACHE_AGE)f.delete();
                else if(name.startsWith("tile-v1-icon-")||name.startsWith("tile-v1-label-")){
                    String pkg=name.substring(name.indexOf('-',8)+1);
                    if(!packages.contains(pkg)&&!name.endsWith(".new")&&!name.endsWith(".bak"))f.delete();
                }else if(name.matches("[0-9]+-dedsec_(survival|website)_snapshot[.]zip([.]partial)?")
                    &&(name.contains("_survival_")||!name.startsWith(stamp+"-")))f.delete();
            }
            if(BUNDLED_INSTALL_BUSY.compareAndSet(false,true)){
                try{cleanOldInstallerCache(new java.io.File(cache,"restore"));}
                finally{BUNDLED_INSTALL_BUSY.set(false);}
            }
        }catch(Exception ignored){/* A cache failure must never block app discovery. */}
    }
    private static long cleanOldInstallerCache(java.io.File directory){
        long removed=0;java.io.File[] files=directory.listFiles();if(files==null)return 0;
        long now=System.currentTimeMillis();
        for(java.io.File f:files){
            if(!f.isFile()||!f.getName().matches("[A-Za-z]+[.]apk|install[0-9]+[.]tmp"))continue;
            if(now-f.lastModified()<INSTALL_CACHE_AGE)continue;
            long length=f.length();if(f.delete())removed+=length;
        }
        return removed;
    }
    private static boolean verifiedInstaller(java.io.File file,long expected,String expectedHash){
        if(expected<=0||!file.isFile()||file.length()!=expected)return false;
        try(java.io.InputStream input=new java.io.BufferedInputStream(new java.io.FileInputStream(file))){
            java.security.MessageDigest digest=java.security.MessageDigest.getInstance("SHA-256");
            byte[] buffer=new byte[65536];int n;long read=0;
            while((n=input.read(buffer))!=-1){
                read+=n;if(read>expected)return false;
                digest.update(buffer,0,n);
            }
            StringBuilder hash=new StringBuilder();
            for(byte b:digest.digest())hash.append(String.format(Locale.ROOT,"%02x",b&255));
            return read==expected&&expectedHash.equals(hash.toString());
        }catch(Exception invalid){return false;}
    }
    private void installBundledApk(String area,String name){
        if(!("restore".equals(area)||"companions".equals(area))||!name.matches("[A-Za-z]+[.]apk"))return;
        if(!BUNDLED_INSTALL_BUSY.compareAndSet(false,true)){
            Toast.makeText(this,greek()?"Προετοιμάζεται ήδη μια εγκατάσταση":"An installation is already being prepared",Toast.LENGTH_SHORT).show();return;
        }
        final android.app.ProgressDialog progress=new android.app.ProgressDialog(this);
        progress.setMessage(greek()?"Προετοιμασία APK…":"Preparing offline APK…");progress.setProgressStyle(android.app.ProgressDialog.STYLE_HORIZONTAL);
        progress.setIndeterminate(true);progress.setCancelable(false);progress.show();
        new Thread(()->{
            try{
                java.io.File dir=new java.io.File(getCacheDir(),"restore");
                if(!dir.isDirectory()&&!dir.mkdirs())throw new java.io.IOException("Installer cache unavailable");
                cleanOldInstallerCache(dir);
                long expected=-1;String expectedHash="";
                if("companions".equals(area)){
                    try(java.io.InputStream manifest=getAssets().open("companions/manifest.json");
                        java.io.ByteArrayOutputStream data=new java.io.ByteArrayOutputStream()){
                        byte[] buffer=new byte[4096];int n;while((n=manifest.read(buffer))!=-1){if(data.size()+n>65536)throw new java.io.IOException("Companion manifest too large");data.write(buffer,0,n);}
                        org.json.JSONObject record=new org.json.JSONObject(data.toString("UTF-8")).getJSONObject("apps").getJSONObject(name.substring(0,name.length()-4));
                        expected=record.getLong("size");expectedHash=record.getString("sha256");
                    }
                    if(expected<=0||expected>300L*1024*1024||!expectedHash.matches("[0-9a-f]{64}"))throw new java.io.IOException("Invalid companion manifest");
                }
                final long required=expected;final long reserve=128L*1024*1024;
                android.os.StatFs space=new android.os.StatFs(dir.getAbsolutePath());
                java.io.File destination=new java.io.File(dir,name);
                if(verifiedInstaller(destination,required,expectedHash)){
                    space.restat(dir.getAbsolutePath());
                    if(space.getAvailableBytes()<required+reserve)throw new java.io.IOException(greek()?"Ανεπαρκής χώρος για εγκατάσταση":"Not enough installation storage");
                    destination.setLastModified(System.currentTimeMillis());
                }else{
                    if(space.getAvailableBytes()<(required>0?required*2+reserve:reserve))throw new java.io.IOException(greek()?"Ανεπαρκής χώρος για εγκατάσταση":"Not enough storage for APK and installation");
                    java.io.File tmp=java.io.File.createTempFile("install",".tmp",dir);
                    try{
                        java.security.MessageDigest digest=java.security.MessageDigest.getInstance("SHA-256");
                        long copied=0,lastUpdate=0;
                        try(java.io.InputStream in=getAssets().open(area+"/"+name);java.io.OutputStream out=new java.io.FileOutputStream(tmp)){
                            byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1){
                                if(required>0&&copied+n>required)throw new java.io.IOException("APK exceeds manifest size");
                                out.write(buf,0,n);digest.update(buf,0,n);copied+=n;
                                if(copied-lastUpdate>=2L*1024*1024){
                                    space.restat(dir.getAbsolutePath());
                                    if(space.getAvailableBytes()<reserve+(required>0?required:0))throw new java.io.IOException("Not enough installation storage");
                                    lastUpdate=copied;
                                    if(required>0){final int percent=(int)(copied*100/required);runOnUiThread(()->{if(!isDestroyed()){progress.setIndeterminate(false);progress.setMax(100);progress.setProgress(percent);}});}
                                }
                            }
                        }
                        if(required>0){
                            StringBuilder hash=new StringBuilder();for(byte b:digest.digest())hash.append(String.format(Locale.ROOT,"%02x",b&255));
                            if(copied!=required||!expectedHash.equals(hash.toString()))throw new java.io.IOException("Embedded APK integrity check failed");
                        }
                        java.nio.file.Files.move(tmp.toPath(),destination.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        destination.setLastModified(System.currentTimeMillis());
                    }finally{tmp.delete();}
                }
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing())return;
                    try{startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(OfflineApkProvider.uriForRestore(name),"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}
                    catch(Exception error){Toast.makeText(this,error.getLocalizedMessage(),Toast.LENGTH_LONG).show();}
                });
            }catch(Exception error){runOnUiThread(()->{pendingStoreApp=null;if(!isDestroyed())Toast.makeText(this,error.getLocalizedMessage(),Toast.LENGTH_LONG).show();});}
            finally{BUNDLED_INSTALL_BUSY.set(false);runOnUiThread(()->{if(progress.isShowing())progress.dismiss();});}
        },"BundledApkInstaller").start();
    }

    private final java.util.concurrent.atomic.AtomicBoolean cancelRepository=new java.util.concurrent.atomic.AtomicBoolean();
    private android.app.ProgressDialog repositoryProgress;
    private RepositoryApp pendingStoreApp;
    private TextView appComparison(RepositoryApp app){
        String other,en,el;
        switch(app.pkg){
            case "org.mozilla.fennec_fdroid":other="Chrome";en="Firefox extensions and tracking protection. Some Chrome-only sites may break.";el="Πρόσθετα Firefox και προστασία από παρακολούθηση. Πιθανά προβλήματα σε σελίδες μόνο για Chrome.";break;
            case "helium314.keyboard":other="Gboard";en="Offline typing and custom layouts. No built-in cloud voice typing.";el="Γραφή εκτός σύνδεσης και δικές σου διατάξεις. Χωρίς ενσωματωμένη φωνητική πληκτρολόγηση cloud.";break;
            case "net.thunderbird.android":other="Gmail";en="One inbox for multiple providers. Gmail categories work differently.";el="Ενιαία εισερχόμενα για πολλούς παρόχους. Οι κατηγορίες Gmail λειτουργούν διαφορετικά.";break;
            case "io.horizontalsystems.bankwallet":other="Trust Wallet";en="Self-custody across multiple chains. You must protect your recovery phrase. Check network support first.";el="Έχεις τα κλειδιά σε πολλά δίκτυα. Φύλαξε τη φράση ανάκτησης και έλεγξε τη συμβατότητα δικτύου.";break;
            case "com.termux.api":other="Tasker";en="Use device features in scripts. Requires Termux and Android permissions.";el="Λειτουργίες συσκευής σε σενάρια. Χρειάζεται Termux και άδειες Android.";break;
            case "com.termux.widget":other="Tasker widgets";en="Launch scripts from Home. Requires Termux and script setup.";el="Εκτέλεση από την αρχική. Χρειάζεται Termux και ρύθμιση σεναρίων.";break;
            case "com.termux.styling":other="Manual terminal themes";en="Quick fonts and colours. Only for Termux.";el="Εύκολη αλλαγή γραμματοσειρών και χρωμάτων. Μόνο για Termux.";break;
            case "com.termux.window":other="Split screen";en="Floating terminal. Requires Termux and overlay access.";el="Αιωρούμενο τερματικό. Χρειάζεται Termux και άδεια επικάλυψης.";break;
            default:other="Android Terminal Emulator";en="Install Linux packages. Some desktop software requires a separate environment.";el="Εγκατάσταση πακέτων Linux. Ορισμένα προγράμματα χρειάζονται ξεχωριστό περιβάλλον.";
        }
        TextView info=new TextView(this);
        info.setPadding(dp(22),dp(10),dp(22),dp(6));
        info.setTextSize(13);
        info.setText((greek()?"Εναλλακτική για ":"Alternative to ")+other+"\n"+(greek()?el:en));
        return info;
    }
    private void repositoryOptions(RepositoryApp app){
        String[] actions=greek()?new String[]{"Εγκατάσταση από αποθετήριο","Εγκατάσταση από F-Droid","Απεγκατάσταση"}:
            new String[]{"Install From Repository","Install From F-Droid Store","Uninstall"};
        new AlertDialog.Builder(this).setTitle(app.name).setView(appComparison(app)).setItems(actions,(dialog,index)->{
            if(index==0){
                new AlertDialog.Builder(this).setTitle(app.name)
                    .setMessage((greek()?"Λήψη από το GitHub και εγκατάσταση του ":"Download from GitHub and install ")+app.name+
                        String.format(Locale.getDefault()," (%.1f MB)?",app.bytes/1000000.0))
                    .setPositiveButton(greek()?"Ναι":"Yes",(d,w)->downloadRepositoryApp(app))
                    .setNegativeButton(greek()?"Όχι":"No",null).show();
            }else if(index==1)openStoreListing(app,true);
            else{
                try{
                    getPackageManager().getApplicationInfo(app.pkg,0);
                    startActivity(new Intent(Intent.ACTION_DELETE,Uri.parse("package:"+app.pkg)));
                }catch(PackageManager.NameNotFoundException missing){
                    LaunchEntry entry=installedByPackage.get("embedded:bundle."+app.pkg);
                    if(entry!=null)quickUninstall(entry);
                }catch(RuntimeException error){Toast.makeText(this,R.string.cannot_launch,Toast.LENGTH_SHORT).show();}
            }
        }).setNegativeButton(android.R.string.cancel,null).show();
    }
    private void openStoreListing(RepositoryApp app,boolean offerStore){
        try{
            getPackageManager().getApplicationInfo("org.fdroid.fdroid",0);
            for(String base:new String[]{"https://f-droid.org/packages/","market://details?id="}){
                Intent view=new Intent(Intent.ACTION_VIEW,Uri.parse(base+app.pkg)).setPackage("org.fdroid.fdroid");
                try{startActivity(view);return;}catch(android.content.ActivityNotFoundException ignored){}
            }
            Toast.makeText(this,greek()?"Δεν άνοιξε η σελίδα στο F-Droid":"Cannot open the app in F-Droid",Toast.LENGTH_LONG).show();
        }catch(PackageManager.NameNotFoundException missing){
            if(offerStore)new AlertDialog.Builder(this).setTitle("F-Droid")
                .setMessage(greek()?"Να εγκατασταθεί πρώτα το ενσωματωμένο F-Droid;":"Install the bundled F-Droid store first?")
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(greek()?"Ναι":"Yes",(d,w)->{
                    if(!BUNDLED_INSTALL_BUSY.get())pendingStoreApp=app;
                    installBundledApk("companions","FDroid.apk");
                }).show();
        }catch(RuntimeException e){Toast.makeText(this,R.string.cannot_launch,Toast.LENGTH_LONG).show();}
    }
    private void downloadRepositoryApp(RepositoryApp app){
        if(!BUNDLED_INSTALL_BUSY.compareAndSet(false,true)){
            Toast.makeText(this,greek()?"Εγκατάσταση σε εξέλιξη":"Installation in progress",Toast.LENGTH_SHORT).show();return;
        }
        cancelRepository.set(false);
        boolean el=greek();
        android.app.ProgressDialog progress=new android.app.ProgressDialog(this);
        repositoryProgress=progress;
        progress.setProgressStyle(android.app.ProgressDialog.STYLE_HORIZONTAL);
        progress.setTitle(app.name);
        progress.setMessage(el?"Λήψη και έλεγχος APK…":"Downloading and checking APK…");
        progress.setMax(100);
        progress.setCanceledOnTouchOutside(false);
        progress.setOnCancelListener(d->cancelRepository.set(true));
        progress.setButton(android.content.DialogInterface.BUTTON_NEGATIVE,getString(android.R.string.cancel),
            (d,w)->cancelRepository.set(true));
        progress.show();
        new Thread(()->{
            String failure=null;
            try{
                java.io.File dir=new java.io.File(getCacheDir(),"restore");
                if(!dir.isDirectory()&&!dir.mkdirs())throw new java.io.IOException();
                cleanOldInstallerCache(dir);
                java.io.File dest=new java.io.File(dir,app.file);
                boolean cached=verifiedInstaller(dest,app.bytes,app.sha256);
                if(dir.getUsableSpace()<(cached?1:2)*app.bytes+128L*1024*1024)
                    throw new java.io.EOFException("space");
                java.io.File apk=cached?dest:java.io.File.createTempFile("install",".tmp",dir);
                try{
                    if(!cached)app.fetch(apk,cancelRepository,pct->runOnUiThread(()->{
                        if(!isDestroyed()&&progress.isShowing())progress.setProgress(pct);
                    }));
                    if(cancelRepository.get())throw new java.io.InterruptedIOException();
                    if(!cached)java.nio.file.Files.move(apk.toPath(),dest.toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    android.content.pm.PackageInfo info=getPackageManager().getPackageArchiveInfo(dest.getAbsolutePath(),0);
                    if(info==null||!app.pkg.equals(info.packageName)){
                        dest.delete();throw new java.io.IOException("Wrong package");
                    }
                    dest.setLastModified(System.currentTimeMillis());
                }finally{if(!cached)apk.delete();}
            }catch(Exception error){
                if("space".equals(error.getMessage()))failure=el?"Ανεπαρκής χώρος αποθήκευσης":"Not enough free storage";
                else failure=el?"Αποτυχία λήψης ή ελέγχου. Δοκίμασε το F-Droid.":"Download or verification failed. Try F-Droid.";
            }
            final String message=failure;
            runOnUiThread(()->{
                BUNDLED_INSTALL_BUSY.set(false);repositoryProgress=null;
                if(isDestroyed()||isFinishing())return;
                if(progress.isShowing())progress.dismiss();
                if(cancelRepository.get())return;
                if(message!=null){Toast.makeText(this,message,Toast.LENGTH_LONG).show();return;}
                try{startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(OfflineApkProvider.uriForRestore(app.file),
                    "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}
                catch(RuntimeException e){Toast.makeText(this,R.string.cannot_launch,Toast.LENGTH_LONG).show();}
            });
        },"RepositoryInstaller").start();
    }

    private static boolean isCompanionPackage(String packageName){
        return RepositoryApp.find(packageName)!=null||companionInstaller(packageName)!=null;
    }

    private static String companionInstaller(String packageName){
        switch(packageName){
            case "org.fdroid.fdroid":return "FDroid.apk";
            default:return null;
        }
    }

    private void openCompanion(String pkg){
        Intent launch=getPackageManager().getLaunchIntentForPackage(pkg);
        if(launch!=null){try{startActivity(launch);recordOpened("embedded:bundle."+pkg);return;}catch(android.content.ActivityNotFoundException ignored){}}
        try{
            getPackageManager().getApplicationInfo(pkg,0);
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+pkg)));
            return;
        }catch(android.content.pm.PackageManager.NameNotFoundException missing){
            RepositoryApp app=RepositoryApp.find(pkg);
            if(app!=null){repositoryOptions(app);return;}
            String installer=companionInstaller(pkg);
            if(installer!=null)installBundledApk("companions",installer);
            else Toast.makeText(this,greek()?"Δεν υπάρχει ενσωματωμένο APK":"Bundled APK unavailable",Toast.LENGTH_LONG).show();
        }
    }
    private void manageModules(){
        java.util.List<DedSecCatalog.Item> items=new ArrayList<>(DedSecCatalog.APPS);
        items.removeIf(i->"com.dedsec.archive".equals(i.packageName));
        String[] names=new String[items.size()];boolean[] enabled=new boolean[items.size()];
        for(int i=0;i<items.size();i++){names[i]=items.get(i).name;enabled[i]=!moduleRemoved(items.get(i).packageName);}
        new AlertDialog.Builder(this).setTitle(greek()?"Επιλογή για επαναφορά · Αποεπιλογή για αφαίρεση":"Check to restore · Uncheck to remove")
            .setMultiChoiceItems(names,enabled,(dialog,i,on)->enabled[i]=on)
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(R.string.save,(dialog,w)->{
                SharedPreferences.Editor change=config.edit();
                for(int i=0;i<items.size();i++){
                    String pkg=items.get(i).packageName;
                    if(enabled[i]==moduleRemoved(pkg)){
                        change.putBoolean("removed_module_"+pkg,!enabled[i]);
                        dirtyPackages.add("embedded:"+pkg);
                    }
                }
                change.apply();refreshApps();
            }).show();
    }
    private void openEmbedded(String packageName){
        if(moduleRemoved(packageName)){
            Toast.makeText(this,greek()?"Επαναφορά από τις ρυθμίσεις":"Restore this app in launcher settings",Toast.LENGTH_SHORT).show();return;
        }
        if(GhostAppLock.protect(this,"embedded:"+packageName,()->openEmbeddedUnlocked(packageName)))return;
        openEmbeddedUnlocked(packageName);
    }
    private void openEmbeddedUnlocked(String packageName){
        limits().check("embedded:"+packageName,()->openEmbeddedAllowed(packageName));
    }
    private void openEmbeddedAllowed(String packageName){
        String key="embedded:"+packageName;
        try {
            launchEmbeddedModule(packageName);
            // Companions may open Android Settings or the installer instead.
            if(!packageName.startsWith("bundle."))recordOpened(key);
        }catch(Exception error){
            new AlertDialog.Builder(this)
                .setTitle(R.string.catalog)
                .setMessage(getString(R.string.error,
                    error.getMessage()==null?error.toString():error.getMessage()))
                .setPositiveButton(android.R.string.ok,null).show();
        }
    }
    private void launchEmbeddedModule(String packageName){
        if(DedSecCatalog.byPackage(packageName)==null)
            throw new SecurityException("Unknown embedded module");
        if("com.dedsec.projectwebsite".equals(packageName) ||
            "com.dedsec.offlinesurvival".equals(packageName)){
            Intent content=localActivity("com.dedsec.applauncher.OfflineContentActivity");
            content.putExtra("mode","com.dedsec.offlinesurvival".equals(packageName)?
                "survival":"website");
            content.setData(Uri.parse("dedsec-module:"+packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT);
            startModule(content);
            return;
        }
        if("com.dedsec.scriptsreader".equals(packageName)){startModule(localActivity("com.dedsec.scriptsreader.ReaderActivity"));return;}
        if(packageName.startsWith("bundle.")){openCompanion(packageName.substring(7));return;}
        if("script.smartnotes".equals(packageName)){startModule(localActivity("com.dedsec.applauncher.SmartNotesActivity").putExtra("launcher_language",greek()?"el":"en"));return;}
        if(packageName.startsWith("script.")){
            startModule(localActivity("com.dedsec.applauncher.OriginalScriptActivity").putExtra("script",packageName.substring(7)).putExtra("launcher_language",greek()?"el":"en"));
            return;
        }
        if("com.dedsec.fileexplorer".equals(packageName)){startModule(localActivity("com.dedsec.fileexplorer.ExplorerActivity").putExtra("launcher_language",greek()?"el":"en").putExtra("open_dashboard",true));return;}
        if("com.dedsec.antivirus".equals(packageName)){startModule(localActivity("com.dedsec.antivirus.AntiVirusActivity"));return;}
        if("com.dedsec.monitor".equals(packageName)){startModule(localActivity("com.dedsec.applauncher.AppMonitorActivity"));return;}
        if("com.dedsec.archive".equals(packageName)){startModule(localActivity("com.dedsec.applauncher.PreservationArchiveActivity"));return;}
        if("com.dedsec.ghostmode".equals(packageName)){
            startModule(localActivity("com.dedsec.applauncher.GhostModeActivity"));
            return;
        }
        if("com.dedsec.phonespecs".equals(packageName)){
            startModule(localActivity("com.dedsec.applauncher.PhoneSpecsActivity"));
            return;
        }
        if("com.dedsec.fk".equals(packageName)){
            startModule(localActivity("com.dedsec.applauncher.FKAssistantActivity"));
            return;
        }
        if("com.dedsec.terminal".equals(packageName)){
            startModule(localActivity("com.dedsec.terminal.TerminalActivity"));return;
        }
        if("com.dedsec.linuxenvironment".equals(packageName)){
            if(config.getBoolean("linux_local_terminal",false)){
                startModule(localActivity("com.dedsec.applauncher.LocalTerminalActivity"));return;
            }
            startModule(localActivity("com.dedsec.applauncher.LinuxVirtualMachineActivity").putExtra("auto_desktop",!config.getBoolean("linux_choose_profile",false)).putExtra("root_budget_verified",com.dedsec.fileexplorer.RootEntry.rootVerified()));return;
        }
        if("com.dedsec.androidsavior".equals(packageName)){
            startModule(localActivity("com.dedsec.androidsavior.SaviorActivity"));return;
        }
        if("com.dedsec.transfer".equals(packageName)){
            startModule(localActivity("com.dedsec.applauncher.DedSecTransferActivity"));
            return;
        }
        startModule(new Intent().setClassName(getPackageName(),packageName+".MainActivity"));
    }

    private void reconcileBuiltInFavorites(){
        if(!config.getBoolean(LauncherFavorites.AUTO,true))return;
        LinkedHashSet<String> seen=LauncherFavorites.parse(config.getString(LauncherFavorites.SEEN,""));
        ArrayList<String> catalog=new ArrayList<>();
        for(DedSecCatalog.Item item:DedSecCatalog.APPS){
            String key="embedded:"+item.packageName;
            if(!hidden.contains(key)&&!moduleRemoved(item.packageName))catalog.add(key);
        }
        boolean legacy=!config.contains(LauncherFavorites.SEEN)&&config.getBoolean("embedded_favorites_v334",false);
        String before=TextUtils.join("|",pinned);
        String oldSeen=TextUtils.join("|",seen);
        LinkedHashSet<String> added=LauncherFavorites.reconcile(pinned,seen,catalog,legacy);
        String after=TextUtils.join("|",pinned), nextSeen=TextUtils.join("|",seen);
        if(!before.equals(after)||!oldSeen.equals(nextSeen)||!config.contains(LauncherFavorites.SEEN)){
            android.content.SharedPreferences.Editor edit=config.edit();
            LauncherFolders.stageAdditions(this,edit,added);
            edit.putString("pinned",after).putString(LauncherFavorites.SEEN,nextSeen)
                .putBoolean("embedded_favorites_v334",true).putBoolean("explorer_favorite_v386",true)
                .putBoolean("preservation_favorite_seeded",true).putBoolean("monitor_favorite_seeded",true).apply();
        }
    }

    private void savePins() {
        config.edit().putString("pinned",TextUtils.join("|",pinned)).apply();
    }

    private void showFavoritesOrder(){
        ArrayList<String> selected=new ArrayList<>(pinned);
        ArrayList<String> captions=new ArrayList<>();
        for(String pkg:selected){
            String label=pkg;
            for(LaunchEntry app:installed)
                if(app.pkg.equals(pkg)){label=app.label;break;}
            captions.add(label);
        }
        if(captions.isEmpty()){
            Toast.makeText(this,R.string.no_favorites,Toast.LENGTH_SHORT).show();return;
        }
        new AlertDialog.Builder(this).setTitle(R.string.reorder_favorites)
            .setItems(captions.toArray(new String[0]),(d,index)->{
                String[] actions={getString(R.string.move_earlier),
                                  getString(R.string.move_later)};
                new AlertDialog.Builder(this).setTitle(captions.get(index))
                    .setItems(actions,(dialog,action)->{
                        int next=index+(action==0?-1:1);
                        if(next<0 || next>=selected.size())return;
                        Collections.swap(selected,index,next);
                        pinned.clear();pinned.addAll(selected);
                        config.edit().putBoolean("manual_favorites_v134",true).remove("manual_positions_v134").apply();
                        savePins();homePage=0;showHomeApps();
                        showFavoritesOrder();
                    }).show();
            }).setNegativeButton(R.string.close,null).show();
    }

    private void showFavoritePicker(){
        if(installed.isEmpty()){
            Toast.makeText(this,R.string.not_found,Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels=new String[installed.size()];
        boolean[] checked=new boolean[installed.size()];
        final LinkedHashSet<String> selection=new LinkedHashSet<>(pinned);
        for(int i=0;i<installed.size();i++){
            labels[i]=installed.get(i).label;
            checked[i]=selection.contains(installed.get(i).pkg);
        }
        new AlertDialog.Builder(this)
            .setTitle(R.string.manage_favorites)
            .setMultiChoiceItems(labels,checked,(dialog,which,isChecked)->{
                String key=installed.get(which).pkg;
                if(isChecked)selection.add(key);
                else selection.remove(key);
            })
            .setPositiveButton(R.string.continue_action,(dialog,which)->{
                pinned.clear();pinned.addAll(selection);
                savePins();homePage=0;showHomeApps();
            })
            .setNeutralButton(greek()?"Προσθήκη όλων των ενσωματωμένων":"Add all built-ins",(dialog,which)->{
                for(LaunchEntry entry:installed)if(entry.pkg.startsWith("embedded:"))selection.add(entry.pkg);
                pinned.clear();pinned.addAll(selection);
                savePins();homePage=0;showHomeApps();
            })
            .setNegativeButton(android.R.string.cancel,null).show();
    }

    private ArrayList<Integer> widgetIds(){
        ArrayList<Integer> ids=new ArrayList<>();
        for(String token:config.getString("widget_ids","").split(",")){
            if(token.isEmpty())continue;
            try{int id=Integer.parseInt(token);if(id>0 && !ids.contains(id))ids.add(id);}
            catch(NumberFormatException ignored){}
        }
        return ids;
    }
    private void saveWidgets(ArrayList<Integer> ids){
        config.edit().putString("widget_ids",TextUtils.join(",",ids)).apply();
    }
    private void addWidget(){
        if(widgetIds().size()>=6){
            Toast.makeText(this,R.string.widget_limit,Toast.LENGTH_LONG).show();
            return;
        }
        // Many OEMs no longer implement ACTION_APPWIDGET_PICK. Enumerate
        // providers ourselves and use Android's explicit bind consent.
        ArrayList<AppWidgetProviderInfo> providers=new ArrayList<>(widgetManager.getInstalledProviders());
        providers.sort((a,b)->String.valueOf(a.loadLabel(getPackageManager())).compareToIgnoreCase(String.valueOf(b.loadLabel(getPackageManager()))));
        if(providers.isEmpty()){
            Toast.makeText(this,greek()?"Δεν υπάρχουν διαθέσιμα widgets":"No available widgets",Toast.LENGTH_LONG).show();return;
        }
        android.widget.ArrayAdapter<AppWidgetProviderInfo> adapter=new android.widget.ArrayAdapter<AppWidgetProviderInfo>(this,android.R.layout.simple_list_item_1,providers){
            @Override public View getView(int position,View old,ViewGroup parent){
                AppWidgetProviderInfo info=getItem(position);
                LinearLayout row=new LinearLayout(HomeActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(12),dp(4),dp(12),dp(4));
                ImageView preview=new ImageView(HomeActivity.this);
                preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
                int density=getResources().getDisplayMetrics().densityDpi;
                Drawable image=info.loadPreviewImage(HomeActivity.this,density);
                preview.setImageDrawable(image==null?info.loadIcon(HomeActivity.this,density):image);
                row.addView(preview,new LinearLayout.LayoutParams(dp(96),dp(64)));
                TextView label=new TextView(HomeActivity.this);
                label.setPadding(dp(12),0,0,0);
                label.setText(info.loadLabel(getPackageManager())+"\n"+info.provider.getPackageName());
                row.addView(label);
                return row;
            }
        };
        new AlertDialog.Builder(this).setTitle(R.string.add_widget).setAdapter(adapter,(dialog,index)->bindSelectedWidget(providers.get(index)))
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private void bindSelectedWidget(AppWidgetProviderInfo info){
        discardPendingWidget();
        try{
            pendingWidget=widgetHost.allocateAppWidgetId();
            if(widgetManager.bindAppWidgetIdIfAllowed(pendingWidget,info.provider)){configureWidget(pendingWidget);return;}
            Intent bind=new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
            bind.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,pendingWidget);
            bind.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER,info.provider);
            startActivityForResult(bind,BIND_WIDGET);
        }catch(Exception error){
            discardPendingWidget();
            Toast.makeText(this,getString(R.string.error,error.getMessage()),Toast.LENGTH_LONG).show();
        }
    }
    private void discardPendingWidget(){
        if(pendingWidget!=-1){
            try{widgetHost.deleteAppWidgetId(pendingWidget);}catch(Exception ignored){}
            pendingWidget=-1;
        }
    }
    private void acceptWidget(int id){
        if(id<0||widgetManager.getAppWidgetInfo(id)==null){discardPendingWidget();return;}
        ArrayList<Integer> ids=widgetIds();
        if(!ids.contains(id))ids.add(id);
        saveWidgets(ids);
        if(widgetsOnHome){homePage=LauncherWidgetGrid.placeNew(this,id,homePage,columns,rows,ids);showHomeApps();}
        pendingWidget=-1;
        if(settingsDialog!=null&&settingsDialog.isShowing())settingsDialog.dismiss();
        populateWidgets();
    }
    private void configureWidget(int id){
        AppWidgetProviderInfo info=widgetManager.getAppWidgetInfo(id);
        if(info==null){discardPendingWidget();return;}
        if(info.configure==null || (Build.VERSION.SDK_INT>=31&&(info.widgetFeatures&AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL)!=0)){acceptWidget(id);return;}
        Intent configure=new Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE);
        configure.setComponent(info.configure);
        configure.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
        try{startActivityForResult(configure,CONFIG_WIDGET);}
        catch(Exception error){discardPendingWidget();Toast.makeText(this,getString(R.string.error,error.getMessage()),Toast.LENGTH_LONG).show();}
    }
    private void enableWidgetGrid(){
        widgetsOnHome=true;
        ArrayList<Integer> placed=new ArrayList<>();
        for(int id:widgetIds())if(config.contains("widget_grid_"+id+"_page"))placed.add(id);
        for(int id:widgetIds())if(!placed.contains(id)){
            LauncherWidgetGrid.placeNew(this,id,homePage,columns,rows,placed);
            placed.add(id);
        }
        config.edit().putBoolean("widgets_on_home",true).apply();
    }
    private void resizeWidget(int id){
        String[] sizes={getString(R.string.widget_size_small),
            getString(R.string.widget_size_medium),getString(R.string.widget_size_large)};
        new AlertDialog.Builder(this).setTitle(R.string.resize_widget)
            .setItems(sizes,(dialog,index)->{
                int[] widths={180,250,320};
                int[] heights={110,135,220};
                config.edit().putInt("widget_width_"+id,widths[index])
                    .putInt("widget_height_"+id,heights[index]).apply();
                populateWidgets();
            }).setNegativeButton(R.string.close,null).show();
    }
    private void removeWidget(int id){
        ArrayList<Integer> remaining=widgetIds();
        remaining.remove(Integer.valueOf(id));
        saveWidgets(remaining);
        config.edit().remove("widget_width_"+id)
            .remove("widget_height_"+id).apply();
        LauncherWidgetGrid.remove(this,id);
        try{widgetHost.deleteAppWidgetId(id);}catch(Exception ignored){}
        populateWidgets();
    }

    private void widgetHomeMenu(int id){
        if(layoutLocked){Toast.makeText(this,R.string.layout_locked_tip,Toast.LENGTH_SHORT).show();return;}
        new AlertDialog.Builder(this)
            .setTitle(R.string.widget_placement)
            .setItems(new String[]{getString(R.string.widget_move),
                    getString(R.string.remove_widget)},(dialog,option)->{
                if(option==0){
                    LauncherWidgetGrid.configure(this,id,columns,rows,this::showHomeApps);
                }else{
                    new AlertDialog.Builder(this)
                        .setMessage(R.string.remove_widget)
                        .setPositiveButton(R.string.remove_widget,
                            (d,w)->removeWidget(id))
                        .setNegativeButton(android.R.string.cancel,null).show();
                }
            }).setNegativeButton(R.string.close,null).show();
    }

    private void updateWidgetSize(int id,Bundle options){
        Bundle previous=widgetManager.getAppWidgetOptions(id);
        for(String key:options.keySet())if(previous.getInt(key,-1)!=options.getInt(key)){
            widgetManager.updateAppWidgetOptions(id,options);return;
        }
    }
    private void populateWidgets(){
        if(widgetList==null || config==null)return;
        if(widgetsOnHome&&search!=null&&!search.getText().toString().trim().isEmpty()){
            if(homeWidgetLayer!=null)homeWidgetLayer.setVisibility(View.GONE);
            return;
        }
        widgetsDeferred=false;
        widgetList.removeAllViews();
        if(homeWidgetLayer!=null)homeWidgetLayer.removeAllViews();
        ArrayList<Integer> saved=widgetIds(),valid=new ArrayList<>();
        int maxHeight=110;
        for(int id:saved){
            AppWidgetProviderInfo info;
            try{info=widgetManager.getAppWidgetInfo(id);}
            catch(RuntimeException unavailable){valid.add(id);widgetsDeferred=true;continue;}
            if(info==null){
                // During package updates a bound widget can temporarily have no provider.
                // Keep its slot until the host confirms that the ID is gone.
                int[] hosted=null;
                try{hosted=widgetHost.getAppWidgetIds();}catch(RuntimeException unavailable){}
                if(LauncherRefreshPolicy.keepWidget(id,hosted)){valid.add(id);widgetsDeferred=true;}
                continue;
            }
            valid.add(id);
            try{
                if(widgetsOnHome){
                    if(homeWorkspaceFrame==null || homeWidgetLayer==null ||
                        homeWorkspaceFrame.getWidth()<=0 || homeWorkspaceFrame.getHeight()<=0)
                        continue;
                    int page=LauncherWidgetGrid.get(this,id,"page",0);
                    if(page!=homePage)continue;
                    int maxX=columns*2,maxY=rows*2;
                    int x=clamp(LauncherWidgetGrid.get(this,id,"x",0),0,maxX-1);
                    int y=clamp(LauncherWidgetGrid.get(this,id,"y",0),0,maxY-1);
                    int w=clamp(LauncherWidgetGrid.get(this,id,"w",4),1,maxX-x);
                    int h=clamp(LauncherWidgetGrid.get(this,id,"h",3),1,maxY-y);
                    int fullWidth=homeWorkspaceFrame.getWidth();
                    int fullHeight=homeWorkspaceFrame.getHeight();
                    int left=Math.round(x*fullWidth/(float)maxX);
                    int top=Math.round(y*fullHeight/(float)maxY);
                    int width=Math.max(dp(44),Math.round(w*fullWidth/(float)maxX));
                    int height=Math.max(dp(44),Math.round(h*fullHeight/(float)maxY));
                    width=Math.min(width,fullWidth-left);
                    height=Math.min(height,fullHeight-top);
                    AppWidgetHostView widget=widgetHost.createView(this,id,info);
                    GradientDrawable rounded=new GradientDrawable();
                    rounded.setColor(Color.TRANSPARENT);
                    rounded.setCornerRadius(dp(widgetCornerRadius));
                    widget.setBackground(rounded);
                    widget.setClipToOutline(widgetCornerRadius>0);
                    widget.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
                    android.os.Bundle options=new android.os.Bundle();
                    float density=getResources().getDisplayMetrics().density;
                    int realWidth=LauncherRefreshPolicy.pixelsToDp(width,density);
                    int realHeight=LauncherRefreshPolicy.pixelsToDp(height,density);
                    options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,realWidth);
                    options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,realHeight);
                    options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,realWidth);
                    options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,realHeight);
                    updateWidgetSize(id,options);
                    WidgetTile tile=new WidgetTile(this,id,columns,rows,this::populateWidgets);
                    tile.addView(widget,new FrameLayout.LayoutParams(-1,-1));
                    tile.configure(info,()->widgetHomeMenu(id));
                    FrameLayout.LayoutParams location=new FrameLayout.LayoutParams(width,height);
                    location.leftMargin=left;
                    location.topMargin=top;
                    homeWidgetLayer.addView(tile,location);
                    continue;
                }
                int width=clamp(config.getInt("widget_width_"+id,250),180,320);
                int height=clamp(config.getInt("widget_height_"+id,135),110,220);
                maxHeight=Math.max(maxHeight,height);
                AppWidgetHostView widget=widgetHost.createView(this,id,info);
                GradientDrawable widgetOutline=new GradientDrawable();
                widgetOutline.setColor(Color.TRANSPARENT);
                widgetOutline.setCornerRadius(dp(widgetCornerRadius));
                widget.setBackground(widgetOutline);
                widget.setClipToOutline(widgetCornerRadius>0);
                widget.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
                android.os.Bundle options=new android.os.Bundle();
                options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,width);
                options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,height);
                options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,width);
                options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,height);
                updateWidgetSize(id,options);
                LinearLayout column=new LinearLayout(this);
                column.setOrientation(LinearLayout.VERTICAL);
                column.setPadding(dp(3),dp(4),dp(6),dp(4));
                column.addView(widget,new LinearLayout.LayoutParams(dp(width),dp(height)));
                LinearLayout controls=new LinearLayout(this);
                controls.setGravity(Gravity.CENTER_VERTICAL);
                Button place=button("↗");
                place.setContentDescription(getString(R.string.widget_move));
                place.setOnClickListener(v->{
                    if(layoutLocked){Toast.makeText(this,R.string.layout_locked_tip,Toast.LENGTH_SHORT).show();return;}
                    enableWidgetGrid();
                    homePage=LauncherWidgetGrid.get(this,id,"page",0);
                    buildHome();showHomeApps();
                });
                controls.addView(place,new LinearLayout.LayoutParams(dp(42),dp(48)));
                Button resize=button(getString(R.string.resize_widget));
                resize.setTextSize(10);
                resize.setOnClickListener(v->resizeWidget(id));
                controls.addView(resize,new LinearLayout.LayoutParams(0,dp(48),1));
                Button remove=button(getString(R.string.remove_widget));
                remove.setTextSize(10);
                remove.setOnClickListener(v->removeWidget(id));
                controls.addView(remove,new LinearLayout.LayoutParams(0,dp(48),1));
                column.addView(controls,new LinearLayout.LayoutParams(-1,dp(48)));
                widgetList.addView(column);
            }catch(Exception ignored){}
        }
        if(valid.size()!=saved.size())saveWidgets(valid);
        ViewGroup.LayoutParams layout=widgetStrip.getLayoutParams();
        if(layout!=null){
            layout.height=dp(maxHeight+61);
            widgetStrip.setLayoutParams(layout);
        }
        widgetStrip.setVisibility(widgetsOnHome || widgetList.getChildCount()==0?
            View.GONE:View.VISIBLE);
    }

    private void addLayoutReset(LinearLayout body){
        Button reset=button(greek()?"Επαναφορά αρχικής και συρταριού":"Reset Home and drawer");
        reset.setOnClickListener(v->new AlertDialog.Builder(this).setTitle(reset.getText())
            .setMessage(greek()?"Θα αντικατασταθούν οι φάκελοι, τα αγαπημένα, οι κατηγορίες, το dock και οι θέσεις. Οι κρυφές εφαρμογές και η συντόμευση του Unstoppable Wallet θα εμφανιστούν ξανά. Οι εφαρμογές, τα δεδομένα και τα αντίγραφα ασφαλείας παραμένουν.":"Replace folders, favorites, categories, dock and positions? Hidden apps and the Unstoppable Wallet shortcut will be visible again. Apps, app data and backups are kept.")
            .setPositiveButton(R.string.reset,(d,w)->resetHomeLayout())
            .setNegativeButton(android.R.string.cancel,null).show());
        body.addView(reset,new LinearLayout.LayoutParams(-1,-2));
    }
    private void resetHomeLayout(){
        boolean sync=config.getBoolean(LauncherFavorites.AUTO,true);
        SharedPreferences.Editor edit=config.edit();
        String keys="folders pinned hidden fdroid_group_v138 builtin_groups_v2 repository_folders_v1 repository_shortcuts_v1 standalone_apps_v1 termux_family_v1 termux_family_v2 builtin_favorites_seen embedded_favorites_v334 manual_positions_v134 manual_favorites_v134 workspace_pages workspace_slots free_layout lock_layout columns rows grid_gap compact_home icon_size text home_label_lines drawer drawer_columns drawer_icon_size drawer_label_size drawer_labels drawer_label_lines drawer_scroll_mode drawer_gap drawer_groups drawer_manual_order drawer_sections drawer_selection drawer_sort drawer_show_search drawer_show_tabs dock_apps dock_slots dock_page dock_height dock_icon_size show_dock show_dock_apps show_drawer_button show_page_indicator layout_preserve_missing dashboard_width_percent dashboard_telemetry_height dashboard_bottom butterfly_height widgets_on_home";
        for(String key:keys.split(" "))edit.remove(key);
        for(String key:config.getAll().keySet())if(key.startsWith("drawer_builtin_tab_")||key.startsWith("widget_grid_")||key.startsWith("widget_width_")||key.startsWith("widget_height_")||key.startsWith("label_folder:")||key.startsWith("folder_icon_"))edit.remove(key);
        LauncherFolders.stageWalletReset(this,edit,true);
        edit.putBoolean(LauncherFavorites.AUTO,true).apply();
        pinned.clear();hidden.clear();
        reconcileBuiltInFavorites();LauncherFolders.seedRepositoryFolders(this);
        config.edit().putBoolean(LauncherFavorites.AUTO,sync).apply();
        homePage=0;drawerSelection="tab:0";pendingDrawerState=null;
        columns=4;rows=5;enableWidgetGrid();
        if(settingsDialog!=null)settingsDialog.dismiss();
        if(drawer!=null)drawer.dismiss();
        recreate();
    }
    private void saveHidden(){
        config.edit().putString("hidden",TextUtils.join("|",hidden)).apply();
    }

    private void hideApp(LaunchEntry e){
        hidden.add(e.pkg);
        saveHidden();
        refreshFolderLayout();
        Toast.makeText(this,(greek()?"Αποκρύφτηκε: ":"Hidden: ")+e.label,Toast.LENGTH_SHORT).show();
    }

    private void manageHiddenApps(){
        ArrayList<LaunchEntry> hiddenEntries=new ArrayList<>();
        for(LaunchEntry entry:installed)
            if(hidden.contains(entry.pkg))hiddenEntries.add(entry);
        if(hiddenEntries.isEmpty()){
            Toast.makeText(this,R.string.no_hidden_apps,Toast.LENGTH_SHORT).show();
            return;
        }
        String[] titles=new String[hiddenEntries.size()];
        for(int i=0;i<titles.length;i++)titles[i]=hiddenEntries.get(i).label;
        new AlertDialog.Builder(this)
            .setTitle(R.string.manage_hidden_apps)
            .setItems(titles,(dialog,index)->{
                hidden.remove(hiddenEntries.get(index).pkg);
                saveHidden();
                refreshFolderLayout();
            })
            .setNegativeButton(R.string.close,null).show();
    }

    private void placeOnWorkspace(LaunchEntry app){
        if(layoutLocked){
            Toast.makeText(this,R.string.layout_locked_tip,Toast.LENGTH_SHORT).show();
            return;
        }
        if(!app.pkg.startsWith("folder:") && !pinned.contains(app.pkg)){
            pinned.add(app.pkg);
            savePins();
        }
        if(!freeLayout){
            freeLayout=true;
            config.edit().putBoolean("free_layout",true).apply();
        }
        int count=Math.max(1,Math.min(LauncherWorkspace.MAX_PAGES,
            Math.max(config.getInt("workspace_pages",1),homePageCount+1)));
        String[] pages=new String[count];
        for(int i=0;i<count;i++)pages[i]=getString(R.string.workspace_page)+" "+(i+1);
        new AlertDialog.Builder(this).setTitle(R.string.place_on_home)
            .setItems(pages,(dialog,page)->{
                int perPage=Math.max(1,columns*rows);
                String[] cells=new String[perPage];
                for(int i=0;i<perPage;i++){
                    cells[i]=getString(R.string.workspace_row)+" "+(i/columns+1)
                        +" • "+getString(R.string.workspace_column)+" "+(i%columns+1);
                }
                new AlertDialog.Builder(this).setTitle(pages[page])
                    .setItems(cells,(d,index)->{
                        homePage=page;
                        config.edit().putInt("workspace_pages",Math.max(page+1,
                            config.getInt("workspace_pages",1))).apply();
                        // Refresh favorites before changing the selected slot.
                        if(!app.pkg.startsWith("folder:"))LauncherFolders.detach(this,app.pkg);
                        showHomeApps();
                        config.edit().putBoolean("manual_positions_v134",true).apply();
                        LauncherWorkspace.move(config,allHome,app.pkg,
                            page*perPage+index);
                        showHomeApps();
                    }).setNegativeButton(R.string.close,null).show();
            }).setNegativeButton(R.string.close,null).show();
    }

    private void showAppShortcuts(LaunchEntry entry){
        if(entry.pkg.startsWith("embedded:") || entry.pkg.startsWith("folder:"))return;
        try{
            LauncherApps launcherApps=(LauncherApps)getSystemService(Context.LAUNCHER_APPS_SERVICE);
            if(launcherApps==null || !launcherApps.hasShortcutHostPermission()){
                Toast.makeText(this,R.string.shortcuts_need_home,Toast.LENGTH_LONG).show();
                return;
            }
            LauncherApps.ShortcutQuery query=new LauncherApps.ShortcutQuery();
            query.setPackage(entry.pkg);
            query.setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC
                |LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                |LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
            List<ShortcutInfo> shortcuts=launcherApps.getShortcuts(query,
                android.os.Process.myUserHandle());
            if(shortcuts==null || shortcuts.isEmpty()){
                Toast.makeText(this,R.string.no_app_shortcuts,Toast.LENGTH_SHORT).show();
                return;
            }
            ArrayList<ShortcutInfo> entries=new ArrayList<>();
            ArrayList<String> labels=new ArrayList<>();
            for(ShortcutInfo shortcut:shortcuts){
                if(shortcut==null || !shortcut.isEnabled())continue;
                CharSequence caption=shortcut.getShortLabel();
                labels.add(caption==null?shortcut.getId():caption.toString());
                entries.add(shortcut);
                if(entries.size()>=20)break;
            }
            if(entries.isEmpty()){
                Toast.makeText(this,R.string.no_app_shortcuts,Toast.LENGTH_SHORT).show();
                return;
            }
            new AlertDialog.Builder(this).setTitle(R.string.app_shortcuts)
                .setItems(labels.toArray(new String[0]),(dialog,index)->{
                    ShortcutInfo shortcut=entries.get(index);
                    Runnable launch=()->{
                        try{launcherApps.startShortcut(shortcut.getPackage(),shortcut.getId(),null,null,shortcut.getUserHandle());}
                        catch(Exception e){Toast.makeText(this,getString(R.string.error,e.getMessage()),Toast.LENGTH_LONG).show();}
                    };
                    Runnable checked=()->limits().check(shortcut.getPackage(),launch);
                    if(!GhostAppLock.protect(this,shortcut.getPackage(),checked))checked.run();
                }).setNegativeButton(R.string.close,null).show();
        }catch(Exception error){
            Toast.makeText(this,getString(R.string.error,error.getMessage()),
                Toast.LENGTH_LONG).show();
        }
    }

    private ArrayList<LaunchEntry> visibleFolderApps(){
        ArrayList<LaunchEntry> result=new ArrayList<>();
        for(LaunchEntry entry:installed)if(!hidden.contains(entry.pkg))result.add(entry);
        return result;
    }
    void contextMenu(LaunchEntry e){
        if(e.pkg.startsWith("folder:")){
            String name=e.pkg.substring(7);
            String[] folderActions={getString(R.string.open),
                getString(LauncherAdvanced.dock(this).contains(e.pkg)?R.string.remove_from_dock:R.string.add_to_dock),
                getString(R.string.edit_group_members),getString(R.string.place_on_home),
                greek()?"Μετονομασία φακέλου":"Rename folder",
                greek()?"Χρώμα εικονιδίου":"Icon color",
                greek()?"Εικόνα φακέλου":"Folder image",
                getString(R.string.reset_app_icon),
                greek()?"Επαναφορά ονόματος":"Reset name",
                getString(R.string.icon_swipe_action),
                greek()?"Διαγραφή Φακέλου":"Delete folder"};
            new AlertDialog.Builder(this).setTitle(LauncherAdvanced.customLabel(this,e.pkg,e.label)).setItems(folderActions,(d,index)->{
                switch(index){
                    case 0:open(e);break;
                    case 1:LauncherAdvanced.toggleDock(this,e,this::renderDock);break;
                    case 2:LauncherFolders.edit(this,name,visibleFolderApps(),this::refreshFolderLayout);break;
                    case 3:placeOnWorkspace(e);break;
                    case 4:LauncherAdvanced.rename(this,e.pkg,e.label,this::refreshFolderLayout);break;
                    case 5:LauncherAdvanced.chooseIconColor(this,e.pkg,greek(),this::refreshFolderLayout);break;
                    case 6:chooseCustomIcon(e);break;
                    case 7:resetCustomIcon(e);break;
                    case 8:LauncherAdvanced.resetLabel(this,e.pkg,this::refreshFolderLayout);break;
                    case 9:LauncherAdvanced.setIconSwipe(this,e,installed,this::showHomeApps);break;
                    case 10:LauncherFolders.remove(this,name,this::refreshFolderLayout);break;
                }
            }).show();
            return;
        }
        boolean isPinned=pinned.contains(e.pkg);
        if(e.pkg.startsWith("embedded:")){
            String[] actions={getString(R.string.open),
                getString(isPinned?R.string.unpin:R.string.pin),
                getString(R.string.hide_app),getString(R.string.add_to_folder),
                getString(R.string.rename_app),
                getString(LauncherAdvanced.dock(this).contains(e.pkg)?
                    R.string.remove_from_dock:R.string.add_to_dock),
                getString(R.string.icon_swipe_action),
                getString(R.string.choose_app_icon),getString(R.string.reset_app_icon),
                getString(R.string.place_on_home),greek()?"Χρώμα εικονιδίου":"Icon color",
                greek()?"Επαναφορά ονόματος":"Reset name"};
            if(e.pkg.startsWith("embedded:bundle.")){
                String[] extended=java.util.Arrays.copyOf(actions,actions.length+(e.updatedAt>0?3:2));
                extended[actions.length]=greek()?"Αφαίρεση συντόμευσης":"Remove shortcut";
                if(e.updatedAt>0)extended[actions.length+2]=greek()?"Απεγκατάσταση αντιγράφου Android":"Uninstall installed Android copy";
                extended[actions.length+1]=RepositoryApp.tile(e.pkg)!=null?(greek()?"Επιλογές εγκατάστασης":"Installation options"):greek()?"Εγκατάσταση ενσωματωμένου APK":"Install bundled APK";
                actions=extended;
            }else if(!"embedded:com.dedsec.archive".equals(e.pkg)){
                actions=java.util.Arrays.copyOf(actions,actions.length+1);
                actions[actions.length-1]=greek()?"Αφαίρεση με διατήρηση δεδομένων":"Remove and keep data";
            }
            String[] menu=new String[actions.length+1];
            menu[0]=actions[0];
            menu[1]=greek()?"Πληροφορίες εφαρμογής":"App info";
            System.arraycopy(actions,1,menu,2,actions.length-1);
            new AlertDialog.Builder(this).setTitle(e.label).setItems(menu,(d,which)->{
                if(which==1){quickAppInfo(e);return;}
                int n=which>1?which-1:which;
                if(n==0)open(e);
                else if(n==2)hideApp(e);
                else if(n==3)LauncherFolders.addToFolder(this,e.pkg,this::refreshFolderLayout);
                else if(n==4)LauncherAdvanced.rename(this,e.pkg,e.label,this::refreshFolderLayout);
                else if(n==5)LauncherAdvanced.toggleDock(this,e,this::renderDock);
                else if(n==6)LauncherAdvanced.setIconSwipe(this,e,installed,this::showHomeApps);
                else if(n==7)chooseCustomIcon(e);
                else if(n==8)resetCustomIcon(e);
                else if(n==9)placeOnWorkspace(e);
                else if(n==10)LauncherAdvanced.chooseIconColor(this,e.pkg,greek(),this::refreshFolderLayout);
                else if(n==11)LauncherAdvanced.resetLabel(this,e.pkg,this::refreshFolderLayout);
                else if(n==13&&e.pkg.startsWith("embedded:bundle.")){
                    RepositoryApp app=RepositoryApp.tile(e.pkg);
                    if(app!=null){repositoryOptions(app);return;}
                    String installer=companionInstaller(e.pkg.substring("embedded:bundle.".length()));
                    if(installer!=null)installBundledApk("companions",installer);
                }
                else if(n==12)quickUninstall(e);
                else if(n==14&&e.pkg.startsWith("embedded:bundle.")){
                    String pkg=e.pkg.substring("embedded:bundle.".length());
                    try{
                        getPackageManager().getApplicationInfo(pkg,0);
                        startActivity(new Intent(Intent.ACTION_DELETE,Uri.parse("package:"+pkg)));
                    }catch(Exception missing){
                        Toast.makeText(this,greek()?"Δεν υπάρχει εγκατεστημένο αντίγραφο":"No installed copy available",Toast.LENGTH_SHORT).show();
                    }
                }
                else{
                    if(isPinned)pinned.remove(e.pkg);else pinned.add(e.pkg);
                    savePins();showHomeApps();
                }
            }).show();
            return;
        }
        String[] options={getString(R.string.open),
            getString(isPinned?R.string.unpin:R.string.pin),
            getString(R.string.hide_app),getString(R.string.add_to_folder),
            getString(R.string.rename_app),
            getString(LauncherAdvanced.dock(this).contains(e.pkg)?
                R.string.remove_from_dock:R.string.add_to_dock),
            getString(R.string.icon_swipe_action),
            greek()?"Πληροφορίες εφαρμογής":"App info",getString(R.string.permissions),
            getString(R.string.choose_app_icon),getString(R.string.reset_app_icon),
            getString(R.string.app_shortcuts),getString(R.string.place_on_home),greek()?"Απεγκατάσταση":"Uninstall",
            greek()?"Χρώμα εικονιδίου":"Icon color",greek()?"Επαναφορά ονόματος":"Reset name"};
        if(android.os.Build.VERSION.SDK_INT>=35&&DedSecCatalog.byPackage(e.pkg)!=null){
            options[13]=greek()?"Αρχειοθέτηση με διατήρηση δεδομένων":"Archive and keep data";
        }
        new AlertDialog.Builder(this).setTitle(e.label).setItems(options,(d,index)->{
            switch(index){
                case 0:open(e);break;
                case 1:
                    if(isPinned)pinned.remove(e.pkg);
                    else pinned.add(e.pkg);
                    savePins();showHomeApps();break;
                case 2:hideApp(e);break;
                case 3:LauncherFolders.addToFolder(this,e.pkg,this::refreshFolderLayout);break;
                case 4:LauncherAdvanced.rename(this,e.pkg,e.label,this::refreshFolderLayout);break;
                case 5:LauncherAdvanced.toggleDock(this,e,this::renderDock);break;
                case 6:LauncherAdvanced.setIconSwipe(this,e,installed,this::showHomeApps);break;
                case 7:quickAppInfo(e);break;
                case 8:
                    Intent details=localActivity("com.dedsec.applauncher.MainActivity");
                    details.putExtra("searchPackage",e.pkg);
                    startActivity(details);break;
                case 9:chooseCustomIcon(e);break;
                case 10:resetCustomIcon(e);break;
                case 11:showAppShortcuts(e);break;
                case 12:placeOnWorkspace(e);break;
                case 14:LauncherAdvanced.chooseIconColor(this,e.pkg,greek(),this::refreshFolderLayout);break;
                case 15:LauncherAdvanced.resetLabel(this,e.pkg,this::refreshFolderLayout);break;
                case 13:if(android.os.Build.VERSION.SDK_INT>=35&&DedSecCatalog.byPackage(e.pkg)!=null){
                    ArchiveStatusActivity.request(this,e.pkg);break;
                }
                quickUninstall(e);break;
            }
        }).show();
    }

    private boolean preInstalled(LaunchEntry entry){
        if(entry.pkg.startsWith("embedded:"))return true;
        if(!entry.pkg.startsWith("folder:"))return false;
        Set<String> members=LauncherFolders.read(this).get(entry.pkg.substring(7));
        if(members==null||members.isEmpty())return false;
        for(String pkg:members)if(!pkg.startsWith("embedded:"))return false;
        return true;
    }
    private void addDrawerSection(ArrayList<Object> rows,String label,ArrayList<LaunchEntry> entries){
        // Count distinct launchable applications, not the number of folder tiles.
        Set<String> applications=new HashSet<>();
        Map<String,LinkedHashSet<String>> folders=LauncherFolders.read(this);
        for(LaunchEntry entry:entries){
            if(entry.pkg.startsWith("folder:")){
                Set<String> members=folders.get(entry.pkg.substring(7));
                if(members!=null)for(String pkg:members)
                    if(installedByPackage.containsKey(pkg)&&!hidden.contains(pkg))applications.add(pkg);
            }else if(!entry.placeholder&&!entry.pkg.startsWith("result:")){
                applications.add(entry.pkg);
            }
        }
        rows.add(label+" · "+applications.size());
        if(entries.isEmpty())return;
        for(int i=0;i<entries.size();i+=drawerColumns)
            rows.add(new ArrayList<>(entries.subList(i,Math.min(entries.size(),i+drawerColumns))));
    }
    private String drawerMembershipState(){
        return pinned.toString()+"|"+hidden.toString()+"|"+LauncherFolders.read(this).toString();
    }
    private void hideDrawer(){
        if(drawer!=null)drawer.resumeAfterModule=false;
        if(drawer!=null&&drawer.isShowing()){
            drawer.hide();
            // Keep the filter and existing icon views until the user edits the search.
        }
    }
    private void disposeDrawerForTaskTransition(){
        Dialog old=drawer;
        if(old==null)return;
        drawer=null;
        drawerCatalogChanged=null;
        drawerResetSearch=null;
        drawerShown=null;
        old.dismiss();
        android.util.Log.i("DedSecDrawer","Disposed cached drawer at HOME task transition");
    }
    private void reopenDrawer(Dialog previous){
        if(drawer!=previous)return;
        disposeDrawerForTaskTransition();
        showDrawer();
    }
    private void showBuiltinTabs(Runnable updated){
        String[] labels={getString(R.string.drawer_tab_favorites),getString(R.string.drawer_tab_dedsec),
            getString(R.string.drawer_tab_folders),greek()?"Πρόσφατα":"Recents"};
        boolean[] checked=new boolean[labels.length];
        for(int i=0;i<checked.length;i++)checked[i]=config.getBoolean("drawer_builtin_tab_"+(i+1),true);
        new AlertDialog.Builder(this).setTitle(greek()?"Προεπιλεγμένες κατηγορίες":"Default categories")
            .setMultiChoiceItems(labels,checked,(d,index,on)->checked[index]=on)
            .setNegativeButton(android.R.string.cancel,null)
            .setNeutralButton(R.string.reset,(d,w)->{
                SharedPreferences.Editor change=config.edit();
                for(int i=0;i<checked.length;i++)change.remove("drawer_builtin_tab_"+(i+1));
                change.apply();updated.run();
            }).setPositiveButton(R.string.save,(d,w)->{
                SharedPreferences.Editor change=config.edit();
                for(int i=0;i<checked.length;i++)change.putBoolean("drawer_builtin_tab_"+(i+1),checked[i]);
                change.apply();updated.run();
            }).show();
    }
    private void showDrawer(){
        if(isFinishing()||isDestroyed())return;
        android.util.Log.i("DedSecDrawer","Open requested; HOME focus="+hasWindowFocus());
        if(drawer!=null){
            // A Dialog hidden with hide() can retain a WindowManager record
            // across task transitions. Explicitly show it; don't rely on the
            // framework's logical isShowing() flag as proof of visibility.
            drawer.reattach();
            if(drawerShown!=null)drawerShown.run();
            refreshVisibleBadges();
            android.util.Log.i("DedSecDrawer","Reused drawer views");
            return;
        }
        android.util.Log.i("DedSecDrawer","Created drawer views");
        DrawerDialog dialog=new DrawerDialog();
        dialog.setOnKeyListener((d,key,event)->{
            if(key!=android.view.KeyEvent.KEYCODE_BACK)return false;
            if(event.getAction()==android.view.KeyEvent.ACTION_UP&&!event.isCanceled())hideDrawer();
            return true;
        });
        dialog.getWindow();
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14),dp(18),dp(14),dp(14));
        root.setBackgroundColor(backgroundColor);

        LauncherSafeInsets.apply(root);
        FrameLayout drawerHeader=new FrameLayout(this);
        TextView title=text(getString(R.string.apps_drawer),24,true);
        title.setGravity(Gravity.CENTER);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        FrameLayout.LayoutParams centered=new FrameLayout.LayoutParams(-1,dp(52),Gravity.CENTER);
        centered.leftMargin=dp(52);centered.rightMargin=dp(104);
        drawerHeader.addView(title,centered);
        Button closeDrawer=button("×");
        closeDrawer.setTextSize(24);
        closeDrawer.setContentDescription(getString(R.string.close));
        closeDrawer.setOnClickListener(v->hideDrawer());
        Button drawerSettings=button("⚙");
        drawerSettings.setTextSize(24);
        drawerSettings.setContentDescription(getString(R.string.launcher_settings));
        drawerSettings.setOnClickListener(v->{dialog.dismiss();showSettings();});
        drawerHeader.addView(drawerSettings,
            new FrameLayout.LayoutParams(dp(52),dp(52),Gravity.START|Gravity.CENTER_VERTICAL));
        Button sortButton=button("⇅");sortButton.setTextSize(20);
        sortButton.setContentDescription(greek()?"Ταξινόμηση εφαρμογών":"Sort Apps");
        FrameLayout.LayoutParams sortParams=new FrameLayout.LayoutParams(dp(48),dp(52),Gravity.END|Gravity.CENTER_VERTICAL);
        sortParams.rightMargin=dp(52);drawerHeader.addView(sortButton,sortParams);
        drawerHeader.addView(closeDrawer,new FrameLayout.LayoutParams(dp(52),dp(52),Gravity.END|Gravity.CENTER_VERTICAL));
        if(hardware())drawerHeader.setBackground(LauncherHardwareSkin.plate(LauncherHardwareSkin.frame(lightTheme),LauncherHardwareSkin.line(lightTheme),true));
        root.addView(drawerHeader,new LinearLayout.LayoutParams(-1,dp(52)));
        EditText find=new EditText(this);
        find.setHint(R.string.search);
        find.setContentDescription(getString(R.string.search));
        find.setTextColor(foregroundColor);
        find.setHintTextColor(hintTextColor);
        find.setSingleLine(true);
        find.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        LinearLayout searchRow=new LinearLayout(this);searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.addView(find,new LinearLayout.LayoutParams(0,dp(55),1));
        Button clearSearch=button("×");clearSearch.setContentDescription(greek()?"Εκκαθάριση αναζήτησης":"Clear search");
        clearSearch.setOnClickListener(v->{if(find.length()>0)find.setText("");});
        searchRow.addView(clearSearch,new LinearLayout.LayoutParams(dp(44),dp(48)));
        Button universal=button("⌕");universal.setContentDescription(greek()?"Καθολική αναζήτηση":"Universal search");
        universal.setOnClickListener(v->showUniversalSearch(find.getText().toString()));
        searchRow.addView(universal,new LinearLayout.LayoutParams(dp(44),dp(48)));root.addView(searchRow,new LinearLayout.LayoutParams(-1,dp(55)));
        searchRow.setVisibility(config.getBoolean("drawer_show_search",true)?
            View.VISIBLE:View.GONE);
        // A direct native action stays reachable above the grid/keyboard when
        // a single result matches. AdapterView can swallow GridView tile taps
        // while the search EditText still owns the input method focus.
        Button quickOpen=button("");
        quickOpen.setVisibility(View.GONE);
        quickOpen.setAllCaps(false);
        root.addView(quickOpen,new LinearLayout.LayoutParams(-1,dp(48)));
        LinkedHashMap<String,LinkedHashSet<String>> userGroups=
            LauncherAdvanced.drawerGroups(this);
        final ArrayList<String> groupNames=new ArrayList<>(userGroups.keySet());
        int defaultTab=0;
        for(int i=1;i<DRAWER_USER_START;i++)
            if(drawerSelection.equals("tab:"+i)&&config.getBoolean("drawer_builtin_tab_"+i,true))defaultTab=i;
        for(int i=0;i<groupNames.size();i++)
            if(drawerSelection.equals("group:"+groupNames.get(i)))defaultTab=DRAWER_USER_START+i;
        final int[] drawerTab={defaultTab};
        GridView grid=new GridView(this);
        grid.setNumColumns(drawerColumns);
        grid.setHorizontalSpacing(dp(clamp(config.getInt("drawer_gap",8),0,24)));
        grid.setVerticalSpacing(dp(clamp(config.getInt("drawer_gap",8),0,24)));
        grid.setVerticalScrollBarEnabled(false);
        grid.setScrollingCacheEnabled(false);
        grid.setSmoothScrollbarEnabled(true);
        // Last icon labels must scroll fully above gesture/navigation bars.
        grid.setClipToPadding(false);
        grid.setPadding(0,0,0,dp(64));
        final ArrayList<LaunchEntry> matches=new ArrayList<>();
        // Keep a small bounded item-view cache. GridView rebinds existing
        // rows when scrolling; recreated icons would otherwise redraw many
        // expensive bitmap/vector resources on low-end devices.
        final int[] presentationRevision={0};
        final LinkedHashMap<String,View> viewCache=new LinkedHashMap<String,View>(
                32,.75f,true){
            @Override protected boolean removeEldestEntry(Map.Entry<String,View> entry){
                return size()>(memoryConstrained?12:24);
            }
        };
        BaseAdapter adapter=new BaseAdapter(){
            @Override public int getCount(){return matches.size();}
            @Override public Object getItem(int p){return matches.get(p);}
            @Override public long getItemId(int p){return p;}
            @Override public View getView(int p,View old,ViewGroup parent){
                LaunchEntry app=matches.get(p);
                String binding=presentationRevision[0]+":"+app.artworkBinding();
                if(old!=null && binding.equals(old.getTag()))return old;
                View cached=viewCache.get(binding);
                if(cached!=null && cached.getParent()==null)return cached;
                View result=tile(app,true);
                result.setTag(binding);
                viewCache.put(binding,result);
                return result;
            }
        };
        grid.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        // Attach only the selected presentation after its data is ready.
        final java.util.function.Consumer<LaunchEntry> launchFromDrawer=entry->{
            if(dialog.filterPending)return;
            // Release the search IME before starting the selected Activity.
            // An open IME could intercept first-row taps after filtering.
            find.clearFocus();
            android.view.inputmethod.InputMethodManager keyboard=
                (android.view.inputmethod.InputMethodManager)getSystemService(
                    Context.INPUT_METHOD_SERVICE);
            if(keyboard!=null && find.getWindowToken()!=null)
                keyboard.hideSoftInputFromWindow(find.getWindowToken(),0);
            open(entry);
        };
        grid.setOnItemClickListener((p,v,i,id)->{
            if(i>=0 && i<matches.size())launchFromDrawer.accept(matches.get(i));
        });
        grid.setOnItemLongClickListener((p,v,i,id)->{
            if(dialog.filterPending||i<0 || i>=matches.size())return false;
            LaunchEntry e=matches.get(i);
            showIconHoldMenu(e);return true;
        });
        final android.widget.ListView sectionList=new android.widget.ListView(this);
        sectionList.setDivider(null);sectionList.setDividerHeight(0);
        sectionList.setItemsCanFocus(true);
        sectionList.setSelector(android.R.color.transparent);
        sectionList.setClipToPadding(false);
        sectionList.setScrollingCacheEnabled(false);
        sectionList.setSmoothScrollbarEnabled(true);
        sectionList.setPadding(0,0,0,dp(24));
        final ArrayList<Object> sectionRows=new ArrayList<>();
        final LinkedHashMap<String,View> sectionCache=new LinkedHashMap<String,View>(8,.75f,true){
            @Override protected boolean removeEldestEntry(Map.Entry<String,View> entry){return size()>(memoryConstrained?7:10);}
        };
        final BaseAdapter sectionAdapter=new BaseAdapter(){
            @Override public int getCount(){return sectionRows.size();}
            @Override public Object getItem(int pos){return sectionRows.get(pos);}
            @Override public long getItemId(int pos){return pos;}
            @Override public boolean areAllItemsEnabled(){return false;}
            @Override public boolean isEnabled(int pos){return !(sectionRows.get(pos) instanceof String);}
            @Override public int getViewTypeCount(){return 2;}
            @Override public int getItemViewType(int pos){return sectionRows.get(pos) instanceof String?0:1;}
            @Override public View getView(int pos,View old,ViewGroup parent){
                Object item=sectionRows.get(pos);
                if(item instanceof String){
                    TextView header=old instanceof TextView?(TextView)old:text((String)item,15,true);
                    header.setText((String)item);
                    header.setTextColor(accentColor);header.setPadding(dp(6),dp(10),dp(6),dp(6));
                    header.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1,dp(42)));
                    return header;
                }
                @SuppressWarnings("unchecked") java.util.List<LaunchEntry> row=(java.util.List<LaunchEntry>)item;
                StringBuilder identity=new StringBuilder();for(LaunchEntry entry:row)identity.append(entry.artworkBinding()).append('\u001f');
                String binding=presentationRevision[0]+":"+identity.toString();
                if(old!=null&&binding.equals(old.getTag()))return old;
                View cached=sectionCache.get(binding);if(cached!=null&&cached.getParent()==null)return cached;
                LinearLayout line=new LinearLayout(HomeActivity.this);line.setOrientation(LinearLayout.HORIZONTAL);
                for(LaunchEntry entry:row){
                    View v=tile(entry,true);
                    int height=v.getLayoutParams().height;
                    LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,height,1);
                    int spacing=dp(clamp(config.getInt("drawer_gap",8),0,24));
                    cell.rightMargin=(line.getChildCount()<drawerColumns-1)?spacing:0;
                    cell.bottomMargin=spacing;
                    line.addView(v,cell);
                }
                for(int n=row.size();n<drawerColumns;n++){LinearLayout.LayoutParams filler=new LinearLayout.LayoutParams(0,1,1);filler.rightMargin=n<drawerColumns-1?dp(clamp(config.getInt("drawer_gap",8),0,24)):0;line.addView(new View(HomeActivity.this),filler);}
                line.setTag(binding);sectionCache.put(binding,line);
                return line;
            }
        };
        final ArrayList<LaunchEntry> allMatches=new ArrayList<>();
        final int[] drawerPage={0};
        LinearLayout pageBar=new LinearLayout(this);
        pageBar.setGravity(Gravity.CENTER);
        Button previousPage=button("‹");
        previousPage.setContentDescription(getString(R.string.gesture_previous_page));
        Button nextPage=button("›");
        nextPage.setContentDescription(getString(R.string.gesture_next_page));
        TextView drawerPageStatus=text("",14,true);
        drawerPageStatus.setGravity(Gravity.CENTER);
        pageBar.addView(previousPage,new LinearLayout.LayoutParams(dp(70),dp(46)));
        pageBar.addView(drawerPageStatus,new LinearLayout.LayoutParams(0,dp(46),1));
        pageBar.addView(nextPage,new LinearLayout.LayoutParams(dp(70),dp(46)));
        final String[] displayedSignature={null};
        final boolean[] preserveDrawerPosition={false};
        final Runnable displayPage=()->{
            StringBuilder signature=new StringBuilder();
            signature.append(presentationRevision[0]).append(':').append(drawerTab[0]).append(':').append(drawerPage[0]).append(':').append(drawerScrollMode).append(':').append(find.getText());
            for(LaunchEntry entry:allMatches)signature.append('|').append(entry.artworkBinding());
            String nextSignature=signature.toString();
            if(nextSignature.equals(displayedSignature[0]))return;
            displayedSignature[0]=nextSignature;
            android.util.Log.i("DedSecLayout","Drawer data render");
            int gridPosition=preserveDrawerPosition[0]?grid.getFirstVisiblePosition():0;
            int sectionPosition=preserveDrawerPosition[0]?sectionList.getFirstVisiblePosition():0;
            View firstSection=sectionList.getChildAt(0);
            int sectionOffset=preserveDrawerPosition[0]&&firstSection!=null?firstSection.getTop():0;
            matches.clear();
            int count=allMatches.size();
            boolean sections=drawerTab[0]==0 && drawerScrollMode!=1 &&
                config.getBoolean("drawer_sections",true);
            sectionList.setVisibility(sections?View.VISIBLE:View.GONE);
            grid.setVisibility(sections?View.GONE:View.VISIBLE);
            if(sections){
                // The hidden GridView must not retain a second catalog of tile views.
                if(grid.getAdapter()!=null)grid.setAdapter(null);
                viewCache.clear();
                sectionRows.clear();
                ArrayList<LaunchEntry> pre=new ArrayList<>(),user=new ArrayList<>();
                for(LaunchEntry entry:allMatches)(preInstalled(entry)?pre:user).add(entry);
                addDrawerSection(sectionRows,greek()?"Προεγκατεστημένες εφαρμογές":"Pre-Installed Apps",pre);
                addDrawerSection(sectionRows,greek()?"Εφαρμογές χρήστη":"User Installed Apps",user);
                if(sectionList.getAdapter()!=sectionAdapter)sectionList.setAdapter(sectionAdapter);
                else sectionAdapter.notifyDataSetChanged();
                sectionList.setSelectionFromTop(Math.max(0,Math.min(sectionPosition,sectionRows.size()-1)),sectionOffset);
                pageBar.setVisibility(View.GONE);
                return;
            }
            // Flat and paged modes likewise own only one live adapter.
            if(sectionList.getAdapter()!=null)sectionList.setAdapter(null);
            sectionCache.clear();
            sectionRows.clear();
            if(drawerScrollMode==1){
                int perPage=Math.max(drawerColumns*3,drawerColumns*4);
                int total=Math.max(1,(count+perPage-1)/perPage);
                drawerPage[0]=clamp(drawerPage[0],0,total-1);
                int start=drawerPage[0]*perPage;
                matches.addAll(allMatches.subList(start,Math.min(count,start+perPage)));
                drawerPageStatus.setText((drawerPage[0]+1)+" / "+total);
                previousPage.setEnabled(drawerPage[0]>0);
                nextPage.setEnabled(drawerPage[0]+1<total);
                pageBar.setVisibility(View.VISIBLE);
            }else{
                matches.addAll(allMatches);
                pageBar.setVisibility(View.GONE);
            }
            if(grid.getAdapter()!=adapter)grid.setAdapter(adapter);
            else adapter.notifyDataSetChanged();
            grid.setSelection(Math.max(0,Math.min(gridPosition,matches.size()-1)));
        };
        previousPage.setOnClickListener(v->{
            if(drawerPage[0]>0){drawerPage[0]--;displayPage.run();}
        });
        nextPage.setOnClickListener(v->{drawerPage[0]++;displayPage.run();});
        final float[] horizontalStart=new float[2];
        grid.setOnTouchListener((view,event)->{
            if(event.getActionMasked()==MotionEvent.ACTION_DOWN){
                horizontalStart[0]=event.getX();
                horizontalStart[1]=event.getY();
            }else if(event.getActionMasked()==MotionEvent.ACTION_UP){
                float dx=horizontalStart[0]-event.getX();
                float dy=horizontalStart[1]-event.getY();
                if(drawerScrollMode==1 &&
                    Math.abs(dx)>dp(70)&&Math.abs(dy)<dp(90)){
                    drawerPage[0]+=dx>0?1:-1;
                    displayPage.run();
                    return true;
                }
                // GridView sometimes only clears EditText focus on the first
                // filtered-result tap. Resolve a short, intentional tap from
                // the touched cell so it launches in one touch even with IME.
                if(Math.abs(dx)<dp(18)&&Math.abs(dy)<dp(18) &&
                    event.getEventTime()-event.getDownTime() <
                        android.view.ViewConfiguration.getLongPressTimeout()){
                    int item=grid.pointToPosition(
                        (int)event.getX(),(int)event.getY());
                    if(item>=0 && item<matches.size()){
                        launchFromDrawer.accept(matches.get(item));
                        return true;
                    }
                }
            }
            return false;
        });
        final Runnable refreshFiltered=()->{
            dialog.filterPending=false;
            allMatches.clear();
            String query=find.getText().toString().toLowerCase(Locale.ROOT).trim();
            UniversalSearchData.Query filter=query.isEmpty()?null:new UniversalSearchData.Query(query);
            Set<String> grouped=query.isEmpty()&&(drawerTab[0]==0||drawerTab[0]==2)?LauncherFolders.grouped(this):Collections.emptySet();
            for(LaunchEntry entry:installed){
                // Keep the optional wallet reachable directly as well as inside F-Droid Apps.
                if(hidden.contains(entry.pkg)||(grouped.contains(entry.pkg)&&!LauncherFolders.WALLET.equals(entry.pkg)))continue;
                if(drawerTab[0]==1 && !pinned.contains(entry.pkg))continue;
                if(drawerTab[0]==2 && !entry.pkg.startsWith("embedded:"))continue;
                if(drawerTab[0]==3)continue;
                if(drawerTab[0]==DRAWER_RECENTS && config.getLong("last_opened_"+entry.pkg,0)==0)continue;
                if(drawerTab[0]>=DRAWER_USER_START &&
                    !userGroups.get(groupNames.get(drawerTab[0]-DRAWER_USER_START)).contains(entry.pkg))continue;
                if(filter!=null && !filter.contains(entry.label) && !filter.contains(entry.pkg)
                    && !filter.contains(LauncherAdvanced.customLabel(this,entry.pkg,entry.label)))continue;
                allMatches.add(entry);
            }
            if(drawerTab[0]==0 || drawerTab[0]==2 || drawerTab[0]==3){
                for(String name:LauncherFolders.read(this).keySet()){
                    if(!query.isEmpty()&&name.equals(LauncherFolders.FDROID)&&allMatches.stream().anyMatch(a->a.pkg.startsWith("embedded:bundle.")))continue;
                    if(filter!=null&&!filter.contains(LauncherAdvanced.customLabel(this,"folder:"+name,name)))continue;
                    LaunchEntry folder=new LaunchEntry(name,"folder:"+name,getDrawable(android.R.drawable.ic_menu_agenda));
                    if(drawerTab[0]!=2||preInstalled(folder))allMatches.add(folder);
                }
            }
            if(drawerTab[0]==DRAWER_RECENTS){
                allMatches.sort((a,b)->Long.compare(config.getLong("last_opened_"+b.pkg,0),
                    config.getLong("last_opened_"+a.pkg,0)));
                if(allMatches.size()>24)allMatches.subList(24,allMatches.size()).clear();
            }else sortDrawer(allMatches);
            // Keep an explicit launch action outside GridView for one-result
            // searches, rather than forcing repeated taps on an adapter cell.
            if(!query.isEmpty() && allMatches.size()==1 &&
               !allMatches.get(0).pkg.startsWith("result:")){
                LaunchEntry onlyResult=allMatches.get(0);
                String openLabel=LauncherAdvanced.customLabel(this,onlyResult.pkg,onlyResult.label);
                quickOpen.setText(getString(R.string.open)+" · "+openLabel);
                quickOpen.setContentDescription(openLabel);
                quickOpen.setOnLongClickListener(v->{showIconHoldMenu(onlyResult);return true;});
                quickOpen.setOnClickListener(v->{
                    android.util.Log.i("DedSecDrawer","Quick open "+onlyResult.pkg);
                    launchFromDrawer.accept(onlyResult);
                });
                quickOpen.setVisibility(View.VISIBLE);
            }else{
                quickOpen.setOnLongClickListener(null);
                quickOpen.setVisibility(View.GONE);
            }
            if(drawerTab[0]==0 && !query.isEmpty()){
                String micro=LauncherSearchTools.result(query);
                if(micro!=null)allMatches.add(0,new LaunchEntry(micro,"result:"+micro,
                    getDrawable(android.R.drawable.ic_menu_info_details)));
            }
            if(!preserveDrawerPosition[0])drawerPage[0]=0;
            displayPage.run();
        };
        sortButton.setOnClickListener(v->new AlertDialog.Builder(this).setTitle(greek()?"Ταξινόμηση":"Sort Apps")
            .setSingleChoiceItems(drawerSortOptions(),drawerSort,(d,index)->{
                drawerSort=index;config.edit().putInt("drawer_sort",index).remove("manual_positions_v134").remove("manual_favorites_v134").apply();showHomeApps();refreshFiltered.run();d.dismiss();
            }).setNegativeButton(android.R.string.cancel,null).show());
        HorizontalScrollView categoryScroll=new HorizontalScrollView(this);
        categoryScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout categories=new LinearLayout(this);
        categories.setGravity(Gravity.CENTER_VERTICAL);
        ArrayList<String> labels=new ArrayList<>();
        labels.add(getString(R.string.drawer_tab_all));
        labels.add(getString(R.string.drawer_tab_favorites));
        labels.add(getString(R.string.drawer_tab_dedsec));
        labels.add(getString(R.string.drawer_tab_folders));
        labels.add(greek()?"Πρόσφατα":"Recents");
        labels.addAll(groupNames);
        final Button[] categoryButtons=new Button[labels.size()];
        for(int index=0;index<labels.size();index++){
            final int target=index;
            Button choice=button(labels.get(index));
            choice.setTextSize(12);
            categoryButtons[index]=choice;
            if(index>0&&index<DRAWER_USER_START&&!config.getBoolean("drawer_builtin_tab_"+index,true))choice.setVisibility(View.GONE);
            LinearLayout.LayoutParams item=new LinearLayout.LayoutParams(dp(108),dp(46));
            if(index>0)item.leftMargin=dp(5);
            categories.addView(choice,item);
            choice.setOnClickListener(v->{
                drawerTab[0]=target;
                drawerSelection=target<DRAWER_USER_START?"tab:"+target:"group:"+groupNames.get(target-DRAWER_USER_START);
                for(int n=0;n<categoryButtons.length;n++)
                    categoryButtons[n].setAlpha(n==target?1f:0.55f);
                refreshFiltered.run();
            });
            choice.setOnLongClickListener(v->{
                if(target>=DRAWER_USER_START){
                    LauncherAdvanced.editGroup(this,groupNames.get(target-DRAWER_USER_START),installed,()->reopenDrawer(dialog));
                }else if(target>0){
                    new AlertDialog.Builder(this).setTitle(labels.get(target))
                        .setItems(new String[]{greek()?"Απόκρυψη κατηγορίας":"Hide category"},(d,which)->{
                            config.edit().putBoolean("drawer_builtin_tab_"+target,false).apply();
                            reopenDrawer(dialog);
                        }).show();
                }else showBuiltinTabs(()->reopenDrawer(dialog));
                return true;
            });
            choice.setAlpha(index==drawerTab[0]?1f:0.55f);
        }
        Button manageCategories=button("+");
        manageCategories.setContentDescription(getString(R.string.manage_drawer_groups));
        manageCategories.setOnClickListener(v->new AlertDialog.Builder(this)
            .setTitle(getString(R.string.manage_drawer_groups))
            .setItems(new String[]{getString(R.string.manage_drawer_groups),greek()?"Προεπιλεγμένες κατηγορίες":"Default categories"},(d,n)->{
                if(n==0)LauncherAdvanced.manageGroups(this,installed,()->reopenDrawer(dialog));
                else showBuiltinTabs(()->reopenDrawer(dialog));
            }).show());
        categoryScroll.addView(categories);
        LinearLayout categoryBar=new LinearLayout(this);
        categoryBar.setGravity(Gravity.CENTER_VERTICAL);
        categoryBar.addView(categoryScroll,new LinearLayout.LayoutParams(0,dp(50),1));
        categoryBar.addView(manageCategories,new LinearLayout.LayoutParams(dp(48),dp(46)));
        root.addView(categoryBar,new LinearLayout.LayoutParams(-1,dp(50)));
        categoryBar.setVisibility(config.getBoolean("drawer_show_tabs",true)?
            View.VISIBLE:View.GONE);
        root.addView(grid,new LinearLayout.LayoutParams(-1,0,1));
        root.addView(sectionList,new LinearLayout.LayoutParams(-1,0,1));
        root.addView(pageBar,new LinearLayout.LayoutParams(-1,dp(46)));
        final android.os.Handler drawerSearchHandler=new android.os.Handler(android.os.Looper.getMainLooper());
        // The keyboard's Done/Enter key is a reliable activation path even
        // when an OEM IME obscures GridView and absorbs the first tap.
        // No arbitrary search result is opened: only an exact single match.
        find.setOnEditorActionListener((v,action,event)->{
            if(action==android.view.inputmethod.EditorInfo.IME_ACTION_DONE ||
                (event!=null && event.getKeyCode()==android.view.KeyEvent.KEYCODE_ENTER
                 && event.getAction()==android.view.KeyEvent.ACTION_DOWN)){
                if(dialog.filterPending){
                    drawerSearchHandler.removeCallbacks(refreshFiltered);
                    refreshFiltered.run();
                }
                android.util.Log.i("DedSecDrawer","IME Done; unique="+
                    (quickOpen.getVisibility()==View.VISIBLE));
                if(quickOpen.getVisibility()==View.VISIBLE){
                    quickOpen.performClick();
                }else{
                    find.clearFocus();
                    android.view.inputmethod.InputMethodManager keyboard=
                        (android.view.inputmethod.InputMethodManager)getSystemService(
                            Context.INPUT_METHOD_SERVICE);
                    if(keyboard!=null && find.getWindowToken()!=null)
                        keyboard.hideSoftInputFromWindow(find.getWindowToken(),0);
                }
                return true;
            }
            return false;
        });
        find.addTextChangedListener(new TextWatcher(){
            @Override public void beforeTextChanged(CharSequence s,int st,int c,int a){}
            @Override public void onTextChanged(CharSequence s,int st,int before,int c){
                drawerSearchHandler.removeCallbacks(refreshFiltered);
                // Invalidate the old action synchronously, including queued accessibility clicks.
                dialog.filterPending=true;
                quickOpen.setVisibility(View.GONE);
                quickOpen.setOnClickListener(null);
                quickOpen.setOnLongClickListener(null);
                quickOpen.setContentDescription(null);
                drawerSearchHandler.postDelayed(refreshFiltered,90);
            }
            @Override public void afterTextChanged(Editable s){}
        });
        final int[] anchor={-1,0,0};
        dialog.captureState=()->{
            if(dialog.isShowing())dialog.rememberPosition.run();
            Bundle state=new Bundle();
            String query=find.getText().toString();
            if(query.length()<=1024)state.putString("query",query);
            state.putInt("page",drawerPage[0]);
            state.putInt("row",anchor[0]);state.putInt("offset",anchor[1]);
            return state;
        };
        dialog.rememberPosition=()->{
            android.widget.AbsListView list=sectionList.getVisibility()==View.VISIBLE?sectionList:grid;
            View first=list.getChildAt(0);
            anchor[0]=first==null?-1:list.getFirstVisiblePosition();
            anchor[1]=first==null?0:first.getTop()-list.getListPaddingTop();
            anchor[2]=presentationRevision[0];
        };
        dialog.restorePosition=()->{
            android.widget.AbsListView list=sectionList.getVisibility()==View.VISIBLE?sectionList:grid;
            if(anchor[2]==presentationRevision[0]&&anchor[0]>=0&&anchor[0]<list.getCount())
                list.setSelectionFromTop(anchor[0],anchor[1]);
            anchor[0]=-1;
        };
        drawerShown=()->{
            if(drawerTab[0]==DRAWER_RECENTS||drawerSort==3||drawerSort==6){
                preserveDrawerPosition[0]=true;
                try{refreshFiltered.run();}finally{preserveDrawerPosition[0]=false;}
            }
        };
        dialog.restoreAfterLoad=()->{
            if(firstLoad||pendingDrawerState==null)return;
            Bundle saved=pendingDrawerState;pendingDrawerState=null;
            if(config.getBoolean("drawer_show_search",true)&&config.getBoolean(HISTORY,true)){
                find.setText(saved.getString("query",""));
                find.setSelection(find.length());
                drawerSearchHandler.removeCallbacks(refreshFiltered);
            }
            preserveDrawerPosition[0]=true;
            drawerPage[0]=Math.max(0,saved.getInt("page",0));
            try{refreshFiltered.run();}finally{preserveDrawerPosition[0]=false;}
            android.widget.AbsListView list=sectionList.getVisibility()==View.VISIBLE?sectionList:grid;
            int row=saved.getInt("row",-1);
            if(row>=0&&list.getCount()>0)list.setSelectionFromTop(Math.min(row,list.getCount()-1),saved.getInt("offset",0));
        };
        drawerHomeState=drawerMembershipState();
        drawerCatalogChanged=()->{
            android.util.Log.i("DedSecLayout","Drawer catalog render");
            drawerHomeState=drawerMembershipState();
            presentationRevision[0]++;
            viewCache.clear();
            sectionCache.clear();
            preserveDrawerPosition[0]=true;
            try{refreshFiltered.run();}finally{preserveDrawerPosition[0]=false;}
        };
        drawerResetSearch=()->{if(find.length()>0){find.setText("");find.clearFocus();root.requestFocus();}};
        refreshFiltered.run();
        FrameLayout drawerBackground=new FrameLayout(this);
        drawerBackground.setBackgroundColor(config.getBoolean("drawer_wallpaper",true)?wallpaperColor(wallpaper):backgroundColor);
        if(config.getBoolean("drawer_wallpaper",true)&&config.getBoolean("hardware_show_logo",true)&&wallpaperResource(wallpaper)!=0){
            ImageView drawerLogo=new ImageView(this);
            drawerLogo.setScaleType(wallpaperScale());
            Drawable homeLogo=wallpaperPreview==null?null:wallpaperPreview.getDrawable();
            if(homeLogo instanceof android.graphics.drawable.BitmapDrawable)
                drawerLogo.setImageBitmap(((android.graphics.drawable.BitmapDrawable)homeLogo).getBitmap());
            else drawerLogo.setImageBitmap(previewLogo(wallpaperResource(wallpaper),memoryConstrained?320:640));
            drawerBackground.addView(drawerLogo,new FrameLayout.LayoutParams(-1,-1));
            View dim=new View(this);
            int shade=lightTheme?255:0;dim.setBackgroundColor(Color.argb(wallpaperDim*255/100,shade,shade,shade));
            drawerBackground.addView(dim,new FrameLayout.LayoutParams(-1,-1));
        }
        root.setBackgroundColor(Color.TRANSPARENT);
        drawerBackground.addView(root,new FrameLayout.LayoutParams(-1,-1));
        // Keep the drawer itself focused until the user explicitly taps search.
        root.setFocusableInTouchMode(true);
        // The drawer already paints its own full-screen wallpaper and dim.
        // On constrained devices avoid a second compositor dim layer and
        // window transition surfaces behind this opaque full-screen drawer.
        {
            dialog.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            if(memoryConstrained||config.getBoolean("performance_mode",memoryConstrained))dialog.getWindow().setWindowAnimations(0);
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(backgroundColor));
        }
        dialog.setContentView(drawerBackground);
        dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        dialog.getWindow().setLayout(-1,-1);
        dialog.show();
        root.requestFocus();
        dialog.getWindow().setLayout(-1,-1);
        ActivityManager memory=(ActivityManager)getSystemService(Context.ACTIVITY_SERVICE);
        boolean lowRam=memoryConstrained||(memory!=null&&memory.isLowRamDevice());
        if(!lowRam && !config.getBoolean("performance_mode",memoryConstrained) &&
                config.getBoolean("drawer_animations",true)){
            int duration=clamp(config.getInt("drawer_animation_duration",115),
                0,300);
            if(duration>0){
                root.setAlpha(0f);
                root.animate().alpha(1f).setDuration(duration).start();
            }
        }
        dialog.releaseViews=()->{
            android.util.Log.i("DedSecDrawer","Disposed drawer views");
            drawerSearchHandler.removeCallbacksAndMessages(null);
            viewCache.clear();sectionCache.clear();
            grid.setAdapter(null);
            sectionList.setAdapter(null);
            if(drawer==dialog){drawer=null;drawerCatalogChanged=null;drawerResetSearch=null;drawerShown=null;}
        };
        drawer=dialog;
        dialog.restoreAfterLoad.run();
    }

    private void showCatalog(){
        Dialog dialog=new Dialog(this,android.R.style.Theme_Material_NoActionBar);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14),dp(24),dp(14),dp(12));
        root.setBackgroundColor(backgroundColor);
        root.addView(text(getString(R.string.catalog),23,true));
        root.addView(text(getString(R.string.catalog_note),13,false));
        ScrollView scroll=new ScrollView(this);
        LinearLayout listing=new LinearLayout(this);
        listing.setOrientation(LinearLayout.VERTICAL);
        for(DedSecCatalog.Item item:DedSecCatalog.APPS){
            if(moduleRemoved(item.packageName))continue;
            LinearLayout row=new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(2),dp(8),dp(2),dp(8));
            View icon=builtInIcon(item,dp(60));
            row.addView(icon,new LinearLayout.LayoutParams(dp(60),dp(60)));
            LinearLayout info=new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setPadding(dp(10),0,dp(4),0);
            info.addView(text(item.name,15,true));
            TextView sub=text(item.detail(greek()),12,false);
            sub.setTextColor(hintTextColor);
            info.addView(sub);
            info.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
            row.addView(info);
            Button action=button(getString(R.string.open));
            action.setContentDescription(item.name);
            action.setOnClickListener(v->{
                dialog.dismiss();
                openEmbedded(item.packageName);
            });
            row.addView(action,new LinearLayout.LayoutParams(dp(95),dp(48)));
            listing.addView(row);
            View line=new View(this);
            line.setBackgroundColor(0x553F3155);
            listing.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));
        }
        scroll.addView(listing);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        Button close=button(getString(R.string.close));
        close.setOnClickListener(v->dialog.dismiss());
        root.addView(close,new LinearLayout.LayoutParams(-1,dp(50)));
        dialog.setContentView(root);
        dialog.show();
        dialog.getWindow().setLayout(-1,-1);
    }

    private LauncherGridPreview gridPreview;
    private int sliderDefault(int title,int min){
        if(title==R.string.icon_size)return min==40?87:54;
        if(title==R.string.dashboard_opacity)return 85;
        if(title==R.string.grid_gap)return 8;
        if(title==R.string.home_side_padding)return 6;
        if(title==R.string.wallpaper_dimming)return 52;
        if(title==R.string.text_size||title==R.string.drawer_label_size)return 12;
        if(title==R.string.columns||title==R.string.drawer_columns)return 4;
        if(title==R.string.rows)return 5;
        if(title==R.string.icon_label_gap)return 3;
        if(title==R.string.dock_icon_size)return 42;
        if(title==R.string.dock_height)return 58;
        if(title==R.string.drawer_icon_size)return 54;
        if(title==R.string.drawer_item_spacing)return 8;
        if(title==R.string.drawer_animation_duration)return 115;
        if(title==R.string.widget_corner_radius)return 12;
        return min;
    }
    private boolean toggleDefault(int title){
        return (title==R.string.performance_mode&&memoryConstrained)||title==R.string.hardware_skin||title==R.string.hardware_logo||title==R.string.dashboard_butterfly
            ||title==R.string.dashboard_status||title==R.string.show_labels
            ||title==R.string.show_page_indicator||title==R.string.drawer_labels
            ||title==R.string.drawer_show_tabs||title==R.string.drawer_show_search
            ||title==R.string.drawer_animations||title==R.string.show_dock
            ||title==R.string.show_drawer_button||title==R.string.show_dock_apps||title==R.string.drawer_sections
            ||title==R.string.icon_borders||title==R.string.fk_bar_visible;
    }
    private int choiceDefault(int title){
        if(title==R.string.dashboard_style||title==R.string.home_label_lines||title==R.string.drawer_label_lines)return 1;
        if(title==R.string.gesture_up)return LauncherPersonalization.DRAWER;
        if(title==R.string.gesture_left)return LauncherPersonalization.NEXT_PAGE;
        if(title==R.string.gesture_right)return LauncherPersonalization.PREVIOUS_PAGE;
        return 0;
    }
    private Button resetSetting(Runnable reset){
        Button b=button(greek()?"Επαναφορά":"Reset");
        b.setContentDescription(greek()?"Επαναφορά προεπιλογής":"Reset to default");
        b.setOnClickListener(v->reset.run());return b;
    }
    private void settingRow(LinearLayout content,View control,Runnable reset){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(control,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(resetSetting(reset),new LinearLayout.LayoutParams(-2,dp(44)));
        content.addView(row,new LinearLayout.LayoutParams(-1,-2));
    }
    private void slider(LinearLayout content,int title,int min,int max,int value,
                        java.util.function.IntConsumer change){
        TextView text=text(getString(title)+": "+value,15,false);
        content.addView(text);
        SeekBar bar=new SeekBar(this);
        bar.setMax(max-min);
        bar.setProgress(value-min);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            private boolean dragging;
            @Override public void onProgressChanged(SeekBar b,int progress,boolean fromUser){
                int next=progress+min;
                text.setText(getString(title)+": "+next);
                if(gridPreview!=null){if(title==R.string.columns)gridPreview.setGrid(next,rows);else if(title==R.string.rows)gridPreview.setGrid(columns,next);}
                // Updating GridView and all icon Drawables for each drag pixel
                // made Settings and home gestures noticeably stutter.
                if(fromUser&&!dragging)change.accept(next);
            }
            @Override public void onStartTrackingTouch(SeekBar b){dragging=true;}
            @Override public void onStopTrackingTouch(SeekBar b){
                dragging=false;
                change.accept(b.getProgress()+min);
            }
        });
        settingRow(content,bar,()->{int v=clamp(sliderDefault(title,min),min,max);bar.setProgress(v-min);change.accept(v);});
    }

    private CheckBox toggle(LinearLayout content,int title,boolean initial,
                        java.util.function.Consumer<Boolean> apply){
        CheckBox box=new CheckBox(this);
        box.setText(title);
        box.setTextColor(foregroundColor);
        box.setTextSize(14);
        box.setChecked(initial);
        box.setOnCheckedChangeListener((v,value)->apply.accept(value));
        settingRow(content,box,()->box.setChecked(toggleDefault(title)));
        return box;
    }

    private boolean defaultHomeActive(){
        if(Build.VERSION.SDK_INT>=29){
            RoleManager rm=(RoleManager)getSystemService(Context.ROLE_SERVICE);
            if(rm!=null && rm.isRoleAvailable(RoleManager.ROLE_HOME))
                return rm.isRoleHeld(RoleManager.ROLE_HOME);
        }
        Intent home=new Intent(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        ResolveInfo selected=getPackageManager().resolveActivity(home,PackageManager.MATCH_DEFAULT_ONLY);
        return selected!=null && selected.activityInfo!=null
            && getPackageName().equals(selected.activityInfo.packageName);
    }

    private void showDefaultHomeGuide(){
        if(defaultHomeActive()){
            new AlertDialog.Builder(this).setTitle(R.string.set_default_launcher)
                .setMessage(R.string.already_default)
                .setPositiveButton(R.string.open_home_settings,(d,w)->startHomeSettings())
                .setNegativeButton(R.string.close,null).show();
            return;
        }
        new AlertDialog.Builder(this)
            .setTitle(R.string.set_default_launcher)
            .setMessage(R.string.default_home_guide)
            .setPositiveButton(R.string.continue_action,(d,w)->requestDefaultHome())
            .setNegativeButton(android.R.string.cancel,null).show();
    }

    private volatile int iconPackGeneration=0;
    private void loadIconPack(String packageName){
        final int generation=++iconPackGeneration;
        iconPackManager=new LauncherIconPacks(getApplicationContext(),packageName,()->{
            if(generation!=iconPackGeneration || isDestroyed() || isFinishing())return;
            artworkRevision++;originalIcons.evictAll();
            showHomeApps();
            renderDock();
            if(drawer!=null && drawer.isShowing())drawer.dismiss();
        });
    }

    private void selectIconPack(){
        final boolean[] cancelled={false};
        final AlertDialog progress=new AlertDialog.Builder(this)
            .setTitle(R.string.choose_icon_pack)
            .setView(new android.widget.ProgressBar(this))
            .setNegativeButton(android.R.string.cancel,
                (dialog,button)->cancelled[0]=true)
            .create();
        progress.setOnCancelListener(dialog->cancelled[0]=true);
        progress.show();
        final Context application=getApplicationContext();
        new Thread(()->{
            List<LauncherIconPacks.Pack> packs=LauncherIconPacks.installed(application);
            runOnUiThread(()->{
                if(progress.isShowing())progress.dismiss();
                if(cancelled[0] || isFinishing() || isDestroyed())return;
                showIconPackChooser(packs);
            });
        },"dedsec-iconpack-discovery").start();
    }

    private void showIconPackChooser(List<LauncherIconPacks.Pack> installedPacks){
        String[] builtin=LauncherBuiltInIconStyles.names(this);
        String[] choices=new String[1+builtin.length+installedPacks.size()];
        choices[0]=getString(R.string.default_icons);
        for(int i=0;i<builtin.length;i++)choices[1+i]=builtin[i];
        for(int i=0;i<installedPacks.size();i++)
            choices[1+builtin.length+i]=installedPacks.get(i).label;
        new AlertDialog.Builder(this).setTitle(R.string.choose_icon_pack)
            .setItems(choices,(dialog,index)->{
                String pkg=index==0?"":index<=builtin.length?
                    LauncherBuiltInIconStyles.key(index):
                    installedPacks.get(index-1-builtin.length).pkg;
                config.edit().putString("icon_pack",pkg)
                    .putBoolean(LauncherThemeIconGenerator.ENABLED,index!=0).apply();
                if(settingsDialog!=null && settingsDialog.isShowing() &&
                    automaticThemeIconsCheck!=null &&
                    automaticThemeIconsCheck.isChecked()!=(index!=0))
                    automaticThemeIconsCheck.setChecked(index!=0);
                loadIconPack(pkg);
                showHomeApps();
                renderDock();
                if(drawer!=null && drawer.isShowing())drawer.dismiss();
            }).setNegativeButton(android.R.string.cancel,null).show();
    }

    private void addChoice(LinearLayout body,int titleResource,String[] options,
                           int selected,java.util.function.Consumer<Integer> onSelect){
        addChoice(body,titleResource,options,selected,onSelect,false);
    }
    private void addChoice(LinearLayout body,int titleResource,String[] options,
                           int selected,java.util.function.Consumer<Integer> onSelect,
                           boolean requiresRecreate){
        // Save ordinary preferences immediately; defer only activity recreation.
        // Retain the actual selection while this settings dialog stays open.
        // Appearance actions can recreate the activity, so dismiss the nested
        // chooser before invoking the action that may destroy its window.
        final int[] current={clamp(selected,0,options.length-1)};
        Button choice=button(getString(titleResource)+" · "+
            options[current[0]]);
        choice.setOnClickListener(v->new AlertDialog.Builder(this)
            .setTitle(titleResource)
            .setSingleChoiceItems(options,current[0],
                (dialog,index)->{
                    current[0]=index;
                    choice.setText(getString(titleResource)+" · "+options[index]);
                    dialog.dismiss();
                    // Let Android remove the choice window before an
                    // appearance change recreates this HOME Activity.
                    // Otherwise the old chooser can remain as an invisible
                    // modal over the newly drawn launcher on Android 8.
                    if(requiresRecreate){
                        new android.os.Handler(android.os.Looper.getMainLooper())
                            .postDelayed(()->onSelect.accept(index),120);
                    }else onSelect.accept(index);
                })
            .setNegativeButton(android.R.string.cancel,null).show());
        settingRow(body,choice,()->{int v=clamp(choiceDefault(titleResource),0,options.length-1);current[0]=v;choice.setText(getString(titleResource)+" · "+options[v]);if(titleResource==R.string.appearance_theme){config.edit().putInt("theme_mode",v).apply();if(settingsDialog!=null)settingsDialog.dismiss();settingsDialog=null;recreate();}else onSelect.accept(v);});
    }

    private void addGestureSetting(LinearLayout body,int title,String key,int fallback){
        addChoice(body,title,LauncherPersonalization.gestureActions(this),
            config.getInt(key,fallback),
            action->config.edit().putInt(key,action).commit());
    }

    private LinearLayout newSettingsSection(){
        LinearLayout section=new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setPadding(dp(18),dp(12),dp(18),dp(20));
        section.setBackgroundColor(backgroundColor);
        return section;
    }

    private static void transferSettings(LinearLayout staging,LinearLayout target){
        while(staging.getChildCount()>0){
            View control=staging.getChildAt(0);
            staging.removeViewAt(0);
            target.addView(control);
        }
    }

    private boolean settingsMatches(View view,UniversalSearchData.Query term){
        if(view instanceof TextView){
            CharSequence content=((TextView)view).getText();
            if(content!=null && term.contains(content.toString()))
                return true;
        }
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int n=0;n<group.getChildCount();n++)
                if(settingsMatches(group.getChildAt(n),term))return true;
        }
        return false;
    }

    private void showLauncherHealth(){
        android.app.ActivityManager am=(android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE);
        android.app.ActivityManager.MemoryInfo info=new android.app.ActivityManager.MemoryInfo();
        if(am!=null)am.getMemoryInfo(info);
        long cache=0;java.io.File[] files=new java.io.File(getCacheDir(),"restore").listFiles();
        if(files!=null)for(java.io.File f:files)if(f.isFile())cache+=f.length();
        String version="";try{version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception ignored){}
        String report=(greek()?"Έκδοση: ":"Version: ")+version+"\n"+
            (greek()?"Προεπιλεγμένος launcher: ":"Default launcher: ")+(defaultHomeActive()?(greek()?"Ναι":"Yes"):(greek()?"Όχι":"No"))+"\n"+
            com.dedsec.fileexplorer.RootEntry.rootStatus(greek())+"\n"+
            (greek()?"RAM διεργασίας PSS: ":"Current process PSS: ")+String.format(Locale.ROOT,"%.1f MB",android.os.Debug.getPss()*1024.0/1e6)+"\n"+
            (greek()?"Διαθέσιμη RAM συσκευής: ":"Available device RAM: ")+String.format(Locale.ROOT,"%.0f MB",info.availMem/1e6)+"\n"+
            (greek()?"Ελεύθερος χώρος: ":"Free internal storage: ")+String.format(Locale.ROOT,"%.2f GB",new android.os.StatFs(getFilesDir().getAbsolutePath()).getAvailableBytes()/1e9)+"\n"+
            (greek()?"Cache εγκατάστασης: ":"Installer cache: ")+String.format(Locale.ROOT,"%.1f MB",cache/1e6)+"\n"+
            (greek()?"Εγκατάσταση APK επιτρέπεται: ":"APK installation allowed: ")+(getPackageManager().canRequestPackageInstalls()?(greek()?"Ναι":"Yes"):(greek()?"Όχι":"No"))+"\n\n"+
            LauncherUpdateManager.describe(this)+"\n\n"+
            (greek()?"Η PSS είναι στιγμιαία μέτρηση, όχι πιστοποίηση ή πλήρης έλεγχος αντιγράφων.":"PSS is a live snapshot, not certification or a full backup integrity check.");
        new AlertDialog.Builder(this).setTitle(greek()?"Υγεία Launcher":"Launcher Health Center").setMessage(report)
            .setPositiveButton(greek()?"Άδειες":"Permissions",(d,w)->startActivity(localActivity("com.dedsec.applauncher.LauncherPermissionsActivity")))
            .setNeutralButton(greek()?"Παλιό cache":"Clean aged cache",(d,w)->{
                if(!BUNDLED_INSTALL_BUSY.compareAndSet(false,true)){Toast.makeText(this,greek()?"Εγκατάσταση σε εξέλιξη":"Installation in progress",Toast.LENGTH_SHORT).show();return;}
                new Thread(()->{
                    long removed;
                    try{removed=cleanOldInstallerCache(new java.io.File(getCacheDir(),"restore"));}
                    finally{BUNDLED_INSTALL_BUSY.set(false);}
                    final long total=removed;runOnUiThread(()->{if(!isDestroyed())Toast.makeText(this,String.format(Locale.ROOT,"%.1f MB",total/1e6),Toast.LENGTH_LONG).show();});
                },"dedsec-cache-cleanup").start();
            }).setNegativeButton(android.R.string.cancel,null).show();
    }
    private void showCompanionVersions(){
        ArrayList<String> labels=new ArrayList<>(),names=new ArrayList<>();
        try(java.io.InputStream in=getAssets().open("companions/manifest.json");java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream()){
            byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(bytes.size()+n>65536)throw new java.io.IOException("Manifest too large");bytes.write(b,0,n);}
            org.json.JSONObject apps=new org.json.JSONObject(bytes.toString("UTF-8")).getJSONObject("apps");
            ArrayList<String> keys=new ArrayList<>();for(Iterator<String> it=apps.keys();it.hasNext();)keys.add(it.next());Collections.sort(keys);
            for(String key:keys){
                org.json.JSONObject rec=apps.getJSONObject(key);
                String installedVersion=greek()?"Δεν εγκαταστάθηκε":"Not installed";
                try{android.content.pm.PackageInfo installed=getPackageManager().getPackageInfo(rec.getString("package"),0);
                    long code=Build.VERSION.SDK_INT>=28?installed.getLongVersionCode():installed.versionCode;
                    installedVersion=installed.versionName+" ("+code+")";
                    if(code<rec.getLong("versionCode"))installedVersion+=" · "+(greek()?"Νεότερο ενσωματωμένο APK":"Newer bundled APK");
                    else if(code>rec.getLong("versionCode"))installedVersion+=" · "+(greek()?"Νεότερη εγκατεστημένη έκδοση":"Installed version is newer");
                }catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
                labels.add(key+" · "+rec.getString("versionName")+" ("+String.format(Locale.ROOT,"%.1f MB",rec.getLong("size")/1e6)+")\n"+(greek()?"Εγκατεστημένο: ":"Installed: ")+installedVersion);
                names.add(key+".apk");
            }
        }catch(Exception e){Toast.makeText(this,e.getLocalizedMessage(),Toast.LENGTH_LONG).show();return;}
        new AlertDialog.Builder(this).setTitle(greek()?"Ενσωματωμένα APK":"Bundled app versions")
            .setItems(labels.toArray(new String[0]),(d,i)->new AlertDialog.Builder(this)
                .setMessage(labels.get(i)+"\n"+(greek()?"Εγκατάσταση του ενσωματωμένου APK;":"Install the bundled APK? Android may reject a downgrade or signer mismatch."))
                .setPositiveButton(greek()?"Εγκατάσταση":"Install",(x,y)->installBundledApk("companions",names.get(i)))
                .setNegativeButton(android.R.string.cancel,null).show()).setNegativeButton(android.R.string.cancel,null).show();
    }
    private boolean searchDeviceLocked(){
        android.app.KeyguardManager manager=getSystemService(android.app.KeyguardManager.class);
        return manager==null||manager.isDeviceLocked()||manager.isKeyguardLocked();
    }
    private boolean searchModuleVisible(String module){
        return !searchDeviceLocked()&&!moduleRemoved(module)&&!hidden.contains("embedded:"+module)
            &&!GhostAppLock.isLocked(this,"embedded:"+module);
    }
    private boolean privateNoteSearchAllowed(boolean optedIn){
        String module="script.smartnotes";
        return UniversalSearchData.privateSearchAllowed(optedIn,searchDeviceLocked(),
            GhostAppLock.isLocked(this,"embedded:"+module),hidden.contains("embedded:"+module),moduleRemoved(module));
    }
    private void showUniversalSearch(String initial){
        if(searchDeviceLocked()||isFinishing()||isDestroyed())return;
        if(universalSearchDialog!=null)universalSearchDialog.dismiss();
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(16),dp(12),dp(16),dp(12));
        EditText query=new EditText(this);query.setSingleLine(true);query.setHint(greek()?"Εφαρμογές, ρυθμίσεις, σημειώσεις, μαθήματα":"Apps, settings, notes, lessons");
        panel.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        if(android.os.Build.VERSION.SDK_INT>=29)panel.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        query.setSaveEnabled(false);
        query.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(UniversalSearchData.QUERY_MAX)});
        query.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH|android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        query.setText(initial);query.setSelection(query.length());panel.addView(query);
        CheckBox includeNotes=new CheckBox(this);includeNotes.setText(greek()?"Αναζήτηση τίτλων σημειώσεων (μόνο εδώ)":"Include note titles (this search only)");
        includeNotes.setSaveEnabled(false);includeNotes.setEnabled(privateNoteSearchAllowed(true));panel.addView(includeNotes);
        Button run=button(greek()?"Αναζήτηση":"Search all");panel.addView(run);
        TextView message=text("",13,false);panel.addView(message);
        ScrollView scroll=new ScrollView(this);LinearLayout results=new LinearLayout(this);results.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(results);panel.addView(scroll,new LinearLayout.LayoutParams(-1,dp(340)));
        final AlertDialog dialog=new AlertDialog.Builder(this).setTitle(greek()?"Καθολική αναζήτηση":"Universal search")
            .setView(panel).setNegativeButton(android.R.string.cancel,null).create();
        universalSearchDialog=dialog;
        final int[] generation={0};
        final boolean[] searchedNotes={false};
        final java.util.concurrent.ExecutorService worker=java.util.concurrent.Executors.newSingleThreadExecutor();
        final java.util.concurrent.Future<?>[] job={null};
        Runnable clear=()->{generation[0]++;if(job[0]!=null)job[0].cancel(true);results.removeAllViews();run.setEnabled(true);message.setText("");};
        dialog.setOnDismissListener(d->{clear.run();worker.shutdownNow();if(universalSearchDialog==dialog)universalSearchDialog=null;});
        query.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){
            if(searchedNotes[0]){searchedNotes[0]=false;includeNotes.setChecked(false);}
            clear.run();
        }public void afterTextChanged(Editable e){}});
        includeNotes.setOnCheckedChangeListener((v,on)->clear.run());
        java.util.function.BiConsumer<String,Runnable> add=(label,action)->{
            Button row=button(label);row.setAllCaps(false);row.setOnClickListener(v->{dialog.dismiss();if(!searchDeviceLocked())action.run();});results.addView(row,new LinearLayout.LayoutParams(-1,-2));
        };
        run.setOnClickListener(v->{
            clear.run();if(searchDeviceLocked()){dialog.dismiss();return;}
            final String term=query.getText().toString().trim();if(term.length()<2){message.setText(greek()?"Τουλάχιστον 2 χαρακτήρες":"Enter at least 2 characters");return;}
            final int request=generation[0];final boolean notes=privateNoteSearchAllowed(includeNotes.isChecked()),pages=searchModuleVisible("com.dedsec.projectwebsite");
            searchedNotes[0]=notes;
            UniversalSearchData.Query filter=new UniversalSearchData.Query(term);
            android.view.inputmethod.InputMethodManager ime=getSystemService(android.view.inputmethod.InputMethodManager.class);
            if(ime!=null)ime.hideSoftInputFromWindow(query.getWindowToken(),0);
            scroll.scrollTo(0,0);
            int count=0;for(LaunchEntry entry:installed){
                if(count>=UniversalSearchData.LIMIT)break;
                if(hidden.contains(entry.pkg)||GhostAppLock.isLocked(this,entry.pkg))continue;
                if(entry.pkg.startsWith("embedded:")&&moduleRemoved(entry.pkg.substring(9)))continue;
                String label=LauncherAdvanced.customLabel(this,entry.pkg,entry.label);
                if(filter.universal(label+" "+entry.pkg)){count++;add.accept((greek()?"Εφαρμογή · ":"App · ")+label,()->{if(!hidden.contains(entry.pkg)&&!GhostAppLock.isLocked(this,entry.pkg))open(entry);});}
            }
            add.accept((greek()?"Ρυθμίσεις · Αναζήτηση ":"Settings · Search ")+term,()->showSettings(term));
            message.setText(greek()?"Αναζήτηση τοπικών δεδομένων…":"Searching local data…");run.setEnabled(false);
            final String lang=greek()?"el":"en";
            job[0]=worker.submit(()->{
                ArrayList<String> noteTitles=new ArrayList<>(),pageTitles=new ArrayList<>(),pagePaths=new ArrayList<>();
                if(notes&&!Thread.currentThread().isInterrupted())try{
                    java.io.File file=new java.io.File(getFilesDir(),"original_scripts/smartnotes/"+lang+"/.smart_notes.json");
                    // Only the legacy string-valued notes are eligible. Unknown future
                    // structured/protected records and reminders are never disclosed.
                    if(file.isFile()&&file.length()<=UniversalSearchData.NOTES_MAX&&!new java.io.File(file.getPath()+".bak").exists()){
                        byte[] bytes;try(java.io.InputStream in=new java.io.FileInputStream(file)){bytes=UniversalSearchData.readBounded(in,UniversalSearchData.NOTES_MAX);}
                        org.json.JSONObject data=new org.json.JSONObject(new String(bytes,java.nio.charset.StandardCharsets.UTF_8));
                        for(Iterator<String> it=data.keys();it.hasNext()&&noteTitles.size()<UniversalSearchData.LIMIT;){
                            if(Thread.currentThread().isInterrupted())return;
                            String title=it.next();if(!title.startsWith("_")&&data.opt(title) instanceof String&&filter.universal(title))noteTitles.add(title);
                        }
                    }
                }catch(Exception ignored){}
                if(pages&&!Thread.currentThread().isInterrupted())try(java.io.InputStream in=getAssets().open("offline-page-search.json")){
                    org.json.JSONArray index=new org.json.JSONArray(new String(UniversalSearchData.readBounded(in,1024*1024),java.nio.charset.StandardCharsets.UTF_8));
                    for(int i=0;i<index.length()&&pageTitles.size()<UniversalSearchData.LIMIT;i++){
                        if(Thread.currentThread().isInterrupted())return;
                        org.json.JSONObject row=index.getJSONObject(i);String title=row.getString("title"),path=row.getString("path");
                        if(UniversalSearchData.safePage(path)&&filter.universal(title+" "+path)){pageTitles.add(title);pagePaths.add(path);}
                    }
                }catch(Exception ignored){}
                runOnUiThread(()->{
                    if(!dialog.isShowing()||request!=generation[0]||isDestroyed())return;
                    if(searchDeviceLocked()){dialog.dismiss();return;}
                    if(privateNoteSearchAllowed(includeNotes.isChecked()))for(String title:noteTitles)
                        add.accept((greek()?"Σημείωση · ":"Note · ")+title,()->{
                            if(privateNoteSearchAllowed(includeNotes.isChecked()))startModule(localActivity("com.dedsec.applauncher.SmartNotesActivity").putExtra("universal_note_query",title));
                        });
                    if(searchModuleVisible("com.dedsec.projectwebsite"))for(int i=0;i<pageTitles.size();i++){
                        String path=pagePaths.get(i);add.accept((greek()?"Εκτός σύνδεσης · ":"Offline · ")+pageTitles.get(i),()->{
                            if(searchModuleVisible("com.dedsec.projectwebsite")){
                                Intent content=localActivity("com.dedsec.applauncher.OfflineContentActivity").putExtra("mode","website").putExtra("offline_search_path",path);
                                content.setData(Uri.parse("dedsec-module:com.dedsec.projectwebsite")).addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT);startModule(content);
                            }
                        });
                    }
                    message.setText(greek()?"Έως 20 αποτελέσματα ανά κατηγορία":"Up to 20 results per category");run.setEnabled(true);
                });
            });
        });
        query.setOnEditorActionListener((v,action,event)->{if(action==android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH){run.performClick();return true;}return false;});
        if(dialog.getWindow()!=null)dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();if(dialog.getWindow()!=null){dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);}
        if(initial.trim().length()>=2)run.performClick();
    }
    private void showPerformanceProfiles(){
        String[] names=greek()?new String[]{"Εξοικονόμηση","Ισορροπημένο","Απόδοση"}:new String[]{"Battery Saver","Balanced","Performance"};
        int selected=config.getInt("performance_profile",1);
        new AlertDialog.Builder(this).setTitle(greek()?"Προφίλ απόδοσης":"Performance profiles")
            .setSingleChoiceItems(names,Math.max(0,Math.min(2,selected)),(dialog,index)->{
                dialog.dismiss();
                config.edit().putInt("performance_profile",index)
                    .putBoolean("performance_mode",index!=2&& (index==0||memoryConstrained))
                    .putBoolean("drawer_animations",index!=0)
                    .putBoolean("continuous_butterfly_animation",false).apply();
                // Low-memory device restrictions are never bypassed by a profile.
                artworkBudget=iconBudgetForProfile();
                originalIcons.resize(artworkBudget);
                int external=0;
                for(LaunchEntry entry:installed)if(entry.launcherClass!=null)external++;
                artworkEdge=chooseArtworkEdge(artworkBudget,external,memoryConstrained?LOW_RAM_ICON_EDGE:MAX_ICON_EDGE);
                trimArtwork();buildHome();showHomeApps();renderDock();
                if(settingsDialog!=null)settingsDialog.dismiss();showSettings();
            }).setNegativeButton(android.R.string.cancel,null).show();
    }

    private void showSettings(){showSettings("");}
    private void showSettings(String initialSearch){
        if(drawer!=null)drawer.dismiss();
        if(settingsDialog!=null && settingsDialog.isShowing())settingsDialog.dismiss();
        ScrollView scroller=new ScrollView(this);
        LinearLayout body=newSettingsSection();
        LinearLayout homeSection=newSettingsSection();
        LinearLayout drawerSection=newSettingsSection();
        LinearLayout dockSection=newSettingsSection();
        LinearLayout folderSection=newSettingsSection();
        LinearLayout searchSection=newSettingsSection();
        LinearLayout lookSection=newSettingsSection();
        LinearLayout gesturesSection=newSettingsSection();
        LinearLayout notificationSection=newSettingsSection();
        LinearLayout wallpaperSection=newSettingsSection();
        LinearLayout backupSection=newSettingsSection();
        LinearLayout systemSection=newSettingsSection();
        body.addView(text(getString(R.string.default_home_section),18,true));
        defaultHomeStatus=text(getString(defaultHomeActive()?
            R.string.default_status_on:R.string.default_status_off),14,false);
        defaultHomeStatus.setTextColor(hintTextColor);
        body.addView(defaultHomeStatus);
        Button guide=button(getString(R.string.set_default_launcher));
        guide.setOnClickListener(v->showDefaultHomeGuide());
        body.addView(guide,new LinearLayout.LayoutParams(-1,dp(51)));
        Button systemHome=button(getString(R.string.open_home_settings));
        systemHome.setOnClickListener(v->startHomeSettings());
        body.addView(systemHome,new LinearLayout.LayoutParams(-1,dp(48)));
        Button permissionSetup=button(getString(R.string.permissions_setup));
        permissionSetup.setOnClickListener(v->
            startActivity(localActivity("com.dedsec.applauncher.LauncherPermissionsActivity")));
        body.addView(permissionSetup,new LinearLayout.LayoutParams(-1,dp(48)));
        Button timeButton=button(greek()?"Χρόνος οθόνης και παύση εφαρμογών":"Screen time and app pauses");
        timeButton.setOnClickListener(v->limits().show(installed));
        body.addView(timeButton);
        body.addView(text(greek()?"Ισχύει για νέα ανοίγματα μέσω DedSec. Δεν κλείνει εφαρμογές. Τα ημερήσια όρια χρειάζονται πρόσβαση χρήσης.":"Applies to new launches through DedSec. Running apps stay open. Daily limits need usage access.",13,false));
        Button health=button(greek()?"Υγεία Launcher":"Launcher Health Center");health.setOnClickListener(v->showLauncherHealth());body.addView(health);
        Button versions=button(greek()?"Εκδόσεις ενσωματωμένων APK":"Bundled app versions");versions.setOnClickListener(v->showCompanionVersions());body.addView(versions);
        Button profiles=button(greek()?"Προφίλ απόδοσης":"Performance profiles");profiles.setOnClickListener(v->showPerformanceProfiles());body.addView(profiles);
        rootSettingsButtons.clear();
        rootSettingsStatus=text("",14,false);
        rootSettingsStatus.setTextColor(hintTextColor);
        body.addView(rootSettingsStatus);
        Button rootTools=button(greek()?"Πρόσβαση root και εργαλεία συσκευής":"Root access and device tools");
        rootTools.setOnClickListener(v->com.dedsec.fileexplorer.RootEntry.open(this,greek()));
        addRootSetting(body,rootTools);
        Button googleControls=button(greek()?"De-Google / Re-Google (root)":"De-Google / Re-Google (root)");
        googleControls.setOnClickListener(v->startActivity(localActivity("com.dedsec.applauncher.GoogleControlsActivity")));
        addRootSetting(body,googleControls);
        Button requestRoot=button(greek()?"Αίτημα πρόσβασης root":"Request root access");
        requestRoot.setOnClickListener(v->com.dedsec.fileexplorer.RootEntry.request(this,greek()));
        body.addView(requestRoot);
        Button systemUninstall=button(greek()?"Απεγκατάσταση εφαρμογών συστήματος":"Uninstall system / preinstalled apps");
        systemUninstall.setOnClickListener(v->com.dedsec.fileexplorer.RootEntry.openPage(this,greek(),"system_apps"));
        addRootSetting(body,systemUninstall);
        Button magiskModules=button(greek()?"Διαθέσιμες μονάδες Magisk":"Available Magisk modules");
        magiskModules.setOnClickListener(v->com.dedsec.fileexplorer.RootEntry.openPage(this,greek(),"modules"));
        addRootSetting(body,magiskModules);
        Button bootAnimations=button(greek()?"Εικόνες εκκίνησης":"Boot animations");
        bootAnimations.setOnClickListener(v->com.dedsec.fileexplorer.RootEntry.openPage(this,greek(),"boot"));
        addRootSetting(body,bootAnimations);
        refreshRootSettings();
        transferSettings(body,systemSection);
        String launcherIconTitle=greek()?"Εικονίδιο Launcher":"Launcher app icon";
        Button launcherIcon=button(launcherIconTitle+" · "+LauncherIconChoice.label(LauncherIconChoice.current(this),greek()));
        Runnable updateLauncherIconLabel=()->launcherIcon.setText(launcherIconTitle+" · "+LauncherIconChoice.label(LauncherIconChoice.current(this),greek()));
        launcherIcon.setOnClickListener(v->LauncherIconChoice.show(this,greek(),updateLauncherIconLabel));
        settingRow(lookSection,launcherIcon,()->LauncherIconChoice.apply(this,0,greek(),updateLauncherIconLabel));
        addChoice(lookSection,R.string.app_icon_shape,
            greek()?new String[]{"Αρχικό","Κύκλος","Τετράγωνο","Στρογγυλεμένο","Ρόμβος","Εξάγωνο"}:
                new String[]{"Original","Circle","Square","Rounded square","Diamond","Hexagon"},
            clamp(config.getInt("app_icon_shape",0),0,5),selected->{
                config.edit().putInt("app_icon_shape",selected).apply();
                refreshFolderLayout();
            });
        toggle(lookSection,R.string.icon_borders,config.getBoolean("hardware_tile_frames",true),on->{
            config.edit().putBoolean("hardware_tile_frames",on).apply();
            if(gridPreview!=null)gridPreview.setBorders(on);
            refreshFolderLayout();
        });
        slider(lookSection,R.string.icon_border_width,1,4,clamp(config.getInt("icon_border_width",1),1,4),width->{
            config.edit().putInt("icon_border_width",width).apply();
            refreshFolderLayout();
        });
        addChoice(body,R.string.appearance_theme,
            LauncherPersonalization.themes(this),themeMode,
            selected->{
                themeMode=selected;
                config.edit().putInt("theme_mode",selected)
                    .putInt("accent_preset",7)
                    .putBoolean(LauncherThemeIconGenerator.ENABLED,true).apply();
                if(settingsDialog!=null)settingsDialog.dismiss();
                settingsDialog=null;
                recreate();
            },true);
        addChoice(body,R.string.appearance_accent,
            LauncherPersonalization.accents(this),
            clamp(config.getInt("accent_preset",0),0,7),
            selected->{
                config.edit().putInt("accent_preset",selected).apply();
                if(settingsDialog!=null)settingsDialog.dismiss();
                settingsDialog=null;
                recreate();
            },true);
        toggle(body,R.string.hardware_skin,config.getBoolean("hardware_skin",true),enabled->{
            config.edit().putBoolean("hardware_skin",enabled).apply();recreate();
        });
        toggle(body,R.string.hardware_logo,config.getBoolean("hardware_show_logo",true),enabled->{
            config.edit().putBoolean("hardware_show_logo",enabled).remove("wallpaper_applied_choice").apply();buildHome();showHomeApps();syncSystemWallpaper(false);
        });
        toggle(body,R.string.dashboard_butterfly,config.getBoolean("dashboard_butterfly",true),v->{
            config.edit().putBoolean("dashboard_butterfly",v).apply();buildHome();showHomeApps();
        });
        CheckBox continuousButterfly=new CheckBox(this);
        continuousButterfly.setText(greek()?"Συνεχής κίνηση πεταλούδας":"Continuous butterfly animation");
        continuousButterfly.setTextColor(foregroundColor);
        continuousButterfly.setChecked(config.getBoolean("continuous_butterfly_animation",false));
        continuousButterfly.setOnCheckedChangeListener((b,on)->{
            config.edit().putBoolean("continuous_butterfly_animation",on).apply();
            buildHome();showHomeApps();
        });
        body.addView(continuousButterfly);
        slider(body,R.string.icon_size,40,120,clamp(config.getInt("butterfly_height",87),40,120),v->{config.edit().putInt("butterfly_height",v).apply();buildHome();showHomeApps();});
        transferSettings(body,lookSection);
        toggle(body,R.string.show_notification_dots,notificationDots,enabled->{
            notificationDots=enabled;
            config.edit().putBoolean("show_notification_dots",enabled).apply();
            refreshVisibleBadges();
        });
        CheckBox embeddedBadges=new CheckBox(this);embeddedBadges.setText(greek()?"Ειδοποιήσεις στα ενσωματωμένα εικονίδια":"Built-in app notification badges");embeddedBadges.setChecked(embeddedNotificationDots);
        embeddedBadges.setOnCheckedChangeListener((b,on)->{embeddedNotificationDots=on;config.edit().putBoolean("show_embedded_notification_dots",on).apply();refreshVisibleBadges();badgeHandler.removeCallbacks(ownBadgeTick);ownBadgeTick.run();});body.addView(embeddedBadges);
        Button moduleNotifications=button(greek()?"Ειδοποιήσεις ενσωματωμένων εφαρμογών":"Built-in app notifications");
        moduleNotifications.setOnClickListener(v->{
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},6421);return;}
            ModuleNotifications.ensureChannels(this);
            try{startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));}catch(Exception error){startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));}
        });body.addView(moduleNotifications);
        Button notificationAccess=button(getString(R.string.open_notification_access));
        notificationAccess.setOnClickListener(v->{
            try{startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}
            catch(Exception error){startActivity(new Intent(Settings.ACTION_SETTINGS));}
        });
        body.addView(notificationAccess,new LinearLayout.LayoutParams(-1,dp(48)));
        body.addView(text(getString(R.string.notification_privacy_note),12,false));
        addChoice(body,R.string.badge_style,
            LauncherPersonalization.badgeStyles(this),badgeStyle,
            style->{
                badgeStyle=style;
                config.edit().putInt("badge_style",style).apply();
                showHomeApps();renderDock();
            });
        transferSettings(body,notificationSection);
        Button iconPacks=button(getString(R.string.choose_icon_pack));
        iconPacks.setOnClickListener(v->selectIconPack());
        settingRow(body,iconPacks,()->{config.edit().putString("icon_pack","").putBoolean(LauncherThemeIconGenerator.ENABLED,false).apply();if(automaticThemeIconsCheck!=null)automaticThemeIconsCheck.setChecked(false);loadIconPack("");showHomeApps();renderDock();});
        automaticThemeIconsCheck=toggle(body,R.string.auto_theme_app_icons,
            LauncherThemeIconGenerator.enabled(config),enabled->{
                config.edit().putBoolean(LauncherThemeIconGenerator.ENABLED,enabled).apply();
                showHomeApps();renderDock();
                if(drawer!=null && drawer.isShowing())drawer.dismiss();
            });
        body.addView(text(getString(R.string.auto_theme_app_icons_note),12,false));
        addChoice(body,R.string.icon_artwork_style,
            greek()?new String[]{"Στυλ θέματος","Μονόχρωμο","Δίχρωμο","Αντίστροφο νέον","Αρχικά χρώματα"}:
                new String[]{"Follow theme","Monochrome","Duotone","Inverted neon","Original colors"},
            clamp(config.getInt("icon_artwork_style",0),0,4),selected->{
                config.edit().putInt("icon_artwork_style",selected).apply();
                showHomeApps();renderDock();
            });
        addChoice(body,R.string.dashboard_style,greek()?new String[]{"Κλασικό","ctOS / Δίκτυο","FlipCTL / Τερματικό","Field / Κεχριμπάρι"}:
            new String[]{"Classic","Network","FlipCTL / Terminal","Field / Amber"},
            clamp(config.getInt("dashboard_style",1),0,3),v->{
                config.edit().putInt("dashboard_style",v).apply();buildHome();showHomeApps();
            });
        slider(body,R.string.dashboard_opacity,30,100,clamp(config.getInt("dashboard_opacity",85),30,100),v->{
            config.edit().putInt("dashboard_opacity",v).apply();buildHome();showHomeApps();
        });
        toggle(body,R.string.dashboard_status,config.getBoolean("dashboard_status",true),v->{
            config.edit().putBoolean("dashboard_status",v).apply();buildHome();showHomeApps();
        });
        toggle(body,R.string.dashboard_extended,config.getBoolean("dashboard_extended",false),v->{config.edit().putBoolean("dashboard_extended",v).remove("dashboard_telemetry_height").apply();buildHome();showHomeApps();});
        Button resizeDashboard=button(greek()?"Μέγεθος πληροφοριών συστήματος":"Resize system information");resizeDashboard.setOnClickListener(v->showDashboardResize());body.addView(resizeDashboard);
        Button timeStyle=button(greek()?"Μορφή ώρας":"Clock format");
        timeStyle.setOnClickListener(v->chooseTimeStyle(false));body.addView(timeStyle);
        Button dateStyle=button(greek()?"Μορφή ημερομηνίας":"Date format");
        dateStyle.setOnClickListener(v->chooseTimeStyle(true));body.addView(dateStyle);
        transferSettings(body,lookSection);
        // Home presentation controls remain together instead of a long mixed dialog.
        slider(body,R.string.icon_size,32,76,iconSize,v->{
            iconSize=v;config.edit().putInt("icon_size",v).apply();showHomeApps();
        });
        addChoice(body,R.string.generated_icon_shape,
            greek()?new String[]{"Ακολουθεί το θέμα","Στρογγυλεμένο","Κύκλος",
                "Οκτάγωνο","Μαλακές γωνίες","Τετράγωνο"}:
                new String[]{"Follow theme","Rounded","Circle",
                    "Octagon","Soft corners","Square"},
            clamp(config.getInt("generated_icon_shape",-1)+1,0,5),
            selected->{
                config.edit().putInt("generated_icon_shape",selected-1).apply();
                showHomeApps();renderDock();
                if(drawer!=null && drawer.isShowing())drawer.dismiss();
            });
        slider(body,R.string.grid_gap,2,16,gridGap,v->{
            gridGap=v;config.edit().putInt("grid_gap",v).apply();showHomeApps();
        });
        slider(body,R.string.home_side_padding,0,24,
            clamp(config.getInt("home_side_padding",6),0,24),value->{
                config.edit().putInt("home_side_padding",value).apply();
                if(homeGrid!=null){
                    int sidePadding=dp(value);
                    homeGrid.setPadding(sidePadding,0,sidePadding,dp(3));
                }
                showHomeApps();
            });
        transferSettings(body,homeSection);
        slider(body,R.string.wallpaper_dimming,0,85,wallpaperDim,v->{
            wallpaperDim=v;config.edit().putInt("wallpaper_dim",v).apply();
            updateWallpaperDim();
        });
        slider(body,R.string.label_color,0,3,labelTint,v->{
            labelTint=v;config.edit().putInt("label_tint",v).apply();
            showHomeApps();
        });
        Button linuxStart=button(greek()?"Εκκίνηση Linux":"Linux startup");
        linuxStart.setOnClickListener(v->{
            String[] options=greek()?new String[]{"Γραφική επιφάνεια εργασίας","Επιλογή προφίλ Linux","Τερματικό Android χωρίς εικονική μηχανή"}:
                new String[]{"Graphical desktop","Choose guest profile","Android terminal without a VM"};
            int current=config.getBoolean("linux_local_terminal",false)?2:config.getBoolean("linux_choose_profile",false)?1:0;
            new AlertDialog.Builder(this).setTitle(linuxStart.getText()).setSingleChoiceItems(options,current,(dialog,index)->{
                config.edit().putBoolean("linux_local_terminal",index==2).putBoolean("linux_choose_profile",index==1).apply();
                dialog.dismiss();
            }).show();
        });
        body.addView(linuxStart,new LinearLayout.LayoutParams(-1,dp(48)));
        toggle(body,R.string.performance_mode,
            config.getBoolean("performance_mode",memoryConstrained),on->{
                config.edit().putBoolean("performance_mode",on).apply();
                if(on && drawer!=null && drawer.isShowing())drawer.dismiss();
                trimArtwork();buildHome();showHomeApps();
            });
        toggle(body,R.string.icon_label_shadows,
            config.getBoolean("icon_label_shadows",false),on->{
                config.edit().putBoolean("icon_label_shadows",on).apply();
                showHomeApps();
            });
        transferSettings(body,lookSection);
        slider(body,R.string.text_size,10,20,labelSize,v->{
            labelSize=v;config.edit().putInt("text",v).apply();showHomeApps();
        });
        body.addView(text(greek()?"Προεπισκόπηση πλέγματος (στήλες × σειρές)":"Live grid preview (columns × rows)",15,true));
        gridPreview=new LauncherGridPreview(this,columns,rows,config.getBoolean("hardware_tile_frames",true));
        body.addView(gridPreview,new LinearLayout.LayoutParams(-1,dp(245)));
        slider(body,R.string.columns,3,7,columns,v->{
            columns=v;config.edit().putInt("columns",v).apply();if(gridPreview!=null)gridPreview.setGrid(columns,rows);showHomeApps();
        });
        slider(body,R.string.rows,3,8,rows,v->{
            rows=v;config.edit().putInt("rows",v).apply();if(gridPreview!=null)gridPreview.setGrid(columns,rows);showHomeApps();
        });
        toggle(body,R.string.fk_bar_visible,config.getBoolean("show_fk_bar",true),on->{
            config.edit().putBoolean("show_fk_bar",on).apply();
            refreshFkWakeButton();
        });
        CheckBox fkWhileAsleep=new CheckBox(this);
        fkWhileAsleep.setText(greek()?"Ακρόαση FK με κλειστή οθόνη":"Keep FK listening with screen off");
        fkWhileAsleep.setTextColor(foregroundColor);
        fkWhileAsleep.setChecked(config.getBoolean(FKBackgroundWakeService.LISTEN_WHILE_ASLEEP,false));
        fkWhileAsleep.setOnCheckedChangeListener((b,on)->
            config.edit().putBoolean(FKBackgroundWakeService.LISTEN_WHILE_ASLEEP,on).apply());
        body.addView(fkWhileAsleep);
        toggle(body,R.string.show_labels,labelsVisible,on->{
            labelsVisible=on;config.edit().putBoolean("show_labels",on).apply();
            showHomeApps();
        });
        addChoice(body,R.string.home_label_lines,new String[]{"1","2","3"},
            clamp(config.getInt("home_label_lines",2)-1,0,2),
            selected->{
                config.edit().putInt("home_label_lines",selected+1).apply();
                showHomeApps();
            });
        toggle(body,R.string.show_clock,clockVisible,on->{
            clockVisible=on;config.edit().putBoolean("show_clock",on).apply();
            if(clockView!=null)clockView.setVisibility(on?View.VISIBLE:View.GONE);
            if(dateView!=null)dateView.setVisibility(on&&config.getInt("date_mode",0)!=3?View.VISIBLE:View.GONE);
        });
        slider(body,R.string.icon_label_gap,0,12,clamp(config.getInt("icon_label_gap",3),0,12),v->{
            config.edit().putInt("icon_label_gap",v).apply();showHomeApps();
        });
        toggle(body,R.string.show_page_indicator,
            config.getBoolean("show_page_indicator",true),on->{
                config.edit().putBoolean("show_page_indicator",on).apply();
                if(pageStatus!=null)pageStatus.setVisibility(on&&homePageCount>1?View.VISIBLE:View.GONE);
            });
        transferSettings(body,homeSection);
        toggle(body,R.string.show_search,searchVisible,on->{
            searchVisible=on;config.edit().putBoolean("show_search",on).apply();
            if(search!=null){
                if(!on)search.setText("");
                search.setVisibility(on?View.VISIBLE:View.GONE);
            }
        });
        transferSettings(body,searchSection);
        slider(body,R.string.dock_icon_size,28,56,dockIconSize,v->{
            dockIconSize=v;
            config.edit().putInt("dock_icon_size",v).apply();
            renderDock();
        });
        addDockDrawerIconSetting(body);
        Button dockApps=button(getString(R.string.manage_dock));
        dockApps.setOnClickListener(v->LauncherAdvanced.manageDock(this,installed,this::renderDock));
        body.addView(dockApps,new LinearLayout.LayoutParams(-1,dp(48)));
        Button orderDock=button(getString(R.string.reorder_dock));
        orderDock.setOnClickListener(v->{if(layoutLocked){Toast.makeText(this,R.string.layout_locked_tip,Toast.LENGTH_SHORT).show();return;}LauncherAdvanced.reorderDock(this,this::renderDock);});
        body.addView(orderDock,new LinearLayout.LayoutParams(-1,dp(48)));
        slider(body,R.string.dock_height,48,90,
            clamp(config.getInt("dock_height",58),48,90),value->{
                config.edit().putInt("dock_height",value).apply();
                buildHome();showHomeApps();
            });
        slider(body,R.string.dock_background_opacity,0,95,
            clamp(config.getInt("dock_bg_opacity",0),0,95),value->{
                config.edit().putInt("dock_bg_opacity",value).apply();
                buildHome();showHomeApps();
            });
        transferSettings(body,dockSection);
        Button drawerGroups=button(getString(R.string.manage_drawer_groups));
        drawerGroups.setOnClickListener(v->LauncherAdvanced.manageGroups(this,installed,()->{
            if(drawer!=null && drawer.isShowing())drawer.dismiss();
        }));
        body.addView(drawerGroups,new LinearLayout.LayoutParams(-1,dp(48)));
        Button modules=button(greek()?"Διαχείριση ενσωματωμένων εφαρμογών":"Manage built-in apps");
        modules.setOnClickListener(v->manageModules());body.addView(modules);
        Button restore=button(greek()?"Εγκατάσταση αυτόνομης εφαρμογής":"Install standalone app");
        restore.setOnClickListener(v->restoreStandalone());body.addView(restore);
        Button builtinTabs=button(greek()?"Προεπιλεγμένες Κατηγορίες":"Default Categories");
        builtinTabs.setOnClickListener(v->showBuiltinTabs(this::disposeDrawerForTaskTransition));
        body.addView(builtinTabs,new LinearLayout.LayoutParams(-1,dp(48)));
        slider(body,R.string.drawer_columns,3,7,drawerColumns,v->{
            drawerColumns=v;config.edit().putInt("drawer_columns",v).apply();
        });
        slider(body,R.string.drawer_icon_size,32,76,drawerIconSize,v->{
            drawerIconSize=v;config.edit().putInt("drawer_icon_size",v).apply();
        });
        slider(body,R.string.drawer_label_size,10,20,drawerLabelSize,v->{
            drawerLabelSize=v;config.edit().putInt("drawer_label_size",v).apply();
        });
        toggle(body,R.string.drawer_labels,drawerLabelsVisible,on->{
            drawerLabelsVisible=on;
            config.edit().putBoolean("drawer_labels",on).apply();
        });
        addChoice(body,R.string.drawer_label_lines,new String[]{"1","2","3"},
            clamp(config.getInt("drawer_label_lines",2)-1,0,2),
            selected->{
                config.edit().putInt("drawer_label_lines",selected+1).apply();
                if(drawer!=null&&drawer.isShowing())drawer.dismiss();
            });
        addChoice(body,R.string.drawer_scroll_mode,
            LauncherPersonalization.drawerScrollModes(this),drawerScrollMode,
            selected->{
                drawerScrollMode=selected;
                config.edit().putInt("drawer_scroll_mode",selected).commit();
                if(drawer!=null && drawer.isShowing())drawer.dismiss();
            });
        addChoice(body,R.string.drawer_sort,drawerSortOptions(),drawerSort,v->{
            drawerSort=v;config.edit().putInt("drawer_sort",v).remove("manual_positions_v134").remove("manual_favorites_v134").apply();showHomeApps();
            if(drawerCatalogChanged!=null)drawerCatalogChanged.run();
        });
        slider(body,R.string.drawer_item_spacing,0,24,
            clamp(config.getInt("drawer_gap",8),0,24),value->{
                config.edit().putInt("drawer_gap",value).apply();
            });
        toggle(body,R.string.drawer_show_tabs,
            config.getBoolean("drawer_show_tabs",true),on->{
                config.edit().putBoolean("drawer_show_tabs",on).apply();
            });
        toggle(body,R.string.drawer_show_search,
            config.getBoolean("drawer_show_search",true),on->{
                config.edit().putBoolean("drawer_show_search",on).apply();
            });
        toggle(body,R.string.drawer_animations,
            config.getBoolean("drawer_animations",true),on->{
                config.edit().putBoolean("drawer_animations",on).apply();
            });
        slider(body,R.string.drawer_animation_duration,0,300,
            clamp(config.getInt("drawer_animation_duration",115),0,300),value->{
                config.edit().putInt("drawer_animation_duration",value).apply();
            });
        transferSettings(body,drawerSection);
        addGestureSetting(body,R.string.gesture_up,"gesture_up",
            LauncherPersonalization.DRAWER);
        addGestureSetting(body,R.string.gesture_down,"gesture_down",
            swipeDownAction==1?LauncherPersonalization.SEARCH:
            swipeDownAction==2?LauncherPersonalization.SETTINGS:LauncherPersonalization.NONE);
        addGestureSetting(body,R.string.gesture_left,"gesture_left",LauncherPersonalization.NEXT_PAGE);
        addGestureSetting(body,R.string.gesture_right,"gesture_right",LauncherPersonalization.PREVIOUS_PAGE);
        addGestureSetting(body,R.string.gesture_two_finger_up,"gesture_two_finger_up",LauncherPersonalization.NONE);
        addGestureSetting(body,R.string.gesture_double_tap,"gesture_double_tap",
            LauncherPersonalization.NONE);
        addGestureSetting(body,R.string.gesture_pinch_in,"gesture_pinch_in",
            LauncherPersonalization.NONE);
        addGestureSetting(body,R.string.gesture_pinch_out,"gesture_pinch_out",
            LauncherPersonalization.NONE);
        addGestureSetting(body,R.string.gesture_two_finger_down,
            "gesture_two_finger_down",LauncherPersonalization.NONE);
        body.addView(text(getString(R.string.gesture_permission_note),12,false));
        transferSettings(body,gesturesSection);
        toggle(body,R.string.show_dock,dockVisible,on->{
            dockVisible=on;config.edit().putBoolean("show_dock",on).apply();
            if(dockView!=null)dockView.setVisibility(on?View.VISIBLE:View.GONE);
            renderDock();
        });
        toggle(body,R.string.show_dock_apps,config.getBoolean("show_dock_apps",true),on->{
            config.edit().putBoolean("show_dock_apps",on).apply();renderDock();
        });
        toggle(body,R.string.show_drawer_button,drawerButtonVisible,on->{
            drawerButtonVisible=on;
            config.edit().putBoolean("show_drawer_button",on).apply();
            renderDock();
        });
        transferSettings(body,dockSection);
        body.addView(text(getString(R.string.free_workspace_note),12,false));
        toggle(body,R.string.lock_layout,layoutLocked,on->{
            layoutLocked=on;
            config.edit().putBoolean("lock_layout",on).apply();
            showHomeApps();
        });
        toggle(body,R.string.infinite_home_scroll,
            config.getBoolean("infinite_home_scroll",false),on->
                config.edit().putBoolean("infinite_home_scroll",on).apply());
        toggle(body,R.string.free_workspace,freeLayout,on->{
            freeLayout=on;
            config.edit().putBoolean("free_layout",on).putBoolean("manual_positions_v134",on).apply();
            homePage=0;showHomeApps();
        });
        Button newPage=button(getString(R.string.add_workspace_page));
        newPage.setOnClickListener(v->{
            int current=Math.max(1,config.getInt("workspace_pages",1));
            if(current>=LauncherWorkspace.MAX_PAGES){
                Toast.makeText(this,R.string.workspace_page_limit,Toast.LENGTH_LONG).show();
                return;
            }
            freeLayout=true;
            config.edit().putBoolean("free_layout",true)
                .putInt("workspace_pages",current+1).apply();
            homePage=current;
            showHomeApps();
        });
        body.addView(newPage,new LinearLayout.LayoutParams(-1,dp(48)));
        Button resetLayout=button(getString(R.string.reset_workspace));
        resetLayout.setOnClickListener(v->new AlertDialog.Builder(this)
            .setTitle(R.string.reset_workspace)
            .setMessage(R.string.reset_workspace_confirm)
            .setPositiveButton(R.string.reset,(dialog,n)->{
                SharedPreferences.Editor edit=config.edit().remove("workspace_slots")
                    .remove("manual_positions_v134").putInt("workspace_pages",1);
                LauncherFolders.stageWalletReset(this,edit,false);
                edit.apply();
                pinned.add(LauncherFolders.WALLET);
                hidden.remove(LauncherFolders.WALLET);
                homePage=0;
                dirtyPackages.add(LauncherFolders.WALLET);
                refreshApps();
                refreshFolderLayout();
            }).setNegativeButton(android.R.string.cancel,null).show());
        body.addView(resetLayout,new LinearLayout.LayoutParams(-1,dp(48)));
        addLayoutReset(body);
        toggle(body,R.string.compact_home,compactHome,on->{
            compactHome=on;
            config.edit().putBoolean("compact_home",on).apply();
            buildHome();
            showHomeApps();
        });
        transferSettings(body,homeSection);
        slider(body,R.string.widget_corner_radius,0,28,widgetCornerRadius,value->{
            widgetCornerRadius=value;
            config.edit().putInt("widget_corner_radius",value).apply();
            populateWidgets();
        });
        toggle(body,R.string.widgets_on_home,widgetsOnHome,enabled->{
            widgetsOnHome=enabled;
            if(enabled)enableWidgetGrid();
            config.edit().putBoolean("widgets_on_home",enabled).apply();
            buildHome();showHomeApps();
        });
        body.addView(text(getString(R.string.widget_grid_note),12,false));
        Button addWidgets=button(getString(R.string.add_widget));
        addWidgets.setOnClickListener(v->addWidget());
        body.addView(addWidgets,new LinearLayout.LayoutParams(-1,dp(48)));
        CheckBox historyEnabled=new CheckBox(this);
        historyEnabled.setText(greek()?"Καταγραφή πρόσφατων εφαρμογών και μετρήσεων χρήσης":"Record recent apps and launch counts");
        historyEnabled.setTextColor(foregroundColor);
        historyEnabled.setChecked(config.getBoolean(HISTORY,true));
        historyEnabled.setOnCheckedChangeListener((box,on)->config.edit().putBoolean(HISTORY,on).apply());
        settingRow(body,historyEnabled,()->historyEnabled.setChecked(true));
        Button clearHistory=button(greek()?"Διαγραφή ιστορικού Launcher":"Clear launcher history");
        clearHistory.setOnClickListener(v->clearOpenHistory());body.addView(clearHistory);
        CheckBox autoFavorites=new CheckBox(this);
        autoFavorites.setText(greek()?"Αυτόματη προσθήκη νέων ενσωματωμένων εφαρμογών στα Αγαπημένα και στους υπάρχοντες φακέλους":
            "Automatically add new built-in apps to Favorites and existing folders");
        autoFavorites.setTextColor(foregroundColor);
        autoFavorites.setTextSize(14);
        autoFavorites.setChecked(config.getBoolean(LauncherFavorites.AUTO,true));
        autoFavorites.setOnCheckedChangeListener((box,enabled)->{
            config.edit().putBoolean(LauncherFavorites.AUTO,enabled).apply();
            if(enabled){reconcileBuiltInFavorites();LauncherFolders.seedRepositoryFolders(this);refreshFolderLayout();}
        });
        settingRow(body,autoFavorites,()->autoFavorites.setChecked(true));
        Button chooseFavorites=button(getString(R.string.manage_favorites));
        chooseFavorites.setOnClickListener(v->showFavoritePicker());
        body.addView(chooseFavorites,new LinearLayout.LayoutParams(-1,dp(48)));
        Button reorder=button(getString(R.string.reorder_favorites));
        reorder.setOnClickListener(v->showFavoritesOrder());
        body.addView(reorder,new LinearLayout.LayoutParams(-1,dp(48)));
        transferSettings(body,homeSection);
        Button folders=button(getString(R.string.home_folders));
        folders.setOnClickListener(v->LauncherFolders.manage(this,installed,this::refreshFolderLayout));
        body.addView(folders,new LinearLayout.LayoutParams(-1,dp(48)));
        addChoice(body,R.string.folder_icon_color,
            greek()?new String[]{"Μωβ","Γαλάζιο","Πράσινο","Πορτοκαλί","Ροζ","Απαλό μωβ"}:
                new String[]{"DedSec purple","Blue","Green","Orange","Pink","Lavender"},
            clamp(config.getInt("folder_icon_color",0),0,5),
            selected->{
                config.edit().putInt("folder_icon_color",selected).apply();
                showHomeApps();
                if(drawer!=null && drawer.isShowing())drawer.dismiss();
            });
        addChoice(body,R.string.folder_icon_shape,
            greek()?new String[]{"Στρογγυλεμένο","Τετράγωνο","Κυκλικό"}:
                new String[]{"Rounded","Square","Circle"},
            clamp(config.getInt("folder_icon_shape",0),0,2),
            selected->{
                config.edit().putInt("folder_icon_shape",selected).apply();
                showHomeApps();
                if(drawer!=null && drawer.isShowing())drawer.dismiss();
            });
        transferSettings(body,folderSection);
        Button builtIn=button(getString(R.string.catalog));
        builtIn.setOnClickListener(v->showCatalog());
        body.addView(builtIn,new LinearLayout.LayoutParams(-1,dp(48)));
        Button inspector=button(getString(R.string.inspector));
        inspector.setOnClickListener(v->startActivity(localActivity("com.dedsec.applauncher.MainActivity")));
        body.addView(inspector,new LinearLayout.LayoutParams(-1,dp(48)));
        Button fkAssistant=button(getString(R.string.open_fk_assistant));
        fkAssistant.setOnClickListener(v->startActivity(
            localActivity("com.dedsec.applauncher.FKAssistantActivity")));
        body.addView(fkAssistant,new LinearLayout.LayoutParams(-1,dp(48)));
        Button phoneTransfer=button(getString(R.string.open_phone_transfer));
        phoneTransfer.setOnClickListener(v->startActivity(
            localActivity("com.dedsec.applauncher.DedSecTransferActivity")));
        body.addView(phoneTransfer,new LinearLayout.LayoutParams(-1,dp(48)));
        transferSettings(body,systemSection);
        Button mode=button(getString(drawerMode?R.string.mode_drawer:R.string.mode_single));
        mode.setOnClickListener(v->{
            drawerMode=!drawerMode;config.edit().putBoolean("drawer",drawerMode).apply();
            mode.setText(getString(drawerMode?R.string.mode_drawer:R.string.mode_single));
            showHomeApps();
        });
        settingRow(body,mode,()->{drawerMode=true;config.edit().putBoolean("drawer",true).apply();mode.setText(getString(R.string.mode_drawer));showHomeApps();});
        transferSettings(body,homeSection);
        Button hiddenApps=button(getString(R.string.manage_hidden_apps));
        hiddenApps.setOnClickListener(v->manageHiddenApps());
        body.addView(hiddenApps,new LinearLayout.LayoutParams(-1,dp(49)));
        toggle(body,R.string.drawer_sections,config.getBoolean("drawer_sections",true),v->{
            config.edit().putBoolean("drawer_sections",v).apply();
        });
        transferSettings(body,drawerSection);
        Button automatic=button(greek()?"Ταπετσαρία ανά θέμα":"Follow theme wallpaper");
        automatic.setOnClickListener(v->{
            config.edit().putBoolean("wallpaper_follow_theme",true).putBoolean("hardware_show_logo",true).apply();
            wallpaper=lightTheme?1:0;updateThemeWallpaper();syncSystemWallpaper(true);
        });
        body.addView(automatic,new LinearLayout.LayoutParams(-1,dp(48)));
        Button dark=button(getString(R.string.wallpaper_dark));
        dark.setOnClickListener(v->applyWallpaper(0));
        body.addView(dark,new LinearLayout.LayoutParams(-1,dp(48)));
        Button light=button(getString(R.string.wallpaper_light));
        light.setOnClickListener(v->applyWallpaper(1));
        body.addView(light,new LinearLayout.LayoutParams(-1,dp(48)));
        String[] wallpaperNames=greek()?new String[]{"Charon (αρχικό έργο)","Σκούρο γκρι","Καθαρό λευκό","Καθαρό μαύρο"}:new String[]{"Charon (original artwork)","Dark grey","Pure white","Pure black"};
        for(int i=0;i<wallpaperNames.length;i++){
            final int choice=i+2;
            Button pick=button(wallpaperNames[i]);pick.setOnClickListener(v->applyWallpaper(choice));
            body.addView(pick,new LinearLayout.LayoutParams(-1,dp(48)));
        }
        CheckBox drawerArt=new CheckBox(this);drawerArt.setText(greek()?"Ταπετσαρία στο συρτάρι":"Wallpaper in app drawer");
        drawerArt.setTextColor(foregroundColor);drawerArt.setChecked(config.getBoolean("drawer_wallpaper",true));
        drawerArt.setOnCheckedChangeListener((v,on)->config.edit().putBoolean("drawer_wallpaper",on).apply());body.addView(drawerArt);
        Button scope=button(greek()?"Εφαρμογή ταπετσαρίας σε…":"Apply wallpaper to…");
        scope.setOnClickListener(v->new AlertDialog.Builder(this).setTitle(scope.getText())
            .setSingleChoiceItems(greek()?new String[]{"Αρχική Android","Αρχική + κλείδωμα"}:new String[]{"Android home","Home + lock screen"},
                clamp(config.getInt("wallpaper_scope",2),1,2)-1,(d,index)->{
                    config.edit().putInt("wallpaper_scope",index+1).remove("wallpaper_applied_choice").apply();
                    syncSystemWallpaper(true);d.dismiss();
                }).setNeutralButton(greek()?"Επαναφορά":"Reset",(d,w)->{
                    config.edit().remove("wallpaper_scope").remove("drawer_wallpaper").remove("wallpaper_applied_choice").apply();
                    drawerArt.setChecked(true);syncSystemWallpaper(true);
                }).setNegativeButton(android.R.string.cancel,null).show());
        body.addView(scope,new LinearLayout.LayoutParams(-1,dp(48)));
        Button resync=button(greek()?"Επανασυγχρονισμός ταπετσαρίας Android":"Resync Android wallpaper");
        resync.setOnClickListener(v->{config.edit().putInt("wallpaper_scope",Math.max(1,config.getInt("wallpaper_scope",2))).remove("wallpaper_applied_choice").apply();syncSystemWallpaper(true);});
        body.addView(resync,new LinearLayout.LayoutParams(-1,dp(48)));
        Button nativeImage=button(greek()?"Ορισμός εικόνας μέσω Android":"Set image using Android wallpaper picker");
        nativeImage.setOnClickListener(v->{wallpaperHandler.removeCallbacks(automaticWallpaper);applySystemWallpaper(true,true);});
        body.addView(nativeImage,new LinearLayout.LayoutParams(-1,dp(48)));
        Button nativeWallpaper=button(greek()?"Ρυθμίσεις ταπετσαρίας Android":"Android wallpaper settings");
        nativeWallpaper.setOnClickListener(v->{
            try{startActivity(Intent.createChooser(new Intent(Intent.ACTION_SET_WALLPAPER),greek()?"Ταπετσαρία":"Wallpaper"));}
            catch(Exception error){startActivity(new Intent(Settings.ACTION_SETTINGS));}
        });
        body.addView(nativeWallpaper,new LinearLayout.LayoutParams(-1,dp(48)));
        TextView recentsHint=text(greek()?"Η οθόνη πρόσφατων εφαρμογών ελέγχεται από το Android. Αν παραμένει φωτεινή, ενεργοποιήστε το σκούρο θέμα της συσκευής.":"Android controls the Recent apps screen. If it stays light, enable the device's dark theme.",13,false);
        recentsHint.setTextColor(hintTextColor);body.addView(recentsHint);
        Button localRecents=button(getString(R.string.local_recent_apps));
        localRecents.setOnClickListener(v->showLocalRecents());body.addView(localRecents);
        Button systemDisplay=button(greek()?"Ρυθμίσεις εμφάνισης Android":"Android display settings");
        systemDisplay.setOnClickListener(v->{
            try{startActivity(new Intent(Settings.ACTION_DISPLAY_SETTINGS));}
            catch(Exception e){startActivity(new Intent(Settings.ACTION_SETTINGS));}
        });
        body.addView(systemDisplay,new LinearLayout.LayoutParams(-1,dp(48)));
        Button fit=button(greek()?"Προσαρμογή εικόνας":"Wallpaper image fit");
        fit.setOnClickListener(v->new AlertDialog.Builder(this).setTitle(fit.getText())
            .setSingleChoiceItems(greek()?new String[]{"Ολόκληρη εικόνα","Γέμισμα οθόνης","Τέντωμα"}:new String[]{"Fit entire image","Fill screen","Stretch"},
                clamp(config.getInt("wallpaper_scale",0),0,2),(d,index)->{
                    config.edit().putInt("wallpaper_scale",index).remove("wallpaper_applied_choice").apply();
                    updateThemeWallpaper();syncSystemWallpaper(true);d.dismiss();
                }).setNeutralButton(greek()?"Επαναφορά":"Reset",(d,w)->{
                    config.edit().remove("wallpaper_scale").remove("wallpaper_applied_choice").apply();updateThemeWallpaper();syncSystemWallpaper(true);
                }).setNegativeButton(android.R.string.cancel,null).show());
        body.addView(fit,new LinearLayout.LayoutParams(-1,dp(48)));
        CheckBox match=new CheckBox(this);match.setText(greek()?"Αντίθεση θέματος για μονόχρωμη ταπετσαρία":"Match theme contrast for solid wallpaper");
        match.setTextColor(foregroundColor);match.setChecked(config.getBoolean("wallpaper_match_contrast",true));
        match.setOnCheckedChangeListener((v,on)->config.edit().putBoolean("wallpaper_match_contrast",on).apply());body.addView(match);
        transferSettings(body,wallpaperSection);
        Button margins=button(greek()?"Περιθώρια αρχικής οθόνης":"Home screen margins");
        margins.setOnClickListener(v->{
            LinearLayout layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);layout.setPadding(dp(16),dp(8),dp(16),dp(8));
            SeekBar horizontal=new SeekBar(this),vertical=new SeekBar(this);horizontal.setMax(28);vertical.setMax(28);
            horizontal.setProgress(clamp(config.getInt("home_outer_margin",14),0,28));
            vertical.setProgress(clamp(config.getInt("home_vertical_margin",14),0,28));
            layout.addView(text(greek()?"Οριζόντια (0–28 dp)":"Horizontal (0–28 dp)",14,false));layout.addView(horizontal);
            layout.addView(text(greek()?"Κάθετα (0–28 dp)":"Vertical (0–28 dp)",14,false));layout.addView(vertical);
            new AlertDialog.Builder(this).setTitle(margins.getText()).setView(layout)
                .setPositiveButton(android.R.string.ok,(d,w)->{config.edit().putInt("home_outer_margin",horizontal.getProgress()).putInt("home_vertical_margin",vertical.getProgress()).apply();buildHome();showHomeApps();})
                .setNeutralButton(greek()?"Επαναφορά":"Reset",(d,w)->{config.edit().remove("home_outer_margin").remove("home_vertical_margin").apply();buildHome();showHomeApps();})
                .setNegativeButton(android.R.string.cancel,null).show();
        });body.addView(margins,new LinearLayout.LayoutParams(-1,dp(48)));transferSettings(body,homeSection);

        Button language=button(getString(R.string.language));
        language.setOnClickListener(v->{
            new AlertDialog.Builder(this).setTitle("Language / Γλώσσα").setItems(new String[]{"English","Ελληνικά"},(d,index)->{if(LauncherLanguage.save(this,index==0?"en":"el"))recreate();}).show();
        });
        body.addView(language,new LinearLayout.LayoutParams(-1,dp(48)));
        transferSettings(body,systemSection);
        addLayoutReset(body);
        TextView backupNote=text(getString(R.string.layout_backup_note),12,false);
        backupNote.setTextColor(hintTextColor);
        body.addView(backupNote);
        Button protectedExport=button(greek()?"Αντίγραφο με κωδικό (.dsb)":"Export password-protected backup (.dsb)");
        protectedExport.setOnClickListener(v->BackupReview.exportLocked(this));
        body.addView(protectedExport,new LinearLayout.LayoutParams(-1,-2));
        Button saveDisplay=button(greek()?"Αποθήκευση εμφάνισης":"Save display checkpoint");
        saveDisplay.setOnClickListener(v->{
            boolean ok=copyDisplay(config,checkpoint("saved"),true);
            android.widget.Toast.makeText(this,ok?(greek()?"Αποθηκεύτηκε":"Display saved"):(greek()?"Αποτυχία":"Save failed"),0).show();
        });
        body.addView(saveDisplay,new LinearLayout.LayoutParams(-1,dp(48)));
        Button restoreDisplay=button(greek()?"Επαναφορά εμφάνισης":"Restore display checkpoint");
        restoreDisplay.setOnClickListener(v->beginDisplayRestore());
        body.addView(restoreDisplay,new LinearLayout.LayoutParams(-1,dp(48)));
        Button exportLayout=button(getString(R.string.layout_export));
        exportLayout.setOnClickListener(v->new AlertDialog.Builder(this)
            .setTitle(greek()?"Εξαγωγή χωρίς κωδικό;":"Export without a password?")
            .setMessage(greek()?"Το ZIP περιέχει σημειώσεις, πρόχειρα και σελιδοδείκτες. Για ιδιωτικά δεδομένα προτίμησε αντίγραφο με κωδικό.":"Ordinary notes, drafts and bookmarks are readable in the ZIP. Choose a password for private data.")
            .setPositiveButton(greek()?"Εξαγωγή ZIP":"Export ZIP",(d,w)->LauncherPortableBackup.export(this))
            .setNeutralButton(greek()?"Με κωδικό":"Use password",(d,w)->BackupReview.exportLocked(this))
            .setNegativeButton(android.R.string.cancel,null).show());
        body.addView(exportLayout,new LinearLayout.LayoutParams(-1,dp(48)));
        Button importLayout=button(greek()?"Επαναφορά (.dsb, ZIP ή JSON)":"Restore backup (.dsb, ZIP or JSON)");
        importLayout.setOnClickListener(v->LauncherPortableBackup.importBackup(this));
        body.addView(importLayout,new LinearLayout.LayoutParams(-1,dp(48)));
        Button termuxBackup=button(greek()?"Αντίγραφο Termux":"Back up Termux");
        termuxBackup.setOnClickListener(v->new AlertDialog.Builder(this)
            .setTitle(greek()?"Αντίγραφο Termux":"Back up and restore Termux")
            .setMessage(greek()?"Δημιούργησε αντίγραφο του αρχικού φακέλου και των πακέτων μέσα στο Termux. Επίλεξε το αρχείο εξαγωγής στο Android Savior για κοινή αποθήκευση. Η επαναφορά γίνεται μέσα στο Termux."
                :"Export your home directory and installed packages from Termux. You can include the exported archive in Android Savior and restore its contents from Termux.")
            .setPositiveButton(greek()?"Οδηγίες Termux":"Termux instructions",(dialog,which)->{
                try{
                    startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://wiki.termux.com/wiki/Backing_up_Termux")));
                }catch(android.content.ActivityNotFoundException error){
                    Toast.makeText(this,greek()?"Δεν βρέθηκε πρόγραμμα περιήγησης":"No browser is available",Toast.LENGTH_SHORT).show();
                }
            }).setNegativeButton(android.R.string.cancel,null).show());
        body.addView(termuxBackup,new LinearLayout.LayoutParams(-1,dp(48)));
        addUpdateSettings(body);
        transferSettings(body,backupSection);
        body.addView(text(getString(R.string.privacy_note),12,false));
        transferSettings(body,systemSection);

        // Nova-style primary navigation, with independently scrolling pages.
        // Never cram every setting into one dialog or place buttons over lists.
        final LinearLayout[] sections={
            homeSection,drawerSection,dockSection,folderSection,searchSection,
            lookSection,gesturesSection,notificationSection,wallpaperSection,
            backupSection,systemSection
        };
        final int[] labels={
            R.string.settings_nav_home,R.string.settings_nav_drawer,
            R.string.settings_nav_dock,R.string.settings_nav_folders,
            R.string.settings_nav_search,R.string.settings_nav_look,
            R.string.settings_nav_gestures,R.string.settings_nav_notifications,
            R.string.settings_nav_wallpapers,R.string.settings_nav_backup,
            R.string.settings_nav_system
        };
        final int[] subtitles={
            R.string.settings_desc_home,R.string.settings_desc_drawer,
            R.string.settings_desc_dock,R.string.settings_desc_folders,
            R.string.settings_desc_search,R.string.settings_desc_look,
            R.string.settings_desc_gestures,R.string.settings_desc_notifications,
            R.string.settings_desc_wallpapers,R.string.settings_desc_backup,
            R.string.settings_desc_system
        };
        final Button settingsBack=button("‹");
        final TextView settingsTitle=text(getString(R.string.launcher_settings),19,true);
        LinearLayout menu=newSettingsSection();
        menu.addView(text(getString(R.string.launcher_settings),23,true));
        final ArrayList<View> settingCards=new ArrayList<>();
        EditText settingsSearch=new EditText(this);
        settingsSearch.setSingleLine(true);
        settingsSearch.setTextColor(foregroundColor);
        settingsSearch.setHintTextColor(hintTextColor);
        settingsSearch.setTextSize(15);
        settingsSearch.setHint(R.string.settings_search_hint);
        settingsSearch.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        LinearLayout.LayoutParams searchParams=new LinearLayout.LayoutParams(-1,dp(53));
        searchParams.bottomMargin=dp(10);
        menu.addView(settingsSearch,searchParams);
        for(int i=0;i<sections.length;i++){
            final int destination=i;
            LinearLayout row=new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(16),dp(13),dp(12),dp(13));
            GradientDrawable background=new GradientDrawable();
            background.setColor(lightTheme?0xFFF1EDF7:0xFF191422);
            background.setCornerRadius(dp(12));
            background.setStroke(dp(1),lightTheme?0xFFD8C7EA:0xFF45335A);
            row.setBackground(hardware()?LauncherHardwareSkin.plate(LauncherHardwareSkin.panel(lightTheme),LauncherHardwareSkin.line(lightTheme),false):background);
            TextView label=text(getString(labels[i]),17,true);
            TextView description=text(getString(subtitles[i]),12,false);
            description.setTextColor(hintTextColor);
            row.addView(label);
            row.addView(description);
            LinearLayout.LayoutParams card=new LinearLayout.LayoutParams(-1,-2);
            card.bottomMargin=dp(8);
            menu.addView(row,card);
            settingCards.add(row);
            row.setContentDescription(getString(labels[i])+". "+getString(subtitles[i]));
            row.setOnClickListener(v->{
                scroller.removeAllViews();
                scroller.addView(sections[destination]);
                settingsTitle.setText(labels[destination]);
                settingsBack.setVisibility(View.VISIBLE);
                scroller.scrollTo(0,0);
            });
        }
        settingsSearch.addTextChangedListener(new TextWatcher(){
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            @Override public void onTextChanged(CharSequence query,int start,int before,int count){
                UniversalSearchData.Query term=new UniversalSearchData.Query(query.toString());
                for(int n=0;n<settingCards.size();n++){
                    boolean matches=term.normalized.isEmpty() ||
                        term.contains(getString(labels[n])) || term.contains(getString(subtitles[n])) ||
                        settingsMatches(sections[n],term);
                    settingCards.get(n).setVisibility(matches?View.VISIBLE:View.GONE);
                }
            }
            @Override public void afterTextChanged(Editable s){}
        });
        LinearLayout wrapper=new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setFocusableInTouchMode(true);
        wrapper.requestFocus();
        wrapper.setBackgroundColor(backgroundColor);
        LinearLayout bar=new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        settingsBack.setTextSize(25);
        settingsBack.setContentDescription(getString(R.string.settings_nav_back));
        settingsBack.setVisibility(View.GONE);
        Button settingsClose=button("×");
        settingsClose.setTextSize(23);
        settingsClose.setContentDescription(getString(R.string.close));
        bar.addView(settingsBack,new LinearLayout.LayoutParams(dp(52),dp(52)));
        bar.addView(settingsTitle,new LinearLayout.LayoutParams(0,dp(52),1));
        bar.addView(settingsClose,new LinearLayout.LayoutParams(dp(52),dp(52)));
        wrapper.addView(bar);
        scroller.setFillViewport(true);
        scroller.addView(menu);
        wrapper.addView(scroller,new LinearLayout.LayoutParams(-1,0,1));
        settingsBack.setOnClickListener(v->{
            scroller.removeAllViews();
            scroller.addView(menu);
            settingsTitle.setText(R.string.launcher_settings);
            settingsBack.setVisibility(View.GONE);
            scroller.scrollTo(0,0);
        });
        final AlertDialog currentSettings=new AlertDialog.Builder(this)
            .setView(wrapper).create();
        settingsClose.setOnClickListener(v->currentSettings.dismiss());
        settingsDialog=currentSettings;
        currentSettings.setOnDismissListener(d->{
            if(settingsDialog==currentSettings){
                settingsDialog=null;
                automaticThemeIconsCheck=null;
                rootSettingsButtons.clear();rootSettingsStatus=null;
            }
        });
        currentSettings.setOnKeyListener((dialog,key,event)->{
            if(key!=android.view.KeyEvent.KEYCODE_BACK)return false;
            if(event.getAction()==android.view.KeyEvent.ACTION_UP&&!event.isCanceled()){
                if(settingsBack.getVisibility()==View.VISIBLE)settingsBack.performClick();
                else currentSettings.dismiss();
            }
            return true;
        });
        currentSettings.show();
        if(!initialSearch.isEmpty())settingsSearch.setText(initialSearch);
        if(currentSettings.getWindow()!=null){
            currentSettings.getWindow().setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            currentSettings.getWindow().setBackgroundDrawable(
                new android.graphics.drawable.ColorDrawable(backgroundColor));
            currentSettings.getWindow().setLayout(
                ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT);
        }
        scroller.post(()->scroller.scrollTo(0,0));
    }

    private void addUpdateSettings(LinearLayout body){
        body.addView(text(getString(R.string.updates_heading),19,true));
        TextView source=text(getString(R.string.updates_source),13,false);
        source.setTextColor(hintTextColor);
        body.addView(source);
        CheckBox automatic=new CheckBox(this);
        automatic.setText(R.string.updates_auto);
        automatic.setTextColor(foregroundColor);
        automatic.setTextSize(13);
        automatic.setChecked(LauncherUpdateManager.enabled(this));
        automatic.setOnCheckedChangeListener((v,on)->{
            LauncherUpdateManager.enabled(this,on);
            refreshUpdateSettings();
        });
        body.addView(automatic,new LinearLayout.LayoutParams(-1,-2));
        Button pending=button(greek()?"Εκκρεμείς λήψεις":"Review pending downloads");
        pending.setOnClickListener(v->startActivity(new Intent(this,WeeklyUpdates.class)));
        body.addView(pending);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
            Button notify=button(greek()?"Ενεργοποίηση ειδοποιήσεων":"Enable update notifications");
            notify.setOnClickListener(v->requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},6422));
            body.addView(notify);
        }

        Button wifi=button(getString(LauncherUpdateManager.wifiOnly(this)?
            R.string.updates_wifi_yes:R.string.updates_wifi_no));
        wifi.setOnClickListener(v->{
            boolean next=!LauncherUpdateManager.wifiOnly(this);
            LauncherUpdateManager.wifiOnly(this,next);
            wifi.setText(getString(next?R.string.updates_wifi_yes:R.string.updates_wifi_no));
            refreshUpdateSettings();
        });
        body.addView(wifi,new LinearLayout.LayoutParams(-1,dp(49)));

        updateSummary=text(LauncherUpdateManager.describe(this),13,false);
        updateSummary.setTextColor(hintTextColor);
        body.addView(updateSummary,new LinearLayout.LayoutParams(-1,-2));
        updateNotes=text(LauncherUpdateManager.changelog(this),13,false);
        body.addView(updateNotes,new LinearLayout.LayoutParams(-1,-2));

        Button check=button(getString(R.string.updates_check));
        check.setOnClickListener(v->{
            check.setEnabled(false);
            LauncherUpdateManager.checkManually(this,()->{
                refreshUpdateSettings();
                check.setEnabled(true);
            });
            refreshUpdateSettings();
        });
        body.addView(check,new LinearLayout.LayoutParams(-1,dp(49)));

        updateInstall=button(getString(R.string.updates_install));
        updateInstall.setOnClickListener(v->LauncherUpdateManager.install(this));
        body.addView(updateInstall,new LinearLayout.LayoutParams(-1,dp(49)));

        updateDiscard=button(getString(R.string.updates_discard));
        updateDiscard.setOnClickListener(v->{
            LauncherUpdateManager.discard(this);
            refreshUpdateSettings();
        });
        body.addView(updateDiscard,new LinearLayout.LayoutParams(-1,dp(49)));

        TextView explanation=text(getString(R.string.updates_note),12,false);
        explanation.setTextColor(hintTextColor);
        body.addView(explanation,new LinearLayout.LayoutParams(-1,-2));

        View divider=new View(this);
        divider.setBackgroundColor(0x883E3055);
        LinearLayout.LayoutParams dividerParams=new LinearLayout.LayoutParams(-1,dp(1));
        dividerParams.topMargin=dp(12);dividerParams.bottomMargin=dp(12);
        body.addView(divider,dividerParams);
        refreshUpdateSettings();
    }
    private void refreshUpdateSettings(){
        if(updateSummary!=null)
            updateSummary.setText(LauncherUpdateManager.describe(this));
        if(updateNotes!=null)
            updateNotes.setText(LauncherUpdateManager.changelog(this));
        boolean ready=LauncherUpdateManager.ready(this);
        if(updateInstall!=null)updateInstall.setVisibility(ready?View.VISIBLE:View.GONE);
        if(updateDiscard!=null)updateDiscard.setVisibility(ready?View.VISIBLE:View.GONE);
    }

    private void showWallpaperPicker(){
        String[] names={getString(R.string.wallpaper_dark),getString(R.string.wallpaper_light),
            greek()?"Χάρων (αρχικό έργο)":"Charon (original artwork)",greek()?"Σκούρο γκρι":"Dark grey",
            greek()?"Καθαρό λευκό":"Pure white",greek()?"Καθαρό μαύρο":"Pure black"};
        new AlertDialog.Builder(this).setTitle(greek()?"Ταπετσαρία":"Wallpaper")
            .setSingleChoiceItems(names,wallpaper,(d,index)->{d.dismiss();applyWallpaper(index);})
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private ImageView.ScaleType wallpaperScale(){
        int mode=config.getInt("wallpaper_scale",0);
        return mode==1?ImageView.ScaleType.CENTER_CROP:mode==2?ImageView.ScaleType.FIT_XY:ImageView.ScaleType.FIT_CENTER;
    }
    private int wallpaperColor(int choice){
        if(choice==1||choice==4)return Color.WHITE;
        if(choice==3)return 0xff202126;
        return choice==5?Color.BLACK:LauncherHardwareSkin.BLACK;
    }
    private int wallpaperResource(int choice){
        if(choice==0)return R.drawable.dedsec_wall_dark;
        if(choice==1)return R.drawable.dedsec_wall_light;
        if(choice==2)return R.drawable.dedsec_wall_charon;
        return 0;
    }
    private void applyWallpaper(int choice){
        wallpaper=choice;
        config.edit().putInt("wallpaper_scope",clamp(config.getInt("wallpaper_scope",2),1,2)).remove("wallpaper_applied_choice").putInt("wallpaper",choice).putBoolean("wallpaper_follow_theme",false)
            .putBoolean("hardware_show_logo",true).apply();
        updateThemeWallpaper();
        syncSystemWallpaper(true);
        if(choice>=3&&config.getBoolean("wallpaper_match_contrast",true)&&(choice==4)!=lightTheme){
            config.edit().putInt("theme_mode",choice==4?1:0).apply();recreate();
        }
    }
    private boolean useSystemWallpaperSurface(){
        return config.getBoolean("hardware_show_logo",true)&&wallpaperIsCurrent();
    }
    private void updateHomeWallpaperSurface(){
        if(wallpaperPreview==null)return;
        boolean system=useSystemWallpaperSurface()&&!"TCL".equalsIgnoreCase(Build.MANUFACTURER)&&!"TCL".equalsIgnoreCase(Build.BRAND);
        boolean show=config.getBoolean("hardware_show_logo",true);
        View parent=(View)wallpaperPreview.getParent();
        if(parent!=null)parent.setBackgroundColor(system?Color.TRANSPARENT:(show?wallpaperColor(wallpaper):backgroundColor));
        if(system){
            wallpaperPreview.setImageDrawable(null);
            wallpaperPreview.setVisibility(View.INVISIBLE);
        }else{
            if(show&&wallpaperResource(wallpaper)!=0&&wallpaperPreview.getDrawable()==null)
                wallpaperPreview.setImageBitmap(previewLogo(wallpaperResource(wallpaper),memoryConstrained?320:640));
            wallpaperPreview.setVisibility(show?View.VISIBLE:View.INVISIBLE);
        }
        android.util.Log.i("DedSecWallpaper","HOME wallpaper surface="+(system?"system":"local fallback"));
    }
    private void updateThemeWallpaper(){
        if(wallpaperPreview==null)return;
        int resource=wallpaperResource(wallpaper);
        wallpaperPreview.setScaleType(wallpaperScale());
        wallpaperPreview.setImageBitmap(resource==0?null:previewLogo(resource,memoryConstrained?320:640));
        wallpaperPreview.setVisibility(View.VISIBLE);updateWallpaperDim();
        View parent=(View)wallpaperPreview.getParent();
        if(parent!=null)parent.setBackgroundColor(wallpaperColor(wallpaper));
        updateHomeWallpaperSurface();
        if(drawer!=null)drawer.dismiss();
    }
    private static final java.util.concurrent.ExecutorService WALLPAPER_WORKER=
        java.util.concurrent.Executors.newSingleThreadExecutor(task->{Thread t=new Thread(task,"dedsec-wallpaper");t.setDaemon(true);return t;});
    private static volatile int requestedWallpaper=-1;
    private static final java.util.concurrent.atomic.AtomicLong wallpaperGeneration=new java.util.concurrent.atomic.AtomicLong();
    private static volatile long wallpaperRetryAfter;
    private final android.os.Handler wallpaperHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable automaticWallpaper=()->{
        if(!isFinishing()&&!isDestroyed()&&hasWindowFocus()&&!languageRequired&&fkWakeResumed)
            applySystemWallpaper(false);
    };
    private void syncSystemWallpaper(boolean explicit){
        wallpaperHandler.removeCallbacks(automaticWallpaper);
        if(pendingNativeWallpaperChoice>=0)return;
        if(explicit){applySystemWallpaper(true);return;}
        // Avoid making wallpaper rendering and the system service compete
        // with HOME cold startup, role changes and initial window layout.
        if(!languageRequired&&fkWakeResumed&&hasWindowFocus()&&defaultHomeActive()
            &&!wallpaperIsCurrent()
            &&requestedWallpaper!=systemWallpaperChoice()
            &&android.os.SystemClock.elapsedRealtime()>=wallpaperRetryAfter)
            wallpaperHandler.postDelayed(automaticWallpaper,5000);
    }
    // The system wallpaper remains theme-matched even when HOME artwork is hidden.
    private int systemWallpaperChoice(){
        return config.getBoolean("hardware_show_logo",true)?wallpaper:(lightTheme?4:3);
    }
    private boolean wallpaperIsCurrent(){
        if(config.getInt("wallpaper_applied_choice",-1)!=systemWallpaperChoice())return false;
        try{
            WallpaperManager wm=WallpaperManager.getInstance(this);
            int id=wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM);
            // An OEM may not expose wallpaper IDs. Trust a successful setter
            // in that case rather than constantly reapplying.
            if(id>0&&id!=config.getInt("wallpaper_system_id",-1))return false;
            // The HOME surface depends on FLAG_SYSTEM only; lock wallpaper failure must not hide it.
            return true;
        }catch(RuntimeException e){return false;}
    }
    private void applySystemWallpaper(boolean explicit){applySystemWallpaper(explicit,false);}
    private void applySystemWallpaper(boolean explicit,boolean nativePicker){
        if(pendingNativeWallpaperChoice>=0)return;
        final int scope=clamp(config.getInt("wallpaper_scope",2),1,2);
        if(!explicit&&!defaultHomeActive())return;
        final int choice=systemWallpaperChoice();
        if(!explicit&&(wallpaperIsCurrent()||requestedWallpaper==choice||android.os.SystemClock.elapsedRealtime()<wallpaperRetryAfter))return;
        final long generation=wallpaperGeneration.incrementAndGet();
        requestedWallpaper=choice;
        android.content.Context app=getApplicationContext();
        WALLPAPER_WORKER.execute(()->{
            Bitmap bitmap=null,logo=null;
            java.io.File image=null;
            try{
                if(wallpaperGeneration.get()!=generation)return;
                WallpaperManager manager=WallpaperManager.getInstance(app);
                if(!manager.isWallpaperSupported()||!manager.isSetWallpaperAllowed())
                    throw new IllegalStateException("Android does not allow changing wallpaper");
                DisplayMetrics display=getResources().getDisplayMetrics();
                int width=clamp(display.widthPixels,480,memoryConstrained?720:1080);
                int height=clamp(display.heightPixels,800,memoryConstrained?1280:1920);
                if(width>height){int swap=width;width=height;height=swap;}
                bitmap=Bitmap.createBitmap(width,height,memoryConstrained?Bitmap.Config.RGB_565:Bitmap.Config.ARGB_8888);
                Canvas canvas=new Canvas(bitmap);
                canvas.drawColor(wallpaperColor(choice));
                int res=wallpaperResource(choice);
                if(res!=0){
                    // Canvas performs the final scale directly from the sampled JPEG.
                    // Do not allocate a second intermediate, resized wallpaper bitmap.
                    logo=decodeLogo(res,Math.max(width,height));
                    if(logo==null)throw new IllegalStateException("Wallpaper image unavailable");
                    int fit=config.getInt("wallpaper_scale",0);
                    float sx=width/(float)logo.getWidth(),sy=height/(float)logo.getHeight();
                    float scale=fit==1?Math.max(sx,sy):Math.min(sx,sy);
                    float w=fit==2?width:logo.getWidth()*scale,h=fit==2?height:logo.getHeight()*scale;
                    canvas.drawBitmap(logo,null,new RectF((width-w)/2f,(height-h)/2f,(width+w)/2f,(height+h)/2f),
                        new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG));
                    logo.recycle();logo=null;
                }
                canvas.setBitmap(null);
                if(wallpaperGeneration.get()!=generation||clamp(config.getInt("wallpaper_scope",2),1,2)!=scope)return;
                // Supply a real opaque PNG image to the Android static wallpaper service.
                image=java.io.File.createTempFile("dedsec-wallpaper-",".png",app.getCacheDir());
                try(java.io.OutputStream out=new java.io.FileOutputStream(image)){
                    if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))
                        throw new java.io.IOException("PNG wallpaper encoding failed");
                }
                // The encoded file is now independent of the canvas and logo. Release
                // native pixel memory before waiting for Android's wallpaper service.
                if(logo!=null){logo.recycle();logo=null;}
                bitmap.recycle();bitmap=null;
                if(wallpaperGeneration.get()!=generation)return;
                if(nativePicker){
                    java.io.File pickerImage=WallpaperImageProvider.image(app);
                    if(pickerImage.exists()&&!pickerImage.delete())throw new java.io.IOException("Cannot replace preview image");
                    if(!image.renameTo(pickerImage))throw new java.io.IOException("Cannot prepare Android wallpaper image");
                    final int previousId=manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM);
                    runOnUiThread(()->{
                        if(isFinishing()||isDestroyed()||wallpaperGeneration.get()!=generation)return;
                        try{
                            Uri uri=WallpaperImageProvider.uri(app);
                            Intent crop=manager.getCropAndSetWallpaperIntent(uri);
                            crop.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            crop.setClipData(android.content.ClipData.newRawUri("DedSec wallpaper",uri));
                            pendingNativeWallpaperChoice=choice;pendingNativeWallpaperId=previousId;
                            if(settingsDialog!=null){settingsDialog.dismiss();settingsDialog=null;}
                            startActivityForResult(crop,PICK_NATIVE_WALLPAPER);
                        }catch(Exception error){
                            pendingNativeWallpaperChoice=-1;pendingNativeWallpaperId=-1;
                            Toast.makeText(this,greek()?"Ο επιλογέας Android δεν υποστηρίζεται. Χρησιμοποιήστε τον επανασυγχρονισμό.":"Android wallpaper picker unavailable. Use Resync Android wallpaper.",Toast.LENGTH_LONG).show();
                        }
                    });
                    return;
                }
                // Independent streams for HOME and LOCK avoid combined OEM setter problems.
                int systemId;
                try(java.io.InputStream in=new java.io.FileInputStream(image)){
                    systemId=manager.setStream(in,null,true,WallpaperManager.FLAG_SYSTEM);
                }
                if(systemId<=0)throw new java.io.IOException("Android rejected system wallpaper");
                int lockId=-1;
                if(scope==2){
                    try(java.io.InputStream in=new java.io.FileInputStream(image)){
                        lockId=manager.setStream(in,null,true,WallpaperManager.FLAG_LOCK);
                    }catch(Exception lockError){android.util.Log.w("DedSecWallpaper","Home wallpaper applied; lock wallpaper rejected",lockError);}
                }
                if(wallpaperGeneration.get()!=generation)return;
                int actual=manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM);
                if(actual>0&&actual!=systemId)throw new java.io.IOException("System wallpaper ID did not match");
                config.edit().putInt("wallpaper_applied_choice",choice).putInt("wallpaper_system_id",systemId).putInt("wallpaper_lock_id",lockId).apply();
                android.util.Log.i("DedSecWallpaper","Applied Android system wallpaper id="+systemId+" lock="+lockId+" choice="+choice);
                wallpaperRetryAfter=0;
                final boolean lockApplied=scope!=2||lockId>0;
                runOnUiThread(()->{if(!isDestroyed()&&!isFinishing()&&systemWallpaperChoice()==choice){updateHomeWallpaperSurface();if(explicit)Toast.makeText(this,lockApplied?(greek()?"Η ταπετσαρία Android άλλαξε":"Android wallpaper changed"):(greek()?"Η αρχική άλλαξε, όχι η οθόνη κλειδώματος":"Home wallpaper changed; lock screen not changed"),Toast.LENGTH_SHORT).show();}});
            }catch(Exception error){
                wallpaperRetryAfter=android.os.SystemClock.elapsedRealtime()+60000;
                android.util.Log.w("DedSecWallpaper","Unable to apply system/lock wallpaper",error);
                if(explicit)runOnUiThread(()->Toast.makeText(this,getString(R.string.error,error.getMessage()),Toast.LENGTH_LONG).show());
            }finally{
                if(image!=null)image.delete();
                if(logo!=null)logo.recycle();if(bitmap!=null)bitmap.recycle();
                if(wallpaperGeneration.get()==generation)requestedWallpaper=-1;
            }
        });
    }

    private void requestDefaultHome(){
        if(Build.VERSION.SDK_INT>=29){
            RoleManager manager=(RoleManager)getSystemService(Context.ROLE_SERVICE);
            if(manager!=null && manager.isRoleAvailable(RoleManager.ROLE_HOME)){
                if(manager.isRoleHeld(RoleManager.ROLE_HOME)){
                    Toast.makeText(this,R.string.already_default,Toast.LENGTH_SHORT).show();
                }else startActivityForResult(manager.createRequestRoleIntent(RoleManager.ROLE_HOME),735);
                return;
            }
        }
        startHomeSettings();
    }
    // Only visual preferences. Never roll back locks, permissions, widget IDs or user data.
    private static final String[] DISPLAY_KEYS={"columns","rows","text","wallpaper","icon_size","grid_gap",
        "drawer_columns","drawer_icon_size","drawer","show_clock","show_search","icon_pack","theme_mode",
        "accent_preset","generated_icon_shape","icon_artwork_style","hardware_skin","performance_profile"};
    private SharedPreferences checkpoint(String slot){return getSharedPreferences("home_display_"+slot,MODE_PRIVATE);}
    private static boolean copyDisplay(SharedPreferences source,SharedPreferences target,boolean snapshot){
        Map<String,?> values=source.getAll();
        SharedPreferences.Editor change=target.edit();
        if(snapshot)change.clear().putBoolean("present",true);
        for(String k:DISPLAY_KEYS){
            Object v=values.get(k);
            if(v==null)change.remove(k);
            else if(v instanceof Integer)change.putInt(k,(Integer)v);
            else if(v instanceof Boolean)change.putBoolean(k,(Boolean)v);
            else if(v instanceof String)change.putString(k,(String)v);
            else return false;
        }
        return change.commit();
    }
    private void beginDisplayRestore(){
        SharedPreferences saved=checkpoint("saved"),guard=checkpoint("guard");
        if(!saved.getBoolean("present",false)){
            android.widget.Toast.makeText(this,greek()?"Δεν υπάρχει αντίγραφο":"No display checkpoint yet",1).show();return;
        }
        new AlertDialog.Builder(this).setMessage(greek()?"Επαναφορά εμφάνισης και πλέγματος;":"Restore the saved appearance and grid?")
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,(d,w)->{
                if(guard.getBoolean("present",false)||!copyDisplay(config,guard,true)
                    ||!guard.edit().putBoolean("requested",true).commit()){
                    android.widget.Toast.makeText(this,greek()?"Η επαναφορά απέτυχε":"Restore unavailable",1).show();return;
                }
                reloadAfterBackupRestore();
            }).show();
    }
    private boolean applyDisplayRestore(){
        SharedPreferences guard=checkpoint("guard");
        if(!guard.getBoolean("present",false))return false;
        if(guard.getBoolean("requested",false)&&guard.edit().remove("requested").commit()
            &&checkpoint("saved").getBoolean("present",false)&&copyDisplay(checkpoint("saved"),config,false))return true;
        // A previous restore did not reach a stable HOME. Revert on the next launch.
        if(copyDisplay(guard,config,false))guard.edit().clear().commit();
        return false;
    }
    void reloadAfterBackupRestore(){
        if(settingsDialog!=null){
            settingsDialog.dismiss();
            settingsDialog=null;
        }
        getWindow().getDecorView().post(()->{
            if(!isFinishing()&&!isDestroyed())recreate();
        });
    }

    private void startHomeSettings(){
        try{startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));}
        catch(Exception e){startActivity(new Intent(Settings.ACTION_SETTINGS));}
    }

    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        if(requestCode==PICK_NATIVE_WALLPAPER){
            super.onActivityResult(requestCode,resultCode,data);
            int choice=pendingNativeWallpaperChoice,previous=pendingNativeWallpaperId;
            pendingNativeWallpaperChoice=-1;pendingNativeWallpaperId=-1;
            try{
                WallpaperManager wm=WallpaperManager.getInstance(this);
                int actual=wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM);
                if(choice>=0&&choice==systemWallpaperChoice()&&actual>0&&(resultCode==RESULT_OK||actual!=previous)){
                    config.edit().putInt("wallpaper_applied_choice",choice).putInt("wallpaper_system_id",actual)
                        .putInt("wallpaper_lock_id",wm.getWallpaperId(WallpaperManager.FLAG_LOCK)).apply();
                    updateHomeWallpaperSurface();
                }
            }catch(RuntimeException error){android.util.Log.w("DedSecWallpaper","Unable to read native picker result",error);}
            return;
        }
        if(requestCode==PICK_ICON){
            if(resultCode==RESULT_OK && data!=null && data.getData()!=null
                && pendingIconPkg!=null){
                Uri uri=data.getData();
                try{
                    getContentResolver().takePersistableUriPermission(uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    config.edit().putString("custom_icon_"+pendingIconPkg,uri.toString()).apply();
                    LauncherIconOverrides.clearCache();
                    refreshFolderLayout();
                }catch(Exception error){
                    Toast.makeText(this,getString(R.string.error,error.getMessage()),
                        Toast.LENGTH_LONG).show();
                }
            }
            pendingIconPkg=null;return;
        }
        if(requestCode==PICK_WIDGET || requestCode==BIND_WIDGET || requestCode==CONFIG_WIDGET){
            if(resultCode!=RESULT_OK){discardPendingWidget();return;}
            int returned=data!=null?data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,pendingWidget):pendingWidget;
            int id=LauncherRefreshPolicy.returnedWidget(pendingWidget,returned);
            if(id<0){discardPendingWidget();return;}
            if(requestCode==PICK_WIDGET||requestCode==BIND_WIDGET)configureWidget(id);
            else acceptWidget(id);
            return;
        }
        if(LauncherPortableBackup.onResult(this,requestCode,resultCode,data))return;
        if(LauncherLayoutTransfer.onResult(this,requestCode,resultCode,data))return;
        super.onActivityResult(requestCode,resultCode,data);
    }
    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        state.putInt("home_page",homePage);
        state.putString("drawer_selection",drawerSelection);
        if(config!=null&&config.getBoolean(HISTORY,true)){
            Bundle position=pendingDrawerState;
            if(position==null&&drawer!=null&&drawer.captureState!=null)position=drawer.captureState.get();
            if(position!=null)state.putBundle("drawer_position_v1",position);
        }
        state.putString("pending_icon_pkg",pendingIconPkg);
        state.putInt("pending_widget",pendingWidget);
        state.putInt("native_wallpaper_choice",pendingNativeWallpaperChoice);
        state.putInt("native_wallpaper_id",pendingNativeWallpaperId);
    }
    @Override protected void onStart(){
        super.onStart();
        LauncherInstallResult.foreground(this);
        if(widgetHost!=null)try{widgetHost.startListening();}catch(RuntimeException unavailable){widgetsDeferred=true;}
    }
    @Override protected void onStop(){
        LauncherInstallResult.background(this);
        if(widgetHost!=null)try{widgetHost.stopListening();}catch(RuntimeException unavailable){widgetsDeferred=true;}
        // A hidden attached dialog can steal focus after Recents.
        if(drawer!=null)drawer.parkWindow();
        // Bounded app/artwork caches survive ordinary app switches.
        super.onStop();
    }
    @Override public void onTrimMemory(int level){
        super.onTrimMemory(level);
        if(level>=android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN&&!fkWakeResumed){
            logoPreviews.evictAll();
            homeTileCache.clear();
            if(originalIcons!=null)originalIcons.trimToSize(artworkBudget/2);
        }
        if(level==android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW||
           level==android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL||
           level>=android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE){
            android.util.Log.i("DedSecDrawer","Trim memory level "+level+"; retaining bounded drawer hierarchy");
            // Cache bitmaps can be reclaimed independently of visible/reusable
            // tile views. Do not destroy the drawer just because Android reports
            // transient low memory while switching its window.
            if(level==android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL||level>=android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE){trimArtwork();homeTileCache.clear();}
            if(level==android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW&&memoryConstrained&&originalIcons!=null)
                originalIcons.trimToSize(artworkBudget/2);
            // Ordinary background trim callbacks must not evict visible icon artwork.
            if(level>=android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE&&!fkWakeResumed&&drawer!=null&&!drawer.isShowing()){
                android.util.Log.i("DedSecDrawer","Disposing hidden drawer while backgrounded at critical memory pressure");
                drawer.dismiss();
            }
        }
    }
    @Override public void onLowMemory(){super.onLowMemory();trimArtwork();}
    @Override protected void onDestroy(){
        if(timeControls!=null)timeControls.close();
        cancelRepository.set(true);
        if(repositoryProgress!=null&&repositoryProgress.isShowing())repositoryProgress.dismiss();
        if(config!=null)config.unregisterOnSharedPreferenceChangeListener(layoutWatcher);
        layoutBaseline=null;undoPoint=null;
        geometryHandler.removeCallbacksAndMessages(null);homeTileCache.clear();
        updateHandler.removeCallbacksAndMessages(null);
        badgeHandler.removeCallbacksAndMessages(null);
        wallpaperHandler.removeCallbacksAndMessages(null);
        refreshGeneration++;
        packageHandler.removeCallbacksAndMessages(null);
        if(packageReceiverRegistered){unregisterReceiver(packageReceiver);packageReceiverRegistered=false;}
        iconWaiters.clear();requestedIcons.clear();iconLoader.shutdownNow();artworkWarmWorker.shutdownNow();
        homeEditHandler.removeCallbacksAndMessages(null);
        searchRenderHandler.removeCallbacksAndMessages(null);
        if(drawer!=null)drawer.dismiss();
        trimArtwork();
        super.onDestroy();
    }

    private void requestGestureAccessibility(){
        new AlertDialog.Builder(this)
            .setTitle(R.string.gesture_accessibility_settings)
            .setMessage(R.string.gesture_accessibility_required)
            .setPositiveButton(R.string.gesture_accessibility_settings,(dialog,index)->{
                try{startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}
                catch(Exception ignored){startActivity(new Intent(Settings.ACTION_SETTINGS));}
            })
            .setNegativeButton(android.R.string.cancel,null)
            .show();
    }

    // Keep a single in-memory snapshot. Coalesce folder detach, pin and move
    // notifications from the same UI action before committing the undo point.
    private final Set<String> undoKeys=new HashSet<>(java.util.Arrays.asList(
        "workspace_slots","workspace_pages","manual_positions_v134","free_layout","pinned","folders","dock_apps","dock_slots","columns","rows"));
    private Map<String,Object> layoutBaseline,undoPoint;
    private boolean layoutCheckQueued;
    private Map<String,Object> layoutState(){
        Map<String,Object> state=new HashMap<>();
        Map<String,?> all=config.getAll();
        for(String key:undoKeys)if(all.containsKey(key))state.put(key,all.get(key));
        return state;
    }
    private final Runnable finishLayoutEdit=()->{
        layoutCheckQueued=false;
        if(layoutBaseline==null||isDestroyed())return;
        Map<String,Object> next=layoutState();
        if(!next.equals(layoutBaseline)){undoPoint=layoutBaseline;layoutBaseline=next;}
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener layoutWatcher=(prefs,key)->{
        if(!layoutCheckQueued&&undoKeys.contains(key)){
            layoutCheckQueued=true;getWindow().getDecorView().post(finishLayoutEdit);
        }
    };
    private void startLayoutUndo(){
        layoutBaseline=layoutState();config.registerOnSharedPreferenceChangeListener(layoutWatcher);
    }
    private void undoLayout(){
        if(undoPoint==null){
            Toast.makeText(this,greek()?"Καμία πρόσφατη αλλαγή":"No recent layout change",Toast.LENGTH_SHORT).show();return;
        }
        new AlertDialog.Builder(this).setTitle(greek()?"Αναίρεση αλλαγής διάταξης;":"Undo last layout change?")
            .setMessage(greek()?"Επαναφέρει την προηγούμενη διάταξη, φακέλους, αγαπημένα και dock.":"Restore the previous grid, folders, favorites and dock.")
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,(d,w)->{
                if(undoPoint==null||!layoutState().equals(layoutBaseline))return;
                config.unregisterOnSharedPreferenceChangeListener(layoutWatcher);
                SharedPreferences.Editor edit=config.edit();
                for(String key:undoKeys){
                    Object value=undoPoint.get(key);
                    if(value==null)edit.remove(key);
                    else if(value instanceof String)edit.putString(key,(String)value);
                    else if(value instanceof Integer)edit.putInt(key,(Integer)value);
                    else if(value instanceof Boolean)edit.putBoolean(key,(Boolean)value);
                }
                undoPoint=null;layoutBaseline=null;edit.apply();
                reloadAfterBackupRestore();
            }).show();
    }
    private void showHomeEditMenu(){
        String[] items={getString(R.string.launcher_settings),getString(R.string.add_widget),
            getString(R.string.manage_favorites),getString(R.string.choose_icon_pack),
            greek()?"Ταπετσαρία":"Wallpaper",greek()?"Ρύθμιση dock":"Dock customization",
            greek()?"Ενεργοποίηση φωνής FK":"Enable FK wake phrase",
            greek()?"Άνοιγμα FK":"Open FK",
            greek()?"Αναίρεση αλλαγής διάταξης":"Undo last layout change"};
        new AlertDialog.Builder(this).setTitle(greek()?"Επεξεργασία αρχικής":"Home screen edit")
            .setItems(items,(d,i)->{
                switch(i){
                    case 0:showSettings();break;
                    case 1:addWidget();break;
                    case 2:showFavoritePicker();break;
                    case 3:selectIconPack();break;
                    case 4:showWallpaperPicker();break;
                    case 5:LauncherAdvanced.manageDock(this,installed,this::renderDock);break;
                    case 6:configureFkWake();break;
                    case 7:startActivity(localActivity("com.dedsec.applauncher.FKAssistantActivity"));break;
                    case 8:undoLayout();break;
                }
            }).setNegativeButton(android.R.string.cancel,null).show();
    }

    private void showLocalRecents(){
        ArrayList<LaunchEntry> recent=new ArrayList<>();
        for(LaunchEntry entry:installed)if(!hidden.contains(entry.pkg)&&config.getLong("last_opened_"+entry.pkg,0)>0)recent.add(entry);
        recent.sort((a,b)->Long.compare(config.getLong("last_opened_"+b.pkg,0),config.getLong("last_opened_"+a.pkg,0)));
        AlertDialog.Builder panel=new AlertDialog.Builder(this,android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.local_recent_apps).setNegativeButton(android.R.string.cancel,null);
        if(recent.isEmpty())panel.setMessage(greek()?"Άνοιξε μια εφαρμογή από το DedSec για να εμφανιστεί εδώ.":"Open an app from DedSec to see it here.");
        else{
            String[] labels=new String[recent.size()];
            for(int i=0;i<recent.size();i++){
                LaunchEntry item=recent.get(i);
                labels[i]=LauncherAdvanced.customLabel(this,item.pkg,item.label);
            }
            panel.setItems(labels,(dialog,index)->open(recent.get(index)));
        }
        panel.show();
    }
    private boolean performHomeGesture(int action){
        switch(action){
            case LauncherPersonalization.DRAWER:
                showDrawer();return true;
            case LauncherPersonalization.RECENT_APPS:
                showLocalRecents();return true;
            case LauncherPersonalization.SEARCH:
                if(search==null)return false;
                search.setVisibility(View.VISIBLE);
                search.requestFocus();
                android.view.inputmethod.InputMethodManager keyboard=
                    (android.view.inputmethod.InputMethodManager)getSystemService(
                        Context.INPUT_METHOD_SERVICE);
                if(keyboard!=null)keyboard.showSoftInput(search,
                    android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                return true;
            case LauncherPersonalization.SETTINGS:
                showSettings();return true;
            case LauncherPersonalization.NOTIFICATIONS:
                if(!GhostAssistService.showNotifications())requestGestureAccessibility();
                return true;
            case LauncherPersonalization.QUICK_SETTINGS:
                if(!GhostAssistService.showQuickSettings())requestGestureAccessibility();
                return true;
            case LauncherPersonalization.LOCK:
                if(!GhostAssistService.lockScreen())requestGestureAccessibility();
                return true;
            case LauncherPersonalization.FIRST_PAGE:
                homePage=0;showHomeApps();return true;
            case LauncherPersonalization.NEXT_PAGE:
                moveHomePage(1);return true;
            case LauncherPersonalization.PREVIOUS_PAGE:
                moveHomePage(-1);return true;
            case LauncherPersonalization.INSPECTOR:
                startActivity(localActivity("com.dedsec.applauncher.MainActivity"));return true;
            default:return false;
        }
    }

    private boolean moveHomePage(int movement){
        if(homePageCount<2)return false;
        int next=homePage+movement;
        if(config.getBoolean("infinite_home_scroll",false))
            next=Math.floorMod(next,homePageCount);
        else next=clamp(next,0,homePageCount-1);
        if(next==homePage)return false;
        homePage=next;
        showHomeApps(false);
        if(homeGrid!=null)homeGrid.setSelection(0);
        return true;
    }

    private boolean insideHomeGrid(MotionEvent event){
        if(homeGrid==null || homeGrid.getWidth()<=0 || homeGrid.getHeight()<=0)
            return false;
        int[] position=new int[2];
        homeGrid.getLocationOnScreen(position);
        float x=event.getRawX()-position[0],y=event.getRawY()-position[1];
        return x>=0 && y>=0 && x<homeGrid.getWidth() && y<homeGrid.getHeight();
    }

    private boolean onEmptyWorkspace(MotionEvent event){
        if(!insideHomeGrid(event))return false;
        if(homeWidgetLayer!=null)for(int i=0;i<homeWidgetLayer.getChildCount();i++){
            View widget=homeWidgetLayer.getChildAt(i);
            android.graphics.Rect r=new android.graphics.Rect();
            if(widget.getVisibility()==View.VISIBLE && widget.getGlobalVisibleRect(r) && r.contains((int)event.getRawX(),(int)event.getRawY()))return false;
        }
        int[] position=new int[2];
        homeGrid.getLocationOnScreen(position);
        int slot=homeGrid.pointToPosition(
            (int)(event.getRawX()-position[0]),
            (int)(event.getRawY()-position[1]));
        return slot==GridView.INVALID_POSITION ||
            (slot>=0 && slot<visible.size() && visible.get(slot).placeholder);
    }

    private float twoPointerSpan(MotionEvent event){
        return (float)Math.hypot(event.getX(1)-event.getX(0),
            event.getY(1)-event.getY(0));
    }

    private void resetHomeGestureState(){
        homeEditHandler.removeCallbacks(homeEditHold);
        emptyHold=false;emptyHoldTriggered=false;multiGestureTriggered=false;
        gesturePinchStart=0f;lastEmptyTap=0L;
        placementTouch=false;dockPlacementTouch=false;
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event){
        if(routeDockPlacement(event))return true;
        if(routePlacementTouch(event))return true;
        int type=event.getActionMasked();
        if(type==MotionEvent.ACTION_DOWN){
            gestureStartY=event.getY();gestureStartX=event.getX();
            multiGestureTriggered=false;
            emptyHoldTriggered=false;
            emptyHold=onEmptyWorkspace(event);
            homeEditHandler.removeCallbacks(homeEditHold);
            if(emptyHold)homeEditHandler.postDelayed(homeEditHold,android.view.ViewConfiguration.getLongPressTimeout());
        }
        if(type==MotionEvent.ACTION_MOVE && (Math.abs(gestureStartX-event.getX())>dp(12)||Math.abs(gestureStartY-event.getY())>dp(12)) ||
            type==MotionEvent.ACTION_POINTER_DOWN || type==MotionEvent.ACTION_UP || type==MotionEvent.ACTION_CANCEL){
            emptyHold=false;homeEditHandler.removeCallbacks(homeEditHold);
        }
        if(emptyHoldTriggered && type!=MotionEvent.ACTION_DOWN){
            if(type==MotionEvent.ACTION_UP || type==MotionEvent.ACTION_CANCEL)emptyHoldTriggered=false;
            return true;
        }
        if(type==MotionEvent.ACTION_POINTER_DOWN && event.getPointerCount()==2
            && insideHomeGrid(event)){
            gesturePinchStart=twoPointerSpan(event);
            gestureTwoFingerY=(event.getY(0)+event.getY(1))/2f;
            multiGestureTriggered=false;
        }
        if(type==MotionEvent.ACTION_MOVE && event.getPointerCount()==2 &&
            gesturePinchStart>0 && !multiGestureTriggered){
            float span=twoPointerSpan(event);
            float center=(event.getY(0)+event.getY(1))/2f;
            int action=LauncherPersonalization.NONE;
            if(Math.abs(span-gesturePinchStart)>dp(68)){
                action=config.getInt(span<gesturePinchStart?
                    "gesture_pinch_in":"gesture_pinch_out",0);
            }else if(Math.abs(center-gestureTwoFingerY)>dp(95) &&
                Math.abs(span-gesturePinchStart)<dp(50)){
                action=config.getInt(center>gestureTwoFingerY?"gesture_two_finger_down":"gesture_two_finger_up",0);
            }
            if(action!=LauncherPersonalization.NONE){
                multiGestureTriggered=true;
                performHomeGesture(action);
                return true;
            }
        }
        if(type==MotionEvent.ACTION_POINTER_UP || type==MotionEvent.ACTION_CANCEL){
            gesturePinchStart=0;
        }
        if(type==MotionEvent.ACTION_UP && !multiGestureTriggered){
            float dx=gestureStartX-event.getX();
            float dy=gestureStartY-event.getY();
            if(Math.abs(dx)<dp(23) && Math.abs(dy)<dp(23)
                && onEmptyWorkspace(event)){
                long now=android.os.SystemClock.uptimeMillis();
                if(now-lastEmptyTap<380 &&
                    Math.abs(event.getRawX()-lastEmptyX)<dp(55) &&
                    Math.abs(event.getRawY()-lastEmptyY)<dp(55)){
                    lastEmptyTap=0L;
                    int action=config.getInt("gesture_double_tap",0);
                    if(performHomeGesture(action))return true;
                }else{
                    lastEmptyTap=now;
                    lastEmptyX=event.getRawX();lastEmptyY=event.getRawY();
                }
            }
            if(Math.abs(dx)>dp(70) && Math.abs(dx)>1.5f*Math.abs(dy) &&
                gestureStartY>getResources().getDisplayMetrics().heightPixels*0.20f){
                int action=config.getInt(dx>0?"gesture_left":"gesture_right",dx>0?LauncherPersonalization.NEXT_PAGE:LauncherPersonalization.PREVIOUS_PAGE);
                if(action!=LauncherPersonalization.NONE){
                    MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(cancel);cancel.recycle();
                    if(performHomeGesture(action))return true;
                }
            }
            if(Math.abs(dx)<dp(100)){
                if(gestureStartY>getResources().getDisplayMetrics().heightPixels*0.75f
                    && dy>dp(105)){
                    if(performHomeGesture(config.getInt("gesture_up",
                        LauncherPersonalization.DRAWER)))return true;
                }
                if(dy< -dp(115) && gestureStartY>
                    getResources().getDisplayMetrics().heightPixels*0.22f){
                    int fallback=swipeDownAction==1?LauncherPersonalization.SEARCH:
                        swipeDownAction==2?LauncherPersonalization.SETTINGS:
                            LauncherPersonalization.NONE;
                    if(performHomeGesture(config.getInt("gesture_down",fallback)))
                        return true;
                }
            }
        }
        return super.dispatchTouchEvent(event);
    }

    @Override public void onConfigurationChanged(Configuration configuration){
        super.onConfigurationChanged(configuration);
        // Android 12+ wallpaper palettes can change overlay asset paths even
        // though DedSec uses its own fixed themes. Keep the existing HOME,
        // widgets, drawer and icon caches instead of holding two view trees.
        // Other configuration changes (density, rotation, locale, font
        // scale and night mode) retain Android's normal recreation behavior.
        android.util.Log.i("DedSecLifecycle","HOME resource configuration updated in place");
        if(languageRequired||isDestroyed()||config==null)return;
        updateHomeWallpaperSurface();
        scheduleHomeGeometry();
        refreshVisibleBadges();
    }

    @Override protected void onResume(){
        super.onResume();
        if(languageRequired)return;
        if(pendingStoreApp!=null&&!BUNDLED_INSTALL_BUSY.get()){
            RepositoryApp app=pendingStoreApp;pendingStoreApp=null;openStoreListing(app,false);
        }
        android.util.Log.i("DedSecLifecycle","HOME resumed, return="+returningFromApp);
        boolean resumeDrawer=returningFromApp&&drawer!=null&&drawer.resumeAfterModule;
        if(drawer!=null)drawer.resumeAfterModule=false;
        returningFromApp=false;
        fkWakeResumed=true;
        if(refreshDeferred){
            refreshPolicy.reset();
            packageHandler.removeCallbacks(discoverChangedApps);
            packageHandler.post(discoverChangedApps);
        }
        if(homeSearchPending)showHomeApps();
        if(widgetsDeferred)populateWidgets();
        if(resumeDrawer&&!isFinishing()&&!isDestroyed())showDrawer();
        warmChangedArtwork();
        scheduleHomeGeometry();
        FKWakeSession.setHomeVisible(hasWindowFocus());
        refreshFkWakeButton();startPendingFkWake();
        // Scheduling is inexpensive; automatic network work is delegated to
        // the device-idle job. Cancel a stale Activity callback on recreation.
        updateHandler.removeCallbacks(bootstrapUpdates);
        updateHandler.post(bootstrapUpdates);
        if(!updateReceiverRegistered){
            IntentFilter filter=new IntentFilter(LauncherUpdateManager.STATUS_ACTION);
            if(Build.VERSION.SDK_INT>=33)
                registerReceiver(updateReceiver,filter,Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(updateReceiver,filter);
            updateReceiverRegistered=true;
        }
        if(!dotReceiverRegistered){
            IntentFilter dotFilter=new IntentFilter(LauncherNotificationDots.ACTION);
            if(Build.VERSION.SDK_INT>=33)
                registerReceiver(dotReceiver,dotFilter,Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(dotReceiver,dotFilter);
            dotReceiverRegistered=true;
        }
        if(settingsDialog!=null&&settingsDialog.isShowing()){
            refreshUpdateSettings();
            refreshRootSettings();
        }
        if(defaultHomeStatus!=null)defaultHomeStatus.setText(getString(
            defaultHomeActive()?R.string.default_status_on:R.string.default_status_off));
        refreshVisibleBadges();
        badgeHandler.removeCallbacks(ownBadgeTick);
        badgeIntervalMs=5000;
        if(embeddedNotificationDots)badgeHandler.postDelayed(ownBadgeTick,5000);
        syncSystemWallpaper(false);
    }
    private void refreshFkWakeButton(){
        if(fkWakeButton==null)return;
        boolean on=fkWake!=null && fkWake.active();
        fkWakeButton.setVisibility(config.getBoolean("show_fk_bar",true)?View.VISIBLE:View.GONE);
        fkWakeButton.setText(on?"FK ●":"FK");
        fkWakeButton.setContentDescription(on?
            (greek()?"Διακοπή ακρόασης FK":"Stop FK listening"):
            (greek()?"Ενεργοποίηση φωνής FK":"Enable FK wake phrase"));
    }
    private void configureFkWake(){
        if(fkWake==null)return;
        if(fkWake.active()){fkWake.stop();return;}
        if(!FKWakeSession.available(this)){
            new AlertDialog.Builder(this)
                .setMessage(greek()?"Η τοπική ενεργοποίηση απαιτεί Android 12+ και συμβατή αναγνώριση στη συσκευή.":"Wake phrases require Android 12+ and a compatible on-device recognizer.")
                .setPositiveButton(greek()?"Άνοιγμα FK":"Open FK",(d,w)->startActivity(localActivity("com.dedsec.applauncher.FKAssistantActivity")))
                .setNegativeButton(android.R.string.cancel,null).show();return;
        }
        new AlertDialog.Builder(this)
            .setTitle(greek()?"Φωνητική ενεργοποίηση FK":"FK wake phrase")
            .setMessage(greek()?"Το μικρόφωνο ακούει τοπικά με μόνιμη ειδοποίηση. Από προεπιλογή κάνει παύση όταν κλείνει η οθόνη. Μπορείς να το σταματήσεις ανά πάσα στιγμή.":"Enable local background listening with an ongoing notification. Listening pauses when the screen turns off by default. You can stop it any time.")
            .setPositiveButton("Hey FK",(d,w)->enableFkWake("en-US"))
            .setNeutralButton("Γεια FK",(d,w)->enableFkWake("el-GR"))
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private void enableFkWake(String language){
        fkWakeLanguage=language;
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
            !=android.content.pm.PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},FK_WAKE_MIC);return;
        }
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},FK_WAKE_NOTIFY);return;}
        if(!((android.app.NotificationManager)getSystemService(NOTIFICATION_SERVICE)).areNotificationsEnabled()){Toast.makeText(this,greek()?"Ενεργοποίησε τις ειδοποιήσεις FK.":"Enable launcher notifications before background listening.",Toast.LENGTH_LONG).show();return;}
        // Explicit opt-in; never silently start at boot.
        fkWakePending=true;
        startPendingFkWake();
    }
    private void startPendingFkWake(){
        if(fkWakePending && fkWakeResumed && hasWindowFocus() && !isFinishing()){
            fkWakePending=false;
            fkWake.start(fkWakeLanguage);
            getWindow().getDecorView().postDelayed(this::refreshFkWakeButton,500);
        }
    }
    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(requestCode,permissions,grants);
        if(requestCode==6421){
            if(grants.length>0&&grants[0]==android.content.pm.PackageManager.PERMISSION_GRANTED){ModuleNotifications.ensureChannels(this);try{startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));}catch(Exception ignored){}}
            return;
        }
        if(requestCode==FK_WAKE_MIC||requestCode==FK_WAKE_NOTIFY){
            if(grants.length>0 && grants[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)
                enableFkWake(fkWakeLanguage);
            else {fkWakePending=false;Toast.makeText(this,greek()?"Δεν δόθηκε άδεια μικροφώνου.":"Microphone permission denied.",Toast.LENGTH_SHORT).show();}
        }
    }
    @Override public void onWindowFocusChanged(boolean hasFocus){
        super.onWindowFocusChanged(hasFocus);
        FKWakeSession.setHomeVisible(hasFocus&&fkWakeResumed&&!languageRequired);
        if(hasFocus&&!languageRequired){refreshFkWakeButton();startPendingFkWake();if(wallpaperPreview!=null&&wallpaperPreview.getVisibility()==View.VISIBLE&&useSystemWallpaperSurface())updateHomeWallpaperSurface();syncSystemWallpaper(false);}
        else wallpaperHandler.removeCallbacks(automaticWallpaper);
    }
    @Override protected void onPause(){
        if(timeControls!=null)timeControls.cancel();
        if(universalSearchDialog!=null)universalSearchDialog.dismiss();
        updateHandler.removeCallbacks(bootstrapUpdates);
        geometryHandler.removeCallbacks(stableHomeGeometry);
        badgeHandler.removeCallbacks(ownBadgeTick);
        wallpaperHandler.removeCallbacks(automaticWallpaper);
        if(languageRequired){super.onPause();return;}
        if(movingDockApp!=null)cancelDockPlacement();
        if(movingApp!=null)cancelPlacement();
        resetHomeGestureState();
        searchRenderHandler.removeCallbacks(renderSearchResults);
        fkWakeResumed=false;
        fkWakePending=false;
        FKWakeSession.setHomeVisible(false);
        if(dotReceiverRegistered){
            unregisterReceiver(dotReceiver);
            dotReceiverRegistered=false;
        }
        if(updateReceiverRegistered){
            unregisterReceiver(updateReceiver);
            updateReceiverRegistered=false;
        }
        super.onPause();
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        setIntent(intent);
        // A system Home press closes the drawer while preserving its search and scroll.
        // Back from an activity resumes this instance without sending a Home intent.
        if(intent!=null && Intent.ACTION_MAIN.equals(intent.getAction()) && intent.hasCategory(Intent.CATEGORY_HOME)){
            hideDrawer();
            if(movingDockApp!=null)cancelDockPlacement();
            if(movingApp!=null)cancelPlacement();
            resetHomeGestureState();
        }
        if(search!=null&&!returningFromApp){
            search.clearFocus();
            android.view.inputmethod.InputMethodManager keyboard=
                (android.view.inputmethod.InputMethodManager)getSystemService(
                    Context.INPUT_METHOD_SERVICE);
            if(keyboard!=null && search.getWindowToken()!=null)
                keyboard.hideSoftInputFromWindow(search.getWindowToken(),0);
        }
        processFkNavigation(intent);
    }
    @Override public void onBackPressed(){
        // A HOME activity must not be finished by an ordinary Back press.
        // Close launcher overlays first; otherwise return to the first page.
        if(movingDockApp!=null){cancelDockPlacement();return;}
        if(movingApp!=null){cancelPlacement();return;}
        if(drawer!=null && drawer.isShowing()){
            hideDrawer();
            return;
        }
        if(search!=null && search.length()>0){
            search.setText("");
            search.clearFocus();
            return;
        }
        if(homePage>0){
            homePage=0;
            showHomeApps();
        }
    }
}
