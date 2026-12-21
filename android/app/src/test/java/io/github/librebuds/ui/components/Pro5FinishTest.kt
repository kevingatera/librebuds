// LibreBuds - Copyright (C) 2026 LibreBuds contributors - SPDX-License-Identifier: GPL-3.0-or-later
package io.github.librebuds.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Pro5FinishTest {
    @Test
    fun `the Pro 5 beacon sub-model names grey and white`() {
        assertEquals(Pro5Finish.GREY, Pro5Finish.fromBeacon("00016D", 0x0E))
        assertEquals(Pro5Finish.WHITE, Pro5Finish.fromBeacon("00016D", 0x01))
        assertEquals(Pro5Finish.GREY, Pro5Finish.fromBeacon("00016d", 14))
    }

    @Test
    fun `other sub-models and other models name no finish`() {
        for (sub in listOf(0x07, 0x14, 0x17, 0x18, 0x00, null)) assertNull(Pro5Finish.fromBeacon("00016D", sub))
        assertNull(Pro5Finish.fromBeacon("00016B", 0x0E))
        assertNull(Pro5Finish.fromBeacon(null, 0x0E))
    }

    @Test
    fun `the user's choice wins over the beacon, which wins over grey`() {
        assertEquals(Pro5Finish.SAND, Pro5Finish.fromPreference("SAND", "WHITE"))
        assertEquals(Pro5Finish.WHITE, Pro5Finish.fromPreference(null, "WHITE"))
        assertEquals(Pro5Finish.WHITE, Pro5Finish.fromPreference("bogus", "WHITE"))
        assertEquals(Pro5Finish.GREY, Pro5Finish.fromPreference(null, null))
        assertEquals(Pro5Finish.GREY, Pro5Finish.fromPreference(null, "bogus"))
    }
}
