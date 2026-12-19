// 名称 / 查询键统一件（§4.3 天梯双榜搜索 + 组牌器 / 图鉴卡名搜索共用一套拼音键）。
//
// 为什么抽成 domain/search：天梯榜要按 UID / 昵称搜玩家，组牌器与图鉴要按牌名搜卡牌，
// 两者的匹配通道（中文子串、拼音全拼、首字母前缀、多音字任一读音、大小写/空格归一）是同一套规则，
// 留在 DeckBuilderModel 里天梯就得反向依赖组牌器界面层 ⇒ 下沉到 domain 纯函数件，三端复用。
//
// 🔴 pinyin4j 只挂在 jvmSharedMain（见 shared/build.gradle.kts:62-68），本文件不得进 commonMain；
// 纯函数、不碰 Compose / android.*，JVM 单测可直接调用。

package com.gigi.tcg.domain.search

import com.gigi.tcg.data.model.RankInfo
import net.sourceforge.pinyin4j.PinyinHelper
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// ===== 天梯榜单搜索（§4.3 九条通道） =====

/**
 * 查询归一化：trim + 忽略大小写 + 去掉内部空白（口径同旧卡名搜索的 latin 段处理）。
 * 空白在拼音 / UID 匹配里没有信息量，先剥掉避免「 GY 」这类输入落空。
 */
fun normalizeQuery(raw: String?): String =
    raw?.trim().orEmpty().lowercase().filterNot { it.isWhitespace() }

/**
 * UID 通道（#1 精确 / #2 前缀）：归一化后相等，或以归一化 UID 开头。
 * 刻意不做中段 contains —— UID 是定长数字，中段模糊匹配只会放大误命中；
 * `uid` 接口可能回 number | string，统一经 [JsonPrimitive.contentOrNull] 转字符串。
 */
fun matchesUid(uid: JsonPrimitive?, query: String): Boolean {
    val needle = normalizeQuery(query)
    if (needle.isEmpty()) return true
    val uidText = uid?.contentOrNull.orEmpty().lowercase()
    if (uidText.isEmpty()) return false
    return uidText == needle || uidText.startsWith(needle)
}

/**
 * 昵称通道（#3 子串 ignoreCase / #4 拼音全拼 / #5 首字母前缀 / #6 多音字任一读音 / #7 非中文原字符子串）：
 * 与卡名搜索同规则，直接复用 [matchesCardQuery]，避免两套拼音键漂移。
 * 昵称 `null` 不命中（空 query 除外）。
 */
fun matchesNickname(nickname: String?, query: String): Boolean = matchesCardQuery(nickname, query)

/** 单条榜行：UID 或昵称任一通道命中即命中（#9 空 query 由下层统一放行）。 */
fun matchesRankEntry(info: RankInfo, query: String): Boolean =
    matchesUid(info.uid, query) || matchesNickname(info.nickname, query)

/**
 * 一条命中的榜行：[info] 为榜单数据，[rank] 为该玩家在**原完整榜单**中的名次（过滤前下标 + 1）。
 * 搜索过滤后行上屏必须用这个名次，不得用 filteredListIndex 重排序号。
 */
data class RankHit(val info: RankInfo, val rank: Int)

/**
 * 榜单过滤：保持入参顺序，只返回命中项及其原榜名次；空 / 纯空白 query 原样返回（#9 全部命中）。
 * 搜索态一次全量过滤，不按分页条数截断（§4.4）。
 */
fun filterRankList(items: List<RankInfo>, query: String): List<RankHit> {
    val needle = normalizeQuery(query)
    if (needle.isEmpty()) return items.mapIndexed { index, info -> RankHit(info, index + 1) }
    return items.mapIndexedNotNull { index, info ->
        if (matchesRankEntry(info, needle)) RankHit(info, index + 1) else null
    }
}

// ===== 卡牌名查询键（从 DeckBuilderModel.kt 抽出，组牌器 / 图鉴 / 天梯共用） =====

/**
 * 名称检索键（V67）：一次算出「逐字读音 / 全拼 / 首字母串 / 排序首字母」，搜索与排序共用，按名字缓存。
 * 600 张行动牌首次切「首字母」排序、或首次输入拼音时不再重复调 pinyin4j（那一次同步计算在 K30 上约 100ms+，
 * 正是「排序切换卡一下」的来源之一；卡池到了之后由 ViewModel 在后台预热）。
 *
 * 逐字读音保留**多音字的全部读法**：pinyin4j 返回的第一个读音不一定是常用音（「给」返回 ji，不是 gei），
 * 只取第一个会让「交给我吧」搜 jgw / jiaogei 都落空。
 */
data class CardNameKeys(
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

fun cardNameKeys(name: String?): CardNameKeys {
    val text = name?.trim().orEmpty()
    if (text.isEmpty()) return EMPTY_NAME_KEYS
    return nameKeysCache.getOrPut(text) { computeNameKeys(text) }
}

/** 名称子串匹配（trim + 忽略大小写）；空查询视为全部命中 */
fun matchesCardQuery(name: String?, query: String): Boolean {
    val needle = query.trim()
    if (needle.isEmpty()) return true
    val cardName = name ?: return false
    // #3 昵称 / 卡名子串（ignoreCase）：假名 / emoji / 符号在这里按原字符子串命中（#7）
    if (cardName.contains(needle, ignoreCase = true)) return true
    // V67：拼音 / 首字母。全拼用 contains（kai、kaiya 都能命中「凯亚」），
    // 首字母只认前缀（ky 命中，单个 y 不会因为第二个字的首字母而误命中）。
    val latin = needle.lowercase().filterNot { it.isWhitespace() }
    if (latin.isEmpty()) return true
    if (latin.any { it !in 'a'..'z' && it !in '0'..'9' }) return false
    return matchesLatinQuery(cardNameKeys(cardName), latin)
}

/** 中文名首字母（S1）：第一个汉字的首字母；没有汉字才回落第一个拉丁字母；都没有归 `#`（排 A-Z 之后） */
fun pinyinInitial(name: String?): String = cardNameKeys(name).initial

/** 同一首字母内的次序键：逐字全拼（去声调），「艾琳」ailin 与「阿伽娅」ajiaya 靠它区分 */
fun pinyinSortKey(name: String?): String = cardNameKeys(name).full

private fun normalizePinyin(raw: String): String =
    raw.filterNot(Char::isDigit).lowercase().replace("u:", "v").replace('ü', 'v')

/** 汉字的全部读音（去声调、归一 ü）；查不到时返回空表 */
internal fun hanyuPinyin(ch: Char): List<String> =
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

internal fun consumeSyllables(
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
