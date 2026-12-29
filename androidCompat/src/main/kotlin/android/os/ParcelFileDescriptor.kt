package android.os

import java.io.File
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Desktop-реализация android.os.ParcelFileDescriptor: обычный файловый дескриптор
 * с полноценным seek и частичным чтением.
 */
class ParcelFileDescriptor private constructor(
    private val inputStream: FileInputStream?,
    private val outputStream: FileOutputStream?,
    private val path: String?
) : java.io.Closeable {

    val fd: FileDescriptor
        get() = inputStream?.fd ?: outputStream?.fd ?: throw IllegalStateException("File descriptor is detached")

    fun getFileDescriptor(): FileDescriptor = fd

    /** То же, что getFileDescriptor(): Java-свойство fileDescriptor класса Android. */
    @get:JvmName("fileDescriptorProp")
    val fileDescriptor: FileDescriptor
        get() = fd

    @get:JvmName("statSizeProp")
    val statSize: Long
        get() = path?.let { File(it).length() } ?: inputStream?.channel?.size() ?: -1L

    fun getStatSize(): Long = statSize

    @Throws(IOException::class)
    override fun close() {
        inputStream?.close()
        outputStream?.close()
    }

    /** Поток, закрывающий вместе с собой и дескриптор (аналог AutoCloseInputStream). */
    class AutoCloseInputStream(pfd: ParcelFileDescriptor) : FileInputStream(pfd.fd)

    class AutoCloseOutputStream(pfd: ParcelFileDescriptor) : OutputStream() {
        private val target = FileOutputStream(pfd.fd)
        override fun write(b: Int) = target.write(b)
        override fun write(b: ByteArray, off: Int, len: Int) = target.write(b, off, len)
        override fun flush() = target.flush()
        override fun close() = target.close()
    }

    companion object {
        const val MODE_READ_ONLY = 0x10000000
        const val MODE_WRITE_ONLY = 0x20000000
        const val MODE_READ_WRITE = 0x30000000
        const val MODE_CREATE = 0x08000000
        const val MODE_APPEND = 0x02000000
        const val MODE_TRUNCATE = 0x04000000

        @Throws(IOException::class)
        fun open(file: File, mode: Int): ParcelFileDescriptor =
            of(file, if (mode and MODE_READ_WRITE == MODE_READ_WRITE) "rw" else if (mode and MODE_WRITE_ONLY != 0) "w" else "r")

        /** Открывает файл в режиме «r», «w», «wa», «rw», «rwt» — как ContentResolver.openFileDescriptor. */
        @Throws(IOException::class)
        internal fun of(file: File, mode: String): ParcelFileDescriptor {
            val wantWrite = mode.contains('w')
            val wantRead = mode.contains('r') || !wantWrite
            return ParcelFileDescriptor(
                inputStream = if (wantRead) FileInputStream(file) else null,
                outputStream = if (wantWrite) FileOutputStream(file, mode == "wa") else null,
                path = file.absolutePath
            )
        }
    }
}

/** Desktop-реализация android.os.CancellationSignal. */
class CancellationSignal {
    fun interface OnCancelListener {
        fun onCancel()
    }

    @Volatile
    private var canceled = false

    @Volatile
    private var listener: OnCancelListener? = null

    fun isCanceled(): Boolean = canceled

    fun cancel() {
        synchronized(this) {
            canceled = true
            listener?.let { AndroidCompatMainThread.post { it.onCancel() } }
        }
    }

    fun setOnCancelListener(listener: OnCancelListener?) {
        synchronized(this) {
            this.listener = listener
            if (canceled) listener?.let { AndroidCompatMainThread.post { it.onCancel() } }
        }
    }

    fun throwIfCanceled() {
        if (canceled) throw OperationCanceledException()
    }
}

/** android.os.OperationCanceledException. */
class OperationCanceledException : RuntimeException("Operation canceled")

/** Помощник «выполнить в UI-потоке» без зависимости от com.myplayer.app.compat в сигнатурах. */
internal object AndroidCompatMainThread {
    fun post(r: Runnable) {
        javax.swing.SwingUtilities.invokeLater(r)
    }
}
