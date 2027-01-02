package com.faceoff.input

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker

/** One face cut out of one photo, with what it is doing. */
class PhotoFace(val shapes: FloatArray, val picture: Bitmap)

/** Reads faces in photos with the same model as the camera. Everything stays in memory. */
class PhotoFaces(private val context: Context) : AutoCloseable {
    // One photo at a time is no work for the GPU, and the CPU gives the same answer on every phone.
    private val model: FaceLandmarker? = try {
        FaceLandmarker.createFromOptions(context, FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").setDelegate(Delegate.CPU).build())
            .setRunningMode(RunningMode.IMAGE).setNumFaces(FACES).setOutputFaceBlendshapes(true).build())
    } catch (e: RuntimeException) { Log.w(TAG, "photo model", e); null }
    val ready get() = model != null

    /** null: the photo couldn't be opened. Empty: no face big enough to read. */
    fun read(uri: Uri): List<PhotoFace>? {
        val m = model ?: return null
        return try {
            val photo = openPicture(context, uri, 1280); val w = photo.width; val h = photo.height
            val found = m.detect(BitmapImageBuilder(photo).build()); val shapes = found.faceBlendshapes().orElse(emptyList())
            val out = found.faceLandmarks().mapIndexedNotNull { i, lm ->
                val s = shapes.getOrNull(i) ?: return@mapIndexedNotNull null
                val x0 = lm.minOf { it.x() } * w; val x1 = lm.maxOf { it.x() } * w; val y0 = lm.minOf { it.y() } * h; val y1 = lm.maxOf { it.y() } * h
                if (x1 - x0 < SMALLEST) return@mapIndexedNotNull null                         // too few pixels to tell a smile from a shadow
                PhotoFace(FloatArray(FaceTracker.SIGNALS) { k -> if (k < s.size) s[k].score() else 0f }, cut(photo, (x0 + x1) / 2, (y0 + y1) / 2 - (y1 - y0) * 0.06f, maxOf(x1 - x0, y1 - y0) * 1.5f))
            }
            photo.recycle(); out
        } catch (e: Exception) { Log.w(TAG, "photo", e); null } catch (e: OutOfMemoryError) { Log.w(TAG, "photo", e); null }
    }

    private fun cut(photo: Bitmap, cx: Float, cy: Float, want: Float): Bitmap {
        val side = minOf(want, photo.width.toFloat(), photo.height.toFloat()); val x = (cx - side / 2).coerceIn(0f, photo.width - side); val y = (cy - side / 2).coerceIn(0f, photo.height - side)
        val px = side.toInt().coerceIn(120, CROP)
        return Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { Canvas(it).drawBitmap(photo, Rect(x.toInt(), y.toInt(), (x + side).toInt(), (y + side).toInt()), Rect(0, 0, px, px), Paint(Paint.FILTER_BITMAP_FLAG)) }
    }

    override fun close() { model?.close() }
    private companion object { const val TAG = "PhotoFaces"; const val FACES = 3; const val SMALLEST = 56f; const val CROP = 360 }
}
