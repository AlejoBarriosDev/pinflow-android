package com.alejobarrios.pinflow.wallpaper

import com.alejobarrios.pinflow.domain.model.ScaleMode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlTransformMathTest {

    private val eps = 1e-5f

    @Test
    fun zeroOrNegativeDimensionsReturnIdentityMatrix() {
        val identity = GlTransformMath.identityMatrix()

        assertArrayEquals(
            identity,
            GlTransformMath.computeMvpMatrix(0, 1920, 1080, 1920, ScaleMode.CENTER_CROP),
            eps,
        )
        assertArrayEquals(
            identity,
            GlTransformMath.computeMvpMatrix(1080, 0, 1080, 1920, ScaleMode.FIT),
            eps,
        )
        assertArrayEquals(
            identity,
            GlTransformMath.computeMvpMatrix(1080, 1920, -1, 1920, ScaleMode.CENTER_CROP),
            eps,
        )
        assertArrayEquals(
            identity,
            GlTransformMath.computeMvpMatrix(1080, 1920, 1080, -100, ScaleMode.FIT),
            eps,
        )
        assertArrayEquals(
            identity,
            GlTransformMath.computeMvpMatrix(0, 0, 0, 0, ScaleMode.CENTER_CROP),
            eps,
        )
    }

    @Test
    fun matchingAspectRatioReturnsIdentityMatrix() {
        val identity = GlTransformMath.identityMatrix()

        assertArrayEquals(
            identity,
            GlTransformMath.computeMvpMatrix(1080, 1920, 720, 1280, ScaleMode.CENTER_CROP),
            eps,
        )
        assertArrayEquals(
            identity,
            GlTransformMath.computeMvpMatrix(1080, 1920, 720, 1280, ScaleMode.FIT),
            eps,
        )
    }

    @Test
    fun centerCropLandscapeMediaOnPortraitViewportScalesXGreaterThanOne() {
        val matrix = GlTransformMath.computeMvpMatrix(
            viewportWidth = 1080,
            viewportHeight = 1920,
            mediaWidth = 1920,
            mediaHeight = 1080,
            scaleMode = ScaleMode.CENTER_CROP,
        )
        val expectedScaleX = (1920f / 1080f) / (1080f / 1920f)
        assertEquals(expectedScaleX, matrix[0], eps)
        assertEquals(1f, matrix[5], eps)
        assertTrue(matrix[0] > 1f)
    }

    @Test
    fun centerCropSquareMediaOnPortraitViewportScalesXGreaterThanOne() {
        val matrix = GlTransformMath.computeMvpMatrix(
            viewportWidth = 1080,
            viewportHeight = 2160,
            mediaWidth = 1000,
            mediaHeight = 1000,
            scaleMode = ScaleMode.CENTER_CROP,
        )
        assertEquals(2f, matrix[0], eps)
        assertEquals(1f, matrix[5], eps)
    }

    @Test
    fun centerCropTallMediaOnLandscapeViewportScalesYGreaterThanOne() {
        val matrix = GlTransformMath.computeMvpMatrix(
            viewportWidth = 1920,
            viewportHeight = 1080,
            mediaWidth = 1080,
            mediaHeight = 1920,
            scaleMode = ScaleMode.CENTER_CROP,
        )
        val expectedScaleY = (1920f / 1080f) / (1080f / 1920f)
        assertEquals(1f, matrix[0], eps)
        assertEquals(expectedScaleY, matrix[5], eps)
        assertTrue(matrix[5] > 1f)
    }

    @Test
    fun fitLandscapeMediaOnPortraitViewportLetterboxesWithScaleYLessThanOne() {
        val matrix = GlTransformMath.computeMvpMatrix(
            viewportWidth = 1080,
            viewportHeight = 1920,
            mediaWidth = 1920,
            mediaHeight = 1080,
            scaleMode = ScaleMode.FIT,
        )
        val expectedScaleY = (1080f / 1920f) / (1920f / 1080f)
        assertEquals(1f, matrix[0], eps)
        assertEquals(expectedScaleY, matrix[5], eps)
        assertTrue(matrix[5] < 1f)
    }

    @Test
    fun fitTallMediaOnLandscapeViewportPillarboxesWithScaleXLessThanOne() {
        val matrix = GlTransformMath.computeMvpMatrix(
            viewportWidth = 1920,
            viewportHeight = 1080,
            mediaWidth = 1080,
            mediaHeight = 1920,
            scaleMode = ScaleMode.FIT,
        )
        val expectedScaleX = (1080f / 1920f) / (1920f / 1080f)
        assertEquals(expectedScaleX, matrix[0], eps)
        assertEquals(1f, matrix[5], eps)
        assertTrue(matrix[0] < 1f)
    }

    @Test
    fun extremeAspectRatiosRemainFiniteAndPreserveSign() {
        val crop = GlTransformMath.computeMvpMatrix(1080, 2400, 10000, 100, ScaleMode.CENTER_CROP)
        val fit = GlTransformMath.computeMvpMatrix(1080, 2400, 10000, 100, ScaleMode.FIT)

        assertTrue(crop[0].isFinite() && crop[0] > 1f)
        assertEquals(1f, crop[5], eps)
        assertEquals(1f, fit[0], eps)
        assertTrue(fit[5].isFinite() && fit[5] > 0f && fit[5] < 1f)
    }

    @Test
    fun yFlipTextureMatrixInvertsYAndTranslatesByOne() {
        val tex = GlTransformMath.yFlipTexMatrix()
        assertEquals(1f, tex[0], eps)
        assertEquals(-1f, tex[5], eps)
        assertEquals(1f, tex[13], eps)
        assertEquals(1f, tex[15], eps)
    }
}
