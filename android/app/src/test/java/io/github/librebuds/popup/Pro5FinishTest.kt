// LibreBuds - Copyright (C) 2026 LibreBuds contributors - SPDX-License-Identifier: GPL-3.0-or-later
package io.github.librebuds.popup

import io.github.librebuds.ui.components.Pro5Finish
import org.junit.Assert.assertEquals
import org.junit.Test

class Pro5FinishTest {
    @Test
    fun firstUseAndUnknownValuesUseGrey() {
        assertEquals(Pro5Finish.GREY, Pro5Finish.fromPreference(null))
        assertEquals(Pro5Finish.GREY, Pro5Finish.fromPreference("unknown"))
    }

    @Test
    fun everyFinishIsRestoredOnlyForPro5() {
        for (finish in Pro5Finish.entries) {
            val saved = Pro5Finish.fromPreference(finish.name)
            assertEquals(finish, Pro5Finish.forProfile("freebuds-pro-5", saved))
            assertEquals(Pro5Finish.WHITE, Pro5Finish.forProfile("freebuds-5", saved))
            assertEquals(Pro5Finish.WHITE, Pro5Finish.forProfile(null, saved))
        }
    }
}
