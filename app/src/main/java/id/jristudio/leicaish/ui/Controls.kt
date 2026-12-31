package id.jristudio.leicaish.ui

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
import id.jristudio.leicaish.Kit
import id.jristudio.leicaish.model.*
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.*

val Gold = Color(0xfff5c518)
val Red = Color(0xffff3b30)
val Ash = Color(0xffa6a6ae)
internal val Hairline = Color.White.copy(.15f)
internal val Mist = Color(0x54131619)
internal enum class Panel(val title: String) {
    PRO("SETELAN PRO"), LOOKS("GAYA"), QUICK("Kontrol cepat"), FORMAT("FORMAT"), EV("EKSPOSUR"), GUIDE("PANDUAN"),
    GLASS("LIQUID GLASS"), LIVE("LIVE"), WATERMARK("WATERMARK"), TONE("FILTER"), STYLE("GAYA"), CAMERA("PENGATURAN"),
    DEBUG("Camera Info / Debug"), TOOLS("ALAT"), RES("FULL RES"), ABOUT("TENTANG"), RATIO("RASIO")
}

@Composable
fun PermissionView(request: () -> Unit, settings: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(28.dp),
        verticalArrangement = Arrangement.Center) {
        Image(androidx.compose.ui.res.painterResource(id.jristudio.leicaish.R.drawable.ic_lens),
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
    PLUS, MARK, SAMPLE, CURVE, BRACKET, DOTS, MACRO, SCAN, STAR, CARDS, TIMER, MOON, ACTION, BACK }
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
                Symbol.CARDS -> {
                    repeat(3) { i ->
                        val x=2.7f+4.4f*i
                        val y=8f-2.9f*i
                        drawPath(Path().apply {
                            if(i==0) moveTo(x,y) else moveTo(x,y+4.4f)
                            lineTo(x,y);lineTo(x+9.6f,y+4.2f);lineTo(x+9.6f,y+13.7f)
                            if(i==0) { lineTo(x,y+9.5f);close() } else lineTo(x+5.3f,y+11.8f)
                        },color,style=pen)
                    }
                }
                Symbol.TIMER -> {
                    drawArc(color,-90f,318f,false,Offset(2.6f,2.6f),Size(18.8f,18.8f),style=pen)
                    line(12f,2.6f,12f,6f);line(12f,12f,17f,8f)
                }
                Symbol.MOON -> drawPath(Path().apply {
                    moveTo(10f,2f);cubicTo(-2f,5f,1f,22f,13f,22f)
                    cubicTo(17f,22f,21f,19f,22f,15f)
                    cubicTo(14f,18f,6f,10f,10f,2f);close()
                },color)
                Symbol.ACTION -> {
                    drawCircle(color,2f,Offset(16f,4f))
                    line(6f,11f,9f,7f);line(9f,7f,15f,8f);line(15f,8f,18f,12f)
                    line(18f,12f,22f,10f);line(14f,8f,11f,14f);line(11f,14f,17f,17f)
                    line(17f,17f,16f,22f);line(11f,14f,7f,20f);line(7f,20f,2f,19f)
                    line(1.5f,5f,6f,5f);line(2f,14f,6f,14f)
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
        val tone=kit.prefs.grade
        val hdr=video && kit.prefs.options.hdrPlus && info.format in info.capabilities.hdrPlus
        val active=!info.fullRes && !hdr && !kit.busy
        val ink=if(tone.look==Look.ORIGINAL) Color.White else Gold
        Box(Modifier.width(96.dp).height(48.dp).alpha(if(active) 1f else .48f)
            .semantics { contentDescription="Profil ${tone.look.label}, ketuk untuk ${tone.look.nextQuick().label}" }
            .clickable(enabled=active,role=Role.Button) {
                kit.update(kit.prefs.copy(grade=tone.copy(look=tone.look.nextQuick())))
            },contentAlignment=Alignment.Center) {
            Text(tone.look.badge,Modifier.clip(CircleShape).background(Color(0xdc151517))
                .border(.75.dp,ink.copy(.61f),CircleShape).padding(horizontal=9.dp,vertical=5.dp),
                maxLines=1,softWrap=false,fontWeight=FontWeight.Bold,fontSize=10.sp,
                lineHeight=12.sp,letterSpacing=.25.sp,color=ink)
        }
        Tool("Flash ${kit.flash.label}",info.flash,kit::cycleFlash) {
            Glyph(Symbol.FLASH,if (kit.flash==Flash.OFF) Color.White else Gold,Modifier.size(21.dp),kit.flash==Flash.OFF)
            if (kit.flash==Flash.AUTO) Text("A",Modifier.offset(10.dp,(-7).dp),fontSize=9.sp,color=Gold)
        }
        if (video) {
            Tool("Resolusi video",action={open(Panel.FORMAT)}) {
                VideoBadge(info.format ?: kit.prefs.video)
            }
        } else {
            Tool("Live Motion",kit.encode && !info.fullRes && kit.mode!=Mode.NIGHT,{open(Panel.LIVE)}) {
                Glyph(Symbol.MOTION,if(kit.motion&&!info.fullRes) Gold else Color.White,Modifier.size(21.dp),!kit.motion || info.fullRes)
            }
            Tool("Gaya warna",!info.fullRes,{open(Panel.LOOKS)}) {
                Glyph(Symbol.CARDS,if(kit.prefs.grade.strength>0f && !info.fullRes) Gold else Color.White,Modifier.size(21.dp))
            }
        }
    }
}

