package com.mmeng.slangdictionary.audio

import android.speech.tts.Voice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class RobotVoiceSelectionTest {

    @Test
    fun `prefers offline neutral male English voice over high-quality female voice`() {
        val voices = listOf(
            VoiceCandidate("en-us-x-sfg-local", Locale.US, Voice.QUALITY_HIGH, isNetworkRequired = false),
            VoiceCandidate("en-us-x-iom-local", Locale.US, Voice.QUALITY_NORMAL, isNetworkRequired = false)
        )

        val picked = RobotVoice.selectBestVoice(voices, isOnline = false)
        assertEquals("en-us-x-iom-local", picked?.name)
    }

    @Test
    fun `when only offline female voice is installed, uses network male voice online and stays offline when offline`() {
        val voices = listOf(
            VoiceCandidate("en-us-x-sfg-local", Locale.US, Voice.QUALITY_HIGH, isNetworkRequired = false),
            VoiceCandidate("en-us-x-iom-network", Locale.US, Voice.QUALITY_HIGH, isNetworkRequired = true)
        )

        val pickedOnline = RobotVoice.selectBestVoice(voices, isOnline = true)
        assertEquals("en-us-x-iom-network", pickedOnline?.name)

        val pickedOffline = RobotVoice.selectBestVoice(voices, isOnline = false)
        assertEquals("en-us-x-sfg-local", pickedOffline?.name)
    }

    @Test
    fun `skips uninstalled local male voices and picks natural installed or online male voice`() {
        val voices = listOf(
            VoiceCandidate(
                name = "en-us-x-iom-local",
                locale = Locale.US,
                quality = Voice.QUALITY_HIGH,
                isNetworkRequired = false,
                isNotInstalled = true
            ),
            VoiceCandidate(
                name = "en-us-x-iom-network",
                locale = Locale.US,
                quality = Voice.QUALITY_HIGH,
                isNetworkRequired = true,
                isNotInstalled = false
            ),
            VoiceCandidate(
                name = "en-us-x-sfg-local",
                locale = Locale.US,
                quality = Voice.QUALITY_HIGH,
                isNetworkRequired = false,
                isNotInstalled = false
            )
        )

        val pickedOnline = RobotVoice.selectBestVoice(voices, isOnline = true)
        assertEquals("en-us-x-iom-network", pickedOnline?.name)

        val pickedOffline = RobotVoice.selectBestVoice(voices, isOnline = false)
        assertEquals("en-us-x-sfg-local", pickedOffline?.name)
    }

    @Test
    fun `avoids robotic eSpeak or low-quality male voice when natural voice is available`() {
        val voices = listOf(
            VoiceCandidate("espeak-en-us-male", Locale.US, Voice.QUALITY_LOW, isNetworkRequired = false),
            VoiceCandidate("en-us-x-tpd-network", Locale.US, Voice.QUALITY_HIGH, isNetworkRequired = true),
            VoiceCandidate("en-us-x-sfg-local", Locale.US, Voice.QUALITY_HIGH, isNetworkRequired = false)
        )

        val pickedOnline = RobotVoice.selectBestVoice(voices, isOnline = true)
        assertEquals("en-us-x-tpd-network", pickedOnline?.name)

        val pickedOffline = RobotVoice.selectBestVoice(voices, isOnline = false)
        assertEquals("en-us-x-sfg-local", pickedOffline?.name)
        assertTrue(RobotVoice.isRoboticVoiceName("espeak-en-us-male"))
        assertFalse(RobotVoice.isMaleVoiceName("en-us-x-sfg-female"))
    }

    @Test
    fun `classifies Google and Samsung voice codes by gender`() {
        assertTrue(RobotVoice.isMaleVoiceName("en-us-x-iol-local"))
        assertTrue(RobotVoice.isMaleVoiceName("en-gb-x-rjs-network"))
        assertTrue(RobotVoice.isMaleVoiceName("en-US-SMTm00"))
        assertFalse(RobotVoice.isMaleVoiceName("en-us-x-iob-local"))
        assertFalse(RobotVoice.isMaleVoiceName("en-US-SMTf00"))

        val voices = listOf(
            VoiceCandidate("en-us-x-iob-local", Locale.US, Voice.QUALITY_VERY_HIGH, isNetworkRequired = false),
            VoiceCandidate("en-us-x-iol-local", Locale.US, Voice.QUALITY_HIGH, isNetworkRequired = false)
        )
        assertEquals("en-us-x-iol-local", RobotVoice.selectBestVoice(voices, isOnline = false)?.name)
    }
}
