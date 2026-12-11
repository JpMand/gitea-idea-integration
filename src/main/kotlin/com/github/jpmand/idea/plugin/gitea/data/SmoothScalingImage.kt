package com.github.jpmand.idea.plugin.gitea.data

import java.awt.Image
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.awt.image.MultiResolutionImage
import kotlin.math.ceil

/**
 * [image] drawn smoothly when shrunk. The comment pane draws an image scaled to its box with no
 * interpolation hint, so Java2D shrinks it nearest-neighbour, leaving out whole rows and columns of
 * pixels: the text of a screenshot comes out broken. Java2D asks a [MultiResolutionImage] for a
 * version at the size it draws to, in device pixels; this one answers with [image] shrunk by
 * bilinear halving steps, kept until another size is asked for. Larger sizes get [image] itself.
 *
 * It is a [BufferedImage] too, sharing [image]'s pixels: the platform's HTML image loader takes
 * only a buffered image as loaded at once.
 */
internal class SmoothScalingImage(private val image: BufferedImage) :
    BufferedImage(image.colorModel, image.raster, image.isAlphaPremultiplied, null), MultiResolutionImage {

    @Volatile
    private var scaled: BufferedImage? = null

    override fun getResolutionVariant(destImageWidth: Double, destImageHeight: Double): Image {
        val width = ceil(destImageWidth).toInt()
        val height = ceil(destImageHeight).toInt()
        if (width !in 1 until image.width || height !in 1 until image.height) return image
        scaled?.takeIf { it.width == width && it.height == height }?.let { return it }
        return scaleDown(image, width, height).also { scaled = it }
    }

    override fun getResolutionVariants(): List<Image> = listOfNotNull(image, scaled)
}

/** Halves [image] while that stays at or above the target, then a last bilinear step to [width] x [height]. */
private fun scaleDown(image: BufferedImage, width: Int, height: Int): BufferedImage {
    var current = image
    while (current.width / 2 >= width && current.height / 2 >= height) {
        current = bilinear(current, current.width / 2, current.height / 2)
    }
    return bilinear(current, width, height)
}

private fun bilinear(image: BufferedImage, width: Int, height: Int): BufferedImage =
    BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).also { result ->
        val g = result.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.drawImage(image, 0, 0, width, height, null)
        } finally {
            g.dispose()
        }
    }
