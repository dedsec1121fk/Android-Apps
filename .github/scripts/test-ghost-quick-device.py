#!/usr/bin/env python3
"""Build and test a small fixture using the exact production accessibility classes.
ADB is only the external test harness on a disposable emulator, never the app backend.
"""
from pathlib import Path
import re, subprocess, tempfile, time, sys, shutil, os, shlex
root=Path(__file__).resolve().parents[2]
main=root/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main"
src=main/"java/com/dedsec/applauncher"
fixture=Path(os.environ.get("RUNNER_TEMP","/tmp"))/"ghost-quick-fixture"
pkg="com.dedsec.ghostqa"
component=pkg+"/com.dedsec.applauncher.GhostAssistService"
activity=pkg+"/com.dedsec.applauncher.QuickFixtureActivity"

def run(*args,timeout=90):
    return subprocess.run(args,check=True,capture_output=True,text=True,timeout=timeout).stdout.strip()
def adb(*args): return run("adb",*args,timeout=30)
def wait(fn,message,seconds=45):
    until=time.monotonic()+seconds
    while time.monotonic()<until:
        result=fn()
        if result:return result
        time.sleep(.5)
    raise AssertionError(message)
def test_wifi_step():
    # Run the production retry policy without SystemUI or a live radio.
    production=(src/"GhostQuickPrivacy.java").read_text(encoding="utf-8")
    policy=production[production.index("    static final class WifiStep"):production.index("    private WifiStep wifiStep;")]
    with tempfile.TemporaryDirectory() as work:
        source=Path(work)/"WifiRegression.java"
        source.write_text("public class WifiRegression {"+policy+'''
    public static void main(String[] args){
        for(boolean target:new boolean[]{false,true}){
            WifiStep step=new WifiStep();
            if(!step.requestPanel(0)||step.requestPanel(2199)||!step.requestPanel(2200)||step.requestPanel(5000))
                throw new AssertionError("panel retry bound");
            if(step.allowTap(5100,target,null,!target)||step.allowTap(5600,target,!target,null)
                    ||step.allowTap(6000,target,!target,target)||step.allowTap(6500,target,target,target))
                throw new AssertionError("unknown, stale or already correct state");
            if(step.allowTap(7000,target,!target,!target)||!step.allowTap(7300,target,!target,!target))
                throw new AssertionError("stable switch");
            if(step.allowTap(7700,target,!target,!target)||step.allowTap(10799,target,!target,!target)
                    ||step.allowTap(10800,target,null,!target)||step.allowTap(10801,target,!target,!target))
                throw new AssertionError("premature second tap");
            if(!step.allowTap(11101,target,!target,!target)||step.allowTap(11500,target,!target,!target)
                    ||step.allowTap(16000,target,!target,!target)||step.requestPanel(16001))
                throw new AssertionError("retry bound");
        }
    }
}''',encoding="utf-8")
        run("java",str(source))
    print("[PASS] Wi-Fi switch agreement, transient states and bounded recovery")

