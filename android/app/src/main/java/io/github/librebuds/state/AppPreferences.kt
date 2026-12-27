// LibreBuds - Copyright (C) 2026 LibreBuds contributors - SPDX-License-Identifier: GPL-3.0-or-later
package io.github.librebuds.state

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.librebuds.R
import io.github.librebuds.beacon.LastBeacon
import io.github.librebuds.beacon.PopupTimes
import io.github.librebuds.beacon.ScanMarker
import io.github.librebuds.popup.PopupStyle
import io.github.librebuds.ui.components.Pro5Finish
import io.github.librebuds.ui.theme.DesignSystem
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class AppPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val artShowsFinish = context.resources.getBoolean(R.bool.pro5_art_shows_finish)

    /** The Pro 5 finish: the user's choice, else the one the earbuds' beacon named, else grey. */
    var pro5Finish: Pro5Finish
        get() = Pro5Finish.fromPreference(prefs.getString("pro5_finish", null), prefs.getString("pro5_beacon_finish", null))
        set(value) = prefs.edit { putString("pro5_finish", value.name) }

    /** The finish a case-open beacon of the user's own Pro 5 named; used until the user picks one. */
    var pro5BeaconFinish: Pro5Finish?
        get() = Pro5Finish.entries.firstOrNull { it.name == prefs.getString("pro5_beacon_finish", null) }
        set(value) = prefs.edit { if (value == null) remove("pro5_beacon_finish") else putString("pro5_beacon_finish", value.name) }

    /**
     * The finish to paint over the Pro 5 artwork: none (WHITE leaves the art as drawn) when the artwork
     * already shows the real finish (R.bool.pro5_art_shows_finish), else [pro5Finish].
     */
    val pro5ArtFinish: Pro5Finish
        get() = if (artShowsFinish) Pro5Finish.WHITE else pro5Finish

    var onboardingDone: Boolean
        get() = prefs.getBoolean("onboarding_done", false)
        set(value) = prefs.edit { putBoolean("onboarding_done", value) }

    var designSystem: DesignSystem
        get() = runCatching { DesignSystem.valueOf(prefs.getString("design_system", DesignSystem.Apple.name)!!) }
            .getOrDefault(DesignSystem.Apple)
        set(value) = prefs.edit { putString("design_system", value.name) }

    /** Whether a runtime permission request was ever launched; survives restarts. */
    fun wasRequested(permission: String): Boolean = prefs.getBoolean("requested_$permission", false)

    fun markRequested(permission: String) = prefs.edit { putBoolean("requested_$permission", true) }

    var showOffMode: Boolean
        get() = prefs.getBoolean("show_off_mode", true)
        set(value) = prefs.edit { putBoolean("show_off_mode", value) }

    /** Replaces the earbuds with demo data; read at app start and only honoured in debug builds. */
    var demoMode: Boolean
        get() = prefs.getBoolean("demo_mode", false)
        set(value) = prefs.edit { putBoolean("demo_mode", value) }

    var showIsland: Boolean
        get() = prefs.getBoolean("show_island", true)
        set(value) = prefs.edit { putBoolean("show_island", value) }

    /** Whether a case-open beacon may raise the popup; the beacon scan runs only while this is on. */
    var popupEnabled: Boolean
        get() = prefs.getBoolean("popup_enabled", true)
        set(value) = prefs.edit { putBoolean("popup_enabled", value) }

    /** Whether media moves to the phone speaker while both earbuds are out of the ears. */
    var speakerWhenOut: Boolean
        get() = prefs.getBoolean("speaker_when_out", true)
        set(value) = prefs.edit { putBoolean("speaker_when_out", value) }

    /** [speakerWhenOut] now and after every change. */
    fun speakerWhenOutChanges(): Flow<Boolean> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "speaker_when_out") trySend(speakerWhenOut)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(speakerWhenOut)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /** The earbuds media was moved away from to the phone speaker; null once it was given back. */
    var mediaMovedFrom: String?
        get() = prefs.getString("media_moved_from", null)
        set(value) = prefs.edit { putString("media_moved_from", value) }

    /** Keep an explicit style choice across upgrades. */
    var popupStyle: PopupStyle
        get() = PopupStyle.entries.firstOrNull { it.name == prefs.getString("popup_style", null) } ?: PopupStyle.CARD
        set(value) = prefs.edit { putString("popup_style", value.name) }

    /** Wall-clock time the popup was last shown for a cooldown [key] (see `cooldownKey`). */
    fun lastPopupAt(key: String): Long? = PopupTimes.decode(prefs.getString("popup_times", null))[key]

    /** When a case last opened near the phone, by cooldown key; the same times as [lastPopupAt]. */
    fun popupTimes(): Map<String, Long> = PopupTimes.decode(prefs.getString("popup_times", null))

    /** The sub-model byte (colour) of the user's own pair of [profileId]; null until learned. */
    fun ownSubModel(profileId: String): Int? = prefs.getInt("own_sub_model_$profileId", -1).takeIf { it >= 0 }

    fun setOwnSubModel(profileId: String, subModelId: Int) = prefs.edit { putInt("own_sub_model_$profileId", subModelId) }

    /** Forgets every popup cooldown, so the next real case opening may show at once. */
    fun clearPopupTimes() = prefs.edit { remove("popup_times") }

    /** Records a shown popup; the stored map keeps only the last hour, so it stays small. */
    fun markPopupShown(key: String, at: Long) = prefs.edit {
        putString("popup_times", PopupTimes.encode(PopupTimes.record(PopupTimes.decode(prefs.getString("popup_times", null)), key, at)))
    }

    /** The beacon scan registration currently believed active; null when none (or stopped). */
    var scanMarker: ScanMarker?
        get() = ScanMarker.decode(prefs.getString("scan_marker", null))
        set(value) = prefs.edit { if (value == null) remove("scan_marker") else putString("scan_marker", value.encode()) }


    /** The most recently parsed case-open beacon, for the Settings "Last beacon" debug row; null before any scan result. */
    var lastBeacon: LastBeacon?
        get() = LastBeacon.decode(prefs.getString("last_beacon", null))
        set(value) = prefs.edit { if (value == null) remove("last_beacon") else putString("last_beacon", value.encode()) }
}
