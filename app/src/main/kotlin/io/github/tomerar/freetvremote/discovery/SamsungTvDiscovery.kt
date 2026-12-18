package io.github.tomerar.freetvremote.discovery

import io.github.tomerar.freetvremote.core.TvPlatform
import io.github.tomerar.freetvremote.core.net.SsdpProbe
import io.github.tomerar.freetvremote.core.net.SsdpResponse
import io.github.tomerar.freetvremote.samsung.SamsungConnector
import io.github.tomerar.freetvremote.samsung.SamsungDeviceInfo
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive

/**
 * Finds Samsung TVs: an SSDP search (the TV answers as a DIAL and UPnP media renderer device with a `Samsung` server
 * header, verified on a UE65RU7100), then the TV's own device-info page for its name and model. Searches again every
 * few seconds while collected, like mDNS keeps listening.
 */
class SamsungTvDiscovery(
    private val search: suspend () -> List<SsdpResponse> = { SsdpProbe.search(SEARCH_TARGETS, SEARCH_MS) },
    private val deviceInfo: suspend (host: String) -> SamsungDeviceInfo?,
    private val pauseMs: Long = PAUSE_MS,
) : TvDiscovery {
    override fun discover(): Flow<List<DiscoveredTv>> =
        flow {
            val found = LinkedHashMap<String, DiscoveredTv>()
            val notTvs = HashSet<String>()
            emit(emptyList())
            while (currentCoroutineContext().isActive) {
                val hosts = search().filter(::looksLikeSamsung).map { it.from }.distinct()
                var changed = false
                for (host in hosts.filter { it !in found && it !in notTvs }) {
                    // A page that did not answer this time is asked again next round.
                    val info = deviceInfo(host)
                    when {
                        info == null -> {
                            Unit
                        }

                        !info.isTv -> {
                            notTvs += host
                        }

                        // a Samsung soundbar, phone or monitor
                        else -> {
                            found[host] =
                                DiscoveredTv(displayName(info), host, SamsungConnector.SECURE_PORT, TvPlatform.SAMSUNG, info.modelName)
                            changed = true
                        }
                    }
                }
                if (changed) emit(found.values.toList())
                delay(pauseMs)
            }
        }

    companion object {
        val SEARCH_TARGETS: List<String> =
            listOf("urn:dial-multiscreen-org:service:dial:1", "urn:schemas-upnp-org:device:MediaRenderer:1")
        private const val SEARCH_MS = 2_500L
        private const val PAUSE_MS = 1_000L

        fun looksLikeSamsung(response: SsdpResponse): Boolean =
            response.server.orEmpty().contains("samsung", ignoreCase = true) ||
                response.searchTarget.orEmpty().contains("samsung", ignoreCase = true)

        /** "[TV] Samsung 7 Series (65)" becomes "Samsung 7 Series (65)". */
        fun displayName(info: SamsungDeviceInfo): String =
            info.name
                ?.removePrefix("[TV]")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: info.modelName
                ?: "Samsung TV"
    }
}

/** Runs several discoveries at once and lists everything they find. One failing source does not hide the others. */
class CombinedTvDiscovery(
    private val sources: List<TvDiscovery>,
    private val log: (String) -> Unit = {},
) : TvDiscovery {
    override fun discover(): Flow<List<DiscoveredTv>> =
        kotlinx.coroutines.flow.combine(
            sources.map { source ->
                source
                    .discover()
                    .catchToEmpty { log("a search failed: ${it::class.java.simpleName}") }
            },
        ) { lists -> lists.flatMap { it.toList() } }
}

private fun Flow<List<DiscoveredTv>>.catchToEmpty(onError: (Throwable) -> Unit): Flow<List<DiscoveredTv>> =
    kotlinx.coroutines.flow.flow {
        emit(emptyList())
        try {
            collect { emit(it) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            onError(e) // keep what was found; the other search goes on
        }
    }
