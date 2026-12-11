// 统一日志门面（P0-C1）：shared 里所有平台无关代码只调 GigiLog，不直连 android.util.Log / System.out。
// 默认 sink = 控制台（DEBUG/INFO/WARN → stdout，ERROR → stderr）；桌面壳启动时换成文件 sink（见 installDesktopPlatform）。

package com.gigi.tcg.platform

object GigiLog {

    enum class Level { DEBUG, INFO, WARN, ERROR }

    /** 自定义落点：level / tag / message / 可空异常 */
    private val defaultSink: (Level, String, String, Throwable?) -> Unit = { level, tag, message, throwable ->
        val line = "${level.name} [$tag] $message" + (throwable?.let { " | ${it::class.simpleName}: ${it.message}" } ?: "")
        if (level == Level.ERROR) System.err.println(line) else println(line)
    }

    @Volatile
    private var sink: ((Level, String, String, Throwable?) -> Unit)? = null

    /** 安装自定义 sink；传 null 回到默认控制台 */
    fun install(sink: ((Level, String, String, Throwable?) -> Unit)?) {
        this.sink = sink
    }

    fun d(tag: String, message: String, throwable: Throwable? = null) = log(Level.DEBUG, tag, message, throwable)

    fun i(tag: String, message: String, throwable: Throwable? = null) = log(Level.INFO, tag, message, throwable)

    fun w(tag: String, message: String, throwable: Throwable? = null) = log(Level.WARN, tag, message, throwable)

    fun e(tag: String, message: String, throwable: Throwable? = null) = log(Level.ERROR, tag, message, throwable)

    /**
     * 日志永不影响业务：sink 抛错（磁盘满/权限）就地吞掉。
     * ⚠️ 吞掉后不再回落到控制台 —— 重复输出会把 Windows 控制台变成瓶颈。
     */
    private fun log(level: Level, tag: String, message: String, throwable: Throwable?) {
        runCatching { (sink ?: defaultSink)(level, tag, message, throwable) }
    }
}
