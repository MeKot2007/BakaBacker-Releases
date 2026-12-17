package com.myplayer.app

import kotlin.math.min
import kotlin.random.Random

internal const val DURAK_MAX_PLAYERS = 6

// ==================== Модели карт, правил и событий движка (чистый Kotlin, без Android/Compose) ====================

internal enum class DurakSuit(val code: String, val symbol: String, val isRed: Boolean) {
    SPADES("S", "♠", false),
    HEARTS("H", "♥", true),
    DIAMONDS("D", "♦", true),
    CLUBS("C", "♣", false);

    companion object {
        fun fromCode(code: String): DurakSuit? = entries.firstOrNull { it.code == code }
    }
}

internal enum class DurakDeckSize(val count: Int, val minRank: Int, val label: String) {
    DECK_36(36, 6, "36 карт"),
    DECK_52(52, 2, "52 карты");

    companion object {
        fun fromCount(c: Int): DurakDeckSize = if (c == 52) DECK_52 else DECK_36
    }
}

internal enum class DurakGameVariant(val label: String) {
    PODKIDNOY("Подкидной"),
    PEREVODNOY("Переводной");

    companion object {
        fun fromName(name: String): DurakGameVariant =
            entries.firstOrNull { it.name == name } ?: PODKIDNOY
    }
}

internal enum class DurakThrowInRule(val label: String) {
    ALL("Все"),
    NEIGHBORS("Соседи");

    companion object {
        fun fromName(name: String): DurakThrowInRule =
            entries.firstOrNull { it.name == name } ?: ALL
    }
}

internal data class DurakRulesConfig(
    val deckSize: DurakDeckSize = DurakDeckSize.DECK_36,
    val variant: DurakGameVariant = DurakGameVariant.PODKIDNOY,
    val throwInRule: DurakThrowInRule = DurakThrowInRule.ALL
)

/**
 * Карта с детерминированным уникальным идентификатором [id] (`"S:14"`, `"H:6"` и т.д.).
 * Равенство определяется парой (suit, rank), а инвариант движка гарантирует, что в колоде
 * ровно один экземпляр каждой карты.
 */
internal data class DurakCard(
    val suit: DurakSuit,
    val rank: Int // 2..14 (11=В, 12=Д, 13=К, 14=Т)
) {
    val id: String get() = "${suit.code}:$rank"

    val rankLabel: String
        get() = when (rank) {
            11 -> "В"
            12 -> "Д"
            13 -> "К"
            14 -> "Т"
            else -> rank.toString()
        }

    fun encode(): String = id

    fun beats(attack: DurakCard, trump: DurakSuit): Boolean {
        return when {
            suit == attack.suit -> rank > attack.rank
            suit == trump && attack.suit != trump -> true
            else -> false
        }
    }

    companion object {
        fun decode(raw: String): DurakCard? {
            val parts = raw.split(':')
            if (parts.size != 2) return null
            val s = DurakSuit.fromCode(parts[0]) ?: return null
            val r = parts[1].toIntOrNull() ?: return null
            if (r !in 2..14) return null
            return DurakCard(s, r)
        }
    }
}

internal data class DurakTablePair(
    val attack: DurakCard,
    val defense: DurakCard? = null,
    val attackById: Int = -1,
    val defenseById: Int = -1,
    val isTransfer: Boolean = false
)

internal enum class DurakPlayMode(val title: String) {
    SOLO_BOTS("С ботами"),
    BLUETOOTH("Онлайн / BT")
}

internal enum class DurakBtRole {
    NONE,
    HOST,
    GUEST
}

internal enum class DurakPhase {
    LOBBY,
    PLAYING,
    GAME_OVER
}

internal data class DurakLobbyMember(
    val id: Int,
    val name: String,
    val isBot: Boolean,
    val isHost: Boolean,
    val connected: Boolean = true
)

internal data class DurakPublicPlayer(
    val id: Int,
    val name: String,
    val cardCount: Int,
    val isBot: Boolean,
    val isOut: Boolean,
    val finishPlace: Int, // 0 если ещё в игре, 1..N если вышел
    val hasPassed: Boolean,
    val connected: Boolean = true,
    val bubbleText: String = "",
    val bubbleType: String = "", // PAS, BITO, TAKE, TRANSFER, OUT
    val bubbleSeq: Int = 0
)

/**
 * Структурированное событие последнего перехода состояния — используется слоем анимаций
 * для точного воспроизведения перелётов (Колода → Рука, Рука → Стол, Стол → Рука, Стол → Отбой).
 */
internal enum class DurakAnimEventType {
    NONE,
    DEAL,
    CARD_PLAYED,
    BOUT_DISCARD,
    BOUT_TAKE
}

internal data class DurakDrawDelta(
    val playerId: Int,
    val count: Int,
    val cardsForViewer: List<DurakCard> = emptyList()
)

internal data class DurakTableCardSnapshot(
    val card: DurakCard,
    val slotIndex: Int,
    val isDefense: Boolean
)

internal data class DurakAnimEvent(
    val seq: Int = 0,
    val type: DurakAnimEventType = DurakAnimEventType.NONE,
    val actorId: Int = -1,
    val card: DurakCard? = null,
    val slotIndex: Int = -1,
    val isDefense: Boolean = false,
    val isTransfer: Boolean = false,
    val boutCards: List<DurakTableCardSnapshot> = emptyList(),
    val draws: List<DurakDrawDelta> = emptyList()
)

