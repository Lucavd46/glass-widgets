package com.glass.widgets.device

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.glass.widgets.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Parcours réel des 5 onglets de l'application sur l'appareil, avec captures. */
@RunWith(AndroidJUnit4::class)
class AppNavigationDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
        compose.waitForIdle()
        DeviceTestSupport.save(compose.onRoot().captureToImage().asAndroidBitmap(), "app", name)
    }

    private fun exists(m: SemanticsMatcher) = compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()

    @Test fun navigateAllTabsAndCapture() {
        // Les préférences sont lues de façon asynchrone (DataStore) : au tout début, l'écran n'affiche que le fond.
        // On attend donc la présentation (premier lancement) ou la barre de navigation.
        compose.waitUntil(15_000) { exists(hasText("Passer")) || exists(hasTestTag("bottom_bar")) }
        if (exists(hasText("Passer"))) {
            shot("0_presentation")
            compose.onNode(hasText("Passer")).performClick()
        }
        compose.waitUntil(15_000) { exists(hasTestTag("bottom_bar")) }
        compose.onNodeWithTag("bottom_bar").assertExists()
        shot("1_accueil")
        compose.onNodeWithTag("tab_explore").performClick(); shot("2_explorer")
        compose.onNodeWithTag("tab_create").performClick(); shot("3_creer")
        compose.onNodeWithTag("tab_mine").performClick(); shot("4_mes_widgets")
        compose.onNodeWithTag("tab_settings").performClick(); shot("5_parametres")
        compose.onNodeWithTag("tab_home").performClick()
        compose.waitUntil(10_000) { exists(hasTestTag("home_list")) }
        compose.onNodeWithTag("home_list").assertExists()
    }
}
