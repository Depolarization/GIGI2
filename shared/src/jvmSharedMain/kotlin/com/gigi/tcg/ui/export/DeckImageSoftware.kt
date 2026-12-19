// 卡组图软件合成器：在纯 Kotlin 里复刻《嘟嘟bot卡组图绘制原理报告》对应的 Pillow 像素行为。
//
// 为什么不用 Canvas/Bitmap 缩放：
//   报告里 Pillow 13 的路径是「RGBA 预乘 alpha → 两趟分离卷积（BICUBIC/LANCZOS，每趟 clip8 取整）→
//   反预乘」，再走 `Image.alpha_composite`。Skia/Canvas 的滤镜是双线性且预乘处理与 Pillow 不同，
//   在卡框半透明描边处会产生最大几十级的色差。这里用软件实现把两端（Android / 桌面）统一到报告口径：
//   - `resize`：Pillow 同款系数（BICUBIC support=2 / LANCZOS support=3），预乘后两趟缩放；
//   - `alphaComposite`：直通道 RGBA 的 Porter-Duff over，与 Pillow 13 `AlphaComposite.c` 精确一致；
//   - PNG 编解码：保留直通道 alpha（包括 alpha=0 像素的 RGB），输出 RGBA PNG。
package com.gigi.tcg.ui.export

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.Inflater
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** 直通道（非预乘）ARGB 像素图，像素排列 `0xAARRGGBB` */
class DeckRgbaImage(val width: Int, val height: Int, val pixels: IntArray) {
    init {
        require(width > 0 && height > 0) { "图片尺寸非法：${width}x$height" }
        require(pixels.size == width * height) { "像素数量与尺寸不符：${pixels.size} != ${width}x$height" }
    }

    fun copy(): DeckRgbaImage = DeckRgbaImage(width, height, pixels.copyOf())
}

/** 报告固定的官方素材（直通道 RGBA）；金/钻框加载不到时由装载端回落普通框，不抛异常 */
data class DeckRgbaAssets(
    val background: DeckRgbaImage,
    val placeholder: DeckRgbaImage,
    val frameNormal: DeckRgbaImage,
    val frameEsoteric: DeckRgbaImage,
    val frameGold: DeckRgbaImage = frameNormal,
    val frameDiamond: DeckRgbaImage = frameNormal,
    val logo: DeckRgbaImage? = null,
)

data class DeckRgbaRenderStats(
    val cardsDrawn: Int,
    val placeholders: Int,
    val framedCards: Int,
    val framedEsoteric: Int,
    val framedNormal: Int,
)

data class DeckRgbaRenderResult(
    val image: DeckRgbaImage,
    val stats: DeckRgbaRenderStats,
)

enum class DeckResampleFilter(val support: Double) {
    /** Pillow `Image.resize()` 默认重采样 */
    BICUBIC(2.0),

    /** `Image.Resampling.LANCZOS` */
    LANCZOS(3.0),
}

// ---------------------------------------------------------------------------
// PNG 编解码（直通道 RGBA）
// ---------------------------------------------------------------------------

