package com.rv.bistdownloader
import org.junit.Test
import org.junit.Assert.*
class EditorProfileTest {
 @Test fun preservesCompatibleSourceTracks(){assertTrue(EditorProfile.copyVideo("h264","yuv420p"));assertTrue(EditorProfile.copyVideo("hevc","yuv420p10le"));assertTrue(EditorProfile.copyAudio("aac"));assertTrue(EditorProfile.copyAudio("mp3"))}
 @Test fun convertsIncompatibleTracks(){assertFalse(EditorProfile.copyVideo("av1","yuv420p"));assertFalse(EditorProfile.copyVideo("vp9","yuv420p"));assertFalse(EditorProfile.copyVideo("h264","yuv444p"));assertFalse(EditorProfile.copyAudio("opus"));assertFalse(EditorProfile.copyAudio("vorbis"))}
}
