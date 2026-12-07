import re
import sys
from pathlib import Path

project = Path(sys.argv[1])
app = sys.argv[2]

# Groovy interprets two closure-style build types on one physical line as
# a chained call (debug becomes a method on release). Reformat the generated
# one-line block into unambiguous Gradle syntax.
gradle = project / "app" / "build.gradle"
gradle_text = gradle.read_text(encoding="utf-8")
gradle_text = re.sub(r"versionCode\s+\d+", "versionCode 4", gradle_text, count=1)
gradle_text = re.sub(r'versionName\s+"[^"]+"', 'versionName "1.0.3"', gradle_text, count=1)
pattern = r"buildTypes\s*\{\s*release\s*\{([^{}]*)\}\s*debug\s*\{([^{}]*)\}\s*\}"
match = re.search(pattern, gradle_text, flags=re.S)
if match:
    release_body = match.group(1).strip()
    debug_body = match.group(2).strip()
    replacement = (
        "buildTypes {\n"
        "        release { " + release_body + " }\n"
        "        debug { " + debug_body + " }\n"
        "    }"
    )
    gradle_text = re.sub(pattern, lambda _m: replacement, gradle_text, count=1, flags=re.S)
    gradle.write_text(gradle_text, encoding="utf-8")
elif not (re.search(r"\brelease\s*\{", gradle_text) and re.search(r"\bdebug\s*\{", gradle_text)):
    raise SystemExit("No valid release/debug buildTypes configuration found")
gradle.write_text(gradle_text, encoding="utf-8")

# Keep compatibility repairs idempotent: archived sources may already contain
# them after a future source refresh.
if app == "DigitalFootprintFinder":
    core = project / "app" / "src" / "main" / "python" / "digital_footprint_core.py"
    src = core.read_text(encoding="utf-8").splitlines()
    fixed = []
    for line in src:
        if "html.escape(e['source_url']" in line and 'f"<td>{' in line:
            indent = line[:len(line) - len(line.lstrip())]
            fixed.append(
                indent
                + 'f"""<td>{(\'<a href="\' + html.escape(e[\'source_url\'], quote=True) + \'">source</a>\') if e[\'source_url\'] else \'\'}</td>"""'
            )
        else:
            fixed.append(line)
    core.write_text("\n".join(fixed) + "\n", encoding="utf-8")

    activity = project / "app" / "src" / "main" / "java" / "com" / "dedsec" / "digitalfootprint" / "MainActivity.java"
    java = activity.read_text(encoding="utf-8")
    spinner_old = 'mode.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,a));'
    if spinner_old in java:
        spinner_new = (
            'ArrayAdapter<String> modeAdapter=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,a){'
            'public View getView(int p,View c,ViewGroup parent){TextView v=(TextView)super.getView(p,c,parent);'
            'v.setTextColor(Color.WHITE);v.setBackgroundColor(Color.BLACK);v.setPadding(24,12,24,12);return v;}'
            'public View getDropDownView(int p,View c,ViewGroup parent){TextView v=(TextView)super.getDropDownView(p,c,parent);'
            'v.setTextColor(Color.WHITE);v.setBackgroundColor(Color.BLACK);v.setPadding(24,18,24,18);return v;}};'
            'modeAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);mode.setAdapter(modeAdapter);'
        )
        java = java.replace(spinner_old, spinner_new, 1)
    webview_old = 'report=new WebView(this);report.getSettings().setJavaScriptEnabled(false);'
    if webview_old in java:
        java = java.replace(
            webview_old,
            'report=new WebView(this);report.setBackgroundColor(Color.BLACK);report.getSettings().setJavaScriptEnabled(false);',
            1,
        )
    activity.write_text(java, encoding="utf-8")

# Heavy embedded-Python startup must never block Android's UI thread.
if app == "Connections":
    activity = project / "app" / "src" / "main" / "java" / "com" / "dedsec" / "connections" / "MainActivity.java"
    java = activity.read_text(encoding="utf-8")
    old = 'void start(){ try{ if(!Python.isStarted())Python.start(new AndroidPlatform(getApplicationContext())); PyObject m=Python.getInstance().getModule("android_entry"); m.callAttr("initialize",getFilesDir().getAbsolutePath()); JSONObject j=new JSONObject(m.callAttr("start_server",true).toString()); buildUi(j);}catch(Exception e){error(e);} }'
    new = 'void start(){ new Thread(()->{try{if(!Python.isStarted())Python.start(new AndroidPlatform(getApplicationContext()));PyObject m=Python.getInstance().getModule("android_entry");m.callAttr("initialize",getFilesDir().getAbsolutePath());JSONObject j=new JSONObject(m.callAttr("start_server",true).toString());runOnUiThread(()->{try{buildUi(j);}catch(Exception e){error(e);}});}catch(Exception e){runOnUiThread(()->error(e));}},"ConnectionsInit").start(); }'
    if old in java:
        java = java.replace(old, new, 1)
    elif '"ConnectionsInit"' not in java:
        raise SystemExit("Connections startup pattern not found")
    java = java.replace('web=new WebView(this); WebSettings s=web.getSettings();', 'web=new WebView(this); web.setBackgroundColor(Color.BLACK); WebSettings s=web.getSettings();', 1)
    activity.write_text(java, encoding="utf-8")

if app == "DedSecsServer":
    activity = project / "app" / "src" / "main" / "java" / "com" / "dedsec" / "server" / "MainActivity.java"
    java = activity.read_text(encoding="utf-8")
    old = 'void start(){try{if(!Python.isStarted())Python.start(new AndroidPlatform(getApplicationContext()));PyObject m=Python.getInstance().getModule("android_entry");m.callAttr("initialize",getFilesDir().getAbsolutePath());JSONObject j=new JSONObject(m.callAttr("start_server").toString());ui(j);}catch(Exception e){setContentView(t("Start failed:\\n"+e,15));}}'
    new = 'void start(){new Thread(()->{try{if(!Python.isStarted())Python.start(new AndroidPlatform(getApplicationContext()));PyObject m=Python.getInstance().getModule("android_entry");m.callAttr("initialize",getFilesDir().getAbsolutePath());JSONObject j=new JSONObject(m.callAttr("start_server").toString());runOnUiThread(()->{try{ui(j);}catch(Exception e){setContentView(t("Start failed:\\n"+e,15));}});}catch(Exception e){runOnUiThread(()->setContentView(t("Start failed:\\n"+e,15)));}},"ServerInit").start();}'
    if old in java:
        java = java.replace(old, new, 1)
    elif '"ServerInit"' not in java:
        raise SystemExit("DedSecsServer startup pattern not found")
    java = java.replace('web=new WebView(this);WebSettings s=web.getSettings();', 'web=new WebView(this);web.setBackgroundColor(Color.BLACK);WebSettings s=web.getSettings();', 1)
    activity.write_text(java, encoding="utf-8")

if app == "DigitalFootprintFinder":
    activity = project / "app" / "src" / "main" / "java" / "com" / "dedsec" / "digitalfootprint" / "MainActivity.java"
    java = activity.read_text(encoding="utf-8")
    old = 'void ui(){try{if(!Python.isStarted())Python.start(new AndroidPlatform(getApplicationContext()));Python.getInstance().getModule("android_entry").callAttr("initialize",getFilesDir().getAbsolutePath());}catch(Exception e){setContentView(tx("Initialization failed:\\n"+e,14));return;}LinearLayout r='
    new = 'void ui(){new Thread(()->{try{if(!Python.isStarted())Python.start(new AndroidPlatform(getApplicationContext()));Python.getInstance().getModule("android_entry").callAttr("initialize",getFilesDir().getAbsolutePath());runOnUiThread(this::buildUi);}catch(Exception e){runOnUiThread(()->setContentView(tx("Initialization failed:\\n"+e,14)));}},"DigitalFootprintInit").start();}void buildUi(){LinearLayout r='
    if old in java:
        java = java.replace(old, new, 1)
    elif '"DigitalFootprintInit"' not in java:
        raise SystemExit("DigitalFootprintFinder startup pattern not found")
    activity.write_text(java, encoding="utf-8")

# UI polish applied after compatibility/startup repairs.
if app == "Connections":
    # Unique launcher/splash mark for Connections: a purple network graph on black.
    icon = project / "app" / "src" / "main" / "res" / "drawable" / "ic_launcher.xml"
    icon.write_text("""<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path android:fillColor="#000000" android:pathData="M0,0h108v108h-108z"/>
    <path
        android:fillColor="@android:color/transparent"
        android:strokeColor="#8B5CF6"
        android:strokeWidth="7"
        android:strokeLineCap="round"
        android:strokeLineJoin="round"
        android:pathData="M30,28L54,54L78,32M54,54L82,78M54,54L28,78"/>
    <path android:fillColor="#8B5CF6" android:pathData="M30,19a9,9 0,1 0,0.01,0z"/>
    <path android:fillColor="#8B5CF6" android:pathData="M78,23a9,9 0,1 0,0.01,0z"/>
    <path android:fillColor="#8B5CF6" android:pathData="M54,44a10,10 0,1 0,0.01,0z"/>
    <path android:fillColor="#8B5CF6" android:pathData="M28,69a9,9 0,1 0,0.01,0z"/>
    <path android:fillColor="#8B5CF6" android:pathData="M82,69a9,9 0,1 0,0.01,0z"/>
</vector>
""", encoding="utf-8")
    activity = project / "app" / "src" / "main" / "java" / "com" / "dedsec" / "connections" / "MainActivity.java"
    java = activity.read_text(encoding="utf-8")
    if "Opening local workspace…" not in java:
        java = java.replace(
            'web=new WebView(this); web.setBackgroundColor(Color.BLACK); WebSettings s=web.getSettings();',
            'TextView webStatus=tv("Opening local workspace…",12);webStatus.setTextColor(Color.LTGRAY);root.addView(webStatus);'
            'web=new WebView(this); web.setBackgroundColor(Color.BLACK); WebSettings s=web.getSettings();',
            1,
        )
        java = java.replace(
            'web.setWebViewClient(new WebViewClient());',
            'web.setWebViewClient(new WebViewClient(){public void onPageFinished(WebView v,String u){super.onPageFinished(v,u);webStatus.setText("Local workspace ready");}});',
            1,
        )
    activity.write_text(java, encoding="utf-8")

if app == "DedSecsServer":
    activity = project / "app" / "src" / "main" / "java" / "com" / "dedsec" / "server" / "MainActivity.java"
    java = activity.read_text(encoding="utf-8")
    if "Opening local file workspace…" not in java:
        java = java.replace(
            'web=new WebView(this);web.setBackgroundColor(Color.BLACK);WebSettings s=web.getSettings();',
            'TextView webStatus=t("Opening local file workspace…",12);webStatus.setTextColor(Color.LTGRAY);r.addView(webStatus);'
            'web=new WebView(this);web.setBackgroundColor(Color.BLACK);WebSettings s=web.getSettings();',
            1,
        )
        java = java.replace(
            'web.setWebViewClient(new WebViewClient());',
            'web.setWebViewClient(new WebViewClient(){public void onPageFinished(WebView v,String u){super.onPageFinished(v,u);webStatus.setText("Local file workspace ready");}});',
            1,
        )
    activity.write_text(java, encoding="utf-8")

if app == "DigitalFootprintFinder":
    activity = project / "app" / "src" / "main" / "java" / "com" / "dedsec" / "digitalfootprint" / "MainActivity.java"
    java = activity.read_text(encoding="utf-8")
    long_hint = 'target.setHint("Domain, URL, username, email, IP, person, phone, ASN, DOI…");'
    if long_hint in java:
        java = java.replace(
            long_hint,
            'r.addView(tx("Target — domain, URL, username, email, IP, person, phone, ASN or DOI",11));'
            'target.setHint("Enter target");',
            1,
        )
    activity.write_text(java, encoding="utf-8")

