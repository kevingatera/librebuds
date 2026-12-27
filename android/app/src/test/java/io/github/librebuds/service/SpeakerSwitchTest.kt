// LibreBuds - Copyright (C) 2026 LibreBuds contributors - SPDX-License-Identifier: GPL-3.0-or-later
package io.github.librebuds.service

import io.github.librebuds.protocol.command.EarWear
import io.github.librebuds.state.BudsState
import io.github.librebuds.state.LinkState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SpeakerSwitchTest {
    private class FakeRoute : MediaRoute {
        var active: String? = "AA"
        val playbackState = MutableStateFlow(false)
        var playing: Boolean by playbackState::value
        var speaker = true
        override fun playback() = playbackState
        override fun onPhoneSpeaker() = speaker
        val events = mutableListOf<String>()
        override var movedFrom: String? = null
        override suspend fun activeDevice() = active
        override suspend fun setActiveDevice(address: String?): Boolean {
            active = address
            events += "to ${address ?: "phone"}"
            return true
        }
        override fun isPlaying() = playing
        var respondsToPause = true
        override fun pause() {
            if (respondsToPause) playing = false
            events += "pause"
        }
    }

    private val route = FakeRoute()
    private val states = MutableStateFlow(BudsState(link = LinkState.CONNECTED, address = "AA", worn = EarWear(true, true)))
    private val enabled = MutableStateFlow(true)

    private fun TestScope.start() {
        backgroundScope.launch { SpeakerSwitch(route) {}.run(states, enabled) }
        advanceTimeBy(1)
    }

    private fun TestScope.wear(left: Boolean, right: Boolean) {
        states.value = states.value.copy(worn = EarWear(left, right))
        advanceTimeBy(10_000)
    }

    @Test
    fun bothOutMovesMediaToThePhoneAndWearingOneMovesItBack() = runTest {
        start()
        wear(left = false, right = true)
        assertEquals(emptyList<String>(), route.events)
        wear(left = false, right = false)
        assertEquals(listOf("to phone"), route.events)
        wear(left = true, right = false)
        assertEquals(listOf("to phone", "to AA"), route.events)
    }

    @Test
    fun mediaThatResumedByItselfIsPausedBeforeTheMove() = runTest {
        start()
        route.playing = true
        wear(left = false, right = false)
        assertEquals(listOf("pause", "to phone"), route.events)
    }

    @Test
    fun turningTheSettingOffMovesMediaBack() = runTest {
        start()
        wear(left = false, right = false)
        enabled.value = false
        advanceTimeBy(1)
        assertEquals(listOf("to phone", "to AA"), route.events)
    }

    @Test
    fun newPlaybackOnSpeakerWithEitherBudWornSelectsEarbudsOnce() = runTest {
        route.active = null
        route.playing = true
        start()
        wear(false, true)
        assertEquals(emptyList<String>(), route.events)
        route.playing = false
        advanceTimeBy(1)
        route.playing = true
        advanceTimeBy(1)
        wear(true, true)
        assertEquals(listOf("to AA"), route.events)
    }

    @Test
    fun respectDisabledUnknownOutAndOtherOutputs() = runTest {
        route.active = null
        start()
        fun play() {
            route.playing = false
            advanceTimeBy(1)
            route.playing = true
            advanceTimeBy(1)
        }
        route.speaker = false
        play()
        route.speaker = true
        route.active = "BB"
        play()
        route.active = null
        states.value = states.value.copy(worn = null)
        play()
        wear(false, false)
        play()
        enabled.value = false
        wear(true, false)
        play()
        assertEquals(emptyList<String>(), route.events)
    }

    @Test
    fun briefRemovalCancelsButSustainedRemovalRoutesWithinOneSecond() = runTest {
        start()
        states.value = states.value.copy(worn = EarWear(false, false))
        advanceTimeBy(400)
        wear(true, false)
        assertEquals(emptyList<String>(), route.events)
        states.value = states.value.copy(worn = EarWear(false, false))
        advanceTimeBy(1_000)
        assertEquals(listOf("to phone"), route.events)
    }

    @Test
    fun aSlowPauseRoutesPromptlyAfterSilence() = runTest {
        start()
        route.respondsToPause = false
        route.playing = true
        states.value = states.value.copy(worn = EarWear(false, false))
        advanceTimeBy(1_000)
        assertEquals(listOf("pause"), route.events)
        route.playing = false
        advanceTimeBy(100)
        assertEquals(listOf("pause", "to phone"), route.events)
    }

    @Test
    fun ignoredPauseNeverMovesLiveAudioToSpeaker() = runTest {
        start()
        route.respondsToPause = false
        route.playing = true
        wear(false, false)
        assertEquals(listOf("pause"), route.events)
    }
}
