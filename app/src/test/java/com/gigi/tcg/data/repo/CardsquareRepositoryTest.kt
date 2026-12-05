// V57 派单 A：卡牌广场仓库的双层缓存、请求体口径与草稿 id 串解析。
// 无 MockWebServer：stub transport + 假磁盘（内存 map）；时钟经 now 注入 ⇒ 内存 1 小时 / 磁盘 6 小时 /
// 淘汰上限的边界都靠推进假钟来断言，不依赖真实等待。

package com.gigi.tcg.data.repo

import com.gigi.tcg.data.api.API_ERROR_KIND_NETWORK
import com.gigi.tcg.data.api.ApiError
import com.gigi.tcg.data.api.CardsquareApi
import com.gigi.tcg.data.cache.CardsquareDiskEntry
import com.gigi.tcg.data.cache.CardsquareDiskStore
import com.gigi.tcg.data.cache.encodeIdList
import com.gigi.tcg.data.cache.parseIdList
import com.gigi.tcg.data.model.CardsquareCommonConfData
import com.gigi.tcg.domain.deck.DeckDraft
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

private val squareTestJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
    encodeDefaults = false
}

private val CONF_URL = CardsquareApi.url(CardsquareApi.ENDPOINT_COMMON_CONF)
private val ROLES_URL = CardsquareApi.url(CardsquareApi.ENDPOINT_ROLES)
private val ACTIONS_URL = CardsquareApi.url(CardsquareApi.ENDPOINT_ACTIONS)
private val DECODE_URL = CardsquareApi.url(CardsquareApi.ENDPOINT_DECODE)
private val ENCODE_URL = CardsquareApi.url(CardsquareApi.ENDPOINT_ENCODE)

private const val CONF_V1 =
    """{"role_element":[{"id":301,"name":"冰元素"}],"action_type":[{"id":2,"name":"装备牌"}],"action_tag":[],"action_cost":[]}"""
private const val CONF_V2 =
    """{"role_element":[{"id":301,"name":"冰元素"},{"id":302,"name":"水元素"}],"action_type":[],"action_tag":[],"action_cost":[]}"""
private const val ROLES_DATA =
    """{"roles":[{"basic":{"item_id":1101,"name":"甘雨","max_cnt":1},"element":301,"hp":12,"skill_cost":3}]}"""
private const val ACTIONS_DATA =
    """{"actions":[{"basic":{"item_id":311101,"name":"魔导绪论","wiki_url":"https://baike.mihoyo.com/ys/obc/content/5406/detail?x=1","max_cnt":2},"card_tag":["3","202"],"skill_element":"3","skill_value":2,"skill_element2":"","skill_value2":0,"energy_cost":0,"card_type":2}]}"""
private const val DECODE_ROLE_CARDS =
    """[{"basic":{"item_id":1101,"name":"甘雨"},"element":301,"hp":12,"skill_cost":3},""" +
        """{"basic":{"item_id":1102,"name":"迪奥娜"},"element":301,"hp":12,"skill_cost":3}]"""
private const val DECODE_ACTION_CARDS =
    """[{"basic":{"item_id":311101,"name":"魔导绪论"},"card_tag":["3"],"card_type":2},""" +
        """{"basic":{"item_id":311101,"name":"魔导绪论"},"card_tag":["3"],"card_type":2},""" +
        """{"basic":{"item_id":232101,"name":"冰元素共鸣"},"card_tag":["105"],"card_type":5}]"""

/** decode 的 data 段：两张角色牌 + 三张行动牌（含一张重复），服务端标记剔除了不匹配的牌 */
private const val DECODE_DATA =
    """{"role_cards":$DECODE_ROLE_CARDS,"action_cards":$DECODE_ACTION_CARDS,"has_filter":true,"filter_type":"FT_INVALID_GROUP"}"""

