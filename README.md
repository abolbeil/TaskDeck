# TaskDeck

Offline-first Android app for visual, calendar-scheduled task cards — gas cylinders, water filters,
bills, rent, groceries, car service, medicine — with a swipeable deck, a calendar, recurring tasks
and a resizable home-screen widget. No internet permission; all data stays on the device.

## Install (Android 8.0+)

**Latest version:** <https://github.com/abolbeil/TaskDeck/releases/latest> → tap the `TaskDeck-x.y.z.apk`
asset → open it → allow *Install unknown apps* if asked.

### Automatic updates with Obtainium
TaskDeck has no internet permission, so it never checks for updates itself. To get updates automatically:

1. Install **Obtainium** (free, open source) from <https://github.com/ImranR98/Obtainium/releases>
   or from F-Droid.
2. In Obtainium tap **Add App**, paste `https://github.com/abolbeil/TaskDeck`, tap **Add**.
3. Obtainium now tracks TaskDeck's GitHub Releases, notifies you of new versions and installs
   them in one tap. Updates install over the existing app, so **your tasks and photos are kept**.

If you already installed TaskDeck manually, add it to Obtainium the same way; it recognises the
installed app.

## Features
- Task cards with title, note, built-in icon or your own photo (Photo Picker), due date and repeat rule
  (once, daily, weekly, monthly, yearly, every N days).
- Sections **Overdue** · **Today** (incl. overdue, badged) · **Tomorrow** · **This Week** · **Next Week** · **This Month** · **Next Month** ·
  **Later** (beyond next month) · **Archived**, each with a live count.
- Overdue cards: complete, move to today, reschedule, skip one occurrence (repeating tasks) or archive.
  Archived cards can be restored or deleted.
- Completed cards stay visible in the calendar, greyed out with a ✓.
- Full-screen editor that can't be swiped away by accident and asks before discarding input.
- Swipe between cards; swipe a card up or use its **⋮** corner menu (Complete, move to today, reschedule, skip, archive); haptic tick + **Undo** snackbar.
- Recurring tasks log a completion and jump to the next date (Jan 31 → Feb 28/29 → Mar 31).
- Calendar view to inspect any day, add tasks on it, or reschedule.
- Widget: full-bleed photo, section chip, round ◀ ▶ buttons centred on the edges, `1 / 4` indicator,
  round ✓ complete button; auto-plays through the cards every 3 s and holds on a card when tapped.
- **Backup**: menu ⋮ → *Export backup* / *Import backup* (ZIP you store anywhere; merge or replace).
- English and **Arabic** (right-to-left), per-app language on Android 13+; TalkBack support.
- Themes: system/light/dark, wallpaper colours or 6 palettes, pure-black mode; edge-to-edge, phone / foldable / tablet layouts.

## Stack
Kotlin 2.2 · Jetpack Compose (Material 3) · Glance 1.1 · Room 2.8 · DataStore · WorkManager ·
AGP 8.13 · compileSdk/targetSdk 36 · minSdk 26.

## Docs
- [RUNBOOK.md](RUNBOOK.md) — build, sign, test, profile.
- [SECURITY_PERFORMANCE_AUDIT.md](SECURITY_PERFORMANCE_AUDIT.md) — security & resource audit checklist.
- [STANDARDS_COMPLIANCE.md](STANDARDS_COMPLIANCE.md) — ISO/IEC 25010, WCAG 2.2 / EN 301 549, OWASP MASVS / ADA MASA, ISO/IEC 29147 mapping.
- [SECURITY.md](SECURITY.md) · [PRIVACY.md](PRIVACY.md) · [CHANGELOG.md](CHANGELOG.md)

## Layout
```
app/src/main/java/com/visualtasks/deck/
  domain/   RecurrenceType, TimeBucket (+filter), RecurrenceCalculator, TaskInputSanitizer, TaskVisual
  data/     TaskEntity, CompletionHistoryEntity, TaskDao, AppDatabase, TaskRepository,
            ImageStorageManager, TaskBackupManager, WidgetStateStore, AppGraph
  ui/       MainActivity, TaskViewModel, TaskUiState, HomeDeckScreen, TaskCardItem,
            AddEditTaskSheet, CalendarScheduleScreen, Theme
  widget/   TaskCardWidget, TaskCardWidgetReceiver, WidgetActionCallbacks, WidgetRefresher
  work/     DailyRolloverWorker
app/src/test/         RecurrenceCalculatorTest, TimeBucketFilterTest, TaskInputSanitizerTest, BackupSanitizerTest
app/src/androidTest/  TaskDaoTest, MigrationTest, TaskBackupManagerTest, AddEditTaskSheetTest
```
