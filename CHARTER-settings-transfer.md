# TapBlokPlus — Settings survive a phone switch

**Status:** APPROVED by T.J. 2026-12-11, including the three recommendations in section 7. Built and tested on both phones 2026-12-11. Released 2026-12-11: GitHub release `v1.5.1-build9` (signed APK) and Google Play Internal testing release `9 (1.5.1)`. Still open: the printed-QR test (section 5, item 7).

## Test results, 2026-12-11 (Pixel 8 Pro → Pixel 11 Pro XL)

| Section 5 test | Result |
|---|---|
| 1. Unit round trip | Pass (20 new tests, 70 total) |
| 2. Device-transfer rules, Android's D2D test mode | Pass: uninstall, reinstall, all 25 apps, 3 groups and 15 settings back, no session running |
| 3. Cloud backup rules, local transport | Pass: data wiped, restored from the backup set, identical. Backup log shows only `app_database`, `app_database-wal` and `app_prefs.xml` |
| 4. Export on old phone, import on new | Pass: identical |
| 5. Import while a session runs | Pass: button disabled on the old phone, which had a session running |
| 6. Damaged file | Pass: refused, nothing changed |
| 7. Printed QR code unlocks on the new phone | Not run. The QR token in both phones' exports is identical |

Found during testing:

- Before any import, the new phone already held all 25 apps and 3 groups and no settings. So
  Pixel Copy does carry this app's data, and the excluded `app_prefs` file was the whole cause.
- Both phones' copies were installed by the Play Store (`com.android.vending`) as split APKs,
  and a release `.aab` was built on 2026-07-20. Section 4 names only a GitHub release.
  T.J. decided 2026-12-11: versionCode 9 goes to Play as well. Done, on the Internal testing
  track where versionCode 8 was. PROJECT.md section 4 still says "Not Play"; that line is out of date.
- With the local test transport, restore-on-reinstall did not fire; `bmgr restore` did. That
  is a property of the test transport, not of the rules.
**Date:** 2026-12-11

## Why this exists

T.J. moved to a new phone with Pixel Copy. TapBlokPlus was installed there, but none of its
settings came along.

What the code shows:

- `data_extraction_rules.xml` and `backup_rules.xml` include only the database. Because any
  `<include>` means "only these files", the `app_prefs` file is never backed up or transferred.
- `app_prefs` holds every value on the Settings screen, plus the QR unlock token and the home
  location. It also holds the live session state, which is why it was left out.
- Android only restores an app's data at the moment the app is installed.
- Whether Pixel Copy carries data for a sideloaded app at all is not documented by Google.

Correction to an earlier guess: the database's `-wal` file **is** included automatically by
Android. The database rule is not broken.

## 1. What is the one thing this must do?

After a move to a new phone, TapBlokPlus has the same blocked apps, groups, limits and settings
as the old phone, without T.J. entering any of them again.

## 2. What would be wrong if we shipped without it?

- **Everything comes across:** blocked apps, groups, per-app limits, every value on the
  Settings screen, the QR unlock token (so an already printed QR code keeps working) and the
  home location.
- **There is a path that does not depend on Android's transfer.** Android's transfer is not
  documented for sideloaded apps, so it cannot be the only way.
- **A running session never transfers.** `monitoring_active`, `breaks_remaining`,
  `blocked_app_attempts` and the usage-event cursor stay on the old phone.
- **Import is not an unlock path.** Import is locked whenever the rules editor is locked, and
  it never changes usage counters or cooldowns.
- **A bad file changes nothing.** A damaged file, or one from a newer app version, is refused
  with a plain message. Nothing is half-applied.

## 3. What is off-limits as a workaround?

- "Just set it up again by hand."
- adb commands or hand-edited files as the transfer method.
- A cloud account, a server, or Google Play Services.
- A storage permission. The system file picker is used instead.
- Relying on Android's transfer alone.

## 4. Deployment target and backup

- **Backup:** git. Branch `feature/settings-transfer`, cut from `feature/per-app-limits`.
- **Target:** signed release APK, `versionCode` 8 → 9, installed on both phones and published
  as a GitHub release on `TeeJS/TapBlokPlus`.

## 5. How will we verify it is done?

1. Unit test: export, then import, gives back identical apps, groups, limits and settings.
2. On the phone, Android's device-transfer test mode: back up, uninstall, reinstall. All
   settings and apps are back, and no session is running.
3. The same test with the cloud backup rules.
4. Export on the old phone, import on the new phone: both show the same apps and settings.
5. Import while a session is running is refused.
6. A damaged file is refused and nothing changes.
7. The QR code printed from the old phone unlocks on the new phone.

## 6. Proposed design

### Part A — Fix Android's own transfer

- Move the three session-state keys out of `app_prefs` into a new `session_state` file, with a
  one-time move for existing installs.
- Add `app_prefs` to the backup and transfer rules. `session_state` and `usage_tracking` stay
  out.
- Usage counters and cooldowns keep travelling with the database, as they do today, so a phone
  switch is not a free reset.

### Part B — Export and Import

- A new "Backup and restore" section at the bottom of Settings, with two buttons: **Export
  settings** and **Import settings**.
- Export writes one file, `tapblokplus-settings-2026-12-11.json`, wherever T.J. picks in the
  system file picker.
- The file holds blocked apps, groups, limits, all settings, the QR token and the home
  location. It does not hold usage counters or session state.
- Import shows what the file contains ("12 apps, 2 groups, exported 11 Dec 2026") and asks for
  confirmation before anything changes.
- The file carries a format version. A file from a newer app version is refused.

## 7. Decisions for T.J.

| # | Decision | Recommendation | Alternative and its cost |
|---|---|---|---|
| 1 | The export file is plain text and contains the home coordinates and the QR unlock token. | Include both, with a one-line warning on the export screen. Without them, strict mode's home and the printed QR code have to be redone. | Password-protect the file: more to build, and a password to lose. |
| 2 | Import replaces everything, or merges into what is there. | Replace. The result always equals the file. | Merge: needs a rule for every conflict, and the result is hard to predict. |
| 3 | Settings go into Google's cloud backup as well as the cable transfer. | Yes. It covers a lost or broken phone. Google encrypts it with the screen lock. | Cable transfer only: the home location and QR token never leave the phones, but a dead phone means starting over unless a file was exported. |

## 8. Known limits

- **Permissions do not transfer by any method.** Usage access, notification access, location and
  the others must be granted again on every new phone. Android does not allow otherwise.
- **Part A cannot be proven against the real Pixel Copy** until the next phone switch. The
  test mode proves the rules are right, not that Pixel Copy carries a sideloaded app. Part B is
  the guarantee.
- Android restores only when the app is installed, and refuses a backup made by a newer app
  version than the one installed.
- The NFC tag needs nothing. It is matched by its tag type, not by the phone.

## 9. Build order

1. Split session state out of `app_prefs`.
2. Update the backup and transfer rules.
3. Export and import logic, with unit tests.
4. The Settings section and the confirmation dialog.
5. Device tests (section 5).
6. Release build and GitHub release.

## 10. Where T.J.'s hands are needed

One batch, at the end:

- Plug in the phone for the install and the device tests.
- Rescue the current setup: install the new build over the old phone's copy (settings are
  kept), tap Export, move the file to the new phone, tap Import.
