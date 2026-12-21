package com.myplayer.app.audio

import android.net.Uri
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AudioQualityProbeTest {
    private fun probe(name: String): String? {
        val file = File(javaClass.classLoader!!.getResource("audio/$name")!!.toURI())
        return AudioQualityProbe.label(Uri.parse("file://${file.path}"), file, name.substringAfterLast('.'))
    }

    @Test
    fun `flac shows the real bit depth from STREAMINFO`() {
        assertEquals("FLAC  ·  16-bit  ·  44.1 kHz", probe("tone16.flac")!!.substringBeforeLast("  ·  "))
        assertTrue(probe("tone_96k24.flac")!!.startsWith("FLAC  ·  24-bit  ·  96 kHz"))
        assertTrue(probe("tone24.flac")!!.endsWith("kbps"))
    }

    @Test
    fun `other formats report codec, depth and rate`() {
        assertTrue(probe("tone_cbr.mp3")!!.startsWith("MP3  ·  44.1 kHz"))
        assertTrue(probe("tone_vbr.mp3")!!.startsWith("MP3  ·  44.1 kHz"))
        assertTrue(probe("tone_alac.m4a")!!.startsWith("ALAC"))
        assertTrue(probe("tone.opus")!!.startsWith("OPUS"))
        assertTrue(probe("tone.ogg")!!.startsWith("OGG"))
        assertEquals("WAV  ·  24-bit  ·  44.1 kHz  ·  2116 kbps", probe("tone_s24.wav"))
    }

    @Test
    fun `an unreadable source falls back to its extension`() {
        assertEquals("FLAC", AudioQualityProbe.label(Uri.parse("file:///nonexistent/x.flac"), File("/nonexistent/x.flac"), "flac"))
        assertNull(AudioQualityProbe.label(Uri.parse("file:///nonexistent/x"), File("/nonexistent/x"), ""))
    }
}
