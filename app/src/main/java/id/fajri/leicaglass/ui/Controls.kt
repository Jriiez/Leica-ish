package id.fajri.leicaglass.ui

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import id.fajri.leicaglass.Kit
import id.fajri.leicaglass.model.*
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.*

val Gold = Color(0xfff5c518)
val Red = Color(0xffff3b30)
val Ash = Color(0xffa6a6ae)
internal val Hairline = Color.White.copy(.15f)
internal val Mist = Color(0x54131619)
internal enum class Panel(val title: String) {
    QUICK("Kontrol cepat"), FORMAT("FORMAT"), EV("EKSPOSUR"), GUIDE("PANDUAN"),
    GLASS("Surface Tuner"), TONE("FILTER"), STYLE("GAYA"), CAMERA("PENGATURAN"),
    DEBUG("Camera Info / Debug"), TOOLS("ALAT"), RES("FULL RES"), ABOUT("TENTANG"), RATIO("RASIO")
}

@Composable
fun PermissionView(request: () -> Unit, settings: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(28.dp),
        verticalArrangement = Arrangement.Center) {
        Image(androidx.compose.ui.res.painterResource(id.fajri.leicaglass.R.drawable.ic_lens),
            contentDescription=null,modifier=Modifier.size(106.dp).offset(x=(-19).dp))
        Spacer(Modifier.height(18.dp))
        Text(deviceName(android.os.Build.BRAND,android.os.Build.MODEL),color=Gold,fontSize=12.sp,letterSpacing=1.sp)
        Text("Leica-ish",fontWeight=FontWeight.Light,fontSize=33.sp,color=Color.White,
            modifier=Modifier.padding(vertical=9.dp))
        Text("Izinkan akses kamera untuk melihat jendela bidik dan mengambil foto. Foto dan video tersimpan di perangkat. Mikrofon hanya diperlukan jika Anda mengaktifkan suara video.",
            color=Ash,fontSize=15.sp,lineHeight=23.sp)
        Spacer(Modifier.height(38.dp))
        Button(onClick=request,modifier=Modifier.fillMaxWidth().height(54.dp)) {
            Text("Izinkan kamera",fontWeight=FontWeight.SemiBold)
        }
        TextButton(onClick=settings,modifier=Modifier.fillMaxWidth()) { Text("Buka pengaturan aplikasi") }
    }
}

internal enum class Symbol { FLASH, MOTION, STYLE, TUNER, FLIP, PHOTO, GUARD, CLOSE, STABLE, GRID, GEAR, INFO,
    PLUS, MARK, SAMPLE, CURVE, BRACKET, DOTS, MACRO, SCAN, STAR, BACK }
