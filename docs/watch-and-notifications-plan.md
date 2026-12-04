# Watch and notification plan

Status: implementing (Android first; iOS watch deferred, see §7)

## 1. Current state

### Message path

| Piece | Location | Role |
|---|---|---|
| `HermesGateway` | `app/.../gateway/HermesGateway.kt` | Snapshot contract only (connection, sessions, chat snapshots). |
| `HermesChatSession` | `gateway/HermesChatSession.kt` | Transport-agnostic session RPC surface (`resume`, `submitPrompt`, …). |
| `HermesChatGateway` | `gateway/HermesChatGateway.kt` | Ticketed JSON-RPC WebSocket client (direct mode). |
| `HermesChatConnection` | same file | Decodes events into `HermesChatEvent`. |
| `HermesCloudClient` / `HermesCloudViewModel` | `connection/` | Nous Portal discovery and the cloud server target. |
| `HermesConnectionViewModel` | `connection/HermesConnectionViewModel.kt` | Owns the activity-scoped socket, applies transcript events, and posts turn notifications. |

The live socket is owned by the view model (`ProductionFactory` builds a Ktor
client with `EncryptedHermesCookieStorage` and `KtorWsTicketClient`). A
notification receiver or worker cannot borrow it; `NotificationReply.kt`
already documents and degrades around that boundary.

### Notifications

- `HermesTurnNotificationService` is a `connectedDevice` foreground service
  that renders one ongoing anchor notification (running turns or idle
  connection). `ConnectionAnchorRegistry`/`ConnectionAnchorState` let the
  service paint state published by the UI process without owning a socket.
- `SessionNotificationPoster` posts per-session attention/completion
  notifications directly (no service needed).
- Channels before this change: three hardcoded English names
  (`Active Hermes tasks`, `Hermes needs attention`, `Completed Hermes tasks`).
- Completion notifications only fire for turns the app observed; a run that
  finishes while the phone is asleep, or a GitHub Actions build, produced
  nothing. That is the "watches never worked" report.

### Branding remnants found (user-visible)

- `res/values/strings.xml`: `app_name` = `Mercury`.
- Shared-core notification headings: `Mercury finished`, `Mercury task failed`,
  `Mercury task was cancelled`.
- Relay-facing UI and error strings: `RelayConnectPanel`,
  `ConnectionReducers`, `RelayViewModel`, `HermesConnectionViewModel`
  ("Mercury Relay chat is unavailable"), Relay exception messages, and
  `RelayFoldersContract` fallbacks.
- Not user-visible and intentionally kept: package/namespace
  `com.unsupportedpastels.*`, iOS symbols, style names `Theme.Mercury`,
  log tag `MercuryRelay`, and the `mercury-core` module/package path.

### Build and test state at start

- `main` did not compile: five pre-existing errors (a suspend function
  reference in `closeRelayReader`, `android.app.RemoteInput` passed to
  `NotificationCompat`, `List<Pair>.toMutableMap()`, a removed
  `onTranscriptCachingChanged` argument, and `.dp` applied to `Dp`). They were
  fixed first; every later verification runs on a compiling tree.
- Gates: `./gradlew :app:testDebugUnitTest lintDebug assembleDebug` and
  `./gradlew :shared:mercury-core:check` (AGENTS.md). CI: `.github/workflows/`
  (`android-ci.yml` runs the same Android gate on push to `main`).

## 2. Branding

- `app_name` → **Ariel**; completion headings and every relay string above →
  **Ariel**. Android settings channel names come from resources so the Korean
  build shows Korean names.
- Do **not** rename the application ID, namespace, module paths, iOS symbols,
  theme resource names, or the `MercuryRelay` diagnostics tag: those are
  compatibility surfaces, not branding.

## 3. Notification channels

Five channels, names only, from `values/strings.xml` and
`values-ko/strings.xml`, resolved with `getString` inside
`HermesTurnNotificationService`:

| Constant | ID | Importance | EN | KO |
|---|---|---|---|---|
| `CHANNEL_ACTIVE` | `hermes_active_tasks` | LOW | Background connection | 백그라운드 연결 유지 |
| `CHANNEL_ATTENTION` | `hermes_task_attention` | HIGH | Approval & input requests | 승인 · 답변 요청 |
| `CHANNEL_COMPLETE` | `hermes_task_complete` | DEFAULT | Task completed | 작업 완료 알림 |
| `CHANNEL_ERROR` | `ariel_error_alerts` | HIGH | Errors & connection alerts | 오류 · 연결 경고 |
| `CHANNEL_WATCH` | `ariel_watch_notices` | DEFAULT | Scheduled checks & watches | 예약 · 감시 알림 |

