package com.myplayer.app
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.TimePickerDialog
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.MediaStore
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AlarmOff
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import coil.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class AlarmConfig(
    val enabled: Boolean = false,
    val hour: Int = 7,
    val minute: Int = 30,
    val repeatDays: Set<Int> = emptySet(),
    val trackId: Long? = null,
    val trackTitle: String = "Случайный трек",
    val trackArtist: String = "Из вашей медиатеки",
    val trackUri: String? = null,
    val albumArtUri: String? = null,
    val fadeIn: Boolean = true,
    val vibrate: Boolean = true
)

data class ActiveAlarmDisplay(
    val isRinging: Boolean = false,
    val title: String = "Будильник",
    val artist: String = "Baka Backer",
    val albumArtUri: String? = null
)

data class AlarmPermissionStatus(
    val canExactAlarm: Boolean,
    val canFullScreen: Boolean,
    val canOverlay: Boolean,
    val isBatteryUnrestricted: Boolean
) {
    val allGranted: Boolean
        get() = canExactAlarm && canFullScreen && canOverlay && isBatteryUnrestricted
}

object AlarmPermissions {
    fun check(context: Context): AlarmPermissionStatus {
        val exact = AlarmScheduler.canScheduleExactAlarms(context)
        val fullScreen = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
                ?.canUseFullScreenIntent() ?: true
        } else {
            true
        }
        val overlay = Settings.canDrawOverlays(context)
        val battery = (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)
            ?.isIgnoringBatteryOptimizations(context.packageName) ?: true

        return AlarmPermissionStatus(
            canExactAlarm = exact,
            canFullScreen = fullScreen,
            canOverlay = overlay,
            isBatteryUnrestricted = battery
        )
    }

    fun openFullScreenIntentSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                Uri.fromParts("package", context.packageName, null)
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }.onFailure { openAppDetails(context) }
        }
    }

    fun openOverlaySettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.fromParts("package", context.packageName, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure { openAppDetails(context) }
    }

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.fromParts("package", context.packageName, null)
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }.onFailure { openAppDetails(context) }
        }
    }

    @SuppressLint("BatteryLife")
    fun openBatteryOptimizationSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.fromParts("package", context.packageName, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }.onFailure { openAppDetails(context) }
        }
    }

    private fun openAppDetails(context: Context) {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}

object AlarmStorage {
    private const val PREFS_NAME = "baka_backer_alarm_prefs"
    private val _alarmFlow = MutableStateFlow(AlarmConfig())
    val alarmFlow: StateFlow<AlarmConfig> = _alarmFlow.asStateFlow()

    fun load(context: Context): AlarmConfig {
        val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val trackIdRaw = p.getLong("alarm_track_id", -1L)
        val days = (p.getString("alarm_days", "") ?: "")
            .split(",").mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }.toSet()

        val config = AlarmConfig(
            enabled = p.getBoolean("alarm_enabled", false),
            hour = p.getInt("alarm_hour", 7).coerceIn(0, 23),
            minute = p.getInt("alarm_minute", 30).coerceIn(0, 59),
            repeatDays = days,
            trackId = trackIdRaw.takeIf { it >= 0L },
            trackTitle = p.getString("alarm_track_title", "Случайный трек") ?: "Случайный трек",
            trackArtist = p.getString("alarm_track_artist", "Из вашей медиатеки") ?: "Из вашей медиатеки",
            trackUri = p.getString("alarm_track_uri", null),
            albumArtUri = p.getString("alarm_art_uri", null),
            fadeIn = p.getBoolean("alarm_fade_in", true),
            vibrate = p.getBoolean("alarm_vibrate", true)
        )
        _alarmFlow.value = config
        return config
    }

    fun save(context: Context, config: AlarmConfig) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean("alarm_enabled", config.enabled)
            .putInt("alarm_hour", config.hour.coerceIn(0, 23))
            .putInt("alarm_minute", config.minute.coerceIn(0, 59))
            .putString("alarm_days", config.repeatDays.sorted().joinToString(","))
            .putLong("alarm_track_id", config.trackId ?: -1L)
            .putString("alarm_track_title", config.trackTitle)
            .putString("alarm_track_artist", config.trackArtist)
            .putString("alarm_track_uri", config.trackUri)
            .putString("alarm_art_uri", config.albumArtUri)
            .putBoolean("alarm_fade_in", config.fadeIn)
            .putBoolean("alarm_vibrate", config.vibrate)
            .apply()
        _alarmFlow.value = config
    }
}

