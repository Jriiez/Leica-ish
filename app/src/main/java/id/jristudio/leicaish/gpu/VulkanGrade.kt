package id.jristudio.leicaish.gpu

import android.content.Context
import android.content.pm.PackageManager
import android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES
import android.opengl.GLES30.*
import id.jristudio.leicaish.R
import id.jristudio.leicaish.model.Grade
import java.io.Closeable

internal object NativeVk {
    init { System.loadLibrary("ishplanes") }
    external fun open(width:Int,height:Int,ids:IntArray):Long
    external fun render(handle:Long,values:FloatArray):Boolean
    external fun close(handle:Long)
}

/** Used only on the render thread. The same pair of native images is shared by
 * EGL and Vulkan for the life of a stream. No pixels are marshalled by JNI. */
internal class VulkanGrade(private val app:Context):Closeable {
    companion object {
        const val VERSION_13=(1 shl 22) or (3 shl 12)
        fun advertised(context:Context)=runCatching {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION,VERSION_13)
        }.getOrDefault(false)
    }
    private var handle=0L
    private var ingress:Program?=null
    private var src:Fbo?=null
    var output:Fbo?=null
        private set
    private val constants=FloatArray(11)
    private val ids=IntArray(2)
    fun draw(w:Int,h:Int,external:Int,producer:FloatArray,inverse:FloatArray,mapping:FloatArray,t:Grade):Fbo {
        if (output?.width!=w || output?.height!=h) {
            releaseImages()
            if (ingress==null) ingress=Program(app,R.raw.ingress_frag,true)
            handle=NativeVk.open(w,h,ids)
            check(handle!=0L && ids[0]>0 && ids[1]>0) { "Buffer bersama atau driver tidak tersedia" }
            src=Fbo(w,h,ids[0])
            output=Fbo(w,h,ids[1])
        }
        checkNotNull(src).bind()
        with(checkNotNull(ingress)) {
            use()
            sampler("source",external,0,GL_TEXTURE_EXTERNAL_OES)
            matrix("producer",producer)
            matrix("queueInverse",inverse)
            matrix("frameToBuffer",mapping)
            draw()
        }
        glBindFramebuffer(GL_FRAMEBUFFER,0)
        val flags=(if(t.ultra && !t.bypass) 1 else 0) or (if(t.bypass) 2 else 0) or
            (if(t.video) 4 else 0) or (if(t.portrait) 8 else 0) or (if(t.night) 16 else 0) or
            (if(t.cinema) 32 else 0) or (if(t.flat) 64 else 0)
        constants[0]=t.look.ordinal.toFloat()
        constants[1]=t.lut.ordinal.toFloat()
        constants[2]=flags.toFloat()
        constants[3]=t.curve
        constants[4]=t.strength
        constants[5]=t.tone
        constants[6]=t.contrast
        constants[7]=t.vignette
        constants[8]=t.grain
        constants[9]=t.warmth
        constants[10]=t.tint
        check(NativeVk.render(handle,constants)) { "Pengiriman frame Vulkan gagal" }
        return checkNotNull(output)
    }
    private fun releaseImages() {
        src?.close();src=null
        output?.close();output=null
        if(handle!=0L) { NativeVk.close(handle);handle=0L }
    }
    override fun close() {
        releaseImages()
        ingress?.close();ingress=null
    }
}
