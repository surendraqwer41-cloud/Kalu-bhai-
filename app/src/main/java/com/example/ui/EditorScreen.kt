package com.example.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.TopEditorTab
import com.example.ui.components.BottomDockPanel
import com.example.ui.components.EngineViewport
import com.example.ui.components.GtaGameHud
import com.example.ui.components.InspectorAndFilesPanel
import com.example.ui.components.ObjectsHierarchyPanel
import com.example.ui.theme.EngineBg
import com.example.ui.theme.EngineBlue
import com.example.ui.theme.EngineBorder
import com.example.ui.theme.EngineSurface
import com.example.ui.theme.EngineSurfaceElevated
import com.example.ui.theme.EngineSurfaceVariant
import com.example.ui.theme.EngineTextMuted
import com.example.ui.theme.EngineTextPrimary
import com.example.ui.theme.EngineTextSecondary
import com.example.ui.theme.StatusSuccess
import com.example.viewmodel.EditorUiState
import com.example.viewmodel.EngineViewModel

@Composable
fun EditorScreen(viewModel: EngineViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var isBottomDockExpanded by remember { mutableStateOf(true) }

    // Android Storage Access Framework (SAF) Picker for .glb, .gltf, .obj, .fbx
    val modelPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importModelFromUri(uri)
        }
    }

    LaunchedEffect(state.statusBanner) {
        state.statusBanner?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissBanner()
        }
    }

    Scaffold(
        containerColor = EngineBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            EngineTopBar(
                state = state,
                onSelectTopTab = viewModel::selectTopTab,
                onSaveClick = viewModel::saveCurrentProject,
                onLoadClick = { viewModel.openLoadProjectDialog(true) }
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(EngineBg)
        ) {
            val dockHeight = if (maxHeight < 460.dp) 96.dp else 126.dp

            when (state.activeTopTab) {
                TopEditorTab.CODING -> {
                    CodingWorkspaceView(
                        script = state.scriptSource,
                        onScriptChange = viewModel::updateScriptSource,
                        onRunScript = viewModel::runCodingScript,
                        onBackToEditor = { viewModel.selectTopTab(TopEditorTab.EDITOR_3D) }
                    )
                }

                TopEditorTab.EDITOR_3D, TopEditorTab.GAME -> {
                    val isGameMode = state.activeTopTab == TopEditorTab.GAME
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Main 16:9 Landscape 3-Pane Workspace: 20% Left Objects | 60% Center Filament | 20% Right Properties/Files
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                if (!isGameMode) {
                                    ObjectsHierarchyPanel(
                                        modifier = Modifier
                                            .weight(0.20f)
                                            .fillMaxHeight(),
                                        objects = state.objects,
                                        selectedObjectId = state.selectedObjectId,
                                        onSelectObject = viewModel::selectObject,
                                        onToggleChecked = viewModel::toggleObjectChecked,
                                        onToggleVisibility = viewModel::toggleObjectVisibility,
                                        onSpawnSphere = { viewModel.spawnDefaultSphere() },
                                        onDuplicateSelected = viewModel::duplicateSelectedObject,
                                        onDeleteSelected = viewModel::deleteSelectedObject
                                    )
                                }

                                EngineViewport(
                                    modifier = Modifier
                                        .weight(if (isGameMode) 1f else 0.60f)
                                        .fillMaxHeight(),
                                    gizmoMode = state.gizmoMode,
                                    isPhysicsRunning = state.isPhysicsRunning,
                                    isGameMode = isGameMode,
                                    fps = state.fps,
                                    selectedObjectName = if (isGameMode) null else state.selectedObject?.name,
                                    importProgress = state.importProgress,
                                    onAttachSurface = viewModel::attachSurface,
                                    onDetachSurface = viewModel::detachSurface,
                                    onSelectGizmoMode = viewModel::setGizmoMode,
                                    onTogglePhysics = { viewModel.togglePhysicsSimulation() },
                                    onSingleDrag = viewModel::handleViewportSingleDrag,
                                    onTwoFingerTransform = viewModel::handleViewportTwoFingerTransform,
                                    onImportModelClick = { modelPickerLauncher.launch(arrayOf("*/*")) }
                                )

                                if (!isGameMode) {
                                    InspectorAndFilesPanel(
                                        modifier = Modifier
                                            .weight(0.20f)
                                            .fillMaxHeight(),
                                        activeTab = state.activeRightTab,
                                        selectedObject = state.selectedObject,
                                        postProcessing = state.postProcessing,
                                        projectFiles = state.projectFiles,
                                        missions = state.missions,
                                        selectedMission = state.selectedMissionForEdit,
                                        onSelectTab = viewModel::selectRightTab,
                                        onUpdateTransform = viewModel::updateSelectedTransform,
                                        onUpdateMaterial = viewModel::updateSelectedMaterial,
                                        onUpdatePhysics = viewModel::updateSelectedPhysics,
                                        onUpdatePostProcessing = viewModel::updatePostProcessing,
                                        onDuplicateObject = viewModel::duplicateSelectedObject,
                                        onDeleteObject = viewModel::deleteSelectedObject,
                                        onSelectMission = viewModel::selectMissionForEdit,
                                        onUpdateMission = viewModel::updateMissionDraft,
                                        onCreateNewMission = viewModel::createNewMission,
                                        onSaveMissionsJson = viewModel::saveMissionsToJson,
                                        onPlayMission = viewModel::startMissionAndPlay
                                    )
                                }
                            }

                            if (isGameMode) {
                                GtaGameHud(
                                    fps = state.fps,
                                    player = state.playerState,
                                    telemetry = state.worldTelemetry,
                                    vehicles = state.worldVehicles,
                                    npcs = state.worldNpcs,
                                    missions = state.missions,
                                    activeMission = state.activeMission,
                                    onJoystickMove = viewModel::setJoystickInput,
                                    onJump = viewModel::onGameJump,
                                    onToggleRun = viewModel::onGameSetRun,
                                    onPunch = viewModel::onGamePunch,
                                    onDriveToggle = viewModel::onGameDriveToggle,
                                    onHorn = viewModel::onGameHorn,
                                    onCycleRadio = viewModel::onGameCycleRadio,
                                    onStartMission = viewModel::startMissionAndPlay,
                                    onExitGame = { viewModel.selectTopTab(TopEditorTab.EDITOR_3D) }
                                )
                            }
                        }

                        // Bottom Dock: Terminal | AnimationTimeLine (Editor only)
                        if (!isGameMode) {
                            BottomDockPanel(
                                activeTab = state.activeBottomTab,
                                isExpanded = isBottomDockExpanded,
                                dockHeight = dockHeight,
                                logs = state.logs,
                                keyframes = state.keyframes,
                                timelineSeconds = state.timelineSeconds,
                                timelineDurationSec = state.timelineDurationSec,
                                isTimelinePlaying = state.isTimelinePlaying,
                                onSelectTab = viewModel::selectBottomTab,
                                onToggleExpand = { isBottomDockExpanded = !isBottomDockExpanded },
                                onExecuteCommand = viewModel::executeTerminalCommand,
                                onScrubTimeline = viewModel::scrubTimeline,
                                onAddKeyframe = viewModel::addKeyframeForSelected,
                                onToggleTimelinePlay = viewModel::toggleTimelinePlayback
                            )
                        }
                    }
                }
            }
        }
    }

    if (state.showLoadDialog) {
        LoadProjectDialog(
            projects = state.savedProjects,
            onDismiss = { viewModel.openLoadProjectDialog(false) },
            onSelectProject = viewModel::loadProject
        )
    }
}

