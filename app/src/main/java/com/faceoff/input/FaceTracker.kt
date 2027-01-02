package com.faceoff.input

import android.content.Context
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Display
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import com.faceoff.core.Seats
import com.faceoff.replay.Diary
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
 * Front camera to face and hand signals. Frames are analysed and dropped: nothing is shown, saved or sent.
 * [onFrame] and [onHands] run on MediaPipe's thread.
 *
 * The models stay open between screens, a camera that is taken away is watched and taken back when it is free, and
 * camera errors are reported in words the player can act on.
 */
class FaceTracker(private val context: Context) {
    @Volatile var onFrame: ((FaceFrame) -> Unit)? = null
    /** Hands, when [start] was asked for them. Runs on MediaPipe's thread too. */
    @Volatile var onHands: ((HandFrame) -> Unit)? = null
    @Volatile var latest: FaceFrame? = null; private set
    @Volatile var stats = TrackerStats(0f, 0f, 0f, true); private set
    /** The reason the camera or models aren't working right now. Cleared by itself when pictures arrive again. */
    @Volatile var error: String? = null; private set
    @Volatile var running = false; private set

    private val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
    private val diary = Diary(context)
    /** One thread for every run, so that camera frames and model setup never overlap. */
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var camera: Camera? = null
    private var stateObserver: Observer<CameraState>? = null
    private var ownerRef: LifecycleOwner? = null
    @Volatile private var generation = 0                       // start() calls that finish after a stop() are ignored

    // Models are kept warm across screens. A cheap map on the camera executor; callbacks only read volatile fields.
    private data class FaceModel(val model: FaceLandmarker, val gpu: Boolean)
    private val faceModels = HashMap<Int, FaceModel>()
    @Volatile private var landmarker: FaceLandmarker? = null
    @Volatile private var faceReady = false
    @Volatile private var handReady = false
    private var gpuWorks = true
    @Volatile private var gpu = true
    private val handReader = HandReader(context) { f -> handleHands(f) }
    private var lastStamp = 0L
    @Volatile private var failures = 0
    @Volatile private var seats = Seats(2)
    @Volatile private var seatCount = 2
    private var withHands = false
    private var withFace = true
    @Volatile private var aspect = 4f / 3f
    private var lastFrameAt = 0L
    private var lastHere = emptyList<Boolean>()

    // Camera recovery.
    private var retryPending = false
    private var retryCount = 0
    private var bindSeq = 0
    private var availabilityWatched = false
    private val cameraManager by lazy { context.getSystemService(CameraManager::class.java) }
    private val availability = object : CameraManager.AvailabilityCallback() {
        override fun onCameraAvailable(cameraId: String) {
            if (!running || error == null) return
            main.post {
                if (running && error != null) {
                    main.removeCallbacks(retry); retryPending = false
                    retry.run()
                }
            }
        }
    }
    private val retry = object : Runnable {
        override fun run() {
            retryPending = false
            if (!running) return
            if (error == null) return               // pictures arrived again before this retry was needed
            val mine = generation
            cleanupCamera()
            bindCamera(mine)
        }
    }

    /**
     * A new camera picture arrived: the camera is working, so drop any error and cancel a retry that is still waiting.
     * Only called from the camera thread, never from a delayed model result, so an old result cannot hide a real
     * camera error.
     */
    private fun noteFrame() {
        if (error != null) {
            error = null
            main.post {
                if (error == null) { main.removeCallbacks(retry); retryPending = false; retryCount = 0 }
            }
        }
    }

    /** Call on the main thread, with the camera permission already granted. */
    fun start(owner: LifecycleOwner, players: Int, hands: Boolean = false, face: Boolean = true) {
        if (running && players == seatCount && hands == withHands && face == withFace) return
        stop()
        withHands = hands; withFace = face
        running = true; error = null; failures = 0; gpu = gpuWorks; retryCount = 0; retryPending = false
        faceReady = false; handReady = false; landmarker = null; lastFrameAt = 0L; lastHere = emptyList()
        seatCount = players; seats = Seats(players)
        ownerRef = owner
        val mine = ++generation
        if (!availabilityWatched) {
            availabilityWatched = true
            runCatching { cameraManager.registerAvailabilityCallback(executor, availability) }
        }
        val handCount = if (withFace) 2 else 1
        executor.execute {
            if (mine != generation) return@execute
            if (withFace) {
                openFaceModel(players)
                if (!running || mine != generation) { faceReady = false; return@execute }
            }
            if (withHands) {
                if (handReader.open(handCount)) handReady = true
                else { fail("Hand model failed"); return@execute }
            }
        }
        bindCamera(mine)
    }

