package id.fajri.leicaglass.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.hardware.camera2.CameraCharacteristics as C
import android.hardware.camera2.CaptureRequest as Q
import android.hardware.camera2.CaptureResult as T
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.util.Range
import android.view.Surface
import id.fajri.leicaglass.gpu.PreviewEngine
import id.fajri.leicaglass.model.*
import id.fajri.leicaglass.storage.*
import java.nio.ByteBuffer
import java.util.concurrent.Executor
import kotlin.math.abs
import kotlin.math.roundToInt

/** Semua mutasi HAL dan pembacaan ImageReader diserialkan di Glass-Camera. */
class CameraEngine(
    app: Context,
    private val gpu: PreviewEngine,
    private val writer: LibraryWriter,
    private val state: (LensInfo) -> Unit,
    private val message: (String) -> Unit
) {
    @Volatile var angularSpeed=.06f
    private val lowMemory = app.getSystemService(android.app.ActivityManager::class.java)?.isLowRamDevice==true ||
        Runtime.getRuntime().maxMemory() < 230L*1024*1024
    private val service = app.getSystemService(CameraManager::class.java)!!
    private val thread = HandlerThread("Glass-Camera").apply { start() }
    private val h = Handler(thread.looper)
    private val executor = Executor { h.post(it) }
    private var catalog: LensCatalog? = null
    private var texture: SurfaceTexture? = null
    private var view: Surface? = null
    private var current: Path? = null
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var jpg: ImageReader? = null
    private var raw: ImageReader? = null
    private lateinit var feed: Geometry
    private var closedPending: CameraDevice? = null
    private var reopen: Path? = null
    private var forceYuv = false
    private var probe = false
    private var reportedRatio: Float? = null
    private var physicalResults: Set<String> = emptySet()
    private var basePhysical: String? = null
    private var ratioConfirmed = false
    private var requestSerial = 0
    private val failures = ArrayDeque<String>()
    private fun note(reason: String) {
        if (failures.size >= 8) failures.removeFirst()
        failures.addLast(reason)
        Log.w("GlassCamera",reason)
    }
    private var epoch = 0
    private var active = false
    private var info = LensInfo()
    private var wantRaw = false
    private var safe = false
    private var prefer60 = false
    private var fps: Range<Int>? = null
    private var zoom = 1f
    private var routeIndex = 0
    private var ev = 0f
    private var focus: Span? = null
    private var focusGeneration = 0
    private var hold = false
    private var aeLocked = false
    private var stableCount = 0
    private var since = 0L
    private var flash = Flash.OFF
    private var inVideo = false
    private var wish = VideoSpec()
    private var chosen: VideoSpec? = null
    private var hdr = false
    private var night = false
    private var macro = false
    private var native = false
    private var stabilization = Stabilizer.OFF
    private val rejected = mutableMapOf<String,MutableSet<VideoSpec>>()
    private fun caps(p: Path) = checkNotNull(catalog).optics(p,rejected[p.name].orEmpty())
    private fun clearExtras() {
        native = false
        macro = false
        hdr = false
        stabilization = Stabilizer.OFF
    }
    private var clip = false
    private var lastGoodZoom = 1f
    private var lastGoodRequest: Q? = null
    private var restoring = false
    private var blockedLow = false
    private var zoomGeneration = 0
    private var ratioSince = 0L
    private var autoStabilize = true
    private var stabilizationFrames = 0
    private var stabilizationTried = false
    private var lastTraceAt = 0L
    private val clipSensors = ArrayDeque<String>()
    private var reportedStabilizer = "—"
    private var optionalControls = true
    private var lastExposure = 0L
    private var lastIso = 0
    private var lastBurst = "—"
    private var waiting: Pending? = null
    private var exports = 0
    private var latestAE: Int? = null
    private var lastId: String? = null

    private data class Pending(
        val shot: Shot, val done: () -> Unit, var bytes: StillData? = null,
        var raw: RawPlane? = null, var result: TotalCaptureResult? = null,
        var sent: Boolean = false, var meteringSince: Long = 0,
        var plan: BurstPlan = BurstPlan.single, var imageTimestamp: Long = 0L, var ticket: Int=0,
        var reference: TotalCaptureResult?=null, val frames: MutableList<StillFrame> = mutableListOf()
    )

    private fun emit(value: LensInfo) {
        if (value != info) { info = value; state(value) }
    }
    fun attach(input: SurfaceTexture) { h.post { texture = input; startIfReady() } }
    fun resume() { h.post { active = true; startIfReady() } }
    fun pause() { h.post { active = false; closeSession() } }
    fun destroy() {
        h.post { active = false; closeSession(); gpu.close(); thread.quitSafely() }
    }
    fun retry(numeric: Boolean? = null) {
        h.post {
            if (clip || waiting != null) return@post
            if (numeric != null) probe = numeric
            closeSession()
            failures.clear()
            optionalControls=true
            autoStabilize=true
            rejected.clear()
            blockedTele.clear()
            clearExtras()
            catalog = null
            routeIndex = 0
            safe = false
            forceYuv = false
            basePhysical = null
            zoom = 1f
            current = null
            startIfReady()
        }
    }
    fun tryOtherRoute() {
        h.post {
            val all = catalog ?: return@post
            if (clip || !active || !info.ready || info.front || waiting != null || all.routes.isEmpty()) return@post
            routeIndex = if (zoom < 1f) (routeIndex+1)%all.routes.size else 0
            val next = all.routes[routeIndex]
            note("Pemilihan manual · ${next.type.title} · ${next.path.name}")
            if (zoom < 1f) {
                gpu.freeze(1f)
                safe = false
                forceYuv = false
                zoom = all.ultraStop
                open(next.path)
            } else setZoom(all.ultraStop,true)
        }
    }

    private fun startIfReady() {
        if (!active || texture == null || view != null) return
        runCatching {
            val all = catalog ?: LensCatalog(service,probe).also { catalog = it }
            open(current ?: all.wide ?: checkNotNull(all.selfie))
        }.onFailure { fatal(it.message ?: "Pemetaan kamera gagal") }
    }
    private fun fatal(text: String) {
        closeSession()
        gpu.reveal()
        emit(info.copy(ready = false, diagnostic = text))
        message(text)
    }
    private fun closeSession() {
        epoch++
        zoomGeneration++
        ratioSince = 0
        lastGoodRequest = null
        lastExposure=0
        lastIso=0
        reportedStabilizer="—"
        stabilizationFrames=0
        stabilizationTried=false
        restoring=false
        blockedLow=false
        reopen = null
        val old = waiting
        if (old != null) {
            if (old.bytes != null || old.frames.isNotEmpty()) deliver(old,true)
            else cancelShot(old,"Pengambilan terhenti")
        }
        runCatching { session?.close() }
        session = null
        device?.let { old ->
            closedPending = old
            old.close()
            // Beberapa HAL menunda onClosed. Tunggu sebelum membuka ulang.
            h.postDelayed({ finishClose(old) },800L)
        }
        device = null
        jpg?.close()
        raw?.close()
        jpg = null
        raw = null
        view?.release()
        view = null
        focus = null
        hold = false
        aeLocked = false
        focusGeneration++
        latestAE = null
        lastId = null
        physicalResults = emptySet()
        reportedRatio = null
        ratioConfirmed = false
        emit(info.copy(ready = false, locked = false, focusOk = null))
    }

    private fun finishClose(old: CameraDevice) {
        if (closedPending !== old) return
        closedPending = null
        val next = reopen ?: return
        reopen = null
        if (active) openNow(next)
    }

    private fun fallback(key: Int, why: String, skipRoute: Boolean = false) {
        if (key != epoch || !active) return
        val p = current ?: return
        val all = catalog ?: return
        note("ID ${p.name} · $why")
        if (clip) { restoreClip(); return }
        when {
            !skipRoute && autoStabilize && inVideo && stabilization!=Stabilizer.OFF &&
                p.formats.features.stabilizers.size>2 -> {
                autoStabilize=false
                stabilization=if (stabilization==Stabilizer.EIS) Stabilizer.OIS else Stabilizer.EIS
                note("Mencoba stabilisasi $stabilization")
                open(p)
            }
            !skipRoute && (native || macro || hdr || stabilization != Stabilizer.OFF || optionalControls) -> {
                clearExtras()
                optionalControls = false
                autoStabilize = false
                message("Kombinasi kontrol ditolak. Kembali ke pengaturan standar.")
                open(p)
            }
            !skipRoute && inVideo && chosen != null -> {
                val previous = checkNotNull(chosen)
                rejected.getOrPut(p.name) { mutableSetOf() }.add(previous)
                val next = Formats.fallback(caps(p).videos)
                if (next != null) {
                    message("Format ditolak. Menggunakan ${next.title}.")
                    wish = next
                } else {
                    rejected.getOrPut(p.name) { mutableSetOf() }.addAll(caps(p).videos)
                    message("Rekaman tidak tersedia di lensa ini.")
                }
                open(p)
            }
            raw != null -> {
                wantRaw = false
                message("Kombinasi RAW ditolak. Mencoba JPEG.")
                open(p)
            }
            !skipRoute && !safe -> { safe = true; open(p) }
            !skipRoute && !forceYuv && p.yuv.isNotEmpty() && p.jpegs.isNotEmpty() -> {
                forceYuv = true
                note("Uji YUV_420_888 pada ${p.name}")
                open(p)
            }
            zoom < 1f -> {
                routeIndex++
                safe = false
                forceYuv = false
                val next = all.routes.getOrNull(routeIndex)
                if (next == null) {
                    zoom = 1f
                    message("Belum ada jalur Ultra Wide yang berhasil. Periksa Camera Info / Debug.")
                }
                open(next?.path ?: all.wide ?: p)
            }
            all.scale(p)>1f && all.wide!=null -> {
                safe=false
                forceYuv=false
                zoom=zoom.coerceAtMost(all.wide.max)
                blockedTele.add(p.name)
                message("Telefoto tidak tersedia. Menggunakan kamera utama.")
                open(all.wide)
            }
            p.front && all.wide != null -> {
                safe = false
                forceYuv = false
                message("Kamera depan tidak dapat dibuka")
                open(all.wide)
            }
            else -> fatal("Kamera gagal dibuka. $why")
        }
    }

    private fun open(p: Path) {
        if (!active || clip) return
        closeSession()
        current = p
        if (closedPending == null) openNow(p) else reopen = p
    }

    @SuppressLint("MissingPermission")
    private fun openNow(p: Path) {
        val key = epoch
        val tex = texture ?: return
        runCatching {
            chosen = null
            val available = caps(p)
            if (!available.macro) macro = false
            if (!available.hdr) hdr = false
            if (stabilization !in available.stabilizers) stabilization = Stabilizer.OFF
            native = native && available.fullMp > 0 && !inVideo && !safe && zoom == 1f
            chosen = if (inVideo) Formats.nearest(available.videos,wish) else null
            val video = chosen
            if (autoStabilize) stabilization = preferredStabilizer(available.stabilizers,video)
            if (video != null && video != wish) message("Lensa ini memakai ${video.title}")
            val streams = if (video != null) Streams(p.formats.video(video),ImageFormat.PRIVATE)
                else p.outputs(safe,forceYuv,native)
            feed = streams.geometry
            val size = feed.jpeg
            tex.setDefaultBufferSize(feed.preview.w,feed.preview.h)
            gpu.configure(feed)
            view = Surface(tex)
            if (!inVideo) jpg = reader(size.w,size.h,streams.format,key)
            if (!night && !native && wantRaw && p.raw != null && zoom >= 1f && !inVideo && streams.format == ImageFormat.JPEG)
                raw = reader(p.raw.width,p.raw.height,ImageFormat.RAW_SENSOR,key)
            updateFps()
            publishLens(false)
            service.openCamera(p.id,executor,object: CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    if (key != epoch || !active) { camera.close(); return }
                    device = camera
                    configure(p,camera,key)
                }
                override fun onClosed(camera: CameraDevice) { finishClose(camera) }
                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    if (key == epoch) {
                        if (clip) { gpu.stopMovie(); fatal("Kamera terputus. Rekaman dihentikan.") }
                        else fallback(key,"Kamera terputus",zoom < 1f)
                    }
                }
                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    if (key != epoch) return
                    if (clip) { gpu.stopMovie(); fatal("Perangkat kamera berhenti. Periksa klip terakhir."); return }
                    if (error == ERROR_CAMERA_DISABLED && zoom >= 1f) fatal("Periksa akses kamera di pengaturan privasi")
                    else fallback(key,"CameraDevice $error",zoom < 1f && error == ERROR_CAMERA_DISABLED)
                }
            })
            h.postDelayed({ if (key == epoch && !info.ready && (session == null || SystemClock.uptimeMillis()-since > 1800)) fallback(key,"Tidak ada frame") },4200L)
        }.onFailure {
            fallback(key,"${it.javaClass.simpleName} · ${it.message.orEmpty().take(120)}",it is SecurityException)
        }
    }

    private fun configure(p: Path, camera: CameraDevice, key: Int) {
        runCatching {
            val outputs = listOfNotNull(view,jpg?.surface,raw?.surface).map { target ->
                OutputConfiguration(target).apply {
                    p.physical?.let(::setPhysicalCameraId)
                    if (android.os.Build.VERSION.SDK_INT >= 33 && target === view)
                        setMirrorMode(OutputConfiguration.MIRROR_MODE_NONE)
                }
            }
            camera.createCaptureSession(SessionConfiguration(SessionConfiguration.SESSION_REGULAR,
                outputs,executor,object: CameraCaptureSession.StateCallback() {
                    override fun onConfigured(s: CameraCaptureSession) {
                        if (key != epoch || !active) { s.close(); return }
                        session = s
                        waitForMetering()
                        repeatPreview()
                    }
                    override fun onConfigureFailed(s: CameraCaptureSession) {
                        s.close()
                        fallback(key,"Stream tidak didukung")
                    }
                }).apply {
                    if (inVideo && optionalControls && android.os.Build.VERSION.SDK_INT>=34 && p.formats.srgb)
                        setColorSpace(android.graphics.ColorSpace.Named.SRGB)
                    if (inVideo && fps != null) runCatching {
                        val params = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
                        params.set(Q.CONTROL_AE_TARGET_FPS_RANGE,fps)
                        setSessionParameters(params.build())
                    }
                })
        }.onFailure { fallback(key,it.message ?: "Konfigurasi sesi") }
    }

    private fun waitForMetering() {
        since = SystemClock.uptimeMillis()
        stableCount = 0
        reportedRatio = null
        ratioConfirmed = false
        val serial = ++requestSerial
        val key = epoch
        publishLens(false)
        h.postDelayed({
            if (key == epoch && requestSerial == serial && !info.ready)
                fallback(key,"Tidak ada hasil untuk permintaan baru",zoom < 1f)
        },2600L)
    }
    private fun updateFps() {
        val p = current ?: return
        val options = p.owner[C.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES].orEmpty()
        val duration = runCatching {
            p.map.getOutputMinFrameDuration(SurfaceTexture::class.java,android.util.Size(feed.preview.w,feed.preview.h))
        }.getOrDefault(0L)
        val allow60 = prefer60 && !night && !safe && !inVideo && raw == null && duration in 1L..16_800_000L
        val goal = chosen?.fps ?: if (allow60 && options.any { it.upper == 60 }) 60 else 30
        fps = (if (night) options.filter { it.upper==goal }.minByOrNull { it.lower } else null)
            ?: options.filter { it.upper == goal }.maxByOrNull { it.lower }
            ?: options.filter { it.contains(goal) && it.upper <= 30 }.maxByOrNull { it.lower }
            ?: options.filter { it.upper <= 30 }.maxByOrNull { it.upper }
    }
    private fun evStep(p: Path) = p.owner[C.CONTROL_AE_COMPENSATION_STEP]?.toFloat()?.takeIf { it > 0 } ?: 1f
    private fun evRange(p: Path) = p.owner[C.CONTROL_AE_COMPENSATION_RANGE] ?: Range(0,0)
    private fun actualZoom(p: Path): Float {
        val scale=catalog?.scale(p) ?: 1f
        val low=if (scale==1f) p.range?.lower ?: 1f else 1f
        return (zoom/scale).coerceIn(low,p.max)
    }
    private fun publishLens(ready: Boolean) {
        val p = current ?: return
        val all = catalog ?: return
        val r = evRange(p)
        val step = evStep(p)
        ev = quantizeEV(ev,step,r.lower,r.upper)*step
        val ultra = !p.front && routeIndex < all.routes.size
        val available=caps(p).let { caps ->
            val limits=caps.recordBounds
            if (blockedLow && limits!=null) caps.copy(recordBounds=ZoomBounds(1f,limits.high.coerceAtLeast(1f))) else caps
        }
        val low=if (p.front) p.range?.lower?.coerceAtMost(1f) ?: 1f else if (ultra) all.ultraStop else 1f
        val ultraText="${available.ultraStop.fmt()}×"
        val af = p.owner[C.CONTROL_AF_AVAILABLE_MODES]?.contains(Q.CONTROL_AF_MODE_AUTO) == true
        val route = all.routes.getOrNull(routeIndex)
        val status = when {
            p.front -> "Depan · ID ${p.name}"
            all.scale(p)>1f -> "Telefoto · ID ${p.name}"
            !ultra -> "Ultra lebar tidak tersedia · lihat hasil pemeriksaan"
            zoom >= 1f -> "Wide · kandidat $ultraText berikutnya\n${route?.type?.title} · ID ${route?.path?.name}"
            !ready -> "Mencoba ${route?.type?.title} · ID ${p.name}"
            else -> "${route?.type?.title} · ID ${p.name}" + when (route?.type) {
                RouteType.RATIO -> when {
                    lastId != null && basePhysical != null && lastId != basePhysical -> "\nSensor berubah $basePhysical → $lastId"
                    ratioConfirmed -> "\nRasio HAL cocok · pergantian sensor belum terverifikasi"
                    else -> "\nRasio belum terkonfirmasi"
                }
                RouteType.PHYSICAL -> if (p.physical in physicalResults) "\nHasil sensor fisik diterima"
                    else "\nOutput fisik aktif · metadata ID tidak dilaporkan"
                else -> "\nStream kamera belakang diterima"
            }
        }
        val trace = buildString {
            append("ID aktif ${p.name} · sensor ${p.rotation}°\n")
            append("Preview ${feed.preview.w} × ${feed.preview.h} · ")
            if (inVideo) append("AVC ${chosen?.title ?: "tidak tersedia"}\n")
            else {
                append(if (jpg?.imageFormat == ImageFormat.YUV_420_888) "YUV" else "JPEG")
                append(" ${jpg?.width} × ${jpg?.height}\n")
            }
            append("${deviceName(android.os.Build.BRAND, android.os.Build.MODEL)} · ${available.colors}\n")
            append("AE $fps · HDR $hdr · sensor manual ${available.manual}\n")
            append("Permintaan $stabilization · hasil $reportedStabilizer · pilihan ${available.stabilizers}\n")
            append("Tele ekuivalen ${available.tele.joinToString().ifEmpty { "—" }} · zoom rekam ")
            available.recordBounds?.let { append("${it.low.fmt()}–${it.high.fmt()}×\n") }
            append("Rana terakhir $lastBurst\n")
            if (clipSensors.isNotEmpty()) append("ID fisik klip terakhir · ${clipSensors.joinToString(" → ")}\n")
            append("Kamera 8K ${available.camera8k} · 10-bit ${available.tenBit} · JPEG besar ${available.fullMp} MP\n")
            if (inVideo) append("AVC tersedia\n" + available.videos.joinToString("\n") { it.title } + "\n")
            append("Zoom diminta ${actualZoom(p).fmt()}× · hasil ${reportedRatio?.fmt() ?: "—"}\n")
            append("ID fisik aktif HAL ${lastId ?: "—"} · metadata ${physicalResults.joinToString().ifEmpty { "—" }}")
            if (safe) append("\nKonfigurasi kompatibel")
            append("\n\nID · focal length · orientasi · rentang zoom\n${all.debug}")
            if (failures.isNotEmpty()) append("\n\nRiwayat\n${failures.joinToString("\n")}")
        }
        emit(info.copy(ready = ready, front = p.front, switchable = all.selfie != null && all.wide != null,
            minZoom = low, maxZoom = if (p.front) p.max else all.maxZoom,
            zoom = if (zoom < 1f && p == all.wide) actualZoom(p) else zoom, raw = !night && p.raw != null && zoom >= 1f && !inVideo && jpg?.imageFormat == ImageFormat.JPEG, rawActive = raw != null,
            flash = p.flash, canLock = af && p.owner[C.CONTROL_AE_LOCK_AVAILABLE] == true,
            locked = aeLocked, minEV = r.lower*step, maxEV = r.upper*step, ev = ev,
            fps = fps?.upper ?: 30, diagnostic = trace, route = status,
            numeric = probe, routes = all.routes.size, capabilities = available, format = chosen,
            hdr = hdr, macro = macro, stabilizer = stabilization, fullRes = native,
            mp = (feed.jpeg.w.toLong()*feed.jpeg.h/1_000_000f).roundToInt()))
    }

    fun preferFast(allow: Boolean) {
        h.post {
            if (allow == prefer60) return@post
            prefer60 = allow
            updateFps()
            if (session != null) { repeatPreview(); publishLens(info.ready) }
        }
    }
    fun mode(value: Mode, spec: VideoSpec) {
        h.post {
            if (clip || waiting != null) return@post
            zoomGeneration++
            autoStabilize = true
            val previous = inVideo
            inVideo = value.video
            wish = spec
            val reset = native || (wantRaw && night != (value==Mode.NIGHT)) || previous != inVideo || inVideo && chosen != wish
            clearExtras()
            night = value == Mode.NIGHT
            flash = Flash.OFF
            val p = current ?: return@post
            if (inVideo && !reset) stabilization=preferredStabilizer(caps(p).stabilizers,chosen)
            if (reset) { safe=false; forceYuv=false; open(p) }
            else if (session != null) { clearFocus(); updateFps(); repeatPreview(); publishLens(info.ready) }
        }
    }
    fun format(spec: VideoSpec) {
        h.post {
            val p = current ?: return@post
            if (clip || !inVideo || spec == chosen || waiting != null || spec !in caps(p).videos) return@post
            wish = spec
            autoStabilize=true
            safe = false
            open(p)
        }
    }
    fun encoderRejected(spec: VideoSpec) {
        h.post {
            val p = current ?: return@post
            if (!active || chosen != spec || !inVideo) return@post
            note("MediaRecorder menolak ${spec.title}")
            rejected.getOrPut(p.name) { mutableSetOf() }.add(spec)
            wish = Formats.fallback(caps(p).videos) ?: VideoSpec()
            open(p)
        }
    }
    fun fullRes(value: Boolean) {
        h.post {
            val p = current ?: return@post
            if (inVideo || waiting != null || !info.ready || value && (caps(p).fullMp==0 || zoom!=1f)) return@post
            native=value
            wantRaw=false
            forceYuv=false
            safe=false
            hdr=false
            open(p)
        }
    }
    private fun change(block: () -> Unit) {
        h.post {
            if (session != null && info.ready && waiting == null) {
                block()
                repeatPreview()
                publishLens(info.ready)
            }
        }
    }
    fun hdr(value: Boolean) = change {
        hdr=value && info.capabilities.hdr && !night && !inVideo && !native
        if (hdr) flash = Flash.OFF
    }
    fun stabilize(value: Stabilizer) = change {
        if (inVideo && value in info.capabilities.stabilizers) {
            autoStabilize=false
            stabilization=value
        }
    }
    fun macro() = change {
        if (info.capabilities.macro) {
            macro = !macro
            if (macro) meter(.5f,.5f,false) else clearFocus()
            message(if (macro) "AF makro aktif" else "AF otomatis")
        } else if (info.capabilities.autoFocus) {
            meter(.5f,.5f,false)
            message("Fokus otomatis di tengah")
        } else message("Lensa memiliki fokus tetap")
    }
    fun setFlash(value: Flash) { h.post { flash = value; repeatPreview() } }
    fun setRaw(value: Boolean) {
        h.post {
            if (waiting != null || !info.ready || !info.raw) return@post
            if (native) return@post
            wantRaw = value
            current?.let { open(it) }
        }
    }
    fun switchFront() {
        h.post {
            if (clip || !info.ready || waiting != null) return@post
            val target = (if (info.front) catalog?.wide else catalog?.selfie) ?: return@post
            gpu.freeze(1f)
            clearExtras()
            zoom = 1f
            safe = false
            forceYuv = false
            ev = 0f
            flash = Flash.OFF
            open(target)
        }
    }
    private val blockedTele = mutableSetOf<String>()

    /** The request and the recorder are armed in order on the camera looper. */
    fun record(angle: Int, audio: Boolean, spec: VideoSpec, started: () -> Unit, done: (java.io.File?) -> Unit) {
        h.post {
            if (!active || !inVideo || spec!=chosen || clip || !info.ready || session==null) {
                done(null)
                return@post
            }
            clipSensors.clear()
            lastId?.let { clipSensors.addLast(it) }
            clip=true
            var rejectedSpec: VideoSpec?=null
            gpu.record(angle,audio,false,started,{ file ->
                // End the guard only after MediaRecorder.stop() has flushed the file.
                h.post {
                    clip=false
                    if (active && info.ready) publishLens(true)
                    rejectedSpec?.let { encoderRejected(it) }
                }
                done(file)
            },spec) { rejectedSpec=it }
        }
    }

    private fun restoreClip() {
        if (restoring) return
        restoring=true
        zoomGeneration++
        if (zoom<1f && lastGoodZoom>=1f) blockedLow=true
        zoom=lastGoodZoom
        ratioSince=0L
        val good=lastGoodRequest
        val ok=runCatching {
            checkNotNull(session).setRepeatingRequest(good ?: request(false).build(),previewCallback,h)
        }.isSuccess
        publishLens(true)
        message(if (ok) "Zoom ditolak. Rekaman berlanjut pada lensa sebelumnya."
            else "Kamera menolak kontrol baru. Sesi rekaman tetap dipertahankan.")
    }

    fun setZoom(value: Float, animate: Boolean = false) {
        h.post {
            if (!value.isFinite() || waiting!=null || session==null || !info.ready || native) return@post
            val all=catalog ?: return@post
            val from=current ?: return@post
            val next=if (clip) {
                val limit=info.capabilities.recordBounds ?: return@post
                if (!limit.contains(value)) return@post
                value
            } else value.coerceIn(info.minZoom,info.maxZoom)
            val generation=++zoomGeneration
            val start=zoom
            if (abs(next-start)<.001f) return@post
            val to=when {
                clip || from.front -> from
                next<1f -> all.routes.getOrNull(routeIndex)?.path
                else -> all.standalone.lastOrNull { (threshold,path) ->
                    next>=threshold && path.name !in blockedTele && next<=threshold*path.max
                }?.second ?: all.wide
            } ?: return@post
            val crossing=(next<1f)!=(start<1f)
            if (crossing && next<1f) basePhysical=lastId
            if (from!=to || (crossing && wantRaw && !inVideo)) {
                if (clip) return@post
                gpu.freeze(start/next)
                safe=false
                forceYuv=false
                zoom=next
                open(to)
                return@post
            }
            if (crossing) clearFocus()
            ratioSince=0
            val smooth=animate && Optics.isCropTap(start,next,info.capabilities.tele)
            val begin=SystemClock.uptimeMillis()
            val duration=if (smooth) (160f+75f*abs(kotlin.math.ln(next/start))).coerceAtMost(310f) else 0f
            fun tick() {
                if (generation!=zoomGeneration || session==null || waiting!=null || !active) return
                val t=if (smooth) (SystemClock.uptimeMillis()-begin)/duration else 1f
                zoom=Optics.ease(start,next,t)
                if (t>=1f && from==all.wide && from.range!=null && (crossing || next<1f || clip)) {
                    ratioSince=SystemClock.uptimeMillis()
                    ratioConfirmed=false
                    // A silent HAL cannot acknowledge a rejected zoom. Roll back without
                    // closing the device, session, input texture, or recorder.
                    if (clip) h.postDelayed({
                        if (clip && generation==zoomGeneration && ratioSince!=0L) {
                            note("Tidak ada konfirmasi zoom selama rekaman")
                            restoreClip()
                        }
                    },1100L)
                }
                repeatPreview()
                if (generation!=zoomGeneration) return
                emit(info.copy(zoom=zoom))
                if (t<1f) h.postDelayed({ tick() },16L)
                else if (animate || crossing || SystemClock.uptimeMillis()-lastTraceAt>=200L) {
                    lastTraceAt=SystemClock.uptimeMillis()
                    publishLens(info.ready)
                }
            }
            tick()
        }
    }
    fun expose(value: Float) {
        h.post {
            if (session == null || waiting != null) return@post
            ev = value.coerceIn(info.minEV,info.maxEV)
            publishLens(info.ready)
            repeatPreview()
        }
    }
    private fun clearFocus() {
        focusGeneration++
        focus = null
        hold = false
        aeLocked = false
        emit(info.copy(locked=false,focusOk=null))
    }
    fun meter(x: Float, y: Float, lock: Boolean) {
        h.post {
            if (session == null || waiting != null || !info.ready) return@post
            clearFocus()
            val key = focusGeneration
            hold = lock && info.canLock
            if (lock && !info.canLock) message("Kunci AE/AF tidak didukung lensa ini")
            val frame = gpu.scene
            focus = feed.frame(frame.display,frame.aspect).focus(x,y)
            repeatPreview()
            if (macro || current?.owner?.get(C.CONTROL_AF_AVAILABLE_MODES)?.contains(Q.CONTROL_AF_MODE_AUTO) == true) {
                runCatching {
                    val b = request(false)
                    b.set(Q.CONTROL_AF_TRIGGER,Q.CONTROL_AF_TRIGGER_START)
                    session?.capture(b.build(),previewCallback,h)
                }.onFailure { message("Pemfokusan ditolak") }
            }
            h.postDelayed({
                if (key == focusGeneration && !aeLocked && !macro) {
                    clearFocus()
                    repeatPreview()
                }
            },3000)
        }
    }

    private fun request(still: Boolean): Q.Builder {
        val p = checkNotNull(current)
        val c = p.owner
        val template = when {
            still -> CameraDevice.TEMPLATE_STILL_CAPTURE
            inVideo -> CameraDevice.TEMPLATE_RECORD
            else -> CameraDevice.TEMPLATE_PREVIEW
        }
        val b = checkNotNull(device).createCaptureRequest(template)
        b.setTag(requestSerial)
        val features = p.formats.features
        if (!inVideo && hdr && features.hdr) {
            b.set(Q.CONTROL_MODE,Q.CONTROL_MODE_USE_SCENE_MODE)
            b.set(Q.CONTROL_SCENE_MODE,Q.CONTROL_SCENE_MODE_HDR)
        }
        if (optionalControls) {
            val antiBand=c[C.CONTROL_AE_AVAILABLE_ANTIBANDING_MODES]
            if (Q.CONTROL_AE_ANTIBANDING_MODE in p.keys &&
                antiBand?.contains(Q.CONTROL_AE_ANTIBANDING_MODE_AUTO)==true)
                b.set(Q.CONTROL_AE_ANTIBANDING_MODE,Q.CONTROL_AE_ANTIBANDING_MODE_AUTO)
            val noise=if (still && !night) Q.NOISE_REDUCTION_MODE_HIGH_QUALITY else Q.NOISE_REDUCTION_MODE_FAST
            if (Q.NOISE_REDUCTION_MODE in p.keys && c[C.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES]?.contains(noise)==true)
                b.set(Q.NOISE_REDUCTION_MODE,noise)
            if (Q.EDGE_MODE in p.keys && c[C.EDGE_AVAILABLE_EDGE_MODES]?.contains(Q.EDGE_MODE_FAST)==true)
                b.set(Q.EDGE_MODE,Q.EDGE_MODE_FAST)
        }
        if (inVideo) {
            if (Stabilizer.EIS in features.stabilizers) {
                val eis = when {
                    stabilization!=Stabilizer.EIS -> Q.CONTROL_VIDEO_STABILIZATION_MODE_OFF
                    android.os.Build.VERSION.SDK_INT>=33 && features.previewEis ->
                        Q.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION
                    else -> Q.CONTROL_VIDEO_STABILIZATION_MODE_ON
                }
                b.set(Q.CONTROL_VIDEO_STABILIZATION_MODE,eis)
            }
            // Leave optical control to the HAL during EIS. Do not force two control loops.
            if (Stabilizer.OIS in features.stabilizers && stabilization!=Stabilizer.EIS)
                b.set(Q.LENS_OPTICAL_STABILIZATION_MODE,if (stabilization == Stabilizer.OIS)
                    Q.LENS_OPTICAL_STABILIZATION_MODE_ON else Q.LENS_OPTICAL_STABILIZATION_MODE_OFF)
        } else if (night && Stabilizer.OIS in features.stabilizers && optionalControls)
            b.set(Q.LENS_OPTICAL_STABILIZATION_MODE,Q.LENS_OPTICAL_STABILIZATION_MODE_ON)
        // Hindari crop EIS berubah antara pratinjau dan foto.
        if (!inVideo && c[C.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES]?.contains(
                Q.CONTROL_VIDEO_STABILIZATION_MODE_OFF) == true) {
            b.set(Q.CONTROL_VIDEO_STABILIZATION_MODE,Q.CONTROL_VIDEO_STABILIZATION_MODE_OFF)
        }
        if (android.os.Build.VERSION.SDK_INT >= 31 &&
            c[C.SCALER_AVAILABLE_ROTATE_AND_CROP_MODES]?.contains(Q.SCALER_ROTATE_AND_CROP_NONE) == true)
            b.set(Q.SCALER_ROTATE_AND_CROP,Q.SCALER_ROTATE_AND_CROP_NONE)
        if (still) {
            b.addTarget(checkNotNull(jpg).surface)
            raw?.let { b.addTarget(it.surface) }
            b.set(Q.JPEG_ORIENTATION,0)
            b.set(Q.JPEG_QUALITY,98.toByte())
        } else {
            b.addTarget(checkNotNull(view))
            fps?.let { b.set(Q.CONTROL_AE_TARGET_FPS_RANGE,it) }
        }
        val factor = actualZoom(p)
        val activeArray = c[C.SENSOR_INFO_ACTIVE_ARRAY_SIZE]
        var meterBounds = activeArray
        if (p.range != null) b.set(Q.CONTROL_ZOOM_RATIO,p.range.clamp(factor))
        else if (activeArray != null && factor > 1f) {
            val a = Rect(activeArray)
            a.inset((a.width()*(1f-1f/factor)*.5f).roundToInt(),(a.height()*(1f-1f/factor)*.5f).roundToInt())
            b.set(Q.SCALER_CROP_REGION,a)
            meterBounds = a
        }
        val available = c[C.CONTROL_AF_AVAILABLE_MODES] ?: intArrayOf()
        val af = when {
            macro && Q.CONTROL_AF_MODE_MACRO in available -> Q.CONTROL_AF_MODE_MACRO
            focus != null && Q.CONTROL_AF_MODE_AUTO in available -> Q.CONTROL_AF_MODE_AUTO
            inVideo && Q.CONTROL_AF_MODE_CONTINUOUS_VIDEO in available -> Q.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            Q.CONTROL_AF_MODE_CONTINUOUS_PICTURE in available -> Q.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            else -> available.firstOrNull()
        }
        af?.let { b.set(Q.CONTROL_AF_MODE,it) }
        if (meterBounds != null) focus?.let { point ->
            val a = meterBounds
            val side = minOf(a.width(),a.height()) / 9
            val left = (a.left+point.x*a.width()-side/2).roundToInt().coerceIn(a.left,a.right-side)
            val top = (a.top+point.y*a.height()-side/2).roundToInt().coerceIn(a.top,a.bottom-side)
            val region = arrayOf(MeteringRectangle(left,top,side,side,900))
            if ((c[C.CONTROL_MAX_REGIONS_AF] ?: 0) > 0) b.set(Q.CONTROL_AF_REGIONS,region)
            if ((c[C.CONTROL_MAX_REGIONS_AE] ?: 0) > 0) b.set(Q.CONTROL_AE_REGIONS,region)
        }
        val r = evRange(p)
        b.set(Q.CONTROL_AE_EXPOSURE_COMPENSATION,quantizeEV(ev,evStep(p),r.lower,r.upper))
        if (c[C.CONTROL_AE_LOCK_AVAILABLE] == true) b.set(Q.CONTROL_AE_LOCK,aeLocked)
        if (c[C.CONTROL_AWB_AVAILABLE_MODES]?.contains(Q.CONTROL_AWB_MODE_AUTO)==true)
            b.set(Q.CONTROL_AWB_MODE,Q.CONTROL_AWB_MODE_AUTO)
        if (c[C.CONTROL_AWB_LOCK_AVAILABLE] == true) b.set(Q.CONTROL_AWB_LOCK,aeLocked)
        val desired = if (p.flash && !inVideo) when (flash) {
            Flash.ON -> Q.CONTROL_AE_MODE_ON_ALWAYS_FLASH
            Flash.AUTO -> Q.CONTROL_AE_MODE_ON_AUTO_FLASH
            Flash.OFF -> Q.CONTROL_AE_MODE_ON
        } else Q.CONTROL_AE_MODE_ON
        val supported = c[C.CONTROL_AE_AVAILABLE_MODES]?.contains(desired) == true
        b.set(Q.CONTROL_AE_MODE,if (supported) desired else Q.CONTROL_AE_MODE_ON)
        if (p.flash && inVideo) b.set(Q.FLASH_MODE,if (flash == Flash.ON) Q.FLASH_MODE_TORCH else Q.FLASH_MODE_OFF)
        if (p.flash && !supported && still && flash == Flash.ON) b.set(Q.FLASH_MODE,Q.FLASH_MODE_SINGLE)
        return b
    }

    private fun trackStabilizer(result: TotalCaptureResult) {
        val eis=result[T.CONTROL_VIDEO_STABILIZATION_MODE]
        val ois=result[T.LENS_OPTICAL_STABILIZATION_MODE]
        val actual=when {
            eis!=null && eis>0 -> "EIS"
            ois==T.LENS_OPTICAL_STABILIZATION_MODE_ON -> "OIS"
            eis==null && ois==null -> "tidak dilaporkan"
            else -> "OFF"
        }
        if (actual!=reportedStabilizer) {
            reportedStabilizer=actual
            if (info.ready) publishLens(true)
        }
        val off=when (stabilization) {
            Stabilizer.EIS -> eis==T.CONTROL_VIDEO_STABILIZATION_MODE_OFF
            Stabilizer.OIS -> ois==T.LENS_OPTICAL_STABILIZATION_MODE_OFF
            Stabilizer.OFF -> false
        }
        if (!autoStabilize || stabilizationTried || !off) {
            stabilizationFrames=0
            return
        }
        val alternative=if (stabilization==Stabilizer.OIS) Stabilizer.EIS else Stabilizer.OIS
        if (++stabilizationFrames>=maxOf(24,chosen?.fps ?: 30) && alternative in info.capabilities.stabilizers) {
            stabilizationTried=true
            note("$stabilization tidak aktif dalam metadata. Mencoba $alternative.")
            stabilization=alternative
            repeatPreview()
            publishLens(info.ready)
        }
    }
    private fun repeatPreview() {
        val s = session ?: return
        runCatching { s.setRepeatingRequest(request(false).build(),previewCallback,h) }
            .onFailure { fallback(epoch,it.message ?: "Permintaan pratinjau ditolak") }
    }
    private val previewCallback = object: CameraCaptureSession.CaptureCallback() {
        override fun onCaptureFailed(s: CameraCaptureSession, request: Q, failure: CaptureFailure) {
            if (s===session && active && clip && failure.reason==CaptureFailure.REASON_ERROR) restoreClip()
        }
        override fun onCaptureCompleted(s: CameraCaptureSession, request: Q, result: TotalCaptureResult) {
            if (s !== session || request.tag != requestSerial || !active) return
            lastExposure=result[T.SENSOR_EXPOSURE_TIME] ?: 0L
            lastIso=result[T.SENSOR_SENSITIVITY] ?: 0
            if (inVideo) trackStabilizer(result)
            if (s !== session) return
            val now = SystemClock.uptimeMillis()
            val af = result[T.CONTROL_AF_STATE]
            latestAE = result[T.CONTROL_AE_STATE]
            val awb = result[T.CONTROL_AWB_STATE]
            val measuring = latestAE == T.CONTROL_AE_STATE_SEARCHING || latestAE == T.CONTROL_AE_STATE_PRECAPTURE
            val activeId = result[T.LOGICAL_MULTI_CAMERA_ACTIVE_PHYSICAL_ID]
            @Suppress("DEPRECATION")
            val physical = if (android.os.Build.VERSION.SDK_INT >= 31)
                result.physicalCameraTotalResults.orEmpty().keys
            else result.physicalCameraResults.orEmpty().keys
            if (clip && activeId!=null && clipSensors.lastOrNull()!=activeId) {
                if (clipSensors.size>=12) clipSensors.removeFirst()
                clipSensors.addLast(activeId)
            }
            val received = result[T.CONTROL_ZOOM_RATIO]
            val path=current ?: return
            val scale=catalog?.scale(path) ?: 1f
            val asked=request[Q.CONTROL_ZOOM_RATIO]
            val getting=received ?: asked
            val confirmed=asked==null || received==null || abs(received-asked)<.045f
            if (confirmed && request[Q.CONTROL_AF_TRIGGER]!=Q.CONTROL_AF_TRIGGER_START) {
                lastGoodRequest=request
                lastGoodZoom=if (getting!=null) getting*scale else {
                    val crop=request[Q.SCALER_CROP_REGION]
                    val array=path.owner[C.SENSOR_INFO_ACTIVE_ARRAY_SIZE]
                    if (crop!=null && array!=null && crop.width()>0) scale*array.width()/crop.width() else scale
                }
                restoring=false
            }
            if (ratioSince>0L && asked!=null && abs(asked-actualZoom(path))<.002f) {
                if (confirmed) {
                    ratioConfirmed=received!=null && zoom<1f
                    ratioSince=0
                    if (zoom<1f && now-lastTraceAt>150) publishLens(true)
                } else if (now-ratioSince>650L) {
                    ratioSince=0
                    if (clip) restoreClip()
                    else if (zoom<1f) {
                        gpu.freeze(1f)
                        fallback(epoch,"Rasio kamera ditolak",true)
                    }
                    else {
                        zoom=received*scale
                        publishLens(true)
                    }
                    return
                }
            }
            val changeOfLens = lastId != activeId || physicalResults != physical
            val changed = changeOfLens || reportedRatio != received
            if (changed) {
                lastId = activeId
                reportedRatio = received
                physicalResults = physical.toSet()
                if (info.ready && (changeOfLens || now-lastTraceAt>=200)) {
                    lastTraceAt=now
                    publishLens(true)
                }
            }
            if (!info.ready) {
                val p = current ?: return
                val all = catalog ?: return
                val logicalOut = p == all.wide && zoom < 1f
                val target = actualZoom(p)
                ratioConfirmed = logicalOut && UltraPolicy.matches(target,received)
                val mismatch = logicalOut && when {
                    received != null && !ratioConfirmed -> true
                    received == null && (activeId == null || activeId == basePhysical) -> true
                    else -> false
                }
                if (mismatch && now-since > 950) {
                    fallback(epoch,"Zoom logis $target× · hasil $received · sensor $activeId",true)
                    return
                }
                if (!mismatch && !measuring && awb != T.CONTROL_AWB_STATE_SEARCHING) stableCount++ else stableCount = 0
                if (!mismatch && (stableCount >= 1 || now-since > 180)) {
                    gpu.reveal()
                    publishLens(true)
                    Log.i("GlassCamera",info.route)
                }
            }
            if (focus != null && (af == T.CONTROL_AF_STATE_FOCUSED_LOCKED || af == T.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED)) {
                val ok = af == T.CONTROL_AF_STATE_FOCUSED_LOCKED
                if (info.focusOk != ok) emit(info.copy(focusOk = ok))
                if (hold && !aeLocked && ok && !measuring) {
                    aeLocked = true
                    repeatPreview()
                    publishLens(info.ready)
                }
            }
            waiting?.let {
                if (!it.sent && it.meteringSince > 0 && !measuring && now-it.meteringSince >= 160) fire(it)
            }
        }
    }

    fun capture(shot: Shot, done: () -> Unit) {
        h.post {
            if (!info.ready || session == null || waiting != null || inVideo) {
                shot.motion?.thenAccept { it?.delete() }
                done()
                return@post
            }
            zoomGeneration++
            val p=current ?: run { done(); return@post }
            val c=p.owner
            val exposure=c[C.SENSOR_INFO_EXPOSURE_TIME_RANGE]
            val sensitivity=c[C.SENSOR_INFO_SENSITIVITY_RANGE]
            val limits=if (p.formats.manual && exposure!=null && sensitivity!=null &&
                optionalControls && p.physical==null && !aeLocked)
                CaptureLimits(exposure.lower..exposure.upper,sensitivity.lower..sensitivity.upper,
                    c[C.SENSOR_INFO_MAX_FRAME_DURATION] ?: exposure.upper)
                else null
            val eligible=raw==null && !native && !hdr && flash==Flash.OFF && shot.motion==null &&
                !shot.scene.grade.portrait
            val plan=BurstPlan.plan(night,Exposure(lastExposure,lastIso),limits,zoom,angularSpeed,
                lowMemory || shot.scene.economical || jpg?.imageFormat==ImageFormat.YUV_420_888,eligible)
            val item = Pending(shot,done,plan=plan)
            waiting = item
            val flashNeeded = info.flash && !aeLocked && (flash == Flash.ON ||
                    (flash == Flash.AUTO && latestAE == T.CONTROL_AE_STATE_FLASH_REQUIRED))
            if (flashNeeded) {
                item.meteringSince = SystemClock.uptimeMillis()
                runCatching {
                    val pre = request(false)
                    pre.set(Q.CONTROL_AE_PRECAPTURE_TRIGGER,Q.CONTROL_AE_PRECAPTURE_TRIGGER_START)
                    session?.capture(pre.build(),previewCallback,h)
                }
                h.postDelayed({ fire(item) },850)
            } else fire(item)
            h.postDelayed({
                if (waiting === item) {
                    if (item.bytes != null || item.frames.isNotEmpty()) deliver(item,true)
                    else {
                        cancelShot(item,"Tidak ada gambar dari sensor")
                        if (zoom < 1f || raw != null || native || hdr || night) fallback(epoch,"Waktu capture habis")
                        else current?.let { open(it) }
                    }
                }
            },if (native || plan.steps.size>1) 12000L else 5500L)
        }
    }
    private fun burstRequest(item: Pending): Q {
        val b=request(true)
        if (item.plan.steps.size<=1) return b.build()
        val p=checkNotNull(current)
        val c=p.owner
        val step=item.plan.steps[item.frames.size]
        val exposure=step.exposure
        if (c[C.CONTROL_AWB_LOCK_AVAILABLE]==true) b.set(Q.CONTROL_AWB_LOCK,true)
        if (exposure!=null) {
            b.set(Q.CONTROL_MODE,Q.CONTROL_MODE_AUTO)
            b.set(Q.CONTROL_AE_MODE,Q.CONTROL_AE_MODE_OFF)
            if (c[C.CONTROL_AE_LOCK_AVAILABLE]==true) b.set(Q.CONTROL_AE_LOCK,false)
            b.set(Q.SENSOR_EXPOSURE_TIME,exposure.nanos)
            b.set(Q.SENSOR_SENSITIVITY,exposure.iso)
            if (Q.SENSOR_FRAME_DURATION in p.keys) {
                val max=c[C.SENSOR_INFO_MAX_FRAME_DURATION] ?: Long.MAX_VALUE
                val duration=maxOf(33_333_334L,exposure.nanos+2_000_000L).coerceAtMost(max)
                b.set(Q.SENSOR_FRAME_DURATION,duration)
            }
        } else if (c[C.CONTROL_AE_LOCK_AVAILABLE]==true) b.set(Q.CONTROL_AE_LOCK,true)
        return b.build()
    }

    private fun fire(item: Pending) {
        if (waiting !== item || item.sent) return
        item.sent = true
        val ticket=++item.ticket
        if (item.plan.steps.size>1) emit(info.copy(stackIndex=item.frames.size+1,stackSize=item.plan.steps.size))
        fun valid()=waiting===item && item.ticket==ticket
        fun failed(reason: String) {
            if (!valid()) return
            note(reason)
            when {
                item.frames.isNotEmpty() || item.bytes!=null -> deliver(item,true)
                item.plan.steps.size>1 -> {
                    item.sent=false
                    item.result=null
                    item.plan=if (item.plan.manual) item.plan.automatic() else BurstPlan.single
                    h.post { fire(item) }
                }
                else -> {
                    cancelShot(item,"Pengambilan foto gagal")
                    if (zoom<1f || raw!=null || native || hdr) fallback(epoch,reason)
                }
            }
        }
        runCatching {
            checkNotNull(session).capture(burstRequest(item),object: CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(s: CameraCaptureSession, request: Q, result: TotalCaptureResult) {
                    if (!valid()) return
                    item.result=result
                    deliver(item)
                }
                override fun onCaptureFailed(s: CameraCaptureSession, request: Q, failure: CaptureFailure) {
                    failed("Rana gagal · kode ${failure.reason}")
                }
            },h)
        }.onFailure { failed("Permintaan foto ditolak · ${it.javaClass.simpleName}") }
    }
    private fun cancelShot(item: Pending, text: String) {
        if (waiting !== item) return
        waiting = null
        emit(info.copy(stackSize=0,stackIndex=0))
        item.shot.motion?.thenAccept { it?.delete() }
        message(text)
        item.done()
    }
    private fun reader(w: Int, height: Int, type: Int, key: Int) =
        ImageReader.newInstance(w,height,type,2).apply {
            setOnImageAvailableListener({ r ->
                if (key != epoch) return@setOnImageAvailableListener
                runCatching {
                    r.acquireNextImage()?.use { image ->
                        val item = waiting ?: return@use
                        if (!item.sent) return@use
                        if (type == ImageFormat.JPEG || type == ImageFormat.YUV_420_888) {
                            if (item.frames.any { it.timestamp>0 && it.timestamp==image.timestamp }) return@use
                            item.imageTimestamp=image.timestamp
                            item.bytes = StillData.read(image)
                            Log.i("GlassCamera","JPEG diterima ${System.currentTimeMillis()-item.shot.time} ms")
                        } else item.raw = copyRaw(image)
                        deliver(item)
                    }
                }.onFailure { Log.e("GlassCamera","ImageReader",it) }
            },h)
        }

    private fun copyRaw(image: Image): RawPlane {
        val plane = image.planes.first()
        require(plane.pixelStride == 2)
        val data = plane.buffer.duplicate()
        val row = image.width * 2
        val bytes = ByteBuffer.allocateDirect(row*image.height)
        for (y in 0 until image.height) {
            data.limit(y*plane.rowStride+row)
            data.position(y*plane.rowStride)
            bytes.put(data)
        }
        bytes.flip()
        return RawPlane(bytes,image.width,image.height,image.timestamp)
    }
    private fun deliver(item: Pending, force: Boolean = false) {
        if (item !== waiting) return
        val p = current ?: return
        val result=item.result
        val bytes=item.bytes
        if (!force && (bytes==null || result==null || raw!=null && item.raw==null)) return
        val expected=result?.get(T.SENSOR_TIMESTAMP)
        if (bytes!=null) {
            if (expected!=null && item.imageTimestamp>0 && expected!=item.imageTimestamp) {
                if (!force) {
                    item.bytes=null
                    note("Timestamp foto berbeda dari hasil sensor")
                    return
                }
            } else {
                if (item.frames.isEmpty()) item.reference=result
                val step=item.plan.steps[item.frames.size]
                item.frames.add(StillFrame(bytes,item.imageTimestamp,step.bracket))
            }
        }
        if (!force && item.frames.size<item.plan.steps.size) {
            item.bytes=null
            item.result=null
            item.sent=false
            h.post { fire(item) }
            return
        }
        if (item.frames.isEmpty()) { cancelShot(item,"Data gambar tidak sesuai"); return }
        val reference=item.reference
        val matching=item.raw?.takeIf { it.timestamp==reference?.get(T.SENSOR_TIMESTAMP) }
        if (raw!=null && matching==null) message("Metadata RAW tidak cocok. Hanya JPEG.")
        waiting=null
        val n=item.frames.size
        lastBurst="$n/${item.plan.steps.size} frame · ${if(item.plan.manual) "manual" else "AE"}" +
            " · ISO ${reference?.get(T.SENSOR_SENSITIVITY) ?: "—"} · " +
            "${reference?.get(T.SENSOR_EXPOSURE_TIME)?.let { (it/1_000_000f).fmt() } ?: "—"} ms"
        emit(info.copy(stackIndex=0,stackSize=0))
        if (active && session!=null) publishLens(info.ready)
        exports++
        val quick=!native && exports==1 && raw==null && item.shot.motion==null && n==1 && !night
        writer.photo(item.shot,item.frames.toList(),feed,matching,reference,p.owner) {
            h.post { exports-- }
            if (!quick) item.done()
        }
        if (quick) item.done()
    }
}
