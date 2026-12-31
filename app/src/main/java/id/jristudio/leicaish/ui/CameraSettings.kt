package id.jristudio.leicaish.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import id.jristudio.leicaish.Kit
import id.jristudio.leicaish.model.*
import kotlin.math.roundToInt

private val CardInk=Color(0xff1c1c1e)
private val Muted=Color(0xffa2a2a7)
@Composable
private fun Category(label:String) {
    Text(label,Modifier.padding(start=12.dp,top=13.dp),color=Muted,fontSize=14.sp,fontWeight=FontWeight.Medium)
}

@Composable
private fun Group(children:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardInk),content=children)
}

@Composable
private fun Setting(title:String, description:String="", value:String="", checked:Boolean?=null,
                    enabled:Boolean=true, tap:()->Unit) {
    val interaction=if(checked!=null) Modifier.toggleable(checked,enabled,Role.Switch){tap()}
        else Modifier.clickable(enabled,role=Role.Button,onClick=tap)
    Row(Modifier.fillMaxWidth().alpha(if(enabled) 1f else .58f).then(interaction)
        .drawBehind {drawLine(Color(0xff37373a),androidx.compose.ui.geometry.Offset(16.dp.toPx(),size.height),androidx.compose.ui.geometry.Offset(size.width,size.height),.7.dp.toPx())}
        .heightIn(min=54.dp).padding(horizontal=16.dp,vertical=if(checked!=null) 6.dp else 13.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title,color=Color.White,fontSize=16.5.sp,lineHeight=21.sp,letterSpacing=(-.22).sp)
            if(description.isNotEmpty()) Text(description,Modifier.padding(top=3.dp),fontSize=13.5.sp,
                lineHeight=17.6.sp,letterSpacing=(-.08).sp,color=Muted)
        }
        Spacer(Modifier.width(12.dp))
        if(checked!=null) {
            LensSwitch(checked,enabled) {if(it!=checked) tap()}
        } else {
            if(value.isNotBlank()) Text(value,color=Muted,fontSize=14.sp,lineHeight=18.sp,modifier=Modifier.widthIn(max=147.dp))
            Glyph(Symbol.BACK,Color(0xff808085),Modifier.size(18.dp).rotate(180f))
        }
    }
}
@Composable
private fun Choice(title:String, choices:List<String>, selected:Int, hint:String="",enabled:Boolean=true,
                   set:(Int)->Unit) {
    var show by remember { mutableStateOf(false) }
    Setting(title,hint,choices.getOrNull(selected) ?: "Otomatis",enabled=enabled) {show=true}
    if(show) AlertDialog(onDismissRequest={show=false},containerColor=CardInk,title={Text(title,fontSize=20.sp)},
        text={
            Column(Modifier.verticalScroll(rememberScrollState())) {
                choices.forEachIndexed { i,label ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .clickable(role=Role.RadioButton){show=false;set(i)}.padding(vertical=13.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        RadioButton(i==selected,null,colors=RadioButtonDefaults.colors(selectedColor=Gold))
                        Text(label,Modifier.padding(start=12.dp),color=if(i==selected) Gold else Color.White,fontSize=16.sp)
                    }
                }
            }
        },confirmButton={TextButton(onClick={show=false}) {Text("Tutup")}})
}

