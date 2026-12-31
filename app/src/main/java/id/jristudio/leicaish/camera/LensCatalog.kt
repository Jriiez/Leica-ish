package id.jristudio.leicaish.camera

import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics as C
import android.hardware.camera2.CameraManager
import android.util.Log
import android.util.Size
import id.jristudio.leicaish.model.*
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

internal val Size.area: Long get() = width.toLong()*height
private fun C.supports(capability: Int) = get(C.REQUEST_AVAILABLE_CAPABILITIES)?.contains(capability) == true
internal fun Float.fmt() = String.format(Locale.US,"%.2f",this)
internal data class Streams(val geometry: Geometry,val format: Int)

/** Untuk output fisik, buka ID logis yang menaunginya. */
internal class Path(val id: String, val physical: String?, val owner: C, val lens: C) {
    val formats by lazy { CameraFormats(this) }
    val external = lens[C.LENS_FACING] == C.LENS_FACING_EXTERNAL
    val front = lens[C.LENS_FACING] == C.LENS_FACING_FRONT
    val rotation = checkNotNull(lens[C.SENSOR_ORIENTATION])
    val map = checkNotNull(lens[C.SCALER_STREAM_CONFIGURATION_MAP])
    val previews = (map.getOutputSizes(SurfaceTexture::class.java).orEmpty().toList() +
        runCatching { map.getOutputSizes(ImageFormat.PRIVATE).orEmpty().toList() }.getOrDefault(emptyList())).distinct()
    val jpegs = map.getOutputSizes(ImageFormat.JPEG).orEmpty().toList()
    val yuv = map.getOutputSizes(ImageFormat.YUV_420_888).orEmpty().toList()
    val keys = owner.availableCaptureRequestKeys.toSet()
    val range = owner[C.CONTROL_ZOOM_RATIO_RANGE]?.takeIf {
        android.hardware.camera2.CaptureRequest.CONTROL_ZOOM_RATIO in keys && it.lower>0 && it.lower<=1 && it.upper>=1
    }
    val max = (range?.upper ?: owner[C.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM] ?: 1f).coerceIn(1f,100f)
    val fullArea = lens[C.SENSOR_INFO_PIXEL_ARRAY_SIZE]?.area ?: 0L
    val focal = lens[C.LENS_INFO_AVAILABLE_FOCAL_LENGTHS]?.firstOrNull { it.isFinite() && it > 0f } ?: 0f
    val equiv = lens[C.SENSOR_INFO_PHYSICAL_SIZE]?.let {
        43.27f*focal/hypot(it.width,it.height).coerceAtLeast(.01f)
    } ?: 0f
    val logical = owner.supports(C.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA)
    val raw = if (physical == null && owner.supports(C.REQUEST_AVAILABLE_CAPABILITIES_RAW))
        map.getOutputSizes(ImageFormat.RAW_SENSOR)?.filter { it.area <= 16_100_000L }?.maxByOrNull { it.area }
        else null
    val flash = lens[C.FLASH_INFO_AVAILABLE] == true && owner[C.FLASH_INFO_AVAILABLE] == true
    val name = if (physical != null) "$id → $physical" else id
    val optic = Optic(name,focal,equiv)

    fun outputs(safe: Boolean, forceYuv: Boolean, high: Boolean = false, ultra: Boolean = false): Streams {
        fun pick(sizes: List<Size>, cap: Long, target: Float): Size {
            val small = sizes.filter { it.area <= cap }
            if (small.isEmpty()) return sizes.minBy { it.area }
            val close = small.filter { abs(it.width.toFloat()/it.height-target) < .008f }
            val largest = small.maxBy { it.area }
            // Never sacrifice most of the native detail for a perfect aspect match.
            return close.maxByOrNull { it.area }?.takeIf { it.area >= largest.area*.70 } ?: largest
        }
        val useYuv = jpegs.isEmpty() || forceYuv
        val still = if (high) checkNotNull(formats.high) else pick(if (useYuv) yuv else jpegs,if (safe || useYuv) 8_500_000 else 13_200_000,4f/3f)
        val p = pick(previews,if (safe) 1_350_000 else if (ultra) 3_200_000 else 2_100_000,still.width.toFloat()/still.height)
        val active = lens[C.SENSOR_INFO_ACTIVE_ARRAY_SIZE]?.let { Pixels(it.width(),it.height()) }
            ?: Pixels(still.width,still.height)
        return Streams(Geometry(rotation,front,Pixels(p.width,p.height),Pixels(still.width,still.height),active),
            if (useYuv) ImageFormat.YUV_420_888 else ImageFormat.JPEG)
    }
}
internal data class Route(val type: RouteType, val path: Path)

