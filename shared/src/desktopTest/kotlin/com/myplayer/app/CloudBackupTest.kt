package com.myplayer.app

import android.content.Context
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.library.MusicLibrary
import com.myplayer.app.system.DesktopIdentity
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Слияние профилей и единая резервная копия: телефон ↔ компьютер без сервера. Правила —
 * карты объединяются, монеты идут от более позднего состояния, рекорды берутся лучшие.
 */
class CloudBackupTest {
    private companion object {
        const val APP = "BakaBackerBackupTest"
        const val GACHA_PREFS = "baka_backer_gacha_prefs"
    }

    /** Каталог карт: первые три — «покупки» в проверках. */
    private val a = GachaCatalog.ITEMS[0].id
    private val b = GachaCatalog.ITEMS[1].id
    private val c = GachaCatalog.ITEMS[2].id
    private val rarityOfA = GachaCatalog.find(a)!!.rarity

    private lateinit var dir: File
    private lateinit var context: Context
    private val dirs = ArrayList<File>()
    private var realBridge: PlatformBridge? = null
    private var realAppContext: Context? = null

    @BeforeTest
    fun setUp() {
        realBridge = AppPlatform.bridge
        realAppContext = AndroidCompatEnv.appContext
        useDevice("A")
    }

    @AfterTest
    fun tearDown() {
        AccountCloudSyncManager.onAccountLoggedOut(context)
        AppPlatform.bridge = realBridge
        AndroidCompatEnv.appContext = realAppContext
        dirs.forEach { it.deleteRecursively() }
    }

    /** «Другое устройство»: свой каталог данных, свежий профиль без лайков и отложенной отправки. */
    private fun useDevice(name: String) {
        dir = Files.createTempDirectory("baka-backup-$name").toFile()
        dirs += dir
        AndroidCompatEnv.init(appName = "$APP-$name", dataDir = dir)
        context = Context()
        AndroidCompatEnv.appContext = context
        AppPlatform.bridge = DesktopPlatformBridge(
            appContext = context, library = MusicLibrary(context, "baka-backup"),
            transport = { error("движок не нужен") }, previewTransport = { error("движок не нужен") }
        )
        GachaManager.resetToDefaultState(context)
        PlaylistStorage.savePlaylists(context, emptyList())
        PlaylistStorage.saveDeletedPlaylistTombstones(context, emptyMap())
        AccountCloudSyncManager.onAccountLoggedOut(context)
        // аккаунт — общий объект процесса: устройство начинается без входа
        if (GlobalLeaderboardManager.authState.isLoggedIn) GlobalLeaderboardManager.logout(context)
    }

    private fun state(
        crystals: Int = 300,
        shards: Int = 0,
        owned: Set<String> = emptySet(),
        pulls: Int = 0,
        history: List<GachaHistoryEntry> = emptyList(),
        questDate: String = "2026-12-21",
        tracks: Int = 0,
        claimed: Set<String> = emptySet(),
        checkInDate: String = "",
        streak: Int = 0
    ) = GachaState(
        crystals = crystals,
        shards = shards,
        totalPulls = pulls,
        ownedItemIds = owned,
        history = history,
        questDate = questDate,
        dailyTracksListened = tracks,
        claimedQuestIds = claimed,
        lastCheckInDate = checkInDate,
        checkInStreak = streak
    )

    private fun playlist(id: String, name: String = id, created: Long, updated: Long = created) =
        UserPlaylist(id = id, name = name, trackIds = listOf(1L), createdAt = created, updatedAt = updated)

    private fun signature(id: Long, title: String, file: String, durationMs: Long) =
        CloudTrackSignature(id = id, title = title, artist = "Артист", fileName = file, durationMs = durationMs)

    // ==================== правила слияния ====================

    @Test
    fun `cards and purchases from both profiles are kept`() {
        val local = state(crystals = 700, owned = setOf(a), pulls = 5)
        val copy = state(crystals = 1200, owned = setOf(b, c), pulls = 9)
        val merge = ProfileMerge.gacha(local, localRevision = 200, incoming = copy, incomingRevision = 100)
        assertEquals(setOf(a, b, c), merge.state.ownedItemIds)
        assertEquals(700, merge.state.crystals)
        assertEquals(5, merge.state.totalPulls)
        assertFalse(merge.currencyFromIncoming)
    }

