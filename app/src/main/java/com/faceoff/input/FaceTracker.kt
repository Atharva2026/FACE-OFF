package com.faceoff.input

import android.content.Context
import android.hardware.camera2.CaptureRequest
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Display
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.faceoff.core.Seats
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** One player's face in one frame. points are x,y pairs, mirrored so the player sees themselves. */
class SeatFace(val shapes: FloatArray, val points: FloatArray, val aspect: Float)

/** seats[i] is null when that player is out of frame. captureMs is on the elapsedRealtime clock. */
class FaceFrame(val captureMs: Long, val seats: List<SeatFace?>)

class TrackerStats(val cameraFps: Float, val modelMs: Float, val delayMs: Float, val gpu: Boolean)

/**
 * Front camera to face signals. Frames are analysed and dropped: nothing is shown, saved or sent.
 * [onFrame] runs on MediaPipe's thread.
 */
class FaceTracker(private val context: Context) {
    @Volatile var onFrame: ((FaceFrame) -> Unit)? = null
    /** Hands, when [start] was asked for them. Runs on MediaPipe's thread too. */
    @Volatile var onHands: ((HandFrame) -> Unit)? = null
    @Volatile var latest: FaceFrame? = null; private set
    @Volatile var stats = TrackerStats(0f, 0f, 0f, true); private set
    @Volatile var error: String? = null; private set
    @Volatile var running = false; private set

    private val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
    /** One thread for every run, so that the models of an old run are closed before the next ones open. */
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    @Volatile private var generation = 0                       // start() calls that finish after a stop() are ignored

    // Touched only on the camera executor.
    private var landmarker: FaceLandmarker? = null
    private var handReader: HandReader? = null
    private var gpu = true
    private var lastStamp = 0L
    @Volatile private var failures = 0
    @Volatile private var seats = Seats(2)
    @Volatile private var seatCount = 2
    private var withHands = false
    @Volatile private var aspect = 4f / 3f
    private var lastFrameAt = 0L
    private var lastHere = emptyList<Boolean>()

    /** Call on the main thread, with the camera permission already granted. */
    fun start(owner: LifecycleOwner, players: Int, hands: Boolean = false) {
        if (running && players == seatCount && hands == withHands) return
        stop()
        withHands = hands
        running = true; error = null; failures = 0; gpu = true
        seatCount = players; seats = Seats(players)
        val mine = ++generation
        executor.execute {
            if (mine != generation) return@execute
            openModel()
            if (hands) { val reader = HandReader(context) { f -> if (running && mine == generation) onHands?.invoke(f) }; if (reader.open()) handReader = reader else fail("The hand model didn't load. Restart FaceOff and try again.") }
        }
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (mine != generation) return@addListener
            try {
                val p = future.get(); provider = p
                val front = CameraSelector.DEFAULT_FRONT_CAMERA
                if (!p.hasCamera(front)) { fail("This phone has no front camera FaceOff can use."); return@addListener }
                val use = buildAnalysis(p.getCameraInfo(front).supportedFrameRateRanges)
                use.setAnalyzer(executor, ::analyse)
                p.unbindAll()
                p.bindToLifecycle(owner, front, use)
                analysis = use
            } catch (e: Exception) {
                Log.e(TAG, "camera", e)
                fail("The camera didn't start. Close other camera apps and try again.")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun stop() {
        generation++
        running = false; latest = null
        analysis?.let { it.clearAnalyzer(); provider?.unbind(it) }
        analysis = null
        executor.execute { landmarker?.close(); landmarker = null; handReader?.close(); handReader = null }
    }

    /** Put everyone back in their starting seats, for a new pair of players. */
    fun resetSeats() { seats = Seats(seatCount) }

    private fun fail(message: String) { error = message; running = false }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun buildAnalysis(rates: Set<Range<Int>>): ImageAnalysis {
        val builder = ImageAnalysis.Builder()
            .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(
                ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build())
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setOutputImageRotationEnabled(true)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setTargetRotation(display.rotation)
        // 60 fps if the front camera lists it. The widest such range, so it can still slow down in a dark hall.
        rates.filter { it.upper == 60 }.minByOrNull { it.lower }?.let {
            Camera2Interop.Extender(builder).setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it)
        }
        return builder.build()
    }

    private fun openModel() {
        landmarker?.close(); landmarker = null
        for (useGpu in if (gpu) listOf(true, false) else listOf(false)) {
            try {
                val options = FaceLandmarker.FaceLandmarkerOptions.builder()
                    .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task")
                        .setDelegate(if (useGpu) Delegate.GPU else Delegate.CPU).build())
                    .setRunningMode(RunningMode.LIVE_STREAM)
                    .setNumFaces(seatCount)
                    .setOutputFaceBlendshapes(true)
                    .setResultListener { result, _ -> deliver(result) }
                    .setErrorListener { e -> Log.w(TAG, "model", e); failures++ }
                    .build()
                landmarker = FaceLandmarker.createFromOptions(context, options)
                gpu = useGpu
                return
            } catch (e: Throwable) {
                Log.w(TAG, "face model on ${if (useGpu) "GPU" else "CPU"}", e)
            }
        }
        fail("The face model didn't load. Use touch, or restart FaceOff.")
    }

