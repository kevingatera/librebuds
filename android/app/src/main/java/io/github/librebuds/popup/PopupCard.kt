// LibreBuds - Copyright (C) 2026 LibreBuds contributors - SPDX-License-Identifier: GPL-3.0-or-later
package io.github.librebuds.popup

import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.librebuds.R
import io.github.librebuds.ui.model.BatteryPart
import io.github.librebuds.ui.model.NoiseControlMode
import io.github.librebuds.ui.theme.DesignSystem
import io.github.librebuds.ui.theme.LocalDesignSystem

/** What the card shows; everything else comes from the theme. */
data class PopupCardState(
    val title: String,
    val subtitle: String?,
    val gauges: List<PopupGauge>,
    val controls: PopupControls,
    /** The control row's request failed or the link reported an error; shown under the row. */
    val error: Int?,
    /** The clip's backdrop while a clip that needs it plays, so the art has no visible frame; else the theme's card colour. */
    val backdrop: Int?,
    /** See [popupArtHeightDp]. */
    val artHeightDp: Float,
)

/** Callbacks from the card to its window. */
interface PopupCardActions {
    fun openApp()
    fun close()
    fun selectMode(mode: NoiseControlMode)
    fun drag(deltaPx: Float)
    fun dragStarted()
    fun dragStopped(velocityPxPerSecond: Float)
}

private val CardShape = RoundedCornerShape(32.dp)

/**
 * The case-open card: name and close, the case art, one gauge each for left, right and case, and the
 * noise control once the earbuds are connected. Tapping the card opens the app, the close button and
 * a downward swipe dismiss it. [artSlot] is the view the window plays the clip in; [dragOffset] is how
 * far the card is pulled down, applied after the drag handler so the drag sees steady coordinates.
 */
@Composable
fun PopupCard(
    state: PopupCardState,
    artSlot: View,
    actions: PopupCardActions,
    dragOffset: () -> Float,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val material = LocalDesignSystem.current == DesignSystem.Material
    val themeCard = if (material) colors.surfaceContainerHigh else colors.surface
    val card = state.backdrop?.let { Color(it) } ?: themeCard
    val openLabel = stringResource(R.string.popup_open_app)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .draggable(
                state = rememberDraggableState { actions.drag(it) },
                orientation = Orientation.Vertical,
                onDragStarted = { actions.dragStarted() },
                onDragStopped = { actions.dragStopped(it) },
            )
            .graphicsLayer { translationY = dragOffset() }
            .clip(CardShape)
            .background(card)
            .clickable(onClickLabel = openLabel) { actions.openApp() }
            .animateContentSize()
            .padding(start = 24.dp, end = 12.dp, top = 12.dp, bottom = 20.dp),
    ) {
        Header(state.title, state.subtitle, onClose = actions::close)
        ArtSlot(artSlot, state.artHeightDp.dp, card, Modifier.padding(end = 12.dp))
        Spacer(Modifier.height(12.dp))
        Gauges(state.gauges, Modifier.padding(end = 12.dp))
        Controls(state.controls, actions::selectMode, Modifier.padding(top = 16.dp, end = 12.dp))
        state.error?.let { error ->
            Text(
                text = stringResource(error),
                color = colors.error,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, end = 12.dp),
            )
        }
    }
}

// Sizes are fixed here, not taken from the theme's type scale: the two design systems' scales differ by
// several sp, and the ring and segment sizes are made for these. The family and the user's font scale still apply.
@Composable
private fun Header(title: String, subtitle: String?, onClose: () -> Unit) {
    val onCard = MaterialTheme.colorScheme.onSurface
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(top = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, lineHeight = 28.sp),
                fontWeight = FontWeight.SemiBold,
                color = onCard,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
                    color = onCard.copy(alpha = SECONDARY_ALPHA),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onClose) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.close),
                tint = onCard.copy(alpha = SECONDARY_ALPHA),
            )
        }
    }
}

/**
 * The clip, cropped to its last frame ([clipPlacement]). The case starts low in the clip and rises
 * into view; the bottom edge fades into the [card] so it rises from behind the gauges rather than
 * being cut by a hard line.
 */
@Composable
private fun ArtSlot(slot: View, artHeight: Dp, card: Color, modifier: Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(artHeight)
            .clipToBounds()
            .clearAndSetSemantics {},
    ) {
        AndroidView(factory = { slot }, modifier = Modifier.matchParentSize())
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(ART_FADE)
                .background(Brush.verticalGradient(listOf(card.copy(alpha = 0f), card))),
        )
    }
}

@Composable
private fun Gauges(gauges: List<PopupGauge>, modifier: Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        for (gauge in gauges) Gauge(gauge, Modifier.weight(1f))
    }
}

