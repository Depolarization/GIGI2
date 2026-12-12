// P1-5：桌面「公告已读」真身（Android 真身 = AnnouncementStore → SharedPreferences "gigi_about" 的
// JSON 数组）。桌面上限按用户口径取 200（Android 侧是 100），落 %APPDATA%\GIGI\announcement_reads.txt：
// 每行一个公告 id，旧→新顺序，读时按行解析。
//
// 语义约定（决定「重启后还会不会弹同一条」）：
//   1. markRead 幂等：同一 id 重复调用不追加第二行；
//   2. 超上限按 pruneReadIds 裁掉最旧的（保留最近 200 条），避免文件无界增长后每次启动都全量读；
//   3. 原子写；损坏 / 不可读 → 按空集（宁可多弹一次，也不因坏文件永久吞掉公告）；
//   4. 空 id / 纯空白 id 直接忽略（否则所有无 id 公告会压成同一条已读记录）。

package com.gigi.tcg.data.cache

import com.gigi.tcg.di.AnnouncementReadStore
import com.gigi.tcg.platform.GigiLog
import com.gigi.tcg.ui.about.pruneReadIds
import java.nio.file.Path

class DesktopAnnouncementReadStore(private val root: Path) : AnnouncementReadStore {

    private val file: Path = root.resolve(FILE_NAME)

    private val lock = Any()

    /** 旧→新的有序已读 id（与 Android 侧保序语义一致，裁剪才说得上是「留最近」） */
    private var ordered: List<String> = emptyList()

    init {
        reload()
    }

    override fun readIds(): Set<String> = synchronized(lock) { ordered.toSet() }

    override fun markRead(id: String) {
        val key = id.trim()
        if (key.isEmpty()) return
        synchronized(lock) {
            if (key in ordered) return
            ordered = pruneReadIds(ordered + key, MAX_READ_IDS)
            persistLocked()
            Unit
        }
    }

    /** 供探针 / 诊断：落盘文件绝对路径 */
    fun filePath(): String = file.toAbsolutePath().toString()

    /** 供探针 / 诊断：有序已读 id（旧→新） */
    fun orderedIds(): List<String> = synchronized(lock) { ordered.toList() }

    private fun reload() {
        synchronized(lock) {
            val text = DesktopAtomicFile.readText(file)
            ordered = if (text == null) {
                emptyList()
            } else {
                // 行级宽容：空行、CR、多余空白都吃掉；去重保序后再按上限裁剪
                pruneReadIds(text.split('\n').map { it.trim() }, MAX_READ_IDS)
            }
        }
    }

    private fun persistLocked() {
        try {
            DesktopAtomicFile.writeText(file, ordered.joinToString(separator = "\n") + "\n")
        } catch (t: Throwable) {
            GigiLog.w(TAG, "announcement_reads 落盘失败（本次会话内仍算已读）：${file.toAbsolutePath()}", t)
        }
    }

    companion object {
        private const val TAG = "DesktopAnnounceReads"

        const val FILE_NAME: String = "announcement_reads.txt"

        /** 桌面上限（用户口径 200；Android 侧为 100） */
        const val MAX_READ_IDS: Int = 200
    }
}
