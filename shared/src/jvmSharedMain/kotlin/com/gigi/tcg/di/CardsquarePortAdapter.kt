// P1-4d：CardsquarePort 的纯转发适配器（原在 :app 的 AndroidPorts.kt）—— CardsquareRepository 已下沉 :shared，
// 桌面需要用同一份适配器，于是移到 :shared。

package com.gigi.tcg.di

import com.gigi.tcg.data.model.CardsquareActionsData
import com.gigi.tcg.data.model.CardsquareDecodeData
import com.gigi.tcg.data.model.CardsquareRolesData
import com.gigi.tcg.data.repo.CardsquareRepository
import com.gigi.tcg.data.repo.Catalog

/**
 * 卡牌广场 → [CardsquarePort]。
 * 与 [com.gigi.tcg.data.repo.GigiRepository] 同理：`force = false` 默认参数不能丢，
 * 所以不做 `: CardsquarePort` 实现，只做显式转发。
 */
class CardsquarePortAdapter(
    private val repository: CardsquareRepository,
) : CardsquarePort {

    override suspend fun roles(force: Boolean): Catalog<CardsquareRolesData> = repository.roles(force)

    override suspend fun actionCards(roleIds: Collection<Int>, force: Boolean): Catalog<CardsquareActionsData> =
        repository.actionCards(roleIds, force)

    override suspend fun decodeCode(code: String): CardsquareDecodeData = repository.decodeCode(code)

    override suspend fun encodeCode(roleIds: List<Int>, actionIds: List<Int>): String =
        repository.encodeCode(roleIds, actionIds)
}
