package com.example.storage

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.model.MaterialProperties
import com.example.model.PhysicsProperties
import com.example.model.PostProcessingConfig
import com.example.model.ProjectFileEntry
import com.example.model.SceneObjectNode
import com.example.model.SceneObjectType
import com.example.model.TransformData
import com.example.model.Vec3
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persists and restores Surendra Engine PRO projects as Scene.json inside
 * /Documents/SurendraEngine/Projects/<ProjectName>/Scene.json
 * (and MediaStore Documents mirror on API 29+ for user-accessible Files app visibility).
 */
class ProjectRepository(private val context: Context) {

    data class LoadedSceneData(
        val projectName: String,
        val objects: List<SceneObjectNode>,
        val postProcessing: PostProcessingConfig,
        val filePath: String
    )

    fun getProjectsRootDir(): File {
        val publicDocs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        val target = File(publicDocs, "SurendraEngine/Projects")
        return try {
            if (!target.exists()) target.mkdirs()
            if (target.canWrite()) target else fallbackProjectsDir()
        } catch (_: Exception) {
            fallbackProjectsDir()
        }
    }

    private fun fallbackProjectsDir(): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
        return File(base, "SurendraEngine/Projects").apply { mkdirs() }
    }

    suspend fun saveScene(
        projectName: String,
        objects: List<SceneObjectNode>,
        postProcessing: PostProcessingConfig
    ): String = withContext(Dispatchers.IO) {
        val safeName = projectName.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "GothicScene" }
        val json = serializeScene(safeName, objects, postProcessing)
        val jsonString = json.toString(2)

        // Write to internal mirror for guaranteed deterministic read-back
        val internalProjDir = File(fallbackProjectsDir(), safeName).apply { mkdirs() }
        val internalSceneFile = File(internalProjDir, "Scene.json")
        internalSceneFile.writeText(jsonString)

        // Also write to public /Documents/SurendraEngine/Projects/<ProjectName>/Scene.json
        val displayPath = "/Documents/SurendraEngine/Projects/$safeName/Scene.json"
        runCatching {
            val publicDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                "SurendraEngine/Projects/$safeName"
            )
            if (publicDir.exists() || publicDir.mkdirs()) {
                val outFile = File(publicDir, "Scene.json")
                outFile.writeText(jsonString)
            }
        }

        // Publish via MediaStore Downloads/Documents on Android 10+ so it shows in system Files
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "${safeName}_Scene.json")
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                    put(
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        "${Environment.DIRECTORY_DOCUMENTS}/SurendraEngine/Projects/$safeName"
                    )
                }
                val resolver = context.contentResolver
                resolver.insert(MediaStore.Files.getContentUri("external"), values)?.let { uri ->
                    resolver.openOutputStream(uri)?.use { os ->
                        os.write(jsonString.toByteArray())
                    }
                }
            }
        }

        displayPath
    }

    suspend fun listSavedProjects(): List<String> = withContext(Dispatchers.IO) {
        val names = linkedSetOf<String>()
        listOf(fallbackProjectsDir(), getProjectsRootDir()).forEach { root ->
            root.listFiles()?.filter { it.isDirectory && File(it, "Scene.json").exists() }
                ?.forEach { names.add(it.name) }
        }
        names.toList().sorted()
    }

    suspend fun loadScene(projectName: String): LoadedSceneData = withContext(Dispatchers.IO) {
        val candidatePublic = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            "SurendraEngine/Projects/$projectName/Scene.json"
        )
        val candidateInternal = File(fallbackProjectsDir(), "$projectName/Scene.json")
        val targetFile = when {
            candidateInternal.exists() -> candidateInternal
            candidatePublic.exists() -> candidatePublic
            else -> throw IllegalStateException("Scene.json not found for project $projectName")
        }

        val root = JSONObject(targetFile.readText())
        val postJson = root.optJSONObject("postProcessing") ?: JSONObject()
        val postConfig = PostProcessingConfig(
            bloomEnabled = postJson.optBoolean("bloomEnabled", true),
            bloomStrength = postJson.optDouble("bloomStrength", 0.30).toFloat(),
            ssaoEnabled = postJson.optBoolean("ssaoEnabled", true),
            acesToneMapping = postJson.optBoolean("acesToneMapping", true),
            fogEnabled = postJson.optBoolean("fogEnabled", true),
            fogDistance = postJson.optDouble("fogDistance", 6.0).toFloat(),
            fogDensity = postJson.optDouble("fogDensity", 0.14).toFloat(),
            shadowMapSize = postJson.optInt("shadowMapSize", 2048),
            pcfShadows = postJson.optBoolean("pcfShadows", true)
        )

        val arr = root.getJSONArray("objects")
        val objects = ArrayList<SceneObjectNode>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val tObj = o.getJSONObject("transform")
            val pos = parseVec3(tObj.getJSONObject("position"), Vec3())
            val rot = parseVec3(tObj.getJSONObject("rotation"), Vec3())
            val scl = parseVec3(tObj.getJSONObject("scale"), Vec3(1f, 1f, 1f))

            val mObj = o.getJSONObject("material")
            val pObj = o.optJSONObject("physics") ?: JSONObject()

            objects.add(
                SceneObjectNode(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    type = SceneObjectType.valueOf(o.getString("type")),
                    isChecked = o.optBoolean("isChecked", true),
                    isVisible = o.optBoolean("isVisible", true),
                    transform = TransformData(pos, rot, scl),
                    material = MaterialProperties(
                        materialName = mObj.optString("materialName", "DefaultMaterial0.mat"),
                        albedoHex = mObj.optLong("albedoHex", 0xFF1A73E8),
                        metallic = mObj.optDouble("metallic", 0.35).toFloat(),
                        roughness = mObj.optDouble("roughness", 0.28).toFloat(),
                        normalStrength = mObj.optDouble("normalStrength", 1.0).toFloat(),
                        aoStrength = mObj.optDouble("aoStrength", 1.0).toFloat(),
                        emissiveIntensity = mObj.optDouble("emissiveIntensity", 0.0).toFloat(),
                        hasCustomTexture = mObj.optBoolean("hasCustomTexture", false)
                    ),
                    physics = PhysicsProperties(
                        hasMeshCollider = pObj.optBoolean("hasMeshCollider", true),
                        hasRigidBody = pObj.optBoolean("hasRigidBody", false),
                        isStatic = pObj.optBoolean("isStatic", true),
                        mass = pObj.optDouble("mass", 1.0).toFloat(),
                        restitution = pObj.optDouble("restitution", 0.25).toFloat(),
                        friction = pObj.optDouble("friction", 0.6).toFloat()
                    ),
                    modelFilePath = o.optString("modelFilePath").takeIf { it.isNotBlank() && it != "null" },
                    thumbnailPath = o.optString("thumbnailPath").takeIf { it.isNotBlank() && it != "null" },
                    vertexCount = o.optInt("vertexCount", 0),
                    triangleCount = o.optInt("triangleCount", 0),
                    isBuiltIn = o.optBoolean("isBuiltIn", false),
                    castShadows = o.optBoolean("castShadows", true),
                    receiveShadows = o.optBoolean("receiveShadows", true)
                )
            )
        }

        LoadedSceneData(
            projectName = root.optString("projectName", projectName),
            objects = objects,
            postProcessing = postConfig,
            filePath = targetFile.absolutePath
        )
    }

    suspend fun listProjectFiles(projectName: String): List<ProjectFileEntry> = withContext(Dispatchers.IO) {
        val list = mutableListOf<ProjectFileEntry>()
        list.add(ProjectFileEntry("DefaultMaterial0.mat", "internal://DefaultMaterial0.mat", "mat", 1024L))
        list.add(ProjectFileEntry("GothicCorridor.glb", "procedural://GothicCorridor.glb", "glb", 48200L))

        val projDir = File(fallbackProjectsDir(), projectName)
        if (projDir.exists()) {
            projDir.listFiles()?.forEach { f ->
                list.add(
                    ProjectFileEntry(
                        name = f.name,
                        path = f.absolutePath,
                        extension = f.extension.lowercase(),
                        sizeBytes = f.length()
                    )
                )
            }
        }
        val modelsDir = File(context.filesDir, "imported_models")
        if (modelsDir.exists()) {
            modelsDir.listFiles()?.forEach { f ->
                val thumb = File(context.filesDir, "thumbnails/${f.nameWithoutExtension}.png")
                list.add(
                    ProjectFileEntry(
                        name = f.name,
                        path = f.absolutePath,
                        extension = f.extension.lowercase(),
                        sizeBytes = f.length(),
                        thumbnailPath = thumb.takeIf { it.exists() }?.absolutePath
                    )
                )
            }
        }
        list
    }

    private fun serializeScene(
        projectName: String,
        objects: List<SceneObjectNode>,
        post: PostProcessingConfig
    ): JSONObject {
        val arr = JSONArray()
        objects.forEach { o ->
            arr.put(
                JSONObject()
                    .put("id", o.id)
                    .put("name", o.name)
                    .put("type", o.type.name)
                    .put("isChecked", o.isChecked)
                    .put("isVisible", o.isVisible)
                    .put("isBuiltIn", o.isBuiltIn)
                    .put("modelFilePath", o.modelFilePath ?: JSONObject.NULL)
                    .put("thumbnailPath", o.thumbnailPath ?: JSONObject.NULL)
                    .put("vertexCount", o.vertexCount)
                    .put("triangleCount", o.triangleCount)
                    .put("castShadows", o.castShadows)
                    .put("receiveShadows", o.receiveShadows)
                    .put(
                        "transform",
                        JSONObject()
                            .put("position", vec3ToJson(o.transform.position))
                            .put("rotation", vec3ToJson(o.transform.rotation))
                            .put("scale", vec3ToJson(o.transform.scale))
                    )
                    .put(
                        "material",
                        JSONObject()
                            .put("materialName", o.material.materialName)
                            .put("albedoHex", o.material.albedoHex)
                            .put("metallic", o.material.metallic.toDouble())
                            .put("roughness", o.material.roughness.toDouble())
                            .put("normalStrength", o.material.normalStrength.toDouble())
                            .put("aoStrength", o.material.aoStrength.toDouble())
                            .put("emissiveIntensity", o.material.emissiveIntensity.toDouble())
                            .put("hasCustomTexture", o.material.hasCustomTexture)
                    )
                    .put(
                        "physics",
                        JSONObject()
                            .put("hasMeshCollider", o.physics.hasMeshCollider)
                            .put("hasRigidBody", o.physics.hasRigidBody)
                            .put("isStatic", o.physics.isStatic)
                            .put("mass", o.physics.mass.toDouble())
                            .put("restitution", o.physics.restitution.toDouble())
                            .put("friction", o.physics.friction.toDouble())
                    )
            )
        }

        return JSONObject()
            .put("engine", "Surendra Engine PRO")
            .put("version", "2.0")
            .put("projectName", projectName)
            .put("savedAtEpochMs", System.currentTimeMillis())
            .put(
                "postProcessing",
                JSONObject()
                    .put("bloomEnabled", post.bloomEnabled)
                    .put("bloomStrength", post.bloomStrength.toDouble())
                    .put("ssaoEnabled", post.ssaoEnabled)
                    .put("acesToneMapping", post.acesToneMapping)
                    .put("fogEnabled", post.fogEnabled)
                    .put("fogDistance", post.fogDistance.toDouble())
                    .put("fogDensity", post.fogDensity.toDouble())
                    .put("shadowMapSize", post.shadowMapSize)
                    .put("pcfShadows", post.pcfShadows)
            )
            .put("objects", arr)
    }

    private fun vec3ToJson(v: Vec3): JSONObject =
        JSONObject()
            .put("x", v.x.toDouble())
            .put("y", v.y.toDouble())
            .put("z", v.z.toDouble())

    private fun parseVec3(obj: JSONObject, fallback: Vec3): Vec3 =
        Vec3(
            x = obj.optDouble("x", fallback.x.toDouble()).toFloat(),
            y = obj.optDouble("y", fallback.y.toDouble()).toFloat(),
            z = obj.optDouble("z", fallback.z.toDouble()).toFloat()
        )
}
