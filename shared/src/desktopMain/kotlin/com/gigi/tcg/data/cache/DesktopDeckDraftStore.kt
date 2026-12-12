// P1-4d：组牌草稿的桌面真身（Android 真身 = DeckDraftStore(SharedPreferences)，语义不变）。
// 落 %APPDATA%\GIGI\deck_draft.txt：第一行角色牌 id 串，第二行行动牌 id 串（英文逗号分隔）。
// 只存卡牌 id，不含账户数据 ⇒ 不进加密区、不随退出登录清除。
// 🔴 损坏 / 非法内容一律回落空草稿（与 Android parseIdList 同一判据：半份草稿比空草稿更难解释）。

package com.gigi.tcg.data.cache

import com.gigi.tcg.di.DeckDraftPort
import com.gigi.tcg.domain.deck.DeckDraft
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

class DesktopDeckDraftStore(private val root: Path) : DeckDraftPort {

    private val file: Path = root.resolve("deck_draft.txt")

    override fun load(): DeckDraft = try {
        if (!Files.exists(file)) {
            DeckDraft()
        } else {
            val lines = String(Files.readAllBytes(file), StandardCharsets.UTF_8).split('\n')
            DeckDraft(
                roleIds = parseIdList(lines.getOrNull(0)),
                actionIds = parseIdList(lines.getOrNull(1)),
            )
        }
    } catch (_: IOException) {
        DeckDraft()
    } catch (_: RuntimeException) {
        DeckDraft()
    }

    override fun save(draft: DeckDraft) {
        try {
            Files.createDirectories(root)
            val payload = encodeIdList(draft.roleIds) + "\n" + encodeIdList(draft.actionIds)
            Files.write(file, payload.toByteArray(StandardCharsets.UTF_8))
        } catch (_: IOException) {
            // 草稿落盘失败不阻断组牌：下次变化会再写一次
        }
    }

    private fun encodeIdList(ids: List<Int>): String = ids.joinToString(",")

    /** 任一片段不合法即整体判损坏、返回空列表（与 Android 侧 parseIdList 逐字同判据） */
    private fun parseIdList(raw: String?): List<Int> {
        if (raw.isNullOrEmpty()) return emptyList()
        val ids = mutableListOf<Int>()
        for (token in raw.split(',')) {
            if (token.isEmpty() || token.any { it !in '0'..'9' }) return emptyList()
            ids += token.toIntOrNull() ?: return emptyList()
        }
        return ids
    }
}
