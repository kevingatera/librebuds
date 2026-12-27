// LibreBuds - Copyright (C) 2026 LibreBuds contributors - SPDX-License-Identifier: GPL-3.0-or-later
package io.github.librebuds.beacon

import io.github.librebuds.protocol.profile.ProfileRegistry
import io.github.librebuds.protocol.util.hexToBytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Two people with the same model in different colours: only the user's own case raises the card. */
class OtherPairTest {
    private val registry = ProfileRegistry.fromJson(
        listOf("""{"id":"freebuds-pro-5","name":"FreeBuds Pro 5","match":{"modelId":["00016D"],"btName":["HUAWEI FreeBuds Pro 5"]}}""")
    )
    private val mine = Triple("AA:AA:AA:AA:AA:01", "01 02 03 FF 0C 00 00 01 6D 0E 03 42 AB 59 64 64 F0 51".hexToBytes(), -50)
    private val other = Triple("BB:BB:BB:BB:BB:02", "01 02 03 FF 0C 00 00 01 6D 17 03 42 AB 59 64 64 F0 51".hexToBytes(), -50)

    private val openings = mutableMapOf<String, Opening>()
    private val openedAt = mutableMapOf<String, Long>()
    private var own: Int? = null

    private fun batch(now: Long, vararg results: Triple<String, ByteArray, Int>): List<PopupDecision> {
        val verdicts = judgeBatch(
            results = results.map { (address, data, rssi) -> RawSighting(address, rssi, data) },
            now = now, rules = PopupRules(), registry = registry, associated = null,
            lastShownAt = { openedAt[it] }, openings = openings, bonded = setOf("freebuds-pro-5"), ownSubModel = { own },
        )
        verdicts.filter { it.decision in OPENING_USED }.forEach { openedAt[cooldownKey(it.sighting.beacon)] = now }
        return verdicts.map { it.decision }
    }

    private fun connect(at: Long) {
        confirmedSubModel(openedAt, registry, "freebuds-pro-5", at)?.let { own = it }
    }

    @Test
    fun anotherColourNoLongerShowsOnceTheOwnPairConnected() {
        assertEquals(listOf(PopupDecision.SHOW), batch(100_000, mine))
        connect(101_000)
        assertEquals(0x0E, own)
        assertEquals(listOf(PopupDecision.IGNORE_OTHER_PAIR), batch(200_000, other))
        assertEquals(listOf(PopupDecision.IGNORE_SHOWN), batch(201_000, other))
        // Another case open beside it does not hold back the user's own.
        assertEquals(listOf(PopupDecision.IGNORE_SHOWN, PopupDecision.SHOW), batch(202_000, other, mine))
    }

    @Test
    fun theLinkMayComeUpJustBeforeTheBeacon() {
        batch(102_000, mine)
        connect(101_000)
        assertEquals(0x0E, own)
    }

    @Test
    fun nothingIsLearnedFromTwoColoursOrAnOldOpening() {
        batch(100_000, mine, other)
        connect(101_000)
        assertNull(own)
        openedAt.clear()
        openedAt["00016D/23"] = 100_000
        connect(130_000)
        assertNull(own)
    }

    @Test
    fun aWrongColourIsCorrectedByTheNextConnection() {
        own = 0x17
        assertEquals(listOf(PopupDecision.IGNORE_OTHER_PAIR), batch(100_000, mine))
        connect(101_000)
        assertEquals(0x0E, own)
        assertEquals(listOf(PopupDecision.SHOW), batch(200_000, mine))
    }

    @Test
    fun otherModelsTeachNothing() {
        assertNull(confirmedSubModel(mapOf("000141/0" to 100_000L), registry, "freebuds-pro-5", 100_000))
    }
}
