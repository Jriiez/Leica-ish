package id.jristudio.leicaish.ui

import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import id.jristudio.leicaish.Kit
import id.jristudio.leicaish.model.*
import id.jristudio.leicaish.storage.Shot
import id.jristudio.leicaish.storage.Watermarks
import kotlin.math.roundToInt

@Composable
private fun Pills(names:List<String>,index:Int,select:(Int)->Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
        names.forEachIndexed {i,label->
            val ink=if(i==index) Gold else Color.White
            Box(Modifier.weight(1f).heightIn(min=43.dp).clip(CircleShape)
                .background(if(i==index) Gold.copy(.13f) else Color.Black.copy(.22f))
                .border(1.dp,ink.copy(if(i==index) .86f else .23f),CircleShape)
                .semantics {selected=i==index}.clickable(role=Role.RadioButton){select(i)}
                .padding(4.dp),contentAlignment=Alignment.Center) {
                Text(label,color=ink,fontSize=13.sp,textAlign=TextAlign.Center)
            }
        }
    }
}

@Composable
internal fun LivePanel(kit:Kit) {
    val opt=kit.prefs.live
    val hw=kit.info.capabilities.stabilizers
    val modes=opt.modes(hw)
    fun save(next:LiveOptions)=kit.update(kit.prefs.copy(live=next))
    Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally) {
        Text(if(kit.motion) "Aktif" else "Mati",fontSize=24.sp,fontWeight=FontWeight.Bold)
        Row(horizontalArrangement=Arrangement.spacedBy(27.dp)) {
            for(on in listOf(true,false)) {
                IconButton(onClick={kit.motion=on},modifier=Modifier.size(62.dp).semantics {
                    selected=on==kit.motion
                    contentDescription=if(on) "Aktifkan Live" else "Matikan Live"
                }) {
                    Glyph(Symbol.MOTION,if(on==kit.motion) Gold else Color.White,Modifier.size(33.dp),!on)
                }
            }
        }
        Text("Durasi Klip: ${opt.tenths/10f} d (${opt.beforeUs/1_000_000f} d sebelum shutter)",
            fontSize=13.sp,textAlign=TextAlign.Center)
        Slider(opt.tenths.toFloat(),{save(opt.copy(tenths=it.roundToInt()))},
            Modifier.fillMaxWidth().semantics {contentDescription="Durasi Klip"},steps=14,valueRange=15f..30f)
        if(modes.size>1) {
            Text("Stabilisasi Live · ${opt.effective(hw).title}",fontWeight=FontWeight.Medium)
            Pills(modes.map {it.title},modes.indexOf(opt.effective(hw))) {save(opt.copy(stabilization=modes[it]))}
        }
        Text("JPEG dengan klip tanpa suara. Saat Live baru aktif, bagian sebelum rana bisa lebih singkat.",
            fontSize=12.sp,color=Color.LightGray,textAlign=TextAlign.Center)
    }
}

// Original illustration for previews. The same renderer writes the final photograph.
private fun landscape(w:Int,h:Int):Bitmap {
    val out=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
    val c=android.graphics.Canvas(out)
    val p=Paint(Paint.ANTI_ALIAS_FLAG)
    c.scale(w/320f,h/190f)
    p.shader=LinearGradient(0f,0f,0f,170f,0xff215780.toInt(),0xffe2dfc9.toInt(),Shader.TileMode.CLAMP)
    c.drawRect(0f,0f,320f,190f,p)
    p.shader=null
    p.color=0xffffdb8e.toInt();c.drawCircle(85f,86f,27f,p)
    p.color=0xff638e92.toInt();c.drawCircle(12f,269f,167f,p)
    p.color=0xff224761.toInt();c.drawCircle(280f,292f,206f,p)
    p.color=0xffe4cfaa.toInt();p.style=Paint.Style.STROKE;p.strokeWidth=7f
    repeat(3){c.drawCircle(280f,292f,199f-it*19,p)}
    return out
}

