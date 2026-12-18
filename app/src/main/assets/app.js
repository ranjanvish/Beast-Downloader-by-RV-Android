"use strict";
const $=id=>document.getElementById(id);let sequence=0;const pending=new Map();let items=[],settings={},revision=-1,editing=null,history=false,limit=60,page='home',batchMode=false;
function rpc(action,body={}){if(action==="preview")body.theme=document.documentElement.dataset.theme;return new Promise((resolve,reject)=>{if(JSON.stringify(body).length>64000){reject(Error('Paste a smaller batch'));return}const request=++sequence;const timer=setTimeout(()=>{pending.delete(request);reject(Error('Operation timed out. Check the queue before retrying.'))},180000);pending.set(request,{resolve,reject,timer});Beast.postMessage(JSON.stringify({request,action,body}));})}
Beast.onmessage=event=>{const value=JSON.parse(event.data);const task=pending.get(value.request);if(!task)return;pending.delete(value.request);clearTimeout(task.timer);value.ok?task.resolve(value.data):task.reject(Error(value.error));};
let toastTimer;function toast(message){$('toast').textContent=message;$('toast').classList.add('show');clearTimeout(toastTimer);toastTimer=setTimeout(()=>$('toast').classList.remove('show'),5000)}
function el(tag,cls,text){const e=document.createElement(tag);if(cls)e.className=cls;if(text!==undefined)e.textContent=text;return e}
function button(text,cls,run){const b=el('button',cls,text);b.type='button';b.onclick=async()=>{b.disabled=true;try{await run();await refresh()}catch(e){toast(e.message)}finally{b.disabled=false}};return b}
let refreshing=false;
async function refresh(){if(refreshing)return;refreshing=true;try{const snapshot=await rpc('snapshot',{revision});if(snapshot.shared){$('links').value=snapshot.shared;showPage('home');toast('Shared link added. Tap Continue to inspect it.')}settings=snapshot.settings;settings.hasCookies=snapshot.hasCookies;if($('settings').open)$('cookieStatus').textContent=settings.hasCookies?'Cookies imported on this device':'No cookies imported';if(snapshot.items && snapshot.revision>revision){revision=snapshot.revision;items=snapshot.items;render()}}catch(e){toast(e.message)}finally{refreshing=false}}
window.nativeEvent=value=>{if(value.event==='share'){$('links').value=value.text;showPage('home');toast('Tap Continue when ready.')}else refresh()};
function size(n){if(!n)return 'Size varies';const u=['B','KB','MB','GB'];let i=0;while(n>=1024&&i<3){n/=1024;i++}return n.toFixed(i?1:0)+' '+u[i]}
function duration(n){if(!n)return '0:00';return Math.floor(n/60)+':'+String(Math.floor(n%60)).padStart(2,'0')}


const thumbCache=new Map(),thumbQueue=[];let thumbnailBusy=false;
const thumbObserver=new IntersectionObserver(entries=>{for(const entry of entries)if(entry.isIntersecting){thumbObserver.unobserve(entry.target);thumbQueue.push(entry.target);drainThumbnails()}},{rootMargin:'100px'});
function attachThumbnail(node,row){if(!row.info?.thumbnail)return;node.dataset.thumbId=row.id;node.dataset.thumbKey=row.id+':'+(row.info.fetchedAt||row.info.thumbnail);const cached=thumbCache.get(node.dataset.thumbKey);if(cached)paintThumbnail(node,cached);else thumbObserver.observe(node)}
function paintThumbnail(node,data){const img=el('img');img.src=data;img.alt='';node.prepend(img);node.classList.add('with-thumbnail')}
async function drainThumbnails(){if(thumbnailBusy)return;thumbnailBusy=true;try{while(thumbQueue.length){const node=thumbQueue.shift();if(!node.isConnected)continue;try{const key=node.dataset.thumbKey;let data=thumbCache.get(key);if(!data){data=await rpc('thumbnail',{id:node.dataset.thumbId});if(typeof data!=='string'||!data.startsWith('data:image/jpeg;base64,'))continue;if(thumbCache.size>=60)thumbCache.delete(thumbCache.keys().next().value);thumbCache.set(key,data)}if(node.isConnected)paintThumbnail(node,data)}catch{}}}finally{thumbnailBusy=false}}
let recentSignature='';function renderRecent(){const rows=items.filter(r=>r.status==='completed').slice(-4).reverse();const signature=JSON.stringify(rows.map(r=>[r.id,r.title,r.files]));if(signature===recentSignature)return;recentSignature=signature;$('recentItems').replaceChildren();$('recentEmpty').hidden=rows.length>0;for(const row of rows){const card=el('article','recent-card');const icon=el('div','media-icon',row.options.output==='audio'?'♫':'▶');attachThumbnail(icon,row);const text=el('div','card-title');text.append(el('h3','',row.title),el('span','complete-label','✓ Completed'));card.append(icon,text,button('Open','secondary',()=>rpc('open',{id:row.id})));$('recentItems').append(card)}}

