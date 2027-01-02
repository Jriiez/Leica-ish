package id.jristudio.leicaish.gpu

import android.content.Context
import android.graphics.RectF
import android.opengl.GLES30.*
import id.jristudio.leicaish.R
import id.jristudio.leicaish.model.*
import java.io.Closeable

/** Tekstur sumber tetap utuh. Dua FBO dipakai bergantian untuk tiga pass kecil. */
internal class GlassPass(app: Context) : Closeable {
    private val kernel = Program(app,R.raw.frost_frag)
    private val material = Program(app,R.raw.glass_frag)
    private var ping: Fbo? = null
    private var pong: Fbo? = null
    private var blurTex = 0

    private val region=RectF()
    private fun include(rect:FloatArray,w:Int,h:Int) {
        if(rect[2]<=0f) return
        val x=rect[0]-rect[2]*.5f
        val y=rect[1]-rect[3]*.5f
        if(x<w && y<h && x+rect[2]>0f && y+rect[3]>0f) region.union(x,y,x+rect[2],y+rect[3])
    }

    fun prepare(frame:Fbo,scene:Scene,density:Float,w:Int,h:Int,quick:FloatArray,flip:FloatArray,
                dial:FloatArray,panel:SheetRect?,origin:Span) {
        val g = scene.glass
        blurTex = frame.tex
        if (android.os.Build.VERSION.SDK_INT<31 || g.finish == Finish.MATTE || g.blur <= .001f) return
        region.setEmpty()
        include(quick,w,h)
        include(flip,w,h)
        if (dial[2]>0f) region.union(0f,dial[1]-dial[2],w.toFloat(),dial[3])
        if (panel!=null) {
            val x=panel.x-origin.x
            val y=panel.y-origin.y
            region.union(x,y,x+panel.width,y+panel.height)
        }
        if (!region.intersect(0f,0f,w.toFloat(),h.toFloat())) return
        val divisor = if (scene.economical) 6 else maxOf(4,(density*1.65f).toInt())
        val width = (minOf(w,frame.width)/divisor).coerceAtLeast(1)
        val height = (minOf(h,frame.height)/divisor).coerceAtLeast(1)
        if (ping?.width != width || ping?.height != height) {
            ping?.close(); pong?.close()
            ping = Fbo(width,height)
            pong = Fbo(width,height)
        }
        val a = checkNotNull(ping)
        val b = checkNotNull(pong)
        // One downsample + separable Gaussian for the entire frame, shared by
        // every control. The 25-tap footprint extends 12 steps in either direction.
        val strength=g.blur.coerceIn(0f,1f)
        val radius=density*(24f+12f*strength)/12f
        kernel.use()
        fun pass(src: Int, dst: Fbo, x: Float, y: Float, down: Boolean) {
            dst.bind()
            kernel.sampler("inputFrame",src)
            kernel.pair("stepUV",x,y)
            kernel.flag("downsample",down)
            kernel.draw()
        }
        // Expand the visible bounds for all filter taps, linear interpolation
        // and edge refraction. Scissor uses the bottom-left GL origin.
        val pad=12f*radius+4f
        val left=((region.left-pad)*width/w).toInt()-2
        val right=((region.right+pad)*width/w).toInt()+3
        val bottom=((h-region.bottom-pad)*height/h).toInt()-2
        val top=((h-region.top+pad)*height/h).toInt()+3
        glEnable(GL_SCISSOR_TEST)
        try {
            glScissor(left,bottom,right-left,top-bottom)
            pass(frame.tex,a,.25f/width,.25f/height,true)
            pass(a.tex,b,radius/w,0f,false)
            pass(b.tex,a,0f,radius/h,false)
            blurTex=a.tex
        } finally {
            glDisable(GL_SCISSOR_TEST)
        }
    }
    var drift=0f
    fun compose(target: Fbo, scene: Scene, old: Fbo?, fade: Float, scale: Float,
                width: Int, height: Int, density: Float, top: FloatArray, zoom: FloatArray,
                arc: FloatArray, light: Shine, panel: SheetRect? = null, origin: Span = Span(0f,0f)) {
        val w = panel?.width ?: width
        val h = panel?.height ?: height
        glBindFramebuffer(GL_FRAMEBUFFER,0)
        glViewport(0,0,w,h)
        with(material) {
            use()
            sampler("frame",target.tex)
            sampler("prior",old?.tex ?: target.tex,1)
            sampler("frosted",blurTex,2)
            pair("cameraPx",width.toFloat(),height.toFloat())
            pair("sizePx",w.toFloat(),h.toFloat())
            flag("sheet",panel != null)
            f("panelDp",panel?.radius ?: 28f)
            pair("sheetOrigin",(panel?.x ?: 0)-origin.x,(panel?.y ?: 0)-origin.y)
            box("topBox",top)
            box("zoomBox",zoom)
            box("arcBox",arc)
            f("density",density)
            f("fade",fade)
            f("drift",drift)
            f("scale",scale)
            val g = scene.glass
            i("finish",g.finish.ordinal)
            i("edge",g.edge.ordinal)
            f("glassTint",g.tint.coerceIn(0f,1f))
            f("blur",g.blur)
            f("bend",g.bend)
            f("rim",g.rim)
            if (g.tilt) pair("tilt",light.x,light.y) else pair("tilt",0f,0f)
            flag("zebra",scene.zebras)
            flag("peaking",scene.peaking)
            draw()
        }
    }

    override fun close() {
        ping?.close(); pong?.close()
        kernel.close(); material.close()
    }
}

data class SheetRect(val x: Int,val y: Int,val width: Int,val height: Int,val radius:Float=28f)
