@file:Suppress("UNCHECKED_CAST")
package id.jristudio.leicaish
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.material3.*
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import android.graphics.Bitmap
import id.jristudio.leicaish.ui.*
import id.jristudio.leicaish.model.*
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
                heif=true,hevc=Formats.candidates,faceFocus=true,hdr=true,macro=true,autoFocus=true,fullMp=50))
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
            save("v7-photo")
            press("LEICA AUTH")
            label("LEICA VIBR").assertIsDisplayed()
            press("LEICA VIBR")
            label("STYLE ORIG").assertIsDisplayed()
            press("STYLE ORIG")
            Assert.assertEquals(Look.AUTHENTIC,kit.prefs.grade.look)
            icon("Zoom").performTouchInput { longClick(center,durationMillis=680L) }
            compose.waitForIdle()
            save("v7-arc")
            icon("Zoom").assert(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
                androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo))
            icon("Zoom").performTouchInput { swipeLeft() }
            hit("Kontrol cepat")
            label("EKSPOSUR").assertIsDisplayed()
            save("v7-grid")
            press("SETELAN")
            label("Setelan kamera").assertIsDisplayed()
            save("v7-settings")
            label("Video").performTouchInput { click() }
            compose.mainClock.advanceTimeBy(650)
            compose.waitForIdle()
            save("v7-tab")
            label("HDR10+").assertExists()
            press("Foto")
            compose.waitForIdle()
            press("Watermark")
            Assert.assertTrue(kit.prefs.watermark)
            press("Fokus pelacakan gerakan")
            Assert.assertTrue(kit.prefs.options.trackingPhoto)
            press("Format gambar")
            press("HEIF")
            Assert.assertTrue(kit.prefs.options.heif)
            press("Video")
            save("v7-video-settings")
            label("HDR10+").assertIsNotEnabled()
            press("Laju bingkai otomatis")
            Assert.assertFalse(kit.prefs.options.autoRate)
            press("Pengkodean video")
            press("HEVC")
            Assert.assertTrue(kit.prefs.options.hevc)
            press("Umum")
            save("v7-general")
            press("Perekaman AOD")
            Assert.assertTrue(kit.prefs.options.dim)
            press("Garis bantu")
            press("Tanda tengah")
            Assert.assertTrue(kit.prefs.options.center)
            hit("Kembali")
            hit("Kembali")
            press("FILTER")
            press("Leica Vibrant")
            Assert.assertEquals(Look.VIVID,kit.prefs.grade.look)
            hit("Kembali")
            press("GAYA")
            label("STANDAR").assertIsDisplayed()
            icon("Kartu gaya").performTouchInput {
                swipe(center.copy(x=width*.79f),center.copy(x=width*.21f),durationMillis=550)
            }
            compose.waitForIdle()
            Assert.assertEquals(Style.RICH,kit.prefs.grade.style)
            save("v7-style")
            icon("TONA").performTouchInput { click(center.copy(x=width*.82f)) }
            compose.mainClock.advanceTimeBy(550)
            compose.waitForIdle()
            Assert.assertTrue(kit.prefs.grade.tone>0)
            hit("Intensitas Leica")
            icon("Intensitas Leica").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) {it(.4f)}
            Assert.assertEquals(.4f,kit.prefs.grade.strength,.01f)
            hit("Kembali")
            hit("Tutup gaya")
            hit("Kontrol cepat")
            press("Lainnya")
            press("Ubah")
            press("GAYA")
            press("GLASS")
            Assert.assertTrue(kit.prefs.order.contains("GLASS,FILTER,STYLE"))
            press("Reset")
            press("GLASS")
            label("Surface Tuner").assertIsDisplayed()
            save("v7-glass")
            press("Biasa")
            press("Classic Glass")
            Assert.assertEquals(Finish.CLASSIC,kit.prefs.glass.finish)
            press("Liquid Glass")
            Assert.assertEquals(Finish.LIQUID,kit.prefs.glass.finish)
            hit("Kembali")
            press("ASPEK")
            press("1:1")
            Assert.assertEquals(Frame.SQUARE,kit.prefs.frame)
            label("FOTO").assertIsDisplayed()
            label("FOTO").performTouchInput { swipeRight() }
            compose.waitForIdle()
            Assert.assertEquals(Mode.VIDEO,kit.mode)
            save("v7-video")
            hit("Kontrol cepat")
            label("AKSI").assertIsDisplayed()
            save("v7-quick-video")
            press("FORMAT")
            label("LAJU BINGKAI").assertIsDisplayed()
            save("v7-format")
            press("4K")
            Assert.assertEquals(Quality.UHD,kit.prefs.video.quality)
            press("Lanjutan")
            press("FAKE LOG")
            Assert.assertTrue(kit.prefs.flat)
            label("True LOG").assertIsNotEnabled()
            press("Selesai")
            hit("Resolusi video")
            hit("Tutup")
            press("SINEMATIK")
            Assert.assertEquals(Mode.CINE,kit.mode)
            press("SLO-MO")
            Assert.assertEquals(Mode.SLOW,kit.mode)
            for(mode in Mode.entries.drop(1)) {
                press(mode.label)
                Assert.assertEquals(mode,kit.mode)
            }
            save("v7-night")
        } finally { kit.shutdown();kit.camera.destroy() }
    }
    @Test fun persistentOptions() {
        val app=ApplicationProvider.getApplicationContext<android.app.Application>()
        val store=SettingsStore(app)
        val prefs=Preferences(grade=Grade(style=Style.RICH,tone=-.58f,warmth=.13f,look=Look.MONO,strength=.62f),
            options=StudioOptions(heif=true,hevc=true,trackingPhoto=true,trackingVideo=true,shutter=Shutter.TWO,
                tags=false,center=true,band=Band.HZ50,dim=true,mirror=false,mm=35,autoRate=false,volume=Volume.ZOOM,
                rememberMode=true,lastMode=Mode.VIDEO))
        store.save(prefs)
        Assert.assertEquals(prefs,SettingsStore(app).load())
    }
    @Test fun gallery() {
        val app=ApplicationProvider.getApplicationContext<android.app.Application>()
        val kit=Kit(app)
        try {
            val shadow=org.robolectric.Shadows.shadowOf(app)
            for(type in listOf("image/jpeg","image/heic","video/mp4")) {
                val uri=android.net.Uri.parse("content://media/external/file/125")
                kit.last=id.jristudio.leicaish.storage.Saved(uri,type,null)
                kit.openGallery()
                val intent=shadow.nextStartedActivity
                Assert.assertEquals(android.content.Intent.ACTION_VIEW,intent.action)
                Assert.assertEquals(uri,intent.data)
                Assert.assertEquals(type,intent.type)
                Assert.assertTrue(intent.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION!=0)
            }
            kit.last=id.jristudio.leicaish.storage.Saved(android.net.Uri.parse("file:///bad"),"image/jpeg",null)
            kit.openGallery()
            Assert.assertNull(shadow.nextStartedActivity)
        } finally {kit.shutdown();kit.camera.destroy()}
    }
    @Test @Config(sdk=[34], qualifiers="w873dp-h393dp-land-xxhdpi") fun landscape() {
        val kit=Kit(ApplicationProvider.getApplicationContext())
        kit.encode=true
        val data=LensInfo(ready=true,minZoom=.5f,maxZoom=8f,flash=true,raw=true,switchable=true,
            minEV=-2f,maxEV=2f,format=VideoSpec(),
            capabilities=Features(ultraStop=.5f,tele=listOf(2.5f),recordBounds=ZoomBounds(.5f,8f),videos=Formats.candidates,stabilizers=listOf(Stabilizer.OFF,Stabilizer.OIS),
                heif=true,hevc=Formats.candidates,faceFocus=true,hdr=true,macro=true,autoFocus=true,fullMp=50))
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
            save("v7-landscape")
            icon("Zoom 0,5×").assertIsDisplayed()
            icon("Zoom 2,5×").assertIsDisplayed()
            press("VIDEO")
            Assert.assertTrue(kit.gpu.scene.aspect>1f)
            hit("Resolusi video")
            label("FORMAT").assertIsDisplayed()
            save("v7-land-format")
            hit("Tutup")
            icon("Zoom").performTouchInput { longClick(center,durationMillis=670) }
            compose.waitForIdle()
            save("v7-land-dial")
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
        File("v7-icon.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG,100,it) }
        compose.setContent { MaterialTheme(colorScheme=darkColorScheme(primary=Gold)) { PermissionView({}, {}) } }
        compose.onNodeWithText("Leica-ish").assertIsDisplayed()
        compose.onNodeWithText("Izinkan kamera").assertIsDisplayed()
        save("v7-permission")
    }
}
