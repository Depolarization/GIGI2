// 卡牌广场仓库（V57，组牌器数据层）：commonConf / roles / actionCards / decodeCode / encodeCode + 双层缓存。
// 目录三件套（commonConf / roles / actionCards）共用同一套加载策略：
//   内存 1 小时 → 磁盘 6 小时内直接用（并晋升内存）→ 否则请求网络并双层回写
//   → 网络失败回落磁盘上任意年龄的旧数据（Catalog.stale = true）→ 磁盘也没有才抛原错误。
//   force = true 跳过内存与磁盘直接请求网络（失败时照样回落旧数据：拿不到新的总比报错强）。
// ⚠️ actions 的缓存键是「已选角色组合」：服务端按角色过滤天赋 / 共鸣，且天赋牌没有「属于哪个角色」的字段
//   ⇒ 角色每变一次就是一次新请求，故内存按 LRU 限 12 条、磁盘按写入时间淘汰到 16 条。
// 🔴 CancellationException 照抛；decodeCode / encodeCode 不缓存（结果取决于每次输入，实时才有意义）。
// ⚠️ stale 回落**不写内存**：否则下一次读取会把旧数据当成新鲜数据（stale 标志丢失）；保持「每次都重试网络、
//   失败再回落」才能在网络恢复后的第一次读取就拿到新数据。

package com.gigi.tcg.data.repo

import com.gigi.tcg.data.api.API_ERROR_KIND_NETWORK
import com.gigi.tcg.data.api.ApiError
import com.gigi.tcg.data.api.CardsquareApi
import com.gigi.tcg.data.cache.CardsquareDiskStore
import com.gigi.tcg.data.model.CardsquareActionsData
import com.gigi.tcg.data.model.CardsquareCommonConfData
import com.gigi.tcg.data.model.CardsquareDecodeData
import com.gigi.tcg.data.model.CardsquareEncodeData
import com.gigi.tcg.data.model.CardsquareRolesData
import com.gigi.tcg.domain.TtlCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 磁盘条目解码后的形态：数据 + 写入时刻（仓库据此判断是否在 6 小时内） */
private class DiskHit<T>(val data: T, val savedAt: Long)

