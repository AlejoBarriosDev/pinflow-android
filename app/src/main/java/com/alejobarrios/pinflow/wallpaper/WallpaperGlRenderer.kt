package com.alejobarrios.pinflow.wallpaper

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import android.view.SurfaceHolder
import com.alejobarrios.pinflow.domain.model.ScaleMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Unified EGL 1.4 / OpenGL ES 2.0 wallpaper renderer running on a dedicated [HandlerThread].
 *
 * Supports three render modes:
 * 1. [RenderMode.EXTERNAL_OES]: Renders ExoPlayer video frames via `GL_TEXTURE_EXTERNAL_OES` + [SurfaceTexture].
 * 2. [RenderMode.TEXTURE_2D]: Renders static images, frozen first frames, and GIF frames via `sampler2D`
 *    with a Y-flipped `uTexMatrix`.
 * 3. [RenderMode.SOLID_COLOR]: Clears the framebuffer to a solid ARGB color.
 *
 * Safely guards EGL initialization and shutdown so headless/Robolectric environments never crash.
 */
class WallpaperGlRenderer {

    enum class RenderMode {
        SOLID_COLOR,
        TEXTURE_2D,
        EXTERNAL_OES,
    }

    private var glThread: HandlerThread? = null
    private var glHandler: Handler? = null

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var eglReady: Boolean = false

    private var renderMode: RenderMode = RenderMode.SOLID_COLOR
    private var scaleMode: ScaleMode = ScaleMode.CENTER_CROP
    private var viewportWidth: Int = 0
    private var viewportHeight: Int = 0
    private var mediaWidth: Int = 0
    private var mediaHeight: Int = 0
    private var solidColorArgb: Long = DEFAULT_COLOR_ARGB

    // GL objects (owned and accessed strictly on glThread)
    private var oesProgram: Int = 0
    private var tex2dProgram: Int = 0
    private var oesTextureId: Int = 0
    private var tex2dTextureId: Int = 0
    private var hasTex2dContent: Boolean = false
    private var surfaceTexture: SurfaceTexture? = null
    private var videoSurface: Surface? = null
    private val texMatrix: FloatArray = FloatArray(16)
    private val yFlipMatrix: FloatArray = GlTransformMath.yFlipTexMatrix()

    private var vertexBuffer: FloatBuffer? = null
    private var texCoordBuffer: FloatBuffer? = null

    private var pendingBitmap: Bitmap? = null
    private var pendingBitmapOwned: Boolean = false
    private var videoSurfaceCallback: ((Surface?) -> Unit)? = null

    /**
     * Starts the GL thread and initializes EGL/GLES20 against [surfaceHolder].
     * If EGL initialization fails (e.g., headless test environment), returns safely without throwing.
     */
    fun start(surfaceHolder: SurfaceHolder, width: Int, height: Int) {
        release()
        viewportWidth = width
        viewportHeight = height

        val thread = HandlerThread("PinFlowGlRenderer")
        thread.start()
        val handler = Handler(thread.looper)
        glThread = thread
        glHandler = handler

        handler.post {
            initEgl(surfaceHolder)
            if (eglReady) {
                initGlProgramsAndBuffers()
                if (renderMode == RenderMode.EXTERNAL_OES) {
                    ensureVideoSurfaceCreatedOnGlThread()
                }
                pendingBitmap?.let { bmp ->
                    val wasOwned = pendingBitmapOwned
                    pendingBitmap = null
                    pendingBitmapOwned = false
                    try {
                        uploadBitmapOnGlThread(bmp)
                    } finally {
                        if (wasOwned && !bmp.isRecycled) {
                            bmp.recycle()
                        }
                    }
                }
                drawFrameOnGlThread()
            } else {
                videoSurfaceCallback?.invoke(null)
            }
        }
    }

