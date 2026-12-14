package dev.neri.iptv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import kotlinx.coroutines.delay

/**
 * Aba Ao vivo: mesmo hero das outras abas com o jogo em destaque (ou um canal), a barra de chips
 * dos grupos, os jogos de hoje e as fileiras/grade de canais. OK abre o canal em tela cheia.
 */
@Composable
fun LiveTab(vm: MainViewModel, first: FocusRequester) {
    val numbers = remember(vm.channels) { vm.channels.withIndex().associate { it.value.url to it.index + 1 } }
    var focused by remember { mutableStateOf<Channel?>(null) }
    LaunchedEffect(focused) {
        val c = focused ?: return@LaunchedEffect
        delay(400)
        vm.loadShortEpg(c)
    }
    val list = remember(vm.filter, vm.channels, vm.favorites) { vm.visibleChannels() }
    // Jogo ao vivo mais próximo primeiro; sem jogos, o canal em destaque (favorito ou o primeiro).
    val heroModels = vm.matches.take(5).map { matchHero(vm, it) }.ifEmpty {
        listOfNotNull((vm.channels.firstOrNull { it.url in vm.favorites } ?: vm.channels.firstOrNull())?.let { channelHero(vm, it, vm.channels) })
    }

    val state = rememberTabState(vm)
    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = 40.dp)) {
        if (heroModels.isNotEmpty()) {
            item(key = "hero") { Hero(vm, heroModels, "live", first, listState = state) }
        } else {
            item(key = "pad") { Spacer(Modifier.height(72.dp)) }
        }
        item(key = "chips") {
            val chips = listOf(ChipItem("fav", "Favoritos", "${vm.favoritesCount}", "★", vm.filter == LiveFilter.Favorites) { vm.filter = LiveFilter.Favorites }) +
                vm.groups.map { g ->
                    val n = vm.groupSize(g)
                    ChipItem("g:$g", g, if (n == 1) "1 canal" else "$n canais", if (SPORT_CHANNEL.containsMatchIn(g)) "⚽" else null, vm.filter == LiveFilter.Group(g)) {
                        vm.filter = LiveFilter.Group(g)
                    }
                }
            ChipsBar(
                vm, "live",
                highlights = vm.filter == LiveFilter.All,
                onAll = { vm.openPicker(listOf(Kind.LIVE)) },
                onHighlights = { vm.filter = LiveFilter.All },
                chips = chips,
            )
        }
        contentRow("jogos", "Jogos de hoje", vm.matches, itemKey = { "${it.channel.url}|${it.start}" }) { _, m ->
            MatchCard(vm, m, "live:match:${m.channel.url}|${m.start}")
        }
        if (vm.filter == LiveFilter.All && list.isNotEmpty()) {
            // Todos: uma fileira por grupo, com "Ver todos" no fim.
            val groupRows = vm.channelGroups()
            groupRows.forEach { (g, chans) ->
                contentRow(
                    "grp:$g", g, chans.take(12), trailing = if (chans.size == 1) "1 canal" else "${chans.size} canais",
                    seeAll = { SeeAllCard(vm, "live:all:$g", wide = true) { vm.openCategoryView(Kind.LIVE, g, g) } },
                    itemKey = { it.url },
                ) { _, c ->
                    ChannelCard(vm, c, numbers[c.url] ?: 0, "live:grp:$g:${c.url}", onFocused = { focused = c }) { vm.watchChannel(c, chans) }
                }
            }
        } else {
            item(key = "title") { RowTitle(vm.filterTitle, if (list.size == 1) "1 canal · segure OK para favoritar" else "${list.size} canais · segure OK para favoritar") }
            if (list.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        when {
                            vm.filter == LiveFilter.Favorites -> "Nenhum favorito ainda"
                            vm.profile.kids -> "Nenhum conteúdo infantil nesta lista"
                            else -> "Nenhum canal"
                        },
                        if (vm.filter == LiveFilter.Favorites) "Segure OK num canal para favoritar." else null,
                    )
                }
            }
            val rows = list.chunked(4)
            items(rows.size, key = { "r$it:${vm.filter}" }) { r ->
                Row(
                    Modifier.padding(start = 48.dp, end = 48.dp, top = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    rows[r].forEach { c ->
                        ChannelCard(
                            vm, c, numbers[c.url] ?: 0, "live:ch:${c.url}",
                            width = 200.dp,
                            onFocused = { focused = c },
                        ) { vm.watchChannel(c, list) }
                    }
                }
            }
        }
    }
}
