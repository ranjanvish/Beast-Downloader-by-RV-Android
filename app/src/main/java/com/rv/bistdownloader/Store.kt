package com.rv.bistdownloader

import android.content.Context
import android.util.AtomicFile
import org.json.JSONObject
import org.json.JSONArray
import java.io.File
import java.util.UUID

object Store {
 lateinit var context: Context
 private val rows=linkedMapOf<String,JSONObject>()
 private lateinit var disk: AtomicFile
 @Volatile var revision=0L
 var settings=JSONObject()
 @Synchronized fun init(c:Context) {
  context=c.applicationContext;disk=AtomicFile(File(c.filesDir,"downloads.json"))
  runCatching { val root=JSONObject(disk.openRead().bufferedReader().use{it.readText()});settings=root.optJSONObject("settings")?:JSONObject();val items=root.optJSONArray("items")?:JSONArray();for(i in 0 until items.length()){val row=items.getJSONObject(i);if(row.optString("status") in listOf("downloading","queued","fetching")){row.put("status","paused");row.put("error","Interrupted. Tap Resume or Refresh.")};rows[row.getString("id")]=row} }
 }
 @Synchronized fun save() { val root=JSONObject().put("settings",settings).put("items",JSONArray(rows.values.toList()));val stream=disk.startWrite();try {stream.write(root.toString().toByteArray());disk.finishWrite(stream)}catch(e:Exception){disk.failWrite(stream);throw e};revision++ }
 @Synchronized fun snapshot(since:Long):JSONObject {
  val result=JSONObject().put("revision",revision)
  if(since!=revision)result.put("items",JSONArray(all().onEach{row->
   val info=row.optJSONObject("info")?:return@onEach
   info.remove("http_headers");info.remove("automatic_captions");info.remove("subtitles")
   val fs=info.optJSONArray("formats")?:return@onEach
   for(i in 0 until fs.length()){fs.getJSONObject(i).remove("url");fs.getJSONObject(i).remove("http_headers")}
  }))
  return result
 }
 @Synchronized fun all():List<JSONObject> = rows.values.map {JSONObject(it.toString())}
 @Synchronized fun get(id:String):JSONObject = JSONObject((rows[id]?:error("Item no longer exists")).toString())
 @Synchronized fun update(id:String,change:(JSONObject)->Unit) { val row=rows[id]?:return;change(row);save() }
 @Synchronized fun progress(id:String,value:Float,line:String) {rows[id]?.put("progress",value.toDouble())?.put("detail",line.takeLast(250));revision++}
 @Synchronized fun add(url:String,start:Double=0.0,end:Double=0.0,last:Double=0.0,persist:Boolean=true):String {
  require(rows.size<2000){"Queue limit reached. Remove completed items first."}
  rows.values.find {it.optString("url")==url && it.optDouble("pasteLast",0.0)==last && it.getJSONObject("options").optDouble("start")==start && it.getJSONObject("options").optDouble("end")==end && it.optString("status")!="completed"}?.let{return it.getString("id")}
  val id=UUID.randomUUID().toString();rows[id]=JSONObject().put("id",id).put("pasteLast",last).put("url",Safety.url(url)).put("title",java.net.URI(url).host).put("status","pending").put("progress",0).put("selected",true).put("options",JSONObject().put("output","video").put("videoFormat","").put("audioTrack","").put("audioOutput","original").put("bitrate",0).put("container","auto").put("imageOutput","original").put("imageUrl","").put("start",start).put("end",end).put("thumbnail",false).put("subtitles",false).put("subtitleLanguage","en").put("accurate",true));if(persist)save();return id
 }
 @Synchronized fun addBatch(entries:JSONArray):JSONArray{
  require(entries.length() in 1..100 && rows.size+entries.length()<=2000){"Paste up to 100 links or clips within the queue limit"}
  val values=(0 until entries.length()).map{entries.getJSONObject(it)}
  for(entry in values){
   Safety.url(entry.getString("url"))
   Safety.range(entry.getDouble("start"),entry.getDouble("end"),0.0)
   val last=entry.getDouble("last")
   require(last.isFinite() && last>=0 && (last==0.0 || (entry.getDouble("start")==0.0 && entry.getDouble("end")==0.0)))
  }
  val ids=linkedSetOf<String>()
  for(entry in values)ids.add(add(entry.getString("url"),entry.getDouble("start"),entry.getDouble("end"),entry.getDouble("last"),false))
  save()
  return JSONArray(ids.filter{rows[it]?.optString("status") !in listOf("downloading","queued","ready","fetching")})
 }
 @Synchronized fun subscription(url:String,remove:Boolean){
  val link=Safety.url(url)
  val feeds=settings.optJSONObject("subscriptions")?:JSONObject()
  if(remove)feeds.remove(link) else if(!feeds.has(link)){require(feeds.length()<100){"Subscription limit reached"};feeds.put(link,JSONArray())}
  settings.put("subscriptions",feeds);save()
 }
 @Synchronized fun importFeed(url:String,links:List<String>):JSONArray{
  val feeds=settings.getJSONObject("subscriptions")
  val previous=feeds.getJSONArray(url)
  val seen=(0 until previous.length()).map{previous.getString(it)}.toSet()
  val latest=links.distinct()
  val fresh=latest.filter{it !in seen && rows.values.none{row->row.optString("url")==it}}
  require(rows.size+fresh.size<=2000){"Queue limit reached"}
  val ids=fresh.map{add(it,persist=false)}
  feeds.put(url,JSONArray((latest+seen).distinct().take(1000)));save()
  return JSONArray(ids)
 }
 @Synchronized fun relink(id:String,raw:String){
  val url=Safety.url(raw)
  val row=rows[id]?:error("Item no longer exists")
  require(!Engine.isWorking(id)){"Wait for the current operation to stop"}
  require(row.optString("status") !in listOf("downloading","fetching","queued")){"Pause before changing the link"}
  row.put("url",url).put("title",java.net.URI(url).host).put("status","pending").put("progress",0).put("detail","").put("error","").put("generation",row.optInt("generation")+1)
  row.getJSONObject("options").put("targetMode","");row.remove("info");row.remove("files");row.remove("pasteLast")
  row.getJSONObject("options").put("videoFormat","").put("audioTrack","").put("imageUrl","").put("output","video").put("start",0).put("end",0)
  save()
 }
 @Synchronized fun remove(id:String) {require(!Engine.isWorking(id) && rows[id]?.optString("status") !in listOf("downloading","fetching","queued")){"Pause before removing"};rows.remove(id);save()}
 fun folder(id:String):File { require(Regex("[0-9a-f-]{36}").matches(id));return File(context.filesDir,"exports/$id").apply{mkdirs()} }
 fun metadata(id:String):JSONObject = get(id).optJSONObject("info")?:error("Fetch this link first")


