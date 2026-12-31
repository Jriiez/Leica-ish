package id.jristudio.leicaish.storage

import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream

object MotionPhoto {
    fun write(jpeg: InputStream, movie: InputStream, length: Long, output: OutputStream, shutterUs: Long = -1) {
        require(length > 0 && jpeg.read() == 0xff && jpeg.read() == 0xd8)
        val xml = """
            <x:xmpmeta xmlns:x="adobe:ns:meta/">
              <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                <rdf:Description rdf:about=""
                  xmlns:Camera="http://ns.google.com/photos/1.0/camera/"
                  xmlns:Container="http://ns.google.com/photos/1.0/container/"
                  xmlns:Item="http://ns.google.com/photos/1.0/container/item/"
                  Camera:MotionPhoto="1" Camera:MotionPhotoVersion="1"
                  Camera:MotionPhotoPresentationTimestampUs="$shutterUs">
                  <Container:Directory><rdf:Seq>
                    <rdf:li rdf:parseType="Resource"><Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary"/></rdf:li>
                    <rdf:li rdf:parseType="Resource"><Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto" Item:Length="$length"/></rdf:li>
                  </rdf:Seq></Container:Directory>
                </rdf:Description>
              </rdf:RDF>
            </x:xmpmeta>
        """.trimIndent()
        val xmp = ("http://ns.adobe.com/xap/1.0/\u0000"+xml).encodeToByteArray()
        require(xmp.size < 65534)
        val out = DataOutputStream(output)
        out.writeShort(0xffd8)
        out.writeShort(0xffe1)
        out.writeShort(xmp.size+2)
        out.write(xmp)
        jpeg.copyTo(out)
        check(movie.copyTo(out) == length)
        out.flush()
    }
}