class CardsquareRepository(
    private val transport: CardsquareTransport,
    private val diskCache: CardsquareDiskStore,
    private val json: Json,
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    /** 一次目录读取的结果；stale = true 表示网络失败、返回的是磁盘上的旧数据（界面据此提示） */
    data class Catalog<T>(val data: T, val stale: Boolean = false)

    /** 固定键目录（commonConf / roles）的内存层；actions 条目多、要按 LRU 淘汰，另走 [actionMemory] */
    private val memory = TtlCache(now)
    private val actionMemory = ActionMemoryCache(MEMORY_ACTION_ENTRIES_LIMIT, MEMORY_TTL_MS, now)

    /** 目录加载的串行锁：防止并发的同键请求各打一次网络（等锁期间若已被他人写回内存，直接复用） */
    private val mutex = Mutex()

    /** 筛选项目录（元素 / 类型 / 标签 / 花费）。公开数据，与服务器、账户都无关 */
    suspend fun commonConf(force: Boolean = false): Catalog<CardsquareCommonConfData> =
        loadCatalog(
            key = CONF_KEY,
            serializer = CardsquareCommonConfData.serializer(),
            force = force,
            memoryGet = { memory.cacheGet(CONF_KEY) as? CardsquareCommonConfData },
            memoryPut = { memory.cacheSet(CONF_KEY, it, MEMORY_TTL_MS) },
        ) {
            transport.get(CardsquareApi.url(CardsquareApi.ENDPOINT_COMMON_CONF), CardsquareCommonConfData.serializer())
        }

    /** 全部角色牌。公开数据，与服务器、账户都无关 */
    suspend fun roles(force: Boolean = false): Catalog<CardsquareRolesData> =
        loadCatalog(
            key = ROLES_KEY,
            serializer = CardsquareRolesData.serializer(),
            force = force,
            memoryGet = { memory.cacheGet(ROLES_KEY) as? CardsquareRolesData },
            memoryPut = { memory.cacheSet(ROLES_KEY, it, MEMORY_TTL_MS) },
        ) {
            transport.get(CardsquareApi.url(CardsquareApi.ENDPOINT_ROLES), CardsquareRolesData.serializer())
        }

    /**
     * 当前角色组合下的行动牌池，缓存键 = [actionCacheKey]（排序去重后的角色 id 串）。
     * ⚠️ 天赋 / 共鸣的合法性只能由服务端判定 ⇒ 拿不到某个组合的缓存时只能联网，本地无法推导。
     */
    suspend fun actionCards(roleIds: Collection<Int>, force: Boolean = false): Catalog<CardsquareActionsData> {
        val key = actionCacheKey(roleIds)
        return loadCatalog(
            key = key,
            serializer = CardsquareActionsData.serializer(),
            force = force,
            memoryGet = { actionMemory.get(key) },
            memoryPut = { actionMemory.put(key, it) },
            afterDiskWrite = { evictDiskActionsOverflow() },
        ) {
            transport.post(
                CardsquareApi.url(CardsquareApi.ENDPOINT_ACTIONS),
                actionsRequestBody(roleIds),
                CardsquareActionsData.serializer(),
            )
        }
    }

    /** 分享码 → 牌组。不缓存；服务端不做合法性校验（空牌组也会 retcode=0），判定在调用方 */
    suspend fun decodeCode(code: String): CardsquareDecodeData =
        transport.post(
            CardsquareApi.url(CardsquareApi.ENDPOINT_DECODE),
            JsonObject(mapOf("code" to JsonPrimitive(code))),
            CardsquareDecodeData.serializer(),
        )

    /**
     * 牌组 → 分享码。不缓存；请求体**原样保持入参顺序**（行动牌是否升序、角色是否为阵容顺序由调用方决定）。
     * retcode == 0 但 code 缺失 / 空白时抛 kind=network 的 [ApiError]：信封成功而载荷残缺，等同传输异常。
     */
    suspend fun encodeCode(roleIds: List<Int>, actionIds: List<Int>): String {
        val data = transport.post(
            CardsquareApi.url(CardsquareApi.ENDPOINT_ENCODE),
            encodeRequestBody(roleIds, actionIds),
            CardsquareEncodeData.serializer(),
        )
        return data.code?.takeIf { it.isNotBlank() }
            ?: throw ApiError(API_ERROR_KIND_NETWORK, "响应数据缺失")
    }

    // ---- 内部 ----

    /**
     * 目录三件套共用的加载策略（见文件头）。[afterDiskWrite] 供 actions 在落盘后做磁盘条目淘汰。
     * 请求网络放在 [mutex] 里：并发的同键请求等锁回来时内存里已有结果，直接复用，不再各打一次网络。
     */
    private suspend fun <T> loadCatalog(
        key: String,
        serializer: KSerializer<T>,
        force: Boolean,
        memoryGet: () -> T?,
        memoryPut: (T) -> Unit,
        afterDiskWrite: (suspend () -> Unit)? = null,
        fetch: suspend () -> T,
    ): Catalog<T> {
        if (!force) {
            memoryGet()?.let { return Catalog(it) }
            val diskHit = readDisk(key, serializer)
            if (diskHit != null && now() - diskHit.savedAt < DISK_TTL_MS) {
                // 磁盘命中晋升内存：下次连盘都不读（口径同 GigiRepository 的图鉴缓存）
                memoryPut(diskHit.data)
                return Catalog(diskHit.data)
            }
        }
        return mutex.withLock {
            if (!force) memoryGet()?.let { return Catalog(it) }
            val fresh = try {
                fetch()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return staleOrThrow(key, serializer, e)
            }
            memoryPut(fresh)
            diskCache.put(key, json.encodeToString(serializer, fresh))
            afterDiskWrite?.invoke()
            Catalog(fresh)
        }
    }

    /** 读盘并解码；没有条目、或落盘内容与当前 DTO 对不上（接口字段变了 / 文件损坏）都按未命中处理 */
    private suspend fun <T> readDisk(key: String, serializer: KSerializer<T>): DiskHit<T>? {
        val entry = diskCache.get(key) ?: return null
        val data = try {
            json.decodeFromString(serializer, entry.rawJson)
        } catch (e: SerializationException) {
            return null
        }
        return DiskHit(data, entry.savedAt)
    }

    /** 网络失败：回落磁盘上任意年龄的旧数据并标 stale；磁盘也没有（或读不出）才抛原错误 */
    private suspend fun <T> staleOrThrow(key: String, serializer: KSerializer<T>, error: Exception): Catalog<T> {
        val old = readDisk(key, serializer) ?: throw error
        return Catalog(old.data, stale = true)
    }

    /** 行动牌磁盘条目上限：按写入时间淘汰最旧的，直到不超过 [DISK_ACTION_ENTRIES_LIMIT]（固定键不参与） */
    private suspend fun evictDiskActionsOverflow() {
        val actionKeys = diskCache.keys().filter { it !in FIXED_DISK_KEYS }
        if (actionKeys.size <= DISK_ACTION_ENTRIES_LIMIT) return
        // 读不到的键（刚被并发删除 / 已损坏）不参与淘汰：只按真正读得到的条目算超额数
        val stamped = actionKeys.mapNotNull { key -> diskCache.get(key)?.let { key to it.savedAt } }
        val overflow = stamped.size - DISK_ACTION_ENTRIES_LIMIT
        if (overflow <= 0) return
        stamped
            .sortedBy { it.second }
            .take(overflow)
            .forEach { diskCache.remove(it.first) }
    }

    companion object {
        /** 内存层 TTL：目录三件套共用 1 小时 */
        const val MEMORY_TTL_MS: Long = 60 * 60 * 1000L

        /** 磁盘层新鲜期：6 小时内直接用，超过则先试网络 */
        const val DISK_TTL_MS: Long = 6 * 60 * 60 * 1000L

        /** 行动牌内存 LRU 条数上限 */
        const val MEMORY_ACTION_ENTRIES_LIMIT: Int = 12

        /** 行动牌磁盘条数上限（角色组合的数量不固定，必须封顶） */
        const val DISK_ACTION_ENTRIES_LIMIT: Int = 16

        /** commonConf 的缓存键。gigi:public: 前缀 ⇒ 登出时的 clearPrivateCache 不会误清公开目录 */
        const val CONF_KEY: String = "gigi:public:cardsquare:conf:v1"

        /** roles 的缓存键（同上，公开前缀） */
        const val ROLES_KEY: String = "gigi:public:cardsquare:roles:v1"

        /** decode 的 filter_type：服务端未剔除任何牌 */
        const val FILTER_TYPE_DEFAULT: String = "FT_DEFAULT"

        /** decode 的 filter_type：已剔除失效的卡牌（未知 id 为静默剔除，不置此标记） */
        const val FILTER_TYPE_INVALID_ITEM: String = "FT_INVALID_ITEM"

        /** decode 的 filter_type：已剔除与角色不匹配的天赋 / 共鸣 */
        const val FILTER_TYPE_INVALID_GROUP: String = "FT_INVALID_GROUP"

        /** 磁盘上不属于行动牌条目的键：[evictDiskActionsOverflow] 靠它区分固定键与角色组合键 */
        private val FIXED_DISK_KEYS = setOf(CONF_KEY, ROLES_KEY)

        /** actions 的缓存键：排序去重后的角色 id 逗号串；空组合（通用牌池）为 "none" */
        fun actionCacheKey(roleIds: Collection<Int>): String =
            roleIds.distinct().sorted().joinToString(",").ifEmpty { "none" }
    }
}

