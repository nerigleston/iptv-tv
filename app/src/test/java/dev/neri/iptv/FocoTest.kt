package dev.neri.iptv

import android.app.Application
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

// O foco precisa sair do menu do topo e chegar ao conteúdo (travava na versão 2.0).
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class FocoTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var vm: MainViewModel

    private fun set(name: String, v: Any) {
        val m = MainViewModel::class.java.declaredMethods.first { it.name.startsWith("set" + name.replaceFirstChar(Char::uppercase)) && it.parameterCount == 1 }
        m.isAccessible = true
        rule.runOnUiThread { m.invoke(vm, v) }
    }
    private fun espera(ms: Long) { rule.mainClock.advanceTimeBy(ms); rule.waitForIdle() }
    private fun key(code: Int, label: String) {
        rule.runOnUiThread {
            val d = rule.activity.window.decorView
            d.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); d.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        }
        espera(600)
        println("FOCO $label -> ${vm.lastFocusKey}")
    }
    private val chans = (1..8).map { Channel("Canal $it", "http://x/$it", "Grupo", null, null, null) }
    private val filmes = (1..30).map { VodItem("$it", "Filme $it", "http://x/p$it.jpg", "c1", "7", "http://x/f$it", added = it.toLong(), backdrop = "http://x/b$it.jpg") }

    private fun start(before: () -> Unit) {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        rule.runOnUiThread { vm = MainViewModel(RuntimeEnvironment.getApplication() as Application) }
        before()
        rule.setContent { MainShell(vm, rememberSaveableStateHolder()) }
        espera(3000)
        println("FOCO inicial -> ${vm.lastFocusKey}")
    }
    private fun vod() {
        set("movieCategories", listOf(Category("c1", "Lançamentos")))
        set("movies", filmes); set("recentMovies", filmes.take(10)); set("heroHome", filmes.take(5)); set("vodLoading", false)
    }
    private fun down(caso: String) {
        key(KeyEvent.KEYCODE_DPAD_DOWN, "$caso baixo")
        assertTrue("$caso: foco continuou em ${vm.lastFocusKey}", vm.lastFocusKey?.startsWith("menu:") == false)
    }

    @Test fun a_inicioPronto() {
        start { set("channels", chans); vod() }
        key(KeyEvent.KEYCODE_DPAD_UP, "A cima"); down("A")
        key(KeyEvent.KEYCODE_DPAD_DOWN, "A baixo2"); key(KeyEvent.KEYCODE_DPAD_DOWN, "A baixo3")
        assertTrue("A: não chegou às fileiras: ${vm.lastFocusKey}", vm.lastFocusKey!!.startsWith("home:live") || vm.lastFocusKey!!.startsWith("home:recentm"))
        repeat(3) { key(KeyEvent.KEYCODE_DPAD_UP, "A volta") }
        assertTrue("A: não voltou ao menu: ${vm.lastFocusKey}", vm.lastFocusKey!!.startsWith("menu:"))
        down("A de novo")
    }
    @Test fun b_sequenciaDoVideo() {
        start { set("channels", chans); set("vodLoading", true) }
        vod(); espera(3000)
        key(KeyEvent.KEYCODE_DPAD_RIGHT, "B direita"); key(KeyEvent.KEYCODE_DPAD_RIGHT, "B direita")
        key(KeyEvent.KEYCODE_DPAD_LEFT, "B esquerda"); key(KeyEvent.KEYCODE_DPAD_LEFT, "B esquerda")
        down("B")
    }
    @Test fun c_soCanaisCarregando() {
        start { set("channels", chans); set("vodLoading", true) }
        down("C")
    }
    @Test fun d_todasAsAbas() {
        start {
            set("channels", chans); set("groups", listOf("Grupo")); vod()
            set("seriesCategories", listOf(Category("c2", "Séries")))
            set("seriesList", filmes.map { it.copy(id = "s" + it.id, url = null, categoryId = "c2", isSeries = true) })
        }
        for (cheia in listOf(false, true)) {
            if (cheia) set("myList", filmes.take(8))
            for (t in listOf(Tab.LIVE, Tab.MOVIES, Tab.SERIES, Tab.MYLIST)) {
                // Como na TV: sobe ao menu, anda até a aba e aperta OK.
                repeat(3) { key(KeyEvent.KEYCODE_DPAD_UP, "D sobe") }
                repeat(6) { key(KeyEvent.KEYCODE_DPAD_LEFT, "D esq") }
                repeat(t.ordinal) { key(KeyEvent.KEYCODE_DPAD_RIGHT, "D dir") }
                key(KeyEvent.KEYCODE_DPAD_CENTER, "D ok"); espera(2500)
                assertTrue("D: OK abriu ${vm.tab} em vez de $t", vm.tab == t)
                down("D $t pelo menu"); key(KeyEvent.KEYCODE_DPAD_UP, "D $t cima")
                assertTrue("D $t: não subiu ao menu: ${vm.lastFocusKey}", vm.lastFocusKey == "menu:$t")
                down("D $t cheia=$cheia")
            }
        }
    }
    // O campo da Busca não registra lastFocusKey: confere que um item do menu deixou de ter o foco.
    @Test fun e_busca() {
        start { set("channels", chans); vod() }
        rule.runOnUiThread { vm.selectTab(Tab.SEARCH) }; espera(2500)
        fun menuFocado() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().any { it.boundsInRoot.top < 130f }
        key(KeyEvent.KEYCODE_DPAD_UP, "E cima"); assertTrue("E: não subiu", menuFocado())
        key(KeyEvent.KEYCODE_DPAD_DOWN, "E baixo"); assertTrue("E: ficou no menu", !menuFocado() && rule.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty())
    }
}
