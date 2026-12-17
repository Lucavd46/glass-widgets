package com.glass.widgets.ui.shell

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.glass.widgets.core.data.AppSettings
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.ThemeMode
import com.glass.widgets.core.ui.components.GlassBackdrop
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.core.ui.theme.GlassTheme
import com.glass.widgets.feature.builder.WidgetBuilderScreen
import com.glass.widgets.studio.StudioTarget
import com.glass.widgets.studio.WidgetStudioScreen
import com.glass.widgets.ui.UiServices
import com.glass.widgets.ui.common.LocalSnackbar
import com.glass.widgets.ui.common.LocalUiServices
import com.glass.widgets.ui.common.LocalWidgetPreview
import com.glass.widgets.ui.common.RealWidgetPreview
import com.glass.widgets.ui.common.WidgetPreviewRenderer
import com.glass.widgets.ui.create.CreateScreen
import com.glass.widgets.ui.explore.ExploreScreen
import com.glass.widgets.ui.home.HomeScreen
import com.glass.widgets.ui.mywidgets.MyWidgetsScreen
import com.glass.widgets.ui.onboarding.OnboardingScreen
import com.glass.widgets.ui.settings.PermissionsScreen
import com.glass.widgets.ui.settings.PrivacyAboutScreen
import com.glass.widgets.ui.settings.SettingsScreen
import com.glass.widgets.ui.settings.WeatherSetupScreen
import kotlinx.coroutines.launch

/** Propriété de test : thème sombre effectivement appliqué (non lue par TalkBack). */
val IsDarkThemeKey = SemanticsPropertyKey<Boolean>("IsDarkTheme")
var SemanticsPropertyReceiver.isDarkTheme by IsDarkThemeKey

/**
 * Racine de l'interface : applique les préférences d'accessibilité / thème, puis affiche la présentation
 * (premier lancement) ou la navigation principale.
 */
@Composable
fun GlassAppRoot(
    services: UiServices,
    pendingDeepLink: DeepLink?,
    onDeepLinkConsumed: () -> Unit,
    preview: WidgetPreviewRenderer = RealWidgetPreview,
    onDarkThemeResolved: (Boolean) -> Unit = {},
) {
    val settings by services.settings.collectAsStateWithLifecycle(initialValue = null)
    val s = settings
    GlassTheme(
        themeMode = s?.themeMode ?: ThemeMode.AUTO,
        accent = Color((s?.accentColor ?: AppSettings().accentColor).toInt()),
        textScale = s?.textScale ?: 1f,
        highContrast = s?.highContrast ?: false,
        reduceMotion = s?.reduceMotion ?: false,
        largeTouch = s?.largeTouchTargets ?: true,
    ) {
        val dark = Glass.tokens.dark
        LaunchedEffect(dark) { onDarkThemeResolved(dark) }
        val snackbar = remember { SnackbarHostState() }
        CompositionLocalProvider(
            LocalUiServices provides services,
            LocalSnackbar provides snackbar,
            LocalWidgetPreview provides preview,
        ) {
            GlassBackdrop(Modifier.testTag("app_root").semantics { isDarkTheme = dark }) {
                when {
                    s == null -> Unit // Préférences en cours de lecture (quelques ms) : fond seul.
                    !s.onboardingDone -> {
                        val scope = rememberCoroutineScope()
                        OnboardingScreen(onFinish = { scope.launch { services.setOnboardingDone() } })
                    }
                    else -> MainShell(s, pendingDeepLink, onDeepLinkConsumed)
                }
                SnackbarHost(
                    snackbar,
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(start = 16.dp, end = 16.dp, bottom = 96.dp),
                ) { data ->
                    val t = Glass.tokens
                    Snackbar(containerColor = if (t.dark) Color(0xFF26262F) else Color(0xFF1B1C22), contentColor = Color.White,
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)) { Text(data.visuals.message) }
                }
            }
        }
    }
}

/** Marges des contenus d'onglet : barres système + barre de navigation flottante. */
@Composable
fun tabContentPadding(extraTop: Int = 8): PaddingValues {
    val sys = WindowInsets.systemBars.asPaddingValues()
    val dir = LocalLayoutDirection.current
    return PaddingValues(
        start = 20.dp + sys.calculateStartPadding(dir),
        end = 20.dp + sys.calculateEndPadding(dir),
        top = sys.calculateTopPadding() + extraTop.dp,
        bottom = sys.calculateBottomPadding() + 112.dp,
    )
}

/** Marges des écrans secondaires (sans barre de navigation). */
@Composable
fun screenContentPadding(): PaddingValues {
    val sys = WindowInsets.safeDrawing.asPaddingValues()
    val dir = LocalLayoutDirection.current
    return PaddingValues(
        start = 20.dp + sys.calculateStartPadding(dir),
        end = 20.dp + sys.calculateEndPadding(dir),
        top = sys.calculateTopPadding() + 8.dp,
        bottom = sys.calculateBottomPadding() + 24.dp,
    )
}

