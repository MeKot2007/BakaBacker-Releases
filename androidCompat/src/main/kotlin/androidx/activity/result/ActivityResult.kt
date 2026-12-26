package androidx.activity.result

import android.content.Intent

/** Результат «активити»: код результата и данные (та же пара, что у Activity.onActivityResult). */
class ActivityResult(
    @get:JvmName("resultCodeProp") val resultCode: Int,
    @get:JvmName("dataProp") val data: Intent?
) {
    fun getResultCode(): Int = resultCode
    fun getData(): Intent? = data

    override fun toString(): String = "ActivityResult(resultCode=$resultCode, data=$data)"

    override fun equals(other: Any?): Boolean =
        other is ActivityResult && other.resultCode == resultCode && other.data == data

    override fun hashCode(): Int = 31 * resultCode + (data?.hashCode() ?: 0)
}

/** Колбэк результата (аналог androidx.activity.result.ActivityResultCallback). */
fun interface ActivityResultCallback<O> {
    fun onActivityResult(result: O)
}
