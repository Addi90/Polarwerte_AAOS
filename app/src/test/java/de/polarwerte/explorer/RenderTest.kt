package de.polarwerte.explorer

import android.graphics.Bitmap
import androidx.compose.runtime.remember
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[33], qualifiers="w800dp-h1280dp-mdpi")
class RenderTest {
    @get:Rule(order = 0) val host = ComposeHost()
    @get:Rule(order = 1) val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun restrictedDrivingView() {
        val context = ui.activity
        val rows = dials(CarTab.LIMITS, demoMeasurements, demoRows(0), 0)
        val panel = Panel(CarTab.LIMITS, rows, "Demo", false)
        val restricted = panelTemplate(context, panel) { Assert.fail() }.pane
        Assert.assertEquals(4, restricted.rows.size)
        val text = restricted.rows.flatMap { it.texts }.joinToString()
        for (value in listOf("-92,4 kW", "126 kW","225 kW","29,4 °C","64,8 %","68 %")) {
            Assert.assertTrue(text, value in text)
        }
        Assert.assertTrue(restricted.actions.isEmpty())
        val parked = panelTemplate(context, panel.copy(parked = true)) { Assert.fail() }.pane
        Assert.assertEquals(listOf("Alle Werte", "Batteriekarte"), parked.actions.map { it.title?.toString() })
    }

    @Test fun tabsEmphasizeReadingsAndHideParkedActions() {
        for (tab in CarTab.entries) {
            val rows = dials(tab, demoMeasurements, demoRows(0), 0)
            val empty = dials(tab, emptyList(), emptyList(), 0)
            Assert.assertEquals(rows.map { it.label }, empty.map { it.label })
            val panel = Panel(tab, rows, "Demo", false)
            val screen = tabbedPanel(ui.activity, panel, {}, valueFirst = true, open = { Assert.fail() })
            Assert.assertEquals(tab.name, screen.activeTabContentId)
            Assert.assertEquals(4, screen.tabs.size)
            val list = screen.tabContents!!.template as androidx.car.app.model.ListTemplate
            val cells = list.singleList!!.items.map { it as androidx.car.app.model.Row }
            Assert.assertEquals(rows.size, cells.size)
            Assert.assertTrue(cells.size <= 6)
            Assert.assertTrue(cells.all { it.image != null && it.onClickDelegate == null })
            Assert.assertEquals(rows.map { it.reading }, cells.map { it.title?.toString() })
            Assert.assertEquals(rows.map { it.label }, cells.map { it.texts.first().toString() })
            val live = instrumentList(ui.activity, panel.copy(dials = empty), valueFirst = false) { Assert.fail() }
            Assert.assertEquals(rows.map { it.label },
                live.singleList!!.items.map { (it as androidx.car.app.model.Row).title?.toString() })
            val parked = instrumentList(ui.activity, panel.copy(parked = true), valueFirst = true) { Assert.fail() }
            Assert.assertTrue(parked.singleList!!.items.takeLast(2).all {
                (it as androidx.car.app.model.Row).onClickDelegate != null
            })
            Assert.assertEquals(rows.size + 2, parked.singleList!!.items.size)
        }
    }

    @Test fun winterExampleSwitchesBetweenRadarAndEnergy() {
        ui.setContent {
            val context = LocalContext.current
            PolarTheme { Dashboard(DashboardPage.ENERGY,true,demoRows(0),"","",remember { BleProbe(context) },{},{},{},{},{}) }
        }
        ui.onNodeWithText("Akku wird vermutlich erwärmt").assertExists()
        ui.onNodeWithText("Energiedetektiv").performClick()
        ui.onNodeWithText("1,45 kW").assertExists()
        ui.onNodeWithText("Vorkonditionierung").performClick()
        ui.onNodeWithText("+36 kW").assertExists()
    }

    @Test fun portraitDemo() {
        ui.setContent {
            val context = LocalContext.current
            PolarTheme { Dashboard(DashboardPage.OVERVIEW,true,demoRows(0),"","",remember { BleProbe(context) },{},{},{},{},{}) }
        }
        ui.waitForIdle()
        val bitmap = ui.runOnIdle {
            val view = ui.activity.window.decorView
            Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }
        Assert.assertTrue(bitmap.height > bitmap.width)
        val file = File("build/reports/${System.getProperty("polar.variant")}/portrait.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
    }
}
