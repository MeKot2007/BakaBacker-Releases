@file:OptIn(ExperimentalComposeUiApi::class)

package com.myplayer.app

import android.content.Uris
import android.net.Uri
import java.io.File
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.draganddrop.DragData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Перетаскивание на окно: что попадает в приложение из переноса файлов и ссылок. */
class DropTargetTest {
    private class FilesDrag(private val files: List<String>) : DragData.FilesList {
        override fun readFiles(): List<String> = files
    }

    private class TextDrag(override val bestMimeType: String, private val text: String) : DragData.Text {
        override fun readText(): String = text
    }

    @Test
    fun `a list of files becomes addresses`() {
        val uris = droppedUris(FilesDrag(listOf("/music/a.mp3", "/music/текст.lrc", "")))
        // пустые имена пропускаются
        assertEquals(2, uris.size)
        // относительное имя превращается в абсолютный путь по правилам текущей системы
        val expected = listOf(File("/music/a.mp3").absolutePath, File("/music/текст.lrc").absolutePath)
        assertEquals(expected, uris.map { Uris.toFileOrNull(it)?.absolutePath })
    }

    @Test
    fun `links arrive as a uri list or as plain text`() {
        // text/uri-list: комментарии и пустые строки не считаются
        val list = droppedUris(TextDrag("text/uri-list", "# комментарий\nhttps://x.test/radio\n\nhttps://x.test/b.mp3\n"))
        assertEquals(listOf("https://x.test/radio", "https://x.test/b.mp3"), list.map { it.toString() })
        // обычный текст: адрес, если он в нём есть
        assertEquals(listOf("https://x.test/a.mp3"), droppedUris(TextDrag("text/plain", "слушай https://x.test/a.mp3 пожалуйста")).map { it.toString() })
        assertTrue(droppedUris(TextDrag("text/plain", "просто текст без адреса")).isEmpty())
        // пустой перенос
        assertTrue(droppedUris(FilesDrag(emptyList())).isEmpty())
        assertTrue(droppedUris(null).isEmpty())
    }
}
