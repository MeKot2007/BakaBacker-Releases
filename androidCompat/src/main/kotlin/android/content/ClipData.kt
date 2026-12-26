package android.content

import android.net.Uri

/** Desktop-реализация android.content.ClipDescription. */
class ClipDescription(val label: CharSequence?, private val mimeTypes: Array<String>) {
    companion object {
        const val MIMETYPE_TEXT_PLAIN = "text/plain"
        const val MIMETYPE_TEXT_HTML = "text/html"
        const val MIMETYPE_TEXT_URILIST = "text/uri-list"
        const val MIMETYPE_TEXT_INTENT = "text/vnd.android.intent"
    }

    fun getMimeType(index: Int): String = mimeTypes[index]
    fun getMimeTypeCount(): Int = mimeTypes.size

    fun hasMimeType(mimeType: String?): Boolean {
        val wanted = mimeType ?: return false
        return mimeTypes.any { it.equals(wanted, ignoreCase = true) }
    }
}

/** Desktop-реализация android.content.ClipData: набор элементов (текст / URI / Intent) с описанием MIME-типов. */
class ClipData private constructor(
    val label: CharSequence?,
    private val description: ClipDescription,
    private val items: MutableList<Item>
) {
    constructor(label: CharSequence?, text: CharSequence?) :
        this(label, ClipDescription(label, arrayOf(ClipDescription.MIMETYPE_TEXT_PLAIN)), mutableListOf(Item(text)))

    constructor(label: CharSequence?, intent: Intent) :
        this(label, ClipDescription(label, arrayOf(ClipDescription.MIMETYPE_TEXT_INTENT)), mutableListOf(Item(intent)))

    constructor(label: CharSequence?, uri: Uri) :
        this(label, ClipDescription(label, arrayOf(ClipDescription.MIMETYPE_TEXT_URILIST)), mutableListOf(Item(uri)))

    class Item {
        private var text: CharSequence? = null
        private var htmlText: CharSequence? = null
        private var intent: Intent? = null
        private var uri: Uri? = null

        constructor()

        constructor(text: CharSequence?) {
            this.text = text
        }

        constructor(text: CharSequence?, htmlText: CharSequence?) {
            this.text = text
            this.htmlText = htmlText
        }

        constructor(intent: Intent) {
            this.intent = intent
        }

        constructor(uri: Uri) {
            this.uri = uri
        }

        fun getText(): CharSequence? = text
        fun getHtmlText(): CharSequence? = htmlText
        fun getIntent(): Intent? = intent
        fun getUri(): Uri? = uri

        /** Текстовое представление элемента — как coerceToText на Android. */
        fun coerceToText(context: Context?): CharSequence = text ?: uri?.toString() ?: intent?.toUri(Intent.URI_INTENT_SCHEME) ?: ""

        fun coerceToStyledText(context: Context?): CharSequence? = htmlText ?: coerceToText(context)
    }

    companion object {
        internal fun of(label: CharSequence?, description: ClipDescription, items: MutableList<Item>): ClipData =
            ClipData(label, description, items)

        @JvmStatic
        fun newPlainText(label: CharSequence, text: CharSequence?): ClipData = ClipData(label, text)

        @JvmStatic
        fun newHtmlText(label: CharSequence, text: CharSequence?, htmlText: String?): ClipData =
            ClipData(label, ClipDescription(label, arrayOf(ClipDescription.MIMETYPE_TEXT_HTML)), mutableListOf(Item(text, htmlText)))

        @JvmStatic
        fun newIntent(label: CharSequence, intent: Intent): ClipData = ClipData(label, intent)

        @JvmStatic
        fun newUri(context: Context, label: CharSequence, uri: Uri): ClipData {
            val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
            return ClipData(label, ClipDescription(label, arrayOf(mime)), mutableListOf(Item(uri)))
        }

        @JvmStatic
        fun newRawUri(label: CharSequence, uri: Uri): ClipData =
            ClipData(label, ClipDescription(label, arrayOf(ClipDescription.MIMETYPE_TEXT_URILIST)), mutableListOf(Item(uri)))
    }

    fun getDescription(): ClipDescription = description
    fun getItemCount(): Int = items.size
    fun getItemAt(index: Int): Item = items[index]
}
