package com.rv.bistdownloader
import org.junit.Test
import org.junit.Assert.*
import java.net.InetAddress
class SafetyTest {
 @Test fun acceptsPublicHttps(){assertEquals("https://example.com/watch?v=123",Safety.url("https://example.com/watch?v=123"))}
 @Test fun rejectsUnsafeInput(){for(value in listOf("http://example.com","file:///tmp/a","https://user:pass@example.com","https://localhost/video","https://host.local/file","https://example.com:8080/file","https://example.com/\n")){assertThrows(IllegalArgumentException::class.java){Safety.url(value)}}}
 @Test fun blocksPrivateAddresses(){for(ip in listOf("127.0.0.1","10.0.0.1","192.168.1.1","169.254.169.254","100.64.0.1","0.0.0.0","::1","fc00::1"))assertFalse(ip,Safety.publicAddress(InetAddress.getByName(ip)));assertTrue(Safety.publicAddress(InetAddress.getByName("8.8.8.8")))}
 @Test fun validatesClipRange(){Safety.range(2.0,8.0,10.0);Safety.range(0.0,0.0,10.0);for(pair in listOf(-1.0 to 2.0,5.0 to 4.0,10.0 to 0.0,0.0 to 11.0,Double.NaN to 1.0)){assertThrows(IllegalArgumentException::class.java){Safety.range(pair.first,pair.second,10.0)}}}
 @Test fun fileNamesStayFlat(){assertFalse(Safety.name("../../outside\\file").contains('/'));assertFalse(Safety.name("../../outside\\file").contains('\\'));assertTrue(Safety.name("a".repeat(400)).length<=100)}

 @Test fun rejectsFormatSelectorExpressions(){
  for(value in listOf("137+140","best/best","[height>0]","id\nnext","a".repeat(129))){assertThrows(IllegalArgumentException::class.java){Safety.formatId(value)}}
  for(value in listOf("","137","audio-en_1.2"))assertEquals(value,Safety.formatId(value))
 }
 @Test fun limitsImageAllocation(){
  assertEquals(1,Safety.imageSample(1920,1080));assertEquals(4,Safety.imageSample(8000,4000))
  for(pair in listOf(-1 to 1,0 to 100,Int.MAX_VALUE to 2,20000 to 20000))assertThrows(IllegalArgumentException::class.java){Safety.imageSample(pair.first,pair.second)}
 }
 @Test fun rejectsDisguisedExecutablesAndEscapedOutputs(){
  val directory=java.nio.file.Files.createTempDirectory("beast-export-test").toFile()
  try{
   val file=java.io.File(directory,"movie.mp4")
   for(header in listOf(byteArrayOf(77,90,0,0),byteArrayOf(80,75,3,4),byteArrayOf(127,69,76,70))){file.writeBytes(header);assertFalse(Safety.safeExport(file,directory))}
   file.writeBytes(byteArrayOf(0,0,0,24,102,116,121,112));assertTrue(Safety.safeExport(file,directory))
   assertFalse(Safety.safeExport(file,java.io.File(directory,"different")))
   val script=java.io.File(directory,"payload.apk");script.writeBytes(byteArrayOf(1,2,3));assertFalse(Safety.safeExport(script,directory))
  }finally{directory.deleteRecursively()}
 }
 @Test fun rejectsTrailingDotLocalHostAndDeleteControl(){
  for(value in listOf("https://localhost./x","https://device.local./x","https://example.com/"+127.toChar()))assertThrows(IllegalArgumentException::class.java){Safety.url(value)}
 }
}
