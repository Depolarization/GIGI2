// 卡池列表动效（V67）：把「列表为什么会变」的所有入口收敛到一套规格上。
// 会改变卡池内容的入口只有五类：搜索框输入 / 筛选面板改条件 / 「仅显示已选」开关 / 排序切换 / 卡池刷新加载。
// 它们最终都只做两件事：换顺序、换成员 —— 所以统一用 LazyGrid 原生的 animateItem：
//   · 卡面：位移 + 进入 / 离开淡入淡出；
//   · 分区标题：只淡入淡出，不参与位移（标题是整行分隔，横跨屏幕的滑动没有意义，只会让列表看起来在抖）。
// 规格不用默认 spring（约 400ms、带回弹）：600 张牌整体换序时满屏运动时间越长，掉帧越容易被看见；
// 220ms 的 tween 结束得干脆，观感更接近「列表归位」而不是「卡片乱飞」。

package com.gigi.tcg.ui.screens.deckbuilder

import android.annotation.SuppressLint
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset

/** 位移时长：够看清「谁去了哪里」，又不会拖到下一帧卡顿被放大 */
private const val PLACEMENT_MS = 220

/** 新进入的卡面淡入 / 离开的卡面淡出：比位移短，避免半透明卡片长时间叠在一起 */
private const val FADE_IN_MS = 160
private const val FADE_OUT_MS = 120

/** 分区标题出现 / 消失（默认排序 ↔ 首字母排序时整块增删） */
private const val HEADER_FADE_IN_MS = 140
private const val HEADER_FADE_OUT_MS = 100

/**
 * 排序切换的换页：旧内容先淡出（新内容这期间在下面组合好），淡到 0 再淡入新内容。
 * 100ms 够短，不会让「点完菜单到看见新顺序」之间出现明显的等待感；
 * 200ms 的淡入留给一屏新卡面，收得干净。
 */
internal const val POOL_PAGE_OUT_MS = 100
internal const val POOL_PAGE_IN_MS = 200

/** 等排序菜单收起再换内容（菜单退场约 100ms） */
internal const val POOL_PAGE_SWAP_DELAY_MS = 120L

internal val PoolPlacementSpec: FiniteAnimationSpec<IntOffset> =
    tween(durationMillis = PLACEMENT_MS, easing = FastOutSlowInEasing)

/** 卡面：同一张牌换位置就滑过去，成员增删才淡入淡出 */
@SuppressLint("ModifierFactoryExtensionFunction")
internal fun LazyGridItemScope.poolCardMotion(): Modifier = Modifier.animateItem(
    fadeInSpec = tween(durationMillis = FADE_IN_MS, easing = LinearOutSlowInEasing),
    placementSpec = PoolPlacementSpec,
    fadeOutSpec = tween(durationMillis = FADE_OUT_MS, easing = FastOutLinearInEasing),
)

/** 分区标题：只做透明度过渡，placementSpec = null 表示不参与位移 */
@SuppressLint("ModifierFactoryExtensionFunction")
internal fun LazyGridItemScope.poolHeaderMotion(): Modifier = Modifier.animateItem(
    fadeInSpec = tween(durationMillis = HEADER_FADE_IN_MS, easing = LinearOutSlowInEasing),
    placementSpec = null,
    fadeOutSpec = tween(durationMillis = HEADER_FADE_OUT_MS, easing = FastOutLinearInEasing),
)


