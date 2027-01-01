package dev.neri.iptv

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.UUID

// Abas do menu do topo.
enum class Tab(val label: String) {
    HOME("Início"),
    LIVE("Ao vivo"),
    MOVIES("Filmes"),
    SERIES("Séries"),
    MYLIST("Minha lista"),
    SEARCH("Busca"),
}

// Filtro da lista de canais: Todos, Favoritos ou um grupo.
sealed interface LiveFilter {
    data object All : LiveFilter
    data object Favorites : LiveFilter
    data class Group(val name: String) : LiveFilter
}

sealed interface Screen {
    data object Profiles : Screen     // Quem está assistindo?
    data object Main : Screen         // menu do topo + abas
    data object Settings : Screen     // listas
    data class Form(val editing: Playlist?) : Screen
}

data class PlaylistForm(
    val name: String,
    val url: String,
    val epgUrl: String,
    val userAgent: String,
    val autoUpdate: Boolean,
)

// Tela "Ver todos" de uma categoria (filmes, séries ou grupo de canais).
data class CategoryView(val kind: Kind, val id: String, val name: String)

enum class SortMode(val label: String) { RECENT("Recentes"), RATING("Nota"), NAME("A–Z") }

// Top 10 de filmes ou séries; weekly = "da semana" (categoria da lista ou TMDB); source aparece ao lado do título.
data class Ranking(val items: List<VodItem>, val weekly: Boolean, val source: String? = null)

// Categoria de ranking que o próprio fornecedor mantém ("TOP 20 SEMANAL", "Em alta"…).
private val TOP_CATEGORY = Regex("top\\s*\\d+|semanal|em alta|mais vistos|trending", RegexOption.IGNORE_CASE)

