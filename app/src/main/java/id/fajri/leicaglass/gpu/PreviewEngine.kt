package id.fajri.leicaglass.gpu

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaRecorder
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES
import android.opengl.GLES30.*
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import android.view.SurfaceHolder
import id.fajri.leicaglass.R
import id.fajri.leicaglass.model.*
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.math.abs
import kotlin.math.roundToInt

/** Kamera memproduksi satu tekstur OES. Hanya thread ini yang menyentuh konteks preview. */
class PreviewEngine(
    private val app: Context,
    private val event: (String) -> Unit,
    private val onInput: (SurfaceTexture, Boolean) -> Unit
) : SurfaceHolder.Callback {
    private val thread = HandlerThread("Glass-GL").apply { start() }
    private val work = Handler(thread.looper)
    private val density = app.resources.displayMetrics.density
    @Volatile var scene = Scene()
    @Volatile var top = FloatArray(4)
    @Volatile var zoom = FloatArray(4)
    @Volatile var arc = FloatArray(4)
    @Volatile var meter = Meter()
    @Volatile var meterVideo=false
    private var meterAt = 0L
    private var sample: Fbo? = null
    private val bytes = java.nio.ByteBuffer.allocateDirect(96*54*4)
    private fun analyse(target: Fbo) {
        val now = SystemClock.uptimeMillis()
        if (now-meterAt < 260) return
        meterAt=now
        val small = sample ?: Fbo(96,54).also { sample=it }
        target.copyTo(small)
        small.bind()
        bytes.clear()
        glReadPixels(0,0,96,54,GL_RGBA,GL_UNSIGNED_BYTE,bytes)
        meter = Meter.analyse(bytes,96,54)
    }
    private lateinit var egl: Egl
    private lateinit var grade: Program
    private lateinit var glass: GlassPass
    private lateinit var copy: Program
    private lateinit var input: SurfaceTexture
    private var display: EGLSurface? = null
    private var width = 1
    private var height = 1
    private var source = 0
    private var feed: Geometry? = null
    private var framing: Framing? = null
    private var lastAspect = 0f
    private var lastRotation = -1
    private var lastMirror = true
    @Volatile var dimDisplay=false
    @Volatile var settingsVisible=false
    private var gradeMatrix = FloatArray(16)
    private var outputSize = Pixels(1,1)
    private val inverseAxes = FloatArray(16)
    private var lastAxes = -1
    @Volatile var transformInfo = "Menunggu tekstur kamera"
        private set
    @Volatile var shine = Shine()
    @Volatile var previewOrigin = Span(0f,0f)
    @Volatile var sheetRect = SheetRect(0,0,0,0)
    private var panel: EGLSurface? = null
    private var panelInput: SurfaceTexture? = null
    private var panelSurface: Surface? = null
    private val matrix = FloatArray(16)
    private var frame: Fbo? = null
    private var previous: Fbo? = null
    private var blendStart = 0L
    private var zoomScale = 1f
    private var waiting = false
    private var bad = false
    private var movie: Movie? = null
    @Volatile var stylePosition=-1f
    // Draw the visible strips of neighbouring styles from the same OES frame.
    // No CPU snapshots and no per-card render target. Clip only the preview, never the encoder.
    private fun renderStyles(position:Float,s:Scene) {
        glBindFramebuffer(GL_FRAMEBUFFER,0)
        glClearColor(0f,0f,0f,1f)
        glClear(GL_COLOR_BUFFER_BIT)
        glEnable(GL_SCISSOR_TEST)
        val w=(width*.91f).roundToInt()
        val h=(height*.91f).roundToInt()
        val y=(height-h)/2
        val first=kotlin.math.floor(position).toInt()
        for (i in maxOf(0,first-1)..minOf(Style.entries.lastIndex,first+1)) {
            val x=((width-w)/2f+width*.928f*(i-position)).roundToInt()
            if(x>=width || x+w<=0) continue
            glViewport(x,y,w,h)
            glScissor(x,y,w,h)
            val style=Style.entries[i]
            val t=if (s.grade.style==style) s.grade else s.grade.copy(tone=style.tone,warmth=style.heat,style=style)
            with(grade) {
                use()
                sampler("source",source,0,GL_TEXTURE_EXTERNAL_OES)
                matrix("producer",this@PreviewEngine.matrix)
                matrix("queueInverse",inverseAxes)
                tone(t,gradeMatrix)
                draw()
            }
        }
        glDisable(GL_SCISSOR_TEST)
    }
    private var renderQueued = false
    private var lastTextureTime = Long.MIN_VALUE
    private val uiPacer = Pacer(30)
    @Volatile var videoReport = "Belum ada klip"
        private set

    private data class Movie(
        val recorder: MediaRecorder, val surface: Surface, val target: EGLSurface,
        val width: Int, val height: Int, val file: File, val finish: (File?) -> Unit,
        val clock: FrameClock, val rate: Int, val slow:Boolean, var firstPts:Long=-1L, val rotate: Boolean, val motion: Boolean, val displayAtStart: Int
    )

    fun start() = work.post {
        runCatching {
            egl = Egl(true)
            grade = Program(app,R.raw.grade_frag,true)
            glass = GlassPass(app)
            copy = Program(app,R.raw.blit_frag)
            source = texture(GL_TEXTURE_EXTERNAL_OES)
            input = SurfaceTexture(source)
            input.setOnFrameAvailableListener({
                // updateTexImage() latches the newest frame. Drain callbacks in a single GL task.
                if (!renderQueued && !bad) {
                    renderQueued=true
                    work.post {
                        renderQueued=false
                        if (!bad && !input.isReleased) runCatching { render() }.onFailure { problem ->
                            Log.e("GlassGL","render",problem)
                            bad = true
                            endMovie()
                            event("Pratinjau berhenti. Buka ulang kamera.")
                        }
                    }
                }
            },work)
            onInput(input,egl.recordable)
        }.onFailure {
            Log.e("GlassGL","initialize",it)
            event("GPU gagal diinisialisasi. ${it.message}")
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        val surface = holder.surface
        work.post {
            if (::egl.isInitialized && surface.isValid) runCatching {
                display?.let { egl.destroy(it) }
                display = egl.window(surface)
                bad = false
            }.onFailure { event("Surface tidak tersedia") }
        }
    }
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
        work.post { width = w; height = h }
    }
    override fun surfaceDestroyed(holder: SurfaceHolder) {
        val detached = CountDownLatch(1)
        if (work.post {
            try { display?.let { egl.destroy(it) }; display = null }
            finally { detached.countDown() }
        }) detached.await(400,TimeUnit.MILLISECONDS)
    }
    fun configure(input: Geometry) {
        work.post { feed = input; framing = null; lastAxes = -1; lastTextureTime=Long.MIN_VALUE }
    }

    fun attachPanel(st: SurfaceTexture) {
        work.post {
            if (!::egl.isInitialized || st.isReleased) return@post
            releasePanel()
            runCatching {
                panelInput = st
                val surface = Surface(st)
                panelSurface = surface
                panel = egl.window(surface)
            }.onFailure {
                Log.w("GlassGL","Latar panel tidak tersedia",it)
                releasePanel()
            }
        }
    }
    private fun releasePanel() {
        panel?.let { egl.destroy(it) }
        panel = null
        panelSurface?.release()
        panelSurface = null
        panelInput = null
    }
    fun detachPanel(st: SurfaceTexture) {
        if (!work.post {
            try { if (panelInput === st) releasePanel() } finally { st.release() }
        }) st.release()
    }

    private fun encode(m:Movie,target:Fbo,capturedAt:Long,fade:Float) {
        val presentation = m.clock.presentation(capturedAt,System.nanoTime())
        if (presentation!=null) {
            runCatching {
                egl.current(m.target)
                glViewport(0,0,m.width,m.height)
                copy.use()
                copy.sampler("frame",target.tex)
                copy.flag("turn",m.rotate)
                copy.flag("transition",fade<1f && previous!=null)
                if (fade<1f) {
                    copy.sampler("prior",previous?.tex ?: target.tex,1)
                    copy.f("fade",fade)
                    copy.f("scale",zoomScale)
                }
                copy.draw()
                if (m.firstPts<0) m.firstPts=presentation
                val pts=if(m.slow) m.firstPts+2*(presentation-m.firstPts) else presentation
                check(EGLExt.eglPresentationTimeANDROID(egl.display,m.target,pts))
                check(egl.swap(m.target))
            }.onFailure {
                Log.w("GlassGL","Output encoder berhenti",it)
                endMovie()
            }
        }
    }

    // Keep the encoder and audio alive while Camera2 is changing devices.
    // Only the clean graded FBO is reused, never the on-screen controls.
    private val bridgeTick=object:Runnable {
        override fun run() {
            if (!waiting) return
            val m=movie ?: return
            val last=previous ?: return
            glBindFramebuffer(GL_FRAMEBUFFER,0)
            encode(m,last,System.nanoTime(),1f)
            if (movie===m && waiting) work.postDelayed(this,1000L/m.rate)
        }
    }
    fun freeze(ratio: Float) {
        work.post {
            if (!waiting) frame?.let {
                previous?.close()
                previous = Fbo(it.width,it.height).also { dest -> it.copyTo(dest) }
                glBindFramebuffer(GL_FRAMEBUFFER,0)
                zoomScale = ratio.coerceIn(.40f,2.5f)
                waiting = true
                movie?.let { m ->
                    m.clock.rebase()
                    work.removeCallbacks(bridgeTick)
                    work.postDelayed(bridgeTick,1000L/m.rate)
                }
            }
        }
    }
    fun reveal() {
        work.post {
            if (waiting) {
                work.removeCallbacks(bridgeTick)
                movie?.clock?.rebase()
            }
            waiting=false
            blendStart=SystemClock.uptimeMillis()
        }
    }

    private fun render() {
        input.updateTexImage()
        val capturedAt=input.timestamp
        if (capturedAt>0 && capturedAt==lastTextureTime) return
        lastTextureTime=capturedAt
        input.getTransformMatrix(matrix)
        val s = scene
        val f = feed ?: return
        if (width < 2 || height < 2) return
        // Jangan merentangkan frame lama selama perubahan ukuran SurfaceView.
        if (abs(width.toFloat()/height-s.aspect) > .003f) return
        if (settingsVisible && movie==null) return
        val refresh = lastMirror!=s.mirror || framing == null || lastAspect != s.aspect || lastRotation != s.display
        if (refresh) {
            val plan = f.frame(s.display,s.aspect,s.mirror)
            lastMirror=s.mirror
            framing = plan
            gradeMatrix = plan.matrix(plan.previewSpan)
            outputSize = plan.preview.cropped(plan.previewSpan)
            lastAspect = s.aspect
            lastRotation = s.display
        }
        val layout = checkNotNull(framing)
        QueueAxes.unrotate(matrix,inverseAxes)
        val signature = (inverseAxes[0].toInt()+2)*1000 + (inverseAxes[1].toInt()+2)*100 +
            (inverseAxes[4].toInt()+2)*10 + (inverseAxes[5].toInt()+2)
        if (refresh || signature != lastAxes) {
            lastAxes = signature
            transformInfo = "Display ${s.display}° · koreksi ${layout.angle}° · mirror ${layout.front}\n" +
                "Surface $width × $height · sumbu OES " +
                "[%.2f %.2f / %.2f %.2f]".format(java.util.Locale.US,matrix[0],matrix[4],matrix[1],matrix[5])
            Log.i("GlassGL",transformInfo)
        }
        val position=stylePosition
        if (position>=0 && movie==null && panel==null && display!=null && !waiting && previous==null) {
            val window=checkNotNull(display)
            if(runCatching {egl.current(window)}.isSuccess) {
                renderStyles(position,s)
                if (!egl.swap(window)) { egl.destroy(window);display=null }
            }
            return
        }
        val (w,h) = outputSize
        val target = frame?.takeIf { it.width == w && it.height == h } ?: run {
            frame?.close()
            Fbo(w,h).also { frame = it }
        }
        target.bind()
        with(grade) {
            use()
            sampler("source",source,0,GL_TEXTURE_EXTERNAL_OES)
            matrix("producer",this@PreviewEngine.matrix)
            matrix("queueInverse",inverseAxes)
            tone(s.grade,gradeMatrix)
            draw()
        }
        if (meterVideo || (s.histogram || s.assist) && !s.economical && movie == null) analyse(target)
        glBindFramebuffer(GL_FRAMEBUFFER,0)
        val fade = when {
            previous == null -> 1f
            waiting -> 0f
            else -> min(1f,(SystemClock.uptimeMillis()-blendStart)/185f)
        }
        if (fade>=1f) { previous?.close(); previous=null }
        movie?.let { m ->
            if (s.display!=m.displayAtStart) {
                // Multi-window systems may override the clip orientation lock.
                endMovie()
                event("Orientasi layar berubah. Klip diselesaikan sebelum rasio berubah.")
                return@let
            }
            if (!waiting) encode(m,target,capturedAt,fade)
            // Never use the preview throttle on the encoder. At UHD or under load only
            // the display and refraction passes may skip a redraw.
            if ((m.height>=2160 || s.economical || (m.rate>30 && m.clock.missed>3L)) &&
                !uiPacer.accept(System.nanoTime())) return
        }
        if (dimDisplay) return
        val window = display ?: return
        if (!runCatching { egl.current(window) }.isSuccess) {
            egl.destroy(window)
            display = null
            return
        }
        glass.prepare(target,s,density,width,height,panel != null || arc[2] > 0f || zoom[2] > 0f || top[2] > 0f,
            compact=movie!=null && panel==null && arc[2]<=0f)
        val light = shine
        glass.compose(target,s,previous,fade,zoomScale,width,height,density,top,zoom,arc,light)
        if (!egl.swap(window)) { egl.destroy(window); display = null }
        val layoutSheet = sheetRect
        panel?.let { second ->
            if (layoutSheet.width>1 && layoutSheet.height>1) {
                runCatching {
                    egl.current(second)
                    glass.compose(target,s,previous,fade,zoomScale,width,height,density,top,zoom,arc,light,layoutSheet,previewOrigin)
                    check(egl.swap(second))
                }.onFailure {
                    Log.w("GlassGL","Panel dilepas",it)
                    releasePanel()
                }
            }
        }

    }

    /** Encoder terpisah dari sesi Camera2. Motion memakai jalur sama tanpa mikrofon. */
    @Suppress("DEPRECATION")
    fun record(rotation: Int, audio: Boolean, motion: Boolean, started: () -> Unit, done: (File?) -> Unit,
               spec: VideoSpec? = null, hevc:Boolean=false, slow:Boolean=false, gps:android.location.Location?=null, onRejected: (VideoSpec) -> Unit = {}) {
        work.post {
            if (movie != null || !::egl.isInitialized || !egl.recordable || frame == null) {
                done(null)
                return@post
            }
            var writer: MediaRecorder? = null
            var surface: Surface? = null
            var win: EGLSurface? = null
            var temp: File? = null
            runCatching {
                val aspect = scene.aspect
                require(motion || spec != null)
                val h = spec?.height ?: 960
                val w = spec?.width ?: ((h*aspect/16f).roundToInt()*16)
                val rotate = !motion && aspect<1f
                val rate = spec?.fps ?: 30
                if (spec != null) {
                    val target = checkNotNull(frame)
                    // Encoder uses a quarter turn. Never stretch an old frame to meet the label.
                    val dimensions=Pixels(target.width,target.height).upright(if (rotate) 90 else 0)
                    require(dimensions.w>=w && dimensions.h>=h && abs(dimensions.aspect-w.toFloat()/h)<.008f)
                }
                val r = MediaRecorder()
                writer = r
                val file = File.createTempFile("capture_",".mp4",app.cacheDir)
                temp = file
                if (audio) r.setAudioSource(MediaRecorder.AudioSource.CAMCORDER)
                r.setVideoSource(MediaRecorder.VideoSource.SURFACE)
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                r.setVideoEncoder(if(hevc) MediaRecorder.VideoEncoder.HEVC else MediaRecorder.VideoEncoder.H264)
                r.setVideoSize(w,h)
                r.setVideoFrameRate(if(slow) rate/2 else rate)
                gps?.let { r.setLocation(it.latitude.toFloat(),it.longitude.toFloat()) }
                r.setVideoEncodingBitRate(spec?.let { id.fajri.leicaglass.camera.Encoders.bitrate(it,hevc) } ?: 4_000_000)
                if (audio) {
                    r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    r.setAudioEncodingBitRate(128000)
                    r.setAudioSamplingRate(48000)
                }
                r.setOrientationHint(if (rotate) (rotation+90)%360 else rotation)
                r.setOutputFile(file.absolutePath)
                r.setOnErrorListener { recorder,_,_ -> work.post { if (movie?.recorder === recorder) endMovie() } }
                r.prepare()
                val output = r.surface
                surface = output
                val target = egl.window(output)
                win = target
                r.start()
                val next = Movie(r,output,target,w,h,file,done,FrameClock(rate),rate,slow,-1L,rotate,motion,scene.display)
                movie = next
                started()
                if (motion) work.postDelayed({ if (movie === next) endMovie() },1700L)
            }.onFailure {
                Log.w("GlassGL","encoder",it)
                win?.let { target -> egl.destroy(target) }
                surface?.release()
                writer?.release()
                temp?.delete()
                movie = null
                if (hevc && (spec==null || spec in id.fajri.leicaglass.camera.Encoders.avc)) {
                    event("HEVC ditolak. Mencoba H.264.")
                    record(rotation,audio,motion,started,done,spec,false,slow,gps,onRejected)
                    return@post
                }
                if (spec != null && !audio) onRejected(spec)
                done(null)
            }
        }
    }
    fun stopMovie() { work.post { endMovie() } }
    private fun endMovie() {
        val m = movie ?: return
        movie = null
        if (!m.motion) videoReport = "Klip terakhir · target ${m.rate} fps · ${m.clock.frames} frame diajukan · " +
            "${m.clock.missed} interval kosong sebelum encoder"
        egl.destroy(m.target)
        val ok = runCatching { m.recorder.stop() }.isSuccess
        m.surface.release()
        m.recorder.release()
        if (ok && m.file.length() > 0) m.finish(m.file)
        else { m.file.delete(); m.finish(null) }
    }
    fun close() {
        work.post {
            endMovie()
            if (::input.isInitialized) {
                input.setOnFrameAvailableListener(null)
                input.release()
            }
            if (::egl.isInitialized) {
                releasePanel()
                frame?.close()
                sample?.close()
                previous?.close()
                display?.let { egl.destroy(it) }
                display = null
                if (::grade.isInitialized) grade.close()
                if (::glass.isInitialized) glass.close()
                if (::copy.isInitialized) copy.close()
                egl.close()
            }
            thread.quitSafely()
        }
    }
}
