// 图码互转页的结构闸门（2026-12-17）：把用户拍板的产品形态钉在源码层，防止后续迭代退回旧方案。
// 工程无 Compose UI 测试，沿用 sourceText 闸门惯例：只断言结构/符号，不启动窗口。
package com.gigi.tcg.ui.screens.deckconvert

import com.gigi.tcg.sourceText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckConvertSourceGateTest {

    private val route by lazy { sourceText("src/main/java/com/gigi/tcg/ui/screens/deckconvert/DeckConvertRoute.kt") }
    private val reviewCard by lazy { sourceText("src/main/java/com/gigi/tcg/ui/screens/deckconvert/ReviewCard.kt") }
    private val outputCard by lazy { sourceText("src/main/java/com/gigi/tcg/ui/screens/deckconvert/ConvertOutputCard.kt") }
    private val viewModel by lazy { sourceText("src/main/java/com/gigi/tcg/ui/screens/deckconvert/DeckConvertViewModel.kt") }
    private val useCase by lazy { sourceText("src/main/java/com/gigi/tcg/domain/deck/convert/DeckConvertUseCase.kt") }
    private val nav by lazy { sourceText("src/main/java/com/gigi/tcg/ui/navigation/GigiNavHost.kt") }
    private val my by lazy { sourceText("src/main/java/com/gigi/tcg/ui/screens/my/MyRoute.kt") }

    /** 去掉注释行，只对真实代码 / 文案断言（注释里会写「不写默认」这类说明） */
    private fun codeOnly(text: String): String =
        text.replace(Regex("(?s)/\\*.*?\\*/"), "").replace(Regex("(?m)//.*$"), "")

    @Test
    fun `convert page has no full deck grid and keeps review list as the main body`() {
        val all = route + reviewCard + outputCard
        assertFalse("不得出现全量卡面网格", all.contains("LazyVerticalGrid"))
        assertFalse("不得出现全量卡面网格", all.contains("GridCells"))
        assertTrue("待核对列表必须是占主体的 LazyColumn", route.contains("LazyColumn("))
        assertTrue("待核对列表必须 weight(1f) 占据主体", route.contains("modifier = Modifier.weight(1f)"))
        assertTrue("待核对区头必须吸顶", route.contains("stickyHeader("))
        assertTrue("产物卡进主体列表（不再有底部托盘）", route.contains("item(key = \"code-output\")"))
        assertFalse("不得退回 BottomSheetScaffold 底部托盘", route.contains("BottomSheetScaffold"))
        assertFalse("不得有底部托盘/底栏", route.contains("bottomBar"))
    }

    @Test
    fun `review card shows enlarged crop plus two pool style candidates and no default or neither text`() {
        assertTrue("必须展示原图裁剪", reviewCard.contains("argbToImageBitmap(item.crop.width"))
        assertTrue("必须遍历候选项（一槽两候选）", reviewCard.contains("item.candidates.forEach"))
        assertTrue(
            "选中态对齐组牌器 PoolCard：只贴卡面描 2dp 主色边",
            reviewCard.contains(".border(2.dp, MaterialTheme.colorScheme.primary, DeckCardShape)"),
        )
        assertTrue("选中描边必须 matchParentSize 贴卡面而非整块瓦片", reviewCard.contains(".matchParentSize()"))
        assertTrue("候选手牌统一用 DeckCardShape", reviewCard.contains("DeckCardShape"))
        assertFalse("不得再用 Check 角标", reviewCard.contains("Icons.Outlined.Check"))
        assertFalse("不得再用整块 primaryContainer 底色", reviewCard.contains("primaryContainer"))
        assertTrue("候选项必须可单选（RadioButton 语义）", reviewCard.contains("role = Role.RadioButton"))
        val reviewCode = codeOnly(reviewCard)
        assertFalse("不得写「默认」文本", reviewCode.contains("默认"))
        assertFalse("不得有「都不是」选项", reviewCode.contains("都不是"))
        assertFalse("卡内不得挂跳转按钮", reviewCard.contains("onOpenDeckBuilder"))
        // 三列等宽：示例裁剪与两个候选同宽同高，共用同一宽度槽位
        assertTrue("三列按等宽计算（间距 8dp）", reviewCard.contains("val tileWidth = ((maxWidth - REVIEW_GAP * 2) / 3f)"))
        assertEquals(
            "示例图与候选必须共用同一宽度槽位",
            2,
            Regex("Modifier\\.width\\(tileWidth\\)").findAll(reviewCard).count(),
        )
        // clip 必须在 selectable / clickable 之前：水波纹才会被圆角裁掉（对齐组牌器 DeckCardFace）
        val clipIdx = reviewCard.indexOf(".clip(DeckCardShape)")
        val selectIdx = reviewCard.indexOf(".selectable(")
        val clickIdx = reviewCard.indexOf(".clickable(")
        assertTrue("clip 必须先于 selectable", clipIdx >= 0 && clipIdx < selectIdx)
        assertTrue("clip 必须先于 clickable", clipIdx < clickIdx)
        // 示例图点击只保留圆角水波纹反馈、不再弹预览对话框
        val cropStart = reviewCard.indexOf("private fun CropTile")
        val cropEnd = reviewCard.indexOf("private fun CandidateTile")
        assertTrue("CropTile 函数必须存在", cropStart >= 0 && cropEnd > cropStart)
        val cropTile = reviewCard.substring(cropStart, cropEnd)
        assertTrue("示例图水波纹：clip 之后保留 clickable 且点击无动作", cropTile.contains("clickable(onClick = {})"))
        assertTrue("示例图铺满圆角主区域（Crop 而非 Fit，避免上下 letterbox）", cropTile.contains("ContentScale.Crop"))
        assertFalse("示例图不得再用 ContentScale.Fit", cropTile.contains("ContentScale.Fit"))
        assertFalse("示例图不得再弹预览对话框", reviewCard.contains("AlertDialog("))
        assertFalse("不得残留 CropPreviewDialog", reviewCard.contains("CropPreviewDialog"))
        assertFalse("不得残留 previewOpen 状态", reviewCard.contains("previewOpen"))
        assertFalse("示例图不得再引用 action_close", reviewCard.contains("action_close"))
        assertTrue("示例图与候选卡面顶部对齐（无牌名不整列居中下沉）", reviewCard.contains("verticalAlignment = Alignment.Top"))
    }

    @Test
    fun `deck builder entry is removed from review header and only kept on blocked output card`() {
        assertFalse("区头不得再用编辑图标", route.contains("Icons.Outlined.Edit"))
        assertFalse("区头不得再挂去组牌器入口", route.contains("Res.string.deckconvert_open_deckbuilder"))
        assertFalse("区头不得再有去组牌器按钮", route.contains("IconButton(onClick = onOpenDeckBuilder)"))
        assertTrue("blocked 产物卡仍用 Icons.Outlined.Edit", outputCard.contains("Icons.Outlined.Edit"))
        assertTrue(
            "blocked 产物卡图标按钮带「去组牌器补全」无障碍描述",
            outputCard.contains("Res.string.deckconvert_open_deckbuilder_complete"),
        )
        assertTrue("blocked 产物卡仍是 IconButton", outputCard.contains("IconButton(onClick = onOpenDeckBuilder)"))
        assertFalse("不得用文字按钮去组牌器", route.contains("TextButton(onClick = onOpenDeckBuilder)"))
        assertFalse("不得用文字按钮去组牌器", outputCard.contains("TextButton(onClick = onOpenDeckBuilder)"))
    }

    @Test
    fun `collapsed code source hides the 68 char code and edit reopens the input`() {
        assertTrue(
            "折叠态由 codeEditing 控制",
            route.contains("if (source is CodeSourceState.Done && !state.codeEditing)"),
        )
        assertTrue("折叠态只显示「分享码」标签", route.contains("Res.string.deckconvert_code_label"))
        assertTrue("点「编辑」重新进入输入态", route.contains("onClick = viewModel::editCode"))
        val start = route.indexOf("if (source is CodeSourceState.Done && !state.codeEditing)")
        val end = route.indexOf("OutlinedTextField(", start)
        assertTrue("折叠态分支必须存在", start >= 0 && end > start)
        val collapsed = route.substring(start, end)
        assertFalse("折叠态不得渲染 68 位码文本", collapsed.contains("source.code"))
        assertFalse("折叠态不得渲染输入值", collapsed.contains("state.codeText"))
        assertTrue("输入态仍是 OutlinedTextField", route.contains("OutlinedTextField("))
    }

    @Test
    fun `reencoding disables copy and share while in flight`() {
        val encodingStart = outputCard.indexOf("private fun EncodingContent")
        val readyStart = outputCard.indexOf("private fun CodeReadyContent")
        assertTrue("编码中内容必须存在", encodingStart >= 0 && readyStart > encodingStart)
        val encoding = outputCard.substring(encodingStart, readyStart)
        assertTrue("旧码置灰", encoding.contains("dimmed = true"))
        assertTrue("编码中复制禁用", encoding.contains("enabled = false"))
        assertTrue("编码中分享禁用", encoding.contains("FilledTonalButton(onClick = {}, enabled = false"))
        assertTrue("生成分享码失败可重试", outputCard.contains("Res.string.deckconvert_encode_failed"))
    }

    @Test
    fun `reencoding keeps the ready layout stable and only overlays the indicator`() {
        val encodingStart = outputCard.indexOf("private fun EncodingContent")
        val readyStart = outputCard.indexOf("private fun CodeReadyContent")
        assertTrue("编码中与 Ready 内容必须存在", encodingStart >= 0 && readyStart > encodingStart)
        val encoding = outputCard.substring(encodingStart, readyStart)
        val codeBlockIdx = encoding.indexOf("CodeBlock(code = previousCode, dimmed = true)")
        val buttonRowIdx = encoding.indexOf("padding(top = 12.dp)")
        assertTrue("重编码分支必须先 CodeBlock 再按钮行（与 Ready 同构）", codeBlockIdx in 0..<buttonRowIdx)
        assertTrue("加载指示以覆盖层悬浮在右上角，不新增参与测量的行", encoding.contains("Alignment.TopEnd"))
        assertTrue("初编码紧凑加载仍保留", encoding.contains("Res.string.deckconvert_encoding"))
        // 重编码分支内不得再内联一行加载文案行（避免 Encoding↔Ready 切换抖动）
        val inFlightBranch = encoding.substring(codeBlockIdx, buttonRowIdx)
        assertFalse("重编码分支不得出现加载文案行", inFlightBranch.contains("deckconvert_encoding"))
    }

    @Test
    fun `convert flow never writes the deck draft store and keeps image spec free of account info`() {
        val all = route + reviewCard + outputCard + viewModel + useCase
        assertFalse("转换页不得写组牌器草稿", all.contains("deckDraftStore.save"))
        assertFalse("转换页不得写组牌器草稿", all.contains("DeckDraftPort"))
        assertTrue("码→图 spec 不带昵称", viewModel.contains("nickname = null"))
        assertTrue("码→图 spec 不带 UID", viewModel.contains("uid = null"))
        assertTrue("去组牌器前先读现有草稿确认覆盖", route.contains("container.deckDraftStore.load()"))
        assertTrue("待核对 header 文案资源键", route.contains("Res.string.deckconvert_review_header"))
        assertTrue("待核对 header 只传数量、不再带跳组牌器回调", route.contains("ReviewHeader(count = items.size)"))
        assertTrue("识别成功来源摘要用「更改」", route.contains("Res.string.deckconvert_change"))
    }

    @Test
    fun `review header shows count only without tap hint or edit entry in all locales`() {
        val root = "../shared/src/commonMain/composeResources"
        fun value(dir: String, key: String): String? =
            Regex("<string name=\"$key\">(.*?)</string>")
                .find(java.io.File("$root/$dir/strings.xml").readText())?.groupValues?.get(1)

        assertEquals("待核对 %1\$d 张", value("values", "deckconvert_review_header"))
        assertEquals("待核對 %1\$d 張", value("values-zh-rTW", "deckconvert_review_header"))
        assertEquals("%1\$d to review", value("values-en", "deckconvert_review_header"))
        listOf("values", "values-zh-rTW", "values-en").forEach { dir ->
            assertFalse("不应再残留「点选即生效」类文案 ($dir)", value(dir, "deckconvert_review_header").orEmpty().contains("点选即生效"))
            assertFalse("不应再残留「點選即生效」类文案 ($dir)", value(dir, "deckconvert_review_header").orEmpty().contains("點選即生效"))
            assertFalse("不应再残留 tap to apply 文案 ($dir)", value(dir, "deckconvert_review_header").orEmpty().contains("tap to apply"))
            assertFalse("区头去组牌器文案键应删除 ($dir)", value(dir, "deckconvert_open_deckbuilder") != null)
        }
    }

    @Test
    fun `code input uses floating label and picker keeps no icon or hint`() {
        assertTrue(
            "码转图输入框用 M3 浮动 label（聚焦时原生上移到左上）",
            route.contains("label = { Text(stringResource(Res.string.deckconvert_code_input_hint)) }"),
        )
        assertFalse("不得再用 placeholder 冒充浮动标签", route.contains("placeholder ="))
        assertFalse("选择卡组图按钮不得带图标", route.contains("AddPhotoAlternate"))
        assertFalse("按钮下方不再显示格式说明", route.contains("deckconvert_pick_image_hint"))
    }

    @Test
    fun `output image has no preview dialog and save locks after saved with view action`() {
        assertFalse("不得保留放大预览对话框", route.contains("ModalBottomSheet"))
        assertFalse("不得保留 onEnlarge", route.contains("onEnlarge") || outputCard.contains("onEnlarge"))
        assertFalse("图片不再可点放大", outputCard.contains("clickable"))
        assertTrue("保存成功后按钮不可用", outputCard.contains("enabled = !saving && !saved"))
        assertTrue("ViewModel 拦截已保存后的重复保存", viewModel.contains("state.imageSaving || state.imageSaved"))
        assertTrue("保存成功通知携带相册 uri", viewModel.contains("ConvertNotice.ImageSaved(result.uris.firstOrNull())"))
        assertTrue(
            "保存提示带「查看」action",
            route.contains("toastAction(savedToastText, viewActionLabel, SnackbarDuration.Long)"),
        )
        assertTrue("点查看打开系统相册", route.contains("platform.openInGallery(uri)"))
    }

    @Test
    fun `direction buttons use zhuan and save button text is short in all locales`() {
        val root = "../shared/src/commonMain/composeResources"
        fun value(dir: String, key: String): String? =
            Regex("<string name=\"$key\">(.*?)</string>")
                .find(java.io.File("$root/$dir/strings.xml").readText())?.groupValues?.get(1)

        assertEquals("图转码", value("values", "deckconvert_dir_image_to_code"))
        assertEquals("码转图", value("values", "deckconvert_dir_code_to_image"))
        assertEquals("保存", value("values", "deckconvert_save_image"))
        assertEquals("圖轉碼", value("values-zh-rTW", "deckconvert_dir_image_to_code"))
        assertEquals("碼轉圖", value("values-zh-rTW", "deckconvert_dir_code_to_image"))
        assertEquals("儲存", value("values-zh-rTW", "deckconvert_save_image"))
        assertFalse("英文方向不得残留箭头", value("values-en", "deckconvert_dir_image_to_code").orEmpty().contains("→"))
        assertFalse("英文方向不得残留箭头", value("values-en", "deckconvert_dir_code_to_image").orEmpty().contains("→"))
        assertEquals("Save", value("values-en", "deckconvert_save_image"))
    }

    @Test
    fun `convert ports surface localized generic text and never leak exception message`() {
        val androidPort = sourceText("src/main/java/com/gigi/tcg/ui/export/AndroidDeckImageConvertPort.kt")
        val desktopPort = sourceText("../shared/src/desktopMain/kotlin/com/gigi/tcg/ui/export/DesktopDeckImageConvertPort.kt")
        listOf(androidPort, desktopPort).forEach { src ->
            val code = codeOnly(src)
            assertFalse("端口不得把异常 message 上屏", Regex("(e|t|throwable|it)\\.message").containsMatchIn(code))
            assertFalse("不得残留旧硬编码「导出失败：」", code.contains("导出失败："))
            assertFalse("不得残留旧硬编码「分享失败：」", code.contains("分享失败："))
            assertFalse("不得残留旧硬编码「已保存卡组图」", code.contains("已保存卡组图"))
            assertFalse("不得残留旧硬编码「卡组图已复制到剪贴板」", code.contains("卡组图已复制到剪贴板"))
        }
        assertTrue("Android 保存失败走本地化键", androidPort.contains("TextKeys.text(TextKeys.DECKCONVERT_SAVE_FAILED)"))
        assertTrue("Android 分享失败走本地化键", androidPort.contains("TextKeys.text(TextKeys.DECKCONVERT_SHARE_FAILED)"))
        assertTrue("桌面保存失败走本地化键", desktopPort.contains("TextKeys.text(TextKeys.DECKCONVERT_SAVE_FAILED)"))
        assertTrue("桌面分享失败走本地化键", desktopPort.contains("TextKeys.text(TextKeys.DECKCONVERT_SHARE_FAILED)"))
        assertTrue("桌面保存成功走本地化键", desktopPort.contains("TextKeys.text(TextKeys.DECKCONVERT_SAVED)"))
        assertTrue("桌面分享成功走本地化键", desktopPort.contains("TextKeys.text(TextKeys.DECKCONVERT_COPIED)"))
    }

    @Test
    fun `entry lives in my page more section and navigation wires the convert route`() {
        assertTrue("我的页更多功能必须有图码互转入口", my.contains("deckconvert_entry"))
        assertTrue("入口图标与组牌器同一档（SwapHoriz）", my.contains("Icons.Outlined.SwapHoriz"))
        assertTrue("我的页必须回调打开图码互转", my.contains("onOpenDeckConvert"))
        assertTrue("导航必须有图码互转路由", nav.contains("ROUTE_DECK_CONVERT = \"deckconvert\""))
        assertTrue("路由必须挂上转换页", nav.contains("DeckConvertRoute("))
        assertTrue("导航必须把入口回调接到路由", nav.contains("onOpenDeckConvert ="))
        assertTrue("转换页必须有顶栏标题", nav.contains("ROUTE_DECK_CONVERT to Res.string.deckconvert_title"))
        assertTrue("转换页顶栏隐藏账户图标", nav.contains("currentRoute != ROUTE_DECK_CONVERT"))
        assertTrue("去组牌器携带一次性 handoff", nav.contains("deckConvertHandoff"))
        assertTrue("组牌器必须消费 handoff", nav.contains("onHandoffConsumed ="))
    }
}
