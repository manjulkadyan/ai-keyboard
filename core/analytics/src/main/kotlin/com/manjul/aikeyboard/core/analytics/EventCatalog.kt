/*
 * Copyright (C) 2026 AI Keyboard contributors
 * Licensed under the Apache License, Version 2.0
 */

package com.manjul.aikeyboard.core.analytics

/**
 * PRD §12 events used so far, plus `ai_request` (TRD §4.14) and the consent events (PRD §10.6). Factories take enums, buckets, language tags and booleans only, so no
 * event can carry text, package names or keystroke counts.
 */
object EventCatalog {
    const val MAX_NAME = 40
    const val MAX_PARAMS = 25
    const val MAX_KEY = 40
    const val MAX_VALUE = 100

    private val LANG_TAG = Regex("^[A-Za-z]{2,3}([-_][A-Za-z0-9]{2,8}){0,3}\$")

    /** Free strings never reach an event: anything that is not a BCP-47-shaped tag becomes "other". */
    private fun tag(s: String) = if (LANG_TAG.matches(s)) s else "other"

    const val ONBOARDING_START = "onboarding_start"
    const val ONBOARDING_STEP_VIEW = "onboarding_step_view"
    const val IME_ENABLED = "ime_enabled"
    const val IME_SELECTED = "ime_selected"
    const val LANGUAGES_SET = "languages_set"
    const val ONBOARDING_COMPLETE = "onboarding_complete"
    const val IME_SESSION_START = "ime_session_start"
    const val FIRST_DICTATION = "first_dictation"
    const val VOICE_SESSION_START = "voice_session_start"
    const val VOICE_SESSION_END = "voice_session_end"
    const val VOICE_PERMISSION_RESULT = "voice_permission_result"
    const val VOICE_UNAVAILABLE = "voice_unavailable"
    const val PRIVACY_PRIVATE_APP_ADD = "privacy_private_app_add"
    const val PACK_DOWNLOAD_START = "pack_download_start"
    const val PACK_DOWNLOAD_DONE = "pack_download_done"
    const val TRANSLATE_DONE = "translate_done"
    const val FIRST_TRANSLATE = "first_translate"
    const val TRANSLATE_ERROR = "translate_error"
    const val TRANSLATE_PREVIEW = "translate_preview"
    const val PROCESS_TEXT_OPEN = "process_text_open"
    const val PROCESS_TEXT_REPLACE = "process_text_replace"
    const val DEEPLINK_UNKNOWN = "deeplink_unknown"
    const val AI_REQUEST = "ai_request"
    const val AI_REWRITE_DONE = "ai_rewrite_done"
    const val AI_POLISH_DONE = "ai_polish_done"
    const val AI_QUOTA_HIT = "ai_quota_hit"
    const val AI_ERROR = "ai_error"
    const val AI_OUTPUT_REPORTED = "ai_output_reported"
    const val CONSENT_RESULT = "consent_result"
    const val CONSENT_WITHDRAWN = "consent_withdrawn"
    const val PURCHASE_START = "purchase_start"
    const val TRIAL_START = "trial_start"
    const val PURCHASE_SUCCESS = "purchase_success"
    const val PURCHASE_FAIL = "purchase_fail"
    const val SUBSCRIPTION_STATE = "subscription_state"
    const val RESTORE_PURCHASES = "restore_purchases"
    const val PAYWALL_VIEW = "paywall_view"
    const val PAYWALL_CLOSE = "paywall_close"
    const val AD_PAID_EVENT = "ad_paid_event"
    const val UPDATE_PROMPT = "update_prompt"
    const val THEME_APPLY = "theme_apply"
    const val DELETE_DATA = "delete_data"
    const val DICTIONARY_LOOKUP = "dictionary_lookup"
    const val STICKER_SEND = "sticker_send"
    const val TRANSLIT_COMMIT = "translit_commit"
    const val KBAPI_ERROR = "kbapi_error"

    /** User property: one of [ProStatus]. */
    const val USER_PROPERTY_PRO_STATUS = "pro_status"

