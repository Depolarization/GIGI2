// 玩家信息页（GIGI2 #2，2026-12-18）：把 UID 查询从全局弹窗升级为独立页 shared/player/{uid}。
//
// 页面骨架（计划 §4.1）：
//   OpaqueScreen(主壳) → PullToRefreshHost → DesktopContentFrame(720dp) → LazyColumn(spacedBy 12)
//     Identity / A 源横幅 / 概览 / 展示 / B 源横幅 / 圣冠 / 最近对局 / 参赛经历
//
// 加载策略（§7.2–7.3）：两源并行、先到先渲染；分区骨架 → 分区内容（AnimatedContent 淡入）；
// 不过整页转圈、不做整页 AnimatedContent（会与分区淡入叠成双重动画）。
//
// 失败策略（2026-12-18 用户口径）：**页面不展示任何网络错误**。
// 拉取失败在 ViewModel 里静默（已有旧内容就保留，没有就该分区不画），
// 因此这里没有错误横幅、没有 Error 卡片，也没有任何验证提示条。
// 唯一需要解释的「看不到」是隐私：① 被屏蔽（is_shield）；② 未公开（10102）/子块隐藏（hide_covers / hide_replays）。
// 其余一切（网络/限流/业务码/签名被拒）都等效「信息不可达」，由各分区静默不渲染处理。
// （2026-12-18 晚：原「1034/5003 风控验证码提示条」已删除——5003 是 record 域缺 DS/设备头被网关拒答，
// 按 UIGF-org 文档在 RecordSigner.kt 补齐后 normal 可达。）
package com.gigi.tcg.ui.screens.playerinfo

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.domain.Block
import com.gigi.tcg.domain.ProfileOverall
import com.gigi.tcg.domain.SourceState
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.detail_not_found_message
import com.gigi.tcg.shared.generated.detail_not_found_title
import com.gigi.tcg.shared.generated.player_basic_hidden_notice
import com.gigi.tcg.shared.generated.player_empty_all_message
import com.gigi.tcg.shared.generated.player_empty_all_title
import com.gigi.tcg.shared.generated.player_private_all_message
import com.gigi.tcg.shared.generated.player_private_all_title
import com.gigi.tcg.shared.generated.player_shielded_notice
import com.gigi.tcg.shared.generated.state_detail_loading
import com.gigi.tcg.ui.components.DesktopContentFrame
import com.gigi.tcg.ui.components.EmptyState
import com.gigi.tcg.ui.components.LoadingView
import com.gigi.tcg.ui.components.PullToRefreshHost
import org.jetbrains.compose.resources.stringResource

/** 页面内容列宽：与账户页 680dp 同族，720dp 给「对局行双阵容 + 牌面 4 张」留余量 */
private val PLAYER_CONTENT_MAX_WIDTH = 720.dp

/** 分区之间 12dp（计划 §4.9） */
private val PLAYER_SECTION_GAP = 12.dp

