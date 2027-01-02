# FaceOff

FaceOff is a universal face and hand gesture controller for any Android game, with a set of party games built in. Its front door, **Play any game. Hands-free.**, opens Khidki: a small floating window that turns hand swipes, pinches, head tilts, facial moves, shouts and two-fist joysticks into touches for another app. No game needs to be changed.

The app runs entirely on the phone. There is no account or server, and camera pictures are never saved or sent. The Arcade behind the home screen also has a hurdle race where each player teaches the phone a movement their face can make, then uses it to jump; after a race the phone replays the movement against 68 settings and offers one that fits better. One game, Kati Patang, also has a web page so that a friend without the app can play.

The newest features pass their automatic tests, which cover the rules, hand gesture logic and file formats, but they haven't all been tried on a phone yet: hand gestures and the revised camera handling in Khidki, plus Kaunsa Muh, Kati Patang, Wahi Shakal, Ishara Card and Bina Taar. The same goes for the newest parts of Awaaz and Khidki: your own phrases, the letters board, and saved or shared setups.

The home screen is a dark, modern shell in English. The old poster wall is one tap away under **Arcade**.

## Build and install

You need JDK 17 or newer and the Android SDK with platform 36. Put the SDK path in `local.properties`:

```
sdk.dir=/Users/you/Library/Android/sdk
```

Then, with a phone connected and USB debugging on:

```bash
./gradlew :app:assembleRelease
```

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

The app needs Android 9 (API 28) or newer on a 64-bit ARM phone. MediaPipe 1.5 sets that minimum.

The release build is signed with this computer's debug key, which is fine for a demo and not accepted by the Play Store. An APK built on another computer has a different key, so uninstall the old one first. Uninstalling deletes saved races.

Run the tests with:

```bash
./gradlew :app:testDebugUnitTest
```

The web page has its own tests, which need Node 22 or newer:

```bash
node --test web/test/*.test.mjs
```

`FACEOFF_WRITE_GOLDEN=1` makes the tests rewrite their expected files. Use it only after changing the race rules on purpose.

## The demo, screen by screen

1. **Start:** on the home screen tap **Open Controller** to play another game, or **Race a friend** to choose Face vs face, Face vs bot or Touch duel. Touch duel needs no camera. **Arcade** opens the old poster wall with the party games, and **Garage** sits at the top right.
2. **Teach:** each half of the screen tells its own player what to do. The left player raises their eyebrows and the right player opens their mouth, and **Change** picks another movement or one of their own. They relax, do it three times on the drum, then say their name, so talking never makes them jump. The bar at the side follows their movement from the start. If the phone didn't see the movement it asked for, it says so.
3. **Race:** five hurdles. Move while the painted zone is under you.
4. **Rewind:** slow motion over the hurdle you hit, with your own movement drawn below. Drag to scrub.
5. **Tune:** every setting tried on your race. It never offers one that clears fewer hurdles than yours.
6. **Rematch:** three hurdles with the setting you accepted.
7. **Results:** scores, commentary, the loser's excuse from the AI, the real reason from the race log, and a 12-second video.
8. **Last hurdle:** the hall shouts for about a second without a break, or joins by QR code and taps. Keep the hall quiet while it says "Shh", because that is when it measures the room.

### Presenter controls

These areas are invisible. Press and hold them.

| Where | What it does |
|---|---|
| Top right, any screen | Moves the demo on to the next screen |
| Bottom left, last hurdle | Makes the truck jump. The screen does not credit the crowd for it |

If the camera fails or a face leaves the frame, the race pauses and offers touch instead.

Each feature has a switch in the **Garage** (top right of the home screen, or bottom left of the Arcade wall). Turn one off and the rest keeps working. The Garage also shows your test numbers, counted only from real face races saved on that phone.

## The other games

Each has a poster on the Arcade wall (from **Arcade** on the home screen) and a switch in the Garage. Swipe the posters sideways to see them all.

**Hasna Mana Hai** means "no laughing". The phone reads out jokes, both masks get sillier with each one, and the first player to smile loses. A smile is measured from that player's own resting face and has to last 200 ms, so a twitch doesn't count. If someone is close to smiling, the phone says so. Hiding pauses the game. Most jokes are written in [Jokes.kt](app/src/main/java/com/faceoff/voice/Jokes.kt), and up to two a game come from the language model. Two people or one can play. It needs the camera, so it has no touch version.

**Patang** is a kite fight. How far you move is how high your kite flies, measured against the biggest movement you made in a short warm-up, so a small movement can fly as high as a big one. When the strings cross, the higher kite cuts the other, but touching the electric wire burns yours. First to three. Play with two faces, against the phone, or by touch.

