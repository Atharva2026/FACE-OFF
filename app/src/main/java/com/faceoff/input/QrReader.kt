package com.faceoff.input

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import android.util.Size
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Reads QR codes with the back camera. The picture goes to the screen so people can aim, and nowhere else. */
class QrReader(private val context: Context) {
    /** What the camera sees, in grey. */
    var view by mutableStateOf<ImageBitmap?>(null); private set
    var error by mutableStateOf<String?>(null); private set

    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var executor: ExecutorService? = null
    private var turn = 0

    /** [onText] gets each code on the main thread, again and again while it is in view. */
    fun start(owner: LifecycleOwner, rotation: Int, onText: (String) -> Unit) {
        stop(); error = null
        val mine = ++turn; val exec = Executors.newSingleThreadExecutor().also { executor = it }; val main = ContextCompat.getMainExecutor(context)
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (mine != turn) return@addListener
            try {
                val p = future.get(); provider = p; val back = CameraSelector.DEFAULT_BACK_CAMERA
                if (!p.hasCamera(back)) { error = "This phone has no back camera. Use a picture of the code."; return@addListener }
                val use = ImageAnalysis.Builder()
                    .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build())
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).setTargetRotation(rotation).build()
                use.setAnalyzer(exec) { image -> image.use { look(it)?.let { text -> main.execute { if (mine == turn) onText(text) } } } }
                p.unbindAll(); p.bindToLifecycle(owner, back, use); analysis = use
            } catch (e: Exception) { Log.w(TAG, "camera", e); error = "The camera didn't start. Close other camera apps and try again." }
        }, main)
    }

    fun stop() {
        turn++; view = null
        analysis?.let { it.clearAnalyzer(); provider?.unbind(it) }; analysis = null
        executor?.shutdown(); executor = null
    }

    private fun look(image: ImageProxy): String? {
        val plane = image.planes[0]; val w = image.width; val h = image.height; val stride = plane.rowStride
        val grey = ByteArray(w * h); val from = plane.buffer
        for (y in 0 until h) { from.position(y * stride); from.get(grey, y * w, w) }
        show(grey, w, h, image.imageInfo.rotationDegrees)
        return read(PlanarYUVLuminanceSource(grey, w, h, 0, 0, w, h, false), thorough = false)
    }

    /** A quarter of the pixels is plenty for aiming. */
    private fun show(grey: ByteArray, w: Int, h: Int, turned: Int) {
        val sw = w / 2; val sh = h / 2; val upright = turned == 0 || turned == 180; val flip = turned == 180 || turned == 270
        val ow = if (upright) sw else sh; val oh = if (upright) sh else sw; val out = IntArray(ow * oh)
        for (y in 0 until sh) for (x in 0 until sw) {
            val v = grey[y * 2 * w + x * 2].toInt() and 0xFF
            var ox = if (upright) x else sh - 1 - y; var oy = if (upright) y else x
            if (flip) { ox = ow - 1 - ox; oy = oh - 1 - oy }
            out[oy * ow + ox] = 0xFF000000.toInt() or (v shl 16) or (v shl 8) or v
        }
        view = Bitmap.createBitmap(out, ow, oh, Bitmap.Config.ARGB_8888).asImageBitmap()
    }

    companion object {
        private const val TAG = "QrReader"

        private fun read(from: LuminanceSource, thorough: Boolean): String? {
            val hints = buildMap<DecodeHintType, Any> { put(DecodeHintType.POSSIBLE_FORMATS, listOf(BarcodeFormat.QR_CODE)); if (thorough) put(DecodeHintType.TRY_HARDER, true) }
            for (b in listOf(HybridBinarizer(from), GlobalHistogramBinarizer(from))) try { return QRCodeReader().decode(BinaryBitmap(b), hints).text } catch (_: ReaderException) { } catch (_: RuntimeException) { }
            return null
        }

        /** The code in a picture, or null. Call it off the main thread. */
        fun read(picture: Bitmap): String? {
            val px = IntArray(picture.width * picture.height); picture.getPixels(px, 0, picture.width, 0, 0, picture.width, picture.height)
            return read(RGBLuminanceSource(picture.width, picture.height, px), thorough = true)
        }

        fun read(context: Context, uri: Uri): String? = runCatching { read(openPicture(context, uri, 1600)) }.getOrNull()
    }
}

/** A photo the right way up, no longer than [longest] on its long side. Throws when it can't be read. */
fun openPicture(context: Context, uri: Uri, longest: Int): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val big = maxOf(info.size.width, info.size.height)
        if (big > longest) d.setTargetSize((info.size.width.toLong() * longest / big).toInt().coerceAtLeast(1), (info.size.height.toLong() * longest / big).toInt().coerceAtLeast(1))
    }.let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, false) }
