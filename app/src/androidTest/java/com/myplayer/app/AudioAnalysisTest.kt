package com.myplayer.app

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.myplayer.app.shared.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class AudioAnalysisTest {
    @Test fun decoderReusesBuffersAndHonorsEarlyStop() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("analysis", ".ogg", ctx.cacheDir)
        try {
            ctx.resources.openRawResource(R.raw.nd_bgm).use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            var last: ByteArray? = null
            var chunks = 0
            var reused = 0
            val uri = Uri.fromFile(file)
            val ok = AppPlatform.current.decodeAudioToPcm(ctx, uri, 0f, 60000) { chunk ->
                assertTrue(chunk.length > 0 && chunk.offset + chunk.length <= chunk.bytes.size)
                if (last === chunk.bytes) reused++
                last = chunk.bytes
                ++chunks < 20
            }
            assertTrue(ok)
            assertEquals(20, chunks)
            assertTrue(reused > 0)
            val track = AudioTrack(42, "Test", "", "", 60000, 1, uri, Uri.EMPTY, file.name, file.path, "", "")
            val profile = LocalAudioAnalyzer.analyzeTrack(ctx, track)
            assertTrue(profile.energy in 0f..1f)
        } finally {
            file.delete()
        }
    }
}