object AlarmScheduler {
    private const val REQ_MAIN = 9001
    private const val REQ_SNOOZE = 9002
    const val ACTION_ALARM_TRIGGER = "com.myplayer.app.ACTION_ALARM_TRIGGER"
    const val EXTRA_IS_SNOOZE = "extra_is_snooze"
    const val EXTRA_IS_TEST = "extra_is_test"

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
    }

    fun computeNextTriggerTimeMs(config: AlarmConfig, nowMs: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, config.hour)
            set(Calendar.MINUTE, config.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (config.repeatDays.isEmpty()) {
            if (cal.timeInMillis <= nowMs) cal.add(Calendar.DAY_OF_YEAR, 1)
            return cal.timeInMillis
        }
        for (offset in 0..7) {
            val candidate = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset) }
            if (candidate.timeInMillis <= nowMs) continue
            if (calendarDayToIso(candidate.get(Calendar.DAY_OF_WEEK)) in config.repeatDays) {
                return candidate.timeInMillis
            }
        }
        cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }

    fun schedule(context: Context, config: AlarmConfig) {
        cancel(context)
        if (!config.enabled) return
        scheduleInternal(context, computeNextTriggerTimeMs(config), isSnooze = false)
    }

    fun scheduleSnooze(context: Context, minutes: Int = 5) {
        scheduleInternal(context, System.currentTimeMillis() + minutes * 60_000L, isSnooze = true)
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(buildReceiverPi(context, false))
        am.cancel(buildReceiverPi(context, true))
    }

    fun triggerTestNow(context: Context) {
        val intent = Intent(context, AlarmRingService::class.java).apply {
            action = AlarmRingService.ACTION_START_RING
            putExtra(EXTRA_IS_TEST, true)
        }
        runCatching { ContextCompat.startForegroundService(context, intent) }
    }

    private fun scheduleInternal(context: Context, triggerAtMs: Long, isSnooze: Boolean) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerPi = buildReceiverPi(context, isSnooze)
        val showPi = PendingIntent.getActivity(
            context, 9010,
            AppPlatform.current.mainActivityIntent(context).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        if (canScheduleExactAlarms(context)) {
            runCatching { am.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAtMs, showPi), triggerPi) }
                .onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, triggerPi) }
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, triggerPi)
        }
    }

    private fun buildReceiverPi(context: Context, isSnooze: Boolean): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = ACTION_ALARM_TRIGGER
            putExtra(EXTRA_IS_SNOOZE, isSnooze)
        }
        return PendingIntent.getBroadcast(
            context, if (isSnooze) REQ_SNOOZE else REQ_MAIN, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    fun formatTimeUntil(triggerMs: Long): String {
        val totalMin = ((triggerMs - System.currentTimeMillis()).coerceAtLeast(0L) + 59_999L) / 60_000L
        if (totalMin <= 1L) return "менее чем через минуту"
        val days = totalMin / (24L * 60L)
        val hours = (totalMin % (24L * 60L)) / 60L
        val mins = totalMin % 60L
        val parts = buildList {
            if (days > 0) add("$days д")
            if (hours > 0) add("$hours ч")
            if (mins > 0 || isEmpty()) add("$mins мин")
        }
        return "через ${parts.joinToString(" ")}"
    }

    private fun calendarDayToIso(calDay: Int): Int = when (calDay) {
        Calendar.MONDAY -> 1; Calendar.TUESDAY -> 2; Calendar.WEDNESDAY -> 3
        Calendar.THURSDAY -> 4; Calendar.FRIDAY -> 5; Calendar.SATURDAY -> 6
        else -> 7
    }
}

class AlarmReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                val cfg = AlarmStorage.load(context)
                if (cfg.enabled) AlarmScheduler.schedule(context, cfg)
            }
            AlarmScheduler.ACTION_ALARM_TRIGGER -> {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                val wakeLock = runCatching {
                    pm?.newWakeLock(
                        PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                                PowerManager.ACQUIRE_CAUSES_WAKEUP or
                                PowerManager.ON_AFTER_RELEASE,
                        "BakaBacker:AlarmReceiverWL"
                    )?.apply { acquire(15_000L) }
                }.getOrNull()

                val svcIntent = Intent(context, AlarmRingService::class.java).apply {
                    action = AlarmRingService.ACTION_START_RING
                    putExtra(AlarmScheduler.EXTRA_IS_SNOOZE, intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_SNOOZE, false))
                }
                runCatching { ContextCompat.startForegroundService(context, svcIntent) }
                runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
            }
        }
    }
}

class AlarmRingService : Service() {
    companion object {
        const val ACTION_START_RING = "com.myplayer.app.ALARM_START_RING"
        const val ACTION_DISMISS = "com.myplayer.app.ALARM_DISMISS"
        const val ACTION_SNOOZE = "com.myplayer.app.ALARM_SNOOZE"
        private const val CHANNEL_ID = "baka_backer_alarm_channel_v2"
        private const val NOTIFICATION_ID = 9501

        private val _ringingState = MutableStateFlow(ActiveAlarmDisplay())
        val ringingState: StateFlow<ActiveAlarmDisplay> = _ringingState.asStateFlow()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var fadeJob: Job? = null
    private var autoStopJob: Job? = null
    private var focusRequest: AudioFocusRequest? = null
    private var screenWakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISMISS -> stopAlarmAndFinish()
            ACTION_SNOOZE -> {
                AlarmScheduler.scheduleSnooze(this, 5)
                stopAlarmAndFinish()
            }
            else -> {
                val isSnooze = intent?.getBooleanExtra(AlarmScheduler.EXTRA_IS_SNOOZE, false) ?: false
                val isTest = intent?.getBooleanExtra(AlarmScheduler.EXTRA_IS_TEST, false) ?: false
                startRinging(isSnooze, isTest)
            }
        }
        return START_NOT_STICKY
    }

    @Suppress("DEPRECATION")
    private fun acquireScreenWakeLock() {
        releaseScreenWakeLock()
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        screenWakeLock = runCatching {
            pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                        PowerManager.ACQUIRE_CAUSES_WAKEUP or
                        PowerManager.ON_AFTER_RELEASE,
                "BakaBacker:AlarmScreenWL"
            ).apply { acquire(10 * 60_000L) }
        }.getOrNull()
    }

    private fun releaseScreenWakeLock() {
        screenWakeLock?.let { wl -> runCatching { if (wl.isHeld) wl.release() } }
        screenWakeLock = null
    }

    private fun buildRingingActivityIntent(): Intent =
        Intent(this, AlarmRingingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_NO_USER_ACTION
        }

    private fun startRinging(isSnooze: Boolean, isTest: Boolean) {
        val config = AlarmStorage.load(this)
        if (!isSnooze && !isTest) {
            if (config.repeatDays.isEmpty()) AlarmStorage.save(this, config.copy(enabled = false))
            else AlarmScheduler.schedule(this, config)
        }

        acquireScreenWakeLock()
        ensureChannel()
        _ringingState.value = ActiveAlarmDisplay(true, config.trackTitle, config.trackArtist, config.albumArtUri)

        val notif = buildNotification(config.trackTitle, config.trackArtist)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }

        runCatching { startActivity(buildRingingActivityIntent()) }

        scope.launch {
            val resolved = withContext(Dispatchers.IO) { resolveAlarmAudio(config) }
            _ringingState.value = ActiveAlarmDisplay(true, resolved.title, resolved.artist, resolved.albumArtUri)
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .notify(NOTIFICATION_ID, buildNotification(resolved.title, resolved.artist))
            requestAlarmAudioFocus()
            startMusic(resolved.uri, config.fadeIn)
            if (config.vibrate) startVibration()
        }

        autoStopJob?.cancel()
        autoStopJob = scope.launch {
            delay(10 * 60_000L)
            stopAlarmAndFinish()
        }
    }

    private data class ResolvedTrack(val uri: Uri?, val title: String, val artist: String, val albumArtUri: String?)

    private fun resolveAlarmAudio(config: AlarmConfig): ResolvedTrack {
        if (!config.trackUri.isNullOrBlank()) {
            val parsed = runCatching { Uri.parse(config.trackUri) }.getOrNull()
            if (parsed != null) return ResolvedTrack(parsed, config.trackTitle, config.trackArtist, config.albumArtUri)
        }
        queryRandomTrack()?.let { return it }
        val fallback = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        return ResolvedTrack(fallback, "Будильник Baka Backer", "Время просыпаться!", null)
    }

    private fun queryRandomTrack(): ResolvedTrack? {
        val list = mutableListOf<ResolvedTrack>()
        val proj = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM_ID
        )
        runCatching {
            contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj,
                "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 5000",
                null, null
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    val title = c.getString(titleCol) ?: "Без названия"
                    val rawA = c.getString(artistCol)
                    val artist = if (rawA.isNullOrBlank() || rawA == "<unknown>") "Неизвестный исполнитель" else rawA
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    val art = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), c.getLong(albumCol)).toString()
                    list.add(ResolvedTrack(uri, title, artist, art))
                }
            }
        }
        return list.randomOrNull()
    }

    private fun requestAlarmAudioFocus() {
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attrs).build()
        focusRequest = req
        runCatching { am.requestAudioFocus(req) }
    }

    private fun startMusic(uri: Uri?, fadeIn: Boolean) {
        stopMusic()
        val fallback = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        val mp = MediaPlayer().apply { setAudioAttributes(attrs); isLooping = true }

        val ok = runCatching {
            (uri ?: fallback)?.let { mp.setDataSource(this, it); mp.prepare(); true } ?: false
        }.getOrElse {
            runCatching {
                mp.reset(); mp.setAudioAttributes(attrs); mp.isLooping = true
                fallback?.let { mp.setDataSource(this, it); mp.prepare(); true } ?: false
            }.getOrDefault(false)
        }
        if (!ok) { runCatching { mp.release() }; return }

        if (fadeIn) {
            mp.setVolume(0.08f, 0.08f)
            mp.start()
            fadeJob = scope.launch {
                for (step in 1..30) {
                    delay(400L)
                    val v = (0.08f + 0.92f * step / 30f).coerceIn(0.08f, 1f)
                    runCatching { mp.setVolume(v, v) }
                }
            }
        } else {
            mp.setVolume(1f, 1f)
            mp.start()
        }
        mediaPlayer = mp
    }

    private fun stopMusic() {
        fadeJob?.cancel(); fadeJob = null
        mediaPlayer?.let { runCatching { if (it.isPlaying) it.stop() }; runCatching { it.release() } }
        mediaPlayer = null
    }

    @Suppress("DEPRECATION")
    private fun startVibration() {
        val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        vibrator = v
        runCatching { v?.vibrate(VibrationEffect.createWaveform(longArrayOf(0L, 500L, 600L, 500L, 1200L), 0)) }
    }

    private fun stopAlarmAndFinish() {
        autoStopJob?.cancel()
        stopMusic()
        runCatching { vibrator?.cancel() }; vibrator = null
        releaseScreenWakeLock()
        focusRequest?.let { req -> runCatching { (getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.abandonAudioFocusRequest(req) } }
        focusRequest = null
        _ringingState.value = ActiveAlarmDisplay(isRinging = false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Будильник Baka Backer", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
                setBypassDnd(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
    }

    private fun buildNotification(title: String, artist: String): Notification {
        val fsPi = PendingIntent.getActivity(
            this, 9502, buildRingingActivityIntent(),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val dismissPi = PendingIntent.getService(
            this, 9503, Intent(this, AlarmRingService::class.java).apply { action = ACTION_DISMISS },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val snoozePi = PendingIntent.getService(
            this, 9504, Intent(this, AlarmRingService::class.java).apply { action = ACTION_SNOOZE },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Будильник • $title")
            .setContentText(artist)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fsPi, true)
            .setContentIntent(fsPi)
            .addAction(0, "Отложить 5 мин", snoozePi)
            .addAction(0, "Выключить", dismissPi)
            .build()
    }

    override fun onDestroy() {
        stopMusic()
        runCatching { vibrator?.cancel() }
        releaseScreenWakeLock()
        _ringingState.value = ActiveAlarmDisplay(isRinging = false)
        scope.cancel()
        super.onDestroy()
    }
}

class AlarmRingingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                        WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
            )
        }
        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON
        )

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        setContent {
            val appearance by ThemeStorage.getAppearanceFlow(this).collectAsState(initial = AppearanceSettings())
            val ringing by AlarmRingService.ringingState.collectAsState()
            LaunchedEffect(ringing.isRinging) { if (!ringing.isRinging) finish() }

            MinimalPlayerTheme(appTheme = appearance.appTheme) {
                AlarmRingingScreen(
                    display = ringing,
                    isLightTheme = appearance.appTheme.isLight,
                    onSnooze = {
                        startService(Intent(this, AlarmRingService::class.java).apply { action = AlarmRingService.ACTION_SNOOZE })
                        finish()
                    },
                    onDismiss = {
                        startService(Intent(this, AlarmRingService::class.java).apply { action = AlarmRingService.ACTION_DISMISS })
                        finish()
                    }
                )
            }
        }
    }
}

