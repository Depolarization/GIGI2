// P2-2：桌面卡组图**落盘路径**单测（不走 UI，走 StatsPngExporter 的注入点）。
//
// 只测卡组这一路特有的三件事：文件名口径 `卡组_<卡组名>_yyyyMMdd_HHmm.png`、对话框标题、
// 以及保存/取消/写失败三条结局（统计长图那套断言在 StatsPngExporterTest，不重复）。
package com.gigi.tcg.ui.export

import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDateTime
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DeckPngExporterTest {

    private val now = LocalDateTime.of(2026, 12, 12, 15, 42)
    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    private fun tempDir(): Path = Files.createTempDirectory("p2-2-deck-export").also {
        it.toFile().deleteOnExit()
    }

    @Test
    fun defaultFileNameIsDeckPrefixedWithTimestamp() {
        assertEquals("卡组_甘雨迪奥娜凯亚_20261212_1542.png", deckExportDefaultFileName("甘雨迪奥娜凯亚", now))
    }

    @Test
    fun defaultFileNameSanitizesIllegalChars() {
        val name = deckExportDefaultFileName("速攻/快攻:测试?*", now)
        assertFalse(name.contains('/'))
        assertFalse(name.contains(':'))
        assertFalse(name.contains('?'))
        assertTrue(name.startsWith("卡组_"))
        assertTrue(name.endsWith("_20261212_1542.png"))
    }

    @Test
    fun blankDeckNameFallsBackToPrefix() {
        // 全非法/空白 ⇒ 不能出现「卡组__xxx」，回落成 `卡组_时间戳.png`
        assertEquals("卡组_20261212_1542.png", deckExportDefaultFileName("   ", now))
    }

    @Test
    fun saveWritesPngAndLeavesNoTmpFile() {
        val dir = tempDir()
        val target = dir.resolve("卡组_测试_20261212_1542.png")
        val exporter = StatsPngExporter(
            chooseTarget = { defaultName, _ ->
                assertEquals("卡组_甘雨迪奥娜凯亚_20261212_1542.png", defaultName)
                target
            },
            now = { now },
            dialogTitle = StatsPngExporter.DECK_SAVE_DIALOG_TITLE,
        )
        val result = exporter.save("卡组_甘雨迪奥娜凯亚", png)
        assertIs<StatsSaveResult.Saved>(result)
        assertEquals(target, result.file)
        assertTrue(target.exists())
        assertEquals(png.toList(), Files.readAllBytes(target).toList())
        assertTrue(
            dir.listDirectoryEntries().none { it.name.endsWith(".tmp") },
            "原子写的临时文件不能留在用户目录：${dir.listDirectoryEntries()}",
        )
    }

    @Test
    fun cancelWritesNothing() {
        val dir = tempDir()
        val exporter = StatsPngExporter(
            chooseTarget = { _, _ -> null },
            now = { now },
            dialogTitle = StatsPngExporter.DECK_SAVE_DIALOG_TITLE,
        )
        assertEquals(StatsSaveResult.Cancelled, exporter.save("卡组_甘雨迪奥娜凯亚", png))
        assertTrue(dir.listDirectoryEntries().isEmpty())
    }

    @Test
    fun saveFailureReportsReadableMessage() {
        val dir = tempDir()
        val blocker = dir.resolve("blocker").also { Files.writeString(it, "x") }
        val target = blocker.resolve("卡组_测试.png") // 父路径是文件 ⇒ 必然失败
        val exporter = StatsPngExporter(
            chooseTarget = { _, _ -> target },
            now = { now },
            dialogTitle = StatsPngExporter.DECK_SAVE_DIALOG_TITLE,
        )
        val result = exporter.save("卡组_甘雨迪奥娜凯亚", png)
        assertIs<StatsSaveResult.Failed>(result)
        assertTrue(result.message.isNotBlank(), "失败必须带可读原因")
    }

    @Test
    fun dialogTitleIsDeckSpecific() {
        assertEquals("保存卡组图", StatsPngExporter.DECK_SAVE_DIALOG_TITLE)
        assertTrue(StatsPngExporter.SAVE_DIALOG_TITLE != StatsPngExporter.DECK_SAVE_DIALOG_TITLE)
    }
}
