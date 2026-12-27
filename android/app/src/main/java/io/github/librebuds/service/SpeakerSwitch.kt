// LibreBuds - Copyright (C) 2026 LibreBuds contributors - SPDX-License-Identifier: GPL-3.0-or-later
package io.github.librebuds.service

import io.github.librebuds.state.BudsState
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.withContext

/** Where the phone plays media, as far as [SpeakerSwitch] needs it. */
interface MediaRoute {
    /** Address of the Bluetooth device media plays on; null when it plays on the phone itself. */
    suspend fun activeDevice(): String?

    /** Sends media to [address], or to the phone when null; false when Android refused. */
    suspend fun setActiveDevice(address: String?): Boolean
    fun isPlaying(): Boolean
    fun playback(): Flow<Boolean>
    fun onPhoneSpeaker(): Boolean
    fun pause()

    /** The earbuds media was moved away from; stored, so a restarted app can still give it back. */
    var movedFrom: String?
}

/**
 * Moves media to the phone speaker once both earbuds are out of the ears, and back when one is worn
 * again, the control link ends or the setting is turned off. The earbuds stay connected throughout.
 */
class SpeakerSwitch(private val route: MediaRoute, private val log: (String) -> Unit) {
    suspend fun run(states: Flow<BudsState>, enabled: Flow<Boolean>) {
        combine(states, enabled) { state, on ->
            val wear = state.worn
            if (on && state.isConnected && wear != null) {
                state.address?.let { it to (wear.left || wear.right) }
            } else null
        }.distinctUntilChanged().collectLatest { target ->
            when {
                target == null -> moveBack()
                !target.second -> moveToSpeaker(target.first)
                else -> {
                    moveBack()
                    watchPlayback(target.first)
                }
            }
        }
    }

    private suspend fun watchPlayback(address: String) {
        // The player receives the media key. Observe new playback only, never an existing session.
        route.playback().distinctUntilChanged().drop(1).collectLatest { playing ->
            if (playing && route.activeDevice() == null && route.onPhoneSpeaker() && route.isPlaying()) {
                val moved = route.setActiveDevice(address)
                log("playback started while worn, media to earbuds: ${if (moved) "done" else "refused"}")
            }
        }
    }

    private suspend fun moveToSpeaker(address: String) {
        // Taking both out sends two pause keys, which a player can read as a double press and resume about
        // two seconds later. Wait that out, so nothing starts playing out loud.
        delay(SETTLE_MILLIS)
        if (!route.activeDevice().equals(address, ignoreCase = true)) return
        if (route.isPlaying()) {
            route.pause()
            delay(PAUSE_MILLIS)
            if (route.isPlaying()) {
                log("both earbuds out, media did not pause: staying on the earbuds")
                return
            }
        }
        // Not cancellable: a move that happened must be recorded, or it is never undone.
        withContext(NonCancellable) {
            route.movedFrom = address
            val moved = route.setActiveDevice(null)
            if (!moved) route.movedFrom = null
            log("both earbuds out, media to the phone: ${if (moved) "done" else "refused"}")
        }
    }

    suspend fun moveBack() {
        val address = route.movedFrom ?: return
        withContext(NonCancellable) {
            // Another active device is a newer choice by the user.
            if (route.activeDevice() == null) log("media back to the earbuds: ${if (route.setActiveDevice(address)) "done" else "refused"}")
            route.movedFrom = null
        }
    }

    private companion object {
        const val SETTLE_MILLIS = 3_000L
        const val PAUSE_MILLIS = 2_000L
    }
}
