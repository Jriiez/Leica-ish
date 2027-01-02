package id.jristudio.leicaish.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import id.jristudio.leicaish.Kit
import id.jristudio.leicaish.model.Finish
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

// A single frosted camera texture is shared by the whole sheet. The controls
// above it only draw a tinted lens and a cached highlight. No per-icon blur.
internal val GlassInk=Color(0xFF141416)

internal fun Modifier.glassEdge(shape:Shape=CircleShape, active:Boolean=false, panel:Boolean=false):Modifier {
    val reflection=if(active) Gold else Color.White
    val rim=Brush.linearGradient(listOf(
        reflection.copy(if(active) .68f else .46f),
        reflection.copy(if(active) .45f else .10f),
        reflection.copy(if(active) .56f else .18f)))
    return shadow(if(panel) 13.dp else 5.dp,shape,clip=false,
        ambientColor=Color.Black.copy(.36f),spotColor=Color.Black.copy(.33f))
        .clip(shape).border(1.1.dp,rim,shape)
}

internal fun Modifier.glassSheen()=drawWithCache {
    val gloss=Brush.verticalGradient(listOf(Color.White.copy(.08f),Color.Transparent),
        endY=(size.height*.52f).coerceAtLeast(1f))
    onDrawBehind { drawRect(gloss) }
}

internal fun Modifier.glassButton(active:Boolean=false):Modifier =
    glassEdge(active=active)
        .background(if(active) Color(0xFF543F0D).copy(.45f) else GlassInk.copy(.32f))
        .glassSheen()

// Main controls live outside the sheet. Publish screen bounds only when
// Compose lays them out. The renderer maps both buttons to the same blur FBO.
@Composable
internal fun Modifier.controlBackdrop(kit:Kit,quick:Boolean):Modifier {
    if(android.os.Build.VERSION.SDK_INT<31 || kit.recording ||
        kit.power.effective(kit.prefs.glass).finish==Finish.MATTE) return this
    val gpu=kit.gpu
    fun set(rect:FloatArray) {
        if(quick) gpu.quickBounds=rect else gpu.flipBounds=rect
    }
    DisposableEffect(gpu,quick) { onDispose { set(FloatArray(4)) } }
    return onGloballyPositioned { box ->
        val pos=box.positionOnScreen()
        if(pos.x.isFinite() && pos.y.isFinite()) {
            val w=box.size.width.toFloat()
            val h=box.size.height.toFloat()
            set(floatArrayOf(pos.x+w/2,pos.y+h/2,w,h))
        }
    }
}
