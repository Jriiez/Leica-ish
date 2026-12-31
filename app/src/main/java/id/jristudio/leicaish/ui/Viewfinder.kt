package id.jristudio.leicaish.ui

import android.view.SurfaceView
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import id.jristudio.leicaish.Kit
import id.jristudio.leicaish.model.*
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.*

@Composable
fun CameraScreen(kit: Kit, audio: () -> Unit) {
    var panel by remember { mutableStateOf<Panel?>(null) }
    val history=remember { mutableStateListOf<Panel>() }
    val settingsTab=remember { mutableIntStateOf(0) }
    var dial by remember { mutableStateOf(false) }
    val pref = kit.prefs
    val info = kit.info
    val guard = kit.power.stage(pref.glass)
    val video = kit.mode.video
    val format = info.format ?: pref.video
    val full = info.fullRes && !video
    val nativeHdr=video && kit.mode!=Mode.SLOW && pref.options.hdrPlus && format in info.capabilities.hdrPlus
    fun open(target: Panel) {
        if(kit.busy || panel==target) return
        dial=false
        if(target==Panel.CAMERA) settingsTab.intValue=0
        panel?.let { history.add(it) }
        panel=target
    }
    fun close() { panel=null;history.clear() }
    fun back() {
        if(panel==Panel.CAMERA && settingsTab.intValue!=0) settingsTab.intValue=0
        else panel=history.removeLastOrNull()
    }
    SideEffect {
        kit.controlsCovered=panel!=null && panel!=Panel.LOOKS
        kit.camera.hot=kit.power.thermal>=android.os.PowerManager.THERMAL_STATUS_MODERATE
        kit.gpu.settingsVisible=panel==Panel.CAMERA
        kit.gpu.dimDisplay=kit.dimmed
    }
    val liveActive=kit.motion && !video && !full && kit.mode!=Mode.NIGHT && kit.encode
    LaunchedEffect(liveActive,pref.live,panel==Panel.CAMERA) {
        kit.camera.live(pref.live.takeIf {liveActive})
        kit.gpu.enableLive(liveActive && panel!=Panel.CAMERA)
    }
    LaunchedEffect(pref.prefer60,guard) { kit.camera.preferFast(pref.prefer60 && guard==0) }
    LaunchedEffect(kit.mode,info.front,full) { dial=false }
    BackHandler(enabled=panel!=null || dial || kit.recording || kit.countdown>0) {
        when { kit.countdown>0 -> kit.cancelTimer();panel!=null -> back(); kit.recording -> kit.stop(); else -> dial=false }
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
            else -> (gap*.42f).coerceAtMost(screenH*.166f)
        }
        val shutterH=96.dp
        val dockH=54.dp
        val shutterY=screenH-dockH-shutterH/2
        val barY=if (landscape) 38.dp else (screenH*.12f).coerceAtLeast(48.dp)
        val zoomBase=if (landscape) screenH-55.dp else minOf(origin+h,shutterY-46.dp)
        val dialBottom=if(video) minOf(origin+h,screenH-dockH) else zoomBase
        val zoomY=zoomBase-19.dp
        val dialWidth=if (landscape) minOf(w,420.dp) else w
        val arcHeight=minOf(dialWidth*.348f,h*.50f)
        val scene=Scene(
            if(full || nativeHdr) Grade(bypass=true,grain=0f,vignette=0f) else pref.grade.copy(
                portrait=kit.mode==Mode.PORTRAIT,night=kit.mode==Mode.NIGHT,video=video,
                ultra=info.zoom<1f && !info.front,
                cinema=kit.mode==Mode.CINE,flat=video && pref.flat,cube=kit.cube),
            kit.power.effective(pref.glass),a,kit.displayDegrees,pref.zebras,pref.peaking,guard>0,
            pref.histogram,pref.assist,full,pref.options.mirror)
        val density=LocalDensity.current
        val empty=remember { FloatArray(4) }
        val arc=remember(w,dialBottom,origin,arcHeight,dialWidth,density) {
            with(density) { floatArrayOf(w.toPx()/2,(dialBottom-origin-arcHeight+dialWidth*.64f).toPx(),
                dialWidth.toPx()*.64f,(dialBottom-origin).toPx()) }
        }
        SideEffect {
            kit.gpu.scene=scene
            kit.gpu.arc=if(dial && panel==null) arc else empty
            kit.gpu.top=empty
            kit.gpu.zoom=empty
        }
        val view=LocalView.current
        val enabledPinch=rememberUpdatedState(panel==null && !full && !kit.processing)
        var multiTouch by remember { mutableStateOf(false) }
        val capabilities=kit.info.capabilities
        val limits=capabilities.recordBounds.takeIf {kit.recording}
        val pinchStops=rememberUpdatedState(remember(capabilities.ultraStop,capabilities.tele,info.minZoom,info.maxZoom,limits) {
            capabilities.stops(limits?.low ?: info.minZoom,limits?.high ?: info.maxZoom)
        })
        val pinch=Modifier.pointerInput(kit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
                multiTouch=false
                var ratio=kit.info.zoom
                do {
                    val event=awaitPointerEvent(PointerEventPass.Initial)
                    if(enabledPinch.value && event.changes.count { it.pressed }>=2) {
                        if(!multiTouch) { ratio=kit.info.zoom; multiTouch=true }
                        val bounds=kit.info.capabilities.recordBounds.takeIf { kit.recording }
                        val lo=bounds?.low ?: kit.info.minZoom
                        val hi=bounds?.high ?: kit.info.maxZoom
                        val change=event.calculateZoom()
                        if(change.isFinite() && change>0f && change!=1f) {
                            val next=(ratio*change).coerceIn(lo,hi)
                            if (next!=ratio) {
                                val major=pinchStops.value.any { (ratio<it && next>=it) || (ratio>it && next<=it) }
                                if (major || (Dial.position(next)/.056f).roundToInt()!=(Dial.position(ratio)/.056f).roundToInt())
                                    kit.zoomPulse.tick(view,major)
                                kit.camera.setZoom(next)
                                ratio=next
                            }
                        }
                    }
                    if (multiTouch) event.changes.forEach { it.consume() }
                } while(event.changes.any { it.pressed })
            }
        }
        val swipe=Modifier.pointerInput(kit) {
            var distance=0f
            detectHorizontalDragGestures(onDragStart={distance=0f},onDragEnd={
                if (!multiTouch && abs(distance)>44.dp.toPx() && !dial && panel==null) kit.swipe(distance)
            }) { change,dx -> change.consume();distance+=dx }
        }
        Box(Modifier.align(Alignment.TopCenter).offset(y=origin).size(w,h).clipToBounds().then(pinch).then(swipe)) {
            AndroidView(factory={context ->
                SurfaceView(context).apply {
                    holder.setFormat(android.graphics.PixelFormat.RGBA_8888)
                    holder.addCallback(kit.gpu)
                }
            },modifier=Modifier.fillMaxSize().onGloballyPositioned {
                val pos=it.positionOnScreen()
                kit.gpu.previewOrigin=Span(pos.x,pos.y)
            })
            if(panel==null) CompositionLayer(kit) { dial=false }
            if (!info.ready && !kit.recording) WaitCamera(kit,Modifier.align(Alignment.Center))
            val flash=remember { Animatable(0f) }
            LaunchedEffect(kit.pulse) {
                if(kit.pulse!=0) { flash.snapTo(.62f);flash.animateTo(0f,tween(145)) }
            }
            if(flash.value>0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(flash.value)))
            if(panel==Panel.LOOKS) StyleDeck(kit,Modifier.fillMaxSize())
        }
        if (origin<barY+20.dp)
            Box(Modifier.fillMaxWidth().height(barY+42.dp).background(Brush.verticalGradient(listOf(
                Color.Black.copy(.46f),Color.Transparent))))
        if (panel==null) {
            if (origin+h > screenH-shutterH-dockH) Box(Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth().height(shutterH+dockH+25.dp).background(Brush.verticalGradient(listOf(
                    Color.Transparent,Color.Black.copy(.24f),Color.Black))))
            if (!full) ZoomDial(kit,dial,{dial=it},{open(Panel.DEBUG)},arcHeight,minOf(209.dp,w-10.dp),
                Modifier.align(Alignment.TopCenter).offset { IntOffset(0,(if(dial) dialBottom-arcHeight else zoomY-21.dp).roundToPx()) }
                    .width(dialWidth))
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
        if(panel==Panel.LOOKS) {
            val action={close()}
            if(landscape) ShutterBar(kit,Modifier.align(Alignment.CenterEnd).width(88.dp).height(95.dp),true,true,action)
            Column(Modifier.align(Alignment.BottomCenter).widthIn(max=430.dp).fillMaxWidth()
                .padding(horizontal=20.dp,vertical=5.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                if(!landscape) ShutterBar(kit,Modifier.height(86.dp).fillMaxWidth(),false,true,action)
                StyleDock(kit,Modifier.height(64.dp).fillMaxWidth(),::close) {open(Panel.STYLE)}
            }
        }
        if (!kit.recording && (panel==null || panel==Panel.LOOKS || panel==Panel.QUICK)) {
            ToolRow(kit,::open,Modifier.align(Alignment.TopCenter).offset(y=barY-24.dp)
                .width(if(video) 196.dp else 240.dp).height(48.dp))
        }
        Box(Modifier.align(Alignment.TopCenter).offset(y=if(landscape) 2.dp else (barY-56.dp).coerceAtLeast(34.dp))) {
            when {
                kit.recording -> RecordingClock(kit.recordStart)
                kit.countdown>0 -> BadgeText("Timer  ·  ${kit.countdown}")
                nativeHdr -> BadgeText("HDR10+  ·  HEVC")
                kit.mode==Mode.SLOW -> BadgeText("SLO-MO  ·  ½×")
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
        when(panel) {
            Panel.CAMERA -> SettingsPage(kit,audio,settingsTab,::open,::back)
            Panel.LOOKS -> Unit
            else -> Panels(kit,panel,history.isNotEmpty(),audio,::open,::back,::close)
        }
        DimRecording(kit)
    }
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
            if(!lock && !kit.mode.video && kit.prefs.options.shutter==Shutter.TOUCH) kit.trigger()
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
            if(kit.prefs.options.center) {
                val d=7.dp.toPx()
                drawLine(Color.White,center-Offset(d,0f),center+Offset(d,0f),1.dp.toPx())
                drawLine(Color.White,center-Offset(0f,d),center+Offset(0f,d),1.dp.toPx())
            }
            val angle = if(kit.prefs.level) kit.horizon else null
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
private fun DimRecording(kit:Kit) {
    val enabled=kit.recording && kit.prefs.options.dim
    LaunchedEffect(enabled) {
        while(enabled) {
            delay(1000)
            if(android.os.SystemClock.elapsedRealtime()-kit.lastTouch>=180_000) kit.dimmed=true
        }
        kit.dimmed=false
    }
    if(!enabled || !kit.dimmed) return
    val context=LocalContext.current
    DisposableEffect(context) {
        val activity=generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<android.app.Activity>().firstOrNull()
        val window=activity?.window
        val before=window?.attributes?.screenBrightness ?: -1f
        fun brightness(value:Float) {
            window?.let { it.attributes=it.attributes.apply { screenBrightness=value } }
        }
        brightness(.015f)
        onDispose { brightness(before) }
    }
    Column(Modifier.fillMaxSize().background(Color.Black).clickable {
        kit.lastTouch=android.os.SystemClock.elapsedRealtime()
        kit.dimmed=false
    },horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
        RecordingClock(kit.recordStart)
        Text("Ketuk untuk menyalakan layar",Modifier.padding(12.dp),color=Ash,fontSize=13.sp)
    }
}
