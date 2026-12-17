package io.github.tomerar.freetvremote.data

import io.github.tomerar.freetvremote.core.TvPlatform
import kotlinx.serialization.Serializable

/**
 * A button that opens an app on the TV: a deep link on Android TV, an app id on Samsung (ids from public lists; only
 * Netflix is verified on a real TV so far). Names are plain
 * text (brand names are not translated) and no brand logos are bundled.
 */
@Serializable
data class AppShortcut(
    val id: String,
    val name: String,
    val link: String,
    val builtIn: Boolean = false,
    val enabled: Boolean = true,
    /** The app's id on Samsung TVs (Tizen), or `null` when there is none; [link] is for Android TV. */
    val samsungAppId: String? = null,
) {
    /** What to open on a TV of [platform]: the deep link, or the Samsung app id. `null` when this app has none. */
    fun targetFor(platform: TvPlatform): String? =
        when (platform) {
            TvPlatform.ANDROID_TV -> link
            TvPlatform.SAMSUNG -> samsungAppId
        }

    companion object {
        val defaults: List<AppShortcut> =
            listOf(
                AppShortcut("netflix", "Netflix", "https://www.netflix.com/title", builtIn = true, samsungAppId = "3201907018807"),
                AppShortcut("youtube", "YouTube", "https://www.youtube.com", builtIn = true, samsungAppId = "111299001912"),
                AppShortcut("disney", "Disney+", "https://www.disneyplus.com", builtIn = true, samsungAppId = "3201901017640"),
                AppShortcut("prime", "Prime Video", "https://app.primevideo.com", builtIn = true, samsungAppId = "3201910019365"),
                AppShortcut("spotify", "Spotify", "spotify://", builtIn = true, samsungAppId = "3201606009684"),
                AppShortcut("plex", "Plex", "plex://", builtIn = true, samsungAppId = "3201512006963"),
                AppShortcut("appletv", "Apple TV", "https://tv.apple.com", builtIn = true, enabled = false, samsungAppId = "3201807016597"),
                AppShortcut("twitch", "Twitch", "https://www.twitch.tv", builtIn = true, enabled = false),
            )

        /** Accepts `scheme://...` links with a plain scheme; anything else cannot be launched on a TV. */
        fun isValidLink(link: String): Boolean = LINK_REGEX.matches(link.trim())

        private val LINK_REGEX = Regex("^[A-Za-z][A-Za-z0-9+.-]*://\\S*$")
    }
}
