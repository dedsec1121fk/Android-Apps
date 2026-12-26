package com.dedsec.applauncher;
public class TimeRulesTest {
 public static void main(String[] args) {
    assert TimeRules.remaining(1000,1000)==0;
    assert TimeRules.remaining(1001,1000)==1;
    assert TimeRules.remaining(61001,1000)==2;
    assert TimeRules.remaining(1,2)==0;
    assert TimeRules.key("embedded:bundle.com.termux").equals("com.termux");
    assert TimeRules.key("embedded:com.dedsec.terminal").equals("embedded:com.dedsec.terminal");
    assert TimeRules.overLimit(900000,15)&&!TimeRules.overLimit(899999,15);
    assert !TimeRules.overLimit(900000,0);
    TimeRules.Usage usage=new TimeRules.Usage(120000,240000);
    usage.event(0,true);
    usage.event(130000,true);
    usage.event(156000,false);
    usage.event(180000,false);
    usage.event(200000,true);
    assert usage.millis()==76000;
    System.out.println("PASS pauses, thresholds, alias mapping, midnight, duplicate and ongoing foreground events");
 }
}
