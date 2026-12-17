package com.glass.widgets.device

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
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

    @Test fun navigateAllTabsAndCapture() {
        compose.waitForIdle()
        // Premier lancement : passer la présentation si elle est affichée.
        if (compose.onAllNodes(hasText("Passer")).fetchSemanticsNodes().isNotEmpty()) {
            shot("0_presentation")
            compose.onNode(hasText("Passer")).performClick()
        }
        compose.onNodeWithTag("bottom_bar").assertExists()
        shot("1_accueil")
        compose.onNodeWithTag("tab_explore").performClick(); shot("2_explorer")
        compose.onNodeWithTag("tab_create").performClick(); shot("3_creer")
        compose.onNodeWithTag("tab_mine").performClick(); shot("4_mes_widgets")
        compose.onNodeWithTag("tab_settings").performClick(); shot("5_parametres")
        compose.onNodeWithTag("tab_home").performClick()
        compose.onNodeWithTag("home_list").assertExists()
    }
}