/** stub 传输：按 URL 回 data 段的 canned JSON；未登记的 URL 直接判测试写错；failure 非空时所有请求都抛它 */
private class SquareStubTransport : CardsquareTransport {
    val getCalls = mutableListOf<String>()
    val postCalls = mutableListOf<Pair<String, JsonObject>>()
    val routes = mutableMapOf<String, String>()
    var failure: ApiError? = null

    override suspend fun <T> get(url: String, serializer: KSerializer<T>): T {
        getCalls += url
        return deliver(url, serializer)
    }

    override suspend fun <T> post(url: String, body: JsonObject, serializer: KSerializer<T>): T {
        postCalls += url to body
        return deliver(url, serializer)
    }

    private fun <T> deliver(url: String, serializer: KSerializer<T>): T {
        failure?.let { throw it }
        val data = routes[url] ?: throw AssertionError("stub 未登记的 URL：$url")
        return squareTestJson.decodeFromString(serializer, data)
    }

    /** 打到某个端点的请求数（含失败的那一次） */
    fun callsTo(endpoint: String): Int =
        getCalls.count { it.endsWith(endpoint) } + postCalls.count { it.first.endsWith(endpoint) }
}

/** 假磁盘：内存 map；savedAt 取自与仓库同一口假钟，keys 保持插入顺序 */
private class SquareFakeDisk(private val clock: () -> Long) : CardsquareDiskStore {
    val entries = linkedMapOf<String, CardsquareDiskEntry>()
    val removed = mutableListOf<String>()
    var getCalls = 0

    override suspend fun get(key: String): CardsquareDiskEntry? {
        getCalls += 1
        return entries[key]
    }

    override suspend fun put(key: String, rawJson: String) {
        entries[key] = CardsquareDiskEntry(rawJson = rawJson, savedAt = clock())
    }

    override suspend fun remove(key: String) {
        entries.remove(key)
        removed += key
    }

    override suspend fun keys(): Set<String> = entries.keys.toSet()
}

private class SquareHarness {
    var nowMs = 1_000_000L
    val transport = SquareStubTransport()
    val disk = SquareFakeDisk { nowMs }
    val repo = CardsquareRepository(transport, disk, squareTestJson, now = { nowMs })

    /** 模拟 App 重启：同一块磁盘 + 全新的仓库（内存为空），共用假钟 */
    fun restartedRepo(): CardsquareRepository = CardsquareRepository(transport, disk, squareTestJson, now = { nowMs })
}

class CardsquareRepositoryTest {
    // ===== 双层缓存：目录三件套共用 =====

    @Test
    fun `目录首次走网络并回写磁盘，内存命中后不再请求`() = runTest {
        val h = SquareHarness()
        h.transport.routes[CONF_URL] = CONF_V1
        h.transport.routes[ROLES_URL] = ROLES_DATA

        val conf = h.repo.commonConf()
        val roles = h.repo.roles()

        assertFalse(conf.stale)
        assertEquals(listOf(301), conf.data.roleElement?.map { it.id })
        assertEquals("冰元素", conf.data.roleElement?.single()?.name)
        assertFalse(roles.stale)
        assertEquals("甘雨", roles.data.roles?.single()?.basic?.name)
        assertEquals(1, h.transport.callsTo("common_conf"))
        assertEquals(1, h.transport.callsTo("roles"))
        // 回写磁盘：落盘的是 data 段原始 JSON，能解码回同一份数据
        val rawConf = h.disk.entries[CardsquareRepository.CONF_KEY]?.rawJson
        assertNotNull("conf 未落盘", rawConf)
        assertEquals(conf.data, squareTestJson.decodeFromString(CardsquareCommonConfData.serializer(), rawConf!!))
        assertTrue(h.disk.entries.containsKey(CardsquareRepository.ROLES_KEY))

        // 内存命中：同一实例，既不请求也不读盘
        val diskReads = h.disk.getCalls
        assertSame(conf.data, h.repo.commonConf().data)
        assertSame(roles.data, h.repo.roles().data)
        assertEquals(1, h.transport.callsTo("common_conf"))
        assertEquals(1, h.transport.callsTo("roles"))
        assertEquals(diskReads, h.disk.getCalls)
    }

