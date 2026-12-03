package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.example.ui.theme.ActiveGreen
import com.example.ui.theme.CardHighlight
import com.example.ui.theme.DeepPurple
import com.example.ui.theme.DeepSurface
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElevatedCard
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Large rectangular menu / selection card engineered for Android TV D-Pad + touch.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvFocusCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    tag: String = "tv_focus_card",
    focusRequester: FocusRequester? = null,
    content: @Composable (isFocused: Boolean) -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val bringIntoView = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(isFocused) {
        if (isFocused) {
            scope.launch { bringIntoView.bringIntoView() }
        }
    }

    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.025f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 420f),
        label = "card_scale",
    )
    val borderWidth by animateDpAsState(
        targetValue = when {
            isFocused -> 2.5.dp
            selected -> 1.5.dp
            else -> 1.dp
        },
        label = "card_border",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isFocused -> ElectricBlue
            selected -> NeonViolet
            else -> SubtleBorder
        },
        label = "card_border_color",
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            isFocused -> CardHighlight
            selected -> Color(0xFF17182E)
            else -> ElevatedCard
        },
        label = "card_bg",
    )

    val shape = RoundedCornerShape(16.dp)
    val reqModifier = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier

    Box(
        modifier = modifier
            .then(reqModifier)
            .bringIntoViewRequester(bringIntoView)
            .scale(scale)
            .clip(shape)
            .background(bgColor)
            .border(borderWidth, borderColor, shape)
            .focusable(interactionSource = interactionSource)
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyUp &&
                    (keyEvent.key == Key.DirectionCenter ||
                        keyEvent.key == Key.Enter ||
                        keyEvent.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(interactionSource = interactionSource, indication = null) { onClick() }
            .testTag(tag),
    ) {
        content(isFocused)
    }
}

