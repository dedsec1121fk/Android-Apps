"use strict";
const $=id=>document.getElementById(id);
const params=new URLSearchParams(location.search),greek=params.get("lang")==="el",custom=params.get("custom")||"",lowRam=params.get("low")==="1",rootBudget=params.get("rootBudget")==="1";
const maxGuestRam=rootBudget&&!lowRam?256:192;
const t=(en,el)=>greek?el:en;
let vm=null,ready=false,running=false,busy=false,pausedByActivity=false,buffer="",flushScheduled=false,sessionKey="",generation=0,activeDistro="tinycore",screenWidth=640,screenHeight=480,activityHidden=false;
if(/^[a-f0-9]{64}$/.test(custom))for(const option of $("distro").options)if(option.value.startsWith("custom"))option.disabled=false;
if(greek){document.documentElement.lang="el";for(const [id,label] of Object.entries({boot:"Εκκίνηση",save:"Αποθήκευση",restore:"Επαναφορά",pause:"Παύση",stop:"Διακοπή / αλλαγή",clear:"Διαγραφή συνεδρίας",send:"Αποστολή",status:"Έτοιμο","distro-label":"Διανομή Linux","ram-label":"RAM guest","toggle-terminal":"Σειριακή κονσόλα",fit:"Προσαρμογή οθόνης",enter:"Enter",backspace:"Backspace"}))$(id).textContent=label;$("command").placeholder="Κείμενο ή εντολή";$("note").textContent="Αποθήκευσε πριν το κλείσιμο. Λειτουργία εκτός σύνδεσης.";}
const setup=$("setup");
const idle=$("idle");
$("idle-label").textContent=t("Idle timer","Χρόνος αδράνειας");
idle.options[0].textContent=t("Off","Ανενεργό");
idle.value=localStorage.getItem("idleMinutes")||"0";
const idleAction=$("idle-action");
$("idle-action-label").textContent=t("When idle","Σε αδράνεια");
if(idleAction.options.length===2){
 idleAction.options[0].textContent=t("Pause","Παύση");
 idleAction.options[1].textContent=t("Save and free RAM","Αποθήκευση και αποδέσμευση RAM");
}
idleAction.value=localStorage.getItem("desk-idle-action")==="release"?"release":"pause";
idleAction.disabled=idle.value==="0";
idleAction.onchange=()=>{
 if(idleAction.value==="release"&&!confirm(t("Replace this profile’s saved session with the running guest after inactivity? This setting applies to all workspaces.","Αντικατάσταση της αποθήκευσης του προφίλ με την ενεργή συνεδρία μετά από αδράνεια; Ισχύει για όλους τους χώρους εργασίας.")))idleAction.value="pause";
 localStorage.setItem("desk-idle-action",idleAction.value);restartIdle();
};
let idleTimer;
function restartIdle(){
 clearTimeout(idleTimer);
 const delay=Number(idle.value)*60000;
 if(!delay||activityHidden||!running)return;
 const owner=vm,token=generation;
 idleTimer=setTimeout(()=>{
  if(owner!==vm||token!==generation)return;
  if(activityHidden||!running)return;
  if(busy||!ready){restartIdle();return;}
  return idleAction.value==="release"?saveSession(true,true):$("pause").click();
 },delay);
}
idle.onchange=()=>{idleAction.disabled=idle.value==="0";localStorage.setItem("idleMinutes",idle.value);restartIdle();};
for(const event of ["pointerdown","keydown","input","wheel","touchstart"])
 document.addEventListener(event,restartIdle,{passive:true,capture:true});