@Composable
internal fun Glyph(symbol: Symbol, color: Color, modifier: Modifier = Modifier, off: Boolean = false) {
    Canvas(modifier.size(24.dp)) {
        val s = size.minDimension/24f
        scale(s,s,Offset.Zero) {
            val center = Offset(12f,12f)
            val pen = Stroke(1.55f,cap=StrokeCap.Round,join=StrokeJoin.Round)
            fun line(x: Float,y: Float,u: Float,v: Float) =
                drawLine(color,Offset(x,y),Offset(u,v),1.6f,StrokeCap.Round)
            when (symbol) {
                Symbol.FLASH -> drawPath(Path().apply {
                    moveTo(14f,2f); lineTo(4.8f,13.3f); lineTo(11.2f,13.3f)
                    lineTo(9.6f,22f); lineTo(19.3f,10f); lineTo(12.8f,10f); close()
                },color,style=pen)
                Symbol.MOTION -> {
                    drawCircle(color,3.3f,center)
                    drawCircle(color,6.3f,center,style=pen)
                    repeat(26) { i ->
                        val a = i*2*PI/26
                        drawCircle(color,.79f,center+Offset(cos(a).toFloat()*9.5f,sin(a).toFloat()*9.5f))
                    }
                }
                Symbol.STYLE -> {
                    drawCircle(color,5.2f,Offset(12f,7.7f),style=pen)
                    drawCircle(color,5.2f,Offset(7.7f,15.3f),style=pen)
                    drawCircle(color,5.2f,Offset(16.3f,15.3f),style=pen)
                }
                Symbol.TUNER -> {
                    listOf(8f,16f,10f).forEachIndexed { i,x ->
                        val y = 5f+i*7
                        line(2f,y,x-2.5f,y); line(x+2.5f,y,22f,y)
                        drawCircle(color,2.25f,Offset(x,y),style=pen)
                    }
                }
                Symbol.FLIP -> {
                    drawArc(color,194f,134f,false,Offset(3f,3f),Size(18f,18f),style=pen)
                    drawArc(color,14f,134f,false,Offset(3f,3f),Size(18f,18f),style=pen)
                    line(19.8f,2.4f,19.8f,7.5f);line(14.7f,7.5f,19.8f,7.5f)
                    line(4.2f,21.6f,4.2f,16.5f);line(4.2f,16.5f,9.3f,16.5f)
                }
                Symbol.PHOTO -> {
                    drawRoundRect(color,Offset(2f,3f),Size(20f,18f),CornerRadius(4f),style=pen)
                    drawCircle(color,1.7f,Offset(15.8f,8f))
                    line(3f,16f,8f,11f);line(8f,11f,15f,18f)
                    line(13f,16f,17f,13f);line(17f,13f,21f,17f)
                }
                Symbol.GUARD -> {
                    drawPath(Path().apply {
                        moveTo(12f,2f);lineTo(21f,6f);lineTo(20f,15f);lineTo(12f,22f)
                        lineTo(4f,15f);lineTo(3f,6f);close()
                    },color,style=pen)
                    line(8f,12f,11f,15f);line(11f,15f,16f,9f)
                }
                Symbol.DOTS -> {
                    for (x in 0..2) for (y in 0..1) drawCircle(color,1.48f,Offset(6.7f+x*5.3f,9.55f+y*4.9f))
                }
                Symbol.BRACKET, Symbol.SCAN -> {
                    repeat(4) { i -> rotate(90f*i,center) {
                        drawPath(Path().apply {
                            moveTo(2.5f,7f);lineTo(2.5f,4.5f);quadraticTo(2.5f,2.5f,4.5f,2.5f);lineTo(7f,2.5f)
                        },color,style=pen)
                    } }
                    if (symbol == Symbol.SCAN) for (i in 0..2) line(7f,9f+i*3,17f,9f+i*3)
                }
                Symbol.PLUS -> { line(6f,8f,18f,8f); line(12f,2f,12f,14f); line(6f,20f,18f,20f) }
                Symbol.STABLE -> {
                    drawRoundRect(color,Offset(5f,6f),Size(14f,12f),CornerRadius(3f),style=pen)
                    for (x in listOf(1.5f,22.5f)) line(x,8.5f,x,15.5f)
                }
                Symbol.GEAR -> {
                    drawCircle(color,7.25f,center,style=pen)
                    drawCircle(color,3.5f,center,style=pen)
                    repeat(8) { i -> rotate(i*45f,center) { line(12f,1.55f,12f,4.5f) } }
                }
                Symbol.INFO -> {
                    drawCircle(color,9f,center,style=pen)
                    drawCircle(color,1.35f,Offset(12f,8f))
                    line(12f,11.5f,12f,16.6f)
                }
                Symbol.GRID, Symbol.MARK, Symbol.SAMPLE, Symbol.STAR -> {
                    drawRoundRect(color,Offset(3f,3f),Size(18f,18f),CornerRadius(3f),style=pen)
                    when (symbol) {
                        Symbol.GRID -> for (i in listOf(9f,15f)) { line(3f,i,21f,i);line(i,3f,i,21f) }
                        Symbol.MARK -> line(7f,17f,17f,17f)
                        Symbol.SAMPLE -> for (i in 0..3) for (j in 0..3)
                            drawCircle(color,.83f,Offset(6.8f+i*3.45f,6.8f+j*3.45f))
                        else -> drawPath(Path().apply {
                            moveTo(12f,5f);quadraticTo(12f,12f,19f,12f);quadraticTo(12f,12f,12f,19f)
                            quadraticTo(12f,12f,5f,12f);quadraticTo(12f,12f,12f,5f)
                        },color)
                    }
                }
                Symbol.CURVE -> {
                    drawPath(Path().apply { moveTo(4f,19f);cubicTo(13f,18f,12f,4f,20f,5f) },color,style=pen)
                    line(4f,19f,15f,19f)
                    for (v in listOf(Offset(4f,19f),Offset(20f,5f),Offset(15f,19f))) drawCircle(color,2f,v)
                }
                Symbol.MACRO -> {
                    line(12f,13f,12f,22f)
                    repeat(5) { i -> rotate(i*72f,Offset(12f,8.5f)) {
                        drawOval(color,Offset(9.55f,1.2f),Size(4.9f,6.3f),style=Stroke(1.25f))
                    } }
                    drawPath(Path().apply {
                        moveTo(12f,21f);quadraticTo(7f,21f,5f,16f);quadraticTo(9f,16f,12f,21f)
                        quadraticTo(14f,16f,19f,16f);quadraticTo(17f,21f,12f,21f)
                    },color,style=pen)
                }
                Symbol.BACK -> { line(15f,5f,8f,12f);line(8f,12f,15f,19f) }
                Symbol.CLOSE -> { line(5f,5f,19f,19f);line(5f,19f,19f,5f) }
            }
            if (off) {
                drawLine(Color.Black.copy(alpha=.65f),Offset(3f,3f),Offset(21f,21f),3.7f)
                line(3f,3f,21f,21f)
            }
        }
    }
}