    fun onSurfaceChanged(width: Int, height: Int) {
        val handler = glHandler ?: return
        handler.post {
            viewportWidth = width
            viewportHeight = height
            if (eglReady) {
                GLES20.glViewport(0, 0, width, height)
                drawFrameOnGlThread()
            }
        }
    }

    fun setScaleMode(mode: ScaleMode) {
        val handler = glHandler
        if (handler == null) {
            scaleMode = mode
            return
        }
        handler.post {
            scaleMode = mode
            if (eglReady) {
                drawFrameOnGlThread()
            }
        }
    }

    fun setMediaDimensions(width: Int, height: Int) {
        val handler = glHandler
        if (handler == null) {
            mediaWidth = width
            mediaHeight = height
            return
        }
        handler.post {
            mediaWidth = width
            mediaHeight = height
            if (eglReady) {
                drawFrameOnGlThread()
            }
        }
    }

    fun setSolidColor(argbColor: Long) {
        val handler = glHandler
        if (handler == null) {
            renderMode = RenderMode.SOLID_COLOR
            solidColorArgb = argbColor
            return
        }
        handler.post {
            renderMode = RenderMode.SOLID_COLOR
            solidColorArgb = argbColor
            if (eglReady) {
                drawFrameOnGlThread()
            }
        }
    }

    fun setBitmap(bitmap: Bitmap) {
        if (bitmap.isRecycled) return
        val copyConfig = if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            bitmap.config == Bitmap.Config.HARDWARE
        ) {
            Bitmap.Config.ARGB_8888
        } else {
            bitmap.config ?: Bitmap.Config.ARGB_8888
        }
        val ownedBitmap = try {
            bitmap.copy(copyConfig, false)
        } catch (_: Throwable) {
            null
        } ?: bitmap
        val isOwned = ownedBitmap !== bitmap

