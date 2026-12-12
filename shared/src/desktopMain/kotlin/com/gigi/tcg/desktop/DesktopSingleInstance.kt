// P2-7：单实例。
//
// 协议：进程启动时 CreateMutexW("Local\\GIGI-SingleInstance")。
//   - 拿到 mutex 且 GetLastError() != ERROR_ALREADY_EXISTS ⇒ 我是唯一实例，句柄持有到进程结束；
//   - GetLastError() == ERROR_ALREADY_EXISTS ⇒ 已有实例：FindWindowW(null, "GIGI") → ShowWindow(SW_RESTORE)
//     → SetForegroundWindow，最多 20×100ms 重试（首个实例可能还在建窗）；找不到也照样退出，绝不开第二个窗；
//   - CreateMutex 失败（拿不到句柄）⇒ 当做唯一实例继续跑：单实例是体验优化，不该因为 API 异常把 App 拦住。
//
// 用 "Local\\" 前缀：只在当前登录会话隔离，符合「同一用户的第二个进程只聚焦原窗」的诉求。
package com.gigi.tcg.desktop

import com.sun.jna.Native
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinNT.HANDLE

/** mutex 句柄的最小抽象：只为让单测能注入假工厂，不依赖真 Windows。 */
interface InstanceMutex : AutoCloseable {
    val alreadyExists: Boolean
}

fun interface InstanceMutexFactory {
    /** 返回 null 表示「拿不到 mutex」，调用方按唯一实例继续 */
    fun acquire(name: String): InstanceMutex?
}

/** JNA 真实现：CreateMutexW + GetLastError */
object JnaInstanceMutexFactory : InstanceMutexFactory {
    override fun acquire(name: String): InstanceMutex? {
        val handle: HANDLE? = Kernel32.INSTANCE.CreateMutex(null, false, name)
        val error = Native.getLastError()
        if (handle == null) return null
        return object : InstanceMutex {
            override val alreadyExists: Boolean = error == ERROR_ALREADY_EXISTS
            override fun close() {
                Kernel32.INSTANCE.CloseHandle(handle)
            }
        }
    }
}

const val ERROR_ALREADY_EXISTS = 183
const val SINGLE_INSTANCE_MUTEX = "Local\\GIGI-SingleInstance"
const val GIGI_WINDOW_TITLE = "GIGI"

/** `--instance-probe` 里第二进程的退出码（首进程 0）；写进协议常量，探针脚本与单测共用 */
const val INSTANCE_PROBE_SECONDARY_EXIT_CODE = 17

/** 把一个已存在的实例拉到前台；返回是否找到窗口 */
fun focusExistingWindow(
    title: String = GIGI_WINDOW_TITLE,
    attempts: Int = 20,
    sleepMs: Long = 100,
): Boolean {
    repeat(attempts.coerceAtLeast(1)) {
        val hwnd = User32.INSTANCE.FindWindow(null, title)
        if (hwnd != null) {
            User32.INSTANCE.ShowWindow(hwnd, User32.SW_RESTORE)
            User32.INSTANCE.SetForegroundWindow(hwnd)
            return true
        }
        if (sleepMs > 0) Thread.sleep(sleepMs)
    }
    return false
}

sealed interface SingleInstanceResult {
    /** 本进程是唯一实例；[mutex] 必须持有到进程结束，退出路径再 close() */
    data class Primary(val mutex: InstanceMutex?) : SingleInstanceResult

    /** 已有实例（已尝试聚焦） */
    data class Secondary(val focused: Boolean) : SingleInstanceResult
}

class DesktopSingleInstance(
    private val factory: InstanceMutexFactory = JnaInstanceMutexFactory,
    private val focus: () -> Boolean = { focusExistingWindow() },
    private val name: String = SINGLE_INSTANCE_MUTEX,
) {
    fun acquire(): SingleInstanceResult {
        val mutex = factory.acquire(name) ?: return SingleInstanceResult.Primary(null)
        return if (mutex.alreadyExists) {
            // 不是自己持有的 mutex，立刻放开句柄，只留「聚焦原窗」这个动作
            runCatching { mutex.close() }
            SingleInstanceResult.Secondary(focused = focus())
        } else {
            SingleInstanceResult.Primary(mutex)
        }
    }
}
