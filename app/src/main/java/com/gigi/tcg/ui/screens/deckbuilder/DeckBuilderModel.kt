// 组牌器的卡牌资料与纯映射（V57）：把卡牌广场三处响应（roles / actions / decode）里的卡牌对象
// 归一成界面用的 DeckCard，并给出「decode 响应 → 草稿 + 卡牌资料」的归一入口。
// 本文件不碰 Compose 与 android.*，纯函数在 JVM 单测里直接调（工程无 Robolectric）。

package com.gigi.tcg.ui.screens.deckbuilder

import com.gigi.tcg.data.api.ApiError
import com.gigi.tcg.data.model.CardsquareActionCard
import com.gigi.tcg.data.model.CardsquareDecodeData
import com.gigi.tcg.data.model.CardsquareRole
import com.gigi.tcg.data.model.GcgDeck
import com.gigi.tcg.data.model.GcgDeckCard
import com.gigi.tcg.data.model.WikiChannelNode
import com.gigi.tcg.data.repo.CardsquareRepository
import com.gigi.tcg.domain.deck.ActionCardRef
import com.gigi.tcg.domain.deck.DeckDraft
import com.gigi.tcg.domain.deck.DeckImportResult
import com.gigi.tcg.domain.deck.ImportCard
import com.gigi.tcg.domain.deck.RoleRef
import com.gigi.tcg.domain.deck.actionStacks
import com.gigi.tcg.domain.deck.cardPoolThumbUrl
import com.gigi.tcg.domain.deck.cardThumbUrl
import com.gigi.tcg.domain.deck.filterActionCards
import com.gigi.tcg.domain.deck.filterActionCardsMulti
import com.gigi.tcg.domain.deck.filterRoles
import com.gigi.tcg.domain.deck.filterRolesMulti
import com.gigi.tcg.domain.deck.importDeck
import com.gigi.tcg.domain.deck.isDeckComplete
import com.gigi.tcg.domain.deck.maxCopiesOf
import com.gigi.tcg.domain.deck.wikiContentId
import com.gigi.tcg.domain.stripTitleSuffix
import net.sourceforge.pinyin4j.PinyinHelper
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** 官方分享码定长 68 字符（33 个 12bit id + 盐字节 = 51 字节的 Base64）；首尾空白不计 */
internal const val SHARE_CODE_LENGTH = 68

/**
 * 官方 decode 对「无法识别的码」返回的业务码。
 * 🔴 实测（2026-12-05）：合法码截短一位 → `retcode=-501111`「无法识别，请重新输入」且 data 为 null；
 * 但 68 个相同字符的「假码」会返回 retcode=0 + 空牌组 ⇒ 无法识别有两种形态，见 [isUnrecognizedCodeError]
 * 与 domain 的 `importDeck`（空角色即 NotRecognized）。
 */
internal const val UNRECOGNIZED_CODE_RETCODE = -501111

/**
 * 组牌器用到的卡牌资料：名称 / 缩略图 / 详情入口 / 张数上限。
 * 来源是 roles、actions 与 decode 响应的并集；草稿里查不到资料的 id 由 [unknownDeckCard] 占位。
 */
internal data class DeckCard(
    val id: Int,
    val name: String?,
    val thumbUrl: String?,
    /** 卡池专用 320×550 缩略图；抽屉 / 导出继续用 [thumbUrl]（160×275） */
    val poolThumbUrl: String? = thumbUrl,
    val wikiContentId: Long?,
    val maxCount: Int,
    val isRole: Boolean,
    val element: Int? = null,
    val cardType: Int? = null,
    val primaryTag: String? = null,
    val cost: Int? = null,
    /** 完整 card_tag；天赋牌要判断「任意一个标签是 6」，不能只看 primaryTag */
    val tags: List<String> = emptyList(),
) {
    /** 官方天赋牌：装备牌 + card_tag 包含 6（凯亚 / 迪奥娜 / 甘雨各一张） */
    val isTalent: Boolean get() = cardType == 2 && tags.contains("6")
}