if app == "SimpleWebsitesCreator":
    editor = project / "app" / "src" / "main" / "assets" / "editor.html"
    html = editor.read_text(encoding="utf-8")
    safe_css = '<style id="android-safe-area">body{padding-bottom:max(112px,calc(48px + env(safe-area-inset-bottom)))!important}</style>'
    if 'id="android-safe-area"' not in html:
        html = html.replace("</head>", safe_css + "</head>", 1)
    editor.write_text(html, encoding="utf-8")

# v1.0.2 visual polish: make the native shells match the black/purple
# quality bar used by Dead Man's Switch while keeping behavior intact.
if app == "Connections":
    activity = project / "app" / "src" / "main" / "java" / "com" / "dedsec" / "connections" / "MainActivity.java"
    java = activity.read_text(encoding="utf-8")
    java = java.replace(
        'static final int FILE_REQ=44, MEDIA_REQ=45; WebView web; ValueCallback<Uri[]> files; PermissionRequest pendingMedia; String purple="#8B5CF6";',
        'static final int FILE_REQ=44, MEDIA_REQ=45; WebView web; ValueCallback<Uri[]> files; PermissionRequest pendingMedia; String purple="#8B5CF6",panel="#120D19",border="#4D2B66";',
        1,
    )
    java = java.replace(
        '@Override public void onCreate(Bundle b){super.onCreate(b); showSplash(); new Handler().postDelayed(this::start,350);}',
        '@Override public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(Color.BLACK);getWindow().setNavigationBarColor(Color.BLACK);showSplash();new Handler().postDelayed(this::start,350);} int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+0.5f);} android.graphics.drawable.GradientDrawable bg(String fill,int radius,boolean outline){android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();g.setColor(Color.parseColor(fill));g.setCornerRadius(dp(radius));if(outline)g.setStroke(dp(1),Color.parseColor(border));return g;}',
        1,
    )
    java = java.replace(
        'TextView tv(String s,int sp){ TextView v=new TextView(this); v.setText(s); v.setTextColor(Color.WHITE); v.setTextSize(sp); v.setPadding(18,10,18,10); return v; }',
        'TextView tv(String s,int sp){TextView v=new TextView(this);v.setText(s);v.setTextColor(Color.WHITE);v.setTextSize(sp);v.setLineSpacing(0,1.08f);v.setPadding(dp(14),dp(9),dp(14),dp(9));return v;}',
        1,
    )
    java = java.replace(
        'void showSplash(){ LinearLayout l=new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setGravity(Gravity.CENTER); l.setBackgroundColor(Color.BLACK); TextView t=tv("CONNECTIONS",30); t.setTextColor(Color.parseColor(purple)); l.addView(t); l.addView(tv("Loading secure chat & database…",16)); ProgressBar p=new ProgressBar(this); l.addView(p); setContentView(l); }',
        'void showSplash(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setGravity(Gravity.CENTER);l.setBackgroundColor(Color.BLACK);ImageView mark=new ImageView(this);mark.setImageResource(R.drawable.ic_launcher);l.addView(mark,new LinearLayout.LayoutParams(dp(92),dp(92)));TextView t=tv("CONNECTIONS",30);t.setTextColor(Color.parseColor("#C4B5FD"));t.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);l.addView(t);TextView sub=tv("Loading secure chat & database…",15);sub.setTextColor(Color.LTGRAY);l.addView(sub);ProgressBar p=new ProgressBar(this);l.addView(p);setContentView(l);}',
        1,
    )
    java = java.replace(
        'Button button(String label){ Button b=new Button(this); b.setText(label); b.setTextColor(Color.WHITE); b.setBackgroundColor(Color.parseColor(purple)); return b; }',
        'Button button(String label){Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextColor(Color.WHITE);b.setTextSize(14);b.setMinHeight(dp(50));b.setPadding(dp(12),0,dp(12),0);b.setBackground(bg(purple,14,false));return b;}',
        1,
    )
    java = java.replace(
        'LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(Color.BLACK); TextView title=tv("Connections",24); title.setTextColor(Color.parseColor(purple)); root.addView(title);',
        'LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(Color.BLACK);root.setPadding(dp(12),dp(10),dp(12),dp(8));TextView title=tv("Connections",26);title.setTextColor(Color.parseColor("#C4B5FD"));title.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);root.addView(title);',
        1,
    )
    java = java.replace(
        'TextView info=tv("One-time key: "+secret+"\\nLAN: "+lan,12); info.setTextIsSelectable(true); root.addView(info);',
        'TextView info=tv("One-time key: "+secret+"\\nLAN: "+lan,13);info.setTextIsSelectable(true);info.setBackground(bg(panel,14,true));info.setPadding(dp(14),dp(12),dp(14),dp(12));root.addView(info);',
        1,
    )
    java = java.replace(
        'buttons.addView(c1,new LinearLayout.LayoutParams(0,-2,1));buttons.addView(c2,new LinearLayout.LayoutParams(0,-2,1));root.addView(buttons);',
        'LinearLayout.LayoutParams p1=new LinearLayout.LayoutParams(0,-2,1),p2=new LinearLayout.LayoutParams(0,-2,1);p1.setMargins(0,dp(8),dp(4),dp(8));p2.setMargins(dp(4),dp(8),0,dp(8));buttons.addView(c1,p1);buttons.addView(c2,p2);root.addView(buttons);',
        1,
    )
    # Connections burger menu: keep the main screen uncluttered while exposing core actions.
    if 'setContentDescription("Open menu")' not in java:
        java = java.replace(
            'TextView title=tv("Connections",26);title.setTextColor(Color.parseColor("#C4B5FD"));title.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);root.addView(title);',
            'LinearLayout header=new LinearLayout(this);header.setOrientation(LinearLayout.HORIZONTAL);header.setGravity(Gravity.CENTER_VERTICAL);'
            'TextView burger=tv("☰",28);burger.setGravity(Gravity.CENTER);burger.setContentDescription("Open menu");burger.setClickable(true);burger.setFocusable(true);burger.setBackground(bg(panel,12,true));'
            'LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(dp(54),dp(54));bp.setMargins(0,0,dp(8),0);header.addView(burger,bp);'
            'TextView title=tv("Connections",26);title.setTextColor(Color.parseColor("#C4B5FD"));title.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);header.addView(title,new LinearLayout.LayoutParams(0,-2,1));root.addView(header);',
            1,
        )
        java = java.replace(
            'String secret=j.getString("secret"), lan=j.getString("lan_url");',
            'String secret=j.getString("secret"), lan=j.getString("lan_url"), local=j.getString("localhost_url");'
            'burger.setOnClickListener(v->{PopupMenu pm=new PopupMenu(this,burger);pm.getMenu().add(0,1,0,"Local workspace");pm.getMenu().add(0,2,1,"Copy one-time key");pm.getMenu().add(0,3,2,"Copy LAN link");pm.getMenu().add(0,4,3,"Reload workspace");'
            'pm.setOnMenuItemClickListener(item->{switch(item.getItemId()){case 1:if(web!=null)web.loadUrl(local);return true;case 2:copy("Key",secret);return true;case 3:copy("LAN link",lan);return true;case 4:if(web!=null)web.reload();return true;default:return false;}});pm.show();});',
            1,
        )
    if 'setContentDescription("Open menu")' not in java or 'Reload workspace' not in java:
        raise SystemExit("Connections burger menu injection failed")
    # Connections native/web theme bridge. The web UI already supports dark/light themes;
    # expose the same preference through the Android burger menu and keep the native shell in sync.
    java = java.replace(
        'String purple="#8B5CF6",panel="#120D19",border="#4D2B66";',
        'String purple="#8B5CF6",panel="#120D19",border="#4D2B66",themeName="dark",bgMain="#000000",titleColor="#C4B5FD"; android.content.SharedPreferences uiPrefs;',
        1,
    )
    java = java.replace(
        '@Override public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(Color.BLACK);getWindow().setNavigationBarColor(Color.BLACK);showSplash();new Handler().postDelayed(this::start,350);}',
        '@Override public void onCreate(Bundle b){super.onCreate(b);uiPrefs=getSharedPreferences("ui",MODE_PRIVATE);themeName=uiPrefs.getString("theme","dark");applyNativeTheme();showSplash();new Handler().postDelayed(this::start,350);}void applyNativeTheme(){boolean light="light".equals(themeName);if(light){bgMain="#F7F3FF";panel="#FFFFFF";border="#8B5CF6";purple="#6D28D9";titleColor="#5B21B6";getWindow().setStatusBarColor(Color.parseColor(bgMain));getWindow().setNavigationBarColor(Color.parseColor(bgMain));if(Build.VERSION.SDK_INT>=26)getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);else if(Build.VERSION.SDK_INT>=23)getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);}else{bgMain="#000000";panel="#120D19";border="#4D2B66";purple="#8B5CF6";titleColor="#C4B5FD";getWindow().setStatusBarColor(Color.BLACK);getWindow().setNavigationBarColor(Color.BLACK);if(Build.VERSION.SDK_INT>=23)getWindow().getDecorView().setSystemUiVisibility(0);}}int textColor(){return Color.parseColor("light".equals(themeName)?"#1B1325":"#FFFFFF");}int mutedColor(){return Color.parseColor("light".equals(themeName)?"#62566F":"#C8C8C8");}void syncWebTheme(){if(web!=null){String t="light".equals(themeName)?"light":"dark";web.evaluateJavascript("try{applyTheme(\\\'"+t+"\\\');localStorage.setItem(\\\'theme\\\',\\\'"+t+"\\\')}catch(e){}",null);}}',
        1,
    )
    java = java.replace(
        'v.setTextColor(Color.WHITE);v.setTextSize(sp);',
        'v.setTextColor(textColor());v.setTextSize(sp);',
        1,
    )
    java = java.replace(
        'l.setBackgroundColor(Color.BLACK);ImageView mark=',
        'l.setBackgroundColor(Color.parseColor(bgMain));ImageView mark=',
        1,
    )
    java = java.replace(
        't.setTextColor(Color.parseColor("#C4B5FD"));',
        't.setTextColor(Color.parseColor(titleColor));',
        1,
    )
    java = java.replace(
        'sub.setTextColor(Color.LTGRAY);',
        'sub.setTextColor(mutedColor());',
        1,
    )
    java = java.replace(
        'root.setBackgroundColor(Color.BLACK);',
        'root.setBackgroundColor(Color.parseColor(bgMain));',
        1,
    )
    java = java.replace(
        'title.setTextColor(Color.parseColor("#C4B5FD"));',
        'title.setTextColor(Color.parseColor(titleColor));',
        1,
    )
    java = java.replace(
        'pm.getMenu().add(0,4,3,"Reload workspace");',
        'pm.getMenu().add(0,4,3,"Reload workspace");pm.getMenu().add(0,5,4,"Theme: "+("light".equals(themeName)?"Dark":"Light"));',
        1,
    )
    java = java.replace(
        'case 4:if(web!=null)web.reload();return true;default:return false;',
        'case 4:if(web!=null)web.reload();return true;case 5:themeName="light".equals(themeName)?"dark":"light";uiPrefs.edit().putString("theme",themeName).apply();recreate();return true;default:return false;',
        1,
    )
    java = java.replace(
        'warning.setTextColor(Color.LTGRAY);',
        'warning.setTextColor(mutedColor());',
        1,
    )
    java = java.replace(
        'webStatus.setTextColor(Color.LTGRAY);',
        'webStatus.setTextColor(mutedColor());',
        1,
    )
    java = java.replace(
        'web=new WebView(this); web.setBackgroundColor(Color.BLACK);',
        'web=new WebView(this); web.setBackgroundColor(Color.parseColor(bgMain));',
        1,
    )
    java = java.replace(
        'webStatus.setText("Local workspace ready");updateWebBackHandler();',
        'webStatus.setText("Local workspace ready");syncWebTheme();updateWebBackHandler();',
        1,
    )
    if 'Theme: "+("light".equals(themeName)?"Dark":"Light")' not in java or 'syncWebTheme()' not in java:
        raise SystemExit("Connections theme bridge injection failed")
    activity.write_text(java, encoding="utf-8")

    core = project / "app" / "src" / "main" / "python" / "connections_core.py"
    src = core.read_text(encoding="utf-8")
    # Android 8's bundled WebView does not support JavaScript optional chaining.
    src = src.replace(
        "document.querySelector('.close-fullscreen-btn')?.remove();",
        "var closeFullscreenButton=document.querySelector('.close-fullscreen-btn');if(closeFullscreenButton)closeFullscreenButton.remove();",
        1,
    )
    if "?.remove()" in src:
        raise SystemExit("Connections still contains Android-8-incompatible optional chaining")
    src = src.replace('--bg-color-main: #121212;', '--bg-color-main: #000000;', 1)
    src = src.replace('--bg-color-header: #1e1e1e;', '--bg-color-header: #120D19;', 1)
    src = src.replace('--bg-color-input: #1e1e1e;', '--bg-color-input: #120D19;', 1)
    src = src.replace('--bg-color-input-field: #2c2c2c;', '--bg-color-input-field: #1A1325;', 1)
    src = src.replace('--bg-color-bubble-self: #3737a1;', '--bg-color-bubble-self: #6D4BEF;', 1)
    src = src.replace('--text-color-header: #9c27b0;', '--text-color-header: #C4B5FD;\n    --accent-purple: #8B5CF6;', 1)
    src = src.replace('--border-color: #333;', '--border-color: #4D2B66;', 1)
    src = src.replace('--link-color: #90caf9;', '--link-color: #C4B5FD;', 1)
    src = src.replace(
        '#login-overlay{position:fixed;top:0;left:0;width:100%;height:100%;background:rgba(0,0,0,0.8);display:none;justify-content:center;align-items:center;z-index:1000}',
        '#login-overlay{position:fixed;inset:0;background:rgba(0,0,0,.88);display:none;justify-content:center;align-items:center;z-index:1000;padding:18px;backdrop-filter:blur(10px)}',
        1,
    )
    src = src.replace(
        '#login-box{background:var(--bg-color-header);padding:25px;border-radius:8px;text-align:center;box-shadow:0 0 15px var(--shadow-color)}',
        '#login-box{width:min(100%,480px);background:linear-gradient(180deg,#1A1325,var(--bg-color-header));padding:28px 22px;border:1px solid var(--border-color);border-radius:20px;text-align:center;box-shadow:0 20px 60px var(--shadow-color)}',
        1,
    )
    src = src.replace(
        '#login-box input{width:90%;padding:10px;margin:15px 0;background:var(--bg-color-input-field);border:1px solid var(--border-color);color:var(--text-color-main);border-radius:4px}',
        '#login-box input{width:100%;box-sizing:border-box;padding:13px 14px;margin:16px 0;background:var(--bg-color-input-field);border:1px solid var(--border-color);color:var(--text-color-main);border-radius:13px;outline:none}',
        1,
    )
    src = src.replace(
        '#login-box button{width:95%;padding:10px;background:var(--accent-color-green);border:none;color:#fff;border-radius:4px;cursor:pointer}',
        '#login-box button{width:100%;min-height:48px;padding:11px 14px;background:var(--accent-purple);border:1px solid var(--accent-purple);color:#fff;border-radius:13px;cursor:pointer;font-weight:800}',
        1,
    )
    src = src.replace('background:var(--accent-color-green);border:none;color:#fff;border-radius:4px;cursor:pointer;', 'background:var(--accent-purple);border:none;color:#fff;border-radius:12px;cursor:pointer;', 2)
    core.write_text(src, encoding="utf-8")

