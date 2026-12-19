package com.myplayer.app.platform

import kotlin.test.Test
import kotlin.test.assertTrue

class PlatformTest {
    @Test
    fun platformNameIsReported() {
        assertTrue(currentPlatformName().isNotBlank())
    }
}
