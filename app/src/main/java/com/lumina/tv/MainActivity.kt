package com.lumina.tv

import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.ComposeView
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.lumina.tv.data.emby.ticksToSeconds
import com.lumina.tv.data.store.PlayerPreferences
import com.lumina.tv.ui.screens.detail.DetailScreen
import com.lumina.tv.ui.screens.discover.DiscoverScreen
import com.lumina.tv.ui.screens.home.HomeScreen
import com.lumina.tv.ui.screens.library.LibrariesScreen
import com.lumina.tv.ui.screens.library.LibraryGridScreen
import com.lumina.tv.ui.screens.player.PlayerScreen
import com.lumina.tv.ui.screens.search.SearchScreen
import com.lumina.tv.ui.screens.settings.SettingsScreen
import com.lumina.tv.ui.screens.setup.SetupScreen
import com.lumina.tv.ui.theme.LocalLiquidGlassBlurEnabled
import com.lumina.tv.ui.theme.LuminaTheme
import kotlinx.coroutines.launch
import java.net.URLDecoder
import java.net.URLEncoder

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as LuminaApp
        val rootContainer = FrameLayout(this).apply {
            setBackgroundColor(0xFF0B0E14.toInt())
        }
        val videoSurfaceHost = FrameLayout(this).apply {
            visibility = View.GONE
            isFocusable = false
            isFocusableInTouchMode = false
            setBackgroundColor(AndroidColor.BLACK)
        }
        val subtitleOverlayHost = FrameLayout(this).apply {
            visibility = View.GONE
            isFocusable = false
            isFocusableInTouchMode = false
            setBackgroundColor(AndroidColor.TRANSPARENT)
        }
        val composeView = ComposeView(this).apply {
            setBackgroundColor(AndroidColor.TRANSPARENT)
        }
        rootContainer.addView(
            videoSurfaceHost,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        rootContainer.addView(
            subtitleOverlayHost,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        rootContainer.addView(
            composeView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        setContentView(rootContainer)
        composeView.setContent {
            LuminaTheme {
                val scope = rememberCoroutineScope()
                val session by app.serverStore.sessionFlow.collectAsState(initial = null)
                val savedSessions by app.serverStore.savedSessionsFlow.collectAsState(initial = emptyList())
                val prefs by app.serverStore.playerPrefsFlow.collectAsState(initial = PlayerPreferences())
                val nav = rememberNavController()

                LaunchedEffect(prefs.clientIdentity) {
                    app.embyApi.clientIdentity = prefs.clientIdentity
                }

                CompositionLocalProvider(LocalLiquidGlassBlurEnabled provides prefs.liquidGlassBlurEnabled) {
                val activeSession = session
                if (activeSession == null) {
                    SetupScreen(
                        embyApi = app.embyApi,
                        deviceIdProvider = { app.serverStore.getOrCreateDeviceId() },
                        onAuthenticated = { newSession ->
                            app.serverStore.saveSession(newSession)
                        }
                    )
                } else {
                    NavHost(
                        navController = nav,
                        startDestination = "home",
                        enterTransition = { EnterTransition.None },
                        exitTransition = { ExitTransition.None },
                        popEnterTransition = { EnterTransition.None },
                        popExitTransition = { ExitTransition.None }
                    ) {
                        composable("home") {
                            HomeScreen(
                                session = activeSession,
                                embyApi = app.embyApi,
                                onOpenDetail = { item ->
                                    nav.navigate("detail/${item.id}")
                                },
                                onPlayDirect = { item ->
                                    val sec = ticksToSeconds(item.userData?.playbackPositionTicks).toLong()
                                    nav.navigate("player/${item.id}/$sec")
                                },
                                onOpenLibraries = {
                                    nav.navigate("libraries")
                                },
                                onOpenLibrary = { lib ->
                                    val encName = URLEncoder.encode(lib.name, "UTF-8")
                                    nav.navigate("library/${lib.id}/$encName")
                                },
                                onOpenDiscover = {
                                    nav.navigate("discover")
                                },
                                onOpenSearch = {
                                    nav.navigate("search")
                                },
                                onOpenSettings = {
                                    nav.navigate("settings")
                                }
                            )
                        }

                        composable("libraries") {
                            LibrariesScreen(
                                session = activeSession,
                                embyApi = app.embyApi,
                                onOpenLibrary = { lib ->
                                    val encName = URLEncoder.encode(lib.name, "UTF-8")
                                    nav.navigate("library/${lib.id}/$encName")
                                },
                                onBack = { nav.popBackStack() }
                            )
                        }

                        composable("discover") {
                            DiscoverScreen(
                                session = activeSession,
                                embyApi = app.embyApi,
                                onOpenDetail = { item -> nav.navigate("detail/${item.id}") },
                                onBack = { nav.popBackStack() }
                            )
                        }

                        composable("search") {
                            SearchScreen(
                                session = activeSession,
                                embyApi = app.embyApi,
                                store = app.serverStore,
                                localCatalogSearchEnabled = prefs.localCatalogSearchEnabled,
                                onOpenDetail = { item -> nav.navigate("detail/${item.id}") },
                                onPlayEpisode = { ep ->
                                    val sec = ticksToSeconds(ep.userData?.playbackPositionTicks).toLong()
                                    nav.navigate("player/${ep.id}/$sec")
                                },
                                onBack = { nav.popBackStack() }
                            )
                        }

                        composable(
                            route = "library/{id}/{name}",
                            arguments = listOf(
                                navArgument("id") { type = NavType.StringType },
                                navArgument("name") { type = NavType.StringType }
                            )
                        ) { entry ->
                            val libId = entry.arguments?.getString("id") ?: return@composable
                            val libName = URLDecoder.decode(entry.arguments?.getString("name").orEmpty(), "UTF-8")
                            LibraryGridScreen(
                                libraryId = libId,
                                libraryName = libName,
                                session = activeSession,
                                embyApi = app.embyApi,
                                onOpenDetail = { item -> nav.navigate("detail/${item.id}") },
                                onBack = { nav.popBackStack() }
                            )
                        }

                        composable(
                            route = "detail/{id}",
                            arguments = listOf(navArgument("id") { type = NavType.StringType })
                        ) { entry ->
                            val itemId = entry.arguments?.getString("id") ?: return@composable
                            DetailScreen(
                                itemId = itemId,
                                session = activeSession,
                                embyApi = app.embyApi,
                                onPlay = { ep, sec ->
                                    nav.navigate("player/${ep.id}/${sec.toLong()}")
                                },
                                onBack = { nav.popBackStack() }
                            )
                        }

                        composable(
                            route = "player/{id}/{startSec}",
                            arguments = listOf(
                                navArgument("id") { type = NavType.StringType },
                                navArgument("startSec") { type = NavType.LongType }
                            )
                        ) { entry ->
                            val itemId = entry.arguments?.getString("id") ?: return@composable
                            val startSec = (entry.arguments?.getLong("startSec") ?: 0L).toDouble()
                            PlayerScreen(
                                itemId = itemId,
                                startSec = startSec,
                                session = activeSession,
                                prefs = prefs,
                                baseOkHttp = app.baseOkHttp,
                                embyApi = app.embyApi,
                                store = app.serverStore,
                                rootContainer = rootContainer,
                                videoSurfaceHost = videoSurfaceHost,
                                subtitleOverlayHost = subtitleOverlayHost,
                                onExit = { nav.popBackStack() }
                            )
                        }

                        composable("settings") {
                            SettingsScreen(
                                session = activeSession,
                                savedSessions = savedSessions,
                                prefs = prefs,
                                store = app.serverStore,
                                embyApi = app.embyApi,
                                onAddServer = { nav.navigate("add_server") },
                                onServerSwitched = {
                                    scope.launch { nav.popBackStack("home", inclusive = false) }
                                },
                                onLoggedOut = { scope.launch { nav.popBackStack("home", inclusive = false) } },
                                onBack = { nav.popBackStack() }
                            )
                        }

                        composable("add_server") {
                            SetupScreen(
                                embyApi = app.embyApi,
                                deviceIdProvider = { app.serverStore.getOrCreateDeviceId() },
                                onAuthenticated = { newSession ->
                                    app.embyApi.clearSearchCatalogCache()
                                    app.serverStore.saveSession(newSession)
                                    nav.popBackStack("home", inclusive = false)
                                },
                                onBack = { nav.popBackStack() }
                            )
                        }
                    }
                }
                }
            }
        }
    }
}
