package dev.neri.iptv

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private const val EPG_MAX_AGE = 12 * 60 * 60_000L

class Store(private val context: Context) {
    private val prefs = context.getSharedPreferences("iptv", Context.MODE_PRIVATE)
    private val dir = File(context.filesDir, "playlists").apply { mkdirs() }

    fun playlists(): List<Playlist> {
        val array = JSONArray(prefs.getString("playlists", null) ?: return emptyList())
        return (0 until array.length()).map { array.getJSONObject(it).toPlaylist() }
    }

    fun savePlaylists(list: List<Playlist>) =
        prefs.edit { putString("playlists", JSONArray(list.map { it.toJson() }).toString()) }

    // ---------- Perfis ----------

    // Na primeira vez, cria o perfil "Principal" e passa para ele os favoritos e o progresso antigos.
    fun profiles(): List<Profile> {
        val raw = prefs.getString("profiles", null)
        if (raw == null) {
            val main = Profile(MAIN_PROFILE, "Padrão", "😎", 0)
            val kids = Profile("infantil", "Infantil", "🧸", 3, kids = true)
            prefs.edit {
                prefs.getStringSet("favorites", null)?.let { putStringSet("favorites_$MAIN_PROFILE", it.toSet()) }
                playlists().forEach { p ->
                    prefs.getString("recent_${p.id}", null)?.let { putString("recent_${MAIN_PROFILE}_${p.id}", it) }
                }
                putString("profiles", JSONArray(listOf(main.toJson(), kids.toJson())).toString())
            }
            return listOf(main, kids)
        }
        val array = JSONArray(raw)
        return (0 until array.length()).map { array.getJSONObject(it).toProfile() }
    }

    fun saveProfiles(list: List<Profile>) =
        prefs.edit { putString("profiles", JSONArray(list.map { it.toJson() }).toString()) }

    var lastProfileId: String?
        get() = prefs.getString("last_profile", null)
        set(value) = prefs.edit { putString("last_profile", value) }

    fun deleteProfile(id: String) = prefs.edit {
        remove("favorites_$id")
        prefs.all.keys.filter { it.startsWith("recent_${id}_") || it.startsWith("mylist_${id}_") }.forEach { remove(it) }
    }

    // Favoritos de canais: por perfil, valem para todas as listas.
    fun favorites(profileId: String): Set<String> = prefs.getStringSet("favorites_$profileId", null)?.toSet() ?: emptySet()

    fun saveFavorites(profileId: String, value: Set<String>) = prefs.edit { putStringSet("favorites_$profileId", value) }

    // Minha lista: por perfil e por lista (os ids são do servidor).
    fun myList(profileId: String, playlistId: String): List<VodItem> {
        val array = JSONArray(prefs.getString("mylist_${profileId}_$playlistId", null) ?: return emptyList())
        return (0 until array.length()).mapNotNull { runCatching { array.getJSONObject(it).toVod() }.getOrNull() }
    }

    fun saveMyList(profileId: String, playlistId: String, list: List<VodItem>) =
        prefs.edit { putString("mylist_${profileId}_$playlistId", JSONArray(list.map { it.toJson() }).toString()) }

    // Chave opcional do TMDB, só para o "Top 10 da semana".
    var tmdbKey: String
        get() = prefs.getString("tmdb_key", null).orEmpty()
        set(value) = prefs.edit { putString("tmdb_key", value.trim()) }

    val cacheDir: File get() = dir

    // Nomes de canais bloqueados (minúsculas), um por linha na preferência "blocked_channels".
    val blocked: Set<String>
        get() = prefs.getString("blocked_channels", null).orEmpty().lines()
            .map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()

    var lastPlaylistId: String?
        get() = prefs.getString("last_playlist", null)
        set(value) = prefs.edit { putString("last_playlist", value) }

    fun lastChannel(playlistId: String) = prefs.getString("last_channel_$playlistId", null)

    fun setLastChannel(playlistId: String, url: String) = prefs.edit { putString("last_channel_$playlistId", url) }

    suspend fun loadCached(p: Playlist): M3u? = withContext(Dispatchers.IO) {
        m3uFile(p).takeIf { it.exists() }?.let(::readM3u)
    }

    // Recentes ficam por perfil e por lista (as URLs dos filmes carregam o usuário/senha daquela conta).
    fun recents(profileId: String, playlistId: String): List<WatchProgress> {
        val array = JSONArray(prefs.getString("recent_${profileId}_$playlistId", null) ?: return emptyList())
        return (0 until array.length()).mapNotNull { runCatching { array.getJSONObject(it).toProgress() }.getOrNull() }
    }

    fun saveRecents(profileId: String, playlistId: String, list: List<WatchProgress>) =
        prefs.edit { putString("recent_${profileId}_$playlistId", JSONArray(list.map { it.toJson() }).toString()) }

    fun xtream(p: Playlist): Xtream? =
        xtreamAccount(p.url)?.let { Xtream(it, p.userAgent ?: USER_AGENT, File(dir, "${p.id}-xtream")) }