    private val CURRENCY = Regex("^[A-Z]{3}\$")
    private val SNAKE_CASE = Regex("^[a-z][a-z0-9]*(_[a-z0-9]+)*\$")
    private val KBAPI_ROUTE = Regex("^v1(/[a-z]+){1,2}\$")

    val paramRegistry: Map<String, Set<String>> = mapOf(
        ONBOARDING_START to setOf("source"),
        ONBOARDING_STEP_VIEW to setOf("step"),
        IME_ENABLED to setOf("seconds_since_start_bucket"),
        IME_SELECTED to setOf("seconds_since_start_bucket"),
        LANGUAGES_SET to setOf("count", "has_rtl"),
        ONBOARDING_COMPLETE to setOf("skipped"),
        IME_SESSION_START to setOf("subtype", "is_sensitive"),
        FIRST_DICTATION to setOf("lang"),
        VOICE_SESSION_START to setOf("lang", "engine"),
        VOICE_SESSION_END to setOf("duration_bucket", "words_bucket", "end_reason", "error_code"),
        VOICE_PERMISSION_RESULT to setOf("granted"),
        VOICE_UNAVAILABLE to setOf("reason"),
        PRIVACY_PRIVATE_APP_ADD to emptySet(),
        PACK_DOWNLOAD_START to setOf("lang", "kind", "size_bucket"),
        PACK_DOWNLOAD_DONE to setOf("lang", "kind", "size_bucket", "result"),
        TRANSLATE_DONE to setOf("surface", "engine", "src", "tgt", "chars_bucket", "offline"),
        FIRST_TRANSLATE to setOf("surface"),
        TRANSLATE_ERROR to setOf("surface", "reason"),
        TRANSLATE_PREVIEW to setOf("surface", "engine", "src", "tgt"),
        PROCESS_TEXT_OPEN to setOf("action", "editable"),
        PROCESS_TEXT_REPLACE to emptySet(),
        DEEPLINK_UNKNOWN to emptySet(),
        AI_REQUEST to setOf("engine"),
        AI_REWRITE_DONE to setOf("tone", "chars_bucket", "latency_bucket", "action"),
        AI_POLISH_DONE to setOf("mode", "auto"),
        AI_QUOTA_HIT to setOf("feature"),
        AI_ERROR to setOf("reason"),
        AI_OUTPUT_REPORTED to setOf("tone"),
        CONSENT_RESULT to setOf("kind", "agreed"),
        CONSENT_WITHDRAWN to setOf("kind"),
        PURCHASE_START to setOf("plan"),
        TRIAL_START to setOf("plan"),
        PURCHASE_SUCCESS to setOf("plan", "price_tier"),
        PURCHASE_FAIL to setOf("code"),
        SUBSCRIPTION_STATE to setOf("state"),
        RESTORE_PURCHASES to setOf("found"),
        PAYWALL_VIEW to setOf("trigger"),
        PAYWALL_CLOSE to setOf("trigger", "seconds_bucket"),
        AD_PAID_EVENT to setOf("placement", "format", "value_micros", "currency", "precision"),
        UPDATE_PROMPT to setOf("type", "result"),
        THEME_APPLY to setOf("theme_id", "premium"),
        DELETE_DATA to emptySet(),
        DICTIONARY_LOOKUP to setOf("offline", "found"),
        STICKER_SEND to setOf("pack_id", "premium", "method"),
        TRANSLIT_COMMIT to setOf("lang", "source"),
        KBAPI_ERROR to setOf("route", "status", "code"),
    )

    val allNames: List<String> = paramRegistry.keys.toList()

    private fun event(name: String, vararg params: Pair<String, Any>): AnalyticsEvent {
        val allowed = paramRegistry.getValue(name)
        val map = LinkedHashMap<String, Any>()
        for ((k, v) in params) {
            require(k in allowed && k.length <= MAX_KEY) { "param not registered for $name" }
            map[k] = if (v is String) v.take(MAX_VALUE) else v
        }
        return AnalyticsEvent(name, map)
    }

