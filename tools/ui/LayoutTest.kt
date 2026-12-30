@file:Suppress("UNCHECKED_CAST")
package id.fajri.leicaglass
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.material3.*
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import android.graphics.Bitmap
import id.fajri.leicaglass.ui.*
import id.fajri.leicaglass.model.*
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.RobolectricTestRunner
import org.junit.*
import org.junit.runner.RunWith
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], qualifiers="w393dp-h873dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LayoutTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    fun save(name: String) {
        compose.waitForIdle()
        compose.runOnIdle {
            val view = compose.activity.window.decorView.rootView
            val bmp = Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bmp))
            File(name+".png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG,95,it) }
        }
    }
    @Test fun capture() {
        val kit=Kit(ApplicationProvider.getApplicationContext())
        kit.encode=true
        val data=LensInfo(ready=true,minZoom=.6f,maxZoom=8f,flash=true,raw=true,switchable=true,
            minEV=-2f,maxEV=2f,format=VideoSpec(),
            capabilities=Features(videos=Formats.candidates,stabilizers=listOf(Stabilizer.OFF,Stabilizer.OIS),
                hdr=true,macro=true,autoFocus=true,fullMp=50))
        Kit::class.java.getDeclaredField("info\$delegate").apply {
            isAccessible=true
            (get(kit) as androidx.compose.runtime.MutableState<LensInfo>).value=data
        }
        compose.setContent { MaterialTheme(colorScheme=darkColorScheme(primary=Gold)) { CameraScreen(kit) {} } }
        fun label(id:String)=compose.onNodeWithText(id)
        fun icon(id:String)=compose.onNodeWithContentDescription(id)
        fun press(id:String) { label(id).performClick();compose.waitForIdle() }
        fun hit(id:String) { icon(id).performClick();compose.waitForIdle() }
        try {
            label("FOTO").assertIsDisplayed()
            save("v4-photo")
            icon("Zoom").performTouchInput { longClick(center,durationMillis=680L) }
            compose.waitForIdle()
            save("v4-arc")
            icon("Zoom").assert(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
                androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo))
            icon("Zoom").performTouchInput { swipeLeft() }
            hit("Kontrol cepat")
            label("TENTANG").assertIsDisplayed()
            save("v4-grid")
            press("Ubah")
            press("GAYA")
            press("GLASS")
            Assert.assertTrue(kit.prefs.order.contains("GLASS,FILTER,STYLE"))
            press("Reset")
            press("GLASS")
            label("Surface Tuner").assertIsDisplayed()
            save("v4-glass")
            press("Biasa")
            press("Classic Glass")
            Assert.assertEquals(Finish.CLASSIC,kit.prefs.glass.finish)
            press("Liquid Glass")
            Assert.assertEquals(Finish.LIQUID,kit.prefs.glass.finish)
            press("Biasa")
            press("Solid Matte")
            Assert.assertEquals(Finish.MATTE,kit.prefs.glass.finish)
            press("Liquid Glass")
            hit("Kembali ke grid")
            press("FILTER")
            press("Leica Vivid")
            Assert.assertEquals(Look.VIVID,kit.prefs.grade.look)
            hit("Kembali ke grid")
            press("PENGATURAN")
            press("Camera Info / Debug")
            label("Salin laporan").assertExists()
            label("Aktifkan probe").assertExists()
            press("Selesai")
            hit("Rasio foto")
            press("1:1")
            Assert.assertEquals(Frame.SQUARE,kit.prefs.frame)
            press("VIDEO")
            Assert.assertEquals(Mode.VIDEO,kit.mode)
            save("v4-video")
            hit("Resolusi video")
            label("FORMAT").assertIsDisplayed()
            save("v4-format")
            press("4K")
            Assert.assertEquals(Quality.UHD,kit.prefs.video.quality)
            press("FAKE LOG")
            Assert.assertTrue(kit.prefs.flat)
            label("True LOG").assertIsNotEnabled()
            hit("Tutup")
            for(b in listOf("Rasio video","LOG","LUT")) {
                hit(b)
                label("FORMAT").assertIsDisplayed()
                hit("Tutup")
            }
            press("SINEMATIK")
            Assert.assertEquals(Mode.CINE,kit.mode)
            for(mode in Mode.entries.drop(1)) {
                press(mode.label)
                Assert.assertEquals(mode,kit.mode)
            }
            save("v4-night")
        } finally { kit.camera.destroy() }
    }
    @Test @Config(sdk=[34], qualifiers="w873dp-h393dp-land-xxhdpi") fun landscape() {
        val kit=Kit(ApplicationProvider.getApplicationContext())
        kit.encode=true
        val data=LensInfo(ready=true,minZoom=.5f,maxZoom=8f,flash=true,raw=true,switchable=true,
            minEV=-2f,maxEV=2f,format=VideoSpec(),
            capabilities=Features(ultraStop=.5f,tele=listOf(2.5f),recordBounds=ZoomBounds(.5f,8f),videos=Formats.candidates,stabilizers=listOf(Stabilizer.OFF,Stabilizer.OIS),
                hdr=true,macro=true,autoFocus=true,fullMp=50))
        Kit::class.java.getDeclaredField("info\$delegate").apply {
            isAccessible=true
            (get(kit) as androidx.compose.runtime.MutableState<LensInfo>).value=data
        }
        compose.setContent { MaterialTheme(colorScheme=darkColorScheme(primary=Gold)) { CameraScreen(kit) {} } }
        fun label(id:String)=compose.onNodeWithText(id)
        fun icon(id:String)=compose.onNodeWithContentDescription(id)
        fun press(id:String) { label(id).performClick();compose.waitForIdle() }
        fun hit(id:String) { icon(id).performClick();compose.waitForIdle() }
        try {
            label("FOTO").assertIsDisplayed()
            Assert.assertTrue(kit.gpu.scene.aspect>1f)
            save("v4-landscape")
            icon("Zoom 0,5×").assertIsDisplayed()
            icon("Zoom 2,5×").assertIsDisplayed()
            press("VIDEO")
            Assert.assertTrue(kit.gpu.scene.aspect>1f)
            hit("Resolusi video")
            label("FORMAT").assertIsDisplayed()
            save("v4-land-format")
            hit("Tutup")
            icon("Zoom").performTouchInput { longClick(center,durationMillis=670) }
            compose.waitForIdle()
            save("v4-land-dial")
        } finally { kit.camera.destroy() }
    }
    @Test fun identity() {
        val activity=compose.activity
        val icon=activity.getDrawable(R.mipmap.ic_launcher)
        Assert.assertTrue(icon is android.graphics.drawable.AdaptiveIconDrawable)
        val bmp=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888)
        icon!!.setBounds(0,0,256,256)
        icon.draw(android.graphics.Canvas(bmp))
        Assert.assertEquals(0,android.graphics.Color.alpha(bmp.getPixel(0,0)))
        Assert.assertEquals(255,android.graphics.Color.alpha(bmp.getPixel(128,128)))
        File("v4-icon.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG,100,it) }
        compose.setContent { MaterialTheme(colorScheme=darkColorScheme(primary=Gold)) { PermissionView({}, {}) } }
        compose.onNodeWithText("Leica-ish").assertIsDisplayed()
        compose.onNodeWithText("Izinkan kamera").assertIsDisplayed()
        save("v4-permission")
    }
}
