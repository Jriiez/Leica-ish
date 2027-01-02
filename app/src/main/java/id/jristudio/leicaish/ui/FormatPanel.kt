package id.jristudio.leicaish.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import id.jristudio.leicaish.Kit
import id.jristudio.leicaish.model.*

@Composable
private fun FormatLine(label: String, content: @Composable RowScope.()->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=40.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.width(74.dp),fontSize=9.3.sp,letterSpacing=.35.sp,lineHeight=12.sp,
            fontWeight=FontWeight.SemiBold,color=Color.White.copy(.80f))
        content()
    }
}

@Composable
private fun RowScope.Option(label:String, active:Boolean, enabled:Boolean, tap:()->Unit) {
    Box(Modifier.weight(1f).height(40.dp).clip(CircleShape)
        .semantics { selected=active }.clickable(enabled,role=Role.RadioButton,onClick=tap),
        contentAlignment=Alignment.Center) {
        Text(if (active) "• $label" else label,maxLines=1,
            color=when {active->Gold;enabled->Color.White;else->Color.White.copy(.30f)},
            fontWeight=FontWeight.Bold,fontSize=12.sp)
    }
}

@Composable
internal fun FormatPanel(kit: Kit, settings:Boolean=false) {
    val info=kit.info
    val caps=info.capabilities
    val p=kit.prefs
    var advanced by remember { mutableStateOf(false) }
    val available=if(kit.mode==Mode.SLOW) caps.videos.filter {it.fps==60} else caps.videos
    val fmt=info.format.takeIf { kit.mode.video } ?: p.video.takeIf {it.fps==60} ?: Formats.nearest(available,p.video)
    val compatible=if(fmt?.fps==60) available.filter { it.fps==60 } else available
    val video=kit.mode.video || settings
    val import=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) kit.importCube(uri)
    }
    var list by remember { mutableStateOf(false) }
    fun lut(value:LutKind) = kit.update(p.copy(grade=p.grade.copy(lut=value)))
    fun answer(yes:Boolean) = if(yes) "✓" else "×"
    if(video) {
        FormatLine("RESOLUSI") {
            Quality.entries.forEach { quality ->
                val choices=compatible.filter { it.quality==quality && it.gate==fmt?.gate }
                val next=Formats.nearest(choices,fmt ?: p.video)
                Option(quality.label,fmt?.quality==quality,info.ready && next!=null) {
                    next?.let(kit::setFormat)
                }
            }
        }
        FormatLine("LAJU BINGKAI") {
            Formats.rates.forEach { rate ->
                val next=fmt?.copy(fps=rate)
                Option(rate.toString(),fmt?.fps==rate,info.ready && next!=null && next in available) {
                    next?.let(kit::setFormat)
                }
            }
        }
        TextButton(onClick={advanced=!advanced},modifier=Modifier.fillMaxWidth()) {
            Text(if(advanced) "Ringkas" else "Lanjutan",color=Ash,fontSize=12.sp)
        }
        if (fmt in caps.needsHevc && !p.options.hevc) Text("Format ini menggunakan HEVC",color=Gold,fontSize=12.sp)
        if (fmt?.fps==60) {
            val blocked=info.ready && info.format==null && (kit.mode.video || fmt !in available)
            val label=when {
                blocked && fmt in available -> "Sesi ditolak. Ketuk 60 untuk mencoba lagi atau pilih format lain."
                blocked -> "60 fps tidak tersedia di sini. Pilih format lain."
                kit.mode.video && info.sensorRate>0 -> "Target 60 fps · sensor ${kotlin.math.round(info.sensorRate).toInt()} fps"
                else -> "Target 60 fps"
            }
            Text(label,Modifier.fillMaxWidth(),textAlign=TextAlign.Center,
                fontSize=12.sp,color=if(blocked || kit.mode.video && info.sensorRate>0 && info.sensorRate<54) Gold else Ash)
            if (blocked) Formats.fallback(available)?.let { other ->
                TextButton(onClick={kit.setFormat(other)}) { Text("Pilih ${other.title}") }
            }
        }
        if(!advanced) return
        FormatLine("OPEN GATE") {
            Gate.entries.forEach { gate ->
                val next=Formats.nearest(compatible.filter { it.gate==gate },fmt ?: p.video)
                Option(gate.label,fmt?.gate==gate,info.ready && next!=null) {next?.let(kit::setFormat)}
            }
        }
        val can4=available.any {it.quality==Quality.UHD}
        val fast=fmt?.copy(fps=60) in available
        Text("8K ${answer(caps.camera8k)}   ·   4K ${answer(can4)}   ·   Target 60 fps ${answer(fast)}",
            Modifier.fillMaxWidth().padding(top=5.dp),fontSize=10.sp,lineHeight=15.sp,color=Ash,textAlign=TextAlign.Center)
        Text(fmt?.title ?: "Rekaman tidak tersedia",Modifier.fillMaxWidth().padding(bottom=7.dp),
            fontSize=10.sp,lineHeight=14.sp,color=Color.White.copy(.86f),textAlign=TextAlign.Center)
        if(p.options.hdrPlus && fmt in caps.hdrPlus && kit.mode!=Mode.SLOW) {
            Text("HDR10+ memakai warna kamera. Matikan HDR10+ untuk memakai LUT dan LOG.",color=Gold,fontSize=12.sp)
            return
        }
        HorizontalDivider(color=Hairline)
    }
    FormatLine("LUT") {
        Box(Modifier.weight(1f)) {
            Row(Modifier.fillMaxWidth().height(32.dp).clip(CircleShape).background(Color.White.copy(.10f))
                .border(1.dp,Hairline,CircleShape).clickable { list=true }.padding(horizontal=12.dp),
                verticalAlignment=Alignment.CenterVertically) {
                val kind=p.grade.lut
                Text(if(kind==LutKind.IMPORTED) kit.cube?.title ?: "Memuat…" else kind.label,
                    Modifier.weight(1f),fontSize=12.sp,overflow=TextOverflow.Ellipsis,maxLines=1)
                Text("▾",fontSize=13.sp,color=Ash)
            }
            DropdownMenu(expanded=list,onDismissRequest={list=false},containerColor=Color(0xff18181b)) {
                LutKind.entries.filter { it!=LutKind.IMPORTED || kit.cube!=null }.forEach { kind ->
                    DropdownMenuItem(text={
                        Text(if(kind==LutKind.IMPORTED) kit.cube?.title.orEmpty() else kind.label,
                            color=if(p.grade.lut==kind) Gold else Color.White)
                    },onClick={list=false;lut(kind)})
                }
            }
        }
        Spacer(Modifier.width(7.dp))
        Box(Modifier.size(32.dp).background(Color.White.copy(.09f),CircleShape)
            .border(1.dp,Hairline,CircleShape).clip(CircleShape).semantics {contentDescription="Impor LUT .cube"}
            .clickable(!kit.importing) {import.launch(arrayOf("*/*"))},contentAlignment=Alignment.Center) {
            Text(if(kit.importing) "…" else "+",fontWeight=FontWeight.SemiBold,fontSize=16.sp)
        }
    }
    if(video) {
        FormatLine("LOG") {
            listOf("Mati","FAKE LOG","True LOG").forEachIndexed { i,label ->
                val active=(if (p.flat) 1 else 0)==i
                val ink=when {active->Gold;i==2->Ash.copy(.52f);else->Color.White}
                Box(Modifier.weight(if(i==0) .72f else 1f).padding(horizontal=2.dp).height(30.dp)
                    .clip(CircleShape).background(if(active) Gold.copy(.12f) else Color.White.copy(.076f))
                    .border(1.dp,if(active) Gold else Hairline,CircleShape).semantics {selected=active}
                    .clickable(i<2,role=Role.RadioButton) { kit.update(p.copy(flat=i==1)) },
                    contentAlignment=Alignment.Center) {
                    Text(label,maxLines=1,color=ink,fontSize=10.sp,fontWeight=FontWeight.Bold)
                }
            }
        }
    }
    val note=when {
        !video -> "LUT mewarnai pratinjau serta JPEG dan HEIF standar. Pilih VIDEO untuk mengatur resolusi, frame rate, dan LOG."
        caps.tenBit -> "Sensor melaporkan 10-bit. Mode ini memakai SDR 8-bit. FAKE LOG meratakan kontras sebelum LUT."
        else -> "FAKE LOG meratakan warna SDR 8-bit sebelum LUT. True LOG memerlukan profil LOG kamera dan encoder 10-bit."
    }
    Text(note,Modifier.fillMaxWidth().padding(top=8.dp),textAlign=TextAlign.Center,color=Ash,
        fontSize=10.sp,lineHeight=14.sp)
}
