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
  if(since!=revision)result.put("items",JSONArray(all()))
  return result
 }
 @Synchronized fun all():List<JSONObject> = rows.values.map {JSONObject(it.toString())}
 @Synchronized fun get(id:String):JSONObject = JSONObject((rows[id]?:error("Item no longer exists")).toString())
 @Synchronized fun update(id:String,change:(JSONObject)->Unit) { val row=rows[id]?:return;change(row);save() }
 @Synchronized fun progress(id:String,value:Float,line:String) {rows[id]?.put("progress",value.toDouble())?.put("detail",line.takeLast(250));revision++}
 @Synchronized fun add(url:String,start:Double=0.0,end:Double=0.0,last:Double=0.0,persist:Boolean=true):String {
  require(rows.size<2000){"Queue limit reached. Remove completed items first."}
  rows.values.find {it.optString("url")==url && it.optDouble("pasteLast",0.0)==last && it.getJSONObject("options").optDouble("start")==start && it.getJSONObject("options").optDouble("end")==end && it.optString("status")!="completed"}?.let{return it.getString("id")}
  val id=UUID.randomUUID().toString();rows[id]=JSONObject().put("id",id).put("pasteLast",last).put("url",Safety.url(url)).put("title",java.net.URI(url).host).put("status","pending").put("progress",0).put("selected",true).put("options",JSONObject().put("output","video").put("videoFormat","").put("audioTrack","").put("audioOutput","mp3").put("bitrate",192).put("container","auto").put("imageOutput","original").put("imageUrl","").put("start",start).put("end",end).put("thumbnail",false).put("subtitles",false).put("subtitleLanguage","en").put("accurate",true));if(persist)save();return id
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
  require(row.optString("status") !in listOf("downloading","fetching","queued")){"Pause before changing the link"}
  row.put("url",url).put("title",java.net.URI(url).host).put("status","pending").put("progress",0).put("detail","").put("error","").put("generation",row.optInt("generation")+1)
  row.remove("info");row.remove("files");row.remove("pasteLast")
  row.getJSONObject("options").put("videoFormat","").put("audioTrack","").put("imageUrl","").put("output","video").put("start",0).put("end",0)
  save()
 }
 @Synchronized fun remove(id:String) {require(rows[id]?.optString("status") !in listOf("downloading","fetching","queued")){"Pause before removing"};rows.remove(id);save()}
 fun folder(id:String):File { require(Regex("[0-9a-f-]{36}").matches(id));return File(context.filesDir,"exports/$id").apply{mkdirs()} }
 fun metadata(id:String):JSONObject = get(id).optJSONObject("info")?:error("Fetch this link first")
 @Synchronized fun patch(id:String,patch:JSONObject) {
  val row=rows[id]?:error("Missing item");require(row.optString("status") !in listOf("downloading","queued","fetching")){"Pause before editing"}
  val old=row.getJSONObject("options");val next=JSONObject(old.toString())
  val allowed=setOf("output","videoFormat","audioTrack","audioOutput","bitrate","container","imageOutput","imageUrl","start","end","thumbnail","subtitles","subtitleLanguage","accurate")
  for(k in patch.keys()) {require(k in allowed);next.put(k,patch.get(k))}
  require(next.getString("output") in Safety.formats && next.getString("audioOutput") in Safety.audio && next.getString("container") in Safety.containers && next.getString("imageOutput") in Safety.images)
  require(next.getInt("bitrate") in listOf(0,128,192,256,320))
  require(Regex("[a-zA-Z0-9,-]{1,32}").matches(next.getString("subtitleLanguage")))
  Safety.range(next.getDouble("start"),next.getDouble("end"),row.optJSONObject("info")?.optDouble("duration",0.0)?:0.0)
  val info=row.optJSONObject("info")
  if(info?.optBoolean("directImage")==true) require(next.getString("output")=="image"){"This link contains an image"}
  val imageUrl=next.optString("imageUrl")
  if(imageUrl.isNotBlank()){val thumbnails=info?.optJSONArray("thumbnails")?:JSONArray();require(imageUrl==info?.optString("thumbnail") || (0 until thumbnails.length()).any{thumbnails.getJSONObject(it).optString("url")==imageUrl}){"Unavailable image size"};Safety.url(imageUrl)}
  val formats=info?.optJSONArray("formats")?:JSONArray()
  for(key in listOf("videoFormat","audioTrack")){val value=Safety.formatId(next.optString(key));require(value.isEmpty() || (0 until formats.length()).any{formats.getJSONObject(it).optString("format_id")==value}){"Unavailable format"}}
  // Changed settings must not resume incompatible partial output from an older selection.
  if(old.toString()!=next.toString()) row.put("generation",row.optInt("generation")+1)
  row.put("options",next);save()
 }
}
