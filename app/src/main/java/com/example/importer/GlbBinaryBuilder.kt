package com.example.importer

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin glTF 2.0 (.glb) binary builder.
 * Produces spec-compliant GLB buffers consumed natively by Google Filament gltfio AssetLoader.
 */
object GlbBinaryBuilder {

    data class PbrMaterialSpec(
        val name: String = "DefaultMaterial0.mat",
        val baseColor: FloatArray = floatArrayOf(0.102f, 0.451f, 0.910f, 1.0f), // #1A73E8
        val metallic: Float = 0.35f,
        val roughness: Float = 0.28f,
        val emissive: FloatArray = floatArrayOf(0f, 0f, 0f),
        val doubleSided: Boolean = true,
        val pngTextureBytes: ByteArray? = null,
        val normalPngBytes: ByteArray? = null
    )

    data class MeshPrimitiveSpec(
        val positions: FloatArray,
        val normals: FloatArray,
        val uvs: FloatArray,
        val indices: IntArray,
        val materialIndex: Int = 0,
        val mode: Int = 4 // 4 = TRIANGLES, 1 = LINES
    )

    data class MeshPartSpec(
        val name: String,
        val primitives: List<MeshPrimitiveSpec>,
        val translation: FloatArray? = null
    )

    fun buildSingleMeshGlb(
        meshName: String,
        positions: FloatArray,
        normals: FloatArray,
        uvs: FloatArray,
        indices: IntArray,
        material: PbrMaterialSpec
    ): ByteArray {
        val part = MeshPartSpec(
            name = meshName,
            primitives = listOf(
                MeshPrimitiveSpec(
                    positions = positions,
                    normals = normals,
                    uvs = uvs,
                    indices = indices,
                    materialIndex = 0
                )
            )
        )
        return buildSceneGlb(listOf(part), listOf(material))
    }

