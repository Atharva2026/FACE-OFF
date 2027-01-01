package com.faceoff.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.faceoff.Flag
import com.faceoff.core.scoreOf
import com.faceoff.extras.RealGameService
import com.faceoff.extras.TapService
import com.faceoff.game.Game
import com.faceoff.game.Screen
import com.faceoff.replay.Field
import com.faceoff.replay.FieldNumbers
import com.faceoff.replay.RaceStore
import com.faceoff.voice.LINES
import com.faceoff.voice.Narrator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

private class Report(val before: FieldNumbers, val after: FieldNumbers, val off: FieldNumbers, val on: FieldNumbers)

/** For the team, not the players: switches, saved races and real numbers. */
@Composable
fun GarageScreen(game: Game) {
    var races by remember { mutableStateOf<List<RaceStore.Saved>?>(null) }
    var report by remember { mutableStateOf<Report?>(null) }
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(version) {
        val all = withContext(Dispatchers.IO) { game.store.all() }
        races = all
        report = withContext(Dispatchers.Default) { Report(Field.before(all), Field.afterTuning(all), Field.earlyFire(all, 0), Field.earlyFire(all, 80)) }
    }
    Backdrop(Paints.Peacock, lerp(Paints.Peacock, Paints.Ink, 0.14f)) {
        Column(Modifier.fillMaxSize().safe()) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Sign("Garage", size = 38.sp, color = Paints.Marigold)
                PlateButton("Done", size = 19.sp, modifier = Modifier.height(54.dp)) { game.go(Screen.ATTRACT) }
            }
            Row(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 10.dp, end = 8.dp), Arrangement.spacedBy(16.dp)) {
                Panel(Modifier.weight(0.9f), pad = 14.dp) {
                    Txt("Feature switches", size = 21.sp, bold = true)
                    for (f in Flag.entries) HeadlampSwitch(f.title, f.detail, game.flags[f]) { game.flags[f] = it; if (f == Flag.AI && it) game.narrator.load() }
                }
                Column(Modifier.weight(1.1f), Arrangement.spacedBy(16.dp)) {
                    Panel(Modifier.fillMaxWidth(), band = Paints.Rani, pad = 14.dp) { Numbers(report) }
                    Panel(Modifier.fillMaxWidth(), band = Paints.Cobalt, pad = 14.dp) { Saved(game, races) { game.store.clear(); version++ } }
                    Panel(Modifier.fillMaxWidth(), band = Paints.Parrot, pad = 14.dp) { Model(game) }
                    if (game.flags[Flag.REAL_GAME]) Panel(Modifier.fillMaxWidth(), band = Paints.Marigold, pad = 14.dp) { RealGame(game) }
                }
            }
        }
    }
}

@Composable
private fun Numbers(r: Report?) {
    Txt("Test numbers", size = 21.sp, bold = true)
    if (r == null) { Txt("Counting"); return }
    if (r.before.lanes == 0) { Txt("Nothing yet. Race with a face, tune, then play the rematch. Only real face races count here."); return }
    @Composable fun line(name: String, n: FieldNumbers, strong: Boolean = false) = Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Txt(name, Modifier.weight(1f), size = 15.sp, bold = strong)
        for (v in listOf("${n.hurdles}", n.rate(n.cleared), n.rate(n.late), "${n.accidental}")) Txt(v, Modifier.width(66.dp), size = 15.sp, bold = true, align = TextAlign.End)
    }
    Row(Modifier.fillMaxWidth()) { Spacer(Modifier.weight(1f)); for (h in listOf("Hurdles", "Cleared", "Late", "Accidents")) Txt(h, Modifier.width(66.dp), size = 13.sp, align = TextAlign.End) }
    line("First race", r.before); line("Rematch, tuned", r.after)
    Txt("The same recordings, replayed", Modifier.padding(top = 8.dp), size = 15.sp, bold = true)
    line("Early-fire off", r.off); line("Early-fire 80 ms", r.on)
}

