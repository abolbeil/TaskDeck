# TaskDeck — APK Build & Verification Runbook

## Prerequisites
- JDK 17 or newer (21 tested), Android SDK with `platforms;android-36` and `build-tools;36.0.0`
- `local.properties` containing `sdk.dir=/path/to/Android/sdk` (Android Studio creates it automatically)

## 1. Command line

```bash
./gradlew assembleDebug
```
Output: `app/build/outputs/apk/debug/app-debug.apk` (package `com.visualtasks.deck.debug`, installs side by side with release).

```bash
./gradlew testDebugUnitTest
```
JVM unit tests (recurrence, time buckets, input sanitising). Report: `app/build/reports/tests/testDebugUnitTest/index.html`.

```bash
./gradlew connectedDebugAndroidTest
```
Room instrumented tests (`TaskDaoTest`) — needs a connected device or emulator.

```bash
./gradlew lintRelease
```

```bash
./gradlew assembleRelease
```
Output: `app/build/outputs/apk/release/app-release.apk` — minified, resource-shrunk, signed when `keystore.properties` exists.

### Release signing
Create a key once (keep it and the passwords safe — every future update must be signed with it):

```bash
keytool -genkeypair -v -keystore keystore/taskdeck-release.jks -storetype PKCS12 -alias taskdeck -keyalg RSA -keysize 4096 -validity 10000
```

Then create `keystore.properties` in the project root (gitignored):

```properties
storeFile=keystore/taskdeck-release.jks
storePassword=...
keyAlias=taskdeck
keyPassword=...
```

Without `keystore.properties` the release APK is unsigned; sign it manually:

```bash
$ANDROID_HOME/build-tools/36.0.0/apksigner sign --ks keystore/taskdeck-release.jks --out app-release-signed.apk app/build/outputs/apk/release/app-release-unsigned.apk
```

```bash
$ANDROID_HOME/build-tools/36.0.0/apksigner verify --verbose app/build/outputs/apk/release/app-release.apk
```

## 2. Android Studio
1. **File ▸ Open** the project folder; let Gradle sync.
2. **Build ▸ Build App Bundle(s) / APK(s) ▸ Build APK(s)** for debug.
3. **Build ▸ Generate Signed App Bundle / APK… ▸ APK**, choose/create the keystore, select `release`.
4. Run tests: right-click `app/src/test` ▸ *Run Tests*; `app/src/androidTest` with a device attached.

## 3. Install

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```
Or copy the APK to the phone, open it, and allow *Install unknown apps* for your browser/file manager.

## 4. Static verification

```bash
$ANDROID_HOME/build-tools/36.0.0/aapt2 dump permissions app/build/outputs/apk/release/app-release.apk
```
Must not list `android.permission.INTERNET`.

```bash
$ANDROID_HOME/build-tools/36.0.0/aapt2 dump badging app/build/outputs/apk/release/app-release.apk | grep -E "sdkVersion|targetSdk"
```

## 5. Runtime verification (device)

Memory footprint (open the deck, swipe through photo cards, then):

```bash
adb shell dumpsys meminfo com.visualtasks.deck
```
Check `TOTAL PSS` and `Graphics`; repeat after 50 swipes — it should plateau, not grow.

Frame pacing while swiping the deck:

```bash
adb shell dumpsys gfxinfo com.visualtasks.deck reset
```

```bash
adb shell dumpsys gfxinfo com.visualtasks.deck framestats | grep -E "Janky frames|90th|95th|99th"
```

Wake locks (should show none held by the app; WorkManager's job lock appears only briefly during the daily job):

```bash
adb shell dumpsys power | grep -i visualtasks
```

Scheduled jobs (exactly one periodic job):

```bash
adb shell dumpsys jobscheduler | grep -A5 com.visualtasks.deck
```

Alarms (should be none):

```bash
adb shell dumpsys alarm | grep -i visualtasks
```

Force the daily rollover job to run now:

```bash
adb shell cmd jobscheduler run -f com.visualtasks.deck 0
```

Confirm no task text reaches logcat in release:

```bash
adb logcat --pid=$(adb shell pidof com.visualtasks.deck)
```

Android Studio Profiler: **View ▸ Tool Windows ▸ Profiler**, attach to `com.visualtasks.deck` →
*Memory* (capture heap dump after swiping photo cards; Bitmap count should stay small) and
*CPU ▸ System Trace* (frames should stay under 16.6 ms / 8.3 ms on 60/120 Hz).

## 5b. Manual checks added in 1.2.0
- **Backup:** ⋮ → Export backup → save → delete a task → ⋮ → Import backup → *Add to existing* →
  the task returns (with photo). Repeat with *Replace all* and confirm the warning dialog.
- **Arabic / RTL:** Android 13+: Settings → Apps → TaskDeck → Language → العربية. Check mirrored
  layout, widget arrows, Arabic digits/plurals, calendar week start.
- **TalkBack:** on a card, swipe up/down for actions → *Complete*. In the calendar, each day reads
  "date, today, N tasks due, N done".
- **Widget 2×2:** the ✓ and ▶ buttons are easy to hit; ▶ wraps to the first card.

## 5c. Power checks (Doze, Battery Saver, wake-ups)

```bash
# Battery Saver on -> widget stops auto-playing (shows one card); off -> resumes
adb shell settings put global low_power 1
adb shell settings put global low_power 0

# Force Doze, then confirm no TaskDeck alarms/wake locks and only WorkManager jobs
adb shell dumpsys deviceidle force-idle
adb shell dumpsys alarm | grep -c com.visualtasks.deck      # expect 0
adb shell dumpsys power | grep -i com.visualtasks.deck       # expect no held wake locks
adb shell dumpsys jobscheduler | grep -A3 com.visualtasks.deck
adb shell dumpsys deviceidle unforce
```

## 6. Manual widget checklist
1. Long-press home screen ▸ Widgets ▸ TaskDeck ▸ add; resize small/wide/large.
2. Tap the section chip — cycles Today → Week → Month → Next Month → Later → Overdue.
3. ◀ / ▶ wrap around; index shows `n / total`.
4. ✓ completes the visible task; the app's deck updates; recurring tasks move to the next date.
5. Hammer ✓ rapidly — only one completion is recorded per visible card.
6. Empty timeframe shows the empty state with no controls.
7. Resize to 4×3 or larger with a photo task: the photo fills the whole widget, text stays readable.

## 7. Publishing an update (GitHub Release)

Users install updates by downloading the new APK from GitHub Releases. Data is preserved
as long as the update keeps the same `applicationId`, is signed with **the same keystore**, and has
a **higher `versionCode`**. If the Room schema changes, add a migration (schemas are exported to
`app/schemas/`).

1. In `app/build.gradle.kts` raise `versionCode` (e.g. 1 → 2) and set `versionName` (e.g. `1.1.0`).
2. Build and test with `keystore.properties` present:

```bash
./gradlew testDebugUnitTest lintRelease assembleRelease
```

3. Copy the signed APK under the exact name the release workflow expects:

```bash
cp app/build/outputs/apk/release/app-release.apk releases/TaskDeck-1.1.0.apk
```

4. Commit and push:

```bash
git add -A && git commit -m "Release 1.1.0" && git push
```

5. Tag the version; pushing the tag runs `.github/workflows/release.yml`, which checks the APK's
   `versionName` matches the tag and publishes the GitHub Release with the APK attached:

```bash
git tag v1.1.0 && git push origin v1.1.0
```

The new APK is then available at `https://github.com/abolbeil/TaskDeck/releases/latest`.
