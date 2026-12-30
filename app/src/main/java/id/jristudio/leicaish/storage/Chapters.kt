package id.jristudio.leicaish.storage

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/** Nero chpl chapter index. Keep mdat offsets immutable, including fast-start files. */
object Chapters {
    private fun box(type:String, data:ByteArray):ByteArray = ByteBuffer.allocate(data.size+8)
        .putInt(data.size+8).put(type.toByteArray(Charsets.US_ASCII)).put(data).array()

    fun add(file:File, times:List<Long>):Boolean {
        if(times.isEmpty()) return false
        val points=(listOf(0L)+times.filter { it>0 }).distinct().sorted().take(255)
        val payload=ByteArrayOutputStream()
        DataOutputStream(payload).use { s ->
            s.writeInt(1 shl 24)
            s.writeInt(0)
            s.writeByte(points.size)
            points.forEachIndexed { i,t ->
                val name=if (i==0) "Mulai" else "Tanda $i"
                s.writeLong(t*10000)
                s.writeByte(name.length)
                s.writeBytes(name)
            }
        }
        val ch=box("chpl",payload.toByteArray())
        RandomAccessFile(file,"rw").use { f ->
            val length=f.length()
            var pos=0L
            var start=-1L
            var extent=0
            while(pos+8<=length) {
                f.seek(pos)
                var n=f.readInt().toLong() and 0xffffffffL
                val type=f.readInt()
                val large=n==1L
                if(large) n=f.readLong()
                if(n<8 || n>length-pos || type==0x6d6f6f66) return false
                if(type==0x6d6f6f76) {
                    if (large || start>=0 || n>16*1024*1024) return false
                    start=pos
                    extent=n.toInt()
                }
                pos+=n
            }
            if(start<0 || pos!=length) return false
            f.seek(start)
            val original=ByteArray(extent)
            f.readFully(original)
            val read=ByteBuffer.wrap(original)
            var at=8
            var user=-1
            while(at+8<=extent) {
                val n=read.getInt(at)
                if(n<8 || n>extent-at) return false
                if(read.getInt(at+4)==0x75646174) user=at
                at+=n
            }
            if(at!=extent) return false
            val appendix=if(user<0) box("udta",ch) else ch
            val split=if(user<0) extent else user+read.getInt(user)
            val updated=ByteBuffer.allocate(extent+appendix.size)
            updated.put(original,0,split).put(appendix).put(original,split,extent-split)
            updated.putInt(0,updated.capacity())
            if(user>=0) updated.putInt(user,read.getInt(user)+appendix.size)
            try {
                f.seek(length)
                f.write(updated.array())
                f.seek(start+4)
                f.writeBytes("free")
            } catch(e:Exception) {
                f.seek(start+4)
                f.writeBytes("moov")
                f.setLength(length)
                throw e
            }
        }
        return true
    }
}