/** 张数上限直接走 domain 的唯一口径（缺失 / 非正按默认 2，见 `maxCopiesOf`） */
internal fun normalizedMaxCount(maxCnt: Int?): Int = maxCopiesOf(maxCnt)

internal fun CardsquareRole.toDeckCard(): DeckCard? {
    val basic = basic ?: return null
    val id = basic.itemId ?: return null
    return DeckCard(
        id = id,
        name = basic.name,
        thumbUrl = cardThumbUrl(basic.icon),
        poolThumbUrl = cardPoolThumbUrl(basic.icon),
        wikiContentId = wikiContentId(basic.wikiUrl),
        maxCount = normalizedMaxCount(basic.maxCnt),
        isRole = true,
        element = element,
    )
}

internal fun CardsquareActionCard.toDeckCard(): DeckCard? {
    val basic = basic ?: return null
    val id = basic.itemId ?: return null
    return DeckCard(
        id = id,
        name = basic.name,
        thumbUrl = cardThumbUrl(basic.icon),
        poolThumbUrl = cardPoolThumbUrl(basic.icon),
        wikiContentId = wikiContentId(basic.wikiUrl),
        maxCount = normalizedMaxCount(basic.maxCnt),
        isRole = false,
        cardType = cardType,
        primaryTag = cardTag?.firstOrNull(),
        cost = skillValue,
        tags = cardTag.orEmpty(),
    )
}

/** 资料缺失的卡（目录还没拿到、或该 id 已下线）：只有 id，界面画「未知卡牌」占位 */
internal fun unknownDeckCard(id: Int): DeckCard =
    DeckCard(id = id, name = null, thumbUrl = null, wikiContentId = null, maxCount = maxCopiesOf(null), isRole = false)

internal fun hasCards(draft: DeckDraft): Boolean = draft.roleIds.isNotEmpty() || draft.actionIds.isNotEmpty()

/**
 * 图鉴索引（V61）：除了角色名 → content id，还带出图鉴列表顺序与角色武器 / 阵营。
 * 角色 / 行动牌两个频道的列表都是新 → 旧；[roleRank] / [actionRank] 存的是原始列表下标（0 = 最新），
 * 排序时用「下标大的在前」得到旧 → 新。没有匹配到的牌不在这两张表里，排到各分区末尾。
 */
internal data class RoleWikiMeta(val weapon: String? = null, val camp: String? = null)

internal data class WikiCardIndex(
    val nameToContentId: Map<String, Long> = emptyMap(),
    val roleRank: Map<String, Int> = emptyMap(),
    val actionRank: Map<String, Int> = emptyMap(),
    val roleMeta: Map<String, RoleWikiMeta> = emptyMap(),
)

private val wikiJson = Json { ignoreUnknownKeys = true }

/** 图鉴 `ext` 里的 c_{channel}.filter.text 是「JSON 字符串里的 JSON 数组」，两段都要解析 */
private fun filterTags(ext: String?, channelId: Int): List<String> {
    val root = runCatching { wikiJson.parseToJsonElement(ext.orEmpty()).jsonObject }.getOrNull() ?: return emptyList()
    val channel = root["c_$channelId"]?.jsonObject ?: return emptyList()
    val text = channel["filter"]?.jsonObject?.get("text") ?: return emptyList()
    val array = when (text) {
        is JsonArray -> text
        else -> runCatching { wikiJson.parseToJsonElement(text.jsonPrimitive.contentOrNull.orEmpty()).jsonArray }
            .getOrNull() ?: return emptyList()
    }
    return array.mapNotNull { it.jsonPrimitive.contentOrNull }
}

private fun roleMetaOf(ext: String?): RoleWikiMeta? {
    val tags = filterTags(ext, channelId = 233)
    val weapon = tags.firstOrNull { it.startsWith("武器/") }?.substringAfter("武器/")?.takeIf { it.isNotBlank() }
    val camp = tags.firstOrNull { it.startsWith("阵营/") }?.substringAfter("阵营/")?.takeIf { it.isNotBlank() }
    return if (weapon == null && camp == null) null else RoleWikiMeta(weapon = weapon, camp = camp)
}

