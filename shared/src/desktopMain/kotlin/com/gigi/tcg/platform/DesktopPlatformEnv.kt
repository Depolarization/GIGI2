// 桌面（Windows）平台环境实现（P0-C1）。
// 数据根沿用 Windows 习惯的 %APPDATA%\GIGI；没有 APPDATA（非 Windows/精简环境）回落到 ~/.gigi。
// 打开 URL / 文件一律走 java.awt.Desktop，任何失败只记 GigiLog.w —— 打开外链失败绝不能打断业务。

package com.gigi.tcg.platform

import com.gigi.tcg.AppConfig
import java.awt.Desktop
import java.net.URI
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardOpenOption
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class DesktopPlatformEnv : PlatformEnv {

    override val platformName: String = "windows"

    override val dataDir: Path = resolveDataDir()

    override val versionName: String = AppConfig.VERSION_NAME

    override val versionCode: Int = AppConfig.VERSION_CODE

    override fun openUrl(url: String) {
        runCatching {
            if (Desktop.isDesktopSupported()) Desktop.getDesktop().browse(URI(url))
        }.onFailure { GigiLog.w(TAG, "打开链接失败：$url", it) }
    }

    override fun openPath(path: Path) {
        // P2-4：传进来的是**文件**时改成「资源管理器选中它」（导出的「打开所在文件夹」因此能定位到
        // 刚保存的那个文件）；目录仍按旧行为直接打开。
        runCatching {
            val abs = path.toAbsolutePath()
            if (Files.isRegularFile(abs) && DesktopReveal.select(abs)) return
            if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(abs.toFile())
        }.onFailure { GigiLog.w(TAG, "打开路径失败：$path", it) }
    }

    override fun showToast(message: String) {
        // P0 无系统托盘/气泡通知，先落日志；P1 换 TrayIcon.displayMessage 时调用点不改
        GigiLog.i("toast", message)
    }
}

/** 数据根：%APPDATA%\GIGI，缺失时 ~/.gigi；确保目录存在（失败即抛，启动期就得知道数据写不进去） */
private fun resolveDataDir(): Path {
    val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
    val root = if (appData != null) {
        Paths.get(appData, "GIGI")
    } else {
        Paths.get(System.getProperty("user.home") ?: ".", ".gigi")
    }
    Files.createDirectories(root)
    return root
}

/**
 * 桌面壳启动装配：装 [DesktopPlatformEnv] + 把 [GigiLog] 换成文件 sink。
 *
 * 日志：`%dataDir%\logs\gigi.log` 追加写，格式 `时间 级别 [tag] message`。
 * 滚动：单文件超 [LOG_MAX_BYTES]（2MB）时改名为 `gigi.log.1`（只留一代，覆盖旧的）——
 * 桌面端日志只服务于"用户反馈问题时取证"，不是审计流，NB 级保留策略不值得。
 */
fun installDesktopPlatform(): PlatformEnv {
    val env = DesktopPlatformEnv()
    Platform.install(env)

    val logDir = env.dataDir.resolve("logs")
    Files.createDirectories(logDir)
    val logFile = logDir.resolve("gigi.log")
    val rotated = logDir.resolve("gigi.log.1")
    val lock = Any()
    val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")

    GigiLog.install { level, tag, message, throwable ->
        val text = "${LocalDateTime.now().format(stamp)} ${level.name.padEnd(5)} [$tag] $message" +
            (throwable?.let { " | ${it::class.simpleName}: ${it.message}" } ?: "")
        synchronized(lock) {
            runCatching {
                val size = if (Files.exists(logFile)) Files.size(logFile) else 0L
                if (size >= LOG_MAX_BYTES) {
                    Files.move(logFile, rotated, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                }
                Files.write(
                    logFile,
                    (text + System.lineSeparator()).toByteArray(StandardCharsets.UTF_8),
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND,
                )
            }
        }
    }
    GigiLog.i(TAG, "桌面平台层就绪：dataDir=${env.dataDir} version=${env.versionName}(${env.versionCode})")
    return env
}

private const val TAG = "platform"

/** 单份日志上限 2MB */
private const val LOG_MAX_BYTES: Long = 2L * 1024 * 1024
