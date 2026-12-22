package io.github.sodafmr.cardo.ui.flower

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.view.TextureView
import io.github.sodafmr.cardo.system.CardoLog
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The view the bloom is rendered into: a transparent [TextureView], so it composites over whatever is behind it like
 * any other view (premultiplied alpha), and follows Compose's clipping, alpha and transforms.
 *
 * Rendering is on demand. [submit] hands over one frame's pose from the UI thread; a dedicated thread owning the GL
 * context draws it and goes back to sleep. Nothing is drawn, and the thread does not wake, unless a new pose arrives,
 * so a still or hidden flower costs nothing. The GL context, programs and render targets live exactly as long as the
 * surface: they are created when it becomes available and released when the view is detached.
 */
internal class FlowerGlView(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {
    /** Called on the UI thread once the first rendered frame is on screen. */
    var onFirstFrame: () -> Unit = {}

    /** Called on the UI thread if OpenGL ES 3.0 could not be set up; the view will never draw. */
    var onFailed: () -> Unit = {}

    private val shaders = FlowerShaders.get(context.resources)
    private val lock = ReentrantLock()
    private val wake = lock.newCondition()

    // Guarded by [lock]: the frame waiting to be drawn and what it was computed for.
    private val pending = FloatArray(FlowerUniforms.SIZE)
    private var pendingWidth = 0
    private var pendingHeight = 0
    private var pendingLod = FlowerLod.Medium
    private var dirty = false
    private var running = false

    private var pose: FlowerPose? = null
    private var renderWidth = 0
    private var renderHeight = 0
    private var thread: Thread? = null
    private var presented = false

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    /**
     * Draws [pose] as it is now. Call from the UI thread whenever something in the pose changed. The pose is always
     * read in full, even before there is a surface, so a caller that tracks what was read (Compose's draw phase) sees
     * every field.
     */
    fun submit(pose: FlowerPose) {
        this.pose = pose
        lock.withLock {
            pendingWidth = renderWidth
            pendingHeight = renderHeight
            pendingLod = FlowerLod.forSize(min(renderWidth, renderHeight))
            FlowerUniforms.fill(pose, renderWidth, renderHeight, pendingLod, pending)
            dirty = running
            wake.signal()
        }
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        size(surface, width, height)
        lock.withLock { running = true }
        thread = Thread({ render(surface) }, "CardoFlower").also { it.start() }
        pose?.let(::submit)
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        size(surface, width, height)
        pose?.let(::submit)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        lock.withLock {
            running = false
            wake.signal()
        }
        // The thread must let go of the surface before the view releases it.
        thread?.join(JOIN_MS)
        thread = null
        presented = false
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
        if (presented) return
        presented = true
        onFirstFrame()
    }

    /** Large views render at a capped pixel count and are scaled up: the bloom is soft, the fill cost is not. */
    private fun size(surface: SurfaceTexture, width: Int, height: Int) {
        val scale = min(1f, sqrt(MAX_PIXELS / (width.toFloat() * height).coerceAtLeast(1f)))
        renderWidth = (width * scale).roundToInt().coerceAtLeast(1)
        renderHeight = (height * scale).roundToInt().coerceAtLeast(1)
        surface.setDefaultBufferSize(renderWidth, renderHeight)
    }

    private fun render(surface: SurfaceTexture) {
        val egl = Egl()
        var renderer: FlowerRenderer? = null
        val frame = FloatArray(FlowerUniforms.SIZE)
        var failed = false
        try {
            egl.create(surface)
            renderer = FlowerRenderer(shaders).also { it.create() }
            while (true) {
                var width = 0
                var height = 0
                var lod = FlowerLod.Medium
                lock.withLock {
                    while (running && !dirty) wake.await()
                    if (!running) return
                    pending.copyInto(frame)
                    width = pendingWidth
                    height = pendingHeight
                    lod = pendingLod
                    dirty = false
                }
                renderer.resize(width, height, lod)
                renderer.draw(frame)
                check(egl.swap()) { "eglSwapBuffers: ${EGL14.eglGetError()}" }
            }
        } catch (_: RuntimeException) {
            // A slow frame can outlive its surface, and that is not a phone that cannot draw.
            failed = lock.withLock { running }
            if (failed) CardoLog.event(CardoLog.Event.BLOOM_FAILED, EGL14.eglGetError().toLong())
        } finally {
            runCatching { renderer?.release() }
            egl.release()
            if (failed) post { onFailed() }
        }
    }

    /** An OpenGL ES 3.0 context on a window surface made from the view's [SurfaceTexture]. */
    private class Egl {
        private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var context: EGLContext = EGL14.EGL_NO_CONTEXT
        private var surface: EGLSurface = EGL14.EGL_NO_SURFACE

        fun create(texture: SurfaceTexture) {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            check(display != EGL14.EGL_NO_DISPLAY) { "no EGL display" }
            val version = IntArray(2)
            check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize" }
            // Depth and multisampling live in the renderer's own targets, so the surface only needs colour and alpha.
            val attributes = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            check(EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0) { "no EGL config" }
            context = EGL14.eglCreateContext(
                display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0,
            )
            check(context != EGL14.EGL_NO_CONTEXT) { "no OpenGL ES 3.0 context" }
            surface = EGL14.eglCreateWindowSurface(display, configs[0], texture, intArrayOf(EGL14.EGL_NONE), 0)
            check(surface != EGL14.EGL_NO_SURFACE) { "no EGL surface" }
            check(EGL14.eglMakeCurrent(display, surface, surface, context)) { "eglMakeCurrent" }
        }

        fun swap(): Boolean = EGL14.eglSwapBuffers(display, surface)

        /** The display is shared with the rest of the process, so it is left initialised. */
        fun release() {
            if (display == EGL14.EGL_NO_DISPLAY) return
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
            EGL14.eglReleaseThread()
        }
    }

    private companion object {
        const val JOIN_MS = 500L

        /** About 720 x 720: more than the panel's bloom ever needs. */
        const val MAX_PIXELS = 518_400f
    }
}
