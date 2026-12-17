// 卡牌详情解析（JSON-first）：官方 entry_page 的 modules[].components[].data 是 JSON 字符串，
// 技能名/类型/图标/费用/卡名/卡图/属性都是结构化字段；只有 desc.value / rich_text 是 HTML。
// 本文件只做「选模块 → 反序列化 → 调 WikiRichTextParser」，纯 JVM、无 Android 依赖。

package com.gigi.tcg.domain

import com.gigi.tcg.data.model.CardBasicInfo
import com.gigi.tcg.data.model.CardEffectData
import com.gigi.tcg.data.model.CardSkillData
import com.gigi.tcg.data.model.CardSkillListData
import com.gigi.tcg.data.model.EntryPageData
import com.gigi.tcg.data.model.EntryPageModule
import kotlinx.serialization.json.Json

// CardElement / fromName 已迁到 commonMain（P1-4a：ui/theme/ElementColors.kt 进 commonMain 后要用），
// 见 shared/src/commonMain/kotlin/com/gigi/tcg/domain/CardElement.kt。

/** 费用类型：元素骰 / 无色骰 / 充能 / 中性（未知技能类型） */
enum class CostKind { Element, Untyped, Energy, Neutral }

data class SkillCost(val kind: CostKind, val amount: Int)

/** 一个可展示技能：费用由 life/energy + skill_type 推断，描述已洗成纯文本 */
data class CardSkill(
    val name: String,
    val type: String,
    val iconUrl: String?,
    val costs: List<SkillCost>,
    val descLabel: String,
    val description: String,
    val notes: List<RichNote>,
)

/** 行动牌的单个效果块（rich_text） */
data class CardEffect(
    val label: String,
    val description: String,
    val notes: List<RichNote>,
)

/**
 * 单张卡的「自行巧局」第二套数据。角色牌可能有独立基础信息 + 技能；
 * 行动牌只有第二套效果（基础信息沿用标准）。[info] 允许为 null（5 张角色缺第二套基础信息）。
 */
data class CardModeDetail(
    val info: CardBasicInfo? = null,
    val skills: List<CardSkill> = emptyList(),
    val effect: CardEffect? = null,
)

/**
 * 卡牌详情。`skills` 与 `effect` 都可能为空（Wiki 缺模块），
 * 但 `info` 一定存在——基础信息都解析不出时 [CardDetailParser.parse] 返回 null，由上层进 Error。
 */
data class CardDetail(
    val info: CardBasicInfo,
    val element: CardElement,
    val skills: List<CardSkill>,
    val effect: CardEffect?,
    /** 自行巧局第二套；null = 该卡没有自巧数据（隐藏页签） */
    val autoChess: CardModeDetail? = null,
    /**
     * 基础角色牌名（用于匹配组牌目录的角色头像）：
     * 优先取「天赋牌」模块官方规则句「牌组中包含 X，才能加入牌组/卡组」里的 X，
     * 这样焚尽的炽炎魔女 → 女士、芙宁娜·荒/芒 → 芙宁娜；无天赋牌时回落卡牌标题。
     */
    val baseName: String? = null,
) {
    /** 无技能、只有效果 ⇒ 行动牌；Tab 文案换成「效果」 */
    val isAction: Boolean get() = skills.isEmpty() && effect != null
}

object CardDetailParser {

    const val BASIC_INFO_MODULE = "基础信息"
    const val SKILL_MODULE = "卡牌技能"
    const val EFFECT_MODULE = "效果描述"
    const val TALENT_MODULE = "天赋牌"

    /** 官方占位技能名：63 张仅作展示的「第二套」会用它，不能当成真技能 */
    private const val PLACEHOLDER_SKILL_NAME = "默认标题"

    private val HTML_TAG = Regex("<[^>]*>", RegexOption.DOT_MATCHES_ALL)
    private val WHITESPACE = Regex("[\\s\\u00A0]+")
    private val TALENT_BASE_NAME = Regex("牌组中包含[「『]?(.{1,60}?)[」』]?，才能加入(?:牌组|卡组)")

