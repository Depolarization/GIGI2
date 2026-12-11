// 卡牌广场（组牌器，V57）官方接口 DTO：契约见 docs/superpowers/specs/2026-12-05-deck-builder.md §4.2。
// 口径同 ApiModels：全字段可空 + 默认值，消费端带默认值读取；@SerialName 与接口字段名逐字一致。
// ⚠️ 放在 data.model 包以命中 proguard-rules.pro 的既有 keep 规则（release 开了 R8）。
// ⚠️ 服务端不做本地化（lang 参数实测无效），name 恒为中文 ⇒ 筛选项文案由 GIGI 自带三语映射，卡名保持接口原文。

package com.gigi.tcg.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 卡牌基础信息（roles / actions / decode 响应里的 basic 同构） */
@Serializable
data class CardsquareBasic(
    @SerialName("item_id") val itemId: Int? = null,
    @SerialName("name") val name: String? = null,
    @SerialName("icon") val icon: String? = null,
    @SerialName("icon_small") val iconSmall: String? = null,
    /** 角色牌恒为空串；行动牌形如 https://baike.mihoyo.com/ys/obc/content/5406/detail?…（与米游社大百科 entry_page_id 同源） */
    @SerialName("wiki_url") val wikiUrl: String? = null,
    /** 张数上限：行动牌 2 = 常规、1 = 秘传；角色牌恒为 1 */
    @SerialName("max_cnt") val maxCnt: Int? = null,
)

/** 角色牌（roles / decode 的 role_cards 元素） */
@Serializable
data class CardsquareRole(
    @SerialName("basic") val basic: CardsquareBasic? = null,
    /** 元素 id（301 冰 … 307 风），与 common_conf 的 role_element 同一套编码 */
    @SerialName("element") val element: Int? = null,
    @SerialName("hp") val hp: Int? = null,
    @SerialName("skill_cost") val skillCost: Int? = null,
)

/** roles 的 data：全部角色牌 */
@Serializable
data class CardsquareRolesData(
    @SerialName("roles") val roles: List<CardsquareRole>? = null,
)

/** 行动牌（actions / decode 的 action_cards 元素） */
@Serializable
data class CardsquareActionCard(
    @SerialName("basic") val basic: CardsquareBasic? = null,
    /** 首元素为主标签（"3" 武器 / "6" 天赋 / "105" 元素共鸣 …）；实测可能带空串占位 */
    @SerialName("card_tag") val cardTag: List<String>? = null,
    @SerialName("skill_element") val skillElement: String? = null,
    @SerialName("skill_value") val skillValue: Int? = null,
    @SerialName("skill_element2") val skillElement2: String? = null,
    @SerialName("skill_value2") val skillValue2: Int? = null,
    @SerialName("energy_cost") val energyCost: Int? = null,
    /** 2 装备牌 / 5 事件牌 / 6 支援牌 */
    @SerialName("card_type") val cardType: Int? = null,
)

/** actions 的 data：按请求的角色组合过滤后的行动牌池 */
@Serializable
data class CardsquareActionsData(
    @SerialName("actions") val actions: List<CardsquareActionCard>? = null,
)

/** common_conf 的筛选项（role_element / action_type / action_tag / action_cost 共用） */
@Serializable
data class CardsquareFilterOption(
    @SerialName("id") val id: Int? = null,
    @SerialName("name") val name: String? = null,
)

/** common_conf 的 data：筛选目录 */
@Serializable
data class CardsquareCommonConfData(
    @SerialName("role_element") val roleElement: List<CardsquareFilterOption>? = null,
    @SerialName("action_type") val actionType: List<CardsquareFilterOption>? = null,
    @SerialName("action_tag") val actionTag: List<CardsquareFilterOption>? = null,
    @SerialName("action_cost") val actionCost: List<CardsquareFilterOption>? = null,
)

/** decode_card_code 的 data；role_cards / action_cards 是完整卡牌对象，行动牌含重复 */
@Serializable
data class CardsquareDecodeData(
    @SerialName("role_cards") val roleCards: List<CardsquareRole>? = null,
    @SerialName("action_cards") val actionCards: List<CardsquareActionCard>? = null,
    @SerialName("has_filter") val hasFilter: Boolean? = null,
    /** FT_DEFAULT / FT_INVALID_ITEM / FT_INVALID_GROUP，取值见 CardsquareRepository 伴生对象的同名常量 */
    @SerialName("filter_type") val filterType: String? = null,
)

/** encode_card_code 的 data */
@Serializable
data class CardsquareEncodeData(
    @SerialName("code") val code: String? = null,
)
