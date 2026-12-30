package id.jristudio.leicaish.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import id.jristudio.leicaish.Kit
import id.jristudio.leicaish.model.Style
import kotlin.math.*

@Composable
internal fun StyleDeck(kit:Kit, modifier:Modifier) {
    val pager=rememberPagerState(initialPage=kit.prefs.grade.style.ordinal) { Style.entries.size }
    DisposableEffect(kit) {
        onDispose { kit.gpu.stylePosition=-1f }
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage+pager.currentPageOffsetFraction }.collect {
            kit.gpu.stylePosition=it.coerceIn(0f,Style.entries.lastIndex.toFloat())
        }
    }
    LaunchedEffect(pager.settledPage) {
        val style=Style.entries[pager.settledPage]
        if (kit.prefs.grade.style!=style) kit.chooseStyle(style)
    }
    BoxWithConstraints(modifier.clipToBounds()) {
        val gap=maxWidth*.018f
        val inset=maxWidth*.045f
        val tall=maxHeight*.91f
        HorizontalPager(pager,Modifier.fillMaxSize().semantics {contentDescription="Kartu gaya"},contentPadding=PaddingValues(horizontal=inset),
            pageSpacing=gap,userScrollEnabled=!kit.busy) { i ->
            Box(Modifier.fillMaxWidth().height(tall).drawWithContent {
                val mask=Path().apply {
                    fillType=PathFillType.EvenOdd
                    addRect(Rect(Offset.Zero,size))
                    addRoundRect(RoundRect(Rect(Offset.Zero,size),CornerRadius(15.dp.toPx())))
                }
                drawPath(mask,Color.Black)
                drawRoundRect(Color.White.copy(.14f),cornerRadius=CornerRadius(15.dp.toPx()),style=Stroke(.8.dp.toPx()))
                drawContent()
            }) {
                Column(Modifier.align(Alignment.BottomCenter).padding(bottom=14.dp),
                    horizontalAlignment=Alignment.CenterHorizontally) {
                    Text(Style.entries[i].title,Modifier.background(Gold,RoundedCornerShape(5.dp))
                        .padding(horizontal=10.dp,vertical=4.dp),color=Color.Black,fontSize=13.sp,
                        letterSpacing=.65.sp,fontWeight=FontWeight.Medium)
                    Spacer(Modifier.height(15.dp))
                    Row(horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                        Style.entries.forEachIndexed { n,_ ->
                            Box(Modifier.size(7.dp).background(if(n==i) Color.White else Color.White.copy(.5f),CircleShape))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Ruler(name:String,value:Float,modifier:Modifier,set:(Float)->Unit) {
    val latest=rememberUpdatedState(set)
    val current=rememberUpdatedState(value)
    Column(modifier.semantics {
        contentDescription=name
        progressBarRangeInfo=ProgressBarRangeInfo(value,-1f..1f)
        setProgress { latest.value(it.coerceIn(-1f,1f));true }
    }.pointerInput(Unit) {
        detectTapGestures(onTap={latest.value((it.x/size.width*2-1).coerceIn(-1f,1f))},
            onDoubleTap={latest.value(0f)})
    }.pointerInput(Unit) {
        var v=0f
        detectHorizontalDragGestures(onDragStart={v=current.value}) { change,dx ->
            change.consume()
            v=(v+dx*2/size.width).coerceIn(-1f,1f)
            latest.value(if(abs(v)<.035f) 0f else v)
        }
    },horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
        Text(name,color=Color(0xffcecece),fontSize=10.sp,letterSpacing=.6.sp,lineHeight=13.sp)
        Text((value*100).roundToInt().toString(),color=Color.White,lineHeight=18.sp,fontSize=13.sp)
        Canvas(Modifier.widthIn(max=86.dp).fillMaxWidth(.8f).height(11.dp)) {
            for(i in -8..8) {
                val x=size.width*(i+8)/16f
                val height=if(i%4==0 || i==(8*value).roundToInt()) 8.dp.toPx() else 4.dp.toPx()
                drawLine(if(i==(8*value).roundToInt()) Gold else Color.White.copy(.84f),
                    Offset(x,center.y-height/2),Offset(x,center.y+height/2),1.5.dp.toPx(),StrokeCap.Round)
            }
        }
    }
}
@Composable
internal fun StyleDock(kit:Kit,modifier:Modifier,close:()->Unit,adjust:()->Unit) {
    val t=kit.prefs.grade
    Row(modifier.clip(RoundedCornerShape(27.dp)).background(Color(0xff1c1c1e))
        .border(1.dp,Hairline,RoundedCornerShape(27.dp)).padding(horizontal=4.dp),
        verticalAlignment=Alignment.CenterVertically) {
        IconButton(onClick=close,modifier=Modifier.semantics {contentDescription="Tutup gaya"}) {Glyph(Symbol.CLOSE,Color.White)}
        Ruler("TONA",t.tone,Modifier.weight(1f).fillMaxHeight()) {kit.update(kit.prefs.copy(grade=kit.prefs.grade.copy(tone=it)))}
        Ruler("KEHANGATAN",t.warmth,Modifier.weight(1.28f).fillMaxHeight()) {kit.update(kit.prefs.copy(grade=kit.prefs.grade.copy(warmth=it)))}
        IconButton(onClick=adjust,modifier=Modifier.semantics {contentDescription="Intensitas Leica"}) {Glyph(Symbol.TUNER,Gold,Modifier.size(21.dp))}
    }
}