    @Test
    fun `coins and pity follow the later revision`() {
        val spentLater = state(crystals = 700, owned = setOf(b), pulls = 5)
        val olderCopy = state(crystals = 1200, owned = setOf(a), pulls = 9)

        // копия старше: потраченное после неё не возвращается
        val fromLocal = ProfileMerge.gacha(spentLater, 200, olderCopy, 100)
        assertEquals(700, fromLocal.state.crystals)
        assertEquals(5, fromLocal.state.totalPulls)
        assertEquals(setOf(a, b), fromLocal.state.ownedItemIds)
        assertFalse(fromLocal.currencyFromIncoming)

        // копия новее: её монеты и гаранты
        val fromCopy = ProfileMerge.gacha(olderCopy, 100, spentLater, 200)
        assertEquals(700, fromCopy.state.crystals)
        assertEquals(5, fromCopy.state.totalPulls)
        assertTrue(fromCopy.currencyFromIncoming)

        // одна ревизия — состояния одной ветки, берётся копия
        assertTrue(ProfileMerge.gacha(olderCopy, 100, spentLater, 100).currencyFromIncoming)
    }

    @Test
    fun `a fresh install takes the whole copy`() {
        val fresh = GachaState(questDate = "2026-12-21")
        assertTrue(ProfileMerge.isPristine(fresh))
        val copy = state(crystals = 1200, shards = 7, owned = setOf(a, b), pulls = 9)
        // у свежей установки ревизия выше (её только что создали) — копия всё равно забирает всё
        val merge = ProfileMerge.gacha(fresh, localRevision = 9_000, incoming = copy, incomingRevision = 100)
        assertEquals(1200, merge.state.crystals)
        assertEquals(7, merge.state.shards)
        assertEquals(9, merge.state.totalPulls)
        assertEquals(setOf(a, b), merge.state.ownedItemIds)
        assertTrue(merge.currencyFromIncoming)
    }

    @Test
    fun `an empty copy changes nothing`() {
        val local = state(crystals = 700, owned = setOf(a), pulls = 3)
        val merge = ProfileMerge.gacha(local, 100, GachaState(questDate = "2026-12-21"), 9_000)
        assertEquals(local, merge.state)
        assertFalse(merge.currencyFromIncoming)
    }

    @Test
    fun `history is merged without duplicates and keeps the newest sixty`() {
        val old = GachaHistoryEntry(a, rarityOfA, 1_000, true)
        val mid = GachaHistoryEntry(b, GachaCatalog.find(b)!!.rarity, 2_000, true)
        val samePull = mid.copy(wasNew = false)
        val merge = ProfileMerge.gacha(state(history = listOf(old)), 100, state(history = listOf(mid, old, samePull)), 100)
        assertEquals(listOf(mid, old), merge.state.history)

        val many = (1..80).map { GachaHistoryEntry(a, rarityOfA, it.toLong(), false) }
        val capped = ProfileMerge.gacha(state(history = many), 100, state(pulls = 1), 100)
        assertEquals(60, capped.state.history.size)
        assertEquals(80L, capped.state.history.first().timestampMs)
    }

    @Test
    fun `daily quests combine only within the same day`() {
        val local = state(pulls = 1, tracks = 3, claimed = setOf("q1"))
        val sameDay = state(tracks = 4, claimed = setOf("q2"), questDate = "2026-12-21")
        val merged = ProfileMerge.gacha(local, 100, sameDay, 200).state
        // прогресс дня — наибольший из двух (одни и те же треки могли слушать на обоих), награды — обе
        assertEquals(4, merged.dailyTracksListened)
        assertEquals(setOf("q1", "q2"), merged.claimedQuestIds)
        assertEquals(4, ProfileMerge.gacha(sameDay, 200, local, 100).state.dailyTracksListened)

        // чужой день не подтягивает ни прогресс, ни полученные награды
        val otherDay = state(tracks = 10, claimed = setOf("q3"), questDate = "2026-12-20", crystals = 310)
        assertEquals(3, ProfileMerge.gacha(local, 200, otherDay, 100).state.dailyTracksListened)
        assertEquals(setOf("q1"), ProfileMerge.gacha(local, 200, otherDay, 100).state.claimedQuestIds)
        assertEquals(10, ProfileMerge.gacha(local, 100, otherDay, 200).state.dailyTracksListened)
        assertEquals(setOf("q3"), ProfileMerge.gacha(local, 100, otherDay, 200).state.claimedQuestIds)
    }

