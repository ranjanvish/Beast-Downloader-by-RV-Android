package com.rv.bistdownloader

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaHintsTest {
 @Test fun directVideoWithoutCodecRemainsPlayable(){for(ext in listOf("mp4","mkv","webm","MOV"))assertEquals("unknown",MediaHints.videoCodec(null,ext))}
 @Test fun declaredAudioOnlyWebmDoesNotBecomeVideo(){assertEquals("none",MediaHints.videoCodec("none","webm"))}
 @Test fun missingAudioFileCodecDoesNotBecomeVideo(){for(ext in listOf("mp3","m4a","aac","opus","wav","flac","ogg","oga"))assertEquals("none",MediaHints.videoCodec("",ext))}
 @Test fun knownCodecIsPreserved(){assertEquals("avc1.64001f",MediaHints.videoCodec("avc1.64001f","mp4"))}
}
