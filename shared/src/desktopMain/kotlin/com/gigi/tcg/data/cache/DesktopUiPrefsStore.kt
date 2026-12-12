// P1-5：桌面 UiPrefs 真身（Android 真身 = AndroidUiPrefsPort → SharedPreferences "deckbuilder_ui"）。
//
// 落 %APPDATA%\GIGI\ui_prefs.properties，**键名与 Android 完全同名同义**（当前唯一键
// action_card_layout = 组牌器行动牌卡片布局档位名，见 DeckBuilderRoute.storedActionLayout）。
// 文件格式故意用 java.util.Properties（与 SharedPreferences 一样是 key→value 扁平表，迁移零歧义）。
//
// 语义约定：
//   1. 原子写（tmp + ATOMIC_MOVE），避免半截文件被宽容解析成「空」；
//   2. 损坏 / 不可读 → 一律按空表（读不到偏好就用 UI 默认值，绝不因为一个偏好文件崩壳）；
//   3. 写失败只记日志、保留内存值（偏好丢掉可忍受，打断用户操作不可忍受）；
//   4. 方法全部 synchronized：同一 key 的并发 put 不会互相覆盖整表（整表快照在锁内取）。

package com.gigi.tcg.data.cache

import com.gigi.tcg.di.UiPrefsPort
import com.gigi.tcg.platform.GigiLog
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Path
import java.util.Properties

class DesktopUiPrefsStore(private val root: Path) : UiPrefsPort {

    private val file: Path = root.resolve(FILE_NAME)

    private val lock = Any()

    /** 内存快照：读走它，写先改它再落盘（磁盘只是持久化副本） */
    private val cache = Properties()

    init {
        reload()
    }

    override fun get(key: String): String? = synchronized(lock) {
        cache.getProperty(key)
    }

    override fun put(key: String, value: String) {
        synchronized(lock) {
            cache.setProperty(key, value)
            persistLocked()
            Unit
        }
    }

    /** 供探针 / 诊断：落盘文件的绝对路径 */
    fun filePath(): String = file.toAbsolutePath().toString()

    /** 供探针 / 诊断：当前内存快照的只读副本 */
    fun snapshot(): Map<String, String> = synchronized(lock) {
        cache.stringPropertyNames().sorted().associateWith { key -> cache.getProperty(key) }
    }

    private fun reload() {
        synchronized(lock) {
            cache.clear()
            val bytes = DesktopAtomicFile.readBytes(file) ?: return
            try {
                Properties().apply { load(ByteArrayInputStream(bytes)) }.let { loaded ->
                    loaded.stringPropertyNames().forEach { key -> cache.setProperty(key, loaded.getProperty(key)) }
                }
            } catch (t: Throwable) {
                // 半截文件 / 非法 \u 转义 / 奇怪编码都走这里：按空表处理，并把坏文件留在原地供排查
                cache.clear()
                GigiLog.w(TAG, "ui_prefs 解析失败，按空偏好处理：${file.toAbsolutePath()}", t)
            }
        }
    }

    private fun persistLocked() {
        val out = ByteArrayOutputStream()
        // 排序后写：同一组偏好反复读写产生逐字节相同的文件，便于 diff / 排查
        val sorted = Properties().apply {
            cache.stringPropertyNames().sorted().forEach { key -> setProperty(key, cache.getProperty(key)) }
        }
        sorted.store(out, "GIGI desktop ui prefs（键与 Android deckbuilder_ui 同名同义）")
        try {
            DesktopAtomicFile.writeBytes(file, out.toByteArray())
        } catch (t: Throwable) {
            GigiLog.w(TAG, "ui_prefs 落盘失败（保留内存值，重启会丢）：${file.toAbsolutePath()}", t)
        }
    }

    companion object {
        private const val TAG = "DesktopUiPrefs"

        /** 文件名（Android 侧 SharedPreferences 名为 deckbuilder_ui，此处为 %APPDATA%\GIGI 下的同名语义文件） */
        const val FILE_NAME: String = "ui_prefs.properties"
    }
}
