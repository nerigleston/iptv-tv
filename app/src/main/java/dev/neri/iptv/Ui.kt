package dev.neri.iptv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage

// ---------- Paleta do redesign (a cor de destaque é a do logo, C.Selection) ----------

object S {
    val Bg = Color(0xFF0A0C10)
    val Card = Color(0xFF151A23)
    val CardHi = Color(0xFF1C2330)
    val Accent = C.Selection
    val AccentDeep = Color(0xFF3F6FD8)
    val LiveRed = Color(0xFFE5484D)
    val Rating = Color(0xFF46D369)
    val Glass = Color(0x33FFFFFF)
    val GlassFocus = Color(0xFFF2F4F8)
    val Text = Color(0xFFF2F4F8)
    val Dim = Color(0xFFA3AABB)
    val Faint = Color(0xFF6B7385)
}

val PROFILE_COLORS = listOf(
    listOf(Color(0xFF78ADFF), Color(0xFF3B5BDB)),
    listOf(Color(0xFFB197FC), Color(0xFF6741D9)),
    listOf(Color(0xFF63E6BE), Color(0xFF0CA678)),
    listOf(Color(0xFFFFC078), Color(0xFFF76707)),
    listOf(Color(0xFFFAA2C1), Color(0xFFD6336C)),
    listOf(Color(0xFF66D9E8), Color(0xFF1098AD)),
)

// ---------- Foco que volta para o mesmo card ----------

/**
 * Marca o card com uma chave: ao ganhar foco, vira o "último focado"; quando a tela volta
 * (detalhes, player), o card com a chave pendente pega o foco de novo.
 */
@Composable
fun Modifier.restorable(vm: MainViewModel, key: String): Modifier {
    val requester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val pending = vm.pendingFocus
    LaunchedEffect(pending) {
        if (pending == key) {
            repeat(20) {
                withFrameNanos { }
                runCatching { requester.requestFocus() }
                withFrameNanos { }
                if (focused) {
                    if (vm.pendingFocus == key) vm.pendingFocus = null
                    return@LaunchedEffect
                }
            }
        }
    }
    return this
        .focusRequester(requester)
        .onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) vm.lastFocusKey = key
        }
}

// ---------- Cards ----------

// Card focável padrão: escala leve, borda clara e brilho suave da cor de destaque.
@Composable
fun FocusCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(10.dp),
    container: Color = S.Card,
    onFocus: (Boolean) -> Unit = {},
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.onFocusChanged { onFocus(it.isFocused) },
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        colors = ClickableSurfaceDefaults.colors(containerColor = container, focusedContainerColor = container),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, Color(0x14FFFFFF)), shape = shape),
            focusedBorder = Border(BorderStroke(2.dp, Color(0xEEFFFFFF)), shape = shape),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(elevationColor = S.Accent.copy(alpha = 0.45f), elevation = 14.dp)),
    ) { content() }
}

