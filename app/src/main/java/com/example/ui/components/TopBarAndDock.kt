package com.example.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.PowerOff
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Icon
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ConnectionStatus
import com.example.model.DriveCommand
import com.example.ui.theme.LocalControllerColors

/**
 * Top-left utility cluster matching reference Screenshot 3:
 * Rear Beam, Headlight, P (Park), Hazard Triangle, and live Command Badge (⇄ S).
 */
@Composable
fun TopLeftControlCluster(
    rearLightOn: Boolean,
    headlightsOn: Boolean,
    parkingBrakeOn: Boolean,
    hazardOn: Boolean,
    hazardBlinkVisible: Boolean,
    activeCommand: DriveCommand,
    lastSentToken: String,
    hapticsEnabled: Boolean,
    onRearLightClick: () -> Unit,
    onHeadlightsClick: () -> Unit,
    onParkClick: () -> Unit,
    onHazardClick: () -> Unit,
    onCommandBadgeClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val accent = LocalControllerColors.current

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HudCircleButton(
            active = rearLightOn,
            hapticsEnabled = hapticsEnabled,
            contentDescription = stringResource(R.string.cd_rear_light),
            testTag = "rear_light_button",
            onClick = onRearLightClick,
        ) { tint ->
            Icon(
                imageVector = Icons.Rounded.WbTwilight,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(21.dp),
            )
        }

        HudCircleButton(
            active = headlightsOn,
            hapticsEnabled = hapticsEnabled,
            contentDescription = stringResource(R.string.cd_headlights),
            testTag = "headlights_button",
            onClick = onHeadlightsClick,
        ) { tint ->
            Icon(
                imageVector = Icons.Rounded.Highlight,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(21.dp),
            )
        }

        HudCircleButton(
            active = parkingBrakeOn,
            activeColor = accent.danger,
            hapticsEnabled = hapticsEnabled,
            contentDescription = stringResource(R.string.cd_parking_brake),
            testTag = "parking_brake_button",
            onClick = onParkClick,
        ) { tint ->
            Text(
                text = "P",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                ),
                color = tint,
            )
        }

        HudCircleButton(
            active = hazardOn && hazardBlinkVisible,
            activeColor = accent.warning,
            hapticsEnabled = hapticsEnabled,
            contentDescription = stringResource(R.string.cd_hazard_lights),
            testTag = "hazard_button",
            onClick = onHazardClick,
        ) { tint ->
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                tint = if (hazardOn && !hazardBlinkVisible) colors.onSurfaceVariant.copy(alpha = 0.45f) else tint,
                modifier = Modifier.size(20.dp),
            )
        }

        // Signature rounded pill badge showing ⇄ S (or active drive char F/B/L/R/G/I/H/J)
        val isMoving = activeCommand != DriveCommand.STOP
        val cmdColor = if (isMoving) colors.primary else accent.danger
        Surface(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .height(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onCommandBadgeClick)
                .testTag("active_command_badge"),
            shape = RoundedCornerShape(14.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, if (isMoving) colors.primary.copy(alpha = 0.65f) else accent.panelBorder),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(colors.onSurface.copy(alpha = 0.9f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = stringResource(R.string.cd_command_status),
                        tint = colors.background,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    text = lastSentToken.take(2),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                    ),
                    color = cmdColor,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Top-right cluster matching reference Screenshots 1-3:
 * Plug BT status icon with red x badge, uneven hamburger menu icon, and </> code terminal below.
 */
@Composable
fun TopRightControlCluster(
    connectionStatus: ConnectionStatus,
    hapticsEnabled: Boolean,
    onConnectionClick: () -> Unit,
    onMenuClick: () -> Unit,
    onTerminalClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val accent = LocalControllerColors.current
    val isLinked = connectionStatus == ConnectionStatus.CONNECTED
    val isSim = connectionStatus == ConnectionStatus.SIMULATED

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Plug / Connection status button with live pulse feedback
            val isConnecting = connectionStatus == ConnectionStatus.CONNECTING
            HudCircleButton(
                active = isLinked || isSim || isConnecting,
                activeColor = when {
                    isConnecting -> accent.warning
                    isSim -> accent.warning
                    else -> colors.primary
                },
                hapticsEnabled = hapticsEnabled,
                contentDescription = stringResource(R.string.cd_bt_connection),
                testTag = "bt_connection_button",
                onClick = onConnectionClick,
            ) { tint ->
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isLinked || isSim || isConnecting) Icons.Rounded.Power else Icons.Rounded.PowerOff,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(22.dp),
                    )
                    if (isLinked) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .offset(x = 5.dp, y = 3.dp)
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(colors.primary),
                        )
                    } else if (isConnecting) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .offset(x = 5.dp, y = 3.dp)
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(accent.warning),
                        )
                    } else if (!isSim) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .offset(x = 6.dp, y = 4.dp)
                                .size(13.dp)
                                .clip(CircleShape)
                                .background(accent.danger),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(9.dp),
                            )
                        }
                    }
                }
            }

            // Custom staggered 3-line Menu button (matches Screenshot 3)
            HudCircleButton(
                active = false,
                hapticsEnabled = hapticsEnabled,
                contentDescription = stringResource(R.string.cd_settings_menu),
                testTag = "settings_menu_button",
                onClick = onMenuClick,
            ) { tint ->
                Canvas(modifier = Modifier.size(18.dp)) {
                    val strokeW = 2.2.dp.toPx()
                    drawLine(
                        color = tint,
                        start = Offset(0f, size.height * 0.22f),
                        end = Offset(size.width * 0.62f, size.height * 0.22f),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = tint,
                        start = Offset(0f, size.height * 0.50f),
                        end = Offset(size.width * 0.96f, size.height * 0.50f),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = tint,
                        start = Offset(size.width * 0.26f, size.height * 0.78f),
                        end = Offset(size.width * 0.78f, size.height * 0.78f),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }

        // </> Code Terminal button directly beneath Menu button
        HudCircleButton(
            active = false,
            hapticsEnabled = hapticsEnabled,
            contentDescription = stringResource(R.string.cd_command_terminal),
            testTag = "command_terminal_button",
            onClick = onTerminalClick,
        ) { tint ->
            Icon(
                imageVector = Icons.Rounded.Code,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(21.dp),
            )
        }
    }
}

