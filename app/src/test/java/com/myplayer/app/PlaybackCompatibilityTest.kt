package com.myplayer.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackCompatibilityTest {
    @Test fun targetsFourGWithoutChangingFiveGOrAllMediaTekDevices() {
        assertTrue(PlaybackCompatibility.useSystemOutput(null, "Redmi", "23117RA68G", "emerald", true))
        assertTrue(PlaybackCompatibility.useSystemOutput(null, "Xiaomi", "Redmi Note 13 Pro", "emerald", true))
        assertFalse(PlaybackCompatibility.useSystemOutput(null, "Redmi", "Redmi Note 13 Pro 5G", "garnet", false))
        assertFalse(PlaybackCompatibility.useSystemOutput(null, "Redmi", "Redmi Note 13 Pro", "garnet", false))
        assertFalse(PlaybackCompatibility.useSystemOutput(null, "Other", "123", "test", true))
    }

    @Test fun manualChoiceWinsInBothDirections() {
        assertFalse(PlaybackCompatibility.useSystemOutput(false, "Redmi", "23117RA68G", "emerald", true))
        assertTrue(PlaybackCompatibility.useSystemOutput(true, "Other", "123", "test", false))
    }

    @Test fun detectsSocAndLegacyBoardIdentifiers() {
        assertTrue(PlaybackCompatibility.isMediaTek("MediaTek", "", "", ""))
        assertTrue(PlaybackCompatibility.isMediaTek("", "MT6789", "", ""))
        assertTrue(PlaybackCompatibility.isMediaTek("", "", "mt6893", ""))
        assertTrue(PlaybackCompatibility.isMediaTek("", "", "", "mt6768"))
        assertFalse(PlaybackCompatibility.isMediaTek("Qualcomm", "SM7435", "qcom", "msm8953"))
    }

    @Test fun preservesProtectedTunneledAndVideoCodecOrder() {
        val codec = "c2.android.aac.decoder"
        assertTrue(PlaybackCompatibility.preferPlatformCodec("audio/mp4a-latm", false, false, codec))
        assertTrue(PlaybackCompatibility.preferPlatformCodec("audio/mpeg", false, false, "OMX.google.mp3.decoder"))
        assertFalse(PlaybackCompatibility.preferPlatformCodec("audio/mpeg", false, false, "c2.mtk.mp3.decoder"))
        assertFalse(PlaybackCompatibility.preferPlatformCodec("audio/mp4a-latm", true, false, codec))
        assertFalse(PlaybackCompatibility.preferPlatformCodec("audio/mp4a-latm", false, true, codec))
        assertFalse(PlaybackCompatibility.preferPlatformCodec("video/avc", false, false, "c2.android.avc.decoder"))
    }
}
