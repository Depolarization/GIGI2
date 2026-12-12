// P1-5：桌面 Bug 报告真身（Android 参考实现 = app/.../data/github/BugReporter.kt）。
//
// 产出一份「用户可直接粘贴」的多行诊断文本：
//   应用版本 / 操作系统（名称+版本+架构）/ JVM（版本+厂商）/ 屏幕（物理+逻辑+缩放）/
//   数据目录 / 日志末 80 行。
//
// 🔴 红线（单测 DesktopBugReportTest 守）：报告里**不得出现** cookie / token / authorization /
//    bearer / 密码 / 账号 uid / 二维码 payload。实现方式是双保险：
//   1. 行级过滤：命中敏感字段名的日志行整行替换为占位符（不做字段级拼接，避免漏脱敏）；
//   2. 值级抹除：容器把「当前激活 uid」等运行期敏感值传进来（sensitiveValues），
//      全文再替换一遍 —— 防住日志正文里裸出现的 uid 数字、cookie 片段。
//   日志文件路径固定为 %APPDATA%\GIGI\logs\gigi.log（滚动文件 gigi.log.1 补齐不足 80 行时回填）。
//
// 生成逻辑只读文件、不写文件、不改任何状态（审计口径）。

package com.gigi.tcg.platform

import com.gigi.tcg.AppConfig
import com.gigi.tcg.di.BugReportPort
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