/** Actions de navigation offertes aux écrans. */
class AppNavigator(private val nav: NavHostController) {
    fun tab(tab: Tab) = nav.navigate(tab.route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
    fun studioNew(type: WidgetType) = nav.navigate(Routes.studioNew(type))
    fun studioInstance(id: Int) = nav.navigate(Routes.studioInstance(id))
    fun studioSaved(id: Long) = nav.navigate(Routes.studioSaved(id))
    fun builder(id: Long?) = nav.navigate(Routes.builder(id))
    fun feature(type: WidgetType, appWidgetId: Int? = null) = nav.navigate(Routes.feature(type, appWidgetId))
    fun permissions() = nav.navigate(Routes.PERMISSIONS)
    fun weather() = nav.navigate(Routes.WEATHER)
    fun privacy() = nav.navigate(Routes.PRIVACY)
    fun back() { nav.popBackStack() }
}

@Composable
private fun MainShell(settings: AppSettings, pendingDeepLink: DeepLink?, onDeepLinkConsumed: () -> Unit) {
    val nav = rememberNavController()
    val navigator = remember(nav) { AppNavigator(nav) }
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val currentTab = Tab.entries.firstOrNull { it.route == route }
    val reduce = settings.reduceMotion

    LaunchedEffect(pendingDeepLink) {
        val link = pendingDeepLink ?: return@LaunchedEffect
        nav.navigate(link.route) { launchSingleTop = true }
        onDeepLinkConsumed()
    }

    Box(Modifier.fillMaxSize()) {
        NavHost(
            navController = nav,
            startDestination = Tab.HOME.route,
            modifier = Modifier.fillMaxSize(),
            enterTransition = { if (reduce) EnterTransition.None else fadeIn(tween(220)) },
            exitTransition = { if (reduce) ExitTransition.None else fadeOut(tween(160)) },
            popEnterTransition = { if (reduce) EnterTransition.None else fadeIn(tween(220)) },
            popExitTransition = { if (reduce) ExitTransition.None else fadeOut(tween(160)) },
        ) {
            composable(Tab.HOME.route) { HomeScreen(navigator) }
            composable(Tab.EXPLORE.route) { ExploreScreen(navigator) }
            composable(Tab.CREATE.route) { CreateScreen(navigator) }
            composable(Tab.MINE.route) { MyWidgetsScreen(navigator) }
            composable(Tab.SETTINGS.route) { SettingsScreen(navigator) }

            composable(Routes.STUDIO_NEW, listOf(navArgument("type") { type = NavType.StringType })) { e ->
                val type = WidgetType.fromId(e.arguments?.getString("type").orEmpty())
                if (type == null) LaunchedEffect(Unit) { navigator.back() }
                else WidgetStudioScreen(StudioTarget.New(type), onBack = navigator::back)
            }
            composable(Routes.STUDIO_INSTANCE, listOf(navArgument("id") { type = NavType.IntType })) { e ->
                WidgetStudioScreen(StudioTarget.Instance(e.arguments?.getInt("id") ?: -1), onBack = navigator::back)
            }
            composable(Routes.STUDIO_SAVED, listOf(navArgument("id") { type = NavType.LongType })) { e ->
                WidgetStudioScreen(StudioTarget.Saved(e.arguments?.getLong("id") ?: -1L), onBack = navigator::back)
            }
            composable(Routes.BUILDER, listOf(navArgument("id") { type = NavType.LongType })) { e ->
                val id = e.arguments?.getLong("id")?.takeIf { it > 0 }
                WidgetBuilderScreen(id, onBack = navigator::back)
            }
            composable(
                Routes.FEATURE,
                listOf(navArgument("type") { type = NavType.StringType }, navArgument("widgetId") { type = NavType.IntType }),
            ) { e ->
                val type = WidgetType.fromId(e.arguments?.getString("type").orEmpty())
                val widgetId = e.arguments?.getInt("widgetId")?.takeIf { it > 0 }
                if (type == null) LaunchedEffect(Unit) { navigator.back() }
                else FeatureHost(type, widgetId, navigator)
            }
            composable(Routes.PERMISSIONS) { PermissionsScreen(onBack = navigator::back) }
            composable(Routes.WEATHER) { WeatherSetupScreen(onBack = navigator::back) }
            composable(Routes.PRIVACY) { PrivacyAboutScreen(onBack = navigator::back) }
        }

        if (currentTab != null) {
            GlassBottomBar(
                current = currentTab,
                onSelect = navigator::tab,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

/** Colonne secondaire standard : barre de statut + marges. */
@Composable
fun ScreenColumn(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().statusBarsPadding()) { content() }
}
