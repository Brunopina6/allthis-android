package com.allthis.ios.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioPlayerDelegateProtocol
import platform.AVFAudio.AVAudioQualityHigh
import platform.AVFAudio.AVAudioRecorder
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVAudioSessionCategoryOptionDefaultToSpeaker
import platform.AVFAudio.AVEncoderAudioQualityKey
import platform.AVFAudio.AVFormatIDKey
import platform.AVFAudio.AVNumberOfChannelsKey
import platform.AVFAudio.AVSampleRateKey
import platform.AVFAudio.setActive
import platform.CoreAudioTypes.kAudioFormatMPEG4AAC
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSLocale
import platform.Foundation.NSNumber
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.writeToURL
import platform.PDFKit.PDFDocument
import platform.PDFKit.PDFPage
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.Speech.SFSpeechRecognizer
import platform.Speech.SFSpeechRecognizerAuthorizationStatus
import platform.Speech.SFSpeechURLRecognitionRequest
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UniformTypeIdentifiers.UTTypePDF
import platform.VisionKit.VNDocumentCameraScan
import platform.VisionKit.VNDocumentCameraViewController
import platform.VisionKit.VNDocumentCameraViewControllerDelegateProtocol
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object Device {
    private val fm get() = NSFileManager.defaultManager
    private fun docs(): String = (fm.URLsForDirectory(NSDocumentDirectory, NSUserDomainMask).first() as NSURL).path!!
    private fun abs(path: String) = if (path.startsWith("/")) path else docs() + "/" + path
    private fun url(path: String): NSURL {
        val p = abs(path)
        val dir = p.substringBeforeLast('/')
        fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        return NSURL.fileURLWithPath(p)
    }
    private fun main(f: () -> Unit) = dispatch_async(dispatch_get_main_queue(), f)

    // ── Grabadora ──
    private var recorder: AVAudioRecorder? = null
    private var player: AVAudioPlayer? = null
    private var playerDelegate: PlayerDelegate? = null

    actual fun requestMic(onResult: (Boolean) -> Unit) {
        AVAudioSession.sharedInstance().requestRecordPermission { ok -> main { onResult(ok) } }
    }

    actual fun startRecording(path: String): Boolean {
        val s = AVAudioSession.sharedInstance()
        s.setCategory(AVAudioSessionCategoryPlayAndRecord, withOptions = AVAudioSessionCategoryOptionDefaultToSpeaker, error = null)
        s.setActive(true, error = null)
        val settings = mapOf<Any?, Any>(
            AVFormatIDKey to NSNumber(unsignedInt = kAudioFormatMPEG4AAC), AVSampleRateKey to NSNumber(double = 44100.0),
            AVNumberOfChannelsKey to NSNumber(int = 1), AVEncoderAudioQualityKey to NSNumber(long = AVAudioQualityHigh),
        )
        val r = AVAudioRecorder(uRL = url(path), settings = settings, error = null)
        r.meteringEnabled = true
        if (!r.record()) return false
        recorder = r
        return true
    }

    actual fun stopRecording(): Double? {
        val r = recorder ?: return null
        val secs = r.currentTime
        r.stop()
        recorder = null
        return secs.takeIf { it > 0.3 }
    }

    actual fun recordingLevel(): Float {
        val r = recorder ?: return 0f
        r.updateMeters()
        val db = r.averagePowerForChannel(0u)
        return ((db + 50f) / 50f).coerceIn(0f, 1f)
    }

    actual fun play(path: String, onEnd: () -> Unit): Boolean {
        stopPlaying()
        val s = AVAudioSession.sharedInstance()
        s.setCategory(AVAudioSessionCategoryPlayAndRecord, withOptions = AVAudioSessionCategoryOptionDefaultToSpeaker, error = null)
        s.setActive(true, error = null)
        val p = AVAudioPlayer(contentsOfURL = NSURL.fileURLWithPath(abs(path)), error = null)
        val d = PlayerDelegate { player = null; playerDelegate = null; onEnd() }
        p.delegate = d
        if (!p.play()) return false
        player = p; playerDelegate = d
        return true
    }

    actual fun stopPlaying() { player?.stop(); player = null; playerDelegate = null }

    private class PlayerDelegate(val end: () -> Unit) : NSObject(), AVAudioPlayerDelegateProtocol {
        override fun audioPlayerDidFinishPlaying(player: AVAudioPlayer, successfully: Boolean) = end()
    }

    actual fun transcribe(path: String, onResult: (String?, String?) -> Unit) {
        SFSpeechRecognizer.requestAuthorization { status ->
            main {
                if (status != SFSpeechRecognizerAuthorizationStatus.SFSpeechRecognizerAuthorizationStatusAuthorized) {
                    onResult(null, "Sin permiso de reconocimiento de voz. Actívalo en Ajustes del iPhone.")
                    return@main
                }
                val rec = SFSpeechRecognizer(locale = NSLocale(localeIdentifier = "es-ES"))
                if (!rec.isAvailable()) { onResult(null, "El reconocimiento de voz no está disponible ahora."); return@main }
                val req = SFSpeechURLRecognitionRequest(uRL = NSURL.fileURLWithPath(abs(path)))
                // Si el iPhone puede, se hace sin enviar el audio a ningún sitio.
                if (rec.supportsOnDeviceRecognition) req.requiresOnDeviceRecognition = true
                var done = false
                rec.recognitionTaskWithRequest(req) { result, error ->
                    if (done) return@recognitionTaskWithRequest
                    if (result?.isFinal() == true) { done = true; val t = result.bestTranscription.formattedString; main { onResult(t, null) } }
                    else if (error != null) { done = true; main { onResult(null, "No se pudo transcribir esta grabación.") } }
                }
            }
        }
    }

    // ── Escáner ──
    private var scanDelegate: ScanDelegate? = null

    actual fun scanDocument(path: String, onResult: (Int?, String?) -> Unit) {
        if (!VNDocumentCameraViewController.isSupported()) { onResult(null, "Este iPhone no tiene el escáner de documentos."); return }
        val vc = VNDocumentCameraViewController()
        val d = ScanDelegate { scan, err ->
            scanDelegate = null
            vc.dismissViewControllerAnimated(true, completion = null)
            if (scan == null) { onResult(null, err); return@ScanDelegate }
            val doc = PDFDocument()
            for (i in 0 until scan.pageCount.toInt()) {
                val img = scan.imageOfPageAtIndex(i.toULong())
                PDFPage(image = img)?.let { doc.insertPage(it, atIndex = doc.pageCount) }
            }
            val ok = doc.pageCount > 0uL && doc.writeToURL(url(path))
            onResult(if (ok) doc.pageCount.toInt() else null, if (ok) null else "No se pudo guardar el PDF.")
        }
        scanDelegate = d
        vc.delegate = d
        BackupFiles.top()?.presentViewController(vc, animated = true, completion = null)
    }

    private class ScanDelegate(val done: (VNDocumentCameraScan?, String?) -> Unit) : NSObject(), VNDocumentCameraViewControllerDelegateProtocol {
        override fun documentCameraViewController(controller: VNDocumentCameraViewController, didFinishWithScan: VNDocumentCameraScan) = done(didFinishWithScan, null)
        override fun documentCameraViewControllerDidCancel(controller: VNDocumentCameraViewController) = done(null, null)
        override fun documentCameraViewController(controller: VNDocumentCameraViewController, didFailWithError: NSError) = done(null, "No se pudo usar la cámara para escanear.")
    }

    // ── PDF ──
    private var pdfPicker: PdfPickerDelegate? = null

    actual fun pickPdfs(multiple: Boolean, onPicked: (List<String>) -> Unit) {
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypePDF), asCopy = true)
        picker.allowsMultipleSelection = multiple
        val d = PdfPickerDelegate { pdfPicker = null; onPicked(it) }
        pdfPicker = d
        picker.delegate = d
        BackupFiles.top()?.presentViewController(picker, animated = true, completion = null)
    }

    private class PdfPickerDelegate(val done: (List<String>) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) =
            done(didPickDocumentsAtURLs.mapNotNull { (it as? NSURL)?.path })
        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = done(emptyList())
    }

    actual fun pdfPageCount(absPath: String): Int = PDFDocument(uRL = NSURL.fileURLWithPath(absPath))?.pageCount?.toInt() ?: 0

    actual fun mergePdfs(absPaths: List<String>, outPath: String): Int? {
        val out = PDFDocument()
        for (p in absPaths) {
            val d = PDFDocument(uRL = NSURL.fileURLWithPath(p)) ?: return null
            for (i in 0 until d.pageCount.toInt()) d.pageAtIndex(i.toULong())?.let { out.insertPage(it, atIndex = out.pageCount) }
        }
        return if (out.pageCount > 0uL && out.writeToURL(url(outPath))) out.pageCount.toInt() else null
    }

    actual fun extractPages(absPath: String, pages: List<Int>, outPath: String): Int? {
        val d = PDFDocument(uRL = NSURL.fileURLWithPath(absPath)) ?: return null
        val out = PDFDocument()
        for (p in pages) d.pageAtIndex((p - 1).toULong())?.let { out.insertPage(it, atIndex = out.pageCount) }
        return if (out.pageCount > 0uL && out.writeToURL(url(outPath))) out.pageCount.toInt() else null
    }

    actual fun compressPdf(absPath: String, outPath: String): Long? {
        val d = PDFDocument(uRL = NSURL.fileURLWithPath(absPath)) ?: return null
        val out = PDFDocument()
        for (i in 0 until d.pageCount.toInt()) {
            val page = d.pageAtIndex(i.toULong()) ?: continue
            val (w, h) = page.boundsForBox(platform.PDFKit.kPDFDisplayBoxMediaBox).useContents { size.width to size.height }
            val scale = (1400.0 / maxOf(w, h)).coerceAtMost(1.5)
            val img = page.thumbnailOfSize(platform.CoreGraphics.CGSizeMake(w * scale, h * scale), forBox = platform.PDFKit.kPDFDisplayBoxMediaBox)
            val jpg = UIImageJPEGRepresentation(img, 0.55) ?: continue
            val small = UIImage(data = jpg)
            PDFPage(image = small)?.let { out.insertPage(it, atIndex = out.pageCount) }
        }
        if (out.pageCount == 0uL || !out.writeToURL(url(outPath))) return null
        return fileSize(outPath)
    }

    private var photoDelegate: PhotoDelegate? = null

    actual fun photoWithoutLocation(onResult: (String?, String?) -> Unit) {
        val config = PHPickerConfiguration().apply { filter = PHPickerFilter.imagesFilter; selectionLimit = 1 }
        val picker = PHPickerViewController(configuration = config)
        val d = PhotoDelegate { p, e -> photoDelegate = null; onResult(p, e) }
        photoDelegate = d
        picker.delegate = d
        BackupFiles.top()?.presentViewController(picker, animated = true, completion = null)
    }

    private class PhotoDelegate(val done: (String?, String?) -> Unit) : NSObject(), PHPickerViewControllerDelegateProtocol {
        override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
            picker.dismissViewControllerAnimated(true, completion = null)
            val r = didFinishPicking.firstOrNull() as? PHPickerResult ?: return done(null, null)
            r.itemProvider.loadDataRepresentationForTypeIdentifier("public.image") { data: NSData?, _: NSError? ->
                // Volver a codificar la imagen deja fuera los metadatos (EXIF con GPS, modelo de cámara…).
                val img = data?.let { UIImage(data = it) }
                val jpg = img?.let { UIImageJPEGRepresentation(it, 0.92) }
                val path = NSTemporaryDirectory() + "foto-sin-ubicacion.jpg"
                val ok = jpg?.writeToURL(NSURL.fileURLWithPath(path), atomically = true) == true
                dispatch_async(dispatch_get_main_queue()) { done(if (ok) path else null, if (ok) null else "No se pudo preparar la foto.") }
            }
        }
    }

    // ── Archivos ──
    actual fun fileSize(path: String): Long? = (fm.attributesOfItemAtPath(abs(path), error = null)?.get(NSFileSize) as? NSNumber)?.longLongValue

    actual fun share(path: String) {
        val u = NSURL.fileURLWithPath(abs(path))
        BackupFiles.top()?.presentViewController(UIActivityViewController(activityItems = listOf(u), applicationActivities = null), animated = true, completion = null)
    }

    actual fun delete(path: String) { fm.removeItemAtPath(abs(path), error = null) }

    actual fun writeBytes(path: String, bytes: ByteArray): Boolean =
        bytes.toNSData().writeToURL(url(path), options = platform.Foundation.NSDataWritingAtomic or platform.Foundation.NSDataWritingFileProtectionComplete, error = null)
}
