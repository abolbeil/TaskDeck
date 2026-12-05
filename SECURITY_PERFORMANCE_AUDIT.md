# TaskDeck — Security & Performance Audit

Build audited: `1.4.2` (versionCode 7), `compileSdk 36 / targetSdk 36 / minSdk 26`, R8 release.
Method: source review + inspection of the **merged release manifest** and the **signed release APK**
(`aapt2 dump`, `apksigner verify`), lint (`lintRelease`: 0 errors, 0 warnings), JVM unit tests (47/47 pass), CI on every push (`.github/workflows/ci.yml`).

Legend: ✅ verified in build output · 🔎 verified by code review · ⚠️ known library behaviour (documented)

## 1. Privacy / network

| # | Rule | Status | Evidence |
|---|------|--------|----------|
| 1.1 | No `INTERNET` permission | ✅ | `aapt2 dump permissions` lists no INTERNET; manifest also declares `<uses-permission android:name="android.permission.INTERNET" tools:node="remove"/>` so no dependency can merge it in |
| 1.2 | No cleartext traffic | ✅ | `usesCleartextTraffic=false` |
| 1.3 | No analytics / crash reporting / telemetry SDKs | 🔎 | Dependencies limited to AndroidX, Compose, Glance, Room, WorkManager, DataStore, ExifInterface, coroutines |
| 1.4 | Remaining permissions | ✅ | Only `WAKE_LOCK` and `RECEIVE_BOOT_COMPLETED` (WorkManager: run the daily job; re-register it after reboot). `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE` and WorkManager's `SystemForegroundService` are stripped with `tools:node="remove"` (no network constraints or foreground work are used) |

## 2. Manifest & IPC hardening

| # | Rule | Status | Evidence |
|---|------|--------|----------|
| 2.1 | Only launcher Activity + widget receiver exported by the app | ✅ | Merged manifest: `MainActivity` (launcher) and `TaskCardWidgetReceiver` are the only app components with `exported=true` |
| 2.2 | Library components hardened | ✅ | `DiagnosticsReceiver`, `ProfileInstallReceiver` overridden to `exported=false` |
| 2.3 | Required system-bound library services | ⚠️ | `SystemJobService` (perm `BIND_JOB_SERVICE`) and `GlanceRemoteViewsService` (perm `BIND_REMOTEVIEWS`) stay exported because only the OS binds them; both permissions are signature/privileged — no third-party app can call them |
| 2.4 | All other components `exported=false` | ✅ | Glance trampolines/receivers, WorkManager receivers/services, Room invalidation service, startup provider |
| 2.5 | Widget action parameters validated | 🔎 | `WidgetActionCallbacks.kt`: widget id must be valid; `shown_bucket` must equal the stored bucket; `shown_index` must be in `[0, count)`; `task_id > 0` and must be the task at that index; `shown_due` must equal the task's current due day. Anything else is ignored and the widget just re-renders |
| 2.6 | Double-tap / replay protection | 🔎 | Widget complete uses `Mutex.tryLock` (drops overlapping taps) + DAO `expectedDueEpochDay` guard (a stale tap can never advance a recurring task twice). In-app completes are de-duplicated per task id |
| 2.7 | Malformed persisted enums | 🔎 | `RecurrenceType`/`TimeBucket` persist a stable `storageKey`; unknown keys fall back to a safe default (unit-tested) |

## 3. Files, images & storage

| # | Rule | Status | Evidence |
|---|------|--------|----------|
| 3.1 | Photos copied & re-encoded into `filesDir/task_images/` | 🔎 | `ImageStorageManager.importFromUri` decodes then writes fresh JPEGs (EXIF/GPS metadata dropped) |
| 3.2 | Random UUID filenames, no URIs persisted | 🔎 | `UUID.randomUUID() + ".jpg"`; `TaskEntity` stores only file names |
| 3.3 | Path-traversal proof | 🔎 | `fileFor()` accepts only `^[0-9a-f-]{36}\.jpg$` and checks the canonical parent directory |
| 3.4 | Atomic writes | 🔎 | Write to `*.tmp`, `fsync`, then rename |
| 3.5 | Orphan cleanup | 🔎 | Replaced/removed photos deleted after the DB commit; deleted tasks remove both files; failed saves delete freshly imported files; daily worker prunes any unreferenced file older than 10 min |
| 3.6 | Backups / device transfer disabled | ✅ | `allowBackup=false`; `backup_rules.xml` and `data_extraction_rules.xml` exclude every domain for cloud backup and device transfer |
| 3.7 | Only `content://` sources accepted, image MIME required | 🔎 | `importFromUri` rejects other schemes and non-`image/*` types |

## 4. Database & input

