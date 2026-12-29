package android.provider

import android.net.Uri

/**
 * Desktop-реализация android.provider.MediaStore: те же имена коллекций и колонок, что на Android.
 *
 * Сам «медиастор» на ПК — общедоступные папки пользователя (Music/Pictures/…): вставка, запись
 * и удаление файлов идут через com.myplayer.app.compat.media.DesktopMediaStore.
 */
object MediaStore {
    const val AUTHORITY = "media"
    const val MEDIA_SCANNER_VOLUME = "android.media.scanner_volume"
    const val MEDIA_IGNORE_FILENAME = ".nomedia"
    const val UNKNOWN_STRING = ""

    const val ACTION_IMAGE_CAPTURE = "android.media.action.IMAGE_CAPTURE"
    const val ACTION_IMAGE_CAPTURE_SECURE = "android.media.action.IMAGE_CAPTURE_SECURE"
    const val ACTION_VIDEO_CAPTURE = "android.media.action.VIDEO_CAPTURE"
    const val ACTION_STILL_IMAGE_CAMERA = "android.media.action.STILL_IMAGE_CAMERA"
    const val ACTION_VIDEO_CAMERA = "android.media.action.VIDEO_CAMERA"
    const val ACTION_IMAGE_PLAYBACK = "android.provider.action.IMAGE_PLAYBACK"
    const val INTENT_ACTION_STILL_IMAGE_CAMERA = "android.provider.action.STILL_IMAGE_CAMERA"
    const val INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE = "android.provider.action.STILL_IMAGE_CAMERA_SECURE"
    const val INTENT_ACTION_VIDEO_CAMERA = "android.provider.action.VIDEO_CAMERA"
    const val EXTRA_DURATION_LIMIT = "android.intent.extra.durationLimit"
    const val EXTRA_SIZE_LIMIT = "android.intent.extra.sizeLimit"
    const val EXTRA_VIDEO_QUALITY = "android.intent.extra.videoQuality"
    const val EXTRA_OUTPUT = "output"
    const val EXTRA_SCREEN_ORIENTATION = "android.intent.extra.screenOrientation"
    const val EXTRA_FULL_SCREEN = "android.intent.extra.fullScreen"
    const val EXTRA_SHOW_ACTION_ICONS = "android.intent.extra.showActionIcons"
    const val EXTRA_VIDEO_OUTPUT = "android.intent.extra.VIDEO_OUTPUT"

    /** Колонки android.provider.MediaStore.MediaColumns. */
    const val _ID = "_id"
    const val DATA = "_data"
    const val SIZE = "_size"
    const val DISPLAY_NAME = "_display_name"
    const val MIME_TYPE = "mime_type"
    const val TITLE = "title"
    const val MEDIA_SCANNER_NEW_DATA_ID = "media_scanner_new_data_id"
    const val DATE_ADDED = "date_added"
    const val DATE_MODIFIED = "date_modified"
    const val RELATIVE_PATH = "relative_path"
    const val VOLUME_NAME = "volume_name"
    const val IS_PENDING = "is_pending"
    const val IS_TRASHED = "is_trashed"
    const val IS_FAVORITE = "is_favorite"
    const val OWNER_PACKAGE_NAME = "owner_package_name"
    const val DURATION = "duration"
    const val ARTIST = "artist"
    const val ALBUM = "album"
    const val ALBUM_ID = "album_id"
    const val ALBUM_KEY = "album_key"
    const val ARTIST_ID = "artist_id"
    const val ARTIST_KEY = "artist_key"
    const val COMPOSER = "composer"
    const val TRACK = "track"
    const val YEAR = "year"
    const val GENRE = "genre"
    const val IS_MUSIC = "is_music"
    const val IS_PODCAST = "is_podcast"
    const val IS_RINGTONE = "is_ringtone"
    const val IS_ALARM = "is_alarm"
    const val IS_NOTIFICATION = "is_notification"
    const val IS_AUDIOBOOK = "is_audiobook"
    const val BOOKMARK = "bookmark"
    const val BITRATE = "bitrate"
    const val DESCRIPTION = "description"
    const val PICASA_ID = "picasa_id"
    const val IS_PRIVATE = "is_private"
    const val LATITUDE = "latitude"
    const val LONGITUDE = "longitude"
    const val MINI_THUMB_MAGIC = "mini_thumb_magic"
    const val BUCKET_ID = "bucket_id"
    const val BUCKET_DISPLAY_NAME = "bucket_display_name"
    const val ORIENTATION = "orientation"
    const val DATE_TAKEN = "datetaken"
    const val RESOLUTION = "resolution"
    const val TAGS = "tags"
    const val CATEGORY = "category"
    const val LANGUAGE = "language"

