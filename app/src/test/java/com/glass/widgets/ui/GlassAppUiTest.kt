package com.glass.widgets.ui

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTouchHeightIsAtLeast
import androidx.compose.ui.test.assertTouchWidthIsAtLeast
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.glass.widgets.core.data.AppSettings
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.ThemeMode
import com.glass.widgets.ui.common.PlaceholderWidgetPreview
import com.glass.widgets.ui.shell.DeepLink
import com.glass.widgets.ui.shell.GlassAppRoot
import com.glass.widgets.ui.shell.IsDarkThemeKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GlassAppUiTest {
    @get:Rule val compose = createComposeRule()

    private fun launch(services: FakeUiServices, link: DeepLink? = null) {
        compose.setContent {
            GlassAppRoot(services, link, onDeepLinkConsumed = {}, preview = PlaceholderWidgetPreview)
        }
        compose.waitForIdle()
    }

    @Test fun onboardingCanBeSkippedThenMainNavigationAppears() {
        val s = FakeUiServices(AppSettings(onboardingDone = false, reduceMotion = true))
        launch(s)
        compose.onNodeWithText("Des widgets en verre").assertIsDisplayed()
        compose.onNodeWithText("Suivant").performClick()
        compose.onNodeWithText("À votre style").assertIsDisplayed()
        compose.onNodeWithText("Passer").performClick()
        compose.waitForIdle()
        assertTrue(s.settings.value.onboardingDone)
        compose.onNodeWithTag("bottom_bar").assertIsDisplayed()
    }

    @Test fun bottomBarNavigatesBetweenAllTabs() {
        launch(FakeUiServices())
        compose.onNodeWithTag("home_list").assertIsDisplayed()
        compose.onNodeWithTag("tab_home").assertIsSelected()

        compose.onNodeWithTag("tab_explore").performClick()
        compose.onNodeWithTag("explore_list").assertIsDisplayed()
        compose.onNodeWithTag("tab_explore").assertIsSelected()

        compose.onNodeWithTag("tab_create").performClick()
        compose.onNodeWithTag("create_list").assertIsDisplayed()
        compose.onNodeWithText("Aucune composition").assertIsDisplayed()

        compose.onNodeWithTag("tab_mine").performClick()
        compose.onNodeWithTag("mine_list").assertIsDisplayed()

        compose.onNodeWithTag("tab_settings").performClick()
        compose.onNodeWithTag("settings_list").assertIsDisplayed()

        compose.onNodeWithTag("tab_home").performClick()
        compose.onNodeWithTag("home_list").assertIsDisplayed()
    }

    @Test fun exploreSearchFiltersCatalog() {
        launch(FakeUiServices())
        compose.onNodeWithTag("tab_explore").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("bus")
        compose.waitForIdle()
        compose.onNodeWithTag("explore_list").performScrollToNode(hasTestTag("explore_count"))
        compose.onNodeWithTag("explore_count").assertTextEquals("1 widget")
        compose.onNodeWithTag("explore_list").performScrollToNode(hasTestTag("explore_card_smart_transport"))
        compose.onNodeWithTag("explore_card_smart_transport").assertIsDisplayed()
    }

    @Test fun exploreFavoriteAndPinFromCard() {
        val s = FakeUiServices()
        launch(s)
        compose.onNodeWithTag("tab_explore").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("pomodoro")
        compose.onNodeWithTag("explore_list").performScrollToNode(hasTestTag("explore_card_focus"))
        compose.onNodeWithText("Ajouter Focus aux favoris", useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertEquals(setOf("focus"), s.settings.value.favoriteTypes)
        compose.onNodeWithText("Ajouter à l'écran d'accueil").performClick()
        assertEquals(WidgetType.FOCUS, s.pinRequests.single().first)
    }

    @Test fun pinNotSupportedShowsOneUiInstructions() {
        val s = FakeUiServices().apply { pinSupported = false }
        launch(s)
        compose.onNodeWithTag("tab_explore").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("pomodoro")
        compose.onNodeWithTag("explore_list").performScrollToNode(hasTestTag("explore_card_focus"))
        compose.onNodeWithText("Ajouter à l'écran d'accueil").performClick()
        compose.onNodeWithText("Touchez « Widgets ».", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Compris").performClick()
    }

    @Test fun touchTargetsAreLargeEnough() {
        launch(FakeUiServices())
        com.glass.widgets.ui.shell.Tab.entries.forEach {
            compose.onNodeWithTag("tab_${it.route}").assertTouchHeightIsAtLeast(56.dp).assertTouchWidthIsAtLeast(48.dp)
        }
        compose.onNodeWithTag("tab_create").performClick()
        compose.onNodeWithText("Nouvelle composition").assertTouchHeightIsAtLeast(48.dp)
    }

    @Test fun themeSelectorSwitchesAppTheme() {
        val s = FakeUiServices(AppSettings(onboardingDone = true, reduceMotion = true, themeMode = ThemeMode.LIGHT))
        launch(s)
        compose.onNodeWithTag("app_root").assert(SemanticsMatcher.expectValue(IsDarkThemeKey, false))
        compose.onNodeWithTag("tab_settings").performClick()
        compose.onNodeWithText("Sombre").performClick()
        compose.waitForIdle()
        assertEquals(ThemeMode.DARK, s.settings.value.themeMode)
        compose.onNodeWithTag("app_root").assert(SemanticsMatcher.expectValue(IsDarkThemeKey, true))
        compose.onNodeWithText("Clair").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("app_root").assert(SemanticsMatcher.expectValue(IsDarkThemeKey, false))
    }

    @Test fun homeRecommendsCitySetupWhenWeatherNotConfigured() {
        launch(FakeUiServices())
        compose.onNodeWithTag("home_list").performScrollToNode(hasTestTag("rec_weather"))
        compose.onNodeWithText("Choisir ma ville").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Choisir une ville", ignoreCase = true).assertIsDisplayed()
    }

    @Test fun featureDeepLinkWithoutRegisteredScreenShowsFallback() {
        launch(FakeUiServices(), DeepLink.Feature(WidgetType.MEMORIES, 12))
        compose.onNodeWithText("Personnaliser ce widget").assertIsDisplayed()
        compose.onAllNodesWithText("Memories").fetchSemanticsNodes().isNotEmpty().let(::assertTrue)
    }
}
