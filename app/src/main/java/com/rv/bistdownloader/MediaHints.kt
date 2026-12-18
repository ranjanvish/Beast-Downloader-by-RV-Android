package com.rv.bistdownloader

object MediaHints {
 fun videoCodec(declared:String?,extension:String):String = declared?.takeIf{it.isNotBlank()}
  ?: if(extension.lowercase() in setOf("mp3","m4a","aac","opus","wav","flac","ogg","oga"))"none" else "unknown"
}
