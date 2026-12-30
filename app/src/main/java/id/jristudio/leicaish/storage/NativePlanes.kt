package id.jristudio.leicaish.storage

import java.nio.ByteBuffer

internal object NativePlanes {
    val available by lazy { runCatching { System.loadLibrary("ishplanes") }.isSuccess }
    private external fun copy(src: ByteBuffer, base: Int, size: Int, dst: ByteArray, row: Int,
                              pixel: Int, w: Int, h: Int, offset: Int, step: Int): Boolean
    fun tryCopy(src: ByteBuffer, row: Int, pixel: Int, w: Int, h: Int, dst: ByteArray, offset: Int, step: Int) =
        src.isDirect && available && try {
            copy(src,src.position(),src.remaining(),dst,row,pixel,w,h,offset,step)
        } catch (_: UnsatisfiedLinkError) { false }
}
