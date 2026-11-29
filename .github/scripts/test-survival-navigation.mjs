// Browser integration test against the exact packaged, original local server and database.
import {createRequire} from "node:module";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import {spawn,execFileSync} from "node:child_process";
import assert from "node:assert/strict";
import http from "node:http";
const require=createRequire(import.meta.url);
const {chromium}=require("/tmp/dedsec-vm-browser/node_modules/playwright-core");
const apkRoot=path.resolve("Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main");
const temp=fs.mkdtempSync(path.join(os.tmpdir(),"survival-nav-"));
const root=path.join(temp,"snapshot");
const snapshot=process.argv[2]||path.join(apkRoot,"assets/dedsec_survival_snapshot.zip");
const executablePath=["/usr/bin/google-chrome","/usr/bin/google-chrome-stable","/usr/bin/chromium"].find(x=>fs.existsSync(x));
assert(executablePath,"Chromium binary unavailable");
let proc,browser;
try{
 execFileSync("python3",["-m","zipfile","-e",snapshot,root],{timeout:120000});
 const port=18814,base="http://127.0.0.1:"+port;
 const env={...process.env,HOME:temp,PYTHONPATH:path.join(apkRoot,"python")};
 proc=spawn("python3",["-c","import offline_survival_android as s,sys,time; s.start(sys.argv[1],int(sys.argv[2])); time.sleep(3600)",root,String(port)],{env,stdio:["ignore","inherit","inherit"]});
 // Node 22 Undici can assert internally when a readiness fetch body is
 // abandoned while this HTTP/1.0 server closes its socket. Consume every
 // response using Node HTTP and bound the connection timeout.
 const probe=()=>new Promise(resolve=>{
    const req=http.get(base+"/",{timeout:3000},res=>{
       res.resume();
       res.once("end",()=>resolve(res.statusCode===200));
       res.once("error",()=>resolve(false));
    });
    req.once("timeout",()=>req.destroy());
    req.once("error",()=>resolve(false));
 });
 let ready=false;
 for(let i=0;i<120;i++){if(await probe()){ready=true;break}await new Promise(r=>setTimeout(r,500));}
 assert(ready,"Original Survival server did not start");
 browser=await chromium.launch({executablePath,headless:true,args:["--no-sandbox"]});
 for(const mobile of [false,true]){
   const page=await browser.newPage({viewport:mobile?{width:390,height:844}:{width:1440,height:960},isMobile:mobile,hasTouch:mobile});
   const errors=[];
   page.on("pageerror",e=>errors.push(String(e)));
   page.on("response",r=>{if(r.url().startsWith(base)&&r.status()>=400&&!r.url().endsWith("/favicon.ico"))errors.push(r.status()+" "+r.url());});
   await page.goto(base+"/",{waitUntil:"domcontentloaded",timeout:90000});
   await page.waitForFunction(()=>typeof go==="function"&&typeof openRecord==="function"&&document.querySelectorAll("[data-go]").length>0,{},{timeout:90000});
   await page.waitForFunction(()=>document.querySelector("#statRecords")?.textContent.trim()!=="—",{},{timeout:90000});
   const nav=mobile?"#mobileNav":"#desktopNav";
   console.log("[SURVIVAL viewport]",mobile?"mobile":"desktop",await page.evaluate(()=>({width:innerWidth,height:innerHeight,sidebar:getComputedStyle(document.querySelector(".sidebar")).display,mobileNav:getComputedStyle(document.querySelector("#mobileNav")).display})));
   const act=async id=>{
      const button=page.locator(nav+' [data-go="'+id+'"]');
      assert.equal(await button.count(),1,"Missing or duplicate navigation entry: "+id);
      await button.first().click();
      await page.waitForFunction(id=>document.querySelector(".section.active")?.id===id,id,{timeout:15000});
   };
   // Check the entire original section catalog, not only JS function existence.
   const ids=await page.locator("#desktopNav [data-go]").evaluateAll(nodes=>nodes.map(n=>n.dataset.go));
   assert(ids.length>=20,"Incomplete Survival navigation");
   for(const id of ids){await act(id);}
   for(const lang of ["en","el"]){
      if(await page.locator("html").getAttribute("lang")!==lang){await page.locator("#langBtn").click();await page.waitForFunction(lang=>document.documentElement.lang===lang,lang);}
      await act("search");
      await page.locator("#searchInput").fill(lang==="en"?"water":"νερό");
      // No forced or synthetic clicks: pointer interception is a real failure.
      await Promise.all([
        page.waitForResponse(r=>r.url().includes("/api/search?")&&r.url().includes("lang="+lang)&&r.ok(),{timeout:90000}),
        page.locator("#searchBtn").click()
      ]);
      await page.locator("#searchResults .result").first().waitFor({timeout:90000});
      await page.locator("#searchResults .result").first().click();
      await page.locator("#recordModal.open").waitFor({timeout:30000});
      assert((await page.locator("#recordTitle").innerText()).trim(),"Empty record");
      await page.locator("#recordModal .modal-head button").click();
      await page.locator("#recordModal.open").waitFor({state:"hidden"});
      await act("browse");
      await page.locator("#categoryGrid .category").first().waitFor({timeout:30000});
      await page.locator("#categoryGrid .category").first().click();
      await page.locator("#categoryResults .result").first().waitFor({timeout:30000});
      await page.locator("#categoryResults .result").first().click();
      await page.locator("#recordModal.open").waitFor({timeout:30000});
      await page.locator("#recordModal .modal-head button").click();
      await page.locator("#recordModal.open").waitFor({state:"hidden"});
      console.log("[PASS] Survival "+(mobile?"mobile":"desktop")+" "+lang+" section, search, category and record navigation");
   }
   assert.deepEqual(errors,[],"Browser JavaScript or local API failure");
   await page.close();
 }
}finally{if(browser)await browser.close();if(proc)proc.kill();fs.rmSync(temp,{recursive:true,force:true});}