const cards = new Map();
const busyStatuses = new Set(['queued','downloading','fetching']);
function visibleItems() {
 const query = $('search').value.toLowerCase();
 const result=items.filter(row => (!$('mediaType').value||row.options.output===$('mediaType').value) && (history ? row.status === 'completed' : row.status !== 'completed') &&
  ($('filter').value === 'all' || row.status === $('filter').value) &&
  (row.title+' '+row.url).toLowerCase().includes(query));
 const saved=r=>(r.files||[]).reduce((a,f)=>a+f.bytes,0);
 switch($('order').value){
 case 'title':return result.sort((a,b)=>a.title.localeCompare(b.title));
 case 'length':return result.sort((a,b)=>(b.info?.duration||0)-(a.info?.duration||0));
 case 'size':return result.sort((a,b)=>saved(b)-saved(a));
 case 'recent':return result.reverse().sort((a,b)=>(b.completedAt||0)-(a.completedAt||0));
 default:return result;
 }
}
function selectable() { return visibleItems().filter(row=>row.selected && row.info && !busyStatuses.has(row.status)); }
function renderCard(row) {
 const card=el('article','card new-card');
 const head=el('div','card-head');
 const icon=button(row.options.output==='audio'?'♫':row.options.output==='image'?'▧':'▶','media-icon',()=>rpc('preview',{id:row.id}));
 icon.disabled=!row.info || busyStatuses.has(row.status);
 attachThumbnail(icon,row);
 icon.setAttribute('aria-label','Preview '+row.title);
 const title=el('div','card-title');
 let host=row.url;
 try {host=new URL(row.url).hostname.replace(/^www\./,'')}catch{}
 title.append(el('h3','',row.title),el('span','source',host),el('span','badge '+row.status,row.status.toUpperCase()));
 const check=el('input');check.type='checkbox';check.checked=row.selected;
 check.setAttribute('aria-label','Select '+row.title);
 check.onchange=()=>rpc('select',{id:row.id,selected:check.checked}).then(refresh).catch(error=>toast(error.message));
 head.append(icon,title,check);card.append(head);
 if(row.info) {
  const meta=el('div','meta');
  meta.append(el('span','',row.options.output.toUpperCase()),el('span','',duration(row.info.duration)));
  if(row.options.start || row.options.end)meta.append(el('span','',duration(row.options.start||0)+' → '+duration(row.options.end||row.info.duration)));
  if(row.files)meta.append(el('span','',size(row.files.reduce((sum,file)=>sum+file.bytes,0))));
  if(row.fullCount||row.clipCount)meta.append(el('span','', (row.fullCount||0)+' full · '+(row.clipCount||0)+' clips'));
  if(row.options.targetMode)meta.append(el('span','',row.options.targetValue+' '+({mb:'MB target',width:'px wide',height:'px high',rate:row.options.output==='audio'?'kbps':'Mbps'})[row.options.targetMode]));
  card.append(meta);
 }
 if(['downloading','queued','fetching'].includes(row.status)) {
  const progress=el('progress');progress.max=100;
  if(row.status==='downloading')progress.value=row.progress||0;
  const detail=el('div','detail',row.detail||'Preparing…');
  detail.setAttribute('role','status');card.append(progress,detail);
 }
 if(row.error)card.append(el('p','error',/confirm you.re not a bot/i.test(row.error)?'This site requires sign-in. Import your cookies in Settings, then refresh the link.':row.error));
 const actions=el('div','card-actions');
 if(busyStatuses.has(row.status)) {
  actions.append(button('Pause','secondary',()=>rpc('pause',{id:row.id})),button('Cancel','secondary',()=>rpc('cancel',{id:row.id})));
 } else {
  if(row.info) {
   actions.append(button('Choose','secondary',()=>choose(row.id)),button(row.status==='completed'?'Open file':row.status==='paused'?'Resume ↓':'Download ↓','primary',()=>rpc(row.status==='completed'?'open':'start',{id:row.id})));
  } else actions.append(button('Fetch again','primary',()=>fetchOne(row.id)));
  const more=el('details','card-more');more.append(el('summary','','More actions'));
  const extras=el('div','card-actions');
  if(row.info) {
   extras.append(button('All file options','secondary',()=>openEditor(row.id)));
   extras.append(button('Refresh','secondary',()=>fetchOne(row.id)));
   if(row.options.output!=='image')extras.append(button('Create clips','secondary',()=>{editing=row.id;$('clipRanges').value='';$('clips').showModal()}));
  }
  if(row.status==='completed')extras.append(button('Share','secondary',()=>rpc('share',{id:row.id})),button('Download again','secondary',()=>rpc('start',{id:row.id})));
  extras.append(button('Save folder','secondary',()=>rpc('folder',{id:row.id})),button('Copy link','secondary',()=>rpc('copy',{text:row.url})),button('Relink','secondary',()=>{editing=row.id;$('replacement').value=row.url;$('relinkDialog').showModal()}),button('Remove','secondary',async()=>{if(confirm('Remove this item from the queue?'))await rpc('remove',{id:row.id})}));
  more.append(extras);card.append(actions,more);return card;
 }
 card.append(actions);return card;
}
function render() {
 document.body.classList.toggle('batch-select',batchMode);
 document.body.classList.toggle('has-items',items.length>0);
 const shown=visibleItems().slice(0,limit);
 const visibleIds=new Set(shown.map(row=>row.id));
 for(const [id,entry] of cards)if(!visibleIds.has(id)){entry.node.remove();cards.delete(id)}
 shown.forEach((row,index)=>{
  // Progress updates preserve focus, open menus and touch targets.
  const signature=JSON.stringify([row.title,row.url,row.status,row.selected,row.options,row.error,row.files,!!row.info,row.info?.fetchedAt]);
  let entry=cards.get(row.id);
  if(!entry || entry.signature!==signature) {
   const node=renderCard(row);
   if(entry){const expanded=entry.node.querySelector('details')?.open;entry.node.replaceWith(node);if(expanded&&node.querySelector('details'))node.querySelector('details').open=true}
   entry={node,signature};cards.set(row.id,entry);
  }
  const current=$('items').children[index];
  if(current!==entry.node)$('items').insertBefore(entry.node,current||null);
  if(row.status==='downloading')entry.node.querySelector('progress').value=row.progress||0;
  const detail=entry.node.querySelector('.detail');
  if(detail)detail.textContent=row.detail||(row.status==='queued'?'Waiting for a download slot…':'Fetching media…');
 });
 const selected=selectable().length;
 $('globalActions').hidden=history;
 $('pauseQueue').disabled=!items.some(r=>busyStatuses.has(r.status));
 $('resumeQueue').disabled=!items.some(r=>r.status==='paused');
 $('retryFailures').hidden=!items.some(r=>r.status==='failed');
 $('batchFolder').disabled=!selected;
 $('selectAll').textContent=shown.length&&visibleItems().every(r=>r.selected)?'Deselect all':'Select all';
 $('selectedCount').textContent=selected;$('selectionBar').hidden=selected===0 || page!=='downloads' || history || !batchMode;
 $('downloadSelected').disabled=!selected;
 $('counts').textContent=items.length+' items · '+items.filter(row=>row.status==='downloading').length+' active';
 $('empty').hidden=shown.length>0;
 $('more').hidden=visibleItems().length<=limit;
 $('bulkOptions').disabled=!selected;renderRecent();
}
$('relinkForm').onsubmit=async event=>{
 event.preventDefault();
 const id=editing;
 try{await rpc('relink',{id,url:$('replacement').value.trim()});$('relinkDialog').close();await fetchOne(id);await refresh()}catch(e){toast(e.message)}
};
async function fetchOne(id){const promise=rpc('fetch',{id});setTimeout(refresh,150);await promise;if(settings.autoDownload)await rpc('start',{id})}
async function addLinks(){const text=$('links').value.trim();if(!text){toast('Paste a public HTTPS link first');return}const parsed=parseClipPaste(text);
 if(parsed.invalid.length)throw Error('Check pasted text: '+parsed.invalid[0]);
 const entries=parsed.entries.map(({url,hint={}})=>{if(hint.review)throw Error('Check clip timing: '+hint.review);return {url,start:hint.start||0,end:hint.end||0,last:hint.last||0}});
 const ids=await rpc('add',{entries});$('links').value='';$('search').value='';$('mediaType').value='';batchMode=entries.length>1;$('manageSelection').textContent=batchMode?'Done':'Select';setHistory(false);await refresh();if(!ids.length){const entry=entries[0];const existing=entries.length===1?items.find(r=>r.url===entry.url&&r.options.start===entry.start&&r.options.end===entry.end&&r.status!=='completed'):null;if(existing?.info&&!busyStatuses.has(existing.status))await choose(existing.id);else toast('These links are already in Downloads');return}toast('Fetching '+ids.length+' items…');const succeeded=[];for(let i=0;i<ids.length;i+=2)await Promise.all(ids.slice(i,i+2).map(async id=>{try{await fetchOne(id);succeeded.push(id)}catch(e){toast(e.message)}}));await refresh();if(entries.length===1&&ids.length===1&&succeeded.length===1&&!settings.autoDownload)await choose(ids[0])}