@Composable
internal fun RecordingClock(start: Long) {
    var seconds by remember(start) { mutableLongStateOf(0L) }
    LaunchedEffect(start) { while (true) { seconds = (SystemClock.elapsedRealtime()-start)/1000; delay(250) } }
    Text(String.format(Locale.US,"●  %02d:%02d",seconds/60,seconds%60),fontSize=13.sp,color=Color.White,
        modifier=Modifier.background(Color(0xffbe2427),CircleShape).padding(horizontal=14.dp,vertical=5.dp))
}

@Composable
internal fun Badge(label: String, color: Color = Color.White, brackets: Boolean = false, off: Boolean = false) {
    Box(Modifier.size(26.dp),contentAlignment=Alignment.Center) {
        if (brackets) Glyph(Symbol.BRACKET,color,Modifier.fillMaxSize())
        Text(label, color=color,fontWeight=FontWeight.Bold,maxLines=1,fontSize=if (label.length>3) 7.sp else 8.sp,
            modifier=if (brackets) Modifier else Modifier.border(1.25.dp,color,RoundedCornerShape(4.dp))
                .padding(horizontal=3.dp,vertical=1.dp),lineHeight=10.sp)
        if (off) Canvas(Modifier.fillMaxSize()) {
            val a=Offset(size.width*.14f,size.height*.14f)
            drawLine(Color.Black.copy(.75f),a,Offset(size.width,size.height)-a,3.dp.toPx())
            drawLine(color,a,Offset(size.width,size.height)-a,1.45.dp.toPx(),StrokeCap.Round)
        }
    }
}

@Composable
internal fun Kit.ratioLabel(): String {
    val landscape=LocalConfiguration.current.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE
    return when {
        mode.video && (info.format ?: prefs.video).gate==Gate.FULL -> if (landscape) "4:3" else "3:4"
        mode.video -> if (landscape || device%180!=0) "16:9" else "9:16"
        mode==Mode.XPAN -> "65:24"
        info.fullRes || prefs.frame==Frame.STANDARD -> if (landscape) "4:3" else "3:4"
        landscape && prefs.frame==Frame.WIDE -> "16:9"
        else -> prefs.frame.label
    }
}