function setSetup(show){setup.hidden=!show;$("settings-toggle").setAttribute("aria-expanded",String(show));scheduleFit();}
$("settings-toggle").textContent=t("Settings","Ρυθμίσεις");
$("desktop-settings").textContent=t("Settings","Ρυθμίσεις");
$("suspend").textContent=t("Save and free RAM","Αποθήκευση και αποδέσμευση RAM");
$("desktop-save").textContent=t("Save","Αποθήκευση");
$("desktop-pause").textContent=t("Pause","Παύση");
$("backend").textContent=t("Independent Linux VM · "+(rootBudget?"400":"300")+" MB monitored target (not a kernel cap)","Ανεξάρτητη εικονική μηχανή Linux · στόχος "+(rootBudget?"400":"300")+" MB (όχι όριο πυρήνα)");
$("settings-toggle").onclick=()=>setSetup(setup.hidden);
$("desktop-settings").onclick=()=>{if(document.body.classList.contains("expanded")){window.setVmExpanded(false);console.log("DEDSEC_VM_EXIT");}setSetup(setup.hidden);};
$("desktop-save").onclick=()=>$("save").click();
$("desktop-pause").onclick=()=>$("pause").click();
const relay=$("relay");
relay.value=localStorage.getItem("guest-relay")||"";
$("relay-label").textContent=t("Guest network relay (optional secure WebSocket URL)","Δίκτυο guest (προαιρετικό ασφαλές WebSocket relay)");
const internetButton=$("internet-relay"),offlineButton=$("offline");
internetButton.textContent=t("Use public internet relay","Χρήση δημόσιου relay για internet");
offlineButton.textContent=t("Offline","Εκτός σύνδεσης");
internetButton.onclick=()=>{relay.value="wss://relay.widgetry.org/";};
offlineButton.onclick=()=>{relay.value="";localStorage.removeItem("guest-relay");};
const ramProfiles=new Set([128,160,192,256]);
if(greek){const labels=["128 MiB · Τερματικό","160 MiB · Ελαφριά επιφάνεια εργασίας","192 MiB · Γραφικά","256 MiB · Γραφικά"];Array.from($("ram").options).forEach((o,i)=>o.textContent=labels[i]);}
function selectProfile(){const graphical=$("distro").value==="tinycore";for(const o of $("ram").options)o.disabled=(graphical&&o.value==="128")||Number(o.value)>maxGuestRam;if(graphical&&(Number($("ram").value)<160||Number($("ram").value)>maxGuestRam))$("ram").value=lowRam?"160":"192";else if(Number($("ram").value)>maxGuestRam)$("ram").value="128";}
if(lowRam&&$("distro").value==="tinycore")$("ram").value="160";
$("distro").addEventListener("change",selectProfile);selectProfile();
$("boot-desktop").textContent=t("Start graphical desktop","Εκκίνηση γραφικού περιβάλλοντος");
$("boot-terminal").textContent=t("Start terminal only","Εκκίνηση μόνο τερματικού");
function bootChoice(distro,offlineOnce=false){if(vm||busy)return;$("distro").value=distro;selectProfile();if(distro==="buildroot")$("ram").value="128";return start(false,offlineOnce);}
$("boot-desktop").onclick=()=>bootChoice("tinycore");
$("boot-terminal").onclick=()=>bootChoice("buildroot");
function status(message){$("status").textContent=message;}
const workspace=$("workspace"),workspaceName=$("workspace-name");
$("workspace-label").textContent=t("Workspace","Χώρος εργασίας");
$("name-label").textContent=t("Name","Όνομα");
function workspaceId(){return /^[1-3]$/.test(workspace.value)?workspace.value:"0";}
function labelWorkspaces(){
 for(const opt of workspace.options){
  const name=localStorage.getItem("desk-name-"+opt.value)||"";
  opt.textContent=String(Number(opt.value)+1)+(name?" · "+name:"");
 }
 workspaceName.value=localStorage.getItem("desk-name-"+workspaceId())||"";
}
workspaceName.onchange=()=>{localStorage.setItem("desk-name-"+workspaceId(),workspaceName.value.trim().slice(0,28));labelWorkspaces();};
workspace.onchange=()=>{
 labelWorkspaces();
 const [distro,ram]=(localStorage.getItem("desk-config-"+workspaceId())||"").split(":");
 if(Array.from($("distro").options).some(o=>o.value===distro&&!o.disabled)&&ramProfiles.has(Number(ram))){
  $("distro").value=distro;$("ram").value=ram;selectProfile();
 }
};
labelWorkspaces();
function keyForSelection(){const p=$("distro").value,slot=workspaceId();return (slot==="0"?"":"slot"+slot+":")+(p==="tinycore"?"v5:":"v2:")+p+":"+$("ram").value+(p.startsWith("custom")?":"+custom:"");}
// v86 scales text about its own center and can double small VGA modes.
 // Measure its actual unscaled child, then fit the entire screen once.
function fitGeometry(boxW,boxH,w,h){
 if(![boxW,boxH,w,h].every(n=>Number.isFinite(n)&&n>0))return null;
 const scale=Math.min(boxW/w,boxH/h);
 return {scale,left:(boxW-w*scale)/2,top:(boxH-h*scale)/2};
}
function fitScreen(){
 if(!vm)return;
 const box=$("display"),screen=$("screen"),canvas=screen.querySelector("canvas"),text=screen.firstElementChild;
 const graphical=canvas&&getComputedStyle(canvas).display!=="none";
 const child=graphical?canvas:text;
 if(!child)return;
 // Offset dimensions exclude the outer CSS transform, including on repeated fits.
 try{vm.screen_set_scale(1,1);}catch(_){}
 const w=child.offsetWidth||screenWidth,h=child.offsetHeight||screenHeight;
 const fit=fitGeometry(box.clientWidth,box.clientHeight,w,h);
 if(!fit)return;
 screen.style.width=w+"px";screen.style.height=h+"px";
 screen.style.left=fit.left+"px";screen.style.top=fit.top+"px";
 screen.style.transform="scale("+fit.scale+")";
}
let fitFrame=0;
function scheduleFit(){if(fitFrame)return;fitFrame=requestAnimationFrame(()=>{fitFrame=0;fitScreen();});}
window.addEventListener("resize",scheduleFit);
window.visualViewport?.addEventListener("resize",scheduleFit);
if(window.ResizeObserver)new ResizeObserver(scheduleFit).observe($("display"));
window.dedsecFit=scheduleFit;
window.setVmExpanded=value=>{document.body.classList.toggle("expanded",value);$("expand").textContent=value?t("Exit full screen","Έξοδος πλήρους οθόνης"):t("Full screen","Πλήρης οθόνη");scheduleFit();};
$("expand").textContent=t("Full screen","Πλήρης οθόνη");$("keyboard").textContent=t("Keyboard","Πληκτρολόγιο");$("rotate").textContent=t("Rotate","Περιστροφή");$("rotate").onclick=()=>console.log("DEDSEC_VM_ROTATE");
$("expand").onclick=()=>{const next=!document.body.classList.contains("expanded");window.setVmExpanded(next);console.log(next?"DEDSEC_VM_EXPAND":"DEDSEC_VM_EXIT");};
$("keyboard").onclick=()=>{const form=$("input-form"),show=!form.classList.contains("keyboard-open");form.classList.toggle("keyboard-open",show);document.querySelector(".keys").classList.toggle("keyboard-open",show);if(show&&!$("command").disabled)$("command").focus();else $("command").blur();scheduleFit();};