def prepare():
    test_wifi_step()
    fixture.mkdir(parents=True,exist_ok=True)
    (fixture/"settings.gradle").write_text('pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }\ndependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral() } }\nrootProject.name="GhostQuickQA"\n',encoding="utf-8")
    (fixture/"build.gradle").write_text('plugins { id "com.android.application" version "8.13.2" }\nandroid { namespace "com.dedsec.applauncher"; compileSdk 36; defaultConfig { applicationId "com.dedsec.ghostqa"; minSdk 26; targetSdk 33; versionCode 1; versionName "1" }; compileOptions { sourceCompatibility JavaVersion.VERSION_17; targetCompatibility JavaVersion.VERSION_17 } }\n',encoding="utf-8")
    java=fixture/"src/main/java/com/dedsec/applauncher"
    xml=fixture/"src/main/res/xml"
    strings=fixture/"src/main/res/values"
    for d in (java,xml,strings):d.mkdir(parents=True,exist_ok=True)
    for name in ("GhostQuickPrivacy.java","GhostAssistService.java","GhostMockLocationService.java",
                 "LauncherLanguage.java","LauncherLanguageProvider.java"):
        shutil.copyfile(src/name,java/name)
    shutil.copyfile(main/"res/xml/ghost_accessibility_service.xml",xml/"ghost_accessibility_service.xml")
    (strings/"strings.xml").write_text('<resources><string name="ghost_accessibility_description">Disposable test fixture for explicit Quick Settings control</string></resources>',encoding="utf-8")
    (fixture/"src/main/AndroidManifest.xml").write_text('''<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <uses-permission android:name="android.permission.ACCESS_WIFI_STATE"/>
    <uses-permission android:name="android.permission.BLUETOOTH_CONNECT"/>
    <uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION"/>
    <uses-permission android:name="android.permission.ACCESS_FINE_LOCATION"/>
    <uses-permission android:name="android.permission.ACCESS_MOCK_LOCATION"/>
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE"/>
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_LOCATION"/>
    <application android:label="Ghost Quick QA" android:theme="@android:style/Theme.Material.Light.NoActionBar">
        <activity android:name=".QuickFixtureActivity" android:exported="true"/>
        <provider android:name=".LauncherLanguageProvider" android:authorities="com.dedsec.ghostqa.language" android:exported="false"/>
        <service android:name=".GhostMockLocationService" android:exported="false" android:foregroundServiceType="location"/>
        <service android:name=".GhostAssistService" android:exported="true" android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE">
            <intent-filter><action android:name="android.accessibilityservice.AccessibilityService"/></intent-filter>
            <meta-data android:name="android.accessibilityservice" android:resource="@xml/ghost_accessibility_service"/>
        </service>
    </application></manifest>''',encoding="utf-8")
    (java/"QuickFixtureActivity.java").write_text('''package com.dedsec.applauncher;
import android.app.Activity;
import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.LinearLayout;
import java.util.Arrays;
import java.util.HashSet;
public final class QuickFixtureActivity extends Activity {
    private Button bt,btOff,custom,customOff,on,off,mockOn,mockOff,wifiOn,wifiOff,pagesOn,pagesOff;
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        LinearLayout layout=new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        setContentView(layout);
        String[] standard={"camera","mic","location","airplane"};
        on=button(layout,"ON",true,standard);off=button(layout,"OFF",false,standard);
        wifiOn=button(layout,"WIFI_ON",true,"wifi");wifiOff=button(layout,"WIFI_OFF",false,"wifi");
        String[] paged={"location","camera","mic"};
        pagesOn=button(layout,"PAGES_ON",true,paged);pagesOff=button(layout,"PAGES_OFF",false,paged);
        bt=button(layout,"BT_ON",true,"bluetooth");btOff=button(layout,"BT_OFF",false,"bluetooth");
        custom=button(layout,"CUSTOM",true,"tile:Auto-rotate");customOff=button(layout,"CUSTOM_OFF",false,"tile:Auto-rotate");
        mockOn=mockButton(layout,"MOCK_ON",true);mockOff=mockButton(layout,"MOCK_OFF",false);
        layout.postDelayed(()->{
            reportBounds();
            reportServiceReady(layout,0);
        },500);
    }
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        Log.i("GhostQuickQA","FOCUS "+focused);
        if(focused&&on!=null&&off!=null)on.post(()->{reportBounds();});
    }
    private void reportServiceReady(LinearLayout layout,int attempts){
        if(GhostAssistService.isConnected()){Log.i("GhostQuickQA","SERVICE_READY");return;}
        if(attempts>=100){Log.i("GhostQuickQA","SERVICE_UNAVAILABLE");return;}
        layout.postDelayed(()->reportServiceReady(layout,attempts+1),300);
    }
    private Button button(LinearLayout layout,String name,boolean on,String... keys){
        Button button=new Button(this);button.setText("QA GHOST "+name);
        layout.addView(button,new LinearLayout.LayoutParams(-1,72));
        button.setOnClickListener(v->{
            Log.i("GhostQuickQA","CLICK "+name);
            boolean started=GhostAssistService.runQuick(on,new HashSet<>(Arrays.asList(keys)),r->Log.i("GhostQuickQA","RESULT "+r));
            if(!started)Log.i("GhostQuickQA","RESULT NOT_CONNECTED");
        });return button;
    }
    private Button mockButton(LinearLayout layout,String name,boolean start){
        Button button=new Button(this);button.setText("QA "+name);
        layout.addView(button,new LinearLayout.LayoutParams(-1,72));
        button.setOnClickListener(v->{
            Log.i("GhostQuickQA","CLICK "+name);
            Intent intent=new Intent(this,GhostMockLocationService.class);
            if(start)startForegroundService(intent);
            else stopService(intent);
            checkMock(button,start,0);
        });
        return button;
    }
    private void checkMock(Button source,boolean expectedMock,int attempts){
        LocationManager manager=getSystemService(LocationManager.class);
        Location fix=manager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
        boolean isMock=fix!=null&&fix.isMock();
        boolean active=GhostMockLocationService.activeCoordinates()!=null;
        if(isMock==expectedMock&&active==expectedMock){
            Log.i("GhostQuickQA","RESULT "+(expectedMock?"MOCK_ACTIVE":"MOCK_STOPPED"));
        }else if(attempts==25){
            Log.i("GhostQuickQA","RESULT MOCK_FAILED");
        }else source.postDelayed(()->checkMock(source,expectedMock,attempts+1),400);
    }
    private void reportBounds(){
        bounds(bt,"BT_ON");bounds(btOff,"BT_OFF");bounds(custom,"CUSTOM");bounds(customOff,"CUSTOM_OFF");bounds(on,"ON");bounds(off,"OFF");bounds(mockOn,"MOCK_ON");bounds(mockOff,"MOCK_OFF");
        bounds(wifiOn,"WIFI_ON");bounds(wifiOff,"WIFI_OFF");
        bounds(pagesOn,"PAGES_ON");bounds(pagesOff,"PAGES_OFF");
    }
    private void bounds(Button b,String name){
        int[] xy=new int[2];b.getLocationOnScreen(xy);
        Log.i("GhostQuickQA","BOUNDS "+name+" "+(xy[0]+b.getWidth()/2)+" "+(xy[1]+b.getHeight()/2));
    }
}
''',encoding="utf-8")
    subprocess.run(["gradle","-p",str(fixture),"--no-daemon","--max-workers=2","assembleDebug"],check=True,timeout=600)
    assert (fixture/"build/outputs/apk/debug/ghost-quick-fixture-debug.apk").exists() or list((fixture/"build/outputs/apk/debug").glob("*.apk"))
    print("[PASS] compiled actual GhostQuickPrivacy and GhostAssistService in disposable fixture")