    @Test
    fun `the longer check-in streak survives`() {
        val local = state(checkInDate = "2026-12-20", streak = 5)
        val copy = state(checkInDate = "2026-12-21", streak = 2)
        val merged = ProfileMerge.gacha(local, 100, copy, 200).state
        assertEquals(5, merged.checkInStreak)
        assertEquals("2026-12-20", merged.lastCheckInDate)
        // при равной длине — более поздняя отметка
        val same = ProfileMerge.gacha(local.copy(checkInStreak = 2), 100, copy, 200).state
        assertEquals("2026-12-21", same.lastCheckInDate)
    }

    @Test
    fun `playlists keep the later edit and a later deletion`() {
        val local = listOf(playlist("p1", created = 10, updated = 50), playlist("p2", created = 10))
        val copy = listOf(playlist("p1", "Переименован", created = 10, updated = 40), playlist("p3", created = 5))

        // p1: позже правил этот компьютер; p2 удалён после правки; p3 удалён раньше своего создания — жив
        val (merged, tombstones) = ProfileMerge.playlists(local, copy, localDeleted = mapOf("p2" to 60L), incomingDeleted = mapOf("p3" to 4L))
        assertEquals(listOf("p1", "p3"), merged.map { it.id })
        assertEquals("p1", merged.first { it.id == "p1" }.name)
        // удаление p2 помнится, чтобы плейлист не вернулся из третьей копии; надгробие p3 больше ни на что не влияет
        assertEquals(mapOf("p2" to 60L), tombstones)

        // на другом устройстве плейлист переименовали позже — берётся его версия
        val renamed = listOf(playlist("p1", "Переименован", created = 10, updated = 60))
        assertEquals("Переименован", ProfileMerge.playlists(local, renamed, emptyMap(), emptyMap()).first.first { it.id == "p1" }.name)

        // удаление позже правки побеждает и запоминается, чтобы плейлист не вернулся из третьей копии
        val (afterDelete, kept) = ProfileMerge.playlists(local, copy, localDeleted = mapOf("p1" to 70L), incomingDeleted = emptyMap())
        assertEquals(listOf("p2", "p3"), afterDelete.map { it.id })
        assertEquals(mapOf("p1" to 70L), kept)
    }

    @Test
    fun `likes are matched by track signature rather than by file id`() {
        val here = signature(id = 1, title = "Песня", file = "song.mp3", durationMs = 180_000)
        val sameOnPhone = here.copy(id = 77)
        val other = signature(id = 3, title = "Другая", file = "other.flac", durationMs = 240_000)
        assertEquals(listOf(here, other), ProfileMerge.liked(listOf(here), listOf(sameOnPhone, other)))
    }

    @Test
    fun `records keep the better score`() {
        assertEquals(
            mapOf("SNAKE" to 300, "TETRIS" to 500, "DINO" to 10),
            ProfileMerge.bestScores(mapOf("SNAKE" to 100, "TETRIS" to 500), mapOf("SNAKE" to 300, "DINO" to 10))
        )
    }

    // ==================== копия целиком ====================