 @Synchronized fun addImages(urls:JSONArray):JSONArray {
  require(urls.length() in 1..100 && rows.size+urls.length()<=2000)
  val links=(0 until urls.length()).map{Safety.url(urls.getString(it))}.distinct()
  val ids=JSONArray()
  for(url in links){
   val id=add(url,persist=false)
   val row=rows.getValue(id)
   if(row.optString("status") in listOf("fetching","queued","downloading") || Engine.isWorking(id))continue
   row.put("title",android.net.Uri.parse(url).lastPathSegment?:"Image").put("info",JSONObject().put("duration",0).put("directImage",true).put("thumbnail",url).put("formats",JSONArray())).put("status","ready").put("error","")
   row.getJSONObject("options").put("output","image")
   ids.put(id)
  }
  save()
  return ids
 }
 @Synchronized fun createClips(id:String,ranges:JSONArray):Int {
  val source=get(id)
  require(source.optJSONObject("info")!=null && source.getJSONObject("options").getString("output")!="image")
  require(ranges.length() in 1..100 && rows.size+ranges.length()<=2000)
  val copies=(0 until ranges.length()).map { index ->
   val range=ranges.getJSONObject(index)
   val start=range.getDouble("start")
   val end=range.getDouble("end")
   Safety.range(start,end,source.getJSONObject("info").optDouble("duration"))
   require(end>0){"Each clip needs an end time"}
   val copy=JSONObject(source.toString())
   copy.put("id",UUID.randomUUID().toString()).put("status","ready").put("progress",0).put("generation",0).put("selected",true).put("error","").put("detail","")
   copy.remove("fullCount");copy.remove("clipCount");copy.remove("completedAt");copy.remove("files");copy.remove("pasteLast")
   copy.getJSONObject("options").put("start",start).put("end",end)
   copy
  }
  for(copy in copies)rows[copy.getString("id")]=copy
  save()
  return copies.size
 }
 @Synchronized fun clearFinished():Int {
  val ids=rows.values.filter{it.optString("status") in listOf("completed","cancelled") && !Engine.isWorking(it.getString("id"))}.map{it.getString("id")}
  ids.forEach{rows.remove(it)}
  save()
  return ids.size
 }
 @Synchronized fun bulkPatch(ids:JSONArray,patch:JSONObject,height:Int):Int {
  require(ids.length() in 1..2000 && height in listOf(-1,0,480,720,1080,2160))
  require(patch.keys().asSequence().all{it in setOf("output","container","audioOutput","imageOutput","bitrate","folder","imageEdge","thumbnail","thumbFormat","accurate","subtitleLanguage","subtitles","audioLanguage")})
  val originals=linkedMapOf<String,JSONObject>()
  try {
   for(i in 0 until ids.length()) {
    val id=ids.getString(i)
    val row=get(id)
    require(row.has("info")){"Fetch all selected items first"}
    originals.putIfAbsent(id,row)
    val change=JSONObject(patch.toString())
    
    val info=row.getJSONObject("info")
    if(info.optBoolean("directImage"))change.put("output","image")
    val edgeLimit=change.optInt("imageEdge",-1);change.remove("imageEdge")
    if(edgeLimit>=0){
     val thumbs=info.optJSONArray("thumbnails")?:JSONArray()
     val sorted=(0 until thumbs.length()).map{thumbs.getJSONObject(it)}.filter{it.optString("url").startsWith("https://") && it.optInt("width")>0}.sortedByDescending{it.optInt("width")}
     val chosen=if(edgeLimit==0)sorted.firstOrNull() else sorted.firstOrNull{it.optInt("width")<=edgeLimit}?:sorted.lastOrNull()
     if(chosen!=null)change.put("imageUrl",chosen.getString("url"))
    }
    if(height>=0 && (change.optString("output").ifBlank{row.getJSONObject("options").getString("output")})=="video"){
     val formats=row.getJSONObject("info").getJSONArray("formats")
     val videos=(0 until formats.length()).map{formats.getJSONObject(it)}.filter{it.optString("vcodec","none")!="none"}
     fun edge(f:JSONObject)=minOf(f.optInt("height",Int.MAX_VALUE),f.optInt("width",Int.MAX_VALUE))
     val sorted=videos.sortedByDescending{edge(it)}
     val selected=if(height==0)sorted.firstOrNull() else sorted.firstOrNull{edge(it)<=height}?:sorted.lastOrNull()
     change.put("videoFormat",selected?.getString("format_id")?:"").put("audioTrack","")
    }
    val language=change.optString("audioLanguage");change.remove("audioLanguage")
    if(language.isNotBlank()){
     val fs=info.getJSONArray("formats")
     val track=(0 until fs.length()).map{fs.getJSONObject(it)}.filter{it.optString("vcodec")=="none" && it.optString("acodec","none")!="none" && it.optString("language").substringBefore('-').equals(language,true)}.maxByOrNull{it.optDouble("abr",0.0)}
     if(track!=null){change.put("audioTrack",track.getString("format_id"))
      val v=change.optString("videoFormat",row.getJSONObject("options").optString("videoFormat"))
      if((0 until fs.length()).any{fs.getJSONObject(it).optString("format_id")==v && fs.getJSONObject(it).optString("acodec","none")!="none"})change.put("videoFormat","")
     }
    }
    patch(id,change,persist=false)
   }
  } catch(error:Exception) {
   for((id,row) in originals)rows[id]=row
   throw error
  }
  save()
  return originals.size
 }
 @Synchronized fun patch(id:String,patch:JSONObject,persist:Boolean=true) {
  val row=rows[id]?:error("Missing item");require(!Engine.isWorking(id) && row.optString("status") !in listOf("downloading","queued","fetching")){"Pause before editing"}
  val old=row.getJSONObject("options");val next=JSONObject(old.toString())
  val allowed=setOf("output","videoFormat","audioTrack","audioOutput","bitrate","container","imageOutput","imageUrl","start","end","thumbnail","subtitles","subtitleLanguage","accurate","autoSubtitles","embedSubs","embedMetadata","filename","folder","targetMode","targetValue","thumbFormat")
  for(k in patch.keys()) {require(k in allowed);next.put(k,patch.get(k))}
  require(next.getString("output") in Safety.formats && next.getString("audioOutput") in Safety.audio && next.getString("container") in Safety.containers && next.getString("imageOutput") in Safety.images)
  require(next.getInt("bitrate") in listOf(0,64,80,96,112,128,160,192,224,256,320))
  require(Regex("[a-zA-Z0-9,-]{1,32}").matches(next.getString("subtitleLanguage")))
  Safety.range(next.getDouble("start"),next.getDouble("end"),row.optJSONObject("info")?.optDouble("duration",0.0)?:0.0)
  if(old.optString("output")!=next.optString("output") && !patch.has("targetMode"))next.put("targetMode","")
  require(next.optString("thumbFormat","jpg") in setOf("jpg","png","webp"))
  ExportTarget.validate(next,(next.optDouble("end").takeIf{it>0}?:row.optJSONObject("info")?.optDouble("duration",0.0)?:0.0)-next.optDouble("start"))
  val filename=next.optString("filename")
  require(filename.length<=100 && (filename.isBlank() || Safety.name(filename)==filename)){"Use a filename without slashes or special characters"}
  val folder=next.optString("folder")
  require(folder.isBlank() || context.contentResolver.persistedUriPermissions.any{it.uri.toString()==folder && it.isWritePermission}){"Choose a writable folder"}
  val info=row.optJSONObject("info")
  if(info?.optBoolean("directImage")==true) require(next.getString("output")=="image"){"This link contains an image"}
  val imageUrl=next.optString("imageUrl")
  if(imageUrl.isNotBlank()){val thumbnails=info?.optJSONArray("thumbnails")?:JSONArray();require(imageUrl==info?.optString("thumbnail") || (0 until thumbnails.length()).any{thumbnails.getJSONObject(it).optString("url")==imageUrl}){"Unavailable image size"};Safety.url(imageUrl)}
  val formats=info?.optJSONArray("formats")?:JSONArray()
  for(key in listOf("videoFormat","audioTrack")){val value=Safety.formatId(next.optString(key));require(value.isEmpty() || (0 until formats.length()).any{formats.getJSONObject(it).optString("format_id")==value}){"Unavailable format"}}
  // Changed settings must not resume incompatible partial output from an older selection.
  if(old.toString()!=next.toString()) row.put("generation",row.optInt("generation")+1)
  row.put("options",next);if(persist)save()
 }
}
