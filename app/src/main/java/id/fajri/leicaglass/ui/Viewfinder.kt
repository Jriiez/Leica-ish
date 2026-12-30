package id.fajri.leicaglass.ui

import android.content.Intent
import android.graphics.ImageDecoder
import android.view.SurfaceView
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import id.fajri.leicaglass.Kit
import id.fajri.leicaglass.model.*
import id.fajri.leicaglass.storage.Saved
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.*

@Composable
fun CameraScreen(kit: Kit, audio: () -> Unit) {
    var panel by remember { mutableStateOf<Panel?>(null) }
    var fromGrid by remember { mutableStateOf(false) }
    var dial by remember { mutableStateOf(false) }
    val pref = kit.prefs
    val info = kit.info
    val guard = kit.power.stage(pref.glass)
    val video = kit.mode.video
    val format = info.format ?: pref.video
    val full = info.fullRes && !video
    fun open(target: Panel) {
        if (kit.busy) return
        dial=false
        fromGrid=panel==Panel.QUICK && target!=Panel.QUICK
        panel=target
    }
    fun close() { panel=null;fromGrid=false }
    fun back() { if (fromGrid) { panel=Panel.QUICK;fromGrid=false } else close() }
    LaunchedEffect(pref.prefer60,guard) { kit.camera.preferFast(pref.prefer60 && guard==0) }
    LaunchedEffect(kit.mode,info.front,full) { dial=false }
    BackHandler(enabled=panel!=null || dial || kit.recording) {
        when { panel!=null -> back(); kit.recording -> kit.stop(); else -> dial=false }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).navigationBarsPadding()) {
        val screenW=maxWidth
        val screenH=maxHeight
        val landscape=screenW>screenH
        val ratio=when {
            video -> format.aspect
            kit.mode==Mode.XPAN -> 24f/65f
            full -> .75f
            else -> pref.frame.aspect(minOf(screenW,screenH)/maxOf(screenW,screenH))
        }
        val a=if (landscape) 1f/ratio else ratio
        val w=minOf(screenW,screenH*a)
        val h=w/a
        val gap=(screenH-h).coerceAtLeast(0.dp)
        val origin=when {
            landscape -> gap/2
            video && format.gate==Gate.WIDE -> (gap-50.dp).coerceIn(0.dp,screenH*.125f)
            kit.mode==Mode.XPAN -> gap
            else -> (gap*.52f).coerceAtMost(screenH*.205f)
        }
        val shutterH=96.dp
        val dockH=54.dp
        val shutterY=screenH-dockH-shutterH/2
        val barY=if (landscape) 38.dp else (screenH*.148f).coerceAtLeast(48.dp)
        val zoomBase=if (landscape) screenH-55.dp else minOf(origin+h,shutterY-46.dp)
        val dialBottom=if(video) minOf(origin+h,screenH-dockH) else zoomBase
        val zoomY=zoomBase-19.dp
        val dialWidth=if (landscape) minOf(w,420.dp) else w
        val arcHeight=minOf(dialWidth*.348f,h*.50f)
        val sideY=if (landscape) minOf(origin+h-24.dp,zoomY) else minOf(zoomY-39.dp,shutterY-100.dp)
        val sideX=if (landscape && (screenW-w)/2<84.dp) (105.dp-(screenW-w)/2).coerceAtLeast(31.dp)
            else minOf(31.dp,w*.12f)
        val scene=Scene(
            if(full) Grade(bypass=true,grain=0f,vignette=0f) else pref.grade.copy(
                portrait=kit.mode==Mode.PORTRAIT,night=kit.mode==Mode.NIGHT,video=video,
                cinema=kit.mode==Mode.CINE,flat=video && pref.flat,cube=kit.cube),
            kit.power.effective(pref.glass),a,kit.displayDegrees,pref.zebras,pref.peaking,guard>0,
            pref.histogram,pref.assist,full)
        val density=LocalDensity.current
        SideEffect {
            kit.gpu.scene=scene
            with(density) {
                kit.gpu.arc=if(dial && panel==null) floatArrayOf(w.toPx()/2,
                    (dialBottom-origin-arcHeight+dialWidth*.64f).toPx(),dialWidth.toPx()*.64f,(dialBottom-origin).toPx())
                    else FloatArray(4)
                // The two floating assist buttons sample the same live GL backdrop.
                val radius=16.dp.toPx()
                val y=(sideY-origin).toPx()
                val x=sideX.toPx()
                kit.gpu.top=if(panel==null) floatArrayOf(x,y,2*radius,2*radius) else FloatArray(4)
                kit.gpu.zoom=if(panel==null) floatArrayOf(w.toPx()-x,y,2*radius,2*radius) else FloatArray(4)
            }
        }
        val swipe=Modifier.pointerInput(kit) {
            var distance=0f
            detectHorizontalDragGestures(onDragStart={distance=0f},onDragEnd={
                if (abs(distance)>44.dp.toPx() && !dial && panel==null) kit.swipe(distance)
            }) { change,dx -> change.consume();distance+=dx }
        }
        Box(Modifier.align(Alignment.TopCenter).offset(y=origin).size(w,h).clipToBounds().then(swipe)) {
            AndroidView(factory={context ->
                SurfaceView(context).apply {
                    holder.setFormat(android.graphics.PixelFormat.RGBA_8888)
                    holder.addCallback(kit.gpu)
                }
            },modifier=Modifier.fillMaxSize().onGloballyPositioned {
                val pos=it.positionOnScreen()
                kit.gpu.previewOrigin=Span(pos.x,pos.y)
            })
            CompositionLayer(kit) { dial=false }
            if (!info.ready && !kit.recording) WaitCamera(kit,Modifier.align(Alignment.Center))
            val flash=remember { Animatable(0f) }
            LaunchedEffect(kit.pulse) {
                if(kit.pulse!=0) { flash.snapTo(.62f);flash.animateTo(0f,tween(145)) }
            }
            Box(Modifier.fillMaxSize().background(Color.Black.copy(flash.value)))
        }
        if (origin<barY+20.dp)
            Box(Modifier.fillMaxWidth().height(barY+42.dp).background(Brush.verticalGradient(listOf(
                Color.Black.copy(.46f),Color.Transparent))))
        if (panel==null) {
            if (origin+h > screenH-shutterH-dockH) Box(Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth().height(shutterH+dockH+25.dp).background(Brush.verticalGradient(listOf(
                    Color.Transparent,Color.Black.copy(.24f),Color.Black))))
            if (!full) ZoomDial(kit,dial,{dial=it},{open(Panel.DEBUG)},arcHeight,minOf(174.dp,w-10.dp),
                Modifier.align(Alignment.TopCenter).offset { IntOffset(0,(if(dial) dialBottom-arcHeight else zoomY-21.dp).roundToPx()) }
                    .width(dialWidth))
            val dx=sideX
            Row(Modifier.align(Alignment.TopCenter).offset(y=sideY-22.dp)
                .width(w).padding(horizontal=(dx-22.dp).coerceAtLeast(0.dp)),
                horizontalArrangement=Arrangement.SpaceBetween) {
                @Composable fun Assist(name:String,icon:Symbol,on:Boolean,action:()->Unit) {
                    Box(Modifier.size(44.dp).semantics { contentDescription=name }
                        .clip(CircleShape).clickable(!kit.processing,role=Role.Button,onClick=action),
                        contentAlignment=Alignment.Center) {
                        Box(Modifier.size(32.dp).clip(CircleShape)
                            .background(Color.Black.copy(.19f)).border(.85.dp,Hairline,CircleShape),contentAlignment=Alignment.Center) {
                            Glyph(icon,Gold,Modifier.size(16.dp),!on)
                        }
                    }
                }
                Assist("Makro atau AF tengah",Symbol.MACRO,info.macro) { kit.camera.macro() }
                Assist("Panduan bingkai",Symbol.SCAN,true) { open(Panel.GUIDE) }
            }
            if (landscape) {
                ShutterBar(kit,Modifier.align(Alignment.CenterEnd).padding(end=6.dp)
                    .width(88.dp).height(minOf(200.dp,screenH)),rail=true) { open(Panel.QUICK) }
                ModeDock(kit,Modifier.align(Alignment.BottomCenter).widthIn(max=372.dp)
                    .fillMaxWidth().height(dockH))
            } else Column(Modifier.align(Alignment.BottomCenter).widthIn(max=464.dp).fillMaxWidth().padding(horizontal=12.dp)) {
                ShutterBar(kit,Modifier.fillMaxWidth().height(shutterH)) { open(Panel.QUICK) }
                ModeDock(kit,Modifier.fillMaxWidth().height(dockH))
            }
        }
        if (!kit.recording) ToolRow(kit,::open,Modifier.align(Alignment.TopCenter).offset(y=barY-24.dp)
            .width(minOf(240.dp,screenW-12.dp)).height(48.dp))
        Box(Modifier.align(Alignment.TopCenter).offset(y=if(landscape) 2.dp else (barY-56.dp).coerceAtLeast(34.dp))) {
            when {
                kit.recording -> RecordingClock(kit.recordStart)
                info.stackSize>1 -> BadgeText("TAHAN  ·  ${info.stackIndex}/${info.stackSize}")
                info.locked -> BadgeText("AE/AF LOCK")
                info.rawActive -> BadgeText("RAW + JPEG")
                full -> BadgeText("${info.mp} MP  ·  JPEG")
                kit.mode==Mode.XPAN -> BadgeText("XPAN  ·  65:24")
                video && !kit.audio -> Text("SENYAP",color=Color.White.copy(.68f),fontSize=9.sp,letterSpacing=1.sp)
            }
        }
        if(guard>0) Row(Modifier.align(Alignment.TopEnd).padding(end=15.dp,top=44.dp).clip(CircleShape)
            .background(Color.Black.copy(.6f)).clickable {open(Panel.GLASS)}.padding(6.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Glyph(Symbol.GUARD,Gold,Modifier.size(14.dp))
            Text("  ${kit.power.battery}%",color=Gold,fontSize=10.sp)
        }
        Panels(kit,panel,fromGrid,audio,::open,::back,::close)
    }
    kit.preview?.let { Preview(it,kit) }
}


