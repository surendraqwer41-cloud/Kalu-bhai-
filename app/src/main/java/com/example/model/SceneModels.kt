package com.example.model

import java.util.UUID

data class Vec3(
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f
)

data class TransformData(
    val position: Vec3 = Vec3(0f, 0f, 0f),
    val rotation: Vec3 = Vec3(0f, 0f, 0f),
    val scale: Vec3 = Vec3(1f, 1f, 1f)
)

data class MaterialProperties(
    val materialName: String = "DefaultMaterial0.mat",
    val albedoHex: Long = 0xFF1A73E8,
    val metallic: Float = 0.35f,
    val roughness: Float = 0.28f,
    val normalStrength: Float = 1.0f,
    val aoStrength: Float = 1.0f,
    val emissiveIntensity: Float = 0.0f,
    val hasCustomTexture: Boolean = false
)

data class PhysicsProperties(
    val hasMeshCollider: Boolean = true,
    val hasRigidBody: Boolean = false,
    val isStatic: Boolean = true,
    val mass: Float = 1.0f,
    val restitution: Float = 0.25f,
    val friction: Float = 0.6f
)

enum class SceneObjectType {
    POST_PROCESSING,
    GROUND,
    ENVIRONMENT,
    SPEC_CAMERA,
    CAMERA,
    SPEC_UI,
    MESH,
    LIGHT
}

data class SceneObjectNode(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val type: SceneObjectType,
    val isChecked: Boolean = true,
    val isVisible: Boolean = true,
    val transform: TransformData = TransformData(),
    val material: MaterialProperties = MaterialProperties(),
    val physics: PhysicsProperties = PhysicsProperties(),
    val modelFilePath: String? = null,
    val thumbnailPath: String? = null,
    val vertexCount: Int = 0,
    val triangleCount: Int = 0,
    val isBuiltIn: Boolean = false,
    val castShadows: Boolean = true,
    val receiveShadows: Boolean = true
)

data class PostProcessingConfig(
    val bloomEnabled: Boolean = true,
    val bloomStrength: Float = 0.30f,
    val ssaoEnabled: Boolean = true,
    val acesToneMapping: Boolean = true,
    val fogEnabled: Boolean = true,
    val fogDistance: Float = 95.0f,
    val fogDensity: Float = 0.012f,
    val shadowMapSize: Int = 2048,
    val pcfShadows: Boolean = true
)

enum class TopEditorTab(val label: String) {
    EDITOR_3D("3D Editor"),
    GAME("Game"),
    CODING("Codificação")
}

enum class RightPanelTab(val label: String) {
    PROPERTIES("Properties"),
    FILES("Files")
}

enum class BottomPanelTab(val label: String) {
    TERMINAL("Terminal"),
    ANIMATION_TIMELINE("AnimationTimeLine")
}

enum class GizmoMode(val label: String) {
    MOVE("Move"),
    ROTATE("Rotate"),
    SCALE("Scale")
}

enum class LogLevel {
    INFO,
    RENDER,
    PHYSICS,
    WARNING,
    ERROR
}

data class TerminalLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: String,
    val level: LogLevel,
    val tag: String,
    val message: String
)

data class AnimationKeyframe(
    val id: String = UUID.randomUUID().toString(),
    val timeSec: Float,
    val objectId: String,
    val objectName: String,
    val transform: TransformData
)

data class ImportProgressState(
    val isImporting: Boolean = false,
    val fileName: String = "",
    val stage: String = "",
    val progress: Float = 0f
)

data class ProjectFileEntry(
    val name: String,
    val path: String,
    val extension: String,
    val sizeBytes: Long,
    val thumbnailPath: String? = null
)
