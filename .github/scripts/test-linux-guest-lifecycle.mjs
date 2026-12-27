// Deterministic failure and race tests against the production VM controller.
import assert from "node:assert/strict";
import {readFileSync} from "node:fs";
import {runInNewContext} from "node:vm";
const source=readFileSync("Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main/assets/linux-vm/vm.js","utf8");
const elements=new Map(),messages=[];
function element(id){
 if(!elements.has(id))elements.set(id,{
  value:id==="ram"?"128":id==="distro"?"buildroot":"",
  options:id==="idle"?[{}]:[],click(){return this.onclick();},classList:{add(){},remove(){},contains(){return false;}},
  setAttribute(){},addEventListener(){},replaceChildren(){}
 });
 return elements.get(id);
}
class Guest {
 constructor(options){this.options=options;this.listeners={};this.active=false;}
 add_listener(key,cb){this.listeners[key]=cb;}
 async run(){this.active=true;}
 async stop(){this.active=false;}
 async destroy(){this.released=true;this.active=false;}
}
const env={location:{search:""},URLSearchParams,URL,requestAnimationFrame:()=>1,
 clearTimeout(){env.timer=null;},setTimeout(fn,ms){env.timer={fn,ms};return 1;},
 document:{addEventListener(){},body:element("body"),createElement:element,getElementById:element,querySelectorAll:()=>[]},
 localStorage:{getItem(){},setItem(){}},addEventListener(){},V86:Guest,
 console:{log:s=>messages.push(s)},assert,messages};
env.window=env;
await runInNewContext(source+`
(async()=>{
 assert.equal(keyForSelection(),"v2:buildroot:128");
 $("workspace").value="2";
 assert.equal(keyForSelection(),"slot2:v2:buildroot:128");
 assert.equal(savedProfile(keyForSelection()).slot,"2");
 assert.equal(savedProfile("v5:tinycore:160").slot,"0");
 for(const bad of ["slot4:v2:buildroot:128","v2:custom-hd:160","v5:tinycore:128","v2:tinycore:192","v5:tinycore:256"])assert.equal(savedProfile(bad),null);
 assert.equal(exchangePath("α.txt"),"/α.txt");
 for(const bad of ["..","../x","","/etc/passwd","dir/name"])assert.throws(()=>exchangePath(bad));
 $("workspace").value="0";
 await start(false);
 assert.ok($("workspace").disabled);
 const broken=vm;
 await broken.listeners["download-error"]("missing");
 assert.ok(broken.released && !vm && !busy && !ready,"failed download retained guest");
 assert.equal(messages.at(-1),"DEDSEC_VM_RAM:0");
 assert.match($("status").textContent,/missing/);
 await start(false);
 const next=vm;
 await broken.listeners["emulator-ready"]();
 await broken.listeners["download-error"]("stale");
 broken.listeners["serial0-output-byte"](65);
 assert.equal(buffer,"");
 assert.equal(vm,next);
 assert.ok(!next.released && !ready);
 next.run=async()=>{next.active=true;await window.dedsecPause();};
 await next.listeners["emulator-ready"]();
 assert.ok(ready && !running && !next.active,"guest ran after backgrounding during boot");
 delete next.run;
 await window.dedsecResume();
 assert.ok(next.active && running);
 await releaseGuest();
 getState=async()=>new Uint8Array([9,7,5]).buffer;
 await start(true);
 const failedRestore=vm;
 failedRestore.restore_state=async()=>{throw Error("broken snapshot");};
 await failedRestore.listeners["emulator-ready"]();
 assert.ok(failedRestore.released && !vm && !busy && !ready);
 assert.match($("status").textContent,/broken snapshot/);
 await start(false);
 const working=vm;
 await working.listeners["emulator-ready"]();
 await working.listeners["download-error"]("late");
 assert.ok(working.active && !working.released && ready);
 assert.equal(window.timer,null);
 $("idle").value="5";$("idle").onchange();
 assert.equal(window.timer.ms,300000);
 await window.timer.fn();
 assert.ok(!working.active && !running,"idle pause did not stop the VM");
 await window.dedsecPause();await window.dedsecResume();
 assert.ok(!working.active && !running,"activity resumed an idle VM");
 $("idle").value="0";$("idle").onchange();
 await $("pause").onclick();
 assert.ok(working.active && running && !window.timer);
 for(let i=0;i<20;i++){
  await window.dedsecPause();assert.ok(!working.active);
  await window.dedsecResume();assert.ok(working.active);
 }
 await $("pause").onclick();
 assert.ok(!working.active && !running);
 await window.dedsecPause();await window.dedsecResume();
 assert.ok(!working.active && !running,"manual pause was lost");
 let finishResume;
 working.run=()=>new Promise(resolve=>{finishResume=()=>{working.active=true;resolve();};});
 const resuming=$("pause").onclick();
 await Promise.resolve();assert.equal(typeof finishResume,"function");
 await window.dedsecPause();
 finishResume();await resuming;
 assert.ok(!working.active && !running,"manual resume continued in background");
 delete working.run;
 await window.dedsecResume();
 assert.ok(working.active && running);
 working.save_state=async()=>{throw Error("disk full");};
 await saveSession(true);
 assert.ok(working.active && running && !working.released);
 assert.match($("status").textContent,/disk full/);
 $("command").value="previous session input";
 await releaseGuest();
 assert.equal($("command").value,"","command leaked across sessions");
 assert.equal(messages.filter(x=>x==="DEDSEC_VM_RAM:0").length,4);
 $("distro").value="tinycore";
 for(const ram of [160,192]){
  $("ram").value=String(ram);
  await start(false);
  assert.equal(vm.options.memory_size,ram*1024*1024);
  assert.equal(vm.options.vga_memory_size,4*1024*1024);
  assert.equal(sessionKey,"v5:tinycore:"+ram);
  await releaseGuest();
 }
 $("ram").value="128";await start(false);assert.equal(vm,null);
 $("ram").value="160";window.DedSecSnapshot={admitGuest:()=>false};
 await start(false);assert.equal(vm,null,"refused guest should not allocate");
})()`,env);
console.log("[PASS] Failed boot and restore cleanup, stale events, background boot, retry and 20 resume cycles");

