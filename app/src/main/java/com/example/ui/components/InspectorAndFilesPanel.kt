package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.MaterialProperties
import com.example.model.MissionDefinition
import com.example.model.MissionType
import com.example.model.PhysicsProperties
import com.example.model.PostProcessingConfig
import com.example.model.ProjectFileEntry
import com.example.model.RightPanelTab
import com.example.model.SceneObjectNode
import com.example.model.SceneObjectType
import com.example.model.TransformData
import com.example.model.Vec3
import com.example.model.WorldZone
import com.example.ui.theme.AxisBlue
import com.example.ui.theme.AxisGreen
import com.example.ui.theme.AxisRed
import com.example.ui.theme.EngineBg
import com.example.ui.theme.EngineBlue
import com.example.ui.theme.EngineBorder
import com.example.ui.theme.EngineSurface
import com.example.ui.theme.EngineSurfaceElevated
import com.example.ui.theme.EngineSurfaceVariant
import com.example.ui.theme.EngineTextMuted
import com.example.ui.theme.EngineTextPrimary
import com.example.ui.theme.EngineTextSecondary
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import java.util.Locale

@Composable
fun InspectorAndFilesPanel(
    modifier: Modifier = Modifier,
    activeTab: RightPanelTab,
    selectedObject: SceneObjectNode?,
    postProcessing: PostProcessingConfig,
    projectFiles: List<ProjectFileEntry>,
    missions: List<MissionDefinition>,
    selectedMission: MissionDefinition?,
    onSelectTab: (RightPanelTab) -> Unit,
    onUpdateTransform: (TransformData) -> Unit,
    onUpdateMaterial: (MaterialProperties) -> Unit,
    onUpdatePhysics: (PhysicsProperties) -> Unit,
    onUpdatePostProcessing: (PostProcessingConfig) -> Unit,
    onDuplicateObject: () -> Unit,
    onDeleteObject: () -> Unit,
    onSelectMission: (String) -> Unit,
    onUpdateMission: (MissionDefinition) -> Unit,
    onCreateNewMission: () -> Unit,
    onSaveMissionsJson: () -> Unit,
    onPlayMission: (MissionDefinition) -> Unit
) {
    var showMissionEditor by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(EngineSurface)
            .border(1.dp, EngineBorder)
    ) {
        // Tabs: "Properties" / "Files"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(EngineSurfaceVariant)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            RightPanelTab.entries.forEach { tab ->
                val selected = tab == activeTab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (selected) EngineBlue else Color.Transparent)
                        .clickable { onSelectTab(tab) }
                        .testTag("right_tab_${tab.name.lowercase()}")
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (selected) EngineTextPrimary else EngineTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        HorizontalDivider(color = EngineBorder, thickness = 1.dp)

        when (activeTab) {
            RightPanelTab.PROPERTIES -> {
                // Sub-switch inside Properties: Inspector vs Mission Editor (missions.json)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EngineBg)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(false to "Inspector", true to "Mission Editor").forEach { (isMission, label) ->
                        val active = showMissionEditor == isMission
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (active) EngineBlue.copy(alpha = 0.28f) else EngineSurfaceVariant)
                                .border(
                                    1.dp,
                                    if (active) EngineBlue else EngineBorder,
                                    RoundedCornerShape(4.dp)
                                )
                                .clickable { showMissionEditor = isMission }
                                .testTag(if (isMission) "properties_mission_editor_tab" else "properties_inspector_tab")
                                .padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) EngineTextPrimary else EngineTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                HorizontalDivider(color = EngineBorder, thickness = 1.dp)

                if (showMissionEditor) {
                    MissionEditorContent(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        missions = missions,
                        selectedMission = selectedMission,
                        onSelectMission = onSelectMission,
                        onUpdateMission = onUpdateMission,
                        onCreateNewMission = onCreateNewMission,
                        onSaveMissionsJson = onSaveMissionsJson,
                        onPlayMission = onPlayMission
                    )
                } else if (selectedObject == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Select an object in Objects",
                            style = MaterialTheme.typography.bodySmall,
                            color = EngineTextMuted
                        )
                    }
                } else {
                    PropertiesInspectorContent(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        node = selectedObject,
                        postProcessing = postProcessing,
                        onUpdateTransform = onUpdateTransform,
                        onUpdateMaterial = onUpdateMaterial,
                        onUpdatePhysics = onUpdatePhysics,
                        onUpdatePostProcessing = onUpdatePostProcessing,
                        onDuplicateObject = onDuplicateObject,
                        onDeleteObject = onDeleteObject
                    )
                }
            }
            RightPanelTab.FILES -> {
                FilesBrowserContent(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    files = projectFiles
                )
            }
        }
    }
}

