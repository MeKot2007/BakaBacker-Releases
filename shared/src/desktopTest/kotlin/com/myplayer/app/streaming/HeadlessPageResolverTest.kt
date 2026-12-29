package com.myplayer.app.streaming

import com.myplayer.app.YouTubeResolvedAudio
import com.myplayer.app.compat.AndroidCompatEnv
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.fail
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Живая проверка резолвера ссылки YouTube — только по требованию (BAKA_PAGE_TEST=true): нужна сеть
 * и системный браузер на Chromium. Запускает скрытый браузер (без окна и звука, с одноразовым
 * профилем), страница сервиса отдаёт прямую ссылку на аудио, ссылка отвечает на запрос диапазона.
 */
class HeadlessPageResolverTest {
    @Test
    fun `page of the service yields a direct audio link`() {
        if (System.getenv("BAKA_PAGE_TEST") != "true") return
        val dataDir = Files.createTempDirectory("baka-page-test").toFile()
        try {
            AndroidCompatEnv.init(appName = "BakaBackerPageTest", dataDir = dataDir)
            val videoId = "dQw4w9WgXcQ"
            val started = System.nanoTime()
            val resolved = HeadlessPageResolver.resolve(
                videoId = videoId,
                targetUrl = "https://m.youtube.com/watch?v=$videoId",
                disableMse = true,
                timeoutSec = 30L
            )
            // браузера нет или он не обслуживает отладку страниц — проверка пропускается, а не падает
            if (resolved == null) {
                val outcome = HeadlessPageResolver.lastOutcome
                org.junit.Assume.assumeTrue(
                    "пропущено: браузер " + (HeadlessPageResolver.findBrowser() ?: "(не найден)") + " — " + outcome,
                    outcome != HeadlessPageResolver.Outcome.NO_BROWSER && outcome != HeadlessPageResolver.Outcome.PAGE_SILENT
                )
                fail("страница не отдала ссылку на аудио ($outcome)")
            }
            val audio = resolved
            val elapsedMs = (System.nanoTime() - started) / 1_000_000
            println("резолвер: ${elapsedMs} мс, ua=${audio.userAgent}, «${audio.qualityLabel}», ${audio.url.take(140)}…")

            assertTrue(audio.url.startsWith("https://") && audio.url.contains("googlevideo.com"), "прямая ссылка googlevideo")
            assertFalse(audio.url.contains("sabr=1") || audio.url.contains("ump=1"), "поток не SABR")
            assertFalse(audio.url.contains("range="), "параметр range убран — движок задаёт диапазон сам")
            assertEquals("https://m.youtube.com", audio.extraHeaders["Origin"])
            assertTrue(audio.userAgent.startsWith("Mozilla/5.0"), "User-Agent страницы")

            // ссылка отвечает на запрос диапазона с теми же заголовками, что пошлёт движок
            val code = probe(audio)
            assertTrue(code in 200..299, "HTTP $code на запрос диапазона")
        } finally {
            dataDir.deleteRecursively()
        }
    }

    private fun probe(audio: YouTubeResolvedAudio): Int {
        val connection = (URL(audio.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            instanceFollowRedirects = false
            setRequestProperty("Range", "bytes=0-1023")
            setRequestProperty("User-Agent", audio.userAgent)
            audio.extraHeaders.forEach { (name, value) -> setRequestProperty(name, value) }
        }
        return try {
            connection.responseCode
        } finally {
            connection.disconnect()
        }
    }
}
