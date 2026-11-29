# Observability

How to find out what went wrong for users, in the app and in kb-api. Nothing here may carry typed text,
suggestions, transcripts, AI input or output, clipboard text or host package names (see `docs/data-flows.md`).

## What the app sends

| Signal | Where it shows | What it holds | Gate |
|---|---|---|---|
| Crashes | Firebase Crashlytics | Stack traces, exception class names (messages are dropped by `CrashlyticsReporter.scrub`) | Firebase configured, Analytics consent known, not opted out |
| Non-fatals | Crashlytics, "Non-fatals" | `NonFatalReporter.report(area, error)`: a fixed area label plus the stack | Same |
| Breadcrumbs | Crashlytics, the "Logs" tab of each event | `ev:<analytics event name>` for each event, and `kbapi <route> <status> <code>` for each failed kb-api call | Same, and only once Crashlytics runs in the process |
| Custom keys | Crashlytics, the "Keys" tab | `build_type`, `build_commit`, `whisper_enabled`, `kbapi_last_route`, `kbapi_last_status`, `kbapi_last_request_id` | Same |
| Analytics events | Firebase Analytics / BigQuery export | `EventCatalog` events only. `kbapi_error` (route, status, code) counts failed kb-api calls | Firebase configured, UMP granted `analytics_storage`, not opted out |

Crashlytics starts in any process, the keyboard included, once Analytics consent is known
(`FirebaseGraph.startCrashlyticsIfAllowed`, called from `FlorisApplication.init`). Before consent no Firebase SDK
starts, so `ImeOnlyColdStartTest` still passes on a fresh install. Before this change, Crashlytics started only from
an app Activity, so a crash in a process that the keyboard alone started was never reported.

### Non-fatal areas

| Area | When |
|---|---|
| `kbapi_<route>_<status>_<code>` | A kb-api call failed with 5xx, 401, 403 or 400 `bad_request` (`KbApiTelemetry`). Offline, timeouts, quota (402), rate limits (429), refusals (451) and 503 `ai_paused` or `overloaded` are normal and are not non-fatals |
| `delete_data_server_failed`, `delete_data_no_client`, `delete_data_local_wipe_incomplete` | Delete my data failed for the user (`DeleteDataViewModel`) |
| `billing`, `ads_*`, `rc_listen`, `rc_update`, `analytics` | Existing reports from billing, ads, Remote Config and the analytics sink |

### Adding a signal

- A caught error that the user did not see fail: `firebaseGraph().value.reporter.report("<fixed_area>", error)`.
  In code that can run in the keyboard before consent, use `imeSafeReporter` instead.
- Context for the next crash: `firebaseGraph().value.diagnostics.breadcrumb("<fixed label>")` or `setKey`.
  Values pass through `Diagnostics.sanitize`, but never build them from user content.
- A product or health metric: add a factory to `EventCatalog` with closed params, a row in `docs/data-flows.md`
  and a test in `EventCatalogLimitsTest`.

## Matching an app report to kb-api logs

kb-api answers every request with an `X-Request-Id` header and logs it as `request_id` on its access line.

1. In Crashlytics, open the crash or non-fatal and read the `kbapi_last_request_id`, `kbapi_last_route` and
   `kbapi_last_status` keys. The breadcrumbs list the failed calls before it.
2. In Cloud Logging, search `resource.labels.service_name="kb-api" AND jsonPayload.request_id="<id>"`.
3. The access line shows `status`, `error_code`, `latency_ms`, `first_text_ms`, `stream_outcome`, `model` and token
   counts. "View trace details" shows the other lines of the same request.

## kb-api

kb-api logs one JSON line per event with a Cloud Logging severity. Its metrics, alerts, uptime check and log
queries are in `backend/deploy/monitoring/README.md` (the `ai-keyboard-backend` repo).

## Dashboards to look at after a release

- Crashlytics: crash-free users for the new version, top issues, and non-fatals by area.
- Analytics: `kbapi_error` by `route` and `code`, `ai_error` by `reason`, `translate_error` by `reason`,
  `voice_session_end` with `error_code`, `pack_download_done` with `result` not `ok`.
- Cloud Monitoring: the kb-api alert policies, `kbapi_requests` by status and `kbapi_first_text` p50 and p95.
- Play Console: ANR rate and crash rate (Android vitals), and the pre-launch report.