/**
 * 遍历图鉴频道树，一次产出四张表。`roleRank` / `actionRank` 只在对应频道的第一个 list 里累计下标；
 * 同一标题重复出现时保留先出现的一个（图鉴里正常不会重复）。
 */
internal fun buildWikiIndex(nodes: List<WikiChannelNode>): WikiCardIndex {
    val nameToContentId = LinkedHashMap<String, Long>()
    val roleRank = LinkedHashMap<String, Int>()
    val actionRank = LinkedHashMap<String, Int>()
    val roleMeta = LinkedHashMap<String, RoleWikiMeta>()
    var roleOrder = 0
    var actionOrder = 0

    fun visit(node: WikiChannelNode) {
        val channelId = node.id
        node.list.orEmpty().forEach { entry ->
            val rawTitle = entry.title?.trim().orEmpty()
            if (rawTitle.isEmpty()) return@forEach
            val name = stripTitleSuffix(rawTitle).trim()
            val id = entry.contentId?.toLong() ?: return@forEach
            if (name.isEmpty()) return@forEach
            nameToContentId.putIfAbsent(name, id)

            when (channelId) {
                233 -> {
                    if (name !in roleRank) roleRank[name] = roleOrder++
                    roleMetaOf(entry.ext)?.let { meta ->
                        roleMeta.putIfAbsent(name, meta)
                        // 芙宁娜图鉴拆成「·芒」「·荒」两条，组牌器角色池只有无后缀的「芙宁娜」。
                        // 两个形态的武器 / 阵营相同，取先出现的一条即可（元素由角色接口本身提供）。
                        if (name.startsWith("芙宁娜·")) {
                            nameToContentId.putIfAbsent("芙宁娜", id)
                            roleMeta.putIfAbsent("芙宁娜", meta)
                            roleRank.putIfAbsent("芙宁娜", roleRank[name] ?: 0)
                        }
                    }
                }
                234 -> if (name !in actionRank) actionRank[name] = actionOrder++
            }
        }
        node.children.orEmpty().forEach(::visit)
    }
    nodes.forEach(::visit)
    return WikiCardIndex(
        nameToContentId = nameToContentId,
        roleRank = roleRank,
        actionRank = actionRank,
        roleMeta = roleMeta,
    )
}

internal fun buildWikiNameIndex(nodes: List<WikiChannelNode>): Map<String, Long> =
    buildWikiIndex(nodes).nameToContentId

/** 角色牌按名称查图鉴索引；行动牌仍只用自身 `wiki_url` 的 content id */
internal fun DeckBuilderUiState.wikiId(card: DeckCard): Long? =
    card.wikiContentId ?: if (card.isRole) card.name?.let(roleWikiIndex::get) else null

// ---- V61 卡池筛选 / 排序：把 DeckCard 映到 domain 的最小字段，再复用同一套筛选规则（单一真值） ----

internal fun DeckCard.toRoleRef(meta: RoleWikiMeta? = null): RoleRef =
    RoleRef(id = id, element = element, weapon = meta?.weapon, camp = meta?.camp)

internal fun DeckCard.toActionCardRef(): ActionCardRef =
    ActionCardRef(id = id, cardType = cardType, primaryTag = primaryTag, cost = cost)

/** 角色池按元素筛选（null = 不限），保持入参顺序；V61 的多维筛选走 [filterRolePoolMulti] */
internal fun filterRolePool(pool: List<DeckCard>, elementId: Int?): List<DeckCard> {
    val ids = filterRoles(pool.map { it.toRoleRef() }, elementId).mapTo(HashSet()) { it.id }
    return pool.filter { it.id in ids }
}

/** 角色池多维筛选：同维度 OR、跨维度 AND，空集合 = 该维度不限 */
internal fun filterRolePoolMulti(
    pool: List<DeckCard>,
    elementIds: Set<Int>,
    weapons: Set<String>,
    camps: Set<String>,
    meta: Map<String, RoleWikiMeta>,
): List<DeckCard> {
    val ids = filterRolesMulti(
        pool.map { it.toRoleRef(meta[it.name]) },
        elementIds,
        weapons,
        camps,
    ).mapTo(HashSet()) { it.id }
    return pool.filter { it.id in ids }
}

