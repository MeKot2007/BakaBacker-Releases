package com.myplayer.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Правила слияния двух профилей — файла резервной копии и текущих данных (или двух устройств):
 *  - карты, темы и прочие покупки — объединение;
 *  - монеты, осколки, гаранты и задания — целиком от того состояния, что менялось последним
 *    (по монотонной ревизии [GachaManager.currentRevision]), иначе потраченное вернулось бы;
 *  - рекорды — больший (время — меньшее), флаги достижений — «или»;
 *  - плейлисты и лайки — по (исполнитель, название, длительность), а не по id файла.
 */
internal object ProfileMerge {
    /** Столько же записей истории хранится в настройках. */
    private const val HISTORY_LIMIT = 60

    /** Результат слияния гачи: состояние и то, чьи монеты и задания в нём остались. */
    data class GachaMerge(val state: GachaState, val currencyFromIncoming: Boolean)

    /** Нетронутое начало: свежая установка, на которой ещё ничего не заработано. */
    fun isPristine(s: GachaState): Boolean =
        s.totalPulls == 0 && s.ownedItemIds.isEmpty() && s.history.isEmpty() && s.shards == 0 &&
            s.crystals == 300 && s.pity4 == 0 && s.pity5 == 0 &&
            s.checkInStreak == 0 && s.lastCheckInDate.isEmpty() && !s.bossVictoryRewardClaimed &&
            s.dailyTracksListened == 0 && s.dailyGamesPlayed == 0 && s.claimedQuestIds.isEmpty()

    /**
     * Сливает гачу [incoming] (из копии, с ревизией [incomingRevision]) с текущей [local].
     * На нетронутом устройстве копия забирает всё; пустая копия ничего не меняет.
     */
    fun gacha(local: GachaState, localRevision: Long, incoming: GachaState, incomingRevision: Long): GachaMerge {
        if (isPristine(incoming)) return GachaMerge(local, false)
        val fromIncoming = isPristine(local) || incomingRevision >= localRevision
        val (winner, loser) = if (fromIncoming) incoming to local else local to incoming
        // задания и отметки дня: у кого какой день — прогресс того же дня складываем, чужой день не трогаем
        val sameQuestDay = winner.questDate == loser.questDate
        // серия отметок: остаётся длинная — её можно продолжить; при равенстве — более поздняя
        val checkIn = if (winner.checkInStreak > loser.checkInStreak ||
            (winner.checkInStreak == loser.checkInStreak && winner.lastCheckInDate >= loser.lastCheckInDate)
        ) winner else loser
        val merged = winner.copy(
            ownedItemIds = local.ownedItemIds + incoming.ownedItemIds,
            history = (local.history + incoming.history)
                .distinctBy { it.timestampMs to it.itemId }
                .sortedByDescending { it.timestampMs }
                .take(HISTORY_LIMIT),
            claimedQuestIds = if (sameQuestDay) winner.claimedQuestIds + loser.claimedQuestIds else winner.claimedQuestIds,
            dailyTracksListened = if (sameQuestDay) maxOf(winner.dailyTracksListened, loser.dailyTracksListened) else winner.dailyTracksListened,
            dailyGamesPlayed = if (sameQuestDay) maxOf(winner.dailyGamesPlayed, loser.dailyGamesPlayed) else winner.dailyGamesPlayed,
            checkInStreak = checkIn.checkInStreak,
            lastCheckInDate = checkIn.lastCheckInDate,
            bossVictoryRewardClaimed = local.bossVictoryRewardClaimed || incoming.bossVictoryRewardClaimed
        )
        return GachaMerge(merged, fromIncoming)
    }

