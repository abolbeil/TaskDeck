# TaskDeck — Standards Compliance Self-Assessment

Version assessed: **1.2.0** (versionCode 3). Last reviewed: 2026-12-04.

> **Important — what "ISO certified" can mean for an app.** ISO does not certify individual mobile
> apps. ISO standards are certified for **organisations and management systems** (e.g. ISO/IEC 27001,
> ISO/IEC 27701, ISO 9001), audited by accredited certification bodies. For a single Android app the
> recognised, independently testable routes are:
>
> | Route | What is certified / declared | Who checks it |
> |---|---|---|
> | **App Defense Alliance MASA** (based on **OWASP MASVS**) | The app's security, L1 or L2 | ADA-authorised third-party labs; Google Play shows a badge in Data Safety |
> | **WCAG 2.2 AA** (= ISO/IEC 40500 for WCAG 2.0) / **EN 301 549** | Accessibility conformance | Self-declaration (VPAT / accessibility statement) or third-party audit |
> | **ISO/IEC 25010:2023** | Product quality *model*, not a certificate | Self-assessment / quality evaluation (ISO/IEC 25040) |
> | **ISO/IEC 27001 / 27701** | The *publisher's* ISMS / PIMS | Accredited certification body |
>
> This document is an evidence-based self-assessment against each, so the app is ready for a
> third-party audit. Status legend: ✅ met · 🟡 partly met / needs external step · ⬜ not applicable.

---

## 1. ISO/IEC 25010:2023 — product quality model

| Characteristic | Status | Evidence in TaskDeck |
|---|---|---|
| **Functional suitability** (completeness, correctness, appropriateness) | ✅ | Recurrence engine with month-end clamping; 16 unit tests for `RecurrenceCalculator`, 17 for bucket filtering; DAO transaction tests |
| **Performance efficiency** (time behaviour, resource use, capacity) | ✅ | Bounded bitmaps (≤800 px; widget ≤450 KB RGB_565), LruCache, IO/Default dispatchers, R8, one daily worker, `updatePeriodMillis=0`, debounced widget refresh. See `SECURITY_PERFORMANCE_AUDIT.md` §6–8 |
| **Compatibility** (co-existence, interoperability) | ✅ | No exported data surfaces besides launcher + widget; **portable backup format** (ZIP + JSON, ISO 8601 dates) for interoperability |
| **Interaction capability** (formerly *usability*: learnability, operability, user-error protection, inclusivity, self-descriptiveness) | ✅ | Undo on every destructive/scheduling action; discard confirmation in editor; replace-import confirmation; TalkBack labels; 48 dp targets; RTL + Arabic; per-app language |
| **Reliability** (faultlessness, availability, fault tolerance, recoverability) | ✅ | Atomic Room transactions; stale-tap guards; non-destructive migrations with `MigrationTest`; atomic image writes; **user backup/restore** for recoverability |
| **Security** (confidentiality, integrity, non-repudiation, accountability, authenticity, resistance) | ✅ | No INTERNET, backups disabled, hardened IPC, input sanitisation, hostile-archive-safe import, R8 log stripping, v2/v3 signing. See §3 |
| **Maintainability** (modularity, reusability, analysability, modifiability, testability) | ✅ | Layered `domain` / `data` / `ui` / `widget`; pure-Kotlin domain logic; lint `abortOnError`; CI on every push (`.github/workflows/ci.yml`) |
| **Flexibility** (formerly *portability*: adaptability, scalability, installability, replaceability) | ✅ | Compact / medium / expanded layouts (phones, foldables, tablets); minSdk 26 → targetSdk 36; installable via signed GitHub Releases |
| **Safety** (new in 2023: operational constraint, risk identification, fail safe, hazard warning) | ✅ | Medicine reminders are a use case: the app is **not a medical device**; About shows a hazard note ("follow your doctor or pharmacist") |

## 2. Accessibility — WCAG 2.2 AA / ISO/IEC 40500 / EN 301 549 (clause 11, software)

