package com.example.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.LocalControllerColors

/**
 * Large circular dual-zone glow pad for Forward/Reverse (left thumb).
 * Uses low-level pointer tracking so simultaneous multi-touch with the
 * right steering pad works smoothly without gesture conflicts.
 */
@Composable
fun ThrottleGlowPad(
    size: Dp,
    forwardPressed: Boolean,
    backwardPressed: Boolean,
    hapticsEnabled: Boolean,
    onForwardChanged: (Boolean) -> Unit,
    onBackwardChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalControllerColors.current
    val view = LocalView.current
    val currentHaptics by rememberUpdatedState(hapticsEnabled)
    val currentOnForward by rememberUpdatedState(onForwardChanged)
    val currentOnBackward by rememberUpdatedState(onBackwardChanged)
    val fwdDesc = stringResource(R.string.cd_drive_forward)
    val revDesc = stringResource(R.string.cd_drive_reverse)

    val topGlow by animateFloatAsState(
        targetValue = if (forwardPressed) 1f else 0f,
        animationSpec = spring(stiffness = 650f, dampingRatio = 0.8f),
        label = "throttle_top_glow",
    )
    val bottomGlow by animateFloatAsState(
        targetValue = if (backwardPressed) 1f else 0f,
        animationSpec = spring(stiffness = 650f, dampingRatio = 0.8f),
        label = "throttle_bottom_glow",
    )

    Box(
        modifier = modifier
            .size(size)
            .testTag("throttle_glow_pad")
            .semantics { contentDescription = "$fwdDesc / $revDesc" }
            .pointerInput(Unit) {
                var prevFwd = false
                var prevBack = false
                awaitEachGesture {
                    while (true) {
                        val event = awaitPointerEvent()
                        val h = this.size.height.toFloat()
                        val deadBand = h * 0.04f
                        val center = h / 2f
                        var wantFwd = false
                        var wantBack = false

                        event.changes.forEach { change ->
                            if (change.pressed) {
                                if (change.position.y < center - deadBand) {
                                    wantFwd = true
                                } else if (change.position.y > center + deadBand) {
                                    wantBack = true
                                }
                                change.consume()
                            }
                        }

                        if (wantFwd != prevFwd) {
                            if (wantFwd && currentHaptics) {
                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            }
                            prevFwd = wantFwd
                            currentOnForward(wantFwd)
                        }
                        if (wantBack != prevBack) {
                            if (wantBack && currentHaptics) {
                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            }
                            prevBack = wantBack
                            currentOnBackward(wantBack)
                        }

                        if (event.changes.none { it.pressed }) {
                            if (prevFwd) {
                                prevFwd = false
                                currentOnForward(false)
                            }
                            if (prevBack) {
                                prevBack = false
                                currentOnBackward(false)
                            }
                            break
                        }
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = this.size.minDimension / 2f
            val center = Offset(this.size.width / 2f, this.size.height / 2f)

            // Signature emerald outer glow halo ring fading inward to obsidian void
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to accent.padInnerCore,
                        0.56f to accent.padInnerCore,
                        0.76f to accent.padGlowOuter.copy(alpha = if (accent.isDark) 0.36f else 0.28f),
                        0.92f to accent.padGlowOuter.copy(alpha = if (accent.isDark) 0.85f else 0.65f),
                        1.0f to accent.padGlowOuter.copy(alpha = if (accent.isDark) 0.96f else 0.78f),
                    ),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )

            // Pressed active top half illumination
            if (topGlow > 0.01f) {
                drawArc(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accent.padGlowActive.copy(alpha = 0.58f * topGlow),
                            accent.padGlowActive.copy(alpha = 0.14f * topGlow),
                            Color.Transparent,
                        ),
                        center = Offset(center.x, center.y - radius * 0.44f),
                        radius = radius * 0.75f,
                    ),
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2f, radius * 2f),
                )
            }

            // Pressed active bottom half illumination
            if (bottomGlow > 0.01f) {
                drawArc(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accent.padGlowActive.copy(alpha = 0.58f * bottomGlow),
                            accent.padGlowActive.copy(alpha = 0.14f * bottomGlow),
                            Color.Transparent,
                        ),
                        center = Offset(center.x, center.y + radius * 0.44f),
                        radius = radius * 0.75f,
                    ),
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2f, radius * 2f),
                )
            }

            // Subtle bright rim arc matching active zone
            if (topGlow > 0.02f) {
                drawArc(
                    color = accent.padGlowActive.copy(alpha = 0.85f * topGlow),
                    startAngle = 190f,
                    sweepAngle = 160f,
                    useCenter = false,
                    topLeft = Offset(center.x - radius + 3.dp.toPx(), center.y - radius + 3.dp.toPx()),
                    size = Size((radius - 3.dp.toPx()) * 2f, (radius - 3.dp.toPx()) * 2f),
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
                )
            }
            if (bottomGlow > 0.02f) {
                drawArc(
                    color = accent.padGlowActive.copy(alpha = 0.85f * bottomGlow),
                    startAngle = 10f,
                    sweepAngle = 160f,
                    useCenter = false,
                    topLeft = Offset(center.x - radius + 3.dp.toPx(), center.y - radius + 3.dp.toPx()),
                    size = Size((radius - 3.dp.toPx()) * 2f, (radius - 3.dp.toPx()) * 2f),
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            // Horizontal tapered divider line
            val divHalfW = radius * 0.76f
            drawLine(
                brush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Transparent,
                        0.28f to accent.padDivider.copy(alpha = 0.45f),
                        0.5f to accent.padDivider.copy(alpha = 0.9f),
                        0.72f to accent.padDivider.copy(alpha = 0.45f),
                        1.0f to Color.Transparent,
                    ),
                    startX = center.x - divHalfW,
                    endX = center.x + divHalfW,
                ),
                start = Offset(center.x - divHalfW, center.y),
                end = Offset(center.x + divHalfW, center.y),
                strokeWidth = 1.4.dp.toPx(),
            )

            // Up & Down bold chevrons
            val chevHalfW = radius * 0.19f
            val chevH = radius * 0.16f
            val chevStroke = Stroke(
                width = (radius * 0.075f).coerceIn(5.dp.toPx(), 9.dp.toPx()),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            )

            val upCenterY = center.y - radius * 0.42f - (topGlow * 3.dp.toPx())
            val upColor = if (forwardPressed) accent.padGlowActive else if (accent.isDark) Color(0xFFF5FAF8) else Color(0xFF0A2E27)
            val upPath = Path().apply {
                moveTo(center.x - chevHalfW, upCenterY + chevH * 0.55f)
                lineTo(center.x, upCenterY - chevH * 0.55f)
                lineTo(center.x + chevHalfW, upCenterY + chevH * 0.55f)
            }
            drawPath(upPath, color = upColor, style = chevStroke)

            val downCenterY = center.y + radius * 0.42f + (bottomGlow * 3.dp.toPx())
            val downColor = if (backwardPressed) accent.padGlowActive else if (accent.isDark) Color(0xFFF5FAF8) else Color(0xFF0A2E27)
            val downPath = Path().apply {
                moveTo(center.x - chevHalfW, downCenterY - chevH * 0.55f)
                lineTo(center.x, downCenterY + chevH * 0.55f)
                lineTo(center.x + chevHalfW, downCenterY - chevH * 0.55f)
            }
            drawPath(downPath, color = downColor, style = chevStroke)
        }
    }
}

