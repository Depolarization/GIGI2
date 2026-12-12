// P2-1：桌面统计长图**落盘路径**的单测（临时目录，不弹真对话框）。
//
// 守三条（用户点名）：成功落盘 / 取消静默 / 写失败带原因。
// 对话框用 chooseTarget 注入替换 —— 生产实现是 awtChooseSaveTarget（AWT FileDialog），
// 但「选到哪 / 取消没选」是纯决策，能在无 GUI 的测试里完整覆盖。

package com.gigi.tcg.ui.export

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.time.LocalDateTime
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class StatsPngExporterTest {

    private val root: Path = Paths.get("build", "tmp", "p2-1", "stats-export")
    private val now = LocalDateTime.of(2026, 12, 12, 14, 50)

    @AfterTest
    fun clean() {
        if (!Files.exists(root)) return
        Files.walk(root).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { runCatching { Files.deleteIfExists(it) } }
        }
    }

    /** 12 字节假 PNG：落盘只关心字节与原子性，像素由 StatsLongImageTest 覆盖 */
    private val bytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4)

    @Test
    fun savesWhenTargetChosen() {
        Files.createDirectories(root)
        val target = root.resolve("统计_20261212_1450.png")
        val exporter = StatsPngExporter(chooseTarget = { _, _ -> target }, now = { now })

        val result = exporter.save("角色牌数据", bytes)

        val saved = assertIs<StatsSaveResult.Saved>(result)
        assertEquals(target, saved.file)
        assertTrue(Files.exists(target))
        assertTrue(bytes.contentEquals(Files.readAllBytes(target)))
        // tmp 中间文件不能残留（原子写的尾巴）
        Files.list(root).use { list -> assertTrue(list.noneMatch { it.fileName.toString().endsWith(".tmp") }) }
    }

    @Test
    fun cancelWritesNothingAndStaysSilent() {
        Files.createDirectories(root)
        var dialogOpened = 0
        val exporter = StatsPngExporter(
            chooseTarget = { _, _ ->
                dialogOpened += 1
                null // 用户在对话框里点了取消
            },
            now = { now },
        )

        val result = exporter.save("角色牌数据", bytes)

        assertEquals(StatsSaveResult.Cancelled, result)
        assertEquals(1, dialogOpened)
        Files.list(root).use { list -> assertEquals(0L, list.count()) }
    }

    @Test
    fun writeFailureSurfacesReadableReason() {
        // 目标目录的父路径是个**文件** ⇒ createDirectories/move 必然失败
        Files.createDirectories(root)
        val blocker = root.resolve("not-a-dir")
        Files.write(blocker, byteArrayOf(1))
        val target = blocker.resolve("统计_20261212_1450.png")
        val exporter = StatsPngExporter(chooseTarget = { _, _ -> target }, now = { now })

        val result = exporter.save("角色牌数据", bytes)

        val failed = assertIs<StatsSaveResult.Failed>(result)
        assertTrue(failed.message.isNotBlank())
        assertFalse(Files.exists(target))
    }

    @Test
    fun defaultFileNameMatchesUserPattern() {
        assertEquals(
            "角色牌数据_20261212_1450.png",
            StatsExportFileNames.defaultFileName("角色牌数据", now),
        )
        // 标题里的空格/斜杠等非法字符要被替换，否则 Windows 直接拒绝建文件
        assertEquals(
            "a_b_c_20261212_1450.png",
            StatsExportFileNames.defaultFileName("a/b:c", now),
        )
        assertEquals(
            "统计_20261212_1450.png",
            StatsExportFileNames.defaultFileName("   ", now),
        )
    }

    @Test
    fun saveDialogTitleIsStable() {
        assertContains(StatsPngExporter.SAVE_DIALOG_TITLE, "统计长图")
        assertContains(OPEN_FOLDER_LABEL, "打开所在文件夹")
    }

    @Test
    fun existingFileIsOverwritten() {
        // 用户选了已存在的文件名：桌面语义是替换（与系统保存对话框一致），不能产生 xxx(1).png
        Files.createDirectories(root)
        val target = root.resolve("统计_20261212_1450.png")
        Files.write(target, byteArrayOf(9, 9, 9))
        val exporter = StatsPngExporter(chooseTarget = { _, _ -> target }, now = { now })

        assertIs<StatsSaveResult.Saved>(exporter.save("角色牌数据", bytes))
        assertTrue(bytes.contentEquals(Files.readAllBytes(target)))
    }
}
