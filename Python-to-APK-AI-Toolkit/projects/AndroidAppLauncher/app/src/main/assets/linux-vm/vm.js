"use strict";
const $=id=>document.getElementById(id);
const greek=new URLSearchParams(location.search).get("lang")==="el";
const t=(en,el)=>greek?el:en;
let vm=null,ready=false,running=false,pausedByActivity=false,buffer="",flushScheduled=false;
if(greek){document.documentElement.lang="el";$("boot").textContent="Εκκίνηση Linux";$("save").textContent="Αποθήκευση";$("restore").textContent="Επαναφορά";$("pause").textContent="Παύση";$("send").textContent="Αποστολή";$("command").placeholder="Εντολή Linux";$("status").textContent="Έτοιμο";$("note").textContent="128 MiB RAM guest · Πλήρως offline · Ενσωματωμένη εικόνα · Αποθήκευσε πριν το κλείσιμο. Χωρίς δικαιώματα Android ή δίκτυο guest.";}
function status(message){$("status").textContent=message;}
function flush(){flushScheduled=false;const term=$("terminal");term.textContent=(term.textContent+buffer).slice(-60000);buffer="";term.scrollTop=term.scrollHeight;}
function output(byte){if(byte===13)return;buffer+=String.fromCharCode(byte);if(!flushScheduled){flushScheduled=true;setTimeout(flush,60);}}
function db(){return new Promise((resolve,reject)=>{const r=indexedDB.open("dedsec-linux-vm-v1",1);r.onupgradeneeded=()=>r.result.createObjectStore("sessions");r.onsuccess=()=>resolve(r.result);r.onerror=()=>reject(r.error);});}
async function getState(){const d=await db();return new Promise((resolve,reject)=>{const tx=d.transaction("sessions","readonly"),r=tx.objectStore("sessions").get("last");r.onsuccess=()=>resolve(r.result);r.onerror=()=>reject(r.error);tx.oncomplete=()=>d.close();});}
async function putState(state){const d=await db();return new Promise((resolve,reject)=>{const tx=d.transaction("sessions","readwrite");tx.objectStore("sessions").put(state,"last");tx.oncomplete=()=>{d.close();resolve();};tx.onerror=()=>{d.close();reject(tx.error);};tx.onabort=()=>{d.close();reject(tx.error);};});}
function controls(){for(const id of ["save","pause","command","send"])$(id).disabled=!ready;$("boot").disabled=!!vm;$("restore").disabled=!!vm;}
async function start(saved){
 if(vm)return;status(t("Loading emulator…","Φόρτωση emulator…"));$("terminal").textContent="";$("boot").disabled=true;$("restore").disabled=true;
 try{
  const snapshot=saved?await getState():null;
  if(saved&&!snapshot){status(t("No saved session","Δεν υπάρχει αποθήκευση"));controls();return;}
  const options={wasm_path:"v86.wasm",memory_size:128*1024*1024,vga_memory_size:2*1024*1024,bios:{url:"seabios.bin"},vga_bios:{url:"vgabios.bin"},bzimage:{url:"buildroot.bin",async:false},filesystem:{},cmdline:"tsc=reliable random.trust_cpu=on",autostart:false,disable_keyboard:true,disable_mouse:true,disable_speaker:true};
  vm=new V86(options);vm.add_listener("serial0-output-byte",output);
  vm.add_listener("emulator-ready",async()=>{try{if(snapshot)await vm.restore_state(snapshot);ready=true;await vm.run();running=true;status(t("Linux running","Linux ενεργό"));controls();}catch(e){status(String(e));}});
  vm.add_listener("download-error",e=>status(t("Boot asset error","Σφάλμα εικόνας")+": "+String(e)));
 }catch(e){status(String(e));if(vm){try{await vm.destroy();}catch(_){}vm=null;}controls();}
}
$("boot").onclick=()=>start(false);$("restore").onclick=()=>start(true);
$("save").onclick=async()=>{if(!ready)return;$("save").disabled=true;const was=running;try{await vm.stop();running=false;status(t("Saving session…","Αποθήκευση…"));const state=await vm.save_state();await putState(state);status(t("Session saved","Η συνεδρία αποθηκεύτηκε"));}catch(e){status(String(e));}finally{if(was){await vm.run();running=true;}$("save").disabled=false;}};
$("pause").onclick=async()=>{if(!ready)return;if(running){await vm.stop();running=false;$("pause").textContent=t("Resume","Συνέχεια");status(t("Paused","Παύση"));}else{await vm.run();running=true;$("pause").textContent=t("Pause","Παύση");status(t("Linux running","Linux ενεργό"));}};
$("input-form").onsubmit=e=>{e.preventDefault();if(!ready||!running)return;vm.serial0_send($("command").value+"\n");$("command").value="";};
for(const button of document.querySelectorAll("[data-key]"))button.onclick=()=>{if(ready&&running)vm.serial0_send({"ctrl-c":"\x03",esc:"\x1b",tab:"\t",up:"\x1b[A",down:"\x1b[B"}[button.dataset.key]);};
window.dedsecPause=async()=>{if(ready&&running){pausedByActivity=true;await vm.stop();running=false;}};
window.dedsecResume=async()=>{if(ready&&pausedByActivity){pausedByActivity=false;await vm.run();running=true;}};
window.addEventListener("error",e=>status(t("VM error: ","Σφάλμα VM: ")+e.message));
controls();