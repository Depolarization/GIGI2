// S6：桌面「退出后覆盖更新」的待应用记录、防呆判定、持久化与 helper 脚本生成。
//
// 链路（与 Android 通知栏点安装不同，桌面没有等价物）：
//   1. 下载器在 sha256 校验通过后，把「待应用」意图写到
//      `%APPDATA%\GIGI\pending_update.properties`（纯文本、单层 key=value）；
//   2. 用户正常退出时，DesktopUpdateApply 读这份记录，生成隐藏 PowerShell helper
//      （`%TEMP%\GIGI\apply-update-<ts>.ps1`），helper 等主进程 PID 消失后把 ZIP
//      覆盖解压到目标目录，日志写 `%APPDATA%\GIGI\logs\update-apply.log`；
//   3. D9 口径：失败不做备份、不做自动回滚 —— ZIP 留在原位、写日志、下次启动给可读报错入口。
//
// 本文件里「路径 / 属性序列化 / 脚本内容 / 防呆判定」全部写成不依赖真实文件系统副作用的
// internal 纯函数（路径与时钟由调用方注入），便于 desktopTest 直接断言；只有
// [DesktopPendingUpdateStore] 碰磁盘。

package com.gigi.tcg.data.update

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

private const val PENDING_FILE_NAME = "pending_update.properties"
private const val RESULT_FILE_NAME = "pending_update.result"
private const val LOG_FILE_NAME = "update-apply.log"

/** 下载目录名（`~/Downloads/GIGI`），下载器 / 防呆 / helper 共用 */
const val UPDATE_DOWNLOAD_DIR_NAME = "GIGI"

/** 待应用的更新记录（持久化到 pending_update.properties，helper 与下次启动都读它） */
data class PendingUpdate(
    val zipPath: Path,
    val targetDir: Path,
    val version: String,
    val sha256: String?,
    val status: String = STATUS_PENDING,
    val errorMessage: String? = null,
) {
    companion object {
        const val STATUS_PENDING = "pending"
        const val STATUS_APPLIED = "applied"
        const val STATUS_FAILED = "failed"
    }
}

/** 目标目录防呆结果 */
sealed interface TargetDirCheck {
    data object Ok : TargetDirCheck
    data class Invalid(val reason: String) : TargetDirCheck
}

/** 下次启动读到的上次更新结果（helper 没跑出结果也算一种状态，不能静默丢弃） */
sealed interface PendingOutcome {
    /** 没有待应用记录 */
    data object None : PendingOutcome
    /** helper 已成功覆盖 */
    data object Applied : PendingOutcome
    /** helper 覆盖失败，message 为可读原因（可能为空） */
    data class Failed(val message: String?) : PendingOutcome
    /** 记录还在 pending，但 helper 没留下结果（进程被杀 / helper 没跑起来） */
    data object StalePending : PendingOutcome
}

// ---------------------------------------------------------------- 路径约定

/** `%APPDATA%\GIGI\pending_update.properties`：待应用记录 */
fun pendingPropertiesFile(dataDir: Path): Path = dataDir.resolve(PENDING_FILE_NAME)

/** `<dataDir>/pending_update.result`：helper 回写的成功 / 失败结果（与主 properties 分开，避免半截写） */
fun pendingResultFile(dataDir: Path): Path = dataDir.resolve(RESULT_FILE_NAME)

/** `<dataDir>/logs/update-apply.log`：helper 覆盖过程日志 */
fun updateApplyLogFile(dataDir: Path): Path = dataDir.resolve("logs").resolve(LOG_FILE_NAME)

/** `<tempDir>/GIGI/apply-update-<timestamp>.ps1`：helper 脚本落点 */
fun helperScriptFile(tempDir: Path, timestamp: Long): Path =
    tempDir.resolve(UPDATE_DOWNLOAD_DIR_NAME).resolve("apply-update-$timestamp.ps1")

// ---------------------------------------------------------------- 防呆纯函数