Two people have played both by face. They found Patang fun and clear. They didn't find the first set of jokes funny, and the new set hasn't been tried yet.

**Taala** is a face lock for two people. One person pulls a secret face twice, and it becomes the lock. The other sees only the painted mask doing it and gets three tries to copy it. The match is measured from each person's own relaxed face, so two different faces can be compared. The secret is kept in memory and forgotten when you leave. It is a game, not security. The bar is 60%. Between two people, a good copy scored 65% and another 88%, a weak copy 46% and a wrong face 42%. That is four tries by one pair, so expect to adjust it.

**Kaunsa Muh?** means "which face?". One secret face is the control, and nobody is told which. Players relax, copy six faces the phone asks for one at a time, then hunt for the secret one. The nearer you are, the higher your mask climbs towards a clay pot, and holding the right face breaks it. It only picks faces that everyone playing managed in the warm-up. If nobody finds it, the phone gives a hint about where on the face to look. Three rounds, and the last one usually wants two faces at once. One or two people can play. It needs the camera.

**Kati Patang** sends a kite to a friend. Fly five crossings alone, and the whole flight is packed into a link and a QR code. Your friend fights that exact flight, then can send one back. A friend with the app can scan the code without internet, and anyone else opens the link in a browser. A link is not proof against cheating.

**Wahi Shakal** means "the same face". Pick up to 100 photos at a time, then make a face, and the photo with the most similar expression comes forward. It compares expressions, not who people are. The photos are read on the phone, kept in memory and forgotten when the app closes.

## Awaaz

**Awaaz** speaks for you. Words light up in turn, and the taught movement says the lit one aloud. It uses the last movement taught in the first seat and the setting auto-tune found for it, so the race doubles as the setup. Words can also be tapped. It has not been tried with anyone who needs it, so don't claim that it helps patients.

It is a button at the bottom of the start screen.

**Edit** changes the words. The board holds up to eight phrases of 40 characters, such as "I need water" or a name. Each one is spoken once when you save it, so you hear how it sounds. Phrases in Hindi letters need a Hindi voice on the phone, and the app says so when there is none.

**Letters**, the last plate, spells anything else with the same movement. Pick a row, then a letter in it. If you wait, the rows come back. The top row guesses the word, starting with words from your own phrases. **Say it** speaks the sentence and **Keep it** puts it on the board.

Spelling is slow. At the middle speed one letter takes about 3 to 19 seconds. That is worked out from the timing of the lights, not measured with people.

## Ishara Card: a movement you can hand over

The movement taught on one phone becomes a card with a QR code. Another phone with FaceOff scans it, or reads a picture of it, and uses that movement in Awaaz straight away. The phone's own movement stays saved unless you choose to replace it. **Fit to me** adjusts a borrowed movement to a new face.

The card holds numbers that describe the movement, a few settings and an optional name. It holds no picture. Anyone who scans it can use the movement.

## Bina Taar: work a fan, a TV or a laptop

Bina Taar means "without a wire". Buttons light up in turn, and your taught movement presses the lit one. You can also tap them.

- **Fan and TV:** these use infrared, so the phone needs an infrared lamp. The app tries one remote after another while you watch. It knows some codes for Atomberg fans and for LG, Samsung, Sony, Panasonic, Toshiba and Philips TVs. Makers change codes between models, so none is certain to work. You can also type in an on/off code of the NEC kind, such as `20DF10EF`. There are no codes yet for Crompton, Orient or Havells fans.
- **Laptop:** the phone acts as a small Bluetooth keyboard with four keys: next, back, play and enter. The laptop needs nothing installed. Some phone makers switch this part of Android off, and then the app says so.

Infrared gets no answer, so the app says "Sent" and never that it worked.

## The Kati Patang web page

It lives in `web/` and needs no build step. To try it on this computer:

```bash
python3 -m http.server 8123 --bind 127.0.0.1 --directory web
```

Then open `http://localhost:8123`. Browsers allow the camera only on `localhost` or an HTTPS page. A finger works in place of a face.

It is online at <https://atharva2026.github.io/FACE-OFF/>, and links sent from the app open there. After changing anything in `web/`, run the **Kati Patang page** workflow from the Actions tab to publish it again. It never runs by itself.

The page loads MediaPipe's code from the jsDelivr CDN, so it needs internet. The camera picture is read in the browser and isn't saved or sent. The flight sits after the `#` in the link, and browsers don't send that part to the server.

`kite.js` repeats the rules in `KiteFight.kt`, `Flight.kt` and `Parcel.kt`. Both sides are tested against `web/test/example.json`, so change them together.

## Universal Controller (Khidki): play any game

