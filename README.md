# FaceOff

Four games you play with your face, on one phone, mostly two at a time. In the main one, a hurdle race, each player teaches the phone a movement their face can make, then uses it to jump. After a race, the phone replays your own movement against 68 settings and offers you one that fits better.

Everything runs on the phone. There is no account or server, and camera pictures are never saved or sent.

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

`FACEOFF_WRITE_GOLDEN=1` makes the tests rewrite their expected files. Use it only after changing the race rules on purpose.

## The demo, screen by screen

1. **Start:** tap the **Race** poster, then choose Face vs face, Face vs bot or Touch duel. Touch duel needs no camera.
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

Each feature has a switch in the **Garage** (bottom left of the start screen). Turn one off and the rest keeps working. The Garage also shows your test numbers, counted only from real face races saved on that phone.

## The other games

Each has a poster on the start screen and a switch in the Garage.

**Hasna Mana Hai** means "no laughing". The phone reads out jokes, both masks get sillier with each one, and the first player to smile loses. A smile is measured from that player's own resting face and has to last 200 ms, so a twitch doesn't count. If someone is close to smiling, the phone says so. Hiding pauses the game. Most jokes are written in [Jokes.kt](app/src/main/java/com/faceoff/voice/Jokes.kt), and up to two a game come from the language model. Two people or one can play. It needs the camera, so it has no touch version.

**Patang** is a kite fight. How far you move is how high your kite flies, measured against the biggest movement you made in a 7-second warm-up, so a small movement can fly as high as a big one. When the strings cross, the higher kite cuts the other, but touching the electric wire burns yours. First to three. Play with two faces, against the phone, or by touch.

Two people have played both by face. They found Patang fun and clear. They didn't find the first set of jokes funny, and the new set hasn't been tried yet.

**Taala** is a face lock for two people. One person pulls a secret face twice, and it becomes the lock. The other sees only the painted mask doing it and gets three tries to copy it. The match is measured from each person's own relaxed face, so two different faces can be compared. The secret is kept in memory and forgotten when you leave. It is a game, not security. The bar is 60%. Between two people, a good copy scored 65% and another 88%, a weak copy 46% and a wrong face 42%. That is four tries by one pair, so expect to adjust it.

## Awaaz

**Awaaz** speaks for you. Four words light up in turn, and the taught movement says the lit one aloud. It uses the last movement taught in the first seat and the setting auto-tune found for it, so the race doubles as the setup. Words can also be tapped. It has not been tried with anyone who needs it, so don't claim that it helps patients.

It is a button at the bottom of the start screen.

## Khidki: play other games with your face

Khidki means window. It floats over another game and turns your moves into swipes and taps. Open shutters mean the camera is on. Tap the window to shut it, which turns the camera off.

| Move | Swipe games | One-tap games |
|---|---|---|
| Tilt your head left or right | Swipe left or right | |
| Raise your eyebrows | Swipe up | Tap |
| Open your mouth wide | Swipe down | |
| Shout | Nothing until you choose | Nothing until you choose |

Tap the window at the bottom right of the start screen, practise the moves, then tap **Open the window**. The first time, Android asks you to switch on FaceOff under Accessibility. If it says the setting is restricted, open FaceOff's app info, tap the three dots, then **Allow restricted settings**. On vivo and iQOO phones, also allow high background power use for FaceOff in the battery settings.

It suits swipe and one-tap games played offline. Joystick games won't work, because Android cancels the player's own finger whenever an app sends a swipe. Online games may not allow automatic input.

Google's Project Gameface already moves a pointer on Android with the face, so don't call this a first.

It has passed its automatic tests but has not been tried in a real game yet.

## Testing with people

Khidki, Hasna Mana Hai, Patang and Taala write their scores and timings to a text file on the phone. It holds no pictures, sound or names:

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
| Notifications, camera and microphone service | Keeps Khidki running while another game is open |
| Accessibility (you switch it on yourself) | Lets Khidki swipe and tap in another game. It reads nothing from the screen |

MediaPipe's usage-reporting services are removed in the manifest.

The libraries also add a few background-work permissions of their own (network state, wake lock, start on boot, data sync). FaceOff's own code doesn't use them.

## Where things are

| Folder | What is in it |
|---|---|
| `core/` | Race rules, detector, tuner and movement learner. Plain Kotlin, no Android |
| `input/` | Camera, face tracking and microphone |
| `game/` | Screen flow and the live race |
| `replay/` | Saved races and test numbers |
| `voice/` | Commentary, sound effects and the language model |
| `extras/` | Reel, phone swarm and Khidki's floating window |
| `ui/` | Every screen, drawn in code |

`FaceOffCore.kt` is the original file with a package line added. `FaceOffLab.kt` also has a few values made public so the app can save a taught movement.

The fonts are Shrikhand and Baloo 2, under the SIL Open Font License. The licences are in `docs/licenses/`.
