package com.example.importer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Generates realistic procedural PBR geometry (.glb) for:
 * 1. Ground plane with crisp engine grid texture (shadow receiver)
 * 2. Gothic Corridor environment (stone ribbed arches, pillars, floor slabs, emissive sconces)
 * 3. DefaultMaterial0 PBR sphere & 3D Transform Gizmos (X/Y/Z axis arrows)
 */
object ProceduralMeshFactory {

    private class MeshBuilder {
        val positions = ArrayList<Float>()
        val normals = ArrayList<Float>()
        val uvs = ArrayList<Float>()
        val indices = ArrayList<Int>()

        fun addBox(
            cx: Float, cy: Float, cz: Float,
            sx: Float, sy: Float, sz: Float,
            uvScaleX: Float = 1f, uvScaleY: Float = 1f
        ) {
            val hx = sx * 0.5f
            val hy = sy * 0.5f
            val hz = sz * 0.5f

            fun addQuad(
                x0: Float, y0: Float, z0: Float,
                x1: Float, y1: Float, z1: Float,
                x2: Float, y2: Float, z2: Float,
                x3: Float, y3: Float, z3: Float,
                nx: Float, ny: Float, nz: Float,
                uMax: Float, vMax: Float
            ) {
                val base = positions.size / 3
                positions.addAll(listOf(x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3))
                repeat(4) { normals.addAll(listOf(nx, ny, nz)) }
                uvs.addAll(listOf(0f, 0f, uMax, 0f, uMax, vMax, 0f, vMax))
                indices.addAll(listOf(base, base + 1, base + 2, base, base + 2, base + 3))
            }

            // +Z Front
            addQuad(
                cx - hx, cy - hy, cz + hz,
                cx + hx, cy - hy, cz + hz,
                cx + hx, cy + hy, cz + hz,
                cx - hx, cy + hy, cz + hz,
                0f, 0f, 1f, uvScaleX, uvScaleY
            )
            // -Z Back
            addQuad(
                cx + hx, cy - hy, cz - hz,
                cx - hx, cy - hy, cz - hz,
                cx - hx, cy + hy, cz - hz,
                cx + hx, cy + hy, cz - hz,
                0f, 0f, -1f, uvScaleX, uvScaleY
            )
            // +X Right
            addQuad(
                cx + hx, cy - hy, cz + hz,
                cx + hx, cy - hy, cz - hz,
                cx + hx, cy + hy, cz - hz,
                cx + hx, cy + hy, cz + hz,
                1f, 0f, 0f, uvScaleX, uvScaleY
            )
            // -X Left
            addQuad(
                cx - hx, cy - hy, cz - hz,
                cx - hx, cy - hy, cz + hz,
                cx - hx, cy + hy, cz + hz,
                cx - hx, cy + hy, cz - hz,
                -1f, 0f, 0f, uvScaleX, uvScaleY
            )
            // +Y Top
            addQuad(
                cx - hx, cy + hy, cz + hz,
                cx + hx, cy + hy, cz + hz,
                cx + hx, cy + hy, cz - hz,
                cx - hx, cy + hy, cz - hz,
                0f, 1f, 0f, uvScaleX, uvScaleY
            )
            // -Y Bottom
            addQuad(
                cx - hx, cy - hy, cz - hz,
                cx + hx, cy - hy, cz - hz,
                cx + hx, cy - hy, cz + hz,
                cx - hx, cy - hy, cz + hz,
                0f, -1f, 0f, uvScaleX, uvScaleY
            )
        }

