@file:OptIn(ExperimentalForeignApi::class)

package org.calamares.miga.data.search

import kotlin.coroutines.resume
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okio.Buffer
import org.calamares.miga.data.io.toByteArray
import org.calamares.miga.data.support.AppDispatchers
import platform.AVFoundation.AVAsset
import platform.AVFoundation.AVAssetExportPresetPassthrough
import platform.AVFoundation.AVAssetExportSession
import platform.AVFoundation.AVAssetExportSessionStatusCompleted
import platform.AVFoundation.AVAssetReader
import platform.AVFoundation.AVAssetReaderStatusCompleted
import platform.AVFoundation.AVAssetReaderTrackOutput
import platform.AVFoundation.AVAssetTrack
import platform.AVFoundation.AVFileTypeAppleM4A
import platform.AVFoundation.AVMediaTypeAudio
import platform.AVFoundation.AVMutableComposition
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.addMutableTrackWithMediaType
import platform.AVFoundation.duration
import platform.AVFoundation.tracksWithMediaType
import platform.CoreAudioTypes.kAudioFormatMPEG4AAC
import platform.CoreAudioTypes.kAudioFormatMPEG4AAC_HE
import platform.CoreAudioTypes.kAudioFormatMPEG4AAC_HE_V2
import platform.CoreFoundation.CFRelease
import platform.CoreMedia.CMAudioFormatDescriptionGetMagicCookie
import platform.CoreMedia.CMAudioFormatDescriptionGetStreamBasicDescription
import platform.CoreMedia.CMBlockBufferCopyDataBytes
import platform.CoreMedia.CMBlockBufferGetDataLength
import platform.CoreMedia.CMSampleBufferGetDataBuffer
import platform.CoreMedia.CMSampleBufferGetFormatDescription
import platform.CoreMedia.CMSampleBufferGetNumSamples
import platform.CoreMedia.CMSampleBufferGetSampleSize
import platform.CoreMedia.CMSampleBufferRef
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMake
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.CoreMedia.CMTimeRangeMake
import platform.CoreMedia.kCMPersistentTrackID_Invalid
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSNumber
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.NSUUID
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.downloadTaskWithRequest
import platform.Foundation.setValue
import kotlin.math.min

private const val DOWNLOAD_TIMEOUT_SECONDS = 15.0
private const val MAX_VIDEO_BYTES = 150L * 1024 * 1024

/** Longer videos are cut: recipes are told in the first minutes, and the request stays small. */
private const val MAX_SECONDS = 15 * 60

actual suspend fun audioOfVideo(videoUrl: String): PostAudio? = withContext(AppDispatchers.io) {
    val video = download(videoUrl) ?: return@withContext null
    try {
        audioOfVideoFile(video)
    } finally {
        delete(video)
    }
}

private fun temporaryFile(extension: String) = NSTemporaryDirectory() + NSUUID().UUIDString + extension

private fun delete(path: String) {
    NSFileManager.defaultManager.removeItemAtPath(path, null)
}

/** The video at [url] in a file of its own, which the caller deletes; null when it fails or is too large. */
private suspend fun download(url: String): String? {
    val address = NSURL.URLWithString(url) ?: return null
    val request = NSMutableURLRequest(uRL = address).apply {
        setValue(RecipeUrlFetcher.USER_AGENT, forHTTPHeaderField = "User-Agent")
        setTimeoutInterval(DOWNLOAD_TIMEOUT_SECONDS)
    }
    val path = temporaryFile(".mp4")
    val arrived = suspendCancellableCoroutine { continuation ->
        val task = NSURLSession.sharedSession.downloadTaskWithRequest(request) { location, response, error ->
            // The system deletes its file when this returns: it is moved now.
            val fine = location != null && error == null && (response as? NSHTTPURLResponse)?.statusCode == 200L &&
                NSFileManager.defaultManager.moveItemAtURL(location, NSURL.fileURLWithPath(path), null)
            continuation.resume(fine)
        }
        continuation.invokeOnCancellation { task.cancel() }
        task.resume()
    }
    val size = (NSFileManager.defaultManager.attributesOfItemAtPath(path, null)?.get(NSFileSize) as? NSNumber)?.longLongValue ?: 0L
    if (arrived && size in 1..MAX_VIDEO_BYTES) return path
    delete(path)
    return null
}

