package com.myplayer.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * Переносимая сигнатура локального трека для облачной синхронизации плейлистов и лайков.
 * MediaStore._ID может измениться после переустановки ОС или переезда на другой телефон,
 * поэтому трек привязывается ещё и по имени файла, названию, артисту и длительности.
 */
@Immutable
data class CloudTrackSignature(
    val id: Long = 0L,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val fileName: String = "",
    val durationMs: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("artist", artist)
        put("album", album)
        put("fileName", fileName)
        put("durationMs", durationMs)
    }

    companion object {
        fun fromTrack(track: AudioTrack): CloudTrackSignature = CloudTrackSignature(
            id = track.id,
            title = track.title,
            artist = track.artist,
            album = track.album,
            fileName = track.fileName,
            durationMs = track.durationMs
        )

        fun fromJson(obj: JSONObject?): CloudTrackSignature? {
            if (obj == null) return null
            val title = obj.optString("title", "").trim()
            val fileName = obj.optString("fileName", "").trim()
            if (title.isEmpty() && fileName.isEmpty()) return null
            return CloudTrackSignature(
                id = obj.optLong("id", 0L),
                title = title,
                artist = obj.optString("artist", "").trim(),
                album = obj.optString("album", "").trim(),
                fileName = fileName,
                durationMs = obj.optLong("durationMs", 0L).coerceAtLeast(0L)
            )
        }
    }
}

/**
 * Чистое представление трека для юнит-тестов и переносимого сопоставления без Android-зависимостей.
 */
data class LocalTrackIndexEntry(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val fileName: String,
    val durationMs: Long
)

/** Индексы живут одну операцию синхронизации. При совпадении ID оба остаются пустыми. */
class LibraryMatchIndex(private val tracks: List<LocalTrackIndexEntry>) {
    private val byFile by lazy { tracks.groupBy { it.fileName.trim().lowercase(Locale.ROOT) } }
    private val byTitle by lazy { tracks.groupBy { AccountCloudSyncLogic.normalizeText(it.title) } }

    fun file(name: String) = byFile[name].orEmpty()
    fun title(name: String) = byTitle[name].orEmpty()
}

/** Сопоставление треков и объединение плейлистов. */
object AccountCloudSyncLogic {
    private val SPACE_REGEX = Regex("\\s+")

    fun normalizeText(raw: String): String =
        raw.trim().lowercase(Locale.ROOT).replace(SPACE_REGEX, " ")

    fun signatureKey(sig: CloudTrackSignature): String {
        val fn = sig.fileName.trim().lowercase(Locale.ROOT)
        if (fn.isNotEmpty()) return "fn:$fn|${sig.durationMs / 2000L}"
        return "ta:${normalizeText(sig.title)}|${normalizeText(sig.artist)}"
    }

