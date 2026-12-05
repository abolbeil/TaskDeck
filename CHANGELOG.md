# Changelog
All notable changes. Format: [Keep a Changelog](https://keepachangelog.com/), versions: [SemVer](https://semver.org/).

## [1.4.2] — 2026-12-05
### Changed
- Widget auto-play pauses automatically while **Battery Saver** is on.
- Fewer permissions: the unused network-state and foreground-service permissions (added by the
  WorkManager library) are removed. TaskDeck now holds only WAKE_LOCK and RECEIVE_BOOT_COMPLETED.
- Documented compliance with Android's power guidelines (Doze, App Standby, Android vitals).

## [1.4.1] — 2026-12-05
### Added
- Small **copy** icon next to a card's note: copies the note (e.g. an account or phone number)
  to the clipboard.

## [1.4.0] — 2026-12-05
### Added
- **Next Week** section after This Week (follows your locale's first day of the week).
- **Widget auto-play**: with several cards the widget moves to the next card every 3 seconds by
  itself (animated by the home-screen launcher, no extra battery use; stops while the home screen
  is hidden). Tapping ◀ ▶, ✓ or the section chip stops on that card; auto-play resumes after a
  minute without taps. Turned off automatically when system animations are disabled.
### Changed
- Card actions moved into a **⋮ menu on a slanted corner tab** at the card's top-right, with
  **Complete** first. The button row under the card is gone, so cards are larger.
- **Graphite** is the default theme (other palettes and wallpaper colours under ⋮ → Theme).

## [1.3.0] — 2026-12-04
### Added
- **Tomorrow** section next to Today (also in the widget's section cycle).
- **Themes** (menu ⋮ → Theme): System / Light / Dark, seven colour palettes (wallpaper colours on
  Android 12+, Teal, Ocean, Sunset, Lavender, Rose, Graphite) and a pure-black dark mode.
### Fixed
- The floating *Add task* button no longer covers the card actions.
- The ⋮ button under a card is now labelled **More** (move to today, reschedule, skip, archive).
  Action buttons wrap onto a second line on narrow screens.

## [1.2.0] — 2026-12-04
### Added
- **Arabic** translation and full **right-to-left** support (mirrored arrows, localised digits,
  Arabic plural rules); per-app language selection on Android 13+.
- **Export / Import backup** (menu ⋮): portable ZIP with JSON (ISO 8601 dates) and photos;
  merge or replace (with confirmation). Hardened against malicious files.
- **About & privacy** screen; `PRIVACY.md`, `SECURITY.md`, `STANDARDS_COMPLIANCE.md`.
- Accessibility: TalkBack "Complete" action on cards, spoken calendar day summaries,
  48 dp widget touch targets.
- CI workflow (unit tests, lint, build, INTERNET-permission check, emulator tests on API 26 & 34).
- Compose UI test for the editor's discard protection; backup and undo tests.
### Fixed
- Undo after *Reschedule* / *Move to today* now restores the original month-end anchor and
  archived state, not just the date. Calendar reschedules can now be undone too.
### Changed
- Small (2×2) widget: title row with a large "next" button (navigation wraps around).

## [1.1.0]
### Added
- Overdue, Later and Archived sections; archive / restore / skip / move-to-today.
- Completed occurrences shown greyed out in the calendar.
- Full-bleed widget photo; edge-centred navigation buttons.
### Fixed
- Editor no longer loses input on accidental swipe/back.

## [1.0.0]
- Initial release.
