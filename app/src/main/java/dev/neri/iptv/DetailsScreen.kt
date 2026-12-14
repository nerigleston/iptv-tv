package dev.neri.iptv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text

// Detalhes de filme ou série: backdrop, selo, título, meta, sinopse, Assistir / Minha lista,
// temporadas e episódios (séries) e "Mais como este".
@Composable
fun DetailsScreen(vm: MainViewModel, item: VodItem, holder: SaveableStateHolder) {
    LaunchedEffect(item.key) { vm.ensureDetails(item) }
    val d = vm.detailsFor(item)
    val xtreamSeries = item.isSeries && item.url == null
    val info = if (xtreamSeries) vm.seriesInfos[item.id] else null
    LaunchedEffect(info) {
        if (info != null && info.episodes[vm.season].isNullOrEmpty()) vm.season = vm.firstSeason(info)
    }
    val similar = remember(item.key, vm.movies, vm.seriesList) { vm.similar(item) }

    holder.SaveableStateProvider("details:${item.key}") { TvListSpec(40.dp) {
        Box(Modifier.fillMaxSize().background(S.Bg)) {
            Backdrop(vm, item, Modifier.fillMaxWidth().height(420.dp))
            val state = rememberLazyListState()
            LazyColumn(state = state, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
                item(key = "head") {
                    Column(
                        Modifier.padding(start = 48.dp, top = 36.dp).width(560.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TelvoLogo(size = 20.dp, textSize = 15)
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            KindBadge(item.isSeries)
                            weeklyRank(vm, item)?.let {
                                Spacer(Modifier.width(12.dp))
                                TopBadge(it, item.isSeries)
                            }
                            vm.categoryName(item)?.let {
                                Spacer(Modifier.width(12.dp))
                                Text(shortCategory(it), style = TextStyle(fontSize = 12.sp, color = S.Dim), maxLines = 1)
                            }
                        }
                        Text(
                            displayTitle(item.name),
                            style = TextStyle(fontSize = 36.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.8).sp, lineHeight = 40.sp, color = S.Text),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        MetaLine(vm, item, size = 15)
                        (d?.plot ?: item.plot)?.let {
                            Text(it, style = TextStyle(fontSize = 14.sp, lineHeight = 21.sp, color = S.Dim), maxLines = 7, overflow = TextOverflow.Ellipsis)
                        }
                        listOfNotNull(d?.cast?.let { "Elenco: $it" }, d?.director?.let { "Direção: $it" }).forEach {
                            Text(it, style = TextStyle(fontSize = 12.sp, color = S.Faint), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.height(4.dp))
                        DetailButtons(vm, item, info)
                    }
                }
                if (xtreamSeries) {
                    if (info == null) {
                        item(key = "loading") { EmptyState("Carregando episódios…") }
                    } else {
                        item(key = "seasons") {
                            LazyRow(
                                contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 24.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                itemsIndexed(info.seasons, key = { _, s -> s }) { _, s ->
                                    val count = info.episodes[s]?.size ?: 0
                                    CategoryChip(
                                        if (s == 0) "Extras" else "Temporada $s",
                                        if (count == 1) "1 ep." else "$count ep.",
                                        s == vm.season,
                                        Modifier.restorable(vm, "details:season:$s"),
                                    ) { vm.season = s }
                                }
                            }
                        }
                        val episodes = info.episodes[vm.season].orEmpty()
                        item(key = "episodes:${vm.season}") {
                            LazyRow(
                                contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 14.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                itemsIndexed(episodes, key = { _, e -> e.id }) { i, e ->
                                    EpisodeCard(vm, e) { vm.playEpisode(item, episodes, i) }
                                }
                            }
                        }
                    }
                }
                contentRow("similar", "Mais como este", similar, itemKey = { it.key }) { _, it ->
                    PosterCard(vm, it, "similar:${item.key}:${it.key}")
                }
            }
        }
    }
} }

@Composable
private fun DetailButtons(vm: MainViewModel, item: VodItem, info: SeriesInfo?) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (item.url != null) {
            val saved = vm.progressFor(item.url)
            HeroButton(
                onClick = { vm.playMovie(item) },
                style = HeroStyle.PRIMARY,
                modifier = Modifier.restorable(vm, "details:play"),
            ) { Text(if (saved != null) "▶  Continuar de ${formatDuration(saved.position)}" else "▶  Assistir") }
            if (saved != null) {
                HeroButton(onClick = { vm.playMovie(item, fromStart = true) }, style = HeroStyle.GLASS, modifier = Modifier.restorable(vm, "details:start")) {
                    Text("↺  Do início")
                }
            }
        } else {
            val last = vm.seriesProgress(item)
            HeroButton(
                onClick = { if (info != null) vm.playSeries(item) },
                style = HeroStyle.PRIMARY,
                modifier = Modifier.restorable(vm, "details:play"),
            ) {
                Text(
                    when {
                        info == null -> "Carregando…"
                        last != null -> "▶  Continuar ${last.item.title.substringBefore(" · ")} de ${formatDuration(last.position)}"
                        else -> "▶  Assistir"
                    },
                )
            }
        }
        val inList = vm.inMyList(item)
        HeroButton(onClick = { vm.toggleMyList(item) }, style = HeroStyle.GLASS, modifier = Modifier.restorable(vm, "details:list")) {
            Text(if (inList) "✓  Na minha lista" else "+  Minha lista")
        }
    }
}

@Composable
private fun EpisodeCard(vm: MainViewModel, e: Episode, onClick: () -> Unit) {
    val saved = vm.progressFor(e.url)
    var focused by remember { mutableStateOf(false) }
    FocusCard(
        onClick = onClick,
        modifier = Modifier.width(260.dp).height(138.dp).restorable(vm, "ep:${e.id}"),
        container = S.Card,
        onFocus = { focused = it },
    ) {
        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("E${e.number}", style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Black, color = S.Accent))
                Spacer(Modifier.width(8.dp))
                formatRuntime(null, e.duration)?.let { Text(it, style = TextStyle(fontSize = 11.sp, color = S.Faint)) }
            }
            Text(
                e.title.substringAfterLast(" - "),
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (focused) S.Text else S.Text.copy(alpha = 0.85f)),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            e.plot?.let { Text(it, style = TextStyle(fontSize = 11.5.sp, lineHeight = 15.sp, color = S.Dim), maxLines = 3, overflow = TextOverflow.Ellipsis) }
            if (saved != null) {
                Spacer(Modifier.weight(1f))
                Box(Modifier.fillMaxWidth().height(3.dp).background(Color(0x33FFFFFF), RoundedCornerShape(2.dp))) {
                    Box(Modifier.fillMaxWidth((saved.position.toFloat() / saved.duration).coerceIn(0f, 1f)).height(3.dp).background(S.Accent, RoundedCornerShape(2.dp)))
                }
            }
        }
    }
}
