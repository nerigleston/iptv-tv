package dev.neri.iptv

import java.time.LocalDate
import java.time.ZoneId

val SPORT_CHANNEL = Regex("esporte|sport|premiere|espn|combate|futebol|band ?sports|tnt sports|dazn|cazé|caze|paramount|prime video|globo", RegexOption.IGNORE_CASE)
private val VERSUS = Regex("\\S.+\\s(x|vs\\.?|×)\\s.+\\S", RegexOption.IGNORE_CASE)
private val SPLIT_VS = Regex("\\s(?:x|vs\\.?|×)\\s", RegexOption.IGNORE_CASE)
private val TRAILING = Regex("\\s*[(\\[][^)\\]]*[)\\]]\\s*$")

fun isSportChannel(c: Channel) = SPORT_CHANNEL.containsMatchIn(c.group) || SPORT_CHANNEL.containsMatchIn(c.name)

/**
 * Jogos de hoje no EPG dos canais de esporte: programas com "Time A x Time B" no título.
 * O mesmo jogo em vários canais vira um card só (favorito ou primeiro canal como padrão).
 */
fun findMatches(
    channels: List<Channel>,
    programmes: (Channel) -> List<Programme>,
    now: Long,
    favorites: Set<String>,
): List<Match> {
    val endOfDay = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    data class Found(val p: Programme, val c: Channel, val home: String, val away: String, val league: String?)
    val found = ArrayList<Found>()
    for (c in channels) {
        if (!isSportChannel(c)) continue
        for (p in programmes(c)) {
            if (p.stop <= now || p.start >= endOfDay) continue
            if (!VERSUS.containsMatchIn(p.title)) continue
            val (home, away, league) = parseMatch(p.title) ?: continue
            found += Found(p, c, home, away, league)
        }
    }
    return found
        .groupBy { "${normalize(it.home)}|${normalize(it.away)}|${it.p.start / (30 * 60_000)}" }
        .values
        .map { same ->
            val sorted = same.sortedByDescending { it.c.url in favorites }
            val main = sorted.first()
            Match(
                title = main.p.title,
                home = main.home,
                away = main.away,
                league = same.firstNotNullOfOrNull { it.league },
                start = main.p.start,
                stop = main.p.stop,
                channel = main.c,
                others = sorted.drop(1).map { it.c }.distinctBy { it.url },
            )
        }
        .sortedWith(compareBy<Match>({ if (it.start <= now) 0 else 1 }, { it.start }))
        .take(30)
}

// "Brasileirão: Flamengo x Palmeiras" -> (Flamengo, Palmeiras, Brasileirão)
private fun parseMatch(title: String): Triple<String, String, String?>? {
    val parts = title.split(": ", " - ", " – ").map { it.trim() }.filter { it.isNotEmpty() }
    val idx = parts.indexOfFirst { SPLIT_VS.containsMatchIn(it) }
    if (idx < 0) return null
    val teams = SPLIT_VS.split(parts[idx], limit = 2)
    if (teams.size != 2) return null
    val home = TRAILING.replace(teams[0], "").trim()
    val away = TRAILING.replace(teams[1], "").trim()
    if (home.isEmpty() || away.isEmpty()) return null
    val league = parts.take(idx).joinToString(" · ").ifBlank { null }
        ?: parts.drop(idx + 1).firstOrNull()
    return Triple(home, away, league)
}
