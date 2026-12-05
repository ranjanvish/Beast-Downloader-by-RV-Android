package com.rv.bistdownloader
import org.junit.Test
import org.junit.Assert.*
import okhttp3.Request
import java.io.IOException
class SafeHttpTest {
 @Test fun rejectsPrivateLiteralBeforeOpeningConnection(){
  for(url in listOf("https://127.0.0.1/","https://[::1]/","https://192.168.1.1/","https://169.254.169.254/","https://10.0.0.1/","http://example.com/","https://example.com:8443/")){
   try{SafeHttp.client.newCall(Request.Builder().url(url).build()).execute().use{};fail("Accepted $url")}
   catch(e:IOException){assertEquals("Unsafe media destination",e.message)}
  }
 }
}