@Composable
internal fun WatermarkPanel(kit:Kit) {
    val p=kit.prefs
    val style=p.mark
    val time=remember {System.currentTimeMillis()}
    fun save(next:MarkStyle)=kit.update(kit.prefs.copy(watermark=true,mark=next))
    Toggle("Watermark",p.watermark) {kit.update(kit.prefs.copy(watermark=it))}
    @Composable fun Preview(mark:MarkStyle,large:Boolean) {
        val picture=remember(mark,large,p.grade.look) {
            val out=if(large) landscape(720,480) else landscape(300,300)
            Watermarks.draw(out,Shot(Scene(grade=p.grade),0,true,time=time,style=mark))
            out.asImageBitmap()
        }
        Image(picture,null,Modifier.fillMaxWidth().aspectRatio(if(large) 1.5f else 1f)
            .clip(RoundedCornerShape(13.dp)),contentScale=ContentScale.Fit)
    }
    if(p.watermark) {
        Text(style.template.title,Modifier.fillMaxWidth().padding(bottom=8.dp),color=Gold,
            fontSize=18.sp,textAlign=TextAlign.Center,fontWeight=FontWeight.SemiBold)
        Preview(style,true)
        if(style.template==Template.GLASS) {
            Adjust("Tinggi",style.height,.6f..1.6f) {save(style.copy(height=it))}
            Adjust("Lebar",style.width,.48f..1f) {save(style.copy(width=it))}
            Adjust("Kebulatan",style.round) {save(style.copy(round=it))}
            TextButton(onClick={save(MarkStyle(template=Template.GLASS))}) {Text("Reset",color=Gold)}
        }
        if(style.template.group==MarkGroup.TIME) Text("Koordinat hanya dicetak jika Info lokasi aktif dan posisi tersedia.",
            color=Color.LightGray,fontSize=12.sp)
    }
    MarkGroup.entries.forEach {group->
        Text(group.title,Modifier.padding(top=17.dp,bottom=9.dp),fontSize=15.sp,fontWeight=FontWeight.SemiBold)
        Template.entries.filter {it.group==group}.chunked(3).forEach {items->
            Row(Modifier.fillMaxWidth().padding(bottom=8.dp),horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                items.forEach {t->
                    val active=t==style.template && p.watermark
                    val shape=RoundedCornerShape(15.dp)
                    Column(Modifier.weight(1f).clip(shape).border(1.dp,if(active) Gold else Color.Transparent,shape)
                        .semantics {selected=active}.clickable(role=Role.RadioButton){save(style.copy(template=t))}
                        .padding(2.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                        Preview(if(t==Template.GLASS) style.copy(template=t) else MarkStyle(t),false)
                        Text(t.title,Modifier.padding(vertical=5.dp),color=if(active) Gold else Color.White,
                            fontSize=11.sp,textAlign=TextAlign.Center,lineHeight=14.sp)
                    }
                }
                repeat(3-items.size){Spacer(Modifier.weight(1f))}
            }
        }
    }
}

@Composable
internal fun GlassEditor(kit:Kit) {
    val g=kit.prefs.glass
    fun save(next:Glass)=kit.update(kit.prefs.copy(glass=next))
    val art=remember {landscape(640,380)}
    val blur=remember(g.blur,g.finish) {
        val z=if(g.finish==Finish.MATTE) 1 else (2+g.blur*16).roundToInt()
        Bitmap.createScaledBitmap(art,640/z,380/z,true).asImageBitmap()
    }
    var sample by remember {mutableIntStateOf(1)}
    val matte=g.finish==Finish.MATTE
    val liquid=g.finish==Finish.LIQUID
    val shape=RoundedCornerShape(if(g.ui==CameraUi.IOS27) 30.dp else 17.dp)
    Box(Modifier.fillMaxWidth().aspectRatio(640f/380f).clip(RoundedCornerShape(19.dp))) {
        Image(art.asImageBitmap(),null,Modifier.matchParentSize(),contentScale=ContentScale.FillBounds)
        Box(Modifier.matchParentSize().padding(horizontal=12.dp,vertical=14.dp),contentAlignment=Alignment.BottomCenter) {
            Box(Modifier.fillMaxWidth().height(47.dp).clip(shape)
                .border(1.dp,Color.White.copy(if(liquid) .18f+.7f*g.rim else .15f),shape)) {
                Image(blur,null,Modifier.matchParentSize(),contentScale=ContentScale.Crop,alignment=Alignment.BottomCenter)
                Box(Modifier.matchParentSize().background(Color(0xff10121c).copy(if(matte) 1f else .27f+g.tint*.54f)))
                if(liquid) Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
                    Color.White.copy(g.rim*.52f),Color.Transparent,Color.White.copy(g.bend*.24f)))))
                Row(Modifier.fillMaxSize().padding(4.dp)) {
                    listOf("VIDEO","FOTO","PRO").forEachIndexed {i,label->
                        Box(Modifier.weight(1f).fillMaxHeight().clip(shape).background(Color.White.copy(if(i==sample) .22f else 0f))
                            .clickable{sample=i},contentAlignment=Alignment.Center) {
                            Text(label,fontSize=12.sp,fontWeight=FontWeight.Medium,color=if(i==sample) Gold else Color.White)
                        }
                    }
                }
            }
        }
    }
    Adjust("Jernih → Berwarna",g.tint) {save(g.copy(tint=it))}
    Pills(listOf("Liquid Glass","Buram","Mati"),2-g.finish.ordinal) {save(g.copy(finish=Finish.entries[2-it]))}
    Text("Camera UI",fontWeight=FontWeight.Medium,modifier=Modifier.padding(top=9.dp))
    Pills(CameraUi.entries.map{it.title},g.ui.ordinal) {save(g.copy(ui=CameraUi.entries[it]))}
}