def device():
    assert adb("shell","getprop","ro.kernel.qemu")=="1", "Disposable emulator only"
    assert adb("shell","getprop","ro.build.version.sdk")=="33"
    assert adb("shell","id","-u")=="2000"
    assert adb("shell","am","get-current-user")=="0"
    apk=next((fixture/"build/outputs/apk/debug").glob("*.apk"))
    previous_tiles=adb("shell","settings","get","secure","sysui_qs_tiles")
    previous_services=adb("shell","settings","get","secure","enabled_accessibility_services")
    previous_enabled=adb("shell","settings","get","secure","accessibility_enabled")
    source=(src/"GhostLocalPrivacy.java").read_text(encoding="utf-8")
    parser=source[source.index("    static Boolean parseSensor("):source.index("    private Boolean state(")]
    with tempfile.TemporaryDirectory() as temp:
        temp=Path(temp)
        java=temp/"GhostReadBack.java"
        java.write_text("public class GhostReadBack {\n"+parser+'''
public static void main(String[] a)throws Exception{
    System.out.print(parseSensor(new String(System.in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8),Integer.parseInt(a[0])));
}
}''',encoding="utf-8")
        run("javac",str(java))
        def sensor(id):
            state=subprocess.run(["java","-cp",str(temp),"GhostReadBack",str(id)],input=adb("shell","dumpsys","sensor_privacy"),text=True,check=True,capture_output=True,timeout=10).stdout.strip()
            assert state in ("true","false"),"Unrecognized actual sensor state"
            return state=="true"
        def location():
            value=adb("shell","cmd","location","is-location-enabled","--user","0")
            assert value in ("true","false")
            return value=="true"
        def airplane():
            return adb("shell","settings","get","global","airplane_mode_on")=="1"
        def wifi():
            return adb("shell","settings","get","global","wifi_on") in ("1","2")
        def bluetooth():
            value=adb("shell","settings","get","global","bluetooth_on")
            assert value in ("0","1","2","null"),"Unexpected Bluetooth setting: "+value
            return value=="1"
        initial=(sensor(2),sensor(1),location(),airplane(),wifi(),bluetooth())
        def restore_setting(key,value):
            if value=="null":adb("shell","settings","delete","secure",key)
            else:adb("shell","settings put secure "+shlex.quote(key)+" "+shlex.quote(value))
        def logs():
            return adb("logcat","-d","-s","GhostQuickQA:I","*:S")
        def open_fixture():
            adb("shell","cmd","statusbar","collapse")
            adb("shell","am","start","-n",activity)
            return wait(lambda:re.findall(r"BOUNDS (ON|OFF|MOCK_ON|MOCK_OFF|WIFI_ON|WIFI_OFF|PAGES_ON|PAGES_OFF|CUSTOM|CUSTOM_OFF|BT_ON|BT_OFF) (\d+) (\d+)",logs()) or None,"Fixture buttons unavailable",12)
        def press(name, wait_for_handback=False):
            if not wait_for_handback:
                adb("shell","cmd","statusbar","collapse")
                adb("shell","am","start","-W","-n",activity)
            def focused():
                events=re.findall(r"FOCUS (true|false)",logs())
                return events and events[-1]=="true"
            try:
                wait(focused,"Fixture did not regain window focus",12)
            except AssertionError:
                dump=adb("shell","dumpsys","window")
                print("\n".join(line for line in dump.splitlines() if "mCurrentFocus" in line or "mFocusedApp" in line),flush=True)
                print(dump[-16000:],flush=True)
                print(logs()[-6000:],flush=True)
                if wait_for_handback: raise
                adb("shell","wm","dismiss-keyguard")
                adb("shell","cmd","statusbar","collapse")
                adb("shell","am","start","-W","-n",activity)
                wait(focused,"Fixture did not regain window focus after retry",20)
            entries=wait(lambda:re.findall(r"BOUNDS (ON|OFF|MOCK_ON|MOCK_OFF|WIFI_ON|WIFI_OFF|PAGES_ON|PAGES_OFF|CUSTOM|CUSTOM_OFF|BT_ON|BT_OFF) (\d+) (\d+)",logs()) or None,"Fixture buttons unavailable",12)
            x,y=next((x,y) for n,x,y in reversed(entries) if n==name)
            count=len(re.findall(r"RESULT ([A-Z_]+(?::[a-z,]+)?)",logs()))
            clicks=logs().count("CLICK "+name)
            adb("shell","input","tap",x,y)
            try:
                wait(lambda:logs().count("CLICK "+name)>clicks,"Fixture button did not receive tap",8)
            except AssertionError:
                print(adb("shell","dumpsys","window")[-12000:],flush=True)
                print(logs()[-6000:],flush=True)
                raise
            def newest():
                results=re.findall(r"RESULT ([A-Z_]+(?::[a-z,]+)?)",logs())
                return results[-1] if len(results)>count else None
            result=wait(newest,"No app-side completion result after confirmed button click",115)
            print(f"Ghost {name} → {result}",flush=True)
            return result
        try:
            adb("install","-r","-g",str(apk))
            adb("shell","input","keyevent","82")
            adb("shell","cmd","sensor_privacy","disable","0","camera")
            adb("shell","cmd","sensor_privacy","disable","0","microphone")
            adb("shell","cmd","location","set-location-enabled","true","--user","0")
            adb("shell","cmd","connectivity","airplane-mode","disable")
            adb("shell","svc","wifi","disable")
            wait(lambda:(not sensor(2) and not sensor(1) and location() and not airplane() and not wifi()),"Could not establish baseline")
            baseline_bt=bluetooth()
            adb("shell","settings","put","secure","sysui_qs_tiles","cameratoggle,mictoggle,location,airplane,bt,flashlight")
            adb("shell","settings","put","secure","enabled_accessibility_services",component)
            adb("shell","settings","put","secure","accessibility_enabled","1")
            adb("logcat","-c")
            open_fixture()
            # Wait for the actual production service callback, not a fixed delay.
            # Do not substitute shell control for the app's required connection.
            try:
                wait(lambda:"SERVICE_READY" in logs(),"Accessibility service did not connect",35)
            except AssertionError:
                print(adb("shell","dumpsys","accessibility")[:16000],flush=True)
                print(adb("logcat","-d","-s","AndroidRuntime:E","AccessibilityManagerService:W","*:S")[:10000],flush=True)
                raise
            on_result=press("ON")
            print("Ghost ON actual result:",on_result,flush=True)
            if on_result!="ON_READBACK":
                # Diagnostics from disposable emulator only; never weaken production readback.
                adb("shell","uiautomator","dump","/sdcard/ghost-qa-window.xml")
                print(adb("shell","cat","/sdcard/ghost-qa-window.xml")[:30000],flush=True)
            assert on_result=="ON_READBACK","Ghost ON did not verify via actual tiles: "+on_result
            assert sensor(2) and sensor(1) and not location() and airplane(),"Independent system readback disagrees with app"
            print("[PASS] production ADB-free accessibility path blocked both sensors and location and enabled airplane mode")
            off_result=press("OFF",wait_for_handback=True)
            if off_result!="OFF_READBACK":
                print("OFF diagnostics: Bluetooth before/after",baseline_bt,bluetooth(),flush=True)
                print("Bluetooth features:",[f for f in adb("shell","pm","list","features").splitlines() if "bluetooth" in f],flush=True)
                print(adb("shell","dumpsys","bluetooth_manager")[:1800],flush=True)
                print(adb("shell","run-as",pkg,"ls","shared_prefs"),flush=True)
            assert off_result=="OFF_READBACK","Ghost OFF did not verify restoration: "+off_result
            assert not sensor(2) and not sensor(1) and location() and not airplane() and not wifi(),"Original states not restored"
            assert bluetooth()==baseline_bt,"Original Bluetooth state not restored"
            print("[PASS] production accessibility path restored previous states")
            adb("shell","cmd","statusbar","collapse")
            adb("shell","settings","put","secure","sysui_qs_tiles","location,airplane,bt,flashlight,dnd,rotation")
            time.sleep(2)
            result=press("ON")
            assert result=="PARTIAL:camera,mic","Missing tiles must be reported individually: "+result
            assert not sensor(2) and not sensor(1) and not location() and airplane(), (
                "Missing sensor tiles must leave those sensors unchanged without blocking readable tiles")
            assert press("OFF")=="OFF_READBACK","Ghost OFF did not restore the partial ON session"
            assert location() and not airplane(),"Partial ON did not restore its original location/airplane settings"
            print("[PASS] missing native tiles leave their controls unchanged and do not block other protections")

            adb("shell","cmd","statusbar","collapse")
            adb("shell","settings","put","secure","sysui_qs_tiles","cameratoggle,mictoggle,location,airplane,bt,flashlight")
            time.sleep(2)
            assert press("ON")=="ON_READBACK","Full Ghost ON setup failed"
            adb("shell","cmd","statusbar","collapse")
            adb("shell","settings","put","secure","sysui_qs_tiles","location,airplane,bt,flashlight,dnd,rotation")
            time.sleep(2)
            result=press("OFF")
            assert result=="PARTIAL:mic,camera","Unrestored sensors must stay pending: "+result
            assert sensor(2) and sensor(1) and location() and not airplane(),"Partial OFF did not restore the available controls"
            adb("shell","cmd","statusbar","collapse")
            adb("shell","settings","put","secure","sysui_qs_tiles","cameratoggle,mictoggle,location,airplane,bt,flashlight")
            time.sleep(2)
            assert press("OFF")=="OFF_READBACK","Ghost OFF could not retry the pending sensor states"
            assert not sensor(2) and not sensor(1) and location() and not airplane(),"Retry did not restore both sensors"
            print("[PASS] partial OFF restores available controls and preserves the remaining originals")
            adb("shell","cmd","statusbar","collapse")
            adb("shell","settings","put","secure","sysui_qs_tiles",
                "internet,location,bt,flashlight,dnd,rotation,screenrecord,airplane,battery,cast,night,dark,cameratoggle,mictoggle")
            time.sleep(2)
            result=press("PAGES_ON")
            if result!="ON_READBACK":
                print("Independent paged ON:",sensor(2),sensor(1),location(),airplane(),wifi(),flush=True)
                print(logs()[-6000:],flush=True)
                adb("shell","cmd","statusbar","expand-settings")
                adb("shell","uiautomator","dump","/sdcard/ghost-qa-window.xml")
                print(adb("shell","cat","/sdcard/ghost-qa-window.xml")[:24000],flush=True)
            assert result=="ON_READBACK","Could not apply switches distributed across Quick Settings pages: "+result
            assert sensor(2) and sensor(1) and not location() and not airplane()
            result=press("PAGES_OFF",wait_for_handback=True)
            assert result=="OFF_READBACK","Could not restore switches across Quick Settings pages: "+result
            assert not sensor(2) and not sensor(1) and location() and not airplane()
            print("[PASS] Ghost ON/OFF navigated multiple Quick Settings pages")

            adb("shell","svc","wifi","enable")
            wait(wifi,"Could not enable Wi-Fi for Internet tile test")
            assert not airplane(),"Wi-Fi test must run independently of airplane mode"
            result=press("WIFI_ON")
            assert result=="ON_READBACK" and not wifi(),"Could not turn Wi-Fi off from Android's Internet tile: "+result
            result=press("WIFI_OFF",wait_for_handback=True)
            if result!="OFF_READBACK" or not wifi():
                print(adb("logcat","-d","-s","GhostQuickRadio:W","*:S")[-1000:],flush=True)
            assert result=="OFF_READBACK" and wifi(),"Could not restore Wi-Fi from Android's Internet tile: "+result
            print("[PASS] Ghost changed and restored Wi-Fi via the Android Internet tile")
            # Repeat with no shell Wi-Fi reset, verifying both independent readbacks again.
            assert press("WIFI_ON",wait_for_handback=True)=="ON_READBACK" and not wifi(),"Second Wi-Fi disable failed"
            assert press("WIFI_OFF",wait_for_handback=True)=="OFF_READBACK" and wifi(),"Second Wi-Fi restore failed"
            print("[PASS] Second Wi-Fi cycle restored the original state")

            if "feature:android.hardware.bluetooth" in adb("shell","pm","list","features").splitlines():
                adb("shell","settings","put","secure","sysui_qs_tiles","bt,rotation,cameratoggle,mictoggle")
                adb("shell","svc","bluetooth","enable")
                wait(bluetooth,"Emulated Bluetooth did not turn on")
                assert press("BT_ON")=="ON_READBACK" and not bluetooth()
                assert press("BT_OFF")=="OFF_READBACK" and bluetooth()
                print("[PASS] standalone Bluetooth tile disabled and restored the adapter")
            else:
                print("[SKIP] emulator image has no Bluetooth hardware feature")
            rotation=adb("shell","settings","get","system","accelerometer_rotation")
            try:
                adb("shell","settings","put","system","accelerometer_rotation","1")
                adb("shell","settings","put","secure","sysui_qs_tiles","rotation,bt,cameratoggle,mictoggle")
                time.sleep(2)
                assert press("CUSTOM")=="ON_READBACK"
                assert adb("shell","settings","get","system","accelerometer_rotation")=="0"
                assert press("CUSTOM_OFF")=="OFF_READBACK"
                assert adb("shell","settings","get","system","accelerometer_rotation")=="1"
                print("[PASS] user-named Auto-rotate tile changes and restores Android rotation")
            finally:
                if rotation=="null":adb("shell","settings","delete","system","accelerometer_rotation")
                else:adb("shell","settings","put","system","accelerometer_rotation",rotation)
            adb("shell","appops","set",pkg,"android:mock_location","allow")
            assert press("MOCK_ON")=="MOCK_ACTIVE","Android did not deliver a mock-marked GPS fix"
            assert press("MOCK_OFF")=="MOCK_STOPPED","Mock GPS still active after stop"
            print("[PASS] Android delivered a marked GPS fix and cleared it when the session stopped")
        finally:
            adb("shell","cmd","statusbar","collapse")
            restore_setting("sysui_qs_tiles",previous_tiles)
            restore_setting("enabled_accessibility_services",previous_services)
            restore_setting("accessibility_enabled",previous_enabled)
            for name,old in (("camera",initial[0]),("microphone",initial[1])):
                adb("shell","cmd","sensor_privacy","enable" if old else "disable","0",name)
            adb("shell","cmd","location","set-location-enabled",str(initial[2]).lower(),"--user","0")
            adb("shell","cmd","connectivity","airplane-mode","enable" if initial[3] else "disable")
            adb("shell","svc","wifi","enable" if initial[4] else "disable")
            if bluetooth()!=initial[5]:
                adb("shell","svc","bluetooth","enable" if initial[5] else "disable")
            adb("uninstall",pkg)

if __name__=="__main__":
    if sys.argv[1:]==["--prepare"]:prepare()
    elif sys.argv[1:]==["--device"]:device()
    elif sys.argv[1:]==["--wifi-test"]:test_wifi_step()
    else:raise SystemExit("Use --prepare, --wifi-test or --device")
