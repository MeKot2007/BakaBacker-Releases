package com.myplayer.app.platform

// Android и Desktop — обе JVM: имя платформы получается одинаково
actual fun currentPlatformName(): String = System.getProperty("os.name") ?: "JVM"
