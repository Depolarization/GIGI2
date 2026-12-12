// P2-7：正在写盘/下载的「活跃任务」登记簿，供关窗流程判断能不能直接退。
//
// 语义：
//   - begin(label, cancel) 返回 AutoCloseable，normal/异常退出都必须 close（协程里 use{}）；
//   - activeLabels() 给确认框用（告诉用户正在干什么）；
//   - cancelAll() 只在用户确认退出后调用：逐个执行登记的 cancel（下载 Job.cancel()）；
//   - awaitIdle(timeoutMs) 等待全部关闭；超时返回 false，调用方记日志后照样退出。
package com.gigi.tcg.desktop

import com.gigi.tcg.platform.GigiLog
import java.util.concurrent.atomic.AtomicLong

class DesktopWorkRegistry {
    private val lock = Object()
    private val tasks = LinkedHashMap<Long, Task>()
    private val seq = AtomicLong(0)

    private inner class Task(val label: String, val cancel: (() -> Unit)?) : AutoCloseable {
        val id: Long = seq.incrementAndGet()
        @Volatile
        private var closed = false

        override fun close() {
            if (closed) return
            closed = true
            synchronized(lock) {
                tasks.remove(id)
                lock.notifyAll()
            }
        }
    }

    fun begin(label: String, cancel: (() -> Unit)? = null): AutoCloseable {
        val task = Task(label, cancel)
        synchronized(lock) {
            tasks[task.id] = task
            lock.notifyAll()
        }
        return task
    }

    fun activeLabels(): List<String> = synchronized(lock) { tasks.values.map { it.label } }

    fun activeCount(): Int = synchronized(lock) { tasks.size }

    /** true = 已全部结束；false = 超时仍有任务 */
    fun awaitIdle(timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs.coerceAtLeast(0)
        synchronized(lock) {
            while (tasks.isNotEmpty()) {
                val left = deadline - System.currentTimeMillis()
                if (left <= 0) return false
                lock.wait(left)
            }
            return true
        }
    }

    /** 用户确认退出后调用：把能取消的都取消（取消回调本身不该抛，抛了也只记不阻断） */
    fun cancelAll() {
        val snapshot = synchronized(lock) { tasks.values.toList() }
        snapshot.forEach { task ->
            runCatching { task.cancel?.invoke() }
                .onFailure { GigiLog.w(TAG, "cancel '${task.label}' failed: ${it.message}") }
        }
    }

    private companion object {
        const val TAG = "workRegistry"
    }
}

/** 进程级唯一登记簿：导出器/下载器写、关窗流程读 */
val DesktopWork = DesktopWorkRegistry()

/** 有活跃任务就必须让用户确认 —— 纯函数，直接单测 */
fun shouldConfirmClose(activeCount: Int): Boolean = activeCount > 0

/**
 * 关窗编排（与 UI 解耦，方便单测）：
 * @param confirm 收到活跃任务清单，返回 true = 用户同意退出
 * @return true = 可以退出（此时已 cancelAll + 等 idle，超时也会返回 true 并写日志）
 */
fun confirmAndDrainClose(
    registry: DesktopWorkRegistry,
    confirm: (List<String>) -> Boolean,
    timeoutMs: Long = CLOSE_DRAIN_TIMEOUT_MS,
    /** 用户点头之后、开始取消之前（壳里用来先禁用窗口） */
    onApproved: () -> Unit = {},
    log: (String) -> Unit = { GigiLog.i("closeGuard", it) },
): Boolean {
    val active = registry.activeLabels()
    if (shouldConfirmClose(active.size) && !confirm(active)) {
        log("close cancelled by user, active=$active")
        return false
    }
    onApproved()
    registry.cancelAll()
    if (active.isNotEmpty()) {
        val idle = registry.awaitIdle(timeoutMs)
        if (!idle) {
            log("drain timeout ${timeoutMs}ms, still active=${registry.activeLabels()}")
        }
    }
    return true
}

const val CLOSE_DRAIN_TIMEOUT_MS = 3_000L
