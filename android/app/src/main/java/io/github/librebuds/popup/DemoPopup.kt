// LibreBuds - Copyright (C) 2026 LibreBuds contributors - SPDX-License-Identifier: GPL-3.0-or-later
package io.github.librebuds.popup

import io.github.librebuds.protocol.beacon.Beacon
import io.github.librebuds.protocol.beacon.FdeeBeacon
import io.github.librebuds.protocol.profile.ProfileRegistry
import io.github.librebuds.protocol.util.hexToBytes

/**
 * Sample batteries for the Settings preview. Close range, reference RSSI -70,
 * model 000155 (a FreeBuds 6), left 100% charging, right 80%, case 48%.
 */
const val DEMO_BEACON_HEX = "01 01 01 02 BA 03 00 01 55 0C E4 0D 50 0E 30"

/** Parses [DEMO_BEACON_HEX]; null only if the constant itself is malformed. */
fun demoBeacon(): Beacon? = FdeeBeacon.parse(DEMO_BEACON_HEX.hexToBytes())

/** Use the selected pair's artwork even when no batteries are currently reporting. */
fun demoPopupModel(registry: ProfileRegistry, selectedProfileId: String? = null): PopupModel? {
    val beacon = demoBeacon() ?: return null
    val profile = registry.profiles.firstOrNull { it.id == selectedProfileId }
        ?: registry.profiles.firstOrNull { it.id == "freebuds-pro-5" }
        ?: registry.match(modelId = beacon.modelId)
    return popupModel(beacon, profile)
}
