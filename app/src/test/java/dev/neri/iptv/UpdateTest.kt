package dev.neri.iptv

import android.app.Application
import android.content.Intent
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.security.MessageDigest

// Atualização pelo app, contra um servidor local que imita o S3.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class UpdateTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app get() = RuntimeEnvironment.getApplication() as Application
    private val apk = ByteArray(300_000) { (it * 31).toByte() }
    private var code = "99"
    private var sha: String? = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
    private var downloads = 0
    private lateinit var server: HttpServer
    private lateinit var vm: MainViewModel

    @Before fun ligar() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/iptv.apk") { ex ->
            sha?.let {
                ex.responseHeaders.add("x-amz-meta-version-code", code)
                ex.responseHeaders.add("x-amz-meta-version-name", "9.9")
                ex.responseHeaders.add("x-amz-meta-sha256", it)
            }
            if (ex.requestMethod == "HEAD") ex.sendResponseHeaders(200, -1) else {
                downloads++
                ex.sendResponseHeaders(200, apk.size.toLong())
                ex.responseBody.use { it.write(apk) }
            }
            ex.close()
        }
        server.start()
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }
    @After fun desligar() = server.stop(0)

    private fun updater() = Updater(app, "http://127.0.0.1:${server.address.port}/iptv.apk")
    private fun ate(oque: String, cond: () -> Boolean) {
        val fim = System.currentTimeMillis() + 10_000
        while (!cond()) {
            assertTrue("não aconteceu: $oque (${vm.update})", System.currentTimeMillis() < fim)
            Thread.sleep(20); rule.mainClock.advanceTimeBy(50); rule.waitForIdle()
        }
    }
    private fun key(c: Int) {
        rule.runOnUiThread { val d = rule.activity.window.decorView; d.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, c)); d.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, c)) }
        rule.mainClock.advanceTimeBy(500); rule.waitForIdle()
    }
    private fun abrir(tela: Screen) {
        rule.runOnUiThread {
            vm = MainViewModel(app)
            vm.updater = updater()
            MainViewModel::class.java.getDeclaredMethod("setScreen", Screen::class.java).apply { isAccessible = true }.invoke(vm, tela)
        }
        rule.setContent { App(vm) }
        rule.mainClock.advanceTimeBy(2000); rule.waitForIdle()
        rule.runOnUiThread { vm.checkUpdate() }
    }
    private fun temBotao(t: String) = rule.onAllNodes(hasText(t, substring = true)).fetchSemanticsNodes().isNotEmpty()

    @Test fun versaoNova_avisaBaixaEAbreInstalacao() {
        abrir(Screen.Profiles)
        ate("aviso") { temBotao("Atualizar para a versão 9.9") }
        // ↓ sai dos perfis para a linha de botões e → anda até o de atualizar.
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        val caminho = mutableListOf(vm.lastFocusKey)
        while (vm.lastFocusKey != "profiles:update" && caminho.size < 4) { key(KeyEvent.KEYCODE_DPAD_RIGHT); caminho += vm.lastFocusKey }
        assertTrue("caminho: $caminho", caminho.last() == "profiles:update" && caminho.all { it!!.startsWith("profiles:") })
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        var i: Intent? = null
        ate("instalação") { i = shadowOf(app).nextStartedActivity; i != null }
        assertEquals("application/vnd.android.package-archive", i!!.type)
        assertTrue(i!!.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertArrayEquals(apk, app.contentResolver.openInputStream(i!!.data!!)!!.use { it.readBytes() })
        // Cancelou a instalação e tentou de novo: não baixa outra vez.
        ate("botão de volta") { vm.update is UpdateState.Available }
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        ate("segunda instalação") { shadowOf(app).nextStartedActivity != null }
        assertEquals(1, downloads)
    }
    @Test fun configuracoes_botaoAlcancavelSemLista() {
        abrir(Screen.Settings)
        ate("aviso") { temBotao("Atualizar para a versão 9.9") }
        key(KeyEvent.KEYCODE_DPAD_UP); repeat(3) { key(KeyEvent.KEYCODE_DPAD_LEFT) }
        assertEquals("settings:update", vm.lastFocusKey)
    }
    @Test fun arquivoCorrompido_naoInstala() {
        sha = "0".repeat(64)
        abrir(Screen.Profiles)
        ate("aviso") { vm.update != null }
        rule.runOnUiThread { vm.installUpdate() }
        ate("falha") { vm.update is UpdateState.Failed }
        ate("texto") { temBotao("Tentar de novo") }
        assertNull(shadowOf(app).nextStartedActivity)
        assertTrue(java.io.File(app.cacheDir, "atualizacao").listFiles().isNullOrEmpty())
    }
    @Test fun mesmaVersaoOuSemMetadados_naoAvisa() {
        code = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(app.packageManager.getPackageInfo(app.packageName, 0)).toString()
        assertNull(updater().check())
        sha = null
        assertNull(updater().check())
    }
    @Test fun semInternet_naoAvisaNemQuebra() {
        server.stop(0)
        abrir(Screen.Profiles)
        repeat(20) { Thread.sleep(20); rule.mainClock.advanceTimeBy(50); rule.waitForIdle() }
        assertNull(vm.update)
    }
}
