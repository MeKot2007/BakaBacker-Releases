package com.myplayer.app.compat

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File
import androidx.activity.result.ActivityResultCallback
import androidx.activity.result.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Реестр результатов на Desktop: в проверках выбор файла и папки не выходит за сцену — отвечает
 * заготовка, а без неё диалог не открывается вовсе.
 */
class ActivityResultRegistryTest {
    @AfterTest
    fun tearDown() {
        DesktopActivityResultRegistry.scripted = null
        System.clearProperty("baka.desktopTest")
    }

    /** Результат контракта: реестр отвечает в потоке интерфейса, то есть не сразу. */
    private fun <O> launch(contract: ActivityResultContract<*, O>, input: Any? = null): O {
        val key = "test-${System.nanoTime()}"
        val result = AtomicReference<Any>()
        val done = AtomicReference(false)
        DesktopActivityResultRegistry.register(key, contract, ActivityResultCallback<O> { value ->
            result.set(value)
            done.set(true)
        })
        DesktopActivityResultRegistry.onLaunch(key, contract, input, null)
        val deadline = System.currentTimeMillis() + 10_000
        while (!done.get() && System.currentTimeMillis() < deadline) Thread.sleep(10)
        check(done.get()) { "результат контракта не пришёл" }
        @Suppress("UNCHECKED_CAST")
        return result.get() as O
    }

    private fun pickFolder(): Uri? = launch(ActivityResultContracts.OpenDocumentTree())

    @Test
    fun `scripted answer is delivered to the caller`() {
        val dir = Files.createTempDirectory("baka-pick").toFile()
        try {
            val tree = DocumentsContract.buildTreeUri(dir)
            DesktopActivityResultRegistry.scripted = { contract, _ ->
                if (contract is ActivityResultContracts.OpenDocumentTree) Activity.RESULT_OK to Intent().setData(tree) else null
            }
            // выбор папки возвращает URI дерева, из которого общий код получает путь
            assertEquals(tree, pickFolder())
            assertEquals(dir.absoluteFile, DocumentsContract.fileFor(tree)?.absoluteFile)
        } finally {
            dir.delete()
        }
    }

    @Test
    fun `scripted cancellation delivers nothing`() {
        val asked = ArrayList<String>()
        DesktopActivityResultRegistry.scripted = { contract, _ ->
            asked += contract.javaClass.simpleName
            null
        }
        assertNull(pickFolder())
        assertEquals(listOf("OpenDocumentTree"), asked)
    }

    @Test
    fun `in the test JVM a picker is cancelled instead of opening a window`() {
        System.setProperty("baka.desktopTest", "true")
        // без заготовки диалог не открывается: выбор папки и файла сразу «отменён»
        assertNull(pickFolder())
        assertNull(launch(ActivityResultContracts.OpenDocument(), arrayOf("audio/*")))
        assertNull(launch(ActivityResultContracts.GetContent(), "audio/*"))
        assertNull(launch(ActivityResultContracts.CreateDocument("application/json"), "copy.json"))
    }

    @Test
    fun `a scripted save returns the file to write`() {
        val dir = Files.createTempDirectory("baka-save").toFile()
        try {
            val file = File(dir, "bakabacker-backup-2026-12-21.json")
            DesktopActivityResultRegistry.scripted = { contract, input ->
                if (contract is ActivityResultContracts.CreateDocument) Activity.RESULT_OK to Intent().setData(Uri.fromFile(file)) else null
            }
            // контракт «сохранить как»: общий код получает URI и пишет в него сам
            assertEquals(Uri.fromFile(file), launch(ActivityResultContracts.CreateDocument("application/json"), "copy.json"))
        } finally {
            dir.delete()
        }
    }
}
