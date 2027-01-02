# Khidki: play any game with your face. Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A small floating window that stays on top of other games and turns head tilts, face movements and a shout into swipes and taps.

**Architecture:** A plain Kotlin rule class (`MoveBoard`) turns each camera frame into at most one body move. A controller (`Khidki`) maps that move to an action, both on the practice screen and while another game is open. A foreground service keeps the camera on, and the existing accessibility service draws the window and performs the swipes.

**Tech Stack:** Kotlin, Compose foundation, CameraX 1.5.3, MediaPipe face landmarker, Android AccessibilityService. No new libraries and no new downloads.

**Spec:** Part 1 of this file.

---

# Part 1: What we are building

## The idea

Khidki means window. It is a small painted window that floats over any game, and your painted mask looks out of it. Open shutters mean the camera is watching. Closed shutters mean the camera is off. Anyone can see which it is.

The name is a proposal. Changing it later means changing one word in the texts.

## What the player does

1. On the start screen, tap the painted window: **Khidki, play any game with your face**.
2. The Khidki screen shows their mask and a big arrow. They tilt, raise their eyebrows and open their mouth, and see the right arrow light up. **They practise before any game is open.**
3. First time only: a **Switch on** button opens Android's Accessibility page.
4. Tap **Open the window**. FaceOff steps back and the window floats over the home screen.
5. They open their game. The window says "Sit normally" for two seconds to learn their resting face. Then their face plays.
6. Tap the window to close its shutters. Tap again to open them. Opening FaceOff puts the window away.

## Where it goes in the app

| Place | Change |
|---|---|
| Start screen, bottom right | The painted window with its name. It replaces the wall text "Yahan poster lagana mana hai". A fifth poster would squeeze the other four |
| New Khidki screen | Practice, controls, setup and the **Open the window** button |
| Garage | The old real-game panel goes. The switch stays, renamed "Khidki, play any game" |

The four games, Awaaz and the race do not change.

## Controls

| Movement | Swipe games (like Subway Surfers) | One-tap games (like Dino) |
|---|---|---|
| Tilt head left / right | Swipe left / right | Nothing |
| Raise eyebrows | Swipe up | Tap |
| Open mouth wide | Swipe down | Nothing |
| Shout (off until chosen) | Double tap | Nothing |

Tapping a row on the screen changes its action. Pout, smile and the movement taught in the race can also be given an action. **Head tilt** can be swapped for **body lean**, where the player leans their whole upper body. Tilt is the default because the eyes stay on the game.

## The floating window

| State | What it shows | Camera |
|---|---|---|
| Learning | Half-open shutters, "Sit normally", 2, 1 | On |
| Watching | The live mask. An arrow flashes for each action sent | On |
| No face | Empty frame, "Come closer" | On |
| Closed | Shutters shut, with **Controls** and **Stop** below | Off |
| Trouble | Shutters shut, "Camera is busy" | Off |

- It is 92 x 108 dp, starts at the top left, and can be dragged anywhere. It remembers its place.
- It is the only part of the screen that takes touches, so the player's finger still works in the game.
- In one-tap games a round marker shows where taps land. It can be dragged only while the shutters are closed.

## Limits, stated plainly

- **Good for** swipe and one-tap games played offline. **Not for** joystick shooters: Android cancels the player's own finger whenever an app sends a gesture, so the two can't be used together.
- **No full-body moves** such as raised arms. They need another model and a player standing far back.
- **No spoken words.** Only loudness is measured.
- Automatic input can break the rules of online games. The screen says "Use offline games".
- **Never say nobody has done this.** Google's Project Gameface already moves a cursor on Android with the face. What is ours: practice before play, a movement the app learned from you, and a window that shows when the camera is off.

## Order and safety

The freeze is today, Saturday 2 January, 6 PM.