/** actions 请求体：三个筛选项恒为 null（只按角色组合取该组合的全集），role_ids 排序去重 */
private fun actionsRequestBody(roleIds: Collection<Int>): JsonObject = JsonObject(
    linkedMapOf<String, JsonElement>(
        "cost_id" to JsonNull,
        "tag_id" to JsonNull,
        "type_id" to JsonNull,
        "role_ids" to JsonArray(roleIds.distinct().sorted().map { JsonPrimitive(it) }),
    ),
)

/** encode 请求体：键序照契约（action_cards 在前），两个 id 列表原样保持入参顺序与重复 */
private fun encodeRequestBody(roleIds: List<Int>, actionIds: List<Int>): JsonObject = JsonObject(
    linkedMapOf<String, JsonElement>(
        "action_cards" to JsonArray(actionIds.map { JsonPrimitive(it) }),
        "role_cards" to JsonArray(roleIds.map { JsonPrimitive(it) }),
    ),
)

/**
 * 行动牌内存缓存（V57）：小型 LRU + 时间戳，纯 Kotlin（不依赖 android.util.LruCache ⇒ JVM 单测可直测）。
 * LinkedHashMap 的插入顺序即「最久未用 → 最近使用」：命中时先移除再插回队尾，队首恒为最久未用。
 */
internal class ActionMemoryCache(
    private val maxSize: Int,
    private val ttlMs: Long,
    private val now: () -> Long,
) {
    private class Entry(val value: CardsquareActionsData, val savedAt: Long)

    private val entries = LinkedHashMap<String, Entry>()

    @Synchronized
    fun get(key: String): CardsquareActionsData? {
        val entry = entries.remove(key) ?: return null
        if (now() - entry.savedAt >= ttlMs) return null // 过期：随上面的 remove 一并清掉
        entries[key] = entry
        return entry.value
    }

    @Synchronized
    fun put(key: String, value: CardsquareActionsData) {
        entries.remove(key)
        entries[key] = Entry(value, now())
        while (entries.size > maxSize) {
            entries.remove(entries.keys.first())
        }
    }
}
