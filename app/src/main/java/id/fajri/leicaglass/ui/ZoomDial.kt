package id.fajri.leicaglass.ui

import android.graphics.Paint
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import id.fajri.leicaglass.Kit
import id.fajri.leicaglass.model.*
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.*

private fun label(x: Float) = String.format(Locale.US,"%.1f",x).removeSuffix(".0").replace('.',',')

@Composable
internal fun ZoomDial(kit: Kit, expanded: Boolean, setDial: (Boolean)->Unit, openInfo: ()->Unit,
                      height: Dp, rowWidth: Dp, modifier: Modifier) {
    val view=LocalView.current
    val info=kit.info
    val bounds=info.capabilities.recordBounds.takeIf { kit.recording }
    val minZ=bounds?.low ?: info.minZoom
    val maxZ=bounds?.high ?: info.maxZoom
    val keys=remember(info.capabilities.ultraStop,info.capabilities.tele) { Optics.keys(info.capabilities.ultraStop,info.capabilities.tele) }
    val stops=rememberUpdatedState(keys)
    val rowSize=if(keys.size<=5) rowWidth else rowWidth*(keys.size/5f)
    var drag by remember { mutableStateOf<Float?>(null) }
    val z=drag ?: info.zoom
    val active=Dial.nearest(z,stops.value)
    val enabled=info.ready && !kit.processing && !info.fullRes
    val state=rememberUpdatedState(expanded)
    val toggle=rememberUpdatedState(setDial)
    val toDebug=rememberUpdatedState(openInfo)
    var time by remember { mutableIntStateOf(0) }
    LaunchedEffect(expanded,time,drag!=null) {
        if (expanded && drag==null) { delay(2600); toggle.value(false) }
    }
    fun click(value: Float) {
        if (!enabled) return
        if (value in minZ..maxZ) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            kit.camera.setZoom(value,true)
        } else if (kit.recording) kit.message("Di luar rentang sesi aktif. Hentikan rekaman untuk mengganti kamera.")
        else if (value<1f && !info.front && !kit.busy) toDebug.value()
        setDial(false)
    }
    val tap=rememberUpdatedState<(Float)->Unit> { click(it) }
    val lower=rememberUpdatedState(minZ)
    val upper=rememberUpdatedState(maxZ)
    val canStart=rememberUpdatedState(enabled)
    // Keep this input node mounted when the dial grows. The initiating finger can
    // drag immediately, even across the asynchronous physical-camera transition.
    Box(modifier.height(if(expanded) height else 42.dp)
        .semantics {
            contentDescription="Zoom"
            if (expanded) {
                progressBarRangeInfo=ProgressBarRangeInfo(z.coerceIn(minZ,maxZ),minZ..maxZ)
                setProgress { v -> kit.camera.setZoom(v.coerceIn(minZ,maxZ));time++;true }
            }
        }
        .pointerInput(kit,rowSize) {
            awaitEachGesture {
                val down=awaitFirstDown(requireUnconsumed=false)
                if (!canStart.value) return@awaitEachGesture
                val start=kit.info.zoom
                val radius=size.width*.64f
                val wasOpen=state.value
                val width=rowSize.toPx()
                val localX=down.position.x-(size.width-width)/2
                if (!wasOpen && localX !in 0f..width) return@awaitEachGesture
                down.consume()
                val lo=lower.value
                val hi=upper.value
                var expandedHere=wasOpen
                var lastTick=(Dial.position(start)/.056f).roundToInt()
                var lastMain=Dial.nearest(start,stops.value)
                var lastValue=start
                var moved=false
                var finished=false
                var cancelled=false
                val firstX=down.position.x
                fun expand() {
                    expandedHere=true
                    toggle.value(true)
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                }
                while (!finished) {
                    val event=if (expandedHere) awaitPointerEvent() else
                        withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { awaitPointerEvent() }
                    if (event==null) {
                        expand()
                        drag=start
                        continue
                    }
                    val p=event.changes.firstOrNull { it.id==down.id }
                    if(p==null || p.isConsumed) { cancelled=true;break }
                    val dx=p.position.x-firstX
                    if(abs(dx)>viewConfiguration.touchSlop*.65f) moved=true
                    if(moved && !expandedHere) expand()
                    if(expandedHere && moved) {
                        val value=Dial.snap(Dial.fromDrag(start,dx,radius,lo,hi),stops.value).coerceIn(lo,hi)
                        if(abs(value-lastValue)>.003f) {
                            val tick=(Dial.position(value)/.056f).roundToInt()
                            val main=Dial.nearest(value,stops.value)
                            if(tick!=lastTick || main!=lastMain) {
                                view.performHapticFeedback(if(main!=lastMain) HapticFeedbackConstants.CONFIRM
                                    else HapticFeedbackConstants.CLOCK_TICK)
                                lastTick=tick
                                lastMain=main
                            }
                            lastValue=value
                            drag=value
                            kit.camera.setZoom(value)
                        }
                    }
                    finished=!p.pressed
                    p.consume()
                }
                if(!cancelled && !expandedHere) {
                    val list=stops.value
                    tap.value(list[(localX/width*list.size).toInt().coerceIn(list.indices)])
                } else if (!cancelled && wasOpen && !moved) {
                    val angle=atan2(firstX-size.width/2,radius+down.position.y*-1)
                    val pick=exp((angle+Dial.position(start))/.85f)
                    val stop=Dial.nearest(pick,stops.value)
                    tap.value(if(abs(Dial.position(pick)-Dial.position(stop))<.14f) stop else pick.coerceIn(lo,hi))
                }
                drag=null
                time++
            }
        },contentAlignment=Alignment.Center) {
        if (!expanded) {
            Row(Modifier.width(rowSize).fillMaxHeight(),verticalAlignment=Alignment.CenterVertically) {
                keys.forEach { target ->
                    val picked=target==active
                    val supported=target in minZ..maxZ
                    Box(Modifier.weight(1f).fillMaxHeight().semantics {
                        contentDescription="Zoom ${label(target)}×"
                        selected=picked
                        onClick { click(target);true }
                    },contentAlignment=Alignment.Center) {
                        if(picked) Box(Modifier.size(if(z==target) 30.dp else 35.dp)
                            .background(Color(0xcb111114),CircleShape).border(.65.dp,Hairline,CircleShape))
                        Text(if(picked) "${label(z)}×" else label(target),
                            color=if(picked) Gold else Color.White.copy(if(supported) 1f else .40f),
                            fontSize=if(picked) 11.sp else 12.sp,maxLines=1,fontWeight=FontWeight.Bold,
                            style=androidx.compose.ui.text.TextStyle(shadow=Shadow(Color.Black,Offset(0f,1f),5f)))
                    }
                }
            }
        } else ArcScale(z,info.capabilities,minZ,maxZ)
    }
}