    /**
     * Сливает плейлисты и отметки об удалении: один плейлист с двух устройств остаётся в более поздней
     * правке; удаление побеждает, только если оно позже правки. Возвращает живые плейлисты и надгробия.
     */
    fun playlists(
        local: List<UserPlaylist>,
        incoming: List<UserPlaylist>,
        localDeleted: Map<String, Long>,
        incomingDeleted: Map<String, Long>
    ): Pair<List<UserPlaylist>, Map<String, Long>> {
        val tombstones = LinkedHashMap<String, Long>()
        for ((id, at) in localDeleted) tombstones[id] = maxOf(tombstones[id] ?: 0L, at)
        for ((id, at) in incomingDeleted) tombstones[id] = maxOf(tombstones[id] ?: 0L, at)
        val alive = LinkedHashMap<String, UserPlaylist>()
        for (playlist in local + incoming) {
            val edited = maxOf(playlist.createdAt, playlist.updatedAt)
            val deletedAt = tombstones[playlist.id]
            if (deletedAt != null && deletedAt >= edited) continue
            val known = alive[playlist.id]
            if (known == null || maxOf(known.createdAt, known.updatedAt) < edited) alive[playlist.id] = playlist
        }
        // надгробие старше живого плейлиста больше ни на что не влияет
        alive.keys.forEach { tombstones.remove(it) }
        return alive.values.toList() to tombstones
    }

    /** Лайки двух профилей по переносимой подписи трека; порядок — сначала текущие. */
    fun liked(local: List<CloudTrackSignature>, incoming: List<CloudTrackSignature>): List<CloudTrackSignature> {
        val merged = LinkedHashMap<String, CloudTrackSignature>()
        for (sig in local + incoming) {
            val key = AccountCloudSyncLogic.signatureKey(sig)
            if (key !in merged) merged[key] = sig
        }
        return merged.values.toList()
    }

    /** Рекорды: остаётся больший (для времени вызывается с отрицательными значениями — тогда меньшее). */
    fun bestScores(local: Map<String, Int>, incoming: Map<String, Int>): Map<String, Int> {
        val merged = LinkedHashMap<String, Int>(local)
        for ((game, score) in incoming) merged[game] = maxOf(merged[game] ?: 0, score)
        return merged
    }
}

/** Рекорды мини-игр: лежат в настройках каждой игры; в резервную копию уходят все вместе. */
internal object LocalRecords {
    // файл настроек → ключи рекордов в нём (те же, что собирает GlobalLeaderboardManager.collectLocalBestScores)
    private val stores = listOf(
        "baka_backer_snake_prefs" to listOf("snake_best_classic", "snake_best_wrap", "snake_best_turbo"),
        "baka_backer_tetris_prefs" to listOf("tetris_high_score"),
        "baka_backer_dino_prefs" to listOf("dino_high_score", "dino_high_score_turbo"),
        "baka_backer_zombie_shooter_prefs" to listOf("zombie_best_score"),
        "baka_comm_beatflight_prefs" to listOf("best"),
        "baka_comm_skyrelay_prefs" to listOf("best"),
        "baka_comm_pinball_prefs" to listOf("best"),
        "baka_comm_seal_sumo_prefs" to listOf("best")
    )

    /** Baka Sekai хранит отдельный рекорд для каждой песни: rec_<песня>_score. */
    private const val SEKAI = "baka_backer_sekai_prefs"

    private fun isSekaiRecord(key: String): Boolean = key.startsWith("rec_") && key.endsWith("_score")

    fun export(context: Context): JSONObject = JSONObject().apply {
        for ((file, keys) in stores) {
            val prefs = context.getSharedPreferences(file, Context.MODE_PRIVATE)
            val entries = JSONObject()
            keys.forEach { key -> if (prefs.contains(key)) entries.put(key, prefs.getInt(key, 0)) }
            if (entries.length() > 0) put(file, entries)
        }
        val sekai = JSONObject()
        context.getSharedPreferences(SEKAI, Context.MODE_PRIVATE).all.forEach { (key, value) ->
            if (value is Int && isSekaiRecord(key)) sekai.put(key, value)
        }
        if (sekai.length() > 0) put(SEKAI, sekai)
    }

