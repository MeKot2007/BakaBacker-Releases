package com.myplayer.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner

object OnboardingPrefs {
    private const val PREFS_NAME = "baka_backer_onboarding_prefs"
    private const val KEY_COMPLETED = "onboarding_completed_v1"
    private const val KEY_INSTALL_TIME = "onboarding_install_time"

    private fun currentInstallTime(context: Context): Long = runCatching {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, 0)
        }
        info.firstInstallTime
    }.getOrDefault(0L)

    fun isCompleted(context: Context): Boolean {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_COMPLETED, false)) return false
        val savedInstallTime = prefs.getLong(KEY_INSTALL_TIME, -1L)
        val currentTime = currentInstallTime(context)
        return savedInstallTime > 0L && savedInstallTime == currentTime
    }

    fun markCompleted(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_COMPLETED, true)
            .putLong(KEY_INSTALL_TIME, currentInstallTime(context))
            .apply()
    }
}

private data class OnboardingPermissionSnapshot(
    val audioGranted: Boolean,
    val notificationsGranted: Boolean,
    val bluetoothGranted: Boolean,
    val installPackagesGranted: Boolean,
    val alarmStatus: AlarmPermissionStatus
)

private fun currentAudioPermission(): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

private fun requiredBluetoothPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_ADVERTISE
        )
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

private fun checkAllOnboardingPermissions(context: Context): OnboardingPermissionSnapshot {
    val audioGranted = ContextCompat.checkSelfPermission(
        context,
        currentAudioPermission()
    ) == PackageManager.PERMISSION_GRANTED

    val notificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }

    val bluetoothGranted = requiredBluetoothPermissions().all { perm ->
        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    val installPackagesGranted = runCatching {
        context.packageManager.canRequestPackageInstalls()
    }.getOrDefault(true)

    val alarmStatus = AlarmPermissions.check(context)

    return OnboardingPermissionSnapshot(
        audioGranted = audioGranted,
        notificationsGranted = notificationsGranted,
        bluetoothGranted = bluetoothGranted,
        installPackagesGranted = installPackagesGranted,
        alarmStatus = alarmStatus
    )
}

private fun missingRuntimePermissions(snapshot: OnboardingPermissionSnapshot): Array<String> {
    val list = ArrayList<String>(6)
    if (!snapshot.audioGranted) {
        list.add(currentAudioPermission())
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !snapshot.notificationsGranted) {
        list.add(Manifest.permission.POST_NOTIFICATIONS)
    }
    if (!snapshot.bluetoothGranted) {
        list.addAll(requiredBluetoothPermissions())
    }
    return list.distinct().toTypedArray()
}