@Composable
internal fun ToolRow(kit: Kit, open: (Panel)->Unit, modifier: Modifier) {
    val info=kit.info
    val video=kit.mode.video
    Row(modifier,verticalAlignment=Alignment.CenterVertically) {
        @Composable fun RowScope.Tool(title: String, enabled: Boolean=true, action: ()->Unit, icon: @Composable ()->Unit) {
            Box(Modifier.weight(1f).height(48.dp).alpha(if (enabled) 1f else .36f)
                .semantics { contentDescription=title }
                .clickable(enabled=enabled && !kit.busy,role=Role.Button,onClick=action),contentAlignment=Alignment.Center) {
                icon()
            }
        }
        Tool("Flash ${kit.flash.label}",info.flash,kit::cycleFlash) {
            Glyph(Symbol.FLASH,if (kit.flash==Flash.OFF) Color.White else Gold,Modifier.size(21.dp),kit.flash==Flash.OFF)
            if (kit.flash==Flash.AUTO) Text("A",Modifier.offset(10.dp,(-7).dp),fontSize=9.sp,color=Gold)
        }
        if (video) {
            Tool("Stabilisasi",info.capabilities.stabilizers.size>1,kit::cycleStabilization) {
                val active=info.stabilizer!=Stabilizer.OFF
                Glyph(Symbol.STABLE,if(active) Gold else Color.White,Modifier.size(22.dp),!active)
            }
            Tool("Resolusi video",action={open(Panel.FORMAT)}) {
                Badge(info.format?.quality?.short ?: "–",brackets=true)
            }
            Tool("Rasio video",action={open(Panel.FORMAT)}) { Badge(kit.ratioLabel(),brackets=true) }
        } else {
            Tool("Live Motion",kit.encode && !info.fullRes && kit.mode != Mode.NIGHT,{kit.motion=!kit.motion}) {
                Glyph(Symbol.MOTION,if(kit.motion&&!info.fullRes) Gold else Color.White,Modifier.size(22.dp),!kit.motion || info.fullRes)
            }
            Tool("HDR",action=kit::toggleHdr) { Badge("HDR",if(info.hdr) Gold else Color.White,off=!info.hdr) }
            Tool("Rasio foto",action={open(Panel.RATIO)}) { Badge(kit.ratioLabel(),brackets=true) }
            Tool("Filter Leica",action={open(Panel.TONE)}) {
                Glyph(Symbol.STYLE,if(kit.prefs.grade.look==Look.AUTHENTIC) Color.White else Gold,Modifier.size(21.dp))
            }
        }
        Tool("LUT",action={open(Panel.FORMAT)}) {
            Badge("LUT",if(kit.prefs.grade.lut==LutKind.OFF) Color.White else Gold)
        }
        if(video) Tool("LOG",action={open(Panel.FORMAT)}) { Badge("LOG",if(kit.prefs.flat) Gold else Color.White) }
    }
}

@Composable
internal fun RoundTool(title: String, modifier: Modifier, enabled: Boolean=true, tap: ()->Unit, body: @Composable ()->Unit) {
    Box(modifier.size(48.dp).alpha(if(enabled) 1f else .43f)
        .semantics { contentDescription=title }
        .clip(CircleShape).clickable(enabled=enabled,role=Role.Button,onClick=tap),contentAlignment=Alignment.Center) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Mist)
            .border(1.dp,Hairline,CircleShape),contentAlignment=Alignment.Center) { body() }
    }
}

