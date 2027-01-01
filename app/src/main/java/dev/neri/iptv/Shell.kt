package dev.neri.iptv

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay

// ---------- Casca: menu do topo + aba ativa ----------

@Composable
fun MainShell(vm: MainViewModel, holder: SaveableStateHolder) {
    val first = remember { FocusRequester() }
    val menuActive = remember { FocusRequester() }
    // Primeira fileira do Início enquanto o hero ainda não carregou.
    val firstRow = remember { FocusRequester() }
    var hasFocus by remember { mutableStateOf(false) }

    // Foco inicial e plano B: se nenhum card pegou o foco pendente, vai para o primeiro
    // elemento da aba (botão do hero) e, sem ele, para o item ativo do menu.
    LaunchedEffect(vm.pendingFocus, vm.tab) {
        val pending = vm.pendingFocus
        delay(if (pending == null) 30 else 900)
        if (pending != null && vm.pendingFocus == pending) vm.pendingFocus = null
        repeat(30) { attempt ->
            if (hasFocus) return@LaunchedEffect
            runCatching { if (attempt < 20) first.requestFocus() else menuActive.requestFocus() }
            withFrameNanos { }
            withFrameNanos { }
            delay(40)
        }
    }

    Box(Modifier.fillMaxSize().background(S.Bg).onFocusChanged { hasFocus = it.hasFocus }) {
        LaunchedEffect(vm.tab) { vm.menuHidden = false }
        holder.SaveableStateProvider("tab:${vm.tab.name}") { TvListSpec {
            when (vm.tab) {
                Tab.HOME -> HomeTab(vm, first, firstRow)
                Tab.LIVE -> LiveTab(vm, first)
                Tab.MOVIES -> VodTab(vm, isSeries = false, first)
                Tab.SERIES -> VodTab(vm, isSeries = true, first)
                Tab.MYLIST -> MyListTab(vm, first)
                Tab.SEARCH -> SearchTab(vm, first)
            }
        } }
        TopMenu(vm, menuActive, Modifier.align(Alignment.TopCenter)) {
            first.requestFocus(FocusDirection.Down) || firstRow.requestFocus(FocusDirection.Down)
        }
    }
}

@Composable
private fun TopMenu(vm: MainViewModel, menuActive: FocusRequester, modifier: Modifier, enterContent: () -> Boolean) {
    // Some quando a aba rola para baixo; volta no topo ou se o foco subir até ele.
    var menuFocus by remember { mutableStateOf(false) }
    val alpha by androidx.compose.animation.core.animateFloatAsState(if (vm.menuHidden && !menuFocus) 0f else 1f, label = "menu")
    Row(
        modifier
            .onFocusChanged { menuFocus = it.hasFocus }
            // O conteúdo começa atrás do menu (mesmo topo), então a busca de foco do Compose não o
            // considera "abaixo" e o ↓ ficava preso aqui. Por isso o ↓ leva o foco direto para a aba.
            .onPreviewKeyEvent { it.key == Key.DirectionDown && it.type == KeyEventType.KeyDown && enterContent() }
            .alpha(alpha)
            .fillMaxWidth()
            .height(68.dp)
            .background(Brush.verticalGradient(listOf(S.Bg.copy(alpha = 0.92f), S.Bg.copy(alpha = 0.55f), Color.Transparent)))
            .padding(horizontal = 40.dp)
            // ↑ vindo do conteúdo entra na aba aberta; ← e → no fim de uma fileira não pulam para o menu.
            .focusProperties {
                onEnter = {
                    when (requestedFocusDirection) {
                        FocusDirection.Up -> menuActive.requestFocus()
                        FocusDirection.Left, FocusDirection.Right -> cancelFocusChange()
                        else -> Unit
                    }
                }
            }
            .focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TelvoLogo()
        Spacer(Modifier.width(26.dp))
        listOf(Tab.HOME, Tab.LIVE, Tab.MOVIES, Tab.SERIES, Tab.MYLIST).forEach { t ->
            MenuItem(vm, t, if (t == vm.tab) Modifier.focusRequester(menuActive) else Modifier)
        }
        Spacer(Modifier.weight(1f))
        StatusLine(vm, Modifier.widthIn(max = 220.dp).padding(end = 12.dp))
        MenuIcon(vm, active = vm.tab == Tab.SEARCH, modifier = (if (vm.tab == Tab.SEARCH) Modifier.focusRequester(menuActive) else Modifier).restorable(vm, "menu:SEARCH")) {
            Icon(Icons.Filled.Search, contentDescription = "Busca", modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(10.dp))
        Surface(
            onClick = vm::openProfiles,
            modifier = Modifier.size(36.dp).restorable(vm, "menu:profile"),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(9.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.15f),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent),
            border = ClickableSurfaceDefaults.border(
                focusedBorder = Border(androidx.compose.foundation.BorderStroke(2.dp, Color.White), shape = RoundedCornerShape(9.dp)),
            ),
        ) {
            ProfileAvatar(vm.profile, 36.dp)
        }
    }
}