| Criterion | Status | Implementation |
|---|---|---|
| 1.1.1 Non-text content | ✅ | All icons/images have `contentDescription`; decorative ones are `null` |
| 1.3.1 Info and relationships | ✅ | Calendar day cells expose one merged label (full date, "today", N due, N done) + selected state |
| 1.3.4 Orientation | ✅ | No orientation lock; adaptive layouts |
| 1.4.3 / 1.4.11 Contrast | ✅ | Material 3 tonal palettes; widget text on gradient scrim |
| 1.4.4 / 1.4.10 Resize & reflow | ✅ | `sp` text, scrollable editor/dialogs; no fixed-height text containers in-app |
| 2.1.1 Keyboard | ✅ | Compose controls are focusable/clickable; no gesture-only function |
| 2.5.1 Pointer gestures / 2.5.7 Dragging movements | ✅ | Swipe-to-complete has a **Complete** button and a TalkBack **custom action**; pager has tabs |
| 2.2.2 Pause, stop, hide | ✅ | Widget auto-play stops on any tap (resumes after 1 min) and is disabled when system animations are turned off |
| 2.5.8 Target size (minimum) | ✅ | In-app Material components ≥ 48 dp; widget controls in 48 dp touch boxes (44 dp on the 2×2 size) |
| 3.1.1 / 3.1.2 Language | ✅ | Localised resources (en, ar); per-app language (Android 13+) via generated `LocaleConfig` |
| 3.3.1 / 3.3.4 Error identification & prevention | ✅ | Title-required error; confirm before discard / delete / replace-all; Undo snackbars |
| 4.1.2 Name, role, value | ✅ | Roles + state on selectable cells, tabs, chips |
| Bidirectional text (EN 301 549 / ISO 9241-171) | ✅ | `supportsRtl`, auto-mirrored arrows, localised digits/separators, Arabic plurals (zero/one/two/few/many/other) |

**Remaining for a formal claim:** run a manual TalkBack + Switch Access pass and the
**Accessibility Scanner** on a device, then publish an accessibility statement.

## 3. Security — OWASP MASVS v2 → App Defense Alliance MASA (Level 1)

| MASVS group | Status | Evidence |
|---|---|---|
| **STORAGE-1/2** sensitive data stored securely, no leakage | ✅ | App-private storage only; `allowBackup=false`, data-extraction rules exclude all domains; no logs in release; images re-encoded (EXIF/GPS stripped) |
| **CRYPTO-1/2** | ⬜/✅ | No custom crypto. Data at rest relies on Android FBE (default on all supported devices) |
| **AUTH-1/2/3** | ⬜ | No accounts, no authentication, no server |
| **NETWORK-1/2** | ✅ | **No INTERNET permission** (removed with `tools:node="remove"`, checked in CI); `usesCleartextTraffic=false` |
| **PLATFORM-1** IPC secured | ✅ | Only launcher Activity + widget receiver exported; library receivers forced `exported=false`; widget action params validated |
| **PLATFORM-2** WebViews | ⬜ | None |
| **PLATFORM-3** UI data exposure | ✅ | No sensitive data in notifications or clipboard |
| **CODE-1** up-to-date platform | ✅ | targetSdk 36 |
| **CODE-2** update mechanism | ✅ | Signed GitHub Releases, same RSA-4096 key (updates install over the existing app) |
| **CODE-3** dependencies | ✅ | Pinned versions catalogue; AndroidX/JetBrains only; no ads/analytics SDKs |
| **CODE-4** input validation | ✅ | `TaskInputSanitizer`; parameterised SQL; backup import: entry whitelist, zip-slip & zip-bomb caps, image re-encode, value clamping (unit + instrumented tests) |
| **RESILIENCE-1..4** | 🟡 | R8 obfuscation + repackaging; no root/tamper detection (L2/R only — not required for L1) |
| **PRIVACY-1..4** data minimisation, transparency, user control | ✅ | No collection at all; About & privacy screen; `PRIVACY.md`; user export / delete / replace |

**To obtain the MASA badge:** MASA is offered for apps distributed on **Google Play**. Steps:
publish on Play, complete the Data Safety form ("no data collected / shared"), then order a
MASA L1 assessment from an ADA-authorised lab. The lab's black-box testing will map to the rows above.

## 4. Vulnerability disclosure — ISO/IEC 29147:2018 & ISO/IEC 30111:2019

| Requirement | Status | Evidence |
|---|---|---|
| Public disclosure policy & intake channel (29147) | ✅ | `SECURITY.md` (GitHub private vulnerability reporting) |
| Acknowledgement / triage timelines | ✅ | `SECURITY.md`: acknowledge ≤ 5 days, triage ≤ 14 days |
| Handling process: verify → fix → release → advisory (30111) | ✅ | `SECURITY.md` handling process; fixes shipped as signed releases; GitHub Security Advisories |
| Supported-versions statement | ✅ | Latest release only |

Owner action: enable **Settings → Security → Private vulnerability reporting** on the GitHub repo.

## 5. Privacy — ISO/IEC 29100 / ISO/IEC 27701 principles, GDPR-style rights

| Principle | Status | Evidence |
|---|---|---|
| Consent & choice / collection limitation / data minimisation | ✅ | Nothing collected; no identifiers; no permissions beyond WorkManager's internal ones |
| Purpose & use limitation | ✅ | Data used only to display the user's tasks on device |
| Openness, transparency | ✅ | `PRIVACY.md` + in-app About & privacy |
| Individual participation (access, portability, erasure) | ✅ | Export (portable JSON/ZIP), import, delete per task, replace-all, uninstall wipes all |
| Information security | ✅ | See §3 |
| ISO/IEC 27701 certification | 🟡 | Organisation-level (requires an ISO/IEC 27001 ISMS first); not applicable to a solo-published app |