@Composable
fun OnboardingScreen(
    onAudioPermissionChanged: (Boolean) -> Unit,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    // на Desktop вместо разрешений Android — настройка самой платформы
    val setupOnboarding = AppPlatform.current.hasSetupOnboarding
    var step by remember { mutableIntStateOf(0) }
    var snapshot by remember { mutableStateOf(checkAllOnboardingPermissions(context)) }
    var showAudioSettingsHint by remember { mutableStateOf(false) }

    fun refreshSnapshot() {
        val next = checkAllOnboardingPermissions(context)
        snapshot = next
        onAudioPermissionChanged(next.audioGranted)
        if (next.audioGranted) {
            showAudioSettingsHint = false
        }
    }

    DisposableEffect(context) {
        val owner = context as? LifecycleOwner
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshSnapshot()
            }
        }
        owner?.lifecycle?.addObserver(obs)
        onDispose { owner?.lifecycle?.removeObserver(obs) }
    }

    val multiPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val audioPerm = currentAudioPermission()
        if (results.containsKey(audioPerm) && results[audioPerm] == false) {
            showAudioSettingsHint = true
        }
        refreshSnapshot()
    }

    val singlePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted && !snapshot.audioGranted) {
            showAudioSettingsHint = true
        }
        refreshSnapshot()
    }

    BackHandler(enabled = step > 0) {
        step = (step - 1).coerceAtLeast(0)
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Верхний индикатор прогресса (3 шага)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Baka Backer",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(3) { idx ->
                        val active = idx == step
                        val done = idx < step
                        val targetWidth by animateDpAsState(
                            targetValue = if (active) 28.dp else 10.dp,
                            animationSpec = tween(durationMillis = 220),
                            label = "stepPillWidth"
                        )
                        Box(
                            modifier = Modifier
                                .height(7.dp)
                                .width(targetWidth)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        active -> MaterialTheme.colorScheme.primary
                                        done -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                        else -> MaterialTheme.colorScheme.surfaceVariant
                                    }
                                )
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "${step + 1}/3",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Контент шагов со сглаженным переходом
            AnimatedContent(
                targetState = step,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                transitionSpec = {
                    val forward = targetState >= initialState
                    val slideIn = slideInHorizontally(
                        animationSpec = tween(260, easing = FastOutSlowInEasing)
                    ) { fullWidth -> if (forward) fullWidth / 3 else -fullWidth / 3 } +
                            fadeIn(animationSpec = tween(220))
                    val slideOut = slideOutHorizontally(
                        animationSpec = tween(220, easing = FastOutSlowInEasing)
                    ) { fullWidth -> if (forward) -fullWidth / 3 else fullWidth / 3 } +
                            fadeOut(animationSpec = tween(180))
                    slideIn togetherWith slideOut
                },
                label = "onboardingStepContent"
            ) { currentStep ->
                when (currentStep) {
                    0 -> OnboardingWelcomeStep()
                    1 -> if (setupOnboarding) {
                        AppPlatform.current.onboardingSetupStep()
                    } else OnboardingPermissionsStep(
                        snapshot = snapshot,
                        showAudioSettingsHint = showAudioSettingsHint,
                        onGrantAllBasic = {
                            val missing = missingRuntimePermissions(snapshot)
                            if (missing.isNotEmpty()) {
                                multiPermLauncher.launch(missing)
                            }
                        },
                        onRequestAudio = {
                            singlePermLauncher.launch(currentAudioPermission())
                        },
                        onOpenAppSettings = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null)
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        },
                        onRequestNotifications = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                singlePermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        onRequestBluetooth = {
                            multiPermLauncher.launch(requiredBluetoothPermissions())
                        },
                        onRequestInstallPackages = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:${context.packageName}")
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        },
                        onRequestExactAlarm = { AlarmPermissions.openExactAlarmSettings(context) },
                        onRequestFullScreen = { AlarmPermissions.openFullScreenIntentSettings(context) },
                        onRequestOverlay = { AlarmPermissions.openOverlaySettings(context) },
                        onRequestBattery = { AlarmPermissions.openBatteryOptimizationSettings(context) }
                    )
                    else -> OnboardingVocaloidSecretsStep()
                }
            }

            Spacer(Modifier.height(12.dp))

            // Нижняя панель навигации по шагам
            when (step) {
                0 -> {
                    Button(
                        onClick = { step = 1 },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(
                            text = "Начать настройку",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                1 -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { step = 0 },
                            modifier = Modifier.height(52.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text("Назад")
                        }
                        Button(
                            onClick = {
                                if (setupOnboarding || snapshot.audioGranted) {
                                    step = 2
                                } else {
                                    singlePermLauncher.launch(currentAudioPermission())
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(
                                text = if (setupOnboarding || snapshot.audioGranted) "Далее" else "Выдать доступ к музыке",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { step = 1 },
                            modifier = Modifier.height(52.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text("Назад")
                        }
                        Button(
                            onClick = {
                                OnboardingPrefs.markCompleted(context)
                                onFinished()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(
                                text = "Открыть плеер",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingWelcomeStep() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(104.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.40f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                modifier = Modifier.size(50.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }

        Spacer(Modifier.height(22.dp))

        Text(
            text = "Добро пожаловать в Baka Backer!",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(Modifier.height(10.dp))

        Text(
            text = "Личный офлайн-плеер для твоей музыки: чистый интерфейс, гибкая настройка и встроенные развлечения.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(24.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OnboardingFeatureCard(
                icon = Icons.Rounded.LibraryMusic,
                title = "Треки, альбомы и тексты",
                subtitle = "Плейлисты, «Моя волна», эквалайзер и поддержка .lrc текстов"
            )
            OnboardingFeatureCard(
                icon = Icons.Rounded.Alarm,
                title = "Музыкальный будильник",
                subtitle = "Просыпайся под любимые треки прямо из своей медиатеки"
            )
            OnboardingFeatureCard(
                icon = Icons.Rounded.SportsEsports,
                title = "Мини-игры и Bluetooth",
                subtitle = "Нажми на Тето внизу справа и выбери «Игры». Там есть визуальная новелла, ритм-игра и игры на двоих."
            )
        }
    }
}

@Composable
private fun OnboardingFeatureCard(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun OnboardingPermissionsStep(
    snapshot: OnboardingPermissionSnapshot,
    showAudioSettingsHint: Boolean,
    onGrantAllBasic: () -> Unit,
    onRequestAudio: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestBluetooth: () -> Unit,
    onRequestInstallPackages: () -> Unit,
    onRequestExactAlarm: () -> Unit,
    onRequestFullScreen: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestBattery: () -> Unit
) {
    val missingBasic = remember(snapshot) { missingRuntimePermissions(snapshot) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Нужные разрешения",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = "Для запуска обязателен доступ к музыке. Остальные права включат будильник, Bluetooth-игры и автообновление.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (missingBasic.isNotEmpty()) {
            FilledTonalButton(
                onClick = onGrantAllBasic,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = "Выдать базовые разрешения сразу",
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        OnboardingSectionHeader("Обязательно")
        OnboardingPermissionRow(
            icon = Icons.Rounded.LibraryMusic,
            title = "Доступ к музыке",
            subtitle = "Поиск и воспроизведение треков на устройстве",
            granted = snapshot.audioGranted,
            actionLabel = if (showAudioSettingsHint) "Настройки" else "Выдать",
            onAction = if (showAudioSettingsHint) onOpenAppSettings else onRequestAudio
        )

        OnboardingSectionHeader("Плеер, Bluetooth и обновления")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            OnboardingPermissionRow(
                icon = Icons.Rounded.Notifications,
                title = "Уведомления",
                subtitle = "Плеер в шторке и сигналы будильника",
                granted = snapshot.notificationsGranted,
                onAction = onRequestNotifications
            )
        }
        OnboardingPermissionRow(
            icon = Icons.Rounded.Bluetooth,
            title = "Bluetooth",
            subtitle = "Локальная игра в Шашки, Шахматы и Морской бой",
            granted = snapshot.bluetoothGranted,
            onAction = onRequestBluetooth
        )
        OnboardingPermissionRow(
            icon = Icons.Rounded.SystemUpdate,
            title = "Установка обновлений",
            subtitle = "Чтобы плеер сам устанавливал новые версии APK",
            granted = snapshot.installPackagesGranted,
            actionLabel = "Открыть",
            onAction = onRequestInstallPackages
        )

        OnboardingSectionHeader("Для надёжного будильника")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            OnboardingPermissionRow(
                icon = Icons.Rounded.Alarm,
                title = "Точные будильники",
                subtitle = "Срабатывание минута в минуту без задержек",
                granted = snapshot.alarmStatus.canExactAlarm,
                actionLabel = "Открыть",
                onAction = onRequestExactAlarm
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            OnboardingPermissionRow(
                icon = Icons.Rounded.Fullscreen,
                title = "На весь экран",
                subtitle = "Показ экрана будильника поверх экрана блокировки",
                granted = snapshot.alarmStatus.canFullScreen,
                actionLabel = "Открыть",
                onAction = onRequestFullScreen
            )
        }
        OnboardingPermissionRow(
            icon = Icons.Rounded.Layers,
            title = "Поверх других окон",
            subtitle = "Автооткрытие будильника, даже если экран включён",
            granted = snapshot.alarmStatus.canOverlay,
            actionLabel = "Открыть",
            onAction = onRequestOverlay
        )
        OnboardingPermissionRow(
            icon = Icons.Rounded.BatteryChargingFull,
            title = "Без ограничений батареи",
            subtitle = "Чтобы система не усыпляла будильник и фон",
            granted = snapshot.alarmStatus.isBatteryUnrestricted,
            actionLabel = "Открыть",
            onAction = onRequestBattery
        )

        Spacer(Modifier.height(4.dp))
    }
}

@Composable
internal fun OnboardingSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun OnboardingPermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    actionLabel: String = "Выдать",
    onAction: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (granted) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.40f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (granted) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.width(8.dp))

            if (granted) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Выдано",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Есть",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            } else {
                FilledTonalButton(
                    onClick = onAction,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingVocaloidSecretsStep() {
    val vocaloidPaletteDots = remember {
        listOf(
            Color(0xFF39C5BB), // Мику
            Color(0xFFFF4D6D), // Тето
            Color(0xFF69E050), // Гуми
            Color(0xFFF5C518), // Неру
            Color(0xFFA855F7), // Ута
            Color(0xFFFF7A18)  // Рэй
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.40f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(46.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }

        Spacer(Modifier.height(18.dp))

        Text(
            text = "Вокалоиды и пасхалки",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(Modifier.height(12.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (dotColor in vocaloidPaletteDots) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Плеер тематически сделан в честь вокалоидов!",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "В настройках оформления вы найдёте фирменные темы Мику, Тето, Гуми, Неру, Уты и Рэй, а также строгий минимализм и OLED-режим.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "А ещё Baka Backer полон секретов — обязательно потыкайтесь во всякие мелочи, надписи и кнопки, которые встретите внутри. Там спрятано немало пасхалок!",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Приятного пользования!",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}