@Composable
fun PlayerInfoRoute(
    container: GigiContainer,
    uid: String,
    entryAvatar: String?,
    fromQuery: Boolean,
    onOpenCard: (Long) -> Unit,
    /** 身份解析完成回调（宿主据此写「最近查询」）；只在 fromQuery 且昵称非空时触发一次 */
    onIdentityResolved: (
        uid: String,
        nickname: String,
        avatarUrl: String?,
        ladderScore: Int,
        peakScore: Int,
    ) -> Unit,
    /** 顶栏「⋮」菜单（壳层 TopAppBar actions）需要昵称来支持「复制ID」；页面退出时回传 null 清空 */
    onNicknameChanged: (String?) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val viewModel: PlayerInfoViewModel = viewModel(
        factory = PlayerInfoViewModel.factory(container, uid, entryAvatar),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val profile = state.profile
    // 展示角色格的卡面/手牌名解析目录（卡牌广场公开目录；空目录时仍按已拿到的图/名展示）
    val cardCatalog by viewModel.cardCatalog.collectAsStateWithLifecycle()

    // 顶栏菜单的「复制ID」= 昵称：A/B 任一源解析出昵称就回填给壳层；离栈/换人时清空
    LaunchedEffect(profile.nickname) { onNicknameChanged(profile.nickname) }
    DisposableEffect(Unit) { onDispose { onNicknameChanged(null) } }

    // 角色/荣誉角色 → 卡牌详情：页面在 NavHost 内，直接导航即可（旧弹窗要靠 cardDetailRequest 中转）
    val openCardId by viewModel.openCardId.collectAsStateWithLifecycle()
    LaunchedEffect(openCardId) {
        openCardId?.let {
            viewModel.consumeOpenCard()
            onOpenCard(it)
        }
    }

    // 「最近查询」：仅查询页发起的查询、且至少一方给出昵称时写一次。
    // rememberSaveable 保证旋转/返回不重复写；process death 后重回页面则允许再写一次（幂等：同 UID 只移位）。
    var recorded by rememberSaveable(uid) { mutableStateOf(false) }
    LaunchedEffect(profile.nickname, recorded) {
        val nickname = profile.nickname
        if (fromQuery && !recorded && nickname != null) {
            recorded = true
            // 段位/积分取查询当时的快照；A 屏蔽时没有分数，记 0（与旧弹窗口径一致）
            val scores = (profile.scores as? Block.Data)?.value
            onIdentityResolved(
                profile.uid,
                nickname,
                profile.avatarUrl ?: entryAvatar,
                scores?.ladder ?: 0,
                scores?.peak ?: 0,
            )
        }
    }

    PullToRefreshHost(
        isRefreshing = state.refreshing,
        onRefresh = { viewModel.load(force = true) },
        modifier = modifier.fillMaxSize(),
    ) {
        DesktopContentFrame(maxWidth = PLAYER_CONTENT_MAX_WIDTH) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(PLAYER_SECTION_GAP),
            ) {
                // ---- 身份头（三个 Overall 分支都保留：UID 必有，昵称/头像有则显示） ----
                item(key = "identity") {
                    val identityLoading = profile.nickname == null &&
                        state.home is SourceState.Loading && state.gcg is SourceState.Loading
                    AnimatedContent(
                        targetState = identityLoading,
                        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
                        label = "playerIdentity",
                    ) { loading ->
                        if (loading) {
                            PlayerIdentitySkeleton()
                        } else {
                            PlayerIdentityCard(
                                profile = profile,
                                entryAvatar = entryAvatar,
                                refreshing = state.refreshing,
                                onRefresh = { viewModel.load(force = true) },
                            )
                        }
                    }
                }

                // ---- 隐私横幅：唯一需要向用户解释的「看不到」 ----
                // A 屏蔽（Home 可见但不给资料）/ B 未公开（10102）。
                // 其余失败（网络/限流/业务码/签名被拒）一律不解释（静默不可达）。
                // 页面级空态（AllHidden/Empty/NotFound）自身已出统一空视图，子源横幅不再叠上去，避免双空视图。
                val homeShielded = state.home.dataOrNull?.pageInfo?.isShield == true
                val showSubNotice = profile.overall == ProfileOverall.Full ||
                    profile.overall == ProfileOverall.Partial
                if (showSubNotice) {
                    if (homeShielded) {
                        item(key = "notice-home") {
                            NoticeBanner(text = stringResource(Res.string.player_shielded_notice))
                        }
                    } else if (state.gcg is SourceState.Private) {
                        item(key = "notice-gcg") {
                            NoticeBanner(text = stringResource(Res.string.player_basic_hidden_notice))
                        }
                    }
                }

                when (profile.overall) {
                    // 页面级加载：复用共享 LoadingView（与统计/图鉴页同一套加载语言），不再自造分区骨架堆叠
                    ProfileOverall.Loading -> {
                        item(key = "loading") {
                            Box(
                                Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                LoadingView(label = stringResource(Res.string.state_detail_loading))
                            }
                        }
                    }

                    ProfileOverall.Full, ProfileOverall.Partial -> {
                        // A 源是否提供「主页资料」：Ready 且 pageInfo 非空且未屏蔽；Loading 时先给骨架
                        val aSections = when (val home = state.home) {
                            is SourceState.Loading -> true
                            is SourceState.Ready -> home.dataOrNull?.pageInfo
                                ?.takeIf { it.isShield != true } != null
                            else -> false
                        }
                        // B 失败（任何原因）⇒ 不画 B 的区块，静默不可达、不向用户提示
                        val bSections = state.gcg is SourceState.Loading || state.gcg is SourceState.Ready

                        // 各区按「有内容才出卡」判断：无数据的卡片直接隐藏（不画空态文案，
                        // 也不留下只有间距的零高 Lazy item）；加载中仍出分区骨架。
                        val overviewVisible = profile.scores is Block.Loading || profile.scores is Block.Data ||
                            profile.collection is Block.Loading || profile.collection is Block.Data
                        if ((aSections || bSections) && overviewVisible) {
                            item(key = "overview") { PlayerOverviewCard(profile) }
                        }
                        // 展示角色只来自 A 源 roles（B 的 covers 仅作同名角色卡面来源）
                        val roles = profile.roles
                        val showcaseVisible = roles is Block.Loading ||
                            (roles is Block.Data && roles.value.isNotEmpty())
                        if (showcaseVisible) {
                            item(key = "showcase") {
                                PlayerShowcaseCard(profile, cardCatalog, onRoleClick = viewModel::requestOpenCard)
                            }
                        }
                        if (bSections) {
                            val challenge = profile.challenge
                            val challengeVisible = challenge is Block.Loading ||
                                (challenge as? Block.Data)?.value?.let {
                                    it.hasData || it.honors.isNotEmpty()
                                } == true
                            if (challengeVisible) {
                                item(key = "challenge") {
                                    PlayerChallengeCard(profile.challenge, onHonorClick = viewModel::requestOpenCard)
                                }
                            }
                            val replays = profile.replays
                            val replaysVisible = replays is Block.Loading || replays is Block.Hidden ||
                                (replays is Block.Data && replays.value.isNotEmpty())
                            if (replaysVisible) {
                                item(key = "replays") { PlayerReplaysCard(profile.replays) }
                            }
                        }
                        if (aSections) {
                            val entries = profile.entries
                            val entriesVisible = entries is Block.Loading ||
                                (entries is Block.Data && entries.value.isNotEmpty())
                            if (entriesVisible) {
                                item(key = "entries") { PlayerEntriesCard(profile.entries) }
                            }
                        }
                    }

                    ProfileOverall.AllHidden -> {
                        item(key = "status") {
                            StatusCard(
                                icon = Icons.Outlined.Lock,
                                title = stringResource(Res.string.player_private_all_title),
                                message = stringResource(Res.string.player_private_all_message),
                            )
                        }
                    }

                    // 两源都不可用/无数据（含失败静默）：单一空视图，概览等可查看指标不渲染
                    ProfileOverall.Empty -> {
                        item(key = "status") {
                            StatusCard(
                                icon = Icons.Outlined.Inbox,
                                title = stringResource(Res.string.player_empty_all_title),
                                message = stringResource(Res.string.player_empty_all_message),
                            )
                        }
                    }

                    ProfileOverall.NotFound -> {
                        item(key = "status") {
                            StatusCard(
                                icon = Icons.Outlined.Search,
                                title = stringResource(Res.string.detail_not_found_title),
                                message = stringResource(Res.string.detail_not_found_message, uid),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 隐私提示横幅：一条就够，不做逐行重复提示；没有"重试"（任何失败都不提示） */
@Composable
private fun NoticeBanner(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

/** 页面级占位卡：AllHidden / Empty / NotFound 共用同一张卡（只换图标与文案） */
@Composable
private fun StatusCard(icon: ImageVector, title: String, message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().animateContentSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            EmptyState(icon = icon, title = title, message = message)
        }
    }
}