    @Test
    fun `a copy carries the whole profile and opens on another device`() {
        // устройство А: карта, монеты, плейлист, победа над боссом, лайк и рекорд
        GachaManager.adoptMergedState(context, GachaState(crystals = 1200, shards = 7, totalPulls = 9, ownedItemIds = setOf(a, b)))
        PlaylistStorage.savePlaylists(context, listOf(playlist("p1", "Дорожка", created = 10)))
        NamelessDeityStatsStore.mergeFromCloud(context, attempts = 10, victories = 2, bestTimeSec = 41.5f, bestRank = "S", noHitCleared = true, introSeen = true)
        val liked = signature(id = 1, title = "Песня", file = "song.mp3", durationMs = 180_000)
        AccountCloudSyncManager.mergeLikedSignatures(context, listOf(liked))
        context.getSharedPreferences("baka_backer_tetris_prefs", Context.MODE_PRIVATE).edit().putInt("tetris_high_score", 3400).commit()

        val copy = CloudBackup.build(context)
        assertEquals("bakabacker-backup", copy.getString("format"))
        assertEquals(1, copy.getInt("version"))
        assertEquals("desktop", copy.getString("platform"))
        assertTrue(copy.getLong("exportedAt") > 1_600_000_000_000L)
        val data = copy.getJSONObject("data")
        assertEquals(setOf("gacha", "playlists", "deletedPlaylists", "boss", "likedTracks", "records"), data.keys().asSequence().toSet())
        // ревизия есть только в копии: облако получает прежний формат
        assertTrue(data.getJSONObject("gacha").has("rev"))
        assertFalse(AccountCloudSyncManager.buildLocalSyncPayload(context, 0).getJSONObject("gacha").has("rev"))
        assertEquals(3400, data.getJSONObject("records").getJSONObject("baka_backer_tetris_prefs").getInt("tetris_high_score"))

        // устройство Б: свежая установка со своим плейлистом и рекордом послабее
        useDevice("B")
        PlaylistStorage.savePlaylists(context, listOf(playlist("p2", "Моё", created = 20)))
        context.getSharedPreferences("baka_backer_tetris_prefs", Context.MODE_PRIVATE).edit().putInt("tetris_high_score", 1000).commit()
        val report = CloudBackup.mergeIntoApp(context, JSONObject(copy.toString()))

        val gacha = GachaManager.state.value
        assertEquals(1200, gacha.crystals)
        assertEquals(7, gacha.shards)
        assertEquals(9, gacha.totalPulls)
        assertEquals(setOf(a, b), gacha.ownedItemIds)
        assertEquals(listOf("p2", "p1"), PlaylistStorage.loadPlaylists(context).map { it.id })
        assertEquals(3400, context.getSharedPreferences("baka_backer_tetris_prefs", Context.MODE_PRIVATE).getInt("tetris_high_score", 0))
        val boss = NamelessDeityStatsStore.load(context)
        assertEquals(10, boss.attempts)
        assertEquals(2, boss.victories)
        assertEquals(41.5f, boss.bestTimeSec)
        assertTrue(boss.noHitCleared)
        assertEquals(listOf(liked), AccountCloudSyncManager.loadPendingLikedSignatures(context))
        assertEquals(
            CloudBackup.Report(newCards = 2, playlistsAdded = 1, likedAdded = 1, recordsImproved = 1, currencyFromCopy = true, coins = 1200),
            report
        )
        assertEquals("Профиль объединён: карточек добавлено: 2, плейлистов добавлено: 1, лайков добавлено: 1, рекордов улучшено: 1, монеты и задания взяты из копии (1200 монет).", report.summary())

        // копию открывают второй раз: ничего не теряется и не задваивается
        val again = CloudBackup.mergeIntoApp(context, JSONObject(copy.toString()))
        assertFalse(again.changed)
        assertEquals("Всё из копии уже есть на этом устройстве.", again.summary())
        assertEquals(2, PlaylistStorage.loadPlaylists(context).size)
        assertEquals(setOf(a, b), GachaManager.state.value.ownedItemIds)
    }

    @Test
    fun `the profile revision grows with every save and is stored with it`() {
        val first = GachaManager.currentRevision()
        // сеется часами: ревизии двух устройств сравнимы без сервера
        assertTrue(first > 1_600_000_000_000L, "ревизия $first")
        GachaManager.debugAddCurrency(context, coins = 1)
        val second = GachaManager.currentRevision()
        assertTrue(second > first)
        assertEquals(second, context.getSharedPreferences(GACHA_PREFS, Context.MODE_PRIVATE).getLong("revision_v1", 0))
        assertTrue(GachaManager.exportStateForBackup().getLong("rev") == second)
    }

    @Test
    fun `a file that is not a copy is refused with a plain message`() {
        val notCopy = assertFailsWith<IllegalArgumentException> { CloudBackup.mergeIntoApp(context, JSONObject("""{"format":"something"}""")) }
        assertEquals("Это не резервная копия Baka Backer.", notCopy.message)
        val empty = assertFailsWith<IllegalArgumentException> { CloudBackup.mergeIntoApp(context, JSONObject("""{"format":"bakabacker-backup"}""")) }
        assertEquals("В файле нет данных профиля.", empty.message)
        // полдень 21 декабря 2026 по UTC
        assertEquals("bakabacker-backup-2026-12-21.json", CloudBackup.suggestedFileName(nowMs = 1_797_854_400_000L))
    }

