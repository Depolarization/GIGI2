// 组牌器「通过图片导入」端口：图片字节 → 识别结果（本地特征比对，不上传）。
// 实现 = shared 的 DeckImageImporter（Android / 桌面共用同一套算法与官方目录同步）。

package com.gigi.tcg.di

import com.gigi.tcg.domain.deck.image.DeckImageImportProgress
import com.gigi.tcg.domain.deck.image.DeckImageRecognitionResult

interface DeckImageImportPort {
    suspend fun recognize(
        imageBytes: ByteArray,
        onProgress: (DeckImageImportProgress) -> Unit = {},
    ): DeckImageRecognitionResult
}