| # | Rule | Status | Evidence |
|---|------|--------|----------|
| 4.1 | Parameterised SQL only | 🔎 | Every `@Query` in `TaskDao.kt` is a compile-time constant with `:bind` args; no `RawQuery`. The only `execSQL` calls are the constant `ALTER TABLE` statements of `MIGRATION_1_2` (no user input) |
| 4.2 | SQL-injection-looking text stored literally | 🔎 | Instrumented test `maliciousLookingTitle_isStoredLiterally_parameterBinding` |
| 4.3 | Length limits | 🔎 | Title 80 / note 500 code points (12 lines max), enforced while typing **and** again in the repository |
| 4.4 | Control/bidi character sanitisation | 🔎 | `TaskInputSanitizer` strips C0/C1 controls, bidi overrides (U+202A–E, U+2066–9), BOM, private-use, unassigned and lone surrogates (unit-tested) |
| 4.6 | Data survives updates | 🔎 | Schema v2 adds archive columns via `MIGRATION_1_2`; no destructive fallback is configured; `MigrationTest` (instrumented) verifies tasks + history survive v1 → v2 |
| 4.5 | Atomic recurring rollover | 🔎 | `@Transaction completeTask` inserts history + advances/marks the task in one transaction; `undoCompletion` reverts in one transaction; FK `ON DELETE CASCADE` for history |

## 5. Build & supply chain

| # | Rule | Status | Evidence |
|---|------|--------|----------|
| 5.1 | R8 minify + resource shrinking | ✅ | `isMinifyEnabled = true`, `isShrinkResources = true`; release APK 2.6 MB vs 14.5 MB debug |
| 5.2 | Not debuggable | ✅ | `isDebuggable = false`; no `debuggable` attribute in release manifest |
| 5.3 | Log stripping | 🔎 | `proguard-rules.pro`: `-assumenosideeffects` for `Log.v/d/i`, `isLoggable`, `getStackTraceString`, `Throwable.printStackTrace`. All app logging goes through `SafeLog`, which is debug-only and never logs task text, file names or exceptions |
| 5.4 | Source/line metadata removed | 🔎 | `-keepattributes !SourceFile,!LineNumberTable…`, `-renamesourcefileattribute ""`, `-repackageclasses` |
| 5.5 | Signing | ✅ | `apksigner verify`: v2 + v3 schemes, RSA-4096 key; keystore + passwords read from untracked `keystore.properties` (gitignored) |
| 5.6 | Pinned dependency versions | 🔎 | `gradle/libs.versions.toml` pins all versions; Gradle wrapper pinned to 8.14.3 |

## 6. RAM / bitmap / binder

| # | Guardrail | Status | Evidence |
|---|-----------|--------|----------|
| 6.1 | Decode-time downsampling | 🔎 | API 28+: `ImageDecoder.setTargetSize` + `ALLOCATOR_SOFTWARE` + `MEMORY_POLICY_LOW_RAM`; API 26–27: `inJustDecodeBounds` + power-of-two `inSampleSize` + EXIF rotation |
| 6.2 | Stored card image ≤ 800 px, thumbnail ≤ 360 px | 🔎 | `MAX_CARD_PX = 800`, `MAX_THUMB_PX = 360`, JPEG q85 / q78 |
| 6.3 | RemoteViews payload cap | 🔎 | Widget decodes **one** full-bleed hero image as `RGB_565`, ≤ 480 px long side and hard-capped at 480×480×2 = 450 KB (`MAX_WIDGET_HERO_BYTES`, shrunk further if exceeded). The same Bitmap instance is used for every responsive size, and RemoteViews' bitmap cache stores it once — below the 1 MB binder limit. Icons, scrims, buttons are resource drawables (no bitmaps) |
| 6.4 | Buffers released | 🔎 | Every intermediate bitmap is `recycle()`d right after encoding |
| 6.5 | Bounded in-app cache | 🔎 | `LruCache` sized by `allocationByteCount`, min(heap/16, 24 MB) |
| 6.6 | No static Activity/View/Context leaks | 🔎 | Singletons (`AppGraph`, `AppDatabase`, `WidgetRefresher`) hold only `applicationContext`; UI state in `AndroidViewModel` + `StateFlow`; StrictMode `detectActivityLeaks` in debug |

## 7. CPU / main thread

| # | Guardrail | Status | Evidence |
|---|-----------|--------|----------|
| 7.1 | Room + file I/O + bitmap work on `Dispatchers.IO` | 🔎 | Repository and `ImageStorageManager` wrap all work in `withContext(Dispatchers.IO)`; Room flows `flowOn(IO)` |
| 7.2 | Bucket filtering/sorting on `Dispatchers.Default` | 🔎 | ViewModel and widget combine pipelines use `flowOn(Dispatchers.Default)` |
| 7.3 | Stable/immutable UI models | 🔎 | `@Immutable` `TaskCardModel`, `DeckUiState`, `CalendarUiState`, `EditorRequest`; pager & lazy lists keyed by task id |
| 7.4 | Swipe without recomposition | 🔎 | Pager peek scale/alpha and swipe-up offset are applied in `graphicsLayer {}` (draw phase only) |
| 7.5 | Main-thread disk I/O detection | 🔎 | Debug StrictMode thread policy (`detectDiskReads/Writes`) |

