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
- Tabs **Today** (incl. overdue, badged) · **This Week** · **This Month** · **Next Month** with live counts.
- Swipe between cards; tap **Complete** or swipe a card up; haptic tick + **Undo** snackbar.
- Recurring tasks log a completion and jump to the next date (Jan 31 → Feb 28/29 → Mar 31).
- Calendar view to inspect any day, add tasks on it, or reschedule.
- Widget: timeframe chip, ◀ ▶ navigation with `1 / 4` indicator, ✓ complete.
- Material You colours, light/dark, edge-to-edge, phone / foldable / tablet layouts.

## Stack
Kotlin 2.2 · Jetpack Compose (Material 3) · Glance 1.1 · Room 2.8 · DataStore · WorkManager ·
AGP 8.13 · compileSdk/targetSdk 36 · minSdk 26.

## Docs
- [RUNBOOK.md](RUNBOOK.md) — build, sign, test, profile.
- [SECURITY_PERFORMANCE_AUDIT.md](SECURITY_PERFORMANCE_AUDIT.md) — security & resource audit checklist.

## Layout
```
app/src/main/java/com/visualtasks/deck/
  domain/   RecurrenceType, TimeBucket (+filter), RecurrenceCalculator, TaskInputSanitizer, TaskVisual
  data/     TaskEntity, CompletionHistoryEntity, TaskDao, AppDatabase, TaskRepository,
            ImageStorageManager, WidgetStateStore, AppGraph
  ui/       MainActivity, TaskViewModel, TaskUiState, HomeDeckScreen, TaskCardItem,
            AddEditTaskSheet, CalendarScheduleScreen, Theme
  widget/   TaskCardWidget, TaskCardWidgetReceiver, WidgetActionCallbacks, WidgetRefresher
  work/     DailyRolloverWorker
app/src/test/         RecurrenceCalculatorTest, TimeBucketFilterTest, TaskInputSanitizerTest
app/src/androidTest/  TaskDaoTest
```