/**
 * Large circular dual-zone glow pad for Left/Right Steering (right thumb).
 * Displays a live emerald tilt gauge arc when gyro steering is active.
 */
@Composable
fun SteeringGlowPad(
    size: Dp,
    leftPressed: Boolean,
    rightPressed: Boolean,
    gyroEnabled: Boolean,
    tiltAngleDeg: Float,
    hapticsEnabled: Boolean,
    onLeftChanged: (Boolean) -> Unit,
    onRightChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalControllerColors.current
    val view = LocalView.current
    val currentHaptics by rememberUpdatedState(hapticsEnabled)
    val currentOnLeft by rememberUpdatedState(onLeftChanged)
    val currentOnRight by rememberUpdatedState(onRightChanged)
    val leftDesc = stringResource(R.string.cd_steer_left)
    val rightDesc = stringResource(R.string.cd_steer_right)

    val leftGlow by animateFloatAsState(
        targetValue = if (leftPressed) 1f else 0f,
        animationSpec = spring(stiffness = 650f, dampingRatio = 0.8f),
        label = "steer_left_glow",
    )
    val rightGlow by animateFloatAsState(
        targetValue = if (rightPressed) 1f else 0f,
        animationSpec = spring(stiffness = 650f, dampingRatio = 0.8f),
        label = "steer_right_glow",
    )

    Box(
        modifier = modifier
            .size(size)
            .testTag("steering_glow_pad")
            .semantics { contentDescription = "$leftDesc / $rightDesc" }
            .pointerInput(Unit) {
                var prevLeft = false
                var prevRight = false
                awaitEachGesture {
                    while (true) {
                        val event = awaitPointerEvent()
                        val w = this.size.width.toFloat()
                        val deadBand = w * 0.04f
                        val center = w / 2f
                        var wantLeft = false
                        var wantRight = false

                        event.changes.forEach { change ->
                            if (change.pressed) {
                                if (change.position.x < center - deadBand) {
                                    wantLeft = true
                                } else if (change.position.x > center + deadBand) {
                                    wantRight = true
                                }
                                change.consume()
                            }
                        }

                        if (wantLeft != prevLeft) {
                            if (wantLeft && currentHaptics) {
                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            }
                            prevLeft = wantLeft
                            currentOnLeft(wantLeft)
                        }
                        if (wantRight != prevRight) {
                            if (wantRight && currentHaptics) {
                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            }
                            prevRight = wantRight
                            currentOnRight(wantRight)
                        }

                        if (event.changes.none { it.pressed }) {
                            if (prevLeft) {
                                prevLeft = false
                                currentOnLeft(false)
                            }
                            if (prevRight) {
                                prevRight = false
                                currentOnRight(false)
                            }
                            break
                        }
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = this.size.minDimension / 2f
            val center = Offset(this.size.width / 2f, this.size.height / 2f)

            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to accent.padInnerCore,
                        0.56f to accent.padInnerCore,
                        0.76f to accent.padGlowOuter.copy(alpha = if (accent.isDark) 0.36f else 0.28f),
                        0.92f to accent.padGlowOuter.copy(alpha = if (accent.isDark) 0.85f else 0.65f),
                        1.0f to accent.padGlowOuter.copy(alpha = if (accent.isDark) 0.96f else 0.78f),
                    ),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )

            // Active left illumination
            if (leftGlow > 0.01f) {
                drawArc(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accent.padGlowActive.copy(alpha = 0.58f * leftGlow),
                            accent.padGlowActive.copy(alpha = 0.14f * leftGlow),
                            Color.Transparent,
                        ),
                        center = Offset(center.x - radius * 0.44f, center.y),
                        radius = radius * 0.75f,
                    ),
                    startAngle = 90f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2f, radius * 2f),
                )
            }

            // Active right illumination
            if (rightGlow > 0.01f) {
                drawArc(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accent.padGlowActive.copy(alpha = 0.58f * rightGlow),
                            accent.padGlowActive.copy(alpha = 0.14f * rightGlow),
                            Color.Transparent,
                        ),
                        center = Offset(center.x + radius * 0.44f, center.y),
                        radius = radius * 0.75f,
                    ),
                    startAngle = 270f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2f, radius * 2f),
                )
            }

            // Rim highlights
            if (leftGlow > 0.02f) {
                drawArc(
                    color = accent.padGlowActive.copy(alpha = 0.85f * leftGlow),
                    startAngle = 100f,
                    sweepAngle = 160f,
                    useCenter = false,
                    topLeft = Offset(center.x - radius + 3.dp.toPx(), center.y - radius + 3.dp.toPx()),
                    size = Size((radius - 3.dp.toPx()) * 2f, (radius - 3.dp.toPx()) * 2f),
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
                )
            }
            if (rightGlow > 0.02f) {
                drawArc(
                    color = accent.padGlowActive.copy(alpha = 0.85f * rightGlow),
                    startAngle = 280f,
                    sweepAngle = 160f,
                    useCenter = false,
                    topLeft = Offset(center.x - radius + 3.dp.toPx(), center.y - radius + 3.dp.toPx()),
                    size = Size((radius - 3.dp.toPx()) * 2f, (radius - 3.dp.toPx()) * 2f),
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            // Live gyro tilt gauge arc on top rim when enabled
            if (gyroEnabled) {
                val clampedAngle = tiltAngleDeg.coerceIn(-40f, 40f)
                val sweep = (clampedAngle / 40f) * 58f
                drawArc(
                    color = accent.padGlowActive.copy(alpha = 0.9f),
                    startAngle = 270f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(center.x - radius + 6.dp.toPx(), center.y - radius + 6.dp.toPx()),
                    size = Size((radius - 6.dp.toPx()) * 2f, (radius - 6.dp.toPx()) * 2f),
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            // Vertical tapered divider line
            val divHalfH = radius * 0.76f
            drawLine(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Transparent,
                        0.28f to accent.padDivider.copy(alpha = 0.45f),
                        0.5f to accent.padDivider.copy(alpha = 0.9f),
                        0.72f to accent.padDivider.copy(alpha = 0.45f),
                        1.0f to Color.Transparent,
                    ),
                    startY = center.y - divHalfH,
                    endY = center.y + divHalfH,
                ),
                start = Offset(center.x, center.y - divHalfH),
                end = Offset(center.x, center.y + divHalfH),
                strokeWidth = 1.4.dp.toPx(),
            )

            // Left & Right bold chevrons
            val chevHalfH = radius * 0.19f
            val chevW = radius * 0.16f
            val chevStroke = Stroke(
                width = (radius * 0.075f).coerceIn(5.dp.toPx(), 9.dp.toPx()),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            )

            val leftCenterX = center.x - radius * 0.42f - (leftGlow * 3.dp.toPx())
            val leftColor = if (leftPressed) accent.padGlowActive else if (accent.isDark) Color(0xFFF5FAF8) else Color(0xFF0A2E27)
            val leftPath = Path().apply {
                moveTo(leftCenterX + chevW * 0.55f, center.y - chevHalfH)
                lineTo(leftCenterX - chevW * 0.55f, center.y)
                lineTo(leftCenterX + chevW * 0.55f, center.y + chevHalfH)
            }
            drawPath(leftPath, color = leftColor, style = chevStroke)

            val rightCenterX = center.x + radius * 0.42f + (rightGlow * 3.dp.toPx())
            val rightColor = if (rightPressed) accent.padGlowActive else if (accent.isDark) Color(0xFFF5FAF8) else Color(0xFF0A2E27)
            val rightPath = Path().apply {
                moveTo(rightCenterX - chevW * 0.55f, center.y - chevHalfH)
                lineTo(rightCenterX + chevW * 0.55f, center.y)
                lineTo(rightCenterX - chevW * 0.55f, center.y + chevHalfH)
            }
            drawPath(rightPath, color = rightColor, style = chevStroke)
        }
    }
}
