package org.calamares.miga.data.io

import okio.BufferedSink
import okio.buffer
import org.calamares.miga.data.local.AppFiles
import kotlinx.cinterop.reinterpret
import platform.Foundation.NSString
import platform.Foundation.CFBridgingRetain
import platform.CoreFoundation.kCFStringEncodingInvalidId
import platform.CoreFoundation.CFStringConvertIANACharSetNameToEncoding
import platform.CoreFoundation.CFStringConvertEncodingToNSStringEncoding
import platform.CoreFoundation.CFRelease
import platform.Foundation.subdataWithRange
import platform.Foundation.NSMakeRange
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.HTTPBody
import platform.Foundation.HTTPMethod
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableData
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.Foundation.NSURLResponse
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionDataDelegateProtocol
import platform.Foundation.NSURLSessionDataTask
import platform.Foundation.NSURLSessionResponseAllow
import platform.Foundation.NSURLSessionResponseCancel
import platform.Foundation.NSURLSessionResponseDisposition
import platform.Foundation.NSURLSessionTask
import platform.Foundation.appendData
import platform.Foundation.create
import platform.Foundation.setValue
import platform.darwin.NSObject
import platform.posix.memcpy

actual open class IOException actual constructor(message: String?) : Exception(message)

actual suspend fun send(request: HttpRequest): HttpResponse {
    val url = NSURL.URLWithString(request.url)?.takeIf { it.host != null } ?: throw IOException("Malformed URL")
    val call = NSMutableURLRequest(uRL = url).apply {
        HTTPMethod = request.method
        // The system has one timeout, for the time without receiving anything; connecting counts too.
        setTimeoutInterval(maxOf(request.connectTimeoutMillis, request.readTimeoutMillis) / 1000.0)
        request.headers.forEach { (name, value) -> setValue(value, forHTTPHeaderField = name) }
        request.body?.let { HTTPBody = it.toNSData() }
    }
    return suspendCancellableCoroutine { continuation ->
        // Nothing is kept between calls: no cookies, no cache.
        val session = NSURLSession.sessionWithConfiguration(
            NSURLSessionConfiguration.ephemeralSessionConfiguration, Receiver(request, continuation), null
        )
        val file = request.bodyFile?.let(AppFiles::path)
        val task = if (file != null) session.uploadTaskWithRequest(call, fromFile = NSURL.fileURLWithPath(file)) else session.dataTaskWithRequest(call)
        continuation.invokeOnCancellation { task.cancel() }
        task.resume()
        session.finishTasksAndInvalidate()
    }
}

/** Gathers an answer as it arrives, to stop as soon as it is too long. */
private class Receiver(
    private val request: HttpRequest,
    private val continuation: CancellableContinuation<HttpResponse>
) : NSObject(), NSURLSessionDataDelegateProtocol {
    private val received = NSMutableData()
    private var tooLarge = false

    /** Where the answer goes when it is not kept in memory, and what is already there. */
    private var file: BufferedSink? = null
    private var written = 0L
    private var failed = false

    /** The answer was cut on purpose: the error of stopping it is not one. */
    private var complete = false

    override fun URLSession(
        session: NSURLSession,
        dataTask: NSURLSessionDataTask,
        didReceiveResponse: NSURLResponse,
        completionHandler: (NSURLSessionResponseDisposition) -> Unit
    ) {
        tooLarge = !request.cutAtMaxBytes && didReceiveResponse.expectedContentLength > request.maxBytes
        val code = (didReceiveResponse as? NSHTTPURLResponse)?.statusCode?.toInt()
        if (code in 200..299) file = request.saveTo?.let(AppFiles::sink)?.buffer()
        completionHandler(if (tooLarge) NSURLSessionResponseCancel else NSURLSessionResponseAllow)
    }

    @OptIn(ExperimentalForeignApi::class)
    override fun URLSession(session: NSURLSession, dataTask: NSURLSessionDataTask, didReceiveData: NSData) {
        val room = request.maxBytes - written - received.length.toLong()
        when {
            tooLarge || complete -> return
            didReceiveData.length.toLong() <= room -> file?.let {
                written += didReceiveData.length.toLong()
                runCatching { it.write(didReceiveData.toByteArray()) }.onFailure { failed = true }
            } ?: received.appendData(didReceiveData)
            request.cutAtMaxBytes -> {
                received.appendData(didReceiveData.subdataWithRange(NSMakeRange(0u, room.convert())))
                complete = true
                dataTask.cancel()
            }
            else -> {
                tooLarge = true
                dataTask.cancel()
            }
        }
    }

    override fun URLSession(
        session: NSURLSession,
        task: NSURLSessionTask,
        willPerformHTTPRedirection: NSHTTPURLResponse,
        newRequest: NSURLRequest,
        completionHandler: (NSURLRequest?) -> Unit
    ) {
        // As on Android: never to another protocol. The redirect itself is then the answer.
        val same = newRequest.URL?.scheme == willPerformHTTPRedirection.URL?.scheme
        completionHandler(newRequest.takeIf { same && request.followRedirects })
    }

    override fun URLSession(
        session: NSURLSession,
        task: NSURLSessionTask,
        didSendBodyData: Long,
        totalBytesSent: Long,
        totalBytesExpectedToSend: Long
    ) = request.onSent(totalBytesSent)

    override fun URLSession(session: NSURLSession, task: NSURLSessionTask, didCompleteWithError: NSError?) {
        runCatching { file?.close() }.onFailure { failed = true }
        if (!continuation.isActive) return
        val answer = task.response as? NSHTTPURLResponse
        when {
            tooLarge -> continuation.resumeWithException(TooLargeException(request.maxBytes))
            failed || (request.saveTo != null && file == null && answer?.statusCode?.toInt() in 200..299) ->
                continuation.resumeWithException(IOException("The file could not be written"))
            didCompleteWithError != null && !complete -> continuation.resumeWithException(IOException(didCompleteWithError.localizedDescription))
            answer == null -> continuation.resumeWithException(IOException("No answer"))
            else -> {
                // A small file may be sent without the system having told it.
                request.bodyFile?.let { request.onSent(AppFiles.size(it)) }
                continuation.resume(HttpResponse(answer.statusCode.toInt(), received.toByteArray(), answer::valueForHTTPHeaderField))
            }
        }
    }
}

@OptIn(ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
actual fun decodeText(bytes: ByteArray, charset: String): String? {
    val name = CFBridgingRetain(charset)
    val encoding = CFStringConvertIANACharSetNameToEncoding(name?.reinterpret())
    name?.let { CFRelease(it) }
    if (encoding == kCFStringEncodingInvalidId) return null
    return NSString.create(bytes.toNSData(), CFStringConvertEncodingToNSStringEncoding(encoding))?.toString()
}

@OptIn(ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.convert()) }

@OptIn(ExperimentalForeignApi::class)
fun NSData.toByteArray(): ByteArray {
    val copy = ByteArray(length.toInt())
    if (copy.isNotEmpty()) copy.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return copy
}