@Composable
private fun MenuItem(vm: MainViewModel, tab: Tab, modifier: Modifier) {
    val active = vm.tab == tab
    val shape = RoundedCornerShape(50)
    Surface(
        onClick = { vm.selectTab(tab) },
        modifier = modifier.padding(horizontal = 2.dp).restorable(vm, "menu:${tab.name}"),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = if (active) S.Text else S.Dim,
            focusedContainerColor = S.GlassFocus,
            focusedContentColor = Color(0xFF0A0C10),
        ),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(tab.label, style = TextStyle(fontSize = 14.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium))
            Spacer(Modifier.height(3.dp))
            Box(Modifier.size(width = 18.dp, height = 3.dp).background(if (active) S.Accent else Color.Transparent, RoundedCornerShape(2.dp)))
        }
    }
}

@Composable
private fun MenuIcon(vm: MainViewModel, active: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
    Surface(
        onClick = { vm.selectTab(Tab.SEARCH) },
        modifier = modifier.size(36.dp),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (active) S.Accent.copy(alpha = 0.25f) else Color.Transparent,
            contentColor = if (active) S.Accent else S.Dim,
            focusedContainerColor = S.GlassFocus,
            focusedContentColor = Color(0xFF0A0C10),
        ),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
    }
}

// ---------- Hero: ajudas ----------

fun weeklyRank(vm: MainViewModel, item: VodItem): Int? {
    val r = if (item.isSeries) vm.topSeries else vm.topMovies
    if (!r.weekly) return null
    val i = r.items.indexOfFirst { it.key == item.key }
    return if (i >= 0) i + 1 else null
}

// "Nota 7.8 · 2024 · 1h 52min" (séries: "· 3 temporadas").
@Composable
fun MetaLine(vm: MainViewModel, item: VodItem, size: Int = 14) =
    MetaRow(vm.detailsFor(item)?.rating ?: item.rating, metaParts(vm, item), size)

@Composable
fun Backdrop(vm: MainViewModel, item: VodItem, modifier: Modifier = Modifier) {
    val d = vm.detailsFor(item)
    HeroArt(d?.backdrop ?: item.backdrop, item.poster, null, modifier)
}

// Assistir direto: filme toca; série Xtream continua/começa (ou abre os detalhes se os episódios ainda não vieram).
fun playItem(vm: MainViewModel, item: VodItem) {
    when {
        item.url != null -> vm.playMovie(item)
        vm.seriesInfos[item.id] != null -> vm.playSeries(item)
        else -> vm.openDetails(item)
    }
}

// ---------- Início ----------

// Descarta do carrossel quem já carregou os detalhes e não tem imagem boa (sem backdrop nem pôster).
fun goodHero(vm: MainViewModel, items: List<VodItem>): List<VodItem> {
    val good = items.filter { item ->
        val d = vm.detailsFor(item)
        (d?.backdrop ?: item.backdrop) != null || d == null
    }
    return good.ifEmpty { items }
}

private fun homeHero(vm: MainViewModel): List<VodItem> {
    val m = vm.topMovies.items.take(3).ifEmpty { vm.recentMovies.take(3) }.ifEmpty { vm.movies.filter { it.poster != null }.take(3) }
    val s = vm.topSeries.items.take(3).ifEmpty { vm.hotSeries.take(3) }.ifEmpty { vm.seriesList.filter { it.poster != null }.take(3) }
    val out = ArrayList<VodItem>()
    for (i in 0 until maxOf(m.size, s.size)) {
        m.getOrNull(i)?.let(out::add)
        s.getOrNull(i)?.let(out::add)
    }
    return out
}

