package com.rv.bistdownloader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import java.io.ByteArrayOutputStream

/** Stored thumbnails only; the WebView receives bounded, decoded JPEGs. */
object Thumbnail {
 private val cache=object:LruCache<String,String>(2*1024*1024){override fun sizeOf(key:String,value:String)=value.length}
 fun bitmap(url:String):Bitmap {
  val connection=Engine.connect(url)
  val bytes=try{connection.inputStream.use{it.readNBytes(4*1024*1024+1)}}finally{connection.disconnect()}
  require(bytes.size<=4*1024*1024){"Thumbnail too large"}
  val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
  BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
  require(bounds.outWidth>0 && bounds.outHeight>0){"Invalid image"}
  var sample=Safety.imageSample(bounds.outWidth,bounds.outHeight)
  while(maxOf(bounds.outWidth,bounds.outHeight)/sample>640)sample*=2
  return BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample})?:error("Invalid image")
 }
 fun data(id:String):String {
  val url=Store.get(id).getJSONObject("info").optString("thumbnail");if(url.isBlank())return ""
  cache.get(url)?.let{return it};val image=bitmap(url)
  val bytes=ByteArrayOutputStream().also{image.compress(Bitmap.CompressFormat.JPEG,75,it)}.toByteArray();image.recycle()
  return ("data:image/jpeg;base64,"+Base64.encodeToString(bytes,Base64.NO_WRAP)).also{cache.put(url,it)}
 }
}