@Composable
fun PosterCard(
    vm: MainViewModel,
    item: VodItem,
    focusKey: String,
    modifier: Modifier = Modifier,
    width: Dp = 132.dp,
    onClick: () -> Unit = { vm.openDetails(item) },
) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier.width(width)) {
        FocusCard(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).restorable(vm, focusKey),
            onFocus = { focused = it },
        ) {
            Box(Modifier.fillMaxSize()) {
                Text(
                    item.name,
                    style = TextStyle(fontSize = 12.sp, color = S.Faint),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(10.dp),
                )
                AsyncImage(model = item.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                item.rating?.let {
                    Text(
                        "★ $it",
                        style = TextStyle(fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFBBF24)),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .background(Color(0xCC000000), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            displayTitle(item.name),
            style = TextStyle(fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = if (focused) S.Text else S.Dim),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// Pôster com o número gigante só em contorno atrás e à esquerda (fileira Top 10).
@Composable
fun RankedPoster(vm: MainViewModel, item: VodItem, rank: Int, focusKey: String) {
    Box(Modifier.width(if (rank >= 10) 236.dp else 196.dp).height(206.dp)) {
        Text(
            "$rank",
            style = TextStyle(
                fontSize = 150.sp,
                fontWeight = FontWeight.Black,
                color = Color(0xCCFFFFFF),
                drawStyle = Stroke(width = 5f, join = androidx.compose.ui.graphics.StrokeJoin.Round, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                letterSpacing = (-8).sp,
            ),
            modifier = Modifier.align(Alignment.BottomStart).offset(y = 28.dp),
        )
        Box(Modifier.align(Alignment.BottomEnd)) {
            FocusCard(
                onClick = { vm.openDetails(item) },
                modifier = Modifier.width(130.dp).aspectRatio(2f / 3f).restorable(vm, focusKey),
            ) {
                Box(Modifier.fillMaxSize()) {
                    Text(item.name, style = TextStyle(fontSize = 12.sp, color = S.Faint), textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(10.dp))
                    AsyncImage(model = item.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
fun LiveBadge(modifier: Modifier = Modifier, small: Boolean = false) {
    Row(
        modifier.background(S.LiveRed, RoundedCornerShape(4.dp)).padding(horizontal = if (small) 6.dp else 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("● AO VIVO", style = TextStyle(fontSize = if (small) 9.sp else 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp, color = Color.White))
    }
}

fun initials(name: String): String {
    val words = name.replace(Regex("[^\\p{L}\\p{N} ]"), " ").split(' ').filter { it.isNotBlank() }
    return when {
        words.isEmpty() -> "TV"
        words.size == 1 -> words[0].take(3).uppercase()
        else -> words.take(2).joinToString("") { it.take(1) }.uppercase()
    }
}

fun programmeProgress(p: Programme, now: Long) =
    ((now - p.start).toFloat() / (p.stop - p.start).coerceAtLeast(1)).coerceIn(0f, 1f)

// Logo do canal ou as iniciais em texto grande.
@Composable
fun ChannelArt(channel: Channel, modifier: Modifier, textSize: Int = 30) {
    // Iniciais em texto grande enquanto o logo não carrega (ou quando ele não existe / falha).
    var loaded by remember(channel.logo) { mutableStateOf(false) }
    Box(modifier, contentAlignment = Alignment.Center) {
        if (!loaded) {
            Text(initials(channel.name), style = TextStyle(fontSize = textSize.sp, fontWeight = FontWeight.Black, color = S.Text.copy(alpha = 0.85f)), maxLines = 1)
        }
        if (channel.logo != null) {
            AsyncImage(
                model = channel.logo,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onState = { loaded = it is coil3.compose.AsyncImagePainter.State.Success },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

// Card largo 16:9 de canal: número, selo AO VIVO, logo, nome, grupo e progresso do programa.
@Composable
fun ChannelCard(
    vm: MainViewModel,
    channel: Channel,
    number: Int,
    focusKey: String,
    modifier: Modifier = Modifier,
    width: Dp = 224.dp,
    onFocused: () -> Unit = {},
    onClick: () -> Unit,
) {
    val now = vm.nowFor(channel)
    var focused by remember { mutableStateOf(false) }
    Column(modifier.width(width)) {
        FocusCard(
            onClick = onClick,
            onLongClick = { vm.toggleFavorite(channel) },
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).restorable(vm, focusKey),
            container = S.Card,
            onFocus = {
                focused = it
                if (it) onFocused()
            },
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.linearGradient(listOf(Color(0xFF1D2534), Color(0xFF10141B)))),
            ) {
                Text(
                    "$number",
                    style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = S.Dim),
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                )
                LiveBadge(Modifier.align(Alignment.TopEnd).padding(7.dp), small = true)
                ChannelArt(channel, Modifier.align(Alignment.Center).fillMaxSize(0.5f))
                if (channel.url in vm.favorites) {
                    Text("★", style = TextStyle(fontSize = 12.sp, color = S.Accent), modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp))
                }
                if (now != null) {
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x33FFFFFF))) {
                        Box(Modifier.fillMaxWidth(programmeProgress(now, vm.now)).height(3.dp).background(S.Accent))
                    }
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(channel.name, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (focused) S.Text else S.Dim), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            now?.title ?: channel.group,
            style = TextStyle(fontSize = 11.sp, color = S.Faint),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// Card de jogo: "Time A x Time B", campeonato, horário ou AO VIVO, e o canal.
@Composable
fun MatchCard(vm: MainViewModel, match: Match, focusKey: String) {
    val live = match.start <= vm.now
    FocusCard(
        onClick = { vm.watchChannel(match.channel) },
        modifier = Modifier.width(300.dp).height(150.dp).restorable(vm, focusKey),
        container = S.Card,
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(listOf(S.AccentDeep.copy(alpha = 0.35f), Color(0xFF121722))))
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (live) LiveBadge(small = true) else Text("Hoje · ${formatTime(match.start)}", style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = S.Accent))
                Spacer(Modifier.width(8.dp))
                Text(match.league.orEmpty(), style = TextStyle(fontSize = 11.sp, color = S.Dim), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "${match.home} x ${match.away}",
                style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, color = S.Text, lineHeight = 22.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(1f))
            if (live) {
                val p = ((vm.now - match.start).toFloat() / (match.stop - match.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                Box(Modifier.fillMaxWidth().height(3.dp).background(Color(0x33FFFFFF), RoundedCornerShape(2.dp))) {
                    Box(Modifier.fillMaxWidth(p).height(3.dp).background(S.LiveRed, RoundedCornerShape(2.dp)))
                }
                Spacer(Modifier.height(6.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChannelArt(match.channel, Modifier.size(width = 34.dp, height = 22.dp), textSize = 10)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(match.channel.name, style = TextStyle(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = S.Text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (match.others.isNotEmpty()) {
                        Text(
                            "também em: " + match.others.take(3).joinToString(", ") { it.name },
                            style = TextStyle(fontSize = 10.sp, color = S.Faint),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RecentCard(vm: MainViewModel, progress: WatchProgress, focusKey: String) {
    var focused by remember { mutableStateOf(false) }
    val item = progress.item
    Column(Modifier.width(132.dp)) {
        FocusCard(
            onClick = { vm.openRecent(progress) },
            onLongClick = { vm.removeRecent(progress) },
            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).restorable(vm, focusKey),
            onFocus = { focused = it },
        ) {
            Box(Modifier.fillMaxSize()) {
                Text(item.title, style = TextStyle(fontSize = 12.sp, color = S.Faint), textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(10.dp))
                AsyncImage(model = item.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEE000000))))
                        .padding(start = 8.dp, end = 8.dp, top = 22.dp, bottom = 8.dp),
                ) {
                    Box(Modifier.fillMaxWidth().height(4.dp).background(Color(0x44FFFFFF), RoundedCornerShape(2.dp))) {
                        Box(
                            Modifier
                                .fillMaxWidth((progress.position.toFloat() / progress.duration).coerceIn(0f, 1f))
                                .height(4.dp)
                                .background(S.Accent, RoundedCornerShape(2.dp)),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            item.subtitle?.let { "$it · ${item.title}" } ?: item.title,
            style = TextStyle(fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = if (focused) S.Text else S.Dim),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text("Faltam ${formatDuration((progress.duration - progress.position).coerceAtLeast(0))}", style = TextStyle(fontSize = 11.sp, color = S.Faint))
    }
}

// ---------- Fileiras ----------

@Composable
fun RowTitle(text: String, trailing: String? = null, seeAll: Boolean = false) {
    Row(Modifier.padding(start = 48.dp, top = 18.dp, end = 48.dp), verticalAlignment = Alignment.Bottom) {
        Text(text, style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, color = S.Text), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        trailing?.let {
            Spacer(Modifier.width(10.dp))
            Text(it, style = TextStyle(fontSize = 12.sp, color = S.Faint))
        }
        if (seeAll) {
            Text(
                (if (trailing != null) "  ·  " else "   ") + "Ver todos ›",
                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = S.Accent),
            )
        }
    }
}

// Último card das fileiras de categoria: abre a tela "Ver todos".
@Composable
fun SeeAllCard(vm: MainViewModel, focusKey: String, wide: Boolean = false, onClick: () -> Unit) {
    val mod = if (wide) Modifier.width(224.dp).aspectRatio(16f / 9f) else Modifier.width(132.dp).aspectRatio(2f / 3f)
    FocusCard(onClick = onClick, modifier = mod.restorable(vm, focusKey), container = S.CardHi) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("›", style = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Light, color = S.Accent))
            Text("Ver todos", style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = S.Text))
        }
    }
}

// Fileira horizontal com título; cada item recebe o índice.
fun <T> LazyListScope.contentRow(
    key: String,
    title: String,
    items: List<T>,
    trailing: String? = null,
    spacing: Dp = 16.dp,
    seeAll: (@Composable () -> Unit)? = null,
    focus: FocusRequester? = null,
    itemKey: (T) -> Any,
    item: @Composable (Int, T) -> Unit,
) {
    if (items.isEmpty()) return
    item(key = key) {
        Column {
            RowTitle(title, trailing, seeAll = seeAll != null)
            TvRowSpec {
                LazyRow(
                    modifier = if (focus != null) Modifier.focusRequester(focus) else Modifier,
                    contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 16.dp, bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                ) {
                    itemsIndexed(items, key = { _, it -> itemKey(it) }) { i, it -> item(i, it) }
                    if (seeAll != null) item(key = "ver-todos") { seeAll() }
                }
            }
        }
    }
}

// ---------- Botões do hero / detalhes ----------

enum class HeroStyle { PRIMARY, GLASS, CIRCLE }

@Composable
fun HeroButton(
    onClick: () -> Unit,
    style: HeroStyle,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val shape = if (style == HeroStyle.CIRCLE) CircleShape else RoundedCornerShape(8.dp)
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = modifier.height(44.dp).then(if (style == HeroStyle.CIRCLE) Modifier.width(44.dp) else Modifier)
            .onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (style == HeroStyle.PRIMARY) Color.Transparent else Color(0x14FFFFFF),
            contentColor = Color.White,
            focusedContainerColor = if (style == HeroStyle.PRIMARY) Color.Transparent else S.GlassFocus,
            focusedContentColor = if (style == HeroStyle.PRIMARY) Color.White else Color(0xFF0A0C10),
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (style == HeroStyle.PRIMARY) Border.None else Border(BorderStroke(1.5.dp, Color(0x99FFFFFF)), shape = shape),
            focusedBorder = Border(BorderStroke(2.dp, Color.White), shape = shape),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(elevationColor = S.Accent.copy(alpha = 0.5f), elevation = 12.dp)),
    ) {
        Row(
            Modifier
                .then(if (style == HeroStyle.CIRCLE) Modifier.fillMaxSize() else Modifier.fillMaxHeight())
                .then(
                    if (style == HeroStyle.PRIMARY) Modifier.background(Brush.horizontalGradient(listOf(S.Accent, S.AccentDeep)))
                    else Modifier,
                )
                .padding(horizontal = if (style == HeroStyle.CIRCLE) 0.dp else 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.tv.material3.LocalTextStyle provides TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold),
            ) { content() }
        }
    }
}

// Chip de categoria rolável: ícone, nome e contagem.
@Composable
fun CategoryChip(
    label: String,
    count: String?,
    selected: Boolean,
    modifier: Modifier = Modifier,
    icon: String? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Surface(
        onClick = onClick,
        modifier = modifier.height(38.dp),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) S.Accent else Color(0x14FFFFFF),
            contentColor = if (selected) Color(0xFF0A0C10) else S.Dim,
            focusedContainerColor = S.GlassFocus,
            focusedContentColor = Color(0xFF0A0C10),
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, if (selected) S.Accent else Color(0x1AFFFFFF)), shape = shape),
            focusedBorder = Border(BorderStroke(2.dp, Color.White), shape = shape),
        ),
    ) {
        Row(Modifier.fillMaxHeight().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            icon?.let {
                Text(it, style = TextStyle(fontSize = 14.sp))
                Spacer(Modifier.width(7.dp))
            }
            Text(label, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
            count?.let {
                Spacer(Modifier.width(7.dp))
                Text(it, style = TextStyle(fontSize = 11.sp, color = androidx.tv.material3.LocalContentColor.current.copy(alpha = 0.65f)), maxLines = 1)
            }
        }
    }
}

// Ícone do chip pela palavra-chave da categoria.
fun categoryIcon(name: String): String {
    val n = normalize(name)
    return when {
        "lanc" in n || "novo" in n || "estreia" in n -> "🔥"
        "acao" in n || "action" in n || "aventura" in n -> "💥"
        "comedia" in n || "comedy" in n -> "😂"
        "terror" in n || "horror" in n -> "👻"
        "suspense" in n || "thriller" in n || "crime" in n || "policial" in n -> "🔍"
        "romance" in n || "romant" in n -> "❤️"
        "drama" in n -> "🎭"
        "infantil" in n || "kids" in n || "anima" in n || "desenho" in n || "famil" in n -> "🧸"
        "ficcao" in n || "scifi" in n || "fantasia" in n -> "🚀"
        "document" in n -> "🎥"
        "anime" in n -> "🍥"
        "nacional" in n || "brasil" in n -> "🇧🇷"
        "4k" in n || "uhd" in n -> "✨"
        "legend" in n -> "💬"
        "religi" in n || "gospel" in n -> "🙏"
        "show" in n || "music" in n || "musica" in n -> "🎵"
        "esport" in n || "futebol" in n || "sport" in n -> "⚽"
        "guerra" in n || "war" in n -> "🎖️"
        "faroeste" in n || "western" in n -> "🤠"
        "novela" in n || "dorama" in n || "kdrama" in n -> "📺"
        "netflix" in n || "prime" in n || "disney" in n || "hbo" in n || "max" in n || "apple" in n || "globo" in n || "star" in n || "paramount" in n -> "▶️"
        else -> "🎬"
    }
}

private val YEAR_TAIL = Regex("(\\s*[-–]\\s*(19|20)\\d\\d)?\\s*\\((19|20)\\d\\d\\)\\s*$|\\s*[-–]\\s*(19|20)\\d\\d\\s*$")

// "Duna - 2021 (2021)" -> "Duna": o ano já aparece no meta.
fun displayTitle(name: String): String = YEAR_TAIL.replace(name, "").trim().ifEmpty { name }

// "Filmes | Lançamentos 2025" -> "Lançamentos 2025"
fun shortCategory(name: String) = if ('|' in name) name.substringAfter('|').trim() else name

// ---------- Perfil ----------

@Composable
fun ProfileAvatar(profile: Profile, size: Dp, modifier: Modifier = Modifier) {
    val colors = PROFILE_COLORS[profile.color.mod(PROFILE_COLORS.size)]
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.22f))
            .background(Brush.linearGradient(colors)),
        contentAlignment = Alignment.Center,
    ) {
        Text(profile.emoji, style = TextStyle(fontSize = (size.value * 0.48f).sp))
    }
}

// ---------- Logo ----------

@Composable
// Logo oficial (wordmark "telvo" em PNG). textSize fica só por compatibilidade com as chamadas antigas.
@Suppress("UNUSED_PARAMETER")
fun TelvoLogo(modifier: Modifier = Modifier, size: Dp = 26.dp, textSize: Int = 20) {
    androidx.compose.foundation.Image(
        painter = painterResource(R.drawable.telvo_wordmark),
        contentDescription = "Telvo",
        modifier = modifier.height(size * 1.25f),
        contentScale = androidx.compose.ui.layout.ContentScale.FillHeight,
    )
}

@Composable
fun EmptyState(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier.padding(48.dp)) {
        Text(title, style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = S.Text))
        subtitle?.let { Text(it, style = TextStyle(fontSize = 13.sp, color = S.Dim)) }
    }
}

// Selo "TOP 10" quadrado ao lado do texto "Top 3 em séries da semana".
@Composable
fun TopBadge(rank: Int, isSeries: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier
                .background(S.LiveRed, RoundedCornerShape(3.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("TOP", style = TextStyle(fontSize = 7.sp, fontWeight = FontWeight.Black, color = Color.White, lineHeight = 8.sp))
            Text("10", style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Black, color = Color.White, lineHeight = 12.sp))
        }
        Spacer(Modifier.width(8.dp))
        Text(
            "Top $rank em ${if (isSeries) "séries" else "filmes"} da semana",
            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = S.Text),
        )
    }
}

// Selo pequeno em caixa alta na cor de destaque: "SÉRIE", "FILME", "AO VIVO"…
@Composable
fun Kicker(text: String, color: Color = S.Accent) {
    Text(text.uppercase(), style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp, color = color))
}

@Composable
fun KindBadge(isSeries: Boolean) = Kicker(if (isSeries) "Série" else "Filme")


// ---------- Rolagem com o D-pad ----------

/**
 * Como a lista rola quando o foco anda: se o item já está todo visível, não mexe; senão,
 * encosta a borda dele em [edge] (abaixo do menu na vertical, na margem na horizontal).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private class EdgeSpec(private val edgePx: Float, private val tailPx: Float) : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val fullyVisible = offset >= edgePx * 0.5f && offset + size <= containerSize - tailPx
        return if (fullyVisible) 0f else offset - edgePx
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun TvListSpec(edge: Dp = 96.dp, tail: Dp = 56.dp, content: @Composable () -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val px = with(density) { edge.toPx() }
    val tailPx = with(density) { tail.toPx() }
    val spec = remember(px, tailPx) { EdgeSpec(px, tailPx) }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides spec, content = content)
}

@Composable
fun TvRowSpec(content: @Composable () -> Unit) = TvListSpec(48.dp, 24.dp, content)
