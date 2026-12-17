// 卡组图版式检测（V1）：
// 1) GIGI 750 定宽导出图：直接用共享的 computeDeckCardGrid 槽位；
// 2) 外部样式（官方 6×5 / 米游社 5×6 等）：背景色众数估计 + 前景掩码 + 行列投影检出卡框。
// 纯 Kotlin，只读 PixelImage。

package com.gigi.tcg.domain.deck.image

import com.gigi.tcg.ui.export.DECK_DESIGN_CANVAS_WIDTH_PX
import com.gigi.tcg.ui.export.computeDeckCardGrid
import kotlin.math.abs
import kotlin.math.max

/** 检测出的版式（含槽位像素矩形） */
data class DetectedLayout(
    val kind: DeckLayoutKind,
    val roleSlots: List<ImageRect>,
    val actionSlots: List<ImageRect>,
)

private const val GIGI_ASPECT_HEIGHT_OVER_WIDTH = 1336f / DECK_DESIGN_CANVAS_WIDTH_PX
private const val GIGI_ASPECT_TOLERANCE = 0.045f
private const val EXTERNAL_BG_COLOR_DISTANCE = 36
private const val EXTERNAL_MIN_COL_BG_FRACTION = 0.12f
private const val EXTERNAL_ROW_FG_THRESHOLD = 0.22f
private const val EXTERNAL_COL_FG_THRESHOLD = 0.35f
private const val EXTERNAL_MIN_BAND_HEIGHT_FRACTION = 0.04f
private const val EXTERNAL_MIN_COL_WIDTH_FRACTION = 0.04f

/** 图片宽高比是否接近 GIGI 满编导出图（750×1336） */
fun looksLikeGigiDeckImage(image: PixelImage): Boolean {
    if (image.width < 200 || image.height < 200) return false
    val ratio = image.height.toFloat() / image.width
    return abs(ratio - GIGI_ASPECT_HEIGHT_OVER_WIDTH) <= GIGI_ASPECT_TOLERANCE
}

/** GIGI 固定版式槽位（按图片实际宽度等比映射；宽 750 时与导出图逐像素一致） */
fun gigiFixedLayout(image: PixelImage): DetectedLayout {
    val grid = computeDeckCardGrid(canvasWidthPx = image.width)
    fun List<com.gigi.tcg.ui.export.DeckCardSlot>.toRects(): List<ImageRect> =
        map { ImageRect(it.xPx, it.yPx, it.xPx + it.widthPx, it.yPx + it.heightPx) }
    return DetectedLayout(
        kind = DeckLayoutKind.GigiFixed,
        roleSlots = grid.roleSlots.toRects(),
        actionSlots = grid.actionSlots.toRects(),
    )
}

/**
 * 外部样式版式检测：背景色众数 → 前景掩码 → 找内容区（列背景占比）→ 行带 → 每行卡列。
 * 返回 null 表示没检出「3 角色 + 若干行（每行 4~8 列）行动牌」的结构。
 */