/**
 * TV-remote + touch action button with high-contrast focus ring and 48dp minimum touch target.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    active: Boolean = false,
    tag: String = "tv_action_button",
    focusRequester: FocusRequester? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val bringIntoView = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(isFocused) {
        if (isFocused) scope.launch { bringIntoView.bringIntoView() }
    }

    val shape = RoundedCornerShape(12.dp)
    val borderColor = when {
        isFocused -> ElectricBlue
        active -> NeonViolet
        else -> SubtleBorder
    }
    val bgColor = when {
        isFocused -> CardHighlight
        active -> Color(0xFF1E1938)
        else -> ElevatedCard
    }
    val reqMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier

    Row(
        modifier = modifier
            .then(reqMod)
            .bringIntoViewRequester(bringIntoView)
            .height(48.dp)
            .clip(shape)
            .background(bgColor)
            .border(if (isFocused) 2.5.dp else 1.2.dp, borderColor, shape)
            .focusable(interactionSource = interactionSource)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.DirectionCenter ||
                        event.key == Key.Enter ||
                        event.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(interactionSource = interactionSource, indication = null) { onClick() }
            .padding(horizontal = 16.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isFocused || active) ElectricBlue else TextSecondary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = if (isFocused || active) TextPrimary else TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Full-width ON/OFF switch row controlled seamlessly with OK / Enter / Left / Right or Touch.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tag: String = "tv_switch_row",
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val bringIntoView = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(isFocused) {
        if (isFocused) scope.launch { bringIntoView.bringIntoView() }
    }

    val shape = RoundedCornerShape(16.dp)
    val borderColor = if (isFocused) ElectricBlue else SubtleBorder
    val bgColor = if (isFocused) CardHighlight else ElevatedCard

    Row(
        modifier = modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoView)
            .clip(shape)
            .background(bgColor)
            .border(if (isFocused) 2.5.dp else 1.dp, borderColor, shape)
            .focusable(interactionSource = interactionSource)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    when (event.key) {
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            onCheckedChange(!checked)
                            true
                        }
                        Key.DirectionLeft -> {
                            onCheckedChange(false)
                            true
                        }
                        Key.DirectionRight -> {
                            onCheckedChange(true)
                            true
                        }
                        else -> false
                    }
                } else false
            }
            .clickable(interactionSource = interactionSource, indication = null) { onCheckedChange(!checked) }
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .semantics { contentDescription = "$title toggle ${if (checked) "ON" else "OFF"}" }
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (checked) ElectricBlue else TextMuted,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(14.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        }
        Spacer(Modifier.width(12.dp))
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = if (checked) ActiveGreen.copy(alpha = 0.22f) else DeepSurface,
            border = androidx.compose.foundation.BorderStroke(
                width = 1.5.dp,
                color = if (checked) ActiveGreen else SubtleBorder,
            ),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (checked) ActiveGreen else TextMuted),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (checked) "ON" else "OFF",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (checked) ActiveGreen else TextMuted,
                )
            }
        }
    }
}

/**
 * TV-Remote & Touch Horizontal Slider adhering strictly to design rules:
 * - Setting name, current numerical value, min label, max label, visual track & position
 * - LEFT / RIGHT adjusts value; holding LEFT / RIGHT accelerates adjustment (4x speed)
 * - UP / DOWN moves focus to previous/next slider or control
 * - OK / ENTER resets to defaultValue
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvSlider(
    title: String,
    value: Float,
    minValue: Float,
    maxValue: Float,
    step: Float,
    defaultValue: Float,
    valueFormatter: (Float) -> String,
    minLabel: String,
    maxLabel: String,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    tag: String = "tv_slider",
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val bringIntoView = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    var trackWidthPx by remember { mutableIntStateOf(1) }

    LaunchedEffect(isFocused) {
        if (isFocused) scope.launch { bringIntoView.bringIntoView() }
    }

    val clamped = value.coerceIn(minValue, maxValue)
    val fraction = ((clamped - minValue) / (maxValue - minValue)).coerceIn(0f, 1f)
    val isBipolar = minValue < 0f && maxValue > 0f

    val shape = RoundedCornerShape(16.dp)
    val borderColor = if (isFocused) ElectricBlue else SubtleBorder
    val bgColor = if (isFocused) CardHighlight else ElevatedCard

    Column(
        modifier = modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoView)
            .clip(shape)
            .background(bgColor)
            .border(if (isFocused) 2.5.dp else 1.dp, borderColor, shape)
            .focusable(interactionSource = interactionSource)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    val accel = if (event.nativeKeyEvent.repeatCount >= 3) 4f else 1f
                    when (event.key) {
                        Key.DirectionLeft, Key.Minus -> {
                            val next = (clamped - step * accel).coerceIn(minValue, maxValue)
                            onValueChange(snapToStep(next, step, minValue))
                            true
                        }
                        Key.DirectionRight, Key.Plus -> {
                            val next = (clamped + step * accel).coerceIn(minValue, maxValue)
                            onValueChange(snapToStep(next, step, minValue))
                            true
                        }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            onValueChange(defaultValue)
                            true
                        }
                        else -> false
                    }
                } else false
            }
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .semantics {
                contentDescription = "$title slider ${valueFormatter(clamped)}"
            }
            .testTag(tag),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = if (isFocused) FontWeight.Bold else FontWeight.SemiBold,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isFocused) {
                    Text(
                        text = "OK: Reset",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricBlue.copy(alpha = 0.85f),
                        modifier = Modifier
                            .padding(end = 10.dp)
                            .clickable { onValueChange(defaultValue) },
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isFocused) ElectricBlue.copy(alpha = 0.18f) else DeepSurface)
                        .border(
                            1.dp,
                            if (isFocused) ElectricBlue else SubtleBorder,
                            RoundedCornerShape(8.dp),
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = valueFormatter(clamped),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isFocused) ElectricBlue else TextPrimary,
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Interactive Canvas track supporting smooth touch drag + tap + high-visibility TV focus
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
                .pointerInput(minValue, maxValue, step) {
                    detectTapGestures { offset ->
                        val f = (offset.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                        val raw = minValue + f * (maxValue - minValue)
                        onValueChange(snapToStep(raw, step, minValue))
                    }
                }
                .pointerInput(minValue, maxValue, step) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val f = (change.position.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                        val raw = minValue + f * (maxValue - minValue)
                        onValueChange(snapToStep(raw, step, minValue))
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val trackH = 8.dp.toPx()
                val cy = size.height / 2f
                val radius = CornerRadius(trackH / 2f, trackH / 2f)

                // Background rail
                drawRoundRect(
                    color = ObsidianBlack,
                    topLeft = Offset(0f, cy - trackH / 2f),
                    size = Size(size.width, trackH),
                    cornerRadius = radius,
                )

                val thumbX = fraction * size.width
                val activeBrush = Brush.horizontalGradient(
                    colors = listOf(ElectricBlue, NeonViolet, DeepPurple),
                )

                if (isBipolar) {
                    val zeroFrac = ((0f - minValue) / (maxValue - minValue)).coerceIn(0f, 1f)
                    val zeroX = zeroFrac * size.width
                    val startX = minOf(zeroX, thumbX)
                    val spanW = kotlin.math.abs(thumbX - zeroX)
                    if (spanW > 1f) {
                        drawRoundRect(
                            brush = activeBrush,
                            topLeft = Offset(startX, cy - trackH / 2f),
                            size = Size(spanW, trackH),
                            cornerRadius = radius,
                        )
                    }
                    // Center zero tick mark
                    drawLine(
                        color = TextMuted,
                        start = Offset(zeroX, cy - 9.dp.toPx()),
                        end = Offset(zeroX, cy + 9.dp.toPx()),
                        strokeWidth = 2.dp.toPx(),
                    )
                } else {
                    if (thumbX > 1f) {
                        drawRoundRect(
                            brush = activeBrush,
                            topLeft = Offset(0f, cy - trackH / 2f),
                            size = Size(thumbX, trackH),
                            cornerRadius = radius,
                        )
                    }
                }

                // Thumb glow + core
                val thumbRadius = if (isFocused) 11.dp.toPx() else 8.5.dp.toPx()
                if (isFocused) {
                    drawCircle(
                        color = ElectricBlue.copy(alpha = 0.32f),
                        radius = thumbRadius + 5.dp.toPx(),
                        center = Offset(thumbX, cy),
                    )
                }
                drawCircle(
                    color = if (isFocused) ElectricBlue else TextPrimary,
                    radius = thumbRadius,
                    center = Offset(thumbX, cy),
                )
                drawCircle(
                    color = ObsidianBlack,
                    radius = thumbRadius * 0.42f,
                    center = Offset(thumbX, cy),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = minLabel,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
            Text(
                text = "Default: ${valueFormatter(defaultValue)}",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
            Text(
                text = maxLabel,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
        }
    }
}

private fun snapToStep(value: Float, step: Float, minValue: Float): Float {
    val steps = ((value - minValue) / step).roundToInt()
    val snapped = minValue + steps * step
    return ((snapped * 100f).roundToInt() / 100f)
}
