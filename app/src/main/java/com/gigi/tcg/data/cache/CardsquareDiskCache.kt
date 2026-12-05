// 卡牌广场目录磁盘缓存（V57）：DataStore Preferences，文件 cardsquare_cache。
// 只有公开数据（筛选目录 / 角色牌 / 行动牌池）落盘——与 WikiDiskCache 同一口径：私有数据一律只走内存层。
// 与图鉴缓存不同，这里**不判断新旧**：条目连同写入时刻一起交还给 CardsquareRepository，由它按
// 「6 小时内直接用 / 过期后网络失败则回落旧数据」的策略定夺（stale 回落需要任意年龄的条目）。
// ⚠️ 必须另起一个 DataStore 文件：preferencesDataStore 委托按文件名建单例，与 wiki_cache 不同名才不会争用同一文件。

package com.gigi.tcg.data.cache

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.first

private val Context.cardsquareCacheDataStore: DataStore<Preferences> by preferencesDataStore(
    name = CardsquareDiskCache.DATA_STORE_NAME,
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** 一条磁盘缓存条目：data 段的原始 JSON + 写入时刻（毫秒 epoch）。是否过期由仓库按注入的时钟判定。 */
data class CardsquareDiskEntry(val rawJson: String, val savedAt: Long)

/**
 * 卡牌广场磁盘层最小接口（真身 = [CardsquareDiskCache]；仓库单测用假实现替换）。
 * 🔴 契约：磁盘只是加速层——实现方必须把 IOException 按未命中处理（读失败返回 null / 空集，写失败静默忽略），
 * 不得让缓存故障升级为加载失败。
 */
interface CardsquareDiskStore {
    suspend fun get(key: String): CardsquareDiskEntry?
    suspend fun put(key: String, rawJson: String)
    suspend fun remove(key: String)

    /** 全部逻辑键（已去掉物理键的 gigi:cardsquare: 前缀与 :data / :time 后缀） */
    suspend fun keys(): Set<String>
}

class CardsquareDiskCache(
    private val context: Context,
    private val now: () -> Long = { System.currentTimeMillis() },
) : CardsquareDiskStore {
    override suspend fun get(key: String): CardsquareDiskEntry? {
        val prefs = try {
            context.cardsquareCacheDataStore.data.first()
        } catch (e: IOException) {
            // 读盘抖动：按未命中处理，不把缓存失败升级成页面错误
            return null
        }
        val rawJson = prefs[contentKey(key)] ?: return null
        // 时间戳与载荷在同一笔 edit 里写入；缺时间戳 ⇒ 无法判断新旧，按未命中处理
        val savedAt = prefs[timeKey(key)]?.toLongOrNull() ?: return null
        return CardsquareDiskEntry(rawJson = rawJson, savedAt = savedAt)
    }

    override suspend fun put(key: String, rawJson: String) {
        try {
            context.cardsquareCacheDataStore.edit { prefs ->
                prefs[contentKey(key)] = rawJson
                prefs[timeKey(key)] = now().toString()
            }
        } catch (e: IOException) {
            // 写盘抖动：缓存没写进去不算错误，数据已经拿到了，下次重新请求即可
        }
    }

    override suspend fun remove(key: String) {
        try {
            context.cardsquareCacheDataStore.edit { prefs ->
                prefs.remove(contentKey(key))
                prefs.remove(timeKey(key))
            }
        } catch (e: IOException) {
            // 删不掉只是多占一点空间，不影响正确性
        }
    }

    override suspend fun keys(): Set<String> {
        val prefs = try {
            context.cardsquareCacheDataStore.data.first()
        } catch (e: IOException) {
            return emptySet()
        }
        return prefs.asMap().keys
            .mapNotNull { physical -> physical.name.toLogicalKeyOrNull() }
            .toSet()
    }

    companion object {
        const val DATA_STORE_NAME: String = "cardsquare_cache"

        /** 物理键 = 前缀 + 逻辑键 + 后缀；内容与时间戳成对存放 */
        const val KEY_PREFIX: String = "gigi:cardsquare:"
        const val CONTENT_SUFFIX: String = ":data"
        const val TIME_SUFFIX: String = ":time"

        fun contentKey(key: String) = stringPreferencesKey("$KEY_PREFIX$key$CONTENT_SUFFIX")

        fun timeKey(key: String) = stringPreferencesKey("$KEY_PREFIX$key$TIME_SUFFIX")

        /** 内容键还原为逻辑键；非本缓存的内容键（时间键 / 别处写入的键）返回 null */
        private fun String.toLogicalKeyOrNull(): String? =
            takeIf { startsWith(KEY_PREFIX) && endsWith(CONTENT_SUFFIX) }
                ?.removePrefix(KEY_PREFIX)
                ?.removeSuffix(CONTENT_SUFFIX)
    }
}