@Composable
private fun HomeTab(vm: MainViewModel, first: FocusRequester, firstRow: FocusRequester) {
    val heroItems = goodHero(vm, vm.heroHome.ifEmpty { remember(vm.movies, vm.seriesList) { homeHero(vm) } })
    val numbers = remember(vm.channels) { vm.channels.withIndex().associate { it.value.url to it.index + 1 } }
    val liveNow = remember(vm.channels, vm.favorites) { vm.liveNow() }
    val movieRows = remember(vm.movies, vm.movieCategories) { categoryRows(vm.movieCategories, vm.movies, Int.MAX_VALUE) }
    val seriesRows = remember(vm.seriesList, vm.seriesCategories) { categoryRows(vm.seriesCategories, vm.seriesList, Int.MAX_VALUE) }
    val state = rememberTabState(vm)
    LazyColumn(state = state, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        if (heroItems.isNotEmpty()) {
            item(key = "hero") { Hero(vm, heroItems.map { vodHero(vm, it) }, "home", first, listState = state) }
        } else {
            item(key = "pad") { Spacer(Modifier.height(72.dp)) }
        }
        if (movieRows.isNotEmpty() || seriesRows.isNotEmpty()) {
            item(key = "chips") {
                val chips = movieRows.take(10).map { (c, items) ->
                    ChipItem("m:${c.id}", shortCategory(c.name), "${items.size}", categoryIcon(c.name)) { vm.openCategoryView(Kind.MOVIE, c.id, c.name) }
                } + seriesRows.take(6).map { (c, items) ->
                    ChipItem("s:${c.id}", shortCategory(c.name), "${items.size}", categoryIcon(c.name)) { vm.openCategoryView(Kind.SERIES, c.id, c.name) }
                }
                ChipsBar(vm, "home", highlights = true, onAll = { vm.openPicker(listOf(Kind.MOVIE, Kind.SERIES)) }, onHighlights = {}, chips = chips)
            }
        }
        // Sem hero, o ↓ do menu entra na primeira destas fileiras que tiver itens.
        val rowFocus = listOf("jogos" to vm.matches, "recentes" to vm.recents, "aovivo" to liveNow)
            .firstOrNull { heroItems.isEmpty() && it.second.isNotEmpty() }?.first
        fun focusFor(key: String) = firstRow.takeIf { rowFocus == key }
        contentRow("jogos", "Jogos de hoje", vm.matches, focus = focusFor("jogos"), itemKey = { "${it.channel.url}|${it.start}" }) { _, m ->
            MatchCard(vm, m, "home:match:${m.channel.url}|${m.start}")
        }
        contentRow("recentes", "Continuar assistindo", vm.recents.take(20), focus = focusFor("recentes"), itemKey = { it.item.url }) { _, p ->
            RecentCard(vm, p, "home:recent:${p.item.url}")
        }
        contentRow("aovivo", "Ao vivo agora", liveNow, focus = focusFor("aovivo"), itemKey = { it.url }) { _, c ->
            ChannelCard(vm, c, numbers[c.url] ?: 0, "home:live:${c.url}") { vm.watchChannel(c) }
        }
        rankedRow(vm, "top-m", vm.topMovies, isSeries = false, prefix = "home")
        rankedRow(vm, "top-s", vm.topSeries, isSeries = true, prefix = "home")
        contentRow("recent-m", "Adicionados recentemente", vm.recentMovies, itemKey = { it.key }) { _, it ->
            PosterCard(vm, it, "home:recentm:${it.key}")
        }
        contentRow("hot-s", "Séries em alta", vm.hotSeries.takeIf { vm.seriesList.any { s -> s.added > 0 } }.orEmpty(), itemKey = { it.key }) { _, it ->
            PosterCard(vm, it, "home:hot:${it.key}")
        }
        (movieRows.take(4) + seriesRows.take(2)).forEach { (cat, items) ->
            val isSeries = items.first().isSeries
            val kind = if (isSeries) Kind.SERIES else Kind.MOVIE
            contentRow(
                "cat:$isSeries:${cat.id}", shortCategory(cat.name), items.take(20), trailing = "${items.size}",
                seeAll = { SeeAllCard(vm, "home:all:${cat.id}") { vm.openCategoryView(kind, cat.id, cat.name) } },
                itemKey = { it.key },
            ) { _, it -> PosterCard(vm, it, "home:cat:${cat.id}:${it.key}") }
        }
        if (vm.profile.kids && !vm.vodLoading && !vm.loading && vm.channels.isEmpty() && vm.movies.isEmpty() && vm.seriesList.isEmpty()) {
            item(key = "kids") { EmptyState("Nenhum conteúdo infantil nesta lista", "O perfil infantil mostra só categorias como Infantil, Kids, Desenhos e Animação.") }
        } else if (vm.vodLoading) {
            item(key = "loading") { EmptyState("Carregando filmes e séries…") }
        } else if (vm.channels.isEmpty() && vm.movies.isEmpty() && vm.seriesList.isEmpty()) {
            item(key = "empty") { EmptyState(if (vm.loading) "Carregando a lista…" else "Nada por aqui ainda.", vm.progress) }
        }
    }
}