    fun buildSceneGlb(
        parts: List<MeshPartSpec>,
        materials: List<PbrMaterialSpec>
    ): ByteArray {
        val binStream = ByteArrayOutputStream()
        val bufferViews = JSONArray()
        val accessors = JSONArray()
        val images = JSONArray()
        val textures = JSONArray()
        val samplers = JSONArray()
        val jsonMaterials = JSONArray()
        val jsonMeshes = JSONArray()
        val jsonNodes = JSONArray()
        val rootNodeIndices = JSONArray()

        fun align4() {
            val rem = binStream.size() % 4
            if (rem != 0) {
                repeat(4 - rem) { binStream.write(0) }
            }
        }

        fun appendBytes(bytes: ByteArray, target: Int? = null): Int {
            align4()
            val offset = binStream.size()
            binStream.write(bytes)
            val bv = JSONObject()
                .put("buffer", 0)
                .put("byteOffset", offset)
                .put("byteLength", bytes.size)
            if (target != null) bv.put("target", target)
            val idx = bufferViews.length()
            bufferViews.put(bv)
            return idx
        }

        fun appendFloatArray(data: FloatArray, target: Int): Int {
            val bb = ByteBuffer.allocate(data.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            bb.asFloatBuffer().put(data)
            return appendBytes(bb.array(), target)
        }

        fun appendIntArray(data: IntArray, target: Int): Int {
            val bb = ByteBuffer.allocate(data.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            bb.asIntBuffer().put(data)
            return appendBytes(bb.array(), target)
        }

        val hasAnyTexture = materials.any { it.pngTextureBytes != null || it.normalPngBytes != null }
        if (hasAnyTexture) {
            samplers.put(
                JSONObject()
                    .put("magFilter", 9729) // LINEAR
                    .put("minFilter", 9987) // LINEAR_MIPMAP_LINEAR
                    .put("wrapS", 10497) // REPEAT
                    .put("wrapT", 10497) // REPEAT
            )
        }

        // Build Materials & embedded textures
        materials.forEach { mat ->
            val pbr = JSONObject()
                .put("baseColorFactor", JSONArray().apply {
                    mat.baseColor.forEach { put(it.toDouble()) }
                })
                .put("metallicFactor", mat.metallic.toDouble())
                .put("roughnessFactor", mat.roughness.toDouble())

            if (mat.pngTextureBytes != null) {
                val imgBvIdx = appendBytes(mat.pngTextureBytes)
                val imgIdx = images.length()
                images.put(
                    JSONObject()
                        .put("bufferView", imgBvIdx)
                        .put("mimeType", "image/png")
                )
                val texIdx = textures.length()
                textures.put(
                    JSONObject()
                        .put("sampler", 0)
                        .put("source", imgIdx)
                )
                pbr.put("baseColorTexture", JSONObject().put("index", texIdx))
            }

            val matObj = JSONObject()
                .put("name", mat.name)
                .put("pbrMetallicRoughness", pbr)
                .put("doubleSided", mat.doubleSided)

            if (mat.normalPngBytes != null) {
                val nBvIdx = appendBytes(mat.normalPngBytes)
                val imgIdx = images.length()
                images.put(
                    JSONObject()
                        .put("bufferView", nBvIdx)
                        .put("mimeType", "image/png")
                )
                val texIdx = textures.length()
                textures.put(
                    JSONObject()
                        .put("sampler", 0)
                        .put("source", imgIdx)
                )
                matObj.put("normalTexture", JSONObject().put("index", texIdx))
            }

            if (mat.emissive.any { it > 0.001f }) {
                matObj.put("emissiveFactor", JSONArray().apply {
                    mat.emissive.forEach { put(it.toDouble()) }
                })
            }

            jsonMaterials.put(matObj)
        }

        // Build Meshes & Nodes
        parts.forEachIndexed { partIdx, part ->
            val primArray = JSONArray()
            part.primitives.forEach { prim ->
                val vertexCount = prim.positions.size / 3
                if (vertexCount == 0 || prim.indices.isEmpty()) return@forEach

                // Compute bounding box for POSITION accessor (required by glTF 2.0)
                var minX = Float.POSITIVE_INFINITY
                var minY = Float.POSITIVE_INFINITY
                var minZ = Float.POSITIVE_INFINITY
                var maxX = Float.NEGATIVE_INFINITY
                var maxY = Float.NEGATIVE_INFINITY
                var maxZ = Float.NEGATIVE_INFINITY
                for (i in 0 until vertexCount) {
                    val x = prim.positions[i * 3]
                    val y = prim.positions[i * 3 + 1]
                    val z = prim.positions[i * 3 + 2]
                    minX = min(minX, x)
                    minY = min(minY, y)
                    minZ = min(minZ, z)
                    maxX = max(maxX, x)
                    maxY = max(maxY, y)
                    maxZ = max(maxZ, z)
                }

                val posBv = appendFloatArray(prim.positions, 34962) // ARRAY_BUFFER
                val posAccIdx = accessors.length()
                accessors.put(
                    JSONObject()
                        .put("bufferView", posBv)
                        .put("componentType", 5126) // FLOAT
                        .put("count", vertexCount)
                        .put("type", "VEC3")
                        .put("min", JSONArray().put(minX.toDouble()).put(minY.toDouble()).put(minZ.toDouble()))
                        .put("max", JSONArray().put(maxX.toDouble()).put(maxY.toDouble()).put(maxZ.toDouble()))
                )

                val normBv = appendFloatArray(prim.normals, 34962)
                val normAccIdx = accessors.length()
                accessors.put(
                    JSONObject()
                        .put("bufferView", normBv)
                        .put("componentType", 5126)
                        .put("count", vertexCount)
                        .put("type", "VEC3")
                )

                val uvBv = appendFloatArray(prim.uvs, 34962)
                val uvAccIdx = accessors.length()
                accessors.put(
                    JSONObject()
                        .put("bufferView", uvBv)
                        .put("componentType", 5126)
                        .put("count", vertexCount)
                        .put("type", "VEC2")
                )

                val idxBv = appendIntArray(prim.indices, 34963) // ELEMENT_ARRAY_BUFFER
                val idxAccIdx = accessors.length()
                accessors.put(
                    JSONObject()
                        .put("bufferView", idxBv)
                        .put("componentType", 5125) // UNSIGNED_INT
                        .put("count", prim.indices.size)
                        .put("type", "SCALAR")
                )

                val attributes = JSONObject()
                    .put("POSITION", posAccIdx)
                    .put("NORMAL", normAccIdx)
                    .put("TEXCOORD_0", uvAccIdx)

                primArray.put(
                    JSONObject()
                        .put("attributes", attributes)
                        .put("indices", idxAccIdx)
                        .put("material", prim.materialIndex)
                        .put("mode", prim.mode)
                )
            }

            if (primArray.length() > 0) {
                val meshIdx = jsonMeshes.length()
                jsonMeshes.put(
                    JSONObject()
                        .put("name", part.name)
                        .put("primitives", primArray)
                )
                val nodeObj = JSONObject()
                    .put("name", part.name)
                    .put("mesh", meshIdx)
                if (part.translation != null && part.translation.size == 3) {
                    nodeObj.put(
                        "translation",
                        JSONArray()
                            .put(part.translation[0].toDouble())
                            .put(part.translation[1].toDouble())
                            .put(part.translation[2].toDouble())
                    )
                }
                val nodeIdx = jsonNodes.length()
                jsonNodes.put(nodeObj)
                rootNodeIndices.put(nodeIdx)
            }
        }

        align4()
        val binBytes = binStream.toByteArray()

        val rootJson = JSONObject()
            .put("asset", JSONObject().put("version", "2.0").put("generator", "Surendra Engine PRO 1.50"))
            .put("scene", 0)
            .put("scenes", JSONArray().put(JSONObject().put("nodes", rootNodeIndices)))
            .put("nodes", jsonNodes)
            .put("meshes", jsonMeshes)
            .put("materials", jsonMaterials)
            .put("bufferViews", bufferViews)
            .put("accessors", accessors)
            .put("buffers", JSONArray().put(JSONObject().put("byteLength", binBytes.size)))

        if (images.length() > 0) rootJson.put("images", images)
        if (textures.length() > 0) rootJson.put("textures", textures)
        if (samplers.length() > 0) rootJson.put("samplers", samplers)

        val rawJsonBytes = rootJson.toString().replace("\\/", "/").toByteArray(StandardCharsets.UTF_8)
        val jsonPad = (4 - (rawJsonBytes.size % 4)) % 4
        val paddedJsonSize = rawJsonBytes.size + jsonPad

        val totalSize = 12 + 8 + paddedJsonSize + 8 + binBytes.size
        val out = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        // GLB Header
        out.putInt(0x46546C67) // 'glTF'
        out.putInt(2)          // version
        out.putInt(totalSize)
        // JSON Chunk
        out.putInt(paddedJsonSize)
        out.putInt(0x4E4F534A) // 'JSON'
        out.put(rawJsonBytes)
        repeat(jsonPad) { out.put(0x20.toByte()) } // space padding
        // BIN Chunk
        out.putInt(binBytes.size)
        out.putInt(0x004E4942) // 'BIN\0'
        out.put(binBytes)

        return out.array()
    }
}
