package dev.neri.iptv

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay

/** O que o hero mostra; o mesmo componente serve filmes, séries, jogos e canais. */
data class HeroModel(
    val key: String,
    val kicker: String,
    val kickerLive: Boolean = false,
    val rank: Int? = null,
    val rankSeries: Boolean = false,
    val title: String,
    val rating: String? = null,
    val meta: List<String> = emptyList(),
    val plot: String? = null,
    val backdrop: String? = null,
    val poster: String? = null,
    val channel: Channel? = null,
    val primary: String,
    val onPrimary: () -> Unit,
    val onInfo: (() -> Unit)? = null,
    val inList: Boolean? = null,
    val onToggleList: (() -> Unit)? = null,
    val onPrepare: () -> Unit = {},
)

fun vodHero(vm: MainViewModel, item: VodItem): HeroModel {
    val d = vm.detailsFor(item)
    val saved = if (item.isSeries && item.url == null) vm.seriesProgress(item) else vm.progressFor(item.url)
    return HeroModel(
        key = item.key,
        kicker = if (item.isSeries) "Série" else "Filme",
        rank = weeklyRank(vm, item),
        rankSeries = item.isSeries,
        title = displayTitle(item.name),
        rating = d?.rating ?: item.rating,
        meta = metaParts(vm, item),
        plot = d?.plot ?: item.plot,
        backdrop = d?.backdrop ?: item.backdrop,
        poster = item.poster,
        primary = if (saved != null) "▶  Continuar" else "▶  Assistir",
        onPrimary = { playItem(vm, item) },
        onInfo = { vm.openDetails(item) },
        inList = vm.inMyList(item),
        onToggleList = { vm.toggleMyList(item) },
        onPrepare = { vm.ensureDetails(item) },
    )
}

fun matchHero(vm: MainViewModel, m: Match): HeroModel {
    val live = m.start <= vm.now
    return HeroModel(
        key = "match:${m.channel.url}|${m.start}",
        kicker = if (live) "● Ao vivo" else "Hoje · ${formatTime(m.start)}",
        kickerLive = live,
        title = "${m.home} x ${m.away}",
        meta = listOfNotNull(m.league, m.channel.name),
        plot = if (m.others.isNotEmpty()) "Também em: " + m.others.take(4).joinToString(", ") { it.name } else m.title,
        channel = m.channel,
        primary = "▶  Assistir no ${m.channel.name}",
        onPrimary = { vm.watchChannel(m.channel) },
        onPrepare = { vm.loadShortEpg(m.channel) },
    )
}

fun channelHero(vm: MainViewModel, c: Channel, list: List<Channel>): HeroModel {
    val now = vm.nowFor(c)
    val next = vm.nextFor(c)
    return HeroModel(
        key = "ch:${c.url}",
        kicker = "● Ao vivo",
        kickerLive = true,
        title = c.name,
        meta = listOfNotNull(c.group, now?.let { "${formatTime(it.start)}–${formatTime(it.stop)}" }),
        plot = listOfNotNull(now?.let { "Agora: ${it.title}" }, next?.let { "A seguir: ${it.title} às ${formatTime(it.start)}" })
            .joinToString("\n").ifEmpty { null },
        channel = c,
        primary = "▶  Assistir ao vivo",
        onPrimary = { vm.watchChannel(c, list) },
        onPrepare = { vm.loadShortEpg(c) },
    )
}

fun metaParts(vm: MainViewModel, item: VodItem): List<String> {
    val d = vm.detailsFor(item)
    return listOfNotNull(
        d?.year ?: item.year,
        if (item.isSeries) d?.seasons?.takeIf { it > 0 }?.let { if (it == 1) "1 temporada" else "$it temporadas" } else d?.duration ?: item.duration,
        (d?.genre ?: item.genre)?.split(',', '/')?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() },
    )
}

// Arte do lado direito: backdrop, pôster (sem backdrop) ou o logo do canal, sempre fundindo com o fundo.
@Composable
fun HeroArt(backdrop: String?, poster: String?, channel: Channel?, modifier: Modifier = Modifier) {
    Box(modifier) {
        when {
            backdrop != null -> AsyncImage(
                model = backdrop,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(0.76f).fillMaxHeight(),
            )
            channel != null -> Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .fillMaxWidth(0.62f)
                    .fillMaxHeight()
                    .background(Brush.radialGradient(listOf(S.AccentDeep.copy(alpha = 0.55f), Color(0xFF101624), S.Bg))),
            )
            poster != null -> AsyncImage(
                model = poster,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(0.76f).fillMaxHeight().alpha(0.22f),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to S.Bg, 0.28f to S.Bg.copy(alpha = 0.97f), 0.5f to S.Bg.copy(alpha = 0.55f), 0.75f to S.Bg.copy(alpha = 0.08f), 1f to Color.Transparent,
                ),
            ),
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to S.Bg.copy(alpha = 0.5f), 0.18f to Color.Transparent, 0.62f to Color.Transparent, 1f to S.Bg)))
        if (backdrop == null && channel != null) {
            ChannelArt(
                channel,
                Modifier.align(Alignment.CenterEnd).padding(end = 110.dp, bottom = 30.dp).size(width = 300.dp, height = 170.dp),
                textSize = 64,
            )
        } else if (backdrop == null && poster != null) {
            AsyncImage(
                model = poster,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 90.dp, top = 30.dp)
                    .height(290.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(12.dp)),
            )
        }
    }
}

