package com.gigi.tcg.ui.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 导出取图纯策略回归：候选 URL 顺序（原图 → 缩略回落）、HTTP 失败分类、退避节奏、并发 / 重试上限。
 * 纯 JVM 无 Android / Coil 依赖，`:shared:desktopTest` 与 `:app:testDebugUnitTest` 同跑。
 */
class DeckImageFetchStrategyTest {

    private val thumbResized =
        "https://act-webstatic.mihoyo.com/hk4e/e20200928calculate/item_icon/67c7f6fc/abc.png" +
            "?x-resource-process=image/resize,m_fixed,h_275,w_160"

    @Test
    fun `candidates original stripped first then raw thumbnail`() {
        val candidates = deckImageUrlCandidates(thumbResized)
        assertEquals(
            "原图直链（剥离 x-resource-process）排第一",
            "https://act-webstatic.mihoyo.com/hk4e/e20200928calculate/item_icon/67c7f6fc/abc.png",
            candidates.first(),
        )
        assertEquals("原始缩略串排第二（原图失败回退）", thumbResized, candidates.last())
    }

    @Test
    fun `candidates keeps non-resize query params on original`() {
        val raw = "https://x/card.png?x-oss-process=image/resize,m_fixed,h_275,w_160&v=2"
        val candidates = deckImageUrlCandidates(raw)
        assertEquals("https://x/card.png?v=2", candidates.first())
        assertEquals(raw, candidates.last())
    }

    @Test
    fun `candidates dedupes when url already has no resize param`() {
        val plain = "https://x/card.png"
        assertEquals(listOf(plain), deckImageUrlCandidates(plain))
    }

    @Test
    fun `candidates empty for null blank or whitespace`() {
        assertTrue(deckImageUrlCandidates(null).isEmpty())
        assertTrue(deckImageUrlCandidates("").isEmpty())
        assertTrue(deckImageUrlCandidates("   ").isEmpty())
    }

    @Test
    fun `http 4xx non-retryable except 429`() {
        listOf(400, 401, 403, 404, 410, 418).forEach { code ->
            assertEquals("HTTP $code 不应重试", DeckImageHttpRetry.NonRetryable, classifyDeckImageHttpCode(code))
        }
        assertEquals(DeckImageHttpRetry.Retryable, classifyDeckImageHttpCode(429))
    }

    @Test
    fun `http 5xx and unknown retryable`() {
        listOf(500, 502, 503, 504, 599).forEach { code ->
            assertEquals("HTTP $code 应重试", DeckImageHttpRetry.Retryable, classifyDeckImageHttpCode(code))
        }
        assertEquals("状态码缺失按可重试处理", DeckImageHttpRetry.Retryable, classifyDeckImageHttpCode(null))
    }

    @Test
    fun `backoff doubles and caps at max`() {
        assertEquals(300L, deckImageBackoffMillis(1))
        assertEquals(600L, deckImageBackoffMillis(2))
        assertEquals(1200L, deckImageBackoffMillis(3))
        assertEquals(DECK_IMAGE_FETCH_BACKOFF_MAX_MS, deckImageBackoffMillis(4))
        assertEquals(DECK_IMAGE_FETCH_BACKOFF_MAX_MS, deckImageBackoffMillis(9))
    }

    @Test
    fun `backoff clamps non-positive attempt to first backoff`() {
        assertEquals(DECK_IMAGE_FETCH_BACKOFF_BASE_MS, deckImageBackoffMillis(0))
        assertEquals(DECK_IMAGE_FETCH_BACKOFF_BASE_MS, deckImageBackoffMillis(-3))
    }

    @Test
    fun `fetch concurrency and retry budgets are sane`() {
        assertTrue("并发上限至少 1", DECK_IMAGE_FETCH_MAX_CONCURRENCY >= 1)
        assertTrue("并发上限不超过 8 路", DECK_IMAGE_FETCH_MAX_CONCURRENCY <= 8)
        assertTrue("至少首发 1 次", DECK_IMAGE_FETCH_MAX_ATTEMPTS >= 1)
        assertTrue("重试次数不超过 4 次", DECK_IMAGE_FETCH_MAX_ATTEMPTS <= 4)
    }
}
