package com.lumina.tv.player

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.Consumer
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import java.io.ByteArrayOutputStream
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/**
 * Wraps Media3's [DefaultSubtitleParserFactory] to transparently decompress Matroska
 * `ContentCompAlgo=0` (zlib) subtitle payloads (`S_TEXT/UTF8` / `S_TEXT/ASS`), which
 * standard ExoPlayer renders as mojibake (`x$` / `x<?>`).
 */
@OptIn(UnstableApi::class)
class ZlibUnwrappingSubtitleParserFactory(
    private val delegate: SubtitleParser.Factory = DefaultSubtitleParserFactory()
) : SubtitleParser.Factory {

    override fun supportsFormat(format: Format): Boolean = delegate.supportsFormat(format)

    override fun getCueReplacementBehavior(format: Format): Int =
        delegate.getCueReplacementBehavior(format)

    override fun create(format: Format): SubtitleParser =
        ZlibUnwrappingSubtitleParser(delegate.create(format))

    companion object {
        private const val MAX_INFLATED_BYTES = 256 * 1024

        fun isZlibHeader(data: ByteArray, pos: Int, end: Int): Boolean {
            if (pos + 2 > end) return false
            val cmf = data[pos].toInt() and 0xFF
            val flg = data[pos + 1].toInt() and 0xFF
            // CMF 0x78 = Deflate with 32K window; FDICT bit (0x20) unset; FCHECK divisible by 31
            return cmf == 0x78 && (flg and 0x20) == 0 && ((cmf shl 8) + flg) % 31 == 0
        }

        private fun inflateBytes(data: ByteArray, pos: Int, length: Int): ByteArray? {
            if (length <= 2) return null
            val inflater = Inflater()
            return try {
                inflater.setInput(data, pos, length)
                val out = ByteArrayOutputStream(length * 2)
                val buf = ByteArray(1024)
                while (!inflater.finished() && out.size() < MAX_INFLATED_BYTES) {
                    val count = inflater.inflate(buf)
                    if (count == 0) {
                        if (inflater.needsInput() || inflater.needsDictionary()) break
                    } else {
                        out.write(buf, 0, count)
                    }
                }
                val result = out.toByteArray()
                if (result.isEmpty()) null else result
            } catch (_: DataFormatException) {
                null
            } finally {
                inflater.end()
            }
        }

        /**
         * Returns decompressed bytes (keeping any MatroskaExtractor-prepended SRT/ASS header)
         * if a valid zlib stream is detected; returns `null` if the payload is not zlib-compressed.
         */
        fun unwrapIfZlib(data: ByteArray, offset: Int, length: Int): ByteArray? {
            if (length <= 2 || offset < 0 || offset + length > data.size) return null
            val end = offset + length

            // Case A: Raw zlib bytes right at offset
            if (isZlibHeader(data, offset, end)) {
                return inflateBytes(data, offset, length)
            }

            // Case B: MatroskaExtractor prepended an SRT or ASS header before zlib payload
            val prefixLimit = minOf(end, offset + 64)
            val prefixPayloadOffset = findMatroskaPrefixEnd(data, offset, prefixLimit)
            if (prefixPayloadOffset != -1 && prefixPayloadOffset < end &&
                isZlibHeader(data, prefixPayloadOffset, end)
            ) {
                val inflated = inflateBytes(data, prefixPayloadOffset, end - prefixPayloadOffset)
                    ?: return null
                val prefixLen = prefixPayloadOffset - offset
                val combined = ByteArray(prefixLen + inflated.size)
                System.arraycopy(data, offset, combined, 0, prefixLen)
                System.arraycopy(inflated, 0, combined, prefixLen, inflated.size)
                return combined
            }

            return null
        }

        private fun findMatroskaPrefixEnd(data: ByteArray, start: Int, limit: Int): Int {
            // Check for SRT header: "... --> ...\n<payload>"
            for (i in start until limit - 2) {
                if (data[i] == '-'.code.toByte() &&
                    data[i + 1] == '-'.code.toByte() &&
                    data[i + 2] == '>'.code.toByte()
                ) {
                    for (j in i + 3 until limit) {
                        if (data[j] == '\n'.code.toByte()) return j + 1
                    }
                    return -1
                }
            }
            // Check for ASS header: "Dialogue: <start>,<end>,<payload>"
            val assTag = "Dialogue:".toByteArray(Charsets.US_ASCII)
            if (limit - start >= assTag.size && startsWith(data, start, assTag)) {
                var commas = 0
                for (i in start + assTag.size until limit) {
                    if (data[i] == ','.code.toByte()) {
                        commas++
                        if (commas == 2) return i + 1
                    }
                }
            }
            return -1
        }

        private fun startsWith(data: ByteArray, offset: Int, prefix: ByteArray): Boolean {
            if (offset + prefix.size > data.size) return false
            for (i in prefix.indices) {
                if (data[offset + i] != prefix[i]) return false
            }
            return true
        }
    }
}

@OptIn(UnstableApi::class)
private class ZlibUnwrappingSubtitleParser(
    private val delegate: SubtitleParser
) : SubtitleParser {

    override fun parse(
        data: ByteArray,
        offset: Int,
        length: Int,
        outputOptions: SubtitleParser.OutputOptions,
        output: Consumer<CuesWithTiming>
    ) {
        val unwrapped = ZlibUnwrappingSubtitleParserFactory.unwrapIfZlib(data, offset, length)
        if (unwrapped != null) {
            delegate.parse(unwrapped, 0, unwrapped.size, outputOptions, output)
        } else {
            delegate.parse(data, offset, length, outputOptions, output)
        }
    }

    override fun getCueReplacementBehavior(): Int = delegate.cueReplacementBehavior

    override fun reset() = delegate.reset()
}
