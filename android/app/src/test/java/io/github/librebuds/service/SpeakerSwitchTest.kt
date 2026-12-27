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
        var playing = false
        val events = mutableListOf<String>()
        override var movedFrom: String? = null
        override suspend fun activeDevice() = active
        override suspend fun setActiveDevice(address: String?): Boolean {
            active = address
            events += "to ${address ?: "phone"}"
            return true
        }
        override fun isPlaying() = playing
        override fun pause() {
            playing = false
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
}
