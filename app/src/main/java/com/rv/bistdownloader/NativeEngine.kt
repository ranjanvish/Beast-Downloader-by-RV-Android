package com.rv.bistdownloader

import android.content.Context
import android.os.Build
import android.system.Os
import android.system.OsConstants
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipFile

class EngineRequest(val url:String,val mediaArgs:List<String>?=null) {
 private val options=mutableListOf<String>()
 fun addOption(name:String):EngineRequest {options.add(name);return this}
 fun addOption(name:String,value:Any):EngineRequest {options.add(name);options.add(value.toString());return this}
 fun arguments():List<String> = mediaArgs ?: (options+listOf("--",url))
 fun metadata()=options.any{it=="--dump-single-json"}
}
data class EngineResponse(val out:String)
object NativeEngine {
 private lateinit var context:Context
 private lateinit var runtime:File
 private lateinit var worker:File
 private var initialized=false
 private data class Running(val process:Process,val pid:File)
 private val active=ConcurrentHashMap<String,Running>()
 private fun copyVerified(input:java.io.InputStream,target:File,expected:String) {
  val hash=MessageDigest.getInstance("SHA-256")
  java.security.DigestInputStream(input,hash).use{stream->target.outputStream().buffered(65536).use{stream.copyTo(it,65536)}}
  check(hash.digest().joinToString(""){"%02x".format(it)}==expected){"Runtime integrity verification failed"}
 }
 private fun digest(file:File):String {val d=MessageDigest.getInstance("SHA-256");file.inputStream().use{input->val buffer=ByteArray(65536);while(true){val n=input.read(buffer);if(n<0)break;d.update(buffer,0,n)}};return d.digest().joinToString(""){"%02x".format(it)}}
 @Synchronized fun init(c:Context){
  if(initialized)return
  context=c.applicationContext
  val index=JSONObject(c.assets.open("runtime/index.json").bufferedReader().use{it.readText()})
  val abi=when(File(c.applicationInfo.nativeLibraryDir).name){ "arm64" -> "arm64-v8a"; "arm" -> "armeabi-v7a"; "x86_64" -> "x86_64"; else -> error("This installation requires an ARM processor") }
  val hash=index.getString(abi);require(Regex("[a-f0-9]{64}").matches(hash))
  runtime=File(c.noBackupFilesDir,"runtime/${hash.take(20)}")
  if(!File(runtime,".complete").exists()){
   require(c.noBackupFilesDir.usableSpace>1400L*1024*1024){"At least 1.4 GB free space is needed to prepare the media engine"}
   runtime.mkdirs()
   val archive=File(c.cacheDir,"runtime-$abi.zip")
   copyVerified(c.assets.open("runtime/$abi.zip"),archive,hash)
   val objects=File(runtime,"objects").apply{mkdirs()}
   ZipFile(archive).use{zip->
    val manifest=JSONObject(zip.getInputStream(zip.getEntry("manifest.json")).bufferedReader().use{it.readText()}).getJSONObject("files")
    require(manifest.length()<30000)
    val entries=zip.entries();var total=0L
    while(entries.hasMoreElements()){
     val entry=entries.nextElement();if(!entry.name.startsWith("objects/"))continue
     val name=entry.name.removePrefix("objects/");require(Regex("[a-f0-9]{64}").matches(name));require(entry.size in 0..512L*1024*1024)
     total+=entry.size;require(total<1200L*1024*1024)
     val file=File(objects,name);copyVerified(zip.getInputStream(entry),file,name)
    }
    for(name in manifest.keys()){
     require(name.startsWith("usr/") && !name.contains('\\') && name.split('/').none{it==".." || it.isEmpty()})
     val file=File(runtime,name);require(file.canonicalPath.startsWith(runtime.canonicalPath+File.separator))
     val objectId=manifest.getString(name);require(Regex("[a-f0-9]{64}").matches(objectId));val source=File(objects,objectId);require(source.isFile)
     file.parentFile!!.mkdirs();if(file.exists())continue
     try{Os.link(source.path,file.path)}catch(_:Exception){source.copyTo(file)}
    }
   }
   File(runtime,".complete").writeText(hash);archive.delete()
  }
  worker=File(c.noBackupFilesDir,"worker.py");c.assets.open("worker.py").use{input->worker.outputStream().use{input.copyTo(it)}}
  c.assets.open("network_policy.py").use{input->File(c.noBackupFilesDir,"network_policy.py").outputStream().use{input.copyTo(it)}}
  val ejs=File(c.noBackupFilesDir,"ejs.whl");c.assets.open("ejs.whl").use{input->ejs.outputStream().use{input.copyTo(it)}}
  check(digest(ejs)=="79300e5fca7f937a1eeede11f0456862c1b41107ce1d726871e0207424f4bdb4")
  initialized=true
 }
 fun getInstance()=this
 private fun stop(r:Running){
  if(r.process.isAlive){val pid=runCatching{r.pid.readText().trim().toInt()}.getOrNull();if(pid!=null&&pid>1)runCatching{Os.kill(-pid,OsConstants.SIGKILL)};r.process.destroy();r.process.destroyForcibly()}
 }
 private fun residentBytes(pid:Int,seen:MutableSet<Int> = mutableSetOf()):Long {
  if(pid<=1 || !seen.add(pid))return 0
  check(seen.size<=32){"Too many media subprocesses"}
  val status=runCatching{File("/proc/$pid/status").readText()}.getOrDefault("")
  val own=Regex("""VmRSS:\s+(\d+) kB""").find(status)?.groupValues?.get(1)?.toLongOrNull()?.times(1024)?:0L
  val children=runCatching{File("/proc/$pid/task/$pid/children").readText()}.getOrDefault("")
  return own+children.trim().split(' ').mapNotNull{it.toIntOrNull()}.sumOf{residentBytes(it,seen)}
 }
 fun destroyProcessById(id:String):Boolean {val r=active[id]?:return false;stop(r);return true}
 fun execute(request:EngineRequest,id:String?=null,callback:((Float,Long,String)->Unit)?=null):EngineResponse{
  if(id!=null)check(!Engine.stopped.contains(id)){"Operation stopped"}
  init(Store.context)
  val key=id?:UUID.randomUUID().toString();val native=File(context.applicationInfo.nativeLibraryDir)
  val pid=File(context.cacheDir,"worker-${UUID.randomUUID()}.pid")
  val engine=File(context.noBackupFilesDir,"youtubedl-android/yt-dlp/yt-dlp")
  val cookieCopy=File(context.cacheDir,"worker-cookies-"+UUID.randomUUID()+".txt")
  synchronized(Engine){
   val source=File(context.noBackupFilesDir,"cookies.txt")
   if(request.mediaArgs==null && source.isFile)source.copyTo(cookieCopy)
  }
  val cookieArgs=if(cookieCopy.isFile)listOf("--cookies",cookieCopy.path)else emptyList()
  val command=listOf(File(native,"libpython.so").path,worker.path,pid.path)+if(request.mediaArgs!=null)listOf("--media")+request.arguments() else listOf(engine.path,"--ffmpeg-location",File(native,"libffmpeg.so").path,"--js-runtimes","quickjs:${File(native,"libqjs.so").path}")+cookieArgs+request.arguments()
  val builder=ProcessBuilder(command).directory(context.cacheDir)
  builder.environment().apply{
   keys.filter{it.lowercase().endsWith("_proxy") || it.startsWith("PYTHON")}.toList().forEach{remove(it)}
   put("LD_LIBRARY_PATH",File(runtime,"usr/lib").path+":"+native.path);put("PYTHONHOME",File(runtime,"usr").path)
   put("PYTHONPATH",File(context.noBackupFilesDir,"ejs.whl").path);put("HOME",context.noBackupFilesDir.path);put("TMPDIR",context.cacheDir.path);put("PATH",native.path+":/system/bin")
   put("SSL_CERT_FILE",File(runtime,"usr/etc/tls/cert.pem").path);put("OPENSSL_CONF",File(runtime,"usr/etc/tls/openssl.cnf").path);put("OPENSSL_MODULES",File(runtime,"usr/lib/ossl-modules").path)
  }
  val process=try{builder.start()}catch(error:Exception){cookieCopy.delete();throw error};val running=Running(process,pid)
  if(active.putIfAbsent(key,running)!=null){stop(running);cookieCopy.delete();error("This item already has an active operation")}
  val failure=AtomicReference<Throwable?>(null);val stdout=StringBuilder();val stderr=StringBuilder()
  fun reader(stream:java.io.InputStream,result:StringBuilder,limit:Int,progress:Boolean)=Thread{
   try{stream.bufferedReader().use{input->val buffer=CharArray(4096);var last=0L;while(true){val n=input.read(buffer);if(n<0)break;require(result.length+n<=limit){"Media engine output exceeds safe limits"};result.append(buffer,0,n);if(progress&&callback!=null&&System.currentTimeMillis()-last>250){last=System.currentTimeMillis();val line=String(buffer,0,n).takeLast(500);val pct=Regex("\\[download\\]\\s+(\\d+(?:\\.\\d+)?)%").find(line)?.groupValues?.get(1)?.toFloatOrNull();if(pct!=null)callback(pct,0,line)}}}}
   catch(e:Throwable){failure.compareAndSet(null,e);stop(running)}
  }.apply{isDaemon=true;start()}
  val out=reader(process.inputStream,stdout,if(request.metadata())8*1024*1024 else 2*1024*1024,true)
  val err=reader(process.errorStream,stderr,256*1024,false)
  val began=System.nanoTime();val timeout=if(request.metadata())120L else 7200L
  try{
   while(!process.waitFor(500,TimeUnit.MILLISECONDS)){
    check(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime()-began)<timeout){"Media operation timed out"}
    val childPid=runCatching{pid.readText().trim().toInt()}.getOrNull();if(childPid!=null)check(residentBytes(childPid)<1024L*1024*1024){"Media worker memory limit reached"}
    check(context.filesDir.usableSpace>128L*1024*1024){"Download paused: storage is almost full"}
    failure.get()?.let{throw IllegalStateException(it.message,it)}
   }
   out.join(3000);err.join(3000);failure.get()?.let{throw IllegalStateException(it.message,it)}
   check(process.exitValue()==0){stderr.toString().takeLast(1200).ifBlank{"Media operation stopped"}}
   return EngineResponse(stdout.toString())
  }finally{stop(running);active.remove(key,running);cookieCopy.delete();pid.delete();process.inputStream.close();process.errorStream.close();process.outputStream.close()}
 }
 fun editorVideo(directory:File,id:String){
  val supported=setOf("mp4","mkv","webm","mov","ogg")
  for(file in directory.listFiles().orEmpty().filter{it.name.startsWith("media.")&&it.extension in supported}){
   require(Safety.safeExport(file,directory))
   val native=context.applicationInfo.nativeLibraryDir
   val local=listOf("-protocol_whitelist","file,pipe","-format_whitelist","mov,matroska,webm,mpegts,mpegvideo,ogg")
   val probe=listOf(File(native,"libffprobe.so").path,"-v","error")+local+listOf("-show_streams","-show_format","-of","json",file.path)
   val metadata=JSONObject(execute(EngineRequest("",probe),id).out)
   val array=metadata.getJSONArray("streams");val streams=(0 until array.length()).map{array.getJSONObject(it)}
   val video=streams.firstOrNull{it.optString("codec_type")=="video" && it.optJSONObject("disposition")?.optInt("attached_pic")!=1}?:error("No video track found for PC compatibility")
   val copyVideo=EditorProfile.copyVideo(video.optString("codec_name"),video.optString("pix_fmt"))
   val audio=streams.filter{it.optString("codec_type")=="audio"}
   val format=metadata.optJSONObject("format")
   if(file.extension=="mp4" && format?.optString("format_name")?.split(',')?.contains("mp4")==true && format.optJSONObject("tags")?.optString("major_brand")?.trim()!="qt" && copyVideo && audio.all{EditorProfile.copyAudio(it.optString("codec_name"))})continue
   val target=File(directory,"editor-output.mp4")
   val args=(listOf(File(native,"libffmpeg.so").path,"-nostdin","-nostats","-loglevel","error","-y")+local+listOf("-i",file.path,"-map","0:V:0","-map","0:a?","-map_metadata","0")).toMutableList()
   args.addAll(if(copyVideo)listOf("-c:v","copy") else listOf("-vf","pad=ceil(iw/2)*2:ceil(ih/2)*2","-c:v","libx264","-preset","medium","-crf","17","-pix_fmt","yuv420p"))
   audio.forEachIndexed{i,a->args.addAll(if(EditorProfile.copyAudio(a.optString("codec_name")))listOf("-c:a:$i","copy") else listOf("-c:a:$i","aac","-b:a:$i","256k"))}
   args.addAll(listOf("-movflags","+faststart",target.path));execute(EngineRequest("",args),id)
   require(Safety.safeExport(target,directory)){"MP4 conversion did not produce a valid file"}
   val destination=File(directory,"media.mp4");Os.rename(target.path,destination.path)
   if(file.canonicalFile!=destination.canonicalFile)check(file.delete()){"Cannot remove temporary source"}
  }
 }
 fun trim(directory:File,start:Double,end:Double,accurate:Boolean,id:String){
  val allowed=setOf("mp4","mkv","webm","mov","m4a","mp3","opus","wav","flac","ogg","aac")
  for(file in directory.listFiles().orEmpty().filter{it.name.startsWith("media.")&&it.extension in allowed}){
   require(Safety.safeExport(file,directory))
   val target=File(directory,"trimmed.${file.extension}")
   val args=mutableListOf(File(context.applicationInfo.nativeLibraryDir,"libffmpeg.so").path,"-nostdin","-nostats","-loglevel","error","-y","-protocol_whitelist","file,pipe","-format_whitelist","mov,matroska,webm,mpegts,mpegvideo,mp3,aac,ogg,wav,flac","-ss",start.toString(),"-i",file.path)
   if(end>0)args.addAll(listOf("-t",(end-start).toString()))
   if(!accurate)args.addAll(listOf("-c","copy"))
   else when(file.extension){
    "webm"->args.addAll(listOf("-c:v","libvpx-vp9","-deadline","realtime","-c:a","libopus"))
    "mp4","mkv","mov"->args.addAll(listOf("-c:v","libx264","-preset","veryfast","-crf","20","-c:a","aac"))
    "mp3"->args.addAll(listOf("-c:a","libmp3lame"))
    "opus","ogg"->args.addAll(listOf("-c:a","libopus"))
   }
   args.add(target.path);execute(EngineRequest("",args),id)
   require(Safety.safeExport(target,directory)){"Clip did not produce a safe media file"};Os.rename(target.path,file.path)
  }
 }
}