## 8. Battery / wake-ups / thermal

| # | Guardrail | Status | Evidence |
|---|-----------|--------|----------|
| 8.1 | Zero manual wake locks | 🔎 | `grep -r PowerManager app/src` → none. (WorkManager declares `WAKE_LOCK` for its own JobScheduler execution) |
| 8.2 | Zero AlarmManager / polling services | 🔎 | `grep -r AlarmManager app/src` → none; no Service subclasses in the app |
| 8.3 | Single periodic job | 🔎 | `DailyRolloverWorker`: `enqueueUniquePeriodicWork(KEEP)`, 24 h period, 1 h flex, `requiresBatteryNotLow`; first run just after midnight |
| 8.4 | Widget `updatePeriodMillis = 0` | ✅ | `task_card_widget_info.xml` — the widget never schedules its own wake-ups |
| 8.4b | Widget auto-play without wake-ups | 🔎 | Slides are flipped by a `ViewFlipper` inside the launcher (`autoStart`, 3 s); the app is not woken per slide and flipping stops while the widget is off-screen. A tap pauses it; one `OneTimeWorkRequest` (unique, REPLACE) resumes after 60 s. Up to 8 slides share a 720 KB bitmap budget (RGB_565) to stay under the binder limit |
| 8.4c | Battery Saver respected | 🔎 | Widget auto-play is off while Battery Saver is on (`PowerManager.isPowerSaveMode`, live via `ACTION_POWER_SAVE_MODE_CHANGED` while the widget session runs) |
| 8.4d | Doze / App Standby compatible | 🔎 | All background work is WorkManager (JobScheduler), which defers to maintenance windows; no alarms, no `setExactAndAllowWhileIdle`, no `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, no foreground services |
| 8.5 | Debounced widget refresh | 🔎 | `WidgetRefresher`: conflated channel + 400 ms debounce + single consumer + mutex → one `updateAll()` per burst, never overlapping |
| 8.6 | No continuous animations | 🔎 | Only gesture-driven springs; no `infiniteRepeatable`; collectors use `collectAsStateWithLifecycle` / `WhileSubscribed(5 s)` so work stops when backgrounded |
| 8.7 | Midnight rollover in-app | 🔎 | One suspended `delay()` until midnight + refresh on `onResume` — no polling |

## 10. Backup import (hostile input)

| # | Rule | Status | Evidence |
|---|------|--------|----------|
| 10.1 | File chosen by the user via SAF; no storage permission | 🔎 | `CreateDocument` / `OpenDocument` contracts in `MainActivity` |
| 10.2 | No path traversal (zip slip) | 🔎 | Only `tasks.json`, `history.json`, `images/<uuid>.jpg` (strict regex) are read; entries are staged under random names in a private cache dir and never extracted by name. Instrumented test `hostileEntries_areNeverExtracted` |
| 10.3 | Zip-bomb / resource caps | 🔎 | ≤ 5,016 entries, JSON ≤ 16 MB, image ≤ 12 MB, total ≤ 512 MB inflated (counted while streaming), ≤ 5,000 tasks, ≤ 100,000 history rows |
| 10.4 | Images never trusted | 🔎 | Bounded decode and JPEG re-encode under new UUIDs (metadata dropped); undecodable files are discarded |
| 10.5 | Values validated | 🔎 | `BackupSanitizer`: text re-sanitised & capped, dates 1970–2199 ISO 8601 only, enums fall back, ranges clamped, unknown icon keys dropped, history must reference an imported task (unit-tested) |
| 10.6 | Atomic | 🔎 | Single Room transaction; on failure, newly written images are deleted; old photos deleted only after a successful *replace* commit |
| 10.7 | Format check | 🔎 | `format = "taskdeck-backup"`, `version ∈ [1, 1]`; anything else is rejected |

## 9. Residual risks / notes

- The widget's full-bleed photo layout should be checked on a real launcher at several sizes (see `RUNBOOK.md` §6).
- On-device behaviour (widget rendering on specific launchers, Photo Picker on API 26–29 via the
  Play-services backport) was not exercised in this build environment (no emulator/KVM available).
  Run the instrumented tests and the manual checklist in `RUNBOOK.md` on a real device.
- Exported backups are plain ZIP files (not encrypted); the user is told so in `PRIVACY.md`.
- Data at rest relies on Android file-based encryption (default on all supported devices); the Room
  database itself is not additionally encrypted.
- **Keep the release keystore safe.** Losing it means future updates cannot be installed over the
  existing app without uninstalling (which deletes local data).