val PROFILE_EMOJIS = listOf("😎", "🧸", "🦊", "🐼", "🦁", "🐸", "🐙", "🚀", "⚽", "🎮", "🌸", "👑")

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    private val tmdb = Tmdb(store.cacheDir)
    private var xtream: Xtream? = null
    private var byGroup: Map<String, List<Channel>> = emptyMap()
    private var m3uEpgUrl: String? = null
    private var playingList: List<Channel> = emptyList()
    private var loadJob: Job? = null
    private var epgJob: Job? = null
    private var shortEpgJob: Job? = null
    private var vodJob: Job? = null
    private var sportsJob: Job? = null
    private val detailsLoading = HashSet<String>()
    private var normMovies: List<String> = emptyList()
    private var normSeries: List<String> = emptyList()
    private var normChannels: List<String> = emptyList()

    // Dados completos da lista; o que aparece passa pelo filtro do perfil (infantil).
    private var rawLive: List<Channel> = emptyList()
    private var rawMovieCats: List<Category> = emptyList()
    private var rawMovies: List<VodItem> = emptyList()
    private var rawSeriesCats: List<Category> = emptyList()
    private var rawSeries: List<VodItem> = emptyList()

    var playlists by mutableStateOf(store.playlists())
        private set
    var screen by mutableStateOf<Screen>(Screen.Main)
        private set
    var current by mutableStateOf<Playlist?>(null)
        private set
    var channels by mutableStateOf<List<Channel>>(emptyList())
        private set
    var groups by mutableStateOf<List<String>>(emptyList())
        private set
    var epg by mutableStateOf(Epg.EMPTY)
        private set
    var shortEpg by mutableStateOf<Map<String, List<Programme>>>(emptyMap())
        private set
    var epgLoading by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    var progress by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf<String?>(null)
        private set

    // Perfis
    var profiles by mutableStateOf(store.profiles())
        private set
    var profile by mutableStateOf(profiles.first())
        private set
    var favorites by mutableStateOf<Set<String>>(emptySet())
        private set
    var myList by mutableStateOf<List<VodItem>>(emptyList())
        private set

    // Navegação
    var tab by mutableStateOf(Tab.HOME)
        private set
    var detailStack by mutableStateOf<List<VodItem>>(emptyList())
        private set
    val details get() = detailStack.lastOrNull()
    var categoryView by mutableStateOf<CategoryView?>(null)
        private set
    var sortMode by mutableStateOf(SortMode.RECENT)
    // "Todas as categorias ▾": lista de categorias dos tipos pedidos.
    var picker by mutableStateOf<List<Kind>?>(null)
        private set
    // Menu do topo escondido enquanto a aba está rolada para baixo.
    var menuHidden by mutableStateOf(false)

    // Foco: cada card avisa quando ganha foco; ao voltar de uma tela, o foco volta para ele.
    var lastFocusKey: String? = null
    var pendingFocus by mutableStateOf<String?>(null)
    private val focusStack = ArrayList<String?>()

    // Ao vivo
    var filter by mutableStateOf<LiveFilter>(LiveFilter.All)
    var query by mutableStateOf("")
    var playing by mutableStateOf<Channel?>(null)
        private set
    var playingNumber by mutableStateOf(0)
        private set
    var fullscreen by mutableStateOf(false)
        private set
    var now by mutableStateOf(System.currentTimeMillis())
        private set
    var matches by mutableStateOf<List<Match>>(emptyList())
        private set

    // Filmes e séries
    var movieCategories by mutableStateOf<List<Category>>(emptyList())
        private set
    var movies by mutableStateOf<List<VodItem>>(emptyList())
        private set
    var seriesCategories by mutableStateOf<List<Category>>(emptyList())
        private set
    var seriesList by mutableStateOf<List<VodItem>>(emptyList())
        private set
    var vodLoading by mutableStateOf(false)
        private set
    var movieCategory by mutableStateOf<String?>(null)
    var seriesCategory by mutableStateOf<String?>(null)
    val vodDetails = mutableStateMapOf<String, VodDetails>()
    val seriesInfos = mutableStateMapOf<String, SeriesInfo>()
    var season by mutableStateOf(1)
    var vodPlayback by mutableStateOf<VodPlayback?>(null)
        private set
    var recents by mutableStateOf<List<WatchProgress>>(emptyList())
        private set
    var resumePrompt by mutableStateOf<ResumePrompt?>(null)
        private set

    // Fileiras do Início
    var topMovies by mutableStateOf(Ranking(emptyList(), false))
        private set
    var topSeries by mutableStateOf(Ranking(emptyList(), false))
        private set
    var recentMovies by mutableStateOf<List<VodItem>>(emptyList())
        private set
    var hotSeries by mutableStateOf<List<VodItem>>(emptyList())
        private set

    // Carrossel do topo: sugestões famosas sorteadas (estáveis enquanto o app está aberto).
    var heroHome by mutableStateOf<List<VodItem>>(emptyList())
        private set
    var heroMovies by mutableStateOf<List<VodItem>>(emptyList())
        private set
    var heroSeries by mutableStateOf<List<VodItem>>(emptyList())
        private set
    private val sessionSeed = System.currentTimeMillis()

    // Versão nova do app
    internal var updater = Updater(app)
    private var updateJob: Job? = null
    private var lastUpdateCheck = 0L
    var update by mutableStateOf<UpdateState?>(null)
        private set
    val appVersion get() = updater.installedName

    // Busca
    var searchQuery by mutableStateOf("")
    var tmdbKey by mutableStateOf(store.tmdbKey)
        private set

    val epgUrl get() = current?.epgUrl ?: m3uEpgUrl
    val hasEpg get() = epgUrl != null || xtream != null
    val isXtream get() = xtream != null

    // No Início (sem nada aberto), Voltar sai do app (comportamento padrão da TV).
    val canGoBack get() = when (screen) {
        Screen.Main -> resumePrompt != null || vodPlayback != null || fullscreen || detailStack.isNotEmpty() ||
            categoryView != null || picker != null || tab != Tab.HOME
        Screen.Settings, Screen.Profiles -> current != null
        is Screen.Form -> true
    }

    init {
        viewModelScope.launch {
            while (true) {
                delay(30_000)
                now = System.currentTimeMillis()
                rebuildMatches()
            }
        }
        profile = profiles.firstOrNull { it.id == store.lastProfileId } ?: profiles.first()
        favorites = store.favorites(profile.id)
        val last = store.lastPlaylistId?.let { id -> playlists.firstOrNull { it.id == id } }
        when {
            last == null -> screen = Screen.Settings
            else -> {
                // Sempre pergunta quem está assistindo (como na Netflix) enquanto a lista carrega.
                screen = Screen.Profiles
                open(last)
            }
        }
    }

    // ---------- Foco ----------

    private fun pushFocus() {
        focusStack += lastFocusKey
    }

    private fun popFocus() {
        pendingFocus = focusStack.removeLastOrNull() ?: lastFocusKey
    }

    // ---------- Perfis ----------

    fun chooseProfile(p: Profile) {
        if (p.id != profile.id) {
            profile = p
            store.lastProfileId = p.id
            loadProfileData()
            refreshView()
        }
        focusStack.clear()
        detailStack = emptyList()
        categoryView = null
        picker = null
        tab = Tab.HOME
        pendingFocus = null
        screen = if (current == null && playlists.isEmpty()) Screen.Settings else Screen.Main
    }

    fun openProfiles() {
        pushFocus()
        screen = Screen.Profiles
    }

    fun saveProfile(id: String?, name: String, emoji: String, color: Int, kids: Boolean) {
        val clean = name.trim().ifEmpty { "Perfil" }
        if (id == null && profiles.size >= MAX_PROFILES) return
        profiles = if (id == null) {
            profiles + Profile(UUID.randomUUID().toString(), clean, emoji, color, kids)
        } else {
            profiles.map { if (it.id == id) it.copy(name = clean, emoji = emoji, color = color, kids = kids) else it }
        }
        store.saveProfiles(profiles)
        val wasKids = profile.kids
        profiles.firstOrNull { it.id == profile.id }?.let { profile = it }
        if (wasKids != profile.kids) refreshView()
    }

    fun deleteProfile(p: Profile) {
        if (profiles.size <= 1) return
        profiles = profiles.filter { it.id != p.id }
        store.saveProfiles(profiles)
        store.deleteProfile(p.id)
        if (profile.id == p.id) {
            profile = profiles.first()
            store.lastProfileId = profile.id
            loadProfileData()
            refreshView()
        }
    }

    private fun loadProfileData() {
        favorites = store.favorites(profile.id)
        val id = current?.id
        recents = if (id != null) store.recents(profile.id, id) else emptyList()
        myList = if (id != null) store.myList(profile.id, id) else emptyList()
        rebuildMatches()
    }

    // ---------- Abas ----------

    fun selectTab(t: Tab) {
        if (t == tab) {
            if (t == Tab.MOVIES) movieCategory = null
            if (t == Tab.SERIES) seriesCategory = null
            return
        }
        tab = t
        pendingFocus = null
    }

    // ---------- Ao vivo ----------

    fun visibleChannels(): List<Channel> = when (val f = filter) {
        LiveFilter.All -> channels
        LiveFilter.Favorites -> channels.filter { it.url in favorites }
        is LiveFilter.Group -> byGroup[f.name].orEmpty()
    }

    // Lista do painel do player: com busca, procura em todos.
    fun panelChannels(): List<Channel> {
        val q = normalize(query)
        if (q.isNotEmpty()) return channels.filter { normalize(it.name).contains(q) }
        return visibleChannels()
    }

    fun groupSize(name: String) = byGroup[name]?.size ?: 0

    val favoritesCount get() = channels.count { it.url in favorites }

    val filterTitle get() = when (val f = filter) {
        LiveFilter.All -> "Todos os canais"
        LiveFilter.Favorites -> "Favoritos"
        is LiveFilter.Group -> f.name
    }

    // Fileira "Ao vivo agora": favoritos primeiro, depois os primeiros canais.
    fun liveNow(limit: Int = 20): List<Channel> {
        val favs = channels.filter { it.url in favorites }
        return (favs + channels.take(limit)).distinctBy { it.url }.take(limit)
    }

    fun programmes(channel: Channel) = epg.programmes(channel).ifEmpty { shortEpg[channel.url].orEmpty() }

    fun nowFor(channel: Channel) = programmes(channel).firstOrNull { now >= it.start && now < it.stop }

    fun nextFor(channel: Channel) = programmes(channel).firstOrNull { it.start >= now }

    // Abre o canal direto em tela cheia; o zapping segue a lista de onde ele veio.
    fun watchChannel(channel: Channel, list: List<Channel> = channels) {
        val source = if (list.any { it.url == channel.url }) list else channels
        val index = source.indexOfFirst { it.url == channel.url }.coerceAtLeast(0)
        pushFocus()
        setPlaying(source, index)
        fullscreen = true
    }

    // Escolha no painel do player em tela cheia.
    fun select(list: List<Channel>, index: Int) {
        if (list[index].url != playing?.url) setPlaying(list, index)
    }

    fun zap(delta: Int) {
        val index = playingList.indexOfFirst { it.url == playing?.url }
        if (index >= 0) setPlaying(playingList, index + delta)
    }

    fun toggleFavorite(channel: Channel) {
        favorites = if (channel.url in favorites) favorites - channel.url else favorites + channel.url
        store.saveFavorites(profile.id, favorites)
        rebuildMatches()
    }

    // ---------- Filmes e séries ----------

    fun categoryItems(isSeries: Boolean, categoryId: String) =
        (if (isSeries) seriesList else movies).filter { it.categoryId == categoryId }

    fun categoriesFor(isSeries: Boolean) = if (isSeries) seriesCategories else movieCategories

    fun counts(isSeries: Boolean): Map<String, Int> =
        (if (isSeries) seriesList else movies).groupingBy { it.categoryId }.eachCount()

    fun categoryName(item: VodItem) =
        categoriesFor(item.isSeries).firstOrNull { it.id == item.categoryId }?.name

    // Mesma categoria, sem o próprio título.
    fun similar(item: VodItem): List<VodItem> =
        (if (item.isSeries) seriesList else movies).asSequence()
            .filter { it.categoryId == item.categoryId && it.id != item.id }
            .take(24).toList()

    fun detailsFor(item: VodItem): VodDetails? = vodDetails[item.key] ?: seriesInfos[item.id]?.details?.takeIf { item.isSeries }

    // Busca sinopse/backdrop/duração (filme) ou temporadas (série) sob demanda, com cache em memória.
    fun ensureDetails(item: VodItem) {
        val xt = xtream ?: return
        if (item.isSeries && item.url == null) {
            if (seriesInfos.containsKey(item.id) || !detailsLoading.add(item.key)) return
            viewModelScope.launch {
                runCatching { xt.seriesInfo(item.id) }.onSuccess { seriesInfos[item.id] = it }
                detailsLoading.remove(item.key)
            }
        } else if (!item.isSeries) {
            if (vodDetails.containsKey(item.key) || !detailsLoading.add(item.key)) return
            viewModelScope.launch {
                runCatching { xt.vodInfo(item.id) }.onSuccess { vodDetails[item.key] = it }
                detailsLoading.remove(item.key)
            }
        }
    }

    fun openPicker(kinds: List<Kind>) {
        pushFocus()
        picker = kinds
        pendingFocus = "picker:first"
    }

    // Escolha no "Todas as categorias": abre o "Ver todos" no lugar da lista (Voltar volta ao chip).
    fun pickCategory(kind: Kind, id: String, name: String) {
        picker = null
        categoryView = CategoryView(kind, id, name)
        pendingFocus = "catview:first"
    }

    fun categoriesWithCount(kind: Kind): List<Triple<String, String, Int>> = when (kind) {
        Kind.LIVE -> groups.map { Triple(it, it, groupSize(it)) }
        else -> {
            val counts = counts(kind == Kind.SERIES)
            categoriesFor(kind == Kind.SERIES).mapNotNull { c -> counts[c.id]?.let { Triple(c.id, c.name, it) } }
        }
    }

    fun openCategoryView(kind: Kind, id: String, name: String) {
        pushFocus()
        categoryView = CategoryView(kind, id, name)
        pendingFocus = "catview:first"
    }

    // Itens da tela "Ver todos", na ordem escolhida em "Organizar".
    fun categoryViewItems(view: CategoryView, sort: SortMode): List<VodItem> {
        val base = categoryItems(view.kind == Kind.SERIES, view.id)
        return when (sort) {
            SortMode.RECENT -> if (base.any { it.added > 0 }) base.sortedByDescending { it.added } else base
            SortMode.RATING -> base.sortedByDescending { it.rating?.toDoubleOrNull() ?: -1.0 }
            SortMode.NAME -> base.sortedBy { normalize(it.name) }
        }
    }

    fun categoryChannels(view: CategoryView, sort: SortMode): List<Channel> {
        val base = byGroup[view.id].orEmpty()
        return if (sort == SortMode.NAME) base.sortedBy { normalize(it.name) } else base
    }

    fun channelGroups(): List<Pair<String, List<Channel>>> = groups.mapNotNull { g -> byGroup[g]?.takeIf { it.isNotEmpty() }?.let { g to it } }

    fun openDetails(item: VodItem) {
        pushFocus()
        detailStack = detailStack + item
        ensureDetails(item)
        if (item.isSeries && item.url == null) {
            val info = seriesInfos[item.id]
            season = info?.let { firstSeason(it) } ?: 1
        }
        pendingFocus = "details:play"
    }

    fun firstSeason(info: SeriesInfo) = info.seasons.firstOrNull { it > 0 } ?: info.seasons.firstOrNull() ?: 1

    fun progressFor(url: String?) = url?.let { u -> recents.firstOrNull { it.item.url == u } }

    // Último episódio visto desta série (o subtítulo do episódio é o nome da série).
    fun seriesProgress(series: VodItem) = recents.firstOrNull { it.item.subtitle == series.name }

    // Assistir do detalhe: começa direto (ou continua de onde parou).
    fun playMovie(item: VodItem, fromStart: Boolean = false) {
        val url = item.url ?: return
        val saved = progressFor(url)
        pushFocus()
        val subtitle = item.year ?: item.genre
        vodPlayback = VodPlayback(listOf(Playable(item.name, subtitle, url, item.poster)), 0, if (fromStart) 0 else saved?.position ?: 0)
    }

    fun playEpisode(series: VodItem, episodes: List<Episode>, index: Int, startMs: Long? = null) {
        val queue = episodes.map {
            Playable("T${it.season} E${it.number} · ${it.title.substringAfterLast(" - ")}", series.name, it.url, series.poster)
        }
        pushFocus()
        val start = startMs ?: progressFor(queue[index].url)?.position ?: 0
        vodPlayback = VodPlayback(queue, index, start)
    }

    // Continua a série do último episódio visto, ou começa do primeiro.
    fun playSeries(series: VodItem) {
        val info = seriesInfos[series.id] ?: return
        val last = seriesProgress(series)
        if (last != null) {
            for (s in info.seasons) {
                val eps = info.episodes[s].orEmpty()
                val i = eps.indexOfFirst { it.url == last.item.url }
                if (i >= 0) return playEpisode(series, eps, i, last.position)
            }
        }
        val eps = info.episodes[firstSeason(info)].orEmpty()
        if (eps.isNotEmpty()) playEpisode(series, eps, 0, 0)
    }

    fun inMyList(item: VodItem) = myList.any { it.key == item.key }

    fun toggleMyList(item: VodItem) {
        val id = current?.id ?: return
        myList = if (inMyList(item)) myList.filter { it.key != item.key } else listOf(item) + myList
        store.saveMyList(profile.id, id, myList)
    }

    // ---------- Continuar assistindo ----------

    fun openRecent(progress: WatchProgress) {
        pushFocus()
        startPlayback(listOf(progress.item), 0)
    }

    fun removeRecent(progress: WatchProgress) {
        updateRecents(recents.filter { it.item.url != progress.item.url })
    }

    fun resume(fromStart: Boolean) {
        val prompt = resumePrompt ?: return
        resumePrompt = null
        vodPlayback = VodPlayback(prompt.queue, prompt.index, if (fromStart) 0 else prompt.progress.position)
    }

    // Chamado pelo player a cada 15 s e ao sair. Abaixo de 15 s não vale guardar;
    // depois de 95% o filme conta como assistido e sai dos recentes.
    fun saveProgress(item: Playable, position: Long, duration: Long) {
        if (duration <= 0 || position < 15_000) return
        val rest = recents.filter { it.item.url != item.url }
        updateRecents(
            if (position >= duration * 0.95) rest
            else listOf(WatchProgress(item, position, duration, System.currentTimeMillis())) + rest,
        )
    }

    private fun startPlayback(queue: List<Playable>, index: Int) {
        val saved = recents.firstOrNull { it.item.url == queue[index].url }
        if (saved != null) resumePrompt = ResumePrompt(queue, index, saved) else vodPlayback = VodPlayback(queue, index)
    }

    private fun updateRecents(list: List<WatchProgress>) {
        val id = current?.id ?: return
        recents = list.take(50)
        store.saveRecents(profile.id, id, recents)
    }

    fun nextVod(delta: Int) {
        val p = vodPlayback ?: return
        val i = p.index + delta
        if (i in p.queue.indices) vodPlayback = p.copy(index = i, startMs = 0)
    }

    // ---------- Busca ----------

    data class SearchResults(val channels: List<Channel>, val movies: List<VodItem>, val series: List<VodItem>)

    suspend fun search(text: String): SearchResults = withContext(Dispatchers.Default) {
        val q = normalize(text)
        if (q.length < 2) return@withContext SearchResults(emptyList(), emptyList(), emptyList())
        fun <T> pick(list: List<T>, norm: List<String>, limit: Int): List<T> {
            val out = ArrayList<T>()
            val n = minOf(list.size, norm.size)
            for (i in 0 until n) {
                if (norm[i].contains(q)) {
                    out += list[i]
                    if (out.size >= limit) break
                }
            }
            return out
        }
        SearchResults(pick(channels, normChannels, 40), pick(movies, normMovies, 60), pick(seriesList, normSeries, 60))
    }

    // ---------- Atualização do app ----------

    // Procura versão nova ao abrir o app e, com ele aberto, no máximo a cada 6 horas. Sem internet, tenta na próxima.
    fun checkUpdate() {
        val elapsed = System.currentTimeMillis() - lastUpdateCheck
        if (updateJob?.isActive == true || elapsed in 0 until 6 * 60 * 60_000L) return
        updateJob = viewModelScope.launch {
            try {
                val info = withContext(Dispatchers.IO) { updater.check() }
                lastUpdateCheck = System.currentTimeMillis()
                update = info?.let { UpdateState.Available(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun installUpdate() {
        val info = update?.info ?: return
        if (updateJob?.isActive == true) return
        update = UpdateState.Downloading(info, 0)
        updateJob = viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    updater.download(info) { update = UpdateState.Downloading(info, it) }
                }
                updater.install(file)
                // Se a pessoa cancelar a instalação, o botão continua valendo (sem baixar de novo).
                update = UpdateState.Available(info)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                update = UpdateState.Failed(info)
            }
        }
    }

    // ---------- Listas e configurações ----------

    fun newPlaylist() {
        clearMessages()
        screen = Screen.Form(null)
    }

    fun edit(p: Playlist) {
        clearMessages()
        screen = Screen.Form(p)
    }

    fun openSettings() {
        clearMessages()
        screen = Screen.Settings
    }

    fun saveTmdbKey(key: String) {
        store.tmdbKey = key
        tmdbKey = store.tmdbKey
        notice = if (tmdbKey.isEmpty()) "Chave TMDB removida" else "Chave TMDB salva"
        viewModelScope.launch { rebuildRankings() }
    }

    // Volta para o Início. Sem lista aberta, o Início é a tela de listas.
    fun goHome() {
        fullscreen = false
        vodPlayback = null
        resumePrompt = null
        detailStack = emptyList()
        categoryView = null
        picker = null
        focusStack.clear()
        tab = Tab.HOME
        screen = if (current == null) Screen.Settings else Screen.Main
    }

    // adb shell am start -n dev.neri.iptv/.MainActivity --es playlist_url "<url>" [--es name "<nome>"]
    fun addFromIntent(url: String, name: String?) =
        save(null, PlaylistForm(name.orEmpty(), url, "", "", autoUpdate = false))

    fun save(editing: Playlist?, form: PlaylistForm) {
        val url = form.url.trim()
        if (url.isEmpty()) {
            error = "Informe a URL da lista"
            return
        }
        val base = editing ?: Playlist(
            id = UUID.randomUUID().toString(),
            name = "",
            url = url,
            epgUrl = null,
            userAgent = null,
            autoUpdate = false,
            addedAt = System.currentTimeMillis(),
            updatedAt = 0,
            channelCount = 0,
        )
        val p = base.copy(
            name = form.name.trim().ifEmpty { nameFromUrl(url) },
            url = url,
            epgUrl = form.epgUrl.trim().ifEmpty { null },
            userAgent = form.userAgent.trim().ifEmpty { null },
            autoUpdate = form.autoUpdate,
        )
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            loading = true
            clearMessages()
            try {
                val download = editing == null || editing.url != p.url || editing.userAgent != p.userAgent
                val saved = if (download) {
                    store.xtream(p)?.let {
                        progress = "Conferindo a conta…"
                        it.checkAccount()
                        it.clearCache()
                    }
                    val count = loadLive(p, force = true, apply = false)
                    p.copy(channelCount = count, updatedAt = System.currentTimeMillis())
                } else {
                    p
                }
                upsert(saved)
                if (editing == null) {
                    current = null
                    open(saved)
                } else {
                    // Força recarregar na próxima vez que abrir.
                    if (current?.id == saved.id) current = null
                    screen = Screen.Settings
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Não consegui carregar a lista: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                loading = false
                progress = null
            }
        }
    }

    fun refresh(p: Playlist, quiet: Boolean = false) {
        viewModelScope.launch {
            if (!quiet) {
                loading = true
                clearMessages()
            }
            try {
                val isCurrent = current?.id == p.id
                store.xtream(p)?.clearCache()
                val count = loadLive(p, force = true, apply = isCurrent)
                val updated = p.copy(channelCount = count, updatedAt = System.currentTimeMillis())
                upsert(updated)
                if (isCurrent) {
                    current = updated
                    loadEpg(updated, force = !quiet)
                    loadAllVod()
                }
                if (!quiet) notice = "\"${p.name}\" atualizada: $count canais ao vivo"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!quiet) error = "Não consegui atualizar: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                if (!quiet) {
                    loading = false
                    progress = null
                }
            }
        }
    }

    fun delete(p: Playlist) {
        store.delete(p)
        playlists = playlists.filter { it.id != p.id }
        store.savePlaylists(playlists)
        if (store.lastPlaylistId == p.id) store.lastPlaylistId = null
        if (current?.id == p.id) {
            current = null
            channels = emptyList()
            playing = null
        }
    }

    fun open(p: Playlist) {
        if (current?.id == p.id && channels.isNotEmpty()) {
            enterMain()
            return
        }
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            loading = true
            clearMessages()
            try {
                val count = loadLive(p, force = false, apply = true)
                val latest = p.copy(channelCount = count)
                if (latest != p) upsert(latest)
                current = latest
                store.lastPlaylistId = latest.id
                loadProfileData()
                val last = store.lastChannel(latest.id)
                val index = channels.indexOfFirst { it.url == last }
                if (index >= 0) setPlaying(channels, index) else playing = null
                enterMain()
                loadEpg(latest, force = false)
                loadAllVod()
                if (latest.autoUpdate && latest.updatedAt > 0) refresh(latest, quiet = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Não consegui abrir a lista: ${e.message ?: e.javaClass.simpleName}"
                screen = Screen.Settings
            } finally {
                loading = false
                progress = null
            }
        }
    }

    fun back() {
        when {
            resumePrompt != null -> {
                resumePrompt = null
                popFocus()
            }
            vodPlayback != null -> {
                vodPlayback = null
                popFocus()
            }
            fullscreen -> {
                fullscreen = false
                popFocus()
            }
            screen is Screen.Form -> screen = Screen.Settings
            screen == Screen.Settings -> if (current != null) {
                screen = Screen.Main
                popFocus()
            }
            screen == Screen.Profiles -> if (current != null) {
                screen = Screen.Main
                popFocus()
            }
            detailStack.isNotEmpty() -> {
                detailStack = detailStack.dropLast(1)
                popFocus()
            }
            categoryView != null -> {
                categoryView = null
                popFocus()
            }
            picker != null -> {
                picker = null
                popFocus()
            }
            tab == Tab.MOVIES && movieCategory != null -> movieCategory = null
            tab == Tab.SERIES && seriesCategory != null -> seriesCategory = null
            tab != Tab.HOME -> {
                tab = Tab.HOME
                pendingFocus = "menu:${Tab.HOME.name}"
            }
        }
    }

    // ---------- Internos ----------

    // Carrega os canais ao vivo: pela API se for Xtream, senão pelo M3U (cache ou download).
    private suspend fun loadLive(p: Playlist, force: Boolean, apply: Boolean): Int {
        val xt = store.xtream(p)
        if (xt != null) {
            progress = "Baixando canais…"
            val live = xt.live(force)
            if (apply) {
                xtream = xt
                m3uEpgUrl = null
                resetVod()
                applyLive(live)
            }
            return live.size
        }
        val m3u = (if (force) null else store.loadCached(p))
            ?: store.download(p) { bytes -> progress = "Baixando lista… ${bytes / 1_000_000} MB" }
        if (apply) {
            xtream = null
            m3uEpgUrl = m3u.epgUrl
            resetVod()
            applyM3u(m3u)
        }
        return m3u.channels.count { it.kind == Kind.LIVE }
    }

    private fun applyLive(all: List<Channel>) {
        // Canais bloqueados (nomes guardados em Store.blocked) somem da lista, da busca e da troca de canal.
        val blocked = store.blocked
        rawLive = if (blocked.isEmpty()) all else all.filter { it.name.trim().lowercase() !in blocked }
        applyLiveView()
    }

    private fun applyLiveView() {
        val list = if (profile.kids) rawLive.filter { KIDS_CATEGORY.containsMatchIn(it.group) || KIDS_CATEGORY.containsMatchIn(it.name) } else rawLive
        channels = list
        normChannels = list.map { normalize(it.name) }
        byGroup = list.groupBy { it.group }
        groups = byGroup.keys.toList()
        if (playingList.isNotEmpty()) playingList = channels
        if (filter is LiveFilter.Group && (filter as LiveFilter.Group).name !in byGroup) filter = LiveFilter.All
    }

    private fun applyVodView() {
        fun cats(list: List<Category>) = if (profile.kids) list.filter { KIDS_CATEGORY.containsMatchIn(it.name) } else list
        fun items(list: List<VodItem>, keep: List<Category>): List<VodItem> {
            if (!profile.kids) return list
            val ids = keep.map { it.id }.toHashSet()
            return list.filter { it.categoryId in ids }
        }
        movieCategories = cats(rawMovieCats)
        movies = items(rawMovies, movieCategories)
        seriesCategories = cats(rawSeriesCats)
        seriesList = items(rawSeries, seriesCategories)
        normMovies = movies.map { normalize(it.name) }
        normSeries = seriesList.map { normalize(it.name) }
    }

    // Perfil mudou (ou virou infantil): refiltra tudo e refaz as fileiras.
    private fun refreshView() {
        applyLiveView()
        applyVodView()
        movieCategory = null
        seriesCategory = null
        viewModelScope.launch { rebuildRankings() }
        loadSportsEpg()
    }

    // Numa lista M3U comum, filmes e episódios soltos viram itens de VOD agrupados pelo group-title.
    private fun applyM3u(m3u: M3u) {
        applyLive(m3u.channels.filter { it.kind == Kind.LIVE })
        fun vod(kind: Kind): Pair<List<Category>, List<VodItem>> {
            val items = m3u.channels.filter { it.kind == kind }.map {
                VodItem(id = it.url, name = it.name, poster = it.logo, categoryId = it.group, url = it.url, isSeries = kind == Kind.SERIES)
            }
            return items.map { it.categoryId }.distinct().map { Category(it, it) } to items
        }
        vod(Kind.MOVIE).let { (cats, items) -> rawMovieCats = cats; rawMovies = items }
        vod(Kind.SERIES).let { (cats, items) -> rawSeriesCats = cats; rawSeries = items }
        applyVodView()
    }

    private fun resetVod() {
        rawMovieCats = emptyList()
        rawMovies = emptyList()
        rawSeriesCats = emptyList()
        rawSeries = emptyList()
        movieCategories = emptyList()
        movies = emptyList()
        seriesCategories = emptyList()
        seriesList = emptyList()
        movieCategory = null
        seriesCategory = null
        detailStack = emptyList()
        categoryView = null
        seriesInfos.clear()
        vodDetails.clear()
        shortEpg = emptyMap()
        matches = emptyList()
        topMovies = Ranking(emptyList(), false)
        topSeries = Ranking(emptyList(), false)
        recentMovies = emptyList()
        hotSeries = emptyList()
    }

    // Xtream: baixa filmes e séries logo ao abrir (o Início precisa dos dois).
    private fun loadAllVod() {
        vodJob?.cancel()
        vodJob = viewModelScope.launch {
            val xt = xtream
            if (xt != null) {
                vodLoading = true
                try {
                    val (mc, mi) = xt.movies(force = false)
                    rawMovieCats = mc
                    rawMovies = mi
                    val (sc, si) = xt.series(force = false)
                    rawSeriesCats = sc
                    rawSeries = si
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = "Não consegui carregar filmes e séries: ${e.message ?: e.javaClass.simpleName}"
                } finally {
                    vodLoading = false
                }
            }
            applyVodView()
            rebuildRankings()
            loadSportsEpg()
        }
    }

    // Top 10 (TMDB da semana, ou nota entre os adicionados recentemente), recentes e séries em alta.
    private suspend fun rebuildRankings() {
        val key = tmdbKey
        val allMovies = movies
        val allSeries = seriesList
        val movieCats = movieCategories
        val seriesCats = seriesCategories
        val result = withContext(Dispatchers.Default) {
            fun fallback(list: List<VodItem>): List<VodItem> {
                val recent = if (list.any { it.added > 0 }) list.sortedByDescending { it.added }.take(300) else list
                // Nota 10 cravada costuma ser placeholder do painel: fica de fora.
                return recent.filter { (it.rating?.toDoubleOrNull() ?: 0.0) in 1.0..9.5 }
                    .sortedByDescending { it.rating?.toDoubleOrNull() ?: 0.0 }
                    .distinctBy { titleKey(it.name) }
                    .take(10)
            }
            val recentM = if (allMovies.any { it.added > 0 }) allMovies.sortedByDescending { it.added }.take(30) else emptyList()
            val hotS = if (allSeries.any { it.added > 0 }) {
                allSeries.sortedByDescending { it.added }.take(60)
                    .sortedByDescending { it.rating?.toDoubleOrNull() ?: 0.0 }.take(30)
            } else allSeries.take(30)
            listOf(fallback(allMovies), fallback(allSeries), recentM, hotS)
        }
        topMovies = Ranking(result[0], false)
        topSeries = Ranking(result[1], false)
        recentMovies = result[2]
        hotSeries = result[3]
        rebuildHero(key, allMovies, allSeries)
        // 1) Categoria de top da própria lista, na ordem do servidor.
        fun fromList(cats: List<Category>, list: List<VodItem>): List<VodItem>? {
            val ids = cats.filter { TOP_CATEGORY.containsMatchIn(it.name) }.map { it.id }
            if (ids.isEmpty()) return null
            val items = ids.asSequence().map { id -> list.filter { it.categoryId == id } }.firstOrNull { it.size >= 3 } ?: return null
            val ordered = if (items.any { it.num > 0 }) items.sortedBy { if (it.num > 0) it.num else Int.MAX_VALUE } else items
            return ordered.distinctBy { titleKey(it.name) }.take(10)
        }
        val listMovies = withContext(Dispatchers.Default) { fromList(movieCats, allMovies) }
        val listSeries = withContext(Dispatchers.Default) { fromList(seriesCats, allSeries) }
        listMovies?.let { topMovies = Ranking(it, true, "da sua lista") }
        listSeries?.let { topSeries = Ranking(it, true, "da sua lista") }
        // 2) TMDB (se houver chave) só para o que a lista não trouxe.
        if (key.isEmpty() || (listMovies != null && listSeries != null)) return
        suspend fun weekly(type: String, list: List<VodItem>): List<VodItem>? = runCatching {
            val titles = tmdb.trending(key, type)
            withContext(Dispatchers.Default) {
                val index = HashMap<String, VodItem>()
                for (item in list) {
                    val k = titleKey(item.name)
                    if (k.isNotEmpty() && (index[k] == null || (index[k]?.poster == null && item.poster != null))) index[k] = item
                }
                titles.mapNotNull { t -> index[titleKey(t.title)] ?: index[titleKey(t.original)] }
                    .distinctBy { it.key }.take(10)
            }
        }.getOrNull()
        if (listMovies == null) weekly("movie", allMovies)?.takeIf { it.size >= 3 }?.let { topMovies = Ranking(it, true, "TMDB") }
        if (listSeries == null) weekly("tv", allSeries)?.takeIf { it.size >= 3 }?.let { topSeries = Ranking(it, true, "TMDB") }
    }

    /**
     * Sorteia as sugestões do carrossel: nota ≥ 7 (ou ≥ 6.5 se faltar), dos últimos ~5 anos quando há ano,
     * com pôster, preferindo quem tem backdrop e, com chave TMDB, quem está entre os populares.
     * Uma semente por sessão e por perfil: o sorteio não muda ao voltar para a aba.
     */
    private suspend fun rebuildHero(key: String, allMovies: List<VodItem>, allSeries: List<VodItem>) {
        val popular = HashSet<String>()
        if (key.isNotEmpty()) {
            for (type in listOf("movie", "tv")) {
                runCatching { tmdb.popular(key, type) }.getOrNull()?.forEach { t ->
                    popular += titleKey(t.title)
                    popular += titleKey(t.original)
                }
            }
        }
        val year = java.time.Year.now().value
        val random = kotlin.random.Random(sessionSeed xor profile.id.hashCode().toLong())
        fun yearOf(item: VodItem) = item.year?.toIntOrNull() ?: Regex("\\((19|20)\\d\\d\\)").findAll(item.name).lastOrNull()?.value?.trim('(', ')')?.toIntOrNull()
        fun pick(list: List<VodItem>): List<VodItem> {
            fun candidates(min: Double) = list.filter { item ->
                val r = item.rating?.toDoubleOrNull() ?: 0.0
                val y = yearOf(item)
                item.poster != null && r >= min && r <= 9.5 && (y == null || y >= year - 5)
            }
            val base = candidates(7.0).takeIf { it.size >= 12 } ?: candidates(6.5).ifEmpty { list.filter { it.poster != null }.take(200) }
            return base.distinctBy { titleKey(it.name) }.shuffled(random)
                .sortedByDescending { (if (titleKey(it.name) in popular) 2 else 0) + (if (it.backdrop != null) 1 else 0) }
        }
        val (m, s) = withContext(Dispatchers.Default) { pick(allMovies) to pick(allSeries) }
        // Sem repetir na sessão: cada aba pega a sua fatia do sorteio.
        heroMovies = m.take(6)
        heroSeries = s.take(6)
        val home = ArrayList<VodItem>()
        for (i in 0 until 3) {
            m.getOrNull(6 + i)?.let(home::add)
            s.getOrNull(6 + i)?.let(home::add)
        }
        heroHome = home.ifEmpty { (m.take(3) + s.take(3)) }
    }

    // Jogos de hoje: no Xtream, busca o EPG curto só dos canais de esporte (até 40, em paralelo).
    private fun loadSportsEpg() {
        rebuildMatches()
        val xt = xtream ?: return
        if (profile.kids) return
        sportsJob?.cancel()
        sportsJob = viewModelScope.launch {
            val sports = channels.filter { isSportChannel(it) && it.streamId != null }
                .sortedByDescending { it.url in favorites }
                .filter { epg.programmes(it).isEmpty() && shortEpg[it.url]?.any { p -> p.stop > now } != true }
                .take(40)
            if (sports.isEmpty()) return@launch
            val gate = Semaphore(6)
            val found = sports.map { c ->
                async { gate.withPermit { runCatching { c.url to xt.shortEpg(c.streamId!!) }.getOrNull() } }
            }.awaitAll().filterNotNull()
            shortEpg = shortEpg + found
            rebuildMatches()
        }
    }

    private fun rebuildMatches() {
        // Perfil infantil não mostra jogos.
        if (profile.kids) {
            matches = emptyList()
            return
        }
        val list = channels
        val favs = favorites
        val at = now
        viewModelScope.launch {
            matches = withContext(Dispatchers.Default) { findMatches(list, ::programmes, at, favs) }
        }
    }

    private fun enterMain() {
        query = ""
        fullscreen = false
        if (screen !is Screen.Profiles) screen = Screen.Main
    }

    private fun setPlaying(list: List<Channel>, index: Int) {
        if (list.isEmpty()) return
        val i = index.mod(list.size)
        val channel = list[i]
        playingList = list
        playing = channel
        playingNumber = i + 1
        current?.let { store.setLastChannel(it.id, channel.url) }
        loadShortEpg(channel)
    }

    // Servidores Xtream sem xmltv.php: busca o guia do canal na hora em que ele toca.
    fun loadShortEpg(channel: Channel) {
        val xt = xtream ?: return
        val id = channel.streamId ?: return
        if (!epg.isEmpty && epg.programmes(channel).isNotEmpty()) return
        val known = shortEpg[channel.url]
        if (known != null && known.any { it.stop > now }) return
        shortEpgJob?.cancel()
        shortEpgJob = viewModelScope.launch {
            runCatching { xt.shortEpg(id) }.onSuccess { shortEpg = shortEpg + (channel.url to it) }
        }
    }

    private fun loadEpg(p: Playlist, force: Boolean) {
        val url = p.epgUrl ?: m3uEpgUrl
        epgJob?.cancel()
        if (url == null) {
            epg = Epg.EMPTY
            return
        }
        epgJob = viewModelScope.launch {
            epgLoading = true
            try {
                epg = store.loadEpg(p, url, channels, force)
                rebuildMatches()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Não consegui carregar o guia: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                epgLoading = false
            }
        }
    }

    private fun upsert(p: Playlist) {
        playlists = if (playlists.any { it.id == p.id }) playlists.map { if (it.id == p.id) p else it } else playlists + p
        store.savePlaylists(playlists)
    }

    private fun clearMessages() {
        error = null
        notice = null
    }

    private fun nameFromUrl(url: String): String {
        val uri = Uri.parse(url)
        val segment = uri.lastPathSegment?.substringBeforeLast('.')
            ?.takeIf { it.isNotBlank() && it != "get" && it != "player_api" }
        return segment ?: uri.host ?: "Lista"
    }
}