    private const val EXTERNAL = "content://media/external"
    private const val INTERNAL = "content://media/internal"

    object Audio {
        const val DEFAULT_SORT_ORDER = "album_key"
        const val MEDIA_TYPE = 2

        object Media {
            val EXTERNAL_CONTENT_URI: Uri = Uri.parse("$EXTERNAL/audio/media")
            val INTERNAL_CONTENT_URI: Uri = Uri.parse("$INTERNAL/audio/media")
            const val DEFAULT_SORT_ORDER = "title_key"
            const val CONTENT_TYPE = "vnd.android.cursor.dir/audio"
            const val RECORD_SOUND_ACTION = "android.provider.MediaStore.RECORD_SOUND"
            const val TITLE_KEY = "title_key"
            const val IS_MUSIC = MediaStore.IS_MUSIC
            const val IS_PODCAST = MediaStore.IS_PODCAST
            const val IS_RINGTONE = MediaStore.IS_RINGTONE
            const val IS_ALARM = MediaStore.IS_ALARM
            const val IS_NOTIFICATION = MediaStore.IS_NOTIFICATION
            const val IS_AUDIOBOOK = MediaStore.IS_AUDIOBOOK
            const val BOOKMARK = MediaStore.BOOKMARK
            const val BITRATE = MediaStore.BITRATE
            const val DURATION = MediaStore.DURATION
            const val ARTIST = MediaStore.ARTIST
            const val COMPOSER = MediaStore.COMPOSER
            const val TRACK = MediaStore.TRACK
            const val YEAR = MediaStore.YEAR
            const val ALBUM = MediaStore.ALBUM
            const val ALBUM_KEY = MediaStore.ALBUM_KEY
            const val ALBUM_ID = MediaStore.ALBUM_ID
            const val ARTIST_ID = MediaStore.ARTIST_ID
            const val ARTIST_KEY = MediaStore.ARTIST_KEY
            const val GENRE = MediaStore.GENRE
            const val _ID = MediaStore._ID
            const val DATA = MediaStore.DATA
            const val SIZE = MediaStore.SIZE
            const val DISPLAY_NAME = MediaStore.DISPLAY_NAME
            const val MIME_TYPE = MediaStore.MIME_TYPE
            const val TITLE = MediaStore.TITLE
            const val DATE_ADDED = MediaStore.DATE_ADDED
            const val DATE_MODIFIED = MediaStore.DATE_MODIFIED
            const val RELATIVE_PATH = MediaStore.RELATIVE_PATH
            const val IS_PENDING = MediaStore.IS_PENDING
            const val IS_FAVORITE = MediaStore.IS_FAVORITE

            fun getContentUri(volumeName: String?): Uri = Uri.parse("content://media/$volumeName/audio/media")
            fun getExternalContentUri(volumeName: String?): Uri = getContentUri(volumeName ?: "external")
        }

        object Albums {
            val EXTERNAL_CONTENT_URI: Uri = Uri.parse("$EXTERNAL/audio/albums")
            val INTERNAL_CONTENT_URI: Uri = Uri.parse("$INTERNAL/audio/albums")
            const val DEFAULT_SORT_ORDER = "album_key"
            const val CONTENT_TYPE = "vnd.android.cursor.dir/album"
            const val ALBUM = MediaStore.ALBUM
            const val ALBUM_KEY = MediaStore.ALBUM_KEY
            const val ARTIST = MediaStore.ARTIST
            const val NUMBER_OF_SONGS = "numsongs"
            const val FIRST_YEAR = "minyear"
            const val LAST_YEAR = "maxyear"
            const val ALBUM_ART = "album_art"
        }

        object Artists {
            val EXTERNAL_CONTENT_URI: Uri = Uri.parse("$EXTERNAL/audio/artists")
            val INTERNAL_CONTENT_URI: Uri = Uri.parse("$INTERNAL/audio/artists")
            const val DEFAULT_SORT_ORDER = "artist_key"
            const val CONTENT_TYPE = "vnd.android.cursor.dir/artists"
            const val ARTIST = MediaStore.ARTIST
            const val ARTIST_KEY = MediaStore.ARTIST_KEY
            const val NUMBER_OF_ALBUMS = "number_of_albums"
            const val NUMBER_OF_TRACKS = "number_of_tracks"
        }