## 5b. Android power & background-execution guidelines (Android vitals)

| Guideline | Status | Evidence |
|---|---|---|
| Android vitals: excessive wake-ups / stuck partial wake locks | ✅ | No `AlarmManager`, no manual wake locks; 1 daily WorkManager job + 1 one-off job after widget taps |
| Doze & App Standby | ✅ | Work runs through JobScheduler (WorkManager) and is deferred to maintenance windows; no exemption requested |
| Battery Saver | ✅ | Widget auto-play pauses while Battery Saver is on |
| Background execution limits (Android 8+) / FGS restrictions (Android 12+, 14+) | ✅ | No background services, no foreground services; `FOREGROUND_SERVICE` permission and WorkManager's foreground service removed |
| Widget update policy | ✅ | `updatePeriodMillis = 0`; auto-play animated by the launcher's `ViewFlipper`, which stops when the screen is off, the device is locked or the home screen is hidden |
| Least privilege | ✅ | Only `WAKE_LOCK` + `RECEIVE_BOOT_COMPLETED` (WorkManager); no network permissions at all |
| Reduced motion | ✅ | Auto-play disabled when system animations are off |

## 6. Data formats & localisation

| Standard | Status | Evidence |
|---|---|---|
| **ISO 8601** dates/times | ✅ | Backup uses `YYYY-MM-DD` dates and UTC instants (`2025-03-31T10:15:30Z`); DB stores epoch days (timezone-free) |
| **ISO 639 / ISO 3166 / BCP 47** locale tags | ✅ | Android resource qualifiers (`values-ar`), generated `LocaleConfig`, `unqualifiedResLocale=en` |
| Locale-aware week start, dates, digits | ✅ | `WeekFields.of(Locale)`, `DateTimeFormatter.ofLocalizedDate`, `getBestDateTimePattern`, localised number formats |

## 7. Software engineering process

| Standard | Status | Evidence |
|---|---|---|
| **ISO/IEC/IEEE 29119** (testing) — test levels, documentation | 🟡 | Unit (47 JVM tests), integration (Room DAO, migration, backup), UI (Compose editor test), CI on every push. Gap: no formal test plan document / coverage report |
| **ISO/IEC 5055** (automated source-code quality: CWE-based reliability, security, performance, maintainability) | 🟡 | Android Lint at `abortOnError` with 0 issues. Gap: add a static analyser with CWE mapping (e.g. detekt + CodeQL for Kotlin) to CI |
| **ISO/IEC 12207** life-cycle / **ISO 9001** QMS | ⬜ | Organisation-level; versioned releases, `CHANGELOG.md` and CI cover the product-level evidence |
| **ISO 9241-110** dialogue principles (suitability, self-descriptiveness, conformity with expectations, error tolerance, controllability) | ✅ | Material 3 conventions, explicit Close/Save, Undo, confirmations, back handling |

---

## 8. Recommendations to reach the highest score

Ordered by impact on external assessments:

1. **MASA L1 via Google Play** (security badge visible to users). Prerequisite: Play listing + Data Safety "No data collected".
2. **Accessibility statement** after a device pass with TalkBack, Switch Access and Accessibility Scanner (claims WCAG 2.2 AA / EN 301 549).
3. **Static analysis in CI** — add CodeQL (Kotlin) and detekt; record results for ISO/IEC 5055-style reporting.
4. **Coverage report** (Kover/JaCoCo) and a short **test plan** (ISO/IEC/IEEE 29119-3 templates) attached to each release.
5. **Pin GitHub Actions to commit SHAs** and enable Dependabot for Gradle + Actions (supply-chain hygiene, MASVS-CODE-3).
6. **Reproducible builds** + publish the APK's SHA-256 in each release note (authenticity; F-Droid inclusion).
7. Optional: **Baseline Profile** (startup performance) and **encrypted export** (password-protected backup) for MASVS-STORAGE L2.

## Sources
- ISO/IEC 25010:2023 — https://www.iso.org/standard/78176.html
- App Defense Alliance MASA — https://appdefensealliance.dev/masa · FAQ: https://appdefensealliance.dev/masa/faq
- ADA certified products portal (Linux Foundation) — https://www.linuxfoundation.org/press/app-defense-alliance-launches-certified-products-portal
- ISO/IEC 29147:2018 — https://iso.org/standard/72311.html · https://webstore.ansi.org/Standards/ISO/ISOIEC291472018
- ISO/IEC 30111 — https://webstore.iec.ch/p-preview/info_isoiec30111%7Bed1.0%7Den.pdf · https://www.iso.org/standard/92945.html
- OWASP MASVS — https://mas.owasp.org/MASVS/
- WCAG 2.2 — https://www.w3.org/TR/WCAG22/
