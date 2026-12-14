package dev.neri.iptv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private const val TMDB_MAX_AGE = 12 * 60 * 60_000L

// Título como aparece no TMDB: título traduzido e original.
data class TrendingTitle(val title: String, val original: String)

/**
 * "Top 10 da semana" de verdade, pela API do TMDB (opcional, só com a chave do usuário).
 * A resposta fica 12 h em cache no disco.
 */
class Tmdb(private val dir: File) {
    suspend fun trending(key: String, type: String) = list(key, "trending/$type/week", "trending-$type")

    // Populares ("famosos") para o carrossel do topo.
    suspend fun popular(key: String, type: String) = list(key, "$type/popular", "popular-$type")

    private suspend fun list(key: String, path: String, type: String): List<TrendingTitle> = withContext(Dispatchers.IO) {
        val file = File(dir, "tmdb-$type.json")
        val keyTag = key.hashCode().toString()
        val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < TMDB_MAX_AGE &&
            File(dir, "tmdb-$type.key").takeIf { it.exists() }?.readText() == keyTag
        val json = if (fresh) {
            file.readText()
        } else {
            val text = openUrl("https://api.themoviedb.org/3/$path?language=pt-BR&api_key=$key", USER_AGENT)
                .use { it.readBytes().decodeToString() }
            file.writeText(text)
            File(dir, "tmdb-$type.key").writeText(keyTag)
            text
        }
        val results = JSONObject(json).optJSONArray("results") ?: JSONArray()
        (0 until results.length()).mapNotNull { i ->
            val o = results.optJSONObject(i) ?: return@mapNotNull null
            val title = o.optString("title").ifEmpty { o.optString("name") }
            val original = o.optString("original_title").ifEmpty { o.optString("original_name") }
            if (title.isEmpty() && original.isEmpty()) null else TrendingTitle(title, original)
        }
    }
}

private val BRACKETS = Regex("\\[[^]]*]|\\([^)]*\\)")
private val NOISE = setOf("4k", "fhd", "uhd", "hd", "sd", "dub", "dublado", "leg", "legendado", "l", "nacional", "hdr", "cam")

// Chave para casar títulos da lista com os do TMDB: tira ano entre parênteses, [L], 4K, (Dub), LEG etc.
fun titleKey(name: String): String {
    val words = BRACKETS.replace(name, " ")
        .split(Regex("[\\s|\\-–_:]+"))
        .filter { it.isNotBlank() }
        .toMutableList()
    while (words.isNotEmpty() && (normalize(words.last()) in NOISE || normalize(words.last()).matches(Regex("(19|20)\\d\\d")))) {
        words.removeAt(words.lastIndex)
    }
    while (words.isNotEmpty() && normalize(words.first()) in NOISE) words.removeAt(0)
    return normalize(words.joinToString(" "))
}
