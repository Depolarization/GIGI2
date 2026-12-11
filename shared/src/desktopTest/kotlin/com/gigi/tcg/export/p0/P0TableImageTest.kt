// P0-E：Skia 长图渲染的最小验收（不计时断言，只验"画出来 + 度量合理"）。
// 产物落 build/p0-evidence/（构建目录，不入库），metrics.txt 用 key=value 记录度量方便探针引用。

package com.gigi.tcg.export.p0

import java.io.File
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class P0TableImageTest {

    private val outDir = Paths.get("build", "p0-evidence")
    private val png = outDir.resolve("p0-table.png")
    private val metricsFile = outDir.resolve("metrics.txt")

    @Test
    fun `1080 宽三行表能渲染成 PNG 且中文度量可量化`() {
        val report = P0TableImage.renderPng(png)

        val file = File(report.path)
        assertTrue(file.exists(), "PNG 未生成：${report.path}")
        assertTrue(file.length() > 10_000, "PNG 体积过小（疑似空白画布）：${file.length()} 字节")

        val bytes = Files.readAllBytes(png)
        val magic = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        assertTrue(bytes.copyOfRange(0, 8).contentEquals(magic), "不是 PNG")

        assertEquals(1080, report.width)
        assertTrue(report.height > 300, "画布高度异常：${report.height}")

        assertTrue(report.measureNaxida > 0f, "中文宽度测量为 0：${report.measureNaxida}")
        assertTrue(report.measureNumber > 0f, "数字宽度测量为 0：${report.measureNumber}")
        assertTrue(report.descent > 0f, "descent 应为正：${report.descent}")
        assertTrue(report.ascent < 0f, "ascent 应为负：${report.ascent}")
        assertTrue(report.fontFamily.isNotBlank(), "字体族名为空")

        val lines = listOf(
            "width=${report.width}",
            "height=${report.height}",
            "fontFamily=${report.fontFamily}",
            "measureNaxida=${report.measureNaxida}",
            "measureNumber=${report.measureNumber}",
            "ascent=${report.ascent}",
            "descent=${report.descent}",
            "pngBytes=${file.length()}",
            "pngPath=${report.path}",
        )
        Files.createDirectories(outDir)
        Files.write(metricsFile, lines)
        println("[P0-E] " + lines.joinToString(" | "))
    }
}