| Gate | Must be true | If not |
|---|---|---|
| 1, after Task 4 | Four swipes work in the real game on the test phone | Ship one-tap games only |
| 2, after Task 7 | Ten minutes of play with no crash, and the four games still work | Fix that before anything else |
| 3, after Task 8 | Works on the iQOO | Show it on the test phone |
| Freeze, 6 PM | Gates 1 and 2 passed | Turn the switch off. The start screen then looks as it does today |

Each task is committed on its own, so the last good version is always one step back.

---

# Part 2: How it gets built

## Global Constraints

- minSdk 28, targetSdk 36, arm64, Compose foundation only, no new dependency, no download.
- Nothing is read from the other app: `canRetrieveWindowContent` stays `false`.
- No picture or sound is saved or sent. The diary holds move names and timings only.
- Delays shown or logged are measured, never estimated.
- Keep the class name `com.faceoff.extras.TapService` and the flag name `REAL_GAME`. Renaming them would switch off the Accessibility setting and the saved switch on phones that already have them.
- Words on screen: short, plain, one instruction at a time. Body text at least 14 sp, touch targets at least 48 dp.
- Commits follow the user's CLAUDE.md: their identity, no Claude attribution.
- Test, build and count with `zsh <scratchpad>/b.sh`, expected `exit 0` and `0 failures`. Today's count is 101 tests.

## Review Focus

1. **Phone held upright.** Most swipe games are portrait. `FaceTracker` reports a 4:3 picture even when it is 3:4, so head angles and the mask would be wrong. Tested in Task 1.
2. **Talking or laughing while playing.** A half-open mouth must not swipe down. Tested in Task 2.
3. **Face leaves and comes back.** No action may fire on return. Tested in Task 2.
4. **Slow slouching over minutes.** The resting position must follow, without swallowing a real slow tilt. Tested in Task 2.
5. **Loud game music.** It must not count as shouting. Tested in Task 6.

## Files

| File | Job |
|---|---|
| `core/MoveBoard.kt` (new) | Head pose, resting position, and which move just happened |
| `core/Touches.kt` (new) | Turns an action into finger paths that avoid the window |
| `core/ShoutGate.kt` (new) | Repeating shout detector over changing background noise |
| `game/Khidki.kt` (new) | State, controls map, saving, diary lines |
| `input/ShoutMic.kt` (new) | Microphone loop for the shout |
| `extras/TapService.kt` (new, moved from `RealGame.kt`) | Performs gestures, hosts window and marker |
| `extras/KhidkiService.kt` (new, replaces `RealGameService`) | Foreground camera service |
| `extras/KhidkiWindow.kt` (new) | The floating view and the tap marker |
| `ui/KhidkiPainter.kt` (new) | Draws the window. Used by the start screen, the screen and the floating view |
| `ui/KhidkiScreen.kt` (new) | Practice, controls and setup |
| `extras/RealGame.kt` | Deleted once its parts have moved |
| `FaceTracker.kt`, `Game.kt`, `Attract.kt`, `GarageScreen.kt`, `Flags.kt`, `MainActivity.kt`, `AndroidManifest.xml`, `res/values/styles.xml`, `README.md` | Small changes |

Paths are under `app/src/main/java/com/faceoff/`. Tests go in `app/src/test/java/com/faceoff/core/`.

---

### Task 1: Head pose, correct in both directions

**Files:** Create `core/MoveBoard.kt`. Modify `input/FaceTracker.kt`. Test `core/MoveBoardTest.kt`.

**Interfaces:**
- Produces: `class Pose(val tilt: Float, val x: Float, val eyes: Float)` and `fun poseOf(points: FloatArray, aspect: Float): Pose?`. `tilt` is in degrees and positive when the top of the head moves to the player's left. `x` is the nose and `eyes` the distance between the outer eye corners, both in picture heights.

- [ ] **Step 1: Write the failing tests**