$('fetch').onclick=async()=>{const b=$('fetch');b.disabled=true;try{await addLinks()}catch(e){toast(e.message)}finally{b.disabled=false}};
$('paste').onclick=()=>rpc('clipboard').then(text=>{$('links').value=text||'';if(!text)toast('Clipboard is empty')}).catch(e=>toast(e.message));
$('playlist').onclick=async()=>{const url=$('links').value.trim();if(!url||/\s/.test(url)){toast('Paste one playlist link');return}const b=$('playlist');b.disabled=true;try{toast('Reading up to 100 playlist entries…');const ids=await rpc('playlist',{url});$('links').value='';setHistory(false);await refresh();for(let i=0;i<ids.length;i+=2)await Promise.all(ids.slice(i,i+2).map(id=>fetchOne(id).catch(e=>toast(e.message))));toast(ids.length+' items added');await refresh()}catch(e){toast(e.message)}finally{b.disabled=false}};
$('downloadSelected').onclick=async()=>{try{for(const r of selectable())await rpc('start',{id:r.id});toast('Downloads queued');await refresh()}catch(e){toast(e.message)}};
$('selectAll').onclick=async()=>{const visible=visibleItems();const selected=!visible.every(r=>r.selected);for(const r of visible)await rpc('select',{id:r.id,selected});await refresh()};
$('search').oninput=render;$('filter').onchange=render;$('more').onclick=()=>{limit+=60;render()};
function showPage(next){page=next;$('homePage').hidden=next!=='home';$('downloadsPage').hidden=next!=='downloads';for(const [id,name] of [['homeTab','home'],['queueTab','downloads']]){$(id).classList.toggle('active',next===name);if(next===name)$(id).setAttribute('aria-current','page');else $(id).removeAttribute('aria-current')}render();window.scrollTo(0,0)}
function setHistory(value){history=value;$('filter').value='all';limit=60;for(const [id,selected] of [['activeTab',!value],['historyTab',value]]){$(id).classList.toggle('active',selected);$(id).setAttribute('aria-pressed',selected)}showPage('downloads')}
$('historyTab').onclick=()=>setHistory(true);$('activeTab').onclick=()=>setHistory(false);$('queueTab').onclick=()=>showPage('downloads');$('homeTab').onclick=()=>showPage('home');$('addNew').onclick=()=>{showPage('home');$('links').focus()};$('viewAll').onclick=()=>setHistory(true);
$('multipleLinks').onclick=()=>{const open=$('bulkComposer').hidden;$('bulkComposer').hidden=!open;$('links').rows=open?5:1;$('multipleLinks').textContent=open?'Use a single link':'Paste multiple links';$('multipleLinks').setAttribute('aria-expanded',open);$('links').focus()};
async function choose(id){showPage('downloads');await rpc('preview',{id})}
function field(label,key,type,values,value){const wrap=el('div','field');const l=el('label','',label);l.htmlFor='field-'+key;wrap.append(l);let input;if(type==='select'){input=el('select');for(const v of values){const o=el('option','',Array.isArray(v)?v[1]:v);o.value=Array.isArray(v)?v[0]:v;input.append(o)}}else {input=el('input');input.type=type;if(type==='number'){input.min=0;input.step='.01'}}input.id='field-'+key;input.name=key;if(type==='checkbox')input.checked=value;else input.value=value;wrap.append(input);$('fields').append(wrap)}
function openEditor(id){const r=items.find(r=>r.id===id);editing=id;$('fields').replaceChildren();$('editTitle').textContent=r.title;const o=r.options;const formats=r.info.formats||[];field('Save as','output','select',['video','audio','image'],o.output);field('Video resolution','videoFormat','select',[['','Automatic best'],...formats.filter(f=>f.vcodec&&f.vcodec!=='none').map(f=>[f.format_id,(f.width||'?')+' × '+(f.height||'?')+' · '+f.ext+' · '+size(f.filesize||f.filesize_approx)])],o.videoFormat);field('Audio language / track','audioTrack','select',[['','Automatic best'],...formats.filter(f=>f.acodec&&f.acodec!=='none').map(f=>[f.format_id,(f.language||'Source')+' · '+(f.abr?Math.round(f.abr)+' kbps · ':'')+f.ext])],o.audioTrack);field('Video container','container','select',['auto','mp4','mkv','webm'],o.container);field('Audio output','audioOutput','select',['original','mp3','m4a','opus','wav','flac','ogg'],o.audioOutput);field('Audio bitrate','bitrate','select',[[0,'Best'],...[64,80,96,112,128,160,192,224,256,320].map(n=>[n,n+' kbps'])],o.bitrate);field('Image / thumbnail size','imageUrl','select',[['','Source image'],...(r.info.thumbnails||[]).filter(f=>f.url&&f.url.startsWith('https://')).map(f=>[f.url,(f.width||'?')+' × '+(f.height||'?')])],o.imageUrl||'');field('Image format','imageOutput','select',['original','jpg','png','webp'],o.imageOutput);field('Start (seconds)','start','number',null,o.start);field('End (0 = full length)','end','number',null,o.end);field('Accurate clip cuts (slower)','accurate','checkbox',null,o.accurate);field('Save thumbnail alongside media','thumbnail','checkbox',null,o.thumbnail);field('Save available subtitles','subtitles','checkbox',null,o.subtitles);field('Subtitle language, e.g. en,hi','subtitleLanguage','text',null,o.subtitleLanguage);
 field('File name (blank uses title)','filename','text',null,o.filename||'');
 field('Automatic captions','autoSubtitles','checkbox',null,o.autoSubtitles);
 field('Embed subtitles in video','embedSubs','checkbox',null,o.embedSubs);
 field('Embed source metadata','embedMetadata','checkbox',null,o.embedMetadata);
 const groups=[['Media',['output','filename']],['Video & audio',['videoFormat','audioTrack','container','audioOutput','bitrate']],['Clip range',['start','end','accurate']],['Images & captions',['imageUrl','imageOutput','thumbnail','subtitles','subtitleLanguage','autoSubtitles','embedSubs','embedMetadata']]];
 for(const [name,keys] of groups){
  const section=el('details','field-section');section.open=name==='Media'||name==='Video & audio';
  section.append(el('summary','',name));const fields=el('div','section-fields');
  for(const key of keys){const input=$('field-'+key);fields.append(input.parentElement)}
  section.append(fields);$('fields').append(section);
 }
 const updateMediaFields=()=>{
  const output=$('field-output').value;
  for(const key of ['videoFormat','container'])$('field-'+key).parentElement.hidden=output!=='video';
  for(const key of ['audioOutput','bitrate'])$('field-'+key).parentElement.hidden=output!=='audio';
  $('field-audioTrack').parentElement.hidden=output==='image';
 };
 $('field-output').onchange=updateMediaFields;updateMediaFields();
 $('editor').showModal()
}
async function saveEditor(){const patch={};for(const input of $('fields').querySelectorAll('input,select'))patch[input.name]=input.type==='checkbox'?input.checked:['bitrate','start','end'].includes(input.name)?Number(input.value):input.value;await rpc('patch',{id:editing,patch});await refresh()}
$('editForm').onsubmit=async e=>{e.preventDefault();try{await saveEditor();$('editor').close();toast('Settings saved')}catch(e){toast(e.message)}};
$('editPreview').onclick=async()=>{try{await saveEditor();await rpc('preview',{id:editing});$('editor').close()}catch(e){toast(e.message)}};
for(const b of document.querySelectorAll('.close'))b.onclick=()=>b.closest('dialog').close();
async function showFeeds(){
 const panel=$('feeds');panel.replaceChildren();
 for(const url of Object.keys(settings.subscriptions||{})){
  const row=el('div','setting');row.append(el('p','source',url));
  row.append(button('Check for new items','secondary',async()=>{
   const ids=await rpc('checkFeed',{url});
   toast(ids.length+' new items');for(const id of ids)await fetchOne(id).catch(e=>toast(e.message));
  }),button('Unsubscribe','secondary',async()=>{await rpc('unsubscribe',{url});await refresh();showFeeds()}));
  panel.append(row);
 }
}
$('followFeed').onclick=async()=>{try{await rpc('subscribe',{url:$('feedUrl').value.trim()});$('feedUrl').value='';await refresh();showFeeds()}catch(e){toast(e.message)}};
$('settingsTab').onclick=()=>{$('cookieStatus').textContent=settings.hasCookies?'Cookies imported on this device':'No cookies imported';$('checkSubscriptions').checked=!!settings.checkSubscriptions;$('autoDownload').checked=!!settings.autoDownload;$('speedLimit').value=settings.speedLimit||0;$('wifi').checked=!!settings.wifiOnly;$('editorCompatible').checked=!!settings.editorCompatible;$('concurrency').value=settings.concurrency||2;$('folderLabel').textContent=settings.folder?'Your chosen Android folder':'Downloads / Beast Downloader by RV';$('settings').showModal()};$('chooseFolder').onclick=()=>rpc('folder').catch(e=>toast(e.message));$('saveSettings').onclick=async()=>{try{await rpc('settings',{wifiOnly:$('wifi').checked,editorCompatible:$('editorCompatible').checked,concurrency:Number($('concurrency').value),autoDownload:$('autoDownload').checked,speedLimit:Number($('speedLimit').value),checkSubscriptions:$('checkSubscriptions').checked});$('settings').close();toast('Preferences saved');await refresh()}catch(e){toast(e.message)}};
$('headerSettings').onclick=()=>$('settingsTab').click();
let theme=localStorage.getItem('theme')||(matchMedia('(prefers-color-scheme:dark)').matches?'dark':'light');document.documentElement.dataset.theme=theme;$('theme').onclick=()=>{theme=theme==='dark'?'light':'dark';localStorage.setItem('theme',theme);document.documentElement.dataset.theme=theme};
refresh();setInterval(()=>{if(!document.hidden)refresh()},1500);

