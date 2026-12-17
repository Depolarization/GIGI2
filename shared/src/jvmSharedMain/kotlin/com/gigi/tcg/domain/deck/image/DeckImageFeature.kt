// 卡组图识别特征：槽位裁切（内缩去卡框）→ 20×34 RGB 双线性/三角滤波缩放 → 整向量零均值/单位方差归一化。
// 纯 Kotlin，不依赖任何平台图形 API；与 MVP（Pillow BILINEAR + 归一化）口径一致。

package com.gigi.tcg.domain.deck.image

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt

const val FEATURE_WIDTH = 20
const val FEATURE_HEIGHT = 34
const val FEATURE_CHANNELS = FEATURE_WIDTH * FEATURE_HEIGHT * 3

/** 导出图槽位内缩比例（去掉卡框 / 圆角） */
const val SLOT_INSET_RATIO = 0.10f

/** 官方图标特征内缩比例（官方缩略图无卡框，留 6% 余量） */
const val ICON_INSET_RATIO = 0.06f

/**
 * 从 [image] 的 [rect] 区域裁切并内缩 [insetRatio]，缩放为 20×34 RGB 字节（长度 2040）。
 * 内缩像素口径 `(width * insetRatio).toInt()` 与 MVP 脚本逐字一致。
 */
fun resampleSlotRgb(image: PixelImage, rect: ImageRect, insetRatio: Float = SLOT_INSET_RATIO): ByteArray {
    val dx = (rect.width * insetRatio).toInt()
    val dy = (rect.height * insetRatio).toInt()
    return resampleRgb(
        image = image,
        left = rect.left + dx,
        top = rect.top + dy,
        width = (rect.width - 2 * dx).coerceAtLeast(1),
        height = (rect.height - 2 * dy).coerceAtLeast(1),
    )
}