@Composable
internal fun VideoBadge(format:VideoSpec) {
    Column(horizontalAlignment=Alignment.CenterHorizontally) {
        Text(format.quality.label.uppercase(),color=Color.White,fontSize=13.sp,lineHeight=16.sp)
        Text(format.fps.toString(),color=Color.White,fontSize=10.sp,lineHeight=12.sp)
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
internal fun ShutterBar(kit: Kit, modifier: Modifier, rail: Boolean=false, styles:Boolean=false, open: ()->Unit) {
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
        val place=Modifier.align(if(rail) Alignment.BottomCenter else Alignment.CenterEnd)
        if(kit.recording && kit.prefs.options.tags) {
            Text("Tandai ${kit.markerCount}",place.clip(CircleShape).background(Color.Black.copy(.56f))
                .clickable(onClick=kit::markClip).padding(12.dp),fontSize=12.sp,color=Gold)
        } else if(!kit.recording && !styles) RoundTool("Kontrol cepat",place,!kit.busy,open) {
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
    var dragging by remember { mutableStateOf(false) }
    var raw by remember { mutableFloatStateOf(kit.mode.ordinal.toFloat()) }
    val expansion by animateFloatAsState(if(dragging) 1f else 0f,
        spring(dampingRatio=.93f,stiffness=390f),label="Lebar pemilih mode")
    val position by animateFloatAsState(if(dragging) raw else kit.mode.ordinal.toFloat(),
        spring(dampingRatio=.91f,stiffness=if(dragging) 1850f else 500f),label="Pusat mode")
    LaunchedEffect(kit.busy) { if(kit.busy) dragging=false }
    BoxWithConstraints(modifier.pointerInput(kit,kit.busy) {
        if(!kit.busy) detectHorizontalDragGestures(onDragStart={
            raw=kit.mode.ordinal.toFloat()
            dragging=true
        },onDragCancel={dragging=false},onDragEnd={
            dragging=false
            kit.select(Mode.entries[raw.roundToInt()])
        }) { change,dx ->
            change.consume()
            val old=raw.roundToInt()
            raw=(raw-dx/72.dp.toPx()).coerceIn(0f,Mode.entries.lastIndex.toFloat())
            if(old!=raw.roundToInt()) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    },contentAlignment=Alignment.Center) {
        val f=expansion.coerceIn(0f,1f)
        val centerWidth=(maxWidth-112.dp).coerceIn(90.dp,234.dp)
        val width=centerWidth+(maxWidth-centerWidth)*f
        val nearest=if(dragging) raw.roundToInt() else kit.mode.ordinal
        val scale=(maxWidth.value/342f).coerceIn(.87f,1.07f)
        val spacing=(70f+f*4)*scale
        fun extra(i:Int)=when(i){0->-18f;1->-9f;else->0f}*scale
        val index=floor(position).toInt()
        val bias=extra(index)+(extra(index+1)-extra(index))*(position-index)
        Box(Modifier.width(width).height(46.dp).clip(CircleShape)
            .background(Color(0xff161616).copy(.94f*(1f-f))),contentAlignment=Alignment.Center) {
            val material=kit.power.effective(kit.prefs.glass)
            val liquid=material.finish==Finish.LIQUID
            // A compact second EGL surface samples the mirrored viewfinder. Avoid
            // compositing another window under recorder or power pressure.
            if(liquid && !kit.busy && kit.power.stage(material)==0 && kit.info.format?.fps!=60 &&
                (kit.info.format?.height ?: 0)<2160) {
                LiveGlass(kit,Modifier.matchParentSize().alpha((1f-f)*.86f),23f)
            }
            if(liquid) {
                val shine=material.rim*(1f-f)
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
                    Color.White.copy(.12f*shine),Color.Black.copy(.30f),Color.Black.copy(.18f))))
                    .border(.85.dp,Brush.linearGradient(listOf(Color.White.copy(.68f*shine),
                        Color.White.copy(.09f*shine),Color.White.copy(.31f*shine))),CircleShape))
            }
            val highlight=if(nearest==Mode.CINE.ordinal) 83f else 66f
            Box(Modifier.size((highlight*scale).dp,42.dp).background(if(liquid) Color(0x8d343538) else Color(0xff242426),CircleShape)
                .border(.9.dp,Brush.verticalGradient(listOf(Color.White.copy(.27f),Hairline,Color.White.copy(.23f))),CircleShape))
            Mode.entries.forEachIndexed { i,m ->
                val active=i==nearest
                val shift=(i-position)*spacing+extra(i)-bias
                if(abs(shift)<width.value/2+47f) Box(Modifier.offset(x=shift.dp)
                    .width(((if(m==Mode.CINE) 86f else 68f)*scale).dp).height(46.dp)
                    .semantics {selected=active}.clickable(!kit.busy,role=Role.Tab) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        kit.select(m)
                    },contentAlignment=Alignment.Center) {
                    Text(m.label,maxLines=1,fontWeight=FontWeight.Medium,letterSpacing=.28.sp,
                        color=if(active) Gold else Color.White,fontSize=((if(m==Mode.CINE) 11.5f else 12.1f)*scale).sp)
                }
            }
            Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
                0f to Color.Black.copy(.43f),.12f to Color.Transparent,.88f to Color.Transparent,1f to Color.Black.copy(.43f))))
        }
        val alpha=(1f-2.4f*f).coerceIn(0f,1f)
        if(alpha>0f) {
            val reveal=Modifier.graphicsLayer { this.alpha=alpha;scaleX=.68f+.32f*alpha;scaleY=scaleX }
            RoundTool("Hasil terakhir",Modifier.align(Alignment.CenterStart).then(reveal),
                !dragging && kit.last!=null && !kit.busy,kit::openGallery) {
                val thumb=kit.last?.thumb
                if(thumb!=null) Image(thumb.asImageBitmap(),"Terakhir",Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
                else Glyph(Symbol.PHOTO,Ash,Modifier.size(19.dp))
            }
            RoundTool("Ganti kamera",Modifier.align(Alignment.CenterEnd).then(reveal),
                !dragging && kit.info.switchable && !kit.busy,kit::flip) {
                Glyph(Symbol.FLIP,Color.White,Modifier.size(23.dp))
            }
        }
    }
}
