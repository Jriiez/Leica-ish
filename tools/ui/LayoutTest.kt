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
            save("v8-photo")
            press("LEICA AUTH")
            label("LEICA VIBR").assertIsDisplayed()
            press("LEICA VIBR")
            label("STYLE ORIG").assertIsDisplayed()
            press("STYLE ORIG")
            Assert.assertEquals(Look.AUTHENTIC,kit.prefs.grade.look)
            icon("Zoom").performTouchInput { longClick(center,durationMillis=680L) }
            compose.waitForIdle()
            save("v8-arc")
            icon("Zoom").assert(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
                androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo))
            icon("Zoom").performTouchInput { swipeLeft() }
            hit("Kontrol cepat")
            label("EKSPOSUR").assertIsDisplayed()
            save("v8-grid")
            press("SETELAN")
            label("Pengaturan").assertIsDisplayed()
            save("v8-settings")
            press("Kisi (Grid)")
            Assert.assertTrue(kit.prefs.grid)
            label("Waterpas (Level)").performTouchInput {
                swipe(center.copy(x=width-145f),center.copy(x=width-63f),durationMillis=340)
            }
            compose.waitForIdle()
            Assert.assertTrue(kit.prefs.level)
            press("Rekam Video")
            label("• 1080p").assertIsDisplayed().assertIsSelected()
            save("v8-video-settings")
            press("Laju bingkai otomatis")
            Assert.assertFalse(kit.prefs.options.autoRate)
            hit("Pengaturan utama")
            press("Format")
            label("HDR10+").assertIsNotEnabled()
            press("Format gambar")
            press("HEIF")
            Assert.assertTrue(kit.prefs.options.heif)
            press("Pengkodean video")
            press("HEVC")
            Assert.assertTrue(kit.prefs.options.hevc)
            hit("Pengaturan utama")
            press("Pertahankan Pengaturan")
            press("Mode kamera")
            Assert.assertTrue(kit.prefs.options.rememberMode)
            hit("Pengaturan utama")
            label("Watermark").performScrollTo().performClick()
            compose.waitForIdle()
            save("v8-marks")
            compose.onAllNodesWithText("Liquid Glass")[1].performScrollTo().performClick()
            compose.waitForIdle()
            Assert.assertEquals(Template.GLASS,kit.prefs.mark.template)
            Assert.assertTrue(kit.prefs.watermark)
            icon("Kebulatan").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) {it(.4f)}
            compose.waitForIdle()
            Assert.assertEquals(.4f,kit.prefs.mark.round,.01f)
            save("v8-watermark")
            hit("Kembali")
            hit("Kembali ke kamera")
            press("LIVE")
            hit("Aktifkan Live")
            icon("Durasi Klip").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) {it(21f)}
            compose.waitForIdle()
            Assert.assertTrue(kit.motion)
            Assert.assertEquals(21,kit.prefs.live.tenths)
            label("Super").assertDoesNotExist()
            save("v8-live")
            hit("Matikan Live")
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
            save("v8-style")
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
            label("LIQUID GLASS").assertIsDisplayed()
            save("v8-glass")
            press("iOS 26")
            Assert.assertEquals(CameraUi.IOS26,kit.prefs.glass.ui)
            press("Buram")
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
            save("v8-video")
            hit("Kontrol cepat")
            label("STABILISASI").assertIsDisplayed()
            press("STABILISASI")
            label("EIS Standar").assertDoesNotExist()
            label("Super").assertDoesNotExist()
            label("OIS").assertIsDisplayed()
            fun result(lens:LensInfo)=compose.runOnIdle {
                val field=Kit::class.java.getDeclaredField("info\$delegate")
                field.isAccessible=true
                (field.get(kit) as androidx.compose.runtime.MutableState<LensInfo>).value=lens
            }
            val full=data.copy(capabilities=data.capabilities.copy(stabilizers=Stabilizer.entries.toList(),previewEis=true))
            result(full)
            label("EIS Standar").assertIsDisplayed()
            label("Super").assertIsDisplayed()
            label("OIS: Belum dilaporkan").assertIsDisplayed()
            result(full.copy(oisActive=true))
            label("OIS: Aktif").assertIsDisplayed()
            save("v9-stabilization")
            hit("Kembali")
            result(data.copy(capabilities=data.capabilities.copy(stabilizers=listOf(Stabilizer.OFF))))
            label("STABILISASI").assertDoesNotExist()
            result(full.copy(stabilizer=Stabilizer.EIS))
            save("v9-quick-video")
            press("FORMAT")
            label("LAJU BINGKAI").assertIsDisplayed()
            press("60")
            Assert.assertEquals(60,kit.prefs.video.fps)
            result(full.copy(format=kit.prefs.video,sensorRate=29.5f))
            label("• 60").assertIsSelected()
            save("v8-format")
            press("4K")
            Assert.assertEquals(Quality.UHD,kit.prefs.video.quality)
            Assert.assertEquals(60,kit.prefs.video.fps)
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
            save("v8-night")
        } finally { kit.shutdown();kit.camera.destroy() }
    }
    @Test fun persistentOptions() {
        val app=ApplicationProvider.getApplicationContext<android.app.Application>()
        val store=SettingsStore(app)
        val prefs=Preferences(mark=MarkStyle(Template.GLASS,.81f,.73f,.42f),live=LiveOptions(19,LiveStab.SUPER),
            glass=Glass(tint=.2f,ui=CameraUi.IOS26),grade=Grade(style=Style.RICH,tone=-.58f,warmth=.13f,look=Look.MONO,strength=.62f),
            options=StudioOptions(heif=true,hevc=true,trackingPhoto=true,trackingVideo=true,shutter=Shutter.TWO,
                tags=false,center=true,band=Band.HZ50,dim=true,mirror=false,mm=35,autoRate=false,volume=Volume.ZOOM,
                rememberMode=true,lastMode=Mode.VIDEO))
        store.save(prefs)
        Assert.assertEquals(prefs,SettingsStore(app).load())
    }
    @Test fun rendersAllTemplatesAndAngles() {
        val signatures=mutableSetOf<Int>()
        for(template in Template.entries) for(angle in listOf(0,90,180,270)) {
            val bmp=Bitmap.createBitmap(432,300,Bitmap.Config.ARGB_8888)
            bmp.eraseColor(android.graphics.Color.DKGRAY)
            id.jristudio.leicaish.storage.Watermarks.draw(bmp,
                id.jristudio.leicaish.storage.Shot(Scene(),angle,true,time=0L,style=MarkStyle(template)))
            val pixels=IntArray(432*300)
            bmp.getPixels(pixels,0,432,0,0,432,300)
            Assert.assertTrue(pixels.any{it!=android.graphics.Color.DKGRAY})
            if(angle==0) signatures.add(pixels.contentHashCode())
            bmp.recycle()
        }
        Assert.assertEquals(14,signatures.size)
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
            save("v8-landscape")
            icon("Zoom 0,5×").assertIsDisplayed()
            icon("Zoom 2,5×").assertIsDisplayed()
            press("VIDEO")
            Assert.assertTrue(kit.gpu.scene.aspect>1f)
            hit("Resolusi video")
            label("FORMAT").assertIsDisplayed()
            save("v8-land-format")
            hit("Tutup")
            icon("Zoom").performTouchInput { longClick(center,durationMillis=670) }
            compose.waitForIdle()
            save("v8-land-dial")
        } finally { kit.camera.destroy() }
    }
    @Test @Config(sdk=[30],qualifiers="w320dp-h680dp-xhdpi") fun translucentAndroid11() {
        val kit=Kit(ApplicationProvider.getApplicationContext())
        kit.encode=true
        val data=LensInfo(ready=true,format=VideoSpec(),
            capabilities=Features(videos=Formats.candidates,stabilizers=listOf(Stabilizer.OFF,Stabilizer.EIS)))
        Kit::class.java.getDeclaredField("info\$delegate").apply {
            isAccessible=true
            (get(kit) as androidx.compose.runtime.MutableState<LensInfo>).value=data
        }
        kit.select(Mode.VIDEO)
        try {
            compose.setContent {
                MaterialTheme(colorScheme=darkColorScheme(primary=Gold)) {
                    CameraScreen(kit) {}
                }
            }
            compose.onNodeWithContentDescription("Kontrol cepat").performClick()
            compose.onNodeWithText("STABILISASI").assertIsDisplayed().performClick()
            compose.onNodeWithText("EIS Standar").assertIsDisplayed()
            compose.onNodeWithText("Super").assertDoesNotExist()
            compose.onNodeWithText("OIS: Belum dilaporkan").assertDoesNotExist()
            save("v9-api30")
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
        File("v8-icon.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG,100,it) }
        compose.setContent { MaterialTheme(colorScheme=darkColorScheme(primary=Gold)) { PermissionView({}, {}) } }
        compose.onNodeWithText("Leica-ish").assertIsDisplayed()
        compose.onNodeWithText("Izinkan kamera").assertIsDisplayed()
        save("v8-permission")
    }
}
