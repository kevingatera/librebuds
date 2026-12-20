// LibreBuds - Copyright (C) 2026 LibreBuds contributors - SPDX-License-Identifier: GPL-3.0-or-later
package io.github.librebuds.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import io.github.librebuds.R
import io.github.librebuds.ui.components.Pro5Finish
import io.github.librebuds.ui.components.StyledBottomSheet
import io.github.librebuds.ui.components.StyledList
import io.github.librebuds.ui.components.StyledListItem
import io.github.librebuds.ui.components.StyledListScope
import io.github.librebuds.ui.components.productFinish

@Composable
fun StyledListScope.FinishPicker(finish: Pro5Finish, onSelect: (Pro5Finish) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val title = stringResource(R.string.pro5_finish)
    StyledListItem(name = title, description = stringResource(finish.label), onClick = { open = true })
    StyledBottomSheet(visible = open, onDismiss = { open = false }, backdrop = rememberLayerBackdrop()) { _, _ ->
        Column(Modifier.windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, bottom = 12.dp))
            StyledList {
                Pro5Finish.entries.forEach { option ->
                    StyledListItem(
                        name = stringResource(option.label),
                        selected = option == finish,
                        leadingContent = {
                            Image(
                                painter = painterResource(R.drawable.thumb_buds_freebuds_pro_5),
                                contentDescription = null,
                                modifier = Modifier.size(48.dp).productFinish(Pro5Finish.PROFILE, option)
                            )
                        },
                        onClick = {
                            open = false
                            onSelect(option)
                        }
                    )
                }
            }
        }
    }
}
