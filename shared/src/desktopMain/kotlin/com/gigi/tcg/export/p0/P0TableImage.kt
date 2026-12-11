// P0-E：Skia 长图最小验证（风险②「中文字体在 Skia 上的度量与 Android 是否一致」）。
//
// 目的不是做导出图（P2 才做），而是先回答四个问题：
//   ① Skia 能不能在本机画出中文（不缺字、不是方框）；
//   ② 能不能落成 PNG 交给用户；
//   ③ 度量是否可量化（measureTextWidth / ascent / descent 有稳定数值）；
//   ④ 显式指定「Microsoft YaHei」是否生效（familyName 会如实回报）。
//
// 版式口径对齐 Android 导出图（DeckExportImage：左右边距、标题/日期/表头/行高/页脚），
// 但只画一张三行的小表 —— 够量出度量即可。

package com.gigi.tcg.export.p0

import java.nio.file.Files
import java.nio.file.Path
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import org.jetbrains.skia.Typeface

/** 一次渲染的量化结果（测试与探针都读它） */
data class P0RenderReport(
    val width: Int,
    val height: Int,
    val fontFamily: String,
    val measureNaxida: Float,
    val measureNumber: Float,
    val ascent: Float,
    val descent: Float,
    val path: String,
)

object P0TableImage {

    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val INK = 0xFF202020.toInt()
    private const val MUTED = 0xFF8A8A8A.toInt()
    private const val HEADER_BG = 0xFF2B2B2B.toInt()
    private const val ZEBRA = 0xFFF7F7F7.toInt()
    private const val ON_DARK = 0xFFFFFFFF.toInt()

    private const val MARGIN = 40f
    private val COLUMN_WEIGHTS = floatArrayOf(0.45f, 0.25f, 0.30f)

    /** 优先雅黑（Windows 默认中文 UI 字体）；拿不到就回落到 Skia 默认字体，并在报告里如实写明 */
    private const val PREFERRED_FAMILY = "Microsoft YaHei"

    private val ROWS = listOf(
        Triple("纳西妲", "82", "64.8%"),
        Triple("芙宁娜", "57", "61.2%"),
        Triple("那维莱特", "44", "58.9%"),
    )

    fun renderPng(output: Path, width: Int = 1080): P0RenderReport {
        require(width >= 480) { "画布宽度过小：$width" }

        val titleH = 48f
        val dateH = 32f
        val headerH = 56f
        val rowH = 64f
        val footerH = 56f
        val gap = 12f
        val height = (
            MARGIN + titleH + gap + dateH + gap + headerH + rowH * ROWS.size + gap + footerH + MARGIN
            ).toInt()

        val surface = Surface.makeRasterN32Premul(width, height)
        val canvas = surface.canvas
        canvas.clear(WHITE)

        val typeface = pickTypeface()
        val fontTitle = Font(typeface, 32f)
        val fontDate = Font(typeface, 20f)
        val fontHeader = Font(typeface, 28f)
        val fontCell = Font(typeface, 28f)
        val fontFooter = Font(typeface, 18f)

        val paint = Paint().apply { isAntiAlias = true }

        val usable = width - MARGIN * 2
        val columnX = FloatArray(COLUMN_WEIGHTS.size)
        val columnW = FloatArray(COLUMN_WEIGHTS.size)
        run {
            var x = MARGIN
            COLUMN_WEIGHTS.forEachIndexed { index, weight ->
                columnX[index] = x
                columnW[index] = usable * weight
                x += columnW[index]
            }
        }

        var y = MARGIN

        paint.color = INK
        canvas.drawString("GIGI · P0 导出渲染验证", MARGIN, baseline(y, titleH, fontTitle), fontTitle, paint)
        y += titleH + gap

        paint.color = MUTED
        canvas.drawString("2026-12-11", MARGIN, baseline(y, dateH, fontDate), fontDate, paint)
        y += dateH + gap

        // 表头：深色底白字
        paint.color = HEADER_BG
        canvas.drawRect(Rect.makeXYWH(MARGIN, y, usable, headerH), paint)
        paint.color = ON_DARK
        listOf("卡牌", "胜场", "胜率").forEachIndexed { index, label ->
            canvas.drawString(label, columnX[index] + 16f, baseline(y, headerH, fontHeader), fontHeader, paint)
        }
        y += headerH

        // 数据行：斑马纹 + 数字列右对齐
        ROWS.forEachIndexed { rowIndex, cells ->
            if (rowIndex % 2 == 1) {
                paint.color = ZEBRA
                canvas.drawRect(Rect.makeXYWH(MARGIN, y, usable, rowH), paint)
            }
            paint.color = INK
            cells.toList().forEachIndexed { index, text ->
                val font = fontCell
                val baseY = baseline(y, rowH, font)
                val x = if (index == 0) {
                    columnX[index] + 16f
                } else {
                    columnX[index] + columnW[index] - 16f - font.measureTextWidth(text)
                }
                canvas.drawString(text, x, baseY, font, paint)
            }
            y += rowH
        }

        y += gap
        paint.color = MUTED
        val footer = "由 GIGI 生成 · 仅供 P0 验证"
        val footerX = (width - fontFooter.measureTextWidth(footer)) / 2f
        canvas.drawString(footer, footerX, baseline(y, footerH, fontFooter), fontFooter, paint)

        val image = surface.makeImageSnapshot()
        val data = requireNotNull(image.encodeToData(EncodedImageFormat.PNG)) { "PNG 编码失败" }
        output.toAbsolutePath().parent?.let { Files.createDirectories(it) }
        Files.write(output, data.bytes)

        val metrics = fontCell.metrics
        return P0RenderReport(
            width = width,
            height = height,
            fontFamily = typeface.familyName ?: "default",
            measureNaxida = fontCell.measureTextWidth("纳西妲"),
            measureNumber = fontCell.measureTextWidth("123,456"),
            ascent = metrics.ascent,
            descent = metrics.descent,
            path = output.toAbsolutePath().toString(),
        )
    }

    /**
     * 垂直居中基线：字形盒高 = descent - ascent，基线 = 盒顶 + (行高 - 盒高)/2 - ascent。
     * （ascent 是负数，故减 ascent 等于"往下挪过字形上沿"。）
     */
    private fun baseline(top: Float, height: Float, font: Font): Float {
        val metrics = font.metrics
        val glyphHeight = metrics.descent - metrics.ascent
        return top + (height - glyphHeight) / 2f - metrics.ascent
    }

    /**
     * skiko 0.9.4.2 的 Typeface 没有 makeFromName/makeDefault（只有 FontMgr.default 上的
     * matchFamilyStyle），故此处经 FontMgr 取字形；matchFamilyStyle 返回 null = 本机无该字族。
     */
    private fun pickTypeface(): Typeface {
        val manager = FontMgr.default
        val preferred = runCatching { manager.matchFamilyStyle(PREFERRED_FAMILY, FontStyle.NORMAL) }.getOrNull()
        if (preferred?.familyName?.contains("YaHei", ignoreCase = true) == true) return preferred
        return runCatching { manager.matchFamilyStyle(null, FontStyle.NORMAL) }.getOrNull()
            ?: error("本机没有可用字体（FontMgr 取不到默认字形）")
    }

    /** 供测试复用：画布真宽（了解 1080 下可用宽度） */
    internal fun usableWidth(width: Int): Float = width - MARGIN * 2
}