@Composable
private fun EngineTopBar(
    state: EditorUiState,
    onSelectTopTab: (TopEditorTab) -> Unit,
    onSaveClick: () -> Unit,
    onLoadClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(EngineSurface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Engine Title Badge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(EngineBlue.copy(alpha = 0.16f))
                    .border(1.dp, EngineBlue.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Icon(Icons.Default.ViewInAr, null, tint = EngineBlue, modifier = Modifier.size(16.dp))
                Text(
                    text = "Surendra Engine PRO",
                    style = MaterialTheme.typography.titleSmall,
                    color = EngineTextPrimary
                )
            }

            // Main Tabs: 3D Editor / Game / Codificação
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(EngineSurfaceVariant)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                TopEditorTab.entries.forEach { tab ->
                    val selected = tab == state.activeTopTab
                    val icon = when (tab) {
                        TopEditorTab.EDITOR_3D -> Icons.Default.ViewInAr
                        TopEditorTab.GAME -> Icons.Default.SportsEsports
                        TopEditorTab.CODING -> Icons.Default.Code
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (selected) EngineBlue else Color.Transparent)
                            .clickable { onSelectTopTab(tab) }
                            .testTag("top_tab_${tab.name.lowercase()}")
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = tab.label,
                            tint = if (selected) EngineTextPrimary else EngineTextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (selected) EngineTextPrimary else EngineTextSecondary
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            // Save Scene.json Button
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = EngineSurfaceElevated,
                modifier = Modifier
                    .border(1.dp, EngineBorder, RoundedCornerShape(6.dp))
                    .clickable { onSaveClick() }
                    .testTag("save_project_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.Save, null, tint = EngineBlue, modifier = Modifier.size(15.dp))
                    Text(
                        text = stringResource(R.string.action_save_scene),
                        style = MaterialTheme.typography.labelMedium,
                        color = EngineTextPrimary
                    )
                }
            }

            // Load Project Button
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = EngineSurfaceElevated,
                modifier = Modifier
                    .border(1.dp, EngineBorder, RoundedCornerShape(6.dp))
                    .clickable { onLoadClick() }
                    .testTag("load_project_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.FolderOpen, null, tint = EngineTextSecondary, modifier = Modifier.size(15.dp))
                    Text(
                        text = stringResource(R.string.action_load_project),
                        style = MaterialTheme.typography.labelMedium,
                        color = EngineTextPrimary
                    )
                }
            }
        }
        HorizontalDivider(color = EngineBorder, thickness = 1.dp)
    }
}

