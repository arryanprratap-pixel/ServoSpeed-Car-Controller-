package com.example.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ControllerMode
import com.example.model.SpeedScaleMode
import com.example.ui.UiStrings
import com.example.ui.theme.LocalControllerColors
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Dual-mode Motor Speed Controller (0-255 PWM & 0-10 Scale) featuring a smooth
 * scrollable/draggable ruler dial, emerald glow bar, quick -/+ nudges, and
 * differential L/R motor PWM preview in Advanced mode.
 */
@Composable
fun SpeedControllerPanel(
    strings: UiStrings,
    speedScaleMode: SpeedScaleMode,
    speedPwm: Int,
    speedLevel10: Int,
    controllerMode: ControllerMode,
    leftMotorPwm: Int,
    rightMotorPwm: Int,
    hapticsEnabled: Boolean,
    driftBoostOn: Boolean,
    onScaleModeChanged: (SpeedScaleMode) -> Unit,
    onPwmChanged: (Int) -> Unit,
    onLevel10Changed: (Int) -> Unit,
    onStepSpeed: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val accent = LocalControllerColors.current

    val isPwmMode = speedScaleMode == SpeedScaleMode.PWM_0_255
    val fractionTarget = if (isPwmMode) speedPwm / 255f else speedLevel10 / 10f
    val animatedFraction by animateFloatAsState(
        targetValue = fractionTarget.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 480f, dampingRatio = 0.85f),
        label = "speed_bar_fill",
    )
    val dutyPct = ((speedPwm / 255f) * 100f).roundToInt()

    Surface(
        modifier = modifier
            .widthIn(min = 176.dp, max = 320.dp)
            .testTag("speed_controller_panel"),
        shape = RoundedCornerShape(22.dp),
        color = colors.surface.copy(alpha = if (accent.isDark) 0.90f else 0.96f),
        border = BorderStroke(
            width = 1.dp,
            color = if (driftBoostOn) accent.warning.copy(alpha = 0.7f) else accent.panelBorder,
        ),
        tonalElevation = 4.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Header row: SPEED label + dual scale segmented switch (0-10 | 0-255)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = strings.speedLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                    )
                    if (driftBoostOn) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "BOOST",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = accent.warning,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(accent.warning.copy(alpha = 0.16f))
                                .padding(horizontal = 5.dp, vertical = 2.dp),
                        )
                    }
                }

                // Segmented Scale Switch matching Screenshot 2 BASIC/ADVANCED styling
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.background.copy(alpha = if (accent.isDark) 0.65f else 0.85f))
                        .border(1.dp, accent.panelBorder, RoundedCornerShape(10.dp)),
                ) {
                    ScaleChip(
                        label = strings.scale10Label,
                        selected = !isPwmMode,
                        testTag = "speed_mode_0_10_chip",
                        onClick = { onScaleModeChanged(SpeedScaleMode.SCALE_0_10) },
                    )
                    ScaleChip(
                        label = strings.pwmLabel,
                        selected = isPwmMode,
                        testTag = "speed_mode_0_255_chip",
                        onClick = { onScaleModeChanged(SpeedScaleMode.PWM_0_255) },
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            // Primary numeric readout + -/+ buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(
                    onClick = { onStepSpeed(if (isPwmMode) -5 else -1) },
                    modifier = Modifier.testTag("speed_decrease_button"),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceVariant)
                            .border(1.dp, accent.panelBorder, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = stringResource(R.string.cd_speed_decrease),
                            tint = colors.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = if (isPwmMode) "$speedPwm" else "$speedLevel10",
                            style = MaterialTheme.typography.displaySmall.copy(fontSize = 30.sp),
                            color = colors.primary,
                            maxLines = 1,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isPwmMode) "/255" else "/10",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 5.dp),
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = if (isPwmMode) {
                            "Lv $speedLevel10/10  •  $dutyPct% PWM"
                        } else {
                            "$speedPwm PWM  •  $dutyPct%"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(
                    onClick = { onStepSpeed(if (isPwmMode) 5 else 1) },
                    modifier = Modifier.testTag("speed_increase_button"),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceVariant)
                            .border(1.dp, accent.panelBorder, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.cd_speed_increase),
                            tint = colors.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            // Smooth scrollable / draggable emerald speed ruler bar
            ScrollableSpeedScrubber(
                isPwmMode = isPwmMode,
                value = if (isPwmMode) speedPwm else speedLevel10,
                maxValue = if (isPwmMode) 255 else 10,
                fillFraction = animatedFraction,
                hapticsEnabled = hapticsEnabled,
                onValueChange = { nextVal ->
                    if (isPwmMode) onPwmChanged(nextVal) else onLevel10Changed(nextVal)
                },
            )

            // Quick scale labels under the ruler
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val markers = if (isPwmMode) listOf("0", "64", "128", "192", "255") else listOf("0", "2", "5", "8", "10")
                markers.forEach { m ->
                    Text(
                        text = m,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant.copy(alpha = 0.72f),
                        maxLines = 1,
                    )
                }
            }

            // Extra telemetry visible when Mode = ADVANCED
            AnimatedVisibility(visible = controllerMode == ControllerMode.ADVANCED) {
                Column(modifier = Modifier.padding(top = 6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MotorPwmBar(
                            label = strings.leftMotor,
                            pwm = leftMotorPwm,
                            modifier = Modifier.weight(1f),
                        )
                        MotorPwmBar(
                            label = strings.rightMotor,
                            pwm = rightMotorPwm,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScaleChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) colors.primary.copy(alpha = 0.22f) else Color.Transparent)
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) colors.primary else Color.Transparent,
                shape = RoundedCornerShape(9.dp),
            )
            .clickable(onClick = onClick)
            .testTag(testTag)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = if (selected) colors.primary else colors.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun ScrollableSpeedScrubber(
    isPwmMode: Boolean,
    value: Int,
    maxValue: Int,
    fillFraction: Float,
    hapticsEnabled: Boolean,
    onValueChange: (Int) -> Unit,
) {
    val accent = LocalControllerColors.current
    val primary = MaterialTheme.colorScheme.primary
    val trackBg = MaterialTheme.colorScheme.outlineVariant
    val view = LocalView.current

    val currentValue by rememberUpdatedState(value)
    val currentMax by rememberUpdatedState(maxValue)
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentHaptics by rememberUpdatedState(hapticsEnabled)

    val scrubberDesc = if (isPwmMode) {
        "Motor speed PWM $value of 255"
    } else {
        "Motor speed level $value of 10"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("speed_scrubber_track")
            .semantics { contentDescription = scrubberDesc }
            .pointerInput(isPwmMode) {
                detectTapGestures { offset ->
                    val usable = (size.width - 20.dp.toPx()).coerceAtLeast(1f)
                    val ratio = ((offset.x - 10.dp.toPx()) / usable).coerceIn(0f, 1f)
                    val next = (ratio * currentMax).roundToInt()
                    if (next != currentValue && currentHaptics) {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                    currentOnChange(next)
                }
            }
            .pointerInput(isPwmMode) {
                var accum = 0f
                var startVal = 0
                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        val usable = (size.width - 20.dp.toPx()).coerceAtLeast(1f)
                        val ratio = ((startOffset.x - 10.dp.toPx()) / usable).coerceIn(0f, 1f)
                        startVal = (ratio * currentMax).roundToInt()
                        accum = 0f
                        currentOnChange(startVal)
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        accum += dragAmount
                        val usable = (size.width - 20.dp.toPx()).coerceAtLeast(1f)
                        val deltaVal = (accum / usable) * currentMax
                        val next = (startVal + deltaVal).roundToInt().coerceIn(0, currentMax)
                        if (next != currentValue) {
                            if (currentHaptics && (currentMax <= 10 || next % 16 == 0)) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                            currentOnChange(next)
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val padX = 10.dp.toPx()
            val trackW = (size.width - padX * 2f).coerceAtLeast(1f)
            val trackY = size.height * 0.56f
            val trackH = 10.dp.toPx()

            // Background rounded track
            drawRoundRect(
                color = trackBg.copy(alpha = 0.65f),
                topLeft = Offset(padX, trackY - trackH / 2f),
                size = Size(trackW, trackH),
                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
            )

            // Precision ruler ticks above track
            val tickCount = if (isPwmMode) 24 else 10
            for (i in 0..tickCount) {
                val tx = padX + (i.toFloat() / tickCount) * trackW
                val isMajor = if (isPwmMode) i % 6 == 0 else i % 2 == 0
                val tickH = if (isMajor) 10.dp.toPx() else 6.dp.toPx()
                val lit = (i.toFloat() / tickCount) <= fillFraction + 0.005f
                drawLine(
                    color = if (lit) primary else accent.panelBorder.copy(alpha = 0.9f),
                    start = Offset(tx, trackY - trackH / 2f - 4.dp.toPx()),
                    end = Offset(tx, trackY - trackH / 2f - 4.dp.toPx() - tickH),
                    strokeWidth = if (isMajor) 2.2.dp.toPx() else 1.2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            // Active glowing emerald fill
            val fillW = (trackW * fillFraction).coerceAtLeast(0f)
            if (fillW > 1f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(primary.copy(alpha = 0.55f), primary),
                        startX = padX,
                        endX = padX + fillW,
                    ),
                    topLeft = Offset(padX, trackY - trackH / 2f),
                    size = Size(fillW, trackH),
                    cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
                )
            }

            // Luminous scrubber thumb
            val thumbX = padX + fillW
            drawCircle(
                color = primary.copy(alpha = 0.28f),
                radius = 15.dp.toPx(),
                center = Offset(thumbX, trackY),
            )
            drawCircle(
                color = primary,
                radius = 9.dp.toPx(),
                center = Offset(thumbX, trackY),
            )
            drawCircle(
                color = Color.White,
                radius = 4.dp.toPx(),
                center = Offset(thumbX, trackY),
            )
        }
    }
}

@Composable
private fun MotorPwmBar(
    label: String,
    pwm: Int,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val accent = LocalControllerColors.current
    val frac = (abs(pwm) / 255f).coerceIn(0f, 1f)
    val barColor = if (pwm < 0) accent.warning else colors.primary

    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
            Text(
                text = if (pwm < 0) "$pwm" else "$pwm",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = barColor,
            )
        }
        Spacer(Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(colors.outlineVariant.copy(alpha = 0.6f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(frac)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(barColor),
            )
        }
    }
}