```kotlin
/** Eyes 0.2 picture heights apart, turned by [deg], in a picture of this shape. Points are mirrored, as FaceTracker gives them. */
fun head(deg: Float, aspect: Float, x: Float = 0.5f): FloatArray {
    val p = FloatArray(478 * 2); val a = Math.toRadians(deg.toDouble())
    val dx = (0.1 * cos(a)).toFloat() / aspect; val dy = (0.1 * sin(a)).toFloat()
    p[33 * 2] = x + dx; p[33 * 2 + 1] = 0.5f - dy        // the player's right eye
    p[263 * 2] = x - dx; p[263 * 2 + 1] = 0.5f + dy      // the player's left eye
    p[1 * 2] = x; p[1 * 2 + 1] = 0.55f
    return p
}
@Test fun tiltIsTheSameUprightAndSideways() {
    for (aspect in listOf(4f / 3f, 3f / 4f)) for (deg in listOf(-20f, 0f, 20f))
        assertEquals(deg, poseOf(head(deg, aspect), aspect)!!.tilt, 0.1f)
}
@Test fun noPointsNoPose() = assertNull(poseOf(FloatArray(10), 1f))
```

- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*MoveBoardTest'`. Expected: fails to compile, `poseOf` not found.
- [ ] **Step 3: Implement** `poseOf`: `tilt = atan2(y263 - y33, (x33 - x263) * aspect)` in degrees, and `null` under 478 points or when `eyes < 0.01`.
- [ ] **Step 4: Fix `FaceTracker`.** Add `@Volatile private var aspect = 4f / 3f`, set it in `analyse` from the rotated bitmap's `width / height`, and pass it to `SeatFace` in place of the fixed `4f / 3f`.
- [ ] **Step 5: Run** `b.sh`. Expected: 103 tests, 0 failures. In landscape the value is still 4/3, so the existing games are unaffected.
- [ ] **Step 6: Commit** "Measure the picture's real shape, and read head tilt from it".

### Task 2: Which move just happened

**Files:** Modify `core/MoveBoard.kt`. Test `core/MoveBoardTest.kt`.

**Interfaces:**
- Consumes: `Pose`; the existing `Detector`, `Settings`, `Sample`, `OneEuro`, `SteadyReturn`, `smileOf`.
- Produces:

```kotlin
enum class BodyMove(val say: String, val short: String) {
    TILT_LEFT("Tilt your head left", "Head left"), TILT_RIGHT("Tilt your head right", "Head right"),
    LEAN_LEFT("Lean left", "Lean left"), LEAN_RIGHT("Lean right", "Lean right"),
    BROWS("Raise your eyebrows", "Brows up"), MOUTH("Open your mouth wide", "Mouth open"),
    POUT("Push your lips out", "Pout"), SMILE("Smile", "Smile"),
    TAUGHT("Do your own movement", "My move"), SHOUT("Shout", "Shout") }
enum class Firm(val on: Float) { EASY(0.45f), NORMAL(0.6f), FIRM(0.8f) }
class MoveBoard(val moves: Set<BodyMove>, firm: Firm, taught: Settings) {
    val ready: Boolean                       // true once REST_MS of resting face has been seen
    val restLeftMs: Long
    fun level(m: BodyMove): Float            // 0 at rest, 1 a full movement
    /** seen = null when there is no face. Returns at most one move per frame. */
    fun push(t: Long, seen: Pose?, shapes: FloatArray, taughtLevel: Float): BodyMove?
    companion object { const val REST_MS = 2000L; const val GAP_MS = 200L; const val BACK_MS = 400L }
}
```

**Rules:**
- A full movement (level 1) is: tilt 18 degrees; lean one eye distance; brows, pout and smile 0.45 above rest; mouth 0.70 above rest.
- Signals: brows = max of 3, 4, 5. Mouth = 25. Pout = max of 32, 38. Smile = `smileOf`.
- Each move in `moves` has its own `OneEuro` and `Detector(Settings(firm.on, leadMs = 40))`. `TAUGHT` uses the `taught` settings. `SHOUT` is never returned here.
- If several fire in one frame, the one furthest past its threshold wins. For `GAP_MS` after any move, other moves are swallowed and must relax before they count.
- The resting value drifts towards the live value only while that level is between -0.3 and 0.3, with a 6 second time constant.
- After the face has been missing, nothing fires until `SteadyReturn(BACK_MS)` is satisfied.

