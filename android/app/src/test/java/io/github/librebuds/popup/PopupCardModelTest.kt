// LibreBuds - Copyright (C) 2026 LibreBuds contributors - SPDX-License-Identifier: GPL-3.0-or-later
package io.github.librebuds.popup

import io.github.librebuds.ui.model.Battery
import io.github.librebuds.ui.model.BatteryComponent
import io.github.librebuds.ui.model.BatteryPart
import io.github.librebuds.ui.model.BatteryStatus
import io.github.librebuds.ui.model.NoiseControlMode
import io.github.librebuds.ui.model.NoiseControlMode.AWARENESS
import io.github.librebuds.ui.model.NoiseControlMode.NOISE_CANCELLATION
import io.github.librebuds.ui.model.NoiseControlMode.OFF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PopupCardModelTest {
    private val all = NoiseControlMode.entries

    @Test
    fun gaugesAreAlwaysLeftRightCase() {
        val gauges = popupGauges(listOf(Battery(BatteryComponent.CASE, 48, BatteryStatus.NOT_CHARGING)))
        assertEquals(listOf(BatteryPart.LEFT, BatteryPart.RIGHT, BatteryPart.CASE), gauges.map { it.battery.part })
        assertEquals(listOf(GaugeTone.UNKNOWN, GaugeTone.UNKNOWN, GaugeTone.NORMAL), gauges.map { it.tone })
        assertNull(gauges[0].battery.level)
    }

    @Test
    fun chargingBelongsToThePartThatReportsIt() {
        val gauges = popupGauges(
            listOf(
                Battery(BatteryComponent.LEFT, 100, BatteryStatus.NOT_CHARGING),
                Battery(BatteryComponent.RIGHT, 80, BatteryStatus.NOT_CHARGING),
                Battery(BatteryComponent.CASE, 48, BatteryStatus.CHARGING),
            )
        )
        assertEquals(listOf(false, false, true), gauges.map { it.battery.charging })
        assertEquals(listOf(GaugeTone.NORMAL, GaugeTone.NORMAL, GaugeTone.CHARGING), gauges.map { it.tone })
    }

    @Test
    fun lowIsTintedOnlyWhenNotCharging() {
        val gauges = popupGauges(
            listOf(
                Battery(BatteryComponent.LEFT, LOW_BATTERY_PERCENT, BatteryStatus.NOT_CHARGING),
                Battery(BatteryComponent.RIGHT, 5, BatteryStatus.CHARGING),
                Battery(BatteryComponent.CASE, LOW_BATTERY_PERCENT + 1, BatteryStatus.NOT_CHARGING),
            )
        )
        assertEquals(listOf(GaugeTone.LOW, GaugeTone.CHARGING, GaugeTone.NORMAL), gauges.map { it.tone })
    }

    @Test
    fun disconnectedOrOutOfRangeIsUnknownNotCharging() {
        val gauges = popupGauges(
            listOf(
                Battery(BatteryComponent.LEFT, 50, BatteryStatus.DISCONNECTED),
                Battery(BatteryComponent.RIGHT, 140, BatteryStatus.CHARGING),
            )
        )
        assertEquals(GaugeTone.UNKNOWN, gauges[0].tone)
        assertEquals(GaugeTone.UNKNOWN, gauges[1].tone)
        assertFalse(gauges[1].battery.charging)
    }

    @Test
    fun notConnectedShowsConnectingInsteadOfButtons() {
        assertEquals(PopupControls.Connecting, popupControls(false, connected = false, ancSupported = true, all, true, null))
    }

    @Test
    fun connectedWithoutNoiseControlShowsNothing() {
        assertEquals(PopupControls.None, popupControls(false, connected = true, ancSupported = false, all, true, null))
    }

    @Test
    fun connectedOffersTheProfileModesAndSelection() {
        assertEquals(
            PopupControls.Noise(all, AWARENESS),
            popupControls(false, connected = true, ancSupported = true, all, true, AWARENESS),
        )
    }

    @Test
    fun showOffPreferenceIsRespected() {
        val controls = popupControls(false, connected = true, ancSupported = true, all, showOff = false, selected = OFF)
        // Off is hidden, so it cannot be shown as selected either.
        assertEquals(PopupControls.Noise(listOf(NOISE_CANCELLATION, AWARENESS), null), controls)
    }

    @Test
    fun offStaysWhenHidingItWouldLeaveOneMode() {
        val listed = listOf(OFF, NOISE_CANCELLATION)
        assertEquals(PopupControls.Noise(listed, null), popupControls(false, true, true, listed, showOff = false, selected = null))
    }

    @Test
    fun singleModeIsNothingToChoose() {
        assertEquals(PopupControls.None, popupControls(false, true, true, listOf(NOISE_CANCELLATION), true, null))
        assertEquals(PopupControls.None, popupControls(true, false, false, emptyList(), true, null))
    }

    @Test
    fun previewShowsModesWithoutAConnection() {
        val modes = listOf(OFF, NOISE_CANCELLATION, AWARENESS)
        assertEquals(PopupControls.Noise(modes, NOISE_CANCELLATION), popupControls(true, false, false, modes, true, previewMode(modes)))
    }

    @Test
    fun previewStartsOnCancellationWhenOffered() {
        assertEquals(NOISE_CANCELLATION, previewMode(listOf(OFF, NOISE_CANCELLATION, AWARENESS)))
        assertEquals(OFF, previewMode(listOf(OFF, AWARENESS)))
        assertNull(previewMode(emptyList()))
    }

    @Test
    fun swipeDismissesPastAThirdOrOnFling() {
        assertTrue(swipeDismisses(offsetPx = 401f, heightPx = 1200f, velocityPxPerSecond = 0f))
        assertFalse(swipeDismisses(offsetPx = 300f, heightPx = 1200f, velocityPxPerSecond = 0f))
        assertTrue(swipeDismisses(offsetPx = 20f, heightPx = 1200f, velocityPxPerSecond = 2_000f))
        // An upward fling never dismisses.
        assertFalse(swipeDismisses(offsetPx = 20f, heightPx = 1200f, velocityPxPerSecond = -3_000f))
    }

    @Test
    fun clipIsFramedOnItsLastFrame() {
        // Pro 5: the open case spans 8 % to 57 % of the clip height.
        val placement = clipPlacement(slotWidth = 900, slotHeight = 500, focus = ClipFocus(0.08f, 0.57f), margin = 0.05f)
        // The 59 % band (3 % to 62 %) fills the 500 px slot.
        assertEquals(847, placement.size)
        assertEquals(-25, placement.y)
        // Centred horizontally; narrower than the slot here.
        assertEquals((900 - 847) / 2, placement.x)
        // The band's bottom edge lands on the slot's bottom edge.
        assertEquals(500, (0.62f * placement.size).toInt() + placement.y)
    }

    @Test
    fun wholeClipFitsTheSlotHeight() {
        val placement = clipPlacement(slotWidth = 400, slotHeight = 300, focus = ClipFocus.WHOLE)
        assertEquals(ClipPlacement(300, 50, 0), placement)
    }

    @Test
    fun bandAtTheBottomStaysInsideTheClip() {
        val placement = clipPlacement(slotWidth = 300, slotHeight = 300, focus = ClipFocus(0.6f, 1f), margin = 0.05f)
        // The square is never shifted so far up that the slot shows past its bottom edge.
        assertTrue(placement.y + placement.size >= 300)
    }

    @Test
    fun artHeightFollowsTheScreenWithinBounds() {
        assertEquals(196f, popupArtHeightDp(915f), 0.01f)
        assertEquals(120f, popupArtHeightDp(411f), 0.01f)
        assertEquals(168f, popupArtHeightDp(700f), 0.01f)
    }

    @Test
    fun everyClipHasAMeasuredFocusBand() {
        // A new clip without a band would be shown whole, small in a large empty square.
        assertEquals(PopupVideos.clips.keys, PopupVideos.focus.keys)
        for ((id, focus) in PopupVideos.focus) {
            assertTrue(id, focus.top >= 0f && focus.bottom <= 1f && focus.bottom - focus.top > 0.2f)
        }
    }
}