if app == "DedSecsServer":
    activity = project / "app" / "src" / "main" / "java" / "com" / "dedsec" / "server" / "MainActivity.java"
    java = activity.read_text(encoding="utf-8")
    java = java.replace(
        'public class MainActivity extends Activity{WebView web;ValueCallback<Uri[]> files;static final int FILE=7;String purple="#8B5CF6";',
        'public class MainActivity extends Activity{WebView web;ValueCallback<Uri[]> files;static final int FILE=7;String purple="#8B5CF6",panel="#120D19",border="#4D2B66";',
        1,
    )
    java = java.replace(
        'public void onCreate(Bundle b){super.onCreate(b);splash();new Handler().postDelayed(this::start,350);}',
        'public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(Color.BLACK);getWindow().setNavigationBarColor(Color.BLACK);splash();new Handler().postDelayed(this::start,350);} int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+0.5f);} android.graphics.drawable.GradientDrawable bg(String fill,int radius,boolean outline){android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();g.setColor(Color.parseColor(fill));g.setCornerRadius(dp(radius));if(outline)g.setStroke(dp(1),Color.parseColor(border));return g;}',
        1,
    )
    java = java.replace(
        'TextView t(String s,int n){TextView v=new TextView(this);v.setText(s);v.setTextColor(Color.WHITE);v.setTextSize(n);v.setPadding(16,10,16,10);return v;}',
        'TextView t(String s,int n){TextView v=new TextView(this);v.setText(s);v.setTextColor(Color.WHITE);v.setTextSize(n);v.setLineSpacing(0,1.08f);v.setPadding(dp(14),dp(9),dp(14),dp(9));return v;}',
        1,
    )
    java = java.replace(
        'void splash(){LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER);l.setOrientation(LinearLayout.VERTICAL);l.setBackgroundColor(Color.BLACK);TextView x=t("DEDSEC\'S SERVER",27);x.setTextColor(Color.parseColor(purple));l.addView(x);l.addView(t("Starting local file server…",15));l.addView(new ProgressBar(this));setContentView(l);}',
        'void splash(){LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER);l.setOrientation(LinearLayout.VERTICAL);l.setBackgroundColor(Color.BLACK);ImageView mark=new ImageView(this);mark.setImageResource(R.drawable.ic_launcher);l.addView(mark,new LinearLayout.LayoutParams(dp(92),dp(92)));TextView x=t("DEDSEC\'S SERVER",27);x.setTextColor(Color.parseColor("#C4B5FD"));x.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);l.addView(x);TextView sub=t("Starting local file server…",15);sub.setTextColor(Color.LTGRAY);l.addView(sub);l.addView(new ProgressBar(this));setContentView(l);}',
        1,
    )
    java = java.replace(
        'Button b(String s){Button b=new Button(this);b.setText(s);b.setTextColor(Color.WHITE);b.setBackgroundColor(Color.parseColor(purple));return b;}',
        'Button b(String s){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(Color.WHITE);b.setTextSize(14);b.setMinHeight(dp(50));b.setPadding(dp(12),0,dp(12),0);b.setBackground(bg(purple,14,false));return b;}',
        1,
    )
    java = java.replace(
        'LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.VERTICAL);r.setBackgroundColor(Color.BLACK);TextView h=t("DedSec\'s Server",23);h.setTextColor(Color.parseColor(purple));r.addView(h);',
        'LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.VERTICAL);r.setBackgroundColor(Color.BLACK);r.setPadding(dp(12),dp(10),dp(12),dp(8));TextView h=t("DedSec\'s Server",26);h.setTextColor(Color.parseColor("#C4B5FD"));h.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);r.addView(h);',
        1,
    )
    java = java.replace(
        'TextView i=t("LAN: "+lan+"\\nAdmin: "+user+(pass.isEmpty()?"":"  Password: "+pass),12);i.setTextIsSelectable(true);r.addView(i);',
        'TextView i=t("LAN: "+lan+"\\nAdmin: "+user+(pass.isEmpty()?"":"  Password: "+pass),13);i.setTextIsSelectable(true);i.setBackground(bg(panel,14,true));i.setPadding(dp(14),dp(12),dp(14),dp(12));r.addView(i);',
        1,
    )
    java = java.replace(
        'br.addView(c,new LinearLayout.LayoutParams(0,-2,1));br.addView(a,new LinearLayout.LayoutParams(0,-2,1));r.addView(br);',
        'LinearLayout.LayoutParams p1=new LinearLayout.LayoutParams(0,-2,1),p2=new LinearLayout.LayoutParams(0,-2,1);p1.setMargins(0,dp(8),dp(4),dp(8));p2.setMargins(dp(4),dp(8),0,dp(8));br.addView(c,p1);br.addView(a,p2);r.addView(br);',
        1,
    )
    activity.write_text(java, encoding="utf-8")

if app == "DevicesFinder":
    activity = project / "app" / "src" / "main" / "java" / "com" / "dedsec" / "devicesfinder" / "MainActivity.java"
    java = activity.read_text(encoding="utf-8")
    java = java.replace(
        'public class MainActivity extends Activity{String purple="#8B5CF6";',
        'public class MainActivity extends Activity{String purple="#8B5CF6",panel="#120D19",border="#4D2B66";',
        1,
    )
    java = java.replace(
        'public void onCreate(Bundle b){super.onCreate(b);splash();new Handler().postDelayed(this::ui,350);}',
        'public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(Color.BLACK);getWindow().setNavigationBarColor(Color.BLACK);splash();new Handler().postDelayed(this::ui,350);}int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+0.5f);}android.graphics.drawable.GradientDrawable bg(String fill,int radius,boolean outline){android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();g.setColor(Color.parseColor(fill));g.setCornerRadius(dp(radius));if(outline)g.setStroke(dp(1),Color.parseColor(border));return g;}',
        1,
    )
    java = java.replace(
        'TextView t(String s,int z){TextView v=new TextView(this);v.setText(s);v.setTextColor(Color.WHITE);v.setTextSize(z);v.setPadding(16,10,16,10);return v;}Button b(String s){Button b=new Button(this);b.setText(s);b.setTextColor(Color.WHITE);b.setBackgroundColor(Color.parseColor(purple));return b;}',
        'TextView t(String s,int z){TextView v=new TextView(this);v.setText(s);v.setTextColor(Color.WHITE);v.setTextSize(z);v.setLineSpacing(0,1.08f);v.setPadding(dp(14),dp(9),dp(14),dp(9));return v;}Button b(String s){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(Color.WHITE);b.setTextSize(13);b.setMinHeight(dp(50));b.setPadding(dp(9),0,dp(9),0);b.setBackground(bg(purple,14,false));return b;}',
        1,
    )
    java = java.replace(
        'void splash(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setGravity(Gravity.CENTER);l.setBackgroundColor(Color.BLACK);TextView h=t("DEVICES FINDER",28);h.setTextColor(Color.parseColor(purple));l.addView(h);l.addView(t("Preparing local-network scanner…",14));l.addView(new ProgressBar(this));setContentView(l);}',
        'void splash(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setGravity(Gravity.CENTER);l.setBackgroundColor(Color.BLACK);ImageView mark=new ImageView(this);mark.setImageResource(R.drawable.ic_launcher);l.addView(mark,new LinearLayout.LayoutParams(dp(92),dp(92)));TextView h=t("DEVICES FINDER",28);h.setTextColor(Color.parseColor("#C4B5FD"));h.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);l.addView(h);TextView sub=t("Preparing local-network scanner…",14);sub.setTextColor(Color.LTGRAY);l.addView(sub);l.addView(new ProgressBar(this));setContentView(l);}',
        1,
    )
    java = java.replace(
        'LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.VERTICAL);r.setBackgroundColor(Color.BLACK);TextView h=t("Devices Finder",24);h.setTextColor(Color.parseColor(purple));r.addView(h);',
        'LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.VERTICAL);r.setBackgroundColor(Color.BLACK);r.setPadding(dp(12),dp(10),dp(12),dp(10));TextView h=t("Devices Finder",26);h.setTextColor(Color.parseColor("#C4B5FD"));h.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);r.addView(h);',
        1,
    )
    java = java.replace(
        'info=t("Local IP: "+localIp(),13);r.addView(info);',
        'info=t("Local IP: "+localIp(),13);info.setBackground(bg(panel,14,true));info.setPadding(dp(14),dp(11),dp(14),dp(11));r.addView(info);',
        1,
    )
    java = java.replace(
        'row.addView(scan,new LinearLayout.LayoutParams(0,-2,1));row.addView(stop,new LinearLayout.LayoutParams(0,-2,1));row.addView(save,new LinearLayout.LayoutParams(0,-2,1));r.addView(row);',
        'LinearLayout.LayoutParams p1=new LinearLayout.LayoutParams(0,-2,1),p2=new LinearLayout.LayoutParams(0,-2,1),p3=new LinearLayout.LayoutParams(0,-2,1);p1.setMargins(0,dp(8),dp(3),dp(8));p2.setMargins(dp(3),dp(8),dp(3),dp(8));p3.setMargins(dp(3),dp(8),0,dp(8));row.addView(scan,p1);row.addView(stop,p2);row.addView(save,p3);r.addView(row);',
        1,
    )
    java = java.replace(
        'results=t("Ready.",13);sv.addView(results);',
        'results=t("Ready.\\n\\nTap Scan network to check common TCP services on your private /24.",13);results.setBackground(bg(panel,14,true));results.setPadding(dp(14),dp(12),dp(14),dp(12));sv.addView(results);',
        1,
    )
    activity.write_text(java, encoding="utf-8")