fun categoryRows(categories: List<Category>, all: List<VodItem>, limit: Int): List<Pair<Category, List<VodItem>>> {
    val byCategory = all.groupBy { it.categoryId }
    return categories.mapNotNull { c -> byCategory[c.id]?.takeIf { it.isNotEmpty() }?.let { c to it } }.take(limit)
}

fun LazyListScope.rankedRow(vm: MainViewModel, key: String, ranking: Ranking, isSeries: Boolean, prefix: String) {
    val noun = if (isSeries) "séries" else "filmes"
    contentRow(
        "$prefix:$key",
        if (ranking.weekly) "Top 10 $noun da semana" else "Top 10 $noun",
        ranking.items,
        trailing = ranking.source,
        spacing = 6.dp,
        itemKey = { it.key },
    ) { i, it -> RankedPoster(vm, it, i + 1, "$prefix:$key:${it.key}") }
}

// ---------- Filmes / Séries ----------

private const val ROW_LIMIT = 30

@Composable
private fun VodTab(vm: MainViewModel, isSeries: Boolean, first: FocusRequester) {
    val all = if (isSeries) vm.seriesList else vm.movies
    val categories = vm.categoriesFor(isSeries)
    val ranking = if (isSeries) vm.topSeries else vm.topMovies
    val second = if (isSeries) vm.hotSeries else vm.recentMovies
    val prefix = if (isSeries) "series" else "movies"
    val kind = if (isSeries) Kind.SERIES else Kind.MOVIE
    val heroItems = goodHero(vm, (if (isSeries) vm.heroSeries else vm.heroMovies).ifEmpty { all.filter { it.poster != null }.take(5) })
    val rows = remember(all, categories) { categoryRows(categories, all, Int.MAX_VALUE) }
    val selected = if (isSeries) vm.seriesCategory else vm.movieCategory
    fun select(id: String?) = if (isSeries) vm.seriesCategory = id else vm.movieCategory = id
    val grid = remember(selected, all) { selected?.let { id -> all.filter { it.categoryId == id } }.orEmpty() }

    if (all.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(top = 72.dp)) {
            EmptyState(
                when {
                    vm.vodLoading || vm.loading -> "Carregando ${if (isSeries) "séries" else "filmes"}…"
                    vm.profile.kids -> "Nenhum conteúdo infantil nesta lista"
                    else -> "Nada por aqui."
                },
                if (vm.vodLoading) "Na primeira vez pode levar alguns segundos." else "Esta lista não tem ${if (isSeries) "séries" else "filmes"}.",
            )
        }
        return
    }
    val state = rememberTabState(vm)
    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = 48.dp)) {
        item(key = "hero") { Hero(vm, heroItems.map { vodHero(vm, it) }, prefix, first, listState = state) }
        item(key = "chips") {
            ChipsBar(
                vm, prefix,
                highlights = selected == null,
                onAll = { vm.openPicker(listOf(kind)) },
                onHighlights = { select(null) },
                chips = rows.map { (c, items) ->
                    ChipItem(c.id, shortCategory(c.name), "${items.size}", categoryIcon(c.name), selected == c.id) { select(c.id) }
                },
            )
        }
        if (selected != null) {
            val name = categories.firstOrNull { it.id == selected }?.name.orEmpty()
            item(key = "grid-title") { RowTitle(shortCategory(name), "${grid.size} títulos · Voltar mostra os destaques") }
            posterGrid(vm, grid, "$prefix:grid:$selected")
        } else {
            rankedRow(vm, "top", ranking, isSeries, prefix)
            contentRow(
                "second",
                if (isSeries) "Séries em alta" else "Adicionados recentemente",
                second.takeIf { all.any { it.added > 0 } }.orEmpty(),
                itemKey = { it.key },
            ) { _, it -> PosterCard(vm, it, "$prefix:second:${it.key}") }
            rows.forEach { (c, items) ->
                contentRow(
                    "row:${c.id}", shortCategory(c.name), items.take(ROW_LIMIT), trailing = "${items.size}",
                    seeAll = { SeeAllCard(vm, "$prefix:all:${c.id}") { vm.openCategoryView(kind, c.id, c.name) } },
                    itemKey = { it.key },
                ) { _, it -> PosterCard(vm, it, "$prefix:row:${c.id}:${it.key}") }
            }
        }
    }
}