    fun onboardingStart(source: OnboardingSource) = event(ONBOARDING_START, "source" to source.value)

    fun onboardingStepView(step: OnboardingStep) = event(ONBOARDING_STEP_VIEW, "step" to step.value)

    fun imeEnabled(secondsSinceStart: Long) =
        event(IME_ENABLED, "seconds_since_start_bucket" to Buckets.seconds(secondsSinceStart))

    fun imeSelected(secondsSinceStart: Long) =
        event(IME_SELECTED, "seconds_since_start_bucket" to Buckets.seconds(secondsSinceStart))

    fun languagesSet(count: Int, hasRtl: Boolean) = event(LANGUAGES_SET, "count" to count, "has_rtl" to hasRtl)

    fun onboardingComplete(skipped: Boolean) = event(ONBOARDING_COMPLETE, "skipped" to skipped)

    /** [subtype] is the subtype's primary language tag (e.g. "en-US"), never a display or layout name. */
    fun imeSessionStart(subtype: String, isSensitive: Boolean) =
        event(IME_SESSION_START, "subtype" to tag(subtype), "is_sensitive" to isSensitive)

    /** [lang] is a BCP-47 language tag. */
    fun firstDictation(lang: String) = event(FIRST_DICTATION, "lang" to tag(lang))

    fun voiceSessionStart(lang: String, engine: VoiceEngine) =
        event(VOICE_SESSION_START, "lang" to tag(lang), "engine" to engine.value)

    fun voiceSessionEnd(durationMs: Long, words: Int, endReason: EndReason, errorCode: Int?): AnalyticsEvent {
        val params = arrayListOf<Pair<String, Any>>(
            "duration_bucket" to Buckets.duration(durationMs),
            "words_bucket" to Buckets.words(words),
            "end_reason" to endReason.value,
        )
        if (errorCode != null) params += "error_code" to errorCode
        return event(VOICE_SESSION_END, *params.toTypedArray())
    }

    fun voicePermissionResult(granted: Boolean) = event(VOICE_PERMISSION_RESULT, "granted" to granted)

    fun voiceUnavailable(reason: UnavailableReason) = event(VOICE_UNAVAILABLE, "reason" to reason.value)

    fun privacyPrivateAppAdd() = event(PRIVACY_PRIVATE_APP_ADD)

    /** [lang] is the pack's language tag ("mul" for multilingual packs); [bytes] is only reported as a bucket. */
    fun packDownloadStart(lang: String, kind: PackKind, bytes: Long) =
        event(PACK_DOWNLOAD_START, "lang" to tag(lang), "kind" to kind.value, "size_bucket" to Buckets.megabytes(bytes))

    fun packDownloadDone(lang: String, kind: PackKind, bytes: Long, result: PackResult) = event(
        PACK_DOWNLOAD_DONE,
        "lang" to tag(lang),
        "kind" to kind.value,
        "size_bucket" to Buckets.megabytes(bytes),
        "result" to result.value,
    )

    /**
     * A translation committed or shown as final (PRD §12). [src]/[tgt] are BCP-47 tags; [chars] is the
     * source length and is only reported as a bucket. No param can carry the text itself.
     */
    fun translateDone(
        surface: TranslateSurface,
        engine: TranslateEngineParam,
        src: String,
        tgt: String,
        chars: Int,
        offline: Boolean,
    ) = event(
        TRANSLATE_DONE,
        "surface" to surface.value,
        "engine" to engine.value,
        "src" to tag(src),
        "tgt" to tag(tgt),
        "chars_bucket" to Buckets.chars(chars),
        "offline" to offline,
    )

    fun firstTranslate(surface: TranslateSurface) = event(FIRST_TRANSLATE, "surface" to surface.value)

    fun translateError(surface: TranslateSurface, reason: TranslateErrorReason) =
        event(TRANSLATE_ERROR, "surface" to surface.value, "reason" to reason.value)