/**
 * 目标目录防呆：
 *  · 非空；
 *  · 不能是盘符根（`D:\` 这种）；
 *  · 目录下必须存在 [exeName]（默认 `GIGI.exe`）。
 * 判定不碰磁盘写；exe 存在性检查在传入真实目录时读文件系统，测试注入临时目录即可。
 */
fun validateTargetDir(targetDir: Path, exeName: String = "GIGI.exe"): TargetDirCheck {
    val abs = runCatching { targetDir.toAbsolutePath().normalize() }.getOrNull() ?: return TargetDirCheck.Invalid("目标目录为空")
    val raw = abs.toString().trim()
    if (raw.isEmpty()) return TargetDirCheck.Invalid("目标目录为空")
    val root = abs.root
    if (root != null && abs == root) return TargetDirCheck.Invalid("目标目录是盘符根 $raw")
    if (abs.parent == null) return TargetDirCheck.Invalid("目标目录是盘符根 $raw")
    if (!Files.isRegularFile(abs.resolve(exeName))) {
        return TargetDirCheck.Invalid("目录下缺少 $exeName：$abs")
    }
    return TargetDirCheck.Ok
}

/**
 * ZIP 位置防呆：成品必须落在 `<downloadsRoot>/GIGI/` 下（下载器的 albumDir 约定）。
 * 只认归一化后的父子关系，不做字符串包含匹配。
 */
fun validateZipLocation(zip: Path, downloadsRoot: Path, dirName: String = UPDATE_DOWNLOAD_DIR_NAME): Boolean {
    val base = runCatching { downloadsRoot.resolve(dirName).toAbsolutePath().normalize() }.getOrNull() ?: return false
    val file = runCatching { zip.toAbsolutePath().normalize() }.getOrNull() ?: return false
    val parent = file.parent ?: return false
    return parent == base && file.startsWith(base)
}

/**
 * 由 JVM codeSource 反推安装目录。
 * jpackage app-image 布局：`<install>/app/<classes.jar>`，故安装目录 = jar 的祖父目录；
 * 入参已经是路径，本函数不碰类加载器，便于单测。
 */
fun resolveInstallDir(codeSource: Path): Path {
    val appDir = codeSource.parent ?: return codeSource.toAbsolutePath()
    return appDir.parent ?: appDir
}

// ---------------------------------------------------------------- Properties 序列化

/** 转义 Properties 值里的反斜杠 / 冒号 / 等号 / 控制符（Java Properties 会吃裸反斜杠） */
internal fun propEscape(value: String): String = buildString {
    value.forEach { c ->
        when (c) {
            '\\' -> append("\\\\")
            ':' -> append("\\:")
            '=' -> append("\\=")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> append(c)
        }
    }
}

/** 反转 [propEscape]；`\` 后非法转义按原字符保留（宽容解析） */
internal fun propUnescape(text: String): String {
    val out = StringBuilder(text.length)
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (c == '\\' && i + 1 < text.length) {
            val next = text[i + 1]
            val decoded = when (next) {
                'n' -> '\n'
                'r' -> '\r'
                't' -> '\t'
                else -> next
            }
            out.append(decoded)
            i += 2
        } else {
            out.append(c)
            i += 1
        }
    }
    return out.toString()
}

private const val KEY_ZIP = "zipPath"
private const val KEY_TARGET = "targetDir"
private const val KEY_VERSION = "version"
private const val KEY_SHA = "sha256"
private const val KEY_STATUS = "status"
private const val KEY_ERROR = "errorMessage"

