package id.jristudio.leicaish.gpu

import android.content.Context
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

    fun prepare(frame: Fbo, scene: Scene, density: Float, w: Int, h: Int, visible: Boolean, compact: Boolean = false) {
        val g = scene.glass
        blurTex = frame.tex
        if (!visible || g.finish == Finish.MATTE || g.blur <= .001f) return
        val divisor = if (compact) 9 else if (scene.economical) 6 else 4
        val width = (minOf(w,frame.width)/divisor).coerceAtLeast(1)
        val height = (minOf(h,frame.height)/divisor).coerceAtLeast(1)
        if (ping?.width != width || ping?.height != height) {
            ping?.close(); pong?.close()
            ping = Fbo(width,height)
            pong = Fbo(width,height)
        }
        val a = checkNotNull(ping)
        val b = checkNotNull(pong)
        val liquid=g.finish==Finish.LIQUID
        val radius=if (liquid) density*(1.05f+g.blur*4.0f) else density*(1.1f+g.blur*5.5f)
        kernel.use()
        fun pass(src: Int, dst: Fbo, x: Float, y: Float, down: Boolean) {
            dst.bind()
            kernel.sampler("inputFrame",src)
            kernel.pair("stepUV",x,y)
            kernel.flag("downsample",down)
            kernel.draw()
        }
        pass(frame.tex,a,.25f/width,.25f/height,true)
        pass(a.tex,b,radius/w,0f,false)
        pass(b.tex,a,0f,radius/h,false)
        // Two narrower passes suppress the banding caused by widely spaced taps.
        if (liquid && !compact && !scene.economical && g.blur>.35f) {
            pass(a.tex,b,radius*.64f/w,0f,false)
            pass(b.tex,a,0f,radius*.64f/h,false)
        }
        blurTex = a.tex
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