$('subscriptionsTab').onclick=()=>{showFeeds();$('following').showModal()};
$('importText').onclick=()=>rpc('importText').catch(error=>toast(error.message));
$('bulkOptions').onclick=()=>{$('batchForm').reset();$('batch').showModal()};
async function batchAction(action,filter) {
 const ids=visibleItems().filter(row=>row.selected&&filter(row)).map(row=>row.id);
 let done=0,errors=[];
 for(const id of ids)try{await rpc(action,{id});done++}catch(error){errors.push(error.message)}
 await refresh();toast(done+' items updated'+(errors.length?' · '+errors[0]:''));
}
$('pauseSelected').onclick=()=>batchAction('pause',row=>busyStatuses.has(row.status));
$('cancelSelected').onclick=()=>batchAction('cancel',row=>busyStatuses.has(row.status)||row.status==='paused');
$('retrySelected').onclick=async()=>{
 for(const row of visibleItems().filter(row=>row.selected&&['pending','failed','paused','cancelled'].includes(row.status))) {
  try{if(row.info)await rpc('start',{id:row.id});else await fetchOne(row.id)}catch(error){toast(error.message)}
 }
 await refresh();
};
$('clearFinished').onclick=async()=>{if(confirm('Remove completed and cancelled items from the queue?')){try{await rpc('clearFinished');await refresh()}catch(error){toast(error.message)}}};
$('batchForm').onsubmit=async event=>{
 event.preventDefault();const patch={};
 for(const [id,key] of [['batchOutput','output'],['batchContainer','container'],['batchAudio','audioOutput'],['batchImage','imageOutput']])if($(id).value)patch[key]=$(id).value;
 for(const [id,key] of [['batchWidth','imageEdge'],['batchRate','bitrate']])if($(id).value!=='')patch[key]=Number($(id).value);
 if($('batchLanguage').value)patch.audioLanguage=$('batchLanguage').value.trim();
 if($('batchSubs').value){patch.subtitles=true;patch.subtitleLanguage=$('batchSubs').value.trim()}
 if($('batchPrecision').value)patch.accurate=$('batchPrecision').value==='yes';
 if($('batchThumb').value){patch.thumbnail=$('batchThumb').value!=='off';if(patch.thumbnail)patch.thumbFormat=$('batchThumb').value}
 try{const result=await rpc('bulkPatch',{ids:selectable().map(row=>row.id),patch,height:Number($('batchHeight').value)});$('batch').close();await refresh();toast(result+' items updated')}catch(error){toast(error.message)}
};
$('clipsForm').onsubmit=async event=>{
 event.preventDefault();const row=items.find(item=>item.id===editing);
 const parsed=parseClipPaste(row.url+' '+$('clipRanges').value.replace(/\n/g,', '));
 const ranges=parsed.entries.map(entry=>entry.hint);
 if(!ranges.length||ranges.some(hint=>!hint||hint.review||hint.end===undefined)){toast('Use a start and end for every clip');return}
 try{const count=await rpc('createClips',{id:editing,ranges});$('clips').close();await refresh();toast(count+' clips added')}catch(error){toast(error.message)}
};
for(const dialog of document.querySelectorAll('dialog'))dialog.addEventListener('click',event=>{if(event.target===dialog){const bounds=dialog.getBoundingClientRect();if(event.clientY<bounds.top||event.clientX<bounds.left||event.clientX>bounds.right)dialog.close()}});

