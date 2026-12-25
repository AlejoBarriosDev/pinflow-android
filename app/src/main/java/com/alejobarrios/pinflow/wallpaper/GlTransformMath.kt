package com.alejobarrios.pinflow.wallpaper

import com.alejobarrios.pinflow.domain.model.ScaleMode

/**
 * Pure JVM matrix math for OpenGL ES 2.0 vertex-space scaling.
 *
 * Avoids `android.opengl.Matrix` so it can be unit-tested directly on the JVM without Robolectric.
 * Scaling vertices (rather than texture coordinates) avoids `GL_CLAMP_TO_EDGE` edge smear when
 * rendering in [ScaleMode.FIT] mode.
 */
object GlTransformMath {

    /**
     * Returns a 4x4 column-major identity matrix.
     */
    fun identityMatrix(): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, 0f, 0f, 1f,
    )

    /**
     * Returns a 4x4 column-major texture matrix that flips the V (Y) coordinate for upright
     * rendering of Android `Bitmap` uploads in OpenGL ES 2.0.
     */
    fun yFlipTexMatrix(): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, -1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, 1f, 0f, 1f,
    )

    /**
     * Computes a 4x4 column-major vertex-space MVP matrix (`uMvpMatrix`) preserving media aspect
     * ratio for [ScaleMode.CENTER_CROP] and [ScaleMode.FIT].
     *
     * Returns an identity matrix when any dimension is `<= 0`.
     */
    fun computeMvpMatrix(
        viewportWidth: Int,
        viewportHeight: Int,
        mediaWidth: Int,
        mediaHeight: Int,
        scaleMode: ScaleMode,
    ): FloatArray {
        if (viewportWidth <= 0 || viewportHeight <= 0 || mediaWidth <= 0 || mediaHeight <= 0) {
            return identityMatrix()
        }

        val viewportAspect = viewportWidth.toFloat() / viewportHeight.toFloat()
        val mediaAspect = mediaWidth.toFloat() / mediaHeight.toFloat()

        var scaleX = 1f
        var scaleY = 1f

        when (scaleMode) {
            ScaleMode.CENTER_CROP -> {
                if (mediaAspect > viewportAspect) {
                    scaleX = mediaAspect / viewportAspect
                } else if (mediaAspect < viewportAspect) {
                    scaleY = viewportAspect / mediaAspect
                }
            }

            ScaleMode.FIT -> {
                if (mediaAspect > viewportAspect) {
                    scaleY = viewportAspect / mediaAspect
                } else if (mediaAspect < viewportAspect) {
                    scaleX = mediaAspect / viewportAspect
                }
            }
        }

        return floatArrayOf(
            scaleX, 0f, 0f, 0f,
            0f, scaleY, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f,
        )
    }
}
