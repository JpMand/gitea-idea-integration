package com.github.jpmand.idea.plugin.gitea.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage

class SmoothScalingImageTest {

    /** One-pixel black and white columns: shrunk to half nearest-neighbour, all of one colour. */
    private val stripes = BufferedImage(400, 100, BufferedImage.TYPE_INT_RGB).apply {
        for (x in 0 until width) for (y in 0 until height) setRGB(x, y, if (x % 2 == 0) 0x000000 else 0xFFFFFF)
    }

    /** Draws [image] into a [width] x 50 box the way the comment pane does: no interpolation hint. */
    private fun drawn(image: BufferedImage, width: Int): BufferedImage =
        BufferedImage(width, 50, BufferedImage.TYPE_INT_RGB).also {
            val g = it.createGraphics()
            g.drawImage(image, 0, 0, width, 50, null)
            g.dispose()
        }

    private fun blue(rgb: Int) = rgb and 0xFF

    @Test
    fun `shrunk, it blends the pixels it leaves out`() {
        val plain = drawn(stripes, 200)
        val smooth = drawn(SmoothScalingImage(stripes), 200)

        assertTrue("nearest-neighbour keeps one colour", blue(plain.getRGB(100, 25)) == 0 || blue(plain.getRGB(100, 25)) == 255)
        assertTrue("got ${blue(smooth.getRGB(100, 25))}", blue(smooth.getRGB(100, 25)) in 64..192)
    }

    @Test
    fun `at its size or larger it is the image itself`() {
        val image = SmoothScalingImage(stripes)

        assertSame(stripes, image.getResolutionVariant(400.0, 100.0))
        assertSame(stripes, image.getResolutionVariant(800.0, 200.0))
    }

    @Test
    fun `a size asked again is not scaled again`() {
        val image = SmoothScalingImage(stripes)

        val first = image.getResolutionVariant(150.0, 37.5)

        assertEquals(150, first.getWidth(null))
        assertEquals(38, first.getHeight(null))
        assertSame(first, image.getResolutionVariant(150.0, 37.5))
    }
}