@Composable
internal fun SettingsPage(kit:Kit,audio:()->Unit,selection:MutableIntState,open:(Panel)->Unit,back:()->Unit) {
    val tab=selection.intValue
    val shortScreen=LocalConfiguration.current.screenHeightDp<520
    val p=kit.prefs
    val o=p.options
    val info=kit.info
    val caps=info.capabilities
    val context=LocalContext.current
    val scroll=key(tab) { rememberScrollState() }
    val spec=info.format.takeIf {kit.mode.video} ?: p.video
    val canHdr=spec in caps.hdrPlus && kit.mode!=Mode.SLOW
    val canHevc=spec in caps.hevc
    fun save(value:StudioOptions)=kit.options(value)
    @Composable fun Tracking(video:Boolean) {
        Setting("Fokus pelacakan gerakan",
            if(caps.faceFocus) "Ikuti wajah yang bergerak. Tahan subjek untuk mengunci fokus."
            else "Lensa ini tidak menyediakan deteksi wajah dan area fokus.",
            checked=o.tracking(video) && caps.faceFocus,enabled=caps.faceFocus) {
            save(if(video) o.copy(trackingVideo=!o.trackingVideo) else o.copy(trackingPhoto=!o.trackingPhoto))
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)
        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top+WindowInsetsSides.Horizontal))) {
        Column(Modifier.align(Alignment.TopCenter).widthIn(max=650.dp).fillMaxSize()
            .padding(horizontal=14.dp).padding(top=if(shortScreen) 0.dp else 9.dp)) {
            Box(Modifier.fillMaxWidth().height(58.dp),contentAlignment=Alignment.Center) {
                IconButton(onClick={if(tab==0) back() else selection.intValue=0},
                    modifier=Modifier.align(Alignment.CenterStart).size(42.dp)
                    .background(Color.White.copy(.11f),CircleShape).border(1.dp,Color.White.copy(.13f),CircleShape)
                    .semantics {contentDescription=if(tab==0) "Kembali ke kamera" else "Pengaturan utama"}) {
                    Glyph(Symbol.BACK,Color.White,Modifier.size(21.dp))
                }
                Text(listOf("Pengaturan","Rekam Video","Format","Pertahankan Pengaturan")[tab],
                    Modifier.padding(horizontal=50.dp),fontSize=17.sp,fontWeight=FontWeight.SemiBold,
                    color=Color.White,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                if(tab==0) IconButton(onClick={open(Panel.ABOUT)},modifier=Modifier.align(Alignment.CenterEnd)
                    .semantics {contentDescription="Info Leica-ish"}) {Glyph(Symbol.INFO,Color.White,Modifier.size(23.dp))}
            }
            key(tab) {
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).padding(top=10.dp,bottom=42.dp),
                    verticalArrangement=Arrangement.spacedBy(11.dp)) {
                    when(tab) {
                        0 -> {
                            Group {
                                Setting("Rekam Video",value="${spec.quality.label} pada ${spec.fps} fps",
                                    enabled=caps.videos.isNotEmpty()){selection.intValue=1}
                                Setting("Format",value=if(o.heif && caps.heif) "HEIF" else "JPEG"){selection.intValue=2}
                                Setting("Pertahankan Pengaturan"){selection.intValue=3}
                                Setting("Mikrofon",checked=kit.audio,tap=audio)
                                Choice("Fungsi tombol Volume",Volume.entries.map {it.title},o.volume.ordinal) {save(o.copy(volume=Volume.entries[it]))}
                            }
                            Category("Komposisi")
                            Group {
                                Setting("Kisi (Grid)",checked=p.grid){kit.update(p.copy(grid=!p.grid))}
                                Setting("Waterpas (Level)",checked=p.level){kit.update(p.copy(level=!p.level))}
                                Setting("Cerminkan Kamera Depan",checked=o.mirror){save(o.copy(mirror=!o.mirror))}
                                Setting("Garis bantu lainnya"){open(Panel.GUIDE)}
                            }
                            Category("Pengambilan Foto")
                            Group {
                                Setting("Gaya Fotografi",value=p.grade.look.label,enabled=!kit.mode.video){open(Panel.LOOKS)}
                                Setting("Live Photo",value=if(kit.motion) "${p.live.tenths/10f} d" else "Mati",
                                    enabled=kit.encode && !kit.mode.video && !info.fullRes && kit.mode!=Mode.NIGHT){open(Panel.LIVE)}
                                Setting("Watermark",value=if(p.watermark) p.mark.template.title else "Mati"){open(Panel.WATERMARK)}
                            }
                            Group {
                                val wide=caps.wideMm.roundToInt()
                                val stops=(listOf(wide)+listOf(24,26,28,35,50).filter { it>wide && it<=caps.wideMm*info.maxZoom }).distinct()
                                Choice("Jarak fokus bawaan kamera utama",stops.map { "$it mm" },
                                    stops.indexOf(o.mm).coerceAtLeast(0),"Ekuivalen 35 mm. Pilihan di atas 1× memakai zoom.",!info.front && !info.fullRes) {
                                    save(o.copy(mm=if(it==0) 0 else stops[it]))
                                }
                                Tracking(false)
                            }
                            Group {
                                Choice("Tipe rana",Shutter.entries.map {it.title},o.shutter.ordinal,
                                    "Pilih tombol, sentuhan pada layar, atau timer.") {save(o.copy(shutter=Shutter.entries[it]))}
                                Setting("Setelan mode Pro","RAW, fokus, histogram dan kurva cahaya") {open(Panel.PRO)}
                            }
                            Group {
                                Setting("HDR foto","Pemrosesan bawaan kamera.",checked=info.hdr,enabled=!kit.mode.video && caps.hdr && !info.fullRes && kit.mode!=Mode.NIGHT) {kit.toggleHdr()}
                                Setting("Resolusi sensor",value="${info.mp} MP",enabled=kit.mode==Mode.PHOTO) {open(Panel.RES)}
                                Setting("Pratinjau 60 fps","Jika didukung oleh lensa dan suhu perangkat.",checked=p.prefer60) {kit.update(p.copy(prefer60=!p.prefer60))}
                            }
                            Category("Suara & lokasi")
                            Group {
                                Setting("Bunyi rana","Mengikuti mode hening perangkat.",checked=o.sound) {save(o.copy(sound=!o.sound))}
                                Choice("Efek bunyi rana",listOf("Film","Klik"),if(o.film) 0 else 1,enabled=o.sound) {save(o.copy(film=it==0))}
                            }
                            Group {
                                val modes=caps.banding.ifEmpty { listOf(Band.AUTO) }
                                Choice("Anti banding",modes.map {it.title},modes.indexOf(o.band).coerceAtLeast(0),
                                    "Sesuaikan frekuensi lampu untuk mengurangi garis pada gambar.",caps.banding.isNotEmpty()) {
                                    save(o.copy(band=modes[it]))
                                }
                                Setting("Info lokasi","Simpan koordinat dalam metadata foto dan video. Lokasi dapat terlihat saat dibagikan.",
                                    checked=o.location) {if(o.location) save(o.copy(location=false)) else kit.requestLocation()}
                            }
                            Group {
                                Setting("Liquid Glass",value=p.glass.finish.label) { open(Panel.GLASS) }
                                Setting("Camera Info / Debug","Lensa, sensor dan laporan perekaman") {open(Panel.DEBUG)}
                                Setting("Periksa pembaruan","Versi saat ini 0.8.0",value="GitHub") {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/Jriiez/Leica-ish/releases/latest"))) }
                                        .onFailure {kit.message("Peramban tidak tersedia")}
                                }
                            }
                        }
                        1 -> {
                            Group {
                                Column(Modifier.padding(13.dp)){FormatPanel(kit,true)}
                            }
                            Group {
                                if(kit.mode.video && caps.stabilizers.size>1) {
                                    Choice("Stabilisasi",caps.stabilizers.map {if(it==Stabilizer.OFF) "Mati" else it.name},
                                        caps.stabilizers.indexOf(info.stabilizer)) {kit.camera.stabilize(caps.stabilizers[it])}
                                }
                                Tracking(true)
                                Setting("Laju bingkai otomatis","Pada 24/30 fps, sesuaikan laju saat redup atau panas. Target 60 fps tetap dipertahankan.",
                                    checked=o.autoRate) {save(o.copy(autoRate=!o.autoRate))}
                                Setting("Izinkan tandai video","Ketuk Tandai saat merekam. Lihat penanda di pemutar yang mendukung bab MP4.",
                                    checked=o.tags) {save(o.copy(tags=!o.tags))}
                                Setting("Perekaman AOD","Redupkan layar setelah 3 menit tanpa sentuhan.",
                                    checked=o.dim) {save(o.copy(dim=!o.dim))}
                            }
                        }
                        2 -> {
                            Group {
                                Choice("Format gambar",if(caps.heif) listOf("JPEG","HEIF") else listOf("JPEG"),
                                    if(o.heif && caps.heif) 1 else 0,if(caps.heif) "Live, RAW dan resolusi penuh memakai JPEG."
                                    else "Encoder HEIF tidak tersedia.") {save(o.copy(heif=it==1))}
                                Choice("Kualitas gambar",listOf("Tinggi","Standar"),if(o.high) 0 else 1) {save(o.copy(high=it==0))}
                            }
                            Group {
                                Choice("Pengkodean video",if(canHevc) listOf("H.264","HEVC") else listOf("H.264"),
                                    if(canHevc && o.hevc) 1 else 0,if(canHevc) "" else "HEVC tidak tersedia untuk format ini.") {
                                    save(o.copy(hevc=it==1,hdrPlus=it==1 && o.hdrPlus))
                                }
                                Setting("HDR10+",if(canHdr) "Video HEVC 10-bit dari kamera. Pratinjau SDR tanpa gaya Leica, LOG, atau LUT."
                                    else "Perlu profil HEVC HDR10+ dan pratinjau SDR yang bisa dipakai bersamaan.",
                                    checked=canHdr && o.hdrPlus,enabled=canHdr) {
                                    save(o.copy(hdrPlus=!o.hdrPlus,hevc=true))
                                }
                            }
                        }
                        3 -> Group {
                            Setting("Mode kamera","Buka kembali mode terakhir. Gaya warna dan format selalu disimpan.",
                                checked=o.rememberMode) {save(o.copy(rememberMode=!o.rememberMode,lastMode=kit.mode))}
                        }
                    }
                }
            }
        }
    }
}
