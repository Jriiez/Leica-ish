package id.fajri.leicaglass

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.hardware.*
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import id.fajri.leicaglass.camera.CameraEngine
import id.fajri.leicaglass.gpu.PreviewEngine
import id.fajri.leicaglass.model.*
import id.fajri.leicaglass.storage.*
import id.fajri.leicaglass.ui.*
import java.io.File
import java.util.concurrent.CompletableFuture
import kotlin.math.*

class MainActivity : ComponentActivity(), SensorEventListener {
    private lateinit var kit: Kit
    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        kit.granted = it
        if (it && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) kit.camera.resume()
    }
    private val askAudio = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        kit.audio = it
        if (!it) kit.message("Tanpa izin mikrofon, video direkam tanpa suara.")
    }
    private val shimmer = ShineFilter()
    private val displays by lazy { getSystemService(DisplayManager::class.java)!! }
    private fun readDisplay() {
        kit.displayDegrees = when (display?.rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
    }
    private val screenListener = object : DisplayManager.DisplayListener {
        override fun onDisplayChanged(id: Int) { if (display?.displayId == id) readDisplay() }
        override fun onDisplayRemoved(id: Int) = Unit
        override fun onDisplayAdded(id: Int) = Unit
    }
    private lateinit var orientation: OrientationEventListener
    private lateinit var sensors: SensorManager
    private lateinit var power: PowerManager
    private val thermal = PowerManager.OnThermalStatusChangedListener { status ->
        kit.power = kit.power.copy(thermal = status)
        if (status >= PowerManager.THERMAL_STATUS_CRITICAL && kit.recording) kit.stop()
    }
    private val battery = object: BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL,-1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE,100)
            val percent = if (level >= 0 && scale > 0) 100*level/scale else kit.power.battery
            kit.power = kit.power.copy(battery = percent, saver = power.isPowerSaveMode)
        }
    }
    private fun granted(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK)
        )
        window.insetsController?.hide(WindowInsets.Type.statusBars())
        window.insetsController?.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        sensors = getSystemService(SensorManager::class.java)!!
        power = getSystemService(PowerManager::class.java)!!
        kit = Kit(applicationContext)
        readDisplay()
        orientation = object: OrientationEventListener(this) {
            override fun onOrientationChanged(angle: Int) {
                kit.device = snapOrientation(angle,kit.device)
            }
        }
        kit.granted = granted(Manifest.permission.CAMERA)
        setContent {
            // A video track has one rotation hint. Keep that frame of reference for the clip.
            LaunchedEffect(kit.busy) {
                val orientationPolicy=if (kit.busy) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LOCKED
                    else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                if (requestedOrientation!=orientationPolicy) requestedOrientation=orientationPolicy
            }
            MaterialTheme(colorScheme = darkColorScheme(primary = Gold, onPrimary = Color.Black,
                background = Color.Black, surface = Color(0xff151519))) {
                if (!kit.granted) PermissionView(
                    request = { askCamera.launch(Manifest.permission.CAMERA) },
                    settings = { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName"))) })
                else CameraScreen(kit) {
                    if (kit.audio) kit.audio = false
                    else if (granted(Manifest.permission.RECORD_AUDIO)) kit.audio = true
                    else askAudio.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        readDisplay()
    }
    override fun onResume() {
        super.onResume()
        readDisplay()
        displays.registerDisplayListener(screenListener,Handler(Looper.getMainLooper()))
        kit.granted = granted(Manifest.permission.CAMERA)
        kit.audio = kit.audio && granted(Manifest.permission.RECORD_AUDIO)
        if (kit.granted) kit.camera.resume()
        orientation.enable()
        val gravity = sensors.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        gravity?.let { sensors.registerListener(this,it,SensorManager.SENSOR_DELAY_GAME) }
        sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let {
            sensors.registerListener(this,it,SensorManager.SENSOR_DELAY_UI)
        }
        power.addThermalStatusListener(mainExecutor,thermal)
        kit.power = kit.power.copy(thermal=power.currentThermalStatus,saver=power.isPowerSaveMode)
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply {
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(battery,filter,RECEIVER_NOT_EXPORTED)
        else registerReceiver(battery,filter)
    }
    override fun onPause() {
        kit.stop()
        kit.camera.pause()
        displays.unregisterDisplayListener(screenListener)
        orientation.disable()
        sensors.unregisterListener(this)
        power.removeThermalStatusListener(thermal)
        unregisterReceiver(battery)
        super.onPause()
    }
    override fun onDestroy() { kit.camera.destroy(); super.onDestroy() }
    private var roll = 0f
    override fun onSensorChanged(event: SensorEvent) {
        val x = event.values[0]
        val y = event.values[1]
        if (event.sensor.type==Sensor.TYPE_GYROSCOPE) {
            val speed=hypot(hypot(x,y),event.values[2])
            kit.camera.angularSpeed=kit.camera.angularSpeed*.72f+speed*.28f
            return
        }
        kit.gpu.shine = shimmer.next(x,y,event.values[2],event.timestamp,kit.displayDegrees)
        if (hypot(x,y) < 3.5f) { kit.horizon = null; return }
        val degrees = Math.toDegrees(atan2(x.toDouble(),y.toDouble())).toFloat()
        val level = (degrees + 225f)%90f - 45f
        roll = if (abs(level-roll) > 45f) level else .81f*roll + .19f*level
        if (kit.horizon == null || abs(roll - (kit.horizon ?: 0f)) > .13f)
            kit.horizon = roll
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

/** State Compose dan jembatan antarthread. UI hanya berubah di main looper. */
class Kit(private val app: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val store = SettingsStore(app)
    private val recent = app.getSharedPreferences("recent",Context.MODE_PRIVATE)
    var prefs by mutableStateOf(store.load())
        private set
    var granted by mutableStateOf(false)
    var audio by mutableStateOf(false)
    var power by mutableStateOf(Power())
    var horizon by mutableStateOf<Float?>(null)
    var info by mutableStateOf(LensInfo())
        private set
    var displayDegrees by mutableIntStateOf(0)
    var device by mutableIntStateOf(0)
    var mode by mutableStateOf(Mode.PHOTO)
        private set
    var flash by mutableStateOf(Flash.OFF)
        private set
    var motion by mutableStateOf(false)
    var recording by mutableStateOf(false)
        private set
    var recordStart by mutableLongStateOf(0L)
    var processing by mutableStateOf(false)
    var encode by mutableStateOf(false)
    var last by mutableStateOf<Saved?>(null)
    var preview by mutableStateOf<Saved?>(null)
    var pulse by mutableIntStateOf(0)
    private var toast: Toast? = null
    fun message(text: String) {
        main.post {
            toast?.cancel()
            toast = Toast.makeText(app,text,Toast.LENGTH_SHORT).also { it.show() }
        }
    }
    val gpu = PreviewEngine(app,::message,::attach)
    private val lutFile = File(app.filesDir,"custom.cube")
    var cube by mutableStateOf<Cube?>(null)
        private set
    var importing by mutableStateOf(false)
        private set
    private fun loadCube(uri: Uri?) {
        if (importing) return
        importing = true
        Thread({
            val tmp = File(app.filesDir,"custom.part")
            runCatching {
                if (uri != null) {
                    val src = checkNotNull(app.contentResolver.openInputStream(uri))
                    src.use { input ->
                        tmp.outputStream().use { out ->
                            val block = ByteArray(8192)
                            var total = 0L
                            while (true) {
                                val len = input.read(block)
                                if (len < 0) break
                                total += len
                                require(total<=Cube.LIMIT)
                                out.write(block,0,len)
                            }
                        }
                    }
                }
                val parsed = (if (uri == null) lutFile else tmp).reader().use { Cube.parse(it) }
                if (uri != null) check(tmp.renameTo(lutFile))
                main.post {
                    cube = parsed
                    if (uri != null) {
                        update(prefs.copy(grade=prefs.grade.copy(lut=LutKind.IMPORTED)))
                        message("LUT ${parsed.title} · ${parsed.size}³ terpasang")
                    }
                }
            }.onFailure {
                tmp.delete()
                message("LUT tidak terbaca. Gunakan .cube 3D ukuran 2–65, maksimum 16 MiB.")
            }
            main.post { importing = false }
        },"Glass-LUT").start()
    }
    fun importCube(uri: Uri) = loadCube(uri)
    private val writer = LibraryWriter(app,::message) { saved ->
        main.post {
            last = saved
            recent.edit().putString("uri",saved.uri.toString()).apply()
        }
    }
    val camera = CameraEngine(app,gpu,writer,{ next -> main.post { info = next } },::message)
    init {
        recent.getString("uri",null)?.let { writer.last(Uri.parse(it)) }
        if (lutFile.isFile) loadCube(null)
        gpu.start()
    }
    private fun attach(input: android.graphics.SurfaceTexture, ok: Boolean) {
        main.post { encode = ok; camera.attach(input) }
    }
    val busy: Boolean get() = recording || processing
    fun update(p: Preferences) { prefs = p; store.save(p) }
    fun cycleFlash() {
        if (!info.flash || busy) return
        flash = when (flash) {
            Flash.OFF -> if (mode.video) Flash.ON else Flash.AUTO
            Flash.AUTO -> Flash.ON
            Flash.ON -> Flash.OFF
        }
        if (info.hdr) camera.hdr(false)
        camera.setFlash(flash)
        message("Flash ${flash.label.lowercase()}")
    }
    fun flip() {
        if (busy || !info.ready) return
        flash = Flash.OFF
        camera.switchFront()
    }
    fun select(value: Mode) {
        if (busy || mode == value || !info.ready) return
        if (value.video && !encode) { message("Encoder EGL tidak tersedia"); return }
        val old = mode
        mode = value
        if (value == Mode.NIGHT) motion = false
        flash = Flash.OFF
        if (value == Mode.CINE && !info.capabilities.videos.isEmpty()) {
            val wish = prefs.video.copy(fps=24,gate=Gate.WIDE)
            Formats.nearest(info.capabilities.videos,wish)?.let { update(prefs.copy(video=it)) }
        }
        camera.mode(value,prefs.video)
        if (value == Mode.PORTRAIT && !info.front && !old.video) camera.setZoom(min(2f,info.maxZoom),true)
    }
    fun setFormat(value: VideoSpec) {
        if (busy || !mode.video || value !in info.capabilities.videos) return
        update(prefs.copy(video=value))
        camera.format(value)
    }
    fun cycleStabilization() {
        val values = info.capabilities.stabilizers
        if (values.size<2 || !mode.video) { message("Stabilisasi video tidak tersedia"); return }
        val next = values[(values.indexOf(info.stabilizer)+1)%values.size]
        camera.stabilize(next)
        message("Stabilisasi · ${next.name}")
    }
    fun toggleHdr() {
        if (mode.video || !info.capabilities.hdr || mode == Mode.NIGHT || info.fullRes) {
            message("HDR Camera2 tidak tersedia untuk mode atau lensa ini")
            return
        }
        flash=Flash.OFF
        camera.setFlash(flash)
        camera.hdr(!info.hdr)
    }
    fun cycleRatio() {
        if (mode.video || mode == Mode.XPAN || info.fullRes) return
        update(prefs.copy(frame=Frame.entries[(prefs.frame.ordinal+1)%Frame.entries.size]))
    }
    fun trigger() {
        if (recording) { stop(); return }
        if (processing || !info.ready) return
        val frame = gpu.scene
        val angle = remainingRotation(device,frame.display)
        if (mode.video) {
            val output = info.format ?: return message("Format rekaman tidak tersedia untuk lensa ini")
            if (power.thermal >= PowerManager.THERMAL_STATUS_CRITICAL) {
                message("Perangkat terlalu panas untuk video")
                return
            }
            processing = true
            camera.record(angle,audio,output,started = {
                main.post { recording = true; processing = false; recordStart = SystemClock.elapsedRealtime() }
            },done = ::movieSaved)
        } else {
            val clip = if (motion && encode && !info.fullRes && mode != Mode.NIGHT) CompletableFuture<File?>() else null
            val shot = Shot(frame,device,prefs.watermark,clip)
            processing = true
            pulse++
            if (clip != null) gpu.record(angle,false,true,{}, { clip.complete(it) })
            camera.capture(shot) { main.post { processing = false } }
        }
    }
    private fun movieSaved(file: File?) {
        main.post {
            recording = false
            if (file == null) {
                processing = false
                message("Klip gagal. Periksa encoder, durasi, ruang kosong, atau mikrofon.")
            } else {
                processing = true
                writer.video(file) { main.post { processing = false } }
            }
        }
    }
    fun stop() { gpu.stopMovie() }
}
