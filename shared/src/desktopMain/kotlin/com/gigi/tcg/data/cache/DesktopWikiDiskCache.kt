// P1-4d：图鉴磁盘层的桌面真身（androidMain 侧真身仍是 WikiDiskCache(DataStore)，路径/语义不变）。
// 落 %APPDATA%\GIGI\cache\wiki\<serverId>.json —— 与 Android 同一份「公开图鉴才落盘、TTL 1 小时」口径。
//
// 文件格式：第一行是写入时刻（epoch 毫秒），其后全部内容是接口原样 JSON。
// 读盘抖动一律按未命中处理（不把缓存故障升级成页面错误，契约见 WikiDiskStore）。

package com.gigi.tcg.data.cache

import com.gigi.tcg.data.repo.WikiDiskStore
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DesktopWikiDiskCache(
    private val root: Path,
    private val now: () -> Long = { System.currentTimeMillis() },
) : WikiDiskStore {

    private val dir: Path = root.resolve("wiki")

    override suspend fun get(serverId: String): String? = withContext(Dispatchers.IO) {
        try {
            val file = dir.resolve("$serverId.json")
            if (!Files.exists(file)) return@withContext null
            val text = String(Files.readAllBytes(file), StandardCharsets.UTF_8)
            val split = text.indexOf('\n')
            if (split <= 0) return@withContext null
            val savedAt = text.substring(0, split).toLongOrNull() ?: return@withContext null
            if (now() - savedAt >= TTL_MS) return@withContext null
            text.substring(split + 1)
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    override suspend fun put(serverId: String, rawJson: String) {
        withContext(Dispatchers.IO) {
            try {
                Files.createDirectories(dir)
                Files.write(
                    dir.resolve("$serverId.json"),
                    "${now()}\n$rawJson".toByteArray(StandardCharsets.UTF_8),
                )
            } catch (_: IOException) {
                // 写盘抖动：数据已经拿到了，下次重新请求即可
            }
        }
    }

    companion object {
        /** 与 Android WikiDiskCache.TTL_MS 对齐：图鉴列表 TTL 1 小时 */
        const val TTL_MS: Long = 60 * 60 * 1000L
    }
}