    /**
     * Подбирает локальный `track.id` по переносимой облачной сигнатуре:
     * 1) Точный `id` (если совпало имя файла или название/длительность — быстрый путь после переустановки на том же телефоне)
     * 2) Точное `fileName` (+ ближайшая длительность в пределах ±3 сек)
     * 3) Нормализованные `(title, artist)` (+ ближайшая длительность)
     * 4) Нормализованный `title` + длительность в пределах ±3.5 сек
     */
    fun matchTrackId(
        sig: CloudTrackSignature,
        library: List<LocalTrackIndexEntry>,
        byId: Map<Long, LocalTrackIndexEntry> = library.associateBy { it.id },
        index: LibraryMatchIndex = LibraryMatchIndex(library)
    ): Long? {
        if (library.isEmpty()) return null

        val normTitle = normalizeText(sig.title)
        val normArtist = normalizeText(sig.artist)
        val normFile = sig.fileName.trim().lowercase(Locale.ROOT)

        // 1. Быстрый путь по MediaStore._ID
        if (sig.id != 0L) {
            val sameId = byId[sig.id]
            if (sameId != null) {
                val idMatchesFile = normFile.isNotEmpty() && sameId.fileName.trim().lowercase(Locale.ROOT) == normFile
                val idMatchesTitle = normTitle.isNotEmpty() && normalizeText(sameId.title) == normTitle
                val idMatchesDur = sig.durationMs <= 0L || sameId.durationMs <= 0L || abs(sameId.durationMs - sig.durationMs) <= 3_000L
                if (idMatchesFile || (idMatchesTitle && idMatchesDur)) {
                    return sameId.id
                }
            }
        }

        // 2. По точному имени файла
        if (normFile.isNotEmpty()) {
            val fileMatches = index.file(normFile)
            if (fileMatches.size == 1) return fileMatches[0].id
            if (fileMatches.size > 1) {
                val best = if (sig.durationMs > 0L) {
                    fileMatches.minByOrNull { abs(it.durationMs - sig.durationMs) }
                } else fileMatches.first()
                if (best != null) return best.id
            }
        }

        // 3. По (название + исполнитель)
        if (normTitle.isNotEmpty() && normArtist.isNotEmpty() && !normArtist.contains("unknown") && !normArtist.contains("неизвест")) {
            val taMatches = index.title(normTitle).filter {
                normalizeText(it.artist) == normArtist
            }
            if (taMatches.size == 1) return taMatches[0].id
            if (taMatches.size > 1) {
                val best = if (sig.durationMs > 0L) {
                    taMatches.minByOrNull { abs(it.durationMs - sig.durationMs) }
                } else taMatches.first()
                if (best != null) return best.id
            }
        }

        // 4. По названию + длительности ±3.5 сек
        if (normTitle.isNotEmpty() && sig.durationMs > 0L) {
            val titleMatches = index.title(normTitle).filter {
                    it.durationMs > 0L &&
                    abs(it.durationMs - sig.durationMs) <= 3_500L
            }
            if (titleMatches.isNotEmpty()) {
                return titleMatches.minByOrNull { abs(it.durationMs - sig.durationMs) }?.id
            }
        }

        return null
    }

    /**
     * Обновляет `trackIds` и `cloudTracks` плейлиста относительно текущей локальной медиатеки:
     * - если трек из облака найден на устройстве — привязывает его к актуальному локальному `id`;
     * - если трека пока нет на новом устройстве — сохраняет его `CloudTrackSignature` в `cloudTracks`,
     *   чтобы он не потерялся при следующей синхронизации и появился, когда файл перенесут.
     */
    fun reconcilePlaylistWithLibrary(
        playlist: UserPlaylist,
        library: List<LocalTrackIndexEntry>,
        byId: Map<Long, LocalTrackIndexEntry> = library.associateBy { it.id },
        index: LibraryMatchIndex = LibraryMatchIndex(library)
    ): UserPlaylist {
        if (library.isEmpty()) return playlist

        val resolvedIds = LinkedHashSet<Long>()
        val updatedSigs = ArrayList<CloudTrackSignature>()
        val seenSigKeys = HashSet<String>()

        if (playlist.cloudTracks.isNotEmpty()) {
            for (sig in playlist.cloudTracks) {
                val matchedId = matchTrackId(sig, library, byId, index)
                if (matchedId != null) {
                    resolvedIds.add(matchedId)
                    val entry = byId[matchedId]
                    val freshSig = if (entry != null) {
                        CloudTrackSignature(entry.id, entry.title, entry.artist, entry.album, entry.fileName, entry.durationMs)
                    } else sig
                    val k = signatureKey(freshSig)
                    if (seenSigKeys.add(k)) updatedSigs.add(freshSig)
                } else {
                    // Трек пока отсутствует на этом устройстве — бережно сохраняем сигнатуру
                    val k = signatureKey(sig)
                    if (seenSigKeys.add(k)) updatedSigs.add(sig)
                }
            }
            // Подхватываем локальные ID, если они были добавлены до создания cloudTracks
            for (tid in playlist.trackIds) {
                if (tid in byId) {
                    val entry = byId[tid]!!
                    val sig = CloudTrackSignature(entry.id, entry.title, entry.artist, entry.album, entry.fileName, entry.durationMs)
                    val k = signatureKey(sig)
                    if (resolvedIds.add(tid) && seenSigKeys.add(k)) {
                        updatedSigs.add(sig)
                    }
                }
            }
        } else {
            for (tid in playlist.trackIds) {
                resolvedIds.add(tid)
                val entry = byId[tid]
                if (entry != null) {
                    val sig = CloudTrackSignature(entry.id, entry.title, entry.artist, entry.album, entry.fileName, entry.durationMs)
                    val k = signatureKey(sig)
                    if (seenSigKeys.add(k)) updatedSigs.add(sig)
                }
            }
        }

        val nextIds = resolvedIds.toList()
        return if (nextIds == playlist.trackIds && updatedSigs == playlist.cloudTracks) {
            playlist
        } else {
            playlist.copy(trackIds = nextIds, cloudTracks = updatedSigs)
        }
    }
}

