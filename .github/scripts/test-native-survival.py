"""Run the launcher's existing WebView search assertions on its isolated native activity."""
import runpy
from pathlib import Path

qa = runpy.run_path(str(Path(__file__).with_name("test-launcher-home-memory.py")))
qa["wait_android_ready"]()
package = "com.dedsec.survivalcheck"
component = package + "/com.dedsec.applauncher.OfflineContentActivity"
env = qa["check_survival_navigation"].__globals__
env["PKG"] = package
env["wait_home"] = lambda: None
env["open_built_in"] = lambda name: qa["shell"]("am start -W -n " + component + " --es mode survival")
try:
    qa["check_survival_navigation"]()
finally:
    print(qa["shell"]("logcat -d -s DedSecOffline:I AndroidRuntime:E python.stderr:V | tail -60"))