        fun addCylinder(
            cx: Float, cyBottom: Float, cz: Float,
            radius: Float, height: Float, segments: Int = 12
        ) {
            val baseIdx = positions.size / 3
            val yTop = cyBottom + height
            for (i in 0..segments) {
                val angle = (2.0 * PI * i / segments).toFloat()
                val nx = cos(angle)
                val nz = sin(angle)
                val x = cx + radius * nx
                val z = cz + radius * nz
                val u = i.toFloat() / segments

                // Bottom ring vertex
                positions.addAll(listOf(x, cyBottom, z))
                normals.addAll(listOf(nx, 0f, nz))
                uvs.addAll(listOf(u, 0f))

                // Top ring vertex
                positions.addAll(listOf(x, yTop, z))
                normals.addAll(listOf(nx, 0f, nz))
                uvs.addAll(listOf(u, height * 0.5f))
            }
            for (i in 0 until segments) {
                val b0 = baseIdx + i * 2
                val t0 = b0 + 1
                val b1 = b0 + 2
                val t1 = b0 + 3
                indices.addAll(listOf(b0, b1, t1, b0, t1, t0))
            }
        }

        fun addArchSegment(
            cz: Float,
            halfSpan: Float,
            springY: Float,
            apexY: Float,
            thickness: Float,
            depth: Float,
            steps: Int = 14
        ) {
            // Pointed gothic arch built from left and right parabolic/ogive curves meeting at apexY
            fun buildHalf(sign: Float) {
                for (i in 0 until steps) {
                    val t0 = i.toFloat() / steps
                    val t1 = (i + 1).toFloat() / steps
                    val tm = (t0 + t1) * 0.5f

                    val x0 = sign * halfSpan * (1f - t0)
                    val x1 = sign * halfSpan * (1f - t1)
                    val y0 = springY + (apexY - springY) * sin(t0 * PI.toFloat() * 0.5f)
                    val y1 = springY + (apexY - springY) * sin(t1 * PI.toFloat() * 0.5f)

                    val dx = x1 - x0
                    val dy = y1 - y0
                    val len = sqrt(dx * dx + dy * dy).coerceAtLeast(0.001f)
                    val mx = (x0 + x1) * 0.5f
                    val my = (y0 + y1) * 0.5f

                    // Approximate each arch voussoir block oriented tightly
                    addOrientedBox(
                        mx, my, cz,
                        len + 0.04f, thickness, depth,
                        dx / len, dy / len,
                        tm * 2f
                    )
                }
            }
            buildHalf(-1f)
            buildHalf(1f)
        }

        private fun addOrientedBox(
            cx: Float, cy: Float, cz: Float,
            length: Float, thick: Float, depth: Float,
            dirX: Float, dirY: Float, uOffset: Float
        ) {
            val nx = -dirY
            val ny = dirX
            val hl = length * 0.5f
            val ht = thick * 0.5f
            val hd = depth * 0.5f

            val corners = Array(8) { FloatArray(3) }
            val signs = arrayOf(
                floatArrayOf(-1f, -1f, 1f),
                floatArrayOf(1f, -1f, 1f),
                floatArrayOf(1f, 1f, 1f),
                floatArrayOf(-1f, 1f, 1f),
                floatArrayOf(-1f, -1f, -1f),
                floatArrayOf(1f, -1f, -1f),
                floatArrayOf(1f, 1f, -1f),
                floatArrayOf(-1f, 1f, -1f)
            )
            for (i in 0..7) {
                val sl = signs[i][0] * hl
                val st = signs[i][1] * ht
                val sd = signs[i][2] * hd
                corners[i][0] = cx + dirX * sl + nx * st
                corners[i][1] = cy + dirY * sl + ny * st
                corners[i][2] = cz + sd
            }

            fun quad(a: Int, b: Int, c: Int, d: Int, qnx: Float, qny: Float, qnz: Float) {
                val base = positions.size / 3
                listOf(a, b, c, d).forEach { idx ->
                    positions.addAll(listOf(corners[idx][0], corners[idx][1], corners[idx][2]))
                    normals.addAll(listOf(qnx, qny, qnz))
                }
                uvs.addAll(listOf(uOffset, 0f, uOffset + 0.35f, 0f, uOffset + 0.35f, 0.5f, uOffset, 0.5f))
                indices.addAll(listOf(base, base + 1, base + 2, base, base + 2, base + 3))
            }

            quad(0, 1, 2, 3, 0f, 0f, 1f)
            quad(5, 4, 7, 6, 0f, 0f, -1f)
            quad(3, 2, 6, 7, nx, ny, 0f)
            quad(4, 5, 1, 0, -nx, -ny, 0f)
            quad(1, 5, 6, 2, dirX, dirY, 0f)
            quad(4, 0, 3, 7, -dirX, -dirY, 0f)
        }