Khidki means window. It is the universal controller behind **Open Controller**. It floats over another game and turns your hand and face moves into swipes, taps or held joysticks. In Phone mode it scrolls other apps too. Open shutters mean the camera is on. Tap the window to shut it, which turns the camera off.

The controller screen starts with **Hands** selected. Hold one hand up, palm to the camera. It works on its own without loading the face model, so it is quicker and keeps the phone cooler. Hand moves are counted in palm lengths and need a short rest between swipes, so moving the phone or a shaking hand does not fire a gesture.

| Hand move | What it sends |
|---|---|
| Swipe left, right, up or down | Swipe in that direction |
| Close the thumb and index finger together (pinch) | Tap |
| Open the hand again | Gets ready for the next gesture |

Swipe gestures can be set to Easy, Normal or Firm with **Feel**. **Setup check** on the controller screen shows camera permission, Accessibility, battery status and the iQOO/vivo settings that keep FaceOff running over a game.

Prefer your face? Choose **Face swipe** or **One tap**:

| Move | Swipe games | One-tap games |
|---|---|---|
| Tilt your head left or right | Swipe left or right | |
| Raise your eyebrows | Swipe up | Tap |
| Open your mouth wide | Swipe down | |
| Shout | Nothing until you choose | Nothing until you choose |

Tap **Open Controller** on the home screen, or the Khidki window at the bottom right of the Arcade wall, practise the moves, then tap **Open the window**. The first time, Android asks you to switch on FaceOff under Accessibility. If it says the setting is restricted, open FaceOff's app info, tap the three dots, then **Allow restricted settings**.

### If the window says "Camera is busy" or a face/hand is slow to appear

FaceOff now watches the camera state and tries to take the camera back by itself when another app is using it. It waits up to five seconds for the camera to start and, if pictures later stop, keeps retrying for four seconds (and binds the camera once more) before it gives up with a short reason in the window. If the phone froze FaceOff in the background while a game was in front, it notices the long gap on waking, does not count it as camera silence, and binds the camera again.

- On vivo and iQOO phones: allow high background power use for FaceOff and turn on Autostart. Allow FaceOff in Game Space / Ultra Game Mode and lock it in Recents. The **Setup check** tab explains this and can open battery settings.
- If a game says the camera is busy, the game itself may be using the camera for AR. Turn off the game's AR mode or set that game's Camera permission to **Don't allow** (App info → Permissions → Camera), and close other camera apps or screen recorders.
- FaceOff keeps its face and hand models warm between screens and asks the camera for 480×360 at 30 fps instead of rebuilding at 60 fps, which cuts startup waits and heat.
- In Hands mode only the hand model runs; face modes only load the face model. Two-fist Joysticks runs both.

Use it with offline games only. Online games may not allow automatic input, and some ban players for it.

### Games with two joysticks

For games like Mini Militia, choose **Joysticks**. Your hands stay in the air and nobody touches the screen.

| Move | In the game |
|---|---|
| Close your left fist and move it | Pushes the left stick |
| Close your right fist and move it | Pushes the right stick |
| Open a hand | Lets go of that stick |
| Open your mouth wide | Button 1 |
| Raise your eyebrows | Button 2 |

Practise first, then tap **Open the window** and open your game. Two rings and the button markers float over it. Drag each ring onto a joystick and tap it until it is as wide as the stick's circle. Drag the markers onto the buttons you want, then tap the window to start. Khidki remembers the places.

Stand the phone up so that the camera sees both hands. The middle of a stick is wherever you closed your fist, and a few centimetres is a full push.

Android drops an app's touches as soon as a real finger lands, so you can't mix your thumbs with Khidki. If that happens, open both hands and close them again. A hand that leaves the picture lets go by itself.

This joins many short touches into one long one, which Android allows. Some phones or games may not accept it. Miniclip, which makes Mini Militia, forbids unauthorised third-party software, so stay away from online matches.

### Phone mode: scroll without touching

Choose **Phone** to use Khidki outside games, such as reading or browsing.

| Move | On the phone |
|---|---|
| Tilt your head right | Scrolls down |
| Tilt your head left | Scrolls up |
| Raise your eyebrows | Back |
| Your own taught movement, or pushing your lips out | Home |

It uses your own movement for Home only when raising your eyebrows doesn't set it off too. Each tilt scrolls once. You can also set any move to recent apps, swipes or taps. Nothing taps until you choose it, so a stray face can't press a button. Some apps, such as banking ones, may block it. It can't pick items from a menu, because FaceOff doesn't read your screen.

Android's own Camera Switches does similar things, so don't call this a first either. Phone mode has passed its automatic tests but hasn't run on a phone yet.

