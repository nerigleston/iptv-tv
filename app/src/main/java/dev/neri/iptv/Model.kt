package dev.neri.iptv

import java.text.Normalizer

enum class Kind { LIVE, MOVIE, SERIES }

data class Channel(
    val name: String,
    val url: String,
    val group: String,
    val logo: String?,
    val tvgId: String?,
    val tvgName: String?,
    val kind: Kind = Kind.LIVE,
    // Só em listas Xtream: usado para buscar o EPG do canal na API.
    val streamId: String? = null,
)

data class Category(val id: String, val name: String)

// Filme, série ou episódio solto de uma lista M3U. Sem url = série Xtream (episódios vêm da API).
data class VodItem(
    val id: String,
    val name: String,
    val poster: String?,
    val categoryId: String,
    val rating: String? = null,
    val url: String? = null,
    val year: String? = null,
    val plot: String? = null,
    val genre: String? = null,
    // Xtream: data em que entrou no servidor (added / last_modified), em segundos.
    val added: Long = 0,
    val backdrop: String? = null,
    val duration: String? = null,
    val isSeries: Boolean = false,
    // Posição no servidor (campo num do Xtream): ordem do ranking nas categorias "Top 20 semanal".
    val num: Int = 0,
) {
    // Chave única entre filmes e séries (Minha lista, cache de detalhes, foco).
    val key get() = (if (isSeries) "s:" else "m:") + id
}

// Dados extras de get_vod_info / get_series_info, buscados sob demanda para o hero e os detalhes.
data class VodDetails(
    val plot: String? = null,
    val backdrop: String? = null,
    val duration: String? = null,
    val year: String? = null,
    val rating: String? = null,
    val genre: String? = null,
    val cast: String? = null,
    val director: String? = null,
    val seasons: Int = 0,
)

// Perfil: cada um tem a própria Minha lista, favoritos e "Continuar assistindo".
data class Profile(val id: String, val name: String, val emoji: String, val color: Int, val kids: Boolean = false)

// Perfil infantil: só categorias e grupos com nome de conteúdo infantil.
val KIDS_CATEGORY = Regex("infantil|kids|desenho|anima|crian|disney|cartoon|nick|discovery kids|gloob", RegexOption.IGNORE_CASE)

const val MAX_PROFILES = 4

// Jogo achado no EPG de canais de esporte; um card junta o mesmo jogo em vários canais.
data class Match(
    val title: String,
    val home: String,
    val away: String,
    val league: String?,
    val start: Long,
    val stop: Long,
    val channel: Channel,
    val others: List<Channel>,
)

data class Episode(
    val id: String,
    val season: Int,
    val number: Int,
    val title: String,
    val url: String,
    val plot: String?,
    val duration: String?,
)

data class SeriesInfo(val seasons: List<Int>, val episodes: Map<Int, List<Episode>>, val details: VodDetails? = null)

// O que está tocando no player de filmes/séries; a fila permite ir ao próximo episódio.
// startMs vale só para o primeiro item aberto (continuar de onde parou).
data class VodPlayback(val queue: List<Playable>, val index: Int, val startMs: Long = 0) {
    val current get() = queue[index]
}

data class Playable(val title: String, val subtitle: String?, val url: String, val poster: String? = null)

// Ponto em que o usuário parou um filme ou episódio (aba Recentes).
data class WatchProgress(
    val item: Playable,
    val position: Long,
    val duration: Long,
    val updatedAt: Long,
)

// Pergunta "continuar ou começar do início" antes de abrir o player.
data class ResumePrompt(val queue: List<Playable>, val index: Int, val progress: WatchProgress)

data class Playlist(
    val id: String,
    val name: String,
    val url: String,
    val epgUrl: String?,
    val userAgent: String?,
    val autoUpdate: Boolean,
    val addedAt: Long,
    val updatedAt: Long,
    val channelCount: Int,
)

data class Programme(
    val start: Long,
    val stop: Long,
    val title: String,
    val description: String?,
)

// Detalhes de um filme Xtream (get_vod_info). Tudo opcional: cada painel preenche o que tem.
data class MovieInfo(
    val plot: String?,
    val genre: String?,
    val year: String?,
    val duration: String?,
    val director: String?,
    val cast: String?,
    val backdrop: String?,
)

// Usado na busca e para casar canais da lista com os do EPG.
// Uma passada só, sem regex: com 16 mil títulos a versão com regex levava ~10 s na TV.
fun normalize(text: String): String {
    val src = if (text.all { it.code < 128 }) text else Normalizer.normalize(text, Normalizer.Form.NFD)
    val out = StringBuilder(src.length)
    for (c in src) {
        if (c.code >= 128 && Character.getType(c) == Character.NON_SPACING_MARK.toInt()) continue
        if (c.isLetterOrDigit()) out.append(c.lowercaseChar())
    }
    return out.toString()
}
