package com.example.importer

import com.example.model.LodLevel
import com.example.model.NpcRole
import com.example.model.VehicleType
import com.example.model.WorldZone
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Procedural glTF 2.0 (.glb) factory for "Kalu Bhai: Garot City":
 * - kalu_bhai.glb (playable third-person protagonist)
 * - Sports Car, SUV, Police Cruiser
 * - NPCs (Civilian, Shopkeeper, Enemy, Police)
 * - 500x500m World Chunks across 4 zones with LOD0 / LOD1 / LOD2 geometry
 */
object OpenWorldMeshFactory {

    private class PolyBuilder {
        val pos = ArrayList<Float>()
        val norm = ArrayList<Float>()
        val uv = ArrayList<Float>()
        val idx = ArrayList<Int>()

        fun addBox(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float) {
            val hx = sx * 0.5f
            val hy = sy * 0.5f
            val hz = sz * 0.5f
            fun quad(
                x0: Float, y0: Float, z0: Float,
                x1: Float, y1: Float, z1: Float,
                x2: Float, y2: Float, z2: Float,
                x3: Float, y3: Float, z3: Float,
                nx: Float, ny: Float, nz: Float
            ) {
                val base = pos.size / 3
                pos.addAll(listOf(x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3))
                repeat(4) { norm.addAll(listOf(nx, ny, nz)) }
                uv.addAll(listOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f))
                idx.addAll(listOf(base, base + 1, base + 2, base, base + 2, base + 3))
            }
            quad(cx - hx, cy - hy, cz + hz, cx + hx, cy - hy, cz + hz, cx + hx, cy + hy, cz + hz, cx - hx, cy + hy, cz + hz, 0f, 0f, 1f)
            quad(cx + hx, cy - hy, cz - hz, cx - hx, cy - hy, cz - hz, cx - hx, cy + hy, cz - hz, cx + hx, cy + hy, cz - hz, 0f, 0f, -1f)
            quad(cx + hx, cy - hy, cz + hz, cx + hx, cy - hy, cz - hz, cx + hx, cy + hy, cz - hz, cx + hx, cy + hy, cz + hz, 1f, 0f, 0f)
            quad(cx - hx, cy - hy, cz - hz, cx - hx, cy - hy, cz + hz, cx - hx, cy + hy, cz + hz, cx - hx, cy + hy, cz - hz, -1f, 0f, 0f)
            quad(cx - hx, cy + hy, cz + hz, cx + hx, cy + hy, cz + hz, cx + hx, cy + hy, cz - hz, cx - hx, cy + hy, cz - hz, 0f, 1f, 0f)
            quad(cx - hx, cy - hy, cz - hz, cx + hx, cy - hy, cz - hz, cx + hx, cy - hy, cz + hz, cx - hx, cy - hy, cz + hz, 0f, -1f, 0f)
        }

        fun addCylinderY(cx: Float, cyBottom: Float, cz: Float, radius: Float, height: Float, segs: Int = 10) {
            val base = pos.size / 3
            val yTop = cyBottom + height
            for (i in 0..segs) {
                val a = (2.0 * PI * i / segs).toFloat()
                val nx = cos(a)
                val nz = sin(a)
                pos.addAll(listOf(cx + radius * nx, cyBottom, cz + radius * nz))
                norm.addAll(listOf(nx, 0f, nz))
                uv.addAll(listOf(i.toFloat() / segs, 0f))

                pos.addAll(listOf(cx + radius * nx, yTop, cz + radius * nz))
                norm.addAll(listOf(nx, 0f, nz))
                uv.addAll(listOf(i.toFloat() / segs, 1f))
            }
            for (i in 0 until segs) {
                val b0 = base + i * 2
                val t0 = b0 + 1
                val b1 = b0 + 2
                val t1 = b0 + 3
                idx.addAll(listOf(b0, b1, t1, b0, t1, t0))
            }
        }