if app == "DigitalFootprintFinder":
    activity = project / "app" / "src" / "main" / "java" / "com" / "dedsec" / "digitalfootprint" / "MainActivity.java"
    java = activity.read_text(encoding="utf-8")
    java = java.replace(
        'public class MainActivity extends Activity{EditText target;',
        'public class MainActivity extends Activity{String panel="#120D19",border="#4D2B66";EditText target;',
        1,
    )
    java = java.replace(
        'public void onCreate(Bundle b){super.onCreate(b);splash();new Handler().postDelayed(this::ui,350);}',
        'public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(Color.BLACK);getWindow().setNavigationBarColor(Color.BLACK);splash();new Handler().postDelayed(this::ui,350);}int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+0.5f);}android.graphics.drawable.GradientDrawable bg(String fill,int radius,boolean outline){android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();g.setColor(Color.parseColor(fill));g.setCornerRadius(dp(radius));if(outline)g.setStroke(dp(1),Color.parseColor(border));return g;}',
        1,
    )
    java = java.replace(
        'TextView tx(String s,int z){TextView v=new TextView(this);v.setText(s);v.setTextColor(Color.WHITE);v.setTextSize(z);v.setPadding(16,10,16,10);return v;}',
        'TextView tx(String s,int z){TextView v=new TextView(this);v.setText(s);v.setTextColor(Color.WHITE);v.setTextSize(z);v.setLineSpacing(0,1.08f);v.setPadding(dp(14),dp(9),dp(14),dp(9));return v;}',
        1,
    )
    java = java.replace(
        'void splash(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setGravity(Gravity.CENTER);l.setBackgroundColor(Color.BLACK);TextView h=tx("DIGITAL FOOTPRINT FINDER",25);h.setTextColor(Color.parseColor(purple));l.addView(h);l.addView(tx("Preparing public-source research workspace…",14));l.addView(new ProgressBar(this));setContentView(l);}',
        'void splash(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setGravity(Gravity.CENTER);l.setBackgroundColor(Color.BLACK);ImageView mark=new ImageView(this);mark.setImageResource(R.drawable.ic_launcher);l.addView(mark,new LinearLayout.LayoutParams(dp(92),dp(92)));TextView h=tx("DIGITAL FOOTPRINT FINDER",25);h.setTextColor(Color.parseColor("#C4B5FD"));h.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);l.addView(h);TextView sub=tx("Preparing public-source research workspace…",14);sub.setTextColor(Color.LTGRAY);l.addView(sub);l.addView(new ProgressBar(this));setContentView(l);}',
        1,
    )
    java = java.replace(
        'Button b(String s){Button b=new Button(this);b.setText(s);b.setTextColor(Color.WHITE);b.setBackgroundColor(Color.parseColor(purple));return b;}',
        'Button b(String s){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(Color.WHITE);b.setTextSize(14);b.setMinHeight(dp(50));b.setPadding(dp(12),0,dp(12),0);b.setBackground(bg(purple,14,false));return b;}',
        1,
    )
    java = java.replace(
        'LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.VERTICAL);r.setBackgroundColor(Color.BLACK);TextView h=tx("Digital Footprint Finder",23);h.setTextColor(Color.parseColor(purple));r.addView(h);',
        'LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.VERTICAL);r.setBackgroundColor(Color.BLACK);r.setPadding(dp(12),dp(10),dp(12),dp(8));TextView h=tx("Digital Footprint Finder",26);h.setTextColor(Color.parseColor("#C4B5FD"));h.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);r.addView(h);',
        1,
    )
    java = java.replace(
        'target.setTextColor(Color.WHITE);target.setHintTextColor(Color.LTGRAY);target.setSingleLine(true);r.addView(target);',
        'target.setTextColor(Color.WHITE);target.setHintTextColor(Color.LTGRAY);target.setSingleLine(true);target.setPadding(dp(14),dp(11),dp(14),dp(11));target.setBackground(bg(panel,14,true));r.addView(target);',
        1,
    )
    java = java.replace(
        'row.addView(run,new LinearLayout.LayoutParams(0,-2,1));row.addView(export,new LinearLayout.LayoutParams(0,-2,1));r.addView(row);',
        'LinearLayout.LayoutParams p1=new LinearLayout.LayoutParams(0,-2,1),p2=new LinearLayout.LayoutParams(0,-2,1);p1.setMargins(0,dp(8),dp(4),dp(8));p2.setMargins(dp(4),dp(8),0,dp(8));row.addView(run,p1);row.addView(export,p2);r.addView(row);',
        1,
    )
    java = java.replace(
        'status=tx("Ready",12);r.addView(status);',
        'status=tx("Ready",12);status.setTextColor(Color.LTGRAY);status.setBackground(bg(panel,12,true));r.addView(status);',
        1,
    )
    activity.write_text(java, encoding="utf-8")

    core = project / "app" / "src" / "main" / "python" / "digital_footprint_core.py"
    src = core.read_text(encoding="utf-8")
    src = src.replace(':root {{ color-scheme: dark light; }}', ':root {{ color-scheme: dark; --bg:#000000; --panel:#120D19; --border:#4D2B66; --purple:#C4B5FD; --muted:#B9AEC5; }}', 1)
    src = src.replace('body {{ font-family: system-ui, sans-serif; margin: 0; padding: 24px; max-width: 1400px; margin-inline:auto; }}', 'body {{ font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif;margin:0;padding:24px;max-width:1400px;margin-inline:auto;background:radial-gradient(circle at 15% 0,rgba(139,92,246,.16),transparent 34rem),var(--bg);color:#F8F5FF; }}', 1)
    src = src.replace('header {{ border-bottom: 1px solid #7775; margin-bottom: 24px; }}', 'header {{ border-bottom:1px solid var(--border);margin-bottom:24px;padding:8px 0 18px; }}\nheader h1,header h2,h2,h3 {{ color:var(--purple); }}\na {{ color:var(--purple); }}', 1)
    src = src.replace('.card {{ border:1px solid #7775; border-radius:14px; padding:16px; margin:16px 0; overflow:auto; }}', '.card {{ border:1px solid var(--border);border-radius:18px;padding:18px;margin:16px 0;overflow:auto;background:linear-gradient(180deg,#1A1325,var(--panel));box-shadow:0 16px 46px rgba(0,0,0,.28); }}', 1)
    src = src.replace('th,td {{ border-bottom:1px solid #7774; padding:8px; text-align:left; vertical-align:top; }}', 'th,td {{ border-bottom:1px solid rgba(77,43,102,.72);padding:9px;text-align:left;vertical-align:top; }}\nth {{ color:var(--purple); }}', 1)
    src = src.replace('.small {{ opacity:.75; }}', '.small {{ color:var(--muted); }}', 1)
    from footprint_report import patch_report
    core.write_text(patch_report(src, greek=True), encoding="utf-8")

if app == "SimpleWebsitesCreator":
    activity = project / "app" / "src" / "main" / "java" / "com" / "dedsec" / "webcreator" / "MainActivity.java"
    java = activity.read_text(encoding="utf-8")
    java = java.replace(
        'public class MainActivity extends Activity{WebView web;String pendingName="website.html",pendingHtml="";static final int SAVE=12;String purple="#8B5CF6";public void onCreate(Bundle b){super.onCreate(b);splash();new Handler().postDelayed(this::ui,350);}',
        'public class MainActivity extends Activity{WebView web;String pendingName="website.html",pendingHtml="";static final int SAVE=12;String purple="#8B5CF6";int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+0.5f);}public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(Color.BLACK);getWindow().setNavigationBarColor(Color.BLACK);splash();new Handler().postDelayed(this::ui,350);}',
        1,
    )
    java = java.replace(
        'void splash(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setGravity(Gravity.CENTER);l.setBackgroundColor(Color.BLACK);TextView h=t("SIMPLE WEBSITES CREATOR",25);h.setTextColor(Color.parseColor(purple));l.addView(h);l.addView(t("Opening visual editor…",14));l.addView(new ProgressBar(this));setContentView(l);}',
        'void splash(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setGravity(Gravity.CENTER);l.setBackgroundColor(Color.BLACK);ImageView mark=new ImageView(this);mark.setImageResource(R.drawable.ic_launcher);l.addView(mark,new LinearLayout.LayoutParams(dp(92),dp(92)));TextView h=t("SIMPLE WEBSITES CREATOR",25);h.setTextColor(Color.parseColor("#C4B5FD"));h.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);l.addView(h);TextView sub=t("Opening visual editor…",14);sub.setTextColor(Color.LTGRAY);l.addView(sub);l.addView(new ProgressBar(this));setContentView(l);}',
        1,
    )
    java = java.replace('web.setBackgroundColor(Color.BLACK);WebSettings s=web.getSettings();', 'web.setBackgroundColor(Color.BLACK);web.setOverScrollMode(View.OVER_SCROLL_NEVER);WebSettings s=web.getSettings();', 1)
    activity.write_text(java, encoding="utf-8")


