package com.lumina.tv.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.text.SubtitleTranscodingExtractorOutput
import io.github.peerless2012.ass.media.AssHandler
import io.github.peerless2012.ass.media.extractor.AssMatroskaExtractor
import io.github.peerless2012.ass.media.text.AssSubtitleExtractorOutput
import java.io.ByteArrayOutputStream
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/**
 * Wraps [MatroskaExtractor] so that `C.TRACK_TYPE_TEXT` samples containing Matroska
 * `ContentCompAlgo=0` (zlib) payloads are inflated directly from the full backing byte array
 * BEFORE `MatroskaExtractor`'s `0x00`-byte truncation breaks the zlib stream.
 */
@OptIn(UnstableApi::class)
class ZlibAwareExtractorsFactory(
    private val subtitleParserFactory: SubtitleParser.Factory,
    private val assHandler: AssHandler? = null
) : ExtractorsFactory {

    private val defaultFactory = DefaultExtractorsFactory()
        .setSubtitleParserFactory(subtitleParserFactory)

    override fun createExtractors(): Array<Extractor> =
        defaultFactory.createExtractors().map { wrapIfMatroska(it) }.toTypedArray()

    override fun createExtractors(
        uri: android.net.Uri,
        responseHeaders: Map<String, List<String>>
    ): Array<Extractor> =
        defaultFactory.createExtractors(uri, responseHeaders).map { wrapIfMatroska(it) }.toTypedArray()

    private fun wrapIfMatroska(extractor: Extractor): Extractor =
        if (extractor is MatroskaExtractor) {
            val rawMatroska = if (assHandler != null) {
                AssMatroskaExtractor(
                    SubtitleParser.Factory.UNSUPPORTED,
                    assHandler,
                    MatroskaExtractor.FLAG_EMIT_RAW_SUBTITLE_DATA
                )
            } else {
                MatroskaExtractor(
                    SubtitleParser.Factory.UNSUPPORTED,
                    MatroskaExtractor.FLAG_EMIT_RAW_SUBTITLE_DATA
                )
            }
            ZlibMatroskaExtractor(rawMatroska, subtitleParserFactory, assHandler)
        } else {
            extractor
        }

    companion object {
        private const val MAX_INFLATED_BYTES = 256 * 1024

        /**
         * Attempts to inflate a zlib-compressed subtitle payload starting immediately after
         * MatroskaExtractor's prepended SRT/ASS header, reading from the FULL backing array
         * (`data.size`) because MatroskaExtractor truncates `limit` at the first `0x00` byte.
         */
        fun inflateMatroskaBackingBuffer(data: ByteArray, visibleLength: Int): ByteArray? {
            if (visibleLength <= 2 || data.isEmpty()) return null
            val headerLimit = minOf(visibleLength, 64)
            val payloadStart = findMatroskaPrefixEnd(data, 0, headerLimit)
            if (payloadStart == -1 || payloadStart + 2 > data.size) return null
            if (!ZlibUnwrappingSubtitleParserFactory.isZlibHeader(data, payloadStart, data.size)) {
                return null
            }
            val inflater = Inflater()
            return try {
                inflater.setInput(data, payloadStart, data.size - payloadStart)
                val out = ByteArrayOutputStream(128)
                val buf = ByteArray(1024)
                while (!inflater.finished() && out.size() < MAX_INFLATED_BYTES) {
                    val count = inflater.inflate(buf)
                    if (count == 0) {
                        if (inflater.needsInput() || inflater.needsDictionary()) break
                    } else {
                        out.write(buf, 0, count)
                    }
                }
                if (!inflater.finished()) return null
                val inflated = out.toByteArray()
                val combined = ByteArray(payloadStart + inflated.size)
                System.arraycopy(data, 0, combined, 0, payloadStart)
                System.arraycopy(inflated, 0, combined, payloadStart, inflated.size)
                combined
            } catch (_: DataFormatException) {
                null
            } finally {
                inflater.end()
            }
        }

        private fun findMatroskaPrefixEnd(data: ByteArray, start: Int, limit: Int): Int {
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
private class ZlibMatroskaExtractor(
    private val delegate: MatroskaExtractor,
    private val subtitleParserFactory: SubtitleParser.Factory,
    private val assHandler: AssHandler?
) : Extractor {
    override fun sniff(input: ExtractorInput): Boolean = delegate.sniff(input)

    override fun init(output: ExtractorOutput) {
        // Place ZlibExtractorOutput BETWEEN raw MatroskaExtractor and SubtitleTranscodingExtractorOutput
        // so zlib-compressed SRT payloads inflate cleanly, while AssSubtitleExtractorOutput feeds
        // native ASS/SSA dialogues + embedded MKV fonts directly to libass.
        val transcodingOutput = SubtitleTranscodingExtractorOutput(output, subtitleParserFactory)
        val zlibOutput: ExtractorOutput = ZlibExtractorOutput(transcodingOutput)
        val finalOutput = if (assHandler != null && delegate is AssMatroskaExtractor) {
            AssSubtitleExtractorOutput(zlibOutput, assHandler, delegate)
        } else {
            zlibOutput
        }
        delegate.init(finalOutput)
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int =
        delegate.read(input, seekPosition)

    override fun seek(position: Long, timeUs: Long) = delegate.seek(position, timeUs)

    override fun release() = delegate.release()
}

@OptIn(UnstableApi::class)
private class ZlibExtractorOutput(
    private val delegate: ExtractorOutput
) : ExtractorOutput {
    override fun track(id: Int, type: Int): TrackOutput {
        val raw = delegate.track(id, type)
        return if (type == C.TRACK_TYPE_TEXT) ZlibTextTrackOutput(raw) else raw
    }

    override fun endTracks() = delegate.endTracks()

    override fun seekMap(seekMap: SeekMap) = delegate.seekMap(seekMap)
}

@OptIn(UnstableApi::class)
private class ZlibTextTrackOutput(
    private val delegate: TrackOutput
) : TrackOutput {
    private var lastSampleSizeDelta = 0

    override fun format(format: Format) = delegate.format(format)

    override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
        return delegate.sampleData(input, length, allowEndOfInput, sampleDataPart)
    }

    override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
        val inflated = if (data.position == 0) {
            ZlibAwareExtractorsFactory.inflateMatroskaBackingBuffer(data.data, length)
        } else null
        if (inflated != null) {
            lastSampleSizeDelta = inflated.size - length
            data.skipBytes(length)
            delegate.sampleData(ParsableByteArray(inflated), inflated.size, sampleDataPart)
        } else {
            lastSampleSizeDelta = 0
            delegate.sampleData(data, length, sampleDataPart)
        }
    }

    override fun sampleMetadata(
        timeUs: Long,
        flags: Int,
        size: Int,
        offset: Int,
        cryptoData: TrackOutput.CryptoData?
    ) {
        val adjustedSize = (size + lastSampleSizeDelta).coerceAtLeast(0)
        lastSampleSizeDelta = 0
        delegate.sampleMetadata(timeUs, flags, adjustedSize, offset, cryptoData)
    }
}
