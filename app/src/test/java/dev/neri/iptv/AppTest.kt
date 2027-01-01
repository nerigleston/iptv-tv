package dev.neri.iptv

import android.app.Application
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

// Percorre as telas só com as teclas do controle. Os dados de exemplo entram por reflexão no MainViewModel.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class AppTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var vm: MainViewModel
    private val U = KeyEvent.KEYCODE_DPAD_UP; private val D = KeyEvent.KEYCODE_DPAD_DOWN
    private val L = KeyEvent.KEYCODE_DPAD_LEFT; private val R = KeyEvent.KEYCODE_DPAD_RIGHT
    private val OK = KeyEvent.KEYCODE_DPAD_CENTER

    private fun set(name: String, v: Any?) {
        val m = MainViewModel::class.java.declaredMethods.first { it.name == "set" + name.replaceFirstChar(Char::uppercase) && it.parameterCount == 1 }
        m.isAccessible = true
        ui { m.invoke(vm, v) }
    }
    private fun raw(n: String, v: Any) = MainViewModel::class.java.getDeclaredField(n).apply { isAccessible = true }.set(vm, v)
    private fun ui(f: () -> Unit) = rule.runOnUiThread { f() }
    private fun espera(ms: Long) { rule.mainClock.advanceTimeBy(ms); rule.waitForIdle() }
    private fun key(code: Int, ms: Long = 250) {
        ui {
            val d = rule.activity.window.decorView
            d.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); d.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        }
        espera(ms)
    }
    private fun focused() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().lastOrNull()
    private fun nome(n: SemanticsNode?): String = n?.let {
        val t = it.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { s -> s.text }.orEmpty()
        val c = it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()
        "[${(t + c).take(50)} @${it.boundsInRoot.left.toInt()},${it.boundsInRoot.top.toInt()}]"
    } ?: "[nada]"

    // A partir do foco atual, só com as setas, chega a todos os botões visíveis da tela?
    private fun alcance(tela: String) {
        val ini = focused()
        println("ABRIU $tela: ${vm.lastFocusKey} ${todosFocos()}")
        assertTrue("$tela: nenhum elemento com foco ao abrir", ini != null)
        val alvo = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
            .filter { it.boundsInRoot.width > 4 && it.boundsInRoot.height > 4 }.associate { it.id to nome(it) }
        val visto = linkedSetOf(ini!!.id); val fila = ArrayDeque(listOf(ini.id)); var passos = 0
        while (fila.isNotEmpty() && passos < 70 && !visto.containsAll(alvo.keys)) {
            val id = fila.removeFirst(); passos++
            for (k in listOf(D, U, R, L)) {
                val m = SemanticsMatcher("id") { it.id == id }
                if (rule.onAllNodes(m).fetchSemanticsNodes().isEmpty()) break
                runCatching { rule.onNode(m).performSemanticsAction(SemanticsActions.RequestFocus) }
                espera(60)
                if (focused()?.id != id) break
                key(k)
                focused()?.id?.let { if (visto.add(it)) fila.addLast(it) }
            }
        }
        val falta = alvo.filterKeys { it !in visto }.values
        println("TELA $tela: focos=${vm.lastFocusKey} inicio=${nome(ini)} visiveis=${alvo.size} inalcancaveis=$falta")
        assertTrue("$tela: não dá para chegar em $falta", falta.isEmpty())
    }

    private val chans = (1..9).map { Channel("Canal $it", "http://127.0.0.1:1/$it", if (it < 6) "Grupo A" else "Grupo B", null, null, null) }
    private val filmes = (1..30).map { VodItem("$it", "Filme $it", "http://127.0.0.1:1/p$it.jpg", "c${it % 3}", "7", "http://127.0.0.1:1/f$it", added = it.toLong(), backdrop = "http://127.0.0.1:1/b$it.jpg") }
    private val series = filmes.map { it.copy(id = "s${it.id}", name = "Série ${it.id}", url = null, categoryId = "s${it.categoryId}", isSeries = true) }
    private val lista = Playlist("p1", "Lista", "http://127.0.0.1:1/l.m3u", null, null, false, 1, 1, 9)
    private val eps = (1..2).associateWith { t -> (1..5).map { Episode("$t-$it", t, it, "Episódio $it", "http://127.0.0.1:1/e$t$it", null, null) } }

    private fun start(tela: Screen = Screen.Main, comLista: Boolean = true) {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        ui { vm = MainViewModel(RuntimeEnvironment.getApplication() as Application) }
        if (comLista) {
            set("playlists", listOf(lista)); set("current", lista)
            MainViewModel::class.java.getDeclaredField("rawLive").apply { isAccessible = true }.set(vm, chans)
            MainViewModel::class.java.getDeclaredMethod("applyLiveView").apply { isAccessible = true }.let { m -> ui { m.invoke(vm) } }
            raw("rawMovieCats", (0..2).map { Category("c$it", "Filmes $it") }); raw("rawMovies", filmes)
            raw("rawSeriesCats", (0..2).map { Category("sc$it", "Séries $it") }); raw("rawSeries", series)
            MainViewModel::class.java.getDeclaredMethod("applyVodView").apply { isAccessible = true }.let { m -> ui { m.invoke(vm) } }; espera(500)
            set("recentMovies", filmes.take(10)); set("hotSeries", series.take(10))
            set("heroHome", filmes.take(4)); set("heroMovies", filmes.take(4)); set("heroSeries", series.take(4)); set("vodLoading", false)
            ui { vm.seriesInfos["s1"] = SeriesInfo(listOf(1, 2), eps) }
        }
        set("screen", tela)
        rule.setContent { App(vm) }
        espera(3000)
    }
    private fun voltar() { ui { rule.activity.onBackPressedDispatcher.onBackPressed() }; espera(2500) }

    @Test fun t01_perfis() { start(Screen.Profiles); alcance("Perfis") }
    @Test fun t02_gerenciarEEditarPerfil() {
        start(Screen.Profiles)
        rule.onNode(hasText("Gerenciar perfis", substring = true) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick); espera(1000)
        ui { vm.pendingFocus = "profile:${vm.profile.id}" }; espera(1000); alcance("Gerenciar perfis")
        ui { vm.pendingFocus = "profile:${vm.profile.id}" }; espera(1000); key(OK, 1500); alcance("Editar perfil")
    }
    @Test fun t03_primeiraVez() { start(Screen.Settings, comLista = false); alcance("Bem-vindo (sem lista)") }
    @Test fun t04_configuracoes() { start(Screen.Settings); alcance("Configurações"); voltar(); assertEquals(Screen.Main, vm.screen) }
    @Test fun t05_adicionarLista() { start(Screen.Form(null)); alcance("Adicionar lista"); voltar(); assertEquals(Screen.Settings, vm.screen) }
    private fun todosFocos() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().map { nome(it) }
    private fun irPara(t: Tab) {
        repeat(4) { key(U) }; repeat(6) { key(L) }; repeat(t.ordinal) { key(R) }; key(OK, 2500)
        assertEquals(t, vm.tab)
    }
    private fun y() = focused()!!.boundsInRoot.center.y
    // Percorre a fileira com → e volta com ←, parando quando o foco muda de altura (outra fileira).
    private fun linha(): List<String> {
        val out = mutableListOf(vm.lastFocusKey!!); val y0 = y()
        for (n in 0 until 40) { key(R, 400); if (vm.lastFocusKey == out.last() || kotlin.math.abs(y() - y0) > 40) break; out += vm.lastFocusKey!! }
        assertTrue("→ pulou da fileira para o menu: $out -> ${vm.lastFocusKey}", vm.lastFocusKey!!.startsWith("menu:") == out[0].startsWith("menu:"))
        if (vm.lastFocusKey != out.last()) { println("DESVIO fim da fileira ${out.last()} -> ${vm.lastFocusKey}"); ui { vm.pendingFocus = out.last() }; espera(1200) }
        repeat(out.size - 1) { key(L, 400) }
        assertEquals("← não voltou ao começo", out[0], vm.lastFocusKey)
        return out
    }
    private fun aba(t: Tab, minLinhas: Int, chips: Int) {
        start(); println("ABA $t foco ao abrir: ${vm.lastFocusKey} ${todosFocos()}")
        assertTrue("sem foco real ao abrir o Início", vm.lastFocusKey != null)
        irPara(t); key(D); val linhas = ArrayList<List<String>>()
        assertTrue("$t: ↓ preso no menu", !vm.lastFocusKey!!.startsWith("menu:"))
        for (n in 0 until 14) { val l = linha(); linhas += l; val a = vm.lastFocusKey; key(D); if (vm.lastFocusKey == a) break }
        linhas.forEach { println("LINHA $t (${it.size}): ${it.first()} .. ${it.last()}") }
        assertTrue("$t: só ${linhas.size} linhas", linhas.size >= minLinhas)
        assertEquals("$t: botões do destaque", if (t == Tab.LIVE) 1 else 3, linhas[0].size)
        if (chips > 0) assertEquals("$t: categorias ${linhas[1]}", chips, linhas[1].size)
        repeat(20) { key(U) }; assertEquals("$t: não voltou ao menu", "menu:$t", vm.lastFocusKey)
        key(D); assertTrue("$t: ↓ preso depois de voltar", !vm.lastFocusKey!!.startsWith("menu:"))
        if (t != Tab.HOME) { voltar(); assertEquals(Tab.HOME, vm.tab); key(D); assertTrue("preso após Voltar", !vm.lastFocusKey!!.startsWith("menu:")) }
    }
    @Test fun t06_inicio() = aba(Tab.HOME, 5, 8)
    @Test fun t07_aoVivo() = aba(Tab.LIVE, 3, 0)
    @Test fun t08_filmes() = aba(Tab.MOVIES, 4, 5)
    @Test fun t09_series() = aba(Tab.SERIES, 4, 5)
    @Test fun t10_minhaListaVazia() { start(); irPara(Tab.MYLIST); key(D); assertEquals(listOf("mylist:movies", "mylist:series"), linha()); key(OK, 2500)
        assertEquals(Tab.MOVIES, vm.tab); println("EXPLORAR foco: ${vm.lastFocusKey} ${todosFocos()}"); key(D); key(D); assertTrue("preso após Explorar filmes: ${vm.lastFocusKey}", !vm.lastFocusKey!!.startsWith("menu:")) }
    @Test fun t11_busca() { start(); repeat(4) { key(U) }; repeat(5) { key(R) }; key(OK, 2500); assertEquals(Tab.SEARCH, vm.tab); ui { vm.searchQuery = "Filme 1" }; espera(2500)
        key(D); println("BUSCA 1: ${todosFocos()}"); key(D); key(D); println("BUSCA 2: ${vm.lastFocusKey}"); assertTrue("não chegou aos resultados: ${vm.lastFocusKey}", vm.lastFocusKey!!.startsWith("search:")); repeat(4) { key(U) }; assertTrue(vm.lastFocusKey!!.startsWith("menu:")) }
    @Test fun t12_minhaListaCheia() { start(); set("myList", filmes.take(8)); irPara(Tab.MYLIST); key(D); val h = linha(); assertEquals("$h", 3, h.size); key(D); assertEquals(6, linha().size); key(D); assertEquals(2, linha().size) }
    @Test fun t13_detalhesFilme() { start(); ui { vm.openDetails(filmes[0]) }; espera(2500); alcance("Detalhes do filme"); voltar(); assertTrue(vm.details == null && focused() != null) }
    @Test fun t14_detalhesSerie() { start(); ui { vm.openDetails(series[0]) }; espera(2500); alcance("Detalhes da série"); voltar(); assertTrue(vm.details == null && focused() != null) }
    @Test fun t15_verTodosFilmes() { start(); ui { vm.openCategoryView(Kind.MOVIE, "c1", "Filmes 1") }; espera(2500); alcance("Ver todos: filmes"); voltar(); assertTrue(vm.categoryView == null && focused() != null) }
    @Test fun t16_verTodosCanais() { start(); ui { vm.openCategoryView(Kind.LIVE, "Grupo A", "Grupo A") }; espera(2500); alcance("Ver todos: canais") }
    @Test fun t17_todasCategorias() { start(); ui { vm.openPicker(listOf(Kind.MOVIE, Kind.SERIES)) }; espera(2500); alcance("Todas as categorias"); voltar(); assertTrue(vm.picker == null && focused() != null) }
    @Test fun t18_continuar() {
        start(); val p = Playable("Filme 1", null, filmes[0].url!!)
        set("resumePrompt", ResumePrompt(listOf(p), 0, WatchProgress(p, 60_000, 600_000, 1))); espera(1500); alcance("Continuar de onde parou")
    }
    @Test fun t19_continuarAssistindoNoInicio() {
        start(); set("recents", filmes.take(4).map { WatchProgress(Playable(it.name, null, it.url!!), 60_000, 600_000, 1) }); espera(1500)
        repeat(4) { key(U) }; key(D); key(D); key(D); val l = linha(); assertTrue("$l", l.size == 4 && l.all { it.startsWith("home:recent:") })
    }
    @Test fun t20_playerAoVivo() {
        start(); ui { vm.watchChannel(chans[1], chans) }; espera(1500)
        val c = vm.playing; key(D); assertTrue("↓ não trocou o canal", vm.playing != c); key(U); assertEquals(c, vm.playing)
        key(L, 1500); println("PLAYER lista -> ${nome(focused())}")
        val a = focused()?.id; key(D); assertTrue("↓ não anda na lista de canais", focused()?.id != a)
        voltar(); assertTrue("Voltar na lista saiu do canal", vm.fullscreen); voltar(); assertTrue("não saiu do player", !vm.fullscreen)
        assertTrue("sem foco ao sair do player", focused() != null)
    }
    @Test fun t21_playerFilme() {
        start(); ui { vm.playMovie(filmes[0]) }; espera(1500); assertTrue(vm.vodPlayback != null)
        listOf(OK, L, R, U, D).forEach { key(it) }
        voltar(); assertTrue("não saiu do filme", vm.vodPlayback == null); assertTrue("sem foco ao sair do filme", focused() != null)
    }
}
