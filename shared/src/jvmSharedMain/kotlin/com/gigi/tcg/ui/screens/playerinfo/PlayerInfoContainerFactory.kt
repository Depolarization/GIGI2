// 玩家信息页 VM 的容器版工厂（GIGI2 #2）：uid / 入口头像都是构造参数，页面退出即销毁 VM。
package com.gigi.tcg.ui.screens.playerinfo

import androidx.lifecycle.ViewModelProvider
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.ui.vmFactory

fun PlayerInfoViewModel.Companion.factory(
    container: GigiContainer,
    uid: String,
    entryAvatar: String?,
): ViewModelProvider.Factory = vmFactory { PlayerInfoViewModel(container, uid, entryAvatar) }