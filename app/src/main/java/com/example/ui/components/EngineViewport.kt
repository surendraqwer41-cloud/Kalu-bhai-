package com.example.ui.components

import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.model.GizmoMode
import com.example.model.ImportProgressState
import com.example.ui.theme.EngineBg
import com.example.ui.theme.EngineBlue
import com.example.ui.theme.EngineBorder
import com.example.ui.theme.EngineSurface
import com.example.ui.theme.EngineSurfaceElevated
import com.example.ui.theme.EngineTextPrimary
import com.example.ui.theme.EngineTextSecondary
import com.example.ui.theme.StatusSuccess
import kotlin.math.abs

@Composable
fun EngineViewport(
    modifier: Modifier = Modifier,
    gizmoMode: GizmoMode,
    isPhysicsRunning: Boolean,
    isGameMode: Boolean,
    fps: Int,
    selectedObjectName: String?,
    importProgress: ImportProgressState,
    onAttachSurface: (TextureView) -> Unit,
    onDetachSurface: (TextureView) -> Unit = {},
    onSelectGizmoMode: (GizmoMode) -> Unit,
    onTogglePhysics: () -> Unit,
    onSingleDrag: (xPx: Float, yPx: Float, dxPx: Float, dyPx: Float) -> Unit,
    onTwoFingerTransform: (zoomFactor: Float, twistDeg: Float) -> Unit,
    onImportModelClick: () -> Unit
) {
    Box(
        modifier = modifier
            .background(EngineBg)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            val zoom = event.calculateZoom()
                            val rot = event.calculateRotation()
                            if (abs(zoom - 1f) > 0.002f || abs(rot) > 0.1f) {
                                onTwoFingerTransform(zoom, rot)
                            }
                            pressed.forEach { if (it.positionChanged()) it.consume() }
                        } else if (pressed.size == 1) {
                            val ch = pressed[0]
                            val pan = event.calculatePan()
                            if (pan.x != 0f || pan.y != 0f) {
                                val centroid = event.calculateCentroid()
                                onSingleDrag(centroid.x, centroid.y, pan.x, pan.y)
                                ch.consume()
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
    ) {
        // Pure Google Filament TextureView (attach synchronously so UiHelper gets SurfaceTextureAvailable with real dimensions)
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = true
                    onAttachSurface(this)
                }
            },
            onRelease = { tv ->
                onDetachSurface(tv)
            }
        )

        // Top Viewport Overlay Bar (Editor mode only — Game mode uses GtaGameHud)
        if (!isGameMode) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(EngineSurface.copy(alpha = 0.85f))
                        .border(1.dp, EngineBorder, RoundedCornerShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "FPS $fps",
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusSuccess,
                        maxLines = 1
                    )
                    Text(
                        text = "PBR",
                        style = MaterialTheme.typography.labelSmall,
                        color = EngineTextSecondary,
                        maxLines = 1
                    )
                    if (!selectedObjectName.isNullOrBlank()) {
                        Text(
                            text = "• $selectedObjectName",
                            style = MaterialTheme.typography.labelSmall,
                            color = EngineBlue,
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .clip(RoundedCornerShape(8.dp))
                        .background(EngineSurface.copy(alpha = 0.90f))
                        .border(1.dp, EngineBorder, RoundedCornerShape(8.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GizmoButton(
                        icon = Icons.Default.OpenWith,
                        label = "Move",
                        selected = gizmoMode == GizmoMode.MOVE,
                        testTag = "gizmo_move_button",
                        onClick = { onSelectGizmoMode(GizmoMode.MOVE) }
                    )
                    GizmoButton(
                        icon = Icons.Default.Refresh,
                        label = "Rotate",
                        selected = gizmoMode == GizmoMode.ROTATE,
                        testTag = "gizmo_rotate_button",
                        onClick = { onSelectGizmoMode(GizmoMode.ROTATE) }
                    )
                    GizmoButton(
                        icon = Icons.Default.ZoomOutMap,
                        label = "Scale",
                        selected = gizmoMode == GizmoMode.SCALE,
                        testTag = "gizmo_scale_button",
                        onClick = { onSelectGizmoMode(GizmoMode.SCALE) }
                    )

                    Spacer(modifier = Modifier.width(2.dp))

                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isPhysicsRunning) StatusSuccess.copy(alpha = 0.25f) else EngineSurfaceElevated,
                        modifier = Modifier
                            .testTag("toggle_physics_button")
                            .clickable { onTogglePhysics() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isPhysicsRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = "Toggle Bullet Physics",
                                tint = if (isPhysicsRunning) StatusSuccess else EngineTextPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (isPhysicsRunning) "Stop" else "Physics",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isPhysicsRunning) StatusSuccess else EngineTextPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        if (!isGameMode) {

            // Floating Action Button: "+ Import Model"
            ExtendedFloatingActionButton(
                onClick = onImportModelClick,
                containerColor = EngineBlue,
                contentColor = EngineTextPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp)
                    .testTag("import_model_fab"),
                icon = {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.action_import_model)
                    )
                },
                text = {
                    Text(
                        text = stringResource(R.string.action_import_model),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
            )
        }

        // Background OBJ/FBX -> GLB Conversion Progress Overlay
        AnimatedVisibility(
            visible = importProgress.isImporting,
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = EngineSurface.copy(alpha = 0.96f),
                tonalElevation = 8.dp,
                modifier = Modifier
                    .width(280.dp)
                    .border(1.dp, EngineBlue, RoundedCornerShape(12.dp))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Importing 3D Asset",
                        style = MaterialTheme.typography.titleMedium,
                        color = EngineTextPrimary
                    )
                    Text(
                        text = importProgress.stage,
                        style = MaterialTheme.typography.bodySmall,
                        color = EngineTextSecondary
                    )
                    LinearProgressIndicator(
                        progress = { importProgress.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = EngineBlue,
                        trackColor = EngineSurfaceElevated
                    )
                    Text(
                        text = "${(importProgress.progress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = EngineBlue
                    )
                }
            }
        }
    }
}

@Composable
private fun GizmoButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (selected) EngineBlue else EngineSurfaceElevated,
        modifier = Modifier
            .testTag(testTag)
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = EngineTextPrimary,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = EngineTextPrimary
            )
        }
    }
}
