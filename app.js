const key='aurelia-v1';
const wallpapers=[
  ['renaissance','Renaissance Light','Art • warm stone'],['dutch','Dutch Still Life','Art • botanical'],['woodblock','Japanese Woodblock','Art • wave study'],['deco','Art Deco Nocturne','Cinematic • gold'],['surreal','Surreal Garden','Art • dreamlike'],['mono','Monochrome Architecture','Minimal • graphite'],['minimal','Quiet Geometry','Minimal • sand'],['cinema','Twilight Boulevard','Cinematic • blue hour']
];
let state=JSON.parse(localStorage.getItem(key)||'null')||{tasks:[{id:1,title:'Plan photography walk',category:'Creative',time:'17:30',done:false},{id:2,title:'Review training module',category:'Work',time:'11:00',done:false},{id:3,title:'Evening gym',category:'Health',time:'19:30',done:false}],wallpaper:'renaissance',depth:true,clock24:false,filter:'all',wallFilter:'all',focus:1500,running:false};
const $=s=>document.querySelector(s); const $$=s=>[...document.querySelectorAll(s)];
function save(){localStorage.setItem(key,JSON.stringify(state))} function taskHTML(t,glance=false){return `<div class="${glance?'glance-task':'task-card'} ${t.done?'done':''}"><button class="check ${t.done?'done':''}" data-toggle="${t.id}" aria-label="Toggle ${t.title}">${t.done?'✓':''}</button><div class="task-meta"><h3>${t.title}</h3>${!glance?`<p>${t.category.toUpperCase()}${t.time?' · '+t.time:''}</p>`:''}</div>${!glance?`<button class="delete-task" data-delete="${t.id}" aria-label="Delete ${t.title}">×</button>`:''}</div>`}
function renderTasks(){let tasks=state.tasks.filter(t=>state.filter==='done'?t.done:state.filter==='today'?!t.done:true);$('#task-list').innerHTML=tasks.length?tasks.map(t=>taskHTML(t)).join(''):`<p class="legal-note">Nothing here yet. Leave room for what matters.</p>`;let today=state.tasks.filter(t=>!t.done).slice(0,3);$('#glance-task-list').innerHTML=today.length?today.map(t=>taskHTML(t,true)).join(''):'<p class="legal-note">Your day is clear.</p>';$('#progress').textContent=`${state.tasks.filter(t=>t.done).length} / ${state.tasks.length}`}
function renderWalls(){let fs={all:()=>true,art:w=>['renaissance','dutch','woodblock','surreal'].includes(w[0]),minimal:w=>['mono','minimal'].includes(w[0]),cinematic:w=>['deco','cinema'].includes(w[0])};$('#wallpaper-grid').innerHTML=wallpapers.filter(fs[state.wallFilter]).map(w=>`<button class="wall-card" data-wall="${w[0]}"><div class="wall-art wallpaper-${w[0]}"><div class="art-layer"></div></div><div class="wall-card-info"><h3>${w[1]}</h3><p>${w[2]} · DEPTH READY</p></div></button>`).join('')}
function applyWall(){let app=$('#app');app.className=`app wallpaper-${state.wallpaper}${state.depth?'':' depth-off'}`;$('#depth-toggle').checked=state.depth;$('#clock-toggle').checked=state.clock24}
function render(){applyWall();renderTasks();renderWalls()}function switchScreen(name){$$('.screen').forEach(x=>x.classList.toggle('active',x.dataset.screen===name));$$('.nav-item').forEach(x=>x.classList.toggle('active',x.dataset.nav===name))}
function tickClock(){let d=new Date();$('#time').textContent=d.toLocaleTimeString([], {hour:'2-digit',minute:'2-digit',hour12:!state.clock24});$('#date').textContent=d.toLocaleDateString([], {weekday:'long',day:'numeric',month:'long'});}
function tickFocus(){if(state.running&&state.focus>0){state.focus--;save()}let m=Math.floor(state.focus/60),s=state.focus%60;$('#focus-time').textContent=`${m}:${String(s).padStart(2,'0')}`;$('#focus-state').textContent=state.running?'IN SESSION':'READY';$('[data-action="toggle-focus"]').textContent=state.running?'Pause focus':'Begin focus'}
document.addEventListener('click', e => {
  const nav = e.target.closest('[data-nav]');
  if (nav) switchScreen(nav.dataset.nav);
  const toggle = e.target.closest('[data-toggle]');
  if (toggle) { const task = state.tasks.find(x => x.id == toggle.dataset.toggle); task.done = !task.done; save(); render(); }
  const del = e.target.closest('[data-delete]');
  if (del) { state.tasks = state.tasks.filter(x => x.id != del.dataset.delete); save(); render(); }
  if (e.target.closest('[data-action="open-add"]')) $('#task-dialog').showModal();
  if (e.target.closest('[data-action="toggle-depth"]')) { state.depth = !state.depth; save(); applyWall(); }
  if (e.target.closest('[data-action="toggle-focus"]')) { state.running = !state.running; save(); tickFocus(); }
  if (e.target.closest('[data-action="distraction-free"]')) $('#app').classList.toggle('distraction-free');
  if (e.target.closest('[data-action="close-onboarding"]')) $('#onboarding').classList.add('hidden');
  if (e.target.closest('[data-action="reset"]')) { localStorage.removeItem(key); location.reload(); }
  const filter = e.target.closest('[data-filter]');
  if (filter) { state.filter = filter.dataset.filter; save(); $$('[data-filter]').forEach(x => x.classList.toggle('selected', x === filter)); renderTasks(); }
  const wallFilter = e.target.closest('[data-wall-filter]');
  if (wallFilter) { state.wallFilter = wallFilter.dataset.wallFilter; $$('[data-wall-filter]').forEach(x => x.classList.toggle('selected', x === wallFilter)); renderWalls(); }
  const wall = e.target.closest('[data-wall]');
  if (wall) {
    const id = wall.dataset.wall, item = wallpapers.find(x => x[0] === id);
    $('#wallpaper-preview').innerHTML = `<div class="preview-art wallpaper-${id}"><div class="art-layer"></div></div>`;
    $('#wallpaper-info').innerHTML = `<p class="eyebrow">ORIGINAL COLLECTION</p><h2>${item[1]}</h2><p class="legal-note">${item[2]}. Original abstract composition, designed for a readable glance screen.</p>`;
    $('#use-wallpaper').dataset.use = id;
    $('#wallpaper-dialog').showModal();
  }
  const use = e.target.closest('#use-wallpaper');
  if (use) { state.wallpaper = use.dataset.use; save(); render(); switchScreen('today'); }
  const ambience = e.target.closest('[data-ambience]');
  if (ambience) $$('[data-ambience]').forEach(x => x.classList.toggle('selected', x === ambience));
});
$('#task-form').addEventListener('submit',e=>{e.preventDefault();let title=$('#task-title').value.trim();if(!title)return;state.tasks.unshift({id:Date.now(),title,category:$('#task-category').value,time:$('#task-time').value,done:false});save();render();e.target.reset();$('#task-dialog').close()});$('#depth-toggle').addEventListener('change',e=>{state.depth=e.target.checked;save();applyWall()});$('#clock-toggle').addEventListener('change',e=>{state.clock24=e.target.checked;save();tickClock()});
window.addEventListener('pointermove',e=>{if(!state.depth)return;let x=(e.clientX/innerWidth-.5)*9,y=(e.clientY/innerHeight-.5)*9;$('.art-layer').style.transform=`scale(1.06) translate(${x}px,${y}px)`;$('.foreground-arch').style.transform=`translate(${-x*1.8}px,${-y*1.8}px)`});
render();tickClock();tickFocus();setInterval(tickClock,1000);setInterval(tickFocus,1000);
if('serviceWorker'in navigator)navigator.serviceWorker.register('sw.js');
