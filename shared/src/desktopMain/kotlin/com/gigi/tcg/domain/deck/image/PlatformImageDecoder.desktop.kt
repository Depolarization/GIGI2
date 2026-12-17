package com.gigi.tcg.domain.deck.image

import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

private const val MAX_IMAGE_EDGE_PX = 2000

actual fun decodeDeckImageBytes(bytes: ByteArray): PixelImage? = runCatching {
    if (bytes.isEmpty()) return null
    val src = ImageIO.read(ByteArrayInputStream(bytes)) ?: return null
    val w = src.width
    val h = src.height
    if (w <= 0 || h <= 0) return null
    val longEdge = maxOf(w, h)
    val scale = if (longEdge > MAX_IMAGE_EDGE_PX) MAX_IMAGE_EDGE_PX.toFloat() / longEdge else 1f
    val nw = (w * scale).toInt().coerceAtLeast(1)
    val nh = (h * scale).toInt().coerceAtLeast(1)
    val rgb = BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB)
    val g = rgb.createGraphics()
    try {
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.drawImage(src, 0, 0, nw, nh, null)
    } finally {
        g.dispose()
    }
    val pixels = IntArray(nw * nh)
    rgb.getRGB(0, 0, nw, nh, pixels, 0, nw)
    for (i in pixels.indices) pixels[i] = pixels[i] or (0xFF shl 24)
    PixelImage(nw, nh, pixels)
}.getOrNull()