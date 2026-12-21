package android.app

import android.content.Intent
import com.myplayer.app.compat.AndroidCompatEnv
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Будильники compat: срабатывание по «стенным часам» — время, пришедшее во время сна системы
 * или перевода часов, срабатывает при первой же сверке, а не когда «дозреет» монотонный таймер.
 */
class AlarmManagerTest {
    private lateinit var manager: AlarmManager

    /** Момент старта проверки: «стенные часы» идут как настоящие, но со сдвигом [offset]. */
    private val started = System.nanoTime()

    /** Перевод часов: на сколько «стенные часы» уходят от реального времени. */
    @Volatile
    private var offset = 0L

    private val sent = CopyOnWriteArrayList<String>()

    /** Момент доставки по «стенным часам» — для проверки «не раньше назначенного срока». */
    private val deliveredWall = CopyOnWriteArrayList<Long>()
    private val created = CopyOnWriteArrayList<PendingIntent>()

    private fun now(): Long = 1_000_000L + (System.nanoTime() - started) / 1_000_000L + offset

    @BeforeTest
    fun setUp() {
        AndroidCompatEnv.init(appName = "BakaBackerAlarmTest", dataDir = Files.createTempDirectory("baka-alarm-test").toFile())
        manager = AlarmManager.shared
        offset = 0L
        AlarmManager.clock = { now() }
        AlarmManager.recheckMs = 40L
        AndroidCompatEnv.pendingIntentHandler = { intent ->
            deliveredWall += now()
            sent += intent.action.orEmpty()
            true
        }
    }

    @AfterTest
    fun tearDown() {
        // будильники живут в единственном планировщике: чужие не должны звонить в следующей проверке
        created.forEach { manager.cancel(it) }
        AndroidCompatEnv.pendingIntentHandler = null
        AlarmManager.clock = System::currentTimeMillis
        AlarmManager.recheckMs = 30_000L
        AndroidCompatEnv.appDir.deleteRecursively()
    }

    private fun operation(code: Int, action: String = "test.alarm.$code"): PendingIntent =
        PendingIntent.getBroadcast(null, code, Intent(action), PendingIntent.FLAG_UPDATE_CURRENT).also { created += it }

    /** Ждёт, пока в списке появится [count] отправлений; false — не дождались. */
    private fun awaitSent(count: Int, timeoutMs: Long = 3_000): Boolean {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        while (System.nanoTime() < deadline) {
            if (sent.size >= count) return true
            Thread.sleep(5)
        }
        return sent.size >= count
    }

    @Test
    fun `alarm in the past fires at once`() {
        manager.set(AlarmManager.RTC_WAKEUP, now() - 60_000L, operation(1))
        assertTrue(awaitSent(1), "просроченный будильник срабатывает сразу")
        assertEquals(listOf("test.alarm.1"), sent.toList())
    }

    @Test
    fun `alarm waits for its wall-clock time`() {
        val trigger = now() + 400L
        manager.setExact(AlarmManager.RTC_WAKEUP, trigger, operation(2))
        assertTrue(awaitSent(1), "в назначенное время будильник звонит")
        // сверяется момент доставки, а не «тишина после паузы»: на медленной машине ожидание 200 мс
        // легко превращается в 400, и «ещё не звонил» ломается, хотя будильник исправен
        assertTrue(deliveredWall.single() >= trigger, "до назначенного времени будильник не звонит")
        assertEquals(listOf("test.alarm.2"), sent.toList())
    }

    @Test
    fun `time that passed while the system slept fires on the next recheck`() {
        // до будильника час; таймер ждёт лишь до очередной сверки
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, now() + 3_600_000L, operation(3))
        Thread.sleep(60)
        assertTrue(sent.isEmpty(), "час ещё не пришёл")
        // система «проснулась»: по монотонным часам прошли доли секунды, по стенным — два часа
        offset += 7_200_000L
        val resumed = System.nanoTime()
        assertTrue(awaitSent(1), "после пробуждения будильник срабатывает без ожидания часа")
        assertTrue(System.nanoTime() - resumed < 1_000_000_000L, "срабатывание — на ближайшей сверке")
    }

    @Test
    fun `moving the clock back keeps the alarm waiting`() {
        manager.setExact(AlarmManager.RTC_WAKEUP, now() + 60L, operation(4))
        Thread.sleep(30)
        // часы перевели назад на десять минут
        offset -= 600_000L
        Thread.sleep(300)
        assertTrue(sent.isEmpty(), "будильник не звонит раньше нового назначенного времени")
        // вернулись к прежнему времени — и назначенный момент уже прошёл
        offset += 600_000L
        assertTrue(awaitSent(1), "после возврата времени будильник звонит")
    }

    @Test
    fun `cancel stops the alarm`() {
        val alarm = operation(5)
        manager.setAlarmClock(AlarmManager.AlarmClockInfo(now() + 50L, null), alarm)
        manager.cancel(alarm)
        offset += 1_000L
        Thread.sleep(150)
        assertTrue(sent.isEmpty(), "снятый будильник не звонит")
    }

    @Test
    fun `cancelled pending intent is dropped without delivery`() {
        val alarm = operation(6)
        manager.set(AlarmManager.RTC_WAKEUP, now() + 20L, alarm)
        alarm.cancel()
        offset += 1_000L
        Thread.sleep(150)
        assertTrue(sent.isEmpty(), "отменённый PendingIntent не доставляется")
    }

    @Test
    fun `rescheduling the same alarm keeps only the new time`() {
        val alarm = operation(7)
        manager.set(AlarmManager.RTC_WAKEUP, now() + 60L, alarm)
        manager.set(AlarmManager.RTC_WAKEUP, now() + 500L, alarm)
        Thread.sleep(150)
        assertTrue(sent.isEmpty(), "старое время больше не действует")
        assertTrue(awaitSent(1), "новое время действует")
        Thread.sleep(150)
        assertEquals(1, sent.size, "срабатывание одно")
    }

    @Test
    fun `repeating alarm keeps its period and skips the missed ones`() {
        // часы заморожены и двигаются только руками проверки: результат не зависит от того,
        // насколько медленная машина и когда поток проверки заметил доставку
        val wall = AtomicLong(1_000_000L)
        AlarmManager.clock = { wall.get() }
        val alarm = operation(8)
        manager.setRepeating(AlarmManager.RTC_WAKEUP, wall.get() + 40L, 200L, alarm)
        wall.getAndAdd(40L)
        assertTrue(awaitSent(1), "первое срабатывание")
        // система спала пять периодов
        wall.getAndAdd(1_000L)
        assertTrue(awaitSent(2), "после пробуждения будильник звонит при первой же сверке")
        // часы снова стоят: следующий звонок — только через период. Навёрстывание пяти пропущенных
        // произошло бы сразу, здесь и сейчас
        Thread.sleep(300)
        assertEquals(2, sent.size, "пропущенные периоды не навёрстываются")
        wall.getAndAdd(200L)
        assertTrue(awaitSent(3), "следующий звонок — ровно через период")
        Thread.sleep(150)
        assertEquals(3, sent.size, "за один период — один звонок")
    }
}
