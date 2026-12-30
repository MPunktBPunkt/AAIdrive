package me.hufman.androidautoidrive.lab

import org.junit.Assert.assertEquals
import org.junit.Test

class ResearchCaptureBinaryClassifierTest {
    @Test
    fun classifiesJpegMagic() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        assertEquals(ResearchCaptureBinaryKind.JPEG, ResearchCaptureBinaryClassifier.classify(jpeg))
    }

    @Test
    fun classifiesPngMagic() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        assertEquals(ResearchCaptureBinaryKind.PNG, ResearchCaptureBinaryClassifier.classify(png))
    }

    @Test
    fun classifiesEmpty() {
        assertEquals(ResearchCaptureBinaryKind.EMPTY, ResearchCaptureBinaryClassifier.classify(ByteArray(0)))
    }

    @Test
    fun classifiesShortText() {
        val text = "Artist".toByteArray(Charsets.UTF_8)
        assertEquals(ResearchCaptureBinaryKind.TEXT, ResearchCaptureBinaryClassifier.classify(text))
    }

    @Test
    fun valueKindImageDataWithoutMagic() {
        val blob = ByteArray(128) { 0x7 }
        assertEquals(
            ResearchCaptureBinaryKind.IMAGE_DATA,
            ResearchCaptureBinaryClassifier.classifyValueKind("resourceData", blob),
        )
    }
}