/** 序列化成单层 key=value 文本（路径里的反斜杠已转义，读回可还原） */
fun encodePendingProperties(pending: PendingUpdate): String = buildString {
    appendLine("# GIGI 待应用更新记录（S6，由 DesktopUpdateDownloader 写入；helper 退出后覆盖）")
    appendLine("${KEY_ZIP}=${propEscape(pending.zipPath.toAbsolutePath().toString())}")
    appendLine("${KEY_TARGET}=${propEscape(pending.targetDir.toAbsolutePath().toString())}")
    appendLine("${KEY_VERSION}=${propEscape(pending.version)}")
    appendLine("${KEY_SHA}=${propEscape(pending.sha256.orEmpty())}")
    appendLine("${KEY_STATUS}=${propEscape(pending.status)}")
    appendLine("${KEY_ERROR}=${propEscape(pending.errorMessage.orEmpty())}")
}

/** 反序列化；文件缺失 / 损坏 / 缺关键字段 → null（宽容，不抛） */
fun decodePendingProperties(text: String): PendingUpdate? {
    val values = HashMap<String, String>()
    val clean = text.replace("\uFEFF", "")
    clean.lines().forEach { rawLine ->
        val line = rawLine.trimStart()
        if (line.isEmpty() || line.startsWith('#') || line.startsWith('!')) return@forEach
        val split = splitProperty(line) ?: return@forEach
        values[split.first] = propUnescape(split.second)
    }
    val zip = values[KEY_ZIP].orEmpty()
    val target = values[KEY_TARGET].orEmpty()
    if (zip.isEmpty() || target.isEmpty()) return null
    return runCatching {
        PendingUpdate(
            zipPath = java.nio.file.Paths.get(zip),
            targetDir = java.nio.file.Paths.get(target),
            version = values[KEY_VERSION].orEmpty(),
            sha256 = values[KEY_SHA]?.takeIf { it.isNotEmpty() },
            status = values[KEY_STATUS]?.takeIf { it.isNotEmpty() } ?: PendingUpdate.STATUS_PENDING,
            errorMessage = values[KEY_ERROR]?.takeIf { it.isNotEmpty() },
        )
    }.getOrNull()
}

/** 按第一个未转义的 `=` / `:` 切分键值 */
private fun splitProperty(line: String): Pair<String, String>? {
    var i = 0
    var escaped = false
    while (i < line.length) {
        val c = line[i]
        if (escaped) {
            escaped = false
        } else if (c == '\\') {
            escaped = true
        } else if (c == '=' || c == ':') {
            return line.substring(0, i).trim() to line.substring(i + 1)
        }
        i += 1
    }
    return null
}

// ---------------------------------------------------------------- helper 脚本生成

/** PowerShell 单引号字符串字面量（单引号在 PS 里翻倍转义） */
internal fun psQuote(value: String): String = "'" + value.replace("'", "''") + "'"

/**
 * 生成 helper 脚本全文（纯函数，便于断言内容含关键防呆语句）。
 *
 * 脚本职责：
 *  1. 等主进程 PID 消失，上限 [timeoutSeconds] 秒，超时强制继续并在日志记「超时强制覆盖」；
 *  2. 防呆：目标目录非空 / 非盘符根 / 含 GIGI.exe；ZIP 必须在 Downloads\GIGI 下且存在；
 *  3. 解压到暂存目录再覆盖（兼容扁平包与带顶层目录的包）；失败保留 ZIP 原位，写日志与结果文件；
 *  4. 成功 / 失败都回写 [resultFile]，下次启动可读。
 */
