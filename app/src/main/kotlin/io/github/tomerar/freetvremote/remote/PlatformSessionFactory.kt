package io.github.tomerar.freetvremote.remote

import io.github.tomerar.freetvremote.core.TvPlatform
import io.github.tomerar.freetvremote.core.TvRemote
import io.github.tomerar.freetvremote.data.SavedTv
import io.github.tomerar.freetvremote.lg.LgRemote
import io.github.tomerar.freetvremote.lg.LgRemoteConfig
import io.github.tomerar.freetvremote.samsung.SamsungRemote
import io.github.tomerar.freetvremote.samsung.SamsungRemoteConfig
import io.github.tomerar.freetvremote.security.TokenStore
import io.github.tomerar.freetvremote.security.putWakeAddresses
import io.github.tomerar.freetvremote.security.wakeAddresses
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Picks the connection kind from the TV's platform: the only place the shell's connections depend on the brand. */
class PlatformSessionFactory(
    private val androidTv: SessionFactory,
    private val samsung: SessionFactory,
    private val lg: SessionFactory,
) : SessionFactory {
    override suspend fun create(scope: CoroutineScope, tv: SavedTv): TvRemote =
        when (tv.platform) {
            TvPlatform.ANDROID_TV -> androidTv.create(scope, tv)
            TvPlatform.SAMSUNG -> samsung.create(scope, tv)
            TvPlatform.LG_WEBOS -> lg.create(scope, tv)
        }
}

/** A Samsung TV: the saved token (from the encrypted store) and the certificate pinned at pairing. */
class SamsungSessionFactory(
    private val tokens: TokenStore,
    private val config: (SavedTv) -> SamsungRemoteConfig = { SamsungRemoteConfig(port = it.remotePort) },
    private val log: (String) -> Unit = {},
) : SessionFactory {
    override suspend fun create(scope: CoroutineScope, tv: SavedTv): TvRemote {
        val token = withContext(Dispatchers.IO) { tokens.get(tv.id) }
        return SamsungRemote(
            scope = scope,
            host = tv.host,
            token = token,
            pin = tv.pin,
            config = config(tv),
            onToken = { fresh -> tokens.put(tv.id, fresh) },
            log = log,
        )
    }
}

/**
 * An LG TV: the client key and the Wake-on-LAN addresses from the encrypted store. The certificate is not pinned (every
 * LG TV has the same one; docs/specs/lg, decision L3).
 */
class LgSessionFactory(
    private val tokens: TokenStore,
    private val config: (SavedTv) -> LgRemoteConfig = { LgRemoteConfig() },
    private val log: (String) -> Unit = {},
) : SessionFactory {
    override suspend fun create(scope: CoroutineScope, tv: SavedTv): TvRemote {
        val (key, macs) = withContext(Dispatchers.IO) { tokens.get(tv.id) to tokens.wakeAddresses(tv.id) }
        return LgRemote(
            scope = scope,
            host = tv.host,
            clientKey = key,
            macs = macs,
            config = config(tv),
            onClientKey = { fresh -> tokens.put(tv.id, fresh) },
            onMacs = { found -> tokens.putWakeAddresses(tv.id, found) },
            log = log,
        )
    }
}
