package id.jristudio.leicaish.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.jristudio.leicaish.Kit
import id.jristudio.leicaish.model.Stabilizer

@Composable
internal fun StabilizationPanel(kit:Kit) {
    val info=kit.info
    val modes=info.capabilities.stabilizers
    val current=info.stabilizer.takeIf { it in modes } ?: Stabilizer.OFF
    Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally) {
        Text(current.label,color=Color.White,fontSize=25.sp,lineHeight=30.sp,
            fontWeight=FontWeight.Bold,textAlign=TextAlign.Center)
        Row(Modifier.fillMaxWidth().padding(vertical=12.dp).selectableGroup(),
            horizontalArrangement=Arrangement.SpaceEvenly) {
            modes.forEach { option ->
                val active=option==current
                val ink=if(active) Gold else Color.White
                Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                    .selectable(selected=active,enabled=info.ready && !kit.busy,
                        role=Role.RadioButton,onClick={kit.camera.stabilize(option)})
                    .padding(vertical=7.dp),
                    horizontalAlignment=Alignment.CenterHorizontally) {
                    Box(Modifier.size(48.dp).glassButton(active),contentAlignment=Alignment.Center) {
                        val icon=when(option) {
                            Stabilizer.SUPER -> Symbol.SUPER
                            Stabilizer.OIS -> Symbol.OPTICAL
                            else -> Symbol.STABLE
                        }
                        Glyph(icon,ink,Modifier.size(29.dp),option==Stabilizer.OFF)
                    }
                    Text(option.label,Modifier.padding(top=7.dp),color=ink,fontSize=11.sp,
                        textAlign=TextAlign.Center,lineHeight=14.sp,fontWeight=FontWeight.Medium)
                }
            }
        }
        if (modes.size==1) {
            Text("Stabilisasi tidak tersedia untuk sesi ini.",color=Color.White,fontSize=13.sp)
        } else if (current==Stabilizer.SUPER) {
            Text("EIS pada pratinjau dan video. Sudut pandang bisa menyempit.",
                Modifier.padding(bottom=12.dp),color=Color.White.copy(.86f),fontSize=12.sp,
                textAlign=TextAlign.Center,lineHeight=16.sp)
        }
        if (Stabilizer.OIS in modes) {
            val status=when(info.oisActive) {
                true -> "Aktif"
                false -> "Mati"
                null -> "Belum dilaporkan"
            }
            Text("OIS: $status",Modifier.glassButton(info.oisActive==true)
                .padding(horizontal=16.dp,vertical=8.dp),
                color=if(info.oisActive==true) Gold else Color.White,fontSize=12.sp,
                fontWeight=FontWeight.Medium)
        }
    }
}
