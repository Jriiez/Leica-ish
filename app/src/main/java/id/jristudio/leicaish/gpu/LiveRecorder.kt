package id.jristudio.leicaish.gpu

import android.media.*
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES30.*
import android.view.Surface
import id.jristudio.leicaish.model.*
import java.io.File
import java.util.concurrent.CompletableFuture

/** Only compressed video stays in RAM. A file is created only on capture. */
internal class LiveRecorder(private val egl:Egl, private val copy:Program, private val cache:File,
    private val width:Int, private val height:Int) : AutoCloseable {
    private val codec=MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    private val ring=LiveBuffer()
    private val pacer=Pacer(24)
    private var source:Surface?=null
    private var window:EGLSurface?=null
    private val info=MediaCodec.BufferInfo()
    private var output:MediaFormat?=null
    private var pending:CompletableFuture<File?>?=null
    private var rotation=0
    private var timing=LiveTiming()
    init {
        try {
            val format=MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC,width,height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE,6_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE,24)
                setInteger(MediaFormat.KEY_MAX_B_FRAMES,0)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,0)
            }
            codec.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface=codec.createInputSurface()
            source=surface
            window=egl.window(surface)
            codec.start()
        } catch (error:Exception) { close(); throw error }
    }
    fun capture(now:Long,opts:LiveOptions,angle:Int,stamp:LiveTiming,done:CompletableFuture<File?>) {
        check(pending==null)
        ring.trigger(now/1000,opts)
        rotation=angle
        timing=stamp
        pending=done
    }
    fun owns(future:CompletableFuture<File?>)=pending===future
    fun render(frame:Fbo,now:Long) {
        if(!pacer.accept(now)) return
        drain()
        val target=checkNotNull(window)
        egl.current(target)
        glBindFramebuffer(GL_FRAMEBUFFER,0)
        glViewport(0,0,width,height)
        copy.use()
        copy.sampler("frame",frame.tex)
        copy.flag("turn",false)
        copy.flag("transition",false)
        copy.f("drift",0f)
        copy.draw()
        check(EGLExt.eglPresentationTimeANDROID(egl.display,target,now))
        check(egl.swap(target))
        drain()
    }
    private fun drain() {
        while(true) {
            val index=codec.dequeueOutputBuffer(info,0L)
            when {
                index==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> output=codec.outputFormat
                index<0 -> return
                else -> try {
                    if(info.size==0 || info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG!=0) continue
                    val buffer=checkNotNull(codec.getOutputBuffer(index))
                    val data=ByteArray(info.size)
                    buffer.position(info.offset)
                    buffer.limit(info.offset+info.size)
                    buffer.get(data)
                    val cut=ring.push(Sample(info.presentationTimeUs,data,
                        info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME!=0)) ?: continue
                    val format=checkNotNull(output)
                    val future=checkNotNull(pending)
                    pending=null
                    timing.shutterUs=cut.shutterUs
                    val angle=rotation
                    val dir=cache
                    Thread({
                        val file=runCatching { mux(dir,format,cut,angle) }.getOrNull()
                        if(!future.complete(file)) file?.delete()
                    },"Live-MP4").start()
                } finally { codec.releaseOutputBuffer(index,false) }
            }
        }
    }
    override fun close() {
        pending?.complete(null)
        pending=null
        ring.clear()
        window?.let { runCatching { egl.destroy(it) } }
        source?.release()
        runCatching { codec.stop() }
        codec.release()
    }
    companion object {
        private fun mux(dir:File,format:MediaFormat,cut:LiveCut,rotation:Int):File {
            val file=File.createTempFile("live_",".mp4",dir)
            try {
                require(cut.samples.size>=2)
                val mux=MediaMuxer(file.path,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                try {
                    mux.setOrientationHint(rotation)
                    val track=mux.addTrack(format)
                    mux.start()
                    val buffer=java.nio.ByteBuffer.allocateDirect(cut.samples.maxOf { it.bytes.size })
                    val info=MediaCodec.BufferInfo()
                    val start=cut.samples.first().us
                    for(s in cut.samples){
                        buffer.clear()
                        buffer.put(s.bytes)
                        buffer.flip()
                        info.set(0,s.bytes.size,s.us-start,if(s.sync) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                        mux.writeSampleData(track,buffer,info)
                    }
                    info.set(0,0,cut.durationUs,MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    mux.writeSampleData(track,buffer,info)
                    mux.stop()
                } finally { mux.release() }
                return file
            } catch (e:Exception) { file.delete(); throw e }
        }
    }
}
