package com.rv.bistdownloader

import java.util.Locale
import kotlin.math.roundToLong

object MediaTools {
 fun seconds(input:String):Double {
  if(input.isBlank())return 0.0
  val parts=input.trim().split(':')
  require(parts.size<=3 && parts.withIndex().all{(i,p)->
   p.matches(if(i==parts.lastIndex)Regex("""\d+(?:\.\d{1,3})?""") else Regex("""\d+""")) &&
   (i==0 || p.toDouble()<60)
  }){"Use seconds or HH:MM:SS.mmm"}
  return parts.fold(0.0){s,p->s*60+p.toDouble()}.also{require(it.isFinite() && it<=31536000)}
 }
 fun clock(ms:Long)=String.format(Locale.US,"%02d:%02d:%02d,%03d",ms/3600000,ms/60000%60,ms/1000%60,ms%1000)
 data class Cue(val from:Long,val to:Long,val text:String)
 fun captions(srt:String,start:Double,end:Double):List<Cue>{
  val first=(start*1000).roundToLong()
  val stop=if(end>0)(end*1000).roundToLong() else Long.MAX_VALUE
  val timing=Regex("""(\d+:\d\d:\d\d[,.]\d{3})\s+-->\s+(\d+:\d\d:\d\d[,.]\d{3})""")
  return srt.replace("\r","").splitToSequence(Regex("""\n[ \t]*\n+""")).mapNotNull{block->
   val m=timing.find(block)?:return@mapNotNull null
   fun time(i:Int)=(seconds(m.groupValues[i].replace(',','.'))*1000).roundToLong()
   val a=maxOf(first,time(1));val b=minOf(stop,time(2))
   val text=block.substring(m.range.last+1).substringAfter('\n',"").trim()
   if(a>=b||text.isEmpty())null else Cue(a-first,b-first,text)
  }.toList()
 }
 fun render(cues:List<Cue>,plain:Boolean)=cues.mapIndexed{i,c->
  if(plain)c.text.replace(Regex("</?[^>\\n]{1,80}>"),"")
  else "${i+1}\n${clock(c.from)} --> ${clock(c.to)}\n${c.text}\n"
 }.joinToString("\n")
 fun rate(mode:String,value:Double,seconds:Double,audio:Boolean):Int {
  require(value.isFinite() && value>0 && mode in listOf("mb","rate")){"Enter a positive export target"}
  if(mode=="mb")require(seconds>0){"Set the clip end or wait for the duration"}
  val kbps=if(mode=="mb")value*8000/seconds else if(audio)value else value*1000
  if(audio){
   require(kbps in 8.0..320.0){"Choose a target between 8 and 320 kbps"}
   return listOf(8,16,24,32,40,48,56,64,80,96,112,128,160,192,224,256,320).minBy{kotlin.math.abs(kbps-it)}
  }
  require(kbps in 100.0..200000.0){"Choose a video target between 0.1 and 200 Mbps"}
  return kbps.toInt()
 }
}
