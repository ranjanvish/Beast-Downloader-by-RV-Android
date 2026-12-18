package com.rv.bistdownloader

import org.junit.Assert.*
import org.junit.Test

class MediaToolsTest {
 @Test fun clippedSubtitlesAreRebasedAndBounded(){
  val source="1\r\n00:00:00,500 --> 00:00:02,000\r\nHello\r\n\r\n2\r\n00:00:02,500 --> 00:00:06,000\r\n<i>दुनिया</i>\r\n\r\n3\r\n00:00:07,000 --> 00:00:08,000\r\nNo"
  val cues=MediaTools.captions(source,1.0,3.0)
  assertEquals(2,cues.size)
  assertEquals(0L,cues.first().from)
  assertEquals(2000L,cues.last().to)
  assertEquals("Hello\nदुनिया",MediaTools.render(cues,true))
  assertTrue(MediaTools.render(cues,false).contains("00:00:01,500 --> 00:00:02,000"))
 }
 @Test fun precision(){assertEquals(3723.045,MediaTools.seconds("1:02:03.045"),.00001)}
 @Test fun invalidFields(){for(s in listOf("1:60","-1","NaN","1:","3.1:02","1:02:88"))assertTrue(runCatching{MediaTools.seconds(s)}.isFailure)}
 @Test fun targetFromSize(){assertEquals(4000,MediaTools.rate("mb",5.0,10.0,false))}
 @Test fun nearestMp3Rate(){assertEquals(192,MediaTools.rate("rate",190.0,0.0,true))}
 @Test fun invalidTargets(){assertTrue(runCatching{MediaTools.rate("mb",1.0,0.0,false)}.isFailure);assertTrue(runCatching{MediaTools.rate("rate",-1.0,1.0,true)}.isFailure)}
}