        fun toPrimitive(materialIndex: Int): GlbBinaryBuilder.MeshPrimitiveSpec {
            return GlbBinaryBuilder.MeshPrimitiveSpec(
                positions = pos.toFloatArray(),
                normals = norm.toFloatArray(),
                uvs = uv.toFloatArray(),
                indices = idx.toIntArray(),
                materialIndex = materialIndex
            )
        }
    }

    fun buildKaluBhaiGlb(): ByteArray {
        val skin = PolyBuilder()
        val jacket = PolyBuilder()
        val pants = PolyBuilder()
        val goldAndShades = PolyBuilder()

        // Shoes & Trousers
        pants.addBox(-0.14f, 0.42f, 0f, 0.20f, 0.84f, 0.22f)
        pants.addBox(0.14f, 0.42f, 0f, 0.20f, 0.84f, 0.22f)
        goldAndShades.addBox(-0.14f, 0.06f, 0.04f, 0.21f, 0.12f, 0.28f)
        goldAndShades.addBox(0.14f, 0.06f, 0.04f, 0.21f, 0.12f, 0.28f)

        // Torso Jacket + Sleeves
        jacket.addBox(0f, 1.18f, 0f, 0.54f, 0.68f, 0.30f)
        jacket.addBox(-0.37f, 1.15f, 0f, 0.17f, 0.58f, 0.20f)
        jacket.addBox(0.37f, 1.15f, 0f, 0.17f, 0.58f, 0.20f)

        // Gold Chain on chest
        goldAndShades.addBox(0f, 1.38f, 0.16f, 0.22f, 0.06f, 0.04f)
        goldAndShades.addBox(0f, 1.31f, 0.165f, 0.10f, 0.09f, 0.04f)

        // Hands + Neck + Head
        skin.addBox(-0.37f, 0.80f, 0f, 0.14f, 0.14f, 0.16f)
        skin.addBox(0.37f, 0.80f, 0f, 0.14f, 0.14f, 0.16f)
        skin.addBox(0f, 1.56f, 0f, 0.16f, 0.12f, 0.16f)
        skin.addBox(0f, 1.75f, 0f, 0.30f, 0.32f, 0.30f)

        // Hair, Mustache & Sunglasses
        goldAndShades.addBox(0f, 1.91f, -0.02f, 0.32f, 0.09f, 0.32f)
        goldAndShades.addBox(0f, 1.78f, 0.16f, 0.26f, 0.07f, 0.04f)
        goldAndShades.addBox(0f, 1.67f, 0.155f, 0.16f, 0.04f, 0.03f)

        val materials = listOf(
            GlbBinaryBuilder.PbrMaterialSpec("KaluSkin", floatArrayOf(0.68f, 0.48f, 0.35f, 1f), 0.05f, 0.65f),
            GlbBinaryBuilder.PbrMaterialSpec("KaluLeatherJacket", floatArrayOf(0.11f, 0.12f, 0.15f, 1f), 0.25f, 0.38f),
            GlbBinaryBuilder.PbrMaterialSpec("KaluTrousers", floatArrayOf(0.18f, 0.22f, 0.30f, 1f), 0.08f, 0.72f),
            GlbBinaryBuilder.PbrMaterialSpec("KaluGoldShades", floatArrayOf(0.95f, 0.75f, 0.18f, 1f), 0.88f, 0.22f)
        )
        return GlbBinaryBuilder.buildSceneGlb(
            parts = listOf(
                GlbBinaryBuilder.MeshPartSpec(
                    name = "KaluBhai",
                    primitives = listOf(
                        skin.toPrimitive(0),
                        jacket.toPrimitive(1),
                        pants.toPrimitive(2),
                        goldAndShades.toPrimitive(3)
                    )
                )
            ),
            materials = materials
        )
    }

    fun buildNpcGlb(role: NpcRole): ByteArray {
        val skin = PolyBuilder()
        val outfit = PolyBuilder()
        val pants = PolyBuilder()

        pants.addBox(-0.12f, 0.42f, 0f, 0.18f, 0.84f, 0.20f)
        pants.addBox(0.12f, 0.42f, 0f, 0.18f, 0.84f, 0.20f)
        outfit.addBox(0f, 1.18f, 0f, 0.48f, 0.66f, 0.28f)
        outfit.addBox(-0.33f, 1.15f, 0f, 0.14f, 0.56f, 0.18f)
        outfit.addBox(0.33f, 1.15f, 0f, 0.14f, 0.56f, 0.18f)
        skin.addBox(0f, 1.72f, 0f, 0.28f, 0.30f, 0.28f)
        if (role == NpcRole.POLICE) {
            outfit.addBox(0f, 1.90f, 0.03f, 0.30f, 0.10f, 0.34f)
        }

        val outfitColor = when (role) {
            NpcRole.CIVILIAN -> floatArrayOf(0.28f, 0.55f, 0.78f, 1f)
            NpcRole.SHOPKEEPER -> floatArrayOf(0.24f, 0.68f, 0.40f, 1f)
            NpcRole.ENEMY -> floatArrayOf(0.75f, 0.14f, 0.14f, 1f)
            NpcRole.POLICE -> floatArrayOf(0.10f, 0.24f, 0.58f, 1f)
        }

        return GlbBinaryBuilder.buildSceneGlb(
            parts = listOf(
                GlbBinaryBuilder.MeshPartSpec(
                    name = "NPC_${role.name}",
                    primitives = listOf(skin.toPrimitive(0), outfit.toPrimitive(1), pants.toPrimitive(2))
                )
            ),
            materials = listOf(
                GlbBinaryBuilder.PbrMaterialSpec("NpcSkin", floatArrayOf(0.72f, 0.54f, 0.42f, 1f), 0.05f, 0.7f),
                GlbBinaryBuilder.PbrMaterialSpec("NpcOutfit", outfitColor, 0.12f, 0.55f),
                GlbBinaryBuilder.PbrMaterialSpec("NpcPants", floatArrayOf(0.16f, 0.18f, 0.22f, 1f), 0.08f, 0.75f)
            )
        )
    }

    fun buildVehicleGlb(type: VehicleType): ByteArray {
        val body = PolyBuilder()
        val glass = PolyBuilder()
        val wheel = PolyBuilder()
        val light = PolyBuilder()

        when (type) {
            VehicleType.SPORTS_CAR -> {
                // Sleek low sports coupe facing +Z
                body.addBox(0f, 0.52f, 0f, 1.92f, 0.54f, 4.35f)
                body.addBox(0f, 0.92f, -0.25f, 1.56f, 0.42f, 1.90f)
                body.addBox(0f, 0.95f, -1.92f, 1.84f, 0.08f, 0.34f) // Rear GT spoiler
                body.addBox(-0.78f, 0.86f, -1.92f, 0.08f, 0.22f, 0.24f)
                body.addBox(0.78f, 0.86f, -1.92f, 0.08f, 0.22f, 0.24f)
                glass.addBox(0f, 0.94f, -0.18f, 1.44f, 0.32f, 1.72f)
                light.addBox(-0.66f, 0.58f, 2.18f, 0.36f, 0.14f, 0.06f)
                light.addBox(0.66f, 0.58f, 2.18f, 0.36f, 0.14f, 0.06f)
                listOf(
                    floatArrayOf(-0.92f, 0.34f, 1.32f),
                    floatArrayOf(0.92f, 0.34f, 1.32f),
                    floatArrayOf(-0.92f, 0.34f, -1.32f),
                    floatArrayOf(0.92f, 0.34f, -1.32f)
                ).forEach { w -> wheel.addBox(w[0], w[1], w[2], 0.28f, 0.68f, 0.68f) }
            }
            VehicleType.SUV -> {
                // Heavy luxury armored SUV facing +Z
                body.addBox(0f, 0.72f, 0f, 2.08f, 0.82f, 4.70f)
                body.addBox(0f, 1.36f, -0.35f, 1.88f, 0.58f, 3.05f)
                glass.addBox(0f, 1.36f, -0.30f, 1.90f, 0.44f, 2.70f)
                wheel.addBox(0f, 1.68f, -0.45f, 1.60f, 0.08f, 2.20f) // Roof rack
                wheel.addBox(0f, 0.62f, 2.40f, 1.55f, 0.34f, 0.14f) // Front bullbar
                light.addBox(-0.74f, 0.84f, 2.36f, 0.38f, 0.18f, 0.06f)
                light.addBox(0.74f, 0.84f, 2.36f, 0.38f, 0.18f, 0.06f)
                listOf(
                    floatArrayOf(-1.02f, 0.44f, 1.45f),
                    floatArrayOf(1.02f, 0.44f, 1.45f),
                    floatArrayOf(-1.02f, 0.44f, -1.45f),
                    floatArrayOf(1.02f, 0.44f, -1.45f)
                ).forEach { w -> wheel.addBox(w[0], w[1], w[2], 0.34f, 0.86f, 0.86f) }
            }
            VehicleType.POLICE_CRUISER -> {
                body.addBox(0f, 0.56f, 0f, 1.94f, 0.60f, 4.50f)
                glass.addBox(0f, 1.04f, -0.25f, 1.62f, 0.46f, 2.10f) // White roof/cabin
                light.addBox(-0.34f, 1.34f, -0.25f, 0.55f, 0.12f, 0.24f) // Siren lightbar
                light.addBox(0.34f, 1.34f, -0.25f, 0.55f, 0.12f, 0.24f)
                listOf(
                    floatArrayOf(-0.94f, 0.36f, 1.38f),
                    floatArrayOf(0.94f, 0.36f, 1.38f),
                    floatArrayOf(-0.94f, 0.36f, -1.38f),
                    floatArrayOf(0.94f, 0.36f, -1.38f)
                ).forEach { w -> wheel.addBox(w[0], w[1], w[2], 0.30f, 0.72f, 0.72f) }
            }
        }

        val paintColor = when (type) {
            VehicleType.SPORTS_CAR -> floatArrayOf(0.90f, 0.14f, 0.18f, 1f)
            VehicleType.SUV -> floatArrayOf(0.16f, 0.19f, 0.22f, 1f)
            VehicleType.POLICE_CRUISER -> floatArrayOf(0.08f, 0.14f, 0.32f, 1f)
        }
        val cabinColor = if (type == VehicleType.POLICE_CRUISER) {
            floatArrayOf(0.94f, 0.96f, 0.98f, 1f)
        } else {
            floatArrayOf(0.08f, 0.11f, 0.15f, 1f)
        }
        val lightEmissive = if (type == VehicleType.POLICE_CRUISER) {
            floatArrayOf(0.25f, 0.55f, 1.0f)
        } else {
            floatArrayOf(1.0f, 0.92f, 0.72f)
        }

        return GlbBinaryBuilder.buildSceneGlb(
            parts = listOf(
                GlbBinaryBuilder.MeshPartSpec(
                    name = type.name,
                    primitives = listOf(
                        body.toPrimitive(0),
                        glass.toPrimitive(1),
                        wheel.toPrimitive(2),
                        light.toPrimitive(3)
                    )
                )
            ),
            materials = listOf(
                GlbBinaryBuilder.PbrMaterialSpec("CarPaint", paintColor, 0.68f, 0.22f),
                GlbBinaryBuilder.PbrMaterialSpec("CarGlass", cabinColor, 0.45f, 0.12f),
                GlbBinaryBuilder.PbrMaterialSpec("CarTire", floatArrayOf(0.07f, 0.07f, 0.08f, 1f), 0.15f, 0.82f),
                GlbBinaryBuilder.PbrMaterialSpec("CarHeadlight", floatArrayOf(1f, 0.95f, 0.85f, 1f), 0.1f, 0.2f, emissive = lightEmissive)
            )
        )
    }

    fun buildMissionBeaconGlb(): ByteArray {
        val ring = PolyBuilder()
        ring.addCylinderY(0f, 0.04f, 0f, 1.45f, 0.18f, 16)
        ring.addBox(0f, 2.4f, 0f, 0.65f, 0.65f, 0.65f)
        return GlbBinaryBuilder.buildSingleMeshGlb(
            meshName = "MissionBeacon",
            positions = ring.pos.toFloatArray(),
            normals = ring.norm.toFloatArray(),
            uvs = ring.uv.toFloatArray(),
            indices = ring.idx.toIntArray(),
            material = GlbBinaryBuilder.PbrMaterialSpec(
                name = "MissionGlow",
                baseColor = floatArrayOf(1f, 0.78f, 0.18f, 1f),
                metallic = 0.2f,
                roughness = 0.25f,
                emissive = floatArrayOf(1.0f, 0.78f, 0.18f)
            )
        )
    }

    /**
     * Generates a 500x500m terrain + road + zone-specific buildings chunk centered at (0,0,0) local
     * with LOD0 (high detail), LOD1 (medium), or LOD2 (low-poly distant).
     */
    fun buildWorldChunkGlb(cx: Int, cz: Int, lod: LodLevel): ByteArray {
        val ground = PolyBuilder()
        val road = PolyBuilder()
        val wall = PolyBuilder()
        val accent = PolyBuilder()

        val chunkCenterX = cx * 500f + 250f
        val chunkCenterZ = cz * 500f + 250f
        val zone = WorldZone.fromPosition(chunkCenterX, chunkCenterZ)

        // Base 500x500m chunk ground slab (sits at y = -0.10 so y = 0 is top surface)
        ground.addBox(0f, -0.12f, 0f, 500f, 0.20f, 500f)

        // Cross-chunk asphalt roads (18m wide boulevards along chunk axes)
        road.addBox(0f, 0.01f, 0f, 500f, 0.04f, 18f)
        road.addBox(0f, 0.01f, 0f, 18f, 0.04f, 500f)

        if (lod == LodLevel.LOD0_HIGH) {
            // Dashed yellow/white lane markings along roads
            for (d in -220..220 step 28) {
                accent.addBox(d.toFloat(), 0.035f, 0f, 10f, 0.02f, 0.45f)
                accent.addBox(0f, 0.035f, d.toFloat(), 0.45f, 0.02f, 10f)
            }
        }

        when (zone) {
            WorldZone.LUXURY_MANSION -> {
                // Chunk (-1, -1) contains Kalu Bhai's iconic Luxury Mansion around world (-45, 0, -55)
                // Chunk (-1,-1) center is (-250, -250), so local mansion pos is (+205, 0, +195)
                if (cx == -1 && cz == -1) {
                    buildKaluBhaiMansion(
                        lx = 205f,
                        lz = 195f,
                        lod = lod,
                        wall = wall,
                        accent = accent,
                        road = road
                    )
                    // Driveway connecting mansion to road
                    road.addBox(205f, 0.015f, 115f, 14f, 0.04f, 140f)
                } else {
                    // Neighboring luxury villas & estates
                    val villaOffsets = listOf(-120f to -120f, 120f to -120f, -120f to 120f, 120f to 120f)
                    villaOffsets.forEach { (vx, vz) ->
                        wall.addBox(vx, 3.8f, vz, 22f, 7.6f, 16f)
                        accent.addBox(vx, 8.1f, vz, 24f, 1.2f, 18f)
                        if (lod == LodLevel.LOD0_HIGH) {
                            wall.addBox(vx, 0.8f, vz + 14f, 26f, 1.6f, 0.6f)
                        }
                    }
                }
            }

            WorldZone.CITY -> {
                val blocks = listOf(
                    -150f to -150f, -65f to -150f, 65f to -150f, 150f to -150f,
                    -150f to -65f, 65f to -65f, 150f to -65f,
                    -150f to 65f, -65f to 65f, 65f to 65f, 150f to 65f,
                    -150f to 150f, 150f to 150f
                )
                blocks.forEachIndexed { idx, (bx, bz) ->
                    val h = 16f + ((idx * 13 + cx * 7 + cz * 5) and 15) * 2.5f
                    val w = 28f + (idx % 3) * 6f
                    wall.addBox(bx, h * 0.5f, bz, w, h, w)
                    if (lod != LodLevel.LOD2_LOW) {
                        accent.addBox(bx, h + 1.2f, bz, w * 0.68f, 2.4f, w * 0.68f)
                    }
                    if (lod == LodLevel.LOD0_HIGH) {
                        // Illuminated shopfront band
                        accent.addBox(bx, 3.2f, bz, w + 0.4f, 1.4f, w + 0.4f)
                    }
                }
            }

            WorldZone.VILLAGE -> {
                val huts = listOf(
                    -140f to -130f, -70f to -110f, 75f to -125f, 145f to -85f,
                    -135f to 85f, -65f to 135f, 80f to 95f, 155f to 140f
                )
                huts.forEachIndexed { idx, (hx, hz) ->
                    wall.addBox(hx, 2.2f, hz, 12f, 4.4f, 10f)
                    accent.addBox(hx, 4.8f, hz, 14f, 1.2f, 12f) // Terracotta cottage roof
                    if (lod == LodLevel.LOD0_HIGH && idx % 2 == 0) {
                        // Village tree trunk & canopy
                        road.addCylinderY(hx + 12f, 0f, hz + 6f, 0.45f, 3.2f, 6)
                        accent.addBox(hx + 12f, 4.6f, hz + 6f, 4.2f, 3.0f, 4.2f)
                    }
                }
            }

            WorldZone.HIGHWAY -> {
                // Multi-lane divided expressway running diagonally/along main corridor
                road.addBox(0f, 0.025f, -75f, 500f, 0.05f, 28f)
                road.addBox(75f, 0.025f, 0f, 28f, 0.05f, 500f)
                // Highway barriers & overpass pylons
                if (lod != LodLevel.LOD2_LOW) {
                    wall.addBox(0f, 0.55f, -75f, 500f, 1.1f, 0.8f)
                    wall.addBox(75f, 0.55f, 0f, 0.8f, 1.1f, 500f)
                }
                if (lod == LodLevel.LOD0_HIGH) {
                    for (px in -200..200 step 100) {
                        accent.addBox(px.toFloat(), 6.5f, -75f, 2.0f, 0.8f, 30f)
                    }
                }
                // Roadside fuel / depot warehouses
                wall.addBox(-140f, 4.5f, 130f, 34f, 9f, 22f)
                accent.addBox(-140f, 9.4f, 130f, 35f, 0.8f, 23f)
            }
        }

        val groundColor = when (zone) {
            WorldZone.LUXURY_MANSION -> floatArrayOf(0.16f, 0.28f, 0.16f, 1f)
            WorldZone.CITY -> floatArrayOf(0.20f, 0.22f, 0.25f, 1f)
            WorldZone.VILLAGE -> floatArrayOf(0.32f, 0.29f, 0.19f, 1f)
            WorldZone.HIGHWAY -> floatArrayOf(0.22f, 0.24f, 0.22f, 1f)
        }
        val wallColor = when (zone) {
            WorldZone.LUXURY_MANSION -> floatArrayOf(0.92f, 0.90f, 0.86f, 1f)
            WorldZone.CITY -> floatArrayOf(0.38f, 0.43f, 0.52f, 1f)
            WorldZone.VILLAGE -> floatArrayOf(0.76f, 0.66f, 0.52f, 1f)
            WorldZone.HIGHWAY -> floatArrayOf(0.55f, 0.58f, 0.62f, 1f)
        }
        val accentColor = when (zone) {
            WorldZone.LUXURY_MANSION -> floatArrayOf(0.20f, 0.26f, 0.36f, 1f)
            WorldZone.CITY -> floatArrayOf(0.12f, 0.45f, 0.88f, 1f)
            WorldZone.VILLAGE -> floatArrayOf(0.62f, 0.28f, 0.16f, 1f)
            WorldZone.HIGHWAY -> floatArrayOf(0.88f, 0.68f, 0.16f, 1f)
        }

        return GlbBinaryBuilder.buildSceneGlb(
            parts = listOf(
                GlbBinaryBuilder.MeshPartSpec(
                    name = "WorldChunk_${cx}_${cz}",
                    primitives = listOf(
                        ground.toPrimitive(0),
                        road.toPrimitive(1),
                        wall.toPrimitive(2),
                        accent.toPrimitive(3)
                    )
                )
            ),
            materials = listOf(
                GlbBinaryBuilder.PbrMaterialSpec("ZoneTerrain", groundColor, 0.04f, 0.88f),
                GlbBinaryBuilder.PbrMaterialSpec("ZoneAsphalt", floatArrayOf(0.11f, 0.12f, 0.14f, 1f), 0.08f, 0.76f),
                GlbBinaryBuilder.PbrMaterialSpec("ZoneWall", wallColor, 0.18f, 0.52f),
                GlbBinaryBuilder.PbrMaterialSpec("ZoneAccent", accentColor, 0.35f, 0.36f)
            )
        )
    }

    private fun buildKaluBhaiMansion(
        lx: Float,
        lz: Float,
        lod: LodLevel,
        wall: PolyBuilder,
        accent: PolyBuilder,
        road: PolyBuilder
    ) {
        // Grand two-story white/cream mansion center block + two flanking wings
        wall.addBox(lx, 5.0f, lz, 28f, 10.0f, 16f)
        wall.addBox(lx - 18f, 3.8f, lz + 2f, 12f, 7.6f, 14f)
        wall.addBox(lx + 18f, 3.8f, lz + 2f, 12f, 7.6f, 14f)

        // Hipped Slate Luxury Roofs
        accent.addBox(lx, 10.6f, lz, 30f, 1.4f, 18f)
        accent.addBox(lx - 18f, 8.1f, lz + 2f, 13.5f, 1.1f, 15.5f)
        accent.addBox(lx + 18f, 8.1f, lz + 2f, 13.5f, 1.1f, 15.5f)

        // Front Portico Terrace & Pool Courtyard
        road.addBox(lx, 0.25f, lz + 13f, 22f, 0.5f, 10f)
        accent.addBox(lx + 24f, 0.12f, lz + 14f, 12f, 0.2f, 8f) // Luxury blue pool deck

        if (lod == LodLevel.LOD0_HIGH) {
            // 4 Colonnade Portico Pillars
            for (px in listOf(-6f, -2f, 2f, 6f)) {
                wall.addCylinderY(lx + px, 0.5f, lz + 11.5f, 0.42f, 7.2f, 10)
            }
            // Balcony Rail & Glass Windows
            accent.addBox(lx, 5.4f, lz + 8.3f, 16f, 1.1f, 2.6f)
            // Compound Perimeter Wall & Gate Pillars
            wall.addBox(lx - 20f, 1.3f, lz + 24f, 22f, 2.6f, 0.7f)
            wall.addBox(lx + 20f, 1.3f, lz + 24f, 22f, 2.6f, 0.7f)
            accent.addBox(lx - 8f, 2.1f, lz + 24f, 1.4f, 4.2f, 1.4f)
            accent.addBox(lx + 8f, 2.1f, lz + 24f, 1.4f, 4.2f, 1.4f)
        }
    }
}
