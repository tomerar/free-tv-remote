package io.github.tomerar.freetvremote.discovery

import io.github.tomerar.freetvremote.core.TvPlatform
import io.github.tomerar.freetvremote.core.net.SsdpProbe
import io.github.tomerar.freetvremote.core.net.SsdpResponse
import io.github.tomerar.freetvremote.lg.LgPort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** The few fields of a UPnP device description the app shows. */
data class UpnpDescription(
    val friendlyName: String?,
    val modelName: String?,
) {
    companion object {
        /** Reads `friendlyName` and `modelName` from the description XML; `null` if neither is there. */
        fun parse(xml: String): UpnpDescription? {
            fun field(name: String) =
                Regex("<$name>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL)
                    .find(xml)
                    ?.groupValues
                    ?.get(1)
                    ?.let(::unescape)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
            val result = UpnpDescription(field("friendlyName"), field("modelName"))
            return if (result.friendlyName == null && result.modelName == null) null else result
        }

        private fun unescape(text: String) =
            text
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&amp;", "&")

        /** Fetches a description from the address an SSDP answer gave (`LOCATION`), on the local network. */
        suspend fun fetch(client: OkHttpClient, location: String): UpnpDescription? =
            withContext(Dispatchers.IO) {
                try {
                    client
                        .newBuilder()
                        .callTimeout(FETCH_TIMEOUT_S, TimeUnit.SECONDS)
                        .build()
                        .newCall(Request.Builder().url(location).build())
                        .execute()
                        .use { response -> if (response.isSuccessful) parse(response.body.string()) else null }
                } catch (_: IOException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null // not a URL
                }
            }

        private const val FETCH_TIMEOUT_S = 3L
    }
}

/**
 * Finds LG webOS TVs: an SSDP search for LG's second-screen service (only webOS TVs answer it), then the TV's UPnP
 * description for its name and model. A TV is listed as soon as it answers; its name is filled in when the description
 * arrives. Searches again every few seconds while collected.
 */
class LgTvDiscovery(
    private val search: suspend () -> List<SsdpResponse> = { SsdpProbe.search(listOf(SEARCH_TARGET), SEARCH_MS) },
    private val describe: suspend (location: String) -> UpnpDescription?,
    private val pauseMs: Long = PAUSE_MS,
) : TvDiscovery {
    override fun discover(): Flow<List<DiscoveredTv>> =
        flow {
            val found = LinkedHashMap<String, DiscoveredTv>()
            val described = HashSet<String>()
            emit(emptyList())
            while (currentCoroutineContext().isActive) {
                var changed = false
                for (answer in search().filter(::looksLikeLg).distinctBy { it.from }) {
                    val host = answer.from
                    if (host !in found) {
                        found[host] = DiscoveredTv(DEFAULT_NAME, host, LgPort.SECURE.port, TvPlatform.LG_WEBOS)
                        changed = true
                    }
                    val location = answer.location
                    if (host !in described && location != null) {
                        describe(location)?.let { info ->
                            described += host
                            found[host] = found.getValue(host).copy(name = displayName(info), model = info.modelName)
                            changed = true
                        }
                    }
                }
                if (changed) emit(found.values.toList())
                delay(pauseMs)
            }
        }

    companion object {
        const val SEARCH_TARGET = "urn:lge-com:service:webos-second-screen:1"
        const val DEFAULT_NAME = "LG TV"
        private const val SEARCH_MS = 2_500L
        private const val PAUSE_MS = 1_000L

        fun looksLikeLg(response: SsdpResponse): Boolean =
            response.searchTarget.orEmpty().contains("webos-second-screen", ignoreCase = true) ||
                response.server.orEmpty().contains("webos", ignoreCase = true)

        /** "[LG] webOS TV OLED55C1PVB" becomes "webOS TV OLED55C1PVB"; a name the user set on the TV is kept. */
        fun displayName(info: UpnpDescription): String =
            info.friendlyName
                ?.removePrefix("[LG]")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: info.modelName?.let { "LG $it" }
                ?: DEFAULT_NAME
    }
}