    /** Объединяет рекорды устройства с рекордами из копии (берётся больший); возвращает число улучшенных. */
    fun merge(context: Context, incoming: JSONObject?): Int {
        if (incoming == null) return 0
        var improved = 0
        for (file in incoming.keys()) {
            val entries = incoming.optJSONObject(file) ?: continue
            val prefs = context.getSharedPreferences(file, Context.MODE_PRIVATE)
            val editor = prefs.edit()
            for (key in entries.keys()) {
                val value = entries.optInt(key, 0)
                if (value <= 0 || !isKnown(file, key)) continue
                if (value > prefs.getInt(key, 0)) {
                    editor.putInt(key, value)
                    improved++
                }
            }
            editor.apply()
        }
        return improved
    }

    private fun isKnown(file: String, key: String): Boolean =
        if (file == SEKAI) isSekaiRecord(key) else stores.firstOrNull { it.first == file }?.second?.contains(key) == true
}

/**
 * Единая резервная копия профиля в одном JSON-файле: для переноса между телефоном и компьютером,
 * когда сервер недоступен. Те же разделы, что уходят в облако, плюс ревизия гачи и рекорды игр.
 * При открытии копия не затирает данные, а сливается с ними по правилам [ProfileMerge].
 */
internal object CloudBackup {
    const val FORMAT = "bakabacker-backup"
    const val VERSION = 1

    /** Что дало открытие копии — для сообщения в диалоге. */
    data class Report(
        val newCards: Int,
        val playlistsAdded: Int,
        val likedAdded: Int,
        val recordsImproved: Int,
        val currencyFromCopy: Boolean,
        val coins: Int
    ) {
        val changed: Boolean get() = newCards > 0 || playlistsAdded > 0 || likedAdded > 0 || recordsImproved > 0 || currencyFromCopy

        fun summary(): String {
            val lines = ArrayList<String>()
            if (newCards > 0) lines += "карточек добавлено: $newCards"
            if (playlistsAdded > 0) lines += "плейлистов добавлено: $playlistsAdded"
            if (likedAdded > 0) lines += "лайков добавлено: $likedAdded"
            if (recordsImproved > 0) lines += "рекордов улучшено: $recordsImproved"
            if (currencyFromCopy) lines += "монеты и задания взяты из копии ($coins монет)"
            return if (lines.isEmpty()) "Всё из копии уже есть на этом устройстве."
            else "Профиль объединён: " + lines.joinToString(", ") + "."
        }
    }

    fun suggestedFileName(nowMs: Long = System.currentTimeMillis()): String =
        "bakabacker-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs)) + ".json"

    /** Снимок профиля этого устройства целиком. */
    fun build(context: Context): JSONObject {
        val data = AccountCloudSyncManager.buildLocalSyncPayload(context, baseVersion = 0)
        data.remove("baseVersion")
        data.put("gacha", GachaManager.exportStateForBackup())
        data.put("records", LocalRecords.export(context))
        return JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("platform", AppPlatform.bridge?.platformName ?: "android")
            .put("exportedAt", System.currentTimeMillis())
            .put("data", data)
    }

