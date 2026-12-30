package id.jristudio.leicaish.gpu

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import id.jristudio.leicaish.storage.StillFrame
import android.opengl.*
import android.opengl.EGL14.*
import android.opengl.GLES30.*
import android.view.Surface
import id.jristudio.leicaish.R
import id.jristudio.leicaish.model.*
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** Satu instance dimiliki satu thread. Pbuffer juga dipakai untuk ekspor tanpa jendela. */
internal class Egl(video: Boolean) : Closeable {
    val display: EGLDisplay = eglGetDisplay(EGL_DEFAULT_DISPLAY)
    private val config: EGLConfig
    private val context: EGLContext
    private val idle: EGLSurface
    val recordable: Boolean
    init {
        check(eglInitialize(display, IntArray(2), 0, IntArray(2), 0))
        fun choose(record: Boolean): EGLConfig? {
            val attrs = intArrayOf(EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8,
                EGL_RENDERABLE_TYPE, 0x40, EGL_SURFACE_TYPE, EGL_PBUFFER_BIT or EGL_WINDOW_BIT,
                if (record) 0x3142 else EGL_NONE, 1, EGL_NONE)
            val configs = arrayOfNulls<EGLConfig>(1)
            if (!eglChooseConfig(display, attrs, 0, configs, 0, 1, IntArray(1), 0)) return null
            return configs[0]
        }
        val encoder = if (video) choose(true) else null
        recordable = encoder != null
        config = encoder ?: checkNotNull(choose(false)) { "Konfigurasi EGL ES 3 tidak tersedia" }
        context = eglCreateContext(display, config, EGL_NO_CONTEXT, intArrayOf(EGL_CONTEXT_CLIENT_VERSION,3,EGL_NONE),0)
        check(context != EGL_NO_CONTEXT)
        idle = eglCreatePbufferSurface(display, config, intArrayOf(EGL_WIDTH,1,EGL_HEIGHT,1,EGL_NONE),0)
        current()
    }
    fun window(s: Surface): EGLSurface =
        eglCreateWindowSurface(display,config,s,intArrayOf(EGL_NONE),0).also {
            check(it != EGL_NO_SURFACE) { "Jendela EGL gagal (${eglGetError()})" }
        }
    fun current(s: EGLSurface = idle) { check(eglMakeCurrent(display,s,s,context)) }
    fun swap(s: EGLSurface) = eglSwapBuffers(display,s)
    fun destroy(s: EGLSurface) { current(); eglDestroySurface(display,s) }
    override fun close() {
        eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT)
        eglDestroySurface(display,idle)
        eglDestroyContext(display,context)
        eglReleaseThread()
        eglTerminate(display)
    }
}