@Composable
internal fun ShutterBar(kit: Kit, modifier: Modifier, rail: Boolean=false, open: ()->Unit) {
    val video=kit.mode.video
    val interaction=remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if(pressed) .88f else 1f,spring(stiffness=580f),label="Rana")
    val record by animateFloatAsState(if(kit.recording) 1f else 0f,label="Stop")
    val ready=(kit.info.ready && !kit.processing && (!video || kit.info.format!=null)) || kit.recording
    val haptic=LocalHapticFeedback.current
    Box(modifier,contentAlignment=Alignment.Center) {
        Box(Modifier.size(84.dp).semantics { contentDescription=if(kit.recording) "Berhenti" else if(video) "Rekam" else "Potret" }
            .clickable(enabled=ready,role=Role.Button,interactionSource=interaction,indication=null) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                kit.trigger()
            },contentAlignment=Alignment.Center) {
            Canvas(Modifier.size(72.dp).alpha(if(ready) 1f else .48f)) {
                drawCircle(if(video) Red.copy(.25f) else Color.White.copy(.055f))
                drawCircle(Color.White.copy(.25f),radius=size.width/2-1.dp.toPx(),style=Stroke(1.15.dp.toPx()))
                val d=(60f-31f*record).dp.toPx()*scale
                val r=(30f-23f*record).dp.toPx()*scale
                drawRoundRect(if(video) Red else Color.White,center-Offset(d/2,d/2),Size(d,d),CornerRadius(r))
            }
            if (kit.processing) CircularProgressIndicator(Modifier.size(26.dp),color=Color.Black,strokeWidth=2.dp)
        }
        RoundTool("Kontrol cepat",Modifier.align(if(rail) Alignment.BottomCenter else Alignment.CenterEnd),!kit.busy,open) {
            Glyph(Symbol.DOTS,Color.White,Modifier.size(20.dp))
        }
    }
}

internal fun Kit.swipe(dx: Float) {
    val target = mode.ordinal + if (dx < 0) 1 else -1
    Mode.entries.getOrNull(target)?.let(::select)
}

@Composable
internal fun ModeDock(kit: Kit, modifier: Modifier) {
    val haptic=LocalHapticFeedback.current
    val position by animateFloatAsState(kit.mode.ordinal.toFloat(),spring(dampingRatio=.92f,stiffness=410f),label="Carousel")
    var offset by remember { mutableFloatStateOf(0f) }
    val density=LocalDensity.current
    Row(modifier,verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
        RoundTool("Hasil terakhir",Modifier,kit.last!=null && !kit.busy,{kit.preview=kit.last}) {
            val thumb=kit.last?.thumb
            if(thumb!=null) Image(thumb.asImageBitmap(),"Terakhir",Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
            else Glyph(Symbol.PHOTO,Ash,Modifier.size(19.dp))
        }
        Box(Modifier.weight(1f).padding(horizontal=10.dp).widthIn(max=246.dp).height(40.dp)
            .clip(CircleShape).background(Color.Black.copy(.58f)).border(1.dp,Hairline,CircleShape)
            .pointerInput(kit) {
                detectHorizontalDragGestures(onDragStart={offset=0f},onDragCancel={offset=0f},onDragEnd={
                    if(abs(offset)>20.dp.toPx()) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        kit.swipe(offset)
                    }
                    offset=0f
                }) { change, amount -> change.consume(); offset=(offset+amount).coerceIn(-65.dp.toPx(),65.dp.toPx()) }
            },contentAlignment=Alignment.Center) {
            val span=if(kit.mode==Mode.CINE) 84.dp else 65.dp
            Box(Modifier.size(span,39.dp).clip(CircleShape).background(Color.White.copy(.024f)).border(1.dp,Hairline,CircleShape))
            Mode.entries.forEachIndexed { i,m ->
                val active=kit.mode==m
                val x=(i-position)*65f + (if (i==0) -8f else 0f) + 8f*(1f-position).coerceIn(0f,1f)
                val shift=x+with(density){ offset.toDp().value }
                Box(Modifier.offset(x=shift.dp).size(if(i==0) 81.dp else 64.dp,40.dp)
                    .semantics { selected=active }.clickable(!kit.busy,role=Role.Tab) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        kit.select(m)
                    },contentAlignment=Alignment.Center) {
                    Text(m.label,maxLines=1,fontWeight=FontWeight.Bold,color=if(active) Gold else Color.White,
                        fontSize=if(active) 12.sp else 10.5.sp,letterSpacing=.25.sp)
                }
            }
            Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
                0f to Color.Black.copy(.90f),.13f to Color.Transparent,.87f to Color.Transparent,1f to Color.Black.copy(.90f))))
        }
        RoundTool("Ganti kamera",Modifier,kit.info.switchable && !kit.busy,kit::flip) {
            Glyph(Symbol.FLIP,Color.White,Modifier.size(18.dp))
        }
    }
}
