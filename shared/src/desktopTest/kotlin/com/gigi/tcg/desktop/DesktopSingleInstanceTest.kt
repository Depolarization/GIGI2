// P2-7：单实例协议。真 Windows 的 CreateMutex/FindWindow 只在 --instance-probe 里跑，
// 这里用假工厂锁死三种分支：首个实例、已有实例（聚焦后仍退出）、拿不到 mutex（按唯一实例继续）。
package com.gigi.tcg.desktop

import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopSingleInstanceTest {

    private class FakeMutex(override val alreadyExists: Boolean, val closed: AtomicBoolean) : InstanceMutex {
        override fun close() {
            closed.set(true)
        }
    }

    @Test
    fun `first process becomes primary and keeps mutex`() {
        val closed = AtomicBoolean(false)
        val mutex = FakeMutex(alreadyExists = false, closed = closed)
        var focused = false
        val result = DesktopSingleInstance(factory = { mutex }, focus = { focused = true; true }).acquire()

        assertTrue(result is SingleInstanceResult.Primary)
        assertEquals("首个实例必须持有同一个 mutex", mutex, (result as SingleInstanceResult.Primary).mutex)
        assertFalse("首个实例不该去聚焦别处的窗口", focused)
        assertFalse("首个实例不该 close 自己的 mutex", closed.get())
    }

    @Test
    fun `second process focuses existing window and reports secondary`() {
        val closed = AtomicBoolean(false)
        val result = DesktopSingleInstance(
            factory = { FakeMutex(alreadyExists = true, closed = closed) },
            focus = { true },
        ).acquire()

        assertTrue(result is SingleInstanceResult.Secondary)
        assertTrue("已有实例必须去拉前台", (result as SingleInstanceResult.Secondary).focused)
        assertTrue("别人的 mutex 句柄要立刻放开", closed.get())
    }

    @Test
    fun `second process still exits when no window found`() {
        val result = DesktopSingleInstance(
            factory = { FakeMutex(alreadyExists = true, closed = AtomicBoolean(false)) },
            focus = { false },
        ).acquire()

        assertTrue(result is SingleInstanceResult.Secondary)
        assertFalse("找不到窗口也必须退出，不能开第二窗", (result as SingleInstanceResult.Secondary).focused)
    }

    @Test
    fun `mutex acquisition failure falls back to primary`() {
        val result = DesktopSingleInstance(factory = { null }, focus = { error("不该聚焦") }).acquire()
        assertTrue("拿不到 mutex 不能把 App 拦住", result is SingleInstanceResult.Primary)
        assertNull((result as SingleInstanceResult.Primary).mutex)
    }

    @Test
    fun `mutex name and constants match the documented protocol`() {
        assertEquals("Local\\GIGI-SingleInstance", SINGLE_INSTANCE_MUTEX)
        assertEquals(183, ERROR_ALREADY_EXISTS)
        assertEquals("GIGI", GIGI_WINDOW_TITLE)
    }

    @Test
    fun `probe exit code contract`() {
        // --instance-probe 的二进程退出码：写在 Main 里，这里锁住常量语义
        assertEquals(17, INSTANCE_PROBE_SECONDARY_EXIT_CODE)
    }
}
