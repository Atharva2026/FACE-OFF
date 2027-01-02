package com.faceoff

import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.faceoff.extras.KhidkiService
import com.faceoff.game.Game
import com.faceoff.game.Screen
import com.faceoff.ui.*

class FaceOffApp : Application() {
    val game by lazy { Game(this) }
}

class MainActivity : ComponentActivity() {
    private val game get() = (application as FaceOffApp).game

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        fastestDisplay()
        if (savedInstanceState == null) arrived(intent)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars()); systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val art = Art(this)
        setContent { CompositionLocalProvider(LocalArt provides art) { Root(game) } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); arrived(intent) }

    /** A card or a kite opened from another app, as a faceoff: address. */
    private fun arrived(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) intent.dataString?.takeIf { it.length < 4000 }?.let(game::arrive)
    }

    /** Ask for the highest refresh rate this screen has at its current resolution. */
    private fun fastestDisplay() {
        @Suppress("DEPRECATION") val d = if (Build.VERSION.SDK_INT >= 30) display else windowManager.defaultDisplay
        val now = d?.mode ?: return
        val best = d.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }.maxByOrNull { it.refreshRate } ?: return
        window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId; preferredRefreshRate = best.refreshRate }
    }

    override fun onStart() {
        super.onStart()
        if (KhidkiService.running) KhidkiService.stop(this)      // the camera goes back to FaceOff
        game.background(false)
    }

    override fun onStop() { game.background(true); super.onStop() }
}

/** One screen at a time. The truck's shutter drops, the scene changes behind it, and it rolls up again. */
@Composable
private fun Root(game: Game) {
    var shown by remember { mutableStateOf(game.screen) }
    val shutter = remember { Animatable(0f) }
    LaunchedEffect(game.screen) {
        if (shown == game.screen) { if (shutter.value > 0f) shutter.animateTo(0f, tween(240, easing = FastOutLinearInEasing)); return@LaunchedEffect }
        if (motionOn) { shutter.animateTo(1f, tween(190, easing = LinearOutSlowInEasing)); shown = game.screen; withFrameNanos { }; withFrameNanos { }; shutter.animateTo(0f, tween(260, easing = FastOutLinearInEasing)) }
        else shown = game.screen
    }
    BackHandler(game.screen != Screen.ATTRACT) { if (!game.stepBack()) game.go(Screen.ATTRACT) }
    Box(Modifier.fillMaxSize()) {
        when (shown) {
            Screen.ATTRACT -> AttractScreen(game)
            Screen.TEACH -> TeachScreen(game)
            Screen.RACE -> RaceScreen(game)
            Screen.REWIND -> RewindScreen(game)
            Screen.TUNE -> TuneScreen(game)
            Screen.RESULTS -> ResultsScreen(game)
            Screen.ROAR -> RoarScreen(game)
            Screen.GARAGE -> GarageScreen(game)
            Screen.TALK -> AwaazScreen(game)
            Screen.LOCK -> TaalaScreen(game)
            Screen.HASNA -> HasnaScreen(game)
            Screen.PATANG -> PatangScreen(game)
            Screen.KHIDKI -> KhidkiScreen(game)
            Screen.KAUNSA -> KaunsaScreen(game)
            Screen.CARD -> CardScreen(game)
            Screen.ROOM -> RoomScreen(game)
            Screen.KATI -> KatiScreen(game)
            Screen.SHAKAL -> ShakalScreen(game)
        }
        Canvas(Modifier.fillMaxSize()) { if (shutter.value > 0f) rollShutter(shutter.value) }
    }
}

private fun DrawScope.rollShutter(p: Float) {
    val h = size.height * p; val slat = size.height / 11
    for (i in 0..10) {
        val y = h - size.height + i * slat
        if (y + slat < 0) continue
        drawRect(if (i % 2 == 0) Paints.Vermilion else lerp(Paints.Vermilion, Paints.Ink, 0.18f), Offset(0f, y), Size(size.width, slat))
        drawRect(Paints.Ink, Offset(0f, y + slat - 2.dp.toPx()), Size(size.width, 2.dp.toPx()))
    }
    if (h > size.height * 0.3f) for (i in 0..2) lotus(Offset(size.width * (0.2f + 0.3f * i), h - size.height * 0.5f), size.height * 0.17f, if (i == 1) Paints.Rani else Paints.Peacock)
    truckBand(h - 22.dp.toPx(), 22.dp.toPx(), Paints.Cobalt, Paints.Marigold)
}
