// 图鉴页（P0-D / P1-2 文案接入 / 风险①：桌面 GIF 逐帧）：格子自适应 160dp，
// 静态图走 Coil3，动图走 Skia。🔴 GIF 判定只看 URL 后缀：卡面动图在米游社图床就是 .gif 直链。

package com.gigi.tcg.ui.p0

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.gigi.tcg.data.model.WikiCardEntry
import com.gigi.tcg.desktop.DesktopAppContainer
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.p0_wiki_empty
import com.gigi.tcg.shared.generated.p0_wiki_failed
import com.gigi.tcg.shared.generated.p0_wiki_no_image
import com.gigi.tcg.shared.generated.p0_wiki_reload
import com.gigi.tcg.shared.generated.p0_wiki_summary
import org.jetbrains.compose.resources.stringResource

@Composable
fun WikiP0Screen(container: DesktopAppContainer) {
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var cards by remember { mutableStateOf<List<WikiCardEntry>>(emptyList()) }
    var reloadKey by remember { mutableStateOf(0) }

    LaunchedEffect(reloadKey) {
        loading = true
        error = null
        runCatching { container.fetchWikiCards() }
            .onSuccess { cards = it }
            .onFailure { error = it.message ?: it::class.simpleName ?: "?" }
        loading = false
    }

    when {
        loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }

        error != null -> Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(Res.string.p0_wiki_failed, error.orEmpty()), color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { reloadKey++ }) { Text(stringResource(RetryLabel)) }
        }

        cards.isEmpty() -> Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(Res.string.p0_wiki_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { reloadKey++ }) { Text(stringResource(Res.string.p0_wiki_reload)) }
        }

        else -> Column(modifier = Modifier.fillMaxSize()) {
            Text(
                stringResource(Res.string.p0_wiki_summary, cards.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            LazyVerticalGrid(
                columns = GridCells.Adaptive(160.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(cards, key = { it.contentId ?: it.title.hashCode() }) { card ->
                    WikiCardTile(card = card, container = container)
                }
            }
        }
    }
}

@Composable
private fun WikiCardTile(card: WikiCardEntry, container: DesktopAppContainer) {
    val url = card.icon?.takeIf { it.isNotBlank() }
    Column {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            when {
                url == null -> Text(
                    stringResource(Res.string.p0_wiki_no_image),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                url.endsWith(".gif", ignoreCase = true) -> SkiaAnimatedGif(
                    url = url,
                    http = container.http,
                    modifier = Modifier.fillMaxSize().padding(6.dp),
                )
                else -> AsyncImage(
                    model = url,
                    contentDescription = card.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(6.dp),
                )
            }
        }
        Text(
            text = card.title.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}
