// 卡组图导出的平台会话接口：导出对话框只依赖这里。
// 严格按报告固定一种绘制方案（卡框由卡牌 ID 决定），不再有样式切换。
package com.gigi.tcg.ui.export

import androidx.compose.ui.graphics.ImageBitmap

interface DeckExportPlatform {
    suspend fun prepare(): DeckExportSession
}

interface DeckExportSession {
    /** 渲染整张卡组图（1200×1630，报告版式） */
    suspend fun render(): ImageBitmap

    /** 保存到平台目标位置（Android 相册 / 桌面文件对话框） */
    suspend fun save(): DeckSaveResult

    /** 释放本会话持有的素材与已渲染位图 */
    fun close()
}

sealed interface DeckSaveResult {
    data class Saved(val message: String, val uris: List<String>) : DeckSaveResult
    data class Failed(val message: String) : DeckSaveResult
    data object Cancelled : DeckSaveResult
}