/** 行动牌池按类型 / 标签 / 花费筛选（null = 该维度不限，三条件 AND），保持入参顺序 */
internal fun filterActionPool(pool: List<DeckCard>, typeId: Int?, tagId: Int?, costId: Int?): List<DeckCard> {
    val ids = filterActionCards(pool.map { it.toActionCardRef() }, typeId, tagId, costId).mapTo(HashSet()) { it.id }
    return pool.filter { it.id in ids }
}

/** 行动牌多维筛选：同维度 OR、跨维度 AND，空集合 = 该维度不限 */
internal fun filterActionPoolMulti(
    pool: List<DeckCard>,
    typeIds: Set<Int>,
    tagIds: Set<Int>,
    costIds: Set<Int>,
): List<DeckCard> {
    val ids = filterActionCardsMulti(pool.map { it.toActionCardRef() }, typeIds, tagIds, costIds)
        .mapTo(HashSet()) { it.id }
    return pool.filter { it.id in ids }
}

// ---- V61 卡池搜索 / 排序 ----

/**
 * 排序只有两档：默认（角色按元素 / 行动牌按类型大区 + 推出时间）与首字母。
 * 原来的花费 / 名称 / 类型下拉整体废弃；默认排序已经承担「聚簇」职责。
 */
internal enum class DeckSort { Default, Initial }

/** 名称子串匹配（trim + 忽略大小写）；空查询视为全部命中 */
internal fun matchesCardQuery(name: String?, query: String): Boolean {
    val needle = query.trim()
    if (needle.isEmpty()) return true
    val cardName = name ?: return false
    if (cardName.contains(needle, ignoreCase = true)) return true
    // V67：拼音 / 首字母。全拼用 contains（kai、kaiya 都能命中「凯亚」），
    // 首字母只认前缀（ky 命中，单个 y 不会因为第二个字的首字母而误命中）。
    val latin = needle.lowercase().filterNot { it.isWhitespace() }
    if (latin.isEmpty()) return true
    if (latin.any { it !in 'a'..'z' && it !in '0'..'9' }) return false
    return matchesLatinQuery(cardNameKeys(cardName), latin)
}

/** 角色池按名称搜索，保持入参顺序 */
internal fun searchRolePool(pool: List<DeckCard>, query: String): List<DeckCard> =
    if (query.isBlank()) pool else pool.filter { matchesCardQuery(it.name, query) }

/** 行动牌池按名称搜索，保持入参顺序 */
internal fun searchActionPool(pool: List<DeckCard>, query: String): List<DeckCard> =
    if (query.isBlank()) pool else pool.filter { matchesCardQuery(it.name, query) }

/**
 * 名称检索键（V67）：一次算出「逐字读音 / 全拼 / 首字母串 / 排序首字母」，搜索与排序共用，按名字缓存。
 * 600 张行动牌首次切「首字母」排序、或首次输入拼音时不再重复调 pinyin4j（那一次同步计算在 K30 上约 100ms+，
 * 正是「排序切换卡一下」的来源之一；卡池到了之后由 ViewModel 在后台预热）。
 *
 * 逐字读音保留**多音字的全部读法**：pinyin4j 返回的第一个读音不一定是常用音（「给」返回 ji，不是 gei），
 * 只取第一个会让「交给我吧」搜 jgw / jiaogei 都落空。
 */
internal data class CardNameKeys(
    /** 每个字符的可读音节：汉字是它的全部读音，拉丁字母 / 数字是自身，标点为空（不参与拼音匹配） */
    val syllables: List<List<String>>,
    /** 逐字全拼（取第一个读音，去声调、ü→v），「凯亚」→ kaiya；排序键用 */
    val full: String,
    /** 逐字首字母（取第一个读音），「凯亚」→ ky */
    val initials: String,
    /** 排序用首字母：第一个汉字的首字母，没有汉字才回落第一个拉丁字母，都没有记 # */
    val initial: String,
)

