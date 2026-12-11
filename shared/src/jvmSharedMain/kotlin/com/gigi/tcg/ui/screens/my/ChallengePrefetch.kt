// P1-3b：从 :app 的 MyChallengePage.kt 抽出的纯函数（Sheet 展开时的预取旬列表）。
// 迁入 :shared 的原因：ChallengeSummaryTest（胜冠摘要 + 预取口径）随之迁到 jvmSharedTest，
// 该测试同时覆盖本函数；UI 侧同名同包调用点零改动。
// 逻辑一字未改：选中旬在前，再补可视前 visibleRows 行的 id，去重且保持顺序。

package com.gigi.tcg.ui.screens.my

import com.gigi.tcg.data.model.GcgSchedule

/** Sheet 展开时入队的旬：选中旬 + 可视前 3 行（去重、保持顺序）。 */
fun challengePrefetchScheduleIds(
    selectedIndex: Int,
    schedules: List<GcgSchedule>,
    visibleRows: Int = 3,
): List<Int> = buildList {
    schedules.getOrNull(selectedIndex)?.id?.let(::add)
    schedules.take(visibleRows).forEach { schedule -> schedule.id?.let { if (it !in this) add(it) } }
}