    /** Сливает копию с профилем устройства; при ошибке в файле — [IllegalArgumentException] с текстом для игрока. */
    fun mergeIntoApp(context: Context, copy: JSONObject): Report {
        if (copy.optString("format") != FORMAT) throw IllegalArgumentException("Это не резервная копия Baka Backer.")
        val data = copy.optJSONObject("data") ?: throw IllegalArgumentException("В файле нет данных профиля.")
        GachaManager.ensureInitialized(context)
        AccountCloudSyncManager.ensureInitialized(context)

        // 1. Карты, валюта, задания
        var currencyFromCopy = false
        var newCards = 0
        val gachaJson = data.optJSONObject("gacha")
        if (gachaJson != null && gachaJson.length() > 0) {
            val local = GachaManager.state.value
            val incoming = GachaManager.parseStateFromJson(gachaJson)
            val incomingRevision = gachaJson.optLong("rev", 0L)
            val merge = ProfileMerge.gacha(local, GachaManager.currentRevision(), incoming, incomingRevision)
            newCards = merge.state.ownedItemIds.size - local.ownedItemIds.size
            currencyFromCopy = merge.currencyFromIncoming
            GachaManager.adoptMergedState(context, merge.state, notBelow = incomingRevision)
        }

        // 2. Плейлисты и отметки удалений
        val parsedPlaylists = buildList {
            val incoming = data.optJSONArray("playlists") ?: return@buildList
            for (i in 0 until incoming.length()) {
                val po = incoming.optJSONObject(i) ?: continue
                val id = po.optString("id", "").trim()
                val name = po.optString("name", "").trim()
                if (id.isEmpty() || name.isEmpty()) continue
                val createdAt = po.optLong("createdAt", 0L)
                val tracks = po.optJSONArray("tracks")
                val signatures = buildList {
                    if (tracks != null) for (j in 0 until tracks.length()) CloudTrackSignature.fromJson(tracks.optJSONObject(j))?.let(::add)
                }
                add(
                    UserPlaylist(
                        id = id,
                        name = name,
                        trackIds = signatures.mapNotNull { it.id.takeIf { value -> value != 0L } }.distinct(),
                        createdAt = createdAt,
                        updatedAt = maxOf(createdAt, po.optLong("updatedAt", createdAt)),
                        cloudTracks = signatures
                    )
                )
            }
        }
        val localPlaylists = PlaylistStorage.loadPlaylists(context)
        val incomingDeleted = HashMap<String, Long>()
        data.optJSONObject("deletedPlaylists")?.let { deleted ->
            val keys = deleted.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val at = deleted.optLong(id, 0L)
                if (id.isNotBlank() && at > 0L) incomingDeleted[id] = at
            }
        }
        val (playlists, tombstones) = ProfileMerge.playlists(
            localPlaylists, parsedPlaylists, PlaylistStorage.loadDeletedPlaylistTombstones(context), incomingDeleted
        )
        val localIds = localPlaylists.map { it.id }.toSet()
        val tracks = AccountCloudSyncManager.localTracksProvider?.invoke().orEmpty()
        val index = tracks.map { LocalTrackIndexEntry(it.id, it.title, it.artist, it.album, it.fileName, it.durationMs) }
        val restored = playlists.map { AccountCloudSyncLogic.reconcilePlaylistWithLibrary(it, index) }
        PlaylistStorage.saveDeletedPlaylistTombstones(context, tombstones)
        PlaylistStorage.savePlaylists(context, restored)
        val playlistsAdded = restored.count { it.id !in localIds }

        // 3. Победа над Божеством: попытки и победы — большие, время — меньшее
        data.optJSONObject("boss")?.takeIf { it.length() > 0 }?.let { boss ->
            NamelessDeityStatsStore.mergeFromCloud(
                context = context,
                attempts = boss.optInt("attempts", 0),
                victories = boss.optInt("victories", 0),
                bestTimeSec = boss.optDouble("bestTimeSec", 0.0).toFloat(),
                bestRank = boss.optString("bestRank", ""),
                noHitCleared = boss.optBoolean("noHitCleared", false),
                introSeen = boss.optBoolean("introSeen", false)
            )
        }

        // 4. Лайки «Моей волны»
        val beforeLiked = AccountCloudSyncManager.loadPendingLikedSignatures(context)
        val incomingLiked = buildList {
            val incoming = data.optJSONArray("likedTracks") ?: return@buildList
            for (i in 0 until incoming.length()) CloudTrackSignature.fromJson(incoming.optJSONObject(i))?.let(::add)
        }
        val liked = ProfileMerge.liked(beforeLiked, incomingLiked)
        AccountCloudSyncManager.mergeLikedSignatures(context, liked)

        // 5. Рекорды игр
        val recordsImproved = LocalRecords.merge(context, data.optJSONObject("records"))

        // живой список плейлистов перечитывается, а слитый профиль уходит в облако, если есть аккаунт
        AccountCloudSyncManager.notifyProfileRestored(restored, liked)
        AccountCloudSyncManager.markDirtyAndScheduleSync(context)
        return Report(
            newCards = newCards.coerceAtLeast(0),
            playlistsAdded = playlistsAdded,
            likedAdded = (liked.size - beforeLiked.size).coerceAtLeast(0),
            recordsImproved = recordsImproved,
            currencyFromCopy = currencyFromCopy,
            coins = GachaManager.state.value.crystals
        )
    }
}
