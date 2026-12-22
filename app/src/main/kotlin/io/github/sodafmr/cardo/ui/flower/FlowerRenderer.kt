package io.github.sodafmr.cardo.ui.flower

import android.content.res.Resources
import android.opengl.GLES30
import io.github.sodafmr.cardo.R
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** The bloom's GLSL, read once from `res/raw`. */
internal class FlowerShaders(resources: Resources) {
    private fun Resources.text(id: Int) = openRawResource(id).bufferedReader().use { it.readText() }

    private val common = resources.text(R.raw.flower_common)
    val tubeVertex = common + resources.text(R.raw.flower_tube_vert)
    val tubeFragment = resources.text(R.raw.flower_tube_frag)
    val grainVertex = common + resources.text(R.raw.flower_grain_vert)
    val grainFragment = resources.text(R.raw.flower_grain_frag)
    val haloVertex = common + resources.text(R.raw.flower_halo_vert)
    val haloFragment = resources.text(R.raw.flower_halo_frag)
    val seedVertex = common + resources.text(R.raw.flower_seed_vert)
    val seedFragment = resources.text(R.raw.flower_seed_frag)
    val postVertex = resources.text(R.raw.flower_post_vert)
    val blurFragment = resources.text(R.raw.flower_blur_frag)
    val postFragment = resources.text(R.raw.flower_post_frag)

    companion object {
        @Volatile private var cached: FlowerShaders? = null

        fun get(resources: Resources): FlowerShaders = cached ?: FlowerShaders(resources).also { cached = it }
    }
}

/**
 * Draws the bloom with OpenGL ES 3.0. Every call must come from the thread that owns the GL context.
 *
 * A frame is six draw calls (seven while the seeds fly), three of them small full-screen passes:
 * 1. into a 4x multisampled target: the shaded disc and halo under the bloom, every floret as an instanced bent tube
 *    (depth-tested, so nearer florets hide farther ones), the pollen clumps and, on success, the seeds;
 * 2. the multisampled target is resolved into a texture, blurred at a fraction of the size in two passes, and
 *    the bloom plus that glow is written to the surface with premultiplied alpha.
 *
 * All geometry lives in two static buffers; the florets are placed, bent and lit in the shaders from the uniform block
 * of [FlowerUniforms], so a frame uploads about eighty floats and allocates nothing.
 */
internal class FlowerRenderer(private val shaders: FlowerShaders) {
    private class Program(val id: Int, val locations: IntArray)

    private var tube: Program? = null
    private var grain: Program? = null
    private var halo: Program? = null
    private var seed: Program? = null
    private var blur = 0
    private var post = 0
    private var blurStep = -1
    private var postGlow = -1

    private val buffers = IntArray(3)
    private val framebuffers = IntArray(4)
    private val renderbuffers = IntArray(2)
    private val textures = IntArray(3)
    private val discard = intArrayOf(GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_DEPTH_ATTACHMENT)
    private val scratch = FloatArray(4)

    private var width = 0
    private var height = 0
    private var glowWidth = 0
    private var glowHeight = 0
    private var glowLod = 0f
    private var lod: FlowerLod? = null
    private var indexCount = 0

