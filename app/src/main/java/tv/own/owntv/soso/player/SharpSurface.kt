package tv.own.owntv.soso.player

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Stands between the decoder, which draws on [input], and the screen: each picture is drawn again on
 * [output] with its edges made clearer. The graphics chip does it, for pictures no larger than Full HD.
 *
 * [onGiveUp] is called once, on the main thread, when this cannot be done, or not fast enough.
 */
class SharpSurface(private val output: Surface, width: Int, height: Int, private val onGiveUp: () -> Unit) {

    private val thread = HandlerThread("soso-sharp").apply { start() }
    private val handler = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())

    // Attached to the context once there is one: the decoder can have its surface at once.
    private val texture = SurfaceTexture(false).apply { setDefaultBufferSize(width.coerceAtLeast(1), height.coerceAtLeast(1)) }
    val input = Surface(texture)

    // All below belongs to the thread.
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var target: EGLSurface = EGL14.EGL_NO_SURFACE
    private var name = 0
    private var program = 0
    private var pixel = 0
    private var place = 0
    private val matrix = FloatArray(16)
    private var wide = width.coerceAtLeast(1)
    private var high = height.coerceAtLeast(1)
    private var videoWide = 1920
    private var videoHigh = 1080
    private var waiting = 0
    private var stopped = false
    private var begun = false
    private val pace = Pace()

    init {
        // Counted on the thread that draws: what has piled up when it gets there was never shown.
        texture.setOnFrameAvailableListener({ waiting++; handler.post(::draw) }, handler)
        handler.post { attempt { start() } }
    }

    fun setSize(width: Int, height: Int) {
        handler.post { wide = width.coerceAtLeast(1); high = height.coerceAtLeast(1); texture.setDefaultBufferSize(wide, high) }
    }

    /** The size of the video itself: how far apart its points are. */
    fun setVideo(width: Int, height: Int) {
        if (width > 0 && height > 0) handler.post { videoWide = width; videoHigh = height }
    }

    /** Waits for the last drawing: after this the screen no longer belongs to it. */
    fun release() {
        handler.post {
            stopped = true
            runCatching { end() }
            thread.quitSafely()
        }
        runCatching { thread.join(1_000) }
        input.release()
        texture.release()
    }

    private fun attempt(what: () -> Unit) {
        if (stopped) return
        runCatching(what).onFailure {
            Log.w(TAG, "cannot draw: ${it.message}")
            giveUp()
        }
    }

    private fun giveUp() {
        if (stopped) return
        stopped = true
        main.post(onGiveUp)
    }

    private fun start() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(EGL14.eglInitialize(display, IntArray(1), 0, IntArray(1), 0)) { "no display" }
        val configs = arrayOfNulls<EGLConfig>(1)
        val found = IntArray(1)
        val asked = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT, EGL14.EGL_NONE,
        )
        check(EGL14.eglChooseConfig(display, asked, 0, configs, 0, 1, found, 0) && found[0] > 0) { "no config" }
        context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        target = EGL14.eglCreateWindowSurface(display, configs[0], output, intArrayOf(EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(display, target, target, context)) { "no surface" }

        program = GLES20.glCreateProgram()
        for ((type, text) in listOf(GLES20.GL_VERTEX_SHADER to VERTEX, GLES20.GL_FRAGMENT_SHADER to FRAGMENT)) {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, text)
            GLES20.glCompileShader(shader)
            GLES20.glAttachShader(program, shader)
        }
        GLES20.glLinkProgram(program)
        val linked = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linked, 0)
        check(linked[0] != 0) { GLES20.glGetProgramInfoLog(program) }
        GLES20.glUseProgram(program)
        pixel = GLES20.glGetUniformLocation(program, "pixel")
        place = GLES20.glGetUniformLocation(program, "place")

        val corners = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer().put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
        corners.position(0)
        val corner = GLES20.glGetAttribLocation(program, "corner")
        GLES20.glEnableVertexAttribArray(corner)
        GLES20.glVertexAttribPointer(corner, 2, GLES20.GL_FLOAT, false, 0, corners)

        val names = IntArray(1)
        GLES20.glGenTextures(1, names, 0)
        name = names[0]
        texture.attachToGLContext(name)
        for (side in intArrayOf(GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_TEXTURE_MAG_FILTER)) GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, side, GLES20.GL_LINEAR)
        for (side in intArrayOf(GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_TEXTURE_WRAP_T)) GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, side, GLES20.GL_CLAMP_TO_EDGE)
    }

    private fun draw() {
        if (waiting == 0 || name == 0) return
        val late = waiting - 1
        waiting = 0
        attempt {
            // Takes the newest picture: those before it are lost.
            texture.updateTexImage()
            texture.getTransformMatrix(matrix)
            GLES20.glViewport(0, 0, wide, high)
            GLES20.glUniformMatrix4fv(place, 1, false, matrix, 0)
            GLES20.glUniform2f(pixel, 1f / videoWide, 1f / videoHigh)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            // The moment the player meant this picture for.
            EGLExt.eglPresentationTimeANDROID(display, target, texture.timestamp)
            check(EGL14.eglSwapBuffers(display, target)) { "lost surface" }
            if (!begun) { begun = true; Log.i(TAG, "clearer picture on") }
            if (pace.tooSlow(System.currentTimeMillis(), late)) {
                Log.i(TAG, "not fast enough here")
                giveUp()
            }
        }
    }

    private fun end() {
        if (display == EGL14.EGL_NO_DISPLAY) return
        if (name != 0) texture.detachFromGLContext()
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (target != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, target)
        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        // The display is shared with the rest of the app: it is not ended here.
        EGL14.eglReleaseThread()
    }

    private companion object {
        const val TAG = "SosoSharp"

        const val VERTEX = """
            attribute vec2 corner;
            uniform mat4 place;
            uniform vec2 pixel;
            varying vec2 at;
            varying vec2 across;
            varying vec2 down;
            void main() {
                gl_Position = vec4(corner, 0.0, 1.0);
                at = (place * vec4(corner * 0.5 + 0.5, 0.0, 1.0)).xy;
                across = (place * vec4(pixel.x, 0.0, 0.0, 0.0)).xy;
                down = (place * vec4(0.0, pixel.y, 0.0, 0.0)).xy;
            }
        """

        // Less where the picture already has contrast, as in AMD's CAS: edges gain no halo, and grain stays quiet.
        const val FRAGMENT = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES picture;
            varying highp vec2 at;
            varying highp vec2 across;
            varying highp vec2 down;
            void main() {
                vec3 c = texture2D(picture, at).rgb;
                vec3 n = texture2D(picture, at - down).rgb;
                vec3 s = texture2D(picture, at + down).rgb;
                vec3 w = texture2D(picture, at - across).rgb;
                vec3 e = texture2D(picture, at + across).rgb;
                vec3 low = min(c, min(min(n, s), min(w, e)));
                vec3 high = max(c, max(max(n, s), max(w, e)));
                vec3 room = sqrt(clamp(min(low, 1.0 - high) / max(high, 0.004), 0.0, 1.0));
                vec3 share = room * -0.16;
                gl_FragColor = vec4(clamp((c + (n + s + w + e) * share) / (1.0 + 4.0 * share), 0.0, 1.0), 1.0);
            }
        """
    }
}

/** Tells when too many pictures are lost: more than one in ten, for three stretches of two seconds in a row. */
internal class Pace {
    private var from = 0L
    private var shown = 0
    private var lost = 0
    private var bad = 0

    fun tooSlow(now: Long, late: Int): Boolean {
        if (from == 0L) from = now
        shown++
        lost += late
        if (now - from < 2_000) return false
        bad = if (lost * 10 > shown + lost) bad + 1 else 0
        from = now
        shown = 0
        lost = 0
        return bad >= 3
    }
}