private val EMPTY_NAME_KEYS = CardNameKeys(syllables = emptyList(), full = "", initials = "", initial = "#")

private val nameKeysCache = java.util.concurrent.ConcurrentHashMap<String, CardNameKeys>()

internal fun cardNameKeys(name: String?): CardNameKeys {
    val text = name?.trim().orEmpty()
    if (text.isEmpty()) return EMPTY_NAME_KEYS
    return nameKeysCache.getOrPut(text) { computeNameKeys(text) }
}

private fun normalizePinyin(raw: String): String =
    raw.filterNot(Char::isDigit).lowercase().replace("u:", "v").replace('ü', 'v')

/** 汉字的全部读音（去声调、归一 ü）；查不到时返回空表 */
private fun hanyuPinyin(ch: Char): List<String> =
    runCatching { PinyinHelper.toHanyuPinyinStringArray(ch) }.getOrNull()
        ?.map { normalizePinyin(it) }
        ?.filter { it.isNotEmpty() }
        ?.distinct()
        .orEmpty()

private fun computeNameKeys(text: String): CardNameKeys {
    val syllables = ArrayList<List<String>>(text.length)
    val full = StringBuilder()
    val initials = StringBuilder()
    var firstHanInitial: Char? = null
    var firstLatin: Char? = null
    for (ch in text) {
        when {
            ch.code in 0x4E00..0x9FFF -> {
                val readings = hanyuPinyin(ch)
                if (readings.isNotEmpty()) {
                    syllables += readings
                    val first = readings.first()
                    full.append(first)
                    initials.append(first.first())
                    if (firstHanInitial == null) firstHanInitial = first.first()
                } else {
                    syllables += listOf(ch.toString())
                    full.append(ch)
                    initials.append(ch)
                }
            }
            ch.isLetterOrDigit() -> {
                val lower = ch.lowercaseChar().toString()
                syllables += listOf(lower)
                full.append(lower)
                if (lower[0] in 'a'..'z') {
                    initials.append(lower)
                    if (firstLatin == null) firstLatin = lower[0]
                }
            }
            // 引号 / 括号 / 间隔号 / 空白：不进音节表，拼音匹配时直接跳过
        }
    }
    val initial = when {
        firstHanInitial != null -> firstHanInitial.uppercaseChar().toString()
        firstLatin != null -> firstLatin.uppercaseChar().toString()
        else -> "#"
    }
    return CardNameKeys(
        syllables = syllables,
        full = full.toString(),
        initials = initials.toString(),
        initial = initial,
    )
}

/**
 * 拉丁输入按「整名逐字消费」匹配：全拼（kaiya / kai）与首字母（ky）分开走，
 * 多音字在每个位置并列尝试，所以 jgw 与 jiaogei 都能命中「交给我吧」（给 = ji / gei）。
 */
private fun matchesLatinQuery(keys: CardNameKeys, query: String): Boolean =
    consumeSyllables(keys.syllables, query, initialsOnly = false) ||
        consumeSyllables(keys.syllables, query, initialsOnly = true)

private fun consumeSyllables(
    syllables: List<List<String>>,
    query: String,
    initialsOnly: Boolean,
): Boolean {
    if (syllables.isEmpty()) return false
    var reachable = BooleanArray(query.length + 1).also { it[0] = true }
    for (cell in syllables) {
        val alternatives = if (initialsOnly) cell.map { it.first().toString() }.distinct() else cell
        if (alternatives.isEmpty()) continue
        val next = BooleanArray(query.length + 1)
        var any = false
        for (pos in 0..query.length) {
            if (!reachable[pos]) continue
            val remaining = query.substring(pos)
            for (alt in alternatives) {
                if (alt.isEmpty()) continue
                when {
                    query.startsWith(alt, pos) -> {
                        next[pos + alt.length] = true
                        any = true
                    }
                    // 查询停在音节中间（kai / ka 之于 kaiya）同样算前缀命中，不必等整名消费完
                    remaining.isNotEmpty() && alt.startsWith(remaining) -> {
                        next[query.length] = true
                        any = true
                    }
                }
            }
        }
        if (!any) return false
        reachable = next
        // 已经吃完整段查询：名字后面还有字不影响「前缀命中的搜索结果」
        if (reachable[query.length]) return true
    }
    return reachable[query.length]
}

