// V57 派单 A：卡牌广场 URL 拼装（CardsquareApi，纯字符串运算，不触网）。
// 基址的两种写法（带 / 不带尾斜杠）与端点的两种写法（带 / 不带头斜杠）必须拼出同一个 URL。

package com.gigi.tcg.data.api

import com.gigi.tcg.data.ServerApi
import org.junit.Assert.assertEquals
import org.junit.Test

private const val BASE = "https://api-takumi.mihoyo.com/event/cardsquare/"

class CardsquareApiTest {
    @Test
    fun `基址带尾斜杠且端点不带头斜杠`() {
        assertEquals(
            "https://api-takumi.mihoyo.com/event/cardsquare/roles",
            CardsquareApi.joinUrl(BASE, "roles"),
        )
    }

    @Test
    fun `基址不带尾斜杠且端点带头斜杠`() {
        assertEquals(
            "https://api-takumi.mihoyo.com/event/cardsquare/roles",
            CardsquareApi.joinUrl("https://api-takumi.mihoyo.com/event/cardsquare", "/roles"),
        )
    }

    @Test
    fun `两端斜杠重复或都缺也只留一个分隔符`() {
        val expected = "https://api-takumi.mihoyo.com/event/cardsquare/roles"
        assertEquals(expected, CardsquareApi.joinUrl(BASE, "/roles"))
        assertEquals(expected, CardsquareApi.joinUrl("https://api-takumi.mihoyo.com/event/cardsquare", "roles"))
        assertEquals(expected, CardsquareApi.joinUrl("$BASE/", "//roles"))
    }

    @Test
    fun `兜底基址常量与运行时基址访问器逐字一致`() {
        assertEquals(BASE, ServerApi.CARDSQUARE_BASE_URL)
        // 纯 JVM 单测里 BuildConfig 取的就是 gradle 里那一行字面量
        assertEquals(BASE, ServerApi.cardsquareBaseUrl)
    }

    @Test
    fun `url 用运行时基址拼出五个端点`() {
        assertEquals("${BASE}common_conf", CardsquareApi.url(CardsquareApi.ENDPOINT_COMMON_CONF))
        assertEquals("${BASE}roles", CardsquareApi.url(CardsquareApi.ENDPOINT_ROLES))
        assertEquals("${BASE}actions", CardsquareApi.url(CardsquareApi.ENDPOINT_ACTIONS))
        assertEquals("${BASE}decode_card_code", CardsquareApi.url(CardsquareApi.ENDPOINT_DECODE))
        assertEquals("${BASE}encode_card_code", CardsquareApi.url(CardsquareApi.ENDPOINT_ENCODE))
    }
}