/**
 * Единый набор валидируемых игровых действий (проходит через один и тот же валидатор
 * для Solo, Онлайн/BT-гостей, Хоста и ИИ-ботов).
 */
internal sealed interface DurakAction {
    val playerId: Int

    data class Attack(override val playerId: Int, val card: DurakCard) : DurakAction
    data class Defend(override val playerId: Int, val card: DurakCard, val slotIndex: Int) : DurakAction
    data class Transfer(override val playerId: Int, val card: DurakCard) : DurakAction
    data class Take(override val playerId: Int) : DurakAction
    data class Pass(override val playerId: Int) : DurakAction
}

internal enum class DurakRejectReason {
    NOT_PLAYING,
    UNKNOWN_PLAYER,
    NOT_YOUR_TURN,
    CARD_NOT_IN_HAND,
    INVALID_RANK_FOR_THROW_IN,
    BOUT_LIMIT_REACHED,
    DEFENDER_HAND_LIMIT_REACHED,
    INVALID_SLOT,
    CARD_DOES_NOT_BEAT,
    TRANSFER_NOT_ALLOWED,
    TRANSFER_RANK_MISMATCH,
    NEXT_DEFENDER_TOO_FEW_CARDS,
    NOTHING_TO_TAKE,
    ALREADY_TAKING,
    CANNOT_PASS_YET
}

internal sealed interface DurakMoveResult {
    data class Accepted(val stateVersion: Int, val event: DurakAnimEvent) : DurakMoveResult
    data class Rejected(val reason: DurakRejectReason) : DurakMoveResult
}

/**
 * Персональный снимок состояния партии для конкретного игрока (скрывает чужие руки).
 */
internal data class DurakClientView(
    val phase: DurakPhase = DurakPhase.LOBBY,
    val stateVersion: Int = 0,
    val localPlayerId: Int = 0,
    val players: List<DurakPublicPlayer> = emptyList(),
    val myHand: List<DurakCard> = emptyList(),
    val table: List<DurakTablePair> = emptyList(),
    val trumpSuit: DurakSuit = DurakSuit.HEARTS,
    val trumpCard: DurakCard? = null,
    val deckCount: Int = 0,
    val discardCount: Int = 0,
    val attackerId: Int = 0,
    val defenderId: Int = 1,
    val defenderTaking: Boolean = false,
    val maxBoutCards: Int = 6,
    val loserId: Int? = null, // null при ничьей
    val isDraw: Boolean = false,
    val roundNumber: Int = 1,
    val rules: DurakRulesConfig = DurakRulesConfig(),
    val lastEvent: DurakAnimEvent = DurakAnimEvent()
) {
    val me: DurakPublicPlayer? get() = players.firstOrNull { it.id == localPlayerId }
    val isMyDefense: Boolean get() = phase == DurakPhase.PLAYING && defenderId == localPlayerId && me?.isOut == false
    val isMyPrimaryAttack: Boolean get() = phase == DurakPhase.PLAYING && attackerId == localPlayerId && me?.isOut == false
    val unbeatenCount: Int get() = table.count { it.defense == null }
    val allBeaten: Boolean get() = table.isNotEmpty() && unbeatenCount == 0

    fun tableRanks(): Set<Int> {
        val set = HashSet<Int>(12)
        for (p in table) {
            set.add(p.attack.rank)
            p.defense?.let { set.add(it.rank) }
        }
        return set
    }

    fun isMeAllowedAttacker(): Boolean {
        if (phase != DurakPhase.PLAYING) return false
        val self = me ?: return false
        if (self.isOut || defenderId == localPlayerId) return false
        if (table.isEmpty()) return attackerId == localPlayerId
        if (rules.throwInRule == DurakThrowInRule.ALL) return true
        val active = players.filter { !it.isOut }
        val defPos = active.indexOfFirst { it.id == defenderId }
        if (defPos < 0 || active.size <= 2) return true
        val leftId = active[(defPos - 1 + active.size) % active.size].id
        val rightId = active[(defPos + 1) % active.size].id
        return localPlayerId == attackerId || localPlayerId == leftId || localPlayerId == rightId
    }

    fun canIPlayAttackCard(card: DurakCard): Boolean {
        if (!isMeAllowedAttacker()) return false
        if (card !in myHand) return false
        if (table.isEmpty()) return attackerId == localPlayerId
        if (table.size >= maxBoutCards) return false
        val defenderCards = players.firstOrNull { it.id == defenderId }?.cardCount ?: 0
        if (!defenderTaking && unbeatenCount >= defenderCards) return false
        return card.rank in tableRanks()
    }

    fun canIDefendSlot(card: DurakCard, slotIndex: Int): Boolean {
        if (!isMyDefense || defenderTaking) return false
        val pair = table.getOrNull(slotIndex) ?: return false
        if (pair.defense != null) return false
        return card in myHand && card.beats(pair.attack, trumpSuit)
    }

    fun canITransferCard(card: DurakCard): Boolean {
        if (!isMyDefense || defenderTaking) return false
        if (rules.variant != DurakGameVariant.PEREVODNOY) return false
        if (table.isEmpty() || table.any { it.defense != null }) return false
        if (card !in myHand) return false
        if (card.rank != table.first().attack.rank) return false
        if (table.size >= 6) return false
        val active = players.filter { !it.isOut }
        val defPos = active.indexOfFirst { it.id == defenderId }
        if (defPos < 0 || active.size < 2) return false
        val nextDef = active[(defPos + 1) % active.size]
        return nextDef.cardCount >= table.size + 1
    }

    fun canShowTransferZone(): Boolean {
        if (!isMyDefense || defenderTaking) return false
        if (rules.variant != DurakGameVariant.PEREVODNOY) return false
        if (table.isEmpty() || table.any { it.defense != null }) return false
        if (table.size >= 6) return false
        val active = players.filter { !it.isOut }
        val defPos = active.indexOfFirst { it.id == defenderId }
        if (defPos < 0 || active.size < 2) return false
        val nextDef = active[(defPos + 1) % active.size]
        return nextDef.cardCount >= table.size + 1
    }

    fun canIClickTake(): Boolean =
        isMyDefense && !defenderTaking && unbeatenCount > 0

    fun canIClickPass(): Boolean {
        if (!isMeAllowedAttacker()) return false
        val self = me ?: return false
        if (self.hasPassed || table.isEmpty()) return false
        return defenderTaking || allBeaten
    }
}

