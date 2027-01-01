package org.calamares.miga.ui.common

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.useContents
import org.calamares.miga.L10n
import org.calamares.miga.R
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureMetadataOutput
import platform.AVFoundation.AVCaptureMetadataOutputObjectsDelegateProtocol
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVMetadataMachineReadableCodeObject
import platform.AVFoundation.AVMetadataObjectTypeEAN13Code
import platform.AVFoundation.AVMetadataObjectTypeEAN8Code
import platform.AVFoundation.AVMetadataObjectTypeQRCode
import platform.AVFoundation.AVMetadataObjectTypeUPCECode
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSSelectorFromString
import platform.UIKit.NSTextAlignmentCenter
import platform.UIKit.UIButton
import platform.UIKit.UIButtonTypeSystem
import platform.UIKit.UIColor
import platform.UIKit.UIControlEventTouchUpInside
import platform.UIKit.UIControlStateNormal
import platform.UIKit.UIFont
import platform.UIKit.UIImage
import platform.UIKit.UILabel
import platform.UIKit.UIModalPresentationFullScreen
import platform.UIKit.UIViewAutoresizingFlexibleHeight
import platform.UIKit.UIViewAutoresizingFlexibleLeftMargin
import platform.UIKit.UIViewAutoresizingFlexibleTopMargin
import platform.UIKit.UIViewAutoresizingFlexibleWidth
import platform.UIKit.UIViewController
import platform.UIKit.accessibilityLabel
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue

/**
 * Opens the camera over the app to read a code, with [prompt] on screen, and gives what it says to
 * [onCode]. Asks for the camera the first time; without one (the simulator) or without permission it says so.
 */
internal fun openCodeScanner(kind: CodeKind, prompt: String, onCode: (String) -> Unit) {
    if (AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo) == null) return showNotice(L10n.str(R.string.no_camera_app))
    fun open() {
        val scanner = CodeScannerController(kind, prompt, onCode)
        scanner.modalPresentationStyle = UIModalPresentationFullScreen
        topController()?.presentViewController(scanner, true, null)
    }
    when (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) {
        AVAuthorizationStatusAuthorized -> open()
        AVAuthorizationStatusNotDetermined -> AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { allowed ->
            dispatch_async(dispatch_get_main_queue()) { if (allowed) open() }
        }
        // Refused before: it can only be changed in the phone's settings.
        else -> openAppSettings()
    }
}

/** The camera on the whole screen, until it sees a code of [kind] or is closed. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private class CodeScannerController(
    private val kind: CodeKind,
    private val prompt: String,
    private val onCode: (String) -> Unit
) : UIViewController(nibName = null, bundle = null) {
    private val session = AVCaptureSession()
    private val preview = AVCaptureVideoPreviewLayer(session = session)
    private var done = false

    /** Kept here: the output does not hold on to it. */
    private val reader = object : NSObject(), AVCaptureMetadataOutputObjectsDelegateProtocol {
        override fun captureOutput(output: AVCaptureOutput, didOutputMetadataObjects: List<*>, fromConnection: AVCaptureConnection) {
            val text = didOutputMetadataObjects.firstNotNullOfOrNull { (it as? AVMetadataMachineReadableCodeObject)?.stringValue } ?: return
            if (done) return
            done = true
            stop()
            dismissViewControllerAnimated(true) { onCode(text) }
        }
    }

    override fun viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = UIColor.blackColor
        val camera = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)
        val input = camera?.let { AVCaptureDeviceInput.deviceInputWithDevice(it, null) }
        val output = AVCaptureMetadataOutput()
        if (input != null && session.canAddInput(input) && session.canAddOutput(output)) {
            session.addInput(input)
            session.addOutput(output)
            output.setMetadataObjectsDelegate(reader, dispatch_get_main_queue())
            // Only after it is in the session does the output know what it can read.
            val wanted = when (kind) {
                CodeKind.QR -> listOf(AVMetadataObjectTypeQRCode)
                // UPC-A, the American one, comes as an EAN-13 that starts with 0.
                CodeKind.PRODUCT_BARCODE -> listOf(AVMetadataObjectTypeEAN13Code, AVMetadataObjectTypeEAN8Code, AVMetadataObjectTypeUPCECode)
            }
            output.metadataObjectTypes = wanted.filter { it in output.availableMetadataObjectTypes }
        }
        preview.videoGravity = AVLayerVideoGravityResizeAspectFill
        view.layer.addSublayer(preview)

        val (width, height) = view.bounds.useContents { size.width to size.height }
        val label = UILabel(frame = CGRectMake(24.0, height - 160.0, width - 48.0, 80.0))
        label.text = prompt
        label.textColor = UIColor.whiteColor
        label.font = UIFont.systemFontOfSize(17.0)
        label.textAlignment = NSTextAlignmentCenter
        label.numberOfLines = 3
        label.autoresizingMask = UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleTopMargin
        view.addSubview(label)

        val close = UIButton.buttonWithType(UIButtonTypeSystem)
        close.setFrame(CGRectMake(width - 68.0, 56.0, 48.0, 48.0))
        close.setImage(UIImage.systemImageNamed("xmark"), UIControlStateNormal)
        close.tintColor = UIColor.whiteColor
        close.accessibilityLabel = L10n.str(R.string.close)
        close.autoresizingMask = UIViewAutoresizingFlexibleLeftMargin
        close.addTarget(this, NSSelectorFromString("close"), UIControlEventTouchUpInside)
        view.addSubview(close)
        view.autoresizingMask = UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleHeight
    }

    override fun viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        preview.frame = view.bounds
    }

    override fun viewDidAppear(animated: Boolean) {
        super.viewDidAppear(animated)
        // Starting the camera takes a moment: not on the thread that draws.
        dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) { session.startRunning() }
    }

    override fun viewDidDisappear(animated: Boolean) {
        super.viewDidDisappear(animated)
        stop()
    }

    @ObjCAction
    fun close() {
        done = true
        dismissViewControllerAnimated(true, null)
    }

    private fun stop() {
        dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) { if (session.running) session.stopRunning() }
    }
}