internal class Program(context: Context, frag: Int, external: Boolean = false) : Closeable {
    private val id = glCreateProgram()
    private val uniforms = mutableMapOf<String,Int>()
    init {
        fun compile(type: Int, res: Int) {
            var text = context.resources.openRawResource(res).bufferedReader().use { it.readText() }
            if (external)
                text = text.replace("#version 300 es","#version 300 es\n#define CAMERA_OES 1")
            val shader = glCreateShader(type)
            glShaderSource(shader,text)
            glCompileShader(shader)
            val success = IntArray(1)
            glGetShaderiv(shader,GL_COMPILE_STATUS,success,0)
            check(success[0] != 0) { glGetShaderInfoLog(shader) }
            glAttachShader(id,shader)
            glDeleteShader(shader)
        }
        compile(GL_VERTEX_SHADER,R.raw.screen_vert)
        compile(GL_FRAGMENT_SHADER,frag)
        glLinkProgram(id)
        val linked = IntArray(1)
        glGetProgramiv(id,GL_LINK_STATUS,linked,0)
        check(linked[0] != 0) { glGetProgramInfoLog(id) }
    }
    fun use() = glUseProgram(id)
    private fun at(n: String) = uniforms.getOrPut(n) { glGetUniformLocation(id,n) }
    fun f(n: String, v: Float) = glUniform1f(at(n),v)
    fun i(n: String, v: Int) = glUniform1i(at(n),v)
    fun flag(n: String, v: Boolean) = i(n, if (v) 1 else 0)
    fun pair(n: String, x: Float, y: Float) = glUniform2f(at(n),x,y)
    fun box(n: String, v: FloatArray) = glUniform4fv(at(n),1,v,0)
    fun matrix(n: String, v: FloatArray) = glUniformMatrix4fv(at(n),1,false,v,0)
    fun sampler(n: String, texture: Int, unit: Int = 0, target: Int = GL_TEXTURE_2D) {
        glActiveTexture(GL_TEXTURE0 + unit)
        glBindTexture(target,texture)
        i(n,unit)
    }
    private var loaded: Cube? = null
    private var cubeId = 0
    private fun bindCube(cube: Cube?) {
        glActiveTexture(GL_TEXTURE3)
        if (cubeId == 0) {
            cubeId = texture(GL_TEXTURE_3D)
            glTexParameteri(GL_TEXTURE_3D,GL_TEXTURE_WRAP_R,GL_CLAMP_TO_EDGE)
            glTexImage3D(GL_TEXTURE_3D,0,GL_RGB8,1,1,1,0,GL_RGB,GL_UNSIGNED_BYTE,null)
        }
        sampler("lutTexture",cubeId,3,GL_TEXTURE_3D)
        if (cube != null && loaded !== cube) {
            val bytes = ByteBuffer.allocateDirect(cube.rgb.size).apply { put(cube.rgb); rewind() }
            glPixelStorei(GL_UNPACK_ALIGNMENT,1)
            val n = cube.size
            glTexImage3D(GL_TEXTURE_3D,0,GL_RGB8,n,n,n,0,GL_RGB,GL_UNSIGNED_BYTE,bytes)
            glPixelStorei(GL_UNPACK_ALIGNMENT,4)
            glUniform3fv(at("lowBound"),1,cube.min,0)
            glUniform3fv(at("highBound"),1,cube.max,0)
            loaded = cube
        }
        f("cubeSize",cube?.size?.toFloat() ?: 0f)
        glActiveTexture(GL_TEXTURE0)
    }
    fun tone(t: Grade, frameToBuffer: FloatArray) {
        bindCube(if (t.lut == LutKind.IMPORTED) t.cube else null)
        i("lutMode",t.lut.ordinal)
        flag("nativeJpeg",t.bypass)
        flag("ultraClean",t.ultra && !t.bypass)
        flag("fakeLog",t.flat)
        flag("shadowLift",t.night)
        flag("cinema",t.cinema)
        flag("videoTone",t.video)
        f("midCurve",t.curve)
        matrix("frameToBuffer",frameToBuffer)
        i("look",t.look.ordinal)
        flag("portrait",t.portrait)
        f("leicaMix",t.strength)
        f("toneBias",t.tone)
        f("contrast",t.contrast)
        f("vignette",t.vignette)
        f("grain",t.grain)
        f("warmth",t.warmth)
        f("tint",t.tint)
    }
    fun draw() = glDrawArrays(GL_TRIANGLES,0,3)
    override fun close() {
        if (cubeId != 0) glDeleteTextures(1,intArrayOf(cubeId),0)
        glDeleteProgram(id)
    }
}

internal fun texture(target: Int): Int {
    val name = IntArray(1)
    glGenTextures(1,name,0)
    glBindTexture(target,name[0])
    glTexParameteri(target,GL_TEXTURE_MIN_FILTER,GL_LINEAR)
    glTexParameteri(target,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
    glTexParameteri(target,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE)
    glTexParameteri(target,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE)
    return name[0]
}

internal class Fbo(val width: Int, val height: Int, private val shared:Int=0) : Closeable {
    var tex = if(shared==0) texture(GL_TEXTURE_2D) else shared
        private set
    private val buffer = IntArray(1)
    init {
        if(shared==0) glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,width,height,0,GL_RGBA,GL_UNSIGNED_BYTE,null)
        glGenFramebuffers(1,buffer,0)
        bind()
        glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,tex,0)
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
            close()
            error("FBO tidak lengkap")
        }
    }
    fun bind() {
        glBindFramebuffer(GL_FRAMEBUFFER,buffer[0])
        glViewport(0,0,width,height)
    }
    /** Swap the accumulation texture with the scratch attachment, so an in-flight
     * read never samples the texture being rendered into. Both are RGBA8 and equal sized. */
    fun exchange(other: Int): Int {
        val old=tex
        bind()
        glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,other,0)
        check(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE)
        tex=other
        return old
    }
    fun copyTo(other: Fbo) {
        bind()
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER,other.buffer[0])
        glBlitFramebuffer(0,0,width,height,0,0,other.width,other.height,GL_COLOR_BUFFER_BIT,GL_LINEAR)
    }
    override fun close() {
        if(shared==0) glDeleteTextures(1,intArrayOf(tex),0)
        glDeleteFramebuffers(1,buffer,0)
    }
}

object PhotoGpu {
    private fun Bitmap.luma(): Luma {
        val luma=ByteArray(width*height)
        val rows=IntArray(width*32)
        var row=0
        while (row<height) {
            val count=minOf(32,height-row)
            getPixels(rows,0,width,0,row,width,count)
            val base=row*width
            for (i in 0 until count*width) {
                val pixel=rows[i]
                luma[base+i]=((54*((pixel ushr 16) and 255)+183*((pixel ushr 8) and 255)+19*(pixel and 255)) ushr 8).toByte()
            }
            row+=count
        }
        return Luma(width,height,luma)
    }