    @Test
    fun `磁盘 6 小时内命中不走网络并晋升内存`() = runTest {
        val h = SquareHarness()
        h.transport.routes[ROLES_URL] = ROLES_DATA
        h.repo.roles() // 灌盘
        h.nowMs += CardsquareRepository.DISK_TTL_MS - 1_000L // 5 小时 59 分 59 秒：仍在 6 小时内

        val restarted = h.restartedRepo() // 内存为空
        val diskReadsBefore = h.disk.getCalls
        val catalog = restarted.roles()

        assertFalse(catalog.stale)
        assertEquals("甘雨", catalog.data.roles?.single()?.basic?.name)
        assertEquals(1, h.transport.callsTo("roles"))
        assertEquals(diskReadsBefore + 1, h.disk.getCalls)
        // 晋升内存：再取一次既不读盘也不请求
        assertSame(catalog.data, restarted.roles().data)
        assertEquals(diskReadsBefore + 1, h.disk.getCalls)
    }

    @Test
    fun `目录内存条目满 1 小时即过期并回落磁盘而不请求`() = runTest {
        val h = SquareHarness()
        h.transport.routes[CONF_URL] = CONF_V1
        h.transport.routes[ACTIONS_URL] = ACTIONS_DATA
        h.repo.commonConf()
        h.repo.actionCards(listOf(1101))
        val diskReadsBefore = h.disk.getCalls
        h.nowMs += CardsquareRepository.MEMORY_TTL_MS // 恰好 1 小时 ⇒ TtlCache 与行动牌 LRU 都过期

        val conf = h.repo.commonConf()
        val actions = h.repo.actionCards(listOf(1101))

        assertFalse(conf.stale)
        assertFalse(actions.stale)
        assertEquals(listOf(301), conf.data.roleElement?.map { it.id })
        assertEquals("魔导绪论", actions.data.actions?.single()?.basic?.name)
        assertEquals(1, h.transport.callsTo("common_conf"))
        assertEquals(1, h.transport.callsTo("actions"))
        assertEquals(diskReadsBefore + 2, h.disk.getCalls)
    }

    @Test
    fun `磁盘满 6 小时即过期，网络成功时取新数据并刷新磁盘时间戳`() = runTest {
        val h = SquareHarness()
        h.transport.routes[CONF_URL] = CONF_V1
        h.repo.commonConf()
        val firstSavedAt = h.disk.entries.getValue(CardsquareRepository.CONF_KEY).savedAt
        h.nowMs += CardsquareRepository.DISK_TTL_MS // 恰好 6 小时 ⇒ 过期
        h.transport.routes[CONF_URL] = CONF_V2
        val restarted = h.restartedRepo()

        val refreshed = restarted.commonConf()

        assertFalse(refreshed.stale)
        assertEquals(2, refreshed.data.roleElement?.size)
        assertEquals(2, h.transport.callsTo("common_conf"))
        val entry = h.disk.entries.getValue(CardsquareRepository.CONF_KEY)
        assertTrue(entry.savedAt > firstSavedAt)
        assertEquals(h.nowMs, entry.savedAt)
    }

    @Test
    fun `磁盘过期且网络失败时回落旧数据并标 stale`() = runTest {
        val h = SquareHarness()
        h.transport.routes[CONF_URL] = CONF_V1
        val seeded = h.repo.commonConf()
        h.nowMs += CardsquareRepository.DISK_TTL_MS + 1_000L // 过期
        val restarted = h.restartedRepo()
        h.transport.failure = ApiError(API_ERROR_KIND_NETWORK, "网络请求失败")

        val catalog = restarted.commonConf()

        assertTrue(catalog.stale)
        assertEquals(seeded.data, catalog.data) // 数据为旧值
        assertEquals(2, h.transport.callsTo("common_conf")) // 灌盘 1 次 + 失败的刷新 1 次
        // stale 回落不进内存：下次仍会重试网络，失败后继续给旧值（不会把过期数据洗成新鲜数据）
        assertTrue(restarted.commonConf().stale)
        assertEquals(3, h.transport.callsTo("common_conf"))
    }

