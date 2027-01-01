package org.calamares.miga.data.search

import org.calamares.miga.data.local.AppContext
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import java.net.URL
import java.net.HttpURLConnection
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import kotlinx.coroutines.withContext
import org.calamares.miga.bestEffort
import org.calamares.miga.data.support.AppDispatchers
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer

private const val DOWNLOAD_TIMEOUT_MILLIS = 15000

actual suspend fun audioOfVideo(videoUrl: String): PostAudio? = PostAudioExtractor.fromVideo(AppContext.app, videoUrl)

private object PostAudioExtractor {

    private const val MAX_VIDEO_BYTES = 150L * 1024 * 1024

    /** Longer videos are cut: recipes are told in the first minutes, and the request stays small. */
    private const val MAX_SECONDS = 15 * 60

    private const val DEFAULT_SAMPLE_BUFFER = 256 * 1024

    /** Downloads the video at [videoUrl] and takes its audio out; null when either fails. */
    suspend fun fromVideo(context: Context, videoUrl: String): PostAudio? = withContext(AppDispatchers.io) {
        val dir = File(context.cacheDir, "post-video").apply { mkdirs() }
        val video = File(dir, "video.mp4")
        val m4a = File(dir, "audio.m4a")
        try {
            if (!downloadToFile(videoUrl, video, MAX_VIDEO_BYTES)) return@withContext null
            runCatching { extract(video, m4a) }.getOrNull()
        } finally {
            video.delete()
            m4a.delete()
        }
    }

    /**
     * Downloads [url] into [file] (a video, say), giving up past [maxBytes]. False when it fails;
     * the file may then be left half written.
     */
    private suspend fun downloadToFile(url: String, file: File, maxBytes: Long): Boolean = withContext(AppDispatchers.io) {
        runCatching {
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = DOWNLOAD_TIMEOUT_MILLIS
                connection.readTimeout = DOWNLOAD_TIMEOUT_MILLIS
                connection.setRequestProperty("User-Agent", RecipeUrlFetcher.USER_AGENT)
                if (connection.responseCode != HttpURLConnection.HTTP_OK) return@runCatching false
                if (connection.contentLengthLong > maxBytes) return@runCatching false
                var total = 0L
                connection.inputStream.use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > maxBytes) return@runCatching false
                            output.write(buffer, 0, read)
                        }
                    }
                }
                total > 0
            } finally {
                connection.disconnect()
            }
        }.getOrDefault(false)
    }

    private fun extract(video: File, m4aFile: File): PostAudio? {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(video.path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC
            } ?: return null
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            val config = format.getByteBuffer("csd-0")?.let { buffer -> ByteArray(buffer.remaining()).also { buffer.duplicate().get(it) } }
            val adts = AdtsHeader.from(config)
            muxer = MediaMuxer(m4aFile.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outTrack = muxer.addTrack(format)
            muxer.start()
            val bufferSize = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                maxOf(format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE), DEFAULT_SAMPLE_BUFFER)
            } else DEFAULT_SAMPLE_BUFFER
            val buffer = ByteBuffer.allocate(bufferSize)
            val info = MediaCodec.BufferInfo()
            val aac = ByteArrayOutputStream()
            var lastMicros = 0L
            var samples = 0
            while (true) {
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0 || extractor.sampleTime > MAX_SECONDS * 1_000_000L) break
                if (adts != null) {
                    val frame = ByteArray(size)
                    buffer.position(0)
                    buffer.get(frame, 0, size)
                    aac.write(adts.forFrame(size))
                    aac.write(frame)
                }
                buffer.position(0)
                buffer.limit(size)
                val flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                info.set(0, size, extractor.sampleTime, flags)
                muxer.writeSampleData(outTrack, buffer, info)
                lastMicros = extractor.sampleTime
                samples++
                extractor.advance()
            }
            if (samples == 0) return null
            muxer.stop()
            muxer.release()
            muxer = null
            return PostAudio(
                aac = if (adts != null) aac.toByteArray() else null,
                m4a = m4aFile.readBytes(),
                seconds = (lastMicros / 1_000_000L).toInt() + 1
            )
        } finally {
            muxer?.let { bestEffort { it.release() } }
            extractor.release()
        }
    }
}