/** 中文名首字母（S1）：第一个汉字的首字母；没有汉字才回落第一个拉丁字母；都没有归 `#`（排 A-Z 之后） */
internal fun pinyinInitial(name: String?): String = cardNameKeys(name).initial

/** 同一首字母内的次序键：逐字全拼（去声调），「艾琳」ailin 与「阿伽娅」ajiaya 靠它区分 */
internal fun pinyinSortKey(name: String?): String = cardNameKeys(name).full

private val initialComparator: Comparator<DeckCard> =
    compareBy<DeckCard> { pinyinInitial(it.name) }
        .thenBy { pinyinSortKey(it.name) }
        .thenBy { it.name.orEmpty() }
        .thenBy { it.id }

private fun releaseComparator(rank: Map<String, Int>): Comparator<DeckCard> =
    Comparator<DeckCard> { a, b ->
        val rankA = a.name?.let(rank::get)
        val rankB = b.name?.let(rank::get)
        when {
            rankA != null && rankB != null -> rankB.compareTo(rankA)
            rankA != null -> -1
            rankB != null -> 1
            else -> 0
        }
    }.thenBy { it.name.orEmpty() }.thenBy { it.id }

private val ROLE_ELEMENT_ORDER = listOf(301, 302, 303, 304, 305, 306, 307)

/** 角色默认分区：元素顺序固定 301..307，未知元素排最后；每个分区内部旧 → 新 */
internal data class RolePoolGroup(val element: Int?, val cards: List<DeckCard>)

internal fun rolePoolGroups(
    pool: List<DeckCard>,
    sort: DeckSort,
    rank: Map<String, Int>,
): List<RolePoolGroup> {
    if (sort == DeckSort.Initial) return listOf(RolePoolGroup(element = null, cards = pool.sortedWith(initialComparator)))
    return pool.groupBy { it.element }
        .toList()
        .sortedWith(
            compareBy(
                { (element, _) -> ROLE_ELEMENT_ORDER.indexOf(element).takeIf { it >= 0 } ?: Int.MAX_VALUE },
                { (element, _) -> element ?: Int.MAX_VALUE },
            ),
        )
        .map { (element, cards) -> RolePoolGroup(element, cards.sortedWith(releaseComparator(rank))) }
}

/** 行动牌默认分区：天赋牌最前（不受 card_type 分区限制）→ 装备 → 支援 → 事件 → 未知 */
internal enum class ActionSection { Talent, Equipment, Support, Event, Other }

internal fun actionSectionOf(card: DeckCard): ActionSection = when {
    card.isTalent -> ActionSection.Talent
    card.cardType == 2 -> ActionSection.Equipment
    card.cardType == 6 -> ActionSection.Support
    card.cardType == 5 -> ActionSection.Event
    else -> ActionSection.Other
}

internal data class ActionPoolGroup(val section: ActionSection?, val cards: List<DeckCard>)

internal fun actionPoolGroups(
    pool: List<DeckCard>,
    sort: DeckSort,
    rank: Map<String, Int>,
): List<ActionPoolGroup> {
    if (sort == DeckSort.Initial) return listOf(ActionPoolGroup(section = null, cards = pool.sortedWith(initialComparator)))
    return pool.groupBy(::actionSectionOf)
        .toList()
        .sortedBy { (section, _) -> section.ordinal }
        .map { (section, cards) -> ActionPoolGroup(section, cards.sortedWith(releaseComparator(rank))) }
}

/** 角色池排序（扁平结果，UI 分区标题走 [rolePoolGroups]） */
internal fun sortRolePool(pool: List<DeckCard>, sort: DeckSort, rank: Map<String, Int>): List<DeckCard> =
    rolePoolGroups(pool, sort, rank).flatMap { it.cards }