function flush(){flushScheduled=false;const term=$("terminal");term.textContent=(term.textContent+buffer).slice(-60000);buffer="";term.scrollTop=term.scrollHeight;}
function output(byte){if(byte===13)return;buffer+=String.fromCharCode(byte);if(buffer.length>60000)buffer=buffer.slice(-30000);if(!flushScheduled){flushScheduled=true;setTimeout(flush,60);}}
function db(){return new Promise((resolve,reject)=>{const r=indexedDB.open("dedsec-linux-vm-v1",1);r.onupgradeneeded=()=>r.result.createObjectStore("sessions");r.onsuccess=()=>resolve(r.result);r.onerror=()=>reject(r.error);});}
async function getState(key=sessionKey){const d=await db();return new Promise((resolve,reject)=>{const tx=d.transaction("sessions","readonly"),r=tx.objectStore("sessions").get(key);r.onsuccess=()=>resolve(r.result);r.onerror=()=>{d.close();reject(r.error);};tx.oncomplete=()=>d.close();});}
async function putState(state,key=sessionKey){const d=await db();return new Promise((resolve,reject)=>{const tx=d.transaction("sessions","readwrite"),store=tx.objectStore("sessions");store.put(state,key);tx.oncomplete=()=>{d.close();resolve();};tx.onerror=()=>{d.close();reject(tx.error);};tx.onabort=()=>{d.close();reject(tx.error);};});}
// Read only IndexedDB keys. Loading every snapshot can exceed the guest budget.
const sessions=$("sessions"),sessionList=$("session-list");
sessions.textContent=t("Saved sessions","Αποθηκευμένες συνεδρίες");
sessionList.setAttribute("aria-label",sessions.textContent);
function savedProfile(key){
 const m=/^(?:slot([123]):)?(v[25]):(tinycore|buildroot|custom-cd|custom-hd):(128|160|192|256)(?::([a-f0-9]{64}))?$/.exec(key);
 if(!m||Number(m[4])>maxGuestRam)return null;
 const [,slot="0",version,distro,ram,hash]=m;
 if(version!==(distro==="tinycore"?"v5":"v2")||(distro==="tinycore"&&ram==="128"))return null;
 if(distro.startsWith("custom")?(!hash||hash!==custom):!!hash)return null;
 return {slot,distro,ram};
}
sessions.onclick=async()=>{
 if(vm||busy)return;
 busy=true;controls();
 let database;
 try{
  database=await db();
  const keys=await new Promise((resolve,reject)=>{
   const request=database.transaction("sessions","readonly").objectStore("sessions").getAllKeys();
   request.onsuccess=()=>resolve(request.result);request.onerror=()=>reject(request.error);
  });
  sessionList.options.length=0;
  sessionList.add(new Option(t("Select a session","Επιλογή συνεδρίας"),""));
  for(const key of keys){
   const profile=savedProfile(key);if(!profile)continue;
   const {slot,distro,ram}=profile;
   sessionList.add(new Option(workspace.options[Number(slot)].textContent+" · "+distro+" · "+ram+" MiB",key));
  }
  sessionList.hidden=sessionList.options.length===1;
  status(sessionList.hidden?t("No compatible saves","Δεν υπάρχουν συμβατές αποθηκεύσεις"):t("Choose a session, then Restore","Επίλεξε συνεδρία και μετά Επαναφορά"));
 }catch(e){status(String(e));}finally{if(database)database.close();busy=false;controls();}
};
sessionList.onchange=()=>{
 const profile=savedProfile(sessionList.value);
 if(!profile||vm||busy)return;
 workspace.value=profile.slot;labelWorkspaces();
 $("distro").value=profile.distro;$("ram").value=profile.ram;selectProfile();
 sessionList.hidden=true;
 $("restore").focus();
};
const resumeLast=$("resume-last");
resumeLast.textContent=t("Resume last save offline","Συνέχεια τελευταίας αποθήκευσης εκτός σύνδεσης");
function lastProfile(){
 try{return savedProfile(localStorage.getItem("desktop-last-save")||"");}catch(ignore){return null;}
}
resumeLast.disabled=!lastProfile();
resumeLast.onclick=async()=>{
 if(vm||busy)return;
 const profile=lastProfile();
 if(!profile)return;
 workspace.value=profile.slot;
 labelWorkspaces();
 $("distro").value=profile.distro;
 $("ram").value=profile.ram;
 selectProfile();
 await start(true,true);
};
function controls(){
 resumeLast.disabled=!!vm||busy||!lastProfile();
 sessions.disabled=!!vm||busy;
 if(sessions.disabled)sessionList.hidden=true;
 workspace.disabled=workspaceName.disabled=!!vm||busy;
 $("exchange").hidden=!ready||activeDistro!=="buildroot";
 $("guest-import").disabled=$("guest-export").disabled=busy||!ready;
 $("pause").textContent=ready&&!running?t("Resume","Συνέχεια"):t("Pause","Παύση");$("snapshot-export").disabled=$("snapshot-import").disabled=!!vm||busy;$("desktop-save").disabled=$("desktop-pause").disabled=!ready||busy;$("desktop-pause").textContent=running?t("Pause","Παύση"):t("Resume","Συνέχεια");relay.disabled=internetButton.disabled=offlineButton.disabled=!!vm||busy;for(const id of ["save","suspend","pause","command","send","enter","backspace"])$(id).disabled=!ready||busy;$("stop").disabled=!vm||busy;$("boot").disabled=$("boot-desktop").disabled=$("boot-terminal").disabled=!!vm||busy;$("restore").disabled=!!vm||busy;$("distro").disabled=!!vm||busy;$("ram").disabled=!!vm||busy;$("clear").disabled=!!vm||busy;}