await runInNewContext(source+`
(async()=>{
 let unlock,closed=0,deleted=null,abort=false;
 db=()=>new Promise(resolve=>{unlock=()=>resolve({
  close(){closed++;},
  transaction(){
   const tx={objectStore:()=>({delete(key){
    deleted=key;
    Promise.resolve().then(()=>abort?tx.onabort():tx.oncomplete());
   }})};
   return tx;
  }
 });});
 $("distro").value="buildroot";$("ram").value="128";
 const first=$("clear").onclick();
 $("distro").value="tinycore";$("ram").value="160";
 unlock();await first;
 assert.equal(deleted,"v2:buildroot:128");
 assert.equal(closed,1);assert.ok(!busy);
 abort=true;
 const second=$("clear").onclick();
 assert.ok(busy&&$("restore").disabled&&$("clear").disabled);
 unlock();await second;
 assert.equal(closed,2);assert.ok(!busy&&!$("restore").disabled);
 assert.match($("status").textContent,/Delete failed/);
})()`,{...env,confirm:()=>true});
console.log("[PASS] Delayed profile deletion and abort recovery");

await runInNewContext(source+`
(async()=>{
 let restored=null,last="slot2:v5:tinycore:160";
 localStorage.getItem=k=>k==="desktop-last-save"?last:null;
 start=(saved,offline)=>{restored=[workspace.value,$("distro").value,$("ram").value,saved,offline];};
 await resumeLast.onclick();
 assert.equal(JSON.stringify(restored),'["2","tinycore","160",true,true]');
 restored=null;
 for(last of ["slot2:v5:tinycore:128","v2:custom-cd:128","v5:tinycore:256","missing"]){
  await resumeLast.onclick();assert.equal(restored,null);
 }
 last="v2:buildroot:128";busy=true;
 await resumeLast.onclick();assert.equal(restored,null);
 busy=false;
 await resumeLast.onclick();assert.equal(JSON.stringify(restored),'["0","buildroot","128",true,true]');
 const sent=[];
 vm={keyboard_send_scancodes:c=>sent.push(c.join(",")),serial0_send:c=>sent.push(c.charCodeAt(0))};
 ready=running=true;
 activeDistro="buildroot";
 for(const k of ["ctrl-a","ctrl-e","ctrl-u","ctrl-z"])key(keyMap[k].code,keyMap[k].serial);
 activeDistro="tinycore";
 for(const k of ["del","f1","f4"])key(keyMap[k].code,keyMap[k].serial);
 running=false;
 key(keyMap.f2.code,keyMap.f2.serial);
 assert.equal(JSON.stringify(sent),'[1,5,21,26,"224,83,224,211","59,187","62,190"]');
 assert.equal(keyMap.home.code[1],71);assert.equal(keyMap.end.code[1],79);
 assert.equal(keyMap.pgup.serial.charCodeAt(0),27);
 assert.equal(keyMap["ctrl-d"].serial.charCodeAt(0),4);
})()`,{...env,localStorage:{...env.localStorage}});
console.log("[PASS] Offline restore across slots, invalid profile filtering, busy state and extended keys");

await runInNewContext(source+`
(async()=>{
 const items=new Map();
 window.DedSecSnapshot=undefined;
 localStorage.getItem=k=>items.get(k);
 localStorage.setItem=(k,v)=>items.set(k,v);
 $("workspace").value="0";$("ram").value="128";$("distro").value="buildroot";
 $("idle").value="5";$("idle").onchange();
 idleAction.value="release";idleAction.onchange();
 await start(false);
 const guest=vm;
 await guest.listeners["emulator-ready"]();
 const oldTimer=window.timer.fn;
 guest.save_state=async()=>new ArrayBuffer(16);
 putState=async()=>{throw Error("quota");};
 await oldTimer();
 assert.ok(guest.active&&!guest.released&&running);
 assert.match($("status").textContent,/quota/);
 assert.equal(idleAction.value,"pause");
 assert.ok(!lastProfile());
 let committed=false;
 putState=async(state,key)=>{
  assert.equal(key,"v2:buildroot:128");
  assert.ok(!guest.active&&!guest.released);
  committed=true;
 };
 idleAction.value="release";idleAction.onchange();
 await window.timer.fn();
 assert.ok(committed&&guest.released&&!vm&&!running);
 assert.equal(lastProfile().distro,"buildroot");
 await start(false);
 await vm.listeners["emulator-ready"]();
 await oldTimer();
 assert.ok(vm.active&&running&&!vm.released);
 await releaseGuest();
})()`,{...env,localStorage:{...env.localStorage},confirm:()=>true});
console.log("[PASS] Idle save, storage rollback, release after commit and stale timer");