@Composable
private fun CodingWorkspaceView(
    script: String,
    onScriptChange: (String) -> Unit,
    onRunScript: () -> Unit,
    onBackToEditor: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EngineBg)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Code, null, tint = EngineBlue, modifier = Modifier.size(20.dp))
                Text(
                    text = "Codificação — SceneBehavior.kts",
                    style = MaterialTheme.typography.titleMedium,
                    color = EngineTextPrimary
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        onRunScript()
                        onBackToEditor()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusSuccess)
                ) {
                    Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Run & View 3D", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .background(EngineSurface)
                .border(1.dp, EngineBorder, RoundedCornerShape(8.dp))
                .padding(12.dp)
        ) {
            BasicTextField(
                value = script,
                onValueChange = onScriptChange,
                textStyle = MaterialTheme.typography.labelMedium.copy(color = EngineTextPrimary),
                cursorBrush = SolidColor(EngineBlue),
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun LoadProjectDialog(
    projects: List<String>,
    onDismiss: () -> Unit,
    onSelectProject: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = EngineSurface,
        title = {
            Text(
                text = "Load Project (Scene.json)",
                style = MaterialTheme.typography.titleMedium,
                color = EngineTextPrimary
            )
        },
        text = {
            if (projects.isEmpty()) {
                Text(
                    text = "No saved projects yet in /Documents/SurendraEngine/Projects/. Tap Save first to create Scene.json.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = EngineTextSecondary
                )
            } else {
                LazyColumn(
                    modifier = Modifier.height(200.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(projects) { name ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(EngineSurfaceVariant)
                                .border(1.dp, EngineBorder, RoundedCornerShape(6.dp))
                                .clickable { onSelectProject(name) }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.FolderOpen, null, tint = EngineBlue, modifier = Modifier.size(18.dp))
                            Column {
                                Text(name, style = MaterialTheme.typography.titleSmall, color = EngineTextPrimary)
                                Text(
                                    "/Documents/SurendraEngine/Projects/$name/Scene.json",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EngineTextMuted
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = EngineBlue)
            }
        }
    )
}