Existing IDs are kept so users' per-channel settings survive the upgrade;
Android updates a channel's name the next time it is created with the same ID.
`CHANNEL_ERROR` is used for watch check failures and wake-delivery failures.

## 4. Watch model (shared core)

`shared/mercury-core/.../core/watch/`

- `WatchTagParser` — scans assistant text for
  `<!-- ariel:watch {json} -->`, validates, caps at 3 per message, dedupes by
  canonical key, and `strip()`s the tags from display/preview text.
- `IsoInstant` — dependency-free ISO-8601 parser for `remind_at` (`Z`/`±HH:MM`,
  fractional seconds, leap days, `:60`).
- `GitHubRunPayload` — parses `actions/runs/{id}` and
  `actions/runs?per_page=1` (`workflow_runs[0]`); `isCompleted` requires
  `status == "completed"`.
- `WatchSchedule` — 15-minute first check, ×2 backoff capped at 4 h, 7-day
  expiry.

Tag contract:

```json
<!-- ariel:watch {"v":1,"type":"github_run","repo":"owner/name","run_id":123,"note":"CI"} -->
<!-- ariel:watch {"v":1,"type":"github_run","repo":"owner/name","workflow":"android-ci.yml","branch":"main"} -->
<!-- ariel:watch {"v":1,"type":"remind_at","at":"2026-12-05T09:00:00+09:00","note":"standup"} -->
```

`v` is optional (1 today), `note` is capped at 200 chars, `repo` must match
GitHub's owner/name alphabet. Malformed tags are ignored, never an error.

## 5. Android implementation

```
watch/
  WatchStore.kt        StoredWatch + JSON SharedPreferences store (WatchStorage seam)
  WatchRegistrar.kt    message → watches, idempotent, schedules work
  WatchScheduler.kt    periodic 15 min, run-soon, one-shot reminder
  GitHubRunChecker.kt  anonymous REST poll (public repos)
  WakeMessageSender.kt short-lived headless chat connection → resume → submitPrompt
  WatchWorker.kt       condition evaluation, notification, wake, retries
```

- **Registration.** `HermesConnectionViewModel` calls the registrar on every
  `MessageComplete` (after the completion notification). The store's ID is the
  canonical key, so replays and repeated tags are no-ops.
- **Scheduling.** A unique periodic `WatchWorker` (15 min, network
  constrained) is kept with `KEEP` so app launches do not reset its phase; a
  one-shot `runSoon` reads the condition immediately after registration;
  reminders get a one-shot work at the exact instant (no network constraint so
  the alert fires offline).
- **Completion.** Condition met → post on `CHANNEL_WATCH` → send
  `[자동 감시] … 완료(success/failure). 후속 확인을 진행해 주세요.` through
  the real chat path (`HermesChatGateway` → `resume(durableSessionId)` →
  `submitPrompt`) using the stored origin, encrypted native tokens (refreshed
  when stale) or the encrypted cookie jar. Wake attempts are counted before
  sending and capped at 3; failures alert on `CHANNEL_ERROR`.
- **Failure rules.** 404 = private repo or missing run → alert once and stop.
  Network/rate-limit → retry with the backoff above, alert after 3 consecutive
  failures. No check ever runs more than one worker at a time (unique work).
- **UI.** Session toolbar shows a watch badge only when that session has
  watches; the sheet lists label, status, note/error and a single "Remove"
  action. No manual creation UI: the model tag is the registration surface.

## 6. Verification

- Shared core: parser (valid/invalid/caps/dedupe/strip/ISO), GitHub payload,
  schedule (363 host tests green).
- App JVM: store persistence/dedupe/prune, factory mapping, channel strings in
  both locales (16 tests green).
- `:app:compileDebugKotlin`, `:shared:mercury-core:testAndroidHostTest`.
- CI (`android-ci.yml`) runs the full `testDebugUnitTest lintDebug
  assembleDebug` gate plus the shared `check`; its result is reported with the
  push.

## 7. Deliberate limits

- **iOS:** the shared parser/payload/schedule apply, but the iOS alarm,
  notification channel, and wake transport are not implemented in this change
  (BGTaskScheduler + app-group store would be the equivalent). No iOS file was
  touched; the shared contract is ready for that follow-up.
- **Private repositories:** the phone has no GitHub credential, so anonymous
  `api.github.com` cannot read them. Such watches alert "not found (private
  repository…)" instead of pretending to watch. A device-side GitHub token
  would be the next step if needed.
- **Exactness:** WorkManager is inexact under Doze (minutes of drift, longer
  in deep idle). That is the explicit trade for surviving process death; exact
  alarms would require `SCHEDULE_EXACT_ALARM` and a user grant.
