package com.example.engine

import android.content.Context
import android.opengl.Matrix
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import com.example.importer.ProceduralMeshFactory
import com.example.model.MaterialProperties
import com.example.model.PostProcessingConfig
import com.example.model.SceneObjectNode
import com.example.model.SceneObjectType
import com.example.model.TransformData
import com.example.model.Vec3
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Colors
import com.google.android.filament.Engine
import com.google.android.filament.Entity
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.Skybox
import com.google.android.filament.SwapChain
import com.google.android.filament.Texture
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.utils.Utils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Pure Google Filament PBR rendering controller.
 * Manages Engine, Scene, View, SwapChain, Studio HDRI IBL, PCF 2048px Soft Shadows,
 * Post-Processing Stack (Bloom, SSAO, ACES Tone Mapping, Volumetric Fog),
 * and dynamic glTF asset transforms/materials/gizmos.
 */
class FilamentEngineController(
    private val context: Context,
    private val onLog: (String, String) -> Unit
) {
    companion object {
        init {
            Filament.init()
            Gltfio.init()
            Utils.init()
        }
    }

    private val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var engine: Engine? = null
    private var renderer: Renderer? = null
    private var scene: Scene? = null
    private var view: View? = null
    private var camera: Camera? = null
    private var swapChain: SwapChain? = null
    private var uiHelper: UiHelper? = null
    private var attachedTextureRef: WeakReference<TextureView>? = null

    private var materialProvider: UbershaderProvider? = null
    private var assetLoader: AssetLoader? = null
    private var resourceLoader: ResourceLoader? = null

    private var indirectLight: IndirectLight? = null
    private var skybox: Skybox? = null
    private var iblCubemapTex: Texture? = null
    private var colorGrading: ColorGrading? = null

    @Entity private var cameraEntity: Int = 0
    @Entity private var sunLightEntity: Int = 0
    private val pointLightEntities = mutableListOf<Int>()

    private val loadedAssets = mutableMapOf<String, FilamentAsset>()
    private val assetAddedToScene = mutableSetOf<String>()
    private val chunkAssets = mutableMapOf<String, FilamentAsset>()
    private val chunkInScene = mutableSetOf<String>()
    private val dynamicEntities = mutableMapOf<String, FilamentAsset>()
    private val dynamicInScene = mutableSetOf<String>()
    private var gizmoAsset: FilamentAsset? = null
    private var gizmoInScene = false

    private var surfaceWidth = 0
    private var surfaceHeight = 0
    private var isInitialized = false
    private var isSurfaceReady = false

    // Orbit / Third-Person Camera State
    var camTargetX = -45f
    var camTargetY = 1.8f
    var camTargetZ = -31f
    var camYawDeg = 22f
    var camPitchDeg = 18f
    var camDistance = 24f
    private val fovDeg = 54.0

    // Frame callback for Choreographer render loop
    private val choreographer = Choreographer.getInstance()
    private var isRendering = false
    private var lastFrameNanos = 0L
    var onFrameStep: ((Float) -> Unit)? = null
    var onFpsUpdate: ((Int) -> Unit)? = null
    private var fpsFrameCount = 0
    private var fpsAccumNanos = 0L

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isRendering) return
            choreographer.postFrameCallback(this)

            if (lastFrameNanos != 0L) {
                val dt = ((frameTimeNanos - lastFrameNanos) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.05f)
                onFrameStep?.invoke(dt)

                fpsFrameCount++
                fpsAccumNanos += (frameTimeNanos - lastFrameNanos)
                if (fpsAccumNanos >= 1_000_000_000L) {
                    onFpsUpdate?.invoke(fpsFrameCount)
                    fpsFrameCount = 0
                    fpsAccumNanos = 0L
                }
            }
            lastFrameNanos = frameTimeNanos

            renderFrame(frameTimeNanos)
        }
    }

    fun isReady(): Boolean = isInitialized

    fun attachSurface(
        textureView: TextureView,
        initialObjects: List<SceneObjectNode>,
        initialPost: PostProcessingConfig,
        selectedId: String?
    ) {
        if (isInitialized) {
            if (attachedTextureRef?.get() !== textureView) {
                isSurfaceReady = false
                surfaceWidth = 0
                surfaceHeight = 0
                uiHelper?.detach()
                uiHelper?.attachTo(textureView)
                attachedTextureRef = WeakReference(textureView)
                if (textureView.isAvailable && textureView.width > 0 && textureView.height > 0) {
                    uiHelper?.renderCallback?.onResized(textureView.width, textureView.height)
                }
            }
            startRenderLoop()
            return
        }

        try {
            val eng = Engine.create()
            engine = eng
            renderer = eng.createRenderer().apply {
                frameRateOptions = Renderer.FrameRateOptions().apply {
                    interval = 1f
                }
                clearOptions = clearOptions.apply {
                    clear = true
                    discard = true
                }
            }
            scene = eng.createScene()
            view = eng.createView().apply {
                dynamicResolutionOptions = View.DynamicResolutionOptions().apply {
                    enabled = true
                    minScale = 0.55f
                    maxScale = 1.0f
                    quality = View.QualityLevel.LOW
                }
            }

            val em = EntityManager.get()
            cameraEntity = em.create()
            camera = eng.createCamera(cameraEntity)

            view?.scene = scene
            view?.camera = camera

            materialProvider = UbershaderProvider(eng)
            assetLoader = AssetLoader(eng, materialProvider!!, em)
            resourceLoader = ResourceLoader(eng)

            setupLights(eng)
            applyPostProcessing(initialPost)
            updateCameraMatrix()

            isInitialized = true
            attachedTextureRef = WeakReference(textureView)

            val helper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK).apply {
                renderCallback = object : UiHelper.RendererCallback {
                    override fun onNativeWindowChanged(surface: Surface) {
                        isSurfaceReady = false
                        swapChain?.let {
                            eng.destroySwapChain(it)
                            eng.flushAndWait(500_000_000L)
                        }
                        if (surface.isValid) {
                            swapChain = eng.createSwapChain(surface)
                            isSurfaceReady = true
                        } else {
                            swapChain = null
                        }
                    }

                    override fun onDetachedFromSurface() {
                        isSurfaceReady = false
                        swapChain?.let {
                            eng.destroySwapChain(it)
                            eng.flushAndWait(500_000_000L)
                        }
                        swapChain = null
                    }

                    override fun onResized(width: Int, height: Int) {
                        if (width <= 0 || height <= 0) {
                            isSurfaceReady = false
                            return
                        }
                        surfaceWidth = width
                        surfaceHeight = height
                        view?.viewport = Viewport(0, 0, surfaceWidth, surfaceHeight)
                        val aspect = surfaceWidth.toDouble() / surfaceHeight.toDouble()
                        camera?.setProjection(fovDeg, aspect, 0.25, 1200.0, Camera.Fov.VERTICAL)
                    }
                }
            }
            helper.attachTo(textureView)
            uiHelper = helper
            if (textureView.isAvailable && textureView.width > 0 && textureView.height > 0 && surfaceWidth <= 0) {
                helper.renderCallback?.onResized(textureView.width, textureView.height)
            }

            // Generate procedural meshes and prefiltered studio cubemap IBL off the main thread
            controllerScope.launch {
                val groundGlb = ProceduralMeshFactory.buildGroundGridGlb()
                val corridorGlb = ProceduralMeshFactory.buildGothicCorridorGlb()
                val gizmoGlb = ProceduralMeshFactory.buildGizmoAxesGlb()
                val cubemapSize = 64
                val cubemapLevels = 7
                val cubemapMips = buildStudioCubemapMips(cubemapSize, cubemapLevels)

                withContext(Dispatchers.Main) {
                    if (!isInitialized) return@withContext
                    setupStudioIblAndSkybox(eng, cubemapSize, cubemapLevels, cubemapMips)
                    loadPrebuiltGeometry(eng, initialObjects, groundGlb, corridorGlb, gizmoGlb)
                    updateSelectionGizmo(initialObjects.firstOrNull { it.id == selectedId })
                }
            }

            onLog("FILAMENT", "Filament PBR Engine initialized (IBL + PCF 2048 + ACES + SSAO + Bloom)")
            startRenderLoop()
        } catch (t: Throwable) {
            isInitialized = false
            isSurfaceReady = false
            onLog("ERROR", "Filament init failed: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    fun detachSurface(textureView: TextureView) {
        if (attachedTextureRef?.get() === textureView) {
            isSurfaceReady = false
            uiHelper?.detach()
            attachedTextureRef = null
        }
    }

    fun startRenderLoop() {
        if (!isRendering) {
            isRendering = true
            lastFrameNanos = 0L
            choreographer.postFrameCallback(frameCallback)
        }
    }

    fun pauseRenderLoop() {
        isRendering = false
        choreographer.removeFrameCallback(frameCallback)
    }

    private fun renderFrame(frameTimeNanos: Long) {
        if (!isInitialized || !isSurfaceReady || surfaceWidth <= 0 || surfaceHeight <= 0) return
        val tv = attachedTextureRef?.get() ?: return
        if (!tv.isAvailable || tv.width <= 0 || tv.height <= 0) return
        val sc = swapChain ?: return
        val r = renderer ?: return
        val v = view ?: return
        if (uiHelper?.isReadyToRender != true) return

        if (r.beginFrame(sc, frameTimeNanos)) {
            r.render(v)
            r.endFrame()
        }
    }

    private data class CubemapMipUpload(
        val buffer: ByteBuffer,
        val faceOffsets: IntArray
    )

    private fun buildStudioCubemapMips(baseSize: Int, levels: Int): List<CubemapMipUpload> {
        val mips = ArrayList<CubemapMipUpload>(levels)
        for (level in 0 until levels) {
            val s = max(1, baseSize shr level)
            val roughness = level.toFloat() / max(1, levels - 1)
            val faceBytes = s * s * 4
            val buf = ByteBuffer.allocateDirect(faceBytes * 6).order(ByteOrder.nativeOrder())
            val offsets = IntArray(6) { f -> f * faceBytes }

            for (face in 0 until 6) {
                for (py in 0 until s) {
                    val v = ((py + 0.5f) / s) * 2f - 1f
                    for (px in 0 until s) {
                        val u = ((px + 0.5f) / s) * 2f - 1f
                        var dx: Float
                        var dy: Float
                        var dz: Float
                        when (face) {
                            0 -> { dx = 1f; dy = -v; dz = -u }   // +X
                            1 -> { dx = -1f; dy = -v; dz = u }   // -X
                            2 -> { dx = u; dy = 1f; dz = v }     // +Y
                            3 -> { dx = u; dy = -1f; dz = -v }   // -Y
                            4 -> { dx = u; dy = -v; dz = 1f }    // +Z
                            else -> { dx = -u; dy = -v; dz = -1f } // -Z
                        }
                        val invLen = 1f / sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-5f)
                        dx *= invLen; dy *= invLen; dz *= invLen

                        // Bright Garot City daylight sky + golden-hour sun + warm ground bounce
                        val upFactor = ((dy + 1f) * 0.5f).coerceIn(0f, 1f)
                        val sunGlow = max(0f, dy * 0.72f + dx * 0.38f + dz * 0.25f)
                            .pow(max(1.5f, 12f * (1f - roughness * 0.85f)))
                        val horizonGlow = max(0f, 1f - kotlin.math.abs(dy) * (3.2f - roughness * 2.0f))
                        val groundBounce = max(0f, -dy * 0.6f + 0.2f) * (1f - upFactor)

                        val r = (56f + upFactor * 42f + sunGlow * 195f + horizonGlow * 110f + groundBounce * 42f).toInt().coerceIn(0, 255)
                        val g = (92f + upFactor * 64f + sunGlow * 185f + horizonGlow * 124f + groundBounce * 38f).toInt().coerceIn(0, 255)
                        val b = (146f + upFactor * 88f + sunGlow * 155f + horizonGlow * 138f + groundBounce * 32f).toInt().coerceIn(0, 255)

                        buf.put(r.toByte())
                        buf.put(g.toByte())
                        buf.put(b.toByte())
                        buf.put(255.toByte())
                    }
                }
            }
            buf.flip()
            mips.add(CubemapMipUpload(buf, offsets))
        }
        return mips
    }

    private fun setupStudioIblAndSkybox(
        eng: Engine,
        baseSize: Int,
        levels: Int,
        mips: List<CubemapMipUpload>
    ) {
        try {
            val cubemap = Texture.Builder()
                .width(baseSize)
                .height(baseSize)
                .levels(levels)
                .sampler(Texture.Sampler.SAMPLER_CUBEMAP)
                .format(Texture.InternalFormat.RGBA8)
                .usage(Texture.Usage.SAMPLEABLE)
                .build(eng)

            mips.forEachIndexed { level, mip ->
                val pbd = Texture.PixelBufferDescriptor(
                    mip.buffer,
                    Texture.Format.RGBA,
                    Texture.Type.UBYTE
                )
                cubemap.setImage(eng, level, pbd, mip.faceOffsets)
            }

            iblCubemapTex = cubemap

            // 3-band spherical harmonics irradiance matching Garot City daylight HDRI
            val sh = floatArrayOf(
                0.48f, 0.54f, 0.62f,
                0.16f, 0.19f, 0.24f,
                0.04f, 0.04f, 0.06f,
                -0.02f, 0.00f, 0.03f,
                0.05f, 0.05f, 0.06f,
                0.02f, 0.02f, 0.03f,
                0.06f, 0.07f, 0.08f,
                -0.02f, -0.02f, -0.02f,
                0.02f, 0.02f, 0.03f
            )

            indirectLight = IndirectLight.Builder()
                .reflections(cubemap)
                .irradiance(3, sh)
                .intensity(36_000f)
                .build(eng)
            scene?.indirectLight = indirectLight

            skybox = Skybox.Builder()
                .environment(cubemap)
                .intensity(28_000f)
                .build(eng)
            scene?.skybox = skybox
        } catch (e: Exception) {
            onLog("WARNING", "IBL cubemap fallback active: ${e.message}")
            val sh = floatArrayOf(0.45f, 0.52f, 0.64f)
            indirectLight = IndirectLight.Builder()
                .irradiance(1, sh)
                .intensity(34_000f)
                .build(eng)
            scene?.indirectLight = indirectLight
            skybox = Skybox.Builder().color(0.28f, 0.48f, 0.72f, 1.0f).build(eng)
            scene?.skybox = skybox
        }
    }

    private fun setupLights(eng: Engine) {
        val em = EntityManager.get()
        // Main Directional Sun Light with 2048px PCF Shadows
        sunLightEntity = em.create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.96f, 0.88f)
            .intensity(110_000f)
            .direction(-0.35f, -0.82f, -0.45f)
            .castShadows(true)
            .shadowOptions(
                LightManager.ShadowOptions().apply {
                    mapSize = 2048
                    shadowCascades = 1
                    constantBias = 0.001f
                    normalBias = 1.0f
                    screenSpaceContactShadows = false
                }
            )
            .build(eng, sunLightEntity)
        scene?.addEntity(sunLightEntity)

        // Warm Gothic Corridor Sconce Point Lights along bays
        val lightPositions = listOf(
            floatArrayOf(-2.2f, 2.55f, 0.9f),
            floatArrayOf(2.2f, 2.55f, -3.3f),
            floatArrayOf(-2.2f, 2.55f, -7.5f),
            floatArrayOf(2.2f, 2.55f, -11.7f)
        )
        lightPositions.forEach { pos ->
            val pe = em.create()
            LightManager.Builder(LightManager.Type.POINT)
                .color(1.0f, 0.72f, 0.36f)
                .intensity(45_000f)
                .falloff(10.5f)
                .position(pos[0], pos[1], pos[2])
                .castShadows(false)
                .build(eng, pe)
            scene?.addEntity(pe)
            pointLightEntities.add(pe)
        }
    }

    fun applyPostProcessing(config: PostProcessingConfig) {
        val v = view ?: return
        val eng = engine ?: return

        v.isPostProcessingEnabled = true
        v.setShadowType(if (config.pcfShadows) View.ShadowType.PCF else View.ShadowType.DPCF)

        v.bloomOptions = v.bloomOptions.apply {
            enabled = config.bloomEnabled
            strength = config.bloomStrength
            resolution = 360
            levels = 4
            quality = View.QualityLevel.LOW
        }

        v.ambientOcclusionOptions = v.ambientOcclusionOptions.apply {
            enabled = config.ssaoEnabled
            radius = 0.35f
            power = 1.15f
            intensity = 1.1f
            resolution = 0.5f
            quality = View.QualityLevel.LOW
            upsampling = View.QualityLevel.LOW
        }

        v.setFogOptions(
            View.FogOptions().apply {
                enabled = config.fogEnabled
                distance = config.fogDistance
                density = config.fogDensity
                maximumOpacity = 0.75f
                height = 0.0f
                heightFalloff = 0.35f
                inScatteringStart = 2.0f
                inScatteringSize = 16.0f
                color = Colors.toLinear(Colors.RgbType.SRGB, 0.055f, 0.072f, 0.115f)
            }
        )

        colorGrading?.let { eng.destroyColorGrading(it) }
        val toneMapper = if (config.acesToneMapping) ToneMapper.ACES() else ToneMapper.Linear()
        colorGrading = ColorGrading.Builder()
            .toneMapper(toneMapper)
            .exposure(1.05f)
            .contrast(1.06f)
            .saturation(1.08f)
            .build(eng)
        v.colorGrading = colorGrading
    }

    private fun loadPrebuiltGeometry(
        eng: Engine,
        initialObjects: List<SceneObjectNode>,
        groundGlb: ByteArray,
        corridorGlb: ByteArray,
        gizmoGlb: ByteArray
    ) {
        val groundObj = initialObjects.firstOrNull { it.type == SceneObjectType.GROUND }
        if (groundObj != null) {
            loadGlbBytesForObject(groundObj, groundGlb)
        }

        val envObj = initialObjects.firstOrNull { it.type == SceneObjectType.ENVIRONMENT }
        if (envObj != null) {
            loadGlbBytesForObject(envObj, corridorGlb)
        }

        val loader = assetLoader ?: return
        val resLoader = resourceLoader ?: return
        val gizmoBuf = ByteBuffer.allocateDirect(gizmoGlb.size).apply {
            put(gizmoGlb)
            flip()
        }
        val gizmo = loader.createAsset(gizmoBuf)
        if (gizmo != null) {
            resLoader.loadResources(gizmo)
            gizmo.releaseSourceData()
            gizmoAsset = gizmo
            val rm = eng.renderableManager
            gizmo.entities.forEach { e ->
                if (rm.hasComponent(e)) {
                    val inst = rm.getInstance(e)
                    rm.setCastShadows(inst, false)
                    rm.setReceiveShadows(inst, false)
                }
            }
        }

        initialObjects.filter { it.type == SceneObjectType.MESH }.forEach { node ->
            val path = node.modelFilePath
            if (path != null && java.io.File(path).exists()) {
                loadGlbBytesForObject(node, java.io.File(path).readBytes())
            } else {
                loadGlbBytesForObject(node, ProceduralMeshFactory.buildDefaultSphereGlb())
            }
        }
    }

    fun loadGlbBytesForObject(node: SceneObjectNode, glbBytes: ByteArray): Boolean {
        val eng = engine ?: return false
        val loader = assetLoader ?: return false
        val resLoader = resourceLoader ?: return false
        val sc = scene ?: return false

        // Remove existing if replacing
        removeObjectAsset(node.id)

        val direct = ByteBuffer.allocateDirect(glbBytes.size).apply {
            put(glbBytes)
            flip()
        }
        val asset = loader.createAsset(direct) ?: run {
            onLog("ERROR", "gltfio failed to parse asset for ${node.name}")
            return false
        }
        resLoader.loadResources(asset)
        asset.releaseSourceData()

        loadedAssets[node.id] = asset
        if (node.isVisible && node.isChecked) {
            sc.addEntities(asset.entities)
            assetAddedToScene.add(node.id)
        }

        applyShadowFlags(eng, asset, node.castShadows, node.receiveShadows)
        applyTransformToAsset(node.id, node.transform)
        if (node.type == SceneObjectType.MESH) {
            applyMaterialToObject(node.id, node.material)
        }
        return true
    }

    fun removeObjectAsset(objectId: String) {
        val asset = loadedAssets.remove(objectId) ?: return
        if (assetAddedToScene.remove(objectId)) {
            scene?.removeEntities(asset.entities)
        }
        assetLoader?.destroyAsset(asset)
    }

    fun syncObjectVisibility(node: SceneObjectNode) {
        val asset = loadedAssets[node.id] ?: return
        val sc = scene ?: return
        val shouldShow = node.isVisible && node.isChecked
        val currentlyShown = assetAddedToScene.contains(node.id)

        if (shouldShow && !currentlyShown) {
            sc.addEntities(asset.entities)
            assetAddedToScene.add(node.id)
        } else if (!shouldShow && currentlyShown) {
            sc.removeEntities(asset.entities)
            assetAddedToScene.remove(node.id)
        }

        if (node.type == SceneObjectType.ENVIRONMENT) {
            pointLightEntities.forEach { le ->
                if (shouldShow) sc.addEntity(le) else sc.removeEntity(le)
            }
        }
    }

    fun applyTransformToAsset(objectId: String, transform: TransformData) {
        val eng = engine ?: return
        val asset = loadedAssets[objectId] ?: return
        val tm = eng.transformManager
        val rootInst = tm.getInstance(asset.root)
        if (rootInst != 0) {
            val mat = FloatArray(16)
            Matrix.setIdentityM(mat, 0)
            Matrix.translateM(mat, 0, transform.position.x, transform.position.y, transform.position.z)
            Matrix.rotateM(mat, 0, transform.rotation.y, 0f, 1f, 0f)
            Matrix.rotateM(mat, 0, transform.rotation.x, 1f, 0f, 0f)
            Matrix.rotateM(mat, 0, transform.rotation.z, 0f, 0f, 1f)
            Matrix.scaleM(mat, 0, transform.scale.x, transform.scale.y, transform.scale.z)
            tm.setTransform(rootInst, mat)
        }
    }

    fun applyMaterialToObject(objectId: String, matProps: MaterialProperties) {
        val eng = engine ?: return
        val asset = loadedAssets[objectId] ?: return
        val rm = eng.renderableManager

        val a = ((matProps.albedoHex ushr 24) and 0xFF) / 255f
        val r = ((matProps.albedoHex ushr 16) and 0xFF) / 255f
        val g = ((matProps.albedoHex ushr 8) and 0xFF) / 255f
        val b = (matProps.albedoHex and 0xFF) / 255f

        asset.entities.forEach { entity ->
            if (rm.hasComponent(entity)) {
                val ri = rm.getInstance(entity)
                val primCount = rm.getPrimitiveCount(ri)
                for (p in 0 until primCount) {
                    val mi = rm.getMaterialInstanceAt(ri, p)
                    val filamentMat = mi.material
                    if (filamentMat.hasParameter("baseColorFactor")) {
                        val lin = Colors.toLinear(Colors.RgbType.SRGB, r, g, b)
                        mi.setParameter("baseColorFactor", lin[0], lin[1], lin[2], a)
                    }
                    if (filamentMat.hasParameter("metallicFactor")) {
                        mi.setParameter("metallicFactor", matProps.metallic.coerceIn(0f, 1f))
                    }
                    if (filamentMat.hasParameter("roughnessFactor")) {
                        mi.setParameter("roughnessFactor", matProps.roughness.coerceIn(0.04f, 1f))
                    }
                    if (filamentMat.hasParameter("emissiveFactor")) {
                        val e = matProps.emissiveIntensity.coerceIn(0f, 5f)
                        mi.setParameter("emissiveFactor", r * e, g * e, b * e)
                    }
                }
            }
        }
    }

    fun updateShadowSettings(objectId: String, cast: Boolean, receive: Boolean) {
        val eng = engine ?: return
        val asset = loadedAssets[objectId] ?: return
        applyShadowFlags(eng, asset, cast, receive)
    }

    private fun applyShadowFlags(eng: Engine, asset: FilamentAsset, cast: Boolean, receive: Boolean) {
        val rm = eng.renderableManager
        asset.entities.forEach { e ->
            if (rm.hasComponent(e)) {
                val inst = rm.getInstance(e)
                rm.setCastShadows(inst, cast)
                rm.setReceiveShadows(inst, receive)
            }
        }
    }

    fun updateSelectionGizmo(selected: SceneObjectNode?) {
        val eng = engine ?: return
        val sc = scene ?: return
        val gizmo = gizmoAsset ?: return

        val showGizmo = selected != null &&
            selected.type != SceneObjectType.POST_PROCESSING &&
            selected.type != SceneObjectType.SPEC_UI

        if (showGizmo && selected != null) {
            if (!gizmoInScene) {
                sc.addEntities(gizmo.entities)
                gizmoInScene = true
            }
            val tm = eng.transformManager
            val inst = tm.getInstance(gizmo.root)
            if (inst != 0) {
                val mat = FloatArray(16)
                Matrix.setIdentityM(mat, 0)
                val pos = selected.transform.position
                val yOffset = if (selected.type == SceneObjectType.GROUND) 0.06f else 0.55f
                Matrix.translateM(mat, 0, pos.x, pos.y + yOffset, pos.z)
                Matrix.rotateM(mat, 0, selected.transform.rotation.y, 0f, 1f, 0f)
                tm.setTransform(inst, mat)
            }
        } else if (gizmoInScene) {
            sc.removeEntities(gizmo.entities)
            gizmoInScene = false
        }
    }

    fun orbitCamera(deltaYaw: Float, deltaPitch: Float) {
        camYawDeg = (camYawDeg + deltaYaw) % 360f
        camPitchDeg = (camPitchDeg + deltaPitch).coerceIn(-15f, 75f)
        updateCameraMatrix()
    }

    fun zoomCamera(scaleFactor: Float) {
        camDistance = (camDistance / scaleFactor).coerceIn(2.2f, 140.0f)
        updateCameraMatrix()
    }

    fun focusCameraOn(target: Vec3) {
        camTargetX = target.x
        camTargetY = target.y + 1.0f
        camTargetZ = target.z
        updateCameraMatrix()
    }

    fun setThirdPersonCamera(
        targetPos: Vec3,
        lookYawDeg: Float,
        pitchDeg: Float,
        isDriving: Boolean
    ) {
        camTargetX = targetPos.x
        camTargetY = targetPos.y + if (isDriving) 1.55f else 1.45f
        camTargetZ = targetPos.z
        camYawDeg = lookYawDeg
        camPitchDeg = pitchDeg.coerceIn(6f, 48f)
        camDistance = if (isDriving) 10.5f else 6.8f
        updateCameraMatrix()
    }

    fun getCameraWorldPosition(): Vec3 {
        val yawRad = Math.toRadians(camYawDeg.toDouble())
        val pitchRad = Math.toRadians(camPitchDeg.toDouble())
        val eyeX = camTargetX + camDistance * cos(pitchRad) * sin(yawRad)
        val eyeY = max(0.35, camTargetY + camDistance * sin(pitchRad))
        val eyeZ = camTargetZ + camDistance * cos(pitchRad) * cos(yawRad)
        return Vec3(eyeX.toFloat(), eyeY.toFloat(), eyeZ.toFloat())
    }

    fun updateCameraMatrix() {
        val cam = camera ?: return
        val yawRad = Math.toRadians(camYawDeg.toDouble())
        val pitchRad = Math.toRadians(camPitchDeg.toDouble())

        val eyeX = camTargetX + camDistance * cos(pitchRad) * sin(yawRad)
        val eyeY = max(0.35, camTargetY + camDistance * sin(pitchRad))
        val eyeZ = camTargetZ + camDistance * cos(pitchRad) * cos(yawRad)

        cam.lookAt(
            eyeX, eyeY, eyeZ,
            camTargetX.toDouble(), camTargetY.toDouble(), camTargetZ.toDouble(),
            0.0, 1.0, 0.0
        )
    }

    fun loadChunkAsset(chunkKey: String, center: Vec3, glbBytes: ByteArray): Boolean {
        val eng = engine ?: return false
        val loader = assetLoader ?: return false
        val resLoader = resourceLoader ?: return false
        val sc = scene ?: return false

        unloadChunkAsset(chunkKey)

        val direct = ByteBuffer.allocateDirect(glbBytes.size).apply {
            put(glbBytes)
            flip()
        }
        val asset = loader.createAsset(direct) ?: return false
        resLoader.loadResources(asset)
        asset.releaseSourceData()

        chunkAssets[chunkKey] = asset
        sc.addEntities(asset.entities)
        chunkInScene.add(chunkKey)

        // Chunk ground & buildings cast + receive shadows
        applyShadowFlags(eng, asset, cast = true, receive = true)
        setAssetMatrix(eng, asset, center, 0f, 1f)
        return true
    }

    fun unloadChunkAsset(chunkKey: String) {
        val asset = chunkAssets.remove(chunkKey) ?: return
        if (chunkInScene.remove(chunkKey)) {
            scene?.removeEntities(asset.entities)
        }
        assetLoader?.destroyAsset(asset)
    }

    fun setChunkVisibility(chunkKey: String, visible: Boolean) {
        val asset = chunkAssets[chunkKey] ?: return
        val sc = scene ?: return
        val currentlyShown = chunkInScene.contains(chunkKey)
        if (visible && !currentlyShown) {
            sc.addEntities(asset.entities)
            chunkInScene.add(chunkKey)
        } else if (!visible && currentlyShown) {
            sc.removeEntities(asset.entities)
            chunkInScene.remove(chunkKey)
        }
    }

    fun hasDynamicAsset(id: String): Boolean = dynamicEntities.containsKey(id)

    fun upsertDynamicGlb(
        id: String,
        glbBytes: ByteArray,
        pos: Vec3,
        yawDeg: Float,
        visible: Boolean = true,
        castShadows: Boolean = true
    ): Boolean {
        val eng = engine ?: return false
        val loader = assetLoader ?: return false
        val resLoader = resourceLoader ?: return false
        val sc = scene ?: return false

        removeDynamicAsset(id)

        val direct = ByteBuffer.allocateDirect(glbBytes.size).apply {
            put(glbBytes)
            flip()
        }
        val asset = loader.createAsset(direct) ?: return false
        resLoader.loadResources(asset)
        asset.releaseSourceData()

        dynamicEntities[id] = asset
        if (visible) {
            sc.addEntities(asset.entities)
            dynamicInScene.add(id)
        }
        applyShadowFlags(eng, asset, cast = castShadows, receive = true)
        setAssetMatrix(eng, asset, pos, yawDeg, 1f)
        return true
    }

    fun updateDynamicTransform(id: String, pos: Vec3, yawDeg: Float, scale: Float = 1f) {
        val eng = engine ?: return
        val asset = dynamicEntities[id] ?: return
        setAssetMatrix(eng, asset, pos, yawDeg, scale)
    }

    fun setDynamicVisibility(id: String, visible: Boolean) {
        val asset = dynamicEntities[id] ?: return
        val sc = scene ?: return
        val currentlyShown = dynamicInScene.contains(id)
        if (visible && !currentlyShown) {
            sc.addEntities(asset.entities)
            dynamicInScene.add(id)
        } else if (!visible && currentlyShown) {
            sc.removeEntities(asset.entities)
            dynamicInScene.remove(id)
        }
    }

    fun removeDynamicAsset(id: String) {
        val asset = dynamicEntities.remove(id) ?: return
        if (dynamicInScene.remove(id)) {
            scene?.removeEntities(asset.entities)
        }
        assetLoader?.destroyAsset(asset)
    }

    fun dynamicAssetIds(): Set<String> = dynamicEntities.keys.toSet()

    private fun setAssetMatrix(eng: Engine, asset: FilamentAsset, pos: Vec3, yawDeg: Float, scale: Float) {
        val tm = eng.transformManager
        val rootInst = tm.getInstance(asset.root)
        if (rootInst != 0) {
            val mat = FloatArray(16)
            Matrix.setIdentityM(mat, 0)
            Matrix.translateM(mat, 0, pos.x, pos.y, pos.z)
            Matrix.rotateM(mat, 0, yawDeg, 0f, 1f, 0f)
            if (scale != 1f) {
                Matrix.scaleM(mat, 0, scale, scale, scale)
            }
            tm.setTransform(rootInst, mat)
        }
    }

    /**
     * Raycasts a screen coordinate (xPx, yPx) onto the horizontal XZ ground plane (y = planeY).
     */
    fun raycastToPlane(xPx: Float, yPx: Float, planeY: Float = 0f): Vec3? {
        if (surfaceWidth <= 0 || surfaceHeight <= 0) return null
        val yawRad = Math.toRadians(camYawDeg.toDouble())
        val pitchRad = Math.toRadians(camPitchDeg.toDouble())

        val eyeX = camTargetX + camDistance * cos(pitchRad) * sin(yawRad)
        val eyeY = max(0.35, camTargetY + camDistance * sin(pitchRad))
        val eyeZ = camTargetZ + camDistance * cos(pitchRad) * cos(yawRad)

        // Forward vector
        var fx = camTargetX - eyeX
        var fy = camTargetY - eyeY
        var fz = camTargetZ - eyeZ
        val fLen = sqrt(fx * fx + fy * fy + fz * fz).coerceAtLeast(1e-5)
        fx /= fLen; fy /= fLen; fz /= fLen

        // Right = forward x up(0,1,0)
        var rx = -fz
        var ry = 0.0
        var rz = fx
        val rLen = sqrt(rx * rx + rz * rz).coerceAtLeast(1e-5)
        rx /= rLen; rz /= rLen

        // True Up = right x forward
        val ux = ry * fz - rz * fy
        val uy = rz * fx - rx * fz
        val uz = rx * fy - ry * fx

        val ndcX = (2.0 * xPx / surfaceWidth) - 1.0
        val ndcY = 1.0 - (2.0 * yPx / surfaceHeight)
        val aspect = surfaceWidth.toDouble() / surfaceHeight.toDouble()
        val halfH = tan(Math.toRadians(fovDeg * 0.5))
        val halfW = halfH * aspect

        val dx = fx + rx * (ndcX * halfW) + ux * (ndcY * halfH)
        val dy = fy + ry * (ndcX * halfW) + uy * (ndcY * halfH)
        val dz = fz + rz * (ndcX * halfW) + uz * (ndcY * halfH)

        if (kotlin.math.abs(dy) < 1e-4) return null
        val t = (planeY - eyeY) / dy
        if (t <= 0.0 || t > 120.0) return null

        return Vec3(
            (eyeX + dx * t).toFloat(),
            planeY,
            (eyeZ + dz * t).toFloat()
        )
    }

    fun destroy() {
        controllerScope.cancel()
        pauseRenderLoop()
        val eng = engine ?: return

        loadedAssets.values.forEach { asset ->
            scene?.removeEntities(asset.entities)
            assetLoader?.destroyAsset(asset)
        }
        loadedAssets.clear()
        assetAddedToScene.clear()

        chunkAssets.values.forEach { asset ->
            scene?.removeEntities(asset.entities)
            assetLoader?.destroyAsset(asset)
        }
        chunkAssets.clear()
        chunkInScene.clear()

        dynamicEntities.values.forEach { asset ->
            scene?.removeEntities(asset.entities)
            assetLoader?.destroyAsset(asset)
        }
        dynamicEntities.clear()
        dynamicInScene.clear()

        gizmoAsset?.let {
            if (gizmoInScene) scene?.removeEntities(it.entities)
            assetLoader?.destroyAsset(it)
            gizmoAsset = null
        }

        val em = EntityManager.get()
        if (sunLightEntity != 0) {
            scene?.removeEntity(sunLightEntity)
            eng.destroyEntity(sunLightEntity)
            em.destroy(sunLightEntity)
        }
        pointLightEntities.forEach { pe ->
            scene?.removeEntity(pe)
            eng.destroyEntity(pe)
            em.destroy(pe)
        }
        pointLightEntities.clear()

        colorGrading?.let { eng.destroyColorGrading(it) }
        indirectLight?.let { eng.destroyIndirectLight(it) }
        skybox?.let { eng.destroySkybox(it) }
        iblCubemapTex?.let { eng.destroyTexture(it) }
        iblCubemapTex = null

        resourceLoader?.destroy()
        assetLoader?.destroy()
        materialProvider?.destroy()

        attachedTextureRef = null
        uiHelper?.detach()
        swapChain?.let {
            eng.destroySwapChain(it)
            eng.flushAndWait()
            swapChain = null
        }
        view?.let { eng.destroyView(it) }
        scene?.let { eng.destroyScene(it) }
        renderer?.let { eng.destroyRenderer(it) }
        if (cameraEntity != 0) {
            eng.destroyCameraComponent(cameraEntity)
            em.destroy(cameraEntity)
        }
        eng.destroy()
        engine = null
        isInitialized = false
    }
}
