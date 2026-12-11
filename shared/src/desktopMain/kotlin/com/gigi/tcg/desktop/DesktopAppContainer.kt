// 桌面壳的依赖容器（P0-D）：手工装配，禁用 DI 框架（与 Android 侧 AppContainer 同一口径）。
// 只做三件事：网络客户端、DPAPI 凭据仓库、三页竖切需要的两个取数口。

package com.gigi.tcg.desktop

import com.gigi.tcg.data.ServerId
import com.gigi.tcg.data.api.CARD_INFO_URL
import com.gigi.tcg.data.api.MihoyoClient
import com.gigi.tcg.data.api.myHomePageUrl
import com.gigi.tcg.data.auth.AuthManager
import com.gigi.tcg.data.auth.DpapiCredentialStore
import com.gigi.tcg.data.auth.StoredAccount
import com.gigi.tcg.data.model.MyHomePageData
import com.gigi.tcg.data.model.WikiCardEntry
import com.gigi.tcg.data.model.WikiChannelNode
import com.gigi.tcg.data.repo.WikiListData
import com.gigi.tcg.platform.Platform
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

class DesktopAppContainer {

    val json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    /** 一份 OkHttp 实例：业务（MihoyoClient/AuthManager）与 Coil 图片加载共用连接池 */
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** 凭据落 %APPDATA%\GIGI\credentials.json（DPAPI 密文，见 DpapiCredentialStore） */
    val store: DpapiCredentialStore = DpapiCredentialStore(Platform.env.dataDir.resolve("credentials.json"))

    /** 带 Cookie 注入拦截器的业务客户端（请求按 uid tag 取该账户自己的凭据） */
    val client: MihoyoClient = MihoyoClient(http, json, store)

    /** 扫码登录编排（复用 Android 同一份 AuthManager，状态机零分叉） */
    val auth: AuthManager = AuthManager(http, store, json)

    // ===== 账户 =====

    /** 当前激活账户；索引损坏会抛（DPAPI fail-fast 红线，由 UI 兜住展示） */
    fun activeAccount(): StoredAccount? =
        runCatching { store.accounts().firstOrNull { it.uid == store.activeUid() } }.getOrNull()

    /** 退出当前账户；无激活账户时清空整个仓库 */
    fun logout() {
        val uid = store.activeUid()
        if (uid != null) store.removeAccount(uid) else store.clear()
    }

    // ===== 取数 =====

    /** 我的主页（my_home_page）：retcode 非 0 / data 为空一律按失败上抛文案 */
    suspend fun fetchHome(account: StoredAccount): MyHomePageData {
        val (retcode, message, data) = client.requestEnvelope(
            myHomePageUrl(account.uid, account.server()),
            MyHomePageData.serializer(),
            account.uid,
        )
        if (retcode != 0 || data == null) {
            throw IOException(message?.takeIf { it.isNotBlank() } ?: "retcode=$retcode")
        }
        return data
    }

    /**
     * 卡牌图鉴列表（公开接口，不带 Cookie）：data.list 是「频道树」，
     * 卡牌条目散落在各级节点的 list 上 ⇒ 递归摊平、按 contentId 去重。
     */
    suspend fun fetchWikiCards(): List<WikiCardEntry> {
        val (retcode, message, data) = client.requestEnvelope(
            CARD_INFO_URL,
            WikiListData.serializer(),
            publicData = true,
        )
        if (retcode != 0 || data == null) {
            throw IOException(message?.takeIf { it.isNotBlank() } ?: "retcode=$retcode")
        }
        return flattenCards(data.list.orEmpty())
    }

    /** 服务器展示名（注册表兜底简中） */
    fun serverName(id: String): String = ServerId.from(id)?.nameOrDefault() ?: id

    private fun flattenCards(nodes: List<WikiChannelNode>): List<WikiCardEntry> =
        nodes.flatMap { node ->
            node.list.orEmpty() + flattenCards(node.children.orEmpty())
        }.filter { !it.title.isNullOrBlank() }
            .distinctBy { it.contentId ?: it.title }
}