    private fun analyse(image: ImageProxy) {
        image.use {
            if (display.rotation != analysis?.targetRotation) analysis?.targetRotation = display.rotation
            if (failures > 5 && gpu) { gpu = false; failures = 0; openModel() }     // the GPU gave up: carry on with the CPU
            val model = landmarker ?: return
            val stamp = captureTime(it.imageInfo.timestamp)
            if (stamp <= lastStamp) return                                          // MediaPipe needs rising timestamps
            lastStamp = stamp
            sentAt[(stamp % sentAt.size).toInt()] = SystemClock.elapsedRealtimeNanos()
            val picture = it.toBitmap()
            aspect = picture.width.toFloat() / picture.height                       // 4:3 on its side, 3:4 held upright
            try { model.detectAsync(BitmapImageBuilder(picture).build(), stamp) }
            catch (e: RuntimeException) { Log.w(TAG, "detect", e); failures++ }
            handReader?.read(picture, stamp)
        }
    }

    private val sentAt = LongArray(512)

    /** Sensor time on the elapsedRealtime clock. Some cameras use another clock: then arrival time has to do. */
    private fun captureTime(ns: Long): Long {
        val now = SystemClock.elapsedRealtimeNanos()
        if (now - ns in 0..1_000_000_000L) return ns / 1_000_000
        val shifted = ns + (now - System.nanoTime())
        return (if (now - shifted in 0..1_000_000_000L) shifted else now) / 1_000_000
    }

    private fun deliver(result: FaceLandmarkerResult) {
        if (!running) return
        val now = SystemClock.elapsedRealtimeNanos()
        val stamp = result.timestampMs()
        val faces = result.faceLandmarks()
        val shapes = result.faceBlendshapes().orElse(emptyList())
        val xs = faces.map { 1f - it[NOSE].x() }
        val seated = seats.assign(xs)
        val here = seated.map { it >= 0 }
        if (here != lastHere) {       // the log of who dropped out, and whether the model or the seating lost them
            Log.i(TAG, "seats $here, model saw ${faces.size} at ${xs.map { "%.2f".format(it) }}, widths ${faces.map { f -> "%.2f".format(f.maxOf { it.x() } - f.minOf { it.x() }) }}")
            lastHere = here
        }
        val frame = FaceFrame(stamp, seated.map { f ->
            if (f < 0 || f >= shapes.size) return@map null
            val lm = faces[f]
            val pts = FloatArray(lm.size * 2)
            for (i in lm.indices) { pts[i * 2] = 1f - lm[i].x(); pts[i * 2 + 1] = lm[i].y() }
            val s = shapes[f]
            SeatFace(FloatArray(SIGNALS) { k -> if (k < s.size) s[k].score() else 0f }, pts, aspect)
        })
        val s = stats
        fun mix(old: Float, new: Float) = if (old == 0f) new else old + (new - old) * 0.1f
        stats = TrackerStats(
            if (lastFrameAt == 0L) 0f else mix(s.cameraFps, 1e9f / (now - lastFrameAt).coerceAtLeast(1)),
            mix(s.modelMs, (now - sentAt[(stamp % sentAt.size).toInt()]) / 1e6f),
            mix(s.delayMs, (now / 1_000_000 - stamp).toFloat()), gpu)
        lastFrameAt = now
        latest = frame
        onFrame?.invoke(frame)
    }

    companion object {
        private const val TAG = "FaceTracker"
        private const val NOSE = 1
        const val SIGNALS = 52
    }
}