fun detectExternalLayout(image: PixelImage): DetectedLayout? {
    if (image.width < 200 || image.height < 300) return null
    // 降采样到宽约 360，检测更快也更抗噪
    val scale = max(1, image.width / 360)
    val dsW = image.width / scale
    val dsH = image.height / scale
    if (dsW < 80 || dsH < 100) return null
    val ds = IntArray(dsW * dsH)
    val half = scale / 2
    for (y in 0 until dsH) {
        val sy = (y * scale + half).coerceAtMost(image.height - 1)
        for (x in 0 until dsW) {
            val sx = (x * scale + half).coerceAtMost(image.width - 1)
            ds[y * dsW + x] = image.pixels[sy * image.width + sx]
        }
    }

    // 1) 背景色：4bit/通道量化众数桶，再取桶内均值
    val buckets = IntArray(4096)
    for (y in 0 until dsH step 2) {
        val row = y * dsW
        for (x in 0 until dsW step 2) {
            val p = ds[row + x]
            buckets[quantBucket(p)]++
        }
    }
    var bestKey = 0
    var bestCount = -1
    for (i in buckets.indices) {
        if (buckets[i] > bestCount) {
            bestCount = buckets[i]
            bestKey = i
        }
    }
    var sr = 0L
    var sg = 0L
    var sb = 0L
    var sn = 0L
    for (y in 0 until dsH step 2) {
        val row = y * dsW
        for (x in 0 until dsW step 2) {
            val p = ds[row + x]
            if (quantBucket(p) == bestKey) {
                sr += (p shr 16) and 0xFF
                sg += (p shr 8) and 0xFF
                sb += p and 0xFF
                sn++
            }
        }
    }
    if (sn <= 0L) return null
    val bgR = (sr / sn).toInt()
    val bgG = (sg / sn).toInt()
    val bgB = (sb / sn).toInt()

    fun isFg(p: Int): Boolean {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        return max(abs(r - bgR), max(abs(g - bgG), abs(b - bgB))) > EXTERNAL_BG_COLOR_DISTANCE
    }

    // 2) 内容区 x 范围：按列统计「背景像素占比」，取最长连续区块（允许 2px 小洞）
    val colBgCount = IntArray(dsW)
    for (x in 0 until dsW) {
        var c = 0
        for (y in 0 until dsH) {
            if (!isFg(ds[y * dsW + x])) c++
        }
        colBgCount[x] = c
    }
    var contentX0 = 0
    var contentX1 = dsW - 1
    var bestRunLen = 0
    var runStart = -1
    var lastGood = -1
    fun closeRun(endExclusive: Int) {
        if (runStart >= 0 && lastGood >= runStart) {
            val len = lastGood - runStart + 1
            if (len > bestRunLen) {
                bestRunLen = len
                contentX0 = runStart
                contentX1 = lastGood
            }
        }
        runStart = -1
        lastGood = -1
    }
    for (x in 0 until dsW) {
        if (colBgCount[x].toFloat() / dsH > EXTERNAL_MIN_COL_BG_FRACTION) {
            if (runStart < 0) runStart = x
            lastGood = x
        } else if (runStart >= 0 && x - lastGood > 2) {
            closeRun(x)
        }
    }
    closeRun(dsW)
    if (contentX1 - contentX0 + 1 < dsW * 0.35f) {
        contentX0 = 0
        contentX1 = dsW - 1
    }

    // 3) 行带：内容区内前景占比 > 22%，过滤过矮的带
    val contentW = (contentX1 - contentX0 + 1).coerceAtLeast(1)
    val rowFg = FloatArray(dsH)
    for (y in 0 until dsH) {
        var c = 0
        val row = y * dsW
        for (x in contentX0..contentX1) {
            if (isFg(ds[row + x])) c++
        }
        rowFg[y] = c.toFloat() / contentW
    }
    val rawBands = ArrayList<IntArray>() // [start, endInclusive]
    var inBand = false
    var bandStart = 0
    for (y in 0 until dsH) {
        val on = rowFg[y] > EXTERNAL_ROW_FG_THRESHOLD
        if (on && !inBand) {
            bandStart = y
            inBand = true
        } else if (!on && inBand) {
            rawBands += intArrayOf(bandStart, y - 1)
            inBand = false
        }
    }
    if (inBand) rawBands += intArrayOf(bandStart, dsH - 1)
    val minBandH = max(2, (dsH * EXTERNAL_MIN_BAND_HEIGHT_FRACTION).toInt())

    class Band(val top: Int, val bottom: Int, val cols: List<IntArray>) {
        val height: Int get() = bottom - top + 1
    }

    val bands = ArrayList<Band>()
    val minColW = max(2, (dsW * EXTERNAL_MIN_COL_WIDTH_FRACTION).toInt())
    for (b in rawBands) {
        val top = b[0]
        val bottom = b[1]
        val bh = bottom - top + 1
        if (bh < minBandH) continue
        val cols = ArrayList<IntArray>()
        var inCol = false
        var colStart = 0
        for (x in contentX0..contentX1 + 1) {
            val on = if (x <= contentX1) {
                var c = 0
                for (y in top..bottom) {
                    if (isFg(ds[y * dsW + x])) c++
                }
                c.toFloat() / bh > EXTERNAL_COL_FG_THRESHOLD
            } else {
                false
            }
            if (on && !inCol) {
                colStart = x
                inCol = true
            } else if (!on && inCol) {
                val cw = x - colStart
                if (cw >= minColW) cols += intArrayOf(colStart, x - 1)
                inCol = false
            }
        }
        if (cols.size in 2..8) {
            bands += Band(top, bottom, cols)
        }
    }
    if (bands.size < 2) return null

    // 4) 角色行 = 最高的带；行动牌行 = 其余列数 4~8 且列数一致的规则行
    val roleBand = bands.maxByOrNull { it.height } ?: return null
    if (roleBand.cols.size != 3) return null
    val actionBands = bands
        .filter { it !== roleBand && it.cols.size in 4..8 }
        .groupBy { it.cols.size }
        .maxByOrNull { it.value.size }
        ?.value
        ?.sortedBy { it.top }
        ?: return null
    if (actionBands.size !in 4..8) return null

    fun toRect(sx0: Int, sy0: Int, sx1: Int, sy1: Int): ImageRect {
        // 检出框会比卡框略紧（抗锯齿边缘偏低），四周外扩 1 个降采样像素后再内缩裁切
        val l = ((sx0 - 1).coerceAtLeast(0)) * scale
        val t = ((sy0 - 1).coerceAtLeast(0)) * scale
        val r = ((sx1 + 2).coerceAtMost(dsW)) * scale
        val btm = ((sy1 + 2).coerceAtMost(dsH)) * scale
        return ImageRect(
            left = l.coerceIn(0, image.width - 1),
            top = t.coerceIn(0, image.height - 1),
            right = r.coerceIn(1, image.width),
            bottom = btm.coerceIn(1, image.height),
        )
    }

    val roleSlots = roleBand.cols
        .sortedBy { it[0] }
        .take(3)
        .map { toRect(it[0], roleBand.top, it[1], roleBand.bottom) }
    val actionSlots = ArrayList<ImageRect>()
    for (row in actionBands) {
        for (col in row.cols.sortedBy { it[0] }) {
            actionSlots += toRect(col[0], row.top, col[1], row.bottom)
        }
    }
    if (actionSlots.size < 20) return null
    return DetectedLayout(
        kind = DeckLayoutKind.ExternalGrid,
        roleSlots = roleSlots,
        actionSlots = actionSlots.take(30),
    )
}

/** 4bit/通道量化桶（0..4095） */
private fun quantBucket(argb: Int): Int {
    val r = (argb shr 16) and 0xF0
    val g = (argb shr 8) and 0xF0
    val b = argb and 0xF0
    return (r shl 4) or g or (b shr 4)
}