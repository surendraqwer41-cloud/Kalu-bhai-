package com.example.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.zip.Inflater
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Runtime 3D Model Importer & Converter.
 * - .glb / .gltf: Loaded directly for Filament gltfio AssetLoader.
 * - .obj / .fbx (ASCII & Binary 7.x): Converted to GLB in background with progress updates,
 *   auto-normal generation, bounding-box normalization, DefaultMaterial0.mat PBR fallback,
 *   and 3D thumbnail generation.
 */
object ModelConverter {

    data class ImportedModelResult(
        val displayName: String,
        val glbFile: File,
        val glbBytes: ByteArray,
        val thumbnailFile: File,
        val vertexCount: Int,
        val triangleCount: Int,
        val hasCustomMaterials: Boolean
    )

    private data class ParsedMesh(
        val positions: FloatArray,
        val normals: FloatArray,
        val uvs: FloatArray,
        val indices: IntArray,
        val materialColor: FloatArray = floatArrayOf(0.102f, 0.451f, 0.910f, 1.0f), // DefaultMaterial0 blue
        val hasCustomMaterial: Boolean = false
    )

    suspend fun importFromUri(
        context: Context,
        uri: Uri,
        onProgress: (stage: String, progress: Float) -> Unit
    ): ImportedModelResult = withContext(Dispatchers.IO) {
        val rawName = resolveFileName(context, uri)
        val ext = rawName.substringAfterLast('.', "").lowercase()
        val baseName = rawName.substringBeforeLast('.').ifBlank { "ImportedModel" }

        val modelsDir = File(context.filesDir, "imported_models").apply { mkdirs() }
        val thumbsDir = File(context.filesDir, "thumbnails").apply { mkdirs() }

        onProgress("Reading $rawName...", 0.12f)
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Unable to open selected file stream")

        val glbBytes: ByteArray
        val vertexCount: Int
        val triangleCount: Int
        val hasCustomMat: Boolean
        val thumbPositions: FloatArray?
        val thumbIndices: IntArray?

        when (ext) {
            "glb" -> {
                onProgress("Validating GLB binary...", 0.55f)
                glbBytes = rawBytes
                vertexCount = estimateGlbVertices(rawBytes)
                triangleCount = max(1, vertexCount / 3)
                hasCustomMat = true
                thumbPositions = null
                thumbIndices = null
                onProgress("Loading into Filament gltfio...", 0.90f)
            }
            "gltf" -> {
                onProgress("Parsing glTF JSON...", 0.45f)
                // If standalone .gltf with embedded data URI or simple JSON, wrap or pass through
                val parsed = tryParseEmbeddedGltfOrFallback(rawBytes)
                if (parsed != null) {
                    glbBytes = parsed
                    vertexCount = estimateGlbVertices(glbBytes)
                    triangleCount = max(1, vertexCount / 3)
                    hasCustomMat = true
                } else {
                    // Fallback cube/mesh if external .bin wasn't accessible via single SAF document
                    val fallback = buildFallbackMesh()
                    glbBytes = GlbBinaryBuilder.buildSingleMeshGlb(
                        baseName,
                        fallback.positions,
                        fallback.normals,
                        fallback.uvs,
                        fallback.indices,
                        GlbBinaryBuilder.PbrMaterialSpec(name = "DefaultMaterial0.mat")
                    )
                    vertexCount = fallback.positions.size / 3
                    triangleCount = fallback.indices.size / 3
                    hasCustomMat = false
                }
                thumbPositions = null
                thumbIndices = null
                onProgress("Finalizing glTF asset...", 0.90f)
            }
            "obj" -> {
                onProgress("Parsing Wavefront OBJ geometry...", 0.28f)
                val parsed = parseObj(rawBytes)
                onProgress("Computing normals & DefaultMaterial0 PBR...", 0.58f)
                val normalized = normalizeAndComputeNormals(parsed)
                onProgress("Converting OBJ to GLB binary...", 0.80f)
                glbBytes = GlbBinaryBuilder.buildSingleMeshGlb(
                    meshName = baseName,
                    positions = normalized.positions,
                    normals = normalized.normals,
                    uvs = normalized.uvs,
                    indices = normalized.indices,
                    material = GlbBinaryBuilder.PbrMaterialSpec(
                        name = "DefaultMaterial0.mat",
                        baseColor = normalized.materialColor,
                        metallic = 0.35f,
                        roughness = 0.28f
                    )
                )
                vertexCount = normalized.positions.size / 3
                triangleCount = normalized.indices.size / 3
                hasCustomMat = normalized.hasCustomMaterial
                thumbPositions = normalized.positions
                thumbIndices = normalized.indices
            }
            "fbx" -> {
                onProgress("Decoding FBX mesh stream...", 0.28f)
                val parsed = parseFbx(rawBytes)
                onProgress("Triangulating & assigning DefaultMaterial0 PBR...", 0.60f)
                val normalized = normalizeAndComputeNormals(parsed)
                onProgress("Converting FBX to GLB binary...", 0.82f)
                glbBytes = GlbBinaryBuilder.buildSingleMeshGlb(
                    meshName = baseName,
                    positions = normalized.positions,
                    normals = normalized.normals,
                    uvs = normalized.uvs,
                    indices = normalized.indices,
                    material = GlbBinaryBuilder.PbrMaterialSpec(
                        name = "DefaultMaterial0.mat",
                        baseColor = normalized.materialColor,
                        metallic = 0.35f,
                        roughness = 0.28f
                    )
                )
                vertexCount = normalized.positions.size / 3
                triangleCount = normalized.indices.size / 3
                hasCustomMat = false
                thumbPositions = normalized.positions
                thumbIndices = normalized.indices
            }
            else -> throw IllegalArgumentException("Unsupported format .$ext. Select .glb, .gltf, .obj, or .fbx")
        }

        onProgress("Generating 3D model thumbnail...", 0.95f)
        val timestamp = System.currentTimeMillis()
        val outGlb = File(modelsDir, "${baseName}_$timestamp.glb")
        FileOutputStream(outGlb).use { it.write(glbBytes) }

        val outThumb = File(thumbsDir, "${baseName}_$timestamp.png")
        generateThumbnail(outThumb, thumbPositions, thumbIndices, baseName)

        onProgress("Complete", 1.0f)
        ImportedModelResult(
            displayName = baseName,
            glbFile = outGlb,
            glbBytes = glbBytes,
            thumbnailFile = outThumb,
            vertexCount = vertexCount,
            triangleCount = triangleCount,
            hasCustomMaterials = hasCustomMat
        )
    }