    /**
     * 解析 entry_page：基础信息失败返回 null（现有 Error 态）；
     * 技能/效果失败只退化空列表，不阻断卡面 Tab。
     * 标准套始终取第一个基础信息 / 第一个技能 / h1 前第一个效果；
     * 自巧套取第二个技能块（角色）或 h1 后第一个非空 rich_text（行动牌）。
     */
    fun parse(json: Json, data: EntryPageData): CardDetail? {
        val modules = data.page?.modules.orEmpty()
        val info = parseBasicInfoAt(json, modules, 0) ?: return null
        val skills = parseSkillsAt(json, modules, 0)
        val effect = parseStandardEffect(json, modules)
        val autoChess = parseAutoChess(
            json = json,
            modules = modules,
            standardSkills = skills,
            standardEffect = effect,
        )
        return CardDetail(
            info = info,
            element = elementOf(info),
            skills = skills,
            effect = effect,
            autoChess = autoChess,
            baseName = baseNameOf(data.page?.name, info, modules),
        )
    }

    /** 基础角色牌名：天赋牌规则句优先，无该模块时回落图鉴标题（去【角色牌】后缀） */
    fun baseNameOf(
        pageName: String?,
        info: CardBasicInfo,
        modules: List<EntryPageModule>,
    ): String? {
        parseTalentBaseName(modules)?.let { return it }
        val title = pageName?.let { stripTitleSuffix(it) }?.trim()
        if (!title.isNullOrEmpty()) return title
        return info.name?.trim()?.takeIf { it.isNotEmpty() }
    }

    /**
     * 从「天赋牌」模块的 desc HTML 里提取「牌组中包含 X，才能加入牌组/卡组」的 X。
     * 文本可能夹 HTML 标签/换行，且措辞有「牌组 / 卡组」两种，先剥标签去空白再匹配。
     */
    internal fun parseTalentBaseName(modules: List<EntryPageModule>): String? {
        val raw = modules
            .firstOrNull { it.name == TALENT_MODULE }
            ?.components
            ?.firstOrNull()
            ?.data
            ?: return null
        val plain = raw
            .replace("\\\"", "\"")
            .replace("\\n", "")
            .replace("\\u003c", "<")
            .replace("\\u003e", ">")
            .replace(HTML_TAG, "")
            .replace(WHITESPACE, "")
        val name = TALENT_BASE_NAME.find(plain)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
            ?.trim('「', '」')
            ?: return null
        return name.takeIf { it.isNotBlank() }
    }

    /** 角色名比对键：去引号/间隔号/空白，保证「女士」与「「女士」」、异体分隔符都能命中 */
    fun roleNameKey(name: String?): String? = name
        ?.replace(Regex("[「」『』·・\\s\\u00A0]+"), "")
        ?.takeIf { it.isNotEmpty() }

    private fun parseBasicInfoAt(
        json: Json,
        modules: List<EntryPageModule>,
        index: Int,
    ): CardBasicInfo? = modules
        .filter { it.name == BASIC_INFO_MODULE }
        .getOrNull(index)
        ?.components
        ?.firstOrNull()
        ?.data
        ?.let { decode(json, it, CardBasicInfo.serializer()) }

    /**
     * 取第 [index] 个 `卡牌技能` 模块。技能按 (name,type) 去重；无名项/占位项丢弃。
     * index=0 是标准，index=1 是自行巧局。
     */
    private fun parseSkillsAt(
        json: Json,
        modules: List<EntryPageModule>,
        index: Int,
    ): List<CardSkill> {
        val raw = modules
            .filter { it.name == SKILL_MODULE }
            .getOrNull(index)
            ?.components
            ?.firstOrNull()
            ?.data
            ?: return emptyList()
        val list = decode(json, raw, CardSkillListData.serializer())?.list.orEmpty()
        val seen = mutableSetOf<String>()
        return list.mapNotNull { item ->
            val skill = toSkill(item) ?: return@mapNotNull null
            if (!seen.add("${skill.name}|${skill.type}")) return@mapNotNull null
            skill
        }
    }

