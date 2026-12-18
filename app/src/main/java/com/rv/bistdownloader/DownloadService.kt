package com.rv.bistdownloader
import android.app.Service
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors
import java.util.concurrent.ConcurrentHashMap

class DownloadService:Service(){
 private var wakeLock:android.os.PowerManager.WakeLock?=null
 private val workers=Executors.newFixedThreadPool(3)
 private val active=ConcurrentHashMap.newKeySet<String>()
 private val handler=android.os.Handler(android.os.Looper.getMainLooper())
 private val tick=object:Runnable{override fun run(){schedule();if(active.isNotEmpty() || Store.all().any{it.optString("status")=="queued"})handler.postDelayed(this,1000) else stopSelf()}}
 override fun onBind(intent:Intent?):IBinder?=null
 override fun onCreate(){super.onCreate();if(Build.VERSION.SDK_INT>=26)getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("downloads","Downloads",NotificationManager.IMPORTANCE_LOW))}
 override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
  val notification=notification()
  if(Build.VERSION.SDK_INT>=29)startForeground(7,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(7,notification)
  if(wakeLock?.isHeld!=true){wakeLock=getSystemService(android.os.PowerManager::class.java).newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK,"Beast:download").apply{acquire(6*60*60*1000L)}}
  handler.removeCallbacks(tick);handler.post(tick);return START_NOT_STICKY
 }
 private fun notification():android.app.Notification {
  val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
  return NotificationCompat.Builder(this,"downloads").setSmallIcon(R.drawable.ic_bist).setLargeIcon(android.graphics.BitmapFactory.decodeResource(resources,R.drawable.rv_logo)).setContentTitle("Beast Downloader by RV").setContentText("${active.size} active · Tap to manage downloads").setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).build()
 }
 private fun schedule(){
  if(workers.isShutdown)return
  getSystemService(NotificationManager::class.java).notify(7,notification())
  val cm=getSystemService(ConnectivityManager::class.java);val network=cm.getNetworkCapabilities(cm.activeNetwork)
  if(network==null || !network.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))return
  if(Store.settings.optBoolean("wifiOnly") && !network.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))return
  val limit=Store.settings.optInt("concurrency",2).coerceIn(1,3)
  for(row in Store.all().filter{it.optString("status")=="queued"}) {
   if(active.size>=limit)break
   val id=row.getString("id");if(!active.add(id))continue
   var claimed=false
   Store.update(id){if(it.optString("status")=="queued"){Engine.stopped.remove(id);claimed=true;it.put("status","downloading").put("error","").put("detail","Preparing download…")}}
   if(!claimed){active.remove(id);continue}
   workers.execute{try{Engine.download(id)}catch(e:Exception){Store.update(id){if(it.optString("status")!="paused" && it.optString("status")!="cancelled")it.put("status","failed").put("error",(e.message?:"Download failed").takeLast(500))}}finally{active.remove(id);handler.post{schedule()}}}
  }
 }
 override fun onTimeout(startId:Int,fgsType:Int){for(id in active){Store.update(id){it.put("status","paused").put("error","Android paused background work. Resume from the app.")};Engine.cancel(id)};stopSelf()}
 override fun onDestroy(){wakeLock?.let{if(it.isHeld)it.release()};wakeLock=null;handler.removeCallbacks(tick);for(id in active){Engine.cancel(id);Store.update(id){if(it.optString("status")=="downloading")it.put("status","paused")}};workers.shutdownNow();super.onDestroy()}
 companion object {
  fun start(c:Context,id:String){val row=Store.get(id);require(!Engine.isWorking(id)){"Wait for the current operation to stop"};require(row.optJSONObject("info")!=null){"Fetch this link first"};require(row.optString("status") !in listOf("downloading","queued","fetching"));Store.update(id){val compatible=Store.settings.optBoolean("editorCompatible");if(it.optString("status")=="completed" || it.optBoolean("editorCompatible")!=compatible)it.put("generation",it.optInt("generation")+1);it.put("editorCompatible",compatible).put("status","queued").put("error","").put("detail","")};try{ContextCompat.startForegroundService(c,Intent(c,DownloadService::class.java))}catch(e:Exception){Store.update(id){it.put("status","paused")};throw e}}
 }
}