@Composable
private fun WaitCamera(kit: Kit, modifier: Modifier) {
    var retry by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) { delay(2400); retry=true }
    Column(modifier,horizontalAlignment=Alignment.CenterHorizontally) {
        if (retry) {
            Text("Belum ada pratinjau",color=Color.White,fontSize=14.sp)
            TextButton(onClick={ retry=false;attempt++;kit.camera.retry() }) { Text("Coba lagi") }
        }
    }
}
@Composable
private fun BadgeText(text: String) {
    Text(text,Modifier.background(Gold,RoundedCornerShape(5.dp)).padding(horizontal=8.dp,vertical=4.dp),
        color=Color.Black,fontWeight=FontWeight.Bold,fontSize=10.sp,letterSpacing=.5.sp)
}
@Composable
private fun CompositionLayer(kit: Kit, clear: () -> Unit) {
    var focus by remember(kit.info.front,kit.info.ready) { mutableStateOf<Offset?>(null) }
    var stamp by remember { mutableIntStateOf(0) }
    var showEV by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(stamp,kit.info.locked) {
        if (!kit.info.locked) { delay(2800); focus = null; showEV=false }
        else { delay(1800); showEV=false }
    }
    var sample by remember { mutableStateOf(Meter()) }
    val show = kit.prefs.histogram && !kit.recording && kit.power.stage(kit.prefs.glass)==0
    val assist = kit.prefs.assist && !kit.recording && kit.power.stage(kit.prefs.glass)==0
    LaunchedEffect(show,assist) {
        while (show || assist) {
            sample=kit.gpu.meter
            delay(270)
        }
    }
    val bounce = remember { Animatable(1f) }
    LaunchedEffect(stamp) { bounce.snapTo(1.38f);bounce.animateTo(1f,tween(185)) }
    val point = rememberUpdatedState<(Offset,Boolean,IntSize)->Unit> { pos, lock, size ->
        if (kit.info.ready && !kit.processing) {
            clear()
            focus=pos
            stamp++
            if (lock) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            kit.camera.meter(pos.x/size.width,pos.y/size.height,lock)
        }
    }
    Box(Modifier.fillMaxSize()
        .pointerInput(Unit) {
            detectTapGestures(onLongPress={ point.value(it,true,size) },onTap={ point.value(it,false,size) })
        }
        .pointerInput(Unit) {
            var initial = 0f
            var offset = 0f
            detectVerticalDragGestures(onDragStart={ initial=kit.info.ev;offset=0f;showEV=true;stamp++ }) { change, delta ->
                change.consume()
                offset -= delta/85.dp.toPx()
                kit.camera.expose(initial+offset)
            }
        }) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if(kit.prefs.grid) for(i in 1..2) {
                val ink=Color.White.copy(.32f)
                drawLine(ink,Offset(0f,h*i/3),Offset(w,h*i/3),.55.dp.toPx())
                drawLine(ink,Offset(w*i/3,0f),Offset(w*i/3,h),.55.dp.toPx())
            }
            if(kit.prefs.corners || assist) {
                val pad=10.dp.toPx()
                val leg=13.dp.toPx()
                val target=sample.spot.takeIf { assist }
                val area=if(target!=null) Rect(w*target.x-w*.142f,h*target.y-h*.141f,
                    w*target.x+w*.142f,h*target.y+h*.141f) else Rect(pad,pad,w-pad,h-pad)
                for(i in listOf(-1,1)) for(j in listOf(-1,1)) {
                    val c=area.center+Offset(i*area.width/2,j*area.height/2)
                    val ink=Gold.copy(.8f)
                    drawLine(ink,c,c-Offset(i*leg,0f),1.25.dp.toPx(),StrokeCap.Round)
                    drawLine(ink,c,c-Offset(0f,j*leg),1.25.dp.toPx(),StrokeCap.Round)
                }
            }
            if(show && sample.bins.isNotEmpty()) {
                val bw=100.dp.toPx()
                val bh=46.dp.toPx()
                val start=Offset(14.dp.toPx(),h*.21f)
                drawRoundRect(Color.Black.copy(.52f),start,Size(bw,bh),CornerRadius(8.dp.toPx()))
                val peak=sample.bins.max().coerceAtLeast(1)
                sample.bins.forEachIndexed { index,n ->
                    val pos=start+Offset((index+2)*bw/52,bh*.9f)
                    drawLine(Color.White.copy(.9f),pos,pos-Offset(0f,.8f*bh*sqrt(n.toFloat()/peak)),bw/56)
                }
            }
            val angle = kit.horizon
            if (kit.prefs.level && angle != null && abs(angle) <= 22f) {
                val ok = abs(angle)<1.3f
                val line = if (ok) Gold else Color.White.copy(.8f)
                val dx = 35.dp.toPx()
                val thick = 1.5.dp.toPx()
                drawLine(line,center-Offset(dx*1.5f,0f),center-Offset(dx,0f),thick)
                drawLine(line,center+Offset(dx,0f),center+Offset(dx*1.5f,0f),thick)
                rotate(-angle) { drawLine(line,center-Offset(dx*.88f,0f),center+Offset(dx*.88f,0f),thick) }
            }
            focus?.let { point ->
                val ink = if (kit.info.focusOk == false) Red else Gold
                val half = 32.dp.toPx()*bounce.value
                val leg = 14.dp.toPx()
                for (i in listOf(-1,1)) for (j in listOf(-1,1)) {
                    val corner = point+Offset(i*half,j*half)
                    drawLine(ink,corner,corner-Offset(i*leg,0f),1.45.dp.toPx())
                    drawLine(ink,corner,corner-Offset(0f,j*leg),1.45.dp.toPx())
                }
                val x = if (point.x+half*2 < w) point.x + half*1.52f else point.x-half*1.52f
                val ev = kit.info.ev
                val stop = if (ev >= 0) kit.info.maxEV else -kit.info.minEV
                drawLine(ink.copy(.55f),Offset(x,point.y-half),Offset(x,point.y+half),.9.dp.toPx())
                drawCircle(ink,4.dp.toPx(),Offset(x,point.y-half*ev/stop.coerceAtLeast(.1f)))
            }
        }
        if (showEV) Box(Modifier.align(Alignment.Center).offset(y=56.dp)) {
            BadgeText(String.format(Locale.US,"EV  %+.1f",kit.info.ev))
        }
    }
}

