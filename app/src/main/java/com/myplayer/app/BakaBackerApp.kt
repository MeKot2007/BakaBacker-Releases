package com.myplayer.app

import android.app.Activity
import android.app.Application
import android.app.ActivityManager
import android.os.Bundle
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache

class BakaBackerApp : Application(), ImageLoaderFactory {
    private var startedActivitiesCount = 0
    internal val coverCachePolicy by lazy {
        val manager = getSystemService(ActivityManager::class.java)
        CoverCachePolicy(manager?.isLowRamDevice == true, manager?.memoryClass ?: 128)
    }

    override fun onCreate() {
        super.onCreate()
        // Общий код обращается к платформе только через мост — он должен стоять раньше всех
        AppPlatform.bridge = AndroidPlatformBridge(this)
        AppHiFiEngine.current = HiFiAudioEngine
        YouTubeDiagnosticsDialogs.current = { onDismiss -> YouTubeDiagnosticsDialog(onDismiss = onDismiss) }
        MessengerNotificationManager.ensureInitialized(this)
        GlobalLeaderboardManager.ensureLoaded(this)
        if (GlobalLeaderboardManager.authState.isLoggedIn) {
            MessengerBackgroundCheckJobService.schedule(this)
        }

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                startedActivitiesCount++
                MessengerNotificationManager.isAppInForeground = startedActivitiesCount > 0
            }

            override fun onActivityStopped(activity: Activity) {
                startedActivitiesCount = (startedActivitiesCount - 1).coerceAtLeast(0)
                MessengerNotificationManager.isAppInForeground = startedActivitiesCount > 0
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(coverCachePolicy.memoryFraction)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(64L * 1024L * 1024L)
                    .build()
            }
            .allowHardware(true)
            .respectCacheHeaders(false)
            .crossfade(false)
            .build()
    }
}