internal class LensCatalog(private val service: CameraManager, val numeric: Boolean, cache: android.content.SharedPreferences) {
    private val lines = mutableListOf<String>()
    private val ids = service.cameraIdList.toList()
    private val parents = mutableSetOf<String>()
    private val metadata = mutableMapOf<String,C>()
    private fun read(id:String)=metadata.getOrPut(id) { service.getCameraCharacteristics(id) }

    private fun build(id: String, physical: String? = null, origin: String): Path? {
        val label = if (physical != null) "$id → $physical" else id
        return runCatching {
            val m = read(id)
            val c = if (physical == null) m else read(physical)
            val face = when(c[C.LENS_FACING]) { C.LENS_FACING_BACK -> "belakang"; C.LENS_FACING_FRONT -> "depan"; C.LENS_FACING_EXTERNAL -> "eksternal"; else -> "lain" }
            val mm = c[C.LENS_INFO_AVAILABLE_FOCAL_LENGTHS]?.joinToString("/") { it.fmt() } ?: "?"
            val range = c[C.CONTROL_ZOOM_RATIO_RANGE]?.let { "${it.lower.fmt()}–${it.upper.fmt()}×" } ?: "tidak dilaporkan"
            lines += "ID $label · $origin · $face\n$mm mm   /   ${c[C.SENSOR_ORIENTATION] ?: "?"}°   /   $range"
            val p = Path(id,physical,m,c)
            if (face == "lain" || p.previews.isEmpty() || (p.jpegs.isEmpty() && p.yuv.isEmpty())) {
                lines += "ID $label · stream kamera tidak sesuai"
                null
            } else p
        }.onFailure {
            lines += "ID $label · $origin · tidak tersedia (${it.javaClass.simpleName})"
            Log.w("GlassCamera","Gagal membaca ID $label",it)
        }.getOrNull()
    }
    private val public = ids.mapNotNull { build(it,origin="publik") }
    private val rear = public.filterNot { it.front || it.external }.ifEmpty { public.filter { it.external } }
    val wide = rear.maxWithOrNull(compareBy<Path> { (it.range?.lower ?: 1f) < 1f }
        .thenBy { it.logical }
        .thenBy { it.equiv in 19f..39f }
        .thenBy { it.fullArea })
    val selfie = public.filter { it.front }.maxByOrNull { it.fullArea }
    private val members = rear.filter { it.logical }.flatMap { main ->
        val list = runCatching { main.owner.physicalCameraIds.sorted() }.getOrDefault(emptyList())
        parents.addAll(list)
        list.mapNotNull { build(main.id,it,"fisik") }.filterNot { it.front }
    }
    // Probe terbatas pada API CameraManager normal. ID fisik privat sudah
    // diidentifikasi lewat pemiliknya dan tidak boleh dibuka sebagai perangkat publik.
    private fun standardWideAvailable():Boolean {
        val main=wide ?: return false
        val optics=members.filter { it.id==main.id }.map { Candidate(RouteType.PHYSICAL,it.optic) } +
            rear.filter { it!=main }.map { Candidate(RouteType.DIRECT,it.optic) }
        return UltraPolicy.rank(main.optic,main.range?.lower,optics).isNotEmpty()
    }
    private val extras: List<Path> = if (!numeric || wide==null || standardWideAvailable()) {
        if(numeric) lines += "Jalur Camera2 standar · probe ID tambahan dilewati"
        emptyList()
    } else run {
        // Cache only independent auxiliary IDs. Always rediscover publicly enumerated
        // cameras and physical children, and never persist CameraCharacteristics.
        val pool = UltraPolicy.probes.filterNot { it in ids || it in parents }
        val signature = "7|${android.os.Build.FINGERPRINT}|${ids.sorted()}|${parents.sorted()}|$pool"
        val now=System.currentTimeMillis()
        val old=cache.getStringSet("found",null)?.intersect(pool.toSet())
        val hit=old!=null && signature==cache.getString("device",null) &&
            ProbePolicy.fresh(now-cache.getLong("stamp",0),old.isNotEmpty())
        fun find(ids:Collection<String>)=ids.mapNotNull { build(it,origin="probe") }
            .filterNot { it.front || it.external }
        val known=if(hit) find(old.orEmpty()) else emptyList()
        val refresh=!hit || known.size!=old?.size
        val found=if(refresh) known + find(pool - old.orEmpty().takeIf { hit }.orEmpty()) else known
        if (refresh) cache.edit().putString("device",signature).putLong("stamp",now)
            .putStringSet("found",found.map { it.id }.toSet()).apply()
        lines += "Probe otomatis · ${if(refresh) "pemindaian" else "cache"} · ID ${found.joinToString { it.id }.ifEmpty { "—" }}"
        found
    }