# v1.0.2 functional hardening and usability fixes.
if app == "Connections":
    activity = project / "app" / "src" / "main" / "java" / "com" / "dedsec" / "connections" / "MainActivity.java"
    java = activity.read_text(encoding="utf-8")
    if "Trusted LAN only" not in java:
        java = java.replace(
            'root.addView(info); LinearLayout buttons=',
            'root.addView(info);TextView warning=tv("Trusted LAN only — the LAN link uses HTTP. Keep the one-time key private and do not expose this port to the internet.",11);warning.setTextColor(Color.LTGRAY);root.addView(warning); LinearLayout buttons=',
            1,
        )
    java = java.replace(
        's.setAllowFileAccess(true); web.setWebViewClient(new WebViewClient(){public void onPageFinished(WebView v,String u){super.onPageFinished(v,u);webStatus.setText("Local workspace ready");}});',
        's.setAllowFileAccess(false);web.setWebViewClient(new WebViewClient(){public boolean shouldOverrideUrlLoading(WebView v,String u){try{Uri x=Uri.parse(u);String h=x.getHost();if("http".equalsIgnoreCase(x.getScheme())&&("127.0.0.1".equals(h)||"localhost".equalsIgnoreCase(h)))return false;startActivity(new Intent(Intent.ACTION_VIEW,x));}catch(Exception e){}return true;}public void onPageFinished(WebView v,String u){super.onPageFinished(v,u);webStatus.setText("Local workspace ready");}});',
        1,
    )
    old_perm = 'public void onPermissionRequest(PermissionRequest r){ runOnUiThread(()->{pendingMedia=r; if(Build.VERSION.SDK_INT>=23 && (checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED||checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)) requestPermissions(new String[]{Manifest.permission.CAMERA,Manifest.permission.RECORD_AUDIO},MEDIA_REQ); else r.grant(r.getResources());}); }'
    new_perm = 'public void onPermissionRequest(PermissionRequest r){runOnUiThread(()->{Uri o=r.getOrigin();String h=o==null?"":o.getHost();if(!("127.0.0.1".equals(h)||"localhost".equalsIgnoreCase(h))){r.deny();return;}ArrayList<String> allowed=new ArrayList<>();for(String x:r.getResources())if(PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(x)||PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(x))allowed.add(x);if(allowed.isEmpty()){r.deny();return;}pendingMedia=r;if(Build.VERSION.SDK_INT>=23&&(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED||checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED))requestPermissions(new String[]{Manifest.permission.CAMERA,Manifest.permission.RECORD_AUDIO},MEDIA_REQ);else r.grant(allowed.toArray(new String[0]));}); }'
    java = java.replace(old_perm, new_perm, 1)
    java = java.replace(
        'if(ok)pendingMedia.grant(pendingMedia.getResources());else pendingMedia.deny();',
        'if(ok){ArrayList<String> a=new ArrayList<>();for(String x:pendingMedia.getResources())if(PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(x)||PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(x))a.add(x);if(a.isEmpty())pendingMedia.deny();else pendingMedia.grant(a.toArray(new String[0]));}else pendingMedia.deny();',
        1,
    )
    activity.write_text(java, encoding="utf-8")

if app == "DedSecsServer":
    activity = project / "app" / "src" / "main" / "java" / "com" / "dedsec" / "server" / "MainActivity.java"
    java = activity.read_text(encoding="utf-8")
    if "Trusted LAN only" not in java:
        java = java.replace(
            'r.addView(i);LinearLayout br=',
            'r.addView(i);TextView warning=t("Trusted LAN only — this file server uses HTTP. Do not expose the LAN link or port to the public internet.",11);warning.setTextColor(Color.LTGRAY);r.addView(warning);LinearLayout br=',
            1,
        )
    java = java.replace(
        's.setAllowFileAccess(true);web.setWebViewClient(new WebViewClient(){public void onPageFinished(WebView v,String u){super.onPageFinished(v,u);webStatus.setText("Local file workspace ready");}});',
        's.setAllowFileAccess(false);web.setWebViewClient(new WebViewClient(){public boolean shouldOverrideUrlLoading(WebView v,String u){try{Uri x=Uri.parse(u);String h=x.getHost();if("http".equalsIgnoreCase(x.getScheme())&&("127.0.0.1".equals(h)||"localhost".equalsIgnoreCase(h)))return false;startActivity(new Intent(Intent.ACTION_VIEW,x));}catch(Exception e){}return true;}public void onPageFinished(WebView v,String u){super.onPageFinished(v,u);webStatus.setText("Local file workspace ready");}});',
        1,
    )
    activity.write_text(java, encoding="utf-8")

if app == "DevicesFinder":
    manifest = project / "app" / "src" / "main" / "AndroidManifest.xml"
    manifest_text = manifest.read_text(encoding="utf-8").replace(' android:usesCleartextTraffic="true"', '')
    manifest.write_text(manifest_text, encoding="utf-8")
    activity = project / "app" / "src" / "main" / "java" / "com" / "dedsec" / "devicesfinder" / "MainActivity.java"
    java = activity.read_text(encoding="utf-8")
    java = java.replace(
        'int[] ports={22,53,80,443,445,554,631,8008,8009,8080,8443,8554,8883,9100,3389};',
        'int[] ports={22,53,80,81,88,139,443,445,515,548,554,631,1025,1400,1883,3389,5000,5001,5357,5900,62078,7000,7001,8008,8009,8060,8080,8081,8443,8554,8883,8888,9000,9100,32400,34567,37777};',
        1,
    )
    java = java.replace(
        'if(p.contains(80)||p.contains(443)||p.contains(8080))return "Web / IoT device";',
        'if(p.contains(9100)||p.contains(631)||p.contains(515)||p.contains(5357))return "Printer";if(p.contains(554)||p.contains(8554)||p.contains(9000)||p.contains(34567)||p.contains(37777))return "Camera / RTSP device";if(p.contains(1400))return "Speaker / media device";if(p.contains(8008)||p.contains(8009)||p.contains(8060)||p.contains(32400))return "TV / media device";if(p.contains(62078)||p.contains(7000)||p.contains(7001))return "Phone / mobile device";if(p.contains(139)||p.contains(445)||p.contains(548))return "Computer / NAS";if(p.contains(3389)||p.contains(5900)||p.contains(22))return "Computer / server";if(p.contains(1883)||p.contains(8883))return "IoT / MQTT device";if(p.contains(53)&&(p.contains(80)||p.contains(443)||p.contains(8080)||p.contains(8443)))return "Router / network appliance";if(p.contains(80)||p.contains(81)||p.contains(88)||p.contains(443)||p.contains(5000)||p.contains(5001)||p.contains(8080)||p.contains(8081)||p.contains(8443)||p.contains(8888))return "Web / IoT device";',
        1,
    )
    java = java.replace(
        'found.sort(Comparator.comparing(x->x.ip));',
        "found.sort(Comparator.comparingInt(x->{try{return Integer.parseInt(x.ip.substring(x.ip.lastIndexOf('.')+1));}catch(Exception e){return 999;}}));",
        1,
    )
    # A host is not absent merely because all tested TCP services are closed.
    # Preserve the original script's independent presence evidence, restricted
    # to the selected connected private LAN. Android can deny ICMP/ARP access.
    if "DEDSEC_PRESENCE_V2" not in java:
        old='boolean open(String ip,int port,int ms){try(Socket s=new Socket()){s.connect(new InetSocketAddress(ip,port),ms);return true;}catch(Exception e){return false;}}'
        new=r'''/* DEDSEC_PRESENCE_V2 */
 static long addressNumber(String ip){
     String[] parts=ip.split("\\.");if(parts.length!=4)throw new IllegalArgumentException("Invalid IPv4 address");
     long number=0;for(String part:parts){int value=Integer.parseInt(part);if(value<0||value>255)throw new IllegalArgumentException("Invalid IPv4 octet");number=(number<<8)|value;}return number;
 }
 static String addressText(long ip){return ((ip>>>24)&255)+"."+((ip>>>16)&255)+"."+((ip>>>8)&255)+"."+(ip&255);}
 static final class ScanRange{
     final int prefix;final long first,last;
     ScanRange(String ip,int linkPrefix){
         if(linkPrefix<1||linkPrefix>30)throw new IllegalArgumentException("Unsupported LAN prefix");
         prefix=Math.max(22,linkPrefix);
         long mask=(0xffffffffL<<(32-prefix))&0xffffffffL;
         long base=addressNumber(ip)&mask;first=base+1;last=base+(1L<<(32-prefix))-2;
     }
     boolean contains(String ip){try{long n=addressNumber(ip);return n>=first&&n<=last;}catch(Exception e){return false;}}
 }
 boolean privateAddress(String ip){
     try{InetAddress a=InetAddress.getByName(ip);return a instanceof Inet4Address && a.isSiteLocalAddress();}
     catch(Exception e){return false;}
 }
 int probe(String ip,int port,int ms){
     try(Socket s=new Socket()){s.connect(new InetSocketAddress(ip,port),ms);return 1;}
     catch(ConnectException e){String m=String.valueOf(e.getMessage()).toLowerCase(Locale.ROOT);return m.contains("refused")?2:0;}
     catch(Exception e){return 0;}
 }
 boolean pingHost(String ip){
     java.lang.Process process=null;
     try{
         process=new ProcessBuilder("/system/bin/ping","-c","1","-W","1",ip).redirectErrorStream(true).start();
         return process.waitFor(1500,TimeUnit.MILLISECONDS)&&process.exitValue()==0;
     }catch(Exception e){return false;}
     finally{if(process!=null)process.destroyForcibly();}
 }
 Set<String> neighborHosts(ScanRange range){
     Set<String> present=new HashSet<>();
     try(BufferedReader in=new BufferedReader(new FileReader("/proc/net/arp"))){
         String line;while((line=in.readLine())!=null){
             String[] fields=line.trim().split("\\s+");
             if(fields.length>=6&&range.contains(fields[0])&&"0x2".equals(fields[2])&&!fields[3].equals("00:00:00:00:00:00"))present.add(fields[0]);
         }
     }catch(Exception ignored){}
     java.lang.Process process=null;
     try{
         process=new ProcessBuilder("/system/bin/ip","-4","neigh","show").redirectErrorStream(true).start();
         if(process.waitFor(1200,TimeUnit.MILLISECONDS)&&process.exitValue()==0)
             try(BufferedReader in=new BufferedReader(new InputStreamReader(process.getInputStream()))){
                 String line;while((line=in.readLine())!=null){
                     String[] fields=line.trim().split("\\s+");
                     if(fields.length>=4&&range.contains(fields[0])&&line.contains("lladdr")&&!line.contains("FAILED")&&!line.contains("INCOMPLETE"))present.add(fields[0]);
                 }
             }
     }catch(Exception ignored){}finally{if(process!=null)process.destroyForcibly();}
     present.removeIf(ip->!privateAddress(ip)||!ip.matches("\\d+\\.\\d+\\.\\d+\\.\\d+"));
     return present;
 }'''
        if old not in java:raise ValueError("Devices Finder probe anchor missing")
        java=java.replace(old,new,1)
        # Prefer actual Wi-Fi link properties rather than a random private VPN or cellular address.
        old='String localIp(){try{Enumeration<NetworkInterface> ns=NetworkInterface.getNetworkInterfaces();while(ns.hasMoreElements()){NetworkInterface n=ns.nextElement();if(!n.isUp()||n.isLoopback())continue;Enumeration<InetAddress> as=n.getInetAddresses();while(as.hasMoreElements()){InetAddress a=as.nextElement();if(a instanceof Inet4Address&&a.isSiteLocalAddress())return a.getHostAddress();}}}catch(Exception e){}return "Unavailable";}'
        new=r'''int localPrefixLength=24;
 String localIp(){
     try{
         android.net.ConnectivityManager cm=(android.net.ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
         if(cm!=null)for(android.net.Network network:cm.getAllNetworks()){
             android.net.NetworkCapabilities cap=cm.getNetworkCapabilities(network);
             if(cap==null||!(cap.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)||cap.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)))continue;
             android.net.LinkProperties lp=cm.getLinkProperties(network);
             if(lp!=null)for(android.net.LinkAddress link:lp.getLinkAddresses()){
                 InetAddress a=link.getAddress();if(a instanceof Inet4Address&&a.isSiteLocalAddress()){localPrefixLength=link.getPrefixLength();return a.getHostAddress();}
             }
         }
         // Hotspot interfaces may not be exposed as an Android Network.
         Enumeration<NetworkInterface> ns=NetworkInterface.getNetworkInterfaces();
         while(ns.hasMoreElements()){
             NetworkInterface n=ns.nextElement();String name=n.getName();
             if(!n.isUp()||n.isLoopback()||!(name.startsWith("wlan")||name.startsWith("ap")||name.startsWith("swlan")||name.startsWith("eth")))continue;
             for(InterfaceAddress link:n.getInterfaceAddresses()){
                 InetAddress a=link.getAddress();if(a instanceof Inet4Address&&a.isSiteLocalAddress()){localPrefixLength=link.getNetworkPrefixLength();return a.getHostAddress();}
             }
         }
     }catch(Exception ignored){}
     return "Unavailable";
 }'''
        if old not in java:raise ValueError("Devices Finder address anchor missing")
        java=java.replace(old,new,1)
        old='List<Integer> op=new ArrayList<>();for(int p:ports){if(cancel.get())break;if(open(ip,p,120))op.add(p);}if(!op.isEmpty()){'
        new='List<Integer> op=new ArrayList<>();boolean present=pingHost(ip);for(int p:ports){if(cancel.get()||Thread.currentThread().isInterrupted())break;int answer=probe(ip,p,180);if(answer==1)op.add(p);if(answer!=0)present=true;}if(!cancel.get()&&(present||!op.isEmpty())){'
        if old not in java:raise ValueError("Devices Finder discovery anchor missing")
        java=java.replace(old,new,1)
        java=java.replace('pool=Executors.newFixedThreadPool(32);AtomicInteger done=new AtomicInteger();','pool=Executors.newFixedThreadPool(24);AtomicInteger done=new AtomicInteger();',1)
        # Neighbor-cache records after the scan can discover devices with no open TCP ports.
        old='try{pool.awaitTermination(90,TimeUnit.SECONDS);}catch(Exception e){}runOnUiThread(()->finishScan());'
        new=r'''try{
            while(!pool.awaitTermination(1,TimeUnit.SECONDS)){if(cancel.get())pool.shutdownNow();}
            if(!cancel.get()){
                Set<String> seen=new HashSet<>();synchronized(found){for(Device d:found)seen.add(d.ip);}
                for(String ip:neighborHosts(range))if(!ip.equals(me)&&seen.add(ip)){
                    Device d=new Device(ip,"","Network device (neighbor cache)",Collections.emptyList());found.add(d);
                    runOnUiThread(()->results.append("• "+d.ip+"\n  "+d.type+"\n\n"));
                }
            }
        }catch(InterruptedException e){Thread.currentThread().interrupt();}runOnUiThread(()->{if(!isDestroyed())finishScan();});'''
        if old not in java:raise ValueError("Devices Finder completion anchor missing")
        java=java.replace(old,new,1)
        java=java.replace('No devices with the scanned TCP services answered.','No devices responded to available discovery methods. Android or the Wi-Fi network may block discovery.')
        java=java.replace('Tap Scan network to check common TCP services on your private /24.','Tap Scan network to check presence and common TCP services on your private /24. Devices can block probes.')
        java=java.replace('if(!me.matches("\\d+\\.\\d+\\.\\d+\\.\\d+"))','if(!me.matches("\\d+\\.\\d+\\.\\d+\\.\\d+")||!privateAddress(me))',1)
        old="String prefix=me.substring(0,me.lastIndexOf('.')+1);"
        new='if(localPrefixLength<1||localPrefixLength>30){Toast.makeText(this,"Unsupported local subnet",Toast.LENGTH_LONG).show();return;} final ScanRange range=new ScanRange(me,localPrefixLength);progress.setMax((int)(range.last-range.first+1));info.setText("Scanning local IPv4 /"+range.prefix+(range.prefix!=localPrefixLength?" (bounded subset of /"+localPrefixLength+")":""));'
        if old not in java:raise ValueError("Devices Finder scope anchor missing")
        java=java.replace(old,new,1)
        old="for(int x=1;x<255;x++){String ip=prefix+x;"
        if old not in java:raise ValueError("Devices Finder address loop anchor missing")
        java=java.replace(old,"for(long x=range.first;x<=range.last;x++){String ip=addressText(x);",1)
        java=java.replace("Scans only your current private /24 network.","Scans your connected private IPv4 LAN (up to 1022 addresses).")
        java=java.replace("your private /24","your connected private LAN")
        java=java.replace("found.sort(Comparator.comparingInt(x->{try{return Integer.parseInt(x.ip.substring(x.ip.lastIndexOf(\'.\')+1));}catch(Exception e){return 999;}}));","found.sort(Comparator.comparingLong(x->addressNumber(x.ip)));")
        java=java.replace("new Device(ip,name,classify(op),op)","new Device(ip,name,op.isEmpty()?\"Network device (presence confirmed; no open scanned ports)\":classify(op),op)")
    activity.write_text(java, encoding="utf-8")