/** The sound of the video at [path], as it is, without encoding it again; null when it has none or it cannot be read. */
internal suspend fun audioOfVideoFile(path: String): PostAudio? {
    val asset = AVURLAsset(uRL = NSURL.fileURLWithPath(path), options = null)
    val track = asset.tracksWithMediaType(AVMediaTypeAudio).firstOrNull() as? AVAssetTrack ?: return null
    val seconds = min(CMTimeGetSeconds(asset.duration), MAX_SECONDS.toDouble())
    if (!(seconds > 0)) return null
    val range = CMTimeRangeMake(CMTimeMake(0, 600), CMTimeMakeWithSeconds(seconds, 600))

    // The track alone in a file of its own, for the services that transcribe.
    val alone = AVMutableComposition()
    val copy = alone.addMutableTrackWithMediaType(AVMediaTypeAudio, kCMPersistentTrackID_Invalid) ?: return null
    if (!copy.insertTimeRange(range, track, CMTimeMake(0, 600), null)) return null
    val export = AVAssetExportSession(asset = alone, presetName = AVAssetExportPresetPassthrough)
    val file = temporaryFile(".m4a")
    export.outputURL = NSURL.fileURLWithPath(file)
    export.outputFileType = AVFileTypeAppleM4A
    try {
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { export.cancelExport() }
            export.exportAsynchronouslyWithCompletionHandler { continuation.resume(Unit) }
        }
        if (export.status != AVAssetExportSessionStatusCompleted) return null
        val m4a = NSData.dataWithContentsOfFile(file)?.toByteArray()?.takeIf { it.isNotEmpty() } ?: return null
        return PostAudio(aac = frames(asset, track, seconds), m4a = m4a, seconds = seconds.toInt() + 1)
    } finally {
        delete(file)
    }
}

/** The AAC frames of [track], each behind its ADTS header, for the model that listens; null when it is not AAC that ADTS can carry. */
private fun frames(asset: AVAsset, track: AVAssetTrack, seconds: Double): ByteArray? {
    val reader = AVAssetReader.assetReaderWithAsset(asset, null) ?: return null
    // No settings: the frames come as they are in the file.
    val output = AVAssetReaderTrackOutput(track = track, outputSettings = null)
    if (!reader.canAddOutput(output)) return null
    reader.addOutput(output)
    reader.timeRange = CMTimeRangeMake(CMTimeMake(0, 600), CMTimeMakeWithSeconds(seconds, 600))
    if (!reader.startReading()) return null
    val aac = Buffer()
    var adts: AdtsHeader? = null
    while (true) {
        val sample = output.copyNextSampleBuffer() ?: break
        try {
            if (adts == null) adts = header(sample) ?: return null.also { reader.cancelReading() }
            val block = CMSampleBufferGetDataBuffer(sample) ?: continue
            val bytes = ByteArray(CMBlockBufferGetDataLength(block).toInt())
            if (bytes.isEmpty()) continue
            bytes.usePinned { CMBlockBufferCopyDataBytes(block, 0u, bytes.size.convert(), it.addressOf(0)) }
            // One buffer brings several frames, one after another.
            var at = 0
            for (index in 0 until CMSampleBufferGetNumSamples(sample)) {
                val size = CMSampleBufferGetSampleSize(sample, index).toInt()
                if (size <= 0 || at + size > bytes.size) break
                aac.write(adts.forFrame(size))
                aac.write(bytes, at, size)
                at += size
            }
        } finally {
            CFRelease(sample)
        }
    }
    return if (reader.status == AVAssetReaderStatusCompleted && aac.size > 0) aac.readByteArray() else null
}

/** The ADTS header for the frames of [sample]'s track, from what the file says about it. */
private fun header(sample: CMSampleBufferRef): AdtsHeader? = memScoped {
    val format = CMSampleBufferGetFormatDescription(sample) ?: return null
    val kind = CMAudioFormatDescriptionGetStreamBasicDescription(format)?.pointed?.mFormatID
    if (kind != kAudioFormatMPEG4AAC && kind != kAudioFormatMPEG4AAC_HE && kind != kAudioFormatMPEG4AAC_HE_V2) return null
    val size = alloc<ULongVar>()
    val cookie = CMAudioFormatDescriptionGetMagicCookie(format, size.ptr)?.readBytes(size.value.toInt()) ?: return null
    AdtsHeader.from(audioSpecificConfig(cookie))
}

/**
 * The AudioSpecificConfig inside what Apple calls the magic cookie of an AAC track: an MPEG-4
 * "ES descriptor", where it is the content of the descriptor with tag 5. Each descriptor is a tag,
 * its length (7 bits per byte, the top bit says another byte follows) and its content; those with
 * tags 3 and 4 hold others after a few bytes of their own. A cookie that is the config alone comes back as it is.
 */
internal fun audioSpecificConfig(cookie: ByteArray): ByteArray? {
    if (cookie.isEmpty()) return null
    if (cookie[0].toInt() !in listOf(ES_DESCRIPTOR, DECODER_CONFIG, DECODER_SPECIFIC)) return cookie
    var at = 0
    while (at < cookie.size) {
        val tag = cookie[at++].toInt() and 0xFF
        var length = 0
        while (at < cookie.size) {
            val byte = cookie[at++].toInt() and 0xFF
            length = (length shl 7) or (byte and 0x7F)
            if (byte and 0x80 == 0) break
        }
        when (tag) {
            // Its id (2 bytes) and flags (1), then the descriptors inside.
            ES_DESCRIPTOR -> at += 3
            // Object type, stream type, buffer size and the two bitrates (13 bytes), then the one looked for.
            DECODER_CONFIG -> at += 13
            DECODER_SPECIFIC -> return if (at + length <= cookie.size) cookie.copyOfRange(at, at + length) else null
            else -> at += length
        }
    }
    return null
}

private const val ES_DESCRIPTOR = 3
private const val DECODER_CONFIG = 4
private const val DECODER_SPECIFIC = 5
