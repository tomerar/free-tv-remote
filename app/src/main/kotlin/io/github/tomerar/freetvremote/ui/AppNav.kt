package io.github.tomerar.freetvremote.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.tomerar.freetvremote.core.TvPlatform
import io.github.tomerar.freetvremote.ui.screens.ConfirmPairScreen
import io.github.tomerar.freetvremote.ui.screens.DiagnosticsScreen
import io.github.tomerar.freetvremote.ui.screens.DiscoverScreen
import io.github.tomerar.freetvremote.ui.screens.PairScreen
import io.github.tomerar.freetvremote.ui.screens.RemoteScreen
import io.github.tomerar.freetvremote.ui.screens.SettingsScreen
import io.github.tomerar.freetvremote.ui.screens.ShortcutsScreen
import io.github.tomerar.freetvremote.ui.screens.TvTypeScreen
import io.github.tomerar.freetvremote.ui.screens.TvsScreen

/** Replaces the whole back stack (onboarding, "add a TV", pairing) with the remote. */
internal fun NavController.showRemote() {
    navigate(Routes.REMOTE) {
        popUpTo(graph.id) { inclusive = true }
    }
}

internal object Routes {
    const val REMOTE = "remote"
    const val TV_TYPE = "tv-type"
    const val DISCOVER = "discover?platform={platform}"
    const val SETTINGS = "settings"
    const val TVS = "tvs"
    const val SHORTCUTS = "shortcuts"
    const val DIAGNOSTICS = "diagnostics"
    const val PAIR = "pair/{host}/{name}?service={service}"
    const val CONFIRM_PAIR = "pair-confirm/{platform}/{host}/{name}"

    /** The search for one type of TV, or every type when [platform] is `null`. */
    fun discover(platform: TvPlatform?) = "discover" + (platform?.let { "?platform=${it.name}" } ?: "")

    /** Pairing by confirming on the TV (Samsung, LG). */
    fun confirmPair(platform: TvPlatform, host: String, name: String) =
        "pair-confirm/${platform.name}/${Uri.encode(host)}/${Uri.encode(name)}"

    fun pair(host: String, name: String, serviceName: String? = null) =
        "pair/${Uri.encode(host)}/${Uri.encode(name)}" + (serviceName?.let { "?service=${Uri.encode(it)}" } ?: "")
}

/** [startOnboarding] is true when there is no saved TV yet. */
@Composable
fun AppNav(startOnboarding: Boolean, navController: NavHostController = rememberNavController()) {
    val container = LocalAppContainer.current
    val start = remember { if (startOnboarding) Routes.TV_TYPE else Routes.REMOTE }
    val openPairing = { host: String, name: String, service: String?, platform: TvPlatform ->
        navController.navigate(
            when (platform) {
                TvPlatform.ANDROID_TV -> Routes.pair(host, name, service)
                TvPlatform.SAMSUNG, TvPlatform.LG_WEBOS -> Routes.confirmPair(platform, host, name)
            },
        )
    }
    NavHost(navController = navController, startDestination = start) {
        composable(Routes.REMOTE) {
            RemoteScreen(
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onAddTv = { navController.navigate(Routes.TV_TYPE) },
                onManageTvs = { navController.navigate(Routes.TVS) },
                onEditShortcuts = { navController.navigate(Routes.SHORTCUTS) },
                onPairAgain = { host, name ->
                    openPairing(
                        host,
                        name,
                        null,
                        container.remoteController.activeTv.value
                            ?.platform ?: TvPlatform.ANDROID_TV,
                    )
                },
                onOpenDiagnostics = { navController.navigate(Routes.DIAGNOSTICS) },
            )
        }
        composable(Routes.TV_TYPE) {
            TvTypeScreen(
                onBack = if (navController.previousBackStackEntry != null) ({ navController.popBackStack() }) else null,
                onChoose = { platform -> navController.navigate(Routes.discover(platform)) },
            )
        }
        composable(
            Routes.DISCOVER,
            arguments =
                listOf(
                    navArgument("platform") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
        ) { entry ->
            val platform = entry.arguments?.getString("platform")?.let { name -> TvPlatform.entries.firstOrNull { it.name == name } }
            DiscoverScreen(
                platform = platform,
                onBack = if (navController.previousBackStackEntry != null) ({ navController.popBackStack() }) else null,
                onPair = openPairing,
                onOpenRemote = { navController.showRemote() },
            )
        }
        composable(
            Routes.CONFIRM_PAIR,
            arguments =
                listOf(
                    navArgument("platform") { type = NavType.StringType },
                    navArgument("host") { type = NavType.StringType },
                    navArgument("name") { type = NavType.StringType },
                ),
        ) { entry ->
            ConfirmPairScreen(
                platform =
                    entry.arguments?.getString("platform")?.let { name -> TvPlatform.entries.firstOrNull { it.name == name } }
                        ?: TvPlatform.SAMSUNG,
                host = entry.arguments?.getString("host").orEmpty(),
                name = entry.arguments?.getString("name").orEmpty(),
                onBack = { navController.popBackStack() },
                onPaired = { navController.showRemote() },
            )
        }
        composable(
            Routes.PAIR,
            arguments =
                listOf(
                    navArgument("host") { type = NavType.StringType },
                    navArgument("name") { type = NavType.StringType },
                    navArgument("service") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
        ) { entry ->
            val host = entry.arguments?.getString("host").orEmpty()
            val name = entry.arguments?.getString("name").orEmpty()
            val service = entry.arguments?.getString("service")
            PairScreen(
                host = host,
                name = name,
                serviceName = service,
                onBack = { navController.popBackStack() },
                onPaired = { navController.showRemote() },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onManageTvs = { navController.navigate(Routes.TVS) },
                onEditShortcuts = { navController.navigate(Routes.SHORTCUTS) },
                onOpenDiagnostics = { navController.navigate(Routes.DIAGNOSTICS) },
            )
        }
        composable(Routes.DIAGNOSTICS) { DiagnosticsScreen(onBack = { navController.popBackStack() }) }
        composable(Routes.TVS) {
            TvsScreen(onBack = { navController.popBackStack() }, onAddTv = { navController.navigate(Routes.TV_TYPE) })
        }
        composable(Routes.SHORTCUTS) { ShortcutsScreen(onBack = { navController.popBackStack() }) }
    }
}
