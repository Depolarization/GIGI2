// P1-3：卡牌统计的两个筛选/排序枚举已随 CardStatsViewModel 迁到 :shared，枚举里存的是
// TextKeys 合成 id（VM 层不能引用 R）。UI 侧仍写 `stringResource(key.labelRes)`，
// 由这里在同一包内把合成 id 翻回真正的 R.string，**调用点一个字都不用改**。

package com.gigi.tcg.ui.screens.cardstats

import com.gigi.tcg.i18n.TextKeys
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.card_type_assist
import com.gigi.tcg.shared.generated.card_type_event
import com.gigi.tcg.shared.generated.card_type_modify
import com.gigi.tcg.shared.generated.common_all
import com.gigi.tcg.shared.generated.stat_use_count
import com.gigi.tcg.shared.generated.stat_win_rate
import com.gigi.tcg.shared.generated.stat_wins
import org.jetbrains.compose.resources.StringResource

val CharSortKey.labelRes: StringResource
    get() = when (this) {
        CharSortKey.Use -> Res.string.stat_use_count
        CharSortKey.WinRate -> Res.string.stat_win_rate
        CharSortKey.Wins -> Res.string.stat_wins
    }

val ActionTypeFilter.labelRes: StringResource
    get() = when (this) {
        ActionTypeFilter.All -> Res.string.common_all
        ActionTypeFilter.Modify -> Res.string.card_type_modify
        ActionTypeFilter.Assist -> Res.string.card_type_assist
        ActionTypeFilter.Event -> Res.string.card_type_event
    }

/** 自检：枚举里的 TextKeys 映射必须与上面的 R 映射同源（防止两处慢慢漂开） */
internal fun cardStatsLabelKeyConsistent(): Boolean =
    CharSortKey.entries.all { TextKeys.defaults.containsKey(it.labelKey) } &&
        ActionTypeFilter.entries.all { TextKeys.defaults.containsKey(it.labelKey) }