if app == "DigitalFootprintFinder":
    activity = project / "app" / "src" / "main" / "java" / "com" / "dedsec" / "digitalfootprint" / "MainActivity.java"
    java = activity.read_text(encoding="utf-8")
    if 'setAllowUniversalAccessFromFileURLs(false)' not in java:
        java = java.replace(
            'report.getSettings().setAllowFileAccess(true);',
            'report.getSettings().setAllowFileAccess(true);report.getSettings().setAllowUniversalAccessFromFileURLs(false);report.getSettings().setAllowFileAccessFromFileURLs(false);',
            1,
        )
    if 'EXPORT_CASE_ZIP_V102' not in java:
        java = java.replace('Button run,export;', 'Button run,export,exportCase;', 1)
        java = java.replace('String lastReport="";', 'String lastReport="",lastPackage="";', 1)
        java = java.replace('static final int SAVE=91;', 'static final int SAVE=91,SAVE_CASE=92;', 1)
        java = java.replace(
            'r.addView(row);progress=new ProgressBar(this);',
            'r.addView(row);exportCase=b("Export case ZIP");exportCase.setEnabled(false);r.addView(exportCase);progress=new ProgressBar(this);',
            1,
        )
        java = java.replace(
            'lastReport=j.optString("report");',
            'lastReport=j.optString("report");lastPackage=j.optString("package");',
            1,
        )
        java = java.replace(
            'status.setText("Case #"+j.optInt("case_id")+" complete");if(!lastReport.isEmpty())',
            'status.setText("Case #"+j.optInt("case_id")+" complete");exportCase.setEnabled(!lastPackage.isEmpty());if(!lastReport.isEmpty())',
            1,
        )
        java = java.replace(
            'run.setOnClickListener(v->go());export.setOnClickListener(v->save());',
            'run.setOnClickListener(v->go());export.setOnClickListener(v->save());exportCase.setOnClickListener(v->saveCase());',
            1,
        )
        java = java.replace(
            'void save(){if(lastReport.isEmpty())return;',
            'void saveCase(){/* EXPORT_CASE_ZIP_V102 */if(lastPackage.isEmpty())return;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("application/zip");i.putExtra(Intent.EXTRA_TITLE,"Digital-Footprint-Case.zip");startActivityForResult(i,SAVE_CASE);}void save(){if(lastReport.isEmpty())return;',
            1,
        )
        old_result = 'protected void onActivityResult(int r,int c,Intent d){super.onActivityResult(r,c,d);if(r==SAVE&&c==RESULT_OK&&d!=null){try(InputStream in=new FileInputStream(lastReport);OutputStream out=getContentResolver().openOutputStream(d.getData())){byte[] buf=new byte[65536];int n;while((n=in.read(buf))>0)out.write(buf,0,n);Toast.makeText(this,"Report exported",Toast.LENGTH_SHORT).show();}catch(Exception e){Toast.makeText(this,e.toString(),Toast.LENGTH_LONG).show();}}}'
        new_result = 'protected void onActivityResult(int r,int c,Intent d){super.onActivityResult(r,c,d);if(c!=RESULT_OK||d==null)return;String path=r==SAVE?lastReport:(r==SAVE_CASE?lastPackage:"");if(path.isEmpty())return;try(InputStream in=new FileInputStream(path);OutputStream out=getContentResolver().openOutputStream(d.getData())){byte[] buf=new byte[65536];int n;while((n=in.read(buf))>0)out.write(buf,0,n);Toast.makeText(this,r==SAVE_CASE?"Case package exported":"Report exported",Toast.LENGTH_SHORT).show();}catch(Exception e){Toast.makeText(this,e.toString(),Toast.LENGTH_LONG).show();}}'
        if old_result not in java:
            raise SystemExit("DigitalFootprintFinder export result anchor not found")
        java = java.replace(old_result, new_result, 1)
    if 'protected void onDestroy(){pool.shutdownNow();super.onDestroy();}' not in java and 'pool.shutdownNow();if(report!=null)report.destroy()' not in java:
        pos = java.rfind('}')
        java = java[:pos] + 'protected void onDestroy(){pool.shutdownNow();if(report!=null)report.destroy();super.onDestroy();}' + java[pos:]
    activity.write_text(java, encoding="utf-8")

