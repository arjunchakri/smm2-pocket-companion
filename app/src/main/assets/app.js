const state={mode:"popular",difficulty:"e",searchType:"course",courses:[]};
const $=id=>document.getElementById(id);
let requestCounter=0;
const pending=new Map();
window.NativeBridge={resolve(id,raw){const done=pending.get(id);if(!done)return;pending.delete(id);try{done(JSON.parse(raw));}catch(e){done({ok:false,error:"Could not read API response."});}}};
function api(action,payload){return new Promise(resolve=>{const id=String(++requestCounter);pending.set(id,resolve);if(!window.Android){pending.delete(id);resolve({ok:false,error:"Android bridge unavailable."});return;}window.Android.request(action,JSON.stringify(payload||{}),id);});}
function el(tag,cls,txt){const node=document.createElement(tag);if(cls)node.className=cls;if(txt!==undefined)node.textContent=String(txt??"");return node;}
function prettyId(value){const id=String(value||"").replace(/[-_ ]/g,"");return id.length===9?id.match(/.{1,3}/g).join("-"):value;}
function status(txt){$("status").textContent=txt;}
function addStat(grid,label,value){const box=el("div","stat");box.append(el("small","",label),el("strong","",value??"—"));grid.append(box);}
const CACHE_PREFIX="smm2-pocket-feed-v1:";
const CACHE_FIELDS=["course_id","name","description","uploader","game_style_name","theme_name","difficulty_name","clear_rate_pretty","clears","attempts","likes","world_record_pretty"];
function cacheKey(mode,difficulty){return CACHE_PREFIX+mode+":"+difficulty;}
function saveFeedCache(mode,difficulty,courses,source="TGRCode"){try{const compact=courses.map(course=>{const item={};CACHE_FIELDS.forEach(key=>{if(course[key]!==undefined)item[key]=course[key];});return item;});localStorage.setItem(cacheKey(mode,difficulty),JSON.stringify({savedAt:Date.now(),courses:compact}));}catch(e){}saveCoursesToLibrary(courses,{source,feed:mode+":"+difficulty});}
function readFeedCache(mode,difficulty){try{const raw=localStorage.getItem(cacheKey(mode,difficulty));if(!raw)return null;const parsed=JSON.parse(raw);return Array.isArray(parsed.courses)?parsed:null;}catch(e){return null;}}
let libraryDbPromise;
function openLibrary(){
 if(libraryDbPromise)return libraryDbPromise;
 libraryDbPromise=new Promise((resolve,reject)=>{
  const request=indexedDB.open("smm2-pocket-library",1);
  request.onupgradeneeded=()=>{const db=request.result;if(!db.objectStoreNames.contains("courses"))db.createObjectStore("courses",{keyPath:"course_id"});if(!db.objectStoreNames.contains("meta"))db.createObjectStore("meta",{keyPath:"key"});};
  request.onsuccess=()=>resolve(request.result);request.onerror=()=>reject(request.error||new Error("Could not open local course library."));
 });
 return libraryDbPromise;
}
async function saveCoursesToLibrary(courses,details={}){
 if(!Array.isArray(courses)||!courses.length)return;
 try{
  const db=await openLibrary();const tx=db.transaction("courses","readwrite");const store=tx.objectStore("courses");const savedAt=Date.now();
  courses.forEach(course=>{if(!course||!course.course_id)return;const id=String(course.course_id).replace(/[-_ ]/g,"").toLowerCase();if(!id)return;store.put({...course,course_id:id,_savedAt:savedAt,_source:details.source||"Course World",_feed:details.feed||"search"});});
  await new Promise((resolve,reject)=>{tx.oncomplete=resolve;tx.onerror=()=>reject(tx.error);tx.onabort=()=>reject(tx.error||new Error("Library update failed."));});
  updateSavedCount();
 }catch(error){console.warn("Could not cache course in Saved:",error);}
}
async function getSavedCourses(){
 const db=await openLibrary();return await new Promise((resolve,reject)=>{const tx=db.transaction("courses","readonly");const req=tx.objectStore("courses").getAll();req.onsuccess=()=>resolve((req.result||[]).sort((a,b)=>(b._savedAt||0)-(a._savedAt||0)));req.onerror=()=>reject(req.error);});
}
async function updateSavedCount(){
 try{$("saved-count").textContent=String((await getSavedCourses()).length);}catch(e){$("saved-count").textContent="—";}
}
async function migrateLegacyFeedCaches(){
 try{
  const db=await openLibrary();const meta=await new Promise((resolve,reject)=>{const tx=db.transaction("meta","readonly");const req=tx.objectStore("meta").get("legacy-feed-cache-migrated");req.onsuccess=()=>resolve(req.result);req.onerror=()=>reject(req.error);});
  if(meta)return;
  const legacy=[];for(let i=0;i<localStorage.length;i++){const key=localStorage.key(i);if(!key||!key.startsWith(CACHE_PREFIX))continue;const parsed=readFeedCache(...key.slice(CACHE_PREFIX.length).split(":"));if(parsed&&Array.isArray(parsed.courses))legacy.push(...parsed.courses);}
  if(legacy.length)await saveCoursesToLibrary(legacy,{source:"Migrated offline cache",feed:"previously cached feed"});
  const tx=db.transaction("meta","readwrite");tx.objectStore("meta").put({key:"legacy-feed-cache-migrated",value:true});await new Promise((resolve,reject)=>{tx.oncomplete=resolve;tx.onerror=()=>reject(tx.error);});
 }catch(e){console.warn("Legacy cache migration failed:",e);}
}
async function showSavedCourses(){
 status("Opening your saved course library…");$("course-list").replaceChildren();
 try{await migrateLegacyFeedCaches();const courses=await getSavedCourses();renderCourses(courses);status(courses.length?courses.length+" locally cached courses · available offline":"No cached courses yet. Browse feeds or search for courses to add them here.");updateSavedCount();}
 catch(e){status("Could not open Saved library: "+(e.message||"storage unavailable"));}
}