        object Genres {
            val EXTERNAL_CONTENT_URI: Uri = Uri.parse("$EXTERNAL/audio/genres")
            val INTERNAL_CONTENT_URI: Uri = Uri.parse("$INTERNAL/audio/genres")
            const val DEFAULT_SORT_ORDER = "name"
            const val CONTENT_TYPE = "vnd.android.cursor.dir/genre"
            const val NAME = "name"
            const val GENRE = MediaStore.GENRE

            fun getContentUri(volumeName: String?): Uri = Uri.parse("content://media/$volumeName/audio/genres")

            object Members {
                val CONTENT_TYPE = "vnd.android.cursor.dir/genre-member"
                const val AUDIO_ID = "audio_id"
                const val GENRE_ID = "genre_id"
                const val TITLE = MediaStore.TITLE
                const val ARTIST = MediaStore.ARTIST
                const val ALBUM = MediaStore.ALBUM
                const val DURATION = MediaStore.DURATION
                const val TRACK = MediaStore.TRACK
                const val YEAR = MediaStore.YEAR
                const val DATA = MediaStore.DATA

                fun getContentUri(volumeName: String?, genreId: Long): Uri =
                    Uri.parse("content://media/$volumeName/audio/genres/$genreId/members")
            }
        }

        object Playlists {
            val EXTERNAL_CONTENT_URI: Uri = Uri.parse("$EXTERNAL/audio/playlists")
            val INTERNAL_CONTENT_URI: Uri = Uri.parse("$INTERNAL/audio/playlists")
            const val DEFAULT_SORT_ORDER = "name"
            const val CONTENT_TYPE = "vnd.android.cursor.dir/playlist"
            const val NAME = "name"
            const val DATA = MediaStore.DATA
            const val DATE_ADDED = MediaStore.DATE_ADDED
            const val DATE_MODIFIED = MediaStore.DATE_MODIFIED

            object Members {
                val CONTENT_TYPE = "vnd.android.cursor.dir/playlist-member"
                const val PLAYLIST_ID = "playlist_id"
                const val PLAY_ORDER = "play_order"
                const val AUDIO_ID = "audio_id"
                const val _ID = MediaStore._ID
            }
        }
    }

    object Images {
        const val MEDIA_TYPE = 1

        object Media {
            val EXTERNAL_CONTENT_URI: Uri = Uri.parse("$EXTERNAL/images/media")
            val INTERNAL_CONTENT_URI: Uri = Uri.parse("$INTERNAL/images/media")
            const val DEFAULT_SORT_ORDER = "bucket_display_name"
            const val _ID = MediaStore._ID
            const val DATA = MediaStore.DATA
            const val SIZE = MediaStore.SIZE
            const val DISPLAY_NAME = MediaStore.DISPLAY_NAME
            const val MIME_TYPE = MediaStore.MIME_TYPE
            const val TITLE = MediaStore.TITLE
            const val DATE_ADDED = MediaStore.DATE_ADDED
            const val DATE_MODIFIED = MediaStore.DATE_MODIFIED
            const val RELATIVE_PATH = MediaStore.RELATIVE_PATH
            const val IS_PENDING = MediaStore.IS_PENDING
            const val IS_FAVORITE = MediaStore.IS_FAVORITE
            const val BUCKET_ID = MediaStore.BUCKET_ID
            const val BUCKET_DISPLAY_NAME = MediaStore.BUCKET_DISPLAY_NAME
            const val DESCRIPTION = MediaStore.DESCRIPTION
            const val IS_PRIVATE = MediaStore.IS_PRIVATE
            const val LATITUDE = MediaStore.LATITUDE
            const val LONGITUDE = MediaStore.LONGITUDE
            const val ORIENTATION = MediaStore.ORIENTATION
            const val DATE_TAKEN = MediaStore.DATE_TAKEN
            const val CONTENT_TYPE = "vnd.android.cursor.dir/image"
            const val MINI_THUMB_MAGIC = MediaStore.MINI_THUMB_MAGIC
            const val PICASA_ID = MediaStore.PICASA_ID