object DeckPngCodec {
    private val SIGNATURE = intArrayOf(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    fun decode(bytes: ByteArray): DeckRgbaImage {
        if (bytes.size < 33) throw IOException("PNG 数据过短")
        for (i in SIGNATURE.indices) if ((bytes[i].toInt() and 0xFF) != SIGNATURE[i]) throw IOException("不是 PNG 文件")
        var pos = 8
        var width = 0
        var height = 0
        var bitDepth = 0
        var colorType = 0
        var interlace = 0
        var palette: IntArray? = null
        var trns: ByteArray? = null
        val idat = ByteArrayOutputStream()
        var sawIhdr = false
        var sawIend = false
        while (pos + 8 <= bytes.size) {
            val len = readBe32(bytes, pos)
            if (len < 0 || pos + 12 + len > bytes.size) throw IOException("PNG chunk 越界")
            val type = String(bytes, pos + 4, 4, Charsets.US_ASCII)
            val dataStart = pos + 8
            val dataEnd = dataStart + len
            when (type) {
                "IHDR" -> {
                    if (len < 13) throw IOException("PNG IHDR 长度非法")
                    width = readBe32(bytes, dataStart)
                    height = readBe32(bytes, dataStart + 4)
                    bitDepth = bytes[dataStart + 8].toInt() and 0xFF
                    colorType = bytes[dataStart + 9].toInt() and 0xFF
                    val compression = bytes[dataStart + 10].toInt() and 0xFF
                    val filterMethod = bytes[dataStart + 11].toInt() and 0xFF
                    interlace = bytes[dataStart + 12].toInt() and 0xFF
                    if (width <= 0 || height <= 0) throw IOException("PNG 尺寸非法")
                    if (bitDepth != 8) throw IOException("仅支持 8bit PNG，实际 $bitDepth")
                    if (compression != 0 || filterMethod != 0) throw IOException("PNG 压缩/过滤方法非法")
                    if (interlace != 0) throw IOException("不支持隔行 PNG")
                    sawIhdr = true
                }
                "PLTE" -> {
                    val count = len / 3
                    palette = IntArray(count) { i ->
                        val o = dataStart + i * 3
                        ((bytes[o].toInt() and 0xFF) shl 16) or
                            ((bytes[o + 1].toInt() and 0xFF) shl 8) or
                            (bytes[o + 2].toInt() and 0xFF)
                    }
                }
                "tRNS" -> trns = bytes.copyOfRange(dataStart, dataEnd)
                "IDAT" -> idat.write(bytes, dataStart, len)
                "IEND" -> {
                    sawIend = true
                }
            }
            pos = dataEnd + 4
            if (sawIend) break
        }
        if (!sawIhdr) throw IOException("PNG 缺少 IHDR")
        if (idat.size() == 0) throw IOException("PNG 缺少 IDAT")

        val channels = when (colorType) {
            0 -> 1
            2 -> 3
            3 -> 1
            4 -> 2
            6 -> 4
            else -> throw IOException("不支持的 PNG 颜色类型 $colorType")
        }
        val stride = width * channels
        val expected = height * (1 + stride)
        val raw = ByteArray(expected)
        val inflater = Inflater()
        try {
            inflater.setInput(idat.toByteArray())
            var offset = 0
            while (offset < expected && !inflater.finished()) {
                val n = inflater.inflate(raw, offset, expected - offset)
                if (n == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    offset += n
                }
            }
            if (offset < expected) throw IOException("PNG 解压数据不完整：$offset/$expected")
        } finally {
            inflater.end()
        }
        unfilterScanlines(raw, height, stride, channels)
        val pixels = IntArray(width * height)
        val rowLen = 1 + stride
        for (y in 0 until height) {
            val row = y * rowLen + 1
            val outRow = y * width
            when (colorType) {
                6 -> {
                    for (x in 0 until width) {
                        val o = row + x * 4
                        val r = raw[o].toInt() and 0xFF
                        val g = raw[o + 1].toInt() and 0xFF
                        val b = raw[o + 2].toInt() and 0xFF
                        val a = raw[o + 3].toInt() and 0xFF
                        pixels[outRow + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
                2 -> {
                    for (x in 0 until width) {
                        val o = row + x * 3
                        val r = raw[o].toInt() and 0xFF
                        val g = raw[o + 1].toInt() and 0xFF
                        val b = raw[o + 2].toInt() and 0xFF
                        pixels[outRow + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
                3 -> {
                    val pal = palette ?: throw IOException("索引 PNG 缺少 PLTE")
                    for (x in 0 until width) {
                        val idx = raw[row + x].toInt() and 0xFF
                        val rgb = if (idx < pal.size) pal[idx] else 0
                        val a = if (trns != null && idx < trns.size) trns[idx].toInt() and 0xFF else 255
                        pixels[outRow + x] = (a shl 24) or (rgb and 0xFFFFFF)
                    }
                }
                0 -> {
                    for (x in 0 until width) {
                        val g = raw[row + x].toInt() and 0xFF
                        pixels[outRow + x] = (0xFF shl 24) or (g shl 16) or (g shl 8) or g
                    }
                }
                4 -> {
                    for (x in 0 until width) {
                        val o = row + x * 2
                        val g = raw[o].toInt() and 0xFF
                        val a = raw[o + 1].toInt() and 0xFF
                        pixels[outRow + x] = (a shl 24) or (g shl 16) or (g shl 8) or g
                    }
                }
            }
        }
        return DeckRgbaImage(width, height, pixels)
    }

    /** 输出标准 8bit RGBA PNG（直通道）；不指定压缩级别，由 Deflater 默认策略决定 */
    fun encode(image: DeckRgbaImage): ByteArray {
        val width = image.width
        val height = image.height
        val rowBytes = width * 4
        val raw = ByteArray(height * (1 + rowBytes))
        val px = image.pixels
        var o = 0
        var p = 0
        for (y in 0 until height) {
            raw[o++] = 0
            for (x in 0 until width) {
                val c = px[p++]
                raw[o++] = ((c ushr 16) and 0xFF).toByte()
                raw[o++] = ((c ushr 8) and 0xFF).toByte()
                raw[o++] = (c and 0xFF).toByte()
                raw[o++] = ((c ushr 24) and 0xFF).toByte()
            }
        }
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
        val compressed = ByteArrayOutputStream(raw.size / 2)
        try {
            deflater.setInput(raw)
            deflater.finish()
            val buf = ByteArray(64 * 1024)
            while (!deflater.finished()) {
                val n = deflater.deflate(buf)
                if (n > 0) compressed.write(buf, 0, n)
            }
        } finally {
            deflater.end()
        }
        val out = ByteArrayOutputStream(compressed.size() + 64)
        out.write(ByteArray(SIGNATURE.size) { SIGNATURE[it].toByte() })
        val ihdr = ByteArray(13)
        writeBe32(ihdr, 0, width)
        writeBe32(ihdr, 4, height)
        ihdr[8] = 8
        ihdr[9] = 6
        ihdr[10] = 0
        ihdr[11] = 0
        ihdr[12] = 0
        writeChunk(out, "IHDR", ihdr)
        writeChunk(out, "IDAT", compressed.toByteArray())
        writeChunk(out, "IEND", ByteArray(0))
        return out.toByteArray()
    }

    private fun writeChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val len = ByteArray(4)
        writeBe32(len, 0, data.size)
        out.write(len)
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        out.write(typeBytes)
        out.write(data)
        val crc = CRC32()
        crc.update(typeBytes)
        crc.update(data)
        val crcBytes = ByteArray(4)
        writeBe32(crcBytes, 0, crc.value.toInt())
        out.write(crcBytes)
    }

    private fun unfilterScanlines(raw: ByteArray, height: Int, stride: Int, bpp: Int) {
        val rowLen = 1 + stride
        for (y in 0 until height) {
            val lineStart = y * rowLen + 1
            val prevStart = if (y > 0) lineStart - rowLen else -1
            val filter = raw[lineStart - 1].toInt() and 0xFF
            if (filter == 0) continue
            for (i in 0 until stride) {
                val x = raw[lineStart + i].toInt() and 0xFF
                val a = if (i >= bpp) raw[lineStart + i - bpp].toInt() and 0xFF else 0
                val b = if (prevStart >= 0) raw[prevStart + i].toInt() and 0xFF else 0
                val c = if (prevStart >= 0 && i >= bpp) raw[prevStart + i - bpp].toInt() and 0xFF else 0
                val value = when (filter) {
                    1 -> x + a
                    2 -> x + b
                    3 -> x + ((a + b) ushr 1)
                    4 -> x + paeth(a, b, c)
                    else -> throw IOException("未知 PNG 行过滤器 $filter")
                }
                raw[lineStart + i] = (value and 0xFF).toByte()
            }
        }
    }

    private fun paeth(a: Int, b: Int, c: Int): Int {
        val p = a + b - c
        val pa = abs(p - a)
        val pb = abs(p - b)
        val pc = abs(p - c)
        return if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c
    }

    private fun readBe32(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)

    private fun writeBe32(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value ushr 24).toByte()
        bytes[offset + 1] = (value ushr 16).toByte()
        bytes[offset + 2] = (value ushr 8).toByte()
        bytes[offset + 3] = value.toByte()
    }
}

// ---------------------------------------------------------------------------
// Pillow 同款重采样
// ---------------------------------------------------------------------------

private class AxisTap(val start: Int, val weights: IntArray)

private class AxisPlan(val taps: Array<AxisTap>)

private const val FIXED_BITS = 22
private const val FIXED_ONE = 1 shl FIXED_BITS
private const val FIXED_HALF = 1 shl (FIXED_BITS - 1)

private object AxisPlanCache {
    private val cache = ConcurrentHashMap<String, AxisPlan>()

    fun get(inSize: Int, outSize: Int, filter: DeckResampleFilter): AxisPlan {
        val key = "$inSize:$outSize:${filter.name}"
        return cache.getOrPut(key) { build(inSize, outSize, filter) }
    }

    private fun build(inSize: Int, outSize: Int, filter: DeckResampleFilter): AxisPlan {
        val scale = inSize.toDouble() / outSize.toDouble()
        val filterScale = max(scale, 1.0)
        val support = filter.support * filterScale
        val inv = 1.0 / filterScale
        val taps = Array(outSize) { xx ->
            val center = (xx + 0.5) * scale
            var xmin = (center - support + 0.5).toInt()
            if (xmin < 0) xmin = 0
            var xmax = (center + support + 0.5).toInt()
            if (xmax > inSize) xmax = inSize
            val n = (xmax - xmin).coerceAtLeast(0)
            val weights = DoubleArray(n)
            var sum = 0.0
            for (i in 0 until n) {
                val x = xmin + i
                val w = kernel((x - center + 0.5) * inv, filter)
                weights[i] = w
                sum += w
            }
            if (sum != 0.0) {
                for (i in 0 until n) weights[i] /= sum
            }
            // Pillow 的 8bpc 重采样使用 22-bit 定点权重（lrint 取整，向偶数舍入），
            // 与双精度浮点卷积会有 ±1 舍入差；量化为定点后逐像素与 Pillow 完全一致。
            val fixed = IntArray(n) { i -> Math.rint(weights[i] * FIXED_ONE).toInt() }
            AxisTap(xmin, fixed)
        }
        return AxisPlan(taps)
    }

    private fun kernel(x: Double, filter: DeckResampleFilter): Double {
        val ax = abs(x)
        return when (filter) {
            DeckResampleFilter.LANCZOS -> if (ax < 3.0) sinc(ax) * sinc(ax / 3.0) else 0.0
            DeckResampleFilter.BICUBIC -> {
                val a = -0.5
                when {
                    ax < 1.0 -> ((a + 2.0) * ax - (a + 3.0)) * ax * ax + 1.0
                    ax < 2.0 -> (((ax - 5.0) * ax + 8.0) * ax - 4.0) * a
                    else -> 0.0
                }
            }
        }
    }

    private fun sinc(x: Double): Double =
        if (x == 0.0) 1.0 else sin(Math.PI * x) / (Math.PI * x)
}

object DeckImageResampler {
    /**
     * 严格复刻 Pillow 13 `Image.resize` 的 RGBA 路径：
     * 1) 源像素按 `(c * a + 127) / 255` 预乘（alpha=0 归零）；
     * 2) 水平、垂直两趟分离卷积，每趟结果 `clip8`（floor(x+0.5)）；
     * 3) 反预乘：alpha>0 用 `p * 255 / a` 向下取整；alpha=0 保留该趟预乘结果（Pillow 同口径）。
     */
    fun resize(source: DeckRgbaImage, outWidth: Int, outHeight: Int, filter: DeckResampleFilter): DeckRgbaImage {
        require(outWidth > 0 && outHeight > 0) { "目标尺寸非法：${outWidth}x$outHeight" }
        if (outWidth == source.width && outHeight == source.height) return source.copy()
        val xPlan = AxisPlanCache.get(source.width, outWidth, filter)
        val yPlan = AxisPlanCache.get(source.height, outHeight, filter)
        val inW = source.width
        val inH = source.height
        val src = source.pixels

        // 水平 pass：输出预乘 packed（A<<24 | pR<<16 | pG<<8 | pB），每通道独立 clip8 后打包
        val temp = IntArray(inH * outWidth)
        val premulRow = IntArray(inW)
        for (y in 0 until inH) {
            val rowOffset = y * inW
            for (x in 0 until inW) {
                val p = src[rowOffset + x]
                val a = p ushr 24
                premulRow[x] = when (a) {
                    255 -> p
                    0 -> 0
                    else -> {
                        val r = (p ushr 16) and 0xFF
                        val g = (p ushr 8) and 0xFF
                        val b = p and 0xFF
                        val pr = (r * a + 127) / 255
                        val pg = (g * a + 127) / 255
                        val pb = (b * a + 127) / 255
                        (a shl 24) or (pr shl 16) or (pg shl 8) or pb
                    }
                }
            }
            val tempRow = y * outWidth
            for (ox in 0 until outWidth) {
                val tap = xPlan.taps[ox]
                val ws = tap.weights
                val start = tap.start
                var sr = 0L
                var sg = 0L
                var sb = 0L
                var sa = 0L
                for (i in ws.indices) {
                    val p = premulRow[start + i]
                    val w = ws[i].toLong()
                    sr += ((p ushr 16) and 0xFF) * w
                    sg += ((p ushr 8) and 0xFF) * w
                    sb += (p and 0xFF) * w
                    sa += (p ushr 24) * w
                }
                temp[tempRow + ox] = (clip8Fixed(sa) shl 24) or (clip8Fixed(sr) shl 16) or (clip8Fixed(sg) shl 8) or clip8Fixed(sb)
            }
        }

        // 垂直 pass：再两趟 clip8 + 反预乘成直通道
        val out = IntArray(outWidth * outHeight)
        val sumR = LongArray(outWidth)
        val sumG = LongArray(outWidth)
        val sumB = LongArray(outWidth)
        val sumA = LongArray(outWidth)
        for (oy in 0 until outHeight) {
            java.util.Arrays.fill(sumR, 0L)
            java.util.Arrays.fill(sumG, 0L)
            java.util.Arrays.fill(sumB, 0L)
            java.util.Arrays.fill(sumA, 0L)
            val tap = yPlan.taps[oy]
            val ws = tap.weights
            val start = tap.start
            for (i in ws.indices) {
                val w = ws[i].toLong()
                val rowOffset = (start + i) * outWidth
                for (ox in 0 until outWidth) {
                    val p = temp[rowOffset + ox]
                    sumR[ox] += ((p ushr 16) and 0xFF) * w
                    sumG[ox] += ((p ushr 8) and 0xFF) * w
                    sumB[ox] += (p and 0xFF) * w
                    sumA[ox] += (p ushr 24) * w
                }
            }
            val outRow = oy * outWidth
            for (ox in 0 until outWidth) {
                val pr = clip8Fixed(sumR[ox])
                val pg = clip8Fixed(sumG[ox])
                val pb = clip8Fixed(sumB[ox])
                val a = clip8Fixed(sumA[ox])
                if (a == 0) {
                    // Pillow alpha=0 保留预乘结果（不反预乘，不额外清零）
                    out[outRow + ox] = (pr shl 16) or (pg shl 8) or pb
                } else {
                    val r = min(255, (pr * 255) / a)
                    val g = min(255, (pg * 255) / a)
                    val b = min(255, (pb * 255) / a)
                    out[outRow + ox] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }
        return DeckRgbaImage(outWidth, outHeight, out)
    }

    private fun clip8Fixed(value: Long): Int {
        val rounded = (value + FIXED_HALF) shr FIXED_BITS
        return when {
            rounded <= 0L -> 0
            rounded >= 255L -> 255
            else -> rounded.toInt()
        }
    }
}

// ---------------------------------------------------------------------------
// 直通道 alpha_composite 与整图渲染
// ---------------------------------------------------------------------------

object DeckImageCompositor {
    /** `dst = alpha_composite(dst, src)`，直通道 in-place 合成，clip 到画布范围 */
    fun alphaCompositeInto(dst: DeckRgbaImage, src: DeckRgbaImage, dx: Int, dy: Int) {
        val x0 = max(0, dx)
        val y0 = max(0, dy)
        val x1 = min(dst.width, dx + src.width)
        val y1 = min(dst.height, dy + src.height)
        if (x0 >= x1 || y0 >= y1) return
        val dp = dst.pixels
        val sp = src.pixels
        for (y in y0 until y1) {
            val srcRow = (y - dy) * src.width
            val dstRow = y * dst.width
            for (x in x0 until x1) {
                val si = srcRow + (x - dx)
                val di = dstRow + x
                val s = sp[si]
                val sa = s ushr 24
                if (sa == 0) continue
                if (sa == 255) {
                    dp[di] = s
                    continue
                }
                val d = dp[di]
                val da = d ushr 24
                val sr = (s ushr 16) and 0xFF
                val sg = (s ushr 8) and 0xFF
                val sb = s and 0xFF
                val dr = (d ushr 16) and 0xFF
                val dg = (d ushr 8) and 0xFF
                val db = d and 0xFF
                // 精确复刻 Pillow 13 AlphaComposite.c：7-bit 精度系数 + SHIFTFORDIV255 舍入
                val blend = da * (255 - sa)
                val outa255 = sa * 255 + blend
                val coef1 = (sa.toLong() * 255 * 255 * PILLOW_PRECISION_ONE / outa255).toInt()
                val coef2 = 255 * PILLOW_PRECISION_ONE - coef1
                val r = blendChannelPillow(sr, dr, coef1, coef2)
                val g = blendChannelPillow(sg, dg, coef1, coef2)
                val b = blendChannelPillow(sb, db, coef1, coef2)
                val outA = shiftForDiv255(outa255 + 0x80)
                dp[di] = (outA shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }

    /** 用纯色 + 蒙版 alpha 做直通道混合（标题：蒙版由系统字体绘制提供，颜色严格用 #84603D） */
    fun compositeColorMask(dst: DeckRgbaImage, mask: DeckRgbaImage, colorRgb: Int) {
        require(mask.width == dst.width && mask.height == dst.height) { "标题蒙版尺寸必须等于画布" }
        val dp = dst.pixels
        val mp = mask.pixels
        val sr = (colorRgb ushr 16) and 0xFF
        val sg = (colorRgb ushr 8) and 0xFF
        val sb = colorRgb and 0xFF
        for (i in dp.indices) {
            val sa = mp[i] ushr 24
            if (sa == 0) continue
            if (sa == 255) {
                dp[i] = (0xFF shl 24) or (sr shl 16) or (sg shl 8) or sb
                continue
            }
            val d = dp[i]
            val da = d ushr 24
            val dr = (d ushr 16) and 0xFF
            val dg = (d ushr 8) and 0xFF
            val db = d and 0xFF
            val blend = da * (255 - sa)
            val outa255 = sa * 255 + blend
            val coef1 = (sa.toLong() * 255 * 255 * PILLOW_PRECISION_ONE / outa255).toInt()
            val coef2 = 255 * PILLOW_PRECISION_ONE - coef1
            val r = blendChannelPillow(sr, dr, coef1, coef2)
            val g = blendChannelPillow(sg, dg, coef1, coef2)
            val b = blendChannelPillow(sb, db, coef1, coef2)
            val outA = shiftForDiv255(outa255 + 0x80)
            dp[i] = (outA shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    private const val PILLOW_PRECISION_BITS = 7
    private const val PILLOW_PRECISION_ONE = 1 shl PILLOW_PRECISION_BITS

    private fun shiftForDiv255(value: Int): Int = ((value shr 8) + value) shr 8

    private fun blendChannelPillow(src: Int, dst: Int, coef1: Int, coef2: Int): Int {
        val tmp = src.toLong() * coef1 + dst.toLong() * coef2 + (0x80 shl PILLOW_PRECISION_BITS)
        val div255 = ((tmp shr 8) + tmp) shr 8
        val v = div255 shr PILLOW_PRECISION_BITS
        return when {
            v < 0L -> 0
            v > 255L -> 255
            else -> v.toInt()
        }
    }
}

/**
 * 单卡「resize → 内缩 → alphaComposite 套框」共用段（报告 §7.4 #11）：
 * 导出 `drawSlots` 与卡面下载合成走同一份代码，保证两处同源。
 *
 * 口径与报告一致：先 BICUBIC 缩到槽位，再 LANCZOS 缩到内缩矩形 `(W-2p)×(H-2p)` 贴进透明底，
 * 最后把 LANCZOS 缩到槽位的卡框 alpha_composite 上去。
 */
fun renderFramedCardRgba(
    source: DeckRgbaImage,
    frame: DeckRgbaImage,
    outW: Int,
    outH: Int,
    paddingPx: Int,
): DeckRgbaImage {
    val frameScaled = DeckImageResampler.resize(frame, outW, outH, DeckResampleFilter.LANCZOS)
    val step1 = DeckImageResampler.resize(source, outW, outH, DeckResampleFilter.BICUBIC)
    val innerW = (outW - 2 * paddingPx).coerceAtLeast(0)
    val innerH = (outH - 2 * paddingPx).coerceAtLeast(0)
    val inner = DeckImageResampler.resize(step1, innerW, innerH, DeckResampleFilter.LANCZOS)
    val padded = DeckRgbaImage(outW, outH, IntArray(outW * outH))
    for (y in 0 until innerH) {
        System.arraycopy(
            inner.pixels, y * innerW,
            padded.pixels, (y + paddingPx) * outW + paddingPx,
            innerW,
        )
    }
    DeckImageCompositor.alphaCompositeInto(padded, frameScaled, 0, 0)
    return padded
}

/**
 * 按官方分享图版式合成整张卡组图（不含文字字体生成；[titleMask]/[footerMask] 传入与画布等大的 alpha 蒙版）。
 * 除字体外，全部缩放/套框/占位/合成均在纯 Kotlin 软件管线内完成，像素行为对齐 Pillow。
 */
fun renderDeckRgba(
    spec: DeckImageSpec,
    layout: DeckImageLayout,
    assets: DeckRgbaAssets,
    roleImages: List<DeckRgbaImage?> = emptyList(),
    actionImages: List<DeckRgbaImage?> = emptyList(),
    titleMask: DeckRgbaImage? = null,
    footerMask: DeckRgbaImage? = null,
): DeckRgbaRenderResult {
    val width = layout.widthPx
    val height = layout.heightPx
    if (assets.background.width != width || assets.background.height != height) {
        throw IOException(
            "底图尺寸必须等于画布 ${width}x$height，实际 ${assets.background.width}x${assets.background.height}"
        )
    }
    val canvas = assets.background.copy()

    // 1) 两行标题：颜色 #84603D，位置/宽度由调用方按官方分享图排版后提供 alpha 蒙版
    if (titleMask != null) {
        DeckImageCompositor.compositeColorMask(canvas, titleMask, DECK_COLOR_SECTION_TITLE and 0xFFFFFF)
    }
    // 2) 底部账号信息：UID + 昵称两行，浅色 #E2E2D6
    if (footerMask != null) {
        DeckImageCompositor.compositeColorMask(canvas, footerMask, DECK_COLOR_FOOTER_LIGHT and 0xFFFFFF)
    }

    var cardsDrawn = 0
    var placeholders = 0
    var framed = 0
    var framedEsoteric = 0
    var framedNormal = 0

    fun drawSlots(
        slots: List<DeckCardSlot>,
        faces: List<DeckCardFace>,
        images: List<DeckRgbaImage?>,
        slotW: Int,
        slotH: Int,
        paddingPx: Int,
        isRole: Boolean,
    ) {
        if (slots.isEmpty()) return
        var invalidTile: DeckRgbaImage? = null
        // 缓存 key = 源图 + 框素材（source + style）：切样式不会命中旧 tile
        val tiles = IdentityHashMap<Pair<DeckRgbaImage, DeckFrameAsset>, DeckRgbaImage>()

        slots.forEachIndexed { index, slot ->
            val face = faces.getOrNull(index)
            val valid = if (isRole) isValidRoleCardId(face?.cardId) else isValidActionCardId(face?.cardId)
            val fetched = images.getOrNull(index)
            if (!valid) {
                // 情况 B：无效卡 ⇒ 占位图直接 resize(W,H)（BICUBIC）贴槽，无内边距、无卡框
                val tile = invalidTile ?: DeckImageResampler.resize(
                    assets.placeholder, slotW, slotH, DeckResampleFilter.BICUBIC,
                ).also { invalidTile = it }
                DeckImageCompositor.alphaCompositeInto(canvas, tile, slot.xPx, slot.yPx)
                placeholders++
                return@forEachIndexed
            }
            // 情况 A / C：有效卡（下载失败 ⇒ 占位图作卡面，仍内缩 + 套框）
            val asset = if (isRole) {
                resolveRoleFrameAsset(face?.frameStyle ?: DeckFrameStyle.Normal, face?.cardId)
            } else {
                resolveActionFrameAsset(face?.frameStyle ?: DeckFrameStyle.Normal, face?.cardId)
            }
            val source = fetched ?: assets.placeholder
            val key = source to asset
            var tile = tiles[key]
            if (tile == null) {
                val frameSource = when (asset) {
                    DeckFrameAsset.Esoteric -> assets.frameEsoteric
                    DeckFrameAsset.Gold -> assets.frameGold
                    DeckFrameAsset.Diamond -> assets.frameDiamond
                    DeckFrameAsset.Normal -> assets.frameNormal
                }
                tile = renderFramedCardRgba(source, frameSource, slotW, slotH, paddingPx)
                tiles[key] = tile
            }
            DeckImageCompositor.alphaCompositeInto(canvas, tile, slot.xPx, slot.yPx)
            cardsDrawn++
            framed++
            if (asset == DeckFrameAsset.Esoteric) framedEsoteric++ else framedNormal++
        }
    }

    drawSlots(
        slots = layout.roleSlots,
        faces = spec.roleCards,
        images = roleImages,
        slotW = layout.roleCardWidthPx,
        slotH = layout.roleCardHeightPx,
        paddingPx = layout.roleCardInnerPaddingPx,
        isRole = true,
    )
    drawSlots(
        slots = layout.actionSlots,
        faces = spec.actionCards,
        images = actionImages,
        slotW = layout.actionCardWidthPx,
        slotH = layout.actionCardHeightPx,
        paddingPx = layout.actionCardInnerPaddingPx,
        isRole = false,
    )

    // 3) 右下角官方原神 logo（官方分享图）：按素材原始尺寸叠到底图
    assets.logo?.let { logo ->
        DeckImageCompositor.alphaCompositeInto(canvas, logo, DECK_LOGO_LEFT_PX, DECK_LOGO_TOP_PX)
    }

    return DeckRgbaRenderResult(
        image = canvas,
        stats = DeckRgbaRenderStats(
            cardsDrawn = cardsDrawn,
            placeholders = placeholders,
            framedCards = framed,
            framedEsoteric = framedEsoteric,
            framedNormal = framedNormal,
        ),
    )
}