        fun toPrimitive(materialIndex: Int): GlbBinaryBuilder.MeshPrimitiveSpec {
            return GlbBinaryBuilder.MeshPrimitiveSpec(
                positions = positions.toFloatArray(),
                normals = normals.toFloatArray(),
                uvs = uvs.toFloatArray(),
                indices = indices.toIntArray(),
                materialIndex = materialIndex
            )
        }
    }

    fun buildGroundGridGlb(sizeMeters: Float = 80f): ByteArray {
        val h = sizeMeters * 0.5f
        val uvRepeat = sizeMeters / 2f
        val positions = floatArrayOf(
            -h, 0f, h,
            h, 0f, h,
            h, 0f, -h,
            -h, 0f, -h
        )
        val normals = floatArrayOf(
            0f, 1f, 0f,
            0f, 1f, 0f,
            0f, 1f, 0f,
            0f, 1f, 0f
        )
        val uvs = floatArrayOf(
            0f, 0f,
            uvRepeat, 0f,
            uvRepeat, uvRepeat,
            0f, uvRepeat
        )
        val indices = intArrayOf(0, 1, 2, 0, 2, 3)

        val gridPng = createGridTexturePng()
        val material = GlbBinaryBuilder.PbrMaterialSpec(
            name = "GroundGridMaterial",
            baseColor = floatArrayOf(0.85f, 0.88f, 0.92f, 1.0f),
            metallic = 0.08f,
            roughness = 0.78f,
            doubleSided = false,
            pngTextureBytes = gridPng
        )
        return GlbBinaryBuilder.buildSingleMeshGlb(
            meshName = "Ground",
            positions = positions,
            normals = normals,
            uvs = uvs,
            indices = indices,
            material = material
        )
    }

