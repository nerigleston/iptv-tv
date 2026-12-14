package dev.neri.iptv

import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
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
import androidx.media3.common.C as MediaC
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay

// ---------- Player de filmes e episódios ----------

fun formatDuration(ms: Long): String {
    if (ms <= 0) return "0:00"
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

@OptIn(UnstableApi::class)
@Composable
fun VodPlayerScreen(vm: MainViewModel, playback: VodPlayback) {
    val context = LocalContext.current
    val userAgent = vm.current?.userAgent ?: USER_AGENT
    val player = remember(userAgent) { TvPlayer(context, userAgent) }
    val item = playback.current
    var loaded by remember { mutableStateOf<Playable?>(null) }

    fun save(target: Playable?) {
        val duration = player.exo.duration
        if (target != null && duration != MediaC.TIME_UNSET) vm.saveProgress(target, player.exo.currentPosition, duration)
    }

    // Ao sair do player (Voltar ou fim da tela) grava onde parou antes de liberar o player.
    DisposableEffect(player) {
        onDispose {
            save(loaded)
            player.release()
        }
    }

    var showControls by remember { mutableStateOf(true) }
    var lastInput by remember { mutableLongStateOf(0L) }
    LaunchedEffect(item.url) {
        // Trocou de episódio: guarda o anterior antes de carregar o próximo.
        save(loaded)
        val start = if (loaded == null) playback.startMs else 0L
        player.play(item.url, start)
        loaded = item
        showControls = true
        while (true) {
            delay(15_000)
            if (player.exo.isPlaying) save(item)
        }
    }
    // Filme pausa (em vez de parar) para continuar do mesmo ponto ao voltar para o app.
    LifecycleStartEffect(player) {
        player.resume()
        onStopOrDispose {
            save(loaded)
            player.exo.pause()
        }
    }

    val position by produceState(Triple(0L, 0L, false), player) {
        while (true) {
            val duration = player.exo.duration.takeIf { it != MediaC.TIME_UNSET } ?: 0L
            value = Triple(player.exo.currentPosition, duration, player.exo.isPlaying)
            delay(500)
        }
    }
    val (current, duration, isPlaying) = position
    LaunchedEffect(lastInput, isPlaying) {
        if (isPlaying) {
            delay(4_000)
            showControls = false
        }
    }

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }

    fun seek(delta: Long) {
        val target = (player.exo.currentPosition + delta).coerceAtLeast(0)
        player.exo.seekTo(if (duration > 0) target.coerceAtMost(duration) else target)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                val handled = when (e.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause -> {
                        when {
                            player.error != null -> player.retry()
                            player.buffering -> player.reconnect()
                            else -> player.togglePause()
                        }
                        true
                    }
                    Key.DirectionLeft, Key.MediaRewind -> { seek(-10_000); true }
                    Key.DirectionRight, Key.MediaFastForward -> { seek(10_000); true }
                    Key.ChannelUp, Key.MediaNext -> { vm.nextVod(1); true }
                    Key.ChannelDown, Key.MediaPrevious -> { vm.nextVod(-1); true }
                    // ↑ ↓ mexem no volume do app.
                    Key.DirectionUp -> { player.changeVolume(5); true }
                    Key.DirectionDown -> { player.changeVolume(-5); true }
                    Key.VolumeMute -> { player.toggleMute(); true }
                    else -> false
                }
                if (handled) {
                    showControls = true
                    lastInput = System.currentTimeMillis()
                }
                handled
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

        if (showControls || !isPlaying || player.error != null) {
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000))))
                    .padding(horizontal = 48.dp, vertical = 32.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item.subtitle?.let { Text(it, style = T.Subtitle.copy(fontSize = 14.sp)) }
                Text(item.title, style = T.Title.copy(fontSize = 24.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isPlaying) "▶" else "❚❚", style = T.Title.copy(color = C.Selection), modifier = Modifier.width(36.dp))
                    Text(formatDuration(current), style = T.Meta.copy(fontSize = 13.sp, color = C.Heading))
                    ProgressBar(
                        if (duration > 0) (current.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                        Modifier.weight(1f).padding(horizontal = 14.dp),
                    )
                    Text(formatDuration(duration), style = T.Meta.copy(fontSize = 13.sp, color = C.Heading))
                }
                val status = when {
                    player.error != null -> "${player.error} · OK para tentar de novo"
                    player.buffering -> "Carregando…"
                    else -> buildString {
                        append("OK pausa · ← → 10 s · ↑ ↓ volume")
                        if (playback.queue.size > 1) append(" · CH+/CH− episódio ${playback.index + 1} de ${playback.queue.size}")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        status,
                        style = T.Meta.copy(fontSize = 12.sp, color = if (player.error != null) C.Live else C.Body),
                        modifier = Modifier.weight(1f),
                    )
                    VolumeLine(player)
                }
            }
        }
    }
}

// ---------- Continuar ou começar do início ----------

@Composable
fun ResumeScreen(vm: MainViewModel, prompt: ResumePrompt) {
    val progress = prompt.progress
    val item = prompt.queue[prompt.index]
    val focus = remember { FocusRequester() }
    LaunchedEffect(prompt) {
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }
    Box(Modifier.fillMaxSize().background(C.Shell)) {
        // Capa ampliada e escurecida ao fundo, como o hero do detalhe no IPTVnator.
        AsyncImage(
            model = item.poster,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().alpha(0.18f),
        )
        Row(
            Modifier.align(Alignment.CenterStart).padding(horizontal = 96.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(220.dp).aspectRatio(2f / 3f).background(C.Widget, RoundedCornerShape(8.dp))) {
                AsyncImage(model = item.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(40.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item.subtitle?.let { Text(it, style = T.Subtitle.copy(fontSize = 15.sp)) }
                Text(item.title, style = T.Title.copy(fontSize = 28.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    "Você parou em ${formatDuration(progress.position)} de ${formatDuration(progress.duration)}",
                    style = T.Subtitle.copy(fontSize = 15.sp),
                )
                ProgressBar((progress.position.toFloat() / progress.duration).coerceIn(0f, 1f), Modifier.width(420.dp))
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Pill(onClick = { vm.resume(fromStart = false) }, active = true, modifier = Modifier.focusRequester(focus)) {
                        Text("▶  Continuar de ${formatDuration(progress.position)}")
                    }
                    Pill(onClick = { vm.resume(fromStart = true) }) { Text("↺  Começar do início") }
                }
            }
        }
    }
}