    suspend fun download(p: Playlist, onProgress: (Long) -> Unit = {}): M3u = withContext(Dispatchers.IO) {
        val tmp = File(context.cacheDir, "${p.id}.m3u.tmp")
        fetch(p.url, p.userAgent, tmp, onProgress)
        val m3u = readM3u(tmp)
        if (m3u.channels.isEmpty()) {
            tmp.delete()
            error("a lista não tem nenhum canal")
        }
        tmp.copyTo(m3uFile(p), overwrite = true)
        tmp.delete()
        m3u
    }

    suspend fun loadEpg(p: Playlist, url: String, channels: List<Channel>, force: Boolean): Epg =
        withContext(Dispatchers.IO) {
            val file = File(dir, "${p.id}.epg")
            val stale = !file.exists() ||
                System.currentTimeMillis() - file.lastModified() > EPG_MAX_AGE ||
                prefs.getString("epg_url_${p.id}", null) != url
            if (force || stale) {
                val tmp = File(context.cacheDir, "${p.id}.epg.tmp")
                fetch(url, p.userAgent, tmp)
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
                prefs.edit { putString("epg_url_${p.id}", url) }
            }
            gunzipIfNeeded(file.inputStream()).use { parseXmltv(it, channels) }
        }

    fun delete(p: Playlist) {
        m3uFile(p).delete()
        File(dir, "${p.id}.epg").delete()
        File(dir, "${p.id}-xtream").deleteRecursively()
        prefs.edit {
            remove("last_channel_${p.id}")
            remove("epg_url_${p.id}")
            remove("recent_${p.id}")
            prefs.all.keys.filter { (it.startsWith("recent_") || it.startsWith("mylist_")) && it.endsWith("_${p.id}") }.forEach { remove(it) }
        }
    }

    private fun m3uFile(p: Playlist) = File(dir, "${p.id}.m3u")

    private fun readM3u(file: File) = gunzipIfNeeded(file.inputStream()).bufferedReader().useLines(::parseM3u)

    private fun fetch(url: String, userAgent: String?, target: File, onProgress: (Long) -> Unit = {}) =
        openUrl(url, userAgent ?: USER_AGENT).use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                var reported = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    output.write(buffer, 0, n)
                    total += n
                    // Avisa a cada ~1 MB para a tela mostrar o progresso.
                    if (total - reported >= 1_000_000) {
                        reported = total
                        onProgress(total)
                    }
                }
            }
        }
}

const val MAIN_PROFILE = "principal"

private fun Profile.toJson() = JSONObject().put("id", id).put("name", name).put("emoji", emoji).put("color", color).put("kids", kids)

private fun JSONObject.toProfile() = Profile(getString("id"), getString("name"), optString("emoji", "😎"), optInt("color"), optBoolean("kids"))

private fun VodItem.toJson() = JSONObject()
    .put("id", id)
    .put("name", name)
    .put("poster", poster)
    .put("categoryId", categoryId)
    .put("rating", rating)
    .put("url", url)
    .put("year", year)
    .put("plot", plot)
    .put("backdrop", backdrop)
    .put("isSeries", isSeries)

private fun JSONObject.toVod() = VodItem(
    id = getString("id"),
    name = getString("name"),
    poster = stringOrNull("poster"),
    categoryId = optString("categoryId"),
    rating = stringOrNull("rating"),
    url = stringOrNull("url"),
    year = stringOrNull("year"),
    plot = stringOrNull("plot"),
    backdrop = stringOrNull("backdrop"),
    isSeries = optBoolean("isSeries"),
)

private fun Playlist.toJson() = JSONObject()
    .put("id", id)
    .put("name", name)
    .put("url", url)
    .put("epgUrl", epgUrl)
    .put("userAgent", userAgent)
    .put("autoUpdate", autoUpdate)
    .put("addedAt", addedAt)
    .put("updatedAt", updatedAt)
    .put("channelCount", channelCount)

private fun JSONObject.stringOrNull(key: String) = if (has(key) && !isNull(key)) getString(key) else null

private fun WatchProgress.toJson() = JSONObject()
    .put("title", item.title)
    .put("subtitle", item.subtitle)
    .put("url", item.url)
    .put("poster", item.poster)
    .put("position", position)
    .put("duration", duration)
    .put("updatedAt", updatedAt)

private fun JSONObject.toProgress() = WatchProgress(
    item = Playable(getString("title"), stringOrNull("subtitle"), getString("url"), stringOrNull("poster")),
    position = getLong("position"),
    duration = getLong("duration"),
    updatedAt = optLong("updatedAt"),
)

private fun JSONObject.toPlaylist() = Playlist(
    id = getString("id"),
    name = getString("name"),
    url = getString("url"),
    epgUrl = stringOrNull("epgUrl"),
    userAgent = stringOrNull("userAgent"),
    autoUpdate = optBoolean("autoUpdate"),
    addedAt = optLong("addedAt"),
    updatedAt = optLong("updatedAt"),
    channelCount = optInt("channelCount"),
)