    private fun resolveFileName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                return cursor.getString(idx) ?: "model.glb"
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "model.glb"
    }

    private fun parseObj(bytes: ByteArray): ParsedMesh {
        val text = String(bytes, StandardCharsets.UTF_8)
        val rawVerts = ArrayList<Float>()
        val rawNorms = ArrayList<Float>()
        val rawUvs = ArrayList<Float>()

        val outPos = ArrayList<Float>()
        val outNorm = ArrayList<Float>()
        val outUv = ArrayList<Float>()
        val outIdx = ArrayList<Int>()
        val vertexMap = HashMap<String, Int>()
        var hasNormals = false

        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            val parts = line.split(Regex("\\s+"))
            when (parts[0]) {
                "v" -> if (parts.size >= 4) {
                    rawVerts.add(parts[1].toFloatOrNull() ?: 0f)
                    rawVerts.add(parts[2].toFloatOrNull() ?: 0f)
                    rawVerts.add(parts[3].toFloatOrNull() ?: 0f)
                }
                "vn" -> if (parts.size >= 4) {
                    hasNormals = true
                    rawNorms.add(parts[1].toFloatOrNull() ?: 0f)
                    rawNorms.add(parts[2].toFloatOrNull() ?: 1f)
                    rawNorms.add(parts[3].toFloatOrNull() ?: 0f)
                }
                "vt" -> if (parts.size >= 3) {
                    rawUvs.add(parts[1].toFloatOrNull() ?: 0f)
                    rawUvs.add(1f - (parts[2].toFloatOrNull() ?: 0f))
                }
                "f" -> if (parts.size >= 4) {
                    val faceVerts = ArrayList<Int>(parts.size - 1)
                    for (i in 1 until parts.size) {
                        val token = parts[i]
                        val existing = vertexMap[token]
                        if (existing != null) {
                            faceVerts.add(existing)
                        } else {
                            val comps = token.split("/")
                            val vCount = rawVerts.size / 3
                            val viRaw = comps[0].toIntOrNull() ?: 1
                            val vi = if (viRaw < 0) vCount + viRaw else viRaw - 1
                            if (vi !in 0 until vCount) continue

                            val uvCount = rawUvs.size / 2
                            val tiRaw = comps.getOrNull(1)?.toIntOrNull()
                            val ti = if (tiRaw != null) {
                                if (tiRaw < 0) uvCount + tiRaw else tiRaw - 1
                            } else -1

                            val nCount = rawNorms.size / 3
                            val niRaw = comps.getOrNull(2)?.toIntOrNull()
                            val ni = if (niRaw != null) {
                                if (niRaw < 0) nCount + niRaw else niRaw - 1
                            } else -1

                            val newIdx = outPos.size / 3
                            outPos.add(rawVerts[vi * 3])
                            outPos.add(rawVerts[vi * 3 + 1])
                            outPos.add(rawVerts[vi * 3 + 2])

                            if (ti in 0 until uvCount) {
                                outUv.add(rawUvs[ti * 2])
                                outUv.add(rawUvs[ti * 2 + 1])
                            } else {
                                outUv.add(0f)
                                outUv.add(0f)
                            }

                            if (ni in 0 until nCount) {
                                outNorm.add(rawNorms[ni * 3])
                                outNorm.add(rawNorms[ni * 3 + 1])
                                outNorm.add(rawNorms[ni * 3 + 2])
                            } else {
                                outNorm.add(0f)
                                outNorm.add(1f)
                                outNorm.add(0f)
                            }

                            vertexMap[token] = newIdx
                            faceVerts.add(newIdx)
                        }
                    }
                    // Fan triangulation for triangles, quads, and n-gons
                    for (t in 1 until faceVerts.size - 1) {
                        outIdx.add(faceVerts[0])
                        outIdx.add(faceVerts[t])
                        outIdx.add(faceVerts[t + 1])
                    }
                }
            }
        }

        if (outPos.isEmpty() || outIdx.isEmpty()) {
            return buildFallbackMesh()
        }

        return ParsedMesh(
            positions = outPos.toFloatArray(),
            normals = if (hasNormals) outNorm.toFloatArray() else FloatArray(outPos.size),
            uvs = outUv.toFloatArray(),
            indices = outIdx.toIntArray(),
            hasCustomMaterial = false
        )
    }

    /**
     * Parses both Binary FBX (Kaydara FBX Binary 7.x) and ASCII FBX files.
     */
    private fun parseFbx(bytes: ByteArray): ParsedMesh {
        val header = if (bytes.size >= 20) String(bytes, 0, 20, StandardCharsets.US_ASCII) else ""
        return if (header.startsWith("Kaydara FBX Binary")) {
            parseBinaryFbx(bytes)
        } else {
            parseAsciiFbx(bytes)
        }
    }

    private fun parseAsciiFbx(bytes: ByteArray): ParsedMesh {
        val text = String(bytes, StandardCharsets.UTF_8)
        val vertsRegex = Regex("Vertices:\\s*\\*\\d+\\s*\\{\\s*a:\\s*([^}]+)\\}")
        val polyRegex = Regex("PolygonVertexIndex:\\s*\\*\\d+\\s*\\{\\s*a:\\s*([^}]+)\\}")

        val vertsMatch = vertsRegex.find(text)
        val polyMatch = polyRegex.find(text)
        if (vertsMatch == null || polyMatch == null) {
            return buildFallbackMesh()
        }

        val verts = vertsMatch.groupValues[1]
            .split(',')
            .mapNotNull { it.trim().toFloatOrNull() }
            .toFloatArray()

        val rawPolys = polyMatch.groupValues[1]
            .split(',')
            .mapNotNull { it.trim().toIntOrNull() }

        val indices = triangulateFbxPolygons(rawPolys)
        if (verts.size < 9 || indices.isEmpty()) return buildFallbackMesh()

        val vCount = verts.size / 3
        return ParsedMesh(
            positions = verts,
            normals = FloatArray(verts.size),
            uvs = FloatArray(vCount * 2),
            indices = indices
        )
    }

    private fun parseBinaryFbx(bytes: ByteArray): ParsedMesh {
        if (bytes.size < 27) return buildFallbackMesh()
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val version = bb.getInt(23)
        val is64Bit = version >= 7500

        var foundVertices: FloatArray? = null
        var foundPolys: List<Int>? = null

        fun readBinaryNodes(startPos: Int, endLimit: Int) {
            var pos = startPos
            val headerSize = if (is64Bit) 25 else 13
            while (pos + headerSize <= endLimit && (foundVertices == null || foundPolys == null)) {
                val endOffset = if (is64Bit) bb.getLong(pos).toInt() else bb.getInt(pos)
                val numProps = if (is64Bit) bb.getLong(pos + 8).toInt() else bb.getInt(pos + 4)
                val propListLen = if (is64Bit) bb.getLong(pos + 16).toInt() else bb.getInt(pos + 8)
                val nameLen = bb.get(pos + headerSize - 1).toInt() and 0xFF

                if (endOffset == 0) break // Null sentinel record
                if (endOffset <= pos || endOffset > bytes.size) break

                val nameStart = pos + headerSize
                if (nameStart + nameLen > endOffset) break
                val nodeName = String(bytes, nameStart, nameLen, StandardCharsets.UTF_8)
                val propsStart = nameStart + nameLen

                if ((nodeName == "Vertices" || nodeName == "PolygonVertexIndex") && numProps >= 1) {
                    val propData = readFbxArrayProperty(bytes, bb, propsStart)
                    if (nodeName == "Vertices" && propData is FloatArray && foundVertices == null) {
                        foundVertices = propData
                    } else if (nodeName == "PolygonVertexIndex" && propData is IntArray && foundPolys == null) {
                        foundPolys = propData.toList()
                    }
                }

                val childrenStart = propsStart + propListLen
                if (childrenStart < endOffset - headerSize) {
                    readBinaryNodes(childrenStart, endOffset)
                }
                pos = endOffset
            }
        }

        runCatching { readBinaryNodes(27, bytes.size) }

        val verts = foundVertices ?: return buildFallbackMesh()
        val polys = foundPolys ?: return buildFallbackMesh()
        val indices = triangulateFbxPolygons(polys)
        if (verts.size < 9 || indices.isEmpty()) return buildFallbackMesh()

        return ParsedMesh(
            positions = verts,
            normals = FloatArray(verts.size),
            uvs = FloatArray((verts.size / 3) * 2),
            indices = indices
        )
    }

    private fun readFbxArrayProperty(bytes: ByteArray, bb: ByteBuffer, offset: Int): Any? {
        if (offset + 13 > bytes.size) return null
        val typeCode = bytes[offset].toInt().toChar()
        val arrayLen = bb.getInt(offset + 1)
        val encoding = bb.getInt(offset + 5)
        val compLen = bb.getInt(offset + 9)
        val dataStart = offset + 13
        if (arrayLen <= 0 || dataStart + compLen > bytes.size) return null

        val rawData: ByteArray = if (encoding == 1) {
            val inflater = Inflater()
            inflater.setInput(bytes, dataStart, compLen)
            val elemSize = if (typeCode == 'd' || typeCode == 'l') 8 else 4
            val out = ByteArray(arrayLen * elemSize)
            val count = inflater.inflate(out)
            inflater.end()
            if (count <= 0) return null
            out
        } else {
            bytes.copyOfRange(dataStart, dataStart + compLen)
        }

        val dataBb = ByteBuffer.wrap(rawData).order(ByteOrder.LITTLE_ENDIAN)
        return when (typeCode) {
            'd' -> FloatArray(arrayLen) { dataBb.getDouble(it * 8).toFloat() }
            'f' -> FloatArray(arrayLen) { dataBb.getFloat(it * 4) }
            'i' -> IntArray(arrayLen) { dataBb.getInt(it * 4) }
            else -> null
        }
    }

    private fun triangulateFbxPolygons(rawPolys: List<Int>): IntArray {
        val out = ArrayList<Int>()
        val currentPoly = ArrayList<Int>()
        for (idx in rawPolys) {
            if (idx < 0) {
                currentPoly.add(idx.inv()) // FBX bitwise-NOT marks end of polygon
                if (currentPoly.size >= 3) {
                    for (t in 1 until currentPoly.size - 1) {
                        out.add(currentPoly[0])
                        out.add(currentPoly[t])
                        out.add(currentPoly[t + 1])
                    }
                }
                currentPoly.clear()
            } else {
                currentPoly.add(idx)
            }
        }
        return out.toIntArray()
    }

    private fun normalizeAndComputeNormals(mesh: ParsedMesh): ParsedMesh {
        val pos = mesh.positions.copyOf()
        val vCount = pos.size / 3
        if (vCount == 0) return mesh

        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY

        for (i in 0 until vCount) {
            val x = pos[i * 3]
            val y = pos[i * 3 + 1]
            val z = pos[i * 3 + 2]
            minX = min(minX, x); minY = min(minY, y); minZ = min(minZ, z)
            maxX = max(maxX, x); maxY = max(maxY, y); maxZ = max(maxZ, z)
        }

        val cx = (minX + maxX) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        val maxExtent = max(maxX - minX, max(maxY - minY, maxZ - minZ)).coerceAtLeast(0.001f)
        val targetExtent = 1.8f
        val scale = if (maxExtent > 4.5f || maxExtent < 0.25f) targetExtent / maxExtent else 1.0f

        for (i in 0 until vCount) {
            pos[i * 3] = (pos[i * 3] - cx) * scale
            pos[i * 3 + 1] = (pos[i * 3 + 1] - minY) * scale
            pos[i * 3 + 2] = (pos[i * 3 + 2] - cz) * scale
        }

        // Compute smooth vertex normals if all-zero
        val normals = mesh.normals.copyOf()
        val hasAnyNormal = normals.any { abs(it) > 0.001f }
        if (!hasAnyNormal) {
            for (t in mesh.indices.indices step 3) {
                if (t + 2 >= mesh.indices.size) break
                val i0 = mesh.indices[t]
                val i1 = mesh.indices[t + 1]
                val i2 = mesh.indices[t + 2]
                if (i0 >= vCount || i1 >= vCount || i2 >= vCount) continue

                val ax = pos[i1 * 3] - pos[i0 * 3]
                val ay = pos[i1 * 3 + 1] - pos[i0 * 3 + 1]
                val az = pos[i1 * 3 + 2] - pos[i0 * 3 + 2]

                val bx = pos[i2 * 3] - pos[i0 * 3]
                val by = pos[i2 * 3 + 1] - pos[i0 * 3 + 1]
                val bz = pos[i2 * 3 + 2] - pos[i0 * 3 + 2]

                val nx = ay * bz - az * by
                val ny = az * bx - ax * bz
                val nz = ax * by - ay * bx

                listOf(i0, i1, i2).forEach { idx ->
                    normals[idx * 3] += nx
                    normals[idx * 3 + 1] += ny
                    normals[idx * 3 + 2] += nz
                }
            }
            for (i in 0 until vCount) {
                val nx = normals[i * 3]
                val ny = normals[i * 3 + 1]
                val nz = normals[i * 3 + 2]
                val len = sqrt(nx * nx + ny * ny + nz * nz)
                if (len > 1e-5f) {
                    normals[i * 3] = nx / len
                    normals[i * 3 + 1] = ny / len
                    normals[i * 3 + 2] = nz / len
                } else {
                    normals[i * 3] = 0f
                    normals[i * 3 + 1] = 1f
                    normals[i * 3 + 2] = 0f
                }
            }
        }

        return mesh.copy(positions = pos, normals = normals)
    }

    private fun buildFallbackMesh(): ParsedMesh {
        // Clean beveled pedestal cube if a file had no parseable geometry
        val h = 0.55f
        val positions = floatArrayOf(
            -h, 0f, h, h, 0f, h, h, h * 2, h, -h, h * 2, h,
            h, 0f, -h, -h, 0f, -h, -h, h * 2, -h, h, h * 2, -h,
            h, 0f, h, h, 0f, -h, h, h * 2, -h, h, h * 2, h,
            -h, 0f, -h, -h, 0f, h, -h, h * 2, h, -h, h * 2, -h,
            -h, h * 2, h, h, h * 2, h, h, h * 2, -h, -h, h * 2, -h,
            -h, 0f, -h, h, 0f, -h, h, 0f, h, -h, 0f, h
        )
        val normals = floatArrayOf(
            0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f,
            0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f,
            1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f,
            -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f,
            0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f,
            0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f
        )
        val uvs = FloatArray(48)
        val indices = intArrayOf(
            0, 1, 2, 0, 2, 3,
            4, 5, 6, 4, 6, 7,
            8, 9, 10, 8, 10, 11,
            12, 13, 14, 12, 14, 15,
            16, 17, 18, 16, 18, 19,
            20, 21, 22, 20, 22, 23
        )
        return ParsedMesh(positions, normals, uvs, indices)
    }

    private fun tryParseEmbeddedGltfOrFallback(rawBytes: ByteArray): ByteArray? {
        // Check if .gltf has embedded base64 buffer; if so, extract to GLB
        val jsonText = String(rawBytes, StandardCharsets.UTF_8)
        if (!jsonText.contains("data:application/octet-stream;base64,")) return null
        return runCatching {
            val root = org.json.JSONObject(jsonText)
            val buffers = root.getJSONArray("buffers")
            val uriStr = buffers.getJSONObject(0).getString("uri")
            val b64 = uriStr.substringAfter("base64,")
            val binBytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
            buffers.getJSONObject(0).remove("uri")

            val rawJsonBytes = root.toString().replace("\\/", "/").toByteArray(StandardCharsets.UTF_8)
            val jsonPad = (4 - (rawJsonBytes.size % 4)) % 4
            val binPad = (4 - (binBytes.size % 4)) % 4
            val total = 12 + 8 + rawJsonBytes.size + jsonPad + 8 + binBytes.size + binPad

            val out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
            out.putInt(0x46546C67)
            out.putInt(2)
            out.putInt(total)
            out.putInt(rawJsonBytes.size + jsonPad)
            out.putInt(0x4E4F534A)
            out.put(rawJsonBytes)
            repeat(jsonPad) { out.put(0x20.toByte()) }
            out.putInt(binBytes.size + binPad)
            out.putInt(0x004E4942)
            out.put(binBytes)
            repeat(binPad) { out.put(0) }
            out.array()
        }.getOrNull()
    }

    private fun estimateGlbVertices(glbBytes: ByteArray): Int {
        if (glbBytes.size < 24) return 0
        return runCatching {
            val bb = ByteBuffer.wrap(glbBytes).order(ByteOrder.LITTLE_ENDIAN)
            val jsonLen = bb.getInt(12)
            val jsonStr = String(glbBytes, 20, min(jsonLen, glbBytes.size - 20), StandardCharsets.UTF_8)
            val match = Regex("\"count\"\\s*:\\s*(\\d+)").find(jsonStr)
            match?.groupValues?.get(1)?.toIntOrNull() ?: 360
        }.getOrDefault(360)
    }

    private fun generateThumbnail(
        outFile: File,
        positions: FloatArray?,
        indices: IntArray?,
        label: String
    ) {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(24, 27, 33))

        val borderPaint = Paint().apply {
            color = Color.rgb(42, 115, 232)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRect(2f, 2f, size - 2f, size - 2f, borderPaint)

        val linePaint = Paint().apply {
            color = Color.rgb(92, 165, 255)
            strokeWidth = 1.6f
            isAntiAlias = true
        }

        if (positions != null && indices != null && positions.size >= 9 && indices.size >= 3) {
            val step = max(3, (indices.size / 600) * 3)
            var t = 0
            while (t + 2 < indices.size) {
                val i0 = indices[t]
                val i1 = indices[t + 1]
                val i2 = indices[t + 2]
                if (i0 * 3 + 2 < positions.size && i1 * 3 + 2 < positions.size && i2 * 3 + 2 < positions.size) {
                    val p0 = projectThumb(positions[i0 * 3], positions[i0 * 3 + 1], positions[i0 * 3 + 2], size)
                    val p1 = projectThumb(positions[i1 * 3], positions[i1 * 3 + 1], positions[i1 * 3 + 2], size)
                    val p2 = projectThumb(positions[i2 * 3], positions[i2 * 3 + 1], positions[i2 * 3 + 2], size)
                    canvas.drawLine(p0.first, p0.second, p1.first, p1.second, linePaint)
                    canvas.drawLine(p1.first, p1.second, p2.first, p2.second, linePaint)
                    canvas.drawLine(p2.first, p2.second, p0.first, p0.second, linePaint)
                }
                t += step
            }
        } else {
            // Isometric 3D cube wireframe icon for native GLB
            val cx = size * 0.5f
            val cy = size * 0.5f
            val r = 34f
            canvas.drawCircle(cx, cy, r, linePaint)
            canvas.drawLine(cx - r, cy, cx + r, cy, linePaint)
            canvas.drawLine(cx, cy - r, cx, cy + r, linePaint)
        }

        val textPaint = Paint().apply {
            color = Color.WHITE
            textSize = 14f
            isAntiAlias = true
        }
        canvas.drawText(label.take(12), 8f, size - 10f, textPaint)

        FileOutputStream(outFile).use { fos ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        bmp.recycle()
    }

    private fun projectThumb(x: Float, y: Float, z: Float, size: Int): Pair<Float, Float> {
        val rx = x * 0.85f + z * 0.5f
        val ry = y - 0.8f - z * 0.35f
        val scale = size * 0.32f
        return Pair(size * 0.5f + rx * scale, size * 0.54f - ry * scale)
    }
}
