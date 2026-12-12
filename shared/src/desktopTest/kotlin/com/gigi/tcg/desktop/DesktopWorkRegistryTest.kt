// P2-7：活跃任务登记簿 + 关窗编排。并发 begin/close、超时、取消回调、确认分支全都要有断言，
// 否则「关窗不丢正在写的导出/下载」只是句口号。
package com.gigi.tcg.desktop

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopWorkRegistryTest {

    @Test
    fun `begin and close update active set`() {
        val registry = DesktopWorkRegistry()
        assertTrue(registry.activeLabels().isEmpty())

        val task = registry.begin("导出统计长图")
        assertEquals(listOf("导出统计长图"), registry.activeLabels())
        assertEquals(1, registry.activeCount())

        task.close()
        assertTrue("close 后必须立刻干净", registry.activeLabels().isEmpty())
    }

    @Test
    fun `close is idempotent`() {
        val registry = DesktopWorkRegistry()
        val task = registry.begin("更新包下载")
        task.close()
        task.close()
        assertEquals(0, registry.activeCount())
    }

    @Test
    fun `awaitIdle returns false on timeout and true once closed`() {
        val registry = DesktopWorkRegistry()
        val task = registry.begin("导出卡组图")
        assertFalse("任务未结束必须超时返回 false", registry.awaitIdle(50))

        val closer = Thread {
            Thread.sleep(60)
            task.close()
        }
        closer.start()
        assertTrue("关掉后 await 应立即返回 true", registry.awaitIdle(2_000))
        closer.join()
    }

    @Test
    fun `awaitIdle true when nothing active`() {
        assertTrue(DesktopWorkRegistry().awaitIdle(0))
    }

    @Test
    fun `cancelAll invokes every cancel callback`() {
        val registry = DesktopWorkRegistry()
        val count = AtomicInteger(0)
        val a = registry.begin("导出 A") { count.incrementAndGet() }
        registry.begin("下载 B") { count.incrementAndGet() }

        registry.cancelAll()
        assertEquals("两个任务都要收到取消", 2, count.get())
        // 取消 ≠ 结束：句柄仍由任务自己 close
        assertEquals(2, registry.activeCount())

        a.close()
        assertEquals(listOf("下载 B"), registry.activeLabels())
    }

    @Test
    fun `cancelAll swallows throwing callbacks and keeps going`() {
        val registry = DesktopWorkRegistry()
        val hit = AtomicInteger(0)
        registry.begin("坏的") { throw IllegalStateException("boom") }
        registry.begin("好的") { hit.incrementAndGet() }

        registry.cancelAll()
        assertEquals("一个回调抛异常不能挡住其它取消", 1, hit.get())
    }

    @Test
    fun `concurrent begin and close leave registry empty`() {
        val registry = DesktopWorkRegistry()
        val started = CountDownLatch(1)
        val workers = (1..8).map { index ->
            Thread {
                started.await()
                repeat(200) {
                    registry.begin("任务$index").use { }
                }
            }
        }
        workers.forEach { it.start() }
        started.countDown()
        workers.forEach { it.join(10_000) }

        assertEquals("并发加减必须回到空集", 0, registry.activeCount())
        assertTrue(registry.awaitIdle(0))
    }

    @Test
    fun `awaitIdle wakes up on concurrent close`() {
        val registry = DesktopWorkRegistry()
        val task = registry.begin("下载")
        val done = CountDownLatch(1)
        Thread {
            val idle = registry.awaitIdle(5_000)
            if (idle) done.countDown()
        }.start()
        Thread.sleep(80)
        task.close()
        assertTrue("close 必须唤醒等待者", done.await(2, TimeUnit.SECONDS))
    }
}

class CloseGuardTest {

    @Test
    fun `shouldConfirmClose only when work is active`() {
        assertFalse(shouldConfirmClose(0))
        assertTrue(shouldConfirmClose(1))
        assertTrue(shouldConfirmClose(7))
    }

    @Test
    fun `no active work exits without asking`() {
        val registry = DesktopWorkRegistry()
        var asked = false
        var approved = false
        val ok = confirmAndDrainClose(
            registry = registry,
            confirm = { asked = true; true },
            onApproved = { approved = true },
        )
        assertTrue("没有任务就该直接退", ok)
        assertFalse("没有任务不该弹确认框", asked)
        assertTrue("通过后仍要走 onApproved（禁用窗口）", approved)
    }

    @Test
    fun `user says no keeps window and work`() {
        val registry = DesktopWorkRegistry()
        val task = registry.begin("导出统计长图")
        val ok = confirmAndDrainClose(registry = registry, confirm = { labels ->
            assertEquals(listOf("导出统计长图"), labels)
            false
        })
        assertFalse("用户选 No 不能关窗", ok)
        assertEquals("任务不能被取消", 1, registry.activeCount())
        task.close()
    }

    @Test
    fun `user says yes cancels and waits for idle`() {
        val registry = DesktopWorkRegistry()
        val cancelled = AtomicInteger(0)
        var taskRef: AutoCloseable? = null
        // 模拟下载器：cancel 回调让协程结束（40ms 后登记 close），这样 awaitIdle 才等得到
        val task = registry.begin("更新包下载") {
            cancelled.incrementAndGet()
            Thread {
                Thread.sleep(40)
                taskRef?.close()
            }.apply { isDaemon = true }.start()
        }
        taskRef = task
        val events = mutableListOf<String>()

        val ok = confirmAndDrainClose(
            registry = registry,
            confirm = { events += "confirm"; true },
            onApproved = { events += "disabled" },
            timeoutMs = 2_000,
            log = { events += "log:$it" },
        )

        assertTrue(ok)
        assertEquals("确认 → 禁用 → 取消 → 等 idle", listOf("confirm", "disabled"), events.take(2))
        assertEquals("cancel 回调必须被执行", 1, cancelled.get())
        assertTrue("正常结束不该出现超时日志，实际=$events", events.none { it.startsWith("log:drain timeout") })
        assertTrue(registry.awaitIdle(0))
    }

    @Test
    fun `drain timeout logs but still allows exit`() {
        val registry = DesktopWorkRegistry()
        registry.begin("永不结束的导出") // 无 cancel：模拟不可取消的原子写
        val logs = mutableListOf<String>()
        val ok = confirmAndDrainClose(
            registry = registry,
            confirm = { true },
            timeoutMs = 50,
            log = { logs += it },
        )
        assertTrue("超时也要允许退出（否则用户关不掉窗口）", ok)
        assertTrue("必须留下超时日志", logs.any { it.startsWith("drain timeout") })
    }
}