- [ ] **Step 1: Write the failing tests.** `Rig` is a small helper in the test file: it feeds frames every 33 ms to a board and collects the moves with their times.

```kotlin
@Test fun tiltLeftIsOneSwipeNotMany()     // rest 2 s, 20 degrees held 2 s -> exactly [TILT_LEFT]
@Test fun tiltThereAndBackIsNotTwoMoves() // 20 degrees, back to 0 with a 5 degree overshoot -> [TILT_LEFT]
@Test fun aTiltIsCaughtQuickly()          // 0 to 20 degrees in 200 ms at 30 fps -> fires within 200 ms of the start
@Test fun nothingFiresWhileLearningRest() // 20 degrees during the first 2 s -> []
@Test fun talkingIsNotAnOpenMouth()       // signal 25 wobbling 0.05..0.35 for 10 s -> []
@Test fun aWideMouthIs()                  // signal 25 to 0.75 -> [MOUTH]
@Test fun comingBackIntoViewIsNotAMove()  // face missing 1 s, returns already tilted 20 degrees and stays -> []
@Test fun slowSlouchingIsFollowed()       // tilt drifts 0 to 12 degrees over 60 s -> []; then 20 degrees more -> one move
@Test fun aSlowRealTiltStillCounts()      // 0 to 20 degrees over 1.5 s -> [TILT_LEFT]
@Test fun twoMovesAtOnceGiveOne()         // brows 0.9 and mouth 0.5 in the same frame -> [BROWS]
@Test fun onlyChosenMovesCount()          // board of {BROWS}, tilt 20 degrees -> []
```

"Comes back tilted and stays" must return nothing, so after a gap every detector starts disarmed. Add `fun disarm() { armed = false }` to `Detector`. Nothing in the race calls it. Use it also to swallow moves during `GAP_MS`.

- [ ] **Step 2: Run** the test class. Expected: fails to compile.
- [ ] **Step 3: Implement** `MoveBoard` to the rules above.
- [ ] **Step 4: Run** `b.sh`. Expected: 114 tests, 0 failures, including the race's golden tests unchanged.
- [ ] **Step 5: Commit** "Tell head tilts, leans and face moves apart".

### Task 3: Actions, finger paths and the controls map

**Files:** Create `core/Touches.kt`, `game/Khidki.kt`. Modify `Game.kt`. Test `core/TouchesTest.kt`.

**Interfaces:**
- Produces:

```kotlin
enum class Act(val label: String) { NONE("Nothing"), LEFT("Swipe left"), RIGHT("Swipe right"), UP("Swipe up"), DOWN("Swipe down"), TAP("Tap"), DOUBLE("Double tap") }
class Touch(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val startMs: Long, val ms: Long)
class Area(val left: Float, val top: Float, val right: Float, val bottom: Float)
/** [spot] is the tap marker's centre. No touch may start inside [window]. */
fun touchesFor(act: Act, w: Float, h: Float, spot: Pair<Float, Float>?, window: Area?): List<Touch>

class Controls(val map: Map<BodyMove, Act>, val firm: Firm) {
    fun encode(): String
    companion object { val SWIPES: Controls; val ONE_TAP: Controls; fun decode(s: String?): Controls }   // unknown text -> SWIPES
}
class Khidki(private val game: Game) {
    enum class Phase { CLOSED, LEARNING, WATCHING, NO_FACE, TROUBLE }
    var phase: Phase; var controls: Controls     // Compose state; setting controls saves them
    var lastAct: Act; var lastActAt: Long
    val board: MoveBoard
    var send: ((Act) -> Unit)?                   // null on the practice screen, TapService while floating
    fun open(); fun close(); fun frame(f: FaceFrame); fun shout()
}
```