// Grade de pôsteres dentro de uma LazyColumn (6 por linha).
fun LazyListScope.posterGrid(vm: MainViewModel, items: List<VodItem>, prefix: String, columns: Int = 6) {
    val chunks = items.chunked(columns)
    items(chunks.size, key = { "$prefix:$it" }) { r ->
        Row(
            Modifier.padding(start = 48.dp, end = 48.dp, top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            chunks[r].forEach { PosterCard(vm, it, "$prefix:${it.key}") }
        }
    }
}

// ---------- Minha lista ----------

@Composable
private fun MyListTab(vm: MainViewModel, first: FocusRequester) {
    val items = vm.myList
    if (items.isEmpty()) {
        // Tela vazia: avatar do perfil, recado e atalhos para explorar.
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ProfileAvatar(vm.profile, 84.dp)
                Spacer(Modifier.height(18.dp))
                Text("Sua lista está vazia", style = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Black, color = S.Text))
                Spacer(Modifier.height(6.dp))
                Text("Use o + nos filmes e séries para guardar aqui o que você quer ver depois.", style = TextStyle(fontSize = 14.sp, color = S.Dim))
                Spacer(Modifier.height(22.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    HeroButton(onClick = { vm.selectTab(Tab.MOVIES) }, style = HeroStyle.PRIMARY, modifier = Modifier.focusRequester(first).restorable(vm, "mylist:movies")) {
                        Text("Explorar filmes")
                    }
                    HeroButton(onClick = { vm.selectTab(Tab.SERIES) }, style = HeroStyle.GLASS, modifier = Modifier.restorable(vm, "mylist:series")) {
                        Text("Explorar séries")
                    }
                }
            }
        }
        return
    }
    val state = rememberTabState(vm)
    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = 48.dp)) {
        item(key = "hero") { Hero(vm, items.take(5).map { vodHero(vm, it) }, "mylist", first, listState = state) }
        item(key = "title") {
            RowTitle("Minha lista de ${vm.profile.name}", "${items.size} ${if (items.size == 1) "título" else "títulos"}")
        }
        posterGrid(vm, items, "mylist")
    }
}

// ---------- Busca ----------

@Composable
private fun SearchTab(vm: MainViewModel, first: FocusRequester) {
    var results by remember { mutableStateOf(MainViewModel.SearchResults(emptyList(), emptyList(), emptyList())) }
    LaunchedEffect(vm.searchQuery, vm.movies, vm.seriesList, vm.channels) {
        delay(250)
        results = vm.search(vm.searchQuery)
    }
    val numbers = remember(vm.channels) { vm.channels.withIndex().associate { it.value.url to it.index + 1 } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 76.dp, bottom = 48.dp)) {
        item(key = "field") {
            Column(Modifier.padding(horizontal = 48.dp, vertical = 8.dp)) {
                Text("Busca", style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Black, color = S.Text))
                Spacer(Modifier.height(10.dp))
                TvTextField(
                    vm.searchQuery, { vm.searchQuery = it },
                    placeholder = "Buscar canais, filmes e séries",
                    imeAction = ImeAction.Search,
                    modifier = Modifier.width(560.dp).focusRequester(first),
                )
            }
        }
        contentRow("canais", "Canais", results.channels, trailing = "${results.channels.size}", itemKey = { it.url }) { _, c ->
            ChannelCard(vm, c, numbers[c.url] ?: 0, "search:ch:${c.url}") { vm.watchChannel(c) }
        }
        contentRow("filmes", "Filmes", results.movies, trailing = "${results.movies.size}", itemKey = { it.key }) { _, it ->
            PosterCard(vm, it, "search:m:${it.key}")
        }
        contentRow("series", "Séries", results.series, trailing = "${results.series.size}", itemKey = { it.key }) { _, it ->
            PosterCard(vm, it, "search:s:${it.key}")
        }
        if (normalize(vm.searchQuery).length >= 2 && results.channels.isEmpty() && results.movies.isEmpty() && results.series.isEmpty()) {
            item(key = "none") { EmptyState("Nada encontrado", "Tente outro nome.") }
        }
    }
}

// Estado da lista da aba: avisa o menu do topo para sumir quando a aba rola.
@Composable
fun rememberTabState(vm: MainViewModel): androidx.compose.foundation.lazy.LazyListState {
    val state = rememberLazyListState()
    LaunchedEffect(state) {
        androidx.compose.runtime.snapshotFlow { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 8 }
            .collect { vm.menuHidden = it }
    }
    return state
}