    fun create() {
        tube = scene(shaders.tubeVertex, shaders.tubeFragment)
        grain = scene(shaders.grainVertex, shaders.grainFragment)
        halo = scene(shaders.haloVertex, shaders.haloFragment)
        seed = scene(shaders.seedVertex, shaders.seedFragment)
        blur = link(shaders.postVertex, shaders.blurFragment)
        post = link(shaders.postVertex, shaders.postFragment)
        blurStep = GLES30.glGetUniformLocation(blur, "uBlur")
        postGlow = GLES30.glGetUniformLocation(post, "uGlow")
        GLES30.glUseProgram(blur)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(blur, "uSource"), 0)
        GLES30.glUseProgram(post)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(post, "uScene"), 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(post, "uGlowMap"), 1)

        GLES30.glGenBuffers(3, buffers, 0)
        val quad = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, buffers[QUAD])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.size * 4, direct(quad.size * 4).asFloatBuffer().put(quad).position(0), GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
    }

    /** Sizes the render targets and picks the detail for a [width] x [height] surface. Cheap when nothing changed. */
    fun resize(width: Int, height: Int, lod: FlowerLod) {
        if (lod != this.lod) {
            this.lod = lod
            mesh(lod)
        }
        if (width == this.width && height == this.height) return
        releaseTargets()
        this.width = width
        this.height = height
        // The glow is blurred on a target about 160 pixels on its shorter side whatever the surface, so it is always as
        // wide next to the bloom and costs next to nothing.
        val divisor = max(2, min(width, height) / 160)
        glowWidth = max(1, width / divisor)
        glowHeight = max(1, height / divisor)
        glowLod = (ln(divisor.toFloat()) / ln(2f))

        GLES30.glGenFramebuffers(4, framebuffers, 0)
        GLES30.glGenRenderbuffers(2, renderbuffers, 0)
        GLES30.glGenTextures(3, textures, 0)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffers[MULTISAMPLED])
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, renderbuffers[0])
        GLES30.glRenderbufferStorageMultisample(GLES30.GL_RENDERBUFFER, SAMPLES, GLES30.GL_RGBA8, width, height)
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_RENDERBUFFER, renderbuffers[0])
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, renderbuffers[1])
        GLES30.glRenderbufferStorageMultisample(GLES30.GL_RENDERBUFFER, SAMPLES, GLES30.GL_DEPTH_COMPONENT24, width, height)
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, renderbuffers[1])
        complete()

        val levels = (ln(max(width, height).toFloat()) / ln(2f)).toInt() + 1
        target(SCENE, width, height, levels, GLES30.GL_LINEAR_MIPMAP_NEAREST)
        target(GLOW_A, glowWidth, glowHeight, 1, GLES30.GL_LINEAR)
        target(GLOW_B, glowWidth, glowHeight, 1, GLES30.GL_LINEAR)
    }

    /** Draws one frame from a [FlowerUniforms] block into the current surface. */
    fun draw(u: FloatArray) {
        val lod = lod ?: return
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffers[MULTISAMPLED])
        GLES30.glViewport(0, 0, width, height)
        GLES30.glDepthMask(true)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        // The shaded disc and halo under the florets.
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glDepthMask(false)
        use(halo, u)
        corners()
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

        // The florets, opaque and depth-tested.
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
        use(tube, u)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, buffers[TUBE])
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, buffers[TUBE_INDICES])
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_SHORT, 0, lod.florets)

        // Pollen: blended over the florets, hidden behind nearer ones.
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glDepthMask(false)
        use(grain, u)
        corners()
        GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, lod.styles * lod.clumps)

        val seeds = u[FlowerUniforms.SEEDS_AT]
        if (seeds > 0f && seeds < 1f) {
            GLES30.glDisable(GLES30.GL_DEPTH_TEST)
            use(seed, u)
            GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, FlowerUniforms.SEEDS)
        }
        GLES30.glDepthMask(true)

        // Resolve, blur a small copy for the glow, and put both on the surface.
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, framebuffers[MULTISAMPLED])
        GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, framebuffers[SCENE])
        GLES30.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_NEAREST)
        GLES30.glInvalidateFramebuffer(GLES30.GL_READ_FRAMEBUFFER, 2, discard, 0)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture(SCENE))
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)

        GLES30.glUseProgram(blur)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffers[GLOW_A])
        GLES30.glViewport(0, 0, glowWidth, glowHeight)
        GLES30.glUniform4f(blurStep, BLUR_STEP / glowWidth, 0f, glowLod, 1f)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffers[GLOW_B])
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture(GLOW_A))
        GLES30.glUniform4f(blurStep, 0f, BLUR_STEP / glowHeight, 0f, 0f)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

        GLES30.glUseProgram(post)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture(SCENE))
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture(GLOW_B))
        GLES30.glUniform4fv(postGlow, 1, u, FlowerUniforms.GLOW)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
    }

    fun release() {
        releaseTargets()
        GLES30.glDeleteBuffers(3, buffers, 0)
        listOfNotNull(tube, grain, halo, seed).forEach { GLES30.glDeleteProgram(it.id) }
        GLES30.glDeleteProgram(blur)
        GLES30.glDeleteProgram(post)
    }

    private fun releaseTargets() {
        if (width == 0) return
        GLES30.glDeleteFramebuffers(4, framebuffers, 0)
        GLES30.glDeleteRenderbuffers(2, renderbuffers, 0)
        GLES30.glDeleteTextures(3, textures, 0)
        width = 0
        height = 0
    }

    /** The first framebuffer has renderbuffers instead of a texture. */
    private fun texture(framebuffer: Int) = textures[framebuffer - 1]

    private fun corners() {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, buffers[QUAD])
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
    }

    private fun use(program: Program?, u: FloatArray) {
        program ?: return
        GLES30.glUseProgram(program.id)
        val uniforms = FlowerUniforms.all
        for (i in uniforms.indices) {
            val location = program.locations[i]
            if (location < 0) continue
            val uniform = uniforms[i]
            when (uniform.size) {
                1 -> GLES30.glUniform1f(location, u[uniform.offset])
                2 -> GLES30.glUniform2fv(location, 1, u, uniform.offset)
                4 -> GLES30.glUniform4fv(location, 1, u, uniform.offset)
                else -> GLES30.glUniform1fv(location, uniform.size, u, uniform.offset)
            }
        }
    }

    /**
     * One floret: [FlowerLod.rings] rings along the body (0..1) and four more rounding off the tip (1..2). A floret
     * bends more towards its tip, so the rings sit closer together there and long ones stay smooth.
     */
    private fun mesh(lod: FlowerLod) {
        val along = FloatArray(lod.rings + CAP.size) {
            if (it < lod.rings) (it / (lod.rings - 1f)).pow(RING_SPACING) else CAP[it - lod.rings]
        }
        val vertices = direct(along.size * lod.sides * 2 * 4).asFloatBuffer()
        for (s in along) {
            for (k in 0 until lod.sides) vertices.put(s).put((2.0 * PI * k / lod.sides).toFloat())
        }
        indexCount = (along.size - 1) * lod.sides * 6
        val indices = direct(indexCount * 2).asShortBuffer()
        for (r in 0 until along.size - 1) {
            for (k in 0 until lod.sides) {
                val a = r * lod.sides + k
                val b = r * lod.sides + (k + 1) % lod.sides
                val c = a + lod.sides
                val d = b + lod.sides
                indices.put(a.toShort()).put(b.toShort()).put(c.toShort()).put(b.toShort()).put(d.toShort()).put(c.toShort())
            }
        }
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, buffers[TUBE])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.capacity() * 4, vertices.position(0), GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, buffers[TUBE_INDICES])
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indexCount * 2, indices.position(0), GLES30.GL_STATIC_DRAW)
    }

    private fun target(index: Int, width: Int, height: Int, levels: Int, minFilter: Int) {
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture(index))
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, levels, GLES30.GL_RGBA8, width, height)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, minFilter)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffers[index])
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, texture(index), 0)
        complete()
    }

    private fun complete() {
        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        check(status == GLES30.GL_FRAMEBUFFER_COMPLETE) { "flower framebuffer incomplete: $status" }
    }

    private fun scene(vertex: String, fragment: String): Program {
        val id = link(vertex, fragment)
        return Program(id, IntArray(FlowerUniforms.all.size) { GLES30.glGetUniformLocation(id, FlowerUniforms.all[it].name) })
    }

    private fun link(vertex: String, fragment: String): Int {
        val program = GLES30.glCreateProgram()
        val vs = compile(GLES30.GL_VERTEX_SHADER, vertex)
        val fs = compile(GLES30.GL_FRAGMENT_SHADER, fragment)
        GLES30.glAttachShader(program, vs)
        GLES30.glAttachShader(program, fs)
        GLES30.glLinkProgram(program)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
        check(status[0] != 0) { "flower program: " + GLES30.glGetProgramInfoLog(program) }
        return program
    }

    private val status = IntArray(1)

    private fun compile(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, HEADER + source)
        GLES30.glCompileShader(shader)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        check(status[0] != 0) { "flower shader: " + GLES30.glGetShaderInfoLog(shader) }
        return shader
    }

    private fun direct(bytes: Int): ByteBuffer = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())

    private companion object {
        const val HEADER = "#version 300 es\nprecision highp float;\nprecision highp int;\n"
        const val SAMPLES = 4

        /** Distance between blur taps, in glow-target pixels. */
        const val BLUR_STEP = 1.6f

        const val QUAD = 0
        const val TUBE = 1
        const val TUBE_INDICES = 2

        // Framebuffers.
        const val MULTISAMPLED = 0
        const val SCENE = 1
        const val GLOW_A = 2
        const val GLOW_B = 3

        /** Where the rings of the rounded tip sit between the top of the body (1) and the very tip (2). */
        val CAP = floatArrayOf(1.3f, 1.6f, 1.85f, 2f)

        /** Below 1 the rings along a floret crowd towards its tip. */
        const val RING_SPACING = 0.75f
    }
}
