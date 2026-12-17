package io.github.tomerar.freetvremote.discovery

import io.github.tomerar.freetvremote.core.TvPlatform
import kotlinx.coroutines.flow.Flow

data class DiscoveredTv(
    val name: String,
    val host: String,
    val port: Int,
    val platform: TvPlatform = TvPlatform.ANDROID_TV,
    /** The model, when the TV says it during the search (Samsung). */
    val model: String? = null,
)

/** Finds TVs on the local network. Collecting starts discovery, cancelling stops it. */
fun interface TvDiscovery {
    fun discover(): Flow<List<DiscoveredTv>>
}
