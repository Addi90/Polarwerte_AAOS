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
        var opened = false
        ui.setContent {
            val context = LocalContext.current
            var page by remember { mutableStateOf(DashboardPage.OVERVIEW) }
            var demo by remember { mutableStateOf(false) }
            val probe = remember { BleProbe(context) }
            PolarTheme {
                Dashboard(page, demo, if (demo) demoRows(0) else emptyList(), "Offline", "",
                    probe, { page = it }, { demo = !demo }, {}, {}, { exported = it }, { opened = true })
            }
        }
        ui.onNodeWithText("Max. Laden").assertIsDisplayed()
        ui.onNodeWithText("Max. Fahren").assertIsDisplayed()
        ui.onNodeWithText("Akkuleistung").assertIsDisplayed()
        ui.onNodeWithText("Akku-Temp.").assertIsDisplayed()
        ui.onNodeWithContentDescription("Menü").performClick()
        ui.onNodeWithText("Geräte suchen").assertIsDisplayed()
        ui.onNodeWithText("Demo starten").performClick()
        ui.onNodeWithText("Geräte suchen").assertDoesNotExist()
        ui.onNodeWithContentDescription("Schließen").performClick()
        ui.onNodeWithText("126 kW").assertIsDisplayed()
        ui.onNodeWithText("225 kW").assertIsDisplayed()
        ui.onNodeWithText("-92,4 kW").assertIsDisplayed()
        ui.onNodeWithText("29,4 °C").assertIsDisplayed()
        ui.onNode(hasScrollAction()).performScrollToNode(hasText("Leistungsverlauf"))
        ui.onNodeWithText("Leistungsverlauf").assertIsDisplayed()
        ui.onNodeWithText("2 min").assertIsSelected()
        ui.onNodeWithText("5 min").performClick().assertIsSelected()
        ui.onNodeWithText("61 Messpunkte", substring = true).performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Batterie").performClick()
        ui.onNodeWithText("Hochvolt-Akku").assertIsDisplayed()
        ui.onNodeWithText("Batteriekarte").performClick()
        ui.onNodeWithText("26 mV").assertIsDisplayed()
        ui.onNodeWithText("3746–3761 mV").assertIsDisplayed()
        ui.onAllNodesWithText("3746 mV").onFirst().assertIsDisplayed()
        ui.onNodeWithText("3772 mV").assertIsDisplayed()
        ui.onNodeWithText("Maximum").performClick()
        ui.onNodeWithText("Zellgruppe 24").assertIsDisplayed()
        ui.onNodeWithText("Temperatur").performClick()
        ui.onNodeWithText("11,5 °C").assertIsDisplayed()
        ui.onNodeWithText("21,3–27,4 °C").assertIsDisplayed()
        ui.onNodeWithText("Zellspreizung").assertDoesNotExist()
        ui.onNodeWithContentDescription("Batterie").performClick()
        ui.onNodeWithText("Hochvolt-Akku").assertIsDisplayed()
        ui.onNodeWithText("Fahrt").performClick()
        ui.onNodeWithText("Fahransicht").performClick()
        Assert.assertTrue(opened)
        ui.onNodeWithText("Kilometerstand").assertIsDisplayed()
        ui.onNodeWithText("Drehmoment vorn").assertIsDisplayed()
        ui.onNodeWithContentDescription("Menü").performClick()
        ui.onNodeWithText("Diagnose").performClick()
        ui.onNodeWithText("OBD2").assertIsDisplayed()
        ui.onNodeWithText("Export").performClick()
        ui.onNodeWithText("JSON speichern").performClick()
        Assert.assertTrue(exported)
        ui.onNodeWithText("Verbindung").performClick()
        ui.onNodeWithText("Zum Fahrzeug").performClick()
        ui.onNodeWithText("Export").performClick()
        ui.onNodeWithText("Noch keine Signale.").assertIsDisplayed()
    }
}
