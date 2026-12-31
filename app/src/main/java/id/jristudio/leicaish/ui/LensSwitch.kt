package id.jristudio.leicaish.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs

// The surrounding row owns tap and accessibility actions. Only consume a horizontal drag.
@Composable
internal fun LensSwitch(value:Boolean,enabled:Boolean=true,set:(Boolean)->Unit) {
    val latest=rememberUpdatedState(set)
    var touch by remember {mutableStateOf(false)}
    var drag by remember {mutableStateOf<Float?>(null)}
    val depth by animateFloatAsState(if(touch) 1f else 0f,spring(.73f,600f),label="Kaca")
    val position by animateFloatAsState(if(value) 1f else 0f,spring(.82f,570f),label="Posisi")
    Canvas(Modifier.size(66.dp,42.dp).pointerInput(value,enabled) {
        if(!enabled) return@pointerInput
        awaitEachGesture {
            val down=awaitFirstDown(requireUnconsumed=false)
            touch=true
            try {
                while(true) {
                    val event=awaitPointerEvent()
                    val point=event.changes.firstOrNull {it.id==down.id} ?: break
                    if(point.isConsumed || event.changes.size!=1) break
                    val delta=point.position-down.position
                    if(!point.pressed) {
                        drag?.let {p->point.consume(); if((p>=.5f)!=value) latest.value(p>=.5f)}
                        break
                    }
                    if(drag==null && abs(delta.y)>viewConfiguration.touchSlop && abs(delta.y)>abs(delta.x)) break
                    if(drag!=null || abs(delta.x)>viewConfiguration.touchSlop) {
                        point.consume()
                        drag=((if(value) 1f else 0f)+delta.x/23.dp.toPx()).coerceIn(0f,1f)
                    }
                }
            } finally {touch=false;drag=null}
        }
    }) {
        val f=drag?:position.coerceIn(0f,1f)
        val d=depth.coerceIn(0f,1f)
        val track=lerp(Color(0xff535357),Color(0xff31d158),f)
        val w=57.dp.toPx();val h=27.dp.toPx()
        val origin=center-Offset(w/2,h/2)
        val pivot=center+Offset((f-.5f)*23.dp.toPx(),0f)
        drawRoundRect(track,origin,Size(w,h),CornerRadius(h/2))
        val lens=Size((30+17*d).dp.toPx(),(23+13*d).dp.toPx())
        val top=pivot-lens.center
        val radius=CornerRadius(lens.height/2)
        val mask=Path().apply {addRoundRect(RoundRect(Rect(top,lens),radius))}
        clipPath(mask) {
            drawRect(Color(0xff242427))
            scale(1f+.38f*d,1f+.12f*d,pivot) {
                drawRoundRect(track,origin,Size(w,h),CornerRadius(h/2))
            }
            drawRect(Brush.verticalGradient(listOf(Color.White.copy(.52f),Color.Black.copy(.22f),
                Color.White.copy(.09f),Color.Black.copy(.45f)),top.y,top.y+lens.height))
            drawRect(Color.White.copy(1f-d))
        }
        drawRoundRect(Brush.linearGradient(listOf(Color.White.copy(.88f),Color.White.copy(.08f),
            Color.White.copy(.55f)),top,top+Offset(lens.width,lens.height)),top,lens,radius,style=Stroke(.85.dp.toPx()))
    }
}
