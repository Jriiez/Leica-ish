package id.fajri.leicaglass.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import id.fajri.leicaglass.Kit
import id.fajri.leicaglass.model.*

internal enum class Quick(val title: String) {
    FLASH("FLASH"), MOTION("LIVE"), RATIO("RASIO"), HDR("HDR"), EV("EKSPOSUR"),
    GUIDES("PANDUAN"), STYLE("GAYA"), FILTER("FILTER"), GLASS("GLASS"), TOOLS("ALAT"),
    MARK("WATERMARK"), SETTINGS("PENGATURAN"), FULL("FULL RES"), XML("GCAM XML"),
    COMPOSE("AI Compose"), STABILIZE("STABILISASI"), ABOUT("TENTANG");

    companion object {
        fun sorted(order: String): List<Quick> =
            (order.split(",").mapNotNull { id -> entries.find { it.name==id } } + entries).distinct()
    }
}

@Composable
internal fun Panels(kit: Kit, target: Panel?, fromGrid: Boolean, audio: ()->Unit, open: (Panel)->Unit,
                    back: ()->Unit, close: ()->Unit) {
    var last by remember { mutableStateOf(Panel.QUICK) }
    if (target!=null) SideEffect { last=target }
    val panel = target ?: last
    var edit by remember(panel,target==null) { mutableStateOf(false) }
    val dismiss=rememberUpdatedState(close)
    AnimatedVisibility(target!=null,enter=fadeIn(tween(170)),exit=fadeOut(tween(175))) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black.copy(.09f))) {
            val margin=12.dp
            val height=maxHeight
            val rowH=(maxWidth*.202f).coerceIn(71.dp,83.dp)
            val shape=RoundedCornerShape(27.dp)
            Box(Modifier.matchParentSize().pointerInput(Unit) {
                detectTapGestures { dismiss.value() }
            }.semantics { contentDescription="Tutup panel";onClick { dismiss.value();true } })
            if(panel==Panel.QUICK) {
                Row(Modifier.align(Alignment.TopStart).padding(top=46.dp,start=14.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Text(if(edit) "Selesai" else "Ubah",color=if(edit) Gold else Color.White,
                        fontWeight=FontWeight.Bold,fontSize=11.sp,
                        modifier=Modifier.clip(CircleShape).background(Color.Black.copy(.53f))
                            .border(1.dp,Hairline,CircleShape).clickable { edit=!edit }
                            .padding(horizontal=12.dp,vertical=6.dp))
                    if(edit) {
                        Text("Ketuk dua ikon untuk menukar",fontSize=10.sp,color=Color.White,
                            modifier=Modifier.padding(horizontal=10.dp))
                        Text("Reset",Modifier.clickable { kit.update(kit.prefs.copy(order=""));edit=false }
                            .padding(6.dp),fontSize=11.sp,color=Gold)
                    }
                }
            }
            var drag by remember(panel) { mutableFloatStateOf(0f) }
            Box(Modifier.align(Alignment.BottomCenter).padding(start=margin,end=margin,bottom=4.dp)
                .widthIn(max=470.dp).fillMaxWidth().heightIn(max=height*.78f)
                .animateEnterExit(enter=slideInVertically(tween(235)) { it/3 },
                    exit=slideOutVertically(tween(170)) { it/3 })
                .offset { IntOffset(0,drag.toInt()) }
                .clip(shape).background(Color(0xff0a0a0c))
                .border(1.dp,Color.White.copy(.14f),shape)
                .pointerInput(panel) {
                    detectVerticalDragGestures(onDragCancel={ drag=0f },onDragEnd={
                        if (drag>48.dp.toPx()) dismiss.value()
                        drag=0f
                    }) { change,dy ->
                        if (drag>0f || dy>0f) { change.consume();drag=(drag+dy).coerceAtLeast(0f) }
                    }
                }) {
                if (kit.power.effective(kit.prefs.glass).finish!=Finish.MATTE) {
                    LiveGlass(kit,Modifier.matchParentSize())
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
                        Color(0x2809070c),Color(0x5108050a),Color(0x97030304)))))
                }
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    key(panel) {
                        if(panel==Panel.QUICK) QuickGrid(kit,edit,rowH,open,close)
                        else Column(Modifier.fillMaxWidth().padding(horizontal=16.dp)) {
                            Box(Modifier.fillMaxWidth().height(55.dp),contentAlignment=Alignment.Center) {
                                Box(Modifier.align(Alignment.CenterStart).size(42.dp).clip(CircleShape)
                                    .semantics { contentDescription=if(fromGrid && panel!=Panel.FORMAT) "Kembali ke grid" else "Tutup" }
                                    .clickable { if(panel==Panel.FORMAT) close() else back() },contentAlignment=Alignment.Center) {
                                    Box(Modifier.size(29.dp).background(Color.White.copy(.075f),CircleShape),
                                        contentAlignment=Alignment.Center) {
                                        Glyph(if(fromGrid && panel!=Panel.FORMAT) Symbol.BACK else Symbol.CLOSE,
                                            Color.White,Modifier.size(15.dp))
                                    }
                                }
                                Text(panel.title,fontWeight=FontWeight.Bold,color=Color.White,fontSize=13.sp,letterSpacing=1.sp)
                                if (fromGrid && panel!=Panel.FORMAT)
                                    Text("Selesai",Modifier.align(Alignment.CenterEnd).clickable(onClick=close)
                                        .padding(vertical=10.dp),color=Gold,fontSize=12.sp)
                            }
                            Column(Modifier.fillMaxWidth().weight(1f,fill=false).verticalScroll(rememberScrollState())
                                .padding(bottom=20.dp)) {
                                if(panel==Panel.FORMAT) FormatPanel(kit)
                                else TunerBody(kit,panel,audio,open,close)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickGrid(kit: Kit, edit: Boolean, rowH: Dp, open: (Panel)->Unit, close: ()->Unit) {
    val pref=kit.prefs
    val info=kit.info
    val video=kit.mode.video
    val order=remember(pref.order) { Quick.sorted(pref.order) }
    var first by remember(edit) { mutableStateOf<Quick?>(null) }
    fun choose(q: Quick) {
        if (edit) {
            val a=first
            if(a==null) first=q else {
                val swapped=order.map { when(it) { a -> q; q -> a; else -> it } }
                kit.update(pref.copy(order=swapped.joinToString(",") { it.name }))
                first=null
            }
            return
        }
        when(q) {
            Quick.FLASH -> kit.cycleFlash()
            Quick.MOTION -> kit.motion=!kit.motion
            Quick.RATIO -> open(if(video) Panel.FORMAT else Panel.RATIO)
            Quick.HDR -> kit.toggleHdr()
            Quick.EV -> open(Panel.EV)
            Quick.GUIDES -> open(Panel.GUIDE)
            Quick.STYLE -> open(Panel.STYLE)
            Quick.FILTER -> open(Panel.TONE)
            Quick.GLASS -> open(Panel.GLASS)
            Quick.TOOLS -> open(Panel.TOOLS)
            Quick.MARK -> kit.update(pref.copy(watermark=!pref.watermark))
            Quick.SETTINGS -> open(Panel.CAMERA)
            Quick.FULL -> open(Panel.RES)
            Quick.XML -> kit.message("Impor konfigurasi GCam XML belum tersedia.")
            Quick.COMPOSE -> {
                kit.update(pref.copy(assist=!pref.assist))
                kit.message(if (pref.assist) "Panduan komposisi mati" else "Panduan kontras lokal aktif")
                close()
            }
            Quick.STABILIZE -> kit.cycleStabilization()
            Quick.ABOUT -> open(Panel.ABOUT)
        }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=13.dp,vertical=12.dp)) {
        order.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().height(rowH)) {
                row.forEach { q ->
                    val enabled=edit || when(q) {
                        Quick.FLASH -> info.flash
                        Quick.MOTION -> !video && kit.mode != Mode.NIGHT && kit.encode && !info.fullRes
                        Quick.HDR -> !video && !info.fullRes && kit.mode!=Mode.NIGHT
                        Quick.STABILIZE -> video && info.capabilities.stabilizers.size>1
                        Quick.FULL -> kit.mode==Mode.PHOTO
                        Quick.MARK -> !video && !info.fullRes
                        else -> true
                    }
                    val active=if(edit) first==q else when(q) {
                        Quick.FLASH -> kit.flash!=Flash.OFF
                        Quick.MOTION -> kit.motion && !video
                        Quick.HDR -> info.hdr
                        Quick.EV -> info.ev!=0f
                        Quick.GUIDES -> pref.grid || pref.level || pref.corners
                        Quick.FILTER -> pref.grade.look!=Look.AUTHENTIC
                        Quick.MARK -> pref.watermark
                        Quick.TOOLS -> pref.histogram || pref.peaking || pref.zebras
                        Quick.SETTINGS -> true
                        Quick.FULL -> info.fullRes
                        Quick.COMPOSE -> pref.assist
                        Quick.STABILIZE -> info.stabilizer!=Stabilizer.OFF
                        else -> false
                    }
                    val color=if(active) Gold else Color.White
                    Column(Modifier.weight(1f).fillMaxHeight().alpha(if(enabled) 1f else .32f)
                        .clip(RoundedCornerShape(18.dp)).clickable(enabled,role=Role.Button) {choose(q)},
                        verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally) {
                        Box(Modifier.size(rowH*.626f).clip(CircleShape)
                            .background(if(active) Gold.copy(.05f) else Color.Black.copy(.30f))
                            .border(1.1.dp,if(active) Gold.copy(.48f) else Color.White.copy(.12f),CircleShape),
                            contentAlignment=Alignment.Center) {
                            @Composable fun icon(s: Symbol, off: Boolean=false) {
                                Glyph(s,color,Modifier.size(21.dp),off)
                            }
                            when(q) {
                                Quick.FLASH -> {
                                    icon(Symbol.FLASH,kit.flash==Flash.OFF)
                                    if (kit.flash==Flash.AUTO) Text("A",Modifier.offset(10.dp,(-8).dp),color=Gold,fontSize=9.sp)
                                }
                                Quick.MOTION -> icon(Symbol.MOTION,!kit.motion)
                                Quick.RATIO -> Badge(kit.ratioLabel(),color,true)
                                Quick.HDR -> Badge("HDR",color,off=!info.hdr)
                                Quick.EV -> icon(Symbol.PLUS)
                                Quick.GUIDES -> icon(Symbol.GRID,!pref.grid)
                                Quick.STYLE -> icon(Symbol.SAMPLE)
                                Quick.FILTER,Quick.GLASS -> icon(Symbol.STYLE)
                                Quick.TOOLS -> icon(Symbol.CURVE)
                                Quick.MARK -> icon(Symbol.MARK,!pref.watermark)
                                Quick.SETTINGS -> icon(Symbol.GEAR)
                                Quick.FULL -> Badge("${info.mp}MP",color)
                                Quick.XML -> Badge("XML",color)
                                Quick.COMPOSE -> icon(Symbol.STAR)
                                Quick.STABILIZE -> icon(Symbol.STABLE,!active)
                                Quick.ABOUT -> icon(Symbol.INFO)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(q.title,color=color,fontWeight=FontWeight.Bold,fontSize=9.2.sp,
                            lineHeight=12.sp,letterSpacing=.48.sp,maxLines=1)
                    }
                }
                repeat(3-row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
