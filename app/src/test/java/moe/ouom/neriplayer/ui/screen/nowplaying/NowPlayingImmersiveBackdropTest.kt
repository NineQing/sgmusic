package moe.ouom.neriplayer.ui.screen.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NowPlayingImmersiveBackdropTest {
    @Test
    fun `trimmed mean edge color ignores extreme outliers`() {
        val width = 40
        val height = 40
        val pixels = IntArray(width * height) { 0xFF808080.toInt() }
        // 顶部 12% 为红色系，混入一个极亮白色与一个极暗黑色离群点
        val topRows = (height * TOP_EDGE_RATIO_TEST).toInt()
        for (y in 0 until topRows) {
            for (x in 0 until width) {
                pixels[y * width + x] = 0xFFB02020.toInt()
            }
        }
        pixels[0] = 0xFFFFFFFF.toInt()
        pixels[1] = 0xFF000000.toInt()

        val top = trimmedMeanEdgeColor(pixels, width, height, topEdge = true)
        val red = (top shr 16) and 0xFF
        val green = (top shr 8) and 0xFF
        val blue = top and 0xFF
        assertTrue("红色通道应占主导：$top", red > green + 60 && red > blue + 60)
        assertEquals("alpha 应恒为不透明", 0xFF, (top ushr 24) and 0xFF)
    }

    @Test
    fun `build immersive backdrop downsamples to 128px and computes edge palette`() {
        val width = 256
        val height = 256
        val pixels = IntArray(width * height) { index ->
            val y = index / width
            when {
                y < height / 5 -> 0xFFD04030.toInt()
                y > height * 4 / 5 -> 0xFF3050C0.toInt()
                else -> 0xFF505058.toInt()
            }
        }
        val backdrop = buildImmersiveBackdrop(pixels, width, height)
        assertNotNull(backdrop)
        requireNotNull(backdrop)
        assertTrue(backdrop.width <= 128)
        assertTrue(backdrop.height <= 128)
        assertEquals(backdrop.width * backdrop.height, backdrop.blurredPixels.size)
        assertTrue((backdrop.palette.topColor shr 16 and 0xFF) > (backdrop.palette.topColor and 0xFF))
        assertTrue((backdrop.palette.bottomColor and 0xFF) > (backdrop.palette.bottomColor shr 16 and 0xFF))
        assertTrue(backdrop.blurredPixels.all { ((it ushr 24) and 0xFF) == 0xFF })
    }

    @Test
    fun `box blur smooths sharp contrast without shrinking canvas`() {
        val width = 16
        val height = 16
        val pixels = IntArray(width * height) { index ->
            if (index % width < width / 2) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        val blurred = boxBlurArgb(pixels, width, height, radius = 2, passes = 3)
        assertEquals(pixels.size, blurred.size)
        val centerLeft = blurred[8 * width + 6]
        val centerRight = blurred[8 * width + 9]
        val rawDiff = kotlin.math.abs(0xFF - 0x00)
        val blurredDiff = kotlin.math.abs(((centerRight shr 16) and 0xFF) - ((centerLeft shr 16) and 0xFF))
        assertTrue("模糊后边界差异应显著收窄：$blurredDiff", blurredDiff < rawDiff / 2)
    }

    @Test
    fun `average visible color skips transparent pixels`() {
        val pixels = intArrayOf(
            0x00FF0000,
            0xFFFF0000.toInt(),
            0xFF0000FF.toInt()
        )
        val average = averageVisibleArgbColor(pixels)
        assertEquals(0xFF800080.toInt(), average)
    }

    @Test
    fun `invalid input returns null`() {
        assertNull(buildImmersiveBackdrop(IntArray(0), 0, 0))
        assertNull(buildImmersiveBackdrop(IntArray(4), 4, 4))
    }

    private companion object {
        const val TOP_EDGE_RATIO_TEST = 0.12f
    }
}
