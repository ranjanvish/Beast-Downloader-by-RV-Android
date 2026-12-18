package com.rv.bistdownloader

import java.net.URI
import java.net.InetAddress

object Safety {
 fun url(raw: String): String {
  require(raw.length in 1..8192 && raw.none { it.code < 32 || it.code == 127 }) { "Invalid link" }
  val uri = URI(raw.trim())
  require(uri.scheme == "https" && uri.host != null && uri.rawUserInfo == null) { "Use a public HTTPS link without login details" }
  val host = uri.host.lowercase().trim('[', ']').trimEnd('.')
  require(host != "localhost" && !host.endsWith(".localhost") && !host.endsWith(".local") && host != "0.0.0.0") { "Local network links are not supported" }
  require(uri.port == -1 || uri.port == 443) { "Only standard HTTPS links are supported" }
  return uri.toASCIIString()
 }
 fun publicUrl(raw: String): String {
  val value=url(raw)
  val host=URI(value).host.trim('[', ']')
  val addresses=InetAddress.getAllByName(host)
  require(addresses.isNotEmpty() && addresses.all { publicAddress(it) }) { "Private network addresses are blocked" }
  return value
 }
 fun publicAddress(a: InetAddress): Boolean {
  if(a.isAnyLocalAddress || a.isLoopbackAddress || a.isLinkLocalAddress || a.isSiteLocalAddress || a.isMulticastAddress) return false
  val b=a.address.map { it.toInt() and 255 }
  if(b.size==4) return b[0] !in listOf(0,127) && b[0]<224 && !(b[0]==100 && b[1] in 64..127) && !(b[0]==198 && b[1] in 18..19)
  return b.size==16 && (b[0] and 0xe0)==0x20
 }
 fun range(start: Double,end: Double,duration: Double) {
  require(start.isFinite() && end.isFinite() && start>=0 && end>=0 && (end==0.0 || end>start)) { "End must be after start" }
  require(duration<=0 || (start<duration && (end==0.0 || end<=duration+0.1))) { "Range is outside the video" }
 }
 fun formatId(value:String):String { require(value.isEmpty() || Regex("[A-Za-z0-9_.-]{1,128}").matches(value)){"Unsafe media format identifier"};return value }
 fun imageSample(width:Int,height:Int):Int {
  require(width in 1..32768 && height in 1..32768 && width.toLong()*height<=100_000_000){"Unsupported image dimensions"}
  var sample=1
  while(width/sample>2048 || height/sample>2048)sample*=2
  return sample
 }
 fun safeExport(file:java.io.File,directory:java.io.File):Boolean {
  if(java.nio.file.Files.isSymbolicLink(file.toPath()) || file.canonicalFile.parentFile!=directory.canonicalFile || !file.isFile || file.length()==0L || file.extension.lowercase() !in mediaExtensions)return false
  val head=ByteArray(4);val count=file.inputStream().use{it.read(head)}
  val executable=count>=2 && ((head[0]==77.toByte() && head[1]==90.toByte()) || (head[0]==80.toByte() && head[1]==75.toByte())) || count>=4 && head.contentEquals(byteArrayOf(127,69,76,70))
  return !executable
 }
 fun name(value:String)=value.replace(Regex("""[^\p{L}\p{N} ._()-]"""),"_").take(100).trim('.',' ').ifBlank { "download" }
 val formats=setOf("video","audio","image")
 val audio=setOf("original","mp3","m4a","opus","wav","flac","ogg")
 val containers=setOf("auto","mp4","mkv","webm")
 val images=setOf("original","jpg","png","webp")
 val mediaExtensions=setOf("mp4","mkv","webm","mov","m4a","mp3","opus","wav","flac","ogg","aac","jpg","jpeg","png","webp","gif","avif","vtt","srt","ass","lrc","txt")
}
