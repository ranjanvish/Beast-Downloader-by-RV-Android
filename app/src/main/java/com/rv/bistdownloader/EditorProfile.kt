package com.rv.bistdownloader
/** Same stream-preservation decisions as the Windows editing preset. */
object EditorProfile {
 fun copyVideo(codec:String,pixels:String)=
  codec=="h264" && pixels in setOf("yuv420p","yuvj420p","yuv420p10le","yuv422p10le") ||
  codec=="hevc" && pixels in setOf("yuv420p","yuv420p10le")
 fun copyAudio(codec:String)=codec in setOf("aac","mp3")
}
