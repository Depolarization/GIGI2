// 公告的纯判定（P1-3b：从 :app 的 AnnouncementStore.kt 原样搬来，无 android.*）。
//
// 搬走的三个函数只做列表/集合运算：展示判定、待展示列表（去重 + 滤已读）、已读 id 裁剪。
// 持久化本体（SharedPreferences）仍留在 :app 的 AnnouncementStore，它实现 [AnnouncementReadStore]。

package com.gigi.tcg.ui.about

import com.gigi.tcg.data.github.Announcement
import com.gigi.tcg.data.github.shouldShowAnnouncement

/** 展示判定：版本区间匹配（复用数据层语义，本棒不重写一套）且该 id 未读过 */
fun shouldShowAnnouncementEntry(ann: Announcement, currentVersion: String?, readIds: Set<String>): Boolean =
    ann.id.isNotBlank() && ann.id !in readIds && shouldShowAnnouncement(ann, currentVersion)

/**
 * 待展示公告列表：丢弃无 id 的条目、按 id 去重、过滤已读。
 *
 * 无 id 直接丢弃而不是照弹：markRead("") 会把所有无 id 公告压成同一条已读记录，
 * 后果是「后发的那条永远弹不出来」——静默漏一条比多弹一条更糟，故宁可从源头要求 id。
 */
fun pendingAnnouncements(
    all: List<Announcement>,
    currentVersion: String?,
    readIds: Set<String>,
): List<Announcement> {
    val seen = mutableSetOf<String>()
    return all.filter { ann ->
        val id = ann.id.takeIf { it.isNotBlank() } ?: return@filter false
        seen.add(id) && shouldShowAnnouncementEntry(ann, currentVersion, readIds)
    }
}

/** 已读 id 按「旧→新」排列，只保留最近 [keep] 个；keep<=0 时全清 */
fun pruneReadIds(orderedReadIds: List<String>, keep: Int): List<String> {
    val distinct = orderedReadIds.filter { it.isNotBlank() }.distinct()
    if (keep <= 0) return emptyList()
    return if (distinct.size <= keep) distinct else distinct.takeLast(keep)
}
