// 卡框样式闸门（2026-12-19 四项设置口径）：
// 下载卡：角色牌边框（默认 Normal）、行动牌边框（默认 Normal）；
// 导出卡：角色牌边框（默认 Diamond）、行动牌边框（默认 Diamond）；两项导出样式分别盖角色槽位 / 行动槽位，互不串用。
//
// 断言：
// 1. 四个读取封装的默认值与非法值回落；
// 2. 四出口均读两项导出样式并经 withFrameStyles 分别盖槽；
// 3. 下载 VM 按牌型分派角色 / 行动下载档，不读旧键；
// 4. 旧四个键字面量在主源码 0 出现（无迁移、无残留读取）；
// 5. 下载对话框两文件不含 DeckFrameStyle / 偏好键；
// 6. 缓存 key 含样式（source + asset）；
// 7. 纯函数选框：normal 档 3300 异画、gold/diamond 全覆盖；静态/头像/图标/gif 规则；
// 8. 设置行当前值由 Compose 状态承载，onPick 同步更新。

package com.gigi.tcg.ui.export

import com.gigi.tcg.di.UiPrefsPort
import com.gigi.tcg.sourceText
import com.gigi.tcg.ui.screens.carddetail.DownloadDir
import com.gigi.tcg.ui.screens.carddetail.DownloadOption
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardStyleWiringTest {

    // ---- 纯函数：parseOrNull / fromPrefs 回落 ----

    @Test
    fun `parseOrNull 合法值识别 非法缺省返回 null`() {
        assertEquals(DeckFrameStyle.Gold, DeckFrameStyle.parseOrNull("gold"))
        assertEquals(DeckFrameStyle.Diamond, DeckFrameStyle.parseOrNull("diamond"))
        assertEquals(DeckFrameStyle.Normal, DeckFrameStyle.parseOrNull("normal"))
        assertEquals(DeckFrameStyle.Normal, DeckFrameStyle.parseOrNull(" Normal "))
        assertEquals(null, DeckFrameStyle.parseOrNull(null))
        assertEquals(null, DeckFrameStyle.parseOrNull(""))
        assertEquals(null, DeckFrameStyle.parseOrNull("unknown"))
    }

    @Test
    fun `fromPrefs 缺省非法回落传入默认值`() {
        assertEquals(DeckFrameStyle.Diamond, DeckFrameStyle.fromPrefs(null, DeckFrameStyle.Diamond))
        assertEquals(DeckFrameStyle.Normal, DeckFrameStyle.fromPrefs("unknown", DeckFrameStyle.Normal))
        assertEquals(DeckFrameStyle.Diamond, DeckFrameStyle.fromPrefs("unknown", DeckFrameStyle.Diamond))
        assertEquals(DeckFrameStyle.Gold, DeckFrameStyle.fromPrefs("gold", DeckFrameStyle.Diamond))
        assertEquals(DeckFrameStyle.Normal, DeckFrameStyle.fromPrefs(null))
        assertEquals(DeckFrameStyle.Normal, DeckFrameStyle.fromPrefs("unknown"))
    }

    // ---- 行动牌选框规则 ----

    @Test
    fun `行动牌选框 normal 档保持 cid 3300 异画判定`() {
        assertEquals(DeckFrameAsset.Esoteric, resolveActionFrameAsset(DeckFrameStyle.Normal, 330001L))
        assertEquals(DeckFrameAsset.Normal, resolveActionFrameAsset(DeckFrameStyle.Normal, 214071L))
        assertEquals(DeckFrameAsset.Normal, resolveActionFrameAsset(DeckFrameStyle.Normal, null))
    }

    @Test
    fun `行动牌选框 gold diamond 全覆盖并覆盖 3300 异画`() {
        listOf(330001L, 214071L, null).forEach { id ->
            assertEquals(DeckFrameAsset.Gold, resolveActionFrameAsset(DeckFrameStyle.Gold, id))
            assertEquals(DeckFrameAsset.Diamond, resolveActionFrameAsset(DeckFrameStyle.Diamond, id))
        }
    }

    // ---- 角色牌选框规则 ----

    @Test
    fun `角色牌选框 normal 档保持 cid 3300 异画判定`() {
        assertEquals(DeckFrameAsset.Esoteric, resolveRoleFrameAsset(DeckFrameStyle.Normal, 330001L))
        assertEquals(DeckFrameAsset.Normal, resolveRoleFrameAsset(DeckFrameStyle.Normal, 214071L))
        assertEquals(DeckFrameAsset.Normal, resolveRoleFrameAsset(DeckFrameStyle.Normal, null))
    }

    @Test
    fun `角色牌选框 gold diamond 全覆盖并覆盖 3300 异画`() {
        listOf(330001L, 214071L, null).forEach { id ->
            assertEquals(DeckFrameAsset.Gold, resolveRoleFrameAsset(DeckFrameStyle.Gold, id))
            assertEquals(DeckFrameAsset.Diamond, resolveRoleFrameAsset(DeckFrameStyle.Diamond, id))
        }
    }

    // ---- 下载按牌型分派 ----

    @Test
    fun `下载分派 角色走角色下载档 行动走行动下载档 互不强制 Normal`() {
        assertEquals(
            DeckFrameStyle.Gold,
            resolveDownloadFrameStyleForCard(isAction = false, roleStyle = DeckFrameStyle.Gold, actionStyle = DeckFrameStyle.Diamond),
        )
        assertEquals(
            DeckFrameStyle.Diamond,
            resolveDownloadFrameStyleForCard(isAction = true, roleStyle = DeckFrameStyle.Gold, actionStyle = DeckFrameStyle.Diamond),
        )
        assertEquals(
            DeckFrameStyle.Normal,
            resolveDownloadFrameStyleForCard(isAction = false, roleStyle = DeckFrameStyle.Normal, actionStyle = DeckFrameStyle.Normal),
        )
    }

    private fun option(dir: DownloadDir, extension: String) = DownloadOption(
        labelKey = "download_option_common",
        url = "https://cdn/card.png",
        extension = extension,
        mimeType = if (extension == "gif") "image/gif" else "image/png",
        dir = dir,
        preview = com.gigi.tcg.ui.screens.carddetail.DownloadPreview.Cover,
    )

    @Test
    fun `下载选框仅 AlbumRoot png 套样式 头像 图标 gif 一律 Normal`() {
        listOf(DeckFrameStyle.Gold, DeckFrameStyle.Diamond, DeckFrameStyle.Normal).forEach { style ->
            assertEquals(style, resolveDownloadFrameStyle(style, option(DownloadDir.AlbumRoot, "png")))
            assertEquals(DeckFrameStyle.Normal, resolveDownloadFrameStyle(style, option(DownloadDir.Avatar, "png")))
            assertEquals(DeckFrameStyle.Normal, resolveDownloadFrameStyle(style, option(DownloadDir.SkillIcon, "png")))
            assertEquals(DeckFrameStyle.Normal, resolveDownloadFrameStyle(style, option(DownloadDir.AlbumRoot, "gif")))
        }
    }

    // ---- 四项默认值 ----

    private class FakePrefs(
        private val values: MutableMap<String, String> = mutableMapOf(),
    ) : UiPrefsPort {
        override fun get(key: String): String? = values[key]
        override fun put(key: String, value: String) { values[key] = value }
    }

    @Test
    fun `四项缺省默认值 两导出均 Diamond 两下载 Normal 非法值回落默认`() {
        val empty = FakePrefs()
        assertEquals(DeckFrameStyle.Normal, empty.frameStyleCharacterDownload())
        assertEquals(DeckFrameStyle.Normal, empty.frameStyleActionDownload())
        assertEquals(DeckFrameStyle.Diamond, empty.frameStyleCharacterExport())
        assertEquals(DeckFrameStyle.Diamond, empty.frameStyleActionExport())

        val illegal = FakePrefs(
            mutableMapOf(
                FRAME_STYLE_CHARACTER_DOWNLOAD_PREF_KEY to "bogus",
                FRAME_STYLE_ACTION_DOWNLOAD_PREF_KEY to "bogus",
                FRAME_STYLE_CHARACTER_EXPORT_PREF_KEY to "bogus",
                FRAME_STYLE_ACTION_EXPORT_PREF_KEY to "bogus",
            ),
        )
        assertEquals(DeckFrameStyle.Normal, illegal.frameStyleCharacterDownload())
        assertEquals(DeckFrameStyle.Normal, illegal.frameStyleActionDownload())
        assertEquals(DeckFrameStyle.Diamond, illegal.frameStyleCharacterExport())
        assertEquals(DeckFrameStyle.Diamond, illegal.frameStyleActionExport())
    }

    @Test
    fun `两项导出样式分别盖角色槽位与行动槽位 互不串用`() {
        val placeholder = DeckCardFace(name = null, imageUrl = null, cardId = null)
        val spec = DeckImageSpec(
            title = "",
            authorText = "",
            pills = emptyList(),
            descText = "",
            roleLabel = "",
            actionLabel = "",
            brandText = "",
            roleCards = List(3) { placeholder },
            actionCards = List(30) { placeholder },
        )
        val styled = spec.withFrameStyles(
            actionStyle = DeckFrameStyle.Gold,
            characterStyle = DeckFrameStyle.Diamond,
        )
        assertTrue("角色槽位全部钻卡", styled.roleCards.all { it.frameStyle == DeckFrameStyle.Diamond })
        assertTrue("行动槽位全部金卡", styled.actionCards.all { it.frameStyle == DeckFrameStyle.Gold })
    }

    // ---- 源码闸门 ----

    @Test
    fun `四个导出出口读两项导出样式 经 withFrameStyles 盖槽位`() {
        val renderer = sourceText("src/main/java/com/gigi/tcg/ui/export/DeckImageRenderer.kt")
        assertTrue("Android 组牌器必须读行动导出档", renderer.contains("frameStyleActionExport()"))
        assertTrue("Android 组牌器必须读角色导出档", renderer.contains("frameStyleCharacterExport()"))
        assertTrue("导出规格必须经 withFrameStyles 分别盖槽", renderer.contains("withFrameStyles("))
        val androidPlatform = sourceText("src/main/java/com/gigi/tcg/ui/export/AndroidDeckExportPlatform.kt")
        assertTrue("Android 组牌器导出必须汇入 prepareAndroidDeckExport", androidPlatform.contains("prepareAndroidDeckExport"))
        val androidConvert = sourceText("src/main/java/com/gigi/tcg/ui/export/AndroidDeckImageConvertPort.kt")
        assertTrue("Android 图码互转必须汇入 prepareAndroidDeckExport", androidConvert.contains("prepareAndroidDeckExport"))

        val desktopExport = sourceText("../shared/src/desktopMain/kotlin/com/gigi/tcg/ui/export/DesktopDeckExport.kt")
        assertTrue("桌面组牌器导出必须读行动导出档", desktopExport.contains("frameStyleActionExport()"))
        assertTrue("桌面组牌器导出必须读角色导出档", desktopExport.contains("frameStyleCharacterExport()"))
        assertTrue("桌面组牌器导出规格必须经 withFrameStyles", desktopExport.contains("withFrameStyles("))

        val desktopConvert = sourceText("../shared/src/desktopMain/kotlin/com/gigi/tcg/ui/export/DesktopDeckImageConvertPort.kt")
        assertTrue("桌面图码互转必须读行动导出档", desktopConvert.contains("frameStyleActionExport()"))
        assertTrue("桌面图码互转必须读角色导出档", desktopConvert.contains("frameStyleCharacterExport()"))
        assertTrue("桌面图码互转规格必须经 withFrameStyles", desktopConvert.contains("withFrameStyles("))
    }

    @Test
    fun `下载 VM 按牌型读两项下载档 不读旧键`() {
        val vm = sourceText("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens/carddetail/CardDetailViewModel.kt")
        assertTrue("下载 VM 必须读角色下载档", vm.contains("frameStyleCharacterDownload()"))
        assertTrue("下载 VM 必须读行动下载档", vm.contains("frameStyleActionDownload()"))
        assertFalse("下载 VM 不得再读旧单键 reader", vm.contains("characterDownloadFrameStyle()") || vm.contains("deckExportFrameStyle()"))
        assertTrue("下载 VM 必须经 resolveDownloadFrameStyleForCard 分派", vm.contains("resolveDownloadFrameStyleForCard"))
    }

    @Test
    fun `旧四个键字面量主源码 0 出现 新键只在读取封装文件`() {
        val roots = listOf(
            File("src/main/java"),
            File("../shared/src/jvmSharedMain/kotlin"),
            File("../shared/src/desktopMain/kotlin"),
            File("../shared/src/commonMain/kotlin"),
        )
        val legacy = listOf(
            "\"character_download_frame_style\"",
            "\"deck_export_frame_style\"",
            "\"character_export_frame_style\"",
            "\"card_frame_style\"",
        )
        val active = listOf(
            "\"frame_style_character_download\"",
            "\"frame_style_action_download\"",
            "\"frame_style_character_export\"",
            "\"frame_style_action_export\"",
        )
        val repoRoot = File("..")
        val holders = mutableListOf<String>()
        roots.forEach { root ->
            if (!root.exists()) return@forEach
            root.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
                val text = file.readText()
                if (legacy.any { text.contains(it) }) {
                    holders.add(file.relativeTo(repoRoot).path.replace('\\', '/') + " [legacy]")
                }
                if (active.any { text.contains(it) }) {
                    holders.add(file.relativeTo(repoRoot).path.replace('\\', '/') + " [active]")
                }
            }
        }
        val legacyHits = holders.filter { it.endsWith("[legacy]") }
        assertTrue("旧键字面量不得出现在主源码：$legacyHits", legacyHits.isEmpty())
        val activeHolders = holders.filter { it.endsWith("[active]") }.map { it.substringBefore(" [active]") }
        val allowed = setOf(
            "shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/export/DeckFrameStylePrefs.kt",
        )
        activeHolders.forEach { path ->
            assertTrue("新键字面量不得出现在 $path（只允许读取封装文件）", path in allowed)
        }
    }

    @Test
    fun `下载对话框两文件不含样式枚举与偏好键`() {
        val dialog = sourceText("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens/carddetail/MediaDownloadDialog.kt")
        val options = sourceText("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens/carddetail/CardDownloadOptions.kt")
        assertFalse("下载对话框不得引用 DeckFrameStyle", dialog.contains("DeckFrameStyle"))
        assertFalse("下载对话框不得出现卡框偏好键", dialog.contains("frame_style_"))
        assertFalse("下载选项不得引用 DeckFrameStyle", options.contains("DeckFrameStyle"))
        assertFalse("下载选项不得出现卡框偏好键", options.contains("frame_style_"))
    }

    @Test
    fun `卡面缓存 key 含样式`() {
        val software = sourceText("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/export/DeckImageSoftware.kt")
        assertTrue("缓存 key 必须是 源图 + 框样式 的二元组", software.contains("Pair<DeckRgbaImage, DeckFrameAsset>"))
        assertTrue("缓存 key 由 source 与 asset 拼成", software.contains("source to asset"))
    }

    @Test
    fun `样式条目当前值由 Compose 状态持有 选中后同步刷新`() {
        val entries = sourceText("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens/my/SettingsEntries.kt")
        assertTrue("当前值必须经 remember + mutableStateOf 承载", entries.contains("var current by remember { mutableStateOf(initial) }"))
        assertTrue("选中后必须同步更新本地 state", entries.contains("current = style"))
        assertFalse("下拉右侧文本不得直接读 prefs 不持有状态", entries.contains("trailing = styleLabel(prefs."))
    }
}
