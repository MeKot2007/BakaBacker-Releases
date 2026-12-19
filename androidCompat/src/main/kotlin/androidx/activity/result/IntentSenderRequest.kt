package androidx.activity.result

import android.app.PendingIntent
import android.content.Intent
import android.content.IntentSender

/**
 * Desktop-реализация androidx.activity.result.IntentSenderRequest: запрос на исполнение
 * IntentSender (например, системное подтверждение удаления) через контракт
 * ActivityResultContracts.StartIntentSenderForResult.
 */
class IntentSenderRequest private constructor(
    /** «Отправитель интента», который нужно исполнить. */
    @get:JvmName("intentSenderProp") val intentSender: IntentSender?,
    /** Заполняющий интент (дополнение к intentSender). */
    @get:JvmName("fillInIntentProp") val fillInIntent: Intent?,
    @get:JvmName("flagsMaskProp") val flagsMask: Int,
    @get:JvmName("flagsValuesProp") val flagsValues: Int,
    @get:JvmName("extraFlagsProp") val extraFlags: Int
) {
    fun getIntentSender(): IntentSender? = intentSender
    fun getFillInIntent(): Intent? = fillInIntent
    fun getFlagsMask(): Int = flagsMask
    fun getFlagsValues(): Int = flagsValues
    fun getExtraFlags(): Int = extraFlags

    override fun toString(): String =
        "IntentSenderRequest(intentSender=$intentSender, fillInIntent=$fillInIntent)"

    /** Строитель запроса (как у androidx). */
    class Builder(intentSender: IntentSender?) {
        private var intentSender: IntentSender? = intentSender
        private var fillInIntent: Intent? = null
        private var flagsMask: Int = 0
        private var flagsValues: Int = 0
        private var extraFlags: Int = 0

        constructor(pendingIntent: PendingIntent) : this(pendingIntent.intentSender)

        fun setIntentSender(intentSender: IntentSender?): Builder = apply { this.intentSender = intentSender }

        fun setFillInIntent(fillInIntent: Intent?): Builder = apply { this.fillInIntent = fillInIntent }

        fun setFlags(flagsMask: Int, flagsValues: Int): Builder = apply {
            this.flagsMask = flagsMask
            this.flagsValues = flagsValues
        }

        fun setExtraFlags(extraFlags: Int): Builder = apply { this.extraFlags = extraFlags }

        fun build(): IntentSenderRequest = IntentSenderRequest(
            intentSender = intentSender,
            fillInIntent = fillInIntent,
            flagsMask = flagsMask,
            flagsValues = flagsValues,
            extraFlags = extraFlags
        )
    }
}
