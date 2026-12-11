// P1-4a：从 jvmSharedMain 的 domain/Format.kt 里单独摘出的「积分变化符号三态」。
// 摘出来的唯一理由：ui/theme/Theme.kt 按本棒口径迁进了 commonMain，而 scoreDeltaColor 要用到它；
// commonMain 看不到 jvmSharedMain 的声明。本文件是纯 Kotlin（无 java.*/android.*），
// 放回 commonMain 不改任何调用点（同包同名，Format.kt 已删去同名声明）。
package com.gigi.tcg.domain

/**
 * 积分变化的**符号三态**。染色与文案都按它分派，别处不要再各写一遍 `if (change > 0)`。
 *
 * 🔴 归一的是"持平"：0 单独一档 [Flat]，不与涨/跌混同——染成红或绿都是在撒谎，
 * 而染成中性灰才是"没变化"。调用方（UI 层）据此挑语义色。
 */
enum class ScoreDelta { Up, Down, Flat }

/** 变化量 → 符号三态。纯函数，无 Compose 依赖，可 JVM 单测。 */
fun scoreDelta(change: Int): ScoreDelta = when {
    change > 0 -> ScoreDelta.Up
    change < 0 -> ScoreDelta.Down
    else -> ScoreDelta.Flat
}
