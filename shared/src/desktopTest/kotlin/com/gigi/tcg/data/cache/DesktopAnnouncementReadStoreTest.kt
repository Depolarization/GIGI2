// P1-5：桌面「公告已读」落盘的行为验证（真文件系统，临时目录 build/tmp/p1-5/announce）。
//
// 覆盖：重启读回、幂等去重、上限 200 裁旧、损坏按空、空 id 忽略。

package com.gigi.tcg.data.cache

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopAnnouncementReadStoreTest {

    private val dir: Path = Paths.get("build", "tmp", "p1-5", "announce")

    @AfterTest
    fun clean() {
        val root = Paths.get("build", "tmp", "p1-5")
        if (!Files.exists(root)) return
        Files.walk(root).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { runCatching { Files.deleteIfExists(it) } }
        }
    }

    @Test
    fun markedIdSurvivesRestart() {
        DesktopAnnouncementReadStore(dir).markRead("ann-2026-12-desk")
        val reopened = DesktopAnnouncementReadStore(dir)
        assertEquals(setOf("ann-2026-12-desk"), reopened.readIds())
        assertTrue(Files.isRegularFile(dir.resolve(DesktopAnnouncementReadStore.FILE_NAME)))
    }

    @Test
    fun markReadIsIdempotent() {
        val store = DesktopAnnouncementReadStore(dir)
        store.markRead("a")
        store.markRead("a")
        store.markRead("  a  ")
        assertEquals(listOf("a"), store.orderedIds())
        assertEquals(listOf("a"), DesktopAnnouncementReadStore(dir).orderedIds())
    }

    @Test
    fun blankIdIsIgnored() {
        val store = DesktopAnnouncementReadStore(dir)
        store.markRead("")
        store.markRead("   ")
        assertTrue(store.readIds().isEmpty())
        assertFalse(Files.exists(dir.resolve(DesktopAnnouncementReadStore.FILE_NAME)))
    }

    @Test
    fun keepsNewestTwoHundredIds() {
        val store = DesktopAnnouncementReadStore(dir)
        repeat(250) { i -> store.markRead("ann-$i") }

        val ordered = store.orderedIds()
        assertEquals(DesktopAnnouncementReadStore.MAX_READ_IDS, ordered.size)
        assertEquals(200, DesktopAnnouncementReadStore.MAX_READ_IDS)
        // 留下最近 200 条：ann-50 .. ann-249，最旧的 50 条被裁掉
        assertEquals("ann-50", ordered.first())
        assertEquals("ann-249", ordered.last())
        assertFalse("ann-49" in ordered)

        // 落盘同样只有 200 行（不因重启把裁掉的又读回来）
        val lines = Files.readAllLines(dir.resolve(DesktopAnnouncementReadStore.FILE_NAME)).filter { it.isNotBlank() }
        assertEquals(200, lines.size)
        assertEquals(200, DesktopAnnouncementReadStore(dir).readIds().size)
    }

    @Test
    fun corruptOrUnreadableFileFallsBackToEmpty() {
        // 「损坏」的一个真实形态：路径被同名目录占住（写文件失败的另一种表现）
        Files.createDirectories(dir.resolve(DesktopAnnouncementReadStore.FILE_NAME))
        val store = DesktopAnnouncementReadStore(dir)
        assertTrue(store.readIds().isEmpty())

        // 空文件（截断写入的残留）同样按空
        Files.delete(dir.resolve(DesktopAnnouncementReadStore.FILE_NAME))
        Files.write(dir.resolve(DesktopAnnouncementReadStore.FILE_NAME), ByteArray(0))
        assertTrue(DesktopAnnouncementReadStore(dir).readIds().isEmpty())
    }

    @Test
    fun fileWithBlankLinesAndDuplicatesIsNormalized() {
        Files.createDirectories(dir)
        Files.write(
            dir.resolve(DesktopAnnouncementReadStore.FILE_NAME),
            "a\n\n b \r\na\n".toByteArray(),
        )
        assertEquals(listOf("a", "b"), DesktopAnnouncementReadStore(dir).orderedIds())
    }
}