        val handler = glHandler
        if (handler == null) {
            renderMode = RenderMode.TEXTURE_2D
            replacePendingBitmap(ownedBitmap, isOwned)
            if (!ownedBitmap.isRecycled) {
                mediaWidth = ownedBitmap.width
                mediaHeight = ownedBitmap.height
            }
            return
        }
        handler.post {
            if (ownedBitmap.isRecycled) {
                return@post
            }
            renderMode = RenderMode.TEXTURE_2D
            mediaWidth = ownedBitmap.width
            mediaHeight = ownedBitmap.height
            if (eglReady) {
                try {
                    uploadBitmapOnGlThread(ownedBitmap)
                    drawFrameOnGlThread()
                } finally {
                    if (isOwned && !ownedBitmap.isRecycled) {
                        ownedBitmap.recycle()
                    }
                }
            } else {
                replacePendingBitmap(ownedBitmap, isOwned)
            }
        }
    }

    private fun replacePendingBitmap(bitmap: Bitmap, isOwned: Boolean) {
        val previous = pendingBitmap
        val wasOwned = pendingBitmapOwned
        pendingBitmap = bitmap
        pendingBitmapOwned = isOwned
        if (previous !== bitmap && wasOwned && previous != null && !previous.isRecycled) {
            previous.recycle()
        }
    }

    fun setVideoMode(onVideoSurfaceReady: (Surface?) -> Unit) {
        val handler = glHandler
        videoSurfaceCallback = onVideoSurfaceReady
        if (handler == null) {
            renderMode = RenderMode.EXTERNAL_OES
            return
        }
        handler.post {
            renderMode = RenderMode.EXTERNAL_OES
            if (eglReady) {
                ensureVideoSurfaceCreatedOnGlThread()
                onVideoSurfaceReady(videoSurface)
                drawFrameOnGlThread()
            } else {
                onVideoSurfaceReady(null)
            }
        }
    }

    fun requestRender() {
        val handler = glHandler ?: return
        handler.post {
            if (eglReady) {
                drawFrameOnGlThread()
            }
        }
    }

    fun release() {
        val thread = glThread
        val handler = glHandler
        glThread = null
        glHandler = null
        videoSurfaceCallback = null
        val stalePending = pendingBitmap
        val staleOwned = pendingBitmapOwned
        pendingBitmap = null
        pendingBitmapOwned = false
        if (staleOwned && stalePending != null && !stalePending.isRecycled) {
            stalePending.recycle()
        }

        if (thread == null || handler == null) {
            return
        }

        val latch = CountDownLatch(1)
        val posted = handler.post {
            try {
                releaseGlAndEglOnGlThread()
            } finally {
                latch.countDown()
            }
        }
        if (posted) {
            try {
                latch.await(RELEASE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        thread.quitSafely()
    }

    private fun initEgl(surfaceHolder: SurfaceHolder) {
        try {
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == null || display == EGL14.EGL_NO_DISPLAY) {
                eglReady = false
                return
            }

            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
                eglReady = false
                return
            }

            val configAttribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0) ||
                numConfigs[0] <= 0 ||
                configs[0] == null
            ) {
                EGL14.eglTerminate(display)
                eglReady = false
                return
            }
            val config = configs[0]!!

            val contextAttribs = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
                EGL14.EGL_NONE,
            )
            val context = EGL14.eglCreateContext(
                display,
                config,
                EGL14.EGL_NO_CONTEXT,
                contextAttribs,
                0,
            )
            if (context == null || context == EGL14.EGL_NO_CONTEXT) {
                EGL14.eglTerminate(display)
                eglReady = false
                return
            }

            val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
            val windowSurface = EGL14.eglCreateWindowSurface(
                display,
                config,
                surfaceHolder,
                surfaceAttribs,
                0,
            )
            if (windowSurface == null || windowSurface == EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroyContext(display, context)
                EGL14.eglTerminate(display)
                eglReady = false
                return
            }

            if (!EGL14.eglMakeCurrent(display, windowSurface, windowSurface, context)) {
                EGL14.eglDestroySurface(display, windowSurface)
                EGL14.eglDestroyContext(display, context)
                EGL14.eglTerminate(display)
                eglReady = false
                return
            }

            eglDisplay = display
            eglContext = context
            eglSurface = windowSurface
            eglReady = true
            if (viewportWidth > 0 && viewportHeight > 0) {
                GLES20.glViewport(0, 0, viewportWidth, viewportHeight)
            }
        } catch (_: Throwable) {
            eglReady = false
        }
    }

    private fun initGlProgramsAndBuffers() {
        vertexBuffer = ByteBuffer.allocateDirect(QUAD_VERTICES.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(QUAD_VERTICES)
                position(0)
            }

        texCoordBuffer = ByteBuffer.allocateDirect(QUAD_TEX_COORDS.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(QUAD_TEX_COORDS)
                position(0)
            }

        oesProgram = createProgram(VERTEX_SHADER, OES_FRAGMENT_SHADER)
        tex2dProgram = createProgram(VERTEX_SHADER, TEX2D_FRAGMENT_SHADER)
        oesTextureId = createTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES)
        tex2dTextureId = createTexture(GLES20.GL_TEXTURE_2D)
    }

    private fun ensureVideoSurfaceCreatedOnGlThread() {
        if (surfaceTexture != null && videoSurface != null) {
            return
        }
        val handler = glHandler ?: return
        val st = SurfaceTexture(oesTextureId)
        st.setOnFrameAvailableListener({
            handler.post {
                if (eglReady && renderMode == RenderMode.EXTERNAL_OES) {
                    try {
                        st.updateTexImage()
                        st.getTransformMatrix(texMatrix)
                    } catch (_: Throwable) {
                        return@post
                    }
                    drawFrameOnGlThread()
                }
            }
        }, handler)
        surfaceTexture = st
        videoSurface = Surface(st)
    }

    private fun uploadBitmapOnGlThread(bitmap: Bitmap) {
        if (bitmap.isRecycled || tex2dTextureId == 0) {
            return
        }
        val softwareBitmap = if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            bitmap.config == Bitmap.Config.HARDWARE
        ) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        }
        try {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex2dTextureId)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, softwareBitmap, 0)
            hasTex2dContent = true
        } catch (_: Throwable) {
            hasTex2dContent = false
        } finally {
            if (softwareBitmap !== bitmap) {
                softwareBitmap.recycle()
            }
        }
    }

    private fun drawFrameOnGlThread() {
        if (!eglReady || eglDisplay == EGL14.EGL_NO_DISPLAY || eglSurface == EGL14.EGL_NO_SURFACE) {
            return
        }
        if (renderMode == RenderMode.SOLID_COLOR) {
            val a = ((solidColorArgb ushr 24) and 0xFFL) / 255f
            val r = ((solidColorArgb ushr 16) and 0xFFL) / 255f
            val g = ((solidColorArgb ushr 8) and 0xFFL) / 255f
            val b = (solidColorArgb and 0xFFL) / 255f
            GLES20.glClearColor(r, g, b, a)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            EGL14.eglSwapBuffers(eglDisplay, eglSurface)
            return
        }

        // Clear to solid black so FIT letterboxing/pillarboxing is crisp with zero clamp smear.
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        val mvpMatrix = GlTransformMath.computeMvpMatrix(
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            mediaWidth = mediaWidth,
            mediaHeight = mediaHeight,
            scaleMode = scaleMode,
        )

        when (renderMode) {
            RenderMode.EXTERNAL_OES -> {
                if (oesProgram != 0 && oesTextureId != 0) {
                    drawQuad(
                        program = oesProgram,
                        textureTarget = GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                        textureId = oesTextureId,
                        mvpMatrix = mvpMatrix,
                        uTexMatrix = texMatrix,
                    )
                }
            }

            RenderMode.TEXTURE_2D -> {
                if (tex2dProgram != 0 && tex2dTextureId != 0 && hasTex2dContent) {
                    drawQuad(
                        program = tex2dProgram,
                        textureTarget = GLES20.GL_TEXTURE_2D,
                        textureId = tex2dTextureId,
                        mvpMatrix = mvpMatrix,
                        uTexMatrix = yFlipMatrix,
                    )
                }
            }

            RenderMode.SOLID_COLOR -> Unit
        }

        EGL14.eglSwapBuffers(eglDisplay, eglSurface)
    }

    private fun drawQuad(
        program: Int,
        textureTarget: Int,
        textureId: Int,
        mvpMatrix: FloatArray,
        uTexMatrix: FloatArray,
    ) {
        val vBuf = vertexBuffer ?: return
        val tBuf = texCoordBuffer ?: return

        GLES20.glUseProgram(program)

        val aPosition = GLES20.glGetAttribLocation(program, "aPosition")
        val aTexCoord = GLES20.glGetAttribLocation(program, "aTexCoord")
        val uMvpLoc = GLES20.glGetUniformLocation(program, "uMvpMatrix")
        val uTexLoc = GLES20.glGetUniformLocation(program, "uTexMatrix")
        val sTexLoc = GLES20.glGetUniformLocation(program, "sTexture")

        vBuf.position(0)
        GLES20.glEnableVertexAttribArray(aPosition)
        GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, 0, vBuf)

        tBuf.position(0)
        GLES20.glEnableVertexAttribArray(aTexCoord)
        GLES20.glVertexAttribPointer(aTexCoord, 2, GLES20.GL_FLOAT, false, 0, tBuf)

        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(uTexLoc, 1, false, uTexMatrix, 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(textureTarget, textureId)
        GLES20.glUniform1i(sTexLoc, 0)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(aPosition)
        GLES20.glDisableVertexAttribArray(aTexCoord)
    }

    private fun releaseGlAndEglOnGlThread() {
        try {
            videoSurface?.release()
        } catch (_: Throwable) {
        }
        videoSurface = null

        try {
            surfaceTexture?.setOnFrameAvailableListener(null)
            surfaceTexture?.release()
        } catch (_: Throwable) {
        }
        surfaceTexture = null

        if (eglReady) {
            try {
                val textures = intArrayOf(oesTextureId, tex2dTextureId)
                GLES20.glDeleteTextures(textures.size, textures, 0)
                if (oesProgram != 0) GLES20.glDeleteProgram(oesProgram)
                if (tex2dProgram != 0) GLES20.glDeleteProgram(tex2dProgram)
            } catch (_: Throwable) {
            }
        }
        oesTextureId = 0
        tex2dTextureId = 0
        hasTex2dContent = false
        oesProgram = 0
        tex2dProgram = 0

        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            try {
                EGL14.eglMakeCurrent(
                    eglDisplay,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_CONTEXT,
                )
                if (eglSurface != EGL14.EGL_NO_SURFACE) {
                    EGL14.eglDestroySurface(eglDisplay, eglSurface)
                }
                if (eglContext != EGL14.EGL_NO_CONTEXT) {
                    EGL14.eglDestroyContext(eglDisplay, eglContext)
                }
                EGL14.eglTerminate(eglDisplay)
            } catch (_: Throwable) {
            }
        }
        eglSurface = EGL14.EGL_NO_SURFACE
        eglContext = EGL14.EGL_NO_CONTEXT
        eglDisplay = EGL14.EGL_NO_DISPLAY
        eglReady = false
    }

    private fun createTexture(target: Int): Int {
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        val texId = textures[0]
        GLES20.glBindTexture(target, texId)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        return texId
    }

    private fun createProgram(vertexSource: String, fragmentSource: String): Int {
        val vertexShader = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource)
        if (vertexShader == 0) return 0
        val fragmentShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        if (fragmentShader == 0) {
            GLES20.glDeleteShader(vertexShader)
            return 0
        }
        val program = GLES20.glCreateProgram()
        if (program == 0) {
            GLES20.glDeleteShader(vertexShader)
            GLES20.glDeleteShader(fragmentShader)
            return 0
        }
        GLES20.glAttachShader(program, vertexShader)
        GLES20.glAttachShader(program, fragmentShader)
        GLES20.glLinkProgram(program)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linkStatus, 0)
        GLES20.glDeleteShader(vertexShader)
        GLES20.glDeleteShader(fragmentShader)
        if (linkStatus[0] == 0) {
            GLES20.glDeleteProgram(program)
            return 0
        }
        return program
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        if (shader == 0) return 0
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    companion object {
        private const val DEFAULT_COLOR_ARGB = 0xFF0E0E14L
        private const val RELEASE_TIMEOUT_MS = 1000L

        private val QUAD_VERTICES = floatArrayOf(
            -1f, -1f,
            1f, -1f,
            -1f, 1f,
            1f, 1f,
        )

        private val QUAD_TEX_COORDS = floatArrayOf(
            0f, 0f,
            1f, 0f,
            0f, 1f,
            1f, 1f,
        )

        private const val VERTEX_SHADER = """
            uniform mat4 uMvpMatrix;
            uniform mat4 uTexMatrix;
            attribute vec4 aPosition;
            attribute vec4 aTexCoord;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = uMvpMatrix * aPosition;
                vTexCoord = (uTexMatrix * aTexCoord).xy;
            }
        """

        private const val OES_FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTexCoord;
            uniform samplerExternalOES sTexture;
            void main() {
                gl_FragColor = texture2D(sTexture, vTexCoord);
            }
        """

        private const val TEX2D_FRAGMENT_SHADER = """
            precision mediump float;
            varying vec2 vTexCoord;
            uniform sampler2D sTexture;
            void main() {
                gl_FragColor = texture2D(sTexture, vTexCoord);
            }
        """
    }
}