    fun buildGothicCorridorGlb(): ByteArray {
        val stoneBuilder = MeshBuilder()
        val trimBuilder = MeshBuilder()
        val lanternGlowBuilder = MeshBuilder()

        // 5 Gothic bays stretching along -Z (z = 4.0 down to -16.0)
        val bayCount = 5
        val baySpacing = 4.2f
        val halfWidth = 2.65f
        val pillarHeight = 3.2f
        val apexHeight = 5.4f

        for (b in 0..bayCount) {
            val z = 3.0f - b * baySpacing

            // Left & Right Stone Plinths + Fluted Columns
            for (side in listOf(-1f, 1f)) {
                val px = side * halfWidth
                // Plinth base
                stoneBuilder.addBox(px, 0.25f, z, 0.72f, 0.50f, 0.72f, 1f, 0.5f)
                // Main column shaft
                stoneBuilder.addCylinder(px, 0.50f, z, 0.24f, pillarHeight - 0.5f, 12)
                // Capital molding
                trimBuilder.addBox(px, pillarHeight + 0.12f, z, 0.68f, 0.24f, 0.68f, 1f, 0.4f)

                // Wall sconce bracket & warm glowing lantern crystal every bay
                if (b < bayCount) {
                    val lz = z - baySpacing * 0.5f
                    val wallX = side * (halfWidth + 0.35f)
                    trimBuilder.addBox(wallX - side * 0.18f, 2.25f, lz, 0.22f, 0.14f, 0.14f)
                    lanternGlowBuilder.addBox(wallX - side * 0.30f, 2.38f, lz, 0.14f, 0.22f, 0.14f)
                }
            }

            // Pointed Gothic Transverse Arch spanning across corridor
            stoneBuilder.addArchSegment(
                cz = z,
                halfSpan = halfWidth,
                springY = pillarHeight + 0.22f,
                apexY = apexHeight,
                thickness = 0.36f,
                depth = 0.42f,
                steps = 12
            )

            // Side Walls & Longitudinal Arcade Ribs between bays
            if (b < bayCount) {
                val midZ = z - baySpacing * 0.5f
                for (side in listOf(-1f, 1f)) {
                    // Outer Gothic stone wall with recessed depth
                    stoneBuilder.addBox(
                        side * (halfWidth + 0.52f),
                        pillarHeight * 0.55f,
                        midZ,
                        0.32f,
                        pillarHeight * 1.15f,
                        baySpacing,
                        2f,
                        2f
                    )
                    // Lower dado rail trim
                    trimBuilder.addBox(
                        side * (halfWidth + 0.34f),
                        0.95f,
                        midZ,
                        0.08f,
                        0.12f,
                        baySpacing - 0.2f
                    )
                    // Upper cornice rib
                    trimBuilder.addBox(
                        side * (halfWidth + 0.28f),
                        pillarHeight + 0.18f,
                        midZ,
                        0.16f,
                        0.18f,
                        baySpacing
                    )
                }

                // Vaulted Gothic Roof Ridge & Diagonal Rib Ceilings
                stoneBuilder.addBox(0f, apexHeight + 0.18f, midZ, 1.4f, 0.28f, baySpacing, 1f, 2f)
                stoneBuilder.addBox(-1.45f, (pillarHeight + apexHeight) * 0.5f + 0.25f, midZ, 2.4f, 0.22f, baySpacing, 1.5f, 2f)
                stoneBuilder.addBox(1.45f, (pillarHeight + apexHeight) * 0.5f + 0.25f, midZ, 2.4f, 0.22f, baySpacing, 1.5f, 2f)
            }
        }

        // Far Gothic Sanctuary Backdrop Wall + Rose Window Accent Frame
        val farZ = 3.0f - bayCount * baySpacing - 0.3f
        stoneBuilder.addBox(0f, 2.7f, farZ, halfWidth * 2.4f, 5.6f, 0.38f, 3f, 3f)
        lanternGlowBuilder.addCylinder(0f, 2.95f, farZ + 0.22f, 0.55f, 0.12f, 16)

        val stonePng = createGothicStonePng()
        val stoneNormalPng = createGothicStoneNormalPng()
        val stoneMat = GlbBinaryBuilder.PbrMaterialSpec(
            name = "GothicAshlarStone.mat",
            baseColor = floatArrayOf(0.56f, 0.58f, 0.63f, 1.0f),
            metallic = 0.08f,
            roughness = 0.72f,
            pngTextureBytes = stonePng,
            normalPngBytes = stoneNormalPng
        )

        val trimMat = GlbBinaryBuilder.PbrMaterialSpec(
            name = "DarkWroughtIron.mat",
            baseColor = floatArrayOf(0.24f, 0.26f, 0.30f, 1.0f),
            metallic = 0.82f,
            roughness = 0.34f
        )

        val glowMat = GlbBinaryBuilder.PbrMaterialSpec(
            name = "LanternEmissive.mat",
            baseColor = floatArrayOf(1.0f, 0.78f, 0.42f, 1.0f),
            metallic = 0.0f,
            roughness = 0.2f,
            emissive = floatArrayOf(3.2f, 1.8f, 0.65f)
        )

        val parts = listOf(
            GlbBinaryBuilder.MeshPartSpec(
                name = "GothicCorridor",
                primitives = listOf(
                    stoneBuilder.toPrimitive(0),
                    trimBuilder.toPrimitive(1),
                    lanternGlowBuilder.toPrimitive(2)
                )
            )
        )

        return GlbBinaryBuilder.buildSceneGlb(parts, listOf(stoneMat, trimMat, glowMat))
    }

