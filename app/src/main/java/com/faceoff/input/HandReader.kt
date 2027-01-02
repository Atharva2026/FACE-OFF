package com.faceoff.input

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.faceoff.core.Hand
import com.faceoff.core.handOf
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult

/** The hands in one picture, two at most. captureMs is on the elapsedRealtime clock. */
class HandFrame(val captureMs: Long, val aspect: Float, val hands: List<Hand>)

/**
 * Finds hands in the same pictures the face comes from. Used from the camera's executor only; [onHands] runs on
 * MediaPipe's thread. The model stays open between runs so coming back to a screen doesn't pay the load time again.
 */
class HandReader(private val context: Context, private val onHands: (HandFrame) -> Unit) {
    private var model: HandLandmarker? = null
    @Volatile private var gpu = true
    private var numHands = 2
    @Volatile private var failures = 0
    @Volatile private var aspect = 4f / 3f

    val usingGpu: Boolean get() = gpu
    val isOpen: Boolean get() = model != null

    /** False when the model doesn't load on this phone at all. Safe to call again with the same count; it keeps the warm model. */
    fun open(hands: Int = 2): Boolean {
        if (model != null && numHands == hands) return true
        close()
        numHands = hands
        for (useGpu in if (gpu) listOf(true, false) else listOf(false)) if (build(useGpu)) return true
        return false
    }

    private fun build(useGpu: Boolean): Boolean = try {
        model = HandLandmarker.createFromOptions(context, HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("hand_landmarker.task").setDelegate(if (useGpu) Delegate.GPU else Delegate.CPU).build())
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setNumHands(numHands)
            .setResultListener { result, _ -> deliver(result) }
            .setErrorListener { e -> Log.w(TAG, "model", e); failures++ }
            .build())
        gpu = useGpu; failures = 0
        true
    } catch (e: Throwable) {
        Log.w(TAG, "hand model on ${if (useGpu) "GPU" else "CPU"}", e)
        model = null
        false
    }

    fun read(picture: Bitmap, stamp: Long) {
        if (failures > 5 && gpu) { gpu = false; close(); build(false) }        // the GPU gave up: carry on with the CPU
        val m = model ?: return
        aspect = picture.width.toFloat() / picture.height
        try { m.detectAsync(BitmapImageBuilder(picture).build(), stamp) } catch (e: RuntimeException) { Log.w(TAG, "detect", e); failures++ }
    }

    fun close() { model?.close(); model = null }

    private fun deliver(r: HandLandmarkerResult) {
        val wide = aspect; val world = r.worldLandmarks()
        val hands = r.landmarks().mapIndexedNotNull { i, lm ->
            val joints = world.getOrNull(i) ?: return@mapIndexedNotNull null
            val pts = FloatArray(lm.size * 2); for (k in lm.indices) { pts[k * 2] = 1f - lm[k].x(); pts[k * 2 + 1] = lm[k].y() }
            val deep = FloatArray(joints.size * 3); for (k in joints.indices) { deep[k * 3] = joints[k].x(); deep[k * 3 + 1] = joints[k].y(); deep[k * 3 + 2] = joints[k].z() }
            handOf(pts, deep, wide)
        }
        onHands(HandFrame(r.timestampMs(), wide, hands))
    }

    private companion object { const val TAG = "HandReader" }
}