@Composable
private fun Preview(saved: Saved, kit: Kit) {
    val context = LocalContext.current
    Dialog(onDismissRequest={kit.preview=null},properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding(),contentAlignment=Alignment.Center) {
            if (saved.type.startsWith("video")) {
                AndroidView(factory={ c -> VideoView(c).apply { setVideoURI(saved.uri)
                    setOnPreparedListener { it.isLooping=true;start() } } },
                    modifier=Modifier.fillMaxWidth(),onRelease={ it.stopPlayback() })
            } else {
                var image by remember(saved) { mutableStateOf(saved.thumb?.asImageBitmap()) }
                LaunchedEffect(saved) {
                    image = withContext(Dispatchers.IO) {
                        runCatching {
                            val source = ImageDecoder.createSource(context.contentResolver,saved.uri)
                            ImageDecoder.decodeBitmap(source) { d,i,_ ->
                                d.setTargetSampleSize(maxOf(1,maxOf(i.size.width,i.size.height)/1600))
                            }.asImageBitmap()
                        }.getOrNull()
                    } ?: saved.thumb?.asImageBitmap()
                }
                image?.let { Image(it,"Pratinjau",Modifier.fillMaxSize()) }
            }
            Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(18.dp),
                horizontalArrangement=Arrangement.SpaceBetween) {
                FilledTonalIconButton(onClick={kit.preview=null}) { Glyph(Symbol.CLOSE,Color.White) }
                FilledTonalButton(onClick={
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(saved.uri,saved.type)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.onFailure { kit.message("Galeri tidak ditemukan") }
                }) { Text("Buka di galeri") }
            }
        }
    }
}