    @Test
    fun `磁盘也没有旧数据时原样抛出错误`() = runTest {
        val h = SquareHarness()
        val failure = ApiError(API_ERROR_KIND_NETWORK, "网络请求失败")
        h.transport.failure = failure

        try {
            h.repo.commonConf()
            fail("expected ApiError")
        } catch (e: ApiError) {
            assertSame(failure, e)
        }
    }

    @Test
    fun `force 刷新失败时同样回落磁盘旧数据`() = runTest {
        val h = SquareHarness()
        h.transport.routes[CONF_URL] = CONF_V1
        h.repo.commonConf()
        h.transport.failure = ApiError(API_ERROR_KIND_NETWORK, "网络请求失败")

        val catalog = h.repo.commonConf(force = true)

        assertTrue(catalog.stale)
        assertEquals(listOf(301), catalog.data.roleElement?.map { it.id })
        assertEquals(2, h.transport.callsTo("common_conf"))
    }

    @Test
    fun `force 跳过内存与磁盘两层直接请求网络并回写`() = runTest {
        val h = SquareHarness()
        h.transport.routes[CONF_URL] = CONF_V1
        h.repo.commonConf() // 内存 + 磁盘都是 V1
        val diskReads = h.disk.getCalls
        h.transport.routes[CONF_URL] = CONF_V2

        val refreshed = h.repo.commonConf(force = true)

        assertFalse(refreshed.stale)
        assertEquals(2, refreshed.data.roleElement?.size)
        assertEquals(2, h.transport.callsTo("common_conf"))
        assertEquals("force 不读盘", diskReads, h.disk.getCalls)
        // 回写后两层都是新值：之后普通读取不再请求
        assertSame(refreshed.data, h.repo.commonConf().data)
        assertEquals(2, h.transport.callsTo("common_conf"))
    }

    @Test
    fun `并发同键请求只打一次网络且拿到同一份数据`() = runTest {
        val h = SquareHarness()
        h.transport.routes[CONF_URL] = CONF_V1

        val catalogs = (1..8).map { async { h.repo.commonConf() } }.awaitAll()

        assertEquals(1, h.transport.callsTo("common_conf"))
        catalogs.forEach { assertSame(catalogs.first().data, it.data) }
    }

    // ===== actions：缓存键 / 请求体 / 两层上限 =====

    @Test
    fun `actionCacheKey 排序去重且空组合为 none`() {
        assertEquals("none", CardsquareRepository.actionCacheKey(emptyList()))
        assertEquals("1101", CardsquareRepository.actionCacheKey(listOf(1101)))
        assertEquals("1101,1102,1103", CardsquareRepository.actionCacheKey(listOf(1103, 1101, 1102, 1101)))
    }

    @Test
    fun `actionCards 请求体的空筛选与排序去重角色 id 并按角色组合缓存`() = runTest {
        val h = SquareHarness()
        h.transport.routes[ACTIONS_URL] = ACTIONS_DATA

        val first = h.repo.actionCards(listOf(1103, 1101, 1103))

        assertFalse(first.stale)
        assertEquals("魔导绪论", first.data.actions?.single()?.basic?.name)
        val (url, body) = h.transport.postCalls.single()
        assertEquals(ACTIONS_URL, url)
        assertEquals(listOf("cost_id", "tag_id", "type_id", "role_ids"), body.keys.toList())
        assertTrue(body["cost_id"] is JsonNull && body["tag_id"] is JsonNull && body["type_id"] is JsonNull)
        assertEquals("""{"cost_id":null,"tag_id":null,"type_id":null,"role_ids":[1101,1103]}""", body.toString())
        assertTrue("磁盘键 = actionCacheKey", h.disk.entries.containsKey("1101,1103"))

        // 同一组合换了顺序 / 去重后仍命中内存，不再请求
        assertSame(first.data, h.repo.actionCards(listOf(1101, 1103)).data)
        assertEquals(1, h.transport.postCalls.size)

        // 空组合（通用牌池）的键为 none
        h.repo.actionCards(emptyList())
        assertEquals("""{"cost_id":null,"tag_id":null,"type_id":null,"role_ids":[]}""", h.transport.postCalls[1].second.toString())
        assertTrue(h.disk.entries.containsKey("none"))
    }

