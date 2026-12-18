package com.rv.bistdownloader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

object ExportTarget {
 fun validate(o:JSONObject,seconds:Double){
  val mode=o.optString("targetMode")
  if(mode.isBlank())return
  val value=o.optDouble("targetValue",0.0)
  if(o.getString("output")=="image"){
   require(value.isFinite() && (mode=="mb" && value in .01..100.0 || mode in listOf("width","height") && value in 1.0..8192.0 && value%1==0.0)){"Use 0.01–100 MB or a side of 1–8192 pixels"}
  }else MediaTools.rate(mode,value,seconds,o.getString("output")=="audio")
 }
 fun encode(directory:File,id:String,o:JSONObject,seconds:Double){
  val audio=o.getString("output")=="audio"
  val rate=MediaTools.rate(o.getString("targetMode"),o.getDouble("targetValue"),seconds,audio)
  val file=directory.listFiles().orEmpty().firstOrNull{it.name.startsWith("media.") && it.extension in setOf("mp4","mkv","webm","mov","mp3","wav","m4a","aac","opus","ogg","flac") && Safety.safeExport(it,directory)}?:error("No media to encode")
  val ext=if(audio)"mp3" else "mp4"
  val target=File(directory,"target."+ext)
  val args=mutableListOf(File(Store.context.applicationInfo.nativeLibraryDir,"libffmpeg.so").path,"-nostdin","-loglevel","error","-y","-protocol_whitelist","file,pipe","-format_whitelist","mov,matroska,webm,mpegts,mpegvideo,mp3,aac,ogg,wav,flac","-i",file.path)
  if(audio)args.addAll(listOf("-vn","-c:a","libmp3lame","-b:a",rate.toString()+"k"))
  else{
   val sound=minOf(128,rate/4)
   args.addAll(listOf("-map","0:V:0","-map","0:a:0?","-vf","pad=ceil(iw/2)*2:ceil(ih/2)*2","-c:v","libx264","-pix_fmt","yuv420p","-preset","veryfast","-b:v",(rate-sound).toString()+"k","-c:a","aac","-b:a",sound.toString()+"k","-movflags","+faststart"))
  }
  args.add(target.path);NativeEngine.execute(EngineRequest("",args),id)
  require(Safety.safeExport(target,directory)){"Export failed"}
  val dest=File(directory,"media."+ext)
  android.system.Os.rename(target.path,dest.path)
  if(file!=dest)check(file.delete())
 }
 fun image(source:File,o:JSONObject){
  val mode=o.optString("targetMode")
  if(mode.isBlank())return
  val value=o.getDouble("targetValue")
  val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
  BitmapFactory.decodeFile(source.path,bounds)
  require(bounds.outWidth>0 && bounds.outHeight>0 && bounds.outWidth.toLong()*bounds.outHeight<=16000000){"Image too large to resize"}
  var bitmap=BitmapFactory.decodeFile(source.path)?:error("Image cannot be decoded")
  val ext=when(o.optString("imageOutput")){"png"->"png";"webp"->"webp";else->"jpg"}
  val format=when(ext){"png"->Bitmap.CompressFormat.PNG;"webp"->Bitmap.CompressFormat.WEBP_LOSSY;else->Bitmap.CompressFormat.JPEG}
  val dest=File(source.parentFile,"scaled."+ext)
  fun scale(factor:Double){
   val w=(bitmap.width*factor).roundToInt().coerceAtLeast(1);val h=(bitmap.height*factor).roundToInt().coerceAtLeast(1)
   require(w.toLong()*h<=16000000 && maxOf(w,h)<=16384){"Image exceeds safe output dimensions"}
   val next=Bitmap.createScaledBitmap(bitmap,w,h,true)
   if(next!==bitmap)bitmap.recycle()
   bitmap=next
  }
  try{
   if(mode!="mb")scale(value/if(mode=="width")bitmap.width else bitmap.height)
   repeat(15){
    dest.outputStream().use{check(bitmap.compress(format,92,it))}
    if(mode!="mb"||dest.length()<=value*1000000){
     require(Safety.safeExport(dest,source.parentFile!!))
     val result=File(source.parentFile,"image."+ext)
     android.system.Os.rename(dest.path,result.path)
     if(result!=source)check(source.delete())
     return
    }
    scale(.72)
   }
   error("Cannot meet that image size")
  }finally{bitmap.recycle();dest.delete()}
 }
}