    fun stop() {
        generation++
        running = false; latest = null; faceReady = false; handReady = false
        error = null
        main.removeCallbacks(retry); retryPending = false; retryCount = 0
        cleanupCamera()
        ownerRef = null
        if (availabilityWatched) {
            availabilityWatched = false
            runCatching { cameraManager.unregisterAvailabilityCallback(availability) }
        }
        // Models stay open on purpose: the next start reuses them instead of waiting 1-4 s to load again.
    }

    /** Put everyone back in their starting seats, for a new pair of players. */
    fun resetSeats() { seats = Seats(seatCount) }

    /**
     * Take the camera down and bind it again, keeping the warm models. Call on the main thread when pictures stop
     * without the camera reporting an error, for example after the phone froze the app in the background.
     */
    fun rebind() {
        if (!running) return
        main.removeCallbacks(retry); retryPending = false
        val mine = generation
        cleanupCamera()
        bindCamera(mine)
    }

    private fun fail(message: String) {
        error = message; running = false; faceReady = false; handReady = false
        diary.note(TAG, message)
        if (Looper.myLooper() == Looper.getMainLooper()) cleanupCamera() else main.post { if (!running) cleanupCamera() }
    }

    private fun cleanupCamera() {
        bindSeq++
        stateObserver?.let { obs -> runCatching { camera?.cameraInfo?.cameraState?.removeObserver(obs) } }
        stateObserver = null
        analysis?.let { a -> runCatching { a.clearAnalyzer(); provider?.unbind(a) } }
        analysis = null
        camera = null
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun buildAnalysis(rates: Set<Range<Int>>): ImageAnalysis {
        val builder = ImageAnalysis.Builder()
            .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(
                ResolutionStrategy(Size(480, 360), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build())
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setOutputImageRotationEnabled(true)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setTargetRotation(display.rotation)
        // 30 fps is enough for face and hand models and keeps the phone cooler in a game. The widest such range lets
        // the camera slow down in a dark room instead of failing.
        rates.filter { it.upper == 30 }.minByOrNull { it.lower }?.let {
            Camera2Interop.Extender(builder).setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it)
        }
        return builder.build()
    }

    private fun bindCamera(mine: Int) {
        val owner = ownerRef ?: return
        if (!running || mine != generation) return
        val seq = ++bindSeq
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (!running || mine != generation || seq != bindSeq) return@addListener
            try {
                val p = future.get(); provider = p
                val front = CameraSelector.DEFAULT_FRONT_CAMERA
                if (!p.hasCamera(front)) { fail("No front camera"); return@addListener }
                val use = buildAnalysis(p.getCameraInfo(front).supportedFrameRateRanges)
                use.setAnalyzer(executor, ::analyse)
                p.unbindAll()
                val cam = p.bindToLifecycle(owner, front, use)
                analysis = use; camera = cam
                retryPending = false
                observeCamera(owner, cam, mine)
            } catch (e: Exception) {
                Log.e(TAG, "camera", e)
                diary.note(TAG, "camera bind failed: ${e.javaClass.simpleName}: ${e.message}. Another app may be using the camera.")
                cameraTrouble("Camera failed", mine)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun observeCamera(owner: LifecycleOwner, cam: Camera, mine: Int) {
        val obs = Observer<CameraState> { state ->
            if (!running || mine != generation) return@Observer
            val e = state.error
            if (e != null) {
                // Short enough to fit the floating window. The setup check screen explains what to do.
                val message = when (e.code) {
                    CameraState.ERROR_CAMERA_IN_USE -> "Camera in use"
                    CameraState.ERROR_MAX_CAMERAS_IN_USE -> "Too many cameras"
                    CameraState.ERROR_CAMERA_DISABLED -> "Camera is off"
                    CameraState.ERROR_DO_NOT_DISTURB_MODE_ENABLED -> "Camera blocked"
                    CameraState.ERROR_CAMERA_FATAL_ERROR, CameraState.ERROR_STREAM_CONFIG -> "Camera error"
                    else -> "Camera stopped"
                }
                Log.w(TAG, "camera state ${e.code}: ${e.cause}")
                diary.note(TAG, "camera state ${e.code} (${message}): ${e.cause}")
                cameraTrouble(message, mine)
            } else if (state.type == CameraState.Type.OPEN) {
                Log.i(TAG, "camera open")
            }
        }
        stateObserver = obs
        cam.cameraInfo.cameraState.observe(owner, obs)
    }

    private fun cameraTrouble(message: String, mine: Int) {
        if (!running || mine != generation) return
        error = message
        scheduleRebind(mine)
    }

    private fun scheduleRebind(mine: Int) {
        if (retryPending || !running || mine != generation) return
        retryPending = true
        retryCount++
        val wait = 700L * retryCount.coerceAtMost(4)
        main.removeCallbacks(retry)
        main.postDelayed(retry, wait)
    }

    private fun openFaceModel(players: Int) {
        faceReady = false; landmarker = null
        faceModels[players]?.let { cached ->
            landmarker = cached.model; gpu = cached.gpu; faceReady = true
            return
        }
        for (useGpu in if (gpuWorks) listOf(true, false) else listOf(false)) {
            try {
                val options = FaceLandmarker.FaceLandmarkerOptions.builder()
                    .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task")
                        .setDelegate(if (useGpu) Delegate.GPU else Delegate.CPU).build())
                    .setRunningMode(RunningMode.LIVE_STREAM)
                    .setNumFaces(players)
                    .setOutputFaceBlendshapes(true)
                    .setResultListener { result, _ -> deliver(result) }
                    .setErrorListener { e -> Log.w(TAG, "model", e); failures++ }
                    .build()
                val created = FaceLandmarker.createFromOptions(context, options)
                val fm = FaceModel(created, useGpu)
                faceModels[players] = fm
                landmarker = created; gpu = useGpu; faceReady = true
                if (!useGpu) gpuWorks = false             // the GPU failed on this phone: go straight to the CPU next time
                return
            } catch (e: Throwable) {
                Log.w(TAG, "face model on ${if (useGpu) "GPU" else "CPU"}", e)
            }
        }
        fail("Face model failed")
    }

    private fun analyse(image: ImageProxy) {
        image.use {
            if (!running) return
            val mine = generation
            noteFrame()
            if (!faceReady && !handReady) return
            if (display.rotation != analysis?.targetRotation) analysis?.targetRotation = display.rotation
            if (failures > 5 && gpu && faceReady) {
                // The GPU gave up: drop the GPU models and carry on with the CPU without reloading on every start.
                failures = 0; gpu = false; gpuWorks = false; faceReady = false
                val dead = faceModels.values.filter { it.gpu }
                faceModels.entries.removeAll { it.value.gpu }
                dead.forEach { runCatching { it.model.close() } }
                executor.execute { if (running && mine == generation) openFaceModel(seatCount) }
            }
            val model = if (faceReady) landmarker else null
            if (faceReady && model == null) return
            val stamp = captureTime(it.imageInfo.timestamp)
            if (stamp <= lastStamp) return                          // MediaPipe needs rising timestamps
            lastStamp = stamp
            sentAt[(stamp % sentAt.size).toInt()] = SystemClock.elapsedRealtimeNanos()
            val picture = it.toBitmap()
            aspect = picture.width.toFloat() / picture.height       // 4:3 on its side, 3:4 held upright
            if (model != null) {
                try { model.detectAsync(BitmapImageBuilder(picture).build(), stamp) }
                catch (e: RuntimeException) { Log.w(TAG, "detect", e); failures++ }
            }
            if (handReady) {
                handReader.read(picture, stamp)
                if (!handReader.isOpen) fail("Hand model failed")
            }
        }
    }

    private fun handleHands(f: HandFrame) {
        if (!running || !handReady) return
        val now = SystemClock.elapsedRealtimeNanos()
        updateStats(f.captureMs, now, handReader.usingGpu)
        onHands?.invoke(f)
    }

    private val sentAt = LongArray(512)

    /** Sensor time on the elapsedRealtime clock. Some cameras use another clock: then arrival time has to do. */
    private fun captureTime(ns: Long): Long {
        val now = SystemClock.elapsedRealtimeNanos()
        if (now - ns in 0..1_000_000_000L) return ns / 1_000_000
        val shifted = ns + (now - System.nanoTime())
        return (if (now - shifted in 0..1_000_000_000L) shifted else now) / 1_000_000
    }

    private fun updateStats(stamp: Long, now: Long, delegateGpu: Boolean) {
        if (!running) return
        val s = stats
        fun mix(old: Float, new: Float) = if (old == 0f) new else old + (new - old) * 0.1f
        stats = TrackerStats(
            if (lastFrameAt == 0L) 0f else mix(s.cameraFps, 1e9f / (now - lastFrameAt).coerceAtLeast(1)),
            mix(s.modelMs, (now - sentAt[(stamp % sentAt.size).toInt()]) / 1e6f),
            mix(s.delayMs, (now / 1_000_000 - stamp).toFloat()), delegateGpu)
        lastFrameAt = now
    }

    private fun deliver(result: FaceLandmarkerResult) {
        if (!running || !faceReady) return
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
        updateStats(stamp, now, gpu)
        latest = frame
        onFrame?.invoke(frame)
    }

    companion object {
        private const val TAG = "FaceTracker"
        private const val NOSE = 1
        const val SIGNALS = 52
    }
}
