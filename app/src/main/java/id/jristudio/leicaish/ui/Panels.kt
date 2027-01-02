package id.jristudio.leicaish.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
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
import id.jristudio.leicaish.Kit
import id.jristudio.leicaish.model.*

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
    var more by remember(panel,target==null) { mutableStateOf(false) }
    var edit by remember(panel,target==null) { mutableStateOf(false) }
    val dismiss=rememberUpdatedState(close)
    AnimatedVisibility(target!=null,enter=fadeIn(tween(170)),exit=fadeOut(tween(175))) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black.copy(.09f))) {
            val margin=9.dp
            val height=maxHeight
            val rowH=(maxWidth*.202f).coerceIn(71.dp,83.dp)
            val corner=if(kit.prefs.glass.ui==CameraUi.IOS26) 27f else if(panel==Panel.QUICK || panel==Panel.FORMAT) 43f else 34f
            val shape=RoundedCornerShape(corner.dp)
            val glass=kit.power.effective(kit.prefs.glass)
            val translucent=glass.finish!=Finish.MATTE
            val useBackdrop=translucent && android.os.Build.VERSION.SDK_INT>=31
            Box(Modifier.matchParentSize().pointerInput(Unit) {
                detectTapGestures { dismiss.value() }
            }.semantics { contentDescription="Tutup panel";onClick { dismiss.value();true } })
            if(panel==Panel.QUICK) {
                Row(Modifier.align(Alignment.TopStart).padding(top=46.dp,start=14.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Text(if(edit) "Selesai" else if(more) "Ringkas" else "Lainnya",color=if(edit) Gold else Color.White,
                        fontWeight=FontWeight.Bold,fontSize=11.sp,
                        modifier=Modifier.glassButton(edit).clickable { if(edit) edit=false else more=!more }
                            .padding(horizontal=12.dp,vertical=6.dp))
                    if(more && !edit) TextButton(onClick={edit=true}) { Text("Ubah") }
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
                .animateEnterExit(enter=slideInVertically(spring(Spring.DampingRatioLowBouncy,Spring.StiffnessMediumLow)) { it/2 },
                    exit=slideOutVertically(spring(.83f,520f)) { it/3 })
                .offset { IntOffset(0,drag.toInt()) }
                .then(if(translucent) Modifier.glassEdge(shape,panel=true)
                       else Modifier.clip(shape).border(1.dp,Hairline,shape))
                .background(if(translucent) GlassInk.copy(.32f+.13f*glass.tint.coerceIn(0f,1f)) else GlassInk)
                .pointerInput(panel) {
                    detectVerticalDragGestures(onDragCancel={ drag=0f },onDragEnd={
                        if (drag>48.dp.toPx()) dismiss.value()
                        drag=0f
                    }) { change,dy ->
                        if (drag>0f || dy>0f) { change.consume();drag=(drag+dy).coerceAtLeast(0f) }
                    }
                }) {
                // TextureView replaces the placeholder with an already tinted
                // backdrop. Keep labels and controls above the refraction pass.
                if (useBackdrop) LiveGlass(kit,Modifier.matchParentSize(),corner)
                if (translucent) Box(Modifier.matchParentSize().glassSheen())
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    key(panel) {
                        if(panel==Panel.QUICK && !more) CompactGrid(kit,open,close)
                        else if(panel==Panel.QUICK) QuickGrid(kit,edit,rowH,open,close)
                        else Column(Modifier.fillMaxWidth().padding(horizontal=16.dp)) {
                            Box(Modifier.fillMaxWidth().height(55.dp),contentAlignment=Alignment.Center) {
                                Box(Modifier.align(Alignment.CenterStart).size(42.dp).clip(CircleShape)
                                    .semantics { contentDescription=if(fromGrid) "Kembali" else "Tutup" }
                                    .clickable { back() },contentAlignment=Alignment.Center) {
                                    Box(Modifier.size(33.dp).glassButton(),
                                        contentAlignment=Alignment.Center) {
                                        Glyph(if(fromGrid) Symbol.BACK else Symbol.CLOSE,
                                            Color.White,Modifier.size(15.dp))
                                    }
                                }
                                Text(panel.title,fontWeight=FontWeight.Bold,color=Color.White,fontSize=13.sp,letterSpacing=1.sp)
                                if (fromGrid)
                                    Text("Selesai",Modifier.align(Alignment.CenterEnd).clickable(onClick=close)
                                        .padding(vertical=10.dp),color=Gold,fontSize=12.sp)
                            }
                            val sheetScroll=rememberScrollState()
                            if(panel==Panel.WATERMARK && kit.prefs.watermark) {
                                LaunchedEffect(kit.prefs.mark.template) {sheetScroll.animateScrollTo(0)}
                            }
                            Column(Modifier.fillMaxWidth().weight(1f,fill=false).verticalScroll(sheetScroll)
                                .padding(bottom=20.dp)) {
                                if(panel==Panel.LIVE) LivePanel(kit)
                                else if(panel==Panel.WATERMARK) WatermarkPanel(kit)
                                else if(panel==Panel.FORMAT) FormatPanel(kit)
                                else if(panel==Panel.STABILIZATION) StabilizationPanel(kit)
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
            Quick.MOTION -> open(Panel.LIVE)
            Quick.RATIO -> open(if(video) Panel.FORMAT else Panel.RATIO)
            Quick.HDR -> kit.toggleHdr()
            Quick.EV -> open(Panel.EV)
            Quick.GUIDES -> open(Panel.GUIDE)
            Quick.STYLE -> open(Panel.LOOKS)
            Quick.FILTER -> open(Panel.TONE)
            Quick.GLASS -> open(Panel.GLASS)
            Quick.TOOLS -> open(Panel.TOOLS)
            Quick.MARK -> open(Panel.WATERMARK)
            Quick.SETTINGS -> open(Panel.CAMERA)
            Quick.FULL -> open(Panel.RES)
            Quick.XML -> kit.message("Impor konfigurasi GCam XML belum tersedia.")
            Quick.COMPOSE -> {
                kit.update(pref.copy(assist=!pref.assist))
                kit.message(if (pref.assist) "Panduan komposisi mati" else "Panduan kontras lokal aktif")
                close()
            }
            Quick.STABILIZE -> open(Panel.STABILIZATION)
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
                        Quick.RATIO -> if(video) (info.format ?: pref.video).gate==Gate.FULL else pref.frame!=Frame.STANDARD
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
                        Box(Modifier.size(rowH*.626f).glassButton(active),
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

@Composable
private fun CompactGrid(kit:Kit,open:(Panel)->Unit,close:()->Unit) {
    val info=kit.info
    val video=kit.mode.video
    val opt=kit.prefs.options
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val diameter=(maxWidth*.18f).coerceIn(49.dp,69.dp)
        @Composable fun RowScope.Tile(name:String,symbol:Symbol?,active:Boolean=false,enabled:Boolean=true,
                                      slash:Boolean=false,tap:()->Unit) {
            val ink=if(active) Gold else Color.White
            Column(Modifier.weight(1f).alpha(if(enabled) 1f else .43f)
                .clip(RoundedCornerShape(20.dp)).clickable(enabled,role=Role.Button,onClick=tap).padding(vertical=10.dp),
                horizontalAlignment=Alignment.CenterHorizontally) {
                Box(Modifier.size(diameter).glassButton(active),contentAlignment=Alignment.Center) {
                    when {
                        name=="FORMAT" -> VideoBadge(info.format ?: kit.prefs.video)
                        name=="ASPEK" -> Badge(kit.ratioLabel(),ink,true)
                        symbol!=null -> Glyph(symbol,ink,Modifier.size(diameter*.46f),slash)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(name,fontSize=if(name.length>9) 10.sp else 11.sp,letterSpacing=if(name.length>9) .25.sp else .75.sp,
                    lineHeight=15.sp,color=ink,maxLines=2,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=12.dp)
            .padding(bottom=18.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Box(Modifier.fillMaxWidth().height(42.dp),contentAlignment=Alignment.Center) {
                Box(Modifier.size(36.dp,4.dp).background(Color.White.copy(.46f),CircleShape))
                if(video) IconButton(onClick={open(Panel.CAMERA)},modifier=Modifier.align(Alignment.CenterEnd)
                    .semantics {contentDescription="Setelan kamera"}) {
                    Box(Modifier.size(33.dp).glassButton(true),contentAlignment=Alignment.Center) {
                        Glyph(Symbol.GEAR,Gold,Modifier.size(19.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth()) {
                Tile("KILAT",Symbol.FLASH,kit.flash!=Flash.OFF,info.flash,kit.flash==Flash.OFF,kit::cycleFlash)
                if(video) {
                    Tile("EKSPOSUR",Symbol.PLUS,info.ev!=0f) {open(Panel.EV)}
                    if(info.capabilities.stabilizers.size>1)
                        Tile("STABILISASI",Symbol.STABLE,info.stabilizer!=Stabilizer.OFF,
                            slash=info.stabilizer==Stabilizer.OFF) {open(Panel.STABILIZATION)}
                } else {
                    Tile("LIVE",Symbol.MOTION,kit.motion,kit.mode!=Mode.NIGHT && kit.encode && !info.fullRes,!kit.motion) {
                        open(Panel.LIVE)
                    }
                    Tile("ASPEK",null,active=kit.prefs.frame!=Frame.STANDARD,enabled=!info.fullRes && kit.mode!=Mode.XPAN) {open(Panel.RATIO)}
                }
            }
            if(video) Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.weight(1f))
                Tile("FORMAT",null) {open(Panel.FORMAT)}
                Spacer(Modifier.weight(1f))
            } else {
                Row(Modifier.fillMaxWidth()) {
                    val time=opt.shutter.delaySeconds
                    Tile(if(time>0) "TIMER  ${time}d" else "TIMER",Symbol.TIMER,time>0,slash=time==0) {
                        val next=when(opt.shutter) {
                            Shutter.TWO -> Shutter.FIVE
                            Shutter.FIVE -> Shutter.TEN
                            Shutter.TEN -> Shutter.BUTTON
                            else -> Shutter.TWO
                        }
                        kit.options(opt.copy(shutter=next))
                        kit.message(next.title)
                    }
                    Tile("EKSPOSUR",Symbol.PLUS,info.ev!=0f) {open(Panel.EV)}
                    Tile("GAYA",Symbol.CARDS,kit.prefs.grade.strength>0f,!info.fullRes) {open(Panel.LOOKS)}
                }
                Row(Modifier.fillMaxWidth()) {
                    Tile("FILTER",Symbol.STYLE,kit.prefs.grade.look!=Look.AUTHENTIC,!info.fullRes) {open(Panel.TONE)}
                    Tile("MODE MALAM",Symbol.MOON,kit.mode==Mode.NIGHT) {
                        kit.select(if(kit.mode==Mode.NIGHT) Mode.PHOTO else Mode.NIGHT)
                        close()
                    }
                    Tile("SETELAN",Symbol.GEAR) {open(Panel.CAMERA)}
                }
            }
        }
    }
}
