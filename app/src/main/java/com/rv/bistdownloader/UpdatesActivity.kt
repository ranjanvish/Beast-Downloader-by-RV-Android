package com.rv.bistdownloader

import android.app.DownloadManager
import android.content.*
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.core.content.FileProvider
import org.json.JSONArray
import java.io.File
import java.util.concurrent.Executors

class UpdatesActivity:ComponentActivity(){
 private lateinit var list:LinearLayout
 private lateinit var status:TextView
 private val jobs=Executors.newSingleThreadExecutor()
 private val repo="https://api.github.com/repos/ranjanvish/Beast-Downloader-by-RV-Android/releases"
 private val prefs get()=getSharedPreferences("updates",MODE_PRIVATE)
 private var page=1
 private var verifying=false
 private val receiver=object:BroadcastReceiver(){override fun onReceive(c:Context,i:Intent){checkDownload()}}
 override fun onCreate(s:Bundle?){super.onCreate(s)
  val scroll=ScrollView(this);list=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(32,48,32,48)};scroll.addView(list);setContentView(scroll)
  window.decorView.setOnApplyWindowInsetsListener{v,i->v.setPadding(i.systemWindowInsetLeft,i.systemWindowInsetTop,i.systemWindowInsetRight,i.systemWindowInsetBottom);i.consumeSystemWindowInsets()}
  add("‹ App updates"){finish()};status=TextView(this).apply{textSize=18f};list.addView(status)
  add("Check for updates / refresh"){page=1;load()};add("Install downloaded APK"){install()};add("Cancel update download"){require(!verifying){"Verification in progress"};val id=prefs.getLong("id",-1);getSystemService(DownloadManager::class.java).remove(id);prefs.edit().clear().apply();status.text="Download cancelled"}
  registerReceiver(receiver,IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),Context.RECEIVER_EXPORTED)
  load();checkDownload()
 }
 private fun add(title:String,action:()->Unit){list.addView(Button(this).apply{text=title;isAllCaps=false;setOnClickListener{try{action()}catch(e:Exception){status.text=e.message}}})}
 private fun load(){status.text="Installed: ${packageManager.getPackageInfo(packageName,0).versionName} · Checking GitHub…";jobs.execute{try{
  val bytes=SafeHttp.open("$repo?per_page=20&page=$page").use{it.inputStream.readNBytes(2000001)};require(bytes.size<=2000000){"Release list too large"};val releases=JSONArray(bytes.toString(Charsets.UTF_8))
  runOnUiThread{if(page==1)while(list.childCount>5)list.removeViewAt(5);status.text="Installed: ${packageManager.getPackageInfo(packageName,0).versionName}\nPublished versions · newest first";for(i in 0 until releases.length()){val r=releases.getJSONObject(i);if(r.optBoolean("draft")||r.optBoolean("prerelease"))continue;list.addView(TextView(this).apply{text="${r.optString("tag_name")} · ${r.optString("published_at").take(10)}\n${r.optString("body").take(2500)}";setPadding(0,24,0,12)});val assets=r.getJSONArray("assets");for(j in 0 until assets.length()){val a=assets.getJSONObject(j);if(a.getString("name").endsWith("-release.apk"))add("Download ${r.optString("tag_name")} · ${a.getLong("size")/1000000} MB"){download(a.getString("browser_download_url"),a.optString("digest"))}}};if(releases.length()==20)add("Load older versions"){page++;load()};list.addView(TextView(this).apply{text="Older APKs can be downloaded. Android normally prevents installing an older version over a newer one. Uninstalling can erase app settings and queue."})}
 }catch(e:Exception){runOnUiThread{status.text="Could not check releases: ${e.message}. Try again."}}}}
 private fun download(url:String,digest:String){require(!verifying){"Wait for APK verification"};require(url.startsWith("https://github.com/ranjanvish/Beast-Downloader-by-RV-Android/releases/download/"));val dm=getSystemService(DownloadManager::class.java);val old=prefs.getLong("id",-1);if(old!=-1L)dm.remove(old)
  val dir=getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?:error("Storage unavailable");val file=File(dir,"beast-update.apk");if(file.exists())require(file.delete())
  val id=dm.enqueue(DownloadManager.Request(Uri.parse(url)).setTitle("Beast Downloader update").setDescription("APK download").setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED).setDestinationUri(Uri.fromFile(file)).setAllowedOverMetered(true));prefs.edit().putLong("id",id).putString("digest",digest).apply();status.text="Downloading… See progress in Android notifications. Return here to install."
 }
 private fun checkDownload(){val id=prefs.getLong("id",-1);if(id<0)return;getSystemService(DownloadManager::class.java).query(DownloadManager.Query().setFilterById(id)).use{c->if(c.moveToFirst()){val state=c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));status.text=when(state){DownloadManager.STATUS_SUCCESSFUL->"Download complete. Tap Install downloaded APK.";DownloadManager.STATUS_FAILED->"Download failed. Select a release to retry.";else->"Update download in progress · see Android notifications"}}}}
 private fun install(){if(verifying)return;val dm=getSystemService(DownloadManager::class.java);val complete=dm.query(DownloadManager.Query().setFilterById(prefs.getLong("id",-1))).use{it.moveToFirst() && it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))==DownloadManager.STATUS_SUCCESSFUL};require(complete){"Wait for the download to complete"};verifying=true;status.text="Verifying APK…";jobs.execute{try{
  val downloaded=File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),"beast-update.apk")
  require(downloaded.isFile && downloaded.length() in 1..600000000){"Download a valid release first"}
  val file=File(filesDir,"updates/verified.apk");file.parentFile!!.mkdirs();downloaded.copyTo(file,true)
  val pm=packageManager;val archive=pm.getPackageArchiveInfo(file.path,android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)?:error("Incomplete or invalid APK")
  val current=pm.getPackageInfo(packageName,android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES);require(archive.packageName==packageName){"Package does not match this app"}
  fun signatures(p:android.content.pm.PackageInfo)=p.signingInfo!!.apkContentsSigners.map{it.toCharsString()}.toSet()
  require(signatures(archive)==signatures(current)){"APK signature does not match"}
  val expected=prefs.getString("digest","").orEmpty();if(expected.startsWith("sha256:")){val hash=java.security.MessageDigest.getInstance("SHA-256");file.inputStream().use{input->val b=ByteArray(65536);while(true){val n=input.read(b);if(n<0)break;hash.update(b,0,n)}};require(hash.digest().joinToString(""){"%02x".format(it)}==expected.removePrefix("sha256:")){"APK checksum mismatch"}}
  val privateFile=file;require(archive.longVersionCode>=current.longVersionCode){"Android blocks downgrades. The older APK remains downloaded."}
  runOnUiThread{try{if(!pm.canRequestPackageInstalls()){status.text="Allow installs from Beast, then return and tap Install again.";startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:$packageName")))}else{val uri=FileProvider.getUriForFile(this,"$packageName.files",privateFile);startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));status.text="Confirm installation in Android."}}catch(e:Exception){status.text=e.message}}
 }catch(e:Exception){runOnUiThread{status.text="Cannot install: ${e.message}"}}finally{runOnUiThread{verifying=false}}}}
 override fun onResume(){super.onResume();if(::status.isInitialized)checkDownload()}
 override fun onDestroy(){unregisterReceiver(receiver);jobs.shutdown();super.onDestroy()}
}