    private fun toSkill(item: CardSkillData): CardSkill? {
        val name = item.name?.trim().orEmpty()
        if (name.isEmpty() || name == PLACEHOLDER_SKILL_NAME) return null
        val type = item.type?.trim().orEmpty()
        val parsed = mergeRichText(item.desc?.value.orEmpty())
        // 占位块：无类型、无图标、life=0、正文为空。真被动技能通常有 skill_type / 正文，不受影响。
        if (type.isEmpty() && item.icon.isNullOrBlank() && (item.life ?: 0) <= 0 && parsed.text.isBlank()) {
            return null
        }
        return CardSkill(
            name = name,
            type = type,
            iconUrl = item.icon?.takeIf { it.isNotBlank() },
            costs = costsFor(type, item.life, item.energy),
            descLabel = item.desc?.key?.trim().orEmpty(),
            description = parsed.text,
            notes = parsed.notes,
        )
    }

    /** 行动牌标准效果：h1「自行巧局」之前第一个非空 `效果描述` */
    private fun parseStandardEffect(
        json: Json,
        modules: List<EntryPageModule>,
    ): CardEffect? {
        for (module in modules) {
            if (isAutoHeading(module)) break
            if (module.name != EFFECT_MODULE) continue
            parseEffectModule(json, module)?.let { return it }
        }
        return null
    }

    /** 行动牌自巧效果：h1「自行巧局」之后第一个非空 rich_text（不限定模块名） */
    private fun parseAutoEffect(
        json: Json,
        modules: List<EntryPageModule>,
    ): CardEffect? {
        var afterHeading = false
        for (module in modules) {
            if (!afterHeading) {
                if (isAutoHeading(module)) afterHeading = true
                continue
            }
            if (isAutoHeading(module)) continue
            if (isNonEffectModule(module)) continue
            parseEffectModule(json, module)?.let { return it }
        }
        return null
    }

    private fun parseEffectModule(
        json: Json,
        module: EntryPageModule,
    ): CardEffect? {
        val raw = module.components?.firstOrNull()?.data ?: return null
        // h1/标题模块本身不是效果；避免把「自行巧局」「天赋牌」标题当正文
        if (raw.contains("<h1", ignoreCase = true)) return null
        val richText = decode(json, raw, CardEffectData.serializer())?.richText ?: return null
        val parsed = WikiRichTextParser.parse(richText)
        if (parsed.text.isBlank()) return null
        return CardEffect(
            label = module.name.orEmpty(),
            description = parsed.text,
            notes = parsed.notes,
        )
    }

    /**
     * 自巧第二套：
     * - 行动牌（无技能、有标准效果）：h1 后第一个非空 rich_text；与标准完全相同视为无自巧。
     * - 角色牌：第二个技能块非空才建；第二套基础信息可缺失（5 张）。
     */
    private fun parseAutoChess(
        json: Json,
        modules: List<EntryPageModule>,
        standardSkills: List<CardSkill>,
        standardEffect: CardEffect?,
    ): CardModeDetail? {
        if (standardSkills.isEmpty() && standardEffect != null) {
            val autoEffect = parseAutoEffect(json, modules) ?: return null
            if (sameEffect(autoEffect, standardEffect)) return null
            return CardModeDetail(info = null, effect = autoEffect)
        }

        val skills = parseSkillsAt(json, modules, 1)
        if (skills.isEmpty()) return null
        val info = parseBasicInfoAt(json, modules, 1)
        return CardModeDetail(info = info, skills = skills, effect = null)
    }

