// 玩家信息页标题栏最右的「⋮」菜单（2026-12-18 用户整改）：
// 原先把菜单挂在身份头卡片右上角，用户明确要求挪到 **TopAppBar actions 的最右方**，
// 顶部卡片只负责展示身份（头像 / 昵称 / 段位 / UID），不再承载任何动作按钮。
//
// 菜单里两项：
// - 复制ID：本页语境 = 昵称（身份头第二行为段位、第三行为 UID）。昵称要等 A/B 源解析出来才有，
//   未就绪时该项置灰（不可点）；壳层通过 PlayerInfoRoute.onNicknameChanged 把昵称回填到这里。
// - 复制UID：UID 直接来自路由参数（shared/player/{uid}），进页即可用。
package com.gigi.tcg.ui.screens.playerinfo

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.action_copy_uid
import com.gigi.tcg.shared.generated.action_more
import com.gigi.tcg.shared.generated.player_menu_copy_id
import com.gigi.tcg.shared.generated.toast_copied_id
import com.gigi.tcg.shared.generated.toast_copied_opponent_uid
import com.gigi.tcg.shared.generated.toast_copied_uid
import com.gigi.tcg.ui.components.LocalToast
import com.gigi.tcg.ui.platform.LocalPlatform
import org.jetbrains.compose.resources.stringResource

/**
 * 标题栏最右的玩家动作菜单（由 GigiNavHost 的 TopAppBar actions 在 ROUTE_PLAYER_INFO 时渲染）。
 *
 * @param uid 当前玩家 UID（路由参数）
 * @param nickname 已解析出的昵称；null = 仍在加载 / 两源都被隐藏（此时「复制ID」置灰）
 * @param isSelf 是否本人（只影响「复制UID」的提示文案：本人/对手）
 */
@Composable
fun PlayerTopBarMenu(uid: String, nickname: String?, isSelf: Boolean) {
    val platform = LocalPlatform.current
    val toast = LocalToast.current
    var menuOpen by remember { mutableStateOf(false) }

    val copiedSelf = stringResource(Res.string.toast_copied_uid, uid)
    val copiedOther = stringResource(Res.string.toast_copied_opponent_uid, uid)
    val copiedId = stringResource(Res.string.toast_copied_id, nickname.orEmpty())

    Box {
        IconButton(onClick = { menuOpen = true }, enabled = uid.isNotBlank()) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(Res.string.action_more),
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            // 「ID」在本页语境 = 昵称（身份头三行分别是 昵称 / 段位 / UID）
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.player_menu_copy_id)) },
                enabled = !nickname.isNullOrBlank(),
                onClick = {
                    menuOpen = false
                    val name = nickname ?: return@DropdownMenuItem
                    platform.copyToClipboard(name)
                    toast(copiedId)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.action_copy_uid)) },
                onClick = {
                    menuOpen = false
                    platform.copyToClipboard(uid)
                    toast(if (isSelf) copiedSelf else copiedOther)
                },
            )
        }
    }
}