            fun getContentUri(volumeName: String?): Uri = Uri.parse("content://media/$volumeName/images/media")
            fun getExternalContentUri(volumeName: String?): Uri = getContentUri(volumeName ?: "external")
        }

        object Thumbnails {
            val EXTERNAL_CONTENT_URI: Uri = Uri.parse("$EXTERNAL/images/thumbnails")
            val INTERNAL_CONTENT_URI: Uri = Uri.parse("$INTERNAL/images/thumbnails")
            const val CONTENT_TYPE = "vnd.android.cursor.dir/image-thumbnail"
            const val KIND = "kind"
            const val IMAGE_ID = "image_id"
            const val HEIGHT = "height"
            const val WIDTH = "width"
            const val THUMBNAIL = "thumbnail"
            const val MINI_KIND = 1
            const val FULL_SCREEN_KIND = 2
            const val MICRO_KIND = 3
        }
    }

    object Video {
        const val MEDIA_TYPE = 3

        object Media {
            val EXTERNAL_CONTENT_URI: Uri = Uri.parse("$EXTERNAL/video/media")
            val INTERNAL_CONTENT_URI: Uri = Uri.parse("$INTERNAL/video/media")
            const val DEFAULT_SORT_ORDER = "title"
            const val CONTENT_TYPE = "vnd.android.cursor.dir/video"
            const val DURATION = MediaStore.DURATION
            const val ARTIST = MediaStore.ARTIST
            const val ALBUM = MediaStore.ALBUM
            const val RESOLUTION = MediaStore.RESOLUTION
            const val TAGS = MediaStore.TAGS
            const val CATEGORY = MediaStore.CATEGORY
            const val LANGUAGE = MediaStore.LANGUAGE
            const val LATITUDE = MediaStore.LATITUDE
            const val LONGITUDE = MediaStore.LONGITUDE
            const val DATE_TAKEN = MediaStore.DATE_TAKEN
            const val BOOKMARK = MediaStore.BOOKMARK
            const val MINI_THUMB_MAGIC = MediaStore.MINI_THUMB_MAGIC
            const val DESCRIPTION = MediaStore.DESCRIPTION

            fun getContentUri(volumeName: String?): Uri = Uri.parse("content://media/$volumeName/video/media")
            fun getExternalContentUri(volumeName: String?): Uri = getContentUri(volumeName ?: "external")
        }

        object Thumbnails {
            val EXTERNAL_CONTENT_URI: Uri = Uri.parse("$EXTERNAL/video/thumbnails")
            val INTERNAL_CONTENT_URI: Uri = Uri.parse("$INTERNAL/video/thumbnails")
            const val CONTENT_TYPE = "vnd.android.cursor.dir/video-thumbnail"
            const val KIND = "kind"
            const val VIDEO_ID = "video_id"
            const val HEIGHT = "height"
            const val WIDTH = "width"
            const val MINI_KIND = 1
            const val MICRO_KIND = 3
        }
    }

    object Files {
        val EXTERNAL_CONTENT_URI: Uri = Uri.parse("$EXTERNAL/file")
        val INTERNAL_CONTENT_URI: Uri = Uri.parse("$INTERNAL/file")
        const val CONTENT_TYPE = "vnd.android.cursor.dir/file"
        const val MEDIA_TYPE = "media_type"
        const val MEDIA_TYPE_NONE = 0
        const val MEDIA_TYPE_IMAGE = 1
        const val MEDIA_TYPE_AUDIO = 2
        const val MEDIA_TYPE_VIDEO = 3
        const val MEDIA_TYPE_PLAYLIST = 4
        const val MEDIA_TYPE_SUBTITLE = 6
        const val FORMAT = "format"
        const val WIDTH = "width"
        const val HEIGHT = "height"
        const val TITLE = MediaStore.TITLE
        const val SIZE = MediaStore.SIZE
        const val DATE_ADDED = MediaStore.DATE_ADDED
        const val DATE_MODIFIED = MediaStore.DATE_MODIFIED
        const val MIME_TYPE = MediaStore.MIME_TYPE
        const val DATA = MediaStore.DATA
        const val PARENT = "parent"
        const val STORAGE_ID = "storage_id"

        fun getContentUri(volumeName: String?): Uri = Uri.parse("content://media/$volumeName/file")

        fun getContentUri(volumeName: String?, rowId: Long): Uri =
            Uri.parse("content://media/$volumeName/file/$rowId")
    }
}
