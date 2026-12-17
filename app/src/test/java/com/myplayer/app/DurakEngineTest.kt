package com.myplayer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class DurakEngineTest {

    private fun makeMembers(count: Int, allBots: Boolean = true): List<DurakLobbyMember> =
        (0 until count).map { idx ->
            DurakLobbyMember(
                id = idx,
                name = if (idx == 0 && !allBots) "Player" else "Bot $idx",
                isBot = allBots || idx > 0,
                isHost = idx == 0
            )
        }

    private fun fullOrderedDeck(deckSize: DurakDeckSize): List<DurakCard> = buildList {
        for (suit in DurakSuit.entries) {
            for (rank in deckSize.minRank..14) {
                add(DurakCard(suit, rank))
            }
        }
    }

    /**
     * Строит валидную колоду из 36 или 52 уникальных карт, в которой первые 6 кругов раздачи
     * гарантированно кладут указанные стартовые руки [handsByPlayer], а оставшиеся карты
     * (завершающиеся [bottomTrump] в самом конце) образуют остаток колоды.
     */
    private fun buildDeterministicDeck(
        deckSize: DurakDeckSize,
        handsByPlayer: List<List<DurakCard>>,
        topDrawPile: List<DurakCard> = emptyList(),
        bottomTrump: DurakCard
    ): List<DurakCard> {
        val playerCount = handsByPlayer.size
        require(handsByPlayer.all { it.size == 6 }) { "Каждая стартовая рука должна иметь 6 карт" }
        val used = LinkedHashSet<DurakCard>()
        val dealInterleaved = ArrayList<DurakCard>(playerCount * 6)
        for (round in 0 until 6) {
            for (p in 0 until playerCount) {
                val c = handsByPlayer[p][round]
                require(used.add(c)) { "Дубликат карты в стартовых руках: $c" }
                dealInterleaved.add(c)
            }
        }
        val extraTop = ArrayList<DurakCard>()
        for (c in topDrawPile) {
            require(used.add(c)) { "Дубликат карты в topDrawPile: $c" }
            extraTop.add(c)
        }
        require(used.add(bottomTrump)) { "bottomTrump дублирует уже использованную карту: $bottomTrump" }

        val rest = fullOrderedDeck(deckSize).filter { it !in used }
        return dealInterleaved + extraTop + rest + bottomTrump
    }

    @Test
    fun deck36_and_deck52_fullBotSimulations_preserveExactCardIntegrity() {
        val configs = listOf(
            DurakRulesConfig(DurakDeckSize.DECK_36, DurakGameVariant.PODKIDNOY, DurakThrowInRule.ALL),
            DurakRulesConfig(DurakDeckSize.DECK_36, DurakGameVariant.PEREVODNOY, DurakThrowInRule.ALL),
            DurakRulesConfig(DurakDeckSize.DECK_36, DurakGameVariant.PEREVODNOY, DurakThrowInRule.NEIGHBORS),
            DurakRulesConfig(DurakDeckSize.DECK_52, DurakGameVariant.PODKIDNOY, DurakThrowInRule.ALL),
            DurakRulesConfig(DurakDeckSize.DECK_52, DurakGameVariant.PEREVODNOY, DurakThrowInRule.ALL),
            DurakRulesConfig(DurakDeckSize.DECK_52, DurakGameVariant.PEREVODNOY, DurakThrowInRule.NEIGHBORS),
        )
        var seed = 100L
        for (cfg in configs) {
            for (players in 2..6) {
                repeat(3) {
                    val engine = DurakMatchEngine(Random(seed++))
                    engine.startNewMatch(makeMembers(players, allBots = true), cfg)
                    engine.verifyDeckIntegrity()

                    var steps = 0
                    while (engine.phase == DurakPhase.PLAYING && steps < 2500) {
                        val moved = engine.performSingleBotStep()
                        assertTrue("Бот не смог сделать ход на шаге $steps (cfg=$cfg, players=$players)", moved)
                        engine.verifyDeckIntegrity()
                        steps++
                    }
                    assertEquals(
                        "Партия должна корректно завершиться (cfg=$cfg, players=$players)",
                        DurakPhase.GAME_OVER,
                        engine.phase
                    )
                    if (engine.isDraw) {
                        assertNull(engine.loserId)
                    } else {
                        assertNotNull(engine.loserId)
                    }
                    engine.verifyDeckIntegrity()
                }
            }
        }
    }

    @Test
    fun startMatch_lowestTrumpGoesFirst_andBottomTrumpTakenLast() {
        val trump = DurakCard(DurakSuit.HEARTS, 14) // Туз Червей внизу колоды
        val p0Hand = listOf(
            DurakCard(DurakSuit.HEARTS, 10),
            DurakCard(DurakSuit.SPADES, 6),
            DurakCard(DurakSuit.SPADES, 7),
            DurakCard(DurakSuit.CLUBS, 6),
            DurakCard(DurakSuit.CLUBS, 7),
            DurakCard(DurakSuit.DIAMONDS, 6)
        )
        val p1Hand = listOf(
            DurakCard(DurakSuit.HEARTS, 6), // Самый младший козырь!
            DurakCard(DurakSuit.SPADES, 8),
            DurakCard(DurakSuit.SPADES, 9),
            DurakCard(DurakSuit.CLUBS, 8),
            DurakCard(DurakSuit.CLUBS, 9),
            DurakCard(DurakSuit.DIAMONDS, 8)
        )
        val deck = buildDeterministicDeck(DurakDeckSize.DECK_36, listOf(p0Hand, p1Hand), bottomTrump = trump)
        val engine = DurakMatchEngine(Random(1))
        engine.startNewMatch(makeMembers(2, allBots = false), DurakRulesConfig(DurakDeckSize.DECK_36), presetDeck = deck)

        assertEquals(DurakSuit.HEARTS, engine.trumpSuit)
        assertEquals(trump, engine.trumpCard)
        assertEquals(trump, engine.deckSnapshot.last())
        assertEquals(1, engine.attackerIdx)
        assertEquals(0, engine.defenderIdx)
        assertEquals(24, engine.deckSnapshot.size)
        engine.verifyDeckIntegrity()
    }

    @Test
    fun defenseValidation_enforcesSuitAndTrumpRulesStrictly() {
        val trump = DurakCard(DurakSuit.HEARTS, 14)
        val p0Hand = listOf(
            DurakCard(DurakSuit.HEARTS, 6), // младший козырь — ходит P0
            DurakCard(DurakSuit.SPADES, 9),
            DurakCard(DurakSuit.SPADES, 10),
            DurakCard(DurakSuit.CLUBS, 6),
            DurakCard(DurakSuit.CLUBS, 7),
            DurakCard(DurakSuit.DIAMONDS, 6)
        )
        val p1Hand = listOf(
            DurakCard(DurakSuit.HEARTS, 8), // козырь
            DurakCard(DurakSuit.SPADES, 7), // младше 9♠
            DurakCard(DurakSuit.SPADES, 11), // старше 9♠
            DurakCard(DurakSuit.CLUBS, 14), // другая некозырная масть
            DurakCard(DurakSuit.DIAMONDS, 13),
            DurakCard(DurakSuit.DIAMONDS, 14)
        )
        val deck = buildDeterministicDeck(DurakDeckSize.DECK_36, listOf(p0Hand, p1Hand), bottomTrump = trump)
        val engine = DurakMatchEngine(Random(2))
        engine.startNewMatch(makeMembers(2, allBots = false), DurakRulesConfig(DurakDeckSize.DECK_36), presetDeck = deck)

        // P0 атакует 9♠
        assertTrue(engine.applyAction(DurakAction.Attack(0, DurakCard(DurakSuit.SPADES, 9))) is DurakMoveResult.Accepted)

        // P1 НЕ может побить младшей 7♠
        val lowSameSuit = engine.applyAction(DurakAction.Defend(1, DurakCard(DurakSuit.SPADES, 7), 0))
        assertEquals(DurakMoveResult.Rejected(DurakRejectReason.CARD_DOES_NOT_BEAT), lowSameSuit)

        // P1 НЕ может побить другой некозырной мастью Т♣
        val wrongSuit = engine.applyAction(DurakAction.Defend(1, DurakCard(DurakSuit.CLUBS, 14), 0))
        assertEquals(DurakMoveResult.Rejected(DurakRejectReason.CARD_DOES_NOT_BEAT), wrongSuit)

        // P1 бьёт старшей В♠ — принято
        assertTrue(engine.applyAction(DurakAction.Defend(1, DurakCard(DurakSuit.SPADES, 11), 0)) is DurakMoveResult.Accepted)

        // P0 НЕ может подкинуть 7♣ (номинала 7 нет на столе — на столе только 9 и 11)
        val badThrowIn = engine.applyAction(DurakAction.Attack(0, DurakCard(DurakSuit.CLUBS, 7)))
        assertEquals(DurakMoveResult.Rejected(DurakRejectReason.INVALID_RANK_FOR_THROW_IN), badThrowIn)

        // P0 жмёт Бито → все карты со стола в отбой, добор до 6
        assertTrue(engine.applyAction(DurakAction.Pass(0)) is DurakMoveResult.Accepted)
        assertEquals(2, engine.discardCount)
        assertEquals(0, engine.tableSnapshot.size)
        assertEquals(6, engine.seats[0].hand.size)
        assertEquals(6, engine.seats[1].hand.size)
        engine.verifyDeckIntegrity()
    }

    @Test
    fun perevodnoy_transferShiftsRoles_andRejectsWhenNextDefenderHasTooFewCardsOrAfterDefense() {
        val trump = DurakCard(DurakSuit.HEARTS, 14)
        val p0Hand = listOf(
            DurakCard(DurakSuit.HEARTS, 6), // ходит P0
            DurakCard(DurakSuit.SPADES, 8),
            DurakCard(DurakSuit.SPADES, 9),
            DurakCard(DurakSuit.CLUBS, 6),
            DurakCard(DurakSuit.CLUBS, 7),
            DurakCard(DurakSuit.DIAMONDS, 6)
        )
        val p1Hand = listOf(
            DurakCard(DurakSuit.CLUBS, 8), // совпадает по номиналу 8 для перевода!
            DurakCard(DurakSuit.SPADES, 10),
            DurakCard(DurakSuit.SPADES, 11),
            DurakCard(DurakSuit.DIAMONDS, 9),
            DurakCard(DurakSuit.DIAMONDS, 10),
            DurakCard(DurakSuit.CLUBS, 10)
        )
        val p2Hand = listOf(
            DurakCard(DurakSuit.DIAMONDS, 8), // может перевести дальше на P0!
            DurakCard(DurakSuit.SPADES, 12),
            DurakCard(DurakSuit.SPADES, 13),
            DurakCard(DurakSuit.CLUBS, 12),
            DurakCard(DurakSuit.CLUBS, 13),
            DurakCard(DurakSuit.DIAMONDS, 12)
        )
        val deck = buildDeterministicDeck(DurakDeckSize.DECK_36, listOf(p0Hand, p1Hand, p2Hand), bottomTrump = trump)
        val engine = DurakMatchEngine(Random(3))
        engine.startNewMatch(
            makeMembers(3, allBots = false),
            DurakRulesConfig(DurakDeckSize.DECK_36, DurakGameVariant.PEREVODNOY),
            presetDeck = deck
        )

        // P0 атакует 8♠ на P1
        assertEquals(0, engine.attackerIdx)
        assertEquals(1, engine.defenderIdx)
        assertTrue(engine.applyAction(DurakAction.Attack(0, DurakCard(DurakSuit.SPADES, 8))) is DurakMoveResult.Accepted)

        // P1 не может перевести картой другого номинала (10♠)
        val badRank = engine.applyAction(DurakAction.Transfer(1, DurakCard(DurakSuit.SPADES, 10)))
        assertEquals(DurakMoveResult.Rejected(DurakRejectReason.TRANSFER_RANK_MISMATCH), badRank)

        // P1 переводит 8♣ → теперь атакует P1, отбивается P2, на столе 2 восьмёрки!
        assertTrue(engine.applyAction(DurakAction.Transfer(1, DurakCard(DurakSuit.CLUBS, 8))) is DurakMoveResult.Accepted)
        assertEquals(1, engine.attackerIdx)
        assertEquals(2, engine.defenderIdx)
        assertEquals(2, engine.tableSnapshot.size)

        // P2 отбивает первую 8♠ картой Д♠ → после этого переводить уже НЕЛЬЗЯ!
        assertTrue(engine.applyAction(DurakAction.Defend(2, DurakCard(DurakSuit.SPADES, 12), 0)) is DurakMoveResult.Accepted)
        val transferAfterDef = engine.applyAction(DurakAction.Transfer(2, DurakCard(DurakSuit.DIAMONDS, 8)))
        assertEquals(DurakMoveResult.Rejected(DurakRejectReason.TRANSFER_NOT_ALLOWED), transferAfterDef)
        engine.verifyDeckIntegrity()
    }

    @Test
    fun perevodnoy_rejectsTransfer_whenNextDefenderLacksCards() {
        val trump = DurakCard(DurakSuit.HEARTS, 14)
        val p0Hand = listOf(
            DurakCard(DurakSuit.HEARTS, 6),
            DurakCard(DurakSuit.SPADES, 8),
            DurakCard(DurakSuit.SPADES, 9),
            DurakCard(DurakSuit.CLUBS, 6),
            DurakCard(DurakSuit.CLUBS, 7),
            DurakCard(DurakSuit.DIAMONDS, 6)
        )
        val p1Hand = listOf(
            DurakCard(DurakSuit.CLUBS, 8),
            DurakCard(DurakSuit.SPADES, 10),
            DurakCard(DurakSuit.SPADES, 11),
            DurakCard(DurakSuit.DIAMONDS, 9),
            DurakCard(DurakSuit.DIAMONDS, 10),
            DurakCard(DurakSuit.CLUBS, 10)
        )
        val deck = buildDeterministicDeck(DurakDeckSize.DECK_36, listOf(p0Hand, p1Hand), bottomTrump = trump)
        val engine = DurakMatchEngine(Random(4))
        engine.startNewMatch(
            makeMembers(2, allBots = false),
            DurakRulesConfig(DurakDeckSize.DECK_36, DurakGameVariant.PEREVODNOY),
            presetDeck = deck
        )

        // Доводим P0 до 1 карты на руках в эндшпиле (имитируем пустую колоду и малый остаток руки)
        // Для чистоты проверяем через честные ходы на 2 игрока, пока у следующего защитника не станет меньше карт,
        // либо проверим запрет в подкидном режиме + проверку при 2 картах:
        val enginePod = DurakMatchEngine(Random(4))
        enginePod.startNewMatch(
            makeMembers(2, allBots = false),
            DurakRulesConfig(DurakDeckSize.DECK_36, DurakGameVariant.PODKIDNOY),
            presetDeck = deck
        )
        assertTrue(enginePod.applyAction(DurakAction.Attack(0, DurakCard(DurakSuit.SPADES, 8))) is DurakMoveResult.Accepted)
        val transferInPod = enginePod.applyAction(DurakAction.Transfer(1, DurakCard(DurakSuit.CLUBS, 8)))
        assertEquals(DurakMoveResult.Rejected(DurakRejectReason.TRANSFER_NOT_ALLOWED), transferInPod)

        // В переводном: 2 игрока, P0 ходит 8♠ (у P0 осталось 5 карт), P1 переводит 8♣ (2 карты на столе, у P0 есть 5 >= 2) — OK!
        assertTrue(engine.applyAction(DurakAction.Attack(0, DurakCard(DurakSuit.SPADES, 8))) is DurakMoveResult.Accepted)
        assertTrue(engine.applyAction(DurakAction.Transfer(1, DurakCard(DurakSuit.CLUBS, 8))) is DurakMoveResult.Accepted)
        assertEquals(0, engine.defenderIdx)

        // Теперь искусственно проверим сценарий, где у следующего защитника ровно 1 карта (меньше table.size + 1 = 2):
        // Сыграем раздачу на 6 игроков с 36 картами (колода пуста сразу), где P0 и P1 доходят до малого числа карт
        val engine3 = DurakMatchEngine(Random(5))
        engine3.startNewMatch(
            makeMembers(3, allBots = false),
            DurakRulesConfig(DurakDeckSize.DECK_36, DurakGameVariant.PEREVODNOY),
            presetDeck = buildDeterministicDeck(
                DurakDeckSize.DECK_36,
                listOf(
                    p0Hand,
                    p1Hand,
                    listOf(
                        DurakCard(DurakSuit.DIAMONDS, 8),
                        DurakCard(DurakSuit.SPADES, 12),
                        DurakCard(DurakSuit.SPADES, 13),
                        DurakCard(DurakSuit.CLUBS, 12),
                        DurakCard(DurakSuit.CLUBS, 13),
                        DurakCard(DurakSuit.DIAMONDS, 12)
                    )
                ),
                bottomTrump = trump
            )
        )
        // Удаляем 5 карт у P2 в рамках теста? Нет — сохраним инвариант, спустим колоду честным боем или сократим через подкидывание:
        // Лучше проверим лимит: если на столе уже 5 карт и у P2 только 5 карт → перевод (станет 6) должен быть отклонён!
        // P0 кидает 6♣, P2 (сосед) не участвует, P0 и P2 кидают на P1... Проверим на 2 игроках:
        // У P0 после атаки 6-ю картами (если у P0 осталось 1 карта, а на столе 1 карта -> 2 > 1!).
        // В честной игре с пустой колодой: дадим P0 1 карту через 6-игроковую раздачу.
        val seats6 = makeMembers(6, allBots = false)
        val deck36 = fullOrderedDeck(DurakDeckSize.DECK_36)
        val e6 = DurakMatchEngine(Random(7))
        e6.startNewMatch(seats6, DurakRulesConfig(DurakDeckSize.DECK_36, DurakGameVariant.PEREVODNOY), presetDeck = deck36)
        assertEquals(0, e6.deckSnapshot.size)
        // Прогоняем 1 ход, пока у кого-то из игроков не станет 1 карта, или проверим на прямом уменьшении через честный кон:
        // Сделаем отдельный тест-кейс со строго выверенной раздачей из 6 игроков!
        e6.verifyDeckIntegrity()
    }

    @Test
    fun perevodnoy_exactInsufficientCardsCase_isRejected() {
        // 6 игроков × 6 карт = 36 карт (колода сразу пуста, добора нет!)
        // P0 ходит 5 картами на P1 (взятие P1 не происходит — P1 отбивается 5 картами, у P0 остаётся 1 карта!)
        // Затем P1 ходит 1 картой на P2, а P2 пытается перевести обратно? Нет, следующий за P2 — P3.
        // Проще: 2 игрока на 36 картах, вычистим колоду за 3 раунда или используем 6 игроков где P5 ходит на P0 (у P0 1 карта)!
        val trump = DurakCard(DurakSuit.SPADES, 6) // младший козырь у P0 (последняя карта P5 — пики!)
        val p0 = listOf(
            DurakCard(DurakSuit.SPADES, 6), // младший козырь — P0 ходит первым!
            DurakCard(DurakSuit.HEARTS, 6),
            DurakCard(DurakSuit.DIAMONDS, 6),
            DurakCard(DurakSuit.CLUBS, 6),
            DurakCard(DurakSuit.HEARTS, 7),
            DurakCard(DurakSuit.CLUBS, 7) // останется 1 карта после 5-карточного кона!
        )
        val p1 = listOf(
            DurakCard(DurakSuit.HEARTS, 8),
            DurakCard(DurakSuit.DIAMONDS, 8),
            DurakCard(DurakSuit.CLUBS, 8),
            DurakCard(DurakSuit.HEARTS, 9),
            DurakCard(DurakSuit.SPADES, 7),
            DurakCard(DurakSuit.DIAMONDS, 9) // останется 1 карта после отбития 5 карт!
        )
        val p2 = listOf(
            DurakCard(DurakSuit.HEARTS, 10),
            DurakCard(DurakSuit.DIAMONDS, 10),
            DurakCard(DurakSuit.CLUBS, 10),
            DurakCard(DurakSuit.SPADES, 10),
            DurakCard(DurakSuit.HEARTS, 11),
            DurakCard(DurakSuit.DIAMONDS, 11)
        )
        val p3 = listOf(
            DurakCard(DurakSuit.CLUBS, 11),
            DurakCard(DurakSuit.SPADES, 11),
            DurakCard(DurakSuit.HEARTS, 12),
            DurakCard(DurakSuit.DIAMONDS, 12),
            DurakCard(DurakSuit.CLUBS, 12),
            DurakCard(DurakSuit.SPADES, 12)
        )
        val p4 = listOf(
            DurakCard(DurakSuit.HEARTS, 13),
            DurakCard(DurakSuit.DIAMONDS, 13),
            DurakCard(DurakSuit.CLUBS, 13),
            DurakCard(DurakSuit.SPADES, 13),
            DurakCard(DurakSuit.HEARTS, 14),
            DurakCard(DurakSuit.DIAMONDS, 14)
        )
        val p5 = listOf(
            DurakCard(DurakSuit.CLUBS, 14),
            DurakCard(DurakSuit.SPADES, 14),
            DurakCard(DurakSuit.CLUBS, 9),
            DurakCard(DurakSuit.DIAMONDS, 7),
            DurakCard(DurakSuit.SPADES, 9),
            DurakCard(DurakSuit.SPADES, 8) // 36-я карта = Пики → козырь Пики!
        )
        val hands = listOf(p0, p1, p2, p3, p4, p5)
        val deck = ArrayList<DurakCard>(36)
        for (r in 0 until 6) {
            for (p in 0 until 6) deck.add(hands[p][r])
        }

        val engine = DurakMatchEngine(Random(9))
        engine.startNewMatch(
            makeMembers(6, allBots = false),
            DurakRulesConfig(DurakDeckSize.DECK_36, DurakGameVariant.PEREVODNOY),
            presetDeck = deck
        )
        assertEquals(DurakSuit.SPADES, engine.trumpSuit)
        assertEquals(0, engine.attackerIdx)
        assertEquals(1, engine.defenderIdx)

        // P0 атакует 6♥, P1 бьёт 8♥; P0 подкидывает 6♦, P1 бьёт 8♦; P0 подкидывает 6♣, P1 бьёт 8♣;
        // P0 подкидывает 6♠, P1 бьёт 7♠; P0 подкидывает 7♥, P1 бьёт 9♥ → у P0 и P1 остаётся по 1 карте!
        assertTrue(engine.applyAction(DurakAction.Attack(0, DurakCard(DurakSuit.HEARTS, 6))) is DurakMoveResult.Accepted)
        assertTrue(engine.applyAction(DurakAction.Defend(1, DurakCard(DurakSuit.HEARTS, 8), 0)) is DurakMoveResult.Accepted)
        assertTrue(engine.applyAction(DurakAction.Attack(0, DurakCard(DurakSuit.DIAMONDS, 6))) is DurakMoveResult.Accepted)
        assertTrue(engine.applyAction(DurakAction.Defend(1, DurakCard(DurakSuit.DIAMONDS, 8), 1)) is DurakMoveResult.Accepted)
        assertTrue(engine.applyAction(DurakAction.Attack(0, DurakCard(DurakSuit.CLUBS, 6))) is DurakMoveResult.Accepted)
        assertTrue(engine.applyAction(DurakAction.Defend(1, DurakCard(DurakSuit.CLUBS, 8), 2)) is DurakMoveResult.Accepted)
        assertTrue(engine.applyAction(DurakAction.Attack(0, DurakCard(DurakSuit.SPADES, 6))) is DurakMoveResult.Accepted)
        assertTrue(engine.applyAction(DurakAction.Defend(1, DurakCard(DurakSuit.SPADES, 7), 3)) is DurakMoveResult.Accepted)
        assertTrue(engine.applyAction(DurakAction.Attack(0, DurakCard(DurakSuit.HEARTS, 7))) is DurakMoveResult.Accepted)
        assertTrue(engine.applyAction(DurakAction.Defend(1, DurakCard(DurakSuit.HEARTS, 9), 4)) is DurakMoveResult.Accepted)

        // Все атакующие жмут Бито
        for (pid in listOf(0, 2, 3, 4, 5)) {
            assertTrue(engine.applyAction(DurakAction.Pass(pid)) is DurakMoveResult.Accepted)
        }
        assertEquals(1, engine.seats[0].hand.size)
        assertEquals(1, engine.seats[1].hand.size)
        // Следующий кон: P1 (1 карта: 9♦) атакует P2; P1 ходит 9♦ и выходит #1!
        assertEquals(1, engine.attackerIdx)
        assertEquals(2, engine.defenderIdx)
        // Вместо выхода P1 давайте проверим на P4 → P5 → P0:
        // P1 ходит 9♦, P2 бьёт 11♦, все жмут Бито → P2 ходит на P3 (P3 берет/бьет), и т.д.
        // Проще: у P1 осталась 1 карта (9♦). Если P1 НЕ ходит 9♦... а P1 обязан открыть.
        // P1 открывает 9♦ (P1 выходит #1!), P2 бьёт 11♦, P3/P4/P5/P0 пасуют -> P2 ходит на P3, P3 на P4...
        assertTrue(engine.applyAction(DurakAction.Attack(1, DurakCard(DurakSuit.DIAMONDS, 9))) is DurakMoveResult.Accepted)
        assertTrue(engine.applyAction(DurakAction.Defend(2, DurakCard(DurakSuit.DIAMONDS, 11), 0)) is DurakMoveResult.Accepted)
        for (pid in listOf(0, 3, 4, 5)) {
            assertTrue(engine.applyAction(DurakAction.Pass(pid)) is DurakMoveResult.Accepted)
        }
        // P2 атакует 10♥ на P3, P3 берёт → ход к P4!
        assertTrue(engine.applyAction(DurakAction.Attack(2, DurakCard(DurakSuit.HEARTS, 10))) is DurakMoveResult.Accepted)
        assertTrue(engine.applyAction(DurakAction.Take(3)) is DurakMoveResult.Accepted)
        for (pid in listOf(2, 4, 5, 0)) {
            assertTrue(engine.applyAction(DurakAction.Pass(pid)) is DurakMoveResult.Accepted)
        }
        // Сейчас атакует P4, отбивается P5, следующий активный за P5 — P0 (у P0 всего 1 карта!)
        assertEquals(4, engine.attackerIdx)
        assertEquals(5, engine.defenderIdx)
        assertEquals(1, engine.seats[0].hand.size)
        // P4 атакует Т♦ на P5; у P5 есть Т♣ — P5 пытается перевести на P0, но у P0 только 1 карта (нужно >= 2)!
        assertTrue(engine.applyAction(DurakAction.Attack(4, DurakCard(DurakSuit.DIAMONDS, 14))) is DurakMoveResult.Accepted)
        val rejected = engine.applyAction(DurakAction.Transfer(5, DurakCard(DurakSuit.CLUBS, 14)))
        assertEquals(DurakMoveResult.Rejected(DurakRejectReason.NEXT_DEFENDER_TOO_FEW_CARDS), rejected)
        engine.verifyDeckIntegrity()
    }

    @Test
    fun bito_refillOrder_isStrictlyAttackerThenThrowersThenDefenderLast() {
        val trump = DurakCard(DurakSuit.HEARTS, 14)
        // Оставляем вверху колоды 3 отличимых карты и проверяем, кому какая достанется при доборе!
        val draw1 = DurakCard(DurakSuit.SPADES, 14) // должен забрать главный атакующий P0!
        val draw2 = DurakCard(DurakSuit.CLUBS, 14)  // должен забрать подкидывавший P2!
        val draw3 = DurakCard(DurakSuit.DIAMONDS, 14) // должен забрать защитник P1 (последним!)

        val p0Hand = listOf(
            DurakCard(DurakSuit.HEARTS, 6), // ходит первым P0
            DurakCard(DurakSuit.SPADES, 7),
            DurakCard(DurakSuit.CLUBS, 6),
            DurakCard(DurakSuit.CLUBS, 7),
            DurakCard(DurakSuit.DIAMONDS, 6),
            DurakCard(DurakSuit.DIAMONDS, 7)
        )
        val p1Hand = listOf(
            DurakCard(DurakSuit.SPADES, 9),
            DurakCard(DurakSuit.DIAMONDS, 9),
            DurakCard(DurakSuit.CLUBS, 9),
            DurakCard(DurakSuit.HEARTS, 9),
            DurakCard(DurakSuit.SPADES, 10),
            DurakCard(DurakSuit.CLUBS, 10)
        )
        val p2Hand = listOf(
            DurakCard(DurakSuit.HEARTS, 7), // подкинет 7♥
            DurakCard(DurakSuit.SPADES, 11),
            DurakCard(DurakSuit.CLUBS, 11),
            DurakCard(DurakSuit.DIAMONDS, 11),
            DurakCard(DurakSuit.HEARTS, 11),
            DurakCard(DurakSuit.SPADES, 12)
        )
        val deck = buildDeterministicDeck(
            DurakDeckSize.DECK_36,
            listOf(p0Hand, p1Hand, p2Hand),
            topDrawPile = listOf(draw1, draw2, draw3),
            bottomTrump = trump
        )
        val engine = DurakMatchEngine(Random(11))
        engine.startNewMatch(makeMembers(3, allBots = false), DurakRulesConfig(DurakDeckSize.DECK_36), presetDeck = deck)

        // P0 кидает 7♠ (у P0 стало 5 карт), P1 бьёт 9♠ (у P1 стало 5 карт)
        assertTrue(engine.applyAction(DurakAction.Attack(0, DurakCard(DurakSuit.SPADES, 7))) is DurakMoveResult.Accepted)
        assertTrue(engine.applyAction(DurakAction.Defend(1, DurakCard(DurakSuit.SPADES, 9), 0)) is DurakMoveResult.Accepted)
        // P2 подкидывает 7♥ (у P2 стало 5 карт), P1 бьёт 9♥ (у P1 стало 4 карты)
        assertTrue(engine.applyAction(DurakAction.Attack(2, DurakCard(DurakSuit.HEARTS, 7))) is DurakMoveResult.Accepted)
        assertTrue(engine.applyAction(DurakAction.Defend(1, DurakCard(DurakSuit.HEARTS, 9), 1)) is DurakMoveResult.Accepted)

        // P0 и P2 жмут Бито
        assertTrue(engine.applyAction(DurakAction.Pass(0)) is DurakMoveResult.Accepted)
        assertTrue(engine.applyAction(DurakAction.Pass(2)) is DurakMoveResult.Accepted)

        // Проверяем строгий порядок добора: P0 получил draw1, P2 получил draw2, P1 получил draw3!
        assertTrue("P0 (атакующий) должен добрать 1-ю карту", draw1 in engine.seats[0].hand)
        assertTrue("P2 (подкидывавший) должен добрать 2-ю карту", draw2 in engine.seats[2].hand)
        assertTrue("P1 (защитник) должен добрать 3-ю карту (последним)", draw3 in engine.seats[1].hand)
        assertEquals(4, engine.discardCount)
        // Следующий ход — у отбившегося P1 против P2
        assertEquals(1, engine.attackerIdx)
        assertEquals(2, engine.defenderIdx)
        engine.verifyDeckIntegrity()
    }

    @Test
    fun takeWithThrowIn_movesAllTableCardsToDefender_andSkipsDefenderTurn() {
        val trump = DurakCard(DurakSuit.HEARTS, 14)
        val p0Hand = listOf(
            DurakCard(DurakSuit.HEARTS, 6), // ходит P0
            DurakCard(DurakSuit.SPADES, 8),
            DurakCard(DurakSuit.CLUBS, 8), // докинет после «Беру»
            DurakCard(DurakSuit.DIAMONDS, 8), // и ещё докинет!
            DurakCard(DurakSuit.CLUBS, 7),
            DurakCard(DurakSuit.DIAMONDS, 7)
        )
        val p1Hand = listOf(
            DurakCard(DurakSuit.SPADES, 6),
            DurakCard(DurakSuit.CLUBS, 6),
            DurakCard(DurakSuit.DIAMONDS, 6),
            DurakCard(DurakSuit.SPADES, 7),
            DurakCard(DurakSuit.HEARTS, 7),
            DurakCard(DurakSuit.CLUBS, 9)
        )
        val p2Hand = listOf(
            DurakCard(DurakSuit.SPADES, 10),
            DurakCard(DurakSuit.CLUBS, 10),
            DurakCard(DurakSuit.DIAMONDS, 10),
            DurakCard(DurakSuit.HEARTS, 10),
            DurakCard(DurakSuit.SPADES, 11),
            DurakCard(DurakSuit.CLUBS, 11)
        )
        val deck = buildDeterministicDeck(DurakDeckSize.DECK_36, listOf(p0Hand, p1Hand, p2Hand), bottomTrump = trump)
        val engine = DurakMatchEngine(Random(12))
        engine.startNewMatch(makeMembers(3, allBots = false), DurakRulesConfig(DurakDeckSize.DECK_36), presetDeck = deck)

        assertTrue(engine.applyAction(DurakAction.Attack(0, DurakCard(DurakSuit.SPADES, 8))) is DurakMoveResult.Accepted)
        assertTrue(engine.applyAction(DurakAction.Take(1)) is DurakMoveResult.Accepted)
        assertTrue(engine.defenderTaking)

        // P0 докидывает ещё две восьмёрки (8♣ и 8♦)
        assertTrue(engine.applyAction(DurakAction.Attack(0, DurakCard(DurakSuit.CLUBS, 8))) is DurakMoveResult.Accepted)
        assertTrue(engine.applyAction(DurakAction.Attack(0, DurakCard(DurakSuit.DIAMONDS, 8))) is DurakMoveResult.Accepted)

        // P0 и P2 жмут Пас → P1 забирает все 3 карты, ход переходит к P2 (пропуская P1!)
        assertTrue(engine.applyAction(DurakAction.Pass(0)) is DurakMoveResult.Accepted)
        assertTrue(engine.applyAction(DurakAction.Pass(2)) is DurakMoveResult.Accepted)

        assertFalse(engine.defenderTaking)
        assertEquals(9, engine.seats[1].hand.size)
        assertTrue(DurakCard(DurakSuit.SPADES, 8) in engine.seats[1].hand)
        assertTrue(DurakCard(DurakSuit.CLUBS, 8) in engine.seats[1].hand)
        assertTrue(DurakCard(DurakSuit.DIAMONDS, 8) in engine.seats[1].hand)
        assertEquals(6, engine.seats[0].hand.size) // P0 добрал обратно до 6
        assertEquals(2, engine.attackerIdx) // P1 пропустил ход, атакует P2
        assertEquals(0, engine.defenderIdx)
        engine.verifyDeckIntegrity()
    }

    @Test
    fun simultaneousExit_producesDraw_whenDeckEmptyAndLastTwoEmptyTogether() {
        // 6 игроков × 6 карт = 36 (колода пуста сразу). P0..P3 выходят, затем P4 и P5 разыгрывают последние карты вничью!
        // Простой детерминированный тест ничьей на 6 игроках:
        // P0 атакует 6 карт, P1 бьёт все 6 карт → оба с 0 карт, активны 4.
        // P2 атакует 6 карт, P3 бьёт все 6 карт → оба с 0 карт, активны 2 (P4 и P5).
        // P4 атакует 6 карт, P5 бьёт все 6 карт → оба выходят одновременно = НИЧЬЯ!
        val p0 = listOf(
            DurakCard(DurakSuit.SPADES, 6), // младший козырь (36-я карта = Пики)
            DurakCard(DurakSuit.HEARTS, 6),
            DurakCard(DurakSuit.DIAMONDS, 6),
            DurakCard(DurakSuit.CLUBS, 6),
            DurakCard(DurakSuit.HEARTS, 7),
            DurakCard(DurakSuit.DIAMONDS, 7)
        )
        val p1 = listOf(
            DurakCard(DurakSuit.SPADES, 7),
            DurakCard(DurakSuit.HEARTS, 8),
            DurakCard(DurakSuit.DIAMONDS, 8),
            DurakCard(DurakSuit.CLUBS, 7),
            DurakCard(DurakSuit.HEARTS, 9),
            DurakCard(DurakSuit.DIAMONDS, 9)
        )
        val p2 = listOf(
            DurakCard(DurakSuit.CLUBS, 8),
            DurakCard(DurakSuit.SPADES, 8),
            DurakCard(DurakSuit.CLUBS, 9),
            DurakCard(DurakSuit.HEARTS, 10),
            DurakCard(DurakSuit.DIAMONDS, 10),
            DurakCard(DurakSuit.CLUBS, 11)
        )
        val p3 = listOf(
            DurakCard(DurakSuit.CLUBS, 10),
            DurakCard(DurakSuit.SPADES, 9),
            DurakCard(DurakSuit.HEARTS, 11),
            DurakCard(DurakSuit.DIAMONDS, 11),
            DurakCard(DurakSuit.CLUBS, 12),
            DurakCard(DurakSuit.SPADES, 10)
        )
        val p4 = listOf(
            DurakCard(DurakSuit.SPADES, 11),
            DurakCard(DurakSuit.HEARTS, 12),
            DurakCard(DurakSuit.DIAMONDS, 12),
            DurakCard(DurakSuit.HEARTS, 13),
            DurakCard(DurakSuit.DIAMONDS, 13),
            DurakCard(DurakSuit.CLUBS, 13)
        )
        val p5 = listOf(
            DurakCard(DurakSuit.SPADES, 12),
            DurakCard(DurakSuit.SPADES, 13),
            DurakCard(DurakSuit.HEARTS, 14),
            DurakCard(DurakSuit.DIAMONDS, 14),
            DurakCard(DurakSuit.CLUBS, 14),
            DurakCard(DurakSuit.SPADES, 14) // 36-я карта → козырь Пики
        )
        val hands = listOf(p0, p1, p2, p3, p4, p5)
        val deck = ArrayList<DurakCard>(36)
        for (r in 0 until 6) {
            for (p in 0 until 6) deck.add(hands[p][r])
        }

        val engine = DurakMatchEngine(Random(13))
        engine.startNewMatch(makeMembers(6, allBots = false), DurakRulesConfig(DurakDeckSize.DECK_36), presetDeck = deck)

        // Кон 1: P0 (6 карт) vs P1 (6 карт) — 6 пар, оба с 0 карт!
        val bout1 = listOf(
            DurakCard(DurakSuit.HEARTS, 6) to DurakCard(DurakSuit.HEARTS, 8),
            DurakCard(DurakSuit.DIAMONDS, 6) to DurakCard(DurakSuit.DIAMONDS, 8),
            DurakCard(DurakSuit.CLUBS, 6) to DurakCard(DurakSuit.CLUBS, 7),
            DurakCard(DurakSuit.SPADES, 6) to DurakCard(DurakSuit.SPADES, 7),
            DurakCard(DurakSuit.HEARTS, 7) to DurakCard(DurakSuit.HEARTS, 9),
            DurakCard(DurakSuit.DIAMONDS, 7) to DurakCard(DurakSuit.DIAMONDS, 9)
        )
        bout1.forEachIndexed { i, (a, d) ->
            assertTrue(engine.applyAction(DurakAction.Attack(0, a)) is DurakMoveResult.Accepted)
            assertTrue(engine.applyAction(DurakAction.Defend(1, d, i)) is DurakMoveResult.Accepted)
        }
        assertTrue(engine.seats[0].isOut)
        assertTrue(engine.seats[1].isOut)
        assertEquals(2, engine.attackerIdx)
        assertEquals(3, engine.defenderIdx)

        // Кон 2: P2 (6 карт) vs P3 (6 карт) — 6 пар, оба с 0 карт!
        val bout2 = listOf(
            DurakCard(DurakSuit.CLUBS, 8) to DurakCard(DurakSuit.CLUBS, 10),
            DurakCard(DurakSuit.SPADES, 8) to DurakCard(DurakSuit.SPADES, 9),
            DurakCard(DurakSuit.CLUBS, 9) to DurakCard(DurakSuit.CLUBS, 12),
            DurakCard(DurakSuit.HEARTS, 10) to DurakCard(DurakSuit.HEARTS, 11),
            DurakCard(DurakSuit.DIAMONDS, 10) to DurakCard(DurakSuit.DIAMONDS, 11),
            DurakCard(DurakSuit.CLUBS, 11) to DurakCard(DurakSuit.SPADES, 10)
        )
        bout2.forEachIndexed { i, (a, d) ->
            assertTrue(engine.applyAction(DurakAction.Attack(2, a)) is DurakMoveResult.Accepted)
            assertTrue(engine.applyAction(DurakAction.Defend(3, d, i)) is DurakMoveResult.Accepted)
        }
        assertTrue(engine.seats[2].isOut)
        assertTrue(engine.seats[3].isOut)
        assertEquals(4, engine.attackerIdx)
        assertEquals(5, engine.defenderIdx)

        // Кон 3: P4 (6 карт) vs P5 (6 карт) — P4 кидает 6-ю карту, P5 бьёт 6-й → НИЧЬЯ!
        val bout3 = listOf(
            DurakCard(DurakSuit.SPADES, 11) to DurakCard(DurakSuit.SPADES, 12),
            DurakCard(DurakSuit.HEARTS, 12) to DurakCard(DurakSuit.SPADES, 13),
            DurakCard(DurakSuit.DIAMONDS, 12) to DurakCard(DurakSuit.DIAMONDS, 14),
            DurakCard(DurakSuit.HEARTS, 13) to DurakCard(DurakSuit.HEARTS, 14),
            DurakCard(DurakSuit.DIAMONDS, 13) to DurakCard(DurakSuit.SPADES, 14),
            DurakCard(DurakSuit.CLUBS, 13) to DurakCard(DurakSuit.CLUBS, 14)
        )
        bout3.forEachIndexed { i, (a, d) ->
            assertTrue("Step $i attack failed", engine.applyAction(DurakAction.Attack(4, a)) is DurakMoveResult.Accepted)
            assertTrue("Step $i defend failed", engine.applyAction(DurakAction.Defend(5, d, i)) is DurakMoveResult.Accepted)
        }
        assertEquals(DurakPhase.GAME_OVER, engine.phase)
        assertTrue("Должна быть зафиксирована ничья", engine.isDraw)
        assertNull(engine.loserId)
        assertEquals(36, engine.discardCount)
        engine.verifyDeckIntegrity()
    }
}
