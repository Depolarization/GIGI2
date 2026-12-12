// P1-4d：卡牌广场磁盘层的**平台无关契约**（真身 Android = CardsquareDiskCache(DataStore)，
// 桌面 = DesktopCardsquareDiskCache(%APPDATA%\GIGI\cache)）。仓库已在 :shared，接口必须随仓库一起下沉。
// 与 WikiDiskStore 同一口径：只存公开目录数据，私有数据一律不落盘。

package com.gigi.tcg.data.cache

/** 一条磁盘缓存条目：data 段的原始 JSON + 写入时刻（毫秒 epoch）。是否过期由仓库按注入的时钟判定。 */
data class CardsquareDiskEntry(val rawJson: String, val savedAt: Long)

/**
 * 卡牌广场磁盘层最小接口（真身 = 各平台的 CardsquareDiskCache / DesktopCardsquareDiskCache）。
 * 🔴 契约：磁盘只是加速层——实现方必须把 IOException 按未命中处理（读失败返回 null / 空集，写失败静默忽略），
 * 不得让缓存故障升级为加载失败。
 */
interface CardsquareDiskStore {
    suspend fun get(key: String): CardsquareDiskEntry?

    suspend fun put(key: String, rawJson: String)

    suspend fun remove(key: String)

    /** 全部逻辑键（已去掉物理键的 gigi:cardsquare: 前缀与 :data / :time 后缀） */
    suspend fun keys(): Set<String>
}
