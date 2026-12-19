// 组牌器的三语文案齐全 + 源码闸门（V57）。
// 只做字符串检查，不碰 Compose（工程无 Robolectric）。
// 闸门惯例：断言跑在剥掉注释的源码上（注释里提到某符号不算数）；新闸门都做过变异验证（改坏必红、还原必绿）。
package com.gigi.tcg.ui.screens.deckbuilder

import com.gigi.tcg.sourceText

import com.gigi.tcg.sourceFile

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckBuilderSourceGateTest {

    // 不再手抄键清单：从 values 动态抽出全部 `deckbuilder_*` / `cd_deckbuilder_*`，再要求三语键集**完全相等**。
    // 手抄清单每期都要补，漏一条只会在别的语言里红、且容易漏掉「新增键只加在 values」这种反向缺口。
    private val locales = listOf("values", "values-en", "values-zh-rTW")

    private fun stringKeys(dir: String): Set<String> {
        val text = File("src/main/res/$dir/strings.xml").readText()
        return Regex("""name="((?:cd_)?deckbuilder_[a-z0-9_]+)"""")
            .findAll(text)
            .map { it.groupValues[1] }
            .toSet()
    }

    @Test
    fun `every deck builder string exists in all three locales`() {
        val base = stringKeys("values")
        assertTrue("values 里应至少有 60 条组牌器文案，实际 ${base.size}", base.size >= 60)
        locales.forEach { dir ->
            assertEquals("$dir 的组牌器键集必须与 values 完全一致", base, stringKeys(dir))
        }
    }

    @Test
    fun `count strings keep two integer placeholders in every locale`() {
        val pattern = Regex("""name="(deckbuilder_role_count|deckbuilder_action_count)">([^<]*)<""")
        locales.forEach { dir ->
            val found = pattern.findAll(File("src/main/res/$dir/strings.xml").readText()).toList()
            assertEquals("$dir 应恰好有两条计数文案", 2, found.size)
            found.forEach { match ->
                val value = match.groupValues[2]
                assertTrue("$dir ${match.groupValues[1]} 缺第一个整数占位: $value", value.contains("%1\$d"))
                assertTrue("$dir ${match.groupValues[1]} 缺第二个整数占位: $value", value.contains("%2\$d"))
            }
        }
    }

    @Test
    fun `traditional chinese entry is real traditional text not a copy of simplified`() {
        fun value(dir: String): String? = Regex("""name="deckbuilder_entry">([^<]*)<""")
            .find(File("src/main/res/$dir/strings.xml").readText())?.groupValues?.get(1)
        assertEquals("组牌器", value("values"))
        assertEquals("組牌器", value("values-zh-rTW"))
        assertNotEquals(value("values"), value("values-zh-rTW"))
        assertEquals("Deck Builder", value("values-en"))
    }

    // ---- 源码闸门 ----

    /** P1-4c：组牌器源码大多在 :shared（jvmSharedMain），个别仍在 :app ⇒ 交给全局 [sourceFile] 探测 */
    private fun deckbuilderSource(name: String): File =
        sourceFile("src/main/java/com/gigi/tcg/ui/screens/deckbuilder/$name")

    private fun code(name: String): String =
        deckbuilderSource(name).readLines()
            .filterNot { it.trim().startsWith("//") }
            .joinToString("\n")

    @Test
    fun `desktop deck builder uses a right side panel and mobile keeps the bottom sheet`() {
        val route = code("DeckBuilderRoute.kt")
        assertTrue("桌面必须有右侧常驻牌组栏", route.contains("DeckSidePanel("))
        assertTrue("桌面牌组栏与左侧卡池并列", route.contains("DeckDrawerPane("))
        assertTrue("卡池必须独立成 pane，桌面和手机共用", route.contains("DeckPoolPane("))
        assertTrue("手机仍保留 BottomSheetScaffold", route.contains("BottomSheetScaffold("))
        assertTrue("手机抽屉不许被拖没：skipHiddenState 必须为 true", route.contains("skipHiddenState = true"))
        assertTrue("手机胜冠卡组进入必须默认展开抽屉", route.contains("SheetValue.Expanded"))
        assertTrue("普通组牌器仍从收起态进入", route.contains("else SheetValue.PartiallyExpanded"))
        assertFalse("组牌器不再展示手势说明小字", route.contains("showGestureHint"))
        assertTrue("手机展开态返回必须先收起抽屉", route.contains("BackHandler(enabled = !desktop && sheetExpanded)"))
        assertTrue("返回只收起不离开页面", route.contains("sheetState.partialExpand()"))
    }

    @Test
    fun `desktop side panel has a bounded width and a persistent divider`() {
        val route = code("DeckBuilderRoute.kt")
        assertTrue("侧栏宽度必须由纯函数推导", route.contains("deckSidePanelWidthDp("))
        assertTrue("右侧栏固定宽度", route.contains(".width(width)"))
        assertTrue("左右之间有 1dp 分隔线", route.contains(".width(1.dp)"))
        assertTrue("卡池容器必须裁掉滚出上界的卡片", code("DeckPool.kt").contains("clipToBounds()"))
        val desktopBranch = route.substringAfter("if (desktop)").substringBefore("} else {")
        assertFalse("桌面分支不得再给底部 dock 留 body padding", desktopBranch.contains("padding(bodyPadding)"))
    }

    @Test
    fun `deck builder screens never hardcode colors or ask the system dark theme`() {
        listOf("DeckBuilderRoute.kt", "DeckDrawer.kt", "DeckBuilderTiles.kt", "DeckImportDialog.kt", "DeckPool.kt", "DeckShareCodeSheet.kt").forEach { name ->
            val src = code(name)
            assertFalse("$name 不得就地写死颜色", src.contains("Color(0x"))
            assertFalse("$name 判深浅走 colorScheme，不用 isSystemInDarkTheme", src.contains("isSystemInDarkTheme("))
        }
    }

    @Test
    fun `card pool grid keys stay identity based for item animations`() {
        val pool = code("DeckPool.kt")
        assertTrue("卡池 key 必须按卡 id 认人（ordering 动画靠它）", pool.contains("PoolEntry.Card(poolCardKey(card, index, duplicatedIds), card)"))
        assertTrue("id 重复时才拼下标兜底", pool.contains("duplicatedIds"))
        assertTrue(
            "卡池筛选必须复用 domain 的纯函数，不得就地重写规则",
            pool.contains("filterRolePoolMulti(") && pool.contains("filterActionPoolMulti("),
        )
        assertTrue("卡池搜索必须复用纯函数", pool.contains("searchRolePool(") && pool.contains("searchActionPool("))
        assertTrue("卡池排序必须复用纯函数", pool.contains("rolePoolGroups(") && pool.contains("actionPoolGroups("))
    }

    @Test
    fun `readonly drawer keeps menu but hides undo redo and disables destructive items`() {
        val drawer = code("DeckDrawer.kt")
        assertFalse("只读态不得再显示「只读」字样", drawer.contains("my_challenge_readonly"))
        assertTrue("只读态必须隐藏撤销/重做", drawer.contains("if (!state.readOnly) {"))
        assertTrue("导入入口可见但只读禁用", drawer.contains("enabled = !state.readOnly && !busy,"))
        assertTrue("清空入口可见但只读禁用", drawer.contains("enabled = canClear && !busy && !state.readOnly,"))
        val route = code("DeckBuilderRoute.kt")
        assertFalse("组牌器不得保留手势提示状态", route.contains("gestureHint"))
    }

    @Test
    fun `drawer exposes output actions gated by completeness and reuses the shell export result`() {
        val drawer = code("DeckDrawer.kt")
        assertTrue("抽屉必须有生成分享码按钮", drawer.contains("Res.string.deckbuilder_generate_code"))
        assertTrue("抽屉必须有导出卡组图按钮", drawer.contains("Res.string.deckbuilder_export_image"))
        // 2026-12-15 门槛拆分：生成分享码仍要求满编（canProduce），导出图片只要有牌（canExportImage）。
        // 两个按钮各一处 ⇒ 两种把关各查一次；只删其中一个按钮的把关时，闸门要红。
        assertTrue(
            "生成分享码必须由 canProduce 把关",
            drawer.contains("enabled = canProduce && !busy && !exporting"),
        )
        assertTrue(
            "导出图片必须由 canExportImage 把关（不满编也允许导出）",
            drawer.contains("enabled = canExportImage && !busy && !exporting"),
        )
        val route = code("DeckBuilderRoute.kt")
        // V61/P2-6：导出结果回到主壳底部 Snackbar +「查看」，不再由 Route 自己维护顶部 banner
        assertTrue("导出插槽必须把主壳出口当回调传下去", route.contains("LocalDeckExporter.current(") && route.contains("onShowExportResult,"))
        assertFalse("Route 不再自己维护顶部 banner", route.contains("ExportBannerBar("))
        assertFalse("Route 不再保留 exportBanner 状态", route.contains("exportBanner"))
        // 两个按钮必须各自挂到真实回调（只放文案不算接上）
        assertTrue("生成按钮必须挂 generateShareCode", route.contains("onGenerateCode = viewModel::generateShareCode,"))
        assertTrue("导出按钮必须挂 exporter.run", route.contains("onExportImage = exporter.run,"))
        assertTrue("撤销必须挂 ViewModel.undo", route.contains("onUndo = viewModel::undo,"))
        assertTrue("重做必须挂 ViewModel.redo", route.contains("onRedo = viewModel::redo,"))
        // V60/P0：生成成功后不再自动写剪贴板，而是打开二级面板（复制 / 分享由玩家点）
        assertTrue("生成分享码必须打开二级面板", route.contains("DeckShareCodeSheet("))
        assertTrue("CodeReady 只负责把 code 交给面板", route.contains("shareCode = notice.code"))
        assertFalse(
            "生成分享码不得再自动写剪贴板",
            route.contains("clipboard.setText(AnnotatedString(notice.code))"),
        )
        // 导出动作直接走 prepare/save/close 落盘流程，不渲染预览、不弹对话框；结果经 onResult 回抛给 Route
        val exporter = code("DeckExport.kt")
        assertTrue("宿主必须构造 AndroidDeckExportPlatform", exporter.contains("AndroidDeckExportPlatform("))
        assertTrue("宿主必须直接 prepare 会话", exporter.contains("platform.prepare()"))
        assertTrue("宿主必须直接 save 落盘", exporter.contains("session.save()"))
        assertTrue("宿主必须 finally close 会话", exporter.contains("session.close()"))
        assertFalse("宿主不得引用 DeckExportDialog", exporter.contains("DeckExportDialog"))
        assertTrue("结果必须回抛 onResult", exporter.contains("onResult("))
        val dialogFile = File("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/export/DeckExportDialog.kt")
        assertFalse("DeckExportDialog.kt 已删除", dialogFile.exists())
    }

    @Test
    fun `drawer wires tap removal all the way down to action stacks`() {
        // V58 静态验收 R1：onRemoveOne 曾在 ActionStackGrid 断链（减 1 对行动牌失效）。JVM 测试摸不到 UI，
        // 用源码闸门钉住这条接线。⚠ 断言要挑「只有正确实现才满足」的：DeckDrawer 自己的签名也含
        // `onRemoveOne: (Int) -> Unit`，所以必须**限定在 ActionStackGrid 的签名块内**检查。
        val drawer = code("DeckDrawer.kt")
        val gridStart = drawer.indexOf("private fun ActionStackGrid(")
        assertTrue("找不到 ActionStackGrid 的定义", gridStart >= 0)
        val gridSignature = drawer.substring(gridStart, drawer.indexOf(") {", gridStart))
        assertTrue("ActionStackGrid 的签名必须含 onRemoveOne", gridSignature.contains("onRemoveOne: (Int) -> Unit"))
        // 调用处（DeckDrawer → ActionStackGrid）与槽位（ActionStackGrid → SlotCell）各要传一次 ⇒ 至少 2 处
        val passThroughCount = Regex("onRemoveOne = onRemoveOne,").findAll(drawer).count()
        assertTrue("onRemoveOne 必须从调用处与槽位各传一次（实际 $passThroughCount 处）", passThroughCount >= 2)
        assertTrue("槽位必须把 onRemoveOne 挂到编辑态 onClick（V60/P0 点卡面 = −1）", drawer.contains("onRemoveOne?.let"))
        assertTrue("只读态点卡面改走详情，不得减牌", drawer.contains("if (readOnly) openDetail else"))
        assertTrue("长按必须挂详情（点击与长按分工）", drawer.contains("onLongClick = openDetail"))
        assertTrue("角色牌没有 wiki_url，长按详情必须按名称查图鉴索引", drawer.contains("roleWikiIndex[card.name]"))
    }

    @Test
    fun `workspace route is registered so the shell draws the title and back arrow`() {
        val nav = sourceText("src/main/java/com/gigi/tcg/ui/navigation/GigiNavHost.kt")
        assertTrue(nav.contains("""private const val ROUTE_DECK_WORKSPACE = "deckbuilder""""))
        assertTrue("标题表必须登记（顶栏标题 + 返回箭头都由它给）", nav.contains("ROUTE_DECK_WORKSPACE to Res.string.deckbuilder_entry,"))
        assertTrue(nav.contains("composable(ROUTE_DECK_WORKSPACE)"))
    }

    @Test
    fun `deck workspace entry lives in the profile more-features card, not as a global fab`() {
        val nav = sourceText("src/main/java/com/gigi/tcg/ui/navigation/GigiNavHost.kt")
        // 2026-12-15 二轮：组牌器与 UID 查询都不能是「顶栏一个、FAB 一个」的常驻按钮。
        // 现状 = 两个入口都进「我的 → 更多功能」，壳层不再有任何组牌 FAB / Rail / 顶栏查询按钮。
        assertFalse("壳层不得保留组牌 FAB", nav.contains("ExtendedFloatingActionButton("))
        assertFalse("壳层不得保留 Rail 顶部组牌按钮", nav.contains("RailComposeButton("))
        assertTrue(
            "「我的」页通过回调打开组牌器",
            nav.contains("onOpenDeckWorkspace ="),
        )

        val my = listOf(
            File("src/main/java/com/gigi/tcg/ui/screens/my/MyRoute.kt"),
            File("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens/my/MyRoute.kt"),
        ).first { it.exists() }.readText()
        // 账户页 = 账户 + 我的资产 + 更多功能 + 关于；组牌器与玩家查询同属「更多功能」，胜冠/收藏仍不许回流。
        assertTrue("组牌入口必须在更多功能卡里", my.contains("deckbuilder_entry"))
        assertTrue("玩家查询入口必须在同一更多功能卡", my.contains("Res.string.query_title"))
        assertTrue("更多功能分区必须存在", my.contains("my_section_more"))
        assertFalse("胜冠/收藏不许回流账户页", my.contains("my_section_records"))
        assertTrue("账户页保留卡组入口", my.contains("label = stringResource(Res.string.my_deck_entry)"))
        assertTrue("账户页保留卡背入口", my.contains("label = stringResource(Res.string.my_cardback_entry)"))
        assertTrue("关于分区承载说明", my.contains("Res.string.profile_section_settings"))
        // 二轮：检查更新条目不再挂版本名副标题（版本码本就不展示）。
        assertFalse("检查更新行不得再带版本号副标题", my.contains("subtitle = container.appVersionName"))
    }

    @Test
    fun `profile settings split into download export about cards`() {
        val my = listOf(
            File("src/main/java/com/gigi/tcg/ui/screens/my/MyRoute.kt"),
            File("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens/my/MyRoute.kt"),
        ).first { it.exists() }.readText()
        // 三张独立分区卡：下载 → 导出 → 关于（关于卡不再混样式/字体行）
        val downloadIdx = my.indexOf("Res.string.my_section_download")
        val exportIdx = my.indexOf("Res.string.my_section_export")
        val aboutIdx = my.indexOf("Res.string.profile_section_settings")
        assertTrue("下载分区必须存在", downloadIdx >= 0)
        assertTrue("导出分区必须存在", exportIdx >= 0)
        assertTrue("关于分区必须存在", aboutIdx >= 0)
        assertTrue("下载卡在导出卡之前", downloadIdx < exportIdx)
        assertTrue("导出卡在关于卡之前", exportIdx < aboutIdx)
        // 下载卡两行：角色牌边框 → 行动牌边框；导出卡两行边框 + 字体
        val roleDownloadIdx = my.indexOf("CharacterDownloadStyleEntryRow(")
        val actionDownloadIdx = my.indexOf("ActionDownloadStyleEntryRow(")
        val roleExportIdx = my.indexOf("CharacterExportFrameEntryRow(")
        val actionExportIdx = my.indexOf("ActionExportFrameEntryRow(")
        val fontIdx = my.indexOf("FontEntryRow(")
        assertTrue("下载卡两行齐全且顺序一致", roleDownloadIdx in 0..actionDownloadIdx)
        assertTrue("下载行必须在导出分区之前", actionDownloadIdx < exportIdx)
        assertTrue("导出卡边框两行齐全且顺序一致", roleExportIdx in 0..actionExportIdx)
        assertTrue("字体行必须在导出分区之前", fontIdx in 0..aboutIdx)
        val aboutSection = my.substring(aboutIdx)
        assertFalse("关于卡不得再放角色牌下载行", aboutSection.contains("CharacterDownloadStyleEntryRow("))
        assertFalse("关于卡不得再放行动牌下载行", aboutSection.contains("ActionDownloadStyleEntryRow("))
        assertFalse("关于卡不得再放角色牌导出行", aboutSection.contains("CharacterExportFrameEntryRow("))
        assertFalse("关于卡不得再放行动牌导出行", aboutSection.contains("ActionExportFrameEntryRow("))
        assertFalse("关于卡不得再放字体行", aboutSection.contains("FontEntryRow("))
        // 旧结构行名不得回流
        assertFalse("下载/导出卡不得再放旧卡牌样式行", my.contains("CardStyleEntryRow("))
        assertFalse("下载/导出卡不得再放旧角色卡导出行", my.contains("CharacterExportStyleEntryRow("))
        assertFalse("下载/导出卡不得再放旧两项结构行", my.contains("DeckExportStyleEntryRow("))
    }

    // ---- V64 视觉收口闸门（用户第二轮截图反馈 + 子代理复审缺口） ----

    @Test
    fun `pool icons keep a funnel and a two-arrow sort glyph`() {
        val pool = code("DeckPool.kt")
        assertTrue("筛选图标必须是漏斗", pool.contains("Icons.Outlined.FilterAlt"))
        assertFalse("筛选图标不得退回列表样式", pool.contains("Icons.Outlined.FilterList"))
        assertTrue("排序图标必须是上下反向双箭头", pool.contains("Icons.Outlined.SwapVert"))
        assertFalse("排序图标不得退回 Sort", pool.contains("Icons.Outlined.Sort"))
    }

    @Test
    fun `pool never shows how many cards match the filter`() {
        val pool = code("DeckPool.kt")
        assertFalse("搜索框右侧不得显示符合筛选的数量", pool.contains("deckbuilder_result_count"))
        assertFalse("搜索框不再有 trailing 插槽", code("DeckPool.kt").contains("trailing = {"))
    }

    @Test
    fun `drawer title row has no redundant caption and keeps the type labels`() {
        val drawer = code("DeckDrawer.kt")
        assertFalse("标题行不再显示「当前牌组」这类零信息量文案", drawer.contains("deckbuilder_current_deck"))
        assertTrue("计数必须带类型文案（角色牌/行动牌）", drawer.contains("Res.string.deckbuilder_role_count"))
        assertTrue(drawer.contains("Res.string.deckbuilder_action_count"))
        assertTrue("放不下时才退回纯数字，全称保留给读屏", drawer.contains("contentDescription = roleLabel"))
    }

    @Test
    fun `drawer expands to fill below the tab row and no height formula remains`() {
        val drawer = code("DeckDrawer.kt")
        val route = code("DeckBuilderRoute.kt")
        assertFalse("不得残留 0.77 封顶", drawer.contains("DRAWER_EXPANDED_HEIGHT_FRACTION"))
        assertFalse("不得残留抽屉高度公式", drawer.contains("drawerContentHeightDp"))
        assertTrue("抽屉内容铺满 BottomSheet", drawer.contains(".fillMaxSize()"))
        assertTrue("TabRow 提到 Scaffold 外", route.contains("DeckPoolTabRow("))
        assertTrue("圆角交给跟手的 Shape，不再硬切", route.contains("DeckSheetShape("))
        assertFalse("不得按 targetValue 瞬切直角", route.contains("sheetShape = if ("))
        assertTrue("进度条固定 4dp 槽位", drawer.contains(".height(4.dp)"))
    }

    @Test
    fun `both pool grids stay alive and only switch alpha and z order`() {
        val pool = code("DeckPool.kt")
        assertTrue(pool.contains("RolePoolGrid("))
        assertTrue(pool.contains("ActionPoolGrid("))
        assertTrue("两个网格都保活", pool.contains(".zIndex("))
        assertTrue("隐藏网格不进入读屏树", pool.contains("clearAndSetSemantics"))
        val drawer = code("DeckDrawer.kt")
        assertFalse("拖动时正文不得整块消失", drawer.contains("if (expanded)"))
        assertTrue("正文常驻滚动", drawer.contains(".verticalScroll(bodyScrollState)"))
    }

    @Test
    fun `pool grid items animate on sort and filter changes`() {
        val pool = code("DeckPool.kt")
        assertTrue("卡面与分区标题都要走统一动效", pool.contains("poolCardMotion()"))
        assertTrue("分区标题只淡入淡出不位移", pool.contains("poolHeaderMotion()"))
        assertFalse("不得再各自手写 animateItem", pool.contains("Modifier.animateItem()"))
        assertTrue("key 不得带下标，否则换序只能淡入淡出", pool.contains("poolCardKey("))
        assertFalse("旧 key 混了下标", pool.contains("stableItemKey"))
        val motion = code("DeckPoolMotion.kt")
        assertTrue("统一的位移动画是短 tween", motion.contains("tween(durationMillis = PLACEMENT_MS"))
        assertTrue("标题不参与位移", motion.contains("placementSpec = null"))
        assertFalse("不用带回弹的 spring", motion.contains("spring("))
        assertTrue("滚动复位走同帧生效的 requestScrollToItem", pool.contains("requestScrollToItem(0)"))
        assertFalse("挂起式 scrollToItem 会让动画先跑再跳顶", pool.contains(".scrollToItem(0)"))
        assertTrue("标题与卡面摊平成一条带 key 的列表", pool.contains("private sealed interface PoolEntry"))
        assertTrue("网格只做一次 items 调用，换序时复用已组合卡面", pool.contains("key = { it.key }"))
        assertFalse("不得再按分区多次 items（会重建整屏卡面）", pool.contains("itemsIndexed("))
    }

    @Test
    fun `sort switch cross fades instead of flying every card`() {
        val pool = code("DeckPool.kt")
        assertTrue("排序切换走整块换页", pool.contains("rememberPoolTransition("))
        assertTrue("先淡出", pool.contains("outAlpha.animateTo(0f"))
        assertTrue("再淡入", pool.contains("inAlpha.animateTo(1f"))
        assertTrue("新排序在淡出开始时立刻应用（新内容藏在旧内容下面组合）", pool.contains("applied = target"))
        assertTrue("换页期间关掉逐卡动画", pool.contains("animateItems = !roleFx.bulk"))
        assertTrue("新内容透明度走 graphicsLayer，不逐帧重组", pool.contains("roleFx.inAlpha.value"))
        assertTrue("旧内容独立成层淡出", pool.contains("roleFx.outgoing?.let"))
        assertTrue("旧层不可滚动，避免两层抢手势", pool.contains("userScrollEnabled = false"))
    }

    @Test
    fun `pool card search accepts pinyin and initials`() {
        val model = code("DeckBuilderModel.kt")
        assertTrue("统一的拼音键只算一次", model.contains("fun cardNameKeys(")) // P1-3b：internal→public，去掉前缀断言
        assertTrue("拉丁输入按音节逐字消费", model.contains("private fun consumeSyllables("))
        assertTrue("全拼与首字母两路都试", model.contains("initialsOnly = false") && model.contains("initialsOnly = true"))
        assertTrue("多音字保留全部读法", model.contains("private fun hanyuPinyin(ch: Char): List<String>"))
    }

    @Test
    fun `filter header uses a filter-off icon instead of a text button`() {
        val filter = code("DeckFilterSheet.kt")
        assertTrue(filter.contains("Icons.Outlined.FilterAltOff"))
        assertFalse("清除不得退回文本按钮", filter.contains("TextButton(onClick = onClearFilters"))
    }

    @Test
    fun `selecting the third role never switches the pool tab and gives no inline hint`() {
        val vm = code("DeckBuilderViewModel.kt")
        assertFalse("F5：选满 3 角色不得自动跳行动牌", vm.contains("copy(poolTab = PoolTab.Actions)"))
        assertFalse("满编提示已删除，满编点未选牌应静默 no-op", vm.contains("DeckInlineHint"))
        assertFalse("卡池不得再画满编红字", code("DeckPool.kt").contains("state.inlineHint"))
    }

    @Test
    fun `action layout is a checkable menu item persisted in prefs`() {
        val drawer = code("DeckDrawer.kt")
        val route = code("DeckBuilderRoute.kt")
        assertTrue(drawer.contains("Res.string.deckbuilder_action_layout_flat"))
        assertTrue("选中态手写 surfaceContainerHighest", drawer.contains("surfaceContainerHighest"))
        assertTrue("默认平铺", route.contains("storedActionLayout"))
        assertTrue("偏好落容器端口（Android 实现仍是 deckbuilder_ui 那份 SharedPreferences）", route.contains("action_card_layout") && route.contains("uiPrefs"))
    }

    @Test
    fun `menu selection is expressed by background only, no check icons`() {
        val drawer = code("DeckDrawer.kt")
        val pool = code("DeckPool.kt")
        assertFalse("抽屉菜单不得再放勾选图标", drawer.contains("Icons.Outlined.Check"))
        assertFalse("排序菜单不得再放勾选图标", pool.contains("Icons.Outlined.Check"))
        assertFalse("排序菜单不得靠 leadingIcon 占位", pool.contains("leadingIcon = if (sort == selected)"))
        assertTrue("排序选中态靠底色", pool.contains("Modifier.background(selectedBg)"))
    }

    @Test
    fun `camp filters follow the official thirteen camp order`() {
        val pool = code("DeckPool.kt")
        val order = listOf(
            "蒙德", "璃月", "稻妻", "须弥", "枫丹", "纳塔", "挪德卡莱", "至冬",
            "愚人众", "镀金旅团", "魔物", "圣骸兽", "寰宇劫灭",
        )
        var last = -1
        order.forEach { camp ->
            val index = pool.indexOf("TextFilterOption(\"$camp\"")
            assertTrue("缺阵营 $camp 或顺序错误", index > last)
            last = index
        }
    }

    @Test
    fun `share code dialog stays minimal with no warning error or help text`() {
        val dialog = code("DeckImportDialog.kt")
        assertFalse("导入框不得再读剪贴板", dialog.contains("ContentPaste") || dialog.contains("Clipboard"))
        assertFalse("不得使用浮动 label", dialog.contains("label = {"))
        assertTrue("输入框保留简短 prompt", dialog.contains("placeholder = { Text(stringResource(Res.string.deckbuilder_import_hint)) }"))
        assertFalse("不得保留支持/错误文本", dialog.contains("supportingText") || dialog.contains("isError"))
        assertFalse("不得保留覆盖警告", dialog.contains("overwrite_hint"))
        assertFalse("对话框不得再内嵌图片导入按钮", dialog.contains("onPickImage") || dialog.contains("deckbuilder_import_image"))
        assertTrue("标题必须是分享码导入", dialog.contains("Res.string.deckbuilder_import_title"))
    }

    @Test
    fun `drawer more menu has adjacent share code and image import entries`() {
        val drawer = code("DeckDrawer.kt")
        val codeIdx = drawer.indexOf("Res.string.deckbuilder_import_title")
        val imageIdx = drawer.indexOf("Res.string.deckbuilder_import_image")
        assertTrue("抽屉菜单必须有分享码导入", codeIdx >= 0)
        assertTrue("抽屉菜单必须有图片导入", imageIdx >= 0)
        assertTrue("图片导入必须与分享码导入并列且紧随其后", imageIdx > codeIdx)
        val route = code("DeckBuilderRoute.kt")
        assertTrue("图片导入必须直接调起选图器", route.contains("onPickImage = { startImageImport() }"))
        assertTrue("图片导入先收起抽屉露出已有顶部加载条", route.contains("if (!desktop) scope.launch { sheetState.partialExpand() }"))
        assertTrue(
            "组牌器把加载态（含导出落盘中）同步给主壳顶栏右上角唯一圆形加载器",
            route.contains("onTopBarLoadingChange") &&
                route.contains("state.poolLoading || state.imageImporting || exporter.exporting"),
        )
        assertFalse(
            "dock 标题行不得自绘第二套进度圈（导出中也走顶栏唯一加载器）",
            drawer.contains("CircularProgressIndicator"),
        )
        val pool = code("DeckPool.kt")
        assertFalse("卡池顶部不得再保留横向进度条", pool.contains("LinearProgressIndicator"))
        val nav = sourceText("src/main/java/com/gigi/tcg/ui/navigation/GigiNavHost.kt")
        assertTrue("组牌器顶栏右侧改为圆形加载进度条", nav.contains("currentRoute == ROUTE_DECK_WORKSPACE") && nav.contains("CircularProgressIndicator("))
        assertTrue("圆形加载进度条尺寸符合工程规范（48dp 槽内 24dp、2dp 描边）", nav.contains(".size(24.dp)") && nav.contains("Modifier.size(48.dp)") && nav.contains("strokeWidth = 2.dp"))
        assertTrue("加载进度条出现/消失带透明度动画", nav.contains("animateFloatAsState(") && nav.contains(".alpha(loadingAlpha)"))
        assertFalse("不得给 dock / 抽屉额外接图片导入进度条", drawer.contains("state.resolving || state.imageImporting"))
        assertFalse("图片导入不再经过对话框", route.contains("imageProgressText") || route.contains("onPickImage = { launchDeckImagePicker() },\n            onDismiss"))
    }

    @Test
    fun `import results use plain bottom snackbar text only`() {
        val route = code("DeckBuilderRoute.kt")
        assertTrue("分享码导入成功用简洁 Snackbar", route.contains("showToast(importSuccessText)"))
        assertTrue("分享码 / 图片导入失败用简洁 Snackbar", route.contains("showToast(importFailedText)"))
        assertFalse("不再拼接低置信 / 缺失等数量说明", route.contains("lowConfidenceNames") || route.contains("missingRoles"))
        val values = File("../shared/src/commonMain/composeResources/values/strings.xml").readText()
        assertTrue("成功文案为导入成功", values.contains("name=\"deckbuilder_import_done\">导入成功<"))
        assertTrue("失败文案为导入失败", values.contains("name=\"deckbuilder_import_failed\">导入失败<"))
    }

    @Test
    fun `dead deck builder strings stay deleted`() {
        val dead = listOf(
            "deckbuilder_result_count",
            "deckbuilder_filter_apply",
            "deckbuilder_filter_with_count",
            "deckbuilder_import_paste",
            "deckbuilder_clipboard_empty",
            "deckbuilder_sort_cost",
            "deckbuilder_sort_name",
            "deckbuilder_sort_type",
            "deckbuilder_import_overwrite",
            "deckbuilder_current_deck",
            "deckbuilder_share_code_hint",
        )
        locales.forEach { dir ->
            val text = File("src/main/res/$dir/strings.xml").readText()
            dead.forEach { key ->
                assertFalse("$dir 残留死字符串 $key", text.contains("name=\"$key\""))
            }
        }
    }
}
