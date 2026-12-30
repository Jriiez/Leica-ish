package id.jristudio.leicaish.model

import java.io.Reader
import kotlin.math.roundToInt

enum class LutKind(val label: String) {
    OFF("Mati"), CHROME("Chrome 35"), DUSK("Senja"), IMPORTED("LUT lokal")
}

/** The red index changes fastest, matching GL_TEXTURE_3D's x axis. */
class Cube(val size: Int, val rgb: ByteArray, val min: FloatArray, val max: FloatArray, val title: String) {
    companion object {
        const val LIMIT = 16 * 1024 * 1024
        fun parse(reader: Reader, name: String = "LUT lokal"): Cube {
            var size = 0
            var data = ByteArray(0)
            var at = 0
            var title = name.take(50)
            var low = FloatArray(3)
            var high = FloatArray(3) { 1f }
            val spaces = Regex("\\s+")
            fun triple(cols: List<String>): FloatArray {
                require(cols.size==3)
                return FloatArray(3) { cols[it].toFloat().also { v -> require(v.isFinite()) } }
            }
            var count = 0
            reader.buffered().forEachLine { raw ->
                count += raw.length + 1
                require(raw.length <= 2048 && count <= LIMIT)
                val line = raw.removePrefix("\uFEFF").substringBefore('#').trim()
                if (line.isNotEmpty()) {
                    val cols = line.split(spaces)
                    when (cols.first()) {
                        "TITLE" -> title = line.drop(5).trim().trim('"').take(50)
                        "LUT_3D_SIZE" -> {
                            require(size == 0 && cols.size == 2)
                            size = cols[1].toInt()
                            require(size in 2..65)
                            data = ByteArray(size*size*size*3)
                        }
                        "DOMAIN_MIN" -> low = triple(cols.drop(1))
                        "DOMAIN_MAX" -> high = triple(cols.drop(1))
                        else -> {
                            require(at+3 <= data.size)
                            for (v in triple(cols)) data[at++] = (v.coerceIn(0f,1f)*255f).roundToInt().toByte()
                        }
                    }
                }
            }
            require(size!=0 && at == data.size && (0..2).all { high[it]-low[it] >= .00001f })
            return Cube(size,data,low,high,title.ifBlank { name })
        }
    }
}