function renderCourses(courses){state.courses=courses||[];$("course-list").replaceChildren();state.courses.forEach((course,index)=>{const card=el("button","course-card");const top=el("div","course-top");top.append(el("span","course-name",course.name||"Untitled course"),el("span","course-id",prettyId(course.course_id)));const meta=el("div","course-meta");meta.append(el("span","tag",course.game_style_name||"SMM2"),el("span","tag",course.theme_name||"Course"),el("span","tag",course._source||"Previously cached"),el("span","","by "+((course.uploader||{}).name||"Unknown maker")));card.append(top,meta);card.addEventListener("click",()=>showCourse(state.courses[index]));$("course-list").append(card);});}
async function loadCourses(){ $("detail").classList.add("hidden");if(state.mode==="saved"){await showSavedCourses();return;}status("Fetching courses from Course World…");$("course-list").replaceChildren();const mode=state.mode,difficulty=state.difficulty;const r=await api("listCourses",{mode,difficulty,count:20});if(!r.ok){const cached=readFeedCache(mode,difficulty);if(cached&&cached.courses.length){cached.courses.forEach(course=>{course._source=course._source||"Previously cached";});renderCourses(cached.courses);saveCoursesToLibrary(cached.courses,{source:"Previously cached",feed:mode+":"+difficulty});const when=new Date(cached.savedAt).toLocaleString();status("Course World unavailable. Showing "+state.courses.length+" saved courses · cached "+when+".");}else{status((r.error||"Could not load courses.")+" No offline copy is saved for this filter yet.");}return;}const courses=r.data.courses||[];const source=r.data.source||"TGRCode";courses.forEach(course=>{if(!course._source)course._source=source;});saveFeedCache(mode,difficulty,courses,source);renderCourses(courses);if(!courses.length){status("No courses returned for this filter.");return;}status(r.data.notice|| (state.courses.length+" courses · "+source+" · saved for offline browsing"));}
function showCourse(course){if(!course)return;const maker=course.uploader||{};const box=$("detail");box.replaceChildren(el("p","eyebrow","COURSE DETAILS"),el("h3","",course.name||"Untitled course"),el("p","",course.description||"No description provided."),el("p","course-id",prettyId(course.course_id)));const grid=el("div","detail-grid");[["Difficulty",course.difficulty_name],["Clear rate",course.clear_rate_pretty],["Clears",course.clears],["Attempts",course.attempts],["Likes",course.likes],["World record",course.world_record_pretty]].forEach(s=>addStat(grid,s[0],s[1]));const button=el("button","text-button","View maker · "+(maker.name||"Unknown"));button.addEventListener("click",()=>{state.searchType="maker";$("search-input").value=prettyId(maker.code||"");document.querySelectorAll(".segment").forEach(b=>b.classList.toggle("active",b.dataset.search==="maker"));$("search-input").placeholder="Enter maker ID";runSearch();});box.append(grid,button);box.classList.remove("hidden");box.scrollIntoView({behavior:"smooth",block:"start"});}
async function runSearch(){const value=$("search-input").value.trim();if(!value){status("Enter an ID to search.");return;} $("detail").classList.add("hidden");status("Searching…");const course=state.searchType==="course";const r=await api(course?"searchCourse":"searchMaker",course?{courseId:value}:{makerId:value});if(!r.ok){status(r.error||"Search failed. Course World search requires the server.");return;}if(course){status("Course found");if(r.data.course)saveCoursesToLibrary([r.data.course],{source:"TGRCode",feed:"course search"});showCourse(r.data.course);return;}const maker=r.data.maker||{};const box=$("detail");box.replaceChildren(el("p","eyebrow","MAKER PROFILE"),el("h3","",maker.name||"Maker"),el("p","course-id",prettyId(maker.code)+" · "+(maker.country||maker.region_name||"")));const grid=el("div","detail-grid");[["Maker points",maker.maker_points],["Uploaded courses",maker.uploaded_levels],["World records",maker.world_records],["First clears",maker.first_clears],["Likes",maker.likes],["Courses cleared",maker.courses_cleared]].forEach(s=>addStat(grid,s[0],s[1]));const button=el("button","text-button","View uploaded courses");button.addEventListener("click",()=>loadMakerCourses(maker.code));box.append(grid,button);box.classList.remove("hidden");status("Maker found");box.scrollIntoView({behavior:"smooth",block:"start"});}
async function loadMakerCourses(makerId){status("Loading maker courses…");const r=await api("makerCourses",{makerId});if(!r.ok){status(r.error||"Could not load maker courses.");return;}state.courses=r.data.courses||[];saveCoursesToLibrary(state.courses,{source:"TGRCode",feed:"maker uploads"});status(state.courses.length+" uploaded courses");$("course-list").replaceChildren();state.courses.forEach((course,index)=>{const card=el("button","course-card");const top=el("div","course-top");top.append(el("span","course-name",course.name||"Untitled course"),el("span","course-id",prettyId(course.course_id)));const meta=el("div","course-meta");meta.append(el("span","tag",course.difficulty_name||"Course"),el("span",""," "+(course.game_style_name||"")));card.append(top,meta);card.addEventListener("click",()=>showCourse(state.courses[index]));$("course-list").append(card);});document.querySelector(".browse").scrollIntoView({behavior:"smooth"});}
document.querySelectorAll(".segment").forEach(b=>b.addEventListener("click",()=>{state.searchType=b.dataset.search;document.querySelectorAll(".segment").forEach(x=>x.classList.toggle("active",x===b));$("search-input").placeholder=state.searchType==="course"?"Enter course ID":"Enter maker ID";$("search-hint").textContent=state.searchType==="course"?"Example: 000-000-000":"Example: ABC-DEF-GHI";}));
document.querySelectorAll(".difficulty-chip").forEach(b=>b.addEventListener("click",()=>{state.difficulty=b.dataset.difficulty;document.querySelectorAll(".difficulty-chip").forEach(x=>x.classList.toggle("active",x===b));loadCourses();}));
document.querySelectorAll(".feed-tab").forEach(b=>b.addEventListener("click",()=>{state.mode=b.dataset.mode;document.querySelectorAll(".feed-tab").forEach(x=>x.classList.toggle("active",x===b));document.querySelectorAll(".difficulty-chip").forEach(x=>x.hidden=state.mode==="new"||state.mode==="saved");loadCourses();}));
$("search-form").addEventListener("submit",e=>{e.preventDefault();runSearch();});$("refresh").addEventListener("click",loadCourses);$("about-button").addEventListener("click",()=>{$("about").classList.remove("hidden");$("about").scrollIntoView({behavior:"smooth"});});$("close-about").addEventListener("click",()=> $("about").classList.add("hidden"));loadCourses();