@Composable
private fun Saved(game: Game, races: List<RaceStore.Saved>?, clear: () -> Unit) {
    var sure by remember { mutableStateOf(false) }
    Txt("Saved races", size = 21.sp, bold = true)
    if (races.isNullOrEmpty()) { Txt("Every race you finish is saved here as a movement signal. No video, no photos."); return }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    for (s in races.take(8)) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { game.open(s) }, verticalAlignment = Alignment.CenterVertically) {
        Txt("${fmt.format(Date(s.at))}${if (s.rematch) ", rematch" else ""}", Modifier.weight(1f), size = 15.sp)
        Txt(s.log.lanes.indices.joinToString(" – ") { "${s.log.scoreOf(it).cleared}" }, bold = true, size = 17.sp)
        Txt("Replay", Modifier.padding(start = 14.dp), bold = true, color = Paints.Rani)
    }
    if (races.size > 8) Txt("and ${races.size - 8} older", size = 14.sp)
    TextButton(if (sure) "Delete all ${races.size} races for good?" else "Delete all races") { if (sure) clear(); sure = !sure }
}

@Composable
private fun Model(game: Game) {
    val n = game.narrator
    Txt("Commentator", size = 21.sp, bold = true)
    Txt("${game.sound.clipsReady} of ${LINES.size} race calls are ready to play.", size = 15.sp)
    Txt(when (n.state) {
        Narrator.State.READY -> "${n.modelName} is loaded and ready with excuses."
        Narrator.State.LOADING -> "Loading ${n.modelName}. This takes a few seconds."
        Narrator.State.FAILED -> "${n.modelName} didn't load. Results show the facts without an excuse."
        Narrator.State.MISSING -> "No language model on this phone yet, so results show the facts without an excuse. Copy a .litertlm file to ${n.folder?.path}"
    }, size = 15.sp)
    if (n.state == Narrator.State.READY) {
        val scope = rememberCoroutineScope(); var line by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }
        TextButton(if (busy) "Thinking" else "Hear an excuse") { if (!busy) scope.launch { busy = true; line = n.excuse(true)?.let { "“$it.”\nMade up in ${n.lastMs} ms." } ?: "Nothing good enough this time."; busy = false } }
        line?.let { Txt(it, bold = true, size = 15.sp) }
    }
    if (n.state == Narrator.State.MISSING || n.state == Narrator.State.FAILED) TextButton("Look again") { n.load() }
}

@Composable
private fun RealGame(game: Game) {
    val context = LocalContext.current
    val saved = remember { game.gestures.load(0) }
    Txt("Real-game mode", size = 21.sp, bold = true)
    Txt("For people who can't tap. Your movement taps the spot you choose in another app. Use it with simple offline games only.", size = 15.sp)
    fun camera() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (camera()) startReal(context, game) }
    when {
        saved == null -> Txt("Teach a movement in a race first.", Modifier.padding(top = 6.dp), bold = true)
        !TapService.connected -> {
            Txt("Step 1: switch on FaceOff under Accessibility. If Android says it's restricted, open FaceOff's app info, tap the three dots, then Allow restricted settings.", Modifier.padding(vertical = 6.dp), size = 15.sp)
            PlateButton("Open Accessibility", color = Paints.Cobalt, size = 18.sp) { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        RealGameService.running -> { Txt("Running with: ${game.players[0].movement}. Drag the round marker, then open your game.", Modifier.padding(vertical = 6.dp), bold = true); PlateButton("Stop", color = Paints.Vermilion, size = 18.sp) { RealGameService.stop(context) } }
        else -> { Txt("Ready with: ${saved.first}", Modifier.padding(vertical = 6.dp), bold = true); PlateButton("Start", size = 18.sp) {
            if (camera()) startReal(context, game) else ask.launch(if (android.os.Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.CAMERA, Manifest.permission.POST_NOTIFICATIONS) else arrayOf(Manifest.permission.CAMERA)) } }
    }
}

private fun startReal(context: Context, game: Game) {
    if (game.recall()) RealGameService.start(context)
}