    fun buildDefaultSphereGlb(radius: Float = 0.6f, stacks: Int = 20, slices: Int = 28): ByteArray {
        val positions = ArrayList<Float>()
        val normals = ArrayList<Float>()
        val uvs = ArrayList<Float>()
        val indices = ArrayList<Int>()

        for (i in 0..stacks) {
            val v = i.toFloat() / stacks
            val phi = v * PI.toFloat()
            for (j in 0..slices) {
                val u = j.toFloat() / slices
                val theta = u * 2f * PI.toFloat()
                val nx = cos(theta) * sin(phi)
                val ny = cos(phi)
                val nz = sin(theta) * sin(phi)
                positions.addAll(listOf(nx * radius, ny * radius + radius, nz * radius))
                normals.addAll(listOf(nx, ny, nz))
                uvs.addAll(listOf(u, v))
            }
        }
        val stride = slices + 1
        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                val a = i * stride + j
                val b = a + stride
                indices.addAll(listOf(a, b, a + 1, b, b + 1, a + 1))
            }
        }
        val mat = GlbBinaryBuilder.PbrMaterialSpec(
            name = "DefaultMaterial0.mat",
            baseColor = floatArrayOf(0.102f, 0.451f, 0.910f, 1.0f),
            metallic = 0.35f,
            roughness = 0.28f
        )
        return GlbBinaryBuilder.buildSingleMeshGlb(
            meshName = "Sphere",
            positions = positions.toFloatArray(),
            normals = normals.toFloatArray(),
            uvs = uvs.toFloatArray(),
            indices = indices.toIntArray(),
            material = mat
        )
    }

    fun buildGizmoAxesGlb(): ByteArray {
        val xBuilder = MeshBuilder()
        val yBuilder = MeshBuilder()
        val zBuilder = MeshBuilder()

        // X Axis Red (pointing +X)
        xBuilder.addBox(0.55f, 0f, 0f, 1.1f, 0.045f, 0.045f)
        xBuilder.addBox(1.15f, 0f, 0f, 0.16f, 0.12f, 0.12f)
        // Y Axis Green (pointing +Y)
        yBuilder.addBox(0f, 0.55f, 0f, 0.045f, 1.1f, 0.045f)
        yBuilder.addBox(0f, 1.15f, 0f, 0.12f, 0.16f, 0.12f)
        // Z Axis Blue (pointing +Z)
        zBuilder.addBox(0f, 0f, 0.55f, 0.045f, 0.045f, 1.1f)
        zBuilder.addBox(0f, 0f, 1.15f, 0.12f, 0.12f, 0.16f)

        val xMat = GlbBinaryBuilder.PbrMaterialSpec(
            name = "GizmoX",
            baseColor = floatArrayOf(0.95f, 0.22f, 0.22f, 1.0f),
            metallic = 0.1f,
            roughness = 0.4f,
            emissive = floatArrayOf(0.85f, 0.12f, 0.12f)
        )
        val yMat = GlbBinaryBuilder.PbrMaterialSpec(
            name = "GizmoY",
            baseColor = floatArrayOf(0.25f, 0.85f, 0.35f, 1.0f),
            metallic = 0.1f,
            roughness = 0.4f,
            emissive = floatArrayOf(0.12f, 0.80f, 0.22f)
        )
        val zMat = GlbBinaryBuilder.PbrMaterialSpec(
            name = "GizmoZ",
            baseColor = floatArrayOf(0.18f, 0.52f, 0.98f, 1.0f),
            metallic = 0.1f,
            roughness = 0.4f,
            emissive = floatArrayOf(0.10f, 0.45f, 0.95f)
        )

        return GlbBinaryBuilder.buildSceneGlb(
            parts = listOf(
                GlbBinaryBuilder.MeshPartSpec(
                    name = "TransformGizmo",
                    primitives = listOf(
                        xBuilder.toPrimitive(0),
                        yBuilder.toPrimitive(1),
                        zBuilder.toPrimitive(2)
                    )
                )
            ),
            materials = listOf(xMat, yMat, zMat)
        )
    }

    private fun createGridTexturePng(): ByteArray {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(26, 29, 35))

        val subPaint = Paint().apply {
            color = Color.rgb(42, 47, 56)
            strokeWidth = 2f
        }
        val majorPaint = Paint().apply {
            color = Color.rgb(68, 92, 128)
            strokeWidth = 4f
        }
        val step = size / 4
        for (i in 1..3) {
            val pos = (i * step).toFloat()
            canvas.drawLine(pos, 0f, pos, size.toFloat(), subPaint)
            canvas.drawLine(0f, pos, size.toFloat(), pos, subPaint)
        }
        canvas.drawLine(0f, 0f, size.toFloat(), 0f, majorPaint)
        canvas.drawLine(0f, 0f, 0f, size.toFloat(), majorPaint)

        return ByteArrayOutputStream().use { baos ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
            bmp.recycle()
            baos.toByteArray()
        }
    }

    private fun createGothicStonePng(): ByteArray {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(88, 92, 102))

        val mortarPaint = Paint().apply {
            color = Color.rgb(45, 48, 55)
            strokeWidth = 4f
        }
        val blockPaint = Paint()
        val rows = 4
        val cols = 2
        val rowH = size / rows
        val colW = size / cols

        for (r in 0 until rows) {
            val y = r * rowH
            val offset = if (r % 2 == 1) colW / 2 else 0
            for (c in -1..cols) {
                val x = c * colW + offset
                val shade = 78 + ((r * 13 + (c + 2) * 19) % 28)
                blockPaint.color = Color.rgb(shade, shade + 2, shade + 8)
                canvas.drawRect(
                    (x + 2).toFloat(),
                    (y + 2).toFloat(),
                    (x + colW - 2).toFloat(),
                    (y + rowH - 2).toFloat(),
                    blockPaint
                )
                canvas.drawLine(x.toFloat(), y.toFloat(), x.toFloat(), (y + rowH).toFloat(), mortarPaint)
            }
            canvas.drawLine(0f, y.toFloat(), size.toFloat(), y.toFloat(), mortarPaint)
        }

        return ByteArrayOutputStream().use { baos ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
            bmp.recycle()
            baos.toByteArray()
        }
    }

    private fun createGothicStoneNormalPng(): ByteArray {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        // Neutral normal (128, 128, 255)
        canvas.drawColor(Color.rgb(128, 128, 255))

        val bevelTop = Paint().apply {
            color = Color.rgb(128, 175, 240)
            strokeWidth = 3f
        }
        val bevelBottom = Paint().apply {
            color = Color.rgb(128, 80, 240)
            strokeWidth = 3f
        }
        val bevelLeft = Paint().apply {
            color = Color.rgb(80, 128, 240)
            strokeWidth = 3f
        }
        val rows = 4
        val cols = 2
        val rowH = size / rows
        val colW = size / cols

        for (r in 0 until rows) {
            val y = r * rowH.toFloat()
            canvas.drawLine(0f, y + 2f, size.toFloat(), y + 2f, bevelTop)
            canvas.drawLine(0f, y + rowH - 2f, size.toFloat(), y + rowH - 2f, bevelBottom)
            val offset = if (r % 2 == 1) colW / 2 else 0
            for (c in 0..cols) {
                val x = (c * colW + offset).toFloat()
                canvas.drawLine(x, y, x, y + rowH, bevelLeft)
            }
        }

        return ByteArrayOutputStream().use { baos ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
            bmp.recycle()
            baos.toByteArray()
        }
    }
}
