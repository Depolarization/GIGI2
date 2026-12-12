// P1-4d：GigiRepositoryPort 的纯转发适配器（原为 :app AppContainer 里的匿名 object，桌面需要同一份 →
// 下沉 :shared 由两端共用）。
//
// 为什么要这一层适配器而不是让 GigiRepository 直接实现接口：Kotlin 不允许 override 函数声明默认参数，
// 而 `force: Boolean = false` 的默认值被全仓调用点依赖。转发对象既能保留默认值，又能把 VM 可见子集
// 收窄成端口。

package com.gigi.tcg.di

import com.gigi.tcg.data.ServerId
import com.gigi.tcg.data.repo.GigiRepository
import com.gigi.tcg.data.repo.RankTab

class GigiRepositoryPortAdapter(private val repository: GigiRepository) : GigiRepositoryPort {

    override suspend fun fetchLoginInfo(server: ServerId) = repository.fetchLoginInfo(server)

    override suspend fun fetchOtherHomePage(code: String, myUid: String, server: ServerId) =
        repository.fetchOtherHomePage(code, myUid, server)

    override suspend fun fetchCardDetail(entryPageId: Int) = repository.fetchCardDetail(entryPageId)

    override suspend fun fetchCardWikiListCached(force: Boolean) =
        repository.fetchCardWikiListCached(force)

    override suspend fun fetchGcgCardListCached(uid: String, server: ServerId, force: Boolean) =
        repository.fetchGcgCardListCached(uid, server, force)

    override suspend fun fetchGcgBasicInfo(uid: String, server: ServerId, force: Boolean) =
        repository.fetchGcgBasicInfo(uid, server, force)

    override suspend fun fetchMyHomePageCached(uid: String, server: ServerId, force: Boolean) =
        repository.fetchMyHomePageCached(uid, server, force)

    override suspend fun fetchGameRecordsCached(uid: String, server: ServerId, force: Boolean) =
        repository.fetchGameRecordsCached(uid, server, force)

    override suspend fun fetchGcgDeckListCached(uid: String, server: ServerId, force: Boolean) =
        repository.fetchGcgDeckListCached(uid, server, force)

    override suspend fun fetchGcgCardBackListCached(uid: String, server: ServerId, force: Boolean) =
        repository.fetchGcgCardBackListCached(uid, server, force)

    override suspend fun fetchGcgMatchListCached(uid: String, server: ServerId, force: Boolean) =
        repository.fetchGcgMatchListCached(uid, server, force)

    override suspend fun fetchGcgChallengeScheduleCached(uid: String, server: ServerId, force: Boolean) =
        repository.fetchGcgChallengeScheduleCached(uid, server, force)

    override suspend fun fetchRankCached(uid: String, server: ServerId, tab: RankTab, force: Boolean) =
        repository.fetchRankCached(uid, server, tab, force)

    override suspend fun fetchGcgChallengeRecordCached(
        uid: String,
        server: ServerId,
        scheduleId: Int,
        force: Boolean,
    ) = repository.fetchGcgChallengeRecordCached(uid, server, scheduleId, force)

    override fun clearPrivateCache() = repository.clearPrivateCache()
}
