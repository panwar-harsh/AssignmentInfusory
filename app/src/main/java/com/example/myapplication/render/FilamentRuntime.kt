package com.example.myapplication.render

import android.content.Context
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceView
import com.example.myapplication.glb.GlbLabelParser
import com.example.myapplication.glb.LabelSpec
import com.google.android.filament.Box
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Fence
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.Skybox
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min

class FilamentRuntime(
    private val context: Context,
    private val surfaceView: SurfaceView,
) : Choreographer.FrameCallback {

    var onLabelsUpdated: ((List<ProjectedLabel>) -> Unit)? = null
    var onModelReady: ((Long) -> Unit)? = null

    private val engine: Engine = Engine.create()
    private val renderer: Renderer = engine.createRenderer()
    private val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private val displayHelper = DisplayHelper(context)
    private val materialProvider = UbershaderProvider(engine)
    private val assetLoader = AssetLoader(engine, materialProvider, EntityManager.get())
    private val resourceLoader = ResourceLoader(engine, true)
    private val choreographer = Choreographer.getInstance()

    private val sessions = LinkedHashMap<Long, Session>()
    private val pendingLoads = ArrayDeque<PendingLoad>()
    private var nextId = 1L
    private var swapChain: SwapChain? = null
    private var rendering = false
    private var destroyed = false
    private var surfaceWidth = 1
    private var surfaceHeight = 1

    private val readyRenderables = IntArray(128)
    private val worldMatrix = FloatArray(16)
    private val worldPos = FloatArray(3)
    private val viewMatrix = DoubleArray(16)
    private val projMatrix = DoubleArray(16)
    private val tmpA = DoubleArray(4)
    private val tmpB = DoubleArray(4)
    private val rootMatrix = FloatArray(16)
    private val rotationMatrix = FloatArray(16)
    private val labelScratch = ArrayList<ProjectedLabel>(32)

    private val sharedIndirectLight: IndirectLight
    private val sharedSkybox: Skybox
    private val backgroundScene: Scene
    private val backgroundView: View
    private val backgroundCamera: Camera
    private val backgroundCameraEntity: Int
    private val clearOptions = Renderer.ClearOptions().apply {
        clear = true
        discard = false
        clearColor = floatArrayOf(0.106f, 0.118f, 0.141f, 1.0f)
    }

    init {
        renderer.clearOptions = clearOptions
        sharedIndirectLight = IndirectLight.Builder()
            .irradiance(1, floatArrayOf(1.05f, 1.07f, 1.10f))
            .intensity(55_000f)
            .build(engine)
        sharedSkybox = Skybox.Builder()
            .color(0.106f, 0.118f, 0.141f, 1.0f)
            .build(engine)

        backgroundScene = engine.createScene().apply {
            skybox = sharedSkybox
        }
        backgroundCameraEntity = EntityManager.get().create()
        backgroundCamera = engine.createCamera(backgroundCameraEntity)
        backgroundView = engine.createView().apply {
            scene = backgroundScene
            camera = backgroundCamera
            isPostProcessingEnabled = false
            blendMode = View.BlendMode.OPAQUE
        }

        uiHelper.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) {
                swapChain?.let { engine.destroySwapChain(it) }
                swapChain = engine.createSwapChain(surface)
                displayHelper.attach(renderer, surfaceView.display)
            }

            override fun onDetachedFromSurface() {
                displayHelper.detach()
                swapChain?.let {
                    engine.destroySwapChain(it)
                    engine.flushAndWait()
                    swapChain = null
                }
            }

            override fun onResized(width: Int, height: Int) {
                surfaceWidth = max(1, width)
                surfaceHeight = max(1, height)
                backgroundView.viewport = Viewport(0, 0, surfaceWidth, surfaceHeight)
                val fence = engine.createFence()
                fence.wait(Fence.Mode.FLUSH, Fence.WAIT_FOR_EVER)
                engine.destroyFence(fence)
            }
        }
        uiHelper.attachTo(surfaceView)
    }

    fun resume() {
        if (destroyed || rendering) return
        rendering = true
        choreographer.postFrameCallback(this)
    }

    fun pause() {
        rendering = false
        choreographer.removeFrameCallback(this)
    }

    fun addModel(
        assetPath: String,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
    ): Long {
        val id = nextId++
        val session = Session(
            id = id,
            x = x,
            y = y,
            width = width,
            height = height,
        )
        createSceneGraph(session)
        sessions[id] = session
        pendingLoads.addLast(PendingLoad(id, assetPath))
        return id
    }

    fun updateContainer(id: Long, x: Float, y: Float, width: Float, height: Float) {
        val session = sessions[id] ?: return
        session.x = x
        session.y = y
        session.width = width
        session.height = height
    }

    fun setInteractionMode(id: Long, enabled: Boolean) {
        sessions[id]?.interactionMode = enabled
    }

    fun setLabelsVisible(id: Long, visible: Boolean) {
        sessions[id]?.labelsVisible = visible
    }

    fun rotate(id: Long, dx: Float, dy: Float) {
        val session = sessions[id] ?: return
        session.yaw += dx * 0.35f
        session.pitch = (session.pitch + dy * 0.35f).coerceIn(-80f, 80f)
    }

    fun zoom(id: Long, scaleFactor: Float) {
        val session = sessions[id] ?: return
        session.cameraDistance = (session.cameraDistance / scaleFactor).coerceIn(1.35f, 6.5f)
    }

    fun removeModel(id: Long) {
        pendingLoads.removeAll { it.id == id }
        val session = sessions.remove(id) ?: return
        destroySession(session)
        engine.flushAndWait()
    }

    fun loadedCount(): Int = sessions.size

    fun destroy() {
        if (destroyed) return
        destroyed = true
        pause()
        uiHelper.detach()
        pendingLoads.clear()
        sessions.values.toList().forEach { destroySession(it) }
        sessions.clear()
        engine.destroyView(backgroundView)
        engine.destroyScene(backgroundScene)
        engine.destroyCameraComponent(backgroundCameraEntity)
        EntityManager.get().destroy(backgroundCameraEntity)
        engine.destroyIndirectLight(sharedIndirectLight)
        engine.destroySkybox(sharedSkybox)
        resourceLoader.destroy()
        assetLoader.destroy()
        materialProvider.destroyMaterials()
        materialProvider.destroy()
        engine.destroyRenderer(renderer)
        engine.destroy()
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!rendering || destroyed) return
        choreographer.postFrameCallback(this)
        if (!uiHelper.isReadyToRender) return
        val chain = swapChain ?: return

        pumpLoads()
        resourceLoader.asyncUpdateLoad()

        labelScratch.clear()
        for (session in sessions.values) {
            populateScene(session)
            applyCameraAndTransform(session)
            if (session.labelsVisible) {
                projectLabels(session, labelScratch)
            }
        }
        onLabelsUpdated?.invoke(labelScratch)

        renderer.clearOptions = clearOptions
        backgroundView.viewport = Viewport(0, 0, surfaceWidth, surfaceHeight)
        if (renderer.beginFrame(chain, frameTimeNanos)) {
            renderer.render(backgroundView)
            renderer.clearOptions = Renderer.ClearOptions().apply { clear = false }
            for (session in sessions.values) {
                renderer.render(session.view)
            }
            renderer.endFrame()
        }
        renderer.clearOptions = clearOptions
    }

    private fun pumpLoads() {
        val pending = pendingLoads.firstOrNull() ?: return
        val session = sessions[pending.id]
        if (session == null) {
            pendingLoads.removeFirst()
            return
        }
        if (session.asset != null) {
            pendingLoads.removeFirst()
            return
        }
        pendingLoads.removeFirst()
        try {
            val bytes = context.assets.open(pending.assetPath).use { it.readBytes() }
            session.labelSpecs = GlbLabelParser.parse(bytes)
            val buffer = ByteBuffer.allocateDirect(bytes.size)
            buffer.put(bytes)
            buffer.flip()
            val asset = assetLoader.createAsset(buffer) ?: return
            resourceLoader.asyncBeginLoad(asset)
            asset.releaseSourceData()
            session.asset = asset
            fitToUnitCube(asset, session.baseTransform)
            session.labels = session.labelSpecs.mapNotNull { spec ->
                val entity = asset.getFirstEntityByName(spec.nodeName)
                if (entity == 0) null else BoundLabel(spec, entity)
            }
            onModelReady?.invoke(session.id)
        } catch (_: Exception) {
            // Leave the empty viewport; the container still shows its chrome.
        }
    }

    private fun createSceneGraph(session: Session) {
        val scene = engine.createScene()
        scene.indirectLight = sharedIndirectLight
        scene.skybox = sharedSkybox

        val cameraEntity = EntityManager.get().create()
        val camera = engine.createCamera(cameraEntity).apply {
            setExposure(16f, 1f / 125f, 100f)
        }

        val view = engine.createView().apply {
            this.scene = scene
            this.camera = camera
            isPostProcessingEnabled = false
            setShadowingEnabled(false)
            antiAliasing = View.AntiAliasing.NONE
            blendMode = View.BlendMode.OPAQUE
            multiSampleAntiAliasingOptions = multiSampleAntiAliasingOptions.apply { enabled = false }
        }

        val light = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1f, 0.98f, 0.95f)
            .intensity(110_000f)
            .direction(0.3f, -1f, -0.6f)
            .castShadows(false)
            .build(engine, light)
        scene.addEntity(light)

        session.scene = scene
        session.camera = camera
        session.cameraEntity = cameraEntity
        session.view = view
        session.light = light
    }

    private fun populateScene(session: Session) {
        val asset = session.asset ?: return
        val rcm = engine.renderableManager
        var added = 0
        while (true) {
            val count = asset.popRenderables(readyRenderables)
            if (count == 0) break
            for (i in 0 until count) {
                val ri = rcm.getInstance(readyRenderables[i])
                if (ri != 0) {
                    rcm.setCastShadows(ri, false)
                    rcm.setReceiveShadows(ri, false)
                    rcm.setScreenSpaceContactShadows(ri, false)
                }
            }
            session.scene.addEntities(readyRenderables.copyOf(count))
            added += count
        }
        if (added > 0) {
            session.scene.addEntities(asset.lightEntities)
        }
    }

    private fun applyCameraAndTransform(session: Session) {
        val left = session.x.toInt().coerceIn(0, surfaceWidth - 1)
        val top = session.y.toInt().coerceIn(0, surfaceHeight - 1)
        val right = (session.x + session.width).toInt().coerceIn(left + 1, surfaceWidth)
        val bottom = (session.y + session.height).toInt().coerceIn(top + 1, surfaceHeight)
        val vpWidth = max(1, right - left)
        val vpHeight = max(1, bottom - top)
        val glBottom = surfaceHeight - bottom
        session.view.viewport = Viewport(left, glBottom, vpWidth, vpHeight)
        session.viewportLeft = left
        session.viewportTop = top
        session.viewportWidth = vpWidth
        session.viewportHeight = vpHeight

        val aspect = vpWidth.toDouble() / vpHeight.toDouble()
        session.camera.setProjection(45.0, aspect, 0.05, 50.0, Camera.Fov.VERTICAL)
        session.camera.lookAt(
            0.0, 0.0, session.cameraDistance.toDouble(),
            0.0, 0.0, 0.0,
            0.0, 1.0, 0.0,
        )

        val asset = session.asset ?: return
        val tm = engine.transformManager
        val instance = tm.getInstance(asset.root)
        if (instance == 0) return
        Math3.rotationYawPitch(session.yaw, session.pitch, rotationMatrix)
        Math3.multiply(rotationMatrix, session.baseTransform, rootMatrix)
        tm.setTransform(instance, rootMatrix)
    }

    private fun projectLabels(session: Session, out: MutableList<ProjectedLabel>) {
        if (session.asset == null || session.labels.isEmpty()) return
        val tm = engine.transformManager
        session.camera.getViewMatrix(viewMatrix)
        session.camera.getProjectionMatrix(projMatrix)
        for (label in session.labels) {
            val ti = tm.getInstance(label.entity)
            if (ti == 0) continue
            tm.getWorldTransform(ti, worldMatrix)
            Math3.transformPoint(worldMatrix, 0f, 0f, 0f, worldPos)

            tmpA[0] = worldPos[0].toDouble()
            tmpA[1] = worldPos[1].toDouble()
            tmpA[2] = worldPos[2].toDouble()
            tmpA[3] = 1.0
            Math3.mulMat4Vec4(viewMatrix, tmpA, tmpB)
            Math3.mulMat4Vec4(projMatrix, tmpB, tmpA)
            if (tmpA[3] <= 0.0001) continue
            val ndcX = tmpA[0] / tmpA[3]
            val ndcY = tmpA[1] / tmpA[3]
            val ndcZ = tmpA[2] / tmpA[3]
            if (ndcZ < -1.0 || ndcZ > 1.0) continue

            val anchorX = session.viewportLeft + ((ndcX * 0.5 + 0.5) * session.viewportWidth).toFloat()
            val anchorY = session.viewportTop + ((1.0 - (ndcY * 0.5 + 0.5)) * session.viewportHeight).toFloat()
            if (anchorX < session.viewportLeft - 8 ||
                anchorX > session.viewportLeft + session.viewportWidth + 8 ||
                anchorY < session.viewportTop - 8 ||
                anchorY > session.viewportTop + session.viewportHeight + 8
            ) {
                continue
            }
            val labelX = min(session.viewportLeft + session.viewportWidth - 8f, anchorX + 28f)
            val labelY = max(session.viewportTop + 18f, anchorY - 18f)
            out += ProjectedLabel(
                modelId = session.id,
                text = label.spec.text,
                anchorX = anchorX,
                anchorY = anchorY,
                labelX = labelX,
                labelY = labelY,
            )
        }
    }

    private fun fitToUnitCube(asset: FilamentAsset, outBase: FloatArray) {
        val box: Box = asset.boundingBox
        val cx = box.center[0]
        val cy = box.center[1]
        val cz = box.center[2]
        val hx = box.halfExtent[0]
        val hy = box.halfExtent[1]
        val hz = box.halfExtent[2]
        val maxExtent = 2f * max(hx, max(hy, hz)).coerceAtLeast(0.0001f)
        val scale = 1.6f / maxExtent
        // T * S * -center, column-major: scale on diagonal, translation in last column.
        outBase[0] = scale
        outBase[1] = 0f
        outBase[2] = 0f
        outBase[3] = 0f
        outBase[4] = 0f
        outBase[5] = scale
        outBase[6] = 0f
        outBase[7] = 0f
        outBase[8] = 0f
        outBase[9] = 0f
        outBase[10] = scale
        outBase[11] = 0f
        outBase[12] = -cx * scale
        outBase[13] = -cy * scale
        outBase[14] = -cz * scale
        outBase[15] = 1f
    }

    private fun destroySession(session: Session) {
        session.asset?.let { asset ->
            resourceLoader.asyncCancelLoad()
            resourceLoader.evictResourceData()
            session.scene.removeEntities(asset.entities)
            assetLoader.destroyAsset(asset)
            session.asset = null
        }
        session.scene.removeEntity(session.light)
        engine.destroyEntity(session.light)
        EntityManager.get().destroy(session.light)
        engine.destroyView(session.view)
        engine.destroyScene(session.scene)
        engine.destroyCameraComponent(session.cameraEntity)
        EntityManager.get().destroy(session.cameraEntity)
    }

    private class BoundLabel(
        val spec: LabelSpec,
        val entity: Int,
    )

    private class PendingLoad(
        val id: Long,
        val assetPath: String,
    )

    private class Session(
        val id: Long,
        var x: Float,
        var y: Float,
        var width: Float,
        var height: Float,
    ) {
        lateinit var scene: Scene
        lateinit var view: View
        lateinit var camera: Camera
        var cameraEntity: Int = 0
        var light: Int = 0
        var asset: FilamentAsset? = null
        var yaw = 25f
        var pitch = -12f
        var cameraDistance = 2.8f
        var interactionMode = false
        var labelsVisible = false
        var labelSpecs: List<LabelSpec> = emptyList()
        var labels: List<BoundLabel> = emptyList()
        val baseTransform: FloatArray = Math3.identity()
        var viewportLeft = 0
        var viewportTop = 0
        var viewportWidth = 1
        var viewportHeight = 1
    }
}
