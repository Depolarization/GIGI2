// 组牌草稿持久化（V57）：普通 SharedPreferences，文件 gigi_deckbuilder。
// 只存卡牌 id 的英文逗号串（不存名称 / 图片 / 任何账户数据）⇒ 不进加密区、不随退出登录清除。
// 存储沿用 AnnouncementStore 的普通 SharedPreferences API（getSharedPreferences + MODE_PRIVATE）：
// 草稿不敏感，不需要 Keystore 那套加密通道。
// 🔴 损坏 / 非法内容一律回落空草稿：宁可在组牌器里重新选牌，也不能把脏 id 喂给后续接口。
// 解析 / 编码是纯函数（工程无 Robolectric，SharedPreferences 需要 Android 环境 ⇒ 单测只测这两个函数）。

package com.gigi.tcg.data.cache

import android.content.Context
import com.gigi.tcg.di.DeckDraftPort
import com.gigi.tcg.domain.deck.DeckDraft

/** id 列表 → 英文逗号串；空列表为空串。顺序与重复原样保留（角色顺序、行动牌张数都靠它） */
internal fun encodeIdList(ids: List<Int>): String = ids.joinToString(",")

/**
 * 英文逗号串 → id 列表。🔴 任一片段不合法即整体判损坏、返回空列表（不做「丢掉坏的、留下好的」的局部修复）：
 * 半份草稿比空草稿更难解释。合法 = 纯十进制数字（卡牌 id 不为负）且在 Int 范围内。
 */
internal fun parseIdList(raw: String?): List<Int> {
    if (raw.isNullOrEmpty()) return emptyList()
    val ids = mutableListOf<Int>()
    for (token in raw.split(',')) {
        if (token.isEmpty() || token.any { it !in '0'..'9' }) return emptyList()
        ids += token.toIntOrNull() ?: return emptyList()
    }
    return ids
}

// P1-3b：实现 :shared 的 DeckDraftPort —— 组牌器 VM 已迁 shared，只认端口不认具体类。
class DeckDraftStore(context: Context) : DeckDraftPort {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)

    /** 读取草稿；没有记录或内容损坏时为空草稿（不返回 null） */
    override fun load(): DeckDraft = DeckDraft(
        roleIds = parseIdList(readRaw(KEY_ROLE_IDS)),
        actionIds = parseIdList(readRaw(KEY_ACTION_IDS)),
    )

    /** 落盘草稿（每次变化即调用）；空草稿写成空串，读回即空列表 */
    override fun save(draft: DeckDraft) {
        prefs.edit()
            .putString(KEY_ROLE_IDS, encodeIdList(draft.roleIds))
            .putString(KEY_ACTION_IDS, encodeIdList(draft.actionIds))
            .apply()
    }

    fun clear() {
        prefs.edit()
            .remove(KEY_ROLE_IDS)
            .remove(KEY_ACTION_IDS)
            .apply()
    }

    /** 单键读取；类型不对（被外部改成非字符串）等异常一并按「无记录」处理 */
    private fun readRaw(key: String): String? =
        runCatching { prefs.getString(key, null) }.getOrNull()

    companion object {
        const val PREFS_FILE: String = "gigi_deckbuilder"
        const val KEY_ROLE_IDS: String = "draft_role_ids"
        const val KEY_ACTION_IDS: String = "draft_action_ids"
    }
}
