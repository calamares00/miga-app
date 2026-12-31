package org.calamares.miga.data.io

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
            NSURLSessionConfiguration.ephemeralSessionConfiguration, Receiver(request.maxBytes, continuation), null
        )
        val task = session.dataTaskWithRequest(call)
        continuation.invokeOnCancellation { task.cancel() }
        task.resume()
        session.finishTasksAndInvalidate()
    }
}

/** Gathers an answer as it arrives, to stop as soon as it is too long. */
private class Receiver(
    private val maxBytes: Long,
    private val continuation: CancellableContinuation<HttpResponse>
) : NSObject(), NSURLSessionDataDelegateProtocol {
    private val received = NSMutableData()
    private var tooLarge = false

    override fun URLSession(
        session: NSURLSession,
        dataTask: NSURLSessionDataTask,
        didReceiveResponse: NSURLResponse,
        completionHandler: (NSURLSessionResponseDisposition) -> Unit
    ) {
        tooLarge = didReceiveResponse.expectedContentLength > maxBytes
        completionHandler(if (tooLarge) NSURLSessionResponseCancel else NSURLSessionResponseAllow)
    }

    override fun URLSession(session: NSURLSession, dataTask: NSURLSessionDataTask, didReceiveData: NSData) {
        if (received.length.toLong() + didReceiveData.length.toLong() > maxBytes) {
            tooLarge = true
            dataTask.cancel()
        } else {
            received.appendData(didReceiveData)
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
        completionHandler(newRequest.takeIf { same })
    }

    override fun URLSession(session: NSURLSession, task: NSURLSessionTask, didCompleteWithError: NSError?) {
        if (!continuation.isActive) return
        val answer = task.response as? NSHTTPURLResponse
        when {
            tooLarge -> continuation.resumeWithException(TooLargeException(maxBytes))
            didCompleteWithError != null -> continuation.resumeWithException(IOException(didCompleteWithError.localizedDescription))
            answer == null -> continuation.resumeWithException(IOException("No answer"))
            else -> continuation.resume(
                HttpResponse(answer.statusCode.toInt(), received.toByteArray(), answer.valueForHTTPHeaderField("Retry-After"))
            )
        }
    }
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
