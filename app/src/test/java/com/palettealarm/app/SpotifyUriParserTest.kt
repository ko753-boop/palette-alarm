package com.palettealarm.app

import com.palettealarm.app.alarm.SpotifyContentType
import com.palettealarm.app.alarm.SpotifyUriParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpotifyUriParserTest {

    @Test
    fun parsesStandardSpotifyTrackAndPlaylistUrls() {
        val track = SpotifyUriParser.parse(
            "https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT?si=abc123def456"
        )
        assertEquals("spotify:track:4cOdK2wGLETKBW3PvgPWqT", track?.canonicalUri)
        assertEquals(SpotifyContentType.TRACK, track?.contentType)

        val playlist = SpotifyUriParser.parse(
            "https://open.spotify.com/intl-ja/playlist/37i9dQZF1DXcBWIGoYBM5M?si=xyz"
        )
        assertEquals("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M", playlist?.canonicalUri)
        assertEquals(SpotifyContentType.PLAYLIST, playlist?.contentType)
    }

    @Test
    fun parsesLegacyUserPlaylistUrlAndRawSpotifyUris() {
        val legacy = SpotifyUriParser.parse(
            "https://open.spotify.com/user/spotify/playlist/37i9dQZF1DX0XUsuxWHRQd"
        )
        assertEquals("spotify:playlist:37i9dQZF1DX0XUsuxWHRQd", legacy?.canonicalUri)

        val rawUri = SpotifyUriParser.parse("spotify:album:1DFixLWuPkv3KT3TnV35m3")
        assertEquals("spotify:album:1DFixLWuPkv3KT3TnV35m3", rawUri?.canonicalUri)
        assertEquals(SpotifyContentType.ALBUM, rawUri?.contentType)

        val sharedWithText = SpotifyUriParser.parse(
            "朝のプレイリストはこちら https://open.spotify.com/episode/512ojhOuo1ktJprKbVcKyQ?si=1"
        )
        assertEquals("spotify:episode:512ojhOuo1ktJprKbVcKyQ", sharedWithText?.canonicalUri)
        assertEquals(SpotifyContentType.EPISODE, sharedWithText?.contentType)
    }

    @Test
    fun rejectsNonSpotifyOrBlankInputs() {
        assertNull(SpotifyUriParser.parse(""))
        assertNull(SpotifyUriParser.parse("https://example.com/track/12345"))
        assertNull(SpotifyUriParser.parse("spotify:unknown:12345"))
    }
}
