// Exercise the production HTML/CSS/JS in Chromium with a deterministic v86
// screen adapter fixture (the real guest boot is tested independently).
import {createRequire} from "node:module";
import fs from "node:fs";
import path from "node:path";
import http from "node:http";
const require=createRequire(import.meta.url);
const {chromium}=require("/tmp/dedsec-vm-browser/node_modules/playwright-core");
const root=path.resolve("Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main/assets/linux-vm");
const fake=`
window.V86=class {
 constructor(options){
  this.listeners={};this.screen=options.screen_container;
  window.fixture=this;window.fixtureOptions=options;
  this.text(80,25);
  setTimeout(()=>this.emit("emulator-ready"),50);
 }
 emit(name,value){this.listeners[name]?.(value);}
 add_listener(name,cb){this.listeners[name]=cb;}
 async run(){this.running=true;} async stop(){this.running=false;}
 async save_state(){if(this.failSave)throw Error("fixture disk full");return new Uint8Array([9,7,5]).buffer;}
 async restore_state(state){this.loaded=Array.from(new Uint8Array(state));}
 async destroy(){this.released=true;}
 screen_set_scale(x,y){
  const text=this.screen.firstElementChild,canvas=this.screen.querySelector("canvas");
  text.style.transform=x===1&&y===1?"":"scale("+x+","+y+")";
  canvas.style.width=canvas.width*this.base*x+"px";canvas.style.height=canvas.height*this.base*y+"px";
 }
 text(cols,rows){
  this.base=1;const text=this.screen.firstElementChild,canvas=this.screen.querySelector("canvas");
  canvas.style.display="none";text.style.display="block";
  text.replaceChildren(...Array.from({length:rows},()=>{const row=document.createElement("div");row.textContent="X".repeat(cols);return row;}));
  this.emit("screen-set-size",[cols,rows,0]);
 }
 graphics(w,h,base=1){
  this.base=base;const text=this.screen.firstElementChild,canvas=this.screen.querySelector("canvas");
  text.style.display="none";canvas.style.display="block";canvas.width=w;canvas.height=h;
  this.screen_set_scale(1,1);this.emit("screen-set-size",[w,h,32]);
 }
};
`;
const server=http.createServer((req,res)=>{
 const name=new URL(req.url,"http://localhost").pathname.slice(1)||"index.html";
 if(name==="libv86.js"){res.setHeader("Content-Type","application/javascript");res.end(fake);return;}
 if(name==="guest-manifest.json"){res.setHeader("Content-Type","application/json");res.end(JSON.stringify(Object.fromEntries(["seabios.bin","vgabios.bin","buildroot.bin","tinycore.iso"].map((n,i)=>[n,{sha256:String(i+1).repeat(64)}]))));return;}
 if(!["index.html","vm.js","vm.css"].includes(name)){res.writeHead(404);res.end();return;}
 res.setHeader("Content-Type",name.endsWith(".js")?"application/javascript":name.endsWith(".css")?"text/css":"text/html");
 res.end(fs.readFileSync(path.join(root,name)));
});
await new Promise(resolve=>server.listen(0,"127.0.0.1",resolve));
let browser;
try{
 const executablePath=["/usr/bin/google-chrome","/usr/bin/google-chrome-stable","/usr/bin/chromium"].find(x=>fs.existsSync(x));
 if(!executablePath)throw Error("Chromium binary unavailable");
 browser=await chromium.launch({executablePath,headless:true,args:["--no-sandbox"]});
 const page=await browser.newPage({viewport:{width:390,height:800},deviceScaleFactor:2});
 const errors=[],messages=[];
 page.on("pageerror",e=>errors.push(String(e)));
 page.on("console",m=>messages.push(m.text()));
 await page.goto("http://127.0.0.1:"+server.address().port+"/?low=1");
 await page.locator("#boot").click();
 await page.waitForFunction(()=>!document.getElementById("pause").disabled);
 async function verify(label){
  await page.waitForTimeout(200);
  const bounds=await page.evaluate(()=>{
   const box=document.getElementById("display"),screen=document.getElementById("screen"),canvas=screen.querySelector("canvas"),child=getComputedStyle(canvas).display==="none"?screen.firstElementChild:canvas;
   const b=box.getBoundingClientRect(),c=child.getBoundingClientRect();
   return {dx:(c.left+c.right-b.left-b.right)/2,dy:(c.top+c.bottom-b.top-b.bottom)/2,w:c.width,h:c.height,bw:box.clientWidth,bh:box.clientHeight};
  });
  if(Math.abs(bounds.dx)>2||Math.abs(bounds.dy)>2||bounds.w>bounds.bw+2||bounds.h>bounds.bh+2||bounds.w<50||bounds.h<30)throw Error(label+" not centered/fitted "+JSON.stringify(bounds));
  console.log("[PASS] "+label+" "+JSON.stringify(bounds));
 }
 await verify("portrait BIOS text");
 await page.locator("#expand").click();await verify("portrait full screen BIOS text");
 await page.evaluate(()=>window.fixture.graphics(640,480,2));await verify("double-scaled VGA");
 await page.evaluate(()=>window.fixture.graphics(1024,768));await verify("graphical desktop");
 await page.setViewportSize({width:844,height:390});await verify("landscape full screen");
 await page.locator("#rotate").click();
 if(!messages.includes("DEDSEC_VM_ROTATE"))throw Error("Native rotate action not emitted");
 await page.locator("#expand").click();await verify("landscape normal display");
 await page.setViewportSize({width:390,height:800});await verify("portrait restored");
 const desktop=await browser.newPage({viewport:{width:390,height:800}});
 desktop.on("pageerror",e=>errors.push(String(e)));
 await desktop.goto("http://127.0.0.1:"+server.address().port+"/?low=1&desktop=1");
 await desktop.waitForFunction(()=>window.fixtureOptions?.cdrom?.url==="tinycore.iso"&&!document.getElementById("pause").disabled);
 if(await desktop.evaluate(()=>fixtureOptions.memory_size!==160*1024*1024||fixtureOptions.vga_memory_size!==4*1024*1024))throw Error("Low-RAM graphical boot did not use compact desktop");
 if(await desktop.locator("#terminal").isVisible())throw Error("Graphical entry opened serial console");
 await desktop.evaluate(()=>window.fixture.graphics(640,480));
 await desktop.waitForFunction(()=>document.getElementById("status").textContent.includes("Graphical display active"));
 await desktop.close();
 const profiles=await browser.newPage();
 await profiles.addInitScript(()=>localStorage.setItem("guest-relay","wss://example.test/"));
 await profiles.goto("http://127.0.0.1:"+server.address().port+"/?desktop=1");
 await profiles.waitForFunction(()=>window.fixtureOptions?.cdrom);
 if(await profiles.evaluate(()=>fixtureOptions.memory_size!==192*1024*1024))throw Error("Standard desktop profile changed");
 if(await profiles.evaluate(()=>window.fixtureOptions.network_relay_url || localStorage.getItem("guest-relay")!=="wss://example.test/"))throw Error("Offline launch changed the saved relay or connected to it");
 await profiles.goto("http://127.0.0.1:"+server.address().port+"/?desktop=0");
 if(!await profiles.locator('#ram option[value="256"]').isDisabled())throw Error("Unverified root exposed 256 MiB profile");
 await profiles.evaluate(()=>{document.getElementById("ram").value="256";document.getElementById("boot").click();});
 await profiles.waitForFunction(()=>document.getElementById("status").textContent.includes("Unsupported guest RAM profile"));
 if(await profiles.evaluate(()=>!!window.fixtureOptions))throw Error("Over-budget guest allocation started");
 await profiles.goto("http://127.0.0.1:"+server.address().port+"/?desktop=0&rootBudget=1&low=1");
 if(!await profiles.locator('#ram option[value="256"]').isDisabled())throw Error("Rooted low-memory device bypassed safe guest profile");
 await profiles.goto("http://127.0.0.1:"+server.address().port+"/?desktop=0&rootBudget=1");
 await profiles.locator("#ram").selectOption("256");
 await profiles.locator("#boot-desktop").click();
 await profiles.waitForFunction(()=>window.fixtureOptions?.cdrom);
 if(await profiles.evaluate(()=>window.fixtureOptions.memory_size!==256*1024*1024))throw Error("Graphical boot ignored the selected RAM");
 await profiles.close();
 console.log("[PASS] Offline graphical boot preserves relay, unverified-root and low-RAM ceilings enforced, verified-root 256 MiB profile respected");
 const terminal=await browser.newPage({viewport:{width:390,height:800}});
 terminal.on("pageerror",e=>errors.push(String(e)));
 await terminal.goto("http://127.0.0.1:"+server.address().port+"/?low=1&desktop=0");
 await terminal.locator("#boot-terminal").click();
 await terminal.waitForFunction(()=>window.fixtureOptions?.bzimage?.url==="buildroot.bin"&&!document.getElementById("pause").disabled);
 if(!(await terminal.locator("#terminal").isVisible()))throw Error("Terminal profile hidden");
 await terminal.evaluate(async()=>{
  for(let i=0;i<20;i++){
   await window.dedsecPause();if(fixture.running)throw Error("Hidden guest still running");
   await window.dedsecResume();if(!fixture.running)throw Error("Guest did not resume");
  }
  fixture.failSave=true;await saveSession(true);
  if(!fixture.running||fixture.released)throw Error("Failed save discarded the guest");
  fixture.failSave=false;await saveSession(true);
  if(!fixture.released||vm||running||ready)throw Error("Suspend retained the live guest");
  await start(true);
 });
 await terminal.waitForFunction(()=>window.fixture.loaded?.join(",")==="9,7,5"&&window.fixture.running);
 console.log("[PASS] 20 background cycles, failed-save recovery, suspend and restore");
 await terminal.close();
 console.log("[PASS] Native graphical default and explicit terminal profile");
 const portable=await browser.newPage();
 portable.on("pageerror",e=>errors.push(String(e)));
 portable.on("dialog",dialog=>dialog.accept());
 await portable.goto("http://127.0.0.1:"+server.address().port+"/?desktop=0&low=1");
 const exported=await portable.evaluate(async()=>{
  $("distro").value="buildroot";selectProfile();$("ram").value="128";
  const state=new Uint8Array([0,5,255,42,99]).buffer,key=keyForSelection();
  await putState(state,key);
  const chunks=[];let finished=false;
  window.DedSecSnapshot={write(token,encoded,last){if(token!=="fixture")return false;if(last){finished=true;return true;}chunks.push(...Array.from(atob(encoded),c=>c.charCodeAt(0)));return true;},abort(){throw Error("Export failed");}};
  $("snapshot-export").click();await window.dedsecExportSnapshot("fixture");
  if(!finished)throw Error("No finalized export");
  const file=new Blob([new Uint8Array(chunks)]);
  const identity=await snapshotIdentity();
  const recovered=await readPortableSnapshot(file,key,identity);
  if(String(new Uint8Array(recovered))!=="0,5,255,42,99")throw Error("Snapshot bytes changed");
  async function reject(blob,k,i){let rejected=false;try{await readPortableSnapshot(blob,k,i);}catch(e){rejected=true;}if(!rejected)throw Error("Invalid snapshot accepted");}
  await reject(file,key+"bad",identity);
  await reject(file,key,identity+"bad");
  await reject(file.slice(0,file.size-1),key,identity);
  const corrupt=new Uint8Array(chunks);corrupt[corrupt.length-1]^=1;
  await reject(new Blob([corrupt]),key,identity);
  await putState(new Uint8Array([9]).buffer,key);
  return chunks;
 });
 await portable.locator("#snapshot-file").setInputFiles({name:"fixture.snapshot",mimeType:"application/octet-stream",buffer:Buffer.from(exported)});
 await portable.waitForFunction(()=>document.getElementById("status").textContent.includes("Snapshot imported"));
 if(await portable.evaluate(async()=>String(new Uint8Array(await getState(keyForSelection()))))!=="0,5,255,42,99")throw Error("Imported snapshot not saved");
 await portable.evaluate(async()=>{
  const selected=keyForSelection(),other="v5:tinycore:160";
  await putState(new Uint8Array([77]).buffer,other);
  await $("sessions").onclick();
  if($("session-list").hidden)throw Error("Saved session list hidden");
  $("session-list").value=other;$("session-list").onchange();
  if(keyForSelection()!==other||vm)throw Error("Wrong profile selected or booted automatically");
  await $("sessions").onclick();
  $("session-list").value=selected;$("session-list").onchange();
  if(keyForSelection()!==selected)throw Error("Session selection lost");
  const open=db;
  let unlock;
  db=()=>new Promise(resolve=>{unlock=()=>resolve(open());});
  const deletion=$("clear").onclick();
  const locked=["clear","distro","ram","restore","boot","snapshot-import"].every(id=>$(id).disabled);
  $("distro").value="tinycore";$("ram").value="160";
  unlock();await deletion;db=open;
  if(!locked||busy||$("clear").disabled)throw Error("Delete did not lock controls until commit");
  if(await getState(selected)||String(new Uint8Array(await getState(other)))!=="77")
   throw Error("Deletion did not respect the confirmed profile");
  const original=IDBObjectStore.prototype.delete;
  try{
   IDBObjectStore.prototype.delete=function(key){
    const req=original.call(this,key);this.transaction.abort();return req;
   };
   await $("clear").onclick();
  }finally{IDBObjectStore.prototype.delete=original;}
  if(busy||$("restore").disabled||!$("status").textContent.includes("Delete failed")||
     String(new Uint8Array(await getState(other)))!=="77")throw Error("Aborted deletion lost data or blocked retry");
 });
 console.log("[PASS] Snapshot deletion stays on confirmed profile and recovers after IndexedDB abort");
 await portable.close();
 console.log("[PASS] Portable snapshot envelope, streamed export, IndexedDB import, wrong profile/guest, truncated and corrupted payload rejection");
 if(errors.length)throw Error(errors.join("\n"));
}finally{await browser?.close();await new Promise(resolve=>server.close(resolve));}
