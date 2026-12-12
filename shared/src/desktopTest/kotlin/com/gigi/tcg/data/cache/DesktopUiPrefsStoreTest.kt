// P1-5：桌面 UiPrefs 落盘的行为验证（真文件系统，临时目录 build/tmp/p1-5/prefs）。
//
// 覆盖用户点名的三条：写入→新实例读回（=重启后仍保留）、损坏文件→空、并发 put 不丢。

package com.gigi.tcg.data.cache

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopUiPrefsStoreTest {

    private val dir: Path = Paths.get("build", "tmp", "p1-5", "ui-prefs")

    @AfterTest
    fun clean() {
        val root = Paths.get("build", "tmp", "p1-5")
        if (!Files.exists(root)) return
        Files.walk(root).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { runCatching { Files.deleteIfExists(it) } }
        }
    }

    @Test
    fun writesThenNewInstanceReadsBack() {
        val key = "action_card_layout"
        DesktopUiPrefsStore(dir).put(key, "vertical")

        // 新实例 = 模拟重启：值必须从磁盘读回
        val reopened = DesktopUiPrefsStore(dir)
        assertEquals("vertical", reopened.get(key))
        assertEquals(mapOf(key to "vertical"), reopened.snapshot())
        assertTrue(Files.isRegularFile(dir.resolve(DesktopUiPrefsStore.FILE_NAME)))
        assertTrue(reopened.filePath().endsWith("ui_prefs.properties"))
    }

    @Test
    fun missingFileGivesNullNotThrow() {
        assertNull(DesktopUiPrefsStore(dir).get("action_card_layout"))
    }

    @Test
    fun corruptFileFallsBackToEmpty() {
        Files.createDirectories(dir)
        // 非法 \u 转义：Properties.load 会直接抛 IllegalArgumentException
        Files.write(
            dir.resolve(DesktopUiPrefsStore.FILE_NAME),
            "action_card_layout=\\uZZZZbroken\n".toByteArray(StandardCharsets.UTF_8),
        )
        val store = DesktopUiPrefsStore(dir)
        assertNull(store.get("action_card_layout"))
        assertEquals(emptyMap(), store.snapshot())

        // 损坏后仍可正常写入并读回（坏文件不锁死后续写入）
        store.put("action_card_layout", "horizontal")
        assertEquals("horizontal", DesktopUiPrefsStore(dir).get("action_card_layout"))
    }

    @Test
    fun concurrentPutsDoNotLoseEntries() {
        val store = DesktopUiPrefsStore(dir)
        val threads = 8
        val perThread = 25
        val pool = Executors.newFixedThreadPool(threads)
        val start = CountDownLatch(1)
        val done = CountDownLatch(threads)
        repeat(threads) { t ->
            pool.execute {
                start.await()
                repeat(perThread) { i -> store.put("k${t}_$i", "v$i") }
                done.countDown()
            }
        }
        start.countDown()
        assertTrue(done.await(60, TimeUnit.SECONDS), "并发写入超时")
        pool.shutdown()

        val expected = threads * perThread
        assertEquals(expected, store.snapshot().size)
        // 落盘也必须完整：新实例读回同样多
        assertEquals(expected, DesktopUiPrefsStore(dir).snapshot().size)
        assertEquals("v24", store.get("k7_24"))
    }
}