async function start(saved,offlineOnce=false){
 if(vm||busy)return;const token=++generation;sessionKey=keyForSelection();activeDistro=$("distro").value;busy=true;controls();status(t("Loading emulator…","Φόρτωση emulator…"));$("terminal").textContent="";
 try{
  const ram=Number($("ram").value);if(!ramProfiles.has(ram)||ram>maxGuestRam||activeDistro==="tinycore"&&ram<160)throw new Error("Unsupported guest RAM profile");
  if(window.DedSecSnapshot && typeof window.DedSecSnapshot.admitGuest==="function" && !window.DedSecSnapshot.admitGuest(ram))
    throw Error(t("Insufficient memory for this guest. Close other apps or choose a smaller profile.","Ανεπαρκής μνήμη. Κλείσε άλλες εφαρμογές ή επίλεξε μικρότερο προφίλ."));
  console.log("DEDSEC_VM_RAM:"+ram);
  let snapshot=saved?await getState():null;
  if(saved&&!snapshot){status(t("No saved session for this profile. Older guest snapshots are retained but may be incompatible.","Δεν υπάρχει αποθήκευση για αυτό το προφίλ. Οι παλιές συνεδρίες διατηρούνται αλλά ίσως δεν είναι συμβατές."));console.log("DEDSEC_VM_RAM:0");busy=false;controls();return;}
  // Prefer the bundled compatibility build on older Chromium WebViews.
  const chromeVersion=typeof navigator==="undefined"?null:/Chrome\/(\d+)/.exec(navigator.userAgent);
  const compatibility=chromeVersion&&Number(chromeVersion[1])<120;
  const options={wasm_path:compatibility?"v86-fallback.wasm":"v86.wasm",memory_size:ram*1024*1024,vga_memory_size:(activeDistro==="buildroot"?2:activeDistro==="tinycore"&&ram<=192?4:8)*1024*1024,bios:{url:"seabios.bin"},vga_bios:{url:"vgabios.bin"},screen_container:$("screen"),autostart:false,disable_keyboard:false,disable_mouse:false,disable_speaker:true};
  const address=offlineOnce?"":relay.value.trim();
  if(address){
    const url=new URL(address);
    if(url.protocol!=="wss:"||url.username||url.password||url.hash)throw new Error(t("Enter a wss:// v86 Ethernet relay URL","Εισάγετε διεύθυνση wss:// relay Ethernet v86"));
    options.network_relay_url=url.href;
  }
  if(!offlineOnce)localStorage.setItem("guest-relay",address);
  if(activeDistro==="buildroot"){options.bzimage={url:"buildroot.bin",async:false};options.filesystem={};options.cmdline="tsc=reliable random.trust_cpu=on";$("terminal").hidden=false;}
  else if(activeDistro==="tinycore"){options.cdrom={url:"tinycore.iso",async:false};options.boot_order=0x123;$("terminal").hidden=true;}
  else{options[activeDistro==="custom-cd"?"cdrom":"hda"]={url:"custom.img",async:false};$("terminal").hidden=true;}
  localStorage.setItem("desk-config-"+workspaceId(),activeDistro+":"+$("ram").value);
  vm=new V86(options);busy=false;controls();let setupNetwork=Boolean(address)&&!saved&&activeDistro==="buildroot",promptTail="";
  vm.add_listener("serial0-output-byte",byte=>{
    if(token!==generation)return;
    output(byte);
    if(!setupNetwork)return;
    promptTail=(promptTail+String.fromCharCode(byte)).slice(-8);
    if(promptTail.endsWith("~% ")){
      setupNetwork=false;vm.serial0_send("ip link set eth0 up && udhcpc -n -q -i eth0\n");
    }
  });
  vm.add_listener("screen-set-size",size=>{if(token!==generation)return;screenWidth=size[2]?size[0]:Math.max(320,size[0]*9);screenHeight=size[2]?size[1]:Math.max(200,size[1]*16);if(size[2]&&activeDistro==="tinycore"&&ready&&running)status(t("Graphical display active","Γραφική οθόνη ενεργή"));setTimeout(scheduleFit,100);});
  const guest=vm;
  async function failBoot(error){
   if(token!==generation||ready)return;
   snapshot=null;
   try{await releaseGuest();}
   catch(cleanup){status(String(error)+" · "+String(cleanup));return;}
   status(String(error));
  }
  vm.add_listener("emulator-ready",async()=>{
   if(token!==generation||ready||busy)return;
   busy=true;controls();
   try{
    if(snapshot){try{await guest.restore_state(snapshot);}finally{snapshot=null;}}
    if(token!==generation)return;
    if(activityHidden){
     pausedByActivity=true;running=false;status(t("Paused in background","Παύση στο παρασκήνιο"));
    }else{
     await guest.run();
     if(token!==generation)return;
     running=true;restartIdle();console.log("DEDSEC_VM_STARTED:"+options.wasm_path);
     status(activeDistro==="tinycore"?t("Starting graphical desktop · please allow guest boot","Εκκίνηση γραφικού περιβάλλοντος"):t("VM running · guest may still be booting","VM ενεργή · πιθανή εκκίνηση guest"));
    }
    ready=true;busy=false;document.body.classList.add("desktop-active");setSetup(false);
    controls();scheduleFit();await reconcileActivity();
   }catch(e){await failBoot(e);}
  });
  vm.add_listener("download-error",e=>{
   if(token!==generation)return;
   const error=t("Boot asset error","Σφάλμα εικόνας")+": "+String(e);
   if(ready){status(error);return;}
   return failBoot(error);
  });
 }catch(e){status(String(e));if(vm){try{await vm.destroy();}catch(_){}vm=null;}console.log("DEDSEC_VM_RAM:0");busy=false;controls();}
}
$("boot").onclick=()=>start(false);$("restore").onclick=()=>start(true);
async function saveSession(release,automatic=false){
 if(!ready||busy||!vm)return;
 const current=vm;
 let resume=false,failure="";
 busy=true;controls();
 try{
  await activityTransition;
  if(current!==vm||!ready||automatic&&(activityHidden||!running))return;
  resume=running;
  if(running){await current.stop();running=false;}
  status(t("Saving session…","Αποθήκευση…"));
  const state=await current.save_state();
  if(!state||!state.byteLength||state.byteLength>Math.min(600,Number($("ram").value)*2)*1024*1024)
   throw Error(t("Invalid session size","Μη έγκυρο μέγεθος συνεδρίας"));
  // Only release the guest when the IndexedDB transaction has committed.
  await putState(state,sessionKey);
  try{localStorage.setItem("desktop-last-save",sessionKey);}catch(ignore){}
  if(release){
   await releaseGuest();
   status(t("Session saved · RAM released · choose Restore session","Αποθηκεύτηκε · Η RAM αποδεσμεύτηκε · Επίλεξε Επαναφορά συνεδρίας"));
  }else status(t("Session saved for this profile","Η συνεδρία αποθηκεύτηκε"));
 }catch(e){
  failure=t("Session save or release failed: ","Αποτυχία αποθήκευσης ή αποδέσμευσης: ")+String(e);
 }
 finally{
  if(current===vm&&resume&&!running)pausedByActivity=true;
  busy=false;controls();await reconcileActivity();
  if(failure&&current===vm){
   status(failure);
   // A storage error must not cause repeated background snapshot attempts.
   if(automatic){idleAction.value="pause";try{localStorage.setItem("desk-idle-action","pause");}catch(ignore){}}
  }
 }
}
$("save").onclick=()=>saveSession(false);
$("suspend").onclick=()=>saveSession(true);
$("pause").onclick=async()=>{
 if(!ready||busy||activityHidden||!vm)return;
 const current=vm,token=generation;
 busy=true;controls();
 try{
  await activityTransition;
  if(token!==generation||activityHidden)return;
  if(running){
   await current.stop();
   if(token!==generation)return;
   running=false;pausedByActivity=false;
   status(t("Paused","Παύση"));
  }else{
   await current.run();
   if(token!==generation)return;
   running=true;pausedByActivity=false;restartIdle();
   status(t("Linux running","Linux ενεργό"));
  }
 }catch(e){if(token===generation)status(String(e));}
 finally{
  if(token===generation){busy=false;controls();await reconcileActivity();}
 }
};
$("input-form").onsubmit=e=>{e.preventDefault();if(!ready||!running)return;const value=$("command").value;if(activeDistro==="buildroot")vm.serial0_send(value+"\n");else vm.keyboard_send_text(value);$("command").value="";};
// Forward mobile IME text directly in keyboard mode, including composition.
let composing=false;
function forwardIme(){const input=$("command");if(!ready||!running||composing||!$("input-form").classList.contains("keyboard-open"))return;const value=input.value;if(!value)return;if(activeDistro==="buildroot")vm.serial0_send(value);else vm.keyboard_send_text(value);input.value="";}
$("command").addEventListener("compositionstart",()=>{composing=true;});
$("command").addEventListener("compositionend",()=>{composing=false;forwardIme();});
$("command").addEventListener("input",forwardIme);
$("command").addEventListener("beforeinput",e=>{if(e.inputType==="deleteContentBackward"&&$("input-form").classList.contains("keyboard-open")&&!composing){e.preventDefault();key([14,142],"\x7f");}});
$("command").addEventListener("keydown",e=>{if(e.key==="Enter"&&$("input-form").classList.contains("keyboard-open")&&!composing){e.preventDefault();key([28,156],"\n");}});
function key(code,serial){if(!ready||!running)return;if(activeDistro==="buildroot")vm.serial0_send(serial);else vm.keyboard_send_scancodes(code);}
const keyMap={
 "ctrl-a":{code:[29, 30, 158, 157],serial:"\x01"},
 "ctrl-e":{code:[29, 18, 146, 157],serial:"\x05"},
 "ctrl-u":{code:[29, 22, 150, 157],serial:"\x15"},
 "ctrl-z":{code:[29, 44, 172, 157],serial:"\x1a"},
 "del":{code:[224, 83, 224, 211],serial:"\x1b[3~"},
 "f1":{code:[59, 187],serial:"\x1bOP"},
 "f2":{code:[60, 188],serial:"\x1bOQ"},
 "f3":{code:[61, 189],serial:"\x1bOR"},
 "f4":{code:[62, 190],serial:"\x1bOS"},

 home:{code:[224,71,224,199],serial:"\x1b[H"},end:{code:[224,79,224,207],serial:"\x1b[F"},
 pgup:{code:[224,73,224,201],serial:"\x1b[5~"},pgdn:{code:[224,81,224,209],serial:"\x1b[6~"},
 "ctrl-l":{code:[29,38,166,157],serial:"\x0c"},"ctrl-d":{code:[29,32,160,157],serial:"\x04"},
 "ctrl-c":{code:[29,46,174,157],serial:"\x03"},esc:{code:[1,129],serial:"\x1b"},tab:{code:[15,143],serial:"\t"},up:{code:[224,72,224,200],serial:"\x1b[A"},down:{code:[224,80,224,208],serial:"\x1b[B"},left:{code:[224,75,224,203],serial:"\x1b[D"},right:{code:[224,77,224,205],serial:"\x1b[C"}};