/** 行动牌池排序（扁平结果，UI 分区标题走 [actionPoolGroups]） */
internal fun sortActionPool(pool: List<DeckCard>, sort: DeckSort, rank: Map<String, Int> = emptyMap()): List<DeckCard> =
    actionPoolGroups(pool, sort, rank).flatMap { it.cards }

/** 去掉空白后恰好 68 字符才算可提交的分享码；否则返回 null */
internal fun normalizeShareCode(raw: String): String? =
    raw.filterNot(Char::isWhitespace).takeIf { it.length == SHARE_CODE_LENGTH }

internal fun isUnrecognizedCodeError(t: Throwable): Boolean =
    t is ApiError && t.retcode == UNRECOGNIZED_CODE_RETCODE

/** 一帧 decode 响应的归一结果：草稿判定 + **有效的** filter_type（见 [toImportOutcome]）+ 这次响应里出现的全部卡牌资料 */
internal data class ImportOutcome(
    val result: DeckImportResult,
    val filterType: String?,
    val cards: List<DeckCard>,
)

/**
 * decode 响应 → 草稿。🔴 官方 decode **不做合法性校验**（乱码也能解出一堆牌、同名牌 30 张原样返回），
 * 所以判定必须在这里做，顺序见 domain `importDeck`。
 * `filter_type` 只在「服务端确实剔除过牌」时带出——口径照官方牌组工具：先看 has_filter，再看取值是否为默认：
 * `has_filter != true` 或取值为 FT_DEFAULT / 缺失 一律归一成 null（实测正常码是 `has_filter=false + FT_DEFAULT`；
 * 万一服务端在未剔除时也回了个非默认取值，同样不能误报「已剔除」）。
 */
internal fun toImportOutcome(decoded: CardsquareDecodeData): ImportOutcome {
    val roles = decoded.roleCards.orEmpty()
    val actions = decoded.actionCards.orEmpty()
    val result = importDeck(
        roleIds = roles.mapNotNull { it.basic?.itemId },
        actionCards = actions.mapNotNull { card ->
            val id = card.basic?.itemId ?: return@mapNotNull null
            ImportCard(id = id, maxCount = card.basic?.maxCnt)
        },
    )
    val removedFilterType = decoded.filterType
        ?.takeIf { decoded.hasFilter == true && it != CardsquareRepository.FILTER_TYPE_DEFAULT }
    return ImportOutcome(
        result = result,
        filterType = removedFilterType,
        cards = roles.mapNotNull { it.toDeckCard() } + actions.mapNotNull { it.toDeckCard() },
    )
}

// ---- 导入提示的三种形态（UI 按它取三语文案） ----

internal const val IMPORT_MESSAGE_PLAIN = 0
internal const val IMPORT_MESSAGE_REMOVED_INVALID = 1
internal const val IMPORT_MESSAGE_REMOVED_MISMATCH = 2

/** 服务端剔除过卡牌时 `filter_type` 非 FT_DEFAULT：失效牌 / 不符合角色要求的牌各一条文案（照官方牌组工具） */
internal fun importMessageKind(filterType: String?): Int = when (filterType) {
    CardsquareRepository.FILTER_TYPE_INVALID_ITEM -> IMPORT_MESSAGE_REMOVED_INVALID
    CardsquareRepository.FILTER_TYPE_INVALID_GROUP -> IMPORT_MESSAGE_REMOVED_MISMATCH
    else -> IMPORT_MESSAGE_PLAIN
}

// ---- V59 产出：能否产出、草稿 → 导出图数据 ----

/**
 * 是否可以产出（生成分享码 / 导出卡组图）：3 名不同角色 + 恰好 30 张 + 每种不超过上限。
 * 上限一律走 [maxCopiesOf]（未知卡牌按默认 2），与点击加牌 / 导入校验同一口径。
 */
