package dev.neri.iptv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text

// "Ver todos": título, contagem, "Organizar" (Recentes, Nota, A–Z) e a grade inteira (lazy).
@Composable
fun CategoryScreen(vm: MainViewModel, view: CategoryView, holder: SaveableStateHolder) {
    val live = view.kind == Kind.LIVE
    val sorts = if (live) listOf(SortMode.RECENT, SortMode.NAME) else SortMode.entries
    val sort = if (vm.sortMode in sorts) vm.sortMode else SortMode.RECENT
    val items = remember(view, sort, vm.movies, vm.seriesList) { if (live) emptyList() else vm.categoryViewItems(view, sort) }
    val channels = remember(view, sort, vm.channels) { if (live) vm.categoryChannels(view, sort) else emptyList() }
    val numbers = remember(vm.channels) { vm.channels.withIndex().associate { it.value.url to it.index + 1 } }
    val count = if (live) channels.size else items.size
    val noun = when {
        live -> if (count == 1) "canal" else "canais"
        else -> if (count == 1) "título" else "títulos"
    }

    holder.SaveableStateProvider("catview:${view.kind}:${view.id}:$sort") { TvListSpec(40.dp) {
        Box(Modifier.fillMaxSize().background(S.Bg)) {
            val state = rememberLazyListState()
            LazyColumn(state = state, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
                item(key = "head") {
                    Column(Modifier.padding(start = 48.dp, end = 48.dp, top = 28.dp)) {
                        TelvoLogo(size = 20.dp, textSize = 15)
                        Spacer(Modifier.padding(top = 14.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            if (!live) {
                                Text(categoryIcon(view.name), style = TextStyle(fontSize = 26.sp))
                                Spacer(Modifier.width(10.dp))
                            }
                            Text(
                                shortCategory(view.name),
                                style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.6).sp, color = S.Text),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Spacer(Modifier.width(12.dp))
                            Text("$count $noun", style = TextStyle(fontSize = 14.sp, color = S.Dim), modifier = Modifier.padding(bottom = 5.dp))
                        }
                        Spacer(Modifier.padding(top = 12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Organizar", style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = S.Dim))
                            sorts.forEachIndexed { i, m ->
                                CategoryChip(
                                    if (live && m == SortMode.RECENT) "Padrão" else m.label,
                                    null,
                                    m == sort,
                                    Modifier.restorable(vm, if (i == 0 && count == 0) "catview:first" else "catview:sort:$m"),
                                ) { vm.sortMode = m }
                            }
                            Spacer(Modifier.width(12.dp))
                            Text("Voltar retorna", style = TextStyle(fontSize = 12.sp, color = S.Faint))
                        }
                    }
                }
                if (live) {
                    val rows = channels.chunked(4)
                    items(rows.size, key = { "c$it" }) { r ->
                        Row(Modifier.padding(start = 48.dp, end = 48.dp, top = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            rows[r].forEachIndexed { i, c ->
                                ChannelCard(
                                    vm, c, numbers[c.url] ?: 0,
                                    if (r == 0 && i == 0) "catview:first" else "catview:ch:${c.url}",
                                    width = 200.dp,
                                ) { vm.watchChannel(c, channels) }
                            }
                        }
                    }
                } else {
                    val rows = items.chunked(6)
                    items(rows.size, key = { "v$it" }) { r ->
                        Row(Modifier.padding(start = 48.dp, end = 48.dp, top = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            rows[r].forEachIndexed { i, it ->
                                PosterCard(vm, it, if (r == 0 && i == 0) "catview:first" else "catview:${it.key}")
                            }
                        }
                    }
                }
            }
        }
    }
} }

// "Todas as categorias": chips de todas as categorias (com contagem), por tipo.
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PickerScreen(vm: MainViewModel, kinds: List<Kind>) {
    TvListSpec(40.dp) { Box(Modifier.fillMaxSize().background(S.Bg)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
            item(key = "head") {
                Column(Modifier.padding(start = 48.dp, end = 48.dp, top = 28.dp)) {
                    TelvoLogo(size = 20.dp, textSize = 15)
                    Spacer(Modifier.padding(top = 14.dp))
                    Text("Todas as categorias", style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Black, color = S.Text))
                }
            }
            kinds.forEachIndexed { k, kind ->
                val cats = vm.categoriesWithCount(kind)
                if (cats.isEmpty()) return@forEachIndexed
                item(key = "t:$kind") {
                    RowTitle(when (kind) { Kind.LIVE -> "Canais"; Kind.MOVIE -> "Filmes"; Kind.SERIES -> "Séries" }, "${cats.size} categorias")
                }
                item(key = "c:$kind") {
                    androidx.compose.foundation.layout.FlowRow(
                        Modifier.padding(start = 48.dp, end = 48.dp, top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        cats.forEachIndexed { i, (id, name, count) ->
                            CategoryChip(
                                shortCategory(name),
                                "$count",
                                false,
                                Modifier.restorable(vm, if (k == 0 && i == 0) "picker:first" else "picker:$kind:$id"),
                                icon = if (kind == Kind.LIVE) null else categoryIcon(name),
                            ) { vm.pickCategory(kind, id, name) }
                        }
                    }
                }
            }
        }
    }
} }