    /** One bar preview (PRD FR-13 AC7). Callers sample it at 1 % with [RateSampler]; the catalog does not. */
    fun translatePreview(surface: TranslateSurface, engine: TranslateEngineParam, src: String, tgt: String) = event(
        TRANSLATE_PREVIEW,
        "surface" to surface.value,
        "engine" to engine.value,
        "src" to tag(src),
        "tgt" to tag(tgt),
    )

    fun processTextOpen(action: ProcessTextAction, editable: Boolean) =
        event(PROCESS_TEXT_OPEN, "action" to action.value, "editable" to editable)

    fun processTextReplace() = event(PROCESS_TEXT_REPLACE)

    /** A deep link with an unknown route (TRD §4.3.4); the URI is never sent. */
    fun deeplinkUnknown() = event(DEEPLINK_UNKNOWN)

    // AI events (PRD §12, TRD §4.14). Enums and numbers only: no prompt, output, tone label text or field data.

    /** One network call to an AI engine (logged per call, not per LRU hit). */
    fun aiRequest(engine: AiEngineParam) = event(AI_REQUEST, "engine" to engine.value)

    /** A rewrite applied to the field. [chars] is the captured input length, sent only as a bucket. */
    fun aiRewriteDone(tone: AiTone, chars: Int, latencyMs: Long, action: AiAction) = event(
        AI_REWRITE_DONE,
        "tone" to tone.value,
        "chars_bucket" to Buckets.chars(chars),
        "latency_bucket" to Buckets.latency(latencyMs),
        "action" to action.value,
    )

    fun aiPolishDone(mode: PolishMode, auto: Boolean) = event(AI_POLISH_DONE, "mode" to mode.value, "auto" to auto)

    fun aiQuotaHit(feature: AiFeature) = event(AI_QUOTA_HIT, "feature" to feature.value)

    fun aiError(reason: AiErrorReason) = event(AI_ERROR, "reason" to reason.value)

    /** The user reported AI output (Play AI-generated content policy); never says whether text was attached. */
    fun aiOutputReported(tone: AiTone) = event(AI_OUTPUT_REPORTED, "tone" to tone.value)

    /** The user answered a consent screen: [agreed] is true only for an explicit "Agree" (PRD §10.6). */
    fun consentResult(kind: ConsentKind, agreed: Boolean) =
        event(CONSENT_RESULT, "kind" to kind.value, "agreed" to agreed)

    /** The user withdrew a consent in Settings. */
    fun consentWithdrawn(kind: ConsentKind) = event(CONSENT_WITHDRAWN, "kind" to kind.value)

    // Billing events (PRD §12). Never a purchase token, order id or price: only the plan, an ISO currency code
    // (plan decision 24) and closed codes.

    /** The billing flow opened for [plan]. */
    fun purchaseStart(plan: ProPlanParam) = event(PURCHASE_START, "plan" to plan.value)

    /** kb-api verified a purchase that used the free-trial offer. */
    fun trialStart(plan: ProPlanParam) = event(TRIAL_START, "plan" to plan.value)

    /** kb-api verified a paid purchase. [currency] must be an ISO 4217 code, anything else becomes "other". */
    fun purchaseSuccess(plan: ProPlanParam, currency: String) = event(
        PURCHASE_SUCCESS,
        "plan" to plan.value,
        "price_tier" to if (CURRENCY.matches(currency)) currency else "other",
    )

    fun purchaseFail(code: PurchaseFailCode) = event(PURCHASE_FAIL, "code" to code.value)

    /** The verified subscription state changed. */
    fun subscriptionState(state: SubscriptionStateParam) = event(SUBSCRIPTION_STATE, "state" to state.value)

    /** "Restore purchases" finished; [found] is true when kb-api returned Pro. */
    fun restorePurchases(found: Boolean) = event(RESTORE_PURCHASES, "found" to found)

    /** The paywall opened from [trigger] (PRD §10.4). Logged once per open. */
    fun paywallView(trigger: PaywallTriggerParam) = event(PAYWALL_VIEW, "trigger" to trigger.value)

