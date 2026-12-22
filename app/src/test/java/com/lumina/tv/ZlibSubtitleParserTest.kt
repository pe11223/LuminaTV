package com.lumina.tv

import com.lumina.tv.player.ZlibUnwrappingSubtitleParserFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater

class ZlibSubtitleParserTest {

    private fun zlibCompress(text: String): ByteArray {
        val input = text.toByteArray(Charsets.UTF_8)
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
        deflater.setInput(input)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(256)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            out.write(buf, 0, n)
        }
        deflater.end()
        return out.toByteArray()
    }

    @Test
    fun decompressesRawZlibChineseText() {
        val expected = "他有拜托我照顾你"
        val compressed = zlibCompress(expected)
        val result = ZlibUnwrappingSubtitleParserFactory.unwrapIfZlib(compressed, 0, compressed.size)
        assertNotNull(result)
        assertEquals(expected, String(result!!, Charsets.UTF_8))
    }

    @Test
    fun decompressesMatroskaPrefixedSrtPayload() {
        val prefix = "1\n00:00:00,000 --> 00:00:00,000\n"
        val dialogue = "阿丽安 你没事吧..."
        val payload = prefix.toByteArray(Charsets.UTF_8) + zlibCompress(dialogue)
        val result = ZlibUnwrappingSubtitleParserFactory.unwrapIfZlib(payload, 0, payload.size)
        assertNotNull(result)
        assertEquals(prefix + dialogue, String(result!!, Charsets.UTF_8))
    }

    @Test
    fun decompressesMatroskaPrefixedAssPayload() {
        val prefix = "Dialogue: 0:00:00:00,0:00:00:00,"
        val dialogue = "0,Default,,0,0,0,,测试中文字幕"
        val payload = prefix.toByteArray(Charsets.UTF_8) + zlibCompress(dialogue)
        val result = ZlibUnwrappingSubtitleParserFactory.unwrapIfZlib(payload, 0, payload.size)
        assertNotNull(result)
        assertEquals(prefix + dialogue, String(result!!, Charsets.UTF_8))
    }

    @Test
    fun passesThroughPlainUncompressedSrt() {
        val plain = "1\n00:00:01,000 --> 00:00:03,000\n你好世界\n".toByteArray(Charsets.UTF_8)
        assertNull(ZlibUnwrappingSubtitleParserFactory.unwrapIfZlib(plain, 0, plain.size))
    }

    @Test
    fun recoversZlibStoredBlockContainingNullByteAfterMatroskaTruncation() {
        val prefix = "1\n00:00:00,000 --> 00:00:02,461\n"
        val dialogue = "还真是辛苦"
        val raw = dialogue.toByteArray(Charsets.UTF_8)
        // Use NO_COMPRESSION (stored deflate block: 78 01 01 <len_lo> 00 ...) which embeds 0x00 at byte 4!
        val deflater = Deflater(Deflater.NO_COMPRESSION)
        deflater.setInput(raw)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(128)
        while (!deflater.finished()) out.write(buf, 0, deflater.deflate(buf))
        deflater.end()

        val fullBuffer = prefix.toByteArray(Charsets.UTF_8) + out.toByteArray() + byteArrayOf(0x55, 0x66, 0x77)
        // Simulate MatroskaExtractor chopping visibleLength at the first 0x00 byte
        val firstZero = fullBuffer.indexOf(0.toByte())
        val recovered = com.lumina.tv.player.ZlibAwareExtractorsFactory
            .inflateMatroskaBackingBuffer(fullBuffer, firstZero)
        assertNotNull(recovered)
        assertEquals(prefix + dialogue, String(recovered!!, Charsets.UTF_8))
    }
}
