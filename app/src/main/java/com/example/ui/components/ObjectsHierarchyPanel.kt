package com.example.ui.components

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.SceneObjectNode
import com.example.model.SceneObjectType
import com.example.ui.theme.EngineBlue
import com.example.ui.theme.EngineBlueSelection
import com.example.ui.theme.EngineBorder
import com.example.ui.theme.EngineSurface
import com.example.ui.theme.EngineSurfaceVariant
import com.example.ui.theme.EngineTextMuted
import com.example.ui.theme.EngineTextPrimary
import com.example.ui.theme.EngineTextSecondary
import com.example.ui.theme.StatusError

@Composable
fun ObjectsHierarchyPanel(
    modifier: Modifier = Modifier,
    objects: List<SceneObjectNode>,
    selectedObjectId: String?,
    onSelectObject: (String) -> Unit,
    onToggleChecked: (String) -> Unit,
    onToggleVisibility: (String) -> Unit,
    onSpawnSphere: () -> Unit,
    onDuplicateSelected: () -> Unit,
    onDeleteSelected: () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(EngineSurface)
            .border(1.dp, EngineBorder)
    ) {
        // Header: "Objects" + Spawn / Duplicate / Delete quick tools
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(EngineSurfaceVariant)
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Layers,
                    contentDescription = null,
                    tint = EngineBlue,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = stringResource(R.string.panel_objects),
                    style = MaterialTheme.typography.titleSmall,
                    color = EngineTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                IconButton(
                    onClick = onSpawnSphere,
                    modifier = Modifier
                        .size(26.dp)
                        .testTag("spawn_sphere_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.AddCircleOutline,
                        contentDescription = "Add PBR Sphere",
                        tint = EngineBlue,
                        modifier = Modifier.size(15.dp)
                    )
                }
                IconButton(
                    onClick = onDuplicateSelected,
                    modifier = Modifier
                        .size(26.dp)
                        .testTag("duplicate_object_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Duplicate Object",
                        tint = EngineTextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
                IconButton(
                    onClick = onDeleteSelected,
                    modifier = Modifier
                        .size(26.dp)
                        .testTag("delete_object_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete Object",
                        tint = StatusError,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
        HorizontalDivider(color = EngineBorder, thickness = 1.dp)

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(vertical = 4.dp)
        ) {
            items(objects, key = { it.id }) { node ->
                val isSelected = node.id == selectedObjectId
                ObjectHierarchyRow(
                    node = node,
                    isSelected = isSelected,
                    onClick = { onSelectObject(node.id) },
                    onToggleCheck = { onToggleChecked(node.id) },
                    onToggleEye = { onToggleVisibility(node.id) }
                )
            }
        }
    }
}

@Composable
private fun ObjectHierarchyRow(
    node: SceneObjectNode,
    isSelected: Boolean,
    onClick: () -> Unit,
    onToggleCheck: () -> Unit,
    onToggleEye: () -> Unit
) {
    val bgColor = if (isSelected) EngineBlueSelection else Color.Transparent
    val borderColor = if (isSelected) EngineBlue else Color.Transparent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(5.dp))
            .clickable { onClick() }
            .testTag("object_row_${node.name}")
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Eye visibility icon
        Box(
            modifier = Modifier
                .size(24.dp)
                .clickable { onToggleEye() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (node.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                contentDescription = "Toggle ${node.name} visibility",
                tint = if (node.isVisible) EngineTextSecondary else EngineTextMuted,
                modifier = Modifier.size(15.dp)
            )
        }

        // Checkbox icon
        Box(
            modifier = Modifier
                .size(24.dp)
                .clickable { onToggleCheck() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (node.isChecked) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                contentDescription = "Enable ${node.name}",
                tint = if (node.isChecked) EngineBlue else EngineTextMuted,
                modifier = Modifier.size(16.dp)
            )
        }

        // Type Icon (ModelRenderer cube for imported models)
        Icon(
            imageVector = iconForType(node.type),
            contentDescription = null,
            tint = if (isSelected) EngineBlue else EngineTextSecondary,
            modifier = Modifier.size(15.dp)
        )

        Text(
            text = node.name,
            style = MaterialTheme.typography.bodySmall,
            color = if (isSelected) EngineTextPrimary else EngineTextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

private fun iconForType(type: SceneObjectType): ImageVector = when (type) {
    SceneObjectType.POST_PROCESSING -> Icons.Default.AutoAwesome
    SceneObjectType.GROUND -> Icons.Default.GridOn
    SceneObjectType.ENVIRONMENT -> Icons.Default.Terrain
    SceneObjectType.SPEC_CAMERA -> Icons.Default.PhotoCamera
    SceneObjectType.CAMERA -> Icons.Default.PhotoCamera
    SceneObjectType.SPEC_UI -> Icons.Default.Widgets
    SceneObjectType.MESH -> Icons.Default.ViewInAr
    SceneObjectType.LIGHT -> Icons.Default.AutoAwesome
}