fun buildApplyScript(
    pending: PendingUpdate,
    pid: Int,
    logFile: Path,
    resultFile: Path,
    timeoutSeconds: Int,
    exeName: String = "GIGI.exe",
): String {
    val zip = psQuote(pending.zipPath.toAbsolutePath().toString())
    val target = psQuote(pending.targetDir.toAbsolutePath().toString())
    val log = psQuote(logFile.toAbsolutePath().toString())
    val result = psQuote(resultFile.toAbsolutePath().toString())
    val exe = psQuote(exeName)
    return buildString {
        appendLine("# GIGI S6 apply-update helper（由应用生成，勿手改）")
        appendLine("\$ErrorActionPreference = 'Stop'")
        appendLine()
        appendLine("\$ZipPath = $zip")
        appendLine("\$TargetDir = $target")
        appendLine("\$LogFile = $log")
        appendLine("\$ResultFile = $result")
        appendLine("\$MainPid = $pid")
        appendLine("\$TimeoutSeconds = $timeoutSeconds")
        appendLine("\$ExeName = $exe")
        appendLine()
        appendLine("function Write-Log([string]\$Message) {")
        appendLine("    \$line = '{0} [{1}] {2}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss.fff'), 'apply', \$Message")
        appendLine("    try {")
        appendLine("        \$logDir = Split-Path -Parent \$LogFile")
        appendLine("        if (-not (Test-Path \$logDir)) { New-Item -ItemType Directory -Path \$logDir -Force | Out-Null }")
        appendLine("        Add-Content -Path \$LogFile -Value \$line -Encoding UTF8")
        appendLine("    } catch {}")
        appendLine("}")
        appendLine()
        appendLine("function Set-Result([string]\$Status, [string]\$Message) {")
        appendLine("    \$lines = @(\"status=\$Status\")")
        appendLine("    if (\$Message) { \$lines += \"message=\$Message\" }")
        appendLine("    Set-Content -Path \$ResultFile -Value \$lines -Encoding UTF8")
        appendLine("}")
        appendLine()
        appendLine("# 1) 等主进程退出（上限 \$TimeoutSeconds 秒，超时强制继续并记日志）")
        appendLine("\$deadline = (Get-Date).AddSeconds(\$TimeoutSeconds)")
        appendLine("\$timedOut = \$false")
        appendLine("while (\$true) {")
        appendLine("    \$proc = Get-Process -Id \$MainPid -ErrorAction SilentlyContinue")
        appendLine("    if (\$null -eq \$proc) { break }")
        appendLine("    if ((Get-Date) -gt \$deadline) { \$timedOut = \$true; break }")
        appendLine("    Start-Sleep -Milliseconds 300")
        appendLine("}")
        appendLine("if (\$timedOut) { Write-Log \"超时 \$TimeoutSeconds 秒等待主进程退出，强制继续覆盖\" }")
        appendLine()
        appendLine("# 2) 防呆：目标目录非空、不是盘符根、含 \$ExeName")
        appendLine("if ([string]::IsNullOrWhiteSpace(\$TargetDir)) { Write-Log '拒绝覆盖：目标目录为空'; Set-Result failed '目标目录为空'; exit 1 }")
        appendLine("\$root = [System.IO.Path]::GetPathRoot(\$TargetDir)")
        appendLine("if (\$TargetDir.TrimEnd('\\') -eq \$root.TrimEnd('\\')) { Write-Log \"拒绝覆盖：目标目录是盘符根 \$TargetDir\"; Set-Result failed '目标目录是盘符根'; exit 1 }")
        appendLine("\$targetExe = Join-Path \$TargetDir \$ExeName")
        appendLine("if (-not (Test-Path \$targetExe)) { Write-Log \"拒绝覆盖：\$TargetDir 下没有 \$ExeName\"; Set-Result failed \"目标目录下缺少 \$ExeName\"; exit 1 }")
        appendLine()
        appendLine("# 3) 防呆：ZIP 必须存在且落在 Downloads\\GIGI 目录下")
        appendLine("if (-not (Test-Path \$ZipPath)) { Write-Log \"更新包不存在：\$ZipPath\"; Set-Result failed '更新包不存在'; exit 1 }")
        appendLine("if (\$ZipPath -notmatch 'Downloads[\\\\/]GIGI[\\\\/]') { Write-Log \"拒绝覆盖：更新包不在 Downloads\\GIGI 目录：\$ZipPath\"; Set-Result failed '更新包位置非法'; exit 1 }")
        appendLine()
        appendLine("# 4) 解压到暂存目录再覆盖（兼容扁平包与带顶层目录的包）；失败保留 ZIP 原位")
        appendLine("\$staging = Join-Path \$env:TEMP ('gigi-apply-' + [Guid]::NewGuid().ToString('N'))")
        appendLine("try {")
        appendLine("    Expand-Archive -Path \$ZipPath -DestinationPath \$staging -Force")
        appendLine("    \$roots = @(Get-ChildItem -Path \$staging)")
        appendLine("    if (\$roots.Count -eq 1 -and \$roots[0].PSIsContainer) { \$staging = \$roots[0].FullName }")
        appendLine("    Copy-Item -Path (Join-Path \$staging '*') -Destination \$TargetDir -Recurse -Force")
        appendLine("    Write-Log \"更新覆盖成功：\$ZipPath → \$TargetDir\"")
        appendLine("    Set-Result applied '覆盖成功'")
        appendLine("} catch {")
        appendLine("    \$reason = \$_.Exception.Message")
        appendLine("    if (-not \$reason) { \$reason = \$_.Exception.InnerException.Message }")
        appendLine("    if (-not \$reason) { \$reason = \$_.Exception.ToString() }")
        appendLine("    Write-Log \"覆盖失败：\$reason\"")
        appendLine("    Set-Result failed \"\$reason\"")
        appendLine("    exit 1")
        appendLine("} finally {")
        appendLine("    Remove-Item -Path \$staging -Recurse -Force -ErrorAction SilentlyContinue")
        appendLine("}")
    }
}