if app == "SimpleWebsitesCreator":
    activity = project / "app" / "src" / "main" / "java" / "com" / "dedsec" / "webcreator" / "MainActivity.java"
    java = activity.read_text(encoding="utf-8")
    java = java.replace(
        's.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);web.addJavascriptInterface(new Bridge(),"Android");web.setWebViewClient(new WebViewClient());',
        's.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowContentAccess(false);s.setAllowFileAccessFromFileURLs(false);s.setAllowUniversalAccessFromFileURLs(false);web.addJavascriptInterface(new Bridge(),"Android");web.setWebViewClient(new WebViewClient(){public boolean shouldOverrideUrlLoading(WebView v,String u){try{Uri x=Uri.parse(u);if("file".equalsIgnoreCase(x.getScheme())&&u.startsWith("file:///android_asset/"))return false;if("http".equalsIgnoreCase(x.getScheme())||"https".equalsIgnoreCase(x.getScheme()))startActivity(new Intent(Intent.ACTION_VIEW,x));}catch(Exception e){}return true;}});',
        1,
    )
    if '@JavascriptInterface public String listProjects()' not in java:
        bridge_methods = '@JavascriptInterface public String listProjects(){org.json.JSONArray a=new org.json.JSONArray();File dir=new File(getFilesDir(),"websites");File[] fs=dir.listFiles((d,n)->n.endsWith(".json"));if(fs!=null){Arrays.sort(fs,(x,y)->x.getName().compareToIgnoreCase(y.getName()));for(File f:fs){String n=f.getName();a.put(n.substring(0,n.length()-5));}}return a.toString();}@JavascriptInterface public String loadProject(String name){try{File f=new File(new File(getFilesDir(),"websites"),safe(name)+".json");if(!f.isFile())return "";ByteArrayOutputStream o=new ByteArrayOutputStream();try(InputStream in=new FileInputStream(f)){byte[] b=new byte[8192];int n;while((n=in.read(b))>0)o.write(b,0,n);}return o.toString("UTF-8");}catch(Exception e){return "";}}@JavascriptInterface public void deleteProject(String name){try{File f=new File(new File(getFilesDir(),"websites"),safe(name)+".json");boolean ok=!f.exists()||f.delete();runOnUiThread(()->Toast.makeText(MainActivity.this,ok?"Project deleted":"Could not delete project",Toast.LENGTH_SHORT).show());}catch(Exception e){}}String safe(String name){return (name==null?"website":name).replaceAll("[^A-Za-z0-9._ -]","_");}'
        java = java.replace('@JavascriptInterface public void exportHtml(String name,String html)', bridge_methods + '@JavascriptInterface public void exportHtml(String name,String html)', 1)
        java = java.replace('String safe=name.replaceAll("[^A-Za-z0-9._ -]","_");', 'String safe=safe(name);', 1)
    activity.write_text(java, encoding="utf-8")

    editor = project / "app" / "src" / "main" / "assets" / "editor.html"
    html = editor.read_text(encoding="utf-8")
    if 'id="projects"' not in html:
        html = html.replace(
            '.small{opacity:.8;font-size:12px}',
            '.small{opacity:.8;font-size:12px}.toolbar{display:flex;gap:8px;flex-wrap:wrap;align-items:end}.toolbar>div{flex:1;min-width:150px}details{border:1px solid #8B5CF6;border-radius:10px;padding:10px;margin-top:12px}.danger{background:#2b173d}',
            1,
        )
        html = html.replace(
            '<div class="small">Create, preview and export a standalone responsive HTML page — no Termux required.</div>',
            '<div class="small">Create, preview, save, reopen and export a standalone responsive HTML page — no Termux required.</div><div class="toolbar"><div><label>Saved projects</label><select id="projects"><option value="">— saved projects —</option></select></div><div><button onclick="loadProject()">Load</button><button class="danger" onclick="deleteProject()">Delete</button><button onclick="newProject()">New</button></div></div>',
            1,
        )
        html = html.replace('<iframe id="preview"></iframe>', '<iframe id="preview" sandbox=""></iframe><details><summary>Publishing guide</summary><p class="small">Export the HTML file, then upload it to a static host such as GitHub Pages, Netlify, Vercel or Firebase Hosting. The exported page is self-contained and does not need this app to run.</p></details>', 1)
        old_js = 'function preview(){document.getElementById(\'preview\').srcdoc=html()}function save(){Android.saveProject(title.value,JSON.stringify({title:title.value,nav:nav.value,heading:heading.value,content:content.value,bg:bg.value,accent:accent.value,fg:fg.value,font:font.value,footer:footer.value,html:html()}))}function exportHtml(){Android.exportHtml((title.value||\'website\')+\'.html\',html())}window.onload=preview;'
        new_js = 'const ids=[\'title\',\'nav\',\'heading\',\'content\',\'bg\',\'accent\',\'fg\',\'font\',\'footer\'];function state(){let o={};ids.forEach(x=>o[x]=document.getElementById(x).value);return o}function apply(o){if(!o)return;ids.forEach(x=>{if(o[x]!==undefined)document.getElementById(x).value=o[x]});preview();draft()}function preview(){document.getElementById(\'preview\').srcdoc=html()}function draft(){try{localStorage.setItem(\'lastDraft\',JSON.stringify(state()))}catch(e){}}function save(){let o=state();o.html=html();Android.saveProject(title.value,JSON.stringify(o));setTimeout(refreshProjects,120);draft()}function exportHtml(){Android.exportHtml((title.value||\'website\')+\'.html\',html())}function refreshProjects(){let a=[];try{a=JSON.parse(Android.listProjects()||\'[]\')}catch(e){}projects.innerHTML=\'<option value="">— saved projects —</option>\'+a.map(x=>\'<option>\'+esc(x)+\'</option>\').join(\'\')}function loadProject(){if(!projects.value)return;try{let raw=Android.loadProject(projects.value);if(raw)apply(JSON.parse(raw))}catch(e){}}function deleteProject(){if(!projects.value)return;Android.deleteProject(projects.value);setTimeout(refreshProjects,120)}function newProject(){localStorage.removeItem(\'lastDraft\');apply({title:\'My Website\',nav:\'Home,About,Contact\',heading:\'Welcome\',content:\'Build something simple and beautiful.\',bg:\'#0b0710\',accent:\'#8b5cf6\',fg:\'#ffffff\',font:\'Arial\',footer:\'Made with Simple Websites Creator\'})}window.onload=()=>{ids.forEach(x=>document.getElementById(x).addEventListener(\'input\',()=>{preview();draft()}));refreshProjects();try{let d=localStorage.getItem(\'lastDraft\');if(d)apply(JSON.parse(d));else preview()}catch(e){preview()}};'
        html = html.replace(old_js, new_js, 1)
    editor.write_text(html, encoding="utf-8")

# v1.0.2 Android 15/16 compatibility hardening.
# Keep content clear of enforced edge-to-edge system bars, preserve
# WebView back navigation under predictive back, and prepare LAN apps
# for Android 16 Local Network Protections.
activity_paths = {
    "Connections": project / "app/src/main/java/com/dedsec/connections/MainActivity.java",
    "DedSecsServer": project / "app/src/main/java/com/dedsec/server/MainActivity.java",
    "DevicesFinder": project / "app/src/main/java/com/dedsec/devicesfinder/MainActivity.java",
    "DigitalFootprintFinder": project / "app/src/main/java/com/dedsec/digitalfootprint/MainActivity.java",
    "SimpleWebsitesCreator": project / "app/src/main/java/com/dedsec/webcreator/MainActivity.java",
}
activity = activity_paths.get(app)
if activity:
    java = activity.read_text(encoding="utf-8")
    if "SYSTEM_BAR_INSETS_V102" not in java:
        inset_helper = (
            ' void applySystemInsets(View v){/* SYSTEM_BAR_INSETS_V102 */'
            'if(Build.VERSION.SDK_INT>=35){final int pl=v.getPaddingLeft(),pt=v.getPaddingTop(),pr=v.getPaddingRight(),pb=v.getPaddingBottom();'
            'v.setOnApplyWindowInsetsListener((x,i)->{x.setPadding(pl+i.getSystemWindowInsetLeft(),pt+i.getSystemWindowInsetTop(),pr+i.getSystemWindowInsetRight(),pb+i.getSystemWindowInsetBottom());return i;});}}'
        )
        pos = java.rfind("}")
        if pos < 0:
            raise SystemExit(f"{app}: Activity closing brace not found")
        java = java[:pos] + inset_helper + java[pos:]
        if app == "Connections":
            java = java.replace("setContentView(l);}", "applySystemInsets(l);setContentView(l);}", 1)
            java = java.replace("setContentView(l); }", "applySystemInsets(l);setContentView(l); }", 1)
            java = java.replace(" setContentView(root); web.loadUrl", " applySystemInsets(root);setContentView(root); web.loadUrl", 1)
        elif app == "DedSecsServer":
            java = java.replace("setContentView(l);}", "applySystemInsets(l);setContentView(l);}", 1)
            java = java.replace("r.addView(web,new LinearLayout.LayoutParams(-1,0,1));setContentView(r);web.loadUrl", "r.addView(web,new LinearLayout.LayoutParams(-1,0,1));applySystemInsets(r);setContentView(r);web.loadUrl", 1)
        elif app == "DevicesFinder":
            java = java.replace("setContentView(l);}", "applySystemInsets(l);setContentView(l);}", 1)
            java = java.replace("r.addView(sv,new LinearLayout.LayoutParams(-1,0,1));setContentView(r);", "r.addView(sv,new LinearLayout.LayoutParams(-1,0,1));applySystemInsets(r);setContentView(r);", 1)
        elif app == "DigitalFootprintFinder":
            java = java.replace("setContentView(l);}", "applySystemInsets(l);setContentView(l);}", 1)
            java = java.replace("r.addView(report,new LinearLayout.LayoutParams(-1,0,1));setContentView(r);", "r.addView(report,new LinearLayout.LayoutParams(-1,0,1));applySystemInsets(r);setContentView(r);", 1)
        elif app == "SimpleWebsitesCreator":
            java = java.replace("setContentView(l);}", "applySystemInsets(l);setContentView(l);}", 1)
            java = java.replace("setContentView(web);web.loadUrl", "applySystemInsets(web);setContentView(web);web.loadUrl", 1)
    activity.write_text(java, encoding="utf-8")

if app in {"Connections", "DedSecsServer", "DevicesFinder"}:
    manifest = project / "app/src/main/AndroidManifest.xml"
    xml = manifest.read_text(encoding="utf-8")
    if "android.permission.NEARBY_WIFI_DEVICES" not in xml:
        perms = (
            '<uses-permission android:name="android.permission.NEARBY_WIFI_DEVICES" android:usesPermissionFlags="neverForLocation"/>'
            '<uses-permission android:name="android.permission.ACCESS_LOCAL_NETWORK"/>'
        )
        xml = xml.replace("<application", perms + "<application", 1)
    manifest.write_text(xml, encoding="utf-8")

if app == "Connections":
    activity = activity_paths[app]
    java = activity.read_text(encoding="utf-8")
    java = java.replace("MEDIA_REQ=45;", "MEDIA_REQ=45, LAN_REQ=46;", 1)
    java = java.replace("void start(){ new Thread(", 'boolean ensureLanPermission(){if(Build.VERSION.SDK_INT>=36){String p=Build.VERSION.SDK_INT>=37?"android.permission.ACCESS_LOCAL_NETWORK":"android.permission.NEARBY_WIFI_DEVICES";if(checkSelfPermission(p)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{p},LAN_REQ);return false;}}return true;} void start(){if(!ensureLanPermission())return;new Thread(', 1)
    java = java.replace(
        'public void onPageFinished(WebView v,String u){super.onPageFinished(v,u);webStatus.setText("Local workspace ready");}',
        'public void onPageFinished(WebView v,String u){super.onPageFinished(v,u);webStatus.setText("Local workspace ready");updateWebBackHandler();}',
        1,
    )
    java = java.replace(
        '@Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==MEDIA_REQ&&pendingMedia!=null){',
        '@Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==LAN_REQ){if(g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED)start();else error(new Exception("Nearby devices permission is required for local-network chat."));return;}if(r==MEDIA_REQ&&pendingMedia!=null){',
        1,
    )
    java = java.replace(
        '@Override public void onBackPressed(){if(web!=null&&web.canGoBack())web.goBack();else super.onBackPressed();}',
        '@Override public void onBackPressed(){if(Build.VERSION.SDK_INT>=33){super.onBackPressed();return;}if(web!=null&&web.canGoBack())web.goBack();else super.onBackPressed();}',
        1,
    )
    if "PREDICTIVE_WEB_BACK_V102" not in java:
        extra = (
            ' Object webBackToken=null;'
            'void updateWebBackHandler(){/* PREDICTIVE_WEB_BACK_V102 */if(Build.VERSION.SDK_INT>=33){boolean need=web!=null&&web.canGoBack();'
            'if(need&&webBackToken==null)webBackToken=Api33Back.register(this);else if(!need&&webBackToken!=null){Api33Back.unregister(this,webBackToken);webBackToken=null;}}}'
            'static class Api33Back{static Object register(MainActivity a){android.window.OnBackInvokedCallback cb=()->{if(a.web!=null&&a.web.canGoBack()){a.web.goBack();a.web.postDelayed(a::updateWebBackHandler,120);}};'
            'a.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,cb);return cb;}'
            'static void unregister(MainActivity a,Object o){a.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback((android.window.OnBackInvokedCallback)o);}}'
        )
        pos = java.rfind("}")
        java = java[:pos] + extra + java[pos:]
    # Final theme repair must run after LAN/navigation hardening, which rewrites the WebView callback.
    java = java.replace('warning.setTextColor(Color.LTGRAY);', 'warning.setTextColor(mutedColor());', 1)
    java = java.replace(
        'webStatus.setText("Local workspace ready");updateWebBackHandler();',
        'webStatus.setText("Local workspace ready");syncWebTheme();updateWebBackHandler();',
        1,
    )
    java = java.replace(
        'v.setBackgroundColor(Color.BLACK);setContentView(v);',
        'v.setBackgroundColor(Color.parseColor(bgMain));setContentView(v);',
        1,
    )
    if 'syncWebTheme();updateWebBackHandler();' not in java or 'warning.setTextColor(mutedColor());' not in java:
        raise SystemExit("Connections final theme synchronization was lost during hardening")
    activity.write_text(java, encoding="utf-8")