/**
 * Hero único de todas as abas: arte grande à direita, selo em caixa alta, título grande,
 * meta com a nota em verde, sinopse, Assistir / Mais informações / + e os pontinhos do carrossel.
 * Gira a cada 8 s quando o foco não está nele.
 */
@Composable
fun Hero(vm: MainViewModel, models: List<HeroModel>, keyPrefix: String, first: FocusRequester, height: Dp = 440.dp, listState: androidx.compose.foundation.lazy.LazyListState? = null) {
    if (models.isEmpty()) return
    var index by rememberSaveable(keyPrefix) { mutableIntStateOf(0) }
    var focusedInside by remember { mutableStateOf(false) }
    val i = index.mod(models.size)
    val model = models[i]
    // Detalhes (backdrop, sinopse, duração/temporadas) só dos itens do carrossel.
    LaunchedEffect(models.map { it.key }) { models.forEach { it.onPrepare() } }
    // Foco voltou para o hero: a lista volta inteira para o topo (menu à mostra).
    LaunchedEffect(focusedInside) {
        if (focusedInside && listState != null && (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)) {
            listState.animateScrollToItem(0)
        }
    }
    LaunchedEffect(i, focusedInside, models.size) {
        if (!focusedInside && models.size > 1) {
            delay(8_000)
            index = (i + 1).mod(models.size)
        }
    }
    Box(Modifier.fillMaxWidth().height(height).onFocusChanged { focusedInside = it.hasFocus }) {
        Crossfade(targetState = i, animationSpec = tween(700), label = "hero") { shown ->
            val m = models.getOrNull(shown) ?: model
            Box(Modifier.fillMaxSize()) {
                HeroArt(m.backdrop, m.poster, m.channel, Modifier.fillMaxSize())
                HeroText(m, Modifier.align(Alignment.BottomStart).padding(start = 48.dp, bottom = 84.dp).width(520.dp))
            }
        }
        Row(
            Modifier.align(Alignment.BottomStart).padding(start = 48.dp, bottom = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeroButton(
                onClick = model.onPrimary,
                style = HeroStyle.PRIMARY,
                modifier = Modifier.focusRequester(first).restorable(vm, "$keyPrefix:hero:play"),
            ) { Text(model.primary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            model.onInfo?.let {
                HeroButton(onClick = it, style = HeroStyle.GLASS, modifier = Modifier.restorable(vm, "$keyPrefix:hero:info")) {
                    Text("ⓘ  Mais informações")
                }
            }
            model.onToggleList?.let {
                HeroButton(onClick = it, style = HeroStyle.CIRCLE, modifier = Modifier.restorable(vm, "$keyPrefix:hero:list")) {
                    Text(if (model.inList == true) "✓" else "+", style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold))
                }
            }
        }
        if (models.size > 1) {
            Row(
                Modifier.align(Alignment.BottomEnd).padding(end = 48.dp, bottom = 36.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                models.indices.forEach { d ->
                    Box(
                        Modifier
                            .size(width = if (d == i) 22.dp else 7.dp, height = 7.dp)
                            .background(if (d == i) S.Text else Color(0x55FFFFFF), RoundedCornerShape(4.dp)),
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroText(m: HeroModel, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Kicker(m.kicker, if (m.kickerLive) S.LiveRed else S.Accent)
            m.rank?.let {
                Spacer(Modifier.width(14.dp))
                TopBadge(it, m.rankSeries)
            }
        }
        Text(
            m.title,
            style = TextStyle(fontSize = 44.sp, fontWeight = FontWeight.Black, letterSpacing = (-1).sp, lineHeight = 46.sp, color = S.Text),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        MetaRow(m.rating, m.meta)
        m.plot?.let {
            Text(it, style = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, color = S.Dim), maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

// "Nota 9 · 2026 · 1 temporada · Drama" com a nota em verde.
@Composable
fun MetaRow(rating: String?, parts: List<String>, size: Int = 14) {
    if (rating == null && parts.isEmpty()) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        rating?.let { Text("Nota $it", style = TextStyle(fontSize = size.sp, fontWeight = FontWeight.Bold, color = S.Rating)) }
        val text = parts.joinToString("  ·  ")
        if (text.isNotEmpty()) {
            Text(
                (if (rating != null) "  ·  " else "") + text,
                style = TextStyle(fontSize = size.sp, fontWeight = FontWeight.Medium, color = S.Dim),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ---------- Barra de chips logo abaixo do hero ----------

data class ChipItem(
    val key: String,
    val label: String,
    val count: String? = null,
    val icon: String? = null,
    val selected: Boolean = false,
    val onClick: () -> Unit,
)

// "Todas as categorias ▾ · Destaques · categorias…" (componente único de todas as abas).
@Composable
fun ChipsBar(
    vm: MainViewModel,
    prefix: String,
    highlights: Boolean,
    onAll: () -> Unit,
    onHighlights: () -> Unit,
    chips: List<ChipItem>,
) {
    TvRowSpec { LazyRow(
        contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "todas") {
            CategoryChip("Todas as categorias  ▾", null, false, Modifier.restorable(vm, "$prefix:chip:todas"), onClick = onAll)
        }
        item(key = "destaques") {
            CategoryChip("Destaques", null, highlights, Modifier.restorable(vm, "$prefix:chip:destaques"), onClick = onHighlights)
        }
        itemsIndexed(chips, key = { _, c -> c.key }) { _, c ->
            CategoryChip(c.label, c.count, c.selected, Modifier.restorable(vm, "$prefix:chip:${c.key}"), icon = c.icon, onClick = c.onClick)
        }
    } }
}
