package com.rv.bistdownloader

import okhttp3.ConnectionSpec
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.net.InetAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

object SafeHttp {
 val client=OkHttpClient.Builder()
  .proxy(Proxy.NO_PROXY)
  .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
  .dns(object:Dns{override fun lookup(hostname:String):List<InetAddress>{
   val addresses=InetAddress.getAllByName(hostname).toList()
   require(addresses.isNotEmpty() && addresses.all{Safety.publicAddress(it)}){"Private network destinations are blocked"}
   return addresses
  }})
  .followRedirects(false).followSslRedirects(false)
  .connectTimeout(20,TimeUnit.SECONDS).readTimeout(20,TimeUnit.SECONDS)
  .addInterceptor{chain->
   var request=chain.request()
   var response:Response?=null
   for(attempt in 0..10){
    try{Safety.publicUrl(request.url.toString())}catch(e:Exception){throw java.io.IOException("Unsafe media destination",e)}
    val next=chain.proceed(request)
    if(next.code !in setOf(301,302,303,307,308) || next.header("Location")==null){response=next;break}
    val destination=request.url.resolve(next.header("Location")!!)
    next.close()
    if(destination==null || attempt==10)throw java.io.IOException("Invalid or excessive redirects")
    val builder=request.newBuilder().url(destination)
    if(destination.host!=request.url.host){builder.removeHeader("Authorization").removeHeader("Cookie")}
    request=builder.build()
   }
   response?:throw java.io.IOException("Redirect did not return media")
  }.build()
 class Stream(private val response:Response):java.io.Closeable {
  val inputStream=response.body!!.byteStream()
  val contentType=response.header("Content-Type")
  fun disconnect()=close()
  override fun close(){response.close()}
 }
 fun sourceBytes(url:String):Long {
  val req=Request.Builder().url(Safety.url(url)).head().header("Accept-Encoding","identity").build()
  val call=client.newCall(req)
  call.timeout().timeout(8,TimeUnit.SECONDS)
  return call.execute().use{r->
   val type=r.header("Content-Type").orEmpty().lowercase()
   require(r.code==200 && !type.contains("html") && !type.contains("mpegurl") && !type.contains("dash+xml"))
   r.header("Content-Length")?.toLongOrNull()?.takeIf{it in 1L..10000000000000L}?:error("Size unavailable")
  }
 }
 fun open(raw:String,range:Long=0):Stream {
  val request=Request.Builder().url(Safety.url(raw)).header("User-Agent","BeastDownloader/8.3")
  if(range>0)request.header("Range","bytes=$range-")
  val response=client.newCall(request.build()).execute()
  if(!response.isSuccessful || response.body==null){val code=response.code;response.close();error("Server returned $code")}
  return Stream(response)
 }
}
