package id.jristudio.leicaish.storage

import android.graphics.*
import android.hardware.camera2.CaptureResult
import android.os.Build
import id.jristudio.leicaish.model.*
import java.text.SimpleDateFormat
import java.util.*

object Watermarks {
    fun draw(image:Bitmap,shot:Shot,exposure:CaptureResult?=null) {
        val swap=shot.residual%180!=0
        val w=(if(swap) image.height else image.width).toFloat()
        val h=(if(swap) image.width else image.height).toFloat()
        val u=minOf(w,h)/100f
        val mark=shot.style
        val t=mark.template
        val transform=Matrix().apply {
            postTranslate(-w*.5f,-h*.5f)
            postRotate(-shot.residual.toFloat())
            postTranslate(image.width*.5f,image.height*.5f)
        }
        val c=Canvas(image)
        c.concat(transform)
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val white=Color.WHITE
        val black=Color.rgb(20,20,22)
        val red=Color.rgb(197,24,36)
        val gold=Color.rgb(255,211,85)
        val device=deviceName(Build.BRAND,Build.MODEL)
        val profile=shot.scene.grade.look.label
        val clock=Date(shot.time)
        fun fmt(pattern:String)=SimpleDateFormat(pattern,Locale("id","ID")).format(clock)
        val date=fmt("dd.MM.yyyy")
        val time=fmt("HH:mm")
        val metadata=listOfNotNull(exposure?.get(CaptureResult.LENS_FOCAL_LENGTH)?.let { "$it mm" },
            exposure?.get(CaptureResult.LENS_APERTURE)?.let{"f/$it"},
            exposure?.get(CaptureResult.SENSOR_SENSITIVITY)?.let{"ISO $it"}).joinToString("  ·  ").ifBlank {profile}
        fun text(s:String,x:Float,y:Float,size:Float,color:Int,limit:Float=w-8*u,
                 align:Paint.Align=Paint.Align.LEFT,bold:Boolean=true) {
            p.color=color
            p.typeface=if(bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            p.textAlign=align
            p.textSize=size*u
            p.textSize*=minOf(1f,limit/p.measureText(s).coerceAtLeast(1f))
            c.drawText(s,x,y,p)
        }
        fun bar(y:Float,color:Int) { p.color=color;c.drawRect(0f,h-y*u,w,h,p) }
        fun frame(width:Float,color:Int) {
            p.style=Paint.Style.STROKE;p.color=color;p.strokeWidth=2*width*u
            c.drawRect(0f,0f,w,h,p);p.style=Paint.Style.FILL
        }
        fun shade() {
            p.shader=LinearGradient(0f,h-23*u,0f,h,Color.TRANSPARENT,0xb8000000.toInt(),Shader.TileMode.CLAMP)
            c.drawRect(0f,h-23*u,w,h,p);p.shader=null
        }
        when(t) {
            Template.BAR,Template.CHIPS,Template.MINIMAL -> {
                val chips=t==Template.CHIPS
                if(chips) frame(3f,white)
                bar(if(chips) 17f else 12f,white)
                if(t==Template.MINIMAL) {
                    text(device,w/2,h-6*u,3.6f,black,align=Paint.Align.CENTER)
                    text(metadata,w/2,h-2*u,2.5f,black,align=Paint.Align.CENTER,bold=false)
                } else {
                    text(device,4*u,h-(if(chips) 10 else 5)*u,4f,black,w*.44f)
                    p.color=red;c.drawCircle(w*.54f,h-(if(chips) 11.5f else 6f)*u,2.8f*u,p)
                    text(metadata,w-4*u,h-(if(chips) 10 else 5)*u,2.9f,black,w*.36f,Paint.Align.RIGHT,false)
                    if(chips) listOf(profile,date,time).forEachIndexed { i,v ->
                        val step=(w-8*u)/3
                        val x=4*u+step*i
                        p.color=0xffeaeaee.toInt()
                        c.drawRoundRect(x,h-7*u,x+step-u,h-2*u,u,u,p)
                        text(v,x+step/2-u*.5f,h-3.6f*u,2.4f,black,step-3*u,Paint.Align.CENTER)
                    }
                }
            }
            Template.REG_LEFT,Template.REG_CENTER -> {
                shade()
                val centered=t==Template.REG_CENTER
                val x=if(centered) w/2 else 4*u
                val align=if(centered) Paint.Align.CENTER else Paint.Align.LEFT
                text(device,x,h-7.6f*u,4f,white,align=align)
                text("$profile   ·   $date  $time",x,h-3*u,2.6f,white,align=align,bold=false)
            }
            Template.TIME,Template.BLUE,Template.WARM -> {
                shade()
                val location=shot.gps?.takeIf{shot.options.location}?.let{
                    String.format(Locale.US,"  ·  %.4f, %.4f",it.latitude,it.longitude)
                }.orEmpty()
                if(t==Template.TIME) text(time,4*u,h-8*u,9f,white)
                else {
                    p.color=white
                    c.drawRoundRect(4*u,h-18*u,26*u,h-6.5f*u,u,u,p)
                    p.color=if(t==Template.BLUE) 0xff168ad5.toInt() else 0xffef6228.toInt()
                    c.drawRoundRect(4*u,h-18*u,26*u,h-13*u,u,u,p)
                    text("CHECK-IN",15*u,h-14.3f*u,2.9f,white,20*u,Paint.Align.CENTER)
                    text(time,15*u,h-8*u,4.3f,black,20*u,Paint.Align.CENTER)
                }
                text(fmt("EEEE, dd MMM yyyy")+location,4*u,h-2.6f*u,2.9f,white)
            }
            Template.FILM35,Template.CINEMA,Template.RED,Template.POLAROID,Template.CLASSIC -> {
                val paper=t==Template.POLAROID || t==Template.CLASSIC
                val bg=if(paper) white else if(t==Template.RED) red else black
                val fg=if(paper) black else if(t==Template.FILM35) gold else white
                if(t!=Template.CLASSIC) frame(if(t==Template.POLAROID) 4f else 2f,bg)
                bar(if(t==Template.POLAROID) 18f else 12f,bg)
                if(t==Template.FILM35) {
                    p.color=0xff474744.toInt()
                    for(i in 0..17) {
                        val x=(i+.25f)*w/18
                        c.drawRoundRect(x,h-2.6f*u,x+w/36,h-.6f*u,.42f*u,.42f*u,p)
                    }
                }
                if(t==Template.CINEMA) {
                    text(device,w/2,h-6*u,3.5f,fg,align=Paint.Align.CENTER)
                    text(metadata,w/2,h-2*u,2.4f,fg,align=Paint.Align.CENTER,bold=false)
                } else {
                    text(device,5*u,h-5*u,3.9f,fg,w*.6f)
                    text(date,w-5*u,h-5*u,2.7f,fg,w*.28f,Paint.Align.RIGHT,false)
                    if(t==Template.POLAROID) text(profile,5*u,h-11*u,2.8f,Color.GRAY)
                }
            }
            Template.GLASS -> {
                val half=w*mark.width*.5f
                val height=12*u*mark.height
                val box=RectF(w/2-half,h-3*u-height,w/2+half,h-3*u)
                val radius=height*.5f*mark.round
                val mask=Path().apply{addRoundRect(box,radius,radius,Path.Direction.CW)}
                val blur=Bitmap.createBitmap(64,(64*height/box.width()).toInt().coerceAtLeast(3),Bitmap.Config.ARGB_8888)
                val m=Matrix()
                check(transform.invert(m))
                m.postTranslate(-box.left,-box.top)
                m.postScale(blur.width/box.width(),blur.height/box.height())
                Canvas(blur).drawBitmap(image,m,p)
                c.save();c.clipPath(mask);c.drawBitmap(blur,null,box,p);c.restore()
                blur.recycle()
                p.shader=LinearGradient(0f,box.top,0f,box.bottom,0x70232332,0xbf080910.toInt(),Shader.TileMode.CLAMP)
                c.drawRoundRect(box,radius,radius,p);p.shader=null
                p.style=Paint.Style.STROKE;p.strokeWidth=.24f*u;p.color=0xbbffffff.toInt()
                c.drawRoundRect(box,radius,radius,p);p.style=Paint.Style.FILL
                text(device,box.left+5*u,box.top+height*.49f,3.5f*mark.height,white,box.width()-10*u)
                text(profile.uppercase(Locale.ROOT),box.left+5*u,box.top+height*.79f,2.2f*mark.height,gold,box.width()-10*u)
            }
        }
    }
}