// ---------------------------------------------------------------- 结果文件解析

/** 解析 helper 回写的结果文本；返回 status → message，损坏 / 空 → null */
fun parsePendingResult(text: String?): Pair<String, String?>? {
    if (text.isNullOrBlank()) return null
    val clean = text.replace("\uFEFF", "")
    var status: String? = null
    var message: String? = null
    clean.lines().forEach { rawLine ->
        val line = rawLine.trimStart()
        if (line.isEmpty() || line.startsWith('#')) return@forEach
        val split = splitProperty(line) ?: return@forEach
        val key = split.first
        val value = propUnescape(split.second)
        when (key) {
            KEY_STATUS -> status = value
            KEY_ERROR, "message" -> message = value
        }
    }
    // 空 status 没有可读结论：按「无结果」处理（null），让上层走 StalePending / None 分支，不抛空消息
    val resolved = status?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return resolved to message
}

// ---------------------------------------------------------------- 落盘存储

/**
 * 待应用记录的磁盘存取（原子写；损坏 / 缺失读回 null）。
 * 与 ui_prefs 同一套口径：写 tmp + 原子 move，避免半截文件被宽容解析成空。
 */
class DesktopPendingUpdateStore(private val dataDir: Path) {

    private fun file(): Path = pendingPropertiesFile(dataDir)
    fun result(): Path = pendingResultFile(dataDir)

    fun write(pending: PendingUpdate) {
        val target = file()
        Files.createDirectories(target.parent ?: dataDir)
        val tmp = Files.createTempFile(target.parent, target.fileName.toString() + ".", ".tmp")
        try {
            Files.writeString(tmp, encodePendingProperties(pending), StandardCharsets.UTF_8)
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            runCatching { Files.deleteIfExists(tmp) }
        }
    }

    fun read(): PendingUpdate? {
        val target = file()
        if (!Files.isRegularFile(target)) return null
        return runCatching { Files.readString(target, StandardCharsets.UTF_8) }
            .getOrNull()?.let { decodePendingProperties(it) }
    }

    /** 标记失败（D9：不备份、不回滚，ZIP 保留原位，下次启动可读原因） */
    fun markFailed(message: String?) {
        val current = read() ?: return
        write(current.copy(status = PendingUpdate.STATUS_FAILED, errorMessage = message))
    }

    /** 清掉记录（成功确认 / 用户放弃后调用） */
    fun clear() {
        runCatching { Files.deleteIfExists(file()) }
        runCatching { Files.deleteIfExists(result()) }
    }
}
