// LibreBuds - Copyright (C) 2026 LibreBuds contributors - SPDX-License-Identifier: GPL-3.0-or-later
package io.github.librebuds.popup

import io.github.librebuds.ui.model.Battery
import io.github.librebuds.ui.model.BatteryPartUi
import io.github.librebuds.ui.model.NoiseControlMode
import io.github.librebuds.ui.model.batteryParts
import io.github.librebuds.ui.model.offeredModes

/** A level at or below this, not charging, is tinted as low. */
const val LOW_BATTERY_PERCENT = 20

/** How one battery gauge on the card is coloured. */
enum class GaugeTone { UNKNOWN, CHARGING, LOW, NORMAL }

/** One gauge on the card: left, right or case, with its own level and charging mark. */
data class PopupGauge(val battery: BatteryPartUi, val tone: GaugeTone)

/**
 * Left, right and case, always all three in that order so the row never jumps. Charging belongs to
 * the part that reports it; a part without a usable level shows as unknown, never as charging or low.
 */
fun popupGauges(batteries: List<Battery>): List<PopupGauge> = batteryParts(batteries).map { part ->
    val tone = when {
        part.level == null -> GaugeTone.UNKNOWN
        part.charging -> GaugeTone.CHARGING
        part.level <= LOW_BATTERY_PERCENT -> GaugeTone.LOW
        else -> GaugeTone.NORMAL
    }
    PopupGauge(part, tone)
}

/** What the card shows under the batteries. */
sealed interface PopupControls {
    /** Nothing: connected earbuds without noise control. */
    data object None : PopupControls

    /** The control channel is not up yet; no buttons that could not act. */
    data object Connecting : PopupControls

    /** The noise modes to offer, in order, and the one shown as selected (null: not reported yet). */
    data class Noise(val modes: List<NoiseControlMode>, val selected: NoiseControlMode?) : PopupControls
}

/**
 * The control row for the card. A [preview] always shows the modes (with sample selection, sending
 * nothing). Live, the modes show only once these earbuds are [connected] and support noise control
 * ([ancSupported]); before that the card says it is connecting. [listed] are the profile's modes and
 * [showOff] the "Show Off in noise control" preference, applied as on the device screen. Fewer than
 * two modes is nothing to choose, so no row.
 */
fun popupControls(
    preview: Boolean,
    connected: Boolean,
    ancSupported: Boolean,
    listed: List<NoiseControlMode>,
    showOff: Boolean,
    selected: NoiseControlMode?,
): PopupControls {
    if (!preview && !connected) return PopupControls.Connecting
    if (!preview && !ancSupported) return PopupControls.None
    val modes = offeredModes(listed, showOff)
    if (modes.size < 2) return PopupControls.None
    return PopupControls.Noise(modes, selected?.takeIf { it in modes })
}

/** The mode a preview starts on: cancellation when the profile offers it, else the first mode. */
fun previewMode(modes: List<NoiseControlMode>): NoiseControlMode? =
    NoiseControlMode.NOISE_CANCELLATION.takeIf { it in modes } ?: modes.firstOrNull()

/**
 * Whether a downward drag of the card by [offsetPx] that ended at [velocityPxPerSecond] (positive is
 * downward) dismisses it: dragged past a third of its [heightPx], or flung down.
 */
fun swipeDismisses(offsetPx: Float, heightPx: Float, velocityPxPerSecond: Float): Boolean =
    velocityPxPerSecond > SWIPE_FLING_PX_PER_SECOND || (heightPx > 0f && offsetPx > heightPx / 3f)

const val SWIPE_FLING_PX_PER_SECOND = 1_500f

/**
 * Where the square clip sits in the art slot so its held last frame fills the slot: the clip is
 * drawn [size] px square at [x], [y] px from the slot's top left ([y] is never positive; [x] is negative
 * when the clip is wider than the slot and positive when it is narrower).
 */
data class ClipPlacement(val size: Int, val x: Int, val y: Int)

/**
 * Frames the clip on its last frame, the open case, which the user looks at for most of the popup.
 * The case-opening clips keep a lot of empty backdrop around and below that frame (the case starts
 * low and rises), so showing the whole square wastes most of the slot. The [focus] band (fractions of
 * the clip height, from the top) plus [margin] on each side is scaled to the slot height and centred
 * horizontally; the band is kept inside the clip. Early frames of the rise start partly below the slot
 * and move into view.
 */
fun clipPlacement(slotWidth: Int, slotHeight: Int, focus: ClipFocus, margin: Float = CLIP_FOCUS_MARGIN): ClipPlacement {
    val top = (focus.top - margin).coerceAtLeast(0f)
    val bottom = (focus.bottom + margin).coerceAtMost(1f)
    val band = (bottom - top).coerceAtLeast(0.05f)
    val size = (slotHeight / band).toInt().coerceAtLeast(slotHeight)
    val y = -(top * size).toInt().coerceAtMost(size - slotHeight)
    val x = (slotWidth - size) / 2
    return ClipPlacement(size, x, y)
}

/** The band of a clip's last frame that holds the earbuds, as fractions of the clip height from the top. */
data class ClipFocus(val top: Float, val bottom: Float) {
    companion object {
        /** The whole clip: used for a clip without a measured band. */
        val WHOLE = ClipFocus(0f, 1f)
    }
}

const val CLIP_FOCUS_MARGIN = 0.05f

/**
 * The art slot's height for a window [screenHeightDp] tall: the case is the focus, but the card never
 * crowds a short (landscape) screen.
 */
fun popupArtHeightDp(screenHeightDp: Float): Float = (screenHeightDp * 0.24f).coerceIn(120f, 196f)
