// 卡组图识别（V1）：纯领域模型。
// 全流程在本地完成：选图 → 解码（平台 expect/actual）→ 版式检测 → 特征最近邻 → 复用 importDeck 校验。

package com.gigi.tcg.domain.deck.image

import com.gigi.tcg.data.model.CardsquareActionCard
import com.gigi.tcg.data.model.CardsquareRole

/** ARGB_8888 像素图（与平台无关；alpha 在解码时已丢弃为不透明） */
class PixelImage(
    val width: Int,
    val height: Int,
    /** 长度 = width * height，每像素 0xAARRGGBB */
    val pixels: IntArray,
) {
    fun pixelAt(x: Int, y: Int): Int = pixels[y * width + x]
}

/** 识别槽位（像素坐标，左闭右开） */
data class ImageRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val isValid: Boolean get() = width > 0 && height > 0
}

enum class DeckLayoutKind { GigiFixed, ExternalGrid }

/** 进度：UI 用来显示「正在同步官方图鉴 / 正在识别」 */
sealed interface DeckImageImportProgress {
    data class SyncingCatalog(val done: Int, val total: Int) : DeckImageImportProgress
    data object Recognizing : DeckImageImportProgress
}

enum class DeckImageImportFailure {
    /** 图片无法解码 */
    ImageUnreadable,

    /** 图片里没有检出可识别的卡组结构（非卡组图 / 不支持版式） */
    NoDeckDetected,

    /** 官方目录或特征索引拿不到（首次使用且无网络 / 接口异常） */
    CatalogUnavailable,
}

/** 单个槽位的识别结果（保留原始目录对象，供上层转成 DeckCard） */
data class RecognizedCard(
    val id: Int,
    val name: String?,
    val maxCount: Int,
    val isRole: Boolean,
    val lowConfidence: Boolean,
    val distance: Float,
    val margin: Float,
    val role: CardsquareRole? = null,
    val action: CardsquareActionCard? = null,
)

sealed interface DeckImageRecognitionResult {
    data class Success(
        /** 按画面从左到右顺序；未识别槽位直接缺席 */
        val roles: List<RecognizedCard>,
        /** 按槽位顺序（含重复张数）；未识别槽位直接缺席 */
        val actions: List<RecognizedCard>,
        val lowConfidenceNames: List<String> = emptyList(),
        val layout: DeckLayoutKind = DeckLayoutKind.GigiFixed,
    ) : DeckImageRecognitionResult

    data class Failure(val reason: DeckImageImportFailure) : DeckImageRecognitionResult
}