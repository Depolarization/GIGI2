// 分享码内行动牌的排序（V57）：11 份官方样本码里的行动牌全部是 id 升序（重复牌相邻），
// 乱序 encode 后 decode 返回的仍是升序 ⇒ 生成分享码前先排好。
// 角色是玩家自定的阵容顺序（不是 id 升序），不在这里排。

package com.gigi.tcg.domain.deck

/** id 升序（重复牌相邻）；返回新列表，不改入参 */
internal fun sortActionIdsForShare(ids: List<Int>): List<Int> = ids.sorted()