    private fun sameEffect(a: CardEffect?, b: CardEffect?): Boolean =
        a != null && b != null && a.description == b.description && a.notes == b.notes

    /** 只把明确不是效果的模块排除；空名 / 自定义名（如「强力支援」）保留给自巧效果 */
    private fun isNonEffectModule(module: EntryPageModule): Boolean =
        module.name in setOf(BASIC_INFO_MODULE, SKILL_MODULE, "卡牌故事", "天赋牌", "召唤物")

    private fun isAutoHeading(module: EntryPageModule): Boolean {
        val raw = module.components?.firstOrNull()?.data ?: return false
        if (!raw.contains("<h1", ignoreCase = true)) return false
        return raw.contains("自行巧局") ||
            raw.contains("Automatic Artistry", ignoreCase = true)
    }

    /** 多个 desc.value 片段按空行拼接，注释按 title 去重 */
    private fun mergeRichText(html: List<String>): WikiRichText {
        val texts = mutableListOf<String>()
        val notes = mutableListOf<RichNote>()
        for (fragment in html) {
            val parsed = WikiRichTextParser.parse(fragment)
            if (parsed.text.isNotBlank()) texts += parsed.text
            notes += parsed.notes
        }
        return WikiRichText(
            text = texts.joinToString("\n\n"),
            notes = notes.distinctBy { it.title },
        )
    }

    /**
     * 费用推断（报告 07 风险表口径）：
     * - 普通攻击：life=元素骰、energy=无色骰
     * - 元素战技：life=元素骰，energy 忽略（实际恒 0）
     * - 元素爆发：life=元素骰、energy=充能
     * - 未知类型：life 走中性徽章，避免把 energy 误标成充能
     */
    fun costsFor(type: String?, life: Int?, energy: Int?): List<SkillCost> {
        val elementCost = life ?: 0
        val extraCost = energy ?: 0
        val typeText = type.orEmpty()
        val known = typeText.contains("普通攻击") ||
            typeText.contains("元素战技") ||
            typeText.contains("元素爆发")
        val result = mutableListOf<SkillCost>()
        if (elementCost > 0) {
            result += SkillCost(
                kind = if (known) CostKind.Element else CostKind.Neutral,
                amount = elementCost,
            )
        }
        when {
            typeText.contains("普通攻击") && extraCost > 0 ->
                result += SkillCost(CostKind.Untyped, extraCost)

            typeText.contains("元素爆发") && extraCost > 0 ->
                result += SkillCost(CostKind.Energy, extraCost)
        }
        return result
    }

    /** 基础信息 attr「元素：」→ [CardElement] */
    fun elementOf(info: CardBasicInfo): CardElement {
        val values = info.attr.orEmpty()
            .firstOrNull { normalizeKey(it.key) == "元素" }
            ?.value
        return CardElement.fromName(values?.firstOrNull()?.let { normalizeAttrValue(it) })
    }

    fun normalizeKey(key: String?): String = key
        ?.trim()
        ?.trimEnd('：', ':')
        ?.trim()
        .orEmpty()

    /**
     * attr 的 key / value 冒号位置官方并不统一（实测 502960 是 key 带冒号、value 干净；
     * 502488 是 key 无冒号、value 前缀「：」），读取时必须双向归一，否则芯片上屏「：水元素」。
     * 只去掉首尾的全/半角冒号，并折叠连续空白；中间冒号（如「角色邀请·友好对局」）保持原样。
     */
    fun normalizeAttrValue(raw: String?): String = raw
        ?.trim()
        ?.trimStart('：', ':')
        ?.trimEnd('：', ':')
        ?.trim()
        ?.replace(Regex("[\\t\\u00A0 ]+"), " ")
        .orEmpty()

    private fun <T> decode(
        json: Json,
        raw: String,
        serializer: kotlinx.serialization.DeserializationStrategy<T>,
    ): T? = try {
        json.decodeFromString(serializer, raw)
    } catch (e: Exception) {
        null
    }
}
