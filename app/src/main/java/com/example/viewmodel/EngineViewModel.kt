package com.example.viewmodel

import android.app.Application
import android.net.Uri
import android.view.TextureView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.FilamentEngineController
import com.example.game.ChunkStreamer
import com.example.game.MissionRepository
import com.example.game.OpenWorldSimulation
import com.example.game.WorldAudioEngine
import com.example.importer.ModelConverter
import com.example.importer.OpenWorldMeshFactory
import com.example.importer.ProceduralMeshFactory
import com.example.model.AnimationKeyframe
import com.example.model.BottomPanelTab
import com.example.model.GizmoMode
import com.example.model.ImportProgressState
import com.example.model.LogLevel
import com.example.model.MaterialProperties
import com.example.model.MissionCheckpoint
import com.example.model.MissionDefinition
import com.example.model.MissionStatus
import com.example.model.MissionType
import com.example.model.NpcRole
import com.example.model.PhysicsProperties
import com.example.model.PostProcessingConfig
import com.example.model.ProjectFileEntry
import com.example.model.RightPanelTab
import com.example.model.SceneObjectNode
import com.example.model.SceneObjectType
import com.example.model.TerminalLogEntry
import com.example.model.TopEditorTab
import com.example.model.TransformData
import com.example.model.Vec3
import com.example.model.VehicleType
import com.example.model.WorldPlayerState
import com.example.model.WorldTelemetry
import com.example.model.WorldZone
import com.example.physics.BulletPhysicsWorld
import com.example.storage.ProjectRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

data class EditorUiState(
    val projectName: String = "GarotCity",
    val activeTopTab: TopEditorTab = TopEditorTab.EDITOR_3D,
    val activeRightTab: RightPanelTab = RightPanelTab.PROPERTIES,
    val activeBottomTab: BottomPanelTab = BottomPanelTab.TERMINAL,
    val gizmoMode: GizmoMode = GizmoMode.MOVE,
    val objects: List<SceneObjectNode> = emptyList(),
    val selectedObjectId: String? = null,
    val postProcessing: PostProcessingConfig = PostProcessingConfig(),
    val isPhysicsRunning: Boolean = false,
    val fps: Int = 60,
    val logs: List<TerminalLogEntry> = emptyList(),
    val keyframes: List<AnimationKeyframe> = emptyList(),
    val timelineSeconds: Float = 0f,
    val timelineDurationSec: Float = 10f,
    val isTimelinePlaying: Boolean = false,
    val importProgress: ImportProgressState = ImportProgressState(),
    val projectFiles: List<ProjectFileEntry> = emptyList(),
    val savedProjects: List<String> = emptyList(),
    val showLoadDialog: Boolean = false,
    val statusBanner: String? = null,
    val scriptSource: String = DEFAULT_SCRIPT,
    // Kalu Bhai: Garot City Open World & Mission System
    val missions: List<MissionDefinition> = emptyList(),
    val selectedMissionId: String? = null,
    val activeMission: MissionDefinition? = null,
    val playerState: WorldPlayerState = WorldPlayerState(),
    val worldTelemetry: WorldTelemetry = WorldTelemetry(),
    val worldVehicles: List<com.example.model.VehicleState> = emptyList(),
    val worldNpcs: List<com.example.model.NpcEntityState> = emptyList(),
    val joystickX: Float = 0f,
    val joystickY: Float = 0f
) {
    val selectedObject: SceneObjectNode?
        get() = objects.firstOrNull { it.id == selectedObjectId }
    val selectedMissionForEdit: MissionDefinition?
        get() = missions.firstOrNull { it.id == selectedMissionId } ?: missions.firstOrNull()
}

private const val DEFAULT_SCRIPT = """// Surendra Engine PRO - Codificação Script
// Available commands:
//   spawnSphere(name)
//   move(name, x, y, z)
//   rotate(name, rx, ry, rz)
//   scale(name, sx, sy, sz)
//   physics(name, true)
//   log(message)

spawnSphere("PBR_Orb")
move("PBR_Orb", 0.0, 1.5, -2.5)
rotate("PBR_Orb", 0.0, 45.0, 0.0)
physics("PBR_Orb", true)
log("Spawned dynamic PBR Orb inside Gothic Corridor!")"""

class EngineViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ProjectRepository(application)
    private val missionRepository = MissionRepository(application)
    private val physicsWorld = BulletPhysicsWorld()
    private val audioEngine = WorldAudioEngine()
    private val chunkStreamer = ChunkStreamer()
    private val openWorldSim = OpenWorldSimulation(physicsWorld, audioEngine)
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    private var cachedKaluGlb: ByteArray? = null
    private var cachedSportsCarGlb: ByteArray? = null
    private var cachedSuvGlb: ByteArray? = null
    private var cachedPoliceCarGlb: ByteArray? = null
    private var cachedNpcCivGlb: ByteArray? = null
    private var cachedNpcShopGlb: ByteArray? = null
    private var cachedNpcEnemyGlb: ByteArray? = null
    private var cachedNpcPoliceGlb: ByteArray? = null
    private var cachedBeaconGlb: ByteArray? = null
    private var isOpenWorldAssetsReady = false
    private var isChunkStreamingBusy = false
    private var beaconSpinDeg = 0f
    private var gameCamYawDeg = 20f
    private var gameCamPitchDeg = 18f

    val filamentController = FilamentEngineController(application) { tag, message ->
        val level = when (tag) {
            "ERROR" -> LogLevel.ERROR
            "WARNING" -> LogLevel.WARNING
            "FILAMENT" -> LogLevel.RENDER
            else -> LogLevel.INFO
        }
        appendLog(level, tag, message)
    }

    private val _uiState = MutableStateFlow(createInitialState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    init {
        filamentController.onFpsUpdate = { fps ->
            _uiState.update { it.copy(fps = fps) }
        }
        filamentController.onFrameStep = { dt ->
            stepRuntimeSystems(dt)
        }
        loadInitialMissionsAndWorldCache()
        refreshFilesAndProjects()
    }

    private fun loadInitialMissionsAndWorldCache() {
        viewModelScope.launch {
            val loadedMissions = missionRepository.loadOrInitMissions(_uiState.value.projectName)
            withContext(Dispatchers.Default) {
                val kaluBytes = OpenWorldMeshFactory.buildKaluBhaiGlb()
                cachedKaluGlb = kaluBytes
                cachedSportsCarGlb = OpenWorldMeshFactory.buildVehicleGlb(VehicleType.SPORTS_CAR)
                cachedSuvGlb = OpenWorldMeshFactory.buildVehicleGlb(VehicleType.SUV)
                cachedPoliceCarGlb = OpenWorldMeshFactory.buildVehicleGlb(VehicleType.POLICE_CRUISER)
                cachedNpcCivGlb = OpenWorldMeshFactory.buildNpcGlb(NpcRole.CIVILIAN)
                cachedNpcShopGlb = OpenWorldMeshFactory.buildNpcGlb(NpcRole.SHOPKEEPER)
                cachedNpcEnemyGlb = OpenWorldMeshFactory.buildNpcGlb(NpcRole.ENEMY)
                cachedNpcPoliceGlb = OpenWorldMeshFactory.buildNpcGlb(NpcRole.POLICE)
                cachedBeaconGlb = OpenWorldMeshFactory.buildMissionBeaconGlb()

                val dir = File(getApplication<Application>().filesDir, "imported_models").apply { mkdirs() }
                File(dir, "kalu_bhai.glb").writeBytes(kaluBytes)
                isOpenWorldAssetsReady = true
            }
            _uiState.update {
                it.copy(
                    missions = loadedMissions,
                    selectedMissionId = loadedMissions.firstOrNull()?.id,
                    playerState = openWorldSim.player,
                    worldVehicles = openWorldSim.vehicles.toList(),
                    worldNpcs = openWorldSim.npcs.toList()
                )
            }
            refreshFilesAndProjects()
            if (filamentController.isReady()) {
                val kaluNode = _uiState.value.objects.firstOrNull { it.id == "builtin_kalu_bhai" }
                val kaluBytes = cachedKaluGlb
                if (kaluNode != null && kaluBytes != null) {
                    filamentController.loadGlbBytesForObject(kaluNode, kaluBytes)
                }
                chunkStreamer.clear()
                syncOpenWorldEntitiesToFilament()
                triggerChunkStreamIfNeeded(force = true)
            }
        }
    }

    private fun createInitialState(): EditorUiState {
        val groundId = "builtin_ground"
        val kaluFile = File(getApplication<Application>().filesDir, "imported_models/kalu_bhai.glb")
        val defaults = listOf(
            SceneObjectNode(
                id = "builtin_post_processing",
                name = "POST PROCESSING",
                type = SceneObjectType.POST_PROCESSING,
                isChecked = true,
                isVisible = true,
                isBuiltIn = true,
                material = MaterialProperties("PostProcessStack.mat")
            ),
            SceneObjectNode(
                id = groundId,
                name = "Ground",
                type = SceneObjectType.GROUND,
                isChecked = true,
                isVisible = true,
                isBuiltIn = true,
                transform = TransformData(Vec3(0f, -0.08f, 0f), Vec3(0f, 0f, 0f), Vec3(1f, 1f, 1f)),
                material = MaterialProperties(
                    materialName = "DefaultMaterial0.mat",
                    albedoHex = 0xFF1A73E8,
                    metallic = 0.22f,
                    roughness = 0.55f
                ),
                physics = PhysicsProperties(hasMeshCollider = true, hasRigidBody = false, isStatic = true),
                castShadows = false,
                receiveShadows = true
            ),
            SceneObjectNode(
                id = "builtin_environment",
                name = "Environment",
                type = SceneObjectType.ENVIRONMENT,
                isChecked = true,
                isVisible = true,
                isBuiltIn = true,
                material = MaterialProperties("GothicCorridor.mat", albedoHex = 0xFF6B7280, metallic = 0.15f, roughness = 0.68f),
                castShadows = true,
                receiveShadows = true
            ),
            SceneObjectNode(
                id = "builtin_spec_camera",
                name = "SpecCamera",
                type = SceneObjectType.SPEC_CAMERA,
                isChecked = false,
                isVisible = true,
                isBuiltIn = true,
                transform = TransformData(Vec3(-45f, 3.5f, -15f), Vec3(-14f, 0f, 0f), Vec3(1f, 1f, 1f))
            ),
            SceneObjectNode(
                id = "builtin_camera",
                name = "Camera",
                type = SceneObjectType.CAMERA,
                isChecked = false,
                isVisible = true,
                isBuiltIn = true,
                transform = TransformData(Vec3(-45f, 2.2f, -19f), Vec3(-12f, 18f, 0f), Vec3(1f, 1f, 1f))
            ),
            SceneObjectNode(
                id = "builtin_spec_ui",
                name = "Spec UI",
                type = SceneObjectType.SPEC_UI,
                isChecked = false,
                isVisible = true,
                isBuiltIn = true
            ),
            SceneObjectNode(
                id = "builtin_kalu_bhai",
                name = "kalu_bhai.glb",
                type = SceneObjectType.MESH,
                isChecked = true,
                isVisible = true,
                isBuiltIn = true,
                transform = TransformData(Vec3(-45f, 0f, -26f), Vec3(0f, 180f, 0f), Vec3(1f, 1f, 1f)),
                material = MaterialProperties("KaluBhaiPBR.mat", albedoHex = 0xFF1A73E8, metallic = 0.25f, roughness = 0.45f),
                physics = PhysicsProperties(hasMeshCollider = true, hasRigidBody = false, isStatic = true),
                modelFilePath = kaluFile.absolutePath,
                vertexCount = 192,
                triangleCount = 312,
                castShadows = true,
                receiveShadows = true
            )
        )

        val initLogs = listOf(
            TerminalLogEntry(
                timestamp = nowStr(),
                level = LogLevel.INFO,
                tag = "SYSTEM",
                message = "Surendra Engine PRO — Kalu Bhai: Garot City (2000x2000m Open World + 500m Chunks)"
            ),
            TerminalLogEntry(
                timestamp = nowStr(),
                level = LogLevel.RENDER,
                tag = "PBR",
                message = "Filament PBR + IBL + Bloom (0.3) + SSAO + ACES + PCF 2048px Shadows active"
            ),
            TerminalLogEntry(
                timestamp = nowStr(),
                level = LogLevel.PHYSICS,
                tag = "BULLET",
                message = "JBullet Vehicle Dynamics + 4-Zone World Colliders initialized"
            )
        )

        return EditorUiState(
            objects = defaults,
            selectedObjectId = groundId,
            logs = initLogs,
            playerState = openWorldSim.player,
            worldVehicles = openWorldSim.vehicles.toList(),
            worldNpcs = openWorldSim.npcs.toList()
        )
    }

    fun attachSurface(textureView: TextureView) {
        val state = _uiState.value
        filamentController.attachSurface(
            textureView = textureView,
            initialObjects = state.objects,
            initialPost = state.postProcessing,
            selectedId = state.selectedObjectId
        )
        physicsWorld.syncObjects(state.objects)
        physicsWorld.ensureWorldStaticColliders()
        physicsWorld.syncVehicleBodies(openWorldSim.vehicles)
        if (filamentController.isReady()) {
            chunkStreamer.clear()
            syncOpenWorldEntitiesToFilament()
            triggerChunkStreamIfNeeded(force = true)
        }
    }

    fun detachSurface(textureView: TextureView) {
        filamentController.detachSurface(textureView)
    }

    fun selectTopTab(tab: TopEditorTab) {
        val prev = _uiState.value.activeTopTab
        _uiState.update { it.copy(activeTopTab = tab, joystickX = 0f, joystickY = 0f) }
        if (tab == TopEditorTab.GAME) {
            if (!_uiState.value.isPhysicsRunning) {
                togglePhysicsSimulation(true)
            }
            gameCamYawDeg = openWorldSim.player.yawDeg + 180f
            gameCamPitchDeg = 18f
            filamentController.updateSelectionGizmo(null)
            syncOpenWorldEntitiesToFilament()
            triggerChunkStreamIfNeeded(force = true)
            appendLog(LogLevel.INFO, "GAME", "Entered Play Mode: Kalu Bhai in ${WorldZone.fromPosition(openWorldSim.player.position.x, openWorldSim.player.position.z).displayName}")
        } else if (tab == TopEditorTab.EDITOR_3D && prev == TopEditorTab.GAME) {
            if (_uiState.value.isPhysicsRunning) {
                togglePhysicsSimulation(false)
            }
            audioEngine.setRadioStation(com.example.model.RadioStation.OFF)
            updateObject("builtin_kalu_bhai") {
                it.copy(
                    transform = it.transform.copy(
                        position = openWorldSim.player.position,
                        rotation = Vec3(0f, openWorldSim.player.yawDeg, 0f)
                    )
                )
            }?.let { kaluNode ->
                filamentController.applyTransformToAsset(kaluNode.id, kaluNode.transform)
                filamentController.syncObjectVisibility(kaluNode)
            }
            filamentController.focusCameraOn(openWorldSim.player.position)
            filamentController.updateSelectionGizmo(_uiState.value.selectedObject)
        }
    }

    fun selectRightTab(tab: RightPanelTab) {
        _uiState.update { it.copy(activeRightTab = tab) }
        if (tab == RightPanelTab.FILES) {
            refreshFilesAndProjects()
        }
    }

    fun selectBottomTab(tab: BottomPanelTab) {
        _uiState.update { it.copy(activeBottomTab = tab) }
    }

    fun setGizmoMode(mode: GizmoMode) {
        _uiState.update { it.copy(gizmoMode = mode) }
    }

    fun selectObject(objectId: String) {
        _uiState.update { it.copy(selectedObjectId = objectId) }
        val obj = _uiState.value.objects.firstOrNull { it.id == objectId }
        filamentController.updateSelectionGizmo(obj)
        if (obj != null && obj.type == SceneObjectType.MESH) {
            filamentController.focusCameraOn(obj.transform.position)
        }
    }

    fun toggleObjectChecked(objectId: String) {
        updateObject(objectId) { it.copy(isChecked = !it.isChecked) }?.let { updated ->
            if (updated.type == SceneObjectType.POST_PROCESSING) {
                val cfg = _uiState.value.postProcessing.copy(
                    bloomEnabled = updated.isChecked,
                    ssaoEnabled = updated.isChecked,
                    fogEnabled = updated.isChecked
                )
                _uiState.update { it.copy(postProcessing = cfg) }
                filamentController.applyPostProcessing(cfg)
            } else {
                filamentController.syncObjectVisibility(updated)
            }
            physicsWorld.syncObjects(_uiState.value.objects)
        }
    }

    fun toggleObjectVisibility(objectId: String) {
        updateObject(objectId) { it.copy(isVisible = !it.isVisible) }?.let { updated ->
            filamentController.syncObjectVisibility(updated)
        }
    }

    fun updateSelectedTransform(transform: TransformData) {
        val selectedId = _uiState.value.selectedObjectId ?: return
        val clamped = transform.copy(
            scale = Vec3(
                transform.scale.x.coerceAtLeast(0.05f),
                transform.scale.y.coerceAtLeast(0.05f),
                transform.scale.z.coerceAtLeast(0.05f)
            )
        )
        updateObject(selectedId) { it.copy(transform = clamped) }?.let { updated ->
            filamentController.applyTransformToAsset(updated.id, updated.transform)
            filamentController.updateSelectionGizmo(updated)
            physicsWorld.updateBodyTransformFromEditor(updated)
        }
    }

    fun updateSelectedMaterial(material: MaterialProperties) {
        val selectedId = _uiState.value.selectedObjectId ?: return
        updateObject(selectedId) { it.copy(material = material) }?.let { updated ->
            filamentController.applyMaterialToObject(updated.id, material)
        }
    }

    fun updateSelectedPhysics(physics: PhysicsProperties) {
        val selectedId = _uiState.value.selectedObjectId ?: return
        updateObject(selectedId) { it.copy(physics = physics) }?.let {
            physicsWorld.syncObjects(_uiState.value.objects)
            physicsWorld.addBodyForObject(it)
            appendLog(LogLevel.PHYSICS, "BULLET", "Updated collider/rigidbody on ${it.name} (static=${physics.isStatic}, mass=${physics.mass}kg)")
        }
    }

    fun updatePostProcessing(config: PostProcessingConfig) {
        _uiState.update { it.copy(postProcessing = config) }
        filamentController.applyPostProcessing(config)
    }

    fun duplicateSelectedObject() {
        val selected = _uiState.value.selectedObject ?: return
        if (selected.isBuiltIn && selected.type != SceneObjectType.MESH) {
            // Spawn a PBR sphere clone when duplicating non-mesh built-in nodes
            spawnDefaultSphere("${selected.name}_Copy")
            return
        }
        val copyId = UUID.randomUUID().toString()
        val copyNode = selected.copy(
            id = copyId,
            name = "${selected.name}_Copy",
            isBuiltIn = false,
            transform = selected.transform.copy(
                position = Vec3(
                    selected.transform.position.x + 1.0f,
                    selected.transform.position.y,
                    selected.transform.position.z
                )
            )
        )
        viewModelScope.launch(Dispatchers.IO) {
            val bytes = copyNode.modelFilePath?.let { path ->
                File(path).takeIf { it.exists() }?.readBytes()
            } ?: ProceduralMeshFactory.buildDefaultSphereGlb()

            withContext(Dispatchers.Main) {
                _uiState.update {
                    it.copy(
                        objects = it.objects + copyNode,
                        selectedObjectId = copyId
                    )
                }
                filamentController.loadGlbBytesForObject(copyNode, bytes)
                filamentController.updateSelectionGizmo(copyNode)
                physicsWorld.syncObjects(_uiState.value.objects)
                appendLog(LogLevel.INFO, "SCENE", "Duplicated ${selected.name} -> ${copyNode.name}")
            }
        }
    }

    fun deleteSelectedObject() {
        val selected = _uiState.value.selectedObject ?: return
        if (selected.isBuiltIn) {
            appendLog(LogLevel.WARNING, "SCENE", "Built-in node '${selected.name}' cannot be deleted; uncheck to disable.")
            return
        }
        filamentController.removeObjectAsset(selected.id)
        val remaining = _uiState.value.objects.filterNot { it.id == selected.id }
        val nextSelected = remaining.firstOrNull { it.type == SceneObjectType.GROUND } ?: remaining.firstOrNull()
        _uiState.update {
            it.copy(
                objects = remaining,
                selectedObjectId = nextSelected?.id
            )
        }
        filamentController.updateSelectionGizmo(nextSelected)
        physicsWorld.syncObjects(remaining)
        appendLog(LogLevel.INFO, "SCENE", "Deleted object '${selected.name}'")
    }

    fun spawnDefaultSphere(name: String = "PBR_Sphere") {
        val id = UUID.randomUUID().toString()
        val dir = File(getApplication<Application>().filesDir, "imported_models").apply { mkdirs() }
        val file = File(dir, "${name}_${System.currentTimeMillis()}.glb")
        val bytes = ProceduralMeshFactory.buildDefaultSphereGlb()
        file.writeBytes(bytes)

        val node = SceneObjectNode(
            id = id,
            name = name,
            type = SceneObjectType.MESH,
            isChecked = true,
            isVisible = true,
            transform = TransformData(Vec3(0f, 0f, -2.0f), Vec3(0f, 0f, 0f), Vec3(1f, 1f, 1f)),
            material = MaterialProperties("DefaultMaterial0.mat"),
            physics = PhysicsProperties(hasMeshCollider = true, hasRigidBody = true, isStatic = false, mass = 1.0f),
            modelFilePath = file.absolutePath,
            vertexCount = 609,
            triangleCount = 1120,
            isBuiltIn = false
        )
        _uiState.update {
            it.copy(
                objects = it.objects + node,
                selectedObjectId = id
            )
        }
        filamentController.loadGlbBytesForObject(node, bytes)
        filamentController.updateSelectionGizmo(node)
        physicsWorld.syncObjects(_uiState.value.objects)
        appendLog(LogLevel.INFO, "SCENE", "Spawned $name at (0, 0, -2.0) with DefaultMaterial0.mat")
    }

    fun importModelFromUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    importProgress = ImportProgressState(
                        isImporting = true,
                        fileName = uri.lastPathSegment ?: "Model",
                        stage = "Initializing importer...",
                        progress = 0.05f
                    )
                )
            }
            try {
                val result = ModelConverter.importFromUri(getApplication(), uri) { stage, prog ->
                    _uiState.update {
                        it.copy(
                            importProgress = it.importProgress.copy(
                                stage = stage,
                                progress = prog
                            )
                        )
                    }
                }
                val newId = UUID.randomUUID().toString()
                val node = SceneObjectNode(
                    id = newId,
                    name = result.displayName,
                    type = SceneObjectType.MESH,
                    isChecked = true,
                    isVisible = true,
                    transform = TransformData(Vec3(0f, 0f, 0f), Vec3(0f, 0f, 0f), Vec3(1f, 1f, 1f)),
                    material = MaterialProperties(
                        materialName = "DefaultMaterial0.mat",
                        hasCustomTexture = result.hasCustomMaterials
                    ),
                    physics = PhysicsProperties(
                        hasMeshCollider = true,
                        hasRigidBody = true,
                        isStatic = false,
                        mass = 1.2f
                    ),
                    modelFilePath = result.glbFile.absolutePath,
                    thumbnailPath = result.thumbnailFile.absolutePath,
                    vertexCount = result.vertexCount,
                    triangleCount = result.triangleCount,
                    isBuiltIn = false
                )

                val loaded = filamentController.loadGlbBytesForObject(node, result.glbBytes)
                if (loaded) {
                    _uiState.update {
                        it.copy(
                            objects = it.objects + node,
                            selectedObjectId = newId,
                            importProgress = ImportProgressState(),
                            statusBanner = "Imported ${result.displayName} (${result.triangleCount} tris)"
                        )
                    }
                    filamentController.updateSelectionGizmo(node)
                    filamentController.focusCameraOn(node.transform.position)
                    physicsWorld.syncObjects(_uiState.value.objects)
                    refreshFilesAndProjects()
                    appendLog(
                        LogLevel.INFO,
                        "IMPORTER",
                        "Imported '${result.displayName}' at (0,0,0) | ${result.vertexCount} verts, ${result.triangleCount} tris | MeshCollider + Rigidbody attached"
                    )
                } else {
                    _uiState.update {
                        it.copy(
                            importProgress = ImportProgressState(),
                            statusBanner = "Failed to load model into Filament"
                        )
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        importProgress = ImportProgressState(),
                        statusBanner = "Import error: ${e.message}"
                    )
                }
                appendLog(LogLevel.ERROR, "IMPORTER", "Model import failed: ${e.message}")
            }
        }
    }

    /**
     * Touch interaction from the 3D Viewport:
     * - Single-finger drag: moves selected MESH on XZ plane using ground-plane raycast (or orbits camera when built-in node selected)
     * - Two-finger pinch: scales selected MESH (or zooms camera)
     * - Two-finger twist: rotates selected MESH around Y axis
     */
    fun handleViewportSingleDrag(xPx: Float, yPx: Float, dxPx: Float, dyPx: Float) {
        if (_uiState.value.activeTopTab == TopEditorTab.GAME) {
            gameCamYawDeg = (gameCamYawDeg - dxPx * 0.30f) % 360f
            gameCamPitchDeg = (gameCamPitchDeg + dyPx * 0.20f).coerceIn(8f, 46f)
            return
        }

        val selected = _uiState.value.selectedObject
        if (selected != null && selected.type == SceneObjectType.MESH && _uiState.value.gizmoMode == GizmoMode.MOVE) {
            val hit = filamentController.raycastToPlane(xPx, yPx, selected.transform.position.y)
            if (hit != null) {
                val clampedHit = Vec3(
                    hit.x.coerceIn(-980f, 980f),
                    selected.transform.position.y,
                    hit.z.coerceIn(-980f, 980f)
                )
                updateSelectedTransform(selected.transform.copy(position = clampedHit))
                return
            }
        } else if (selected != null && selected.type == SceneObjectType.MESH && _uiState.value.gizmoMode == GizmoMode.ROTATE) {
            val newRot = selected.transform.rotation.copy(
                y = (selected.transform.rotation.y + dxPx * 0.45f) % 360f
            )
            updateSelectedTransform(selected.transform.copy(rotation = newRot))
            return
        } else if (selected != null && selected.type == SceneObjectType.MESH && _uiState.value.gizmoMode == GizmoMode.SCALE) {
            val factor = (1f - dyPx * 0.004f).coerceIn(0.85f, 1.15f)
            val s = selected.transform.scale
            updateSelectedTransform(
                selected.transform.copy(
                    scale = Vec3(
                        (s.x * factor).coerceIn(0.1f, 10f),
                        (s.y * factor).coerceIn(0.1f, 10f),
                        (s.z * factor).coerceIn(0.1f, 10f)
                    )
                )
            )
            return
        }

        // Orbit camera & refresh chunk culling when orbiting in Editor
        filamentController.orbitCamera(deltaYaw = -dxPx * 0.25f, deltaPitch = dyPx * 0.2f)
        triggerChunkStreamIfNeeded(force = false)
    }

    fun handleViewportTwoFingerTransform(zoomFactor: Float, twistDegrees: Float) {
        if (_uiState.value.activeTopTab == TopEditorTab.GAME) return
        val selected = _uiState.value.selectedObject
        if (selected != null && selected.type == SceneObjectType.MESH) {
            val s = selected.transform.scale
            val newScale = Vec3(
                (s.x * zoomFactor).coerceIn(0.1f, 12f),
                (s.y * zoomFactor).coerceIn(0.1f, 12f),
                (s.z * zoomFactor).coerceIn(0.1f, 12f)
            )
            val newRot = selected.transform.rotation.copy(
                y = (selected.transform.rotation.y + twistDegrees) % 360f
            )
            updateSelectedTransform(selected.transform.copy(scale = newScale, rotation = newRot))
        } else {
            filamentController.zoomCamera(zoomFactor)
        }
    }

    fun togglePhysicsSimulation(enable: Boolean? = null) {
        val next = enable ?: !_uiState.value.isPhysicsRunning
        if (next) {
            physicsWorld.syncObjects(_uiState.value.objects)
            physicsWorld.resetBodiesToSceneTransforms(_uiState.value.objects)
            physicsWorld.ensureWorldStaticColliders()
            physicsWorld.syncVehicleBodies(openWorldSim.vehicles)
            appendLog(LogLevel.PHYSICS, "BULLET", "Physics simulation STARTED (60Hz fixed step)")
        } else {
            physicsWorld.resetBodiesToSceneTransforms(_uiState.value.objects)
            appendLog(LogLevel.PHYSICS, "BULLET", "Physics simulation STOPPED")
        }
        _uiState.update { it.copy(isPhysicsRunning = next) }
    }

    private fun stepRuntimeSystems(dt: Float) {
        val state = _uiState.value
        if (state.activeTopTab == TopEditorTab.GAME) {
            beaconSpinDeg = (beaconSpinDeg + dt * 95f) % 360f
            val events = openWorldSim.step(
                dt = dt,
                joyX = state.joystickX,
                joyY = state.joystickY,
                cameraYawDeg = gameCamYawDeg
            )
            events.forEach { ev ->
                appendLog(LogLevel.INFO, ev.logTag, ev.logMessage)
                ev.banner?.let { b -> _uiState.update { it.copy(statusBanner = b) } }
            }

            // Smooth behind-car chase alignment while driving
            if (openWorldSim.player.drivingVehicleId != null) {
                val targetCamYaw = openWorldSim.player.yawDeg + 180f
                val delta = (((targetCamYaw - gameCamYawDeg + 540f) % 360f) - 180f)
                gameCamYawDeg = (gameCamYawDeg + delta * (dt * 3.0f).coerceAtMost(1f)) % 360f
            }

            syncOpenWorldEntitiesToFilament()
            filamentController.setThirdPersonCamera(
                targetPos = openWorldSim.player.position,
                lookYawDeg = gameCamYawDeg,
                pitchDeg = gameCamPitchDeg,
                isDriving = openWorldSim.player.drivingVehicleId != null
            )
            triggerChunkStreamIfNeeded(force = false)

            val activeCar = openWorldSim.vehicles.firstOrNull { it.id == openWorldSim.player.drivingVehicleId }
            val speedKmh = ((activeCar?.speedMps ?: 0f) * 3.6f).let { abs(it).roundToInt() }
            val policeCount = openWorldSim.vehicles.count { it.isPoliceCar } +
                openWorldSim.npcs.count { it.role == NpcRole.POLICE && !it.isDefeated }

            val simMission = openWorldSim.activeMission
            _uiState.update { cur ->
                val updatedMissions = if (simMission != null) {
                    cur.missions.map { m -> if (m.id == simMission.id) simMission else m }
                } else cur.missions
                cur.copy(
                    playerState = openWorldSim.player,
                    activeMission = simMission,
                    missions = updatedMissions,
                    worldVehicles = openWorldSim.vehicles.toList(),
                    worldNpcs = openWorldSim.npcs.toList(),
                    worldTelemetry = cur.worldTelemetry.copy(
                        currentZone = WorldZone.fromPosition(openWorldSim.player.position.x, openWorldSim.player.position.z),
                        activePoliceCount = policeCount,
                        vehicleSpeedKmh = speedKmh,
                        hornPulseCount = openWorldSim.getHornPulseCount()
                    )
                )
            }
        } else if (state.isPhysicsRunning) {
            val updates = physicsWorld.stepSimulation(dt)
            if (updates.isNotEmpty()) {
                _uiState.update { current ->
                    val newList = current.objects.map { obj ->
                        val u = updates[obj.id]
                        if (u != null) {
                            val newT = obj.transform.copy(position = u.first, rotation = u.second)
                            filamentController.applyTransformToAsset(obj.id, newT)
                            if (obj.id == current.selectedObjectId) {
                                filamentController.updateSelectionGizmo(obj.copy(transform = newT))
                            }
                            obj.copy(transform = newT)
                        } else obj
                    }
                    current.copy(objects = newList)
                }
            }
        }

        if (state.isTimelinePlaying && state.keyframes.isNotEmpty()) {
            val nextTime = (state.timelineSeconds + dt).let {
                if (it > state.timelineDurationSec) 0f else it
            }
            scrubTimeline(nextTime)
        }
    }

    private fun syncOpenWorldEntitiesToFilament() {
        if (!isOpenWorldAssetsReady || !filamentController.isReady()) return

        val kaluPlayer = openWorldSim.player
        val showKalu = kaluPlayer.drivingVehicleId == null
        // Sync Kalu Bhai SceneObjectNode ("builtin_kalu_bhai") directly
        val kaluNode = _uiState.value.objects.firstOrNull { it.id == "builtin_kalu_bhai" }
        if (kaluNode != null) {
            val jumpScale = if (kaluPlayer.isPunching) 1.08f else 1f
            val kaluTransform = TransformData(
                position = kaluPlayer.position,
                rotation = Vec3(0f, kaluPlayer.yawDeg, 0f),
                scale = Vec3(jumpScale, jumpScale, jumpScale)
            )
            filamentController.applyTransformToAsset("builtin_kalu_bhai", kaluTransform)
            val shouldRender = showKalu && kaluNode.isVisible && kaluNode.isChecked
            filamentController.syncObjectVisibility(kaluNode.copy(isVisible = shouldRender))
        }

        val activeDynamicIds = mutableSetOf<String>()

        openWorldSim.vehicles.forEach { v ->
            activeDynamicIds.add(v.id)
            if (!filamentController.hasDynamicAsset(v.id)) {
                val bytes = when (v.type) {
                    VehicleType.SPORTS_CAR -> cachedSportsCarGlb
                    VehicleType.SUV -> cachedSuvGlb
                    VehicleType.POLICE_CRUISER -> cachedPoliceCarGlb
                }
                if (bytes != null) {
                    filamentController.upsertDynamicGlb(v.id, bytes, v.position, v.yawDeg)
                }
            } else {
                filamentController.updateDynamicTransform(v.id, v.position, v.yawDeg)
            }
        }

        openWorldSim.npcs.forEach { npc ->
            if (npc.isDefeated) return@forEach
            activeDynamicIds.add(npc.id)
            if (!filamentController.hasDynamicAsset(npc.id)) {
                val bytes = when (npc.role) {
                    NpcRole.CIVILIAN -> cachedNpcCivGlb
                    NpcRole.SHOPKEEPER -> cachedNpcShopGlb
                    NpcRole.ENEMY -> cachedNpcEnemyGlb
                    NpcRole.POLICE -> cachedNpcPoliceGlb
                }
                if (bytes != null) {
                    filamentController.upsertDynamicGlb(npc.id, bytes, npc.position, npc.yawDeg)
                }
            } else {
                filamentController.updateDynamicTransform(npc.id, npc.position, npc.yawDeg)
            }
        }

        val activeM = openWorldSim.activeMission
        if (activeM != null && activeM.status == MissionStatus.ACTIVE) {
            activeM.checkpoints.filter { !it.isDone }.forEach { cp ->
                val beaconId = "beacon_${cp.id}"
                activeDynamicIds.add(beaconId)
                if (!filamentController.hasDynamicAsset(beaconId)) {
                    cachedBeaconGlb?.let { b ->
                        filamentController.upsertDynamicGlb(beaconId, b, cp.position, beaconSpinDeg, castShadows = false)
                    }
                } else {
                    filamentController.updateDynamicTransform(beaconId, cp.position, beaconSpinDeg)
                }
            }
        }

        (filamentController.dynamicAssetIds() - activeDynamicIds).forEach { staleId ->
            filamentController.removeDynamicAsset(staleId)
        }
    }

    private fun triggerChunkStreamIfNeeded(force: Boolean) {
        if (isChunkStreamingBusy || !filamentController.isReady()) return
        val focusPos = if (_uiState.value.activeTopTab == TopEditorTab.GAME) {
            openWorldSim.player.position
        } else {
            Vec3(filamentController.camTargetX, 0f, filamentController.camTargetZ)
        }
        val camYaw = filamentController.camYawDeg
        if (!force && !chunkStreamer.shouldRefresh(focusPos, camYaw)) return

        isChunkStreamingBusy = true
        val camPos = filamentController.getCameraWorldPosition()
        viewModelScope.launch {
            try {
                val delta = chunkStreamer.computeDelta(focusPos, camPos, camYaw)
                delta.chunksToUnload.forEach { key ->
                    filamentController.unloadChunkAsset(key)
                }
                delta.chunksToLoad.forEach { (coord, center, glbBytes) ->
                    filamentController.loadChunkAsset(coord.key, center, glbBytes)
                }
                delta.visibilityChanges.forEach { (key, visible) ->
                    filamentController.setChunkVisibility(key, visible)
                }
                _uiState.update {
                    it.copy(
                        worldTelemetry = it.worldTelemetry.copy(
                            currentZone = WorldZone.fromPosition(focusPos.x, focusPos.z),
                            activeChunkCount = delta.activeCount,
                            culledChunksCount = delta.culledCount,
                            activeLodLabel = delta.centerLod.label
                        )
                    )
                }
            } finally {
                isChunkStreamingBusy = false
            }
        }
    }

    // --- Kalu Bhai Game Controls & Mission Editor Actions ---

    fun setJoystickInput(x: Float, y: Float) {
        _uiState.update { it.copy(joystickX = x.coerceIn(-1f, 1f), joystickY = y.coerceIn(-1f, 1f)) }
    }

    fun onGameJump() {
        openWorldSim.jump()
    }

    fun onGameSetRun(running: Boolean) {
        openWorldSim.setRunning(running)
        _uiState.update { it.copy(playerState = openWorldSim.player) }
    }

    fun onGamePunch() {
        openWorldSim.punch()?.let { ev ->
            appendLog(LogLevel.INFO, ev.logTag, ev.logMessage)
            ev.banner?.let { b -> _uiState.update { it.copy(statusBanner = b) } }
        }
        _uiState.update { it.copy(playerState = openWorldSim.player, activeMission = openWorldSim.activeMission) }
    }

    fun onGameDriveToggle() {
        openWorldSim.toggleDriveNearestVehicle()?.let { ev ->
            appendLog(LogLevel.INFO, ev.logTag, ev.logMessage)
            ev.banner?.let { b -> _uiState.update { it.copy(statusBanner = b) } }
        }
        syncOpenWorldEntitiesToFilament()
        _uiState.update { it.copy(playerState = openWorldSim.player) }
    }

    fun onGameHorn() {
        openWorldSim.honkHorn()
    }

    fun onGameCycleRadio() {
        val ev = openWorldSim.cycleRadio()
        appendLog(LogLevel.INFO, ev.logTag, ev.logMessage)
        _uiState.update { it.copy(playerState = openWorldSim.player, statusBanner = ev.banner) }
    }

    fun selectMissionForEdit(missionId: String) {
        _uiState.update { it.copy(selectedMissionId = missionId) }
    }

    fun updateMissionDraft(updated: MissionDefinition) {
        _uiState.update { cur ->
            cur.copy(missions = cur.missions.map { if (it.id == updated.id) updated else it })
        }
    }

    fun createNewMission() {
        val id = "mission_custom_${System.currentTimeMillis() % 10000}"
        val newMission = MissionDefinition(
            id = id,
            title = "Garot Turf Takeover",
            description = "Defend Kalu Bhai territory and collect protection tribute.",
            type = MissionType.COLLECT_PROTECTION_MONEY,
            zone = WorldZone.VILLAGE,
            rewardCash = 6500,
            targetCount = 2,
            checkpoints = listOf(
                MissionCheckpoint("cp_${id}_1", "Village Chowk", Vec3(-95f, 0f, 95f)),
                MissionCheckpoint("cp_${id}_2", "Garot Mandi", Vec3(-165f, 0f, 145f))
            )
        )
        _uiState.update {
            it.copy(
                missions = it.missions + newMission,
                selectedMissionId = id,
                statusBanner = "Created mission '${newMission.title}'"
            )
        }
        appendLog(LogLevel.INFO, "MISSION", "Created custom mission '${newMission.title}'")
    }

    fun saveMissionsToJson() {
        viewModelScope.launch {
            val path = missionRepository.saveMissions(_uiState.value.projectName, _uiState.value.missions)
            refreshFilesAndProjects()
            _uiState.update { it.copy(statusBanner = "Saved $path") }
            appendLog(LogLevel.INFO, "STORAGE", "Missions exported to $path")
        }
    }

    fun startMissionAndPlay(mission: MissionDefinition) {
        val ev = openWorldSim.startMission(mission)
        appendLog(LogLevel.INFO, ev.logTag, ev.logMessage)
        _uiState.update { cur ->
            cur.copy(
                activeMission = openWorldSim.activeMission,
                missions = cur.missions.map { m -> if (m.id == mission.id) openWorldSim.activeMission ?: m else m },
                statusBanner = ev.banner
            )
        }
        if (_uiState.value.activeTopTab != TopEditorTab.GAME) {
            selectTopTab(TopEditorTab.GAME)
        } else {
            syncOpenWorldEntitiesToFilament()
        }
    }

    fun addKeyframeForSelected() {
        val selected = _uiState.value.selectedObject ?: return
        val kf = AnimationKeyframe(
            timeSec = _uiState.value.timelineSeconds,
            objectId = selected.id,
            objectName = selected.name,
            transform = selected.transform
        )
        _uiState.update {
            val filtered = it.keyframes.filterNot { k ->
                k.objectId == kf.objectId && kotlin.math.abs(k.timeSec - kf.timeSec) < 0.05f
            }
            it.copy(keyframes = (filtered + kf).sortedBy { k -> k.timeSec })
        }
        appendLog(LogLevel.INFO, "TIMELINE", "Keyframe added for ${selected.name} at ${String.format(Locale.US, "%.2fs", kf.timeSec)}")
    }

    fun toggleTimelinePlayback() {
        _uiState.update { it.copy(isTimelinePlaying = !it.isTimelinePlaying) }
    }

    fun scrubTimeline(timeSec: Float) {
        val clampedTime = timeSec.coerceIn(0f, _uiState.value.timelineDurationSec)
        val kfsByObj = _uiState.value.keyframes.groupBy { it.objectId }

        kfsByObj.forEach { (objId, list) ->
            if (list.isEmpty()) return@forEach
            val sorted = list.sortedBy { it.timeSec }
            val before = sorted.lastOrNull { it.timeSec <= clampedTime } ?: sorted.first()
            val after = sorted.firstOrNull { it.timeSec >= clampedTime } ?: sorted.last()
            val span = (after.timeSec - before.timeSec).coerceAtLeast(0.0001f)
            val t = if (before == after) 0f else ((clampedTime - before.timeSec) / span).coerceIn(0f, 1f)

            val interp = TransformData(
                position = lerpVec3(before.transform.position, after.transform.position, t),
                rotation = lerpVec3(before.transform.rotation, after.transform.rotation, t),
                scale = lerpVec3(before.transform.scale, after.transform.scale, t)
            )
            updateObject(objId) { it.copy(transform = interp) }?.let { updated ->
                filamentController.applyTransformToAsset(updated.id, interp)
                if (updated.id == _uiState.value.selectedObjectId) {
                    filamentController.updateSelectionGizmo(updated)
                }
            }
        }
        _uiState.update { it.copy(timelineSeconds = clampedTime) }
    }

    fun saveCurrentProject() {
        viewModelScope.launch {
            val state = _uiState.value
            val savedPath = repository.saveScene(state.projectName, state.objects, state.postProcessing)
            refreshFilesAndProjects()
            _uiState.update { it.copy(statusBanner = "Saved to $savedPath") }
            appendLog(LogLevel.INFO, "STORAGE", "Scene saved to $savedPath")
        }
    }

    fun openLoadProjectDialog(show: Boolean) {
        if (show) refreshFilesAndProjects()
        _uiState.update { it.copy(showLoadDialog = show) }
    }

    fun loadProject(projectName: String) {
        viewModelScope.launch {
            try {
                val loaded = repository.loadScene(projectName)
                // Remove existing non-builtin MESH assets from Filament
                _uiState.value.objects.filter { it.type == SceneObjectType.MESH }.forEach {
                    filamentController.removeObjectAsset(it.id)
                }
                // Apply loaded scene objects
                loaded.objects.forEach { node ->
                    if (node.type == SceneObjectType.MESH) {
                        val bytes = node.modelFilePath?.let { p -> File(p).takeIf { it.exists() }?.readBytes() }
                            ?: ProceduralMeshFactory.buildDefaultSphereGlb()
                        filamentController.loadGlbBytesForObject(node, bytes)
                    } else {
                        filamentController.syncObjectVisibility(node)
                    }
                }
                filamentController.applyPostProcessing(loaded.postProcessing)
                val firstSel = loaded.objects.firstOrNull { it.type == SceneObjectType.GROUND } ?: loaded.objects.firstOrNull()
                filamentController.updateSelectionGizmo(firstSel)
                physicsWorld.syncObjects(loaded.objects)

                _uiState.update {
                    it.copy(
                        projectName = loaded.projectName,
                        objects = loaded.objects,
                        postProcessing = loaded.postProcessing,
                        selectedObjectId = firstSel?.id,
                        showLoadDialog = false,
                        statusBanner = "Loaded project '${loaded.projectName}'"
                    )
                }
                appendLog(LogLevel.INFO, "STORAGE", "Loaded Scene.json from ${loaded.filePath}")
            } catch (e: Exception) {
                appendLog(LogLevel.ERROR, "STORAGE", "Failed to load '$projectName': ${e.message}")
                _uiState.update { it.copy(showLoadDialog = false, statusBanner = "Load failed: ${e.message}") }
            }
        }
    }

    fun executeTerminalCommand(rawCmd: String) {
        val cmd = rawCmd.trim()
        if (cmd.isEmpty()) return
        appendLog(LogLevel.INFO, "CMD", "> $cmd")

        val parts = cmd.split(Regex("\\s+"))
        when (parts[0].lowercase()) {
            "help" -> appendLog(LogLevel.INFO, "CMD", "Commands: help, clear, spawn sphere, save, physics on/off, fps")
            "clear" -> _uiState.update { it.copy(logs = emptyList()) }
            "fps" -> appendLog(LogLevel.RENDER, "PERF", "Current Viewport FPS: ${_uiState.value.fps}")
            "save" -> saveCurrentProject()
            "physics" -> {
                val enable = parts.getOrNull(1)?.lowercase() != "off"
                togglePhysicsSimulation(enable)
            }
            "spawn" -> spawnDefaultSphere(parts.getOrNull(1) ?: "SpawnedOrb")
            else -> appendLog(LogLevel.WARNING, "CMD", "Unknown command '$cmd'. Type 'help'.")
        }
    }

    fun updateScriptSource(newSource: String) {
        _uiState.update { it.copy(scriptSource = newSource) }
    }

    fun runCodingScript() {
        val lines = _uiState.value.scriptSource.lines()
        appendLog(LogLevel.INFO, "SCRIPT", "Executing Codificação script...")
        lines.forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("//")) return@forEach

            val callMatch = Regex("^(\\w+)\\((.*)\\)$").find(line) ?: return@forEach
            val fn = callMatch.groupValues[1]
            val args = callMatch.groupValues[2].split(",").map { it.trim().trim('"') }

            when (fn) {
                "log" -> appendLog(LogLevel.INFO, "SCRIPT", args.joinToString(", "))
                "spawnSphere" -> spawnDefaultSphere(args.getOrNull(0)?.ifBlank { "ScriptOrb" } ?: "ScriptOrb")
                "move" -> {
                    val target = _uiState.value.objects.firstOrNull { it.name == args.getOrNull(0) }
                    if (target != null && args.size >= 4) {
                        val pos = Vec3(
                            args[1].toFloatOrNull() ?: target.transform.position.x,
                            args[2].toFloatOrNull() ?: target.transform.position.y,
                            args[3].toFloatOrNull() ?: target.transform.position.z
                        )
                        updateObject(target.id) { it.copy(transform = it.transform.copy(position = pos)) }?.let {
                            filamentController.applyTransformToAsset(it.id, it.transform)
                            physicsWorld.updateBodyTransformFromEditor(it)
                        }
                    }
                }
                "rotate" -> {
                    val target = _uiState.value.objects.firstOrNull { it.name == args.getOrNull(0) }
                    if (target != null && args.size >= 4) {
                        val rot = Vec3(
                            args[1].toFloatOrNull() ?: target.transform.rotation.x,
                            args[2].toFloatOrNull() ?: target.transform.rotation.y,
                            args[3].toFloatOrNull() ?: target.transform.rotation.z
                        )
                        updateObject(target.id) { it.copy(transform = it.transform.copy(rotation = rot)) }?.let {
                            filamentController.applyTransformToAsset(it.id, it.transform)
                        }
                    }
                }
                "scale" -> {
                    val target = _uiState.value.objects.firstOrNull { it.name == args.getOrNull(0) }
                    if (target != null && args.size >= 4) {
                        val scl = Vec3(
                            (args[1].toFloatOrNull() ?: 1f).coerceAtLeast(0.05f),
                            (args[2].toFloatOrNull() ?: 1f).coerceAtLeast(0.05f),
                            (args[3].toFloatOrNull() ?: 1f).coerceAtLeast(0.05f)
                        )
                        updateObject(target.id) { it.copy(transform = it.transform.copy(scale = scl)) }?.let {
                            filamentController.applyTransformToAsset(it.id, it.transform)
                        }
                    }
                }
                "physics" -> {
                    val target = _uiState.value.objects.firstOrNull { it.name == args.getOrNull(0) }
                    val enabled = args.getOrNull(1)?.toBooleanStrictOrNull() ?: true
                    if (target != null) {
                        updateObject(target.id) {
                            it.copy(physics = it.physics.copy(hasRigidBody = enabled, isStatic = !enabled))
                        }?.let {
                            physicsWorld.syncObjects(_uiState.value.objects)
                            physicsWorld.addBodyForObject(it)
                        }
                    }
                }
            }
        }
        _uiState.update { it.copy(statusBanner = "Script executed successfully") }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    private fun refreshFilesAndProjects() {
        viewModelScope.launch {
            val files = repository.listProjectFiles(_uiState.value.projectName)
            val projs = repository.listSavedProjects()
            _uiState.update { it.copy(projectFiles = files, savedProjects = projs) }
        }
    }

    private fun updateObject(id: String, transform: (SceneObjectNode) -> SceneObjectNode): SceneObjectNode? {
        var result: SceneObjectNode? = null
        _uiState.update { current ->
            val updatedList = current.objects.map {
                if (it.id == id) {
                    val next = transform(it)
                    result = next
                    next
                } else it
            }
            current.copy(objects = updatedList)
        }
        return result
    }

    private fun appendLog(level: LogLevel, tag: String, message: String) {
        val entry = TerminalLogEntry(
            timestamp = nowStr(),
            level = level,
            tag = tag,
            message = message
        )
        _uiState.update { it.copy(logs = (it.logs + entry).takeLast(120)) }
    }

    private fun nowStr(): String = timeFormat.format(Date())

    private fun lerpVec3(a: Vec3, b: Vec3, t: Float): Vec3 = Vec3(
        a.x + (b.x - a.x) * t,
        a.y + (b.y - a.y) * t,
        a.z + (b.z - a.z) * t
    )

    override fun onCleared() {
        super.onCleared()
        audioEngine.release()
        chunkStreamer.clear()
        filamentController.destroy()
        physicsWorld.destroy()
    }
}
