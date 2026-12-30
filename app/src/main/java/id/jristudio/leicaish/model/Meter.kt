package id.jristudio.leicaish.model

/** A small luminance map, stored in OpenGL row order. This is a composition heuristic. */
data class Meter(val bins: List<Int> = emptyList(), val spot: Span? = null) {
    companion object {
        fun analyse(rgba: java.nio.ByteBuffer, w: Int, h: Int): Meter {
            val bins = IntArray(48)
            val y = IntArray(w*h) { i ->
                fun at(n: Int) = rgba.get(i*4+n).toInt() and 255
                val l = (54*at(0)+183*at(1)+19*at(2)) shr 8
                bins[l*48/256]++
                l
            }
            val weights = IntArray(9)
            for (j in 1 until h-1) for (i in 1 until w-1) {
                val p = j*w+i
                val energy = kotlin.math.abs(y[p+1]-y[p-1])+kotlin.math.abs(y[p+w]-y[p-w])
                weights[(j*3/h)*3+i*3/w] += energy
            }
            val best = weights.indices.maxBy { weights[it] }
            val focus = if (weights[best] > weights.average()*1.23 && weights[best] > w*h/2)
                Span((best%3+.5f)/3f,1f-(best/3+.5f)/3f) else null
            return Meter(bins.toList(),focus)
        }
    }
}
