const {app,BrowserWindow}=require('electron'),assert=require('node:assert/strict'),fs=require('fs'),path=require('path');
app.setPath('userData',path.join(__dirname,'v83-profile'));
const sleep=ms=>new Promise(r=>setTimeout(r,ms));
app.whenReady().then(async()=>{
 const win=new BrowserWindow({show:false,width:412,height:915,webPreferences:{preload:path.join(__dirname,'final-ui-preload.cjs'),contextIsolation:false,nodeIntegration:false,offscreen:true}});
 const errors=[];win.webContents.on('console-message',e=>{if(e.level==='error')errors.push(e.message)});const js=s=>win.webContents.executeJavaScript(s,true);
 await win.loadFile(path.join(__dirname,'../app/src/main/assets/index.html'));await sleep(500);await js("localStorage.setItem('theme','light');document.documentElement.dataset.theme='light';theme='light'");
 assert.equal(await js("document.getElementById('homePage').hidden"),false);assert.equal(await js("document.getElementById('downloadsPage').hidden"),true);
 assert.equal(await js("document.querySelectorAll('nav button').length"),3);assert.equal(await js("document.querySelectorAll('.recent-card').length"),1);
 for(const width of [320,360,412,800]){win.setSize(width,915);await sleep(100);assert.ok(await js('document.documentElement.scrollWidth<=innerWidth'));fs.writeFileSync(path.join(__dirname,`v83-home-${width}.png`),(await win.capturePage()).toPNG())}
 win.setSize(412,915);await js("$('multipleLinks').click()");assert.equal(await js("$('links').rows"),5);await js("$('multipleLinks').click();$('paste').click()");await sleep(60);assert.equal(await js("$('links').value"),'https://example.com/test');
 await js("$('queueTab').click()");assert.equal(await js('document.querySelectorAll("#items .card").length'),2);
 await js('window.originalCard=document.querySelectorAll("#items .card")[1];window.testSetProgress(72);refresh()');await sleep(60);assert.equal(await js('window.originalCard===document.querySelectorAll("#items .card")[1]'),true);
 await js('document.querySelector("#items .card-actions button").click()');await sleep(60);assert.equal(await js("window.testActions.some(a=>a.action==='preview'&&a.body.id==='one')"),true);
 await js("openEditor('one')");assert.equal(await js("$('editor').open"),true);
 const required=['output','videoFormat','audioTrack','container','audioOutput','bitrate','imageUrl','imageOutput','start','end','accurate','thumbnail','subtitles','subtitleLanguage','filename','autoSubtitles','embedSubs','embedMetadata'];
 for(const key of required)assert.equal(await js(`!!document.getElementById('field-${key}')`),true);
 await js("$('field-start').value='6.5';$('editForm').requestSubmit()");await sleep(100);assert.equal(await js("window.testActions.find(a=>a.action==='patch').body.patch.start"),6.5);
 for(const width of [320,360,412,800]){win.setSize(width,915);await sleep(100);assert.ok(await js('document.documentElement.scrollWidth<=innerWidth'));fs.writeFileSync(path.join(__dirname,`v83-downloads-${width}.png`),(await win.capturePage()).toPNG())}
 await js("$('historyTab').click()");assert.equal(await js('document.querySelectorAll("#items .card").length'),1);assert.equal(await js("$('selectionBar').hidden"),true);
 await js("$('activeTab').click();$('search').value='Rain';render()");assert.equal(await js('document.querySelectorAll("#items .card").length'),1);await js("$('search').value='';render();$('bulkOptions').click()");assert.equal(await js("$('batch').open"),true);await js("$('batch').close();$('headerSettings').click()");assert.equal(await js("$('settings').open"),true);
 assert.equal(await js("$('editorCompatible').checked"),false);await js("$('editorCompatible').click();$('saveSettings').click()");await sleep(100);await js("$('settingsTab').click()");assert.equal(await js("$('editorCompatible').checked"),true);await js("$('editorCompatible').click();$('saveSettings').click()");await sleep(100);await js("$('settingsTab').click()");assert.equal(await js("$('editorCompatible').checked"),false);
 await js("$('subscriptionsTab').click()");assert.equal(await js("$('following').open"),true);await js("$('following').close();$('theme').click();$('settings').close();$('homeTab').click()");win.setSize(412,915);await sleep(100);fs.writeFileSync(path.join(__dirname,'v83-dark.png'),(await win.capturePage()).toPNG());
 await js("rpc('patch',{id:'one',patch:{start:0,end:0}}).then(refresh)");
 const previews=await js("window.testActions.filter(a=>a.action==='preview').length");
 await js("$('links').value='https://example.com/mountains';$('fetch').click()");await sleep(200);
 assert.equal(await js("window.testActions.filter(a=>a.action==='preview').length"),previews+1);
 assert.equal(await js("page"),'downloads');
 await js("$('settingsTab').click()");assert.equal(await js('window.onAndroidBack()'),true);assert.equal(await js("$('settings').open"),false);
 assert.equal(await js('window.onAndroidBack()'),true);assert.equal(await js("page"),'home');assert.equal(await js('window.onAndroidBack()'),false);
 await js("document.getElementById('settingsTab').click();document.getElementById('appUpdates').click()");await sleep(100);assert.equal(await js("window.testActions.some(a=>a.action==='updates')"),true);await js("$('settings').close();$('queueTab').click();$('manageSelection').click();$('mediaType').value='audio';render()");
 assert.equal(await js("selectable().length"),0);
 assert.equal(await js("visibleItems().length"),1);
 await js("$('mediaType').value='video';render();$('bulkOptions').click();$('batchRate').value='192';$('batchLanguage').value='hi';$('batchWidth').value='1280';$('batchSubs').value='hi,en';$('batchForm').requestSubmit()");await sleep(120);
 const body=await js("window.testActions.find(a=>a.action==='bulkPatch').body");
 assert.deepEqual(body.ids,['one']);assert.equal(body.patch.bitrate,192);assert.equal(body.patch.audioLanguage,'hi');assert.equal(body.patch.imageEdge,1280);assert.equal(body.patch.subtitleLanguage,'hi,en');
 assert.deepEqual(errors,[]);fs.writeFileSync(path.join(__dirname,'../reports/8.3-ui-result.txt'),'PASS: home/downloads navigation, recent files, responsive 320/360/412/800, bulk composer, paste, native chooser routing, all 18 legacy fields, exact trim patch, stable progress DOM, completed filtering, search, batch settings, subscriptions, dark mode, compatibility OFF/ON/OFF persistence; no JS errors. Additional checks: duplicate ready links open chooser; Android Back closes dialog, then returns Home.');app.quit();
}).catch(error=>{fs.writeFileSync(path.join(__dirname,'../reports/8.3-ui-failure.txt'),String(error.stack));console.error(error);app.exit(1)});

