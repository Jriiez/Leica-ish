package id.jristudio.leicaish.model

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

enum class Mode(val label: String, val video: Boolean = false) {
    SLOW("SLO-MO",true), CINE("SINEMATIK",true), VIDEO("VIDEO",true), PHOTO("FOTO"), PORTRAIT("POTRET"), XPAN("XPAN"), NIGHT("MALAM")
}
enum class Finish(val label: String) { MATTE("Mati"), CLASSIC("Buram"), LIQUID("Liquid Glass") }
enum class Edge(val label: String) { NEUTRAL("Netral"), TITANIUM("Titanium"), RED("Merah") }
enum class Look(val label: String, val short: String) {
    AUTHENTIC("Leica Authentic", "A"), VIVID("Leica Vibrant", "V"), MONO("Leica B&W High Contrast", "BW"),
    ORIGINAL("Style Original","O");
    val badge get()=when(this) {
        AUTHENTIC -> "LEICA AUTH"
        VIVID -> "LEICA VIBR"
        MONO -> "LEICA B&W"
        ORIGINAL -> "STYLE ORIG"
    }
    fun nextQuick()=when(this) {
        AUTHENTIC -> VIVID
        VIVID -> ORIGINAL
        else -> AUTHENTIC
    }
}
enum class Flash(val label: String) { OFF("Mati"), AUTO("Otomatis"), ON("Nyala") }
enum class Frame(val label: String) {
    STANDARD("3:4"), WIDE("9:16"), SQUARE("1:1"), FULL("Full");
    fun aspect(screen: Float): Float = when (this) {
        STANDARD -> 3f / 4f
        WIDE -> 9f / 16f
        FULL -> screen.coerceIn(.30f, 1f)
        SQUARE -> 1f
    }
}
data class Grade(
    val look: Look = Look.AUTHENTIC,
    val contrast: Float = 0f,
    val vignette: Float = .22f,
    val grain: Float = .04f,
    val warmth: Float = 0f,
    val tint: Float = 0f,
    val portrait: Boolean = false,
    val bypass: Boolean = false, val night: Boolean = false, val cinema: Boolean = false, val flat: Boolean = false,
    val video: Boolean = false, val curve: Float = 0f, val lut: LutKind = LutKind.OFF, val cube: Cube? = null,
    val tone:Float=0f, val strength:Float=1f, val style:Style=Style.STANDARD, val ultra:Boolean=false
)
data class Glass(
    val finish: Finish = Finish.LIQUID,
    val blur: Float = .74f,
    val bend: Float = .84f,
    val rim: Float = .86f,
    val edge: Edge = Edge.TITANIUM,
    val tilt: Boolean = true,
    val guard: Boolean = true,
    val threshold: Int = 20, val tint:Float=.35f, val ui:CameraUi=CameraUi.IOS27
)
data class Preferences(
    val grade: Grade = Grade(),
    val glass: Glass = Glass(),
    val frame: Frame = Frame.STANDARD,
    val grid: Boolean = false,
    val level: Boolean = false,
    val zebras: Boolean = false,
    val peaking: Boolean = false,
    val watermark: Boolean = false, val mark:MarkStyle=MarkStyle(), val live:LiveOptions=LiveOptions(),
    val prefer60: Boolean = false,
    val corners: Boolean = false, val histogram: Boolean = false, val assist: Boolean = false,
    val video: VideoSpec = VideoSpec(), val flat: Boolean = false, val order: String = "",
    val options: StudioOptions = StudioOptions()
)
data class Power(val battery: Int = 100, val thermal: Int = 0, val saver: Boolean = false) {
    fun stage(g: Glass): Int = when {
        thermal >= 4 -> 2
        !g.guard -> 0
        thermal >= 3 || battery <= 8 -> 2
        thermal >= 2 || battery <= g.threshold || saver -> 1
        else -> 0
    }
    fun effective(g: Glass): Glass = when (stage(g)) {
        2 -> g.copy(finish = Finish.MATTE, blur = 0f, bend = 0f, rim = 0f, tilt = false)
        1 -> g.copy(blur = g.blur * .4f, bend = g.bend * .25f, rim = g.rim * .55f, tilt = false)
        else -> g
    }
}
data class Scene(
    val grade: Grade = Grade(),
    val glass: Glass = Glass(),
    val aspect: Float = .75f,
    val display: Int = 0,
    val zebras: Boolean = false,
    val peaking: Boolean = false,
    val economical: Boolean = false,
    val histogram: Boolean = false, val assist: Boolean = false,
    val nativeJpeg: Boolean = false, val mirror:Boolean = true
)
data class LensInfo(
    val ready: Boolean = false,
    val front: Boolean = false,
    val switchable: Boolean = false,
    val minZoom: Float = 1f,
    val maxZoom: Float = 1f,
    val zoom: Float = 1f,
    val raw: Boolean = false,
    val rawActive: Boolean = false,
    val flash: Boolean = false,
    val canLock: Boolean = false,
    val locked: Boolean = false,
    val focusOk: Boolean? = null,
    val minEV: Float = 0f, val maxEV: Float = 0f, val ev: Float = 0f,
    val fps: Int = 30, val sensorRate:Float=0f,
    val numeric: Boolean = false, val routes: Int = 0,
    val route: String = "Menunggu kamera",
    val diagnostic: String = "Membaca kamera…",
    val capabilities: Features = Features(),
    val format: VideoSpec? = null, val hdr: Boolean = false,
    val stabilizer: Stabilizer = Stabilizer.OFF, val oisActive:Boolean? = null, val macro: Boolean = false,
    val fullRes: Boolean = false, val mp: Int = 12, val stackIndex: Int = 0, val stackSize: Int = 0
)

data class Span(val x: Float, val y: Float)
fun cropSpan(sourceAspect: Float, target: Float) =
    Span(min(1f, target / sourceAspect), min(1f, sourceAspect / target))

/** Input dan output memakai titik nol di kiri atas. */
fun toSensor(x: Float, y: Float, span: Span, rotation: Int, front: Boolean): Span {
    val u = ((if (front) 1f - x else x) - .5f) * span.x + .5f
    val v = (y - .5f) * span.y + .5f
    return when (rotation) {
        90 -> Span(v, 1f - u)
        180 -> Span(1f - u, 1f - v)
        270 -> Span(1f - v, u)
        else -> Span(u, v)
    }
}
fun naturalAspect(w: Int, h: Int, rotation: Int) =
    if (rotation % 180 != 0) h.toFloat() / w else w.toFloat() / h

// Konservatif agar ID makro atau depth tidak dianggap ultra wide.
fun widerThanMain(main: Float, candidate: Float) = main > 0f && candidate > 0f && candidate < main * .82f
fun jpegRotation(sensor: Int, device: Int, front: Boolean) =
    (sensor + (if (front) -device else device) + 360) % 360
fun snapOrientation(angle: Int, old: Int): Int {
    if (angle !in 0..359 || abs((angle - old + 540) % 360 - 180) < 55) return old
    return ((angle + 45) / 90 * 90) % 360
}
fun quantizeEV(ev: Float, step: Float, min: Int, max: Int): Int =
    if (step > 0f) (ev / step).roundToInt().coerceIn(min, max) else 0