**Values:** swipe length 0.28 of the shorter side, 70 ms, centred at 50% across and 58% down. If the start falls inside `window`, move the whole swipe to the nearest free place with a 24 px margin, still on screen. Tap 40 ms. Double tap: 40 ms touches starting at 0 and 120 ms, so it ends at 160 ms, inside `GAP_MS`.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun swipesGoTheRightWay()          // LEFT: x1 < x0, y same. UP: y1 < y0, x same. And so on, portrait and landscape
@Test fun swipesNeverStartUnderTheWindow()  // window placed on a 10 x 10 grid over 1080 x 2400 and 2400 x 1080, all four swipes
@Test fun swipesStayOnScreen()           // same grid: every coordinate within 0..w, 0..h and 5% away from the edges
@Test fun aGestureEndsBeforeTheNextCanStart()  // every act: startMs + ms <= MoveBoard.GAP_MS - 20
@Test fun tapsLandOnTheMarker()          // TAP at the spot; with no spot, the centre
@Test fun controlsSurviveSaving()        // decode(encode()) equal for SWIPES and ONE_TAP; decode("rubbish") is SWIPES
```

The third test protects against Android's own rule: a new gesture cancels one still in progress.

- [ ] **Step 2: Run.** Expected: fails to compile.
- [ ] **Step 3: Implement** both files. Save controls in the `khidki` shared preferences. In `Game.kt` add `val khidki = Khidki(this)`, `Screen.KHIDKI`, `fun window()` which seats one player, recalls the taught movement and goes to the screen, and a line in `onFaces` that calls `khidki.frame(frame)` when that screen is showing.
- [ ] **Step 4:** Each action sent writes one diary line: `Khidki: BROWS -> UP, 142 ms after the camera saw it, camera 24 fps`. The time is now minus the frame's `captureMs`.
- [ ] **Step 5: Run** `b.sh`. Expected: 120 tests, 0 failures.
- [ ] **Step 6: Commit** "Turn body moves into swipes and taps".

### Task 4: Play a real game (Gate 1)

The riskiest part comes before the pretty part. This task uses a plain window.

**Files:** Create `extras/TapService.kt`, `extras/KhidkiService.kt`, `extras/KhidkiWindow.kt`. Delete `extras/RealGame.kt`. Modify `MainActivity.kt`, `GarageScreen.kt`, `AndroidManifest.xml`, `res/values/styles.xml`.

**Interfaces:**
- Produces: `TapService.instance?.perform(act: Act)`, `showWindow()`, `hideWindow()`; `KhidkiService.start(context)`, `stop(context)`, `running`.

- [ ] **Step 1:** `perform` builds a `GestureDescription` from `touchesFor` and dispatches it. Use the full screen size from `WindowManager.maximumWindowMetrics` (API 30 and up) or `getRealMetrics`. Log cancelled gestures to the diary.
- [ ] **Step 2:** `KhidkiService` replaces `RealGameService` with the same start, notification and stop. It sets `tracker.onFrame = khidki::frame` and `khidki.send = { TapService.instance?.perform(it) }`, and restores both in `onDestroy`.
- [ ] **Step 3:** `KhidkiWindow` is a `View` in a `TYPE_ACCESSIBILITY_OVERLAY`, not focusable, draggable, and kept on screen after rotation. A tap closes or opens it. For now it draws a box, the phase and the last arrow. The tap marker ignores touches except while closed.
- [ ] **Step 4:** Manifest: replace the service entry. Update `tap_about` to: "Swipes or taps in your game when you make the movement you chose. It does not read what is on your screen."
- [ ] **Step 5:** Temporary **Open the window** button in the Garage, in the old panel's place.
- [ ] **Step 6: Run** `b.sh`, install, and have the user switch on Accessibility.
- [ ] **Step 7: Gate 1, the user plays.** They install the game themselves. In three runs, each of the four directions must work at least 8 times out of 10 deliberate tries. Read delays and cancelled gestures from `play.txt`. Change lengths and thresholds only from those numbers.
- [ ] **Step 8: Commit** "Play other games with head and face".

### Task 5: The painted window

**Files:** Create `ui/KhidkiPainter.kt`. Modify `extras/KhidkiWindow.kt`.

**Interfaces:**
- Consumes: `MaskPainter`, `Art`, `Paints`, and `CanvasDrawScope` as `Reel.kt` already uses it. No Compose view runs inside the service.
- Produces: `fun DrawScope.khidki(into: Rect, open: Float, glow: Float, act: Act, flash: Float, mask: DrawScope.(Rect) -> Unit)`. `open` runs from 0 (shut) to 1.

- [ ] **Step 1:** Draw it in truck-art style: cobalt wooden frame, marigold sill with two lotuses, vermilion shutters with slats that swing open, night blue inside. The frame lights up marigold for 250 ms with a large arrow when an action is sent.
- [ ] **Step 2:** Wire the five states from Part 1. **Controls** and **Stop** appear only when shut, 48 dp each. Shutters swing in 220 ms, or switch at once when the phone's animations are off.
- [ ] **Step 3:** Redraw only when a frame arrives or something moves, so a shut window costs nothing.
- [ ] **Step 4:** Shut the window and stop the camera on `ACTION_SCREEN_OFF`. If no camera frame arrives for 2 seconds while open, go to Trouble.
- [ ] **Step 5:** Save the position per orientation.
- [ ] **Step 6:** Check all five states over a light and a dark background in screenshots. Commit "Paint the floating window".

### Task 6: Shouting as a button

**Files:** Create `core/ShoutGate.kt`, `input/ShoutMic.kt`. Modify `KhidkiService.kt`, `AndroidManifest.xml`. Test `core/ShoutGateTest.kt`.

**Interfaces:**
- Produces: `class ShoutGate { fun push(tMs: Long, db: Double): Boolean }` and `class ShoutMic { fun start(onShout: () -> Unit); fun stop() }`.

**Rules:** background follows the sound with a 3 second time constant, and only while not shouting. A shout is 12 dB above it and at least 62 dB for 120 ms. It counts again after 150 ms below background + 6 dB. Sound that stays loud for 1500 ms is the new background.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun aShoutCountsOnce()            // 45 dB, then 75 dB for 600 ms -> 1
@Test fun threeShoutsCountThreeTimes()  // 300 ms shouts, 400 ms apart -> 3
@Test fun steadyMusicNeverCounts()      // 70 dB +/- 3 dB from the start for 30 s -> 0
@Test fun musicStartingCountsAtMostOnce()  // 45 dB, then 72 dB for 30 s -> at most 1
@Test fun aShoutOverMusicCounts()       // 65 dB music, 80 dB for 300 ms -> 1
@Test fun aClapDoesNot()                // 85 dB for 60 ms -> 0
```