function updateSaveStatus(){try{const s=JSON.parse(Android.saveStatus());$("save-status").textContent=s.selected?"Eden folder permission saved.":"No folder selected yet.";}catch(e){$("save-status").textContent="Save-folder access is available on Android.";}}
window.onSaveFolderSelected=function(ok){$("save-status").textContent=ok?"Folder permission saved. Scan to look for SMM2 save data.":"Folder selection cancelled.";};
window.onSaveFolderError=function(message){$("save-status").textContent=message;};
$("choose-save-folder").addEventListener("click",()=>Android.chooseSaveFolder());
$("scan-saves").addEventListener("click",()=>{try{const r=JSON.parse(Android.scanSaves());$("save-results").replaceChildren();$("save-status").textContent=r.message||r.error||"Scan complete.";if(r.ok&&r.saveFolders){r.saveFolders.forEach(folder=>{const line=el("p","",folder.path+" · "+folder.courseFiles+" course/thumbnail files");$("save-results").append(line);});if(!r.saveFolders.length&&r.scanLimitReached)$("save-results").textContent="Search limit reached. Choose a more specific Eden folder.";}}catch(e){$("save-status").textContent="Could not scan this folder."; }});
updateSaveStatus();

const savePending=new Map();
window.SaveBridge={resolve(id,raw){const done=savePending.get(id);if(!done)return;savePending.delete(id);try{done(JSON.parse(raw));}catch(e){done({ok:false,error:"Could not parse save operation result."});}}};
let saveRequest=0;
function saveCall(method,...args){return new Promise(resolve=>{const id=String(++saveRequest);savePending.set(id,resolve);try{Android[method](...args,id);}catch(e){savePending.delete(id);resolve({ok:false,error:e.message||"Android save operation unavailable."});}});}
function renderSlots(slots){const root=$("slot-list");root.replaceChildren();if(!slots)return;const occupied=slots.filter(x=>x.hasCourse);root.append(el("p","hint",occupied.length+" occupied course slots · "+(120-occupied.filter(x=>x.slot<120).length)+" empty My Courses slots"));const grid=el("div","slot-grid");slots.forEach(item=>{const cell=el("div",item.hasCourse?"slot occupied":"slot empty",String(item.slot));cell.title=item.category+" · "+(item.hasCourse?"Course data present":"Empty")+(item.hasThumbnail?" · thumbnail present":"");grid.append(cell);});root.append(grid);}
$("scan-saves").addEventListener("click",()=>{try{const r=JSON.parse(Android.scanSaves());if(r.ok)renderSlots(r.slots);}catch(e){}});
$("inject-course").addEventListener("click",async()=>{const code=$("inject-course-id").value.trim();const slot=Number($("inject-slot").value);if(!code||!Number.isInteger(slot)||slot<0||slot>179){$("save-status").textContent="Enter a valid course ID and slot from 0 to 179.";return;}if(!confirm("Install this course into slot "+slot+"? Existing course data in that slot will be backed up first."))return;$("save-status").textContent="Downloading course and preparing a backup… Keep Eden closed.";$("inject-course").disabled=true;const id=String(++saveRequest);const result=await new Promise(resolve=>{savePending.set(id,resolve);Android.downloadAndInjectCourse(code,slot,id);});$("inject-course").disabled=false;$("save-status").textContent=result.message||result.error||"Operation finished.";if(result.ok){const scan=JSON.parse(Android.scanSaves());if(scan.ok)renderSlots(scan.slots);loadBackups();}});
async function loadBackups(){try{const r=JSON.parse(Android.listBackups());const items=r.backups||[];$("backup-status").textContent=items.length?items.length+" backup(s) stored on this device":"No backups yet";}catch(e){$("backup-status").textContent="Backup list unavailable.";}}
$("restore-backup").addEventListener("click",async()=>{if(!confirm("Restore the most recent app backup? Matching course files in the current save folder will be overwritten."))return;$("backup-status").textContent="Restoring…";const result=await saveCall("restoreLatestBackup");$("backup-status").textContent=result.message||result.error||"Restore finished.";if(result.ok){const scan=JSON.parse(Android.scanSaves());if(scan.ok)renderSlots(scan.slots);}});
loadBackups();
