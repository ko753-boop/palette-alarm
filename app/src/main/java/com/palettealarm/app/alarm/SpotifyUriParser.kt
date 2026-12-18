package com.palettealarm.app.alarm

enum class SpotifyContentType(val uriSegment: String, val japaneseLabel: String) {
    TRACK("track", "曲"),
    ALBUM("album", "アルバム"),
    PLAYLIST("playlist", "プレイリスト"),
    ARTIST("artist", "アーティスト"),
    EPISODE("episode", "エピソード"),
    SHOW("show", "ポッドキャスト");

    companion object {
        fun fromSegment(segment: String): SpotifyContentType? =
            entries.firstOrNull { it.uriSegment.equals(segment, ignoreCase = true) }
    }
}

data class SpotifyUriParseResult(
    val canonicalUri: String,
    val contentType: SpotifyContentType,
    val contentId: String
) {
    val summaryLabel: String
        get() = "Spotify ${contentType.japaneseLabel}"
}

/**
 * Spotify の共有 URL や URI 文字列から正規の Spotify URI (`spotify:<type>:<id>`) へ変換するヘルパー。
 *
 * 対応形式:
 * - spotify:track:4cOdK2wGLETKBW3PvgPWqT
 * - spotify:user:spotify:playlist:37i9dQZF1DXcBWIGoYBM5M
 * - https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT?si=xxxx
 * - https://open.spotify.com/intl-ja/playlist/37i9dQZF1DXcBWIGoYBM5M?si=xxxx
 * - https://open.spotify.com/user/xxxx/playlist/37i9dQZF1DXcBWIGoYBM5M
 */
object SpotifyUriParser {

    private val spotifyUriRegex = Regex(
        pattern = """spotify:(?:user:[^:\s]+:)?(track|album|playlist|artist|episode|show):([A-Za-z0-9]+)""",
        option = RegexOption.IGNORE_CASE
    )

    private val spotifyUrlRegex = Regex(
        pattern = """https?://(?:open|play)\.spotify\.com/(?:intl-[a-z]{2}(?:-[a-z]{2})?/)?(?:embed/)?(?:user/[^/\s]+/)?(track|album|playlist|artist|episode|show)/([A-Za-z0-9]+)""",
        option = RegexOption.IGNORE_CASE
    )

    fun parse(rawInput: String): SpotifyUriParseResult? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null

        spotifyUriRegex.find(trimmed)?.let { match ->
            val type = SpotifyContentType.fromSegment(match.groupValues[1]) ?: return null
            val id = match.groupValues[2]
            return SpotifyUriParseResult(
                canonicalUri = "spotify:${type.uriSegment}:$id",
                contentType = type,
                contentId = id
            )
        }

        spotifyUrlRegex.find(trimmed)?.let { match ->
            val type = SpotifyContentType.fromSegment(match.groupValues[1]) ?: return null
            val id = match.groupValues[2]
            return SpotifyUriParseResult(
                canonicalUri = "spotify:${type.uriSegment}:$id",
                contentType = type,
                contentId = id
            )
        }

        return null
    }

    fun normalizeToUriOrNull(rawInput: String): String? = parse(rawInput)?.canonicalUri
}