for(const button of document.querySelectorAll("[data-key]"))button.onclick=()=>{const item=keyMap[button.dataset.key];key(item.code,item.serial);};
$("enter").onclick=()=>key([28,156],"\n");$("backspace").onclick=()=>key([14,142],"\x7f");
$("toggle-terminal").onclick=()=>{$("terminal").hidden=!$("terminal").hidden;};
$("fit").onclick=fitScreen;
async function releaseGuest(){
 clearTimeout(idleTimer);
 const old=vm;++generation;busy=true;ready=false;running=false;pausedByActivity=false;controls();try{await old.destroy();}catch(e){busy=false;controls();throw e;}vm=null;activeDistro="";sessionKey="";
 if(document.body.classList.contains("expanded")){window.setVmExpanded(false);console.log("DEDSEC_VM_EXIT");}
 console.log("DEDSEC_VM_RAM:0");busy=false;buffer="";composing=false;$("command").value="";$("terminal").textContent="";$("screen").replaceChildren(document.createElement("div"),document.createElement("canvas"));document.body.classList.remove("desktop-active");setSetup(true);status(t("Ready to boot","Έτοιμο"));controls();};
$("stop").onclick=async()=>{
 if(!vm||busy||!confirm(t("Stop Linux? Unsaved changes will be lost.","Διακοπή Linux; Οι μη αποθηκευμένες αλλαγές θα χαθούν.")))return;
 try{await releaseGuest();}catch(e){status(String(e));}
};
$("clear").onclick=async()=>{
 if(vm||busy)return;
 const key=keyForSelection();
 if(!confirm(t("Delete the saved session?","Διαγραφή αποθηκευμένης συνεδρίας;")))return;
 busy=true;controls();
 let database;
 try{
  database=await db();
  await new Promise((resolve,reject)=>{
   const tx=database.transaction("sessions","readwrite");
   tx.oncomplete=()=>resolve();
   tx.onabort=()=>reject(tx.error||Error(t("Transaction cancelled","Η συναλλαγή ακυρώθηκε")));
   tx.objectStore("sessions").delete(key);
  });
  try{if(localStorage.getItem("desktop-last-save")===key)localStorage.removeItem("desktop-last-save");}catch(ignore){}
  sessionList.hidden=true;
  status(t("Saved session deleted","Η αποθήκευση διαγράφηκε"));
 }catch(e){status(t("Delete failed: ","Αποτυχία διαγραφής: ")+String(e));}
 finally{if(database)database.close();busy=false;controls();}
};
// Explicit portable snapshots use a bounded, versioned envelope, never a copy
// of the live IndexedDB database. The selected boot profile must match exactly.
const PORTABLE_LIMIT=64*1024*1024, SNAPSHOT_MAGIC="DedSecLinuxSnapshot/1";
async function snapshotIdentity(){
 const response=await fetch("guest-manifest.json",{cache:"no-store"});
 if(!response.ok)throw Error("Guest manifest unavailable");
 const manifest=await response.json(),distro=$("distro").value;
 const hashes=["seabios.bin","vgabios.bin",...(distro==="tinycore"?["tinycore.iso"]:distro==="buildroot"?["buildroot.bin"]:[])].map(name=>manifest[name]?.sha256);
 if(hashes.some(hash=>!(/^[a-f0-9]{64}$/.test(hash))))throw Error("Guest identity unavailable");
 return "v86-0.5.476:"+hashes.join(":");
}
async function snapshotDigest(state){
 const hash=await crypto.subtle.digest("SHA-256",state);
 return Array.from(new Uint8Array(hash),n=>n.toString(16).padStart(2,"0")).join("");
}
async function snapshotHeader(state,key,identity){
 if(!state||!Number.isInteger(state.byteLength)||state.byteLength<1||state.byteLength>PORTABLE_LIMIT)throw Error(t("Portable snapshot exceeds 64 MiB or is empty","Το στιγμιότυπο υπερβαίνει τα 64 MiB ή είναι κενό"));
 return new TextEncoder().encode(JSON.stringify({format:SNAPSHOT_MAGIC,key,identity,bytes:state.byteLength,sha256:await snapshotDigest(state)})+"\n");
}
async function readPortableSnapshot(file,key,identity){
 if(file.size<2||file.size>PORTABLE_LIMIT+1024)throw Error("Invalid portable snapshot size");
 const prefix=new Uint8Array(await file.slice(0,1024).arrayBuffer()),end=prefix.indexOf(10);
 if(end<1)throw Error("Invalid snapshot header");
 const header=JSON.parse(new TextDecoder("utf-8",{fatal:true}).decode(prefix.subarray(0,end)));
 if(header.format!==SNAPSHOT_MAGIC||header.key!==key||header.identity!==identity||!Number.isInteger(header.bytes)||header.bytes<1||header.bytes>PORTABLE_LIMIT||file.size!==end+1+header.bytes||!(/^[a-f0-9]{64}$/.test(header.sha256)))throw Error(t("Incompatible or invalid snapshot; choose the original guest profile","Μη συμβατό ή άκυρο στιγμιότυπο. Επίλεξε το αρχικό προφίλ."));
 const state=await file.slice(end+1).arrayBuffer();
 if(await snapshotDigest(state)!==header.sha256)throw Error("Snapshot checksum mismatch");
 return state;
}
$("snapshot-export").textContent=t("Export saved snapshot (64 MiB max)","Εξαγωγή στιγμιοτύπου (έως 64 MiB)");
$("snapshot-import").textContent=t("Import saved snapshot","Εισαγωγή στιγμιοτύπου");
$("snapshot-export").onclick=()=>{if(vm||busy)return;if(!confirm(t("Exported snapshots may contain private guest data. Save only to a trusted location.","Τα στιγμιότυπα μπορεί να περιέχουν ιδιωτικά δεδομένα του guest. Αποθήκευσε μόνο σε ασφαλή θέση.")))return;busy=true;controls();console.log("DEDSEC_SNAPSHOT_EXPORT");};
let outgoing=null;
const exchangeLimit=8*1024*1024;
$("exchange-note").textContent=t("Terminal · Share one file up to 8 MiB. Enter its name under /mnt to save it to Android.","Τερματικό · Ένα αρχείο έως 8 MiB. Γράψε το όνομά του στο /mnt για αποθήκευση στο Android.");
$("guest-import").textContent=t("Send to /mnt","Αποστολή στο /mnt");
$("guest-export").textContent=t("Save to Android","Αποθήκευση στο Android");
function exchangePath(name){
 if(!name||name==="."||name===".."||name.length>96||/[\/\\\x00-\x1f\x7f]/.test(name))throw Error(t("Choose a filename without folders","Επίλεξε όνομα χωρίς φακέλους"));
 return "/"+name;
}
$("guest-import").onclick=()=>{if(vm&&ready&&!busy&&activeDistro==="buildroot")$("guest-file").click();};
$("guest-file").onchange=async()=>{
 const input=$("guest-file"),file=input.files[0];input.value="";
 if(!file||!vm||!ready||busy||activeDistro!=="buildroot")return;
 busy=true;controls();
 try{
  if(file.size>exchangeLimit)throw Error("8 MiB max");
  const path=exchangePath(file.name);
  const old=await vm.read_file(path).catch(()=>null);
  if(old)throw Error(t("File already exists in /mnt","Υπάρχει ήδη αρχείο στο /mnt"));
  const bytes=new Uint8Array(await file.arrayBuffer());
  if(bytes.length!==file.size)throw Error("File size changed");
  await vm.create_file(path,bytes);
  $("guest-name").value=file.name;status("/mnt"+path);
 }catch(e){status(String(e));}finally{busy=false;controls();await reconcileActivity();}
};
$("guest-export").onclick=async()=>{
 if(!vm||!ready||busy||activeDistro!=="buildroot")return;
 busy=true;controls();
 try{
  const path=exchangePath($("guest-name").value);
  const data=await vm.read_file(path);
  if(!data||!data.length||data.length>exchangeLimit)throw Error("1 B – 8 MiB");
  outgoing=new Uint8Array(data);
  console.log("DEDSEC_FILE_EXPORT:"+path.slice(1));
 }catch(e){outgoing=null;busy=false;controls();status(String(e));}
};
window.dedsecSnapshotCancelled=()=>{outgoing=null;busy=false;controls();status(t("Export cancelled","Η εξαγωγή ακυρώθηκε"));reconcileActivity();};
window.dedsecExportSnapshot=async token=>{
 try{
  if(!busy||!window.DedSecSnapshot||!!vm!==!!outgoing)throw Error("Export unavailable");
  const write=bytes=>{if(!window.DedSecSnapshot.write(token,btoa(String.fromCharCode.apply(null,bytes)),false))throw Error("Write failed");};
  let bytes=outgoing;
  if(!outgoing){
  const key=keyForSelection(),state=await getState(key),header=await snapshotHeader(state,key,await snapshotIdentity());
  write(header);bytes=new Uint8Array(state);
  }
  for(let offset=0;offset<bytes.length;offset+=32768){write(bytes.subarray(offset,offset+32768));if(offset%(32768*16)===0)await new Promise(resolve=>setTimeout(resolve,0));}
  if(!window.DedSecSnapshot.write(token,"",true))throw Error(t("Snapshot write or verification failed. Keep the original session.","Αποτυχία εγγραφής ή επαλήθευσης. Κράτησε την αρχική συνεδρία."));
  status(outgoing?t("File exported","Το αρχείο εξήχθη"):t("Portable snapshot exported","Το στιγμιότυπο εξήχθη"));
 }catch(e){if(window.DedSecSnapshot)window.DedSecSnapshot.abort(token);status(String(e));}finally{outgoing=null;busy=false;controls();await reconcileActivity();}
};
$("snapshot-import").onclick=()=>{if(!vm&&!busy)$("snapshot-file").click();};
$("snapshot-file").onchange=async()=>{
 const input=$("snapshot-file"),file=input.files[0];input.value="";if(!file||vm||busy)return;
 busy=true;controls();
 try{
  const key=keyForSelection(),state=await readPortableSnapshot(file,key,await snapshotIdentity());
  if(!confirm(t("Replace the saved session for this profile?","Αντικατάσταση αποθηκευμένης συνεδρίας για αυτό το προφίλ;")))return;
  await putState(state,key);
  try{localStorage.setItem("desktop-last-save",key);}catch(ignore){}
  status(t("Snapshot imported; use Restore session","Το στιγμιότυπο εισήχθη. Επίλεξε Επαναφορά."));
 }catch(e){status(String(e));}finally{busy=false;controls();}
};
let activityTransition=Promise.resolve();
function reconcileActivity(){
 activityTransition=activityTransition.catch(()=>{}).then(async()=>{
  if(!vm||!ready||busy)return;
  const token=generation,current=vm;
  if(activityHidden&&running){await current.stop();if(token!==generation)return;pausedByActivity=true;running=false;status(t("Paused in background","Παύση στο παρασκήνιο"));}
  if(!activityHidden&&pausedByActivity){await current.run();if(token!==generation)return;pausedByActivity=false;running=true;restartIdle();status(t("Linux running","Linux ενεργό"));}
  controls();
 }).catch(e=>status(String(e)));return activityTransition;
}
window.dedsecPause=()=>{activityHidden=true;clearTimeout(idleTimer);return reconcileActivity();};
window.dedsecResume=()=>{activityHidden=false;scheduleFit();return reconcileActivity();};
window.dedsecMemoryWarning=()=>{if(activityHidden){window.dedsecPause();return;}status(t("Android memory pressure · save your session when safe","Χαμηλή μνήμη Android · αποθήκευσε τη συνεδρία όταν είναι ασφαλές"));};
window.addEventListener("error",e=>status(t("VM error: ","Σφάλμα VM: ")+e.message));controls();
// Native Linux entry opens the offline graphical guest, never the terminal profile.
// A manual/configuration entry (including imported images) keeps the choices visible.
if(params.get("desktop")==="1")bootChoice("tinycore",true);
