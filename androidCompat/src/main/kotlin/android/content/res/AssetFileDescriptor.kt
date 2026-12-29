package android.content.res

import android.os.ParcelFileDescriptor
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Desktop-реализация android.content.res.AssetFileDescriptor. */
class AssetFileDescriptor(
    @get:JvmName("parcelFileDescriptorProp") val parcelFileDescriptor: ParcelFileDescriptor,
    @get:JvmName("startOffsetProp") val startOffset: Long,
    @get:JvmName("lengthProp") val length: Long,
    @get:JvmName("declaredPacketLengthProp") val declaredPacketLength: Long = length
) : java.io.Closeable {

    /** Дескриптор файла (FileDescriptor) — как у Java-свойства fileDescriptor класса Android. */
    val fileDescriptor: java.io.FileDescriptor
        get() = parcelFileDescriptor.fd

    fun getParcelFileDescriptor(): ParcelFileDescriptor = parcelFileDescriptor
    fun getStartOffset(): Long = startOffset
    fun getLength(): Long = length
    fun getDeclaredPacketLength(): Long = declaredPacketLength

    @Throws(IOException::class)
    fun createInputStream(): InputStream? = ParcelFileDescriptor.AutoCloseInputStream(parcelFileDescriptor)

    @Throws(IOException::class)
    fun createOutputStream(): OutputStream? = ParcelFileDescriptor.AutoCloseOutputStream(parcelFileDescriptor)

    override fun close() = parcelFileDescriptor.close()

    companion object {
        const val UNKNOWN_LENGTH = -1L
    }
}
