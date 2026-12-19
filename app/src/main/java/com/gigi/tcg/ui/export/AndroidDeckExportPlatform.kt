// Android 侧的卡组图导出平台：把 :shared 的 [DeckExportRequest] 翻译成
// buildDeckImageSpec → prepareAndroidDeckExport（拉卡图 + 解码素材）。
package com.gigi.tcg.ui.export

import android.content.Context
import com.gigi.tcg.di.AndroidUiPrefsPort
import com.gigi.tcg.ui.export.font.fontChoice
import com.gigi.tcg.ui.dialogs.cardcover.exportDateText

class AndroidDeckExportPlatform(
    private val appContext: Context,
    private val request: DeckExportRequest,
) : DeckExportPlatform {
    override suspend fun prepare(): DeckExportSession {
        val spec = buildDeckImageSpec(
            deck = request.deck,
            deckTitle = request.deckTitle,
            nickname = request.nickname,
            uid = request.uid,
            dateText = exportDateText(),
            footerTitleLines = request.footerTitleLines,
        )
        // 导出会话 prepare() 读一次字体偏好；卡牌样式在 prepareAndroidDeckExport 内经唯一封装读取
        val fontChoice = AndroidUiPrefsPort(appContext).fontChoice()
        return prepareAndroidDeckExport(
            appContext = appContext,
            spec = spec,
            uid = request.uid,
            deckLabel = request.label,
            fontChoice = fontChoice,
        )
    }
}