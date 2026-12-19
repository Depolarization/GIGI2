// 文档中心 UI：全屏说明页（章节目录 + 单章正文 + 上一章/下一章底栏）。
//
// 布局对齐 doc_center.lua 核心交互：
//   - 目录与正文分离：侧栏/抽屉只列章节标题，主区一次只渲染一章；
//   - 章节切换回到正文顶部；已加载/已解析章节在 DocRepository 双层缓存；
//   - 底栏：上一章 / 当前章节标题（点标题展开目录）/ 下一章，边界禁用。
// 宽屏（≥840dp）目录常驻侧栏；窄屏走 ModalNavigationDrawer 抽屉。
//
// 入口共用：「我的 → 说明」走 NavHost 路由；登录页顶栏 Info 以全屏 Overlay 复用同一
// DocCenterScreen，两端渲染同一份内容，不维护两套说明文案。
//
// 外链点击统一经 rememberLinkOpener（无浏览器 → 复制链接 + about_no_browser 提示），
// 正文内链接用 LinkAnnotation.Clickable 直连同一 opener，不依赖系统 UriHandler 抛错。

package com.gigi.tcg.ui.docs

import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.i18n.LocaleStrings
import com.gigi.tcg.ui.about.rememberAboutViewModel
import com.gigi.tcg.ui.about.rememberLinkOpener
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.about_announcement_hint
import com.gigi.tcg.shared.generated.about_announcement_link
import com.gigi.tcg.shared.generated.about_announcement_ok
import com.gigi.tcg.shared.generated.about_announcement_title
import com.gigi.tcg.shared.generated.about_title
import com.gigi.tcg.shared.generated.action_back
import org.jetbrains.compose.resources.stringResource

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

/** 目录常驻侧栏宽度（宽屏 ≥840dp）。 */
private val DOC_RAIL_WIDTH = 260.dp

/** 窄屏抽屉目录宽度。 */
private val DOC_DRAWER_WIDTH = 300.dp

/** 宽/窄屏断点：与工程 Rail / 栅格断点同值 840dp。 */
private val DOC_BREAKPOINT = 840.dp

