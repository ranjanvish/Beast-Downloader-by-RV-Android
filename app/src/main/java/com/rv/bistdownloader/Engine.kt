package com.rv.bistdownloader

import android.content.Context
import android.content.ContentValues
import android.provider.MediaStore
import android.os.Build
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.documentfile.provider.DocumentFile
import org.json.JSONObject
import org.json.JSONArray
import java.io.File
import java.util.concurrent.ConcurrentHashMap

object Engine {
 private var ready=false

 val stopped=ConcurrentHashMap.newKeySet<String>()
 private val working=ConcurrentHashMap.newKeySet<String>()
 fun isWorking(id:String)=working.contains(id)
 fun inspect(id:String){
  check(working.add(id)){"Wait for the current operation to stop"}
  stopped.remove(id)
  try{inspectSource(id)}finally{working.remove(id)}
 }
 fun download(id:String){
  check(working.add(id)){"Wait for the current operation to stop"}
  try{downloadSource(id)}finally{working.remove(id)}
 }
 @Synchronized fun init(c:Context) { if(!ready){installPinnedEngine(c);NativeEngine.getInstance().init(c); ready=true} }
 private fun installPinnedEngine(c:Context) {
  val expected="e8665ed64d6b9172773e812f891fb707a0cb1ee8d9ef4fc1acb00cabee4c5256"
  val target=File(c.noBackupFilesDir,"youtubedl-android/yt-dlp/yt-dlp")
  fun hash(bytes:ByteArray)=java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
  if(target.isFile && target.length()<20*1024*1024 && hash(target.readBytes())==expected)return
  val bundled=c.resources.openRawResource(R.raw.ytdlp).use{it.readBytes()}
  check(hash(bundled)==expected){"Downloader integrity check failed"}
  check(target.parentFile!!.isDirectory || target.parentFile!!.mkdirs())
  val atomic=android.util.AtomicFile(target);val out=atomic.startWrite()
  try{out.write(bundled);atomic.finishWrite(out)}catch(e:Exception){atomic.failWrite(out);throw e}
 }
 fun request(url:String)=EngineRequest(Safety.publicUrl(url)).apply {
  addOption("--downloader","native");addOption("--hls-prefer-native");addOption("--progress-delta",1);addOption("--postprocessor-args","ffmpeg_i:-protocol_whitelist file,pipe -format_whitelist mov,matroska,webm,mpegts,mpegvideo,mp3,aac,ogg,wav,flac,mjpeg,jpeg_pipe,png_pipe,webp_pipe,srt,webvtt,ass");addOption("--external-downloader-args","ffmpeg_i:-protocol_whitelist file,pipe");addOption("--no-plugin-dirs");addOption("--no-remote-components");addOption("--no-exec");addOption("--ignore-config"); addOption("--no-playlist");addOption("--no-warnings")
  addOption("--socket-timeout",20);addOption("--retries",3);addOption("--fragment-retries",3)
 }

