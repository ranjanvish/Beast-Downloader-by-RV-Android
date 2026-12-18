package com.rv.bistdownloader

import android.Manifest
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject
import org.json.JSONArray
import java.io.ByteArrayInputStream
import java.util.concurrent.Executors

class MainActivity:ComponentActivity(){
 private lateinit var web:WebView
 private val jobs=Executors.newFixedThreadPool(3)
 private var shared=""
 private var folderItem:String?=null
 private var bulkFolder:JSONArray?=null
 private val folderPicker=registerForActivityResult(ActivityResultContracts.OpenDocumentTree()){uri->
  if(uri!=null){contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION);val id=folderItem
   val ids=bulkFolder;bulkFolder=null
   if(ids!=null){runCatching{Store.bulkPatch(ids,JSONObject().put("folder",uri.toString()),-1)}.onFailure{Toast.makeText(this,it.message,Toast.LENGTH_LONG).show()}}else if(id==null){Store.settings.put("folder",uri.toString());Store.save()}else runCatching{Store.patch(id,JSONObject().put("folder",uri.toString()))}.onFailure{Toast.makeText(this,it.message,Toast.LENGTH_LONG).show()}
   folderItem=null;send(JSONObject().put("event","refresh"))}
 }


 private val cookiePicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->
  if(uri!=null)jobs.execute{
   try{
    val bytes=contentResolver.openInputStream(uri)?.use{it.readNBytes(524289)}?:error("Cannot read cookie file")
    require(bytes.size<=524288){"Cookie file exceeds 512 KB"}
    val text=bytes.toString(Charsets.UTF_8)
    require(text.lineSequence().firstOrNull()?.contains("Netscape HTTP Cookie File")==true){"Choose a Netscape cookies.txt export"}
    val destination=java.io.File(noBackupFilesDir,"cookies.txt")
    synchronized(Engine){destination.writeText(text)}
    send(JSONObject().put("event","refresh"))
   }catch(error:Exception){runOnUiThread{Toast.makeText(this,error.message,Toast.LENGTH_LONG).show()}}
  }
 }
 private val textPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->
  if(uri!=null)jobs.execute {
   try {
    val bytes=contentResolver.openInputStream(uri)?.use{it.readNBytes(16001)}?:error("Cannot read text file")
    require(bytes.size<=16000){"Import a text file smaller than 16 KB"}
    val text=bytes.toString(Charsets.UTF_8)
    require(!text.contains('\u0000')){"Choose a UTF-8 text file"}
    shared=text
    send(JSONObject().put("event","share").put("text",text))
   } catch(error:Exception){runOnUiThread{Toast.makeText(this,error.message,Toast.LENGTH_LONG).show()}}
  }
 }
 private val notificationPermission=registerForActivityResult(ActivityResultContracts.RequestPermission()){}
 override fun onCreate(state:Bundle?){super.onCreate(state)
  window.decorView.setOnApplyWindowInsetsListener{v,insets->v.setPadding(insets.systemWindowInsetLeft,insets.systemWindowInsetTop,insets.systemWindowInsetRight,insets.systemWindowInsetBottom);insets.consumeSystemWindowInsets()}
  web=WebView(this);setContentView(web)
  onBackPressedDispatcher.addCallback(this,object:androidx.activity.OnBackPressedCallback(true){override fun handleOnBackPressed(){web.evaluateJavascript("window.onAndroidBack ? window.onAndroidBack() : false"){handled->if(handled!="true")moveTaskToBack(true)}}})
  WebView.setWebContentsDebuggingEnabled((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0)
  web.settings.apply{javaScriptEnabled=true;domStorageEnabled=true;allowFileAccess=false;allowContentAccess=false;javaScriptCanOpenWindowsAutomatically=false;setSupportMultipleWindows(false);mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW;mediaPlaybackRequiresUserGesture=true;cacheMode=WebSettings.LOAD_NO_CACHE}
  val assets=WebViewAssetLoader.Builder().addPathHandler("/assets/",WebViewAssetLoader.AssetsPathHandler(this)).build()
  web.webChromeClient=object:android.webkit.WebChromeClient(){
   override fun onJsConfirm(view:WebView,url:String,message:String,result:android.webkit.JsResult):Boolean {
    if(!url.startsWith("https://appassets.androidplatform.net/assets/")){result.cancel();return true}
    android.app.AlertDialog.Builder(this@MainActivity).setTitle("Beast Downloader by RV").setMessage(message.take(500)).setPositiveButton("Continue"){_,_->result.confirm()}.setNegativeButton("Cancel"){_,_->result.cancel()}.setOnCancelListener{result.cancel()}.show()
    return true
   }
  }
  web.webViewClient=object:WebViewClient(){
   override fun shouldOverrideUrlLoading(v:WebView,r:WebResourceRequest):Boolean=true
   override fun shouldInterceptRequest(v:WebView,r:WebResourceRequest):WebResourceResponse = assets.shouldInterceptRequest(r.url) ?: WebResourceResponse("text/plain","UTF-8",403,"Blocked",emptyMap(),ByteArrayInputStream(byteArrayOf()))
  }
  if(!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)){Toast.makeText(this,"Update Android System WebView to use Beast securely",Toast.LENGTH_LONG).show();finish();return}
  WebViewCompat.addWebMessageListener(web,"Beast",setOf("https://appassets.androidplatform.net")){_,message,origin,mainFrame,reply->
   if(!mainFrame || origin.toString()!="https://appassets.androidplatform.net")return@addWebMessageListener
   val text=message.data?:return@addWebMessageListener
   if(text.length>65536)return@addWebMessageListener
   val request=runCatching{JSONObject(text)}.getOrNull()?:return@addWebMessageListener
   jobs.execute{try{val result=command(request);runOnUiThread{reply.postMessage(JSONObject().put("request",request.optInt("request")).put("ok",true).put("data",result).toString())}}catch(e:Exception){runOnUiThread{reply.postMessage(JSONObject().put("request",request.optInt("request")).put("ok",false).put("error",(e.message?:"Operation failed").takeLast(500)).toString())}}}
  }
  shared=runCatching{intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty().take(16000)}.getOrDefault("")
  web.loadUrl("https://appassets.androidplatform.net/assets/index.html")
  if(Build.VERSION.SDK_INT>=33)notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
 }
 override fun onNewIntent(intent:Intent){super.onNewIntent(intent);shared=runCatching{intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty().take(16000)}.getOrDefault("");send(JSONObject().put("event","share").put("text",shared))}
 override fun onResume(){super.onResume();if(::web.isInitialized)send(JSONObject().put("event","refresh"))}
 private fun send(value:JSONObject){if(!isFinishing)runOnUiThread{web.evaluateJavascript("window.nativeEvent && window.nativeEvent(${value})",null)}}
 private fun command(req:JSONObject):Any {
  val op=req.getString("action");val body=req.optJSONObject("body")?:JSONObject();val id=body.optString("id")
  return when(op){
   "snapshot" -> Store.snapshot(body.optLong("revision",-1)).put("settings",JSONObject(Store.settings.toString())).put("shared",shared.also{shared=""}).put("version","8.3").put("hasCookies",java.io.File(noBackupFilesDir,"cookies.txt").exists())


   "thumbnail" -> Thumbnail.data(id)
   "updates" -> {runOnUiThread{startActivity(Intent(this,UpdatesActivity::class.java))};true}
   "scanImages" -> Engine.scanImages(body.getString("url"))
   "addImages" -> Store.addImages(body.getJSONArray("urls"))
   "importCookies" -> {runOnUiThread{cookiePicker.launch(arrayOf("text/plain"))};true}
   "clearCookies" -> {synchronized(Engine){java.io.File(noBackupFilesDir,"cookies.txt").delete()};true}
   "importText" -> {runOnUiThread{textPicker.launch(arrayOf("text/plain"))};true}
   "copy" -> {val text=body.getString("text").take(8192);runOnUiThread{getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Beast link",text))};true}
   "bulkPatch" -> Store.bulkPatch(body.getJSONArray("ids"),body.getJSONObject("patch"),body.getInt("height"))
   "createClips" -> Store.createClips(id,body.getJSONArray("ranges"))
   "clearFinished" -> Store.clearFinished()
   "add" -> Store.addBatch(body.getJSONArray("entries"))
   "fetch" -> {require(Store.get(id).optString("status") !in listOf("fetching","downloading","queued"));Store.update(id){it.put("status","fetching").put("error","")};try{Engine.inspect(id)}catch(e:Exception){Store.update(id){if(it.optString("status")=="fetching")it.put("status","failed").put("error",(e.message?:"Could not fetch").takeLast(500))};throw e};true}
   "subscribe" -> {Store.subscription(body.getString("url"),false);true}
   "unsubscribe" -> {Store.subscription(body.getString("url"),true);true}
   "checkFeed" -> {val url=body.getString("url");require(Store.settings.optJSONObject("subscriptions")?.has(url)==true);Store.importFeed(url,Engine.playlist(url))}
   "playlist" -> {val ids=JSONArray();for(link in Engine.playlist(body.getString("url")))ids.put(Store.add(link));ids}
   "patch" -> {Store.patch(id,body.getJSONObject("patch"));true}
   "select" -> {Store.update(id){it.put("selected",body.getBoolean("selected"))};true}
   "start" -> {DownloadService.start(this,id);true}
   "pause" -> {Store.update(id){it.put("status","paused")};Engine.cancel(id);true}
   "cancel" -> {Store.update(id){it.put("status","cancelled")};Engine.cancel(id);true}
   "relink" -> {Store.relink(id,body.getString("url"));true}
   "remove" -> {Store.remove(id);true}
   "preview" -> {require(Store.get(id).optJSONObject("info")!=null){"Fetch first"};runOnUiThread{startActivity(Intent(this,PreviewActivity::class.java).putExtra("id",id).putExtra("theme",body.optString("theme")))};true}
   "folder" -> {runOnUiThread{bulkFolder=body.optJSONArray("ids");folderItem=body.optString("id").ifBlank{null};folderPicker.launch(null)};true}
   "settings" -> {Store.settings.put("editorCompatible",body.optBoolean("editorCompatible")).put("wifiOnly",body.optBoolean("wifiOnly")).put("concurrency",body.optInt("concurrency",2).coerceIn(1,3)).put("autoDownload",body.optBoolean("autoDownload")).put("speedLimit",body.optInt("speedLimit").coerceIn(0,51200)).put("checkSubscriptions",body.optBoolean("checkSubscriptions"));Store.save();FeedCheckService.schedule(this);true}
   "clipboard" -> {val result=java.util.concurrent.CompletableFuture<String>();runOnUiThread{val cm=getSystemService(ClipboardManager::class.java);result.complete(cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty().take(16000))};result.get(5,java.util.concurrent.TimeUnit.SECONDS)}
   "open" -> {
    val files=Store.get(id).getJSONArray("files")
    val file=(0 until files.length()).map{files.getJSONObject(it)}.firstOrNull{it.optString("name").startsWith("media.")}?:files.getJSONObject(0)
    val uri=Uri.parse(file.getString("uri"))
    val mime=android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.getString("name").substringAfterLast('.'))?:"application/octet-stream"
    runOnUiThread{try{startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))}catch(e:android.content.ActivityNotFoundException){android.widget.Toast.makeText(this,"No app can open this file",android.widget.Toast.LENGTH_SHORT).show()}}
    true
   }
   "share" -> {val row=Store.get(id);val files=row.optJSONArray("files")?:error("No saved files");val uris=ArrayList<Uri>();for(i in 0 until files.length()){val f=files.getJSONObject(i);uris.add(Uri.parse(f.getString("uri")))};runOnUiThread{val intent=Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);intent.clipData=ClipData.newUri(contentResolver,"Download",uris.first()).also{c->uris.drop(1).forEach{c.addItem(ClipData.Item(it))}};startActivity(Intent.createChooser(intent,"Share downloaded files"))};true}
   else -> error("Unsupported action")
  }
 }
 override fun onDestroy(){if(::web.isInitialized){if(WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER))WebViewCompat.removeWebMessageListener(web,"Beast");web.destroy()};jobs.shutdown();super.onDestroy()}
}

