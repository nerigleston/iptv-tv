package dev.neri.iptv

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.mutableIntStateOf
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ptBR = Locale.forLanguageTag("pt-BR")
private val hourFormat = DateTimeFormatter.ofPattern("HH:mm")
private val dayFormat = DateTimeFormatter.ofPattern("EEE, d 'de' MMM", ptBR)

fun formatTime(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(hourFormat)

private fun progress(p: Programme, now: Long) =
    ((now - p.start).toFloat() / (p.stop - p.start).coerceAtLeast(1)).coerceIn(0f, 1f)

private enum class LivePanel { NONE, CHANNELS, GROUPS }

/**
 * TV ao vivo no jeito de TV: o canal fica sempre em tela cheia.
 * ↑ ↓ / CH± trocam de canal · OK abre a lista de canais · ← abre os grupos · → mostra as informações.
 * O player só existe nesta tela: ao sair ele é liberado (contas com 1 conexão simultânea).
 */
@OptIn(UnstableApi::class)
@Composable
fun LivePlayerScreen(vm: MainViewModel) {
    val playlist = vm.current ?: return
    val context = LocalContext.current
    val player = remember(playlist.id, playlist.userAgent) { TvPlayer(context, playlist.userAgent ?: USER_AGENT) }
    DisposableEffect(player) { onDispose { player.release() } }

    val channel = vm.playing
    LaunchedEffect(player, channel?.url) { channel?.let { player.play(it.url) } }
    // Para o stream quando a TV vai para outro app e retoma ao voltar.
    LifecycleStartEffect(player) {
        if (!player.paused) player.resume()
        onStopOrDispose { player.stop() }
    }

    // Sidebar de canais (← ou "Canais") e o menu de ações do OK.
    var sidebar by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var infoTick by remember { mutableIntStateOf(1) }
    var showInfo by remember { mutableStateOf(true) }
    fun info() {
        showInfo = true
        infoTick++
    }
    LaunchedEffect(infoTick) {
        delay(5_000)
        showInfo = false
    }
    val videoFocus = remember { FocusRequester() }
    LaunchedEffect(sidebar, menu) {
        if (!sidebar && !menu) {
            withFrameNanos { }
            runCatching { videoFocus.requestFocus() }
        }
    }
    // Voltar com a sidebar ou o menu aberto só fecha o que estiver aberto.
    BackHandler(enabled = sidebar || menu) {
        sidebar = false
        menu = false
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(
            Modifier
                .fillMaxSize()
                .focusRequester(videoFocus)
                .onKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (e.key) {
                        Key.DirectionUp, Key.ChannelUp -> { vm.zap(1); info(); true }
                        Key.DirectionDown, Key.ChannelDown -> { vm.zap(-1); info(); true }
                        Key.DirectionLeft, Key.Menu -> { sidebar = true; true }
                        Key.DirectionRight, Key.Info -> { info(); true }
                        Key.VolumeMute -> { player.toggleMute(); info(); true }
                        Key.MediaPlayPause, Key.MediaPause, Key.MediaPlay -> { player.togglePause(); info(); true }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            when {
                                player.error != null -> player.retry()
                                player.paused -> player.unpause()
                                else -> menu = true
                            }
                            true
                        }
                        else -> false
                    }
                }
                .focusable(),
        ) {
            AndroidView(
                factory = {
                    PlayerView(it).apply {
                        useController = false
                        keepScreenOn = true
                        isFocusable = false
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        setEnableComposeSurfaceSyncWorkaround(true)
                        this.player = player.exo
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Mensagem no centro: erro, pausa ou carregando.
        val center = when {
            channel == null -> null
            player.error != null -> "${player.error}\nOK para tentar de novo"
            player.paused -> "❚❚  Pausado\nOK volta para o ao vivo"
            player.buffering -> "Carregando…"
            else -> null
        }
        if (center != null && !sidebar) {
            Text(
                center,
                style = T.Title.copy(fontSize = 20.sp, color = if (player.error != null) C.Live else C.Heading),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color(0xCC000000), RoundedCornerShape(8.dp))
                    .padding(horizontal = 28.dp, vertical = 18.dp),
            )
        }

        if (channel != null && !sidebar && (menu || showInfo || player.paused || player.error != null)) {
            Column(Modifier.align(Alignment.BottomCenter)) {
                if (menu) {
                    PlayerActions(vm, player, channel) {
                        menu = false
                        sidebar = true
                    }
                }
                InfoBanner(vm, player, channel, Modifier)
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = sidebar,
            enter = androidx.compose.animation.slideInHorizontally { -it } + androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.slideOutHorizontally { -it } + androidx.compose.animation.fadeOut(),
            modifier = Modifier.align(Alignment.CenterStart),
        ) {
            ChannelSidebar(vm) { sidebar = false }
        }
    }
}

// ---------- Ações do OK e sidebar de canais ----------

// Linha de ações por cima da faixa de informações: Canais, favorito, pausa e volume.
@Composable
private fun PlayerActions(vm: MainViewModel, player: TvPlayer, channel: Channel, openChannels: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }
    Row(
        Modifier.fillMaxWidth().background(Color(0xE6000000)).padding(start = 48.dp, end = 48.dp, top = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Pill(onClick = openChannels, active = true, modifier = Modifier.focusRequester(focus)) { Text("☰  Canais") }
        val fav = channel.url in vm.favorites
        Pill(onClick = { vm.toggleFavorite(channel) }, active = fav) { Text(if (fav) "★  Favorito" else "☆  Favoritar") }
        Pill(onClick = { player.togglePause() }, active = player.paused) { Text(if (player.paused) "▶  Ao vivo" else "❚❚  Pausar") }
        Pill(onClick = { player.changeVolume(-10) }) { Text("−") }
        Pill(onClick = { player.toggleMute() }, active = player.muted) { Text(if (player.muted) "Mudo" else "${player.volume}%") }
        Pill(onClick = { player.changeVolume(10) }) { Text("+") }
    }
}

private sealed interface SideCat {
    data object Favorites : SideCat
    data object Games : SideCat
    data object All : SideCat
    data class Group(val name: String) : SideCat
}

/**
 * Sidebar à esquerda por cima do vídeo (sem pausar), em dois níveis: categorias e canais.
 * Abre na categoria do canal atual com o foco nele. OK troca na hora e a sidebar fica aberta;
 * ← volta às categorias; ← nas categorias (ou Voltar) fecha; segurar OK favorita.
 */
@Composable
private fun ChannelSidebar(vm: MainViewModel, close: () -> Unit) {
    val playing = vm.playing
    val games = remember(vm.matches) { vm.matches.map { it.channel }.distinctBy { it.url } }
    var cat by remember {
        mutableStateOf<SideCat>(playing?.group?.takeIf { vm.groupSize(it) > 0 }?.let { SideCat.Group(it) } ?: SideCat.All)
    }
    var level by remember { mutableIntStateOf(1) }
    val numbers = remember(vm.channels) { vm.channels.withIndex().associate { it.value.url to it.index + 1 } }
    fun channelsOf(c: SideCat): List<Channel> = when (c) {
        SideCat.Favorites -> vm.channels.filter { it.url in vm.favorites }
        SideCat.Games -> games
        SideCat.All -> vm.channels
        is SideCat.Group -> vm.channels.filter { it.group == c.name }
    }
    fun label(c: SideCat) = when (c) {
        SideCat.Favorites -> "★  Favoritos"
        SideCat.Games -> "⚽  Jogos de hoje"
        SideCat.All -> "Todos os canais"
        is SideCat.Group -> c.name
    }
    val cats = remember(vm.groups, games.isEmpty()) {
        listOf<SideCat>(SideCat.Favorites) + (if (games.isNotEmpty()) listOf(SideCat.Games) else emptyList()) +
            SideCat.All + vm.groups.map { SideCat.Group(it) }
    }
    val list = remember(cat, vm.channels, vm.favorites, games) { channelsOf(cat) }
    val focus = remember { FocusRequester() }
    val catIndex = cats.indexOf(cat).coerceAtLeast(0)
    val chIndex = list.indexOfFirst { it.url == playing?.url }.coerceAtLeast(0)
    LaunchedEffect(level, cat) {
        repeat(10) {
            withFrameNanos { }
            if (runCatching { focus.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }

    Column(
        Modifier
            .fillMaxHeight()
            .fillMaxWidth(0.4f)
            .background(Brush.horizontalGradient(listOf(Color(0xF20A0C10), Color(0xE60A0C10))))
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || e.key != Key.DirectionLeft) return@onPreviewKeyEvent false
                if (level == 1) level = 0 else close()
                true
            }
            .padding(start = 28.dp, end = 20.dp, top = 24.dp, bottom = 16.dp),
    ) {
        Text(
            if (level == 0) "CATEGORIAS" else "‹  ${label(cat).uppercase()} · ${list.size}",
            style = T.Label.copy(color = S.Dim),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 10.dp, bottom = 10.dp),
        )
        if (level == 0) {
            val state = rememberLazyListState(initialFirstVisibleItemIndex = (catIndex - 4).coerceAtLeast(0))
            LazyColumn(state = state, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                itemsIndexed(cats, key = { _, c -> c.toString() }) { i, c ->
                    TvRow(
                        onClick = {
                            cat = c
                            level = 1
                        },
                        selected = c == cat,
                        radius = 6,
                        modifier = (if (i == catIndex) Modifier.focusRequester(focus) else Modifier)
                            .onPreviewKeyEvent { e ->
                                if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionRight) {
                                    cat = c
                                    level = 1
                                    true
                                } else false
                            },
                    ) {
                        Row(Modifier.height(44.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(label(c), style = T.Row.copy(color = androidx.tv.material3.LocalContentColor.current), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text("${channelsOf(c).size}", style = T.Meta.copy(fontSize = 12.sp, color = C.Muted))
                        }
                    }
                }
            }
        } else if (list.isEmpty()) {
            Text(
                if (cat == SideCat.Favorites) "Nenhum favorito ainda.\nSegure OK num canal para favoritar." else "Nenhum canal aqui.",
                style = T.Subtitle,
                modifier = Modifier.padding(12.dp).focusRequester(focus).focusable(),
            )
        } else {
            val state = rememberLazyListState(initialFirstVisibleItemIndex = (chIndex - 3).coerceAtLeast(0))
            key(cat) {
                LazyColumn(state = state, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(list, key = { i, c -> "$i|${c.url}" }) { i, c ->
                        ChannelItem(
                            vm = vm,
                            channel = c,
                            number = numbers[c.url] ?: (i + 1),
                            selected = c.url == playing?.url,
                            onClick = { vm.select(list, i) },
                            modifier = if (i == chIndex) Modifier.focusRequester(focus) else Modifier,
                        )
                    }
                }
            }
        }
    }
}

// Item da lista: logo, número, nome e programa atual.
@Composable
private fun ChannelItem(
    vm: MainViewModel,
    channel: Channel,
    number: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val now = vm.nowFor(channel)
    TvRow(onClick = onClick, onLongClick = { vm.toggleFavorite(channel) }, selected = selected, modifier = modifier) {
        Row(
            Modifier.height(64.dp).padding(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("$number", style = T.Meta.copy(color = C.Muted, fontSize = 12.sp), modifier = Modifier.width(34.dp))
            Logo(channel, number, 44)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        channel.name,
                        style = T.ChannelName.copy(color = if (selected) C.Selection else C.Heading),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (channel.url in vm.favorites) Text("  ★", style = T.Meta.copy(color = C.Selection, fontSize = 13.sp))
                }
                if (now != null) {
                    Text(now.title, style = T.Meta, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    ProgressBar(progress(now, vm.now), Modifier.width(84.dp))
                }
            }
        }
    }
}

@Composable
fun Logo(channel: Channel, number: Int, size: Int) {
    Box(
        Modifier.size(size.dp).background(C.Widget, RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (channel.logo != null) {
            AsyncImage(
                model = channel.logo,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(6.dp),
            )
        } else {
            Text("$number", style = T.Meta.copy(color = C.Muted, fontSize = 12.sp))
        }
    }
}

@Composable
fun ProgressBar(value: Float, modifier: Modifier = Modifier) {
    Box(modifier.height(3.dp).background(C.Separator, RoundedCornerShape(2.dp))) {
        Box(Modifier.fillMaxWidth(value).height(3.dp).background(C.Selection, RoundedCornerShape(2.dp)))
    }
}

@Composable
private fun LiveTag() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).background(C.Live, CircleShape))
        Spacer(Modifier.width(5.dp))
        Text("AO VIVO", style = T.Tag.copy(color = C.Live))
    }
}

// Faixa de informações embaixo, ao trocar de canal (como nas TVs).
@Composable
private fun InfoBanner(vm: MainViewModel, player: TvPlayer, channel: Channel, modifier: Modifier) {
    val now = vm.nowFor(channel)
    val next = vm.nextFor(channel)
    Row(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000), Color(0xF2000000))))
            .padding(start = 48.dp, end = 48.dp, top = 56.dp, bottom = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Logo(channel, vm.playingNumber, 72)
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${vm.playingNumber}", style = T.Title.copy(color = C.Selection, fontSize = 24.sp))
                Spacer(Modifier.width(12.dp))
                Text(channel.name, style = T.Title.copy(fontSize = 24.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (channel.url in vm.favorites) Text("  ★", style = T.Title.copy(color = C.Selection))
            }
            if (now != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LiveTag()
                    Spacer(Modifier.width(8.dp))
                    Text(now.title, style = T.ChannelName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(formatTime(now.start), style = T.Meta)
                    ProgressBar(progress(now, vm.now), Modifier.padding(horizontal = 8.dp).width(280.dp))
                    Text(formatTime(now.stop), style = T.Meta)
                }
            } else {
                Text(channel.group, style = T.Subtitle)
            }
            if (next != null) Text("A seguir: ${next.title} às ${formatTime(next.start)}", style = T.Meta.copy(fontSize = 12.sp))
        }
        Spacer(Modifier.width(24.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            VolumeLine(player)
            Text("OK  canais   ·   ←  grupos   ·   ↑ ↓  trocar", style = T.Meta.copy(color = C.Muted))
        }
    }
}

// Progresso ("Baixando filmes… 12 MB") e mensagens de erro/sucesso da última ação.
@Composable
fun StatusLine(vm: MainViewModel, modifier: Modifier = Modifier) {
    val (text, color) = when {
        vm.progress != null -> vm.progress!! to C.Selection
        vm.error != null -> vm.error!! to C.Live
        vm.notice != null -> vm.notice!! to C.Success
        else -> return
    }
    Text(text, style = T.Meta.copy(fontSize = 12.sp, color = color), maxLines = 2, modifier = modifier)
}

// Volume atual: "Volume 70%" com barrinha, ou "Mudo".
@Composable
fun VolumeLine(player: TvPlayer, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (player.muted) "Mudo" else "Volume ${player.volume}%",
            style = T.Meta.copy(fontSize = 12.sp, color = if (player.muted) C.Muted else C.Body),
            modifier = Modifier.width(90.dp),
        )
        ProgressBar(if (player.muted) 0f else player.volume / 100f, Modifier.width(120.dp))
    }
}

