package id.jristudio.leicaish.model

enum class CameraUi(val title:String) { IOS26("iOS 26"), IOS27("iOS 27") }
enum class MarkGroup(val title:String) {
    LEICA("Leica"), REGULAR("Reguler"), TIME("Tanggal & Lokasi"), FILM("Klasik & Film"), GLASS("Liquid Glass")
}
enum class Template(val title:String, val group:MarkGroup) {
    BAR("Leica Bar",MarkGroup.LEICA), CHIPS("Leica Chips",MarkGroup.LEICA),
    MINIMAL("Leica Minimal",MarkGroup.LEICA), REG_LEFT("Reguler Kiri",MarkGroup.REGULAR),
    REG_CENTER("Reguler Tengah",MarkGroup.REGULAR), TIME("Jam & Lokasi",MarkGroup.TIME),
    BLUE("Check-In Biru",MarkGroup.TIME), WARM("Check-In Hangat",MarkGroup.TIME),
    FILM35("Film 35mm",MarkGroup.FILM), CINEMA("Film Cinema",MarkGroup.FILM),
    RED("Film Merah",MarkGroup.FILM), POLAROID("Polaroid",MarkGroup.FILM),
    CLASSIC("Classic Bar",MarkGroup.FILM), GLASS("Liquid Glass",MarkGroup.GLASS)
}
data class MarkStyle(val template:Template=Template.REG_LEFT, val height:Float=1f,
                     val width:Float=.91f, val round:Float=1f)
enum class LiveStab(val title:String) { OFF("Mati"), STANDARD("Standar"), SUPER("Super") }
data class LiveOptions(val tenths:Int=30, val stabilization:LiveStab=LiveStab.STANDARD) {
    val durationUs get()=tenths.coerceIn(15,30)*100_000L
    val beforeUs get()=((tenths.coerceIn(15,30)*2+1)/3)*100_000L
    fun modes(available:List<Stabilizer>)=buildList {
        add(LiveStab.OFF)
        if (available.any { it!=Stabilizer.OFF }) add(LiveStab.STANDARD)
        if (Stabilizer.EIS in available && Stabilizer.OIS in available) add(LiveStab.SUPER)
    }
    fun effective(available:List<Stabilizer>) = modes(available).let {
        if(stabilization in it) stabilization else it.last()
    }
    fun hardware(available:List<Stabilizer>)=when(effective(available)) {
        LiveStab.OFF -> Stabilizer.OFF
        LiveStab.STANDARD -> when {
            Stabilizer.OIS in available -> Stabilizer.OIS
            Stabilizer.EIS in available -> Stabilizer.EIS
            else -> Stabilizer.SUPER
        }
        LiveStab.SUPER -> Stabilizer.EIS
    }
}
fun Features.stops(low:Float,high:Float) =
    (Optics.keys(ultraStop,tele)+listOfNotNull(low.takeIf {it<1f && ultraStop !in low..1f}))
        .filter {it in low..high && (it>=1f || low<1f)}.distinct().sorted().ifEmpty {listOf(low)}

/** ISO × time proxy with different activation and release thresholds. */
class DimBoost {
    var ev=0f
        private set
    private var since=-1L
    fun reset() { since=-1; ev=0f }
    fun update(now:Long, enabled:Boolean, iso:Int, exposureNs:Long):Boolean {
        if(!enabled) { val changed=ev!=0f;reset();return changed }
        if(iso<=0 || exposureNs<=0) { since=-1;return false }
        val load=iso*exposureNs.toDouble()
        val want=if(ev==0f) load>=6.0e9 else load<=2.4e9
        if(!want) { since=-1;return false }
        if(since<0) since=now
        if(now-since < (if(ev==0f) 400L else 650L)) return false
        ev=if(ev==0f) .36f else 0f
        since=-1
        return true
    }
}
