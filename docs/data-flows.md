# Data flows

The one table the Play Data safety form and the in-app privacy screen are written from (TRD §6.2, §11.6). Add a
row whenever a feature sends or stores data; keep each row to what the shipped code does today.

Default: keystrokes, voice and translations stay on the device. Nothing below sends typed text, translated
text, transcripts, clipboard text or host package names off the device (PC-1, PC-6, PC-10).

## Translation (Sprint 2)

| Flow | Data | Leaves the device? | Where to | When | Notes |
|---|---|---|---|---|---|
| On-device translation (ML Kit Translation 17.0.3) | Source and translated text | No | — | Each translate in the bar, Translator screen or selection sheet | Runs in-process on a downloaded model. Never logged; ML Kit exception messages are dropped (`MlKitErrors`) |
| Language identification (ML Kit Language ID 17.0.6) | First 200 characters of the source text | No | — | Auto-detect source | Model is bundled in the library; no download |
| Translation model download | Language code of the requested model; device and network metadata of an HTTPS request | Yes | Google model download servers, through ML Kit's `RemoteModelManager` (host not chosen by us; confirm with a network capture on device, checklist row Q.3) | Only on an explicit user tap (Offline languages, O4 offer, bar download chip); Wi-Fi only by default | No user text. Unique WorkManager work per language; work input data carries the language tag only |
| ML Kit SDK telemetry (decision 11) | Anonymous SDK usage and diagnostic data (per Google's ML Kit terms; exact fields not documented by the SDK); no text | Yes | Google, through `com.google.android.datatransport` (`transport-backend-cct` 2.3.3, `transport-runtime` 2.2.6, pulled in by `com.google.mlkit:common` 18.11.0 with `firebase-components` 16.1.0) | When ML Kit is used | Not switchable through the SDK. Product/legal to confirm the Data safety wording (likely "App info and performance: diagnostics", collected, not shared, not optional) |
| Cloud translation | — | Not in this build | — | — | Interface and disabled stub only (decision 1, OD-05). Its first-use disclosure and row ship with the real engine |
| Translation history (Translator screen) | Source and translated text, language pair, time | No | Room on the device | One row per edit session, history on by default | To be excluded from backup like other user-content tables (TRD §6.3; Task 9 owns this, confirm when it lands) |
| Translation analytics events | Event name, language tags through `EventCatalog.tag()`, engine, error kind, counts | Per the analytics backend in use | Analytics backend | `translate_*` events (PRD §12) | Never text, never host package names |

ML Kit initialises on first translate use, not at process start (TRD §2.3): the merged `MlKitInitProvider` is
removed, so a user who never translates triggers none of the ML Kit rows above.

## AI rewrite and Polish (Sprint 3)

The one exception to the default above, and only after the user agrees on the app's AI consent screen
(`fork/ai/AiConsentActivity`, which sets `consentAiAt`). The ✦ chip is hidden, and the controller refuses to
send, unless the live field decision has `allowAi && allowCloud` (no password, incognito, no-learning, locked or
private-app field). The device talks only to our kb-api (`BuildConfig.AI_BASE_URL`); it never calls the AI vendor.

| Flow | Data | Leaves the device? | Where to | When | Notes |
|---|---|---|---|---|---|
| AI rewrite (`POST /v1/rewrite`) | Selected text, or the text before the cursor, up to 2,000 characters; tone; UI locale; translate target for the translate tone; a random `client_req_id` | Yes, after consent | kb-api (our backend), which calls the model provider server-side | Each tone tap on the ✦ sheet (a repeat of the same text and tone within the session is served from the in-memory LRU and sends nothing) | Text and output are never logged, put in analytics or exceptions. The LRU is in memory only and dropped on field change, restriction and hide |
| kb-api auth | Firebase App Check token and an anonymous Firebase Auth ID token (no per-install identifier of ours) | Yes, after consent | Firebase (token issue) and kb-api (headers) | First AI request; one prefetch per keyboard show once consent exists | Firebase starts on first use, not at process start. Debug dev builds may use `X-Dev-Uid` instead (`AI_DEV_AUTH`, forced off in beta and release) |
| Report AI output (`POST /v1/ai/report`) | `client_req_id`, `prompt_id`, reason; the output text only when the user ticks "include text" | Yes, on the user's tap | kb-api | Report on the ✦ sheet | Without the tick no text is sent |
| AI analytics events | `ai_request{engine}`, `ai_rewrite_done` (tone, length and latency buckets, action), `ai_polish_done{mode, auto}`, `ai_quota_hit`, `ai_error`, `ai_output_reported`, `consent_result`, `consent_withdrawn` | Per the analytics backend in use, unless the user turned off "Share usage analytics" | Analytics backend | Per PRD §12 | Enums, buckets and booleans only; never text. With the opt-out on, events are dropped before they are queued and again when the queue flushes |
| ✦ Polish (`POST /v1/polish`) | The transcript of the span one dictation just wrote; the dictation language, the target language (the translate pair's target for "Clean up + translate"), the output script setting; a random `client_req_id` | Yes, after consent | kb-api, which calls the model provider server-side | A tap on "Clean up" or "Clean up + translate" within 30 s of the dictation | Same rules as rewrite. The span is replaced only if it still holds exactly the dictated text |
| Auto-polish (Pro only, off by default) | The same as ✦ Polish, for every dictation | Yes, only after the separate auto-polish consent | kb-api | Every dictation that ends normally, while the toggle is on | Needs `consentAiAt`, `consentAutoPolishAt` and Pro (never true before Sprint 4), and the same field gate. Pauses until the next UTC day on a quota error |
| AI consent | `consentAiAt` and `consentAutoPolishAt` timestamps, the `autoPolish` toggle, the output script setting | No | `FeatureSettings` on the device | Agree on the consent screen (`AUTO_POLISH` kind for auto-polish) | Withdrawn from Settings → Private apps → Data and consent, or AI settings (`withAiConsentWithdrawn`) |
| Analytics opt-out | `analyticsOptOut` | No | `FeatureSettings` on the device | "Share usage analytics" switch | Off by default means analytics are shared; turning the switch off stops every event (FR-35) |

The kb-api side (TRD §5.4): request and response text is never logged or stored. The access log has the uid hash,
route, status, latency, `prompt_id@version`, model and token counts. Quota and spend counters are kept per uid
and day in Firestore. Reports are stored for 90 days, and their text only when the user ticked it. The model provider
receives the text to produce the output. A dictionary lookup word goes to the dictionary source only, is never
logged, and stays in a 24 h in-memory cache. The backend is not deployed in Sprint 3, so none of these flows runs in a
shipped build yet (`docs/device-test-plan.md` API.38).

## Remote Config, Analytics and Crashlytics (Sprint 4)

| Flow | Data | Leaves the device? | Where to | When | Notes |
|---|---|---|---|---|---|
| Remote Config fetch | Firebase installation id, app id and version, device locale and SDK metadata (per Google's terms) | Yes, only when Firebase is configured | Google (Firebase Remote Config) | App activity start: activate the cached values, fetch after the first frame (1 h in debug, 12 h in release). Real-time kill-switch listener while an app activity is started | No user content. The IME process never fetches |
| IME config mirror | Catalog keys and values only, plus the activation time | No | `datastore/rc_mirror.json` on the device | Each activation in the app process. Kill-switch updates change only `ai_enabled_global` and `policy_force_sensitive_packages` | The IME reads the mirror. Unknown keys are dropped |
| Firebase Analytics | Catalog events and params only (`EventCatalog`), Firebase app instance id, device and app metadata | Yes, only when Firebase is configured, a UMP result granted `analytics_storage` (`FeatureSettings.analyticsConsentAt`) and the user did not opt out | Google (Firebase Analytics) | Each batched event from the analytics relay, from the first event after consent | Before consent every event goes to the fallback sink (Logcat in debug, dropped in release) and the Firebase sink is never called, so neither the IME nor the app starts the default FirebaseApp for analytics. Pro and ads-off users never run UMP, so they send nothing. Collection, ad id collection and the four Consent Mode v2 defaults (`google_analytics_default_allow_*`) are off in the manifest. Code turns collection on only at the first allowed event, and off at once when consent is denied or the user opts out. Consent Mode v2 (`ad_storage`, `ad_user_data`, `ad_personalization`, `analytics_storage`) follows the UMP row below |
| Analytics consent | `analyticsConsentAt` (epoch ms of the first grant) | No | `FeatureSettings` on the device | Each UMP result: set when `analytics_storage` is granted, cleared when it is denied | Reset to 0 by the local wipe, so Analytics stops until the next UMP result |
| Crashlytics | Crash and non-fatal stack traces with exception class names, area tag, device and app metadata | Yes, only when Firebase is configured and the user did not opt out | Google (Firebase Crashlytics) | Crashes and `NonFatalReporter.report` | Every exception message is dropped (`CrashlyticsReporter.scrub`). Collection is off in the manifest until the app starts it |
| Crashlytics in the keyboard process (S7-obs) | Same as the row above | Yes, only when Firebase is configured, Analytics consent is known (`analyticsAllowed`) and the user did not opt out | Google (Firebase Crashlytics) | From the first moment consent is known in a process, also one the keyboard alone started | `FirebaseGraph.startCrashlyticsIfAllowed`. Before consent nothing starts, so `ImeOnlyColdStartTest` still holds on a fresh install |
| Crashlytics breadcrumbs and custom keys (S7-obs) | Analytics event names (`ev:<name>`, never params); kb-api route label, HTTP status, closed error code and the server's `X-Request-Id`; build type, commit and whether Whisper is enabled | Yes, attached to a later crash or non-fatal report only | Google (Firebase Crashlytics) | Each analytics event and kb-api call, once Crashlytics runs in the process | `Diagnostics.sanitize` keeps short identifiers only. The request id is a random server UUID that matches kb-api's log line. No URL, body, token or uid |
| `kbapi_error` analytics event (S7-obs) | Route label, HTTP status (0 when no response), closed error code or failure kind | Yes, same gate as Firebase Analytics | Google (Firebase Analytics) | Each failed kb-api call except quota (402, which has `ai_quota_hit`) and cancelled calls | `EventCatalog.kbapiError` maps anything not closed to `other` |

## Play Billing and Pro entitlement (Sprint 4)

| Flow | Data | Leaves the device? | Where to | When | Notes |
|---|---|---|---|---|---|
| Play Billing (`:core:billing`, PBL 9.1.0) | Product id `pro`, the chosen base plan and offer token; Google account and payment data stay inside Play | Yes | Google Play | Paywall open (product details), purchase sheet, app start and resume (purchase list) | App process only, never the IME (`ImeAdIsolationTest`). The client never acknowledges: kb-api does. Purchase tokens and order ids are never logged, put in analytics, exceptions or `toString` |
| Entitlement verify and read (`POST /v1/entitlement/verify`, `GET /v1/entitlement`) | The Play purchase token and product id (verify only), plus the kb-api auth headers | Yes | kb-api, which checks the token with the Play Developer API | After a purchase, paywall open and restore. App start and resume (at most once per 5 min) only after AI consent or an earlier entitlement answer. Offline retries at 2, 4 and 8 s, then a unique `VerifyPurchaseWorker` with no input data | kb-api is the only Pro authority (ARCH-006). The answer is ECDSA P-256 signed |
| Pro cache (`FeatureSettings.pro*`) | `proActive`, `proState`, `proExpiresAt`, `proIssuedAt`, `proSignature`, `proCheckedAt` | No | `FeatureSettings` on the device | Each verified kb-api answer | Written only after the signature check. Pro holds until `expires_at` plus 3 days offline. No token is stored. The IME and the app screens read Pro from here only |
| "Fix payment" link | The app package name and the product id `pro` in the URL | Yes, when the user taps the banner | Google Play (`play.google.com/store/account/subscriptions`) | A tap on the Settings home banner in grace or account hold | Opens Play in the browser or the Play app. Nothing else is sent |
| Paywall (S-03) | The trigger (`ai_quota`, `win_back` and so on) and the open time in `paywall_view` and `paywall_close{seconds_bucket}`; Play product details for `pro` | Analytics: as the Firebase Analytics row. Play: yes | Firebase Analytics (catalog events only); Google Play | Each paywall open and close. Open also runs `refresh(PAYWALL_OPEN)` (the entitlement row) and loads the product details. Restore runs the entitlement verify for an owned purchase | Prices and trial terms come from `ProductDetails` only. No purchase token or user content in events |
| Paywall frequency (`FeatureSettings.paywallOnboardingShownAt`, `winBackShownCount`, `winBackLastShownAt`) | One time stamp and a count | No | `FeatureSettings` on the device | When O6 or the Home win-back card shows | O6 shows once ever. The win-back card shows on day 3 and day 10 after `firstOpenAt`, at most 2 times, never for Pro |

## Ads and consent (Sprint 4)

App process only. The keyboard never loads UMP or GMA (`ImeAdIsolationTest`, `ImeOnlyColdStartTest`), and neither SDK runs at process start (`MobileAdsInitProvider` removed, `verify<Variant>NoAdAutoInit`). Pro users and `ads_enabled_global = false` start neither SDK.

| Flow | Data | Leaves the device? | Where to | When | Notes |
|---|---|---|---|---|---|
| UMP consent (`:core:ads`, UMP 4.0.0) | Consent request with device and app metadata and the advertising id (per Google's UMP terms); the user's consent choices | Yes | Google (User Messaging Platform) | Each cold start of the main Activity after onboarding, for a non-Pro user with `ads_enabled_global` on. The form shows only where consent is required | UMP stores the IAB TCF v2 strings (`IABTCF_*`) in the app's default shared preferences. The app reads `gdprApplies`, `PurposeConsents` and `VendorConsents` only to set Consent Mode v2 for Analytics. Debug may force the EEA geography |
| Consent Mode v2 to Analytics | Four granted or denied flags | Per the Firebase Analytics row | Firebase Analytics | Each UMP result | No ad requests: all denied. Outside GDPR: all granted. Under GDPR, all need Google vendor consent (755): storage from purpose 1, ad user data from purposes 1 and 7, personalisation from purposes 3 and 4 |
| Google Mobile Ads SDK start (GMA 25.5.0) | AdMob app id, advertising id (`AD_ID` permission), device, app and network metadata, SDK diagnostics (per Google's AdMob terms) | Yes | Google (AdMob) | Once per process, after UMP allows ad requests (`canRequestAds`), on a background thread | Ad units load only from S4 Task 7 placements (rows below). Debug and beta use Google's sample app id, so only test ads can serve. SDK exceptions are caught and reported as class name and stack only (`safeAdCallback`) |
| Ad requests (S4 Task 7: `app_open`, `inter_feature_exit`, `banner_home`, `native_translator`, `native_history`) | The ad unit id from Remote Config (`ad_unit_<placement>`) plus the GMA request metadata of the SDK start row | Yes | Google (AdMob) | App-open preload after the SDK is `READY`; interstitial preload; banner on Home; native as the last item of Translator and History. Never for Pro, in the first session, or with an empty unit id | No user content goes into a request. An empty unit id turns the placement off. Rules in `:core:ads` `AdEligibility`; caps in `AdCapPolicy` |
| `ad_paid_event` (`app/ads/PaidEventLogger`) | `placement`, `format`, `value_micros` (Long), `currency` (ISO 4217 or `other`), `precision` | Per the Firebase Analytics row | Firebase Analytics, through the consent-aware relay | Each GMA paid callback (impression-level revenue) | No ad unit id, ad content, advertising id or user content. A failing sink never throws into the SDK |
| `ads_state.json` (`:core:ads` `DataStoreAdCapStateStore`) | Ad show records (placement, format, time), session count, last background time, feature-use count, last interstitial and app-open times | No | App files (`files/datastore/ads_state.json`), app process only | Each ad show, session start, background and feature use | Counts and time stamps only. Feeds the frequency caps and the session and feature-use rules. Reset by Delete my data (`AdsAppGraph.clearAdState`) and removed with the app data |

## In-app update (Sprint 4)

App process only (Home). The keyboard never loads the Play update client.

| Flow | Data | Leaves the device? | Where to | When | Notes |
|---|---|---|---|---|---|
| Update check (`fork/update/UpdateController`) | The package name and installed version, which Play already has | Yes | Google Play (the Play Core app-update client) | On Home resume, at most once per 24 h, after onboarding, never for a text-selection or share entry. A declined immediate update asks again on the next Home resume | No account, text or device id is added by the app. Nothing goes to kb-api |
| `updateCheckedAt` | The time of the last finished check | No | `FeatureSettings` on the device | After a check | Local only, never sent |
| `update_prompt` | `type` (`flexible`, `immediate`), `result` (`accepted`, `declined`, `failed`) | Yes, with analytics consent | Firebase Analytics, through the consent-aware relay | Once per shown update dialog | No version number or user content |

## Themes and key sounds (Sprint 4)

| Flow | Data | Leaves the device? | Where to | When | Notes |
|---|---|---|---|---|---|
| Theme choice | The day and night theme ids (`theme__day_theme_id`, `theme__night_theme_id`, upstream preferences) | No | Upstream preferences on the device | Apply on the Themes screen; `PremiumThemeGuard` on keyboard start after Pro lapses | Local only, never sent |
| `keySound` | `off`, `system`, `soft`, `crisp`, `wood` or `pop` | No | `FeatureSettings` on the device | Key sound choice on the Themes screen | Local only, never sent. The sounds are bundled (`res/raw`), nothing is downloaded |
| `pendingPremiumThemeId` | The stylesheet id of a premium preset tried without Pro | No | `FeatureSettings` on the device | Apply of a premium preset without Pro. Cleared by any applied theme, which includes the pending one when Pro turns on while the Themes screen is open or on its next open | Local only, never sent |
| `recentColors` | Up to 8 ARGB colour values the user finished with in the colour picker ("Done") | No | `FeatureSettings` on the device | "Done" on the Custom colours screen (S5 Task 8) | Local only, never sent. Reset by Delete my data |
| `customThemeColors` and the Custom colours theme | 4 ARGB values (keys, key text, background, accent) and the Snygg stylesheet built from them, in the internal extension `com.manjul.aikeyboard.themes.custom` (`ime/theme/*.flex`) | No | `FeatureSettings` and the app's internal storage on the device | "Save" on the Custom colours screen (S5 Task 8) | Local only, never sent. No colour value is logged. Delete my data resets `customThemeColors`; the extension stays, like the upstream theme preferences |
| `theme_apply` | `theme_id` (a built-in preset id, else `other`), `premium` (bool) | Yes, with analytics consent | Firebase Analytics, through the consent-aware relay | Once per applied theme | No user content |

## Settings (Sprint 4)

| Flow | Data | Leaves the device? | Where to | When | Notes |
|---|---|---|---|---|---|
| AI quota (`GET /v1/quota`, `:core:ai` `QuotaClient`) | The kb-api auth headers only; no body | Yes, only after AI consent | kb-api | Each open of Settings → AI while `consentAiAt` is set | The answer (`ai_left_today`, `resets_at`, `tier`, optional `ai_daily_limit`) is shown and not stored. No request without consent or a base URL |
| `aiDefaultTone` | One of `fix`, `formal`, `friendly`, `shorter`, `longer`, `emojify` | No | `FeatureSettings` on the device | Settings → AI → Default tone | Puts that tone first on the ✦ sheet. Local only, never sent |
| `consentCloudTranslateAt` | A time stamp, 0 when not given | No | `FeatureSettings` on the device | Withdraw on Settings → Privacy (cloud translation is not in this build, so nothing sets it yet) | Withdraw also sets `cloudTranslateOptIn` to false |
| Consent withdraw (Settings → Privacy) | The consent time stamps (`consentAiAt`, `consentAutoPolishAt`, `consentCloudTranslateAt`, `consentVoiceNoticeAt`) set to 0 | No | `FeatureSettings` on the device | A confirmed Withdraw tap | `consent_withdrawn{kind}` is logged for the AI and auto-polish kinds only, through the consent-aware relay |
| Ad privacy options | The UMP privacy options form (see the UMP row) | Per the UMP row | Google (User Messaging Platform) | A tap on Settings → Privacy → Ad privacy options, shown only when UMP requires it | App process only |
| Restore purchases (Settings → Subscription) | As the entitlement verify row | Yes | Google Play and kb-api | A tap on Restore purchases | `restore_purchases{found}` (a boolean) through the consent-aware relay |

## Suggestions and the user dictionary (Sprint 3)

| Flow | Data | Leaves the device? | Where to | When | Notes |
|---|---|---|---|---|---|
| Suggestions and autocorrect | The word being typed and the previous word | No | — | Every keystroke while suggestions are on and the field allows the strip | Dictionaries are bundled in the APK (`assets/dict/<lang>.sdict`, FrequencyWords and urduhack lists); nothing is downloaded. Candidates and typed words are never logged (the upstream candidate debug logs were removed) |
| Learned words (`user_word`, `user_bigram` in `AppDatabase`) | Words the user accepted and the word before them, lower-cased, with a use count and last-used time; words the user removed are kept as blocked | No | Room on the device | On accepting a word, only when the field decision allows learning and the keyboard is not in incognito (PC-1) | Up to 5,000 words per language, least recently used evicted first. Not in backups (`AppDatabase` is not on the backup include list). Deleted with Settings → Suggestions and autocorrect → Clear learned words |
| Suggestion settings | `suggestionsEnabled`, `autocorrectLocales` | No | `FeatureSettings` on the device | Settings → Suggestions and autocorrect | |

## Content packs (Sprint 5)

`:core:content` reads a signed manifest and downloads dictionary and sticker packs from the content CDN
(`aikb.content.baseUrl`). Debug builds without a base URL read the fixture content from the app assets instead. Beta and
release builds without one send nothing.

| Flow | Data | Leaves the device? | Where to | When | Notes |
|---|---|---|---|---|---|
| Manifest fetch (`ManifestCache`, `HttpContentSource`) | A `GET` of `manifest.json` and `manifest.json.sig`; no body | Yes, the request only | Content CDN | At most once a day, when a content screen asks for the manifest | No identifier: no auth header, no App Check token, no cookie, no query string, the fixed User-Agent `AIKeyboard-Content/1`. A failed request is tried again on the next ask. The manifest (at most 1 MiB) is used only when its ECDSA signature matches `CONTENT_PUBLIC_KEY`. A rejected answer also counts as the day's fetch |
| Pack download (`PackDownloader`, `PackDownloadWorker`) | A `GET` of each pack file named in the signed manifest | Yes, the request only | Content CDN | On a tap to download a pack; waits for Wi-Fi while `contentWifiOnly` is on (the default). Dictionary packs queue in `PackDownloadWorker` with an unmetered constraint. A sticker pack downloads in the IME process, and only when `contentWifiOnly` is off or the active network is not metered. Otherwise the panel shows "Waits for Wi-Fi" and sends nothing | Same request rules as the manifest fetch. Each file is streamed to disk and must match the manifest size and SHA-256. A download stops as soon as it passes that size. On a mismatch, an error or a cancellation nothing is kept. `pack_download_start` and `pack_download_done` carry `lang` (`en` or `mul`), `kind`, a size bucket and the result, never a URL |
| Pack and manifest storage | The downloaded pack files and the last good signed manifest | No | App files (`files/content/<kind>/<id>/<version>/`, `files/content_manifest/`) | After a good download or fetch | Public content, no user data. Not in backups. Deleted by Delete my data |
| Dictionary lookup (`POST /v1/dictionary`, `:core:ai` `DictionaryClient`) | The looked-up word, the language (`en`) and the kb-api auth headers | Yes | kb-api, which sends only the word and the language to the dictionary source (OD-11, the Free Dictionary API) | Only from an app action: a search on the Dictionary screen or the "Define" text-selection action, for a word the offline pack and the 30-day cache do not have. Only while online, with "Online dictionary" on (the default) and `consentAiAt` set (`DictionaryRepository`) | The device never calls the source. The word is user content: never logged on the device or on kb-api. kb-api keeps answers in memory for 24 h by `(lang, word)`, not tied to a uid, and limits lookups to 60 a minute per uid. Without `DICTIONARY_SOURCE_URL` kb-api answers 503 and nothing leaves kb-api. The keyboard's definition card never calls it: it reads the offline pack only (`lookupOffline`), so a typed word never reaches the network from the keyboard. Without AI consent the screen and "Define" stay offline-only |
| Online dictionary cache (`dictionary_entry` in `AppDatabase`) | Definitions fetched for a looked-up word, with the word | No | Room on the device | After an online lookup that found the word. A row is used for 30 days, then fetched again | The looked-up word is user content: never logged. Not in backups. Cleared by Delete my data |
| Sticker tables (`sticker_pack`, `sticker` in `AppDatabase`) | Pack id, title, version, premium flag, file paths and keywords | No | Room on the device | Written by `StickerRepository.install` after a pack download passed its size and SHA-256 check (sticker panel, S5 Task 6) | No user data. Cleared by Delete my data |
| Bundled starter stickers (`fork/stickers/BundledStarterPack`) | The 8 free PNGs of `assets/stickers/starter/` (our own art, no user data) | No | App `no_backup/stickers_bundled/starter/` | On the first sticker panel open | Copied once so the panel can hand out files. Not removed by Delete my data (APK content) |
| Sticker share (`fork/stickers/StickerInserter`) | One sticker PNG, as a read-only `content://<app>.provider.file/share/<uuid>.png` URI | Only to the app the user types in | The host app: `commitContent` with `INPUT_CONTENT_GRANT_READ_URI_PERMISSION` if the field accepts `image/png`; else an `ACTION_SEND` with `setPackage(<host>)` and `FLAG_GRANT_READ_URI_PERMISSION`; else (API 33+) the clipboard, with `EXTRA_IS_SENSITIVE=false` | On a sticker tap in the panel | The panel and every tap need `allowCloud` and a field that is not sensitive. A premium sticker needs Pro (re-checked on insert). The host package only addresses the share intent; it is never logged. The clipboard fallback is not marked sensitive, so the URI likely also lands in the keyboard's own clipboard history (upstream behavior, unchanged). Delete my data clears that history and the cached file. No ad |
| Sticker share cache (`fork/stickers/ShareCache`) | Copies of the sent sticker PNGs, under random names | No | App `cache/share/<uuid>.png`, the only FileProvider path for stickers | Each sticker sent | Files older than 24 h are deleted at IME start and at each panel open. Cleared by Delete my data |
| `sticker_send` analytics event | `pack_id` (snake_case, else `other`), `premium` and `method` (`commit_content`, `share`, `clipboard`) | Per the analytics backend in use | Analytics backend | Once per sticker that reached the host | Never the host package, a URI or a file name |
| User phrases and favourites (`user_phrase`, `phrase_favourite` in `AppDatabase`) | Phrases the user saved, an optional translation and target language; favourite references (`c:<id>`, `u:<id>`) | No | Room on the device | Written by the Phrasebook screen (S5-phrasebook): add, edit or delete an own phrase (1 to 300 characters), or tap a star | User content: never logged, never in analytics, never sent. Not in backups. Cleared by Delete my data |
| Phrasebook DB copy (`PhrasebookReader`) | The bundled `assets/phrasebook/phrasebook-1.db` (our own English phrases, no user data) | No | App `no_backup/phrasebook-<version>.db` | On the first Phrasebook screen open; older versions are deleted | Opened read-only. Not in backups (`no_backup`). Public content |
| Phrase translation (`PhrasebookAppGraph`, ML Kit on device) | The English text of a catalogue phrase or of the user's own phrase | No | The ML Kit model on the device | When a Phrasebook category opens or the target language or its pack changes | Uses `MlKitTranslationEngine` directly, never the engine router, so no cloud engine is reached (FR-22 AC2). Without the pack the row shows English and "Download language"; that button starts the same model download as Offline languages. Translations are kept in memory only (LRU of 256) and Delete my data clears them. Nothing is logged |
| Phrase speech, Copy and "Send via keyboard" | The shown phrase text (translation, else English) | Only where the user sends it | The on-device TTS engine; the clipboard; the app the user picks in the share sheet (`ACTION_SEND` `text/plain`) | On a tap on a row, or on Copy or "Send via keyboard" in the row menu | The user picks the target app. No analytics event, no log line |
| `contentWifiOnly` | A boolean | No | `FeatureSettings` on the device | Content download setting. The Offline languages Wi-Fi switch sets it with the translation and Whisper switches | Reset to on by Delete my data |
| Dictionary pack lookup (`DictionaryPackReader`) | The looked-up word, read against the installed pack | No | The pack file on the device | Every Dictionary screen search, "Define" and long-press on a keyboard suggestion | Read-only SQLite query. Nothing is stored or logged |
| `dictionary_lookup` event | `offline` (no online answer was used) and `found` booleans | Yes, when analytics is allowed | Analytics relay | Once per query on the screen, "Define" and the keyboard card | Never the word, the definitions or the source app |
| `onlineDictionary` | A boolean | No | `FeatureSettings` on the device | The Dictionary screen menu switch (default on) | Off keeps the screen and "Define" offline-only |

## Clipboard history (Sprint 1, encrypted in Sprint 5)

| Flow | Data | Leaves the device? | Where to | When | Notes |
|---|---|---|---|---|---|
| Clipboard history (`clipboard_history` Room DB, upstream `ClipboardManager`) | Copied text, its time, pinned flag and MIME types; image and video clips as files | No | Room on the device; media in `no_backup/clipboard_files/` and the `clipboard_files` DB | Only while clipboard history is on (off by default) and the field decision allows it; sensitive clips and OTPs are never stored (S1) | Encrypted at rest: the text column is AES-256-GCM (`e1:` prefix) with a key in AndroidKeyStore (`aikb_clipboard_v1`, no user auth). Rows from before S5 are sealed once at start, then the DB is compacted (VACUUM) so no old plaintext stays in free pages. If the compaction fails, an empty mark file (`no_backup/clipboard_compaction.pending`, no content) keeps it owed, and it is retried at each start until it succeeds. The mark is then deleted. A lost key (a bad GCM tag from a present key, or a permanently invalidated or unrecoverable key) deletes all rows, the media files and the key, once per key generation, with one WARN without content. If the key store is only unavailable, sealed rows are hidden, new clips are not stored and nothing is deleted. Image and video files are not encrypted (plan decision 15). The `clipboard_files` DB metadata, including `DISPLAY_NAME`, is plaintext. Not in backups. Cleared by Delete my data. The in-app Backup export (upstream Backup screen) writes history text as plain JSON to a file the user chose. This is a user-initiated export |
| Clipboard smart chips (`fork/clipboard/SmartChips`) | Emails, links and phone numbers found in a shown text item | No | — | At render time in the clipboard panel; none on a masked item | Never stored, logged or sent to analytics. A tap commits the value to the focused field |

## Roman typing (Sprint 6)

| Flow | Data | Leaves the device? | Where to | When | Notes |
|---|---|---|---|---|---|
| Roman typing mappings | Roman word and native word pairs that the user saves | No | Room translit_mapping on the device | When the user saves a mapping in settings or from the long-press card | Never in incognito or a no-learning field. Cleared by Clear data. Not backed up. |
| `translit_commit` event | `lang` (`ur` or `hi`) and `source` (`candidate` or `latin`) | Yes, when analytics is allowed | Analytics relay | Sampled at 1% for each Roman typing commit (a strip tap or a space commit) in the host field or the Translate bar | Never the Roman word, the committed text, a length or the host app |

## Delete my data (Sprint 4)

Settings → Privacy → Clear data and Delete my data both open one screen (`fork/privacy/DeleteDataScreen`). It has
two actions and one "also remove downloaded models" checkbox.

| Flow | Data | Leaves the device? | Where to | When | Notes |
|---|---|---|---|---|---|
| Account delete (`POST /v1/account/delete`, `:core:ai` `AccountClient`) | A random `client_req_id` and the kb-api auth headers; no other body | Yes | kb-api, which deletes the uid's quota and spend counters, reports and entitlement record | A confirmed "Delete everything" tap | Sent even without AI consent, because deletion is a right and not an AI feature. The device is wiped only after `{"deleted": true}`. On an error nothing is wiped and the user can retry. Two taps send one request |
| `delete_data` | No params | Yes, with analytics consent | Firebase Analytics, through the consent-aware relay | Once, after the server confirmed the delete and before the device wipe | Not logged for "Clear on device only" or on a failure |
| Device wipe (`fork/privacy/DataWiper`) | Removes: translation history, `user_word`, `user_bigram`, the Sprint 5 content tables (`user_phrase`, `phrase_favourite`, `dictionary_entry`, `sticker_pack`, `sticker`), the downloaded content packs and the cached manifest (on disk and in memory; pending and running pack downloads are cancelled first), the upstream user dictionary (`floris_user_dictionary`, opened directly, whatever `enableFlorisUserDictionary` is), clipboard history and its files, `FeatureSettings` (consents, private apps, chip order, voice, translate, AI and theme settings), `ads_state.json`, the in-memory AI LRU, and the models when asked | No | — | After a confirmed server delete, or on "Clear on device only" | If a step fails, the other steps still run, and the screen says that some data on this device was not cleared. It offers a retry of the device wipe only, never of the server call. Keeps `onboardingDone`, `analyticsOptOut` (the user's privacy choice survives) and the signed `pro*` cache, which the entitlement refresh after the wipe checks again. Keeps `rc_mirror.json` (config only) and the upstream keyboard and theme preferences |
| Firebase reset (`:core:firebase` `FirebaseDataResetter`) | Deletes the Firebase installation id, resets the Analytics app instance id, signs out the anonymous Auth user | Yes, the installation delete call | Google (Firebase) | Part of the device wipe, only when Firebase is configured | A new anonymous uid is issued on the next kb-api call |
| Entitlement refresh | As the entitlement verify and read row | Yes | kb-api | After each wipe | The Pro cache follows the kb-api answer, as in the entitlement rows |

A Google Play subscription is not cancelled by either action. The screen says so and links to Play
(`PlayLinks.openManageSubscription`).

## SDK inventory (Data safety diff check)

`scripts/check-data-flows.sh` (CI, after Assemble debug) reads the release runtime classpath. Every ads, consent,
Firebase, billing, ML Kit and Play artifact in it must be named below as `group:artifact`. A new artifact fails CI
until it has a row here and its data flow is described in a section above.

| SDK | Artifacts | Data flow section |
|---|---|---|
| Google Mobile Ads | `com.google.android.gms:play-services-ads`, `com.google.android.gms:play-services-ads-api`, `com.google.android.gms:play-services-ads-identifier` | Ads and consent |
| User Messaging Platform | `com.google.android.ump:user-messaging-platform` | Ads and consent |
| Play Billing | `com.android.billingclient:billing`, `com.android.billingclient:billing-ktx` | Play Billing and Pro entitlement |
| Play in-app update | `com.google.android.play:app-update`, `com.google.android.play:app-update-ktx`, `com.google.android.play:core-common` | In-app update |
| Play Integrity (through App Check) | `com.google.android.play:integrity`, `com.google.android.play:hsdp` | AI rewrite and Polish (kb-api auth) |
| Firebase Analytics | `com.google.firebase:firebase-analytics`, `com.google.firebase:firebase-measurement-connector` | Remote Config, Analytics and Crashlytics |
| Firebase Crashlytics | `com.google.firebase:firebase-crashlytics`, `com.google.firebase:firebase-sessions` | Remote Config, Analytics and Crashlytics |
| Firebase Remote Config | `com.google.firebase:firebase-config`, `com.google.firebase:firebase-config-interop`, `com.google.firebase:firebase-abt` | Remote Config, Analytics and Crashlytics |
| Firebase App Check and Auth | `com.google.firebase:firebase-appcheck`, `com.google.firebase:firebase-appcheck-interop`, `com.google.firebase:firebase-appcheck-playintegrity`, `com.google.firebase:firebase-auth`, `com.google.firebase:firebase-auth-interop` | AI rewrite and Polish (kb-api auth) |
| Firebase Installations | `com.google.firebase:firebase-installations`, `com.google.firebase:firebase-installations-interop` | Remote Config, Analytics and Crashlytics; Delete my data |
| Firebase core and transport (no own data flow) | `com.google.firebase:firebase-bom`, `com.google.firebase:firebase-common`, `com.google.firebase:firebase-components`, `com.google.firebase:firebase-annotations`, `com.google.firebase:firebase-datatransport`, `com.google.firebase:firebase-encoders`, `com.google.firebase:firebase-encoders-json`, `com.google.firebase:firebase-encoders-proto` | The rows of the Firebase SDKs above and ML Kit SDK telemetry |
| ML Kit | `com.google.mlkit:common`, `com.google.mlkit:translate`, `com.google.mlkit:language-id`, `com.google.mlkit:language-id-common` | Translation |
