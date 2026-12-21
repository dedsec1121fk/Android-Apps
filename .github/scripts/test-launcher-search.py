#!/usr/bin/env python3
"""Compile and test DedSec's local-only search micro-results without Android."""
from pathlib import Path
import subprocess
import tempfile

ROOT=Path(__file__).resolve().parents[2]
SOURCE=ROOT/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main/java/com/dedsec/applauncher/LauncherSearchTools.java"
TEST=r'''package com.dedsec.applauncher;
public final class SearchSmoke {
  private static void expect(String input,String expected) {
    String got=LauncherSearchTools.result(input);
    if(expected==null ? got!=null : !expected.equals(got))
       throw new AssertionError(input+" expected "+expected+" got "+got);
  }
  public static void main(String[] args){
    expect("2+3","2 + 3 = 5");
    expect("-4 * 6","-4 * 6 = -24");
    expect("9 / 4","9 / 4 = 2.25");
    expect("3 / 0",null);
    expect("100 c to f","100 c = 212 f");
    expect("32 f to c","32 f = 0 c");
    expect("2.54 cm to in","2.54 cm = 1 in");
    expect("not a calculator",null);
    expect("9999999999999999999999999999+1",null);
    System.out.println("[PASS] Micro-results calculations and unit conversions");
    if(!UniversalSearchData.matches("ρυθμισεις", "Ρυθμίσεις") || !UniversalSearchData.matches("phone specs","Specs for Phone") || UniversalSearchData.matches("x","xyz"))throw new AssertionError("Universal matching");
    UniversalSearchData.Query filter=new UniversalSearchData.Query("  SPECS   phone ");
    if(!filter.contains("Phone Specs")||filter.contains("Phone settings")||filter.contains(null))throw new AssertionError("Search tokens");
    if(!new UniversalSearchData.Query("ΡΥΘΜΙΣΕΙΣ").contains("Ρυθμίσεισ")||!new UniversalSearchData.Query("Ρυθμισεις").contains("Ρυθμίσεις"))throw new AssertionError("Greek sigma");
    if(!new UniversalSearchData.Query("p").contains("Phone")||new UniversalSearchData.Query(" ").contains("Phone"))throw new AssertionError("App search length");
    String max="a".repeat(UniversalSearchData.QUERY_MAX);
    if(!UniversalSearchData.matches(max,max)||UniversalSearchData.matches(max+"a",max+"a"))throw new AssertionError("Universal bounds");
    LauncherRefreshPolicy policy=new LauncherRefreshPolicy();
    for(long expected:new long[]{750,2500,8000,-1,-1})if(policy.failed()!=expected)throw new AssertionError("Retry limits");
    policy.reset();
    if(policy.failed()!=750)throw new AssertionError("Retry reset");
    if(!LauncherRefreshPolicy.keepWidget(11,null)||!LauncherRefreshPolicy.keepWidget(11,new int[]{4,11})||LauncherRefreshPolicy.keepWidget(11,new int[]{4}))throw new AssertionError("Widget host");
    if(LauncherRefreshPolicy.returnedWidget(11,11)!=11||LauncherRefreshPolicy.returnedWidget(11,4)!=-1||LauncherRefreshPolicy.returnedWidget(0,0)!=-1)throw new AssertionError("Widget result");
    if(LauncherRefreshPolicy.pixelsToDp(525,2.625f)!=200||LauncherRefreshPolicy.pixelsToDp(1,3f)!=1)throw new AssertionError("Widget size");
    System.out.println("[PASS] Reordered search tokens, Greek sigma, bounded refresh retries and widget binding and size");
    if(!UniversalSearchData.safePage("en/lesson-1.html"))throw new AssertionError("Local page rejected");
    for(String path:new String[]{"../index.html","a/../b.html","https://example.com/a.html","a//b.html","a%2fb.html","/index.html"})if(UniversalSearchData.safePage(path))throw new AssertionError("Unsafe path "+path);
    for(int bits=0;bits<32;bits++){
      boolean allowed=UniversalSearchData.privateSearchAllowed((bits&1)!=0,(bits&2)!=0,(bits&4)!=0,(bits&8)!=0,(bits&16)!=0);
      if(allowed!=(bits==1))throw new AssertionError("Private search policy "+bits);
    }
    System.out.println("[PASS] Universal search accent matching, local path validation and all 32 private-search policy cases");
  }
}
'''
def main():
    if not SOURCE.is_file():
        raise FileNotFoundError(SOURCE)
    with tempfile.TemporaryDirectory(prefix="dedsec-search-check-") as temp:
        tmp=Path(temp)
        package=tmp/"com/dedsec/applauncher"
        package.mkdir(parents=True)
        (package/"SearchSmoke.java").write_text(TEST,encoding="utf-8")
        subprocess.run(["javac","-d",str(tmp),str(SOURCE),str(SOURCE.with_name("UniversalSearchData.java")),str(SOURCE.with_name("LauncherRefreshPolicy.java")),str(package/"SearchSmoke.java")],check=True,timeout=35)
        subprocess.run(["java","-cp",str(tmp),"com.dedsec.applauncher.SearchSmoke"],check=True,timeout=20)
if __name__=="__main__":
    main()