@Composable
private fun PropertiesInspectorContent(
    modifier: Modifier = Modifier,
    node: SceneObjectNode,
    postProcessing: PostProcessingConfig,
    onUpdateTransform: (TransformData) -> Unit,
    onUpdateMaterial: (MaterialProperties) -> Unit,
    onUpdatePhysics: (PhysicsProperties) -> Unit,
    onUpdatePostProcessing: (PostProcessingConfig) -> Unit,
    onDuplicateObject: () -> Unit,
    onDeleteObject: () -> Unit
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Object header badge
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(EngineSurfaceVariant)
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = node.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = EngineTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = node.type.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = EngineBlue
                )
            }
        }

        // 1. Transform Section
        InspectorSectionCard(title = "Transform", icon = Icons.Default.Tune) {
            Vec3EditorRow(
                label = "Position",
                vec = node.transform.position,
                onChanged = { onUpdateTransform(node.transform.copy(position = it)) }
            )
            Vec3EditorRow(
                label = "Rotation",
                vec = node.transform.rotation,
                onChanged = { onUpdateTransform(node.transform.copy(rotation = it)) }
            )
            Vec3EditorRow(
                label = "Scale",
                vec = node.transform.scale,
                onChanged = { onUpdateTransform(node.transform.copy(scale = it)) }
            )
        }

        // 2. Options / Post-Processing / Physics Section
        if (node.type == SceneObjectType.POST_PROCESSING) {
            InspectorSectionCard(title = "Post Processing Stack", icon = Icons.Default.Settings) {
                ToggleOptionRow("Bloom (HDR Glow)", postProcessing.bloomEnabled) {
                    onUpdatePostProcessing(postProcessing.copy(bloomEnabled = it))
                }
                SliderOptionRow("Bloom Strength", postProcessing.bloomStrength, 0f..1f) {
                    onUpdatePostProcessing(postProcessing.copy(bloomStrength = it))
                }
                ToggleOptionRow("SSAO Ambient Occlusion", postProcessing.ssaoEnabled) {
                    onUpdatePostProcessing(postProcessing.copy(ssaoEnabled = it))
                }
                ToggleOptionRow("ACES Tone Mapping", postProcessing.acesToneMapping) {
                    onUpdatePostProcessing(postProcessing.copy(acesToneMapping = it))
                }
                ToggleOptionRow("Volumetric Fog", postProcessing.fogEnabled) {
                    onUpdatePostProcessing(postProcessing.copy(fogEnabled = it))
                }
            }
        } else {
            InspectorSectionCard(title = "Options & Bullet Physics", icon = Icons.Default.Settings) {
                ToggleOptionRow("Mesh Collider", node.physics.hasMeshCollider) {
                    onUpdatePhysics(node.physics.copy(hasMeshCollider = it))
                }
                ToggleOptionRow("Rigidbody", node.physics.hasRigidBody) {
                    onUpdatePhysics(node.physics.copy(hasRigidBody = it, isStatic = !it))
                }
                ToggleOptionRow("Static Body", node.physics.isStatic) {
                    onUpdatePhysics(node.physics.copy(isStatic = it))
                }
                if (!node.physics.isStatic) {
                    SliderOptionRow("Mass (kg)", node.physics.mass, 0.2f..20f) {
                        onUpdatePhysics(node.physics.copy(mass = it))
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = onDuplicateObject,
                        modifier = Modifier
                            .weight(1f)
                            .height(32.dp)
                            .testTag("inspector_duplicate_btn"),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, null, Modifier.size(13.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("Clone", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (!node.isBuiltIn) {
                        Button(
                            onClick = onDeleteObject,
                            colors = ButtonDefaults.buttonColors(containerColor = StatusError.copy(alpha = 0.2f)),
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                                .testTag("inspector_delete_btn"),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp)
                        ) {
                            Icon(Icons.Default.Delete, null, Modifier.size(13.dp), tint = StatusError)
                            Spacer(Modifier.width(3.dp))
                            Text("Delete", style = MaterialTheme.typography.labelSmall, color = StatusError, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // 3. ModelRenderer & Material Preview Sphere (DefaultMaterial0.mat)
        InspectorSectionCard(title = "ModelRenderer", icon = Icons.Default.ViewInAr) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MaterialPreviewSphere(
                    material = node.material,
                    modifier = Modifier.size(56.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = node.material.materialName,
                        style = MaterialTheme.typography.labelMedium,
                        color = EngineTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (node.triangleCount > 0) "${node.triangleCount} tris • PBR" else "PBR Lit Shader",
                        style = MaterialTheme.typography.labelSmall,
                        color = EngineTextSecondary
                    )
                    if (!node.modelFilePath.isNullOrBlank()) {
                        Text(
                            text = node.modelFilePath.substringAfterLast('/'),
                            style = MaterialTheme.typography.labelSmall,
                            color = EngineBlue,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Albedo color quick swatches
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Albedo",
                    style = MaterialTheme.typography.labelSmall,
                    color = EngineTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                val swatches = listOf(0xFF1A73E8L, 0xFFE53935L, 0xFF43A047L, 0xFFFFB300L, 0xFFE0E0E0L)
                swatches.forEach { hex ->
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color(hex))
                            .border(
                                width = if (node.material.albedoHex == hex) 2.dp else 1.dp,
                                color = if (node.material.albedoHex == hex) EngineTextPrimary else EngineBorder,
                                shape = CircleShape
                            )
                            .clickable { onUpdateMaterial(node.material.copy(albedoHex = hex)) }
                    )
                }
            }

            SliderOptionRow("Metallic", node.material.metallic, 0f..1f) {
                onUpdateMaterial(node.material.copy(metallic = it))
            }
            SliderOptionRow("Roughness", node.material.roughness, 0.04f..1f) {
                onUpdateMaterial(node.material.copy(roughness = it))
            }
        }
    }
}

@Composable
fun MaterialPreviewSphere(
    material: MaterialProperties,
    modifier: Modifier = Modifier
) {
    val baseColor = Color(material.albedoHex)
    val highlightAlpha = (1f - material.roughness * 0.65f).coerceIn(0.2f, 0.95f)
    val metallicRim = (0.35f + material.metallic * 0.55f).coerceIn(0.2f, 0.9f)

    Canvas(modifier = modifier) {
        val radius = size.minDimension * 0.48f
        val center = Offset(size.width * 0.5f, size.height * 0.5f)
        val lightCenter = Offset(size.width * 0.34f, size.height * 0.30f)

        // Checker backdrop circle
        drawCircle(color = Color(0xFF1E222A), radius = radius + 2f, center = center)

        // PBR radial gradient sphere shading
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to Color.White.copy(alpha = highlightAlpha),
                    0.22f to baseColor,
                    0.75f to baseColor.copy(
                        red = baseColor.red * 0.42f,
                        green = baseColor.green * 0.42f,
                        blue = baseColor.blue * 0.42f
                    ),
                    1.0f to Color(0xFF0A0D12)
                ),
                center = lightCenter,
                radius = radius * 1.45f
            ),
            radius = radius,
            center = center
        )

        // Fresnel specular rim highlight
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.72f to Color.Transparent,
                    0.95f to baseColor.copy(alpha = metallicRim * 0.55f),
                    1.0f to Color.Transparent
                ),
                center = center,
                radius = radius
            ),
            radius = radius,
            center = center
        )
    }
}