class DesktopBugReport(
    private val dataDir: Path,
    private val versionName: String,
    private val versionCode: Int,
    /** 运行期敏感值（当前激活 uid 等）——全文抹除，调用方给空列表也不影响红线（行级过滤仍在） */
    private val sensitiveValues: () -> List<String> = { emptyList() },
    /** 日志取末尾多少行（用户口径 80） */
    private val logTailLines: Int = DEFAULT_LOG_TAIL_LINES,
    /** 屏幕信息取法（测试注入替身；null = 走 AWT 真实现，headless 下回落「不可用」） */
    private val screenInfo: (() -> String)? = null,
    /** Issue 仓库（默认 AppConfig.GITHUB_REPO，与更新检查同一仓库） */
    private val issueRepo: String = AppConfig.GITHUB_REPO,
    /** issue URL 是否带上同一份报告正文作为 body */
    private val includeBodyInUrl: Boolean = true,
) : BugReportPort {

    override fun buildCopyableReport(): String {
        val logTail = readLogTail()
        val filteredCount = logTail.count { isSensitiveLine(it) }
        val body = buildString {
            appendLine("GIGI $versionName（$versionCode）诊断报告")
            appendLine("—".repeat(28))
            appendLine("应用版本：$versionName（versionCode $versionCode）")
            appendLine("操作系统：${osInfo()}")
            appendLine("JVM：${jvmInfo()}")
            appendLine("屏幕：${screenInfoText()}")
            appendLine("数据目录：${dataDir.toAbsolutePath()}")
            appendLine("运行环境：desktop（Compose Multiplatform）")
            appendLine("日志末 ${logTail.size} 行（含敏感字段的行已整行过滤，共 $filteredCount 行）：")
            if (logTail.isEmpty()) {
                appendLine("（暂无日志）")
            } else {
                logTail.forEach { line ->
                    appendLine(if (isSensitiveLine(line)) FILTERED_LINE else line)
                }
            }
        }
        return redactSensitiveValues(body)
    }

    override fun buildIssueUrl(summary: String): String {
        val title = "[$versionName] ${summary.trim()}"
        val url = StringBuilder("https://github.com/").append(issueRepo).append("/issues/new")
        url.append("?title=").append(encodeQueryValue(title))
        if (includeBodyInUrl) {
            url.append("&body=").append(encodeQueryValue(buildCopyableReport()))
        }
        url.append("&labels=").append(encodeQueryValue("bug"))
        return url.toString()
    }

    // ===== 字段 =====

    private fun osInfo(): String {
        val name = System.getProperty("os.name")?.trim().orEmpty().ifEmpty { "未知" }
        val version = System.getProperty("os.version")?.trim().orEmpty().ifEmpty { "未知" }
        val arch = System.getProperty("os.arch")?.trim().orEmpty().ifEmpty { "未知" }
        return "$name $version（$arch）"
    }

    private fun jvmInfo(): String {
        val version = System.getProperty("java.version")?.trim().orEmpty().ifEmpty { "未知" }
        val vendor = System.getProperty("java.vendor")?.trim().orEmpty().ifEmpty { "未知" }
        return "$version（$vendor）"
    }

    private fun screenInfoText(): String = screenInfo?.invoke() ?: defaultScreenInfo()

    private fun defaultScreenInfo(): String = try {
        val config = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
            .defaultScreenDevice.defaultConfiguration
        val bounds = config.bounds
        val scale = config.defaultTransform.scaleX
        if (scale <= 0.0 || scale.isNaN() || scale.isInfinite()) {
            "无法读取缩放（物理 ${bounds.width}x${bounds.height}）"
        } else {
            val logicalWidth = Math.round(bounds.width / scale)
            val logicalHeight = Math.round(bounds.height / scale)
            val percent = Math.round(scale * 100)
            "物理 ${bounds.width}x${bounds.height} / 逻辑 ${logicalWidth}x${logicalHeight}（缩放 $percent%）"
        }
    } catch (_: Throwable) {
        // headless（单测 / 无桌面会话）下 AWT 会抛 HeadlessException：字段仍要存在
        "不可用（无图形会话）"
    }

    // ===== 日志 =====

    private fun readLogTail(): List<String> {
        val current = readLines(dataDir.resolve(LOG_RELATIVE_PATH))
        if (current.size >= logTailLines) return current.takeLast(logTailLines)
        val older = readLines(dataDir.resolve(LOG_ROTATED_RELATIVE_PATH))
        if (older.isEmpty()) return current
        return (older + current).takeLast(logTailLines)
    }

    private fun readLines(file: Path): List<String> = try {
        if (!Files.isRegularFile(file)) {
            emptyList()
        } else {
            String(Files.readAllBytes(file), StandardCharsets.UTF_8)
                .split('\n')
                .map { it.trimEnd('\r') }
                .filter { it.isNotBlank() }
        }
    } catch (_: Throwable) {
        emptyList()
    }

    // ===== 脱敏 =====

    private fun isSensitiveLine(line: String): Boolean = SENSITIVE_FIELD_PATTERN.containsMatchIn(line)

    private fun redactSensitiveValues(text: String): String {
        var result = UID_PATTERN.replace(text, "uid=<已过滤>")
        val values = sensitiveValues().map { it.trim() }.filter { it.length >= MIN_REDACT_LENGTH }.distinct()
        values.forEach { value -> result = result.replace(value, REDACTED) }
        return result
    }

    private fun encodeQueryValue(raw: String): String {
        // RFC3986：空格 → %20（GitHub 的 issue 预填对 '+' 处理不稳），其余按 UTF-8 百分号编码
        val bytes = raw.toByteArray(StandardCharsets.UTF_8)
        val out = StringBuilder(bytes.size)
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            val ch = c.toChar()
            if (ch.isLetterOrDigit() && c < 0x80 || ch in UNRESERVED_EXTRA) {
                out.append(ch)
            } else {
                out.append('%').append(HEX[c ushr 4]).append(HEX[c and 0x0F])
            }
        }
        return out.toString()
    }

    companion object {
        const val DEFAULT_LOG_TAIL_LINES: Int = 80

        const val LOG_RELATIVE_PATH: String = "logs/gigi.log"
        const val LOG_ROTATED_RELATIVE_PATH: String = "logs/gigi.log.1"

        const val FILTERED_LINE: String = "[已过滤：该行含敏感字段]"
        const val REDACTED: String = "<已过滤>"

        private const val MIN_REDACT_LENGTH = 4

        /**
         * 命中即整行丢弃的字段名（大小写不敏感）。刻意覆盖得比实际日志更宽：
         * 漏一个字段的代价是账号被盗，多过滤几行的代价只是少几行诊断上下文。
         */
        private val SENSITIVE_FIELD_PATTERN = Regex(
            "(?i)(" +
                "cookie|token|authoriz|bearer|password|passwd|secret|" +
                "e_hk4e|hk4e|ltoken|ltuid|cookie_token|session_key|sessionkey|" +
                "qr_?code|qr_?payload|二维码|扫码|payload" +
                ")",
        )

        /** 裸出现 uid=数字（含 uid=- 这种占位）也抹掉，防日志正文带出账号标识 */
        private val UID_PATTERN = Regex("(?i)\\buid\\s*[=:]\\s*-?\\d*")

        private const val UNRESERVED_EXTRA = "-._~"
        private val HEX = "0123456789ABCDEF".toCharArray()
    }
}
