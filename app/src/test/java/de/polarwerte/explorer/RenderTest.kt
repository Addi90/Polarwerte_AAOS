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