@Composable
private fun InspectorSectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(EngineSurfaceVariant)
            .border(1.dp, EngineBorder, RoundedCornerShape(8.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = EngineBlue, modifier = Modifier.size(14.dp))
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = EngineTextPrimary)
        }
        HorizontalDivider(color = EngineBorder, thickness = 1.dp)
        content()
    }
}

@Composable
private fun Vec3EditorRow(
    label: String,
    vec: Vec3,
    onChanged: (Vec3) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = EngineTextSecondary)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AxisFloatField("X", vec.x, AxisRed, Modifier.weight(1f)) {
                onChanged(vec.copy(x = it))
            }
            AxisFloatField("Y", vec.y, AxisGreen, Modifier.weight(1f)) {
                onChanged(vec.copy(y = it))
            }
            AxisFloatField("Z", vec.z, AxisBlue, Modifier.weight(1f)) {
                onChanged(vec.copy(z = it))
            }
        }
    }
}

@Composable
private fun AxisFloatField(
    axis: String,
    value: Float,
    axisColor: Color,
    modifier: Modifier = Modifier,
    onCommit: (Float) -> Unit
) {
    val focusManager = LocalFocusManager.current
    var text by remember(value) { mutableStateOf(String.format(Locale.US, "%.2f", value)) }
    LaunchedEffect(value) {
        text = String.format(Locale.US, "%.2f", value)
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(EngineBg)
            .border(1.dp, EngineBorder, RoundedCornerShape(4.dp)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(16.dp)
                .height(26.dp)
                .background(axisColor.copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center
        ) {
            Text(text = axis, style = MaterialTheme.typography.labelSmall, color = axisColor)
        }
        BasicTextField(
            value = text,
            onValueChange = { next ->
                text = next
                next.toFloatOrNull()?.let { onCommit(it) }
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.labelSmall.copy(color = EngineTextPrimary),
            cursorBrush = SolidColor(EngineBlue),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = {
                text.toFloatOrNull()?.let { onCommit(it) }
                focusManager.clearFocus()
            }),
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun ToggleOptionRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = EngineTextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = EngineTextPrimary,
                checkedTrackColor = EngineBlue,
                uncheckedThumbColor = EngineTextMuted,
                uncheckedTrackColor = EngineSurfaceElevated
            ),
            modifier = Modifier.height(26.dp)
        )
    }
}