### Save a setup for each game

**My setups** keeps the moves, how firm they must be, and where the rings and buttons stand. Set up a game once, give it a name, and pick it next time. Up to eight fit. While a setup is in use, whatever you change or drag is kept in it. Choosing Hands, Face swipe, One tap, Joysticks or Phone starts fresh and leaves the saved ones alone.

**Share** shows a setup as a QR code, or sends it as a picture. On the other phone, open **My setups** and tap **Scan a setup**. It lists every move and waits for a yes, then adds the setup next to the ones already there. If the setup uses a movement you taught, the code carries that movement too, with the name from your Ishara Card. Your friend's own movement stays as it is. On a screen of another shape the markers may need a small drag. Hands setups are saved and shared too: they carry the Hands kind but need no marker positions.

### What to know first

Google's Project Gameface already moves a pointer on Android with the face, so don't call this a first.

Khidki's hand gestures and camera recovery pass automatic tests (including swipe direction, pinch, drift and setup codes) but have not been tried in a real game on a phone yet. The hand tracking and the joysticks have not run on a phone at all.

## Testing with people

Every game except the race, along with Khidki and Bina Taar, writes its scores, timings or button presses to a text file on the phone. It holds no pictures, sound or names:

```
adb shell cat /sdcard/Android/data/com.faceoff/files/play.txt
```

## Things to add

**Recorded commentary.** The phone's own voice reads all the lines until you record them. Put each recording in `app/src/main/assets/clips/` as a WAV named after the line's id, such as `start_1.wav` or `crash_3.wav`, and rebuild. The ids and words are in [Lines.kt](app/src/main/java/com/faceoff/voice/Lines.kt): the name is the call in lower case plus its position in the list.

**The language model.** It makes up the losing player's excuse, such as "A parrot stole my samosas". Everything else on the results screen comes from the race log in written lines, because in tests this small model mixed up which player was late. Without a model there is no excuse, and nothing else changes. To add one, open FaceOff once, then copy a `.litertlm` file to the phone:

```bash
adb push model.litertlm /sdcard/Android/data/com.faceoff/files/models/
```

Then tap **Look again** in the Garage. The app uses the smallest model it finds and checks each excuse before showing it. One that fails is thrown away and asked for again, up to five times in eight seconds. Nobody waits for it: it appears when it's ready.

The one it was tested with is `qwen3_0.6b_nothink_q4_block32_ekv1280.litertlm` (347 MB, Apache 2.0) from [litert-community/Qwen3-0.6B-int4](https://huggingface.co/litert-community/Qwen3-0.6B-int4). The file is too big for this repository.

**Hear an excuse** in the Garage makes one on the spot and shows how long it took. Use it before a demo to check that the model is ready.

**Phone swarm.** Turn on this phone's hotspot first. Other phones join the hotspot, scan the code and tap together.

## Permissions

| Permission | Why |
|---|---|
| Camera | Reads face movement. Frames are measured, then thrown away |
| Microphone | Measures how loud the room or a shout is. Nothing is recorded |
| Internet | Only for the phone swarm, which serves a page over the phone's own hotspot |
| Infrared | Bina Taar sends remote control codes |
| Nearby devices (Bluetooth) | Bina Taar acts as a keyboard for a laptop |
| Notifications, camera and microphone service | Keeps Khidki running while another game is open |
| Accessibility (you switch it on yourself) | Lets Khidki swipe, scroll, tap and hold joysticks in another app, and go Back, Home or to recent apps. It reads nothing from the screen |

MediaPipe's usage-reporting services are removed in the manifest.

The libraries also add a few background-work permissions of their own (network state, wake lock, start on boot, data sync). FaceOff's own code doesn't use them.

## Where things are

| Folder | What is in it |
|---|---|
| `core/` | Race rules, detector, tuner and movement learner. Plain Kotlin, no Android |
| `input/` | Camera, face and hand tracking, QR reading, photos and microphone |
| `game/` | Screen flow and the live race |
| `replay/` | Saved races and test numbers |
| `voice/` | Commentary, sound effects and the language model |
| `extras/` | Reel, phone swarm, infrared, Bluetooth, sharing and Khidki's floating window |
| `ui/` | Every screen, drawn in code |

These are inside `app/src/main/java/com/faceoff/`. The web page is in `web/`.

`FaceOffCore.kt` is the original file with a package line added. `FaceOffLab.kt` also has a few values made public so the app can save a taught movement.

The face and hand models are Google's MediaPipe Face Landmarker and Hand Landmarker.

The fonts are Space Grotesk (home and controller shell), Shrikhand and Baloo 2, all under the SIL Open Font License. The licences are in `docs/licenses/`.