/** 整张图标（或任意矩形）缩放为 20×34 RGB 字节 */
fun resampleRgb(
    image: PixelImage,
    left: Int,
    top: Int,
    width: Int,
    height: Int,
): ByteArray {
    val x0 = left.coerceIn(0, (image.width - 1).coerceAtLeast(0))
    val y0 = top.coerceIn(0, (image.height - 1).coerceAtLeast(0))
    val w = width.coerceAtLeast(1)
    val h = height.coerceAtLeast(1)
    val out = ByteArray(FEATURE_CHANNELS)

    // 水平权重：Pillow BILINEAR 降采样等价于支持半径 = scale 的三角滤波
    val scaleX = w.toDouble() / FEATURE_WIDTH
    val supportX = max(1.0, scaleX)
    val colStart = IntArray(FEATURE_WIDTH)
    val colWeights = Array(FEATURE_WIDTH) { FloatArray(0) }
    for (ox in 0 until FEATURE_WIDTH) {
        val center = (ox + 0.5) * scaleX
        val from = floor(center - supportX).toInt().coerceAtLeast(0)
        val to = ceil(center + supportX).toInt().coerceAtMost(w)
        val weights = FloatArray((to - from).coerceAtLeast(0))
        var sum = 0.0
        for (sx in from until to) {
            val d = abs((sx + 0.5 - center) / supportX)
            val wgt = (1.0 - d).coerceAtLeast(0.0)
            weights[sx - from] = wgt.toFloat()
            sum += wgt
        }
        if (sum <= 0.0) {
            // 极端情况（区域只有 1px 宽）退化为最近邻
            val nearest = center.toInt().coerceIn(0, w - 1)
            colStart[ox] = nearest
            colWeights[ox] = floatArrayOf(1f)
        } else {
            colStart[ox] = from
            val inv = (1.0 / sum).toFloat()
            for (i in weights.indices) weights[i] *= inv
            colWeights[ox] = weights
        }
    }

    // 中间结果：h 行 × 20 列 × 3 通道
    val mid = FloatArray(h * FEATURE_WIDTH * 3)
    for (sy in 0 until h) {
        val py = (y0 + sy).coerceAtMost(image.height - 1)
        for (ox in 0 until FEATURE_WIDTH) {
            val start = colStart[ox]
            val weights = colWeights[ox]
            var r = 0f
            var g = 0f
            var b = 0f
            for (i in weights.indices) {
                val px = (x0 + start + i).coerceAtMost(image.width - 1)
                val argb = image.pixels[py * image.width + px]
                val a = weights[i]
                r += ((argb shr 16) and 0xFF) * a
                g += ((argb shr 8) and 0xFF) * a
                b += (argb and 0xFF) * a
            }
            val base = (sy * FEATURE_WIDTH + ox) * 3
            mid[base] = r
            mid[base + 1] = g
            mid[base + 2] = b
        }
    }

    // 垂直权重并累加到最终 20×34
    val scaleY = h.toDouble() / FEATURE_HEIGHT
    val supportY = max(1.0, scaleY)
    for (oy in 0 until FEATURE_HEIGHT) {
        val center = (oy + 0.5) * scaleY
        val from = floor(center - supportY).toInt().coerceAtLeast(0)
        val to = ceil(center + supportY).toInt().coerceAtMost(h)
        var sum = 0.0
        val count = (to - from).coerceAtLeast(0)
        val weights = FloatArray(count)
        if (count == 0) {
            val nearest = center.toInt().coerceIn(0, h - 1)
            val outBase = oy * FEATURE_WIDTH * 3
            val srcBase = nearest * FEATURE_WIDTH * 3
            for (i in 0 until FEATURE_WIDTH * 3) {
                val v = mid[srcBase + i].toInt().coerceIn(0, 255)
                out[outBase + i] = v.toByte()
            }
            continue
        }
        for (sy in from until to) {
            val d = abs((sy + 0.5 - center) / supportY)
            val wgt = (1.0 - d).coerceAtLeast(0.0)
            weights[sy - from] = wgt.toFloat()
            sum += wgt
        }
        if (sum <= 0.0) {
            val nearest = center.toInt().coerceIn(0, h - 1)
            val outBase = oy * FEATURE_WIDTH * 3
            val srcBase = nearest * FEATURE_WIDTH * 3
            for (i in 0 until FEATURE_WIDTH * 3) {
                out[outBase + i] = mid[srcBase + i].toInt().coerceIn(0, 255).toByte()
            }
            continue
        }
        val inv = (1.0 / sum).toFloat()
        for (i in weights.indices) weights[i] *= inv
        val outBase = oy * FEATURE_WIDTH * 3
        for (i in 0 until FEATURE_WIDTH * 3) {
            var acc = 0f
            for (sy in from until to) {
                acc += mid[sy * FEATURE_WIDTH * 3 + i] * weights[sy - from]
            }
            out[outBase + i] = acc.toInt().coerceIn(0, 255).toByte()
        }
    }
    return out
}

/**
 * 整向量零均值 / 单位方差归一化：消除整体亮度 / 曝光差异（MVP 实测亮度 ×0.7～×1.3 稳定）。
 * 返回 2040 维 float 向量。
 */
fun normalizeFeature(rgb: ByteArray): FloatArray {
    val n = rgb.size
    var sum = 0.0
    for (i in 0 until n) sum += (rgb[i].toInt() and 0xFF)
    val mean = sum / n
    var varSum = 0.0
    for (i in 0 until n) {
        val d = (rgb[i].toInt() and 0xFF) - mean
        varSum += d * d
    }
    val std = sqrt(varSum / n).coerceAtLeast(1e-3)
    return FloatArray(n) { i -> (((rgb[i].toInt() and 0xFF) - mean) / std).toFloat() }
}

/** 平均绝对误差（归一化特征下典型：同卡 0.15～0.45，异卡明显更大） */
fun featureL1Distance(a: FloatArray, b: FloatArray): Float {
    var sum = 0f
    for (i in a.indices) {
        val d = a[i] - b[i]
        sum += if (d >= 0f) d else -d
    }
    return sum / a.size
}

/** 原始 RGB 字节的通道标准差：用于判断 GIGI 导出图里的虚线占位空槽（近乎纯色） */
fun rgbStandardDeviation(rgb: ByteArray): Float {
    var sum = 0.0
    for (b in rgb) sum += (b.toInt() and 0xFF)
    val mean = sum / rgb.size
    var varSum = 0.0
    for (b in rgb) {
        val d = (b.toInt() and 0xFF) - mean
        varSum += d * d
    }
    return sqrt(varSum / rgb.size).toFloat()
}