    private fun upload(bitmap: Bitmap, unit: Int): Int {
        glActiveTexture(GL_TEXTURE0+unit)
        val tex=texture(GL_TEXTURE_2D)
        GLUtils.texImage2D(GL_TEXTURE_2D,0,bitmap,0)
        check(glGetError()==GL_NO_ERROR) { "Upload JPEG gagal" }
        return tex
    }
    fun decode(bytes: ByteArray, sample: Int): Bitmap {
        val options=BitmapFactory.Options().apply {
            inSampleSize=sample
            inPreferredConfig=Bitmap.Config.ARGB_8888
            inPreferredColorSpace=ColorSpace.get(ColorSpace.Named.SRGB)
        }
        return checkNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size,options))
    }
    data class Output(val bitmap: Bitmap, val used: Int, val usedShort: Boolean)

    /** Decode one candidate at a time. No list of full-resolution bitmaps on the heap. */
    fun apply(context: Context, jpeg: ByteArray, framing: Framing, scene: Scene, extra: List<StillFrame>): Output {
        Egl(false).use {
            val sample=if (extra.isNotEmpty() && Runtime.getRuntime().maxMemory()<210L*1024*1024 &&
                framing.jpeg.w.toLong()*framing.jpeg.h>6_000_000L) 2 else 1
            val input=decode(jpeg,sample)
            val decoded=Pixels(input.width,input.height).upright(framing.angle)
            val reference: Luma?
            var source: Int
            try {
                require(kotlin.math.abs(decoded.aspect-framing.jpeg.aspect)<.004f) { "HAL mengubah dimensi JPEG" }
                reference=if (extra.isNotEmpty()) input.luma() else null
                source=upload(input,0)
            } finally { input.recycle() }
            var used=1
            var usedShort=false
            if (reference!=null) {
                Program(context,R.raw.fuse_frag).use { fuse ->
                    Fbo(reference.w,reference.h).use { scratch ->
                        for (frame in extra) {
                            val bitmap=decode(frame.data.jpeg(),sample)
                            val shift: Shift
                            val candidate: Int
                            try {
                                if (bitmap.width!=reference.w || bitmap.height!=reference.h) continue
                                shift=reference.register(bitmap.luma(),frame.bracket) ?: continue
                                candidate=upload(bitmap,1)
                            } finally { bitmap.recycle() }
                            try {
                                scratch.bind()
                                fuse.use()
                                fuse.sampler("accumulated",source)
                                fuse.sampler("candidate",candidate,1)
                                fuse.pair("shiftUV",shift.x.toFloat()/reference.w,shift.y.toFloat()/reference.h)
                                fuse.f("gain",shift.gain)
                                fuse.f("weight",1f/(used+1))
                                fuse.flag("bracket",frame.bracket)
                                fuse.draw()
                                check(glGetError()==GL_NO_ERROR)
                                source=scratch.exchange(source)
                                used++
                                usedShort=usedShort || frame.bracket
                            } finally { glDeleteTextures(1,intArrayOf(candidate),0) }
                        }
                    }
                }
            }
            val (w,h)=decoded.cropped(framing.jpegSpan)
            glActiveTexture(GL_TEXTURE0)
            Fbo(w,h).use { fbo ->
                Program(context,R.raw.grade_frag).use { program ->
                    fbo.bind()
                    program.use()
                    program.sampler("source",source)
                    program.tone(scene.grade,framing.matrix(framing.jpegSpan))
                    program.flag("detail",true)
                    program.draw()
                    glDeleteTextures(1,intArrayOf(source),0)
                    val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
                    // Read at most 256 scanlines at a time instead of retaining another 48 MB at 12 MP.
                    val stride=minOf(256,h)
                    val pixels=ByteBuffer.allocateDirect(w*stride*4).order(ByteOrder.nativeOrder())
                    val tile=Bitmap.createBitmap(w,stride,Bitmap.Config.ARGB_8888)
                    try {
                        val canvas=android.graphics.Canvas(bitmap)
                        for (y in 0 until h step stride) {
                            pixels.clear()
                            glReadPixels(0,y,w,minOf(stride,h-y),GL_RGBA,GL_UNSIGNED_BYTE,pixels)
                            check(glGetError()==GL_NO_ERROR) { "Pembacaan piksel gagal" }
                            pixels.rewind()
                            tile.copyPixelsFromBuffer(pixels)
                            canvas.drawBitmap(tile,0f,y.toFloat(),null)
                        }
                    } finally { tile.recycle() }
                    return Output(bitmap,used,usedShort)
                }
            }
        }
    }
}