- [ ] **Step 2: Run.** Expected: fails to compile. Then implement and run `b.sh`. Expected: 126 tests, 0 failures.
- [ ] **Step 3:** `ShoutMic` copies the recording loop from `RoomMic` (16 kHz, 20 ms blocks). Leave `RoomMic` alone: Room Roar works, and the demo is tomorrow.
- [ ] **Step 4:** Add `FOREGROUND_SERVICE_MICROPHONE` and `foregroundServiceType="camera|microphone"`. Ask Android for the microphone type only when a shout has an action and permission was given. Otherwise start with the camera alone.
- [ ] **Step 5:** Commit "Use a shout as a button".

If time is short, skip this task. Shout is off by default and nothing else needs it.

### Task 7: The Khidki screen and its place in the app (Gate 2)

**Files:** Create `ui/KhidkiScreen.kt`. Modify `ui/Attract.kt`, `ui/GarageScreen.kt`, `Flags.kt`, `MainActivity.kt`, `Game.kt`.

```
+--------------------------------------------------------------------+
| Khidki                                                      [Done] |
|  +----------------+   [Swipe games] [One-tap games]                |
|  |   your mask    |   Tilt head left          Swipe left           |
|  |  in the window |   Tilt head right         Swipe right          |
|  |                |   Raise your eyebrows     Swipe up             |
|  |   big arrow    |   Open your mouth wide    Swipe down           |
|  +----------------+   Shout                   Nothing              |
|  Try each one here    More moves                                   |
|                       Steer by: head / body    Feel: easy / firm   |
|  Use offline games.                       [ Open the window ]      |
+--------------------------------------------------------------------+
```

