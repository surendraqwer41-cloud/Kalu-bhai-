package com.example.game

import com.example.importer.OpenWorldMeshFactory
import com.example.model.ChunkCoord
import com.example.model.LodLevel
import com.example.model.Vec3
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Streams 500x500m terrain/building chunks across the 2000x2000m (-1000..+1000m) open world,
 * assigns LOD0/LOD1/LOD2 based on distance, and performs camera-frustum + distance occlusion culling.
 */
class ChunkStreamer {

    data class ChunkRecord(
        val coord: ChunkCoord,
        val worldCenter: Vec3,
        var lod: LodLevel,
        var isCulled: Boolean = false
    )

    data class StreamDelta(
        val chunksToLoad: List<Triple<ChunkCoord, Vec3, ByteArray>>,
        val chunksToUnload: List<String>,
        val visibilityChanges: List<Pair<String, Boolean>>,
        val activeCount: Int,
        val culledCount: Int,
        val centerLod: LodLevel
    )

    private val loadedChunks = mutableMapOf<String, ChunkRecord>()
    private var lastUpdateAtX = Float.NaN
    private var lastUpdateAtZ = Float.NaN
    private var lastCamYaw = Float.NaN

    fun coordForPosition(x: Float, z: Float): ChunkCoord {
        val cx = floor(x / 500f).toInt().coerceIn(-2, 1)
        val cz = floor(z / 500f).toInt().coerceIn(-2, 1)
        return ChunkCoord(cx, cz)
    }

    fun chunkCenter(coord: ChunkCoord): Vec3 =
        Vec3(coord.cx * 500f + 250f, 0f, coord.cz * 500f + 250f)

    fun lodForDistance(distMeters: Float): LodLevel = when {
        distMeters < 420f -> LodLevel.LOD0_HIGH
        distMeters < 780f -> LodLevel.LOD1_MED
        else -> LodLevel.LOD2_LOW
    }

    fun shouldRefresh(playerPos: Vec3, camYawDeg: Float): Boolean {
        if (lastUpdateAtX.isNaN()) return true
        val dx = playerPos.x - lastUpdateAtX
        val dz = playerPos.z - lastUpdateAtZ
        val distSq = dx * dx + dz * dz
        val yawDiff = kotlin.math.abs(camYawDeg - lastCamYaw)
        return distSq > 64f || yawDiff > 12f
    }

    suspend fun computeDelta(playerPos: Vec3, camPos: Vec3, camYawDeg: Float): StreamDelta {
        lastUpdateAtX = playerPos.x
        lastUpdateAtZ = playerPos.z
        lastCamYaw = camYawDeg

        val pChunk = coordForPosition(playerPos.x, playerPos.z)
        val desired = linkedSetOf<ChunkCoord>()
        for (dx in -1..1) {
            for (dz in -1..1) {
                val cx = (pChunk.cx + dx).coerceIn(-2, 1)
                val cz = (pChunk.cz + dz).coerceIn(-2, 1)
                desired.add(ChunkCoord(cx, cz))
            }
        }
        val desiredKeys = desired.map { it.key }.toSet()

        val toUnload = loadedChunks.keys.filter { it !in desiredKeys }
        toUnload.forEach { loadedChunks.remove(it) }

        val toBuild = ArrayList<Pair<ChunkCoord, LodLevel>>()
        desired.forEach { coord ->
            val center = chunkCenter(coord)
            val d = distanceXZ(playerPos, center)
            val lod = lodForDistance(d)
            val existing = loadedChunks[coord.key]
            if (existing == null || existing.lod != lod) {
                toBuild.add(coord to lod)
            }
        }

        val built = withContext(Dispatchers.Default) {
            toBuild.map { (coord, lod) ->
                val center = chunkCenter(coord)
                val glb = OpenWorldMeshFactory.buildWorldChunkGlb(coord.cx, coord.cz, lod)
                Triple(coord, lod, glb)
            }
        }

        built.forEach { (coord, lod, _) ->
            loadedChunks[coord.key] = ChunkRecord(coord, chunkCenter(coord), lod, isCulled = false)
        }

        // Camera-frustum + distance occlusion culling
        val yawRad = Math.toRadians(camYawDeg.toDouble())
        val fwdX = -sin(yawRad).toFloat()
        val fwdZ = -cos(yawRad).toFloat()

        val visibilityChanges = ArrayList<Pair<String, Boolean>>()
        var culledCount = 0
        loadedChunks.values.forEach { rec ->
            val toCenterX = rec.worldCenter.x - camPos.x
            val toCenterZ = rec.worldCenter.z - camPos.z
            val dist = sqrt(toCenterX * toCenterX + toCenterZ * toCenterZ)
            // Keep chunks within 390m always visible; cull chunks >390m behind camera cone
            val shouldCull = if (dist <= 390f) {
                false
            } else {
                val dot = (toCenterX * fwdX + toCenterZ * fwdZ) / dist.coerceAtLeast(1f)
                dot < -0.25f || dist > 1150f
            }
            if (shouldCull) culledCount++
            if (rec.isCulled != shouldCull) {
                rec.isCulled = shouldCull
                visibilityChanges.add(rec.coord.key to !shouldCull)
            }
        }

        val centerLod = loadedChunks[pChunk.key]?.lod ?: LodLevel.LOD0_HIGH
        return StreamDelta(
            chunksToLoad = built.map { Triple(it.first, chunkCenter(it.first), it.third) },
            chunksToUnload = toUnload,
            visibilityChanges = visibilityChanges,
            activeCount = loadedChunks.size,
            culledCount = culledCount,
            centerLod = centerLod
        )
    }

    fun clear() {
        loadedChunks.clear()
        lastUpdateAtX = Float.NaN
        lastUpdateAtZ = Float.NaN
    }

    private fun distanceXZ(a: Vec3, b: Vec3): Float {
        val dx = a.x - b.x
        val dz = a.z - b.z
        return sqrt(dx * dx + dz * dz)
    }
}
