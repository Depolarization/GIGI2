// P1-4d：卡牌广场目录磁盘层的桌面真身（Android 真身 = CardsquareDiskCache(DataStore)，语义不变）。
// 落 %APPDATA%\GIGI\cache\cardsquare\ —— 只存公开目录（筛选目录 / 角色牌 / 行动牌池）。
//
// 文件格式：第一行写入时刻（epoch 毫秒），第二行逻辑键，其后是接口原样 JSON。
// 文件名用 URL-safe Base64(逻辑键) —— 逻辑键含 ":" 与 ","，Windows 文件名不允许冒号。
// 新旧判定不在这里做：条目连 savedAt 一起交给 CardsquareRepository，由它按 6 小时策略定夺。

package com.gigi.tcg.data.cache

import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DesktopCardsquareDiskCache(
    private val root: Path,
    private val now: () -> Long = { System.currentTimeMillis() },
) : CardsquareDiskStore {

    private val dir: Path = root.resolve("cardsquare")

    override suspend fun get(key: String): CardsquareDiskEntry? = withContext(Dispatchers.IO) {
        try {
            val file = dir.resolve(fileName(key))
            if (!Files.exists(file)) return@withContext null
            val lines = String(Files.readAllBytes(file), StandardCharsets.UTF_8).split('\n', limit = 3)
            if (lines.size < 3) return@withContext null
            val savedAt = lines[0].toLongOrNull() ?: return@withContext null
            // 第二行必须是同一个逻辑键（防哈希/编码碰撞把别的条目当成本条）
            if (lines[1] != key) return@withContext null
            CardsquareDiskEntry(rawJson = lines[2], savedAt = savedAt)
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    override suspend fun put(key: String, rawJson: String) {
        withContext(Dispatchers.IO) {
            try {
                Files.createDirectories(dir)
                Files.write(
                    dir.resolve(fileName(key)),
                    "${now()}\n$key\n$rawJson".toByteArray(StandardCharsets.UTF_8),
                )
            } catch (_: IOException) {
                // 写盘抖动：数据已拿到，下次重新请求即可
            }
        }
    }

    override suspend fun remove(key: String) {
        withContext(Dispatchers.IO) {
            try {
                Files.deleteIfExists(dir.resolve(fileName(key)))
            } catch (_: IOException) {
                // 删不掉只是多占一点空间
            }
        }
    }

    override suspend fun keys(): Set<String> = withContext(Dispatchers.IO) {
        try {
            if (!Files.isDirectory(dir)) return@withContext emptySet()
            Files.list(dir).use { stream ->
                stream.toList()
                    .mapNotNull { readKey(it) }
                    .toSet()
            }
        } catch (_: IOException) {
            emptySet()
        }
    }

    /** 文件第二行即逻辑键；非本缓存文件（手工塞进来的杂物）返回 null */
    private fun readKey(file: Path): String? = try {
        String(Files.readAllBytes(file), StandardCharsets.UTF_8)
            .split('\n', limit = 3)
            .getOrNull(1)
            ?.takeIf { it.isNotEmpty() }
    } catch (_: IOException) {
        null
    }

    private fun fileName(key: String): String =
        Base64.getUrlEncoder().withoutPadding()
            .encodeToString(key.toByteArray(StandardCharsets.UTF_8)) + ".entry"
}
