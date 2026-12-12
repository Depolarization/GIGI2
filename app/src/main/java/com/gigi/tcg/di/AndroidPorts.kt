// P1-3b：:shared 端口的 Android 实现（登录 / 卡牌详情 / 关于页 / 组牌器的 VM 已迁 shared，
// 它们需要的平台能力在这里落到既有的 Android 实现上，逻辑一律原样转发，不重写）。
//
// 为什么集中在一个文件：五个适配器都是 10 行以内的纯转发，分散成五个文件反而难找；
// 它们都只被 AppContainer 的 by lazy 属性引用，不属于任何 UI 包。

package com.gigi.tcg.di

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import com.gigi.tcg.data.cache.DeckDraftStore
import com.gigi.tcg.data.github.Announcement
import com.gigi.tcg.data.github.BugReporter
import com.gigi.tcg.data.github.UpdateCheckResult
import com.gigi.tcg.data.github.UpdateChecker
import com.gigi.tcg.data.model.CardsquareActionsData
import com.gigi.tcg.data.model.CardsquareDecodeData
import com.gigi.tcg.data.model.CardsquareRolesData
import com.gigi.tcg.data.repo.CardsquareRepository
import com.gigi.tcg.data.repo.Catalog
import com.gigi.tcg.domain.deck.DeckDraft
import com.gigi.tcg.ui.about.AnnouncementStore
import com.gigi.tcg.ui.dialogs.cardcover.CardImageSaver
import com.gigi.tcg.ui.dialogs.cardcover.GIGI_ALBUM_NAME
import com.gigi.tcg.ui.dialogs.cardcover.buildAlbumRelativePath
import com.gigi.tcg.ui.login.qrSaveTarget

/**
 * 卡牌广场 → [CardsquarePort]。
 * 与 [com.gigi.tcg.data.repo.GigiRepository] 同理：`force = false` 默认参数不能丢，
 * 所以不做 `: CardsquarePort` 实现，只做显式转发。
 */
class CardsquarePortAdapter(
    private val repository: CardsquareRepository,
) : CardsquarePort {

    override suspend fun roles(force: Boolean): Catalog<CardsquareRolesData> = repository.roles(force)

    override suspend fun actionCards(roleIds: Collection<Int>, force: Boolean): Catalog<CardsquareActionsData> =
        repository.actionCards(roleIds, force)

    override suspend fun decodeCode(code: String): CardsquareDecodeData = repository.decodeCode(code)

    override suspend fun encodeCode(roleIds: List<Int>, actionIds: List<Int>): String =
        repository.encodeCode(roleIds, actionIds)
}

/** 卡面/图标 → 相册（直链下载 + MediaStore / 公共目录双路径，全部沿用 CardImageSaver） */
class AndroidImageSaverPort(context: Context) : ImageSaverPort {

    private val saver = CardImageSaver(context)

    override suspend fun saveImage(
        url: String,
        name: String,
        extension: String,
        mimeType: String,
        subDir: String?,
        accountUid: String?,
    ): String? = saver.save(url, name, extension, mimeType, subDir, accountUid)?.toString()
}

/**
 * 二维码 → 相册。口径全部来自 [qrSaveTarget]（PNG 强制、目录 = export_dir_qr、前缀 = login_qr_title）。
 * 🔴 与迁走前唯一的行为差异：不再显式 recycle 位图（授权偏离，见探针）——这里只读不改。
 */
class AndroidQrAlbumPort(private val context: Context) : QrAlbumPort {

    private val saver = CardImageSaver(context)

    override suspend fun saveQrPng(payload: ImageBitmap, baseName: String, subDir: String): String? {
        val target = qrSaveTarget()
        val uri = saver.saveBitmap(
            bitmap = payload.asAndroidBitmap(),
            baseName = baseName,
            format = target.format, // Bitmap.CompressFormat.PNG（历史决策：黑白码不能走 JPEG）
            subDir = subDir,
            accountUid = null, // 二维码是临时图，不带 UID 一级
        )
        return uri?.toString()
    }

    override suspend fun deleteSavedQr(handle: String?) {
        val raw = handle ?: return
        // 静默容错：删图失败绝不影响登录流程（迁走前的语义，原样保留）
        runCatching { context.contentResolver.delete(Uri.parse(raw), null, null) }
    }

    override fun albumRelativePath(subDir: String): String =
        buildAlbumRelativePath(Environment.DIRECTORY_PICTURES, GIGI_ALBUM_NAME, subDir)
}

/** 更新检查（镜像优先 + API 回落，判定留在数据层） */
class AndroidUpdateCheckPort(
    private val checker: UpdateChecker,
) : UpdateCheckPort {

    override suspend fun check(): UpdateCheckResult = checker.check()

    override suspend fun announcementsForCurrentVersion(): List<Announcement> =
        checker.announcementsForCurrentVersion()
}

/**
 * Bug 上报：设备快照要读 Build/DisplayMetrics，故 Context 由这里持有（不进 :shared）。
 * 正文/标题的组装仍完全交给 [BugReporter]。
 */
class AndroidBugReportPort(
    private val reporter: BugReporter,
    private val context: Context,
) : BugReportPort {

    override fun buildIssueUrl(summary: String): String = reporter.buildIssueUrl(summary, context)

    override fun buildCopyableReport(): String = reporter.buildCopyableReport(context)
}

/** 公告已读：SharedPreferences 本体在 [AnnouncementStore]，这里只是端口别名（便于容器统一装配） */
fun announcementReadStore(context: Context): AnnouncementReadStore = AnnouncementStore(context)



/** 纯界面偏好：沿用迁移前的同一份 SharedPreferences（"deckbuilder_ui"），键值语义不变 */
class AndroidUiPrefsPort(context: Context) : UiPrefsPort {

    private val prefs = context.getSharedPreferences("deckbuilder_ui", Context.MODE_PRIVATE)

    override fun get(key: String): String? = prefs.getString(key, null)

    override fun put(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }
}