data class CloudSyncUiState(
    val isSyncing: Boolean = false,
    val lastSyncedAtMs: Long = 0L,
    val cloudVersion: Int = 0,
    val hasPendingChanges: Boolean = false,
    val lastError: String? = null,
    val syncedCardsCount: Int = 0,
    val syncedPlaylistsCount: Int = 0,
    val syncedCoins: Int = 0,
    val syncedShards: Int = 0
)

/**
 * Менеджер облачной синхронизации аккаунта BakaBacker:
 * синхронизирует гачу (карты, косметику, монеты, осколки, гарант, стрик, историю),
 * пользовательские плейлисты (с переносимыми сигнатурами треков),
 * победу над секретным боссом (тема Glitch) и лайки «Моей волны».
 */
object AccountCloudSyncManager {
    private const val PREFS_NAME = "baka_backer_cloud_sync_prefs"
    private const val KEY_SYNCED_USER_ID = "synced_user_id"
    private const val KEY_CLOUD_VERSION = "cloud_version"
    private const val KEY_LAST_SYNCED_AT = "last_synced_at"
    private const val KEY_DIRTY = "dirty"
    private const val KEY_PENDING_LIKED_SIGS = "pending_liked_sigs_json"

    private const val DEBOUNCE_PUSH_MS = 1_400L

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val _syncState = MutableStateFlow(CloudSyncUiState())
    val syncState: StateFlow<CloudSyncUiState> = _syncState.asStateFlow()

    @Volatile
    var isApplyingCloudSnapshot: Boolean = false
        private set

    @Volatile
    private var initialized: Boolean = false

    private var pendingDebounceRunnable: Runnable? = null

    /**
     * Колбэки для бесшовной интеграции с PlayerViewModel (живые плейлисты, медиатека и лайки).
     */
    @Volatile
    var localTracksProvider: (() -> List<AudioTrack>)? = null

    @Volatile
    var localLikedTrackIdsProvider: (() -> Set<Long>)? = null

    @Volatile
    var onCloudPlaylistsAndLikesApplied: ((playlists: List<UserPlaylist>, likedSigs: List<CloudTrackSignature>) -> Unit)? = null

