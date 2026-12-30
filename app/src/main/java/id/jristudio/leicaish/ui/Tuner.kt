package id.jristudio.leicaish.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import id.jristudio.leicaish.Kit
import id.jristudio.leicaish.model.*
import kotlin.math.roundToInt

@Composable
internal fun TunerBody(kit: Kit, panel: Panel, microphone: ()->Unit, open: (Panel)->Unit, close: ()->Unit) {
    val p = kit.prefs
    val g = p.glass
    val t = p.grade
    fun glass(value: Glass) = kit.update(kit.prefs.copy(glass=value))
    fun tone(value: Grade) = kit.update(kit.prefs.copy(grade=value))
    val info=kit.info
    val caps=info.capabilities
    when(panel) {
        Panel.GLASS -> {
            Section("Gaya permukaan")
            Choose(listOf("Biasa","Liquid Glass"),if (g.finish == Finish.LIQUID) 1 else 0) {
                glass(g.copy(finish=if (it == 1) Finish.LIQUID else Finish.CLASSIC))
            }
            if (g.finish != Finish.LIQUID) {
                Choose(listOf("Solid Matte","Classic Glass"),g.finish.ordinal) {
                    glass(g.copy(finish=Finish.entries[it]))
                }
            }
            when (g.finish) {
                Finish.MATTE -> Detail("Hitam pekat dengan garis tipis. Blur dan refraksi dimatikan.")
                Finish.CLASSIC -> Detail("Latar buram tanpa refraksi. Radius bisa disetel di bawah.")
                Finish.LIQUID -> Detail("Cahaya mengikuti kemiringan. Refraksi membelokkan gambar di tepi kaca.")
            }
            if (g.finish != Finish.MATTE) {
                val level = if (g.blur < .34f) "rendah" else if (g.blur < .67f) "sedang" else "tinggi"
                Adjust("Radius blur · $level",g.blur) { glass(g.copy(blur=it)) }
            }
            if (g.finish == Finish.LIQUID) {
                Adjust("Refraksi",g.bend) { glass(g.copy(bend=it)) }
                Adjust("Opasitas kilau tepi",g.rim) { glass(g.copy(rim=it)) }
                Choose(Edge.entries.map { it.label },g.edge.ordinal) { glass(g.copy(edge=Edge.entries[it])) }
                Toggle("Pantulan mengikuti kemiringan",g.tilt) { glass(g.copy(tilt=it)) }
            }
            Section("Daya dan suhu")
            Toggle("Adaptive Power Guard",g.guard) { glass(g.copy(guard=it)) }
            if (g.guard) Adjust("Ambang baterai",g.threshold/100f,.10f.. .40f) {
                glass(g.copy(threshold=(it*100).roundToInt()))
            }
            val status = when(kit.power.stage(g)) {
                2 -> "Solid Matte sementara"
                1 -> "Blur dan refraksi dikurangi"
                else -> "Gaya pilihan aktif"
            }
            Detail("$status  •  Baterai ${kit.power.battery}%  •  Termal ${kit.power.thermal}")
            TextButton(onClick={glass(Glass())}) { Text("Pulihkan gaya awal") }
        }
        Panel.TONE -> {
            Adjust("Intensitas Leica",t.strength) { tone(t.copy(strength=it)) }
            Section("Profil terinspirasi Leica")
            Look.entries.forEach { profile ->
                val active = t.look == profile
                val subtitle = when (profile) {
                    Look.AUTHENTIC -> "Warna natural, bayangan dalam, sorotan lembut"
                    Look.VIVID -> "Midtone hidup, merah dan kuning lebih kuat"
                    Look.MONO -> "Monokrom kontras tinggi dengan grain terukur"
                    Look.ORIGINAL -> "Warna dasar tanpa kurva, vignette atau grain Leica"
                }
                Row(Modifier.fillMaxWidth().padding(vertical=4.dp).clip(RoundedCornerShape(18.dp))
                    .background(if (active) Gold.copy(.10f) else Color(0xff202025))
                    .clickable { tone(t.copy(look=profile)) }.padding(13.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(34.dp).background(if (active) Gold else Color(0xff37373e),CircleShape),
                        contentAlignment=Alignment.Center) {
                        Text(profile.short,color=if (active) Color.Black else Color.White,fontSize=12.sp,fontWeight=FontWeight.Bold)
                    }
                    Column(Modifier.padding(start=13.dp)) {
                        Text(profile.label,color=if (active) Gold else Color.White,fontWeight=FontWeight.Medium)
                        Text(subtitle,color=Ash,fontSize=12.sp,lineHeight=17.sp)
                    }
                }
            }
        }
        Panel.STYLE -> {
            Adjust("Intensitas Leica",t.strength) { tone(t.copy(strength=it)) }
            Toggle("Vignette optik",t.vignette>0f) { tone(t.copy(vignette=if(it) .22f else 0f)) }
            Adjust("Tona",t.tone,-1f..1f) { tone(t.copy(tone=it)) }
            Adjust("Kontras",t.contrast,-1f..1f) { tone(t.copy(contrast=it)) }
            Adjust("Vignette",t.vignette) { tone(t.copy(vignette=it)) }
            Adjust("Film grain",t.grain) { tone(t.copy(grain=it)) }
            Adjust("Kehangatan",t.warmth,-1f..1f) { tone(t.copy(warmth=it)) }
            Adjust("Tint · hijau ke magenta",t.tint,-1f..1f) { tone(t.copy(tint=it)) }
            TextButton(onClick={tone(Grade(look=t.look))}) { Text("Pulihkan nilai awal") }
        }
        Panel.GUIDE -> {
            Toggle("Tanda tengah",p.options.center) { kit.options(p.options.copy(center=it)) }
            Toggle("Sudut bingkai",p.corners) { kit.update(p.copy(corners=it)) }
            Toggle("Grid 3 × 3",p.grid) { kit.update(p.copy(grid=it)) }
            Toggle("Horizon digital",p.level) { kit.update(p.copy(level=it)) }
            Toggle("AI Compose",p.assist) { kit.update(p.copy(assist=it)) }
            Detail("Bantuan komposisi memperkirakan area berkontras tinggi pada sembilan zona. Analisis lokal berhenti selama perekaman dan penghematan daya.")
        }
        Panel.RATIO -> {
            if (info.fullRes || kit.mode==Mode.XPAN) Detail("Rasio terkunci untuk ${kit.ratioLabel()}.")
            else Choose(Frame.entries.map { it.label },p.frame.ordinal) {
                kit.update(p.copy(frame=Frame.entries[it]))
                close()
            }
        }
        Panel.EV -> {
            if(info.minEV<info.maxEV) {
                Section("Kompensasi cahaya  %+.2f EV".format(info.ev))
                Slider(info.ev,onValueChange={kit.camera.expose(it)},valueRange=info.minEV..info.maxEV)
                TextButton(onClick={kit.camera.expose(0f)}) { Text("Kembali ke 0 EV") }
            } else Detail("Kompensasi EV tidak tersedia untuk lensa ini.")
        }
        Panel.TOOLS -> {
            Section("Kurva cahaya")
            Canvas(Modifier.fillMaxWidth().height(114.dp).background(Color.Black.copy(.32f),RoundedCornerShape(14.dp))) {
                var last=androidx.compose.ui.geometry.Offset(0f,size.height)
                for(i in 1..64) {
                    val x=i/64f
                    val y=x+.76f*t.curve*x*(1f-x)
                    val next=androidx.compose.ui.geometry.Offset(x*size.width,(1f-y)*size.height)
                    drawLine(Gold,last,next,1.6.dp.toPx())
                    last=next
                }
            }
            Adjust("Midtone",t.curve,-1f..1f) {tone(t.copy(curve=it))}
            Toggle("Histogram luminans",p.histogram) {kit.update(p.copy(histogram=it))}
            Toggle("Zebra sorotan tinggi",p.zebras) {kit.update(p.copy(zebras=it))}
            Toggle("Focus peaking",p.peaking) {kit.update(p.copy(peaking=it))}
            Detail("Histogram berhenti saat merekam atau hemat daya. Kurva memengaruhi hasil SDR kecuali FAKE LOG dan JPEG resolusi penuh.")
            if(kit.mode.video) TextButton(onClick={open(Panel.FORMAT)}) { Text("FORMAT") }
        }
        Panel.PRO -> {
            Row {
                TextButton(onClick={open(Panel.TONE)}) {Text("Filter")}
                TextButton(onClick={open(Panel.STYLE)}) {Text("Warna")}
                TextButton(onClick={open(Panel.TOOLS)}) {Text("Alat")}
            }
            if(kit.mode.video) {
                TextButton(onClick=kit::cycleStabilization,enabled=info.capabilities.stabilizers.size>1) {
                    Text("Stabilisasi  ·  ${info.stabilizer.name}")
                }
            } else TextButton(onClick={kit.camera.macro()}) {
                Text(if(info.macro) "Matikan makro" else "Makro / fokus tengah")
            }
            CameraInfo(kit)
            if(!kit.mode.video) {
                if (info.raw && !info.fullRes) Toggle("RAW + JPEG",info.rawActive) {kit.camera.setRaw(it)}
                else Detail("RAW tidak tersedia untuk kombinasi ini.")
                Toggle("Coba pratinjau 60 fps",p.prefer60) {kit.update(p.copy(prefer60=it))}
            }
            Toggle("Mikrofon untuk video",kit.audio) {microphone()}
            Toggle("Watermark model perangkat",p.watermark) {kit.update(p.copy(watermark=it))}
            Toggle("Sudut bingkai",p.corners) {kit.update(p.copy(corners=it))}
            TextButton(onClick={open(Panel.GLASS)}) {Text("Surface Tuner")}
            TextButton(onClick={open(Panel.FORMAT)}) {Text("FORMAT  ·  LUT")}
        }
        Panel.DEBUG -> CameraInfo(kit,true)
        Panel.RES -> {
            val available=caps.fullMp>0 && info.zoom==1f && !info.front
            Section("Ukuran keluaran sensor")
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                @Composable fun RowScope.Choice(label: String,active:Boolean,enabled:Boolean,action:()->Unit) {
                    OutlinedButton(onClick=action,modifier=Modifier.weight(1f),enabled=enabled) {
                        Text(label,color=if(active) Gold else if(enabled) Color.White else Ash.copy(.4f))
                    }
                }
                Choice(if(info.fullRes) "Standar" else "${info.mp} MP",!info.fullRes,info.ready) {
                    if(info.fullRes) kit.camera.fullRes(false)
                    close()
                }
                Choice(if (caps.fullMp>0) "${caps.fullMp} MP" else "Penuh",info.fullRes,available && info.ready) {
                    if(!info.fullRes) {kit.motion=false;kit.camera.fullRes(true)}
                    close()
                }
            }
            Detail("Resolusi penuh memakai JPEG 3:4 asli kamera 1×. Profil Leica, LUT, Motion, RAW dan watermark tidak diterapkan.")
            if(!available) Detail("Gunakan 1×. Resolusi penuh memerlukan ukuran JPEG 4:3 yang dibuka Camera2 di sesi biasa.")
        }
        Panel.ABOUT -> {
            Section("Leica-ish  ·  v0.7.0")
            Detail("${deviceName(android.os.Build.BRAND,android.os.Build.MODEL)}  ·  Foto dan klip tersimpan di DCIM/Leica-ish. Periksa lensa aktif di Camera Info / Debug.")
            Detail("SINEMATIK menggunakan warna khusus dan mengutamakan 24 fps. POTRET menyesuaikan zoom serta warna kulit. XPAN memotong ke 65:24. MALAM menggabungkan beberapa foto. Jaga posisi hingga proses pemotretan selesai.")
            Detail("Proyek independen tanpa afiliasi resmi dengan produsen perangkat atau Leica.")
        }
        else -> Unit
    }
}