if app == "DedSecsServer":
    activity = activity_paths[app]
    java = activity.read_text(encoding="utf-8")
    java = java.replace("static final int FILE=7;", "static final int FILE=7,LAN_REQ=8;", 1)
    java = java.replace("void start(){new Thread(", 'boolean ensureLanPermission(){if(Build.VERSION.SDK_INT>=36){String p=Build.VERSION.SDK_INT>=37?"android.permission.ACCESS_LOCAL_NETWORK":"android.permission.NEARBY_WIFI_DEVICES";if(checkSelfPermission(p)!=android.content.pm.PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{p},LAN_REQ);return false;}}return true;} void start(){if(!ensureLanPermission())return;new Thread(', 1)
    java = java.replace(
        'public void onPageFinished(WebView v,String u){super.onPageFinished(v,u);webStatus.setText("Local file workspace ready");}',
        'public void onPageFinished(WebView v,String u){super.onPageFinished(v,u);webStatus.setText("Local file workspace ready");updateWebBackHandler();}',
        1,
    )
    java = java.replace(
        'public void onBackPressed(){if(web!=null&&web.canGoBack())web.goBack();else super.onBackPressed();}',
        'public void onBackPressed(){if(Build.VERSION.SDK_INT>=33){super.onBackPressed();return;}if(web!=null&&web.canGoBack())web.goBack();else super.onBackPressed();}',
        1,
    )
    if "PREDICTIVE_WEB_BACK_V102" not in java:
        extra = (
            ' public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==LAN_REQ){if(g.length>0&&g[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)start();else setContentView(t("Nearby devices permission is required for local file sharing.",15));}}'
            'Object webBackToken=null;'
            'void updateWebBackHandler(){/* PREDICTIVE_WEB_BACK_V102 */if(Build.VERSION.SDK_INT>=33){boolean need=web!=null&&web.canGoBack();'
            'if(need&&webBackToken==null)webBackToken=Api33Back.register(this);else if(!need&&webBackToken!=null){Api33Back.unregister(this,webBackToken);webBackToken=null;}}}'
            'static class Api33Back{static Object register(MainActivity a){android.window.OnBackInvokedCallback cb=()->{if(a.web!=null&&a.web.canGoBack()){a.web.goBack();a.web.postDelayed(a::updateWebBackHandler,120);}};'
            'a.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,cb);return cb;}'
            'static void unregister(MainActivity a,Object o){a.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback((android.window.OnBackInvokedCallback)o);}}'
        )
        pos = java.rfind("}")
        java = java[:pos] + extra + java[pos:]
    activity.write_text(java, encoding="utf-8")

if app == "DevicesFinder":
    activity = activity_paths[app]
    java = activity.read_text(encoding="utf-8")
    java = java.replace("static final int SAVE=55;", "static final int SAVE=55,LAN_REQ=56;", 1)
    java = java.replace(
        "void startScan(){String me=localIp();",
        'boolean ensureLanPermission(){if(Build.VERSION.SDK_INT>=36){String p=Build.VERSION.SDK_INT>=37?"android.permission.ACCESS_LOCAL_NETWORK":"android.permission.NEARBY_WIFI_DEVICES";if(checkSelfPermission(p)!=android.content.pm.PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{p},LAN_REQ);return false;}}return true;} void startScan(){if(!ensureLanPermission())return;String me=localIp();',
        1,
    )
    if "LAN_PERMISSION_RESULT_V102" not in java:
        extra = (
            ' public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);'
            'if(r==LAN_REQ){/* LAN_PERMISSION_RESULT_V102 */if(g.length>0&&g[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)startScan();'
            'else Toast.makeText(this,"Nearby devices permission is required to scan your local network.",Toast.LENGTH_LONG).show();}}'
        )
        pos = java.rfind("}")
        java = java[:pos] + extra + java[pos:]
    activity.write_text(java, encoding="utf-8")



# Both standalone and embedded servers must report actual startup readiness.
# A live worker thread is not sufficient: the socket may fail to bind or the
# Activity may be recreated while the previous server is still starting.
if app in ("Connections", "DedSecsServer"):
    entry = project / "app/src/main/python/android_entry.py"
    py = entry.read_text(encoding="utf-8")
    if "_ANDROID_START_LOCK" not in py:
        py += '''

_ANDROID_START_LOCK = threading.RLock()
_original_start_server = start_server

def start_server(*args, **kwargs):
    with _ANDROID_START_LOCK:
        result = _original_start_server(*args, **kwargs)
        data = json.loads(result)
        if not data.get("running"):
            raise RuntimeError("Local server failed to start. Close other apps using this port and retry.")
        # A bounded loopback check verifies that the listener actually exists.
        deadline = time.monotonic() + 5
        while time.monotonic() < deadline:
            if not _thread or not _thread.is_alive():
                break
            try:
                with socket.create_connection(("127.0.0.1", _port), timeout=0.5):
                    return result
            except OSError:
                time.sleep(0.1)
        raise RuntimeError("Local server did not become reachable. Retry after closing the conflicting app.")
'''
        compile(py, str(entry), "exec")
        entry.write_text(py, encoding="utf-8")
    package = "connections" if app == "Connections" else "server"
    activity = project / "app/src/main/java/com/dedsec" / package / "MainActivity.java"
    java = activity.read_text(encoding="utf-8")
    # Avoid adding a WebView to a dead Activity after an asynchronous startup.
    if app == "Connections":
        java = java.replace("try{buildUi(j);}", "try{if(!isFinishing()&&!isDestroyed())buildUi(j);}")
    else:
        java = java.replace("try{ui(j);}", "try{if(!isFinishing()&&!isDestroyed())ui(j);}")
    activity.write_text(java, encoding="utf-8")


# Named Cloudflare connector: explicit user setup, never an anonymous public
# quick tunnel. The token remains in the process environment, never in logs or
# preferences. The operator must configure Cloudflare Access before connecting.
if app == "Connections":
    activity = project / "app/src/main/java/com/dedsec/connections/MainActivity.java"
    java = activity.read_text(encoding="utf-8")
    if "showManagedTunnel" not in java:
        menu = 'pm.getMenu().add(0,4,3,"Reload workspace");'
        action = 'case 4:if(web!=null)web.reload();return true;'
        if menu not in java or action not in java:
            raise SystemExit("Connections menu anchor missing")
        java = java.replace(menu, menu+'pm.getMenu().add(0,6,5,"Cloudflared (managed tunnel)");', 1)
        java = java.replace(action, action+'case 6:showManagedTunnel();return true;', 1)
        methods = '''
    private java.lang.Process managedTunnel;
    private boolean tunnelStarting;
    private boolean tunnelConnected;
    private boolean tunnelClosed;
    private int tunnelGeneration;
    private void showManagedTunnel(){
        if(managedTunnel!=null||tunnelStarting){
            new android.app.AlertDialog.Builder(this)
                .setTitle("Cloudflared")
                .setMessage(tunnelConnected?"Connected to configured tunnel.":"Connecting to configured tunnel.")
                .setNegativeButton("Close",null).setPositiveButton("Stop tunnel",(d,w)->stopManagedTunnel()).show();
            return;
        }
        java.io.File bin=new java.io.File(getApplicationInfo().nativeLibraryDir,"libcloudflared.so");
        if(!bin.isFile()||!bin.canExecute()){
            android.widget.Toast.makeText(this,"Cloudflared is unavailable for this device architecture.",android.widget.Toast.LENGTH_LONG).show();return;
        }
        android.widget.EditText token=new android.widget.EditText(this);
        token.setSingleLine(true);token.setInputType(129);token.setHint("Managed tunnel token");
        new android.app.AlertDialog.Builder(this).setTitle("Cloudflared")
            .setMessage("Configure an access-protected Cloudflare tunnel to this Connections workspace first. Use only a tunnel you own. Do not publish private chat or database services anonymously. The token is not saved. Closing this activity stops the tunnel.")
            .setView(token).setNegativeButton("Cancel",null).setPositiveButton("Connect",(d,w)->{
                String value=token.getText().toString().trim();token.setText("");
                if(value.isEmpty()){android.widget.Toast.makeText(this,"A tunnel token is required.",0).show();return;}
                startManagedTunnel(bin,value);
            }).show();
    }
    private void startManagedTunnel(java.io.File bin,String token){
        if(tunnelStarting||managedTunnel!=null||tunnelClosed)return;
        tunnelStarting=true;tunnelConnected=false;
        final int generation=++tunnelGeneration;
        new Thread(()->{
            java.lang.Process child=null;
            try{
                ProcessBuilder pb=new ProcessBuilder(bin.getAbsolutePath(),"tunnel","--no-autoupdate","run");
                pb.environment().put("TUNNEL_TOKEN",token);pb.redirectErrorStream(true);
                child=pb.start();
                final java.lang.Process launched=child;
                runOnUiThread(()->{
                    if(tunnelClosed||!tunnelStarting||generation!=tunnelGeneration){launched.destroy();return;}
                    managedTunnel=launched;
                });
                try(java.io.BufferedReader reader=new java.io.BufferedReader(new java.io.InputStreamReader(child.getInputStream()))){
                    String line;while((line=reader.readLine())!=null){
                        if(line.contains("Registered tunnel connection")){
                            runOnUiThread(()->{if(generation==tunnelGeneration&&managedTunnel==launched&&!tunnelClosed&&!tunnelConnected){tunnelConnected=true;android.widget.Toast.makeText(this,"Cloudflared connected",0).show();}});
                        }
                    }
                }
                child.waitFor();
            }catch(Exception ignored){}
            finally{
                final java.lang.Process ended=child;
                runOnUiThread(()->{if(generation==tunnelGeneration&&(managedTunnel==ended||managedTunnel==null)){managedTunnel=null;tunnelStarting=false;tunnelConnected=false;if(!tunnelClosed)android.widget.Toast.makeText(this,"Cloudflared stopped. Check your tunnel configuration and connection.",1).show();}});
            }
        },"ConnectionsManagedTunnel").start();
    }
    private void stopManagedTunnel(){
        ++tunnelGeneration;tunnelStarting=false;tunnelConnected=false;
        java.lang.Process p=managedTunnel;managedTunnel=null;if(p!=null)p.destroy();
    }
    @Override protected void onDestroy(){tunnelClosed=true;stopManagedTunnel();super.onDestroy();}
'''
        if "void onDestroy(" in java:
            # Preserve pre-existing cleanup if an original source refresh adds it.
            methods = methods.replace("    @Override protected void onDestroy(){tunnelClosed=true;stopManagedTunnel();super.onDestroy();}","")
            java, count = re.subn(r"(void onDestroy\(\)\s*\{)",r"\1tunnelClosed=true;stopManagedTunnel();",java,count=1)
            if not count: raise SystemExit("Connections lifecycle anchor changed")
        pos = java.rfind("}")
        java = java[:pos] + methods + java[pos:]
        activity.write_text(java, encoding="utf-8")

# Apply the same explicit two-color standalone icon after source expansion.
import subprocess
subprocess.run([sys.executable,str(Path(__file__).with_name("apply-standalone-icon.py")),str(project)],check=True)