@Composable
private fun SliderOptionRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = EngineTextSecondary)
            Text(
                text = String.format(Locale.US, "%.2f", value),
                style = MaterialTheme.typography.labelSmall,
                color = EngineBlue
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = EngineBlue,
                activeTrackColor = EngineBlue,
                inactiveTrackColor = EngineSurfaceElevated
            ),
            modifier = Modifier.height(24.dp)
        )
    }
}

@Composable
private fun FilesBrowserContent(
    modifier: Modifier = Modifier,
    files: List<ProjectFileEntry>
) {
    Column(modifier = modifier.padding(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(bottom = 6.dp)
        ) {
            Icon(Icons.Default.Folder, null, tint = EngineBlue, modifier = Modifier.size(16.dp))
            Text(
                text = "/Documents/SurendraEngine/Projects/",
                style = MaterialTheme.typography.labelSmall,
                color = EngineTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(files) { file ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(EngineSurfaceVariant)
                        .border(1.dp, EngineBorder, RoundedCornerShape(6.dp))
                        .padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val thumbBmp = remember(file.thumbnailPath) {
                        file.thumbnailPath?.let { p -> BitmapFactory.decodeFile(p)?.asImageBitmap() }
                    }
                    if (thumbBmp != null) {
                        Image(
                            bitmap = thumbBmp,
                            contentDescription = file.name,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    } else {
                        Icon(
                            imageVector = if (file.extension == "mat") Icons.Default.Tune else Icons.Default.Description,
                            contentDescription = null,
                            tint = EngineBlue,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = file.name,
                            style = MaterialTheme.typography.bodySmall,
                            color = EngineTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${file.extension.uppercase()} • ${(file.sizeBytes / 1024f).let { String.format(Locale.US, "%.1f KB", it) }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = EngineTextMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MissionEditorContent(
    modifier: Modifier = Modifier,
    missions: List<MissionDefinition>,
    selectedMission: MissionDefinition?,
    onSelectMission: (String) -> Unit,
    onUpdateMission: (MissionDefinition) -> Unit,
    onCreateNewMission: () -> Unit,
    onSaveMissionsJson: () -> Unit,
    onPlayMission: (MissionDefinition) -> Unit
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        InspectorSectionCard(title = "Garot City Missions", icon = Icons.Default.Flag) {
            missions.forEach { m ->
                val isSelected = m.id == selectedMission?.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (isSelected) EngineBlue.copy(alpha = 0.22f) else EngineBg)
                        .border(1.dp, if (isSelected) EngineBlue else EngineBorder, RoundedCornerShape(5.dp))
                        .clickable { onSelectMission(m.id) }
                        .testTag("mission_row_${m.id}")
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = m.title,
                            style = MaterialTheme.typography.labelMedium,
                            color = EngineTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${m.zone.displayName} • $${m.rewardCash}",
                            style = MaterialTheme.typography.labelSmall,
                            color = EngineBlue,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = onCreateNewMission,
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .testTag("mission_new_btn"),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp)
                ) {
                    Icon(Icons.Default.Add, null, Modifier.size(13.dp))
                    Spacer(Modifier.width(2.dp))
                    Text("New", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
                Button(
                    onClick = onSaveMissionsJson,
                    colors = ButtonDefaults.buttonColors(containerColor = EngineBlue),
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .testTag("mission_save_json_btn"),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp)
                ) {
                    Icon(Icons.Default.Save, null, Modifier.size(13.dp))
                    Spacer(Modifier.width(2.dp))
                    Text("Save JSON", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }

        if (selectedMission != null) {
            InspectorSectionCard(title = "Edit Mission (missions.json)", icon = Icons.Default.Tune) {
                MissionTextField(
                    label = "Title",
                    value = selectedMission.title,
                    onCommit = { onUpdateMission(selectedMission.copy(title = it)) }
                )
                MissionTextField(
                    label = "Objective",
                    value = selectedMission.description,
                    onCommit = { onUpdateMission(selectedMission.copy(description = it)) }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MissionIntField(
                        label = "Reward $",
                        value = selectedMission.rewardCash,
                        modifier = Modifier.weight(1f),
                        onCommit = { onUpdateMission(selectedMission.copy(rewardCash = it.coerceIn(500, 100_000))) }
                    )
                    MissionIntField(
                        label = "Target",
                        value = selectedMission.targetCount,
                        modifier = Modifier.weight(1f),
                        onCommit = { onUpdateMission(selectedMission.copy(targetCount = it.coerceIn(1, 15))) }
                    )
                }

                Text("Zone", style = MaterialTheme.typography.labelSmall, color = EngineTextSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    WorldZone.entries.forEach { z ->
                        val active = z == selectedMission.zone
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (active) EngineBlue else EngineBg)
                                .border(1.dp, if (active) EngineBlue else EngineBorder, RoundedCornerShape(4.dp))
                                .clickable { onUpdateMission(selectedMission.copy(zone = z)) }
                                .padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = z.name.take(4),
                                style = MaterialTheme.typography.labelSmall,
                                color = EngineTextPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }

                Text("Mission Type", style = MaterialTheme.typography.labelSmall, color = EngineTextSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MissionType.entries.forEach { mt ->
                        val active = mt == selectedMission.type
                        val shortName = when (mt) {
                            MissionType.COLLECT_PROTECTION_MONEY -> "Shops"
                            MissionType.HIGHWAY_CAR_CHASE -> "Chase"
                            MissionType.MANSION_DEFENSE -> "Defend"
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (active) EngineBlue else EngineBg)
                                .border(1.dp, if (active) EngineBlue else EngineBorder, RoundedCornerShape(4.dp))
                                .clickable { onUpdateMission(selectedMission.copy(type = mt)) }
                                .padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = shortName,
                                style = MaterialTheme.typography.labelSmall,
                                color = EngineTextPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }

                Button(
                    onClick = { onPlayMission(selectedMission) },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusSuccess),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .testTag("mission_play_btn")
                ) {
                    Icon(Icons.Default.PlayArrow, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Start Mission in Game", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun MissionTextField(
    label: String,
    value: String,
    onCommit: (String) -> Unit
) {
    var text by remember(value) { mutableStateOf(value) }
    LaunchedEffect(value) { text = value }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = EngineTextSecondary)
        BasicTextField(
            value = text,
            onValueChange = {
                text = it
                onCommit(it)
            },
            textStyle = MaterialTheme.typography.labelSmall.copy(color = EngineTextPrimary),
            cursorBrush = SolidColor(EngineBlue),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(4.dp))
                .background(EngineBg)
                .border(1.dp, EngineBorder, RoundedCornerShape(4.dp))
                .padding(horizontal = 6.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun MissionIntField(
    label: String,
    value: Int,
    modifier: Modifier = Modifier,
    onCommit: (Int) -> Unit
) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    LaunchedEffect(value) { text = value.toString() }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = EngineTextSecondary)
        BasicTextField(
            value = text,
            onValueChange = {
                text = it
                it.toIntOrNull()?.let(onCommit)
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.labelSmall.copy(color = EngineTextPrimary),
            cursorBrush = SolidColor(EngineBlue),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(4.dp))
                .background(EngineBg)
                .border(1.dp, EngineBorder, RoundedCornerShape(4.dp))
                .padding(horizontal = 6.dp, vertical = 5.dp)
        )
    }
}
