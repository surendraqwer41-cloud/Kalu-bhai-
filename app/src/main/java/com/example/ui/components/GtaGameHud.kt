package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.North
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.SportsMma
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.MissionDefinition
import com.example.model.MissionStatus
import com.example.model.NpcEntityState
import com.example.model.NpcRole
import com.example.model.RadioStation
import com.example.model.VehicleState
import com.example.model.WorldPlayerState
import com.example.model.WorldTelemetry
import com.example.ui.theme.EngineBg
import com.example.ui.theme.EngineBlue
import com.example.ui.theme.EngineBorder
import com.example.ui.theme.EngineSurface
import com.example.ui.theme.EngineTextMuted
import com.example.ui.theme.EngineTextPrimary
import com.example.ui.theme.EngineTextSecondary
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
fun GtaGameHud(
    modifier: Modifier = Modifier,
    fps: Int,
    player: WorldPlayerState,
    telemetry: WorldTelemetry,
    vehicles: List<VehicleState>,
    npcs: List<NpcEntityState>,
    missions: List<MissionDefinition>,
    activeMission: MissionDefinition?,
    onJoystickMove: (Float, Float) -> Unit,
    onJump: () -> Unit,
    onToggleRun: (Boolean) -> Unit,
    onPunch: () -> Unit,
    onDriveToggle: () -> Unit,
    onHorn: () -> Unit,
    onCycleRadio: () -> Unit,
    onStartMission: (MissionDefinition) -> Unit,
    onExitGame: () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(10.dp)
    ) {
        // 1. TOP-LEFT: GTA Minimap Radar + Zone & LOD/Occlusion Telemetry
        Column(
            modifier = Modifier.align(Alignment.TopStart),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            MinimapRadar(
                player = player,
                vehicles = vehicles,
                npcs = npcs,
                activeMission = activeMission,
                modifier = Modifier
                    .size(width = 138.dp, height = 94.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .border(2.dp, EngineBorder, RoundedCornerShape(8.dp))
            )
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(EngineBg.copy(alpha = 0.82f))
                    .border(1.dp, EngineBorder, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = telemetry.currentZone.displayName,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = Color(telemetry.currentZone.accentHex)
                )
                Text(
                    text = "FPS $fps • ${telemetry.activeChunkCount} Chunks (${telemetry.activeLodLabel}) • Culled ${telemetry.culledChunksCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = EngineTextSecondary
                )
            }
        }

        // 2. TOP-CENTER: Active Mission Objective OR Quick 3-Mission Launcher
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (activeMission != null && activeMission.status == MissionStatus.ACTIVE) {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(EngineBg.copy(alpha = 0.86f))
                        .border(1.dp, StatusWarning, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "${activeMission.title} (${activeMission.progressCount}/${activeMission.targetCount})",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = StatusWarning,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = activeMission.description,
                        style = MaterialTheme.typography.labelSmall,
                        color = EngineTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else if (missions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(EngineBg.copy(alpha = 0.82f))
                        .border(1.dp, EngineBorder, RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Flag, null, tint = StatusWarning, modifier = Modifier.size(14.dp))
                    missions.take(3).forEachIndexed { idx, m ->
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = EngineBlue.copy(alpha = 0.25f),
                            modifier = Modifier
                                .border(1.dp, EngineBlue, RoundedCornerShape(5.dp))
                                .clickable { onStartMission(m) }
                                .testTag("hud_quick_mission_$idx")
                        ) {
                            Text(
                                text = "M${idx + 1}: ${m.title.take(12)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = EngineTextPrimary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (player.drivingVehicleId != null && player.radioStation != RadioStation.OFF) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(EngineSurface.copy(alpha = 0.88f))
                        .border(1.dp, EngineBlue, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Default.Radio, null, tint = EngineBlue, modifier = Modifier.size(13.dp))
                    Text(
                        text = "${player.radioStation.freq} ${player.radioStation.title}",
                        style = MaterialTheme.typography.labelSmall,
                        color = EngineTextPrimary
                    )
                }
            }
        }

        // 3. TOP-RIGHT: GTA Cash, Wanted Stars (1-5), Health/Armor Bars, Speed & Exit
        Column(
            modifier = Modifier.align(Alignment.TopEnd),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Wanted Stars 1-5
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(EngineBg.copy(alpha = 0.82f))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    for (star in 1..5) {
                        val active = star <= player.wantedStars
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = "Wanted Star $star",
                            tint = if (active) StatusWarning else EngineTextMuted.copy(alpha = 0.35f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // GTA Cash
                Text(
                    text = "$${String.format("%,d", player.cash)}",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = StatusSuccess,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(EngineBg.copy(alpha = 0.82f))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = EngineSurface.copy(alpha = 0.9f),
                    modifier = Modifier
                        .border(1.dp, EngineBorder, RoundedCornerShape(6.dp))
                        .clickable { onExitGame() }
                        .testTag("exit_game_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.Close, null, tint = EngineTextPrimary, modifier = Modifier.size(14.dp))
                        Text("Editor", style = MaterialTheme.typography.labelSmall, color = EngineTextPrimary)
                    }
                }
            }

            // Health & Armor Bars
            Column(
                modifier = Modifier
                    .width(168.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(EngineBg.copy(alpha = 0.82f))
                    .border(1.dp, EngineBorder, RoundedCornerShape(6.dp))
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("HP ${player.health}%", style = MaterialTheme.typography.labelSmall, color = StatusSuccess)
                    if (player.drivingVehicleId != null) {
                        Text("${telemetry.vehicleSpeedKmh} KM/H", style = MaterialTheme.typography.labelSmall, color = EngineBlue)
                    } else if (telemetry.activePoliceCount > 0) {
                        Text("COPS ${telemetry.activePoliceCount}", style = MaterialTheme.typography.labelSmall, color = StatusError)
                    }
                }
                LinearProgressIndicator(
                    progress = { (player.health / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = StatusSuccess,
                    trackColor = EngineSurface
                )
                LinearProgressIndicator(
                    progress = { (player.armor / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = EngineBlue,
                    trackColor = EngineSurface
                )
            }
        }

        // 4. BOTTOM-LEFT: Virtual Third-Person / Vehicle Steering Joystick
        VirtualJoystickPad(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 6.dp, bottom = 6.dp),
            onMove = onJoystickMove
        )

        // 5. BOTTOM-RIGHT: Run, Jump, Punch, Drive/Exit + Horn/Radio (when driving)
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 6.dp, bottom = 6.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (player.drivingVehicleId != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HudCircleActionButton(
                        icon = Icons.Default.Campaign,
                        label = "Horn",
                        accent = StatusWarning,
                        active = false,
                        testTag = "hud_horn_btn",
                        onClick = onHorn
                    )
                    HudCircleActionButton(
                        icon = Icons.Default.Radio,
                        label = "Radio",
                        accent = EngineBlue,
                        active = player.radioStation != RadioStation.OFF,
                        testTag = "hud_radio_btn",
                        onClick = onCycleRadio
                    )
                }
            } else if (player.nearbyVehicleName != null) {
                Text(
                    text = "Tap Drive: ${player.nearbyVehicleName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusWarning,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(EngineBg.copy(alpha = 0.85f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (player.drivingVehicleId == null) {
                    HudCircleActionButton(
                        icon = Icons.Default.DirectionsRun,
                        label = "Run",
                        accent = EngineBlue,
                        active = player.isRunning,
                        testTag = "hud_run_btn",
                        onClick = { onToggleRun(!player.isRunning) }
                    )
                    HudCircleActionButton(
                        icon = Icons.Default.North,
                        label = "Jump",
                        accent = StatusSuccess,
                        active = !player.isGrounded,
                        testTag = "hud_jump_btn",
                        onClick = onJump
                    )
                    HudCircleActionButton(
                        icon = Icons.Default.SportsMma,
                        label = "Punch",
                        accent = StatusError,
                        active = player.isPunching,
                        testTag = "hud_punch_btn",
                        onClick = onPunch
                    )
                }
                HudCircleActionButton(
                    icon = if (player.drivingVehicleId != null) Icons.Default.ExitToApp else Icons.Default.DirectionsCar,
                    label = if (player.drivingVehicleId != null) "Exit" else "Drive",
                    accent = if (player.drivingVehicleId != null || player.nearbyVehicleId != null) StatusWarning else EngineTextSecondary,
                    active = player.drivingVehicleId != null || player.nearbyVehicleId != null,
                    testTag = "hud_drive_btn",
                    onClick = onDriveToggle
                )
            }
        }
    }
}

@Composable
private fun VirtualJoystickPad(
    modifier: Modifier = Modifier,
    onMove: (Float, Float) -> Unit
) {
    var knobX by remember { mutableFloatStateOf(0f) }
    var knobY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .size(116.dp)
            .testTag("hud_virtual_joystick")
            .pointerInput(Unit) {
                val maxR = size.width * 0.36f
                detectDragGestures(
                    onDragStart = { offset ->
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val dx = offset.x - cx
                        val dy = offset.y - cy
                        val d = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
                        val clamped = d.coerceAtMost(maxR)
                        knobX = (dx / d) * clamped
                        knobY = (dy / d) * clamped
                        onMove((knobX / maxR).coerceIn(-1f, 1f), (-knobY / maxR).coerceIn(-1f, 1f))
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val nx = knobX + dragAmount.x
                        val ny = knobY + dragAmount.y
                        val d = sqrt(nx * nx + ny * ny).coerceAtLeast(1f)
                        val clamped = d.coerceAtMost(maxR)
                        knobX = (nx / d) * clamped
                        knobY = (ny / d) * clamped
                        onMove((knobX / maxR).coerceIn(-1f, 1f), (-knobY / maxR).coerceIn(-1f, 1f))
                    },
                    onDragEnd = {
                        knobX = 0f
                        knobY = 0f
                        onMove(0f, 0f)
                    },
                    onDragCancel = {
                        knobX = 0f
                        knobY = 0f
                        onMove(0f, 0f)
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width * 0.5f, size.height * 0.5f)
            val outerR = size.minDimension * 0.46f
            drawCircle(
                color = EngineBg.copy(alpha = 0.65f),
                radius = outerR,
                center = c
            )
            drawCircle(
                color = EngineBlue.copy(alpha = 0.55f),
                radius = outerR,
                center = c,
                style = Stroke(width = 2.5f)
            )
            drawCircle(
                color = EngineBlue.copy(alpha = 0.9f),
                radius = size.minDimension * 0.19f,
                center = Offset(c.x + knobX, c.y + knobY)
            )
        }
    }
}

@Composable
private fun HudCircleActionButton(
    icon: ImageVector,
    label: String,
    accent: Color,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(if (active) accent.copy(alpha = 0.36f) else EngineBg.copy(alpha = 0.80f))
                .border(2.dp, if (active) accent else EngineBorder, CircleShape)
                .clickable { onClick() }
                .testTag(testTag),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) accent else EngineTextPrimary,
                modifier = Modifier.size(22.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = EngineTextPrimary
        )
    }
}

@Composable
private fun MinimapRadar(
    player: WorldPlayerState,
    vehicles: List<VehicleState>,
    npcs: List<NpcEntityState>,
    activeMission: MissionDefinition?,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.background(Color(0xFF10151E))) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val scale = 0.36f // 1 meter -> 0.36 px (~380m radar span)

        // Subtle quadrant tinting around world origin relative to player
        fun toMap(wx: Float, wz: Float): Offset {
            return Offset(
                cx + (wx - player.position.x) * scale,
                cy + (wz - player.position.z) * scale
            )
        }

        val origin = toMap(0f, 0f)
        // Mansion quadrant (-X, -Z)
        drawRect(
            color = Color(0x28FFB300),
            topLeft = Offset(0f, 0f),
            size = Size(origin.x.coerceIn(0f, w), origin.y.coerceIn(0f, h))
        )
        // City quadrant (+X, -Z)
        drawRect(
            color = Color(0x281A73E8),
            topLeft = Offset(origin.x.coerceIn(0f, w), 0f),
            size = Size((w - origin.x).coerceAtLeast(0f), origin.y.coerceIn(0f, h))
        )

        // Major arterial roads along x=0 and z=0
        if (origin.x in 0f..w) {
            drawLine(Color(0xFF4B5563), Offset(origin.x, 0f), Offset(origin.x, h), strokeWidth = 4f)
        }
        if (origin.y in 0f..h) {
            drawLine(Color(0xFF4B5563), Offset(0f, origin.y), Offset(w, origin.y), strokeWidth = 4f)
        }

        // Vehicles (Sports/SUV blue/red, Police flashing, Target gold)
        vehicles.forEach { v ->
            val p = toMap(v.position.x, v.position.z)
            if (p.x in 2f..(w - 2f) && p.y in 2f..(h - 2f)) {
                val c = when {
                    v.isPoliceCar -> Color(0xFFEF4444)
                    v.isMissionTarget -> Color(0xFFFFD54F)
                    else -> Color(0xFF60A5FA)
                }
                drawCircle(c, radius = if (v.isPoliceCar) 4.2f else 3.2f, center = p)
            }
        }

        // Active Enemies & Mission Checkpoints
        npcs.filter { !it.isDefeated && (it.role == NpcRole.ENEMY || it.role == NpcRole.POLICE) }.forEach { n ->
            val p = toMap(n.position.x, n.position.z)
            if (p.x in 2f..(w - 2f) && p.y in 2f..(h - 2f)) {
                drawCircle(Color(0xFFF87171), radius = 2.8f, center = p)
            }
        }

        activeMission?.checkpoints?.filter { !it.isDone }?.forEach { cp ->
            val p = toMap(cp.position.x, cp.position.z)
            val clamped = Offset(p.x.coerceIn(6f, w - 6f), p.y.coerceIn(6f, h - 6f))
            drawCircle(Color(0xFFFFCA28), radius = 5.2f, center = clamped)
            drawCircle(Color.Black, radius = 2f, center = clamped)
        }

        // Kalu Bhai directional triangle at radar center
        val rad = Math.toRadians(player.yawDeg.toDouble())
        val fx = sin(rad).toFloat()
        val fz = cos(rad).toFloat()
        val rx = fz
        val rz = -fx
        val arrow = Path().apply {
            moveTo(cx + fx * 7f, cy + fz * 7f)
            lineTo(cx - fx * 4.5f + rx * 4.5f, cy - fz * 4.5f + rz * 4.5f)
            lineTo(cx - fx * 4.5f - rx * 4.5f, cy - fz * 4.5f - rz * 4.5f)
            close()
        }
        drawPath(arrow, color = Color.White, style = Stroke(width = 1.5f, cap = StrokeCap.Round))
        drawPath(arrow, color = EngineBlue)
    }
}