    /** The paywall closed after [seconds] on screen. Only the bucket is sent. */
    fun paywallClose(trigger: PaywallTriggerParam, seconds: Long) = event(
        PAYWALL_CLOSE,
        "trigger" to trigger.value,
        "seconds_bucket" to Buckets.seconds(seconds),
    )

    /** The Play in-app update prompt ended with [result] (S4 Task 8). Logged once per prompt. */
    fun updatePrompt(type: UpdateTypeParam, result: UpdateResultParam) =
        event(UPDATE_PROMPT, "type" to type.value, "result" to result.value)

    /**
     * The user applied a theme from the Themes screen (S4 Task 10), once per apply. [themeId] is a built-in preset
     * id (snake_case, at most 40 characters); anything else is sent as `other`, so no free text can leave.
     */
    fun themeApply(themeId: String, premium: Boolean) = event(
        THEME_APPLY,
        "theme_id" to if (themeId.length <= 40 && SNAKE_CASE.matches(themeId)) themeId else "other",
        "premium" to premium,
    )

    /** The user confirmed Delete my data and kb-api deleted the account (S4 Task 12, PRD §12). No params. */
    fun deleteData() = event(DELETE_DATA)

    /**
     * One submitted dictionary query (S5, PRD FR-21). [offline] is true when no online answer (fresh or cached) was
     * used (F16). The word is never sent.
     */
    fun dictionaryLookup(offline: Boolean, found: Boolean) =
        event(DICTIONARY_LOOKUP, "offline" to offline, "found" to found)

    /**
     * One sticker sent to the host app (S5 Task 6, PRD FR-23), once per insert that worked. [packId] is a manifest
     * or bundled pack id (snake_case, at most 40 characters); anything else is sent as `other`. The host package,
     * the file path and the URI are never sent.
     */
    fun stickerSend(packId: String, premium: Boolean, method: StickerMethod) = event(
        STICKER_SEND,
        "pack_id" to if (packId.length <= 40 && SNAKE_CASE.matches(packId)) packId else "other",
        "premium" to premium,
        "method" to method.value,
    )

    /**
     * One Roman typing commit (S6, PRD FR-24 and §12): a transliteration chip picked, or a space that
     * committed one. [lang] is the native language tag ("ur" or "hi"). Callers sample it at 1%. The Roman
     * word, the committed text and their lengths are never sent.
     */
    fun translitCommit(lang: String, source: TranslitCommitSource) =
        event(TRANSLIT_COMMIT, "lang" to tag(lang), "source" to source.value)

    /**
     * A kb-api call that failed (S7-obs): [route] is a route label such as `v1/rewrite` (anything else becomes
     * `other`), [status] the HTTP status or 0 when no response came, [code] kb-api's closed `error` code or the
     * failure kind (`timeout`, `offline`, `io`; anything not snake_case becomes `other`). No URL, body or id.
     */
    fun kbapiError(route: String, status: Int, code: String?) = event(
        KBAPI_ERROR,
        "route" to if (KBAPI_ROUTE.matches(route)) route else "other",
        "status" to status.coerceIn(0, 599),
        "code" to (code?.takeIf { it.length <= 32 && SNAKE_CASE.matches(it) } ?: "other"),
    )

    /**
     * The ad SDK reported revenue for one impression (S4 Task 7, GMA `OnPaidEventListener`). [placement] is a
     * registered placement id: anything that is not snake_case (an ad unit id, for example) becomes "other". The
     * value stays in micros as a Long. [currency] must be an ISO 4217 code, anything else becomes "other".
     */
    fun adPaidEvent(
        placement: String,
        format: AdFormatParam,
        valueMicros: Long,
        currency: String,
        precision: AdPrecisionParam,
    ) = event(
        AD_PAID_EVENT,
        "placement" to if (placement.length <= 40 && SNAKE_CASE.matches(placement)) placement else "other",
        "format" to format.value,
        "value_micros" to valueMicros,
        "currency" to if (CURRENCY.matches(currency)) currency else "other",
        "precision" to precision.value,
    )
}
