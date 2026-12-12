// S6：退出后覆盖更新的拉起点与启动结果检查。
//
// · [launchHelperIfPending]：应用正常退出前调用。读 pending 记录，防呆复核通过后生成
//   隐藏 PowerShell helper（`powershell -NoProfile -WindowStyle Hidden -ExecutionPolicy
//   Bypass -File <script>`），helper 等主进程 PID 消失后覆盖解压；本进程不等待它结束。
// · [checkPendingOnStartup]：下次启动读上次结果（成功 / 失败 / 遗留 pending），
//   D9 口径：失败不备份不回滚，只写日志与可读原因，不静默丢弃。
//
// 防呆复核在这里再做一遍：下载登记时防呆过一次，退出拉起前再核，避免记录被手改 / 目录漂移。

package com.gigi.tcg.desktop

import com.gigi.tcg.data.update.PendingUpdate
import com.gigi.tcg.data.update.PendingOutcome
import com.gigi.tcg.data.update.DesktopPendingUpdateStore
import com.gigi.tcg.data.update.TargetDirCheck
import com.gigi.tcg.data.update.buildApplyScript
import com.gigi.tcg.data.update.defaultDownloadsRoot
import com.gigi.tcg.data.update.UPDATE_DOWNLOAD_DIR_NAME
import com.gigi.tcg.data.update.helperScriptFile
import com.gigi.tcg.data.update.parsePendingResult
import com.gigi.tcg.data.update.pendingResultFile
import com.gigi.tcg.data.update.updateApplyLogFile
import com.gigi.tcg.data.update.validateTargetDir
import com.gigi.tcg.data.update.validateZipLocation
import com.gigi.tcg.platform.GigiLog
import com.gigi.tcg.platform.Platform
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardOpenOption

object DesktopUpdateApply {

    private const val TAG = "updateApply"

    /** 等主进程退出的上限秒数；超时 helper 强制继续覆盖并在日志记一笔 */
    private const val WAIT_TIMEOUT_SECONDS = 120

    /** 当前进程 PID（helper 靠它等主进程退出） */
    fun currentPid(): Int = ProcessHandle.current().pid().toInt()

    /** 读上次更新结果：无记录 / 已成功 / 失败原因 / 遗留 pending（helper 没跑完） */
    fun readPendingResult(dataDir: Path = Platform.env.dataDir): PendingOutcome {
        val store = DesktopPendingUpdateStore(dataDir)
        val pending = store.read() ?: return PendingOutcome.None
        val resultText = runCatching {
            Files.readString(pendingResultFile(dataDir), StandardCharsets.UTF_8)
        }.getOrNull()
        val parsed = parsePendingResult(resultText) ?: return PendingOutcome.StalePending
        return when (parsed.first) {
            PendingUpdate.STATUS_APPLIED -> PendingOutcome.Applied
            PendingUpdate.STATUS_FAILED -> PendingOutcome.Failed(parsed.second)
            else -> PendingOutcome.StalePending
        }
    }

    /**
     * 启动时检查上次更新：失败 / 遗留 pending 都写日志（不弹新页面、不崩壳），
     * 原因可在 `update-apply.log` 与反馈报告里读到。
     */
    fun checkPendingOnStartup(dataDir: Path = Platform.env.dataDir) {
        when (val outcome = readPendingResult(dataDir)) {
            is PendingOutcome.Failed ->
                GigiLog.w(TAG, "上次更新覆盖失败：${outcome.message ?: "原因见 update-apply.log"}")
            PendingOutcome.StalePending ->
                GigiLog.w(TAG, "存在未完成的更新记录（helper 未跑完），安装包保留在下载目录")
            PendingOutcome.Applied,
            PendingOutcome.None -> Unit
        }
    }

    /**
     * 退出前调用：有待应用记录且防呆通过 → 生成 helper 脚本并以隐藏 PowerShell 启动。
     *
     * @return true = helper 已拉起；false = 无记录 / 状态不符 / 防呆未过 / 进程启动失败
     * （失败已记日志并把记录标记为 failed，ZIP 保留原位）。
     */
    fun launchHelperIfPending(
        dataDir: Path = Platform.env.dataDir,
        tempDir: Path = Paths.get(System.getProperty("java.io.tmpdir")),
        pid: Int = currentPid(),
    ): Boolean {
        val store = DesktopPendingUpdateStore(dataDir)
        val pending = store.read() ?: return false
        if (pending.status != PendingUpdate.STATUS_PENDING) return false

        when (val check = validateTargetDir(pending.targetDir)) {
            is TargetDirCheck.Invalid -> {
                store.markFailed(check.reason)
                GigiLog.w(TAG, "目标目录防呆未过，不拉起 helper：${check.reason}")
                return false
            }
            TargetDirCheck.Ok -> Unit
        }
        if (!validateZipLocation(pending.zipPath, defaultDownloadsRoot(), UPDATE_DOWNLOAD_DIR_NAME)) {
            val reason = "更新包不在 Downloads\\GIGI 目录：${pending.zipPath}"
            store.markFailed(reason)
            GigiLog.w(TAG, reason)
            return false
        }

        val logFile = updateApplyLogFile(dataDir)
        val resultFile = pendingResultFile(dataDir)
        val script = buildApplyScript(
            pending = pending,
            pid = pid,
            logFile = logFile,
            resultFile = resultFile,
            timeoutSeconds = WAIT_TIMEOUT_SECONDS,
        )
        val scriptFile = helperScriptFile(tempDir, System.currentTimeMillis())
        return runCatching {
            Files.createDirectories(scriptFile.parent)
            // PS 5.1 对无 BOM 的 .ps1 按 ANSI(GBK) 解析，脚本里的中文日志会乱码 ⇒ 带 UTF-8 BOM 写
            val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
            Files.write(
                scriptFile,
                bom + script.toByteArray(StandardCharsets.UTF_8),
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
            )
            ProcessBuilder(
                "powershell",
                "-NoProfile",
                "-WindowStyle",
                "Hidden",
                "-ExecutionPolicy",
                "Bypass",
                "-File",
                scriptFile.toString(),
            ).start()
            GigiLog.i(
                TAG,
                "helper 已拉起：$scriptFile（主进程 pid=$pid，退出后覆盖 → ${pending.targetDir}）",
            )
            true
        }.getOrElse { error ->
            store.markFailed(error.message ?: error.javaClass.simpleName)
            GigiLog.w(TAG, "helper 启动失败：${error.message ?: error.javaClass.simpleName}", error)
            false
        }
    }
}