$('importCookies').onclick=()=>rpc('importCookies').catch(error=>toast(error.message));
$('clearCookies').onclick=async()=>{try{await rpc('clearCookies');await refresh();$('cookieStatus').textContent='No cookies imported'}catch(error){toast(error.message)}};

$('scanImages').onclick=async()=>{
 const url=$('links').value.trim();
 if(!url||/\s/.test(url)){toast('Paste one webpage link first');return}
 $('scanImages').disabled=true;
 try{
  const images=await rpc('scanImages',{url});
  $('imageChoices').replaceChildren();
  for(const url of images){
   const label=el('label','image-choice');
   const input=el('input');input.type='checkbox';input.checked=true;input.value=url;
   label.append(input,el('span','source',url));$('imageChoices').append(label);
  }
  if(!images.length){toast('No image links found in this page');return}
  $('images').showModal();
 }catch(error){toast(error.message)}finally{$('scanImages').disabled=false}
};
$('addImages').onclick=async()=>{
 const urls=[...$('imageChoices').querySelectorAll('input:checked')].map(input=>input.value);
 if(!urls.length){toast('Select an image first');return}
 try{await rpc('addImages',{urls});$('images').close();setHistory(false);await refresh()}catch(error){toast(error.message)}
};
$('manageSelection').onclick=()=>{batchMode=!batchMode;$('manageSelection').textContent=batchMode?'Done':'Select';if(batchMode)document.querySelector('.manage').open=true;render()};
window.onAndroidBack=()=>{const dialogs=[...document.querySelectorAll('dialog[open]')];if(dialogs.length){dialogs.at(-1).close();return true}if(page!=='home'){showPage('home');return true}return false};