    @Volatile
    var onBossStatsUpdated: (() -> Unit)? = null

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appCtx = context.applicationContext
            val p = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val gacha = GachaManager.state.value
            val playlists = PlaylistStorage.loadPlaylists(appCtx)
            _syncState.value = CloudSyncUiState(
                lastSyncedAtMs = p.getLong(KEY_LAST_SYNCED_AT, 0L),
                cloudVersion = p.getInt(KEY_CLOUD_VERSION, 0),
                hasPendingChanges = p.getBoolean(KEY_DIRTY, false),
                syncedCardsCount = gacha.ownedItemIds.size,
                syncedPlaylistsCount = playlists.size,
                syncedCoins = gacha.crystals,
                syncedShards = gacha.shards
            )
            initialized = true
        }
    }

    /**
     * Вызывается после любых локальных изменений (гача, валюта, плейлисты, босс, лайки).
     * Ставит флаг dirty (сохраняется на диск на случай офлайна) и планирует фоновую отправку.
     */
    fun markDirtyAndScheduleSync(context: Context) {
        if (isApplyingCloudSnapshot) return
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        GlobalLeaderboardManager.ensureLoaded(appCtx)
        if (!GlobalLeaderboardManager.authState.isLoggedIn) return

        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DIRTY, true)
            .apply()
        _syncState.update { it.copy(hasPendingChanges = true) }

        mainHandler.post {
            pendingDebounceRunnable?.let { mainHandler.removeCallbacks(it) }
            val r = Runnable {
                pendingDebounceRunnable = null
                syncNow(appCtx, forcePullFirst = false)
            }
            pendingDebounceRunnable = r
            mainHandler.postDelayed(r, DEBOUNCE_PUSH_MS)
        }
    }

    /**
     * Загружает отложенные облачные лайки, если они пришли до того, как локальная медиатека успела загрузиться.
     */
    fun loadPendingLikedSignatures(context: Context): List<CloudTrackSignature> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PENDING_LIKED_SIGS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    CloudTrackSignature.fromJson(arr.optJSONObject(i))?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun savePendingLikedSignatures(context: Context, sigs: List<CloudTrackSignature>) {
        val arr = JSONArray()
        sigs.forEach { arr.put(it.toJson()) }
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PENDING_LIKED_SIGS, arr.toString())
            .apply()
    }

    /**
     * Объединяет лайки этого устройства с лайками из другого профиля — по переносимой подписи
     * трека, а не по id файла. Возвращает итоговый список и сохраняет его как отложенный.
     */
    internal fun mergeLikedSignatures(context: Context, incoming: List<CloudTrackSignature>): List<CloudTrackSignature> {
        val merged = LinkedHashMap<String, CloudTrackSignature>()
        for (sig in loadPendingLikedSignatures(context) + incoming) {
            val key = AccountCloudSyncLogic.signatureKey(sig)
            if (key !in merged) merged[key] = sig
        }
        val list = merged.values.toList()
        savePendingLikedSignatures(context, list)
        return list
    }

    /** Плейлисты и лайки из другого профиля применены: живой список в плеере перечитывается (вызов в главном потоке). */
    internal fun notifyProfileRestored(playlists: List<UserPlaylist>, liked: List<CloudTrackSignature>) {
        mainHandler.post {
            onCloudPlaylistsAndLikesApplied?.invoke(playlists, liked)
            onBossStatsUpdated?.invoke()
        }
    }

    /**
     * Сбрасывает привязку версии к прошлому аккаунту при выходе (не трогая локальные плейлисты на телефоне).
     */
    fun onAccountLoggedOut(context: Context) {
        val appCtx = context.applicationContext
        mainHandler.post {
            pendingDebounceRunnable?.let { mainHandler.removeCallbacks(it) }
            pendingDebounceRunnable = null
        }
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_SYNCED_USER_ID, 0)
            .putInt(KEY_CLOUD_VERSION, 0)
            .putBoolean(KEY_DIRTY, false)
            .remove(KEY_PENDING_LIKED_SIGS)
            .apply()
        _syncState.update {
            it.copy(
                isSyncing = false,
                cloudVersion = 0,
                hasPendingChanges = false,
                lastError = null
            )
        }
    }

    /**
     * Полная двусторонняя синхронизация аккаунта (гача + валюта + плейлисты + босс + лайки).
     * Безопасна при переустановке, переезде на новый телефон и смене аккаунта.
     */
    fun syncNow(
        context: Context,
        forcePullFirst: Boolean = false,
        onDone: ((ok: Boolean, errorMsg: String?) -> Unit)? = null
    ) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        GlobalLeaderboardManager.ensureLoaded(appCtx)
        val auth = GlobalLeaderboardManager.authState
        if (!auth.isLoggedIn || auth.token.isBlank()) {
            onDone?.invoke(false, "Сначала войдите в аккаунт")
            return
        }

        val addr = OnlineServerConfig.getServerAddress(appCtx)
        _syncState.update { it.copy(isSyncing = true, lastError = null) }

        executor.execute {
            try {
                val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val syncedUid = prefs.getInt(KEY_SYNCED_USER_ID, 0)
                val storedVersion = prefs.getInt(KEY_CLOUD_VERSION, 0)
                val switchingAccount = syncedUid != 0 && syncedUid != auth.userId

                // При смене аккаунта на том же телефоне сначала чистым GET подтягиваем чужое облако,
                // чтобы карты и монеты предыдущего аккаунта не смешались с новым!
                if (switchingAccount) {
                    val getResp = RawSocketHttp.request(
                        serverAddress = addr,
                        method = "GET",
                        path = "/api/account/cloud",
                        token = auth.token
                    )
                    val getObj = getResp.json
                    if (getResp.statusCode == 200 && getObj != null && getObj.optBoolean("ok")) {
                        val srvVer = getObj.optInt("version", 0)
                        val srvCloud = getObj.optJSONObject("cloudData") ?: JSONObject()
                        if (srvVer > 0) {
                            applyCloudSnapshot(appCtx, auth.userId, srvVer, getObj.optLong("updatedAt", System.currentTimeMillis()), srvCloud, replaceGacha = true)
                            mainHandler.post { onDone?.invoke(true, null) }
                            return@execute
                        } else {
                            // Новый пустой аккаунт — сбрасываем локальную гачу к стартовому состоянию перед первой загрузкой
                            isApplyingCloudSnapshot = true
                            try {
                                GachaManager.resetToDefaultState(appCtx)
                            } finally {
                                isApplyingCloudSnapshot = false
                            }
                        }
                    } else if (getResp.statusCode == 401) {
                        finishSyncError("Сессия истекла — войдите заново", onDone)
                        return@execute
                    }
                } else if (forcePullFirst && storedVersion == 0) {
                    // Свежая установка (syncedUid == 0): сначала проверяем, есть ли уже облако на сервере.
                    val getResp = RawSocketHttp.request(
                        serverAddress = addr,
                        method = "GET",
                        path = "/api/account/cloud",
                        token = auth.token
                    )
                    val getObj = getResp.json
                    if (getResp.statusCode == 200 && getObj != null && getObj.optBoolean("ok")) {
                        val srvVer = getObj.optInt("version", 0)
                        val srvCloud = getObj.optJSONObject("cloudData") ?: JSONObject()
                        val localGacha = GachaManager.state.value
                        val localPlaylists = PlaylistStorage.loadPlaylists(appCtx)
                        val isFreshStarterInstall = localGacha.totalPulls == 0 &&
                            localGacha.ownedItemIds.isEmpty() &&
                            localGacha.shards == 0 &&
                            localGacha.crystals == 300 &&
                            localPlaylists.isEmpty()
                        if (srvVer > 0 && isFreshStarterInstall) {
                            // Чистая переустановка — мгновенно восстанавливаем 100% данных с сервера!
                            applyCloudSnapshot(appCtx, auth.userId, srvVer, getObj.optLong("updatedAt", System.currentTimeMillis()), srvCloud, replaceGacha = true)
                            mainHandler.post { onDone?.invoke(true, null) }
                            return@execute
                        }
                    }
                }

                // Строим актуальный локальный снапшот и отправляем на атомарное серверное слияние
                val baseVersion = if (syncedUid == auth.userId) storedVersion else 0
                val payload = buildLocalSyncPayload(appCtx, baseVersion)

                val resp = RawSocketHttp.request(
                    serverAddress = addr,
                    method = "POST",
                    path = "/api/account/cloud/sync",
                    token = auth.token,
                    bodyJson = payload
                )
                val obj = resp.json
                if (resp.statusCode == 200 && obj != null && obj.optBoolean("ok")) {
                    val newVer = obj.optInt("version", baseVersion + 1)
                    val updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                    val mergedCloud = obj.optJSONObject("cloudData") ?: JSONObject()
                    applyCloudSnapshot(appCtx, auth.userId, newVer, updatedAt, mergedCloud, replaceGacha = true)
                    mainHandler.post { onDone?.invoke(true, null) }
                } else {
                    val code = obj?.optString("error")
                    val err = when {
                        resp.statusCode == 404 -> "Обновите сервер BakaBacker для облачной синхронизации"
                        resp.statusCode == 413 -> "Слишком большой объём плейлистов для облака"
                        else -> GlobalLeaderboardManager.localizedError(code, obj?.optInt("retryAfterSec", 0) ?: 0)
                    }
                    finishSyncError(err, onDone)
                }
            } catch (e: Exception) {
                val msg = when (e) {
                    is java.net.SocketTimeoutException -> "Сервер не отвечает (сохранено офлайн)"
                    is java.net.ConnectException -> "Нет связи с сервером (сохранено офлайн)"
                    else -> "Ошибка синхронизации (повторим при подключении)"
                }
                finishSyncError(msg, onDone)
            }
        }
    }

    private fun finishSyncError(message: String, onDone: ((Boolean, String?) -> Unit)?) {
        _syncState.update { it.copy(isSyncing = false, lastError = message) }
        mainHandler.post { onDone?.invoke(false, message) }
    }

    /** Снимок профиля устройства целиком (гача, плейлисты, босс, лайки) — в облако и в резервную копию. */
    internal fun buildLocalSyncPayload(context: Context, baseVersion: Int): JSONObject {
        GachaManager.ensureInitialized(context)
        val gachaJson = GachaManager.exportStateToJson()

        val tracks = localTracksProvider?.invoke().orEmpty()
        val tracksById = tracks.associateBy { it.id }

        val playlists = PlaylistStorage.loadPlaylists(context)
        val playlistsArr = JSONArray()
        for (pl in playlists) {
            val sigs = buildPlaylistSignatures(pl, tracksById)
            val tracksArr = JSONArray()
            sigs.forEach { tracksArr.put(it.toJson()) }
            playlistsArr.put(
                JSONObject().apply {
                    put("id", pl.id)
                    put("name", pl.name)
                    put("createdAt", pl.createdAt)
                    put("updatedAt", maxOf(pl.createdAt, pl.updatedAt))
                    put("tracks", tracksArr)
                }
            )
        }

        val deletedMap = PlaylistStorage.loadDeletedPlaylistTombstones(context)
        val deletedObj = JSONObject()
        deletedMap.forEach { (id, ts) -> deletedObj.put(id, ts) }

        val bossStats = NamelessDeityStatsStore.load(context)
        val bossObj = JSONObject().apply {
            put("attempts", bossStats.attempts)
            put("victories", bossStats.victories)
            put("bestTimeSec", bossStats.bestTimeSec.toDouble())
            put("bestRank", bossStats.bestRank)
            put("noHitCleared", bossStats.noHitCleared)
            put("introSeen", bossStats.introSeen)
        }

        val likedIds = localLikedTrackIdsProvider?.invoke().orEmpty()
        val likedArr = JSONArray()
        val seenLikeKeys = HashSet<String>()
        for (lid in likedIds) {
            val tr = tracksById[lid] ?: continue
            val sig = CloudTrackSignature.fromTrack(tr)
            if (seenLikeKeys.add(AccountCloudSyncLogic.signatureKey(sig))) {
                likedArr.put(sig.toJson())
            }
        }
        // Не теряем отложенные облачные лайки, если локальные файлы ещё не подгрузились
        for (pendingSig in loadPendingLikedSignatures(context)) {
            if (seenLikeKeys.add(AccountCloudSyncLogic.signatureKey(pendingSig))) {
                likedArr.put(pendingSig.toJson())
            }
        }

        return JSONObject().apply {
            put("baseVersion", baseVersion)
            put("gacha", gachaJson)
            put("playlists", playlistsArr)
            put("deletedPlaylists", deletedObj)
            put("boss", bossObj)
            put("likedTracks", likedArr)
        }
    }

    private fun buildPlaylistSignatures(
        playlist: UserPlaylist,
        tracksById: Map<Long, AudioTrack>
    ): List<CloudTrackSignature> {
        val out = ArrayList<CloudTrackSignature>()
        val seenKeys = HashSet<String>()
        for (tid in playlist.trackIds) {
            val tr = tracksById[tid]
            if (tr != null) {
                val sig = CloudTrackSignature.fromTrack(tr)
                if (seenKeys.add(AccountCloudSyncLogic.signatureKey(sig))) out.add(sig)
            } else {
                val existing = playlist.cloudTracks.firstOrNull { it.id == tid }
                if (existing != null && seenKeys.add(AccountCloudSyncLogic.signatureKey(existing))) {
                    out.add(existing)
                }
            }
        }
        // Сохраняем переносимые треки, которых пока нет на этом устройстве
        for (sig in playlist.cloudTracks) {
            val k = AccountCloudSyncLogic.signatureKey(sig)
            if (seenKeys.add(k)) {
                // Только если этого трека нет среди текущих локальных ID (иначе он уже добавлен или удалён пользователем)
                if (sig.id == 0L || sig.id !in tracksById) {
                    out.add(sig)
                }
            }
        }
        return out
    }

    private fun applyCloudSnapshot(
        context: Context,
        userId: Int,
        version: Int,
        updatedAt: Long,
        cloud: JSONObject,
        replaceGacha: Boolean
    ) {
        isApplyingCloudSnapshot = true
        try {
            // 1. Гача и валюта
            val gachaObj = cloud.optJSONObject("gacha")
            if (replaceGacha && gachaObj != null && gachaObj.length() > 0) {
                GachaManager.importStateFromCloudJson(context, gachaObj)
            }

            // 2. Плейлисты и tombstones удалений
            val playlistsArr = cloud.optJSONArray("playlists")
            val tracks = localTracksProvider?.invoke().orEmpty()
            val indexEntries = tracks.map {
                LocalTrackIndexEntry(it.id, it.title, it.artist, it.album, it.fileName, it.durationMs)
            }
            val indexById = indexEntries.associateBy { it.id }
            val matchIndex = LibraryMatchIndex(indexEntries)

            val restoredPlaylists: List<UserPlaylist>? = if (playlistsArr != null) {
                buildList {
                    for (i in 0 until playlistsArr.length()) {
                        val po = playlistsArr.optJSONObject(i) ?: continue
                        val pid = po.optString("id", "").trim()
                        val pname = po.optString("name", "").trim()
                        if (pid.isEmpty() || pname.isEmpty()) continue
                        val createdAt = po.optLong("createdAt", 0L)
                        val plUpdatedAt = po.optLong("updatedAt", createdAt)
                        val tArr = po.optJSONArray("tracks")
                        val sigs = buildList {
                            if (tArr != null) {
                                for (j in 0 until tArr.length()) {
                                    CloudTrackSignature.fromJson(tArr.optJSONObject(j))?.let { add(it) }
                                }
                            }
                        }
                        val rawIds = sigs.mapNotNull { it.id.takeIf { id -> id != 0L } }.distinct()
                        val rawPl = UserPlaylist(
                            id = pid,
                            name = pname,
                            trackIds = rawIds,
                            createdAt = createdAt,
                            updatedAt = maxOf(createdAt, plUpdatedAt),
                            cloudTracks = sigs
                        )
                        add(AccountCloudSyncLogic.reconcilePlaylistWithLibrary(rawPl, indexEntries, indexById, matchIndex))
                    }
                }
            } else null

            val delObj = cloud.optJSONObject("deletedPlaylists")
            if (delObj != null) {
                val delMap = HashMap<String, Long>()
                val keys = delObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = delObj.optLong(k, 0L)
                    if (k.isNotBlank() && v > 0L) delMap[k] = v
                }
                PlaylistStorage.saveDeletedPlaylistTombstones(context, delMap)
            }

            if (restoredPlaylists != null) {
                PlaylistStorage.savePlaylists(context, restoredPlaylists)
            }

            // 3. Победа над Божеством (тема Glitch)
            val bossObj = cloud.optJSONObject("boss")
            if (bossObj != null && bossObj.length() > 0) {
                NamelessDeityStatsStore.mergeFromCloud(
                    context = context,
                    attempts = bossObj.optInt("attempts", 0),
                    victories = bossObj.optInt("victories", 0),
                    bestTimeSec = bossObj.optDouble("bestTimeSec", 0.0).toFloat(),
                    bestRank = bossObj.optString("bestRank", ""),
                    noHitCleared = bossObj.optBoolean("noHitCleared", false),
                    introSeen = bossObj.optBoolean("introSeen", false)
                )
            }

            // 4. Лайки локальных треков («Моя волна»)
            val likesArr = cloud.optJSONArray("likedTracks")
            val likedSigs = buildList {
                if (likesArr != null) {
                    for (i in 0 until likesArr.length()) {
                        CloudTrackSignature.fromJson(likesArr.optJSONObject(i))?.let { add(it) }
                    }
                }
            }
            savePendingLikedSignatures(context, likedSigs)

            // Сохраняем метаданные синхронизации
            val now = if (updatedAt > 0L) updatedAt else System.currentTimeMillis()
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putInt(KEY_SYNCED_USER_ID, userId)
                .putInt(KEY_CLOUD_VERSION, version)
                .putLong(KEY_LAST_SYNCED_AT, now)
                .putBoolean(KEY_DIRTY, false)
                .apply()

            val gachaNow = GachaManager.state.value
            val finalPlaylists = restoredPlaylists ?: PlaylistStorage.loadPlaylists(context)
            _syncState.value = CloudSyncUiState(
                isSyncing = false,
                lastSyncedAtMs = now,
                cloudVersion = version,
                hasPendingChanges = false,
                lastError = null,
                syncedCardsCount = gachaNow.ownedItemIds.size,
                syncedPlaylistsCount = finalPlaylists.size,
                syncedCoins = gachaNow.crystals,
                syncedShards = gachaNow.shards
            )

            mainHandler.post {
                onCloudPlaylistsAndLikesApplied?.invoke(finalPlaylists, likedSigs)
                onBossStatsUpdated?.invoke()
            }
        } finally {
            isApplyingCloudSnapshot = false
        }
    }
}