    private val group = members.filter { it.id == wide?.id }
    private val base = group.minByOrNull {
        val main = checkNotNull(wide)
        abs(it.fullArea-main.fullArea).toDouble()/main.fullArea.coerceAtLeast(1L) +
            abs(it.equiv-main.equiv)/main.equiv.coerceAtLeast(1f)
    }?.takeIf { group.size>=2 && it.equiv>0f && it.fullArea >= (wide?.fullArea ?: 0L)*.65 }
    private val baseMm = (base ?: wide)?.equiv?.takeIf { it in 10f..65f }
    private val teles = (group + rear.filter { it!=wide }).mapNotNull { p ->
        val ratio = p.equiv / (baseMm ?: return@mapNotNull null)
        if (p.fullArea<3_000_000L || ratio !in 1.5f..20f) null else Optics.physicalStop(ratio) to p
    }.sortedBy { it.first }.distinctBy { it.first }
    // Prefer seamless logical routing. A standalone tele is only opened outside a clip.
    val standalone = teles.filter { (z,p) -> p.physical==null && !p.logical &&
        (wide?.logical!=true || z>(wide?.max ?: 1f)) }
    fun scale(p: Path): Float = when {
        p.front || p==wide -> 1f
        else -> standalone.find { it.second==p }?.first ?: ultraStop
    }
    val routes = buildList<Route> {
        val main = wide ?: return@buildList
        val reference = Optic(main.name,base?.focal ?: main.focal,baseMm ?: main.equiv)
        val paths = group + rear.filter { it != main } + extras
        val candidates = paths.map { p ->
            Candidate(when {
                p.physical != null -> RouteType.PHYSICAL
                p in extras -> RouteType.PROBE
                else -> RouteType.DIRECT
            },p.optic)
        }
        val ordered = UltraPolicy.rank(reference,main.range?.lower,candidates)
        for (c in ordered) {
            val selected = if (c.type == RouteType.RATIO) main else paths.first { it.name == c.optic.id }
            add(Route(c.type,selected))
        }
    }
    val ultraStop: Float = wide?.range?.lower?.takeIf { it<1f }
        ?: routes.firstOrNull()?.path?.equiv?.takeIf { it>0f && baseMm!=null }?.let {
            ((it/checkNotNull(baseMm)*10).roundToInt()/10f).coerceIn(.1f,.9f)
        } ?: if(routes.isEmpty()) 1f else .6f
    val ultraMember=routes.firstOrNull { it.type==RouteType.PHYSICAL }?.path
    val maxZoom = maxOf(wide?.max ?: 1f, standalone.maxOfOrNull { it.first*it.second.max } ?: 1f)
    fun optics(p: Path, disabled: Set<VideoSpec>): Features {
        val mm = (if (p.front) p.equiv else baseMm)?.takeIf { it in 10f..65f } ?: 26f
        val low = if (p.front) p.range?.lower?.takeIf { it<1 } ?: 1f else ultraStop
        val ultraMm = if (p.front) mm*low else routes.firstOrNull {
            it.type!=RouteType.RATIO && it.path.equiv in 6f..(mm*.93f)
        }?.path?.equiv ?: mm*low
        val within=Optics.duringClip(p==wide || p.front,p.range?.lower,scale(p),p.max)
        return p.formats.features.let { caps ->
            caps.copy(wideMm=mm,ultraMm=ultraMm,ultraStop=low,recordBounds=within,
                tele=if (p.front) emptyList() else teles.map { it.first }.filter { it<=maxZoom },
                videos=caps.videos.filterNot { it in disabled })
        }
    }
    val debug = "ID publik ${public.size} · anggota fisik ${members.size}\n\n" + lines.joinToString("\n\n") + "\n\nUrutan ultra lebar\n" +
        routes.joinToString("\n") { "${it.type.title} · ${it.path.name}" }.ifEmpty { "Tidak ada kandidat yang memenuhi syarat." }
    init {
        require(wide != null || selfie != null) { "Tidak ada kamera yang bisa dibuka" }
        Log.i("GlassCamera","Camera2 · wide=${wide?.name}\n$debug")
    }
}