 fun scanImages(raw:String):JSONArray {
  val url=Safety.publicUrl(raw)
  val connection=connect(url)
  val html=connection.use {
   require(it.contentType.orEmpty().substringBefore(';') in listOf("text/html","application/xhtml+xml")){"This link is not an HTML page"}
   val bytes=it.inputStream.readNBytes(1024*1024+1)
   require(bytes.size<=1024*1024){"Page is too large to scan"}
   bytes.toString(Charsets.UTF_8)
  }
  val images=linkedSetOf<String>()
  android.text.Html.fromHtml(html,android.text.Html.FROM_HTML_MODE_LEGACY,android.text.Html.ImageGetter { src->
   if(images.size<100)runCatching{Safety.url(java.net.URI(url).resolve(src).toString())}.getOrNull()?.let{images.add(it)}
   null
  },null)
  return JSONArray(images.toList())
 }
 fun imageLink(url:String)=Regex("(?i)\\.(jpg|jpeg|png|webp|gif|avif)(?:\\?|$)").containsMatchIn(url)
 private fun formatsOf(info:JSONObject):JSONArray {
  val supplied=info.optJSONArray("formats")
  val formats=if(supplied!=null && supplied.length()>0)supplied else if(info.optString("url").isNotBlank())JSONArray().put(info) else return JSONArray()
  val result=JSONArray()
  for(i in 0 until minOf(formats.length(),500)){
   val f=JSONObject(formats.getJSONObject(i).toString())
   if(!f.has("format_id"))f.put("format_id","source")
   // Generic direct-file extractors often omit codecs even inside a formats array.
   f.put("vcodec",MediaHints.videoCodec(if(f.isNull("vcodec"))null else f.optString("vcodec"),f.optString("ext")))
   if(f.isNull("acodec") || f.optString("acodec").isBlank())f.put("acodec","unknown")
   result.put(f)
  }
  return result
 }
 private fun inspectSource(id:String) {
  val row=Store.get(id);val url=Safety.publicUrl(row.getString("url"))
  if(imageLink(url)) {
   Store.update(id){it.put("title",Uri.parse(url).lastPathSegment?:"Image").put("info",JSONObject().put("duration",0).put("thumbnail",url).put("directImage",true).put("formats",JSONArray())).put("status","ready").put("error","");it.getJSONObject("options").put("output","image")};return
  }
  init(Store.context)
  val req=request(url).apply {addOption("--dump-single-json");addOption("--skip-download")}
  val info=JSONObject(NativeEngine.getInstance().execute(req,id,null).out)
  stopped(id)
  require(!info.optBoolean("is_live")){"Live streams are not supported in this release"}
  val formats=formatsOf(info)
  val compact=JSONArray()
  for(i in 0 until minOf(formats.length(),500)) {
   val f=formats.getJSONObject(i);if(f.optBoolean("has_drm") || runCatching{Safety.formatId(f.optString("format_id"))}.isFailure)continue
   val item=JSONObject();for(k in listOf("format_id","url","ext","height","width","fps","acodec","vcodec","language","format_note","filesize","filesize_approx","abr","tbr","protocol","http_headers")){if(f.has(k)&&!f.isNull(k))item.put(k,f.get(k))};compact.put(item)
  }
  val clean=JSONObject().put("fetchedAt",System.currentTimeMillis()).put("formats",compact).put("duration",info.optDouble("duration",0.0)).put("thumbnail",info.optString("thumbnail")).put("thumbnails",info.optJSONArray("thumbnails")?:JSONArray()).put("subtitles",JSONObject().apply{info.optJSONObject("subtitles")?.keys()?.forEach{put(it,true)}}).put("automatic_captions",JSONObject().apply{info.optJSONObject("automatic_captions")?.keys()?.forEach{put(it,true)}}).put("http_headers",info.optJSONObject("http_headers")?:JSONObject())
  val last=row.optDouble("pasteLast",0.0)
  if(last>0)require(clean.optDouble("duration")>0){"Source duration is needed for a last-seconds clip"}
  val audioOnly=compact.length()>0 && (0 until compact.length()).all{compact.getJSONObject(it).optString("vcodec")=="none"}
  clean.put("audioOnly",audioOnly)
  Store.update(id){if(audioOnly && it.getJSONObject("options").optString("output")=="video")it.getJSONObject("options").put("output","audio").put("targetMode","")
   if(last>0){val duration=clean.getDouble("duration");it.getJSONObject("options").put("start",(duration-last).coerceAtLeast(0.0)).put("end",duration);it.remove("pasteLast")};it.put("title",info.optString("title","Media").take(250)).put("info",clean).put("status","ready").put("error","")}
 }
 fun playlist(url:String,id:String?=null):List<String> {
  init(Store.context)
  val req=EngineRequest(Safety.publicUrl(url)).apply {addOption("--downloader","native");addOption("--hls-prefer-native");addOption("--progress-delta",1);addOption("--postprocessor-args","ffmpeg_i:-protocol_whitelist file,pipe -format_whitelist mov,matroska,webm,mpegts,mpegvideo,mp3,aac,ogg,wav,flac,mjpeg,jpeg_pipe,png_pipe,webp_pipe,srt,webvtt,ass");addOption("--external-downloader-args","ffmpeg_i:-protocol_whitelist file,pipe");addOption("--no-plugin-dirs");addOption("--no-remote-components");addOption("--no-exec");addOption("--ignore-config");addOption("--flat-playlist");addOption("--dump-single-json");addOption("--skip-download");addOption("--playlist-end",100);addOption("--socket-timeout",20)}
  val entries=JSONObject(NativeEngine.getInstance().execute(req,id).out).optJSONArray("entries")?:error("No playlist entries found")
  return (0 until minOf(entries.length(),100)).mapNotNull {i->val f=entries.optJSONObject(i)?:return@mapNotNull null;val link=f.optString("webpage_url").ifBlank{f.optString("url")};runCatching{Safety.url(link)}.getOrNull()}
 }
 fun cancel(id:String) {stopped.add(id);runCatching{NativeEngine.getInstance().destroyProcessById(id)}}
 private fun stopped(id:String){if(stopped.contains(id))throw InterruptedException("Paused")}
 fun connect(raw:String,range:Long=0)=SafeHttp.open(raw,range)
 private fun imageDownload(id:String,url:String,target:File,format:String):File {
  val connection=connect(url)
  try {
   val mime=connection.contentType.orEmpty().substringBefore(';')
   require(mime.startsWith("image/")){"The server did not return an image"}
   val ext=when(mime){"image/jpeg"->"jpg";"image/png"->"png";"image/webp"->"webp";"image/gif"->"gif";"image/avif"->"avif";else->error("Unsupported image type")}
   val file=File(target,"image.$ext");connection.inputStream.use{input->file.outputStream().use{output->val bytes=ByteArray(65536);var total=0L;while(true){stopped(id);val count=input.read(bytes);if(count<0)break;total+=count;require(total<=100*1024*1024){"Image exceeds 100 MB"};output.write(bytes,0,count)}}}
   if(format=="original"||format==ext)return file
   val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true};BitmapFactory.decodeFile(file.path,bounds)
   require(bounds.outWidth>0 && bounds.outHeight>0 && bounds.outWidth.toLong()*bounds.outHeight<=16_000_000){"Image too large to convert safely"}
   val bitmap=BitmapFactory.decodeFile(file.path)?:error("Cannot decode this image")
   val out=File(target,"converted.$format");out.outputStream().use{stream->require(bitmap.compress(when(format){"jpg"->Bitmap.CompressFormat.JPEG;"png"->Bitmap.CompressFormat.PNG;else->Bitmap.CompressFormat.WEBP},95,stream))};bitmap.recycle();file.delete();return out
  } finally {connection.disconnect()}
 }
 private fun downloadSource(id:String) {
  stopped(id)
  val row=Store.get(id);val options=row.getJSONObject("options");val info=row.optJSONObject("info")?:error("Fetch the link first")
  val directory=File(Store.folder(id),"g${row.optInt("generation")}").apply{mkdirs()}
  require(directory.usableSpace>150*1024*1024){"Not enough free storage"}
  val output=options.getString("output")
  if(output=="image") {
   val image=options.optString("imageUrl").ifBlank{if(info.optBoolean("directImage"))row.getString("url") else info.optString("thumbnail")}
   require(image.isNotBlank()){ "No image is available" }
   ExportTarget.image(imageDownload(id,image,directory,if(options.optString("targetMode").isBlank())options.getString("imageOutput") else "original"),options)
  } else {
   init(Store.context)
   val request=request(row.getString("url"))
   request.addOption("--concurrent-fragments",3);request.addOption("--newline");request.addOption("--continue");request.addOption("--restrict-filenames");request.addOption("--no-mtime")
   request.addOption("-o",File(directory,"media.%(ext)s").path)
   request.addOption("--max-filesize","10G")
   val rate=Store.settings.optInt("speedLimit")
   if(rate>0)request.addOption("--limit-rate",rate.toString()+"K")
   if(options.optBoolean("autoSubtitles"))request.addOption("--write-auto-subs")
   if(options.optBoolean("embedSubs") && output=="video")request.addOption("--embed-subs")
   if(options.optBoolean("embedMetadata"))request.addOption("--embed-metadata")
   val v=Safety.formatId(options.getString("videoFormat"));val a=Safety.formatId(options.getString("audioTrack"))
   val formats=info.getJSONArray("formats");val selected=(0 until formats.length()).map{formats.getJSONObject(it)}.find{it.optString("format_id")==v}
   if(output=="audio") {
    request.addOption("-x")
    request.addOption("-f",a.ifBlank{"bestaudio/best"})
    if(options.getString("audioOutput")!="original") {request.addOption("-x");request.addOption("--audio-format",options.getString("audioOutput"));request.addOption("--audio-quality",if(options.getInt("bitrate")==0)"0" else "${options.getInt("bitrate")}K")}
   } else {
    require(a.isBlank() || v.isBlank() || selected?.optString("acodec","none")=="none" || a==v){"Choose a video-only resolution to use a separate audio track"}
    val selector=if(v.isBlank()) if(a.isBlank()) "bestvideo+bestaudio/best" else "bestvideo+$a" else if(selected?.optString("acodec","none")=="none") "$v+${a.ifBlank{"bestaudio"}}/$v" else v
    request.addOption("-f",selector)
    val container=options.getString("container");if(container!="auto"){request.addOption("--merge-output-format",container);request.addOption("--remux-video",container)}
   }
   val start=options.getDouble("start");val end=options.getDouble("end");Safety.range(start,end,info.optDouble("duration",0.0))

   if(options.optBoolean("thumbnail")){request.addOption("--write-thumbnail");request.addOption("--convert-thumbnails",options.optString("thumbFormat","jpg"))}
   if(options.optBoolean("subtitles")||options.optBoolean("autoSubtitles")||options.optBoolean("embedSubs")){if(options.optBoolean("subtitles")||options.optBoolean("embedSubs"))request.addOption("--write-subs");request.addOption("--sub-langs",options.getString("subtitleLanguage"));request.addOption("--convert-subs","srt")}
   NativeEngine.getInstance().execute(request,id){progress,_,line->stopped(id);Store.progress(id,progress,line)}

  }
  stopped(id)
  // Keep downloaded source intact: retries must not trim or transcode an already processed clip.
  val custom=options.optString("targetMode").isNotBlank()
  val processing=output!="image" && (custom || options.getDouble("start")>0 || options.getDouble("end")>0 || (output=="video" && row.optBoolean("editorCompatible")))
  val ready=if(processing) File(directory,"ready").apply{mkdirs()} else directory
  if(processing){
  for(old in ready.listFiles().orEmpty()){require(old.canonicalFile.parentFile==ready.canonicalFile && !java.nio.file.Files.isSymbolicLink(old.toPath()));check(old.isFile && old.delete())}
  val originals=directory.listFiles().orEmpty().filter{Safety.safeExport(it,directory)}
  require(directory.usableSpace>originals.sumOf{it.length()}+128L*1024*1024){"Not enough space to prepare the download"}
  for(source in originals){stopped(id);source.copyTo(File(ready,source.name))}
  
   val start=options.getDouble("start");val end=options.getDouble("end")
   if(start>0 || end>0){
    for(sub in ready.listFiles().orEmpty().filter{it.extension=="srt"}){
     require(sub.length()<=4000000){"Subtitle track too large to trim"}
     val cues=MediaTools.captions(sub.readText(),start,end)
     if(cues.isEmpty())check(sub.delete()) else sub.writeText(MediaTools.render(cues,false))
    }
    stopped(id);Store.progress(id,100f,"Preparing selected clip…");NativeEngine.trim(ready,start,end,options.optBoolean("accurate"),id)}
   if(custom){stopped(id);Store.progress(id,100f,"Preparing custom export…");ExportTarget.encode(ready,id,options,(end.takeIf{it>0}?:info.optDouble("duration",0.0))-start)}else if(output=="video" && row.optBoolean("editorCompatible")){stopped(id);Store.progress(id,100f,"Preparing PC-compatible MP4…");NativeEngine.editorVideo(ready,id)}
  }
  stopped(id)
  val files=ready.listFiles().orEmpty().filter{Safety.safeExport(it,ready)}
  require(files.isNotEmpty()){"No supported media file was produced"}
  val exports=JSONArray()
  for(file in files){stopped(id);exports.put(JSONObject().put("uri",publish(file,options.optString("filename").ifBlank{row.optString("title")},id).toString()).put("name",file.name).put("path",file.path).put("bytes",file.length()))}
  Store.update(id){val key=if(options.optDouble("start")>0||options.optDouble("end")>0)"clipCount" else "fullCount";it.put(key,it.optInt(key)+1).put("completedAt",System.currentTimeMillis()).put("status","completed").put("progress",100).put("files",exports).put("detail","Saved").put("error","")}
 }
 fun publish(file:File,title:String,id:String):Uri {
  require(Safety.safeExport(file,file.parentFile!!)){"Unsupported output file"}
  val context=Store.context;val name="${Safety.name(title)}-${id.take(6)}-${file.name}"
  val mime=android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase())?:"application/octet-stream"
  val folder=Store.get(id).getJSONObject("options").optString("folder").ifBlank{Store.settings.optString("folder")}
  if(folder.isNotBlank()) {
   val tree=DocumentFile.fromTreeUri(context,Uri.parse(folder))?:error("Choose your download folder again")
   val target=tree.createFile(mime,name)?:error("Cannot create file in selected folder")
   try {context.contentResolver.openOutputStream(target.uri,"w")!!.use{output->file.inputStream().use{it.copyTo(output)}}}catch(e:Exception){target.delete();throw e}
   return target.uri
  }
  if(Build.VERSION.SDK_INT>=29) {
   val values=ContentValues().apply{put(MediaStore.Downloads.DISPLAY_NAME,name);put(MediaStore.Downloads.MIME_TYPE,mime);put(MediaStore.Downloads.RELATIVE_PATH,"Download/Beast Downloader by RV");put(MediaStore.Downloads.IS_PENDING,1)}
   val uri=context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values)?:error("Cannot save download")
   try {context.contentResolver.openOutputStream(uri)!!.use{out->file.inputStream().use{it.copyTo(out)}};context.contentResolver.update(uri,ContentValues().apply{put(MediaStore.Downloads.IS_PENDING,0)},null,null)}catch(e:Exception){context.contentResolver.delete(uri,null,null);throw e}
   return uri
  }
  return androidx.core.content.FileProvider.getUriForFile(context,"${context.packageName}.files",file)
 }
 fun preview(id:String,limit:Int=0):JSONObject {
  val row=Store.get(id);val info=row.optJSONObject("info")?:error("Fetch first")
  val options=row.getJSONObject("options")
  if(info.optBoolean("directImage") || options.optString("output")=="image")return JSONObject().put("image",Safety.publicUrl(options.optString("imageUrl").ifBlank{info.optString("thumbnail")}))
  // Fresh inspection results already contain the preview streams.
  val age=System.currentTimeMillis()-info.optLong("fetchedAt")
  val response=if(age in 0L..60000L) info else {init(Store.context);JSONObject(NativeEngine.getInstance().execute(request(row.getString("url")).apply{addOption("--dump-single-json");addOption("--skip-download")},"preview-$id",null).out)}
  val fs=formatsOf(response)
  val usable=(0 until fs.length()).map{fs.getJSONObject(it)}.filter{it.optString("url").startsWith("https://") && !it.optBoolean("has_drm")}
  val videos=usable.filter{it.optString("vcodec","none")!="none"};val audios=usable.filter{it.optString("vcodec","none")=="none" && it.optString("acodec","none")!="none"}
  val selectedVideo=if(limit>0)null else videos.find{it.optString("format_id")==options.optString("videoFormat")}
  val candidates=if(options.optString("audioTrack").isNotBlank())videos.filter{it.optString("acodec","none")=="none"} else videos
  val ceiling=if(limit>0)limit else 1080
  fun edge(f:JSONObject)=minOf(f.optInt("height",Int.MAX_VALUE),f.optInt("width",Int.MAX_VALUE))
  val video=selectedVideo ?: candidates.filter{edge(it)<=ceiling}.maxByOrNull{edge(it)} ?: candidates.minByOrNull{edge(it)} ?: videos.firstOrNull()
  val audio=audios.find{it.optString("format_id")==options.optString("audioTrack")} ?: audios.maxByOrNull{it.optDouble("abr",0.0)}
  val result=JSONObject().put("headers",response.optJSONObject("http_headers")?:JSONObject())
  if(options.optString("output")=="audio")result.put("video",Safety.publicUrl((audio?:video?:error("No playable audio")).getString("url")))
  else {require(options.optString("audioTrack").isBlank() || video?.optString("acodec","none")=="none" || options.optString("audioTrack")==video?.optString("format_id")){"Choose a video-only resolution to preview a separate audio track"};result.put("video",Safety.publicUrl((video?:error("No playable video")).getString("url")));if(video.optString("acodec","none")=="none" && audio!=null)result.put("audio",Safety.publicUrl(audio.getString("url")))}
  return result
 }
}