/**
 * Collapsible F1–F4 bottom dock matching Screenshot 3 (expanded) and Screenshots 1–2 (collapsed tab).
 */
@Composable
fun FunctionKeyDock(
    expanded: Boolean,
    f1On: Boolean,
    f2On: Boolean,
    f3On: Boolean,
    f4On: Boolean,
    hapticsEnabled: Boolean,
    onToggleExpand: () -> Unit,
    onFunctionToggle: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val accent = LocalControllerColors.current
    val view = LocalView.current

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Handle tab above the F1–F4 bar
        Surface(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomStart = 6.dp, bottomEnd = 6.dp))
                .clickable {
                    if (hapticsEnabled) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    onToggleExpand()
                }
                .testTag("function_dock_toggle"),
            shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomStart = 6.dp, bottomEnd = 6.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, accent.panelBorder),
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                    contentDescription = stringResource(R.string.cd_toggle_dock),
                    tint = colors.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(spring(stiffness = 460f, dampingRatio = 0.85f)) + fadeIn(),
            exit = shrinkVertically(spring(stiffness = 460f, dampingRatio = 0.85f)) + fadeOut(),
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, accent.panelBorder),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val items = listOf(1 to f1On, 2 to f2On, 3 to f3On, 4 to f4On)
                    items.forEach { (idx, active) ->
                        val bg by animateColorAsState(
                            if (active) colors.primary.copy(alpha = 0.22f) else Color.Transparent,
                            label = "f${idx}_bg",
                        )
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .background(bg)
                                .border(
                                    width = if (active) 1.dp else 0.dp,
                                    color = if (active) colors.primary else Color.Transparent,
                                    shape = RoundedCornerShape(12.dp),
                                )
                                .clickable {
                                    if (hapticsEnabled) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                    onFunctionToggle(idx)
                                }
                                .testTag("function_key_f$idx")
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "F$idx",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                ),
                                color = if (active) colors.primary else colors.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AuxiliaryActionButton(
    iconType: String,
    active: Boolean,
    hapticsEnabled: Boolean,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalControllerColors.current
    val icon = when (iconType) {
        "drift" -> Icons.Rounded.Speed
        "horn" -> Icons.Rounded.Campaign
        else -> Icons.Rounded.ScreenRotation
    }
    HudCircleButton(
        active = active,
        activeColor = if (iconType == "drift") accent.warning else MaterialTheme.colorScheme.primary,
        hapticsEnabled = hapticsEnabled,
        contentDescription = contentDescription,
        testTag = testTag,
        visualSize = 46.dp,
        onClick = onClick,
        modifier = modifier,
    ) { tint ->
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
    }
}

/**
 * Momentary hold-to-honk Horn button.
 */
@Composable
fun MomentaryHornButton(
    pressed: Boolean,
    hapticsEnabled: Boolean,
    onPressedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val accent = LocalControllerColors.current
    val view = LocalView.current
    val desc = stringResource(R.string.cd_horn)
    val currentHaptics by rememberUpdatedState(hapticsEnabled)
    val currentOnChange by rememberUpdatedState(onPressedChange)

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(48.dp)
            .testTag("horn_button")
            .semantics { contentDescription = desc }
            .pointerInput(Unit) {
                awaitEachGesture {
                    while (true) {
                        val event = awaitPointerEvent()
                        val anyDown = event.changes.any { it.pressed }
                        event.changes.forEach { it.consume() }
                        if (anyDown) {
                            if (currentHaptics) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            currentOnChange(true)
                        } else {
                            currentOnChange(false)
                            break
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(if (pressed) colors.primary.copy(alpha = 0.25f) else colors.surface)
                .border(
                    width = 1.dp,
                    color = if (pressed) colors.primary else accent.panelBorder,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Campaign,
                contentDescription = null,
                tint = if (pressed) colors.primary else colors.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/**
 * Reusable 48.dp accessible circular HUD button matching Screenshot 3 styling.
 */
@Composable
fun HudCircleButton(
    active: Boolean,
    hapticsEnabled: Boolean,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    visualSize: Dp = 44.dp,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    content: @Composable (tint: Color) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val accent = LocalControllerColors.current
    val view = LocalView.current

    val bg by animateColorAsState(
        targetValue = if (active) activeColor.copy(alpha = 0.20f) else colors.surface,
        animationSpec = spring(stiffness = 600f),
        label = "hud_btn_bg",
    )
    val border by animateColorAsState(
        targetValue = if (active) activeColor else accent.panelBorder,
        animationSpec = spring(stiffness = 600f),
        label = "hud_btn_border",
    )
    val tint = if (active) activeColor else colors.onSurface

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable {
                if (hapticsEnabled) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onClick()
            }
            .testTag(testTag)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(visualSize)
                .clip(CircleShape)
                .background(bg)
                .border(1.dp, border, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            content(tint)
        }
    }
}