    @Test
    fun `the record table matches what the leaderboard collects`() {
        val values = mapOf(
            "baka_backer_snake_prefs" to mapOf("snake_best_classic" to 11, "snake_best_wrap" to 12, "snake_best_turbo" to 13),
            "baka_backer_tetris_prefs" to mapOf("tetris_high_score" to 21),
            "baka_backer_dino_prefs" to mapOf("dino_high_score" to 31, "dino_high_score_turbo" to 30),
            "baka_backer_zombie_shooter_prefs" to mapOf("zombie_best_score" to 41),
            "baka_backer_sekai_prefs" to mapOf("rec_song1_score" to 51, "rec_song2_score" to 50),
            "baka_comm_beatflight_prefs" to mapOf("best" to 61),
            "baka_comm_skyrelay_prefs" to mapOf("best" to 71),
            "baka_comm_pinball_prefs" to mapOf("best" to 81),
            "baka_comm_seal_sumo_prefs" to mapOf("best" to 91)
        )
        for ((file, entries) in values) {
            val editor = context.getSharedPreferences(file, Context.MODE_PRIVATE).edit()
            entries.forEach { (key, value) -> editor.putInt(key, value) }
            editor.commit()
        }
        val expected = mapOf(
            "SNAKE" to 13, "TETRIS" to 21, "DINO" to 31, "ZOMBIE" to 41, "BAKA_SEKAI" to 51,
            "BEAT_FLIGHT" to 61, "SKY_RELAY" to 71, "PINBALL" to 81, "SEAL_SUMO" to 91
        )
        assertEquals(expected, GlobalLeaderboardManager.collectLocalBestScores(context))

        // все рекорды уходят в копию и возвращаются на другом устройстве
        val exported = LocalRecords.export(context)
        assertEquals(values.keys, exported.keys().asSequence().toSet())
        for ((file, entries) in values) assertTrue(JSONObject(entries).similar(exported.getJSONObject(file)), file)
        useDevice("B")
        assertEquals(13, LocalRecords.merge(context, exported))
        assertEquals(expected, GlobalLeaderboardManager.collectLocalBestScores(context))
        // худший рекорд и чужой ключ ничего не меняют
        assertEquals(0, LocalRecords.merge(context, JSONObject("""{"baka_backer_tetris_prefs":{"tetris_high_score":5},"baka_x_prefs":{"best":9}}""")))
        assertEquals(expected, GlobalLeaderboardManager.collectLocalBestScores(context))
    }

    @Test
    fun `the default player name is distinct and stable`() {
        // на Android «модель» у каждого телефона своя; у компьютеров на одной системе она одинаковая
        assertEquals("Linux x64", com.myplayer.app.system.DesktopIdentity.deviceName(osName = "Linux", arch = "amd64"))
        assertEquals("Windows ARM64", com.myplayer.app.system.DesktopIdentity.deviceName(osName = "Windows 11", arch = "aarch64"))
        assertEquals("macOS", com.myplayer.app.system.DesktopIdentity.deviceName(osName = "Mac OS X", arch = ""))

        val name = OnlineServerConfig.getPlayerName(context)
        assertTrue(Regex("Игрок-[0-9A-F]{4}").matches(name), name)
        // имя хранится в настройках: от запуска к запуску и в новом контексте то же самое
        assertEquals(name, OnlineServerConfig.getPlayerName(context))
        assertEquals(name, OnlineServerConfig.getPlayerName(Context().also { AndroidCompatEnv.appContext = it }))
        // на другом устройстве — своё, той же формы
        useDevice("C")
        assertTrue(Regex("Игрок-[0-9A-F]{4}").matches(OnlineServerConfig.getPlayerName(context)))
        // свой ник важнее
        OnlineServerConfig.savePlayerName(context, "Максим")
        assertEquals("Максим", OnlineServerConfig.getPlayerName(context))
        // платформа не меняет формат запросов: имя устройства — единственная метка
        assertEquals("desktop", AppPlatform.current.platformName)
        assertEquals(DesktopIdentity.deviceName(), GlobalLeaderboardManager.currentDeviceName())
    }
}
