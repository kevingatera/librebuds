// LibreBuds - Copyright (C) 2026 LibreBuds contributors - SPDX-License-Identifier: GPL-3.0-or-later
package io.github.librebuds.bt

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.util.Log
import android.view.KeyEvent
import io.github.librebuds.service.MediaRoute
import io.github.librebuds.state.AppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext

/**
 * Media routing through the held A2DP proxy. Android has no public call for it; these hidden ones ask
 * only for BLUETOOTH_CONNECT and, unlike disconnecting A2DP, keep the earbuds connected.
 */
class BluetoothMediaRoute(private val context: Context) : MediaRoute {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val preferences = AppPreferences(context)

    override var movedFrom: String? by preferences::mediaMovedFrom

    override suspend fun activeDevice(): String? = withContext(Dispatchers.IO) {
        call { (BluetoothA2dp::class.java.getMethod("getActiveDevice").invoke(it) as BluetoothDevice?)?.address }
    }

    override suspend fun setActiveDevice(address: String?): Boolean = withContext(Dispatchers.IO) {
        val device = address?.let { context.getSystemService(BluetoothManager::class.java).adapter.getRemoteDevice(it) }
        call { BluetoothA2dp::class.java.getMethod("setActiveDevice", BluetoothDevice::class.java).invoke(it, device) as Boolean } == true
    }

    override fun isPlaying(): Boolean = audio.isMusicActive

    override fun playback(): Flow<Boolean> = callbackFlow {
        val callback = object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) {
                trySend(isPlaying())
            }
        }
        audio.registerAudioPlaybackCallback(callback, null)
        trySend(isPlaying())
        awaitClose { audio.unregisterAudioPlaybackCallback(callback) }
    }

    override fun onPhoneSpeaker(): Boolean {
        val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
        return audio.mode == AudioManager.MODE_NORMAL &&
            audio.getAudioDevicesForAttributes(media).singleOrNull()?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
    }

    override fun pause() {
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            audio.dispatchMediaKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_MEDIA_PAUSE))
        }
    }

    private fun <T> call(block: (BluetoothA2dp) -> T): T? {
        val proxy = AudioProfiles.a2dp() ?: return null
        return try {
            block(proxy)
        } catch (e: ReflectiveOperationException) {
            // Hidden calls: a phone maker or a later Android version may drop or refuse them.
            Log.w("MediaRoute", "Cannot use the media route", e)
            null
        }
    }
}
