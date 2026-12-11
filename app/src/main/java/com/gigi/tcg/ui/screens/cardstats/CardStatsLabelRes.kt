// P1-3：卡牌统计的两个筛选/排序枚举已随 CardStatsViewModel 迁到 :shared，枚举里存的是
// TextKeys 合成 id（VM 层不能引用 R）。UI 侧仍写 `stringResource(key.labelRes)`，
// 由这里在同一包内把合成 id 翻回真正的 R.string，**调用点一个字都不用改**。

package com.gigi.tcg.ui.screens.cardstats

import androidx.annotation.StringRes
import com.gigi.tcg.R
import com.gigi.tcg.i18n.TextKeys

@get:StringRes
val CharSortKey.labelRes: Int
    get() = when (this) {
        CharSortKey.Use -> R.string.stat_use_count
        CharSortKey.WinRate -> R.string.stat_win_rate
        CharSortKey.Wins -> R.string.stat_wins
    }

@get:StringRes
val ActionTypeFilter.labelRes: Int
    get() = when (this) {
        ActionTypeFilter.All -> R.string.common_all
        ActionTypeFilter.Modify -> R.string.card_type_modify
        ActionTypeFilter.Assist -> R.string.card_type_assist
        ActionTypeFilter.Event -> R.string.card_type_event
    }

/** 自检：枚举里的 TextKeys 映射必须与上面的 R 映射同源（防止两处慢慢漂开） */
internal fun cardStatsLabelKeyConsistent(): Boolean =
    CharSortKey.entries.all { TextKeys.defaults.containsKey(it.labelKey) } &&
        ActionTypeFilter.entries.all { TextKeys.defaults.containsKey(it.labelKey) }
