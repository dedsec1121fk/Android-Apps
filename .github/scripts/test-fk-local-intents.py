#!/usr/bin/env python3
"""Offline regression tests for FK's Greek/English command classifier."""
from pathlib import Path
import subprocess
import tempfile

ROOT=Path(__file__).resolve().parents[2]
SOURCE=ROOT/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main/java/com/dedsec/applauncher/FKLocalIntents.java"
TEST=r'''package com.dedsec.applauncher;
final class FKIntentSmoke {
    static int passed=0;
    static void expect(String spoken,String action,String value){
        FKLocalIntents.Match found=FKLocalIntents.parse(spoken);
        String actualAction=found==null?null:found.action;
        String actualValue=found==null?null:found.value;
        if(!java.util.Objects.equals(actualAction,action) ||
            (value!=null && !java.util.Objects.equals(actualValue,value)))
            throw new AssertionError(spoken+" expected "+action+"/"+value+
                " but got "+actualAction+"/"+actualValue);
        passed++;
    }
    public static void main(String[] args){
        expect("time","time","");
        expect("is my bluetooth on?","bluetooth_status","");
        expect("είναι η τοποθεσία ενεργή;","location_status","");
        expect("Which apps did I open last?","recent_apps","");
        expect("open Bluetooth settings","bluetooth","");
        expect("άνοιξε ρυθμίσεις οθόνης","display","");
        if(!"Open Chrome".equals(FKLocalIntents.wakeCommand("Hey, F.K., Open Chrome")))throw new AssertionError("Spoken initials");
        expect("Hi FK!","hello","");
        expect("γεια FK","hello","");
        expect("hi FK what time is it","time","");
        if(!"άνοιξε Chrome".equals(FKLocalIntents.wakeCommand("Γεια FK, άνοιξε Chrome")))throw new AssertionError("Greek wake command");
        if(!"Open Chrome".equals(FKLocalIntents.wakeCommand("Hi FK: Open Chrome")))throw new AssertionError("English wake command");
        if(!"".equals(FKLocalIntents.wakeCommand("Hi FK!")) || FKLocalIntents.wakeCommand("hi fking")!=null || FKLocalIntents.wakeCommand("I said hi FK")!=null)throw new AssertionError("wake boundaries");
        if(!FKLocalIntents.isWakePhrase("Hey F K") || FKLocalIntents.isWakePhrase("I said hi FK yesterday"))throw new AssertionError("wake matching");
        expect("hey FK what time is it","time","");
        expect("τι ώρα είναι","time","");
        expect("What day is today?","date","");
        expect("πόση μπαταρία έχω","battery","");
        expect("open Chrome","open_app","chrome");
        expect("άνοιξε την εφαρμογή Chrome","open_app","chrome");
        expect("set a timer for five minutes","timer","5");
        expect("βάλε χρονόμετρο για 5 λεπτά","timer","5");
        expect("set a timer for 2 hours","timer","120");
        expect("set alarm for 07:30","alarm","07:30");
        expect("βάλε ξυπνητήρι στις 7:30","alarm","07:30");
        expect("call +301234567890","dial","+301234567890");
        expect("dial private contact","dial_invalid","");
        expect("turn on airplane mode","airplane","");
        expect("open Wi-Fi settings","wifi","");
        expect("αναζήτησε Αθήνα","search","αθηνα");
        expect("take me to Athens","navigate","athens");
        expect("DedSec Transfer","transfer","");
        expect("open DedSec OS","desktop","");
        expect("άνοιξε περιβάλλον Linux","linux","");
        expect("how does bluetooth work",null,null);
        expect("help me","help","");
        expect("open launcher settings","launcher_settings","");
        expect("open terminal","terminal","");
        expect("open Linux VM","linux_vm","");
        expect("list apps","app_inventory","");
        expect("phone model","phone_model","");
        expect("open display settings","display","");
        expect("app permissions","permissions","");
        expect("delete all files",null,null);
        expect("open arbitrary://unsupported","open_app","arbitrary://unsupported");
        expect("set timer for 9999 minutes","timer_invalid","");
        expect("calculate (12+8)*3","calculate","(12+8)*3");
        expect("υπολόγισε 200 * 15%","calculate","200 * 15%");
        expect("search wifi troubleshooting","search","wifi troubleshooting");
        expect("open notification settings","notification_settings","");
        expect("ρυθμίσεις τοποθεσίας","location_settings","");
        expect("open ghost mode","open_app","ghost mode");
        expect("set timer for 30 seconds","timer_seconds","30");
        expect("βάλε χρονόμετρο για 12 δευτερόλεπτα","timer_seconds","12");
        expect("set timer for -3 seconds","timer_invalid","");
        expect("convert 5 km to mi","convert","5 km to mi");
        expect("copy text Keep This Case","copy_text","Keep This Case");
        expect("αντίγραψε κείμενο Γεια Σου","copy_text","Γεια Σου");
        expect("show recent apps","recent_apps","");
        expect("is my phone charging?","charging","");
        expect("open app info Chrome","app_info","chrome");
        expect("stop speaking","stop_speaking","");

        if(!"60".equals(FKCalculator.evaluate("(12+8)*3"))||!"30".equals(FKCalculator.evaluate("200*15%")))throw new AssertionError("arithmetic");
        try{FKCalculator.evaluate("1/0");throw new AssertionError("zero division accepted");}catch(ArithmeticException expected){}
        try{FKCalculator.evaluate("exec()");throw new AssertionError("code accepted");}catch(IllegalArgumentException expected){}
        System.out.println("[PASS] FK Greek/English command routing: "+passed+" assertions");
    }
}
'''
def main():
    with tempfile.TemporaryDirectory(prefix="fk-smoke-") as t:
        tmp=Path(t)
        pkg=tmp/"com/dedsec/applauncher"
        pkg.mkdir(parents=True)
        (pkg/"FKIntentSmoke.java").write_text(TEST,encoding="utf-8")
        subprocess.run(["javac","-encoding","UTF-8","-d",str(tmp),
                        str(SOURCE),str(SOURCE.with_name("FKCalculator.java")),str(pkg/"FKIntentSmoke.java")],
                        check=True,timeout=40)
        subprocess.run(["java","-cp",str(tmp),
                        "com.dedsec.applauncher.FKIntentSmoke"],
                        check=True,timeout=20)
if __name__=="__main__":
    main()
