package de.polarwerte.explorer

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.platform.LocalContext
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[33], qualifiers="w800dp-h1280dp")
class ExplorerTest {
    @get:Rule(order = 0) val host = ComposeHost()
    @get:Rule(order = 1) val ui = createComposeRule()

    @Test fun demoTabsAndExport() {
        var exported = false
        ui.setContent {
            val context = LocalContext.current
            var page by remember { mutableIntStateOf(0) }
            var demo by remember { mutableStateOf(false) }
            Explorer(page,demo,if (demo) demoRows(0) else emptyList(),"Offline","",
                remember { BleProbe(context) },{ page=it },{ demo=!demo },{},{},{ exported=it })
        }
        ui.onNodeWithText("Demo starten").performClick()
        ui.onNodeWithText("54,32 kWh").assertIsDisplayed()
        ui.onNodeWithText("Explorer").performClick()
        ui.onNodeWithText("EV_BATTERY_LEVEL",substring=true).assertIsDisplayed()
        ui.onNodeWithText("BLE").performClick()
        ui.onNodeWithText("Geräte suchen").assertIsDisplayed()
        ui.onNodeWithText("Export").performClick()
        ui.onNodeWithText("JSON speichern").performClick()
        Assert.assertTrue(exported)
        ui.onNodeWithText("Zum Fahrzeug").performClick()
        ui.onNodeWithText("Noch keine Signale.").assertIsDisplayed()
    }
}
