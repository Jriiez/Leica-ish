package id.jristudio.leicaish.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.SurfaceTexture
import android.view.TextureView
import android.view.ViewTreeObserver
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import id.jristudio.leicaish.Kit
import id.jristudio.leicaish.gpu.SheetRect
import kotlinx.coroutines.delay

/** TextureView kedua berbagi EGL dan tekstur kamera. Tidak ada glReadPixels per frame.
 * Posisi absolut diperbarui saat sheet bergerak, termasuk geser interaktif pada Dialog.
 */
@Composable
internal fun LiveGlass(kit: Kit, modifier: Modifier, radius:Float=28f) {
    val corner=rememberUpdatedState(radius)
    AndroidView(modifier=modifier,factory={ ctx ->
        object: TextureView(ctx), TextureView.SurfaceTextureListener, ViewTreeObserver.OnPreDrawListener {
            val xy = IntArray(2)
            init { surfaceTextureListener = this; isOpaque = true }
            override fun onAttachedToWindow() {
                super.onAttachedToWindow()
                viewTreeObserver.addOnPreDrawListener(this)
            }
            override fun onDetachedFromWindow() {
                if (viewTreeObserver.isAlive) viewTreeObserver.removeOnPreDrawListener(this)
                super.onDetachedFromWindow()
            }
            override fun onPreDraw(): Boolean {
                getLocationOnScreen(xy)
                val rect = kit.gpu.sheetRect
                if (rect.x != xy[0] || rect.y != xy[1] || rect.width != width || rect.height != height || rect.radius!=corner.value)
                    kit.gpu.sheetRect = SheetRect(xy[0],xy[1],width,height,corner.value)
                return true
            }
            override fun onSurfaceTextureAvailable(st: SurfaceTexture,w: Int,h: Int) {
                onPreDraw()
                kit.gpu.attachPanel(st)
            }
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture,w: Int,h: Int) { onPreDraw() }
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                kit.gpu.detachPanel(st)
                return false
            }
        }
    })
}

@Composable
internal fun CameraInfo(kit: Kit, initial: Boolean = false) {
    val context = LocalContext.current
    val info = kit.info
    var expanded by remember { mutableStateOf(initial) }
    var transform by remember { mutableStateOf(kit.gpu.transformInfo) }
    var backend by remember { mutableStateOf(kit.gpu.backend) }
    LaunchedEffect(expanded) {
        while (expanded) {
            backend=kit.gpu.backend
            transform = kit.gpu.transformInfo+"\n"+kit.gpu.videoReport
            delay(350)
        }
    }
    val report = "Leica-ish 0.7.0 · Camera2\nBackend: $backend\n${info.route}\n$transform\n${info.diagnostic}"
    Column(Modifier.fillMaxWidth().padding(vertical=10.dp)
        .background(Color(0x4c101114),RoundedCornerShape(18.dp))
        .border(1.dp,Color.White.copy(.18f),RoundedCornerShape(18.dp)).padding(14.dp)) {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical=6.dp),
            horizontalArrangement=Arrangement.SpaceBetween) {
            Text("Camera Info / Debug",color=Gold,fontWeight=FontWeight.SemiBold,fontSize=15.sp)
            Text(if (expanded) "Tutup" else "Rincian",color=Color.White,fontSize=13.sp)
        }
        Text("Backend: $backend",fontSize=13.sp,lineHeight=19.sp,color=Gold)
        Text(info.route,fontSize=13.sp,lineHeight=18.sp,color=Color.White)
        if (expanded) {
            Text("Target ${info.fps} fps · RAW ${if (info.raw) "tersedia" else "nonaktif"}",
                fontSize=12.sp,color=Gold)
            TextButton(onClick={
                context.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("Camera Info",report))
                kit.message("Diagnostik disalin")
            }) { Text("Salin laporan") }
            SelectionContainer {
                Text("$transform\n\n${info.diagnostic}",fontFamily=FontFamily.Monospace,
                    fontSize=12.sp,lineHeight=18.sp,color=Color(0xfff1f2f4))
            }
            HorizontalDivider(Modifier.padding(vertical=10.dp),color=Color.White.copy(.22f))
            Text(if (info.numeric) "Probe otomatis · Camera2" else "Probe tambahan dinonaktifkan",fontSize=13.sp)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                TextButton(onClick={kit.camera.retry(!info.numeric)}) {
                    Text(if (info.numeric) "Matikan probe" else "Aktifkan probe")
                }
                TextButton(onClick={kit.camera.retry()}) { Text("Pindai ulang") }
            }
            if (info.routes>0 && !info.front) {
                OutlinedButton(onClick={kit.camera.tryOtherRoute()},enabled=info.ready && !kit.busy) {
                    Text(if (info.zoom < 1f && info.routes > 1) "Coba metode berikutnya" else "Uji ultra lebar")
                }
            }
            Text("Rasio yang sesuai belum membuktikan lensa berganti. Periksa ID fisik dan bandingkan bidang pandang dari posisi yang sama.",
                color=Color(0xffd8dde0),fontSize=12.sp,lineHeight=17.sp)
        }
    }
}
