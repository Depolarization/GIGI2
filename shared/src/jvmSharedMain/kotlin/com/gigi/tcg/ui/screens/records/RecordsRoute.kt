// 「记录」任务域（V-navigation-v2）：把原先挂在「我的」下的胜冠之试与收藏对局
// 提成一个独立底栏 Tab，内部用两个页内 Tab 承载，二者各自保留原来的页面与状态。
// 移动端底栏 5 个位已经吃紧，记录是任务域而不是账户资产，放回「我的」会让
// 账户页重新变成万能命名空间；这里只做宿主，不搬页面内部语义。
// 🔴 旬选中、收藏滚动、胜冠 dock 档位都留在各自页面内（rememberSaveable / VM），
// 本宿主只保存「当前看哪个子页」这一个状态。

package com.gigi.tcg.ui.screens.records

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.my_challenge_entry
import com.gigi.tcg.shared.generated.my_favorites_entry
import com.gigi.tcg.ui.screens.my.MyChallengePage
import com.gigi.tcg.ui.screens.my.MyFavoritesPage
import org.jetbrains.compose.resources.stringResource

private const val RECORDS_TAB_CHALLENGE = 0
private const val RECORDS_TAB_FAVORITES = 1

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordsRoute(
    container: GigiContainer,
    onOpenCard: (Long) -> Unit,
    onOpenDeck: (Int, Int, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var tab by rememberSaveable { mutableIntStateOf(RECORDS_TAB_CHALLENGE) }
    val titles = listOf(
        stringResource(Res.string.my_challenge_entry),
        stringResource(Res.string.my_favorites_entry),
    )

    Column(modifier = modifier.fillMaxSize()) {
        // 两个子页共用一条 TabRow；Tab 文案复用原入口键，不再新造同义文案。
        PrimaryTabRow(selectedTabIndex = tab) {
            titles.forEachIndexed { index, title ->
                Tab(
                    selected = tab == index,
                    onClick = { tab = index },
                    text = { Text(title) },
                )
            }
        }
        Box(modifier = Modifier.fillMaxSize()) {
            when (tab) {
                RECORDS_TAB_FAVORITES -> MyFavoritesPage(
                    container = container,
                    modifier = Modifier.fillMaxSize(),
                )

                else -> MyChallengePage(
                    container = container,
                    onOpenCard = onOpenCard,
                    modifier = Modifier.fillMaxSize(),
                    onOpenDeck = onOpenDeck,
                )
            }
        }
    }
}