/**
 * 自包含全屏文档中心（登录页 Overlay 使用）：自带顶栏与返回。
 * NavHost 路由内请用 [DocCenterBody]，避免与主壳顶栏重复。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocCenterScreen(
    container: GigiContainer,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.about_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(Res.string.action_back),
                        )
                    }
                },
            )
        },
        modifier = modifier,
    ) { innerPadding ->
        DocCenterBody(container = container, modifier = Modifier.padding(innerPadding))
    }
}

/** 文档中心主体：目录 + 单章正文 + 底栏。不自带顶栏（由宿主壳层提供）。 */
@Composable
fun DocCenterBody(
    container: GigiContainer,
    modifier: Modifier = Modifier,
) {
    val viewModel = rememberAboutViewModel(container)
    val openUrl = rememberLinkOpener()
    val language = LocaleStrings.currentLanguage()
    val repository = remember { DocRepository() }

    var currentIndex by remember { mutableIntStateOf(0) }
    val chapters = remember { mutableStateMapOf<String, DocChapter>() }
    val scrollState = rememberScrollState()

    LaunchedEffect(language) {
        chapters.clear()
        val substitutions = mapOf("version" to container.appVersionName)
        DocManifest.chapters.forEach { meta ->
            // 单章读取失败不拖垮其余章节：保底给一个只含文件名的章节，仍可继续翻阅目录。
            val loaded = runCatching {
                repository.load(language = language, file = meta.file, substitutions = substitutions)
            }.getOrNull()
            chapters[meta.id] = loaded ?: DocChapter(
                id = meta.id,
                title = meta.file,
                blocks = listOf(DocBlock.DocParagraph(listOf(DocInline.DocText(meta.file)))),
            )
        }
    }

    val count = DocManifest.chapters.size
    val currentMeta = DocManifest.chapters.getOrNull(currentIndex)
    val current = currentMeta?.let { chapters[it.id] }

    // 章节切换回到正文顶部（缓存已解析章节，不重复滚动/解析）。
    LaunchedEffect(currentIndex) { scrollState.scrollTo(0) }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    BoxWithConstraints(modifier = modifier) {
        val wide = maxWidth >= DOC_BREAKPOINT
        val directory: @Composable () -> Unit = {
            DocDirectory(
                currentIndex = currentIndex,
                chapters = chapters,
                onSelect = { index ->
                    currentIndex = index
                    if (!wide) scope.launch { drawerState.close() }
                },
                modifier = Modifier.fillMaxHeight().fillMaxWidth(),
            )
        }

        if (wide) {
            Row(modifier = Modifier.fillMaxSize()) {
                Surface(
                    modifier = Modifier
                        .width(DOC_RAIL_WIDTH)
                        .fillMaxHeight(),
                    color = MaterialTheme.colorScheme.surface,
                ) { directory() }
                DocMainPanel(
                    chapter = current,
                    currentIndex = currentIndex,
                    count = count,
                    onPrev = { currentIndex = DocNavigation.prevIndex(currentIndex) },
                    onNext = { currentIndex = DocNavigation.nextIndex(currentIndex, count) },
                    onOpenDirectory = { scope.launch { drawerState.open() } },
                    openUrl = openUrl,
                    scrollState = scrollState,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    Surface(modifier = Modifier.width(DOC_DRAWER_WIDTH).fillMaxHeight()) { directory() }
                },
            ) {
                DocMainPanel(
                    chapter = current,
                    currentIndex = currentIndex,
                    count = count,
                    onPrev = { currentIndex = DocNavigation.prevIndex(currentIndex) },
                    onNext = { currentIndex = DocNavigation.nextIndex(currentIndex, count) },
                    onOpenDirectory = { scope.launch { drawerState.open() } },
                    openUrl = openUrl,
                    scrollState = scrollState,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    // 公告逐条确认：只弹队列第一条，「知道了」即记已读，队列自然推进到下一条（逻辑沿用原关于页）。
    val announcements by viewModel.pendingAnnouncements.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.loadAnnouncements() }
    announcements.firstOrNull()?.let { announcement ->
        AlertDialog(
            onDismissRequest = { viewModel.markAnnouncementRead(announcement.id) },
            title = {
                Text(
                    announcement.title.ifBlank { stringResource(Res.string.about_announcement_title) },
                )
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(announcement.body, style = MaterialTheme.typography.bodyMedium)
                    announcement.url?.takeIf { it.isNotBlank() }?.let { url ->
                        Text(
                            stringResource(Res.string.about_announcement_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { openUrl(url) },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.markAnnouncementRead(announcement.id) }) {
                    Text(
                        stringResource(
                            if (announcement.url.isNullOrBlank()) Res.string.about_announcement_ok
                            else Res.string.about_announcement_link,
                        ),
                    )
                }
            },
        )
    }
}

@Composable
private fun DocMainPanel(
    chapter: DocChapter?,
    currentIndex: Int,
    count: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onOpenDirectory: () -> Unit,
    openUrl: (String) -> Unit,
    scrollState: androidx.compose.foundation.ScrollState,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scrollState),
        ) {
            chapter?.let { ChapterContent(it, openUrl) }
        }
        DocBottomBar(
            title = chapter?.title ?: "",
            canPrev = DocNavigation.canPrev(currentIndex, count),
            canNext = DocNavigation.canNext(currentIndex, count),
            onPrev = onPrev,
            onNext = onNext,
            onTitleClick = onOpenDirectory,
        )
    }
}

@Composable
private fun DocDirectory(
    currentIndex: Int,
    chapters: Map<String, DocChapter>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(DocManifest.chapters.size) { index ->
            val meta = DocManifest.chapters[index]
            val chapter = chapters[meta.id]
            val selected = index == currentIndex
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (selected) MaterialTheme.colorScheme.surfaceContainerHighest
                        else Color.Transparent,
                    )
                    .clickable { onSelect(index) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = chapter?.title ?: "",
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun DocBottomBar(
    title: String,
    canPrev: Boolean,
    canNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onTitleClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconButton(onClick = onPrev, enabled = canPrev) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                contentDescription = stringResource(Res.string.action_back),
                tint = if (canPrev) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(
            onClick = onTitleClick,
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
        }
        IconButton(onClick = onNext, enabled = canNext) {
            Icon(
                imageVector = Icons.Outlined.KeyboardArrowRight,
                contentDescription = stringResource(Res.string.action_back),
                tint = if (canNext) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ChapterContent(chapter: DocChapter, openUrl: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
    ) {
        chapter.blocks.forEach { block ->
            when (block) {
                is DocBlock.DocHeading -> Text(
                    text = block.text,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
                is DocBlock.DocParagraph -> ParagraphBlock(block.segments, openUrl)
                is DocBlock.DocListItem -> Row(
                    modifier = Modifier.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text = "•",
                        modifier = Modifier.padding(end = 8.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ParagraphBlock(block.segments, openUrl, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ParagraphBlock(
    segments: List<DocInline>,
    openUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val linkColor = MaterialTheme.colorScheme.primary
    val annotated = remember(segments, linkColor) {
        buildAnnotatedString { appendSegments(segments, linkColor, openUrl) }
    }
    Text(
        text = annotated,
        style = MaterialTheme.typography.bodyMedium,
        modifier = modifier.padding(vertical = 4.dp),
    )
}

private fun AnnotatedString.Builder.appendSegments(
    segments: List<DocInline>,
    linkColor: Color,
    openUrl: (String) -> Unit,
) {
    segments.forEach { segment ->
        when (segment) {
            is DocInline.DocText -> append(segment.text)
            is DocInline.DocLink -> {
                val style = SpanStyle(
                    textDecoration = TextDecoration.Underline,
                    color = linkColor,
                )
                withLink(
                    LinkAnnotation.Clickable(
                        tag = "doc-link:${segment.url}",
                        styles = TextLinkStyles(style = style, pressedStyle = style),
                        linkInteractionListener = { openUrl(segment.url) },
                    ),
                ) {
                    append(segment.text)
                }
            }
            is DocInline.DocBold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                appendSegments(segment.segments, linkColor, openUrl)
            }
        }
    }
}