appUpdates
 document.getElementById('appUpdates').onclick=()=>rpc('updates').catch(e=>toast(e.message));


$('mediaType').onchange=$('order').onchange=render;
$('batchFolder').onclick=()=>rpc('folder',{ids:selectable().map(r=>r.id)}).catch(e=>toast(e.message));
$('copyBatch').onclick=async()=>{const text=visibleItems().filter(r=>r.selected).map(r=>r.url+(r.options.end?' '+(r.options.start||0)+' - '+r.options.end:r.options.start?' from '+r.options.start:'')).join('\n');if(!text||text.length>8192)return toast('Select a smaller group of links');try{await rpc('copy',{text});toast('Links copied')}catch(e){toast(e.message)}};
async function queueAction(rows,action,button){
 button.disabled=true;let errors=[];
 try{for(const row of rows){try{if(action==='refresh'||(!row.info&&action==='start'))await fetchOne(row.id);else await rpc(action,{id:row.id})}catch(e){errors.push(e.message)}}}
 finally{button.disabled=false;await refresh();render();toast(errors.length?errors[0]:rows.length+' items updated')}
}
$('pauseQueue').onclick=()=>queueAction(items.filter(r=>busyStatuses.has(r.status)),'pause',$('pauseQueue'));
$('resumeQueue').onclick=()=>queueAction(items.filter(r=>r.status==='paused'),'start',$('resumeQueue'));
$('retryFailures').onclick=()=>queueAction(items.filter(r=>r.status==='failed'),'start',$('retryFailures'));
$('refreshBatch').onclick=()=>queueAction(visibleItems().filter(r=>r.selected&&!busyStatuses.has(r.status)),'refresh',$('refreshBatch'));