@Composable
private fun Gauge(gauge: PopupGauge, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val onCard = colors.onSurface
    val label = stringResource(gauge.battery.part.label())
    val level = gauge.battery.level
    val percent = level?.let { stringResource(R.string.percent, it) }
    val tint = when (gauge.tone) {
        GaugeTone.CHARGING -> if (dark) ChargingDark else ChargingLight
        GaugeTone.LOW -> if (dark) LowDark else LowLight
        GaugeTone.NORMAL -> if (LocalDesignSystem.current == DesignSystem.Material) colors.primary else onCard
        GaugeTone.UNKNOWN -> onCard
    }
    val description = when {
        percent == null -> stringResource(R.string.popup_gauge_unknown, label)
        gauge.tone == GaugeTone.CHARGING -> stringResource(R.string.popup_gauge_charging, label, percent)
        else -> stringResource(R.string.popup_battery, label, percent)
    }
    val progress by animateFloatAsState((level ?: 0) / 100f, label = "gauge")
    // The ring grows with the text inside it, up to a point, so large text still fits.
    val ring = 56.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.35f)
    Column(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(ring), contentAlignment = Alignment.Center) {
            val track = onCard.copy(alpha = TRACK_ALPHA)
            Canvas(Modifier.size(ring)) {
                val width = 5.dp.toPx()
                val stroke = Stroke(width = width, cap = StrokeCap.Round)
                val inset = width / 2
                val arcSize = androidx.compose.ui.geometry.Size(size.width - width, size.height - width)
                val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
                drawArc(track, 0f, 360f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(width))
                if (level != null && progress > 0f) {
                    drawArc(tint, -90f, 360f * progress, useCenter = false, topLeft = topLeft, size = arcSize, style = stroke)
                }
            }
            Text(
                text = percent ?: stringResource(R.string.popup_level_unknown),
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                fontWeight = FontWeight.SemiBold,
                color = if (level == null) onCard.copy(alpha = UNKNOWN_ALPHA) else onCard,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (gauge.tone == GaugeTone.CHARGING) {
                Icon(
                    painter = painterResource(R.drawable.ic_charging),
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(2.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp, lineHeight = 18.sp),
                color = onCard.copy(alpha = if (level == null) UNKNOWN_ALPHA else SECONDARY_ALPHA),
                maxLines = 1,
            )
        }
    }
}

/**
 * Fades between the kinds of controls, for example when the earbuds drop and the noise row gives way to
 * "Connecting...". The new size applies at once, so the card's own animateContentSize is the only size animation.
 */
@Composable
private fun Controls(controls: PopupControls, onSelect: (NoiseControlMode) -> Unit, modifier: Modifier) {
    AnimatedContent(
        targetState = controls,
        transitionSpec = {
            fadeIn(tween(CONTROLS_FADE_MILLIS)) togetherWith fadeOut(tween(CONTROLS_FADE_MILLIS)) using
                SizeTransform(clip = false) { _, _ -> snap() }
        },
        // A new selection within the noise row is not a new kind of control.
        contentKey = { it::class },
        label = "controls",
    ) { shown ->
        // The row fading out can no longer act.
        val leaving = transition.targetState == EnterExitState.PostExit
        when (shown) {
            PopupControls.None -> Unit
            PopupControls.Connecting -> Connecting(modifier)
            is PopupControls.Noise -> NoiseRow(shown, { if (!leaving) onSelect(it) }, modifier)
        }
    }
}

@Composable
private fun Connecting(modifier: Modifier) {
    val onCard = MaterialTheme.colorScheme.onSurface
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            color = onCard.copy(alpha = SECONDARY_ALPHA),
            trackColor = Color.Transparent,
            strokeWidth = 2.dp,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = stringResource(R.string.connecting),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
            color = onCard.copy(alpha = SECONDARY_ALPHA),
        )
    }
}

@Composable
private fun NoiseRow(controls: PopupControls.Noise, onSelect: (NoiseControlMode) -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val onCard = colors.onSurface
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(28.dp))
            .background(onCard.copy(alpha = TRACK_ALPHA))
            .padding(4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (mode in controls.modes) {
            val selected = mode == controls.selected
            val background by animateColorAsState(if (selected) colors.primary else Color.Transparent, label = "mode")
            val content by animateColorAsState(if (selected) colors.onPrimary else onCard, label = "modeContent")
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(24.dp))
                    .background(background)
                    .selectable(selected = selected, role = Role.RadioButton) { onSelect(mode) }
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    painter = painterResource(mode.icon()),
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(mode.label()),
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, lineHeight = 16.sp),
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = content,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
            }
        }
    }
}

private fun BatteryPart.label(): Int = when (this) {
    BatteryPart.LEFT -> R.string.left
    BatteryPart.RIGHT -> R.string.right
    BatteryPart.CASE -> R.string.case_short
}

private fun NoiseControlMode.icon(): Int = when (this) {
    NoiseControlMode.OFF -> R.drawable.ic_mode_off
    NoiseControlMode.NOISE_CANCELLATION -> R.drawable.ic_mode_cancellation
    NoiseControlMode.AWARENESS -> R.drawable.ic_mode_awareness
}

private fun NoiseControlMode.label(): Int = when (this) {
    NoiseControlMode.OFF -> R.string.off
    NoiseControlMode.NOISE_CANCELLATION -> R.string.noise_cancellation
    NoiseControlMode.AWARENESS -> R.string.awareness
}

private val ART_FADE = 20.dp
private const val CONTROLS_FADE_MILLIS = 250
private const val SECONDARY_ALPHA = 0.62f
private const val UNKNOWN_ALPHA = 0.4f
private const val TRACK_ALPHA = 0.08f

private val ChargingLight = Color(0xFF248A3D)
private val ChargingDark = Color(0xFF30D158)
private val LowLight = Color(0xFFD70015)
private val LowDark = Color(0xFFFF453A)