// ==================== Строгий детерминированный движок Дурака (Single Source of Truth) ====================

internal class DurakMatchEngine(
    private val random: Random = Random(System.nanoTime())
) {
    internal data class Seat(
        val id: Int,
        var name: String,
        var isBot: Boolean,
        var connected: Boolean = true,
        val hand: MutableList<DurakCard> = mutableListOf(),
        var isOut: Boolean = false,
        var finishPlace: Int = 0,
        var bubbleText: String = "",
        var bubbleType: String = "",
        var bubbleSeq: Int = 0
    )

    var phase: DurakPhase = DurakPhase.LOBBY
        private set
    var stateVersion: Int = 0
        private set
    var rules: DurakRulesConfig = DurakRulesConfig()
        private set

    val seats = ArrayList<Seat>(DURAK_MAX_PLAYERS)
    private val deck = ArrayList<DurakCard>(52)
    private val discardPile = ArrayList<DurakCard>(52)
    private val tablePairs = ArrayList<DurakTablePair>(6)

    var trumpSuit: DurakSuit = DurakSuit.HEARTS
        private set
    var trumpCard: DurakCard? = null
        private set
    var attackerIdx: Int = 0
        private set
    var defenderIdx: Int = 1
        private set
    var defenderTaking: Boolean = false
        private set
    var maxBoutCards: Int = 6
        private set
    val passedIds = HashSet<Int>()
    var loserId: Int? = null
        private set
    var isDraw: Boolean = false
        private set
    var roundNumber: Int = 1
        private set

    private var nextFinishPlace: Int = 1
    private var globalBubbleSeq: Int = 0
    private var eventSeq: Int = 0
    private var lastEventInternal: DurakAnimEvent = DurakAnimEvent()
    private var lastDrawByPlayer: Map<Int, List<DurakCard>> = emptyMap()

    // Текущие read-only проекции для диагностики и unit-тестов
    val deckSnapshot: List<DurakCard> get() = deck.toList()
    val discardSnapshot: List<DurakCard> get() = discardPile.toList()
    val tableSnapshot: List<DurakTablePair> get() = tablePairs.toList()
    val discardCount: Int get() = discardPile.size

    private fun setBubble(playerId: Int, text: String, type: String) {
        val seat = seats.firstOrNull { it.id == playerId } ?: return
        globalBubbleSeq++
        seat.bubbleText = text
        seat.bubbleType = type
        seat.bubbleSeq = globalBubbleSeq
    }

    /**
     * Строгий инвариант целостности колоды:
     * сумма (колода + руки всех игроков + стол + отбой) всегда равна 36 или 52,
     * и ни одна карта не может быть потеряна или продублирована.
     */
    fun verifyDeckIntegrity() {
        if (phase == DurakPhase.LOBBY) return
        val expectedCount = rules.deckSize.count
        val all = ArrayList<DurakCard>(expectedCount + 4)
        all.addAll(deck)
        all.addAll(discardPile)
        for (p in tablePairs) {
            all.add(p.attack)
            p.defense?.let { all.add(it) }
        }
        for (s in seats) {
            all.addAll(s.hand)
        }
        check(all.size == expectedCount) {
            "Нарушена целостность колоды: найдено ${all.size} карт вместо $expectedCount " +
                "(deck=${deck.size}, discard=${discardPile.size}, table=${tablePairs.size}, hands=${seats.sumOf { it.hand.size }})"
        }
        val uniqueCount = all.mapTo(HashSet(expectedCount)) { it.id }.size
        check(uniqueCount == expectedCount) {
            "Обнаружены дубликаты карт: уникальных $uniqueCount из $expectedCount"
        }
        if (deck.isNotEmpty()) {
            check(trumpCard == deck.last()) {
                "Нижняя козырная карта колоды рассинхронизирована"
            }
        } else {
            check(trumpCard == null) {
                "При пустой колоде trumpCard должна быть null"
            }
        }
    }

    /**
     * Старт новой партии. Параметр [presetDeck] опционален (используется в детерминированных unit-тестах).
     */
    fun startNewMatch(
        members: List<DurakLobbyMember>,
        config: DurakRulesConfig = rules,
        presetDeck: List<DurakCard>? = null
    ) {
        require(members.size >= 2) { "Для партии нужно минимум 2 игрока" }
        rules = config
        seats.clear()
        members.take(DURAK_MAX_PLAYERS).forEach { m ->
            seats.add(Seat(id = m.id, name = m.name, isBot = m.isBot, connected = m.connected))
        }

        deck.clear()
        discardPile.clear()
        tablePairs.clear()
        passedIds.clear()

        if (presetDeck != null) {
            require(presetDeck.size == rules.deckSize.count) {
                "presetDeck должен содержать ровно ${rules.deckSize.count} карт"
            }
            require(presetDeck.mapTo(HashSet()) { it.id }.size == rules.deckSize.count) {
                "presetDeck содержит дубликаты"
            }
            deck.addAll(presetDeck)
        } else {
            for (suit in DurakSuit.entries) {
                for (rank in rules.deckSize.minRank..14) {
                    deck.add(DurakCard(suit, rank))
                }
            }
            deck.shuffle(random)
        }

        // Раздача по 6 карт каждому игроку по кругу
        val dealtMap = LinkedHashMap<Int, MutableList<DurakCard>>(seats.size)
        for (seat in seats) {
            seat.hand.clear()
            dealtMap[seat.id] = ArrayList(6)
        }
        repeat(6) {
            for (seat in seats) {
                if (deck.isNotEmpty()) {
                    val c = deck.removeAt(0)
                    seat.hand.add(c)
                    dealtMap[seat.id]!!.add(c)
                }
            }
        }

        // Нижняя карта колоды — козырь (берётся самой последней, т.к. добор идёт с removeAt(0))
        if (deck.isNotEmpty()) {
            val bottomTrump = deck.last()
            trumpCard = bottomTrump
            trumpSuit = bottomTrump.suit
        } else {
            // 6 игроков × 6 карт = 36 карт: козырную масть задаёт последняя розданная карта
            val refCard = seats.last().hand.last()
            trumpCard = null
            trumpSuit = refCard.suit
        }

        for (seat in seats) sortHand(seat.hand)

        defenderTaking = false
        loserId = null
        isDraw = false
        roundNumber = 1
        nextFinishPlace = 1
        phase = DurakPhase.PLAYING

        // Первый ход — у игрока с самым младшим козырем на руках
        attackerIdx = findInitialAttackerIndex()
        defenderIdx = nextActiveSeatIndex(attackerIdx)
        maxBoutCards = min(6, seats[defenderIdx].hand.size).coerceAtLeast(1)

        eventSeq++
        stateVersion++
        lastDrawByPlayer = dealtMap
        lastEventInternal = DurakAnimEvent(
            seq = eventSeq,
            type = DurakAnimEventType.DEAL,
            draws = seats.map { s -> DurakDrawDelta(s.id, dealtMap[s.id]?.size ?: 0) }
        )

        verifyDeckIntegrity()
    }

    fun markPlayerDisconnectedAsBot(playerId: Int) {
        val seat = seats.firstOrNull { it.id == playerId } ?: return
        seat.connected = false
        seat.isBot = true
        if (!seat.name.endsWith(" (Бот)")) {
            seat.name = "${seat.name} (Бот)"
        }
        stateVersion++
    }

    fun buildClientViewFor(playerId: Int): DurakClientView {
        val self = seats.firstOrNull { it.id == playerId }
        val publicPlayers = seats.map { s ->
            DurakPublicPlayer(
                id = s.id,
                name = s.name,
                cardCount = s.hand.size,
                isBot = s.isBot,
                isOut = s.isOut,
                finishPlace = s.finishPlace,
                hasPassed = s.id in passedIds,
                connected = s.connected,
                bubbleText = s.bubbleText,
                bubbleType = s.bubbleType,
                bubbleSeq = s.bubbleSeq
            )
        }
        val viewerEvent = lastEventInternal.copy(
            draws = lastEventInternal.draws.map { d ->
                if (d.playerId == playerId) {
                    d.copy(cardsForViewer = lastDrawByPlayer[playerId].orEmpty())
                } else {
                    d.copy(cardsForViewer = emptyList())
                }
            }
        )
        return DurakClientView(
            phase = phase,
            stateVersion = stateVersion,
            localPlayerId = playerId,
            players = publicPlayers,
            myHand = self?.hand?.toList() ?: emptyList(),
            table = tablePairs.toList(),
            trumpSuit = trumpSuit,
            trumpCard = if (deck.isNotEmpty()) trumpCard else null,
            deckCount = deck.size,
            discardCount = discardPile.size,
            attackerId = seats.getOrNull(attackerIdx)?.id ?: 0,
            defenderId = seats.getOrNull(defenderIdx)?.id ?: 1,
            defenderTaking = defenderTaking,
            maxBoutCards = maxBoutCards,
            loserId = loserId,
            isDraw = isDraw,
            roundNumber = roundNumber,
            rules = rules,
            lastEvent = viewerEvent
        )
    }

    /**
     * Единая точка входа для ВСЕХ ходов (игрока, сети, ботов) со строгой валидацией правил.
     */
    fun applyAction(action: DurakAction): DurakMoveResult {
        if (phase != DurakPhase.PLAYING) {
            return DurakMoveResult.Rejected(DurakRejectReason.NOT_PLAYING)
        }
        val result = when (action) {
            is DurakAction.Attack -> applyAttack(action.playerId, action.card)
            is DurakAction.Defend -> applyDefend(action.playerId, action.card, action.slotIndex)
            is DurakAction.Transfer -> applyTransfer(action.playerId, action.card)
            is DurakAction.Take -> applyTake(action.playerId)
            is DurakAction.Pass -> applyPass(action.playerId)
        }
        if (result is DurakMoveResult.Accepted) {
            verifyDeckIntegrity()
        }
        return result
    }

    private fun isAllowedAttacker(seatIdx: Int): Boolean {
        if (seatIdx !in seats.indices || seatIdx == defenderIdx) return false
        if (seats[seatIdx].isOut) return false
        if (tablePairs.isEmpty()) return seatIdx == attackerIdx
        if (rules.throwInRule == DurakThrowInRule.ALL) return true
        val rightNeighbor = nextActiveSeatIndex(defenderIdx)
        val leftNeighbor = prevActiveSeatIndex(defenderIdx)
        return seatIdx == attackerIdx || seatIdx == leftNeighbor || seatIdx == rightNeighbor
    }

    private fun applyAttack(playerId: Int, card: DurakCard): DurakMoveResult {
        val seatIdx = seats.indexOfFirst { it.id == playerId }
        if (seatIdx < 0) return DurakMoveResult.Rejected(DurakRejectReason.UNKNOWN_PLAYER)
        if (!isAllowedAttacker(seatIdx)) return DurakMoveResult.Rejected(DurakRejectReason.NOT_YOUR_TURN)
        val seat = seats[seatIdx]
        if (card !in seat.hand) return DurakMoveResult.Rejected(DurakRejectReason.CARD_NOT_IN_HAND)

        val defender = seats[defenderIdx]
        if (tablePairs.isEmpty()) {
            if (seatIdx != attackerIdx) return DurakMoveResult.Rejected(DurakRejectReason.NOT_YOUR_TURN)
        } else {
            if (tablePairs.size >= maxBoutCards) {
                return DurakMoveResult.Rejected(DurakRejectReason.BOUT_LIMIT_REACHED)
            }
            val unbeaten = tablePairs.count { it.defense == null }
            if (!defenderTaking && unbeaten >= defender.hand.size) {
                return DurakMoveResult.Rejected(DurakRejectReason.DEFENDER_HAND_LIMIT_REACHED)
            }
            if (card.rank !in tableRanks()) {
                return DurakMoveResult.Rejected(DurakRejectReason.INVALID_RANK_FOR_THROW_IN)
            }
        }

        val slotIndex = tablePairs.size
        seat.hand.remove(card)
        tablePairs.add(DurakTablePair(attack = card, attackById = seat.id))
        passedIds.clear()

        checkInstantPlayerFinish(seat)
        if (tablePairs.all { it.defense != null } || defender.hand.isEmpty()) {
            if (checkGameOver()) {
                return commitCardEvent(seat.id, card, slotIndex, isDefense = false, isTransfer = false)
            }
        }

        // Если защитник уже сказал «Беру» и достигнут предел докидывания (или некому докидывать) — завершаем взятие
        if (defenderTaking && (tablePairs.size >= maxBoutCards || !anyAttackerCanStillAct())) {
            val boutEvent = resolveBoutEnd(taken = true)
            return DurakMoveResult.Accepted(stateVersion, boutEvent)
        }

        return commitCardEvent(seat.id, card, slotIndex, isDefense = false, isTransfer = false)
    }

    private fun applyDefend(playerId: Int, card: DurakCard, slotIndex: Int): DurakMoveResult {
        if (defenderTaking) return DurakMoveResult.Rejected(DurakRejectReason.ALREADY_TAKING)
        val seatIdx = seats.indexOfFirst { it.id == playerId }
        if (seatIdx < 0) return DurakMoveResult.Rejected(DurakRejectReason.UNKNOWN_PLAYER)
        if (seatIdx != defenderIdx) return DurakMoveResult.Rejected(DurakRejectReason.NOT_YOUR_TURN)
        val defender = seats[defenderIdx]
        if (card !in defender.hand) return DurakMoveResult.Rejected(DurakRejectReason.CARD_NOT_IN_HAND)

        val targetSlot = when {
            slotIndex in tablePairs.indices && tablePairs[slotIndex].defense == null -> slotIndex
            slotIndex < 0 -> tablePairs.indexOfFirst { it.defense == null && card.beats(it.attack, trumpSuit) }
            else -> return DurakMoveResult.Rejected(DurakRejectReason.INVALID_SLOT)
        }
        if (targetSlot < 0) return DurakMoveResult.Rejected(DurakRejectReason.CARD_DOES_NOT_BEAT)

        val pair = tablePairs[targetSlot]
        if (!card.beats(pair.attack, trumpSuit)) {
            return DurakMoveResult.Rejected(DurakRejectReason.CARD_DOES_NOT_BEAT)
        }

        defender.hand.remove(card)
        tablePairs[targetSlot] = pair.copy(defense = card, defenseById = defender.id)

        val allBeatenNow = tablePairs.all { it.defense != null }
        if (allBeatenNow && (defender.hand.isEmpty() || tablePairs.size >= maxBoutCards || !anyAttackerCanStillAct())) {
            val boutEvent = resolveBoutEnd(taken = false)
            return DurakMoveResult.Accepted(stateVersion, boutEvent)
        }

        return commitCardEvent(defender.id, card, targetSlot, isDefense = true, isTransfer = false)
    }

    private fun applyTransfer(playerId: Int, card: DurakCard): DurakMoveResult {
        if (rules.variant != DurakGameVariant.PEREVODNOY) {
            return DurakMoveResult.Rejected(DurakRejectReason.TRANSFER_NOT_ALLOWED)
        }
        if (defenderTaking) return DurakMoveResult.Rejected(DurakRejectReason.ALREADY_TAKING)
        val seatIdx = seats.indexOfFirst { it.id == playerId }
        if (seatIdx < 0) return DurakMoveResult.Rejected(DurakRejectReason.UNKNOWN_PLAYER)
        if (seatIdx != defenderIdx) return DurakMoveResult.Rejected(DurakRejectReason.NOT_YOUR_TURN)
        val seat = seats[seatIdx]
        if (card !in seat.hand) return DurakMoveResult.Rejected(DurakRejectReason.CARD_NOT_IN_HAND)

        // Перевод возможен только пока ни одна карта на столе не отбита
        if (tablePairs.isEmpty() || tablePairs.any { it.defense != null }) {
            return DurakMoveResult.Rejected(DurakRejectReason.TRANSFER_NOT_ALLOWED)
        }
        if (card.rank != tablePairs.first().attack.rank) {
            return DurakMoveResult.Rejected(DurakRejectReason.TRANSFER_RANK_MISMATCH)
        }
        if (tablePairs.size >= 6) {
            return DurakMoveResult.Rejected(DurakRejectReason.BOUT_LIMIT_REACHED)
        }

        // Обязательная проверка: хватает ли карт у следующего активного защищающегося
        val nextDefIdx = nextActiveSeatIndex(defenderIdx)
        if (nextDefIdx == defenderIdx) {
            return DurakMoveResult.Rejected(DurakRejectReason.TRANSFER_NOT_ALLOWED)
        }
        val nextDefender = seats[nextDefIdx]
        if (nextDefender.hand.size < tablePairs.size + 1) {
            return DurakMoveResult.Rejected(DurakRejectReason.NEXT_DEFENDER_TOO_FEW_CARDS)
        }

        val slotIndex = tablePairs.size
        seat.hand.remove(card)
        tablePairs.add(DurakTablePair(attack = card, attackById = seat.id, isTransfer = true))

        // Сдвигаем роли по кругу
        attackerIdx = seatIdx
        defenderIdx = nextDefIdx
        maxBoutCards = min(6, seats[defenderIdx].hand.size).coerceAtLeast(1)
        passedIds.clear()
        setBubble(seat.id, "ПЕРЕВОД!", "TRANSFER")

        checkInstantPlayerFinish(seat)
        if (seats[defenderIdx].hand.isEmpty()) {
            checkGameOver()
        }
        return commitCardEvent(seat.id, card, slotIndex, isDefense = false, isTransfer = true)
    }

    private fun applyTake(playerId: Int): DurakMoveResult {
        if (defenderTaking) return DurakMoveResult.Rejected(DurakRejectReason.ALREADY_TAKING)
        val seatIdx = seats.indexOfFirst { it.id == playerId }
        if (seatIdx < 0) return DurakMoveResult.Rejected(DurakRejectReason.UNKNOWN_PLAYER)
        if (seatIdx != defenderIdx) return DurakMoveResult.Rejected(DurakRejectReason.NOT_YOUR_TURN)
        if (tablePairs.none { it.defense == null }) {
            return DurakMoveResult.Rejected(DurakRejectReason.NOTHING_TO_TAKE)
        }

        defenderTaking = true
        passedIds.clear()
        setBubble(playerId, "БЕРУ", "TAKE")

        if (tablePairs.size >= maxBoutCards || !anyAttackerCanStillAct()) {
            val boutEvent = resolveBoutEnd(taken = true)
            return DurakMoveResult.Accepted(stateVersion, boutEvent)
        }

        stateVersion++
        lastDrawByPlayer = emptyMap()
        lastEventInternal = DurakAnimEvent(seq = eventSeq, type = DurakAnimEventType.NONE)
        return DurakMoveResult.Accepted(stateVersion, lastEventInternal)
    }

    private fun applyPass(playerId: Int): DurakMoveResult {
        val seatIdx = seats.indexOfFirst { it.id == playerId }
        if (seatIdx < 0) return DurakMoveResult.Rejected(DurakRejectReason.UNKNOWN_PLAYER)
        if (!isAllowedAttacker(seatIdx)) return DurakMoveResult.Rejected(DurakRejectReason.NOT_YOUR_TURN)
        if (tablePairs.isEmpty()) return DurakMoveResult.Rejected(DurakRejectReason.CANNOT_PASS_YET)
        val allBeatenNow = tablePairs.all { it.defense != null }
        if (!defenderTaking && !allBeatenNow) {
            return DurakMoveResult.Rejected(DurakRejectReason.CANNOT_PASS_YET)
        }

        passedIds.add(playerId)
        setBubble(playerId, if (defenderTaking) "ПАС" else "БИТО", if (defenderTaking) "PAS" else "BITO")

        if (allActiveAttackersPassed()) {
            val boutEvent = resolveBoutEnd(taken = defenderTaking)
            return DurakMoveResult.Accepted(stateVersion, boutEvent)
        }

        stateVersion++
        lastDrawByPlayer = emptyMap()
        lastEventInternal = DurakAnimEvent(seq = eventSeq, type = DurakAnimEventType.NONE)
        return DurakMoveResult.Accepted(stateVersion, lastEventInternal)
    }

    private fun commitCardEvent(
        actorId: Int,
        card: DurakCard,
        slotIndex: Int,
        isDefense: Boolean,
        isTransfer: Boolean
    ): DurakMoveResult.Accepted {
        eventSeq++
        stateVersion++
        lastDrawByPlayer = emptyMap()
        lastEventInternal = DurakAnimEvent(
            seq = eventSeq,
            type = DurakAnimEventType.CARD_PLAYED,
            actorId = actorId,
            card = card,
            slotIndex = slotIndex,
            isDefense = isDefense,
            isTransfer = isTransfer
        )
        return DurakMoveResult.Accepted(stateVersion, lastEventInternal)
    }

    private fun resolveBoutEnd(taken: Boolean): DurakAnimEvent {
        val defender = seats[defenderIdx]
        val snapshotCards = buildList(tablePairs.size * 2) {
            tablePairs.forEachIndexed { idx, pair ->
                add(DurakTableCardSnapshot(pair.attack, idx, isDefense = false))
                pair.defense?.let { add(DurakTableCardSnapshot(it, idx, isDefense = true)) }
            }
        }

        if (taken) {
            for (pair in tablePairs) {
                defender.hand.add(pair.attack)
                pair.defense?.let { defender.hand.add(it) }
            }
            sortHand(defender.hand)
            setBubble(defender.id, "ЗАБРАЛ", "TAKE")
        } else {
            for (pair in tablePairs) {
                discardPile.add(pair.attack)
                pair.defense?.let { discardPile.add(it) }
            }
        }

        tablePairs.clear()
        passedIds.clear()
        defenderTaking = false

        // Строгий порядок добора из колоды до 6 карт:
        // 1) главный атакующий, 2) остальные активные подкидывавшие по кругу, 3) защищающийся последним
        val drawnMap = refillHandsAfterBout()

        if (deck.isEmpty()) {
            for (seat in seats) checkInstantPlayerFinish(seat)
        }
        val ended = checkGameOver()
        if (!ended) {
            val nextAttacker = if (taken) {
                nextActiveSeatIndex(defenderIdx)
            } else {
                if (!seats[defenderIdx].isOut) defenderIdx else nextActiveSeatIndex(defenderIdx)
            }
            val nextDefender = nextActiveSeatIndex(nextAttacker)
            attackerIdx = nextAttacker
            defenderIdx = nextDefender
            maxBoutCards = min(6, seats[defenderIdx].hand.size).coerceAtLeast(1)
            roundNumber++
        }

        eventSeq++
        stateVersion++
        lastDrawByPlayer = drawnMap
        lastEventInternal = DurakAnimEvent(
            seq = eventSeq,
            type = if (taken) DurakAnimEventType.BOUT_TAKE else DurakAnimEventType.BOUT_DISCARD,
            actorId = if (taken) defender.id else -1,
            boutCards = snapshotCards,
            draws = drawnMap.mapNotNull { (pid, list) ->
                if (list.isNotEmpty()) DurakDrawDelta(pid, list.size) else null
            }
        )
        return lastEventInternal
    }

    private fun refillHandsAfterBout(): Map<Int, List<DurakCard>> {
        if (deck.isEmpty()) return emptyMap()
        val order = ArrayList<Int>(seats.size)
        for (offset in 0 until seats.size) {
            val idx = (attackerIdx + offset) % seats.size
            if (idx != defenderIdx && !seats[idx].isOut) order.add(idx)
        }
        if (!seats[defenderIdx].isOut) order.add(defenderIdx)

        val drawn = LinkedHashMap<Int, List<DurakCard>>()
        for (idx in order) {
            val seat = seats[idx]
            val got = ArrayList<DurakCard>()
            while (seat.hand.size < 6 && deck.isNotEmpty()) {
                val c = deck.removeAt(0)
                seat.hand.add(c)
                got.add(c)
            }
            if (got.isNotEmpty()) {
                sortHand(seat.hand)
                drawn[seat.id] = got
            }
        }
        if (deck.isEmpty()) trumpCard = null
        return drawn
    }

    private fun checkInstantPlayerFinish(seat: Seat) {
        if (!seat.isOut && deck.isEmpty() && seat.hand.isEmpty()) {
            seat.isOut = true
            seat.finishPlace = nextFinishPlace++
            setBubble(seat.id, "ВЫШЕЛ #${seat.finishPlace}", "OUT")
        }
    }

    private fun checkGameOver(): Boolean {
        if (deck.isNotEmpty()) return false
        val active = seats.filter { !it.isOut }
        return when {
            active.isEmpty() -> {
                phase = DurakPhase.GAME_OVER
                isDraw = true
                loserId = null
                true
            }
            active.size == 1 -> {
                val fool = active.first()
                phase = DurakPhase.GAME_OVER
                isDraw = false
                loserId = fool.id
                true
            }
            else -> false
        }
    }

    private fun anyAttackerCanStillAct(): Boolean {
        for (i in seats.indices) {
            if (!isAllowedAttacker(i)) continue
            val s = seats[i]
            if (!s.isOut && s.hand.isNotEmpty() && s.id !in passedIds) return true
        }
        return false
    }

    private fun allActiveAttackersPassed(): Boolean {
        for (i in seats.indices) {
            if (!isAllowedAttacker(i)) continue
            val s = seats[i]
            if (!s.isOut && s.hand.isNotEmpty() && s.id !in passedIds) return false
        }
        return true
    }

    fun tableRanks(): Set<Int> {
        val set = HashSet<Int>(12)
        for (p in tablePairs) {
            set.add(p.attack.rank)
            p.defense?.let { set.add(it.rank) }
        }
        return set
    }

    private fun findInitialAttackerIndex(): Int {
        var bestIdx = 0
        var lowestTrumpRank = Int.MAX_VALUE
        for (i in seats.indices) {
            val minTrump = seats[i].hand.filter { it.suit == trumpSuit }.minOfOrNull { it.rank }
            if (minTrump != null && minTrump < lowestTrumpRank) {
                lowestTrumpRank = minTrump
                bestIdx = i
            }
        }
        return bestIdx
    }

    private fun nextActiveSeatIndex(fromIdx: Int): Int {
        val n = seats.size
        for (step in 1..n) {
            val cand = (fromIdx + step) % n
            if (!seats[cand].isOut) return cand
        }
        return fromIdx
    }

    private fun prevActiveSeatIndex(fromIdx: Int): Int {
        val n = seats.size
        for (step in 1..n) {
            val cand = (fromIdx - step + n) % n
            if (!seats[cand].isOut) return cand
        }
        return fromIdx
    }

    private fun sortHand(hand: MutableList<DurakCard>) {
        hand.sortWith(
            compareBy<DurakCard> { it.suit == trumpSuit }
                .thenBy { it.rank }
                .thenBy { it.suit.ordinal }
        )
    }

    // ==================== Честный ИИ-бот (всегда ходит через единый валидатор applyAction) ====================

    fun chooseNextBotAction(): DurakAction? {
        if (phase != DurakPhase.PLAYING) return null

        // 1. Главный атакующий открывает кон
        if (tablePairs.isEmpty()) {
            val att = seats.getOrNull(attackerIdx) ?: return null
            if (!att.isBot || att.isOut || att.hand.isEmpty()) return null
            return DurakAction.Attack(att.id, chooseBotOpeningCard(att.hand))
        }

        // 2. Защищающийся бот: перевод (если переводной и выгодно) -> отбой -> взять
        val def = seats.getOrNull(defenderIdx) ?: return null
        val firstUnbeatenIdx = tablePairs.indexOfFirst { it.defense == null }
        if (firstUnbeatenIdx >= 0 && !defenderTaking) {
            if (!def.isBot) return null

            if (rules.variant == DurakGameVariant.PEREVODNOY && tablePairs.all { it.defense == null } && tablePairs.size < 6) {
                val nextDefIdx = nextActiveSeatIndex(defenderIdx)
                if (nextDefIdx != defenderIdx && seats[nextDefIdx].hand.size >= tablePairs.size + 1) {
                    val targetRank = tablePairs.first().attack.rank
                    val transferCard = def.hand
                        .filter { it.rank == targetRank }
                        .sortedBy { if (it.suit == trumpSuit) 1 else 0 }
                        .firstOrNull()
                    if (transferCard != null && (transferCard.suit != trumpSuit || transferCard.rank <= 11 || def.hand.size <= 3)) {
                        return DurakAction.Transfer(def.id, transferCard)
                    }
                }
            }

            val attackCard = tablePairs[firstUnbeatenIdx].attack
            val defenseCard = chooseBotDefenseCard(def.hand, attackCard)
            return if (defenseCard != null) {
                DurakAction.Defend(def.id, defenseCard, firstUnbeatenIdx)
            } else {
                DurakAction.Take(def.id)
            }
        }

        // 3. Подкидывание или Пас/Бито от ботов-атакующих
        val ranksOnTable = tableRanks()
        val canThrowMore = tablePairs.size < maxBoutCards &&
            (defenderTaking || tablePairs.count { it.defense == null } < def.hand.size)

        val count = seats.size
        for (offset in 0 until count) {
            val idx = (attackerIdx + offset) % count
            if (!isAllowedAttacker(idx)) continue
            val seat = seats[idx]
            if (!seat.isBot || seat.isOut || seat.hand.isEmpty() || seat.id in passedIds) continue

            if (canThrowMore) {
                val throwCard = chooseBotThrowInCard(seat.hand, ranksOnTable)
                if (throwCard != null) {
                    return DurakAction.Attack(seat.id, throwCard)
                }
            }
            if (defenderTaking || tablePairs.all { it.defense != null }) {
                return DurakAction.Pass(seat.id)
            }
        }
        return null
    }

    fun performSingleBotStep(): Boolean {
        val action = chooseNextBotAction() ?: return false
        return applyAction(action) is DurakMoveResult.Accepted
    }

    private fun chooseBotOpeningCard(hand: List<DurakCard>): DurakCard {
        val nonTrumps = hand.filter { it.suit != trumpSuit }
        if (nonTrumps.isNotEmpty()) {
            val counts = nonTrumps.groupingBy { it.rank }.eachCount()
            return nonTrumps.minWith(
                compareBy<DurakCard> { it.rank }.thenByDescending { counts[it.rank] ?: 1 }
            )
        }
        return hand.minBy { it.rank }
    }

    private fun chooseBotDefenseCard(hand: List<DurakCard>, attack: DurakCard): DurakCard? {
        val sameSuit = hand.filter { it.suit == attack.suit && it.rank > attack.rank }.minByOrNull { it.rank }
        if (sameSuit != null) return sameSuit

        val trumps = hand.filter { it.suit == trumpSuit && it.beats(attack, trumpSuit) }.sortedBy { it.rank }
        val cheapestTrump = trumps.firstOrNull() ?: return null

        if (deck.size > 10 && cheapestTrump.rank >= 13 && tablePairs.size >= 4) {
            return null
        }
        return cheapestTrump
    }

    private fun chooseBotThrowInCard(hand: List<DurakCard>, tableRanks: Set<Int>): DurakCard? {
        val matching = hand.filter { it.rank in tableRanks }
        if (matching.isEmpty()) return null

        val nonTrump = matching.filter { it.suit != trumpSuit }.minByOrNull { it.rank }
        if (nonTrump != null) return nonTrump

        if (deck.size <= 4) {
            val lowTrump = matching.minByOrNull { it.rank }
            if (lowTrump != null && (lowTrump.rank <= 11 || hand.size <= 2)) {
                return lowTrump
            }
        }
        return null
    }
}