- [ ] **Step 1: The screen.** The left side practises live through the same `Khidki.frame`, so what works here works in the game. Each row has a level bar that fills with the movement. Tapping a row steps through the actions. Start the tracker in `LaunchedEffect(KhidkiService.running)`, so that the service shutting down can't switch off the camera the screen has just started.
- [ ] **Step 2: One button that always says the next step**, in this order: "Use the camera", "Use the microphone" (only if shout has an action), "Switch on in Accessibility", "Open the window". After the last one call `moveTaskToBack(true)`. Under the Accessibility step, in small text: "If Android says it's restricted: FaceOff's app info, three dots, Allow restricted settings."
- [ ] **Step 3: Start screen.** Draw the window with `khidki(...)` at the bottom right, about 290 x 64 dp, with the words "Khidki" and "Play any game with your face". Its shutters open and a mask peeks out every few seconds. With the switch off, the old wall text comes back.
- [ ] **Step 4: Garage and flag.** Remove the temporary button and the old panel. Rename the flag: title "Khidki, play any game", detail "A floating window turns your face into swipes".
- [ ] **Step 5: Screen readers.** Every row reads as "Raise your eyebrows, swipe up". The floating window reads as "FaceOff window, watching" or "closed".
- [ ] **Step 6: Run** `b.sh`. Look at the start screen with the switch on and off, the Khidki screen, and each setup step.
- [ ] **Step 7: Gate 2.** Ten minutes of play. Then play Race, Hasna Mana Hai, Patang and Taala once each, coming straight from an open window, to prove the camera is handed back.
- [ ] **Step 8: Commit** "Give Khidki its own screen and a place on the wall".

### Task 8: The iQOO, the README and the finish (Gate 3)

**Files:** Modify `README.md`.

- [ ] **Step 1:** On the iQOO: install, Accessibility, and in Battery settings allow FaceOff high background power use. These phones are known for closing background apps.
- [ ] **Step 2:** Run the test list below on the iQOO.
- [ ] **Step 3:** README: a Khidki section with real measured delays, the microphone service permission, the Gameface credit, and the limits from Part 1. Remove the old real-game text.
- [ ] **Step 4:** `b.sh`, commit "Document Khidki", push.

---

# Part 3: The tests we do together

One person, phone upright on a stand, good light, notifications off.

| # | Do this | Passes when |
|---|---|---|
| 1 | On the Khidki screen, do each movement 10 times | At least 9 of 10 light the right arrow |
| 2 | Sit and talk for a minute | No arrow lights |
| 3 | Play three runs of the swipe game | Each direction works at least 8 times out of 10 |
| 4 | Put the window in the middle of the screen and play | Swipes still reach the game |
| 5 | Look away, walk off, come back | No swipe on return |
| 6 | Turn the phone sideways and back | The window stays on screen and still works |
| 7 | Close the shutters | The camera light goes off and nothing is sent |
| 8 | Lock the phone with the window open | The camera stops |
| 9 | Open the camera app, then return | "Camera is busy", then it works again after a tap |
| 10 | Play a one-tap game | Taps land on the marker |
| 11 | Shout 5 times with the game's music on | 5 double taps and no extra ones |
| 12 | Play for 10 minutes | No crash, and no slowdown you can feel |
| 13 | Open FaceOff and play all four games | Everything works as before |

Results are read from `play.txt` on the phone, not from memory.