    @Test
    fun `actions 磁盘超过 16 条时按写入时间淘汰最旧且不动固定键`() = runTest {
        val h = SquareHarness()
        h.transport.routes[ACTIONS_URL] = ACTIONS_DATA
        h.transport.routes[CONF_URL] = CONF_V1
        h.repo.commonConf() // 固定键也落了盘
        val limit = CardsquareRepository.DISK_ACTION_ENTRIES_LIMIT

        // 17 种角色组合，每轮推进 1 分钟 ⇒ savedAt 严格递增
        repeat(limit + 1) { i ->
            h.nowMs += 60_000L
            h.repo.actionCards(listOf(2000 + i))
        }

        val actionKeys = h.disk.entries.keys.filter { it !in listOf(CardsquareRepository.CONF_KEY, CardsquareRepository.ROLES_KEY) }
        assertEquals(limit, actionKeys.size)
        assertFalse(actionKeys.contains("2000")) // 最旧
        assertTrue(actionKeys.contains("2016")) // 最新
        assertEquals(listOf("2000"), h.disk.removed)
        assertTrue("固定键不得被当作行动牌条目淘汰", h.disk.entries.containsKey(CardsquareRepository.CONF_KEY))
    }

    @Test
    fun `actions 内存最多 12 条且淘汰的是最久未用的一条`() = runTest {
        val h = SquareHarness()
        h.transport.routes[ACTIONS_URL] = ACTIONS_DATA
        val limit = CardsquareRepository.MEMORY_ACTION_ENTRIES_LIMIT

        // 先装 6 个组合，再回访第 1 个（续命），然后一直装到第 13 个
        repeat(6) { i -> h.repo.actionCards(listOf(3001 + i)) }
        h.repo.actionCards(listOf(3001))
        repeat(limit - 5) { i -> h.repo.actionCards(listOf(3007 + i)) }
        assertEquals(limit + 1, h.transport.postCalls.size)
        val diskReadsBefore = h.disk.getCalls

        // 续命过的 3001 仍在内存：不读盘不请求
        h.repo.actionCards(listOf(3001))
        assertEquals(diskReadsBefore, h.disk.getCalls)
        // 最久未用的 3002 被淘汰 ⇒ 回落磁盘（6 小时内 ⇒ 不请求）
        h.repo.actionCards(listOf(3002))
        assertEquals(diskReadsBefore + 1, h.disk.getCalls)
        assertEquals(limit + 1, h.transport.postCalls.size)
    }

    // ===== decode / encode：不缓存 =====

    @Test
    fun `encodeCode 请求体键名与顺序照契约且保持入参原样`() = runTest {
        val h = SquareHarness()
        h.transport.routes[ENCODE_URL] = """{"code":"SHARECODE"}"""

        val code = h.repo.encodeCode(roleIds = listOf(1103, 1101), actionIds = listOf(311102, 311101, 311101))

        assertEquals("SHARECODE", code)
        val (url, body) = h.transport.postCalls.single()
        assertEquals(ENCODE_URL, url)
        assertEquals(listOf("action_cards", "role_cards"), body.keys.toList())
        assertEquals("""{"action_cards":[311102,311101,311101],"role_cards":[1103,1101]}""", body.toString())
        assertTrue("encode 不落盘", h.disk.entries.isEmpty())
        assertEquals("encode 不读盘", 0, h.disk.getCalls)
        // 再调一次仍是新请求（不缓存）
        h.repo.encodeCode(roleIds = listOf(1101), actionIds = listOf(311101))
        assertEquals(2, h.transport.postCalls.size)
    }