/**
 * Экран звонящего будильника:
 * максимальный 1:1 квадрат обложки по ширине экрана без обрезки по бокам,
 * с мягким полупрозрачным градиентом по нижнему краю обложки, переходящим к часам и кнопкам.
 */
@Composable
private fun AlarmRingingScreen(
    display: ActiveAlarmDisplay,
    isLightTheme: Boolean,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? ComponentActivity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = isLightTheme
            }
        }
    }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val timeText = remember(nowMs) { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(nowMs)) }
    val dateText = remember(nowMs) {
        SimpleDateFormat("EEEE, d MMMM", Locale.getDefault())
            .format(Date(nowMs))
            .replaceFirstChar { it.titlecase(Locale.getDefault()) }
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val onPrimaryColor = MaterialTheme.colorScheme.onPrimary
    val bgColor = MaterialTheme.colorScheme.background
    val onBgColor = MaterialTheme.colorScheme.onBackground
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
    ) {
        // Максимальный 1:1 квадрат, не выходящий за края экрана (на обычном телефоне ровно во всю ширину)
        val coverSize = minOf(maxWidth, maxHeight * 0.58f)

        Box(
            modifier = Modifier
                .size(coverSize)
                .align(Alignment.TopCenter)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            // Заглушка для трека без обложки
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                primaryColor.copy(alpha = 0.28f),
                                bgColor
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    modifier = Modifier.size(110.dp),
                    tint = onBgColor.copy(alpha = 0.16f)
                )
            }

            // Квадратная обложка 1:1 без обрезки по бокам
            if (!display.albumArtUri.isNullOrBlank()) {
                AsyncImage(
                    model = Uri.parse(display.albumArtUri),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Лёгкое затемнение у верхнего края для читаемости системной строки и бейджа
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.24f)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.58f),
                            0.60f to Color.Black.copy(alpha = 0.22f),
                            1.0f to Color.Transparent
                        )
                    )
            )

            // Красивый плавный полупрозрачный градиент по нижней части квадратной обложки
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.46f)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.28f to bgColor.copy(alpha = 0.26f),
                            0.60f to bgColor.copy(alpha = 0.72f),
                            0.85f to bgColor.copy(alpha = 0.94f),
                            1.0f to bgColor
                        )
                    )
            )
        }

        // Контент: аккуратный бейдж сверху, а под/на градиенте обложки — часы, трек и кнопки
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.42f))
                    .border(1.dp, primaryColor.copy(alpha = 0.65f), RoundedCornerShape(50))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Alarm, null, tint = primaryColor, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(7.dp))
                Text(
                    text = "БУДИЛЬНИК",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.4.sp
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = timeText,
                    style = TextStyle(
                        fontSize = 66.sp,
                        fontWeight = FontWeight.Bold,
                        color = onBgColor
                    )
                )

                Text(
                    text = dateText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = mutedColor
                )

                Spacer(Modifier.height(14.dp))

                Text(
                    text = display.title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = onBgColor,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(4.dp))

                Text(
                    text = display.artist,
                    style = MaterialTheme.typography.bodyLarge,
                    color = mutedColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(24.dp))

                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp),
                    shape = RoundedCornerShape(22.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = primaryColor,
                        contentColor = onPrimaryColor
                    )
                ) {
                    Icon(Icons.Rounded.AlarmOff, null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Выключить",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(Modifier.height(12.dp))

                Surface(
                    onClick = onSnooze,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, primaryColor.copy(alpha = 0.28f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Snooze, null, tint = onBgColor, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Отложить на 5 минут",
                            style = MaterialTheme.typography.titleSmall,
                            color = onBgColor,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AlarmConfigDialog(
    initialConfig: AlarmConfig,
    tracks: List<AudioTrack>,
    onSave: (AlarmConfig) -> Unit,
    onTestNow: (AlarmConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var config by remember(initialConfig) { mutableStateOf(initialConfig) }
    var isTrackPickerOpen by remember { mutableStateOf(false) }
    var permRefreshTick by remember { mutableIntStateOf(0) }

    DisposableEffect(context) {
        val owner = context as? LifecycleOwner
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) permRefreshTick++
        }
        owner?.lifecycle?.addObserver(obs)
        onDispose { owner?.lifecycle?.removeObserver(obs) }
    }

    val permStatus = remember(permRefreshTick) { AlarmPermissions.check(context) }
    val nextTriggerMs = remember(config.hour, config.minute, config.repeatDays) {
        AlarmScheduler.computeNextTriggerTimeMs(config)
    }
    val dayLabels = listOf(1 to "Пн", 2 to "Вт", 3 to "Ср", 4 to "Чт", 5 to "Пт", 6 to "Сб", 7 to "Вс")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Будильник")
                    Text(
                        text = if (config.enabled) "Прозвенит ${AlarmScheduler.formatTimeUntil(nextTriggerMs)}" else "Выключен",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (config.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = config.enabled, onCheckedChange = { config = config.copy(enabled = it) })
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable {
                        TimePickerDialog(context, { _, h, m ->
                            config = config.copy(hour = h, minute = m, enabled = true)
                        }, config.hour, config.minute, true).show()
                    }
                ) {
                    Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(String.format(Locale.US, "%02d:%02d", config.hour, config.minute), fontSize = 46.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Text("Нажмите на время для выбора на циферблате", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { config = config.copy(hour = (config.hour + 23) % 24, enabled = true) }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Rounded.Remove, "-1 ч", modifier = Modifier.size(18.dp))
                                }
                                Text("Часы", style = MaterialTheme.typography.labelMedium)
                                IconButton(onClick = { config = config.copy(hour = (config.hour + 1) % 24, enabled = true) }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Rounded.Add, "+1 ч", modifier = Modifier.size(18.dp))
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { config = config.copy(minute = (config.minute + 59) % 60, enabled = true) }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Rounded.Remove, "-1 м", modifier = Modifier.size(18.dp))
                                }
                                Text("Мин", style = MaterialTheme.typography.labelMedium)
                                IconButton(onClick = { config = config.copy(minute = (config.minute + 1) % 60, enabled = true) }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Rounded.Add, "+1 м", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    if (config.repeatDays.isEmpty()) "Повтор: один раз" else "Повтор по дням",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Start)
                )
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    dayLabels.forEach { (dayNum, label) ->
                        val active = dayNum in config.repeatDays
                        Box(
                            modifier = Modifier.size(34.dp).clip(CircleShape)
                                .background(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                                .clickable {
                                    config = config.copy(repeatDays = if (active) config.repeatDays - dayNum else config.repeatDays + dayNum)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                label, style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                        .clickable { isTrackPickerOpen = true }.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Мелодия", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(config.trackTitle, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth().clickable { config = config.copy(fadeIn = !config.fadeIn) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Плавная громкость", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = config.fadeIn, onCheckedChange = { config = config.copy(fadeIn = it) })
                }
                Row(modifier = Modifier.fillMaxWidth().clickable { config = config.copy(vibrate = !config.vibrate) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Вибрация", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = config.vibrate, onCheckedChange = { config = config.copy(vibrate = it) })
                }

                Spacer(Modifier.height(10.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(
                        1.dp,
                        if (permStatus.allGranted) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (permStatus.allGranted) Icons.Rounded.CheckCircle else Icons.Rounded.Security,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (permStatus.allGranted) "Все права поверх блокировки выданы"
                                else "Права для показа поверх блокировки",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (!permStatus.allGranted) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                AlarmPermissionRow(
                                    title = "Полноэкранные уведомления",
                                    granted = permStatus.canFullScreen,
                                    onClick = { AlarmPermissions.openFullScreenIntentSettings(context) }
                                )
                            }
                            AlarmPermissionRow(
                                title = "Поверх других окон",
                                granted = permStatus.canOverlay,
                                onClick = { AlarmPermissions.openOverlaySettings(context) }
                            )
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                AlarmPermissionRow(
                                    title = "Точные будильники",
                                    granted = permStatus.canExactAlarm,
                                    onClick = { AlarmPermissions.openExactAlarmSettings(context) }
                                )
                            }
                            AlarmPermissionRow(
                                title = "Без ограничений батареи",
                                granted = permStatus.isBatteryUnrestricted,
                                onClick = { AlarmPermissions.openBatteryOptimizationSettings(context) }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { onTestNow(config) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Проверить будильник сейчас", style = MaterialTheme.typography.labelMedium)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
        confirmButton = { Button(onClick = { onSave(config) }) { Text("Сохранить") } }
    )

    if (isTrackPickerOpen) {
        AlarmTrackPickerDialog(
            tracks = tracks,
            selectedTrackId = config.trackId,
            onSelectRandom = {
                config = config.copy(trackId = null, trackTitle = "Случайный трек", trackArtist = "Из вашей медиатеки", trackUri = null, albumArtUri = null)
                isTrackPickerOpen = false
            },
            onSelectTrack = { t ->
                config = config.copy(trackId = t.id, trackTitle = t.title, trackArtist = t.artist, trackUri = t.uri.toString(), albumArtUri = t.albumArtUri.toString())
                isTrackPickerOpen = false
            },
            onDismiss = { isTrackPickerOpen = false }
        )
    }
}

@Composable
private fun AlarmPermissionRow(title: String, granted: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = !granted, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            color = if (granted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
        )
        if (granted) {
            Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        } else {
            Text(
                text = "Выдать →",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun AlarmTrackPickerDialog(
    tracks: List<AudioTrack>,
    selectedTrackId: Long?,
    onSelectRandom: () -> Unit,
    onSelectTrack: (AudioTrack) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(tracks, query) {
        val q = query.trim()
        if (q.isEmpty()) tracks else tracks.filter { it.title.contains(q, true) || it.artist.contains(q, true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Мелодия будильника") },
        text = {
            Column {
                OutlinedTextField(value = query, onValueChange = { query = it }, placeholder = { Text("Поиск трека...") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                LazyColumn(modifier = Modifier.fillMaxWidth().height(300.dp)) {
                    item(key = "alarm_random_track") {
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .background(if (selectedTrackId == null) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable(onClick = onSelectRandom).padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Shuffle, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Случайный трек", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("Каждый раз новая песня из медиатеки", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (selectedTrackId == null) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 4.dp))
                    }
                    items(filtered, key = { "ap_${it.id}" }) { track ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onSelectTrack(track) }.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.MusicNote, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                AsyncImage(track.albumArtUri, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(track.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(track.artist, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (track.id == selectedTrackId) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } }
    )
}
