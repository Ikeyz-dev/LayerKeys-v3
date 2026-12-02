package com.innocentdigitals.layerkeys

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Decodes wav/mp3/m4a/ogg/flac into interleaved 16-bit stereo PCM using Android's built-in codecs. */
object AudioDecoder {
    class Decoded(val samples: ShortArray, val frames: Int, val sampleRate: Int)

    private const val MAX_FRAMES = 44100L * 60 * 12  // about 12 minutes

    private class Sink(initialFrames: Int) {
        var data = ShortArray(initialFrames * 2)
        var frames = 0

        fun add(l: Short, r: Short) {
            if ((frames + 1) * 2 > data.size) {
                if (frames >= MAX_FRAMES) throw IllegalStateException("Audio file is too long (max about 12 minutes).")
                data = data.copyOf((data.size + data.size / 2 + 4096) / 2 * 2)
            }
            data[frames * 2] = l
            data[frames * 2 + 1] = r
            frames++
        }
    }

    private fun floatToShort(f: Float): Short {
        val v = (f * 32767f).toInt()
        return (if (v > 32767) 32767 else if (v < -32768) -32768 else v).toShort()
    }

    private fun append(sink: Sink, bb: ByteBuffer, channels: Int, encoding: Int) {
        bb.order(ByteOrder.nativeOrder())
        val ch = if (channels < 1) 1 else channels
        if (encoding == AudioFormat.ENCODING_PCM_FLOAT) {
            val fb = bb.asFloatBuffer()
            while (fb.remaining() >= ch) {
                val l = fb.get()
                val r = if (ch > 1) fb.get() else l
                for (k in 2 until ch) fb.get()
                sink.add(floatToShort(l), floatToShort(r))
            }
        } else {
            val sb = bb.asShortBuffer()
            while (sb.remaining() >= ch) {
                val l = sb.get()
                val r = if (ch > 1) sb.get() else l
                for (k in 2 until ch) sb.get()
                sink.add(l, r)
            }
        }
    }

    fun decode(file: File): Decoded {
        val extractor = MediaExtractor()
        extractor.setDataSource(file.absolutePath)
        try {
            var format: MediaFormat? = null
            var trackIndex = -1
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    format = f
                    trackIndex = i
                    break
                }
            }
            if (format == null) throw IllegalStateException("No audio track found in this file.")
            extractor.selectTrack(trackIndex)

            val mime = format.getString(MediaFormat.KEY_MIME)!!
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var encoding = AudioFormat.ENCODING_PCM_16BIT
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            val estFrames = ((durationUs / 1_000_000.0) * sampleRate * 1.05).toLong()
                .coerceIn(65536L, MAX_FRAMES).toInt()
            val sink = Sink(estFrames)

            if (mime == "audio/raw") {
                if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) encoding = format.getInteger(MediaFormat.KEY_PCM_ENCODING)
                val buf = ByteBuffer.allocateDirect(1 shl 16)
                while (true) {
                    buf.clear()
                    val n = extractor.readSampleData(buf, 0)
                    if (n < 0) break
                    buf.limit(n)
                    buf.position(0)
                    append(sink, buf, channels, encoding)
                    extractor.advance()
                }
            } else {
                val codec = MediaCodec.createDecoderByType(mime)
                try {
                    codec.configure(format, null, null, 0)
                    codec.start()
                    val info = MediaCodec.BufferInfo()
                    var inputDone = false
                    var outputDone = false
                    while (!outputDone) {
                        if (!inputDone) {
                            val inIdx = codec.dequeueInputBuffer(10_000)
                            if (inIdx >= 0) {
                                val inBuf = codec.getInputBuffer(inIdx)!!
                                val size = extractor.readSampleData(inBuf, 0)
                                if (size < 0) {
                                    codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    inputDone = true
                                } else {
                                    codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                                    extractor.advance()
                                }
                            }
                        }
                        val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                        if (outIdx >= 0) {
                            val ob = codec.getOutputBuffer(outIdx)!!
                            if (info.size > 0) {
                                ob.position(info.offset)
                                ob.limit(info.offset + info.size)
                                append(sink, ob, channels, encoding)
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                        } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                            val of = codec.outputFormat
                            sampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            encoding = if (of.containsKey(MediaFormat.KEY_PCM_ENCODING)) of.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            else AudioFormat.ENCODING_PCM_16BIT
                        }
                    }
                } finally {
                    try { codec.stop() } catch (e: Exception) { }
                    codec.release()
                }
            }
            if (sink.frames < 2) throw IllegalStateException("Could not decode this audio file.")
            return Decoded(sink.data, sink.frames, sampleRate)
        } finally {
            extractor.release()
        }
    }
}
