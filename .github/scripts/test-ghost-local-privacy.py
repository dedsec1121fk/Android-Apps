#!/usr/bin/env python3
"""Exercise the actual Java parser without requiring Android or an emulator."""
from pathlib import Path
import subprocess
import tempfile

root=Path(__file__).resolve().parents[2]
src=root/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main/java/com/dedsec/applauncher/GhostLocalPrivacy.java"
text=src.read_text(encoding="utf-8")
parser=text[text.index("    static Boolean parseSensor("):text.index("    private Boolean state(")]
assert 'HOST="127.0.0.1"' in text
assert 'AdbMdns.SERVICE_TYPE_TLS_PAIRING' in text
assert 'AdbMdns.SERVICE_TYPE_TLS_CONNECT' in text
assert 'client.pair(HOST,port,code)' in text
assert 'client.connect(HOST,port)' in text
assert 'getByInetAddress(address)' in text
assert 'PAIR_PORT_NOT_FOUND' in text
assert 'submitPairOnly(String code,Callback callback)' in text
assert 'if(locked()){callback.done("DEVICE_LOCKED");return;}' in text
notification=(src.parent/"GhostPairingNotification.java").read_text(encoding="utf-8")
manifest=(src.parents[4]/"AndroidManifest.xml").read_text(encoding="utf-8")
assert 'android:exported="false"' in manifest.split('android:name=".GhostPairingNotification"')[1].split('/>')[0]
assert 'RemoteInput.getResultsFromIntent(intent)' in notification
assert 'expires<now' in notification and 'remove(TOKEN)' in notification
assert 'submitPairOnly(value.toString()' in notification
assert 'submitApply(' not in notification

assert 'client.openStream("shell:"+cmd' in text
assert 'cmd connectivity airplane-mode' not in text
assert 'cmd wifi set-wifi-enabled' not in text
assert 'getNoBackupFilesDir()' in text and 'AndroidKeyStore' in text
assert 'snapshot().edit().putBoolean(key,previous).commit()' in text
assert 'snapshot().edit().remove(key).commit()' in text
java="""public class GhostParserTest {
"""+parser+"""
    static void check(Boolean actual,Boolean expected){
        if(!java.util.Objects.equals(actual,expected))
            throw new AssertionError("expected "+expected+" got "+actual);
    }
    public static void main(String[] args){
        String head="SENSOR PRIVACY MANAGER STATE\\n storage_implementation=controller\\n";
        String user="user_id=0\\n";
        String mic="sensor=1\\n toggle_type=1\\n state_type=1\\n";
        String camera="sensor=2\\n toggle_type=1\\n state_type=2\\n";
        check(parseSensor(head+user+mic+camera,1),true);
        check(parseSensor(head+user+mic+camera,2),false);
        check(parseSensor(head+user,1),false);
        check(parseSensor(head+"user_id=10\\n"+mic,1),null);
        check(parseSensor(head+user+mic+"sensor=1\\n toggle_type=2\\n state_type=1\\n",1),null);
        check(parseSensor(head+user+"sensor=2\\n toggle_type=1\\n state_type=7\\n",2),null);
        check(parseSensor("unknown OEM output",1),null);
        check(parseSensor(head,1),null);
        check(parseSensor(head+user+"sensor=1\\n toggle_type=1\\n",1),null);
        String empty="SENSOR PRIVACY MANAGER STATE (dumpsys sensor_privacy)\\n{\\n  storage_implementation=com.android.server.sensorprivacy.SensorPrivacyStateControllerImpl\\n}\\n";
        check(parseSensor(empty,1),false);
        check(parseSensor(empty,2),false);
        check(parseSensor(empty.substring(0,empty.lastIndexOf('}')),1),null);
        System.out.println("Ghost sensor state parsing: 12 assertions passed");
    }
}
"""
with tempfile.TemporaryDirectory() as tmp:
    path=Path(tmp)/"GhostParserTest.java"
    path.write_text(java,encoding="utf-8")
    subprocess.run(["javac",str(path)],check=True)
    subprocess.run(["java","-cp",tmp,"GhostParserTest"],check=True)