@Composable
private fun ArcScale(z: Float, features: Features, low: Float, high: Float) {
    val paint=remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign=Paint.Align.CENTER } }
    Canvas(Modifier.fillMaxSize().clipToBounds()) {
        val radius=size.width*.64f
        val pivot=Offset(size.width/2,radius)
        val theta=Dial.position(z)
        val top=Offset(pivot.x,0f)
        fun labelPair(zoom: Float,selected: Boolean,enabled: Boolean) {
            val ink=if(selected) Gold else Color.White.copy(if(enabled) 1f else .30f)
            paint.color=ink.toArgb()
            paint.typeface=Typeface.DEFAULT_BOLD
            paint.textSize=(if(selected) 14.dp else 11.5.dp).toPx()
            drawContext.canvas.nativeCanvas.drawText(label(zoom)+if(selected) "×" else "",top.x,33.dp.toPx(),paint)
            paint.textSize=8.5.dp.toPx()
            paint.typeface=Typeface.DEFAULT
            paint.color=ink.copy(alpha=ink.alpha*.78f).toArgb()
            drawContext.canvas.nativeCanvas.drawText("${features.equivalent(zoom)}MM",top.x,46.dp.toPx(),paint)
        }
        val keys=(Optics.keys(features.ultraStop,features.tele) + listOf(8f,10f,15f,20f,30f,50f,75f,100f)
            .filter { it<=max(8f,high*1.3f) }).distinct().sorted()
        val arc = Path().apply { addOval(Rect(pivot,radius)) }
        clipPath(arc) {
            drawRect(Brush.verticalGradient(listOf(Color(0x24000000),Color(0x78000000))))
            for (j in 0 until keys.lastIndex) {
                val a=Dial.position(keys[j])
                val b=Dial.position(keys[j+1])
                val count=((b-a)/.056f).roundToInt()
                for(i in 1 until count) {
                    val position=a+(b-a)*i/count
                    val d=position-theta
                    if(abs(d)>1.15f) continue
                    val allowed=position in Dial.position(low)..Dial.position(high)
                    rotate(Math.toDegrees(d.toDouble()).toFloat(),pivot) {
                        drawLine(Color.White.copy(if(allowed) .38f else .14f),
                            top+Offset(0f,4.dp.toPx()),top+Offset(0f,if(i*2==count) 14.dp.toPx() else 10.dp.toPx()),
                            .82.dp.toPx(),StrokeCap.Round)
                    }
                }
            }
            for (stop in keys) {
                val angle=Dial.position(stop)-theta
                if(abs(angle)>1.10f || abs(angle)<.145f) continue
                rotate(Math.toDegrees(angle.toDouble()).toFloat(),pivot) {
                    val enabled=stop in low..high
                    drawLine(Color.White.copy(if(enabled) .98f else .31f),
                        top+Offset(0f,3.dp.toPx()),top+Offset(0f,16.dp.toPx()),1.5.dp.toPx(),StrokeCap.Round)
                    labelPair(stop,false,enabled)
                }
            }
            drawPath(Path().apply {
                moveTo(top.x-3.dp.toPx(),2.dp.toPx());lineTo(top.x+3.dp.toPx(),2.dp.toPx())
                lineTo(top.x,14.dp.toPx());close()
            },Gold)
            labelPair(z,true,true)
        }
        drawCircle(Color.White.copy(.32f),radius,pivot,style=Stroke(.75.dp.toPx()))
    }
}
