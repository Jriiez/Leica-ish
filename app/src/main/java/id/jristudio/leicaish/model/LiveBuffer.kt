package id.jristudio.leicaish.model
internal data class Sample(val us:Long,val bytes:ByteArray,val sync:Boolean)
internal data class LiveCut(val samples:List<Sample>,val shutterUs:Long,val durationUs:Long)
internal class LiveBuffer(private val capacity:Int=8*1024*1024) {
    private val samples=ArrayDeque<Sample>()
    private var bytes=0
    private var trigger:Long?=null
    private var settings=LiveOptions()
    val capturing get()=trigger!=null
    fun clear(){ samples.clear(); bytes=0; trigger=null }
    fun trigger(at:Long, options:LiveOptions) {
        check(!capturing)
        settings=options
        trigger=at
    }
    fun push(sample:Sample):LiveCut? {
        if(sample.us <= (samples.lastOrNull()?.us ?: Long.MIN_VALUE)) return null
        samples.addLast(sample)
        bytes+=sample.bytes.size
        val shutter=trigger
        val earliest=if(shutter==null) sample.us-2_300_000L else shutter-settings.beforeUs
        while(samples.isNotEmpty() && (samples.first().us<earliest || bytes>capacity || !samples.first().sync))
            bytes-=samples.removeFirst().bytes.size
        if(shutter==null || samples.isEmpty()) return null
        val first=samples.first().us
        if(sample.us-first<settings.durationUs) return null
        trigger=null
        return LiveCut(samples.dropLast(1),(shutter-first).coerceAtLeast(0),settings.durationUs)
    }
}
class LiveTiming { @Volatile var shutterUs:Long=-1 }
