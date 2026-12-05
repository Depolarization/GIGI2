// 卡牌广场（组牌器，V57）端点常量与 URL 拼装。
// 五个端点同属基址 https://api-takumi.mihoyo.com/event/cardsquare/（契约见
// docs/superpowers/specs/2026-12-05-deck-builder.md §2）。基址事实源是 BuildConfig，经 ServerApi.cardsquareBaseUrl
// 取用——本对象不硬编码域名。只做纯字符串运算 ⇒ JVM 单测可直调，不发请求。

package com.gigi.tcg.data.api

import com.gigi.tcg.data.ServerApi

object CardsquareApi {
    /** GET：筛选项目录（元素 / 类型 / 标签 / 花费） */
    const val ENDPOINT_COMMON_CONF: String = "common_conf"

    /** GET：全部角色牌 */
    const val ENDPOINT_ROLES: String = "roles"

    /** POST：按已选角色组合过滤后的行动牌池 */
    const val ENDPOINT_ACTIONS: String = "actions"

    /** POST：分享码 → 牌组 */
    const val ENDPOINT_DECODE: String = "decode_card_code"

    /** POST：牌组 → 分享码 */
    const val ENDPOINT_ENCODE: String = "encode_card_code"

    /** 端点的完整 URL：[ServerApi.cardsquareBaseUrl] + [endpoint] */
    fun url(endpoint: String): String = joinUrl(ServerApi.cardsquareBaseUrl, endpoint)

    /**
     * 基址去尾部斜杠 + "/" + 端点去头部斜杠：基址带不带尾斜杠、端点带不带头斜杠，结果都相同且分隔符恰好一个。
     * 抽成 internal 纯函数：[url] 依赖 BuildConfig，基址的两种写法要在这里单独断言。
     */
    internal fun joinUrl(baseUrl: String, endpoint: String): String =
        baseUrl.trimEnd('/') + "/" + endpoint.trimStart('/')
}