@Composable
private fun Choose(items: List<String>, selected: Int, onChoose: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical=5.dp).background(Color(0xff242429),CircleShape).padding(4.dp)) {
        items.forEachIndexed { i, label ->
            val active = selected == i
            Box(Modifier.weight(1f).height(39.dp).clip(CircleShape)
                .background(if (active) Color(0xff444449) else Color.Transparent)
                .semantics { this.selected = active }.clickable(role=Role.Tab) { onChoose(i) },
                contentAlignment=Alignment.Center) {
                Text(label,fontSize=12.sp,fontWeight=if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color=if (active) Gold else Ash,maxLines=1)
            }
        }
    }
}
@Composable
private fun Section(label: String) {
    Text(label,Modifier.padding(top=19.dp,bottom=7.dp),fontSize=15.sp,color=Gold,fontWeight=FontWeight.Medium)
}
@Composable
private fun Detail(label: String) {
    Text(label,Modifier.padding(vertical=7.dp),color=Color(0xffe0e2e5),fontSize=13.sp,lineHeight=19.sp)
}
@Composable
private fun Toggle(label: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=51.dp).clickable(role=Role.Switch) { change(!value) },
        verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f).padding(end=8.dp),fontSize=14.sp)
        Switch(value,onCheckedChange=change)
    }
}

@Composable
private fun Adjust(label: String, x: Float, range: ClosedFloatingPointRange<Float> = 0f..1f, change: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top=9.dp),horizontalArrangement=Arrangement.SpaceBetween) {
        Text(label,fontSize=14.sp)
        Text("${(x*100).roundToInt()}%",color=Gold,fontSize=14.sp)
    }
    Slider(x,onValueChange={ change((it*100).roundToInt()/100f) },valueRange=range,
        modifier=Modifier.fillMaxWidth().height(41.dp).semantics { contentDescription=label })
}