internal fun canProduceDeck(draft: DeckDraft, cards: Map<Int, DeckCard>): Boolean =
    isDeckComplete(draft) { id -> maxCopiesOf(cards[id]?.maxCount) }

/**
 * 导出图标题：**三个角色名都可用**才用「A / B / C」，否则回落 [fallback]。
 * ⚠ 不能只用 `joinToString().ifBlank{}` 兜底：部分名字缺失会得到残缺标题，空名还会拼出 `" / "` 这类非空串。
 */
internal fun deckTitleFor(roleIds: List<Int>, cards: Map<Int, DeckCard>, fallback: String): String {
    val names = roleIds.map { cards[it]?.name?.takeIf(String::isNotBlank) }
    return if (names.isNotEmpty() && names.all { it != null }) names.joinToString(" / ") else fallback
}

/**
 * 草稿 → [GcgDeck]（V59 导出图用）：角色保持阵容顺序；行动牌按种类聚合、`num` = 张数
 * （导出图按 `num` 铺格，与「我的卡组」的导出完全同源，不另写一套版式）。
 * 名称 / 图取已知资料；查不到资料的牌名称为 null（导出前已通过 [canProduceDeck]，正常流程资料齐全）。
 */
internal fun draftToGcgDeck(draft: DeckDraft, cards: Map<Int, DeckCard>): GcgDeck {
    fun entry(id: Int, num: Int? = null): GcgDeckCard {
        val card = cards[id]
        return GcgDeckCard(id = id, name = card?.name, image = card?.thumbUrl, num = num)
    }
    return GcgDeck(
        avatarCards = draft.roleIds.map { entry(it) },
        actionCards = actionStacks(draft).map { entry(it.id, it.count) },
    )
}

/**
 * 胜冠之试只读卡组的注入快照（V72）：不落盘、不读本地草稿，避免覆盖玩家正在编辑的牌组。
 * [draft] / [cards] 由 record 的 deck 直接映射；[scheduleName] 只用于来源条与导出页脚第二行。
 */
internal data class ReadOnlyDeckSeed(
    val deck: GcgDeck,
    val scheduleName: String,
    val winCount: Int?,
    val draft: DeckDraft,
    val cards: Map<Int, DeckCard>,
)

/**
 * `challenge/record` 内嵌的 [GcgDeck] → 只读组牌器可消费的草稿 + 卡面资料。
 * 角色保持阵容顺序；行动牌按 `num` 逐张展开（缺失 / ≤0 按 1 张），与导出图、分享码同一口径。
 * 角色为空或卡牌缺 id 的脏数据返回 null，由路由走「找不到这副卡组」。
 */
internal fun buildReadOnlyDeckSeed(
    deck: GcgDeck?,
    scheduleName: String,
    winCount: Int?,
): ReadOnlyDeckSeed? {
    if (deck == null) return null
    val roleCards = deck.avatarCards.orEmpty().mapNotNull { it.toReadOnlyDeckCard(isRole = true) }
    val actionEntries = deck.actionCards.orEmpty().mapNotNull { source ->
        source.toReadOnlyDeckCard(isRole = false)?.let { card ->
            card to (source.num ?: 1).coerceAtLeast(1)
        }
    }
    if (roleCards.isEmpty()) return null
    val actionIds = actionEntries.flatMap { (card, count) -> List(count) { card.id } }
    val cards = (roleCards + actionEntries.map { it.first }).associateBy { it.id }
    return ReadOnlyDeckSeed(
        deck = deck,
        scheduleName = scheduleName,
        winCount = winCount,
        draft = DeckDraft(
            roleIds = roleCards.map { it.id }.take(3),
            actionIds = actionIds,
        ),
        cards = cards,
    )
}

private fun GcgDeckCard.toReadOnlyDeckCard(isRole: Boolean): DeckCard? {
    val cardId = id ?: return null
    return DeckCard(
        id = cardId,
        name = name,
        thumbUrl = image,
        poolThumbUrl = image,
        wikiContentId = null,
        maxCount = if (isRole) 1 else normalizedMaxCount(num),
        isRole = isRole,
    )
}

