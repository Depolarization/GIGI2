// 卡牌广场传输抽象（V57）：仓库只认这个最小接口，便于 JVM 单测用 stub 替换（不触网）。
// 真身把请求导向 MihoyoClient 的公开通道——🔴 永不带 Cookie（理由见 MihoyoClient 的 PublicDataTag 注释），
// 与 GigiRepository 那条带凭据的通道分开：公开目录不该把账户 Cookie 带出去。

package com.gigi.tcg.data.repo

import com.gigi.tcg.data.api.MihoyoClient
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonObject

interface CardsquareTransport {
    /** GET 并返回解析后的 data 段 */
    suspend fun <T> get(url: String, serializer: KSerializer<T>): T

    /** POST JSON 请求体并返回解析后的 data 段 */
    suspend fun <T> post(url: String, body: JsonObject, serializer: KSerializer<T>): T
}

/**
 * 真身适配器：get → [MihoyoClient.getPublicData]，post → [MihoyoClient.postPublicData]（同一套退避与信封判定）。
 * 🔴 调的是非 inline 的真身而不是 inline 的 getPublic / postPublic：接口方法的类型参数不是 reified，
 * 绑不到 inline 函数的 reified 形参上。
 */
class MihoyoCardsquareTransport(private val client: MihoyoClient) : CardsquareTransport {
    override suspend fun <T> get(url: String, serializer: KSerializer<T>): T =
        client.getPublicData(url, serializer)

    override suspend fun <T> post(url: String, body: JsonObject, serializer: KSerializer<T>): T =
        client.postPublicData(url, body, serializer)
}
