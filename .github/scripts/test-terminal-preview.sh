#!/usr/bin/env bash
set -euo pipefail
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
pkg=com.dedsec.terminal
adb install --no-streaming -r "$RUNNER_TEMP/standalones/DedSec-Terminal-0.2.apk"
adb shell am start -W -n "$pkg/.TerminalActivity"
sleep 2
adb shell input text 'X=dedsectest'
adb shell input keyevent 66
sleep 1
adb shell 'input text "echo%s\$X"'
adb shell input keyevent 66
sleep 1
adb shell input text 'readlink%s/proc/self/fd/0'
adb shell input keyevent 66
sleep 1
adb shell input text 'termux-battery-status'
adb shell input keyevent 66
sleep 1
adb shell uiautomator dump /sdcard/terminal-check.xml
adb exec-out cat /sdcard/terminal-check.xml | python3 -c '
import sys,xml.etree.ElementTree as ET
nodes=list(ET.parse(sys.stdin).iter("node"))
output=" ".join(n.get("text","") for n in nodes)
print(output[:1500])
assert "/dev/pts/" in output and "percentage" in output, "No PTY or battery snapshot"
assert any("dedsectest\n" in n.get("text","").split("echo $X")[-1] and "echo $X" in n.get("text","") for n in nodes), "No persistent shell output"'
adb shell am force-stop "$pkg"
echo "PASS terminal install, PTY, battery snapshot and shell session state"