    @Test
    fun `encodeCode 在 retcode 为 0 但缺 code 时抛 network 口径的 ApiError`() = runTest {
        val h = SquareHarness()
        h.transport.routes[ENCODE_URL] = """{}"""
        try {
            h.repo.encodeCode(roleIds = listOf(1101), actionIds = listOf(311101))
            fail("expected ApiError")
        } catch (e: ApiError) {
            assertEquals(API_ERROR_KIND_NETWORK, e.kind)
            assertEquals("响应数据缺失", e.message)
        }
        // 空白 code 同样算缺失
        h.transport.routes[ENCODE_URL] = """{"code":""}"""
        try {
            h.repo.encodeCode(roleIds = listOf(1101), actionIds = listOf(311101))
            fail("expected ApiError")
        } catch (e: ApiError) {
            assertEquals(API_ERROR_KIND_NETWORK, e.kind)
        }
    }

    @Test
    fun `decodeCode 请求体只带 code 且不读不写缓存`() = runTest {
        val h = SquareHarness()
        h.transport.routes[DECODE_URL] = DECODE_DATA
        val code = "A".repeat(68)

        val decoded = h.repo.decodeCode(code)

        assertEquals(listOf(1101, 1102), decoded.roleCards?.mapNotNull { it.basic?.itemId })
        assertEquals(listOf(311101, 311101, 232101), decoded.actionCards?.mapNotNull { it.basic?.itemId }) // 含重复
        assertEquals(true, decoded.hasFilter)
        assertEquals("FT_INVALID_GROUP", decoded.filterType)
        val (url, body) = h.transport.postCalls.single()
        assertEquals(DECODE_URL, url)
        assertEquals(listOf("code"), body.keys.toList())
        assertEquals("""{"code":"$code"}""", body.toString())
        assertEquals(0, h.disk.getCalls)
        assertTrue(h.disk.entries.isEmpty())
    }

    // ===== 草稿存储的纯函数（DeckDraftStore 本身需要 Android 环境，只测解析 / 编码）=====

    @Test
    fun `草稿 id 逗号串解析与编码往返`() {
        assertEquals(listOf(1101, 1102), parseIdList("1101,1102"))
        assertEquals(listOf(311101, 311101), parseIdList("311101,311101")) // 重复与顺序原样保留
        assertEquals(listOf(Int.MAX_VALUE), parseIdList("2147483647"))
        assertEquals(emptyList<Int>(), parseIdList(null))
        assertEquals(emptyList<Int>(), parseIdList(""))
        // 任一片段不合法 ⇒ 整体回落空，不做局部修复
        assertEquals(emptyList<Int>(), parseIdList("1101,abc"))
        assertEquals(emptyList<Int>(), parseIdList("1101,,1102"))
        assertEquals(emptyList<Int>(), parseIdList("1101, 1102"))
        assertEquals(emptyList<Int>(), parseIdList("-1")) // 卡牌 id 不为负
        assertEquals(emptyList<Int>(), parseIdList("2147483648")) // 越界（Int.MAX_VALUE + 1）

        assertEquals("1101,1102", encodeIdList(listOf(1101, 1102)))
        assertEquals("", encodeIdList(emptyList()))

        val draft = DeckDraft(roleIds = listOf(1101, 1102), actionIds = listOf(311101, 311101, 232101))
        val restored = DeckDraft(
            roleIds = parseIdList(encodeIdList(draft.roleIds)),
            actionIds = parseIdList(encodeIdList(draft.actionIds)),
        )
        assertEquals(draft, restored)
    }
}
