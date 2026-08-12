# Future ideas (not charter, not committed)

Running list of things brainstormed for TapBlokPlus. Nothing here is scoped, scheduled, or
agreed to — it's a parking lot so ideas survive between sessions instead of getting
re-explained from scratch. Promote an idea to PROJECT.md only when it's actually decided
to build.

---

## NFC: differentiate between tags

Currently every tag is interchangeable — `NfcHandlerActivity` only checks the NDEF MIME
type (`application/vnd.com.tj.tapblok`); the payload `NfcWriteActivity` writes is never
read back. Two distinct ideas came up under this heading, discussed 2026-07-17:

- **Tag-per-group.** Different physical tags map to different app groups (e.g. one tag
  for "Short video", another for "Work"). Builds on `AppGroup`, which already exists as a
  data model with its own `tagUnlockMode` but no assignment UI yet. Needs: a unique ID
  written into the tag payload, a tag→group mapping table, and `routeTag()` changed to
  resolve by tag instead of by foreground context. Moderate effort — natural extension of
  work already in progress.
- **Two unique tags required to unlock one session.** A deliberate two-step ritual —
  possessing/reaching two specific tags, not just any one. Needs everything tag-per-group
  needs, plus pending-state tracking (tag A scanned, awaiting tag B), a timeout, and
  persistence across process death. Bigger lift than tag-per-group.
- **Caveat noted at the time:** NDEF MIME tags are trivially cloneable with any generic
  NFC writer. Differentiating tags adds routing/friction, not cryptographic security —
  worth remembering if either idea gets picked up later for an "anti-cheat" reason rather
  than a UX reason.

## Alternate unlock methods when "away" from home

Idea from 2026-07-17: when strict mode's geofence reads "away" (see PROJECT.md §6/§9 —
currently unknown/away just means strict mode doesn't apply, full stop), offer a
friction-based unlock instead of a free pass — a math problem, a CAPTCHA-style puzzle,
something that costs effort but doesn't require the tag. Would sit alongside the existing
tag/QR (`QrCodeActivity`) unlock paths rather than replacing them. Open question not yet
explored: whether this is meant as a strict-mode substitute specifically for "away", or a
general friction option independent of location.

## Focus mode — hard lockdown until tapped off

Idea from 2026-07-17: a separate mode, toggled on via NFC or QR, that locks down
permanently (no session/time reset, no waiting it out) until explicitly tapped off — unlike
today's per-app budgets, which always self-clear on a timer. Two variants floated:

- **Whitelist instead of blacklist.** Everything else in TapBlokPlus today is blacklist-based
  (`AppSelectionActivity` is a checkbox list of apps *to block*). Focus mode inverts that:
  only the whitelisted apps are usable, everything else is locked.
- **Separate/multiple NFC tags for focus mode**, distinct from the tags used for normal
  per-app unlocks — so a focus-mode tag doesn't accidentally interact with the per-app tag
  paths in `NfcHandlerActivity`, and vice versa.

Overlaps with the tag-differentiation ideas above (this would need its own tag identity
too), but is a distinct mode/concept, not just another tag-to-group mapping.

## Auto-resume the global session on a timer

Idea from 2026-08-12: after the global blocking session is stopped, have it turn itself
back **on** after N minutes instead of requiring a second tap. Note the word "session" is
overloaded here — the *per-app* budget already does this via `resetMinutes` /
`UsageAccountant.applyResetIfDue`. This entry is about the global session only
(`AppMonitoringService` / the `monitoring_active` pref).

Estimated small: roughly half a day, ~150 lines across 5–6 files, no new architecture.
The machinery already exists for scheduled blocking — `ScheduleManager` sets a one-shot
exact alarm (`setAlarmClock`, with an inexact fallback when the exact-alarm permission is
revoked), the non-exported `ScheduleAlarmReceiver` catches it and calls
`startMonitoringService()`. Auto-resume is a third action on that same path, plus two
`AppSettings` keys (enabled + minutes), a third holding the absolute resume timestamp, and
a settings row.

The cost is in four decisions, not the code:

- **Which stops arm the timer.** A manual toggle-off or tag-off should; a scheduled window
  ending should not, or it fights `ScheduleManager`. This rules out arming in
  `AppMonitoringService.onDestroy` — a single choke point, but it cannot tell *why* it was
  stopped. Arming would go at the individual stop call sites instead (`MainActivity`
  toggle, `NfcHandlerActivity.stopSession`, `ShortcutHandlerActivity`, the automation stop
  in `ScheduleReceiver`).
- **Reboot.** Android drops pending alarms on restart, so the stored value must be an
  absolute epoch-ms resume time (not a duration) and `BootCompletedReceiver` has to re-arm
  from it.
- **Visibility.** Without a "resumes in 12m" line in `MainActivity` and a way to cancel,
  blocking snapping back on reads as a bug rather than a feature.
- **Strict mode.** No bypass risk by construction — the timer only ever turns blocking
  *on*. The open question is just whether strict mode permits cancelling a pending resume.
