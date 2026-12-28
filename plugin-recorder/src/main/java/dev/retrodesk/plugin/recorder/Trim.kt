package dev.retrodesk.plugin.recorder

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/** Copies the part of an .m4a between two times into a new file, without re-encoding it. */
fun trimAudio(from: File, to: File, startMs: Long, endMs: Long): Boolean {
    val source = MediaExtractor()
    var muxer: MediaMuxer? = null
    var wrote = false
    try {
        source.setDataSource(from.path)
        val track = (0 until source.trackCount).firstOrNull { source.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return false
        source.selectTrack(track)
        val m = MediaMuxer(to.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        muxer = m
        val out = m.addTrack(source.getTrackFormat(track))
        m.start()
        source.seekTo(startMs * 1000, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        val buffer = ByteBuffer.allocate(256 * 1024)
        val info = MediaCodec.BufferInfo()
        var first = -1L
        while (true) {
            val size = source.readSampleData(buffer, 0)
            val time = source.sampleTime
            if (size < 0 || time > endMs * 1000) break
            if (first < 0) first = time
            info.set(0, size, time - first, MediaCodec.BUFFER_FLAG_KEY_FRAME)
            m.writeSampleData(out, buffer, info)
            wrote = true
            source.advance()
        }
        m.stop()
    } catch (e: Exception) {
        wrote = false
    } finally {
        runCatching { muxer?.release() }
        source.release()
    }
    if (!wrote) to.delete()
    return wrote
}
