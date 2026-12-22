package com.nazuna.nightbook.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.Telephony
import android.system.Os
import com.nazuna.nightbook.R
import com.nazuna.nightbook.review.SummaryPlan
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import java.time.DayOfWeek
import java.time.YearMonth

/** Per-day counters displayed by the quiet watch notification. */
data class WatchCounters(val watched: Int, val blockedVerification: Int)

/** One entry in the local agent model pool. */
data class AgentModel(
    val id: String,
    val displayName: String,
)

internal data class CharacterPersona(
    val name: String,
    val userAddress: String,
    val style: String,
    val constraints: String,
)

/** The two independent local artwork slots. Their persisted names are part of the data contract. */
enum class ImageSlot(
    internal val filename: String,
    internal val fallbackRes: Int,
    internal val maxEdge: Int,
) {
    AVATAR("avatar_nazuna.jpg", R.drawable.avatar_nazuna, 768),
    BACKGROUND("bg_nazuna.jpg", R.drawable.bg_nazuna, 2048),
}

enum class TomorrowOverride { AUTO, FORCE_WORKDAY, FORCE_RESTDAY }

/** Automatic staged summaries; FIXED_TIMES runs at 12:00 and 18:00 local time. */
enum class AutoSummaryMode { OFF, FIXED_TIMES, EVERY_2H }

/**
 * Single source of truth for small settings. Secrets and preferences stay in a private
 * SharedPreferences file; imported artwork stays in app-private [Context.getFilesDir].
 */
class AppPrefs(context: Context) {
    private val app = context.applicationContext
    private val store = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        synchronized(whitelistLock) {
            if (!store.contains(KEY_WHITELIST)) {
                val packages = DEFAULT_PACKAGES.toMutableSet()
                defaultSmsPackage()?.let(packages::add)
                store.edit().putStringSet(KEY_WHITELIST, packages).apply()
            }
        }
    }

    data class ModelConnection(val baseUrl: String, val key: String)

    fun modelConnection(): ModelConnection {
        val values = store.all
        val baseUrl = (values[KEY_API_BASE_URL] as? String).orEmpty().ifBlank { DEFAULT_API_BASE_URL }
        val bound = values["apiKeyEndpoint"] as? String
        val rawKey = if (bound == null || bound == baseUrl) (values[KEY_API_KEY] as? String).orEmpty() else ""
        val key = SecretCipher.decrypt(rawKey)
        if (rawKey.isNotBlank() && !SecretCipher.isEncrypted(rawKey) && key.isNotBlank()) {
            val encrypted = SecretCipher.encrypt(key)
            if (SecretCipher.isEncrypted(encrypted)) {
                store.edit().putString(KEY_API_KEY, encrypted).putString("apiKeyEndpoint", baseUrl).apply()
            }
        }
        return ModelConnection(baseUrl, key)
    }

    val apiBaseUrl: String get() = modelConnection().baseUrl
    val apiKey: String get() = modelConnection().key

    fun saveModelConnection(baseUrl: String, key: String) {
        val normalized = baseUrl.trim().trimEnd('/').ifBlank { DEFAULT_API_BASE_URL }
        val encrypted = SecretCipher.encrypt(key.trim())
        store.edit().putString(KEY_API_BASE_URL, normalized).putString(KEY_API_KEY, encrypted)
            .putString("apiKeyEndpoint", normalized).apply()
    }

    /**
     * The model pool is stored as a JSON array. The old single-string modelName key is only
     * read once to migrate an existing v0.2 installation into the pool.
     */
    val modelPool: List<AgentModel>
        get() = synchronized(modelPoolLock) { ensureModelPoolLocked() }

    var activeModelId: String
        get() = synchronized(modelPoolLock) {
            val pool = ensureModelPoolLocked()
            val selected = store.getString(KEY_ACTIVE_MODEL_ID, null)?.trim()
            val valid = selected?.takeIf { id -> pool.any { it.id == id } }
            if (valid != null) return valid
            val fallback = pool.firstOrNull()?.id ?: DEFAULT_MODEL_NAME
            store.edit().putString(KEY_ACTIVE_MODEL_ID, fallback).apply()
            fallback
        }
        set(value) {
            synchronized(modelPoolLock) {
                val pool = ensureModelPoolLocked().toMutableList()
                val id = value.trim().ifBlank { DEFAULT_MODEL_NAME }
                if (pool.none { it.id == id }) {
                    pool += AgentModel(id = id, displayName = id)
                }
                store.edit()
                    .putString(KEY_MODEL_POOL, encodeModels(pool))
                    .putString(KEY_ACTIVE_MODEL_ID, id)
                    .putString(KEY_MODEL_NAME, id)
                    .apply()
            }
        }

    val activeModel: AgentModel
        get() {
            val id = activeModelId
            return modelPool.firstOrNull { it.id == id } ?: AgentModel(id, id)
        }

    /** Replaces the model pool; used by the v0.3 model-pool editor/import flow. */
    fun replaceModelPool(models: List<AgentModel>, selectedId: String? = null) {
        synchronized(modelPoolLock) {
            val normalized = models.mapNotNull { model ->
                val id = model.id.trim()
                if (id.isBlank()) null else AgentModel(
                    id = id,
                    displayName = model.displayName.trim().ifBlank { id },
                )
            }.distinctBy { it.id }.ifEmpty { DEFAULT_MODELS }
            val candidate = selectedId?.trim()
            val active = candidate?.takeIf { id -> normalized.any { it.id == id } }
                ?: activeModelId.takeIf { id -> normalized.any { it.id == id } }
                ?: normalized.first().id
            store.edit()
                .putString(KEY_MODEL_POOL, encodeModels(normalized))
                .putString(KEY_ACTIVE_MODEL_ID, active)
                .putString(KEY_MODEL_NAME, active)
                .apply()
        }
    }

    /** Imports a JSON model-pool string; returns false for malformed/empty JSON. */
    fun importModelPoolJson(raw: String, selectedId: String? = null): Boolean {
        val parsed = parseModels(raw)
        if (parsed.isEmpty()) return false
        replaceModelPool(parsed, selectedId)
        return true
    }

    fun exportModelPoolJson(): String =
        synchronized(modelPoolLock) { encodeModels(ensureModelPoolLocked()) }

    fun upsertModel(model: AgentModel, select: Boolean = false) {
        synchronized(modelPoolLock) {
            val id = model.id.trim()
            if (id.isBlank()) return
            val pool = ensureModelPoolLocked().toMutableList()
            val index = pool.indexOfFirst { it.id == id }
            val normalized = AgentModel(
                id = id,
                displayName = model.displayName.trim().ifBlank { id },
            )
            if (index >= 0) pool[index] = normalized else pool += normalized
            val active = if (select) id else activeModelId
            store.edit()
                .putString(KEY_MODEL_POOL, encodeModels(pool))
                .putString(KEY_ACTIVE_MODEL_ID, active)
                .putString(KEY_MODEL_NAME, active)
                .apply()
        }
    }

    var autoSummaryMode: AutoSummaryMode
        get() = AutoSummaryMode.entries.firstOrNull {
            it.name == store.getString(KEY_AUTO_SUMMARY_MODE, null)
        } ?: AutoSummaryMode.FIXED_TIMES
        set(value) = store.edit().putString(KEY_AUTO_SUMMARY_MODE, value.name).apply()

    /** End of the last successful automatic summary window. Zero means never run. */
    var lastAutoSummaryMillis: Long
        get() = store.getLong(KEY_LAST_AUTO_SUMMARY, 0L)
        set(value) = store.edit().putLong(KEY_LAST_AUTO_SUMMARY, value).apply()

    var summaryPlan: SummaryPlan
        get() {
            store.getString("summaryPlan", null)?.let { raw ->
                val decoded = decodeSummaryPlan(raw)
                if (!store.getBoolean("summaryPlanV052Migrated", false)) {
                    store.edit().putBoolean("summaryPlanV052Migrated", true).apply()
                    val oldDefault = SummaryPlan(
                        stages = true,
                        daily = true,
                        fixed = setOf(LocalTime.of(6, 0), LocalTime.NOON, LocalTime.of(18, 0)),
                        intervalHours = 0,
                        days = DayOfWeek.entries.toSet(),
                        from = LocalTime.MIDNIGHT,
                        until = LocalTime.MIDNIGHT,
                        dailyAt = LocalTime.MIDNIGHT,
                    )
                    if (decoded == oldDefault) {
                        val upgradedPlan = SummaryPlan()
                        summaryPlan = upgradedPlan
                        return upgradedPlan
                    }
                }
                return decoded
            }
            val upgraded = runCatching {
                val info = app.packageManager.getPackageInfo(app.packageName, 0)
                info.lastUpdateTime > info.firstInstallTime
            }.getOrDefault(false)
            val legacy = upgraded || store.contains(KEY_AUTO_SUMMARY_MODE) || store.contains(KEY_REVIEW_TIME)
            val plan = if (!legacy) SummaryPlan() else SummaryPlan(
                stages = autoSummaryMode != AutoSummaryMode.OFF,
                fixed = if (autoSummaryMode == AutoSummaryMode.EVERY_2H) emptySet()
                    else setOf(LocalTime.NOON),
                intervalHours = if (autoSummaryMode == AutoSummaryMode.EVERY_2H) 2 else 0,
                until = if (autoSummaryMode == AutoSummaryMode.EVERY_2H) LocalTime.MIDNIGHT else LocalTime.of(18, 0),
                dailyAt = LocalTime.parse(reviewTime),
            )
            store.edit().putBoolean("summaryPlanV052Migrated", true).apply()
            summaryPlan = plan
            return plan
        }
        set(plan) {
            synchronized(summaryPlanLock) {
                store.edit().putString("summaryPlan", encodeSummaryPlan(plan))
                    .putBoolean("summaryPlanV052Migrated", true)
                    .putLong("summaryCursor", System.currentTimeMillis())
                    .apply()
            }
        }

    var summaryCursor: Long
        get() = store.getLong("summaryCursor", 0)
        set(value) = store.edit().putLong("summaryCursor", value).apply()

    internal fun advanceSummaryCursor(plan: SummaryPlan, through: Long) {
        synchronized(summaryPlanLock) {
            if (summaryPlan == plan && through > summaryCursor) summaryCursor = through
        }
    }

    internal fun summaryWindowRetryAt(id: String): Long = store.getLong("summaryWindowRetry:$id", 0)

    internal fun setSummaryWindowRetryAt(id: String, at: Long) {
        val key = "summaryWindowRetry:$id"
        if (at > 0) store.edit().putLong(key, at).apply()
        else if (store.contains(key)) store.edit().remove(key).apply()
    }

    var screenshotMode: String
        get() = store.getString("screenshotMode", "PROMPT") ?: "PROMPT"
        set(value) = store.edit().putString("screenshotMode", value).apply()

    /** Automatically pause background scheduled AI calls once monthly budget reaches 100%. */
    var autoAiBudgetGuardEnabled: Boolean
        get() = store.getBoolean("autoAiBudgetGuardEnabled", true)
        set(value) = store.edit().putBoolean("autoAiBudgetGuardEnabled", value).apply()

    /** Maximum background automatic AI calls per local day (0 = unlimited). */
    var dailyAutoCallLimit: Int
        get() {
            if (!store.getBoolean("dailyAutoCallLimitV062Migrated", false)) {
                val raw = store.getInt("dailyAutoCallLimit", DEFAULT_DAILY_AUTO_CALL_LIMIT)
                val upgraded = if (raw == 8) DEFAULT_DAILY_AUTO_CALL_LIMIT else raw.coerceIn(0, 100)
                store.edit()
                    .putBoolean("dailyAutoCallLimitV062Migrated", true)
                    .putInt("dailyAutoCallLimit", upgraded)
                    .apply()
                return upgraded
            }
            return store.getInt("dailyAutoCallLimit", DEFAULT_DAILY_AUTO_CALL_LIMIT).coerceIn(0, 100)
        }
        set(value) = store.edit()
            .putBoolean("dailyAutoCallLimitV062Migrated", true)
            .putInt("dailyAutoCallLimit", value.coerceIn(0, 100))
            .apply()

    // ----- v0.6.0 Personal Nightbook style & Sleep Room -----

    /** Optional user-defined Day-1 anchor (yyyy-MM-dd) for "第 N 夜"; blank = earliest record. */
    var covenantStartDate: String
        get() = store.getString("covenantStartDate", null).orEmpty().takeIf { DATE_KEY.matches(it) }.orEmpty()
        set(value) {
            val cleaned = value.trim()
            if (cleaned.isEmpty()) store.edit().remove("covenantStartDate").apply()
            else if (DATE_KEY.matches(cleaned)) store.edit().putString("covenantStartDate", cleaned).apply()
        }

    /** Reference beer-can unit price in yuan for Beer Fund unit toggle. */
    var beerCanPriceYuan: Double
        get() = readDouble("beerCanPriceYuan", 8.0).coerceIn(1.0, 100.0)
        set(value) = writeDouble("beerCanPriceYuan", value.coerceIn(1.0, 100.0))

    var beerUnitMode: Boolean
        get() = store.getBoolean("beerUnitMode", false)
        set(value) = store.edit().putBoolean("beerUnitMode", value).apply()

    /** Optional pending profile suggestion JSON generated by biweekly settlement. */
    var pendingProfileSuggestionJson: String
        get() = store.getString("pendingProfileSuggestionJson", null).orEmpty()
        set(value) {
            if (value.isBlank()) store.edit().remove("pendingProfileSuggestionJson").apply()
            else store.edit().putString("pendingProfileSuggestionJson", value.take(2_000)).apply()
        }

    var sleepRoomActive: Boolean
        get() = store.getBoolean("sleepRoomActive", false)
        set(value) = store.edit().putBoolean("sleepRoomActive", value).apply()

    var sleepRoomStartedAt: Long
        get() = store.getLong("sleepRoomStartedAt", 0L)
        set(value) = store.edit().putLong("sleepRoomStartedAt", value.coerceAtLeast(0L)).apply()

    var sleepWakeHour: Int
        get() = store.getInt("sleepWakeHour", 8).coerceIn(4, 13)
        set(value) = store.edit().putInt("sleepWakeHour", value.coerceIn(4, 13)).apply()

    var sleepWakeMinute: Int
        get() = store.getInt("sleepWakeMinute", 30).coerceIn(0, 59)
        set(value) = store.edit().putInt("sleepWakeMinute", value.coerceIn(0, 59)).apply()

    var lastSleepDurationMinutes: Int
        get() = store.getInt("lastSleepDurationMinutes", 0).coerceAtLeast(0)
        set(value) = store.edit().putInt("lastSleepDurationMinutes", value.coerceAtLeast(0)).apply()

    var lastSleepEndedDate: String
        get() = store.getString("lastSleepEndedDate", null).orEmpty()
        set(value) = store.edit().putString("lastSleepEndedDate", value).apply()

    var sleepSnoozedCount: Int
        get() = store.getInt("sleepSnoozedCount", 0).coerceAtLeast(0)
        set(value) = store.edit().putInt("sleepSnoozedCount", value.coerceAtLeast(0)).apply()

    fun enterSleepRoom(nowMillis: Long = System.currentTimeMillis()) {
        store.edit()
            .putBoolean("sleepRoomActive", true)
            .putLong("sleepRoomStartedAt", nowMillis)
            .putInt("sleepSnoozedCount", 0)
            .apply()
    }

    /** Closes an active Sleep Room session and records measured duration when >= 20 min. */
    fun exitSleepRoom(nowMillis: Long = System.currentTimeMillis(), todayDate: String = LocalDate.now().toString()): Int {
        val started = sleepRoomStartedAt
        val durationMin = if (started in 1 until nowMillis) {
            ((nowMillis - started) / 60_000L).toInt().coerceIn(0, 18 * 60)
        } else 0
        val editor = store.edit()
            .putBoolean("sleepRoomActive", false)
            .putLong("sleepRoomStartedAt", 0L)
        if (durationMin >= 20) {
            editor.putInt("lastSleepDurationMinutes", durationMin)
                .putString("lastSleepEndedDate", todayDate)
        }
        editor.apply()
        return durationMin
    }

    fun exportSummaryPlan(): String = encodeSummaryPlan(summaryPlan)

    /** Exports non-secret portable preferences (persona, quotes, impression, model pool, whitelist). */
    fun exportPortableSettings(): JSONObject {
        val persona = characterPersona
        return JSONObject()
            .put("characterName", persona.name)
            .put("characterUserAddress", persona.userAddress)
            .put("characterStyle", persona.style)
            .put("characterConstraints", persona.constraints)
            .put("userCustomQuotes", userCustomQuotes)
            .put("userImpressionProfile", userImpressionProfile)
            .put("apiBaseUrl", apiBaseUrl)
            .put("activeModelId", activeModelId)
            .put("modelPool", JSONArray(exportModelPoolJson()))
            .put("notificationWhitelist", JSONArray(notificationWhitelist.sorted()))
            .put("screenshotMode", screenshotMode)
            .put("autoAiBudgetGuardEnabled", autoAiBudgetGuardEnabled)
            .put("dailyAutoCallLimit", dailyAutoCallLimit)
            .put("aiMessageFilterEnabled", aiMessageFilterEnabled)
            .put("monthlyBudgetYuan", monthlyBudgetYuan)
            .put("tomorrowOverride", tomorrowOverride.name)
            .put("covenantStartDate", covenantStartDate)
            .put("beerCanPriceYuan", beerCanPriceYuan)
            .put("sleepWakeHour", sleepWakeHour)
            .put("sleepWakeMinute", sleepWakeMinute)
    }

    /** Restores portable preferences without ever overwriting or importing secret API keys. */
    fun importPortableSettings(json: JSONObject) {
        if (json.has("characterName") || json.has("characterUserAddress") ||
            json.has("characterStyle") || json.has("characterConstraints")
        ) {
            val current = characterPersona
            characterPersona = CharacterPersona(
                name = json.optString("characterName", current.name).ifBlank { current.name },
                userAddress = json.optString("characterUserAddress", current.userAddress).ifBlank { current.userAddress },
                style = if (json.has("characterStyle")) json.optString("characterStyle", "") else current.style,
                constraints = if (json.has("characterConstraints")) json.optString("characterConstraints", "") else current.constraints,
            )
        }
        if (json.has("userCustomQuotes")) userCustomQuotes = json.optString("userCustomQuotes", "")
        if (json.has("userImpressionProfile")) userImpressionProfile = json.optString("userImpressionProfile", "")
        json.optJSONArray("modelPool")?.let { array ->
            val selected = json.optString("activeModelId", "").ifBlank { null }
            importModelPoolJson(array.toString(), selected)
        } ?: run {
            val active = json.optString("activeModelId", "").trim()
            if (active.isNotBlank()) activeModelId = active
        }
        val restoredBase = json.optString("apiBaseUrl", "").trim().trimEnd('/')
        if (restoredBase.isNotBlank() && restoredBase != apiBaseUrl) {
            // Preserve local key binding safety: updating baseUrl without key leaves credentials unbound.
            store.edit().putString(KEY_API_BASE_URL, restoredBase).apply()
        }
        json.optJSONArray("notificationWhitelist")?.let { arr ->
            val pkgs = buildSet {
                for (i in 0 until arr.length()) {
                    val pkg = arr.optString(i, "").trim()
                    if (pkg.isNotBlank()) add(pkg)
                }
            }
            if (pkgs.isNotEmpty()) notificationWhitelist = pkgs
        }
        val mode = json.optString("screenshotMode", "")
        if (mode in setOf("PROMPT", "SILENT", "OFF")) screenshotMode = mode
        if (json.has("autoAiBudgetGuardEnabled")) {
            autoAiBudgetGuardEnabled = json.optBoolean("autoAiBudgetGuardEnabled", true)
        }
        if (json.has("dailyAutoCallLimit")) {
            dailyAutoCallLimit = json.optInt("dailyAutoCallLimit", DEFAULT_DAILY_AUTO_CALL_LIMIT)
        }
        if (json.has("aiMessageFilterEnabled")) aiMessageFilterEnabled = json.optBoolean("aiMessageFilterEnabled", true)
        val budget = json.optDouble("monthlyBudgetYuan", Double.NaN)
        if (budget.isFinite() && budget >= 0.0) monthlyBudgetYuan = budget
        val override = TomorrowOverride.entries.firstOrNull { it.name == json.optString("tomorrowOverride", "") }
        if (override != null) tomorrowOverride = override
        if (json.has("covenantStartDate")) covenantStartDate = json.optString("covenantStartDate", "")
        val beerPrice = json.optDouble("beerCanPriceYuan", Double.NaN)
        if (beerPrice.isFinite() && beerPrice in 1.0..100.0) beerCanPriceYuan = beerPrice
        if (json.has("sleepWakeHour")) sleepWakeHour = json.optInt("sleepWakeHour", sleepWakeHour)
        if (json.has("sleepWakeMinute")) sleepWakeMinute = json.optInt("sleepWakeMinute", sleepWakeMinute)
    }

    private fun encodeSummaryPlan(plan: SummaryPlan): String = JSONObject()
        .put("stages", plan.stages).put("daily", plan.daily)
        .put("fixed", JSONArray(plan.fixed.sorted().map { it.toString() }))
        .put("interval", plan.intervalHours)
        .put("days", JSONArray(plan.days.map { it.name }.sorted()))
        .put("from", plan.from.toString()).put("until", plan.until.toString())
        .put("dailyAt", plan.dailyAt.toString()).toString()

    fun decodeSummaryPlan(text: String): SummaryPlan {
        val json = JSONObject(text)
        fun items(name: String): List<String> = json.getJSONArray(name).let { array ->
            (0 until array.length()).map(array::getString)
        }
        return SummaryPlan(
            stages = json.getBoolean("stages"), daily = json.getBoolean("daily"),
            fixed = items("fixed").map(LocalTime::parse).toSet(),
            intervalHours = json.getInt("interval").also { require(it in 0..24) },
            days = items("days").map(DayOfWeek::valueOf).toSet(),
            from = LocalTime.parse(json.getString("from")),
            until = LocalTime.parse(json.getString("until")),
            dailyAt = LocalTime.parse(json.getString("dailyAt")),
        )
    }

    var listenerServiceCreatedAt: Long
        get() = store.getLong(KEY_LISTENER_CREATED, 0L)
        set(value) = store.edit().putLong(KEY_LISTENER_CREATED, value).apply()

    var listenerConnectedAt: Long
        get() = store.getLong(KEY_LISTENER_CONNECTED, 0L)
        set(value) = store.edit().putLong(KEY_LISTENER_CONNECTED, value).apply()

    var listenerDisconnectedAt: Long
        get() = store.getLong(KEY_LISTENER_DISCONNECTED, 0L)
        set(value) = store.edit().putLong(KEY_LISTENER_DISCONNECTED, value).apply()

    /** Optional AI pre-filter for notification logs; defaults on for new and upgraded installs. */
    var aiMessageFilterEnabled: Boolean
        get() = store.getBoolean(KEY_AI_FILTER_ENABLED, true)
        set(value) = store.edit().putBoolean(KEY_AI_FILTER_ENABLED, value).apply()

    var lastMessageFilterAt: Long
        get() = store.getLong(KEY_LAST_FILTER_AT, 0L)
        set(value) = store.edit().putLong(KEY_LAST_FILTER_AT, value).apply()

    var lastMessageFilterDeleted: Int
        get() = store.getInt(KEY_LAST_FILTER_DELETED, 0)
        set(value) = store.edit().putInt(KEY_LAST_FILTER_DELETED, value).apply()

    var lastMessageFilterKept: Int
        get() = store.getInt(KEY_LAST_FILTER_KEPT, 0)
        set(value) = store.edit().putInt(KEY_LAST_FILTER_KEPT, value).apply()

    /** Local wall-clock trigger, stored as HH:mm. Invalid edits are ignored. */
    var reviewTime: String
        get() = store.getString(KEY_REVIEW_TIME, null)?.takeIf(CLOCK::matches) ?: DEFAULT_REVIEW_TIME
        set(value) {
            if (CLOCK.matches(value)) store.edit().putString(KEY_REVIEW_TIME, value).apply()
        }

    /** Package names whose notifications may be persisted. Seeded once on first launch. */
    var notificationWhitelist: Set<String>
        get() = store.getStringSet(KEY_WHITELIST, null)?.toSet().orEmpty()
        set(value) {
            store.edit().putStringSet(KEY_WHITELIST, value.toSet()).apply()
        }

    /** End of the last successfully generated review window. Zero means never reviewed. */
    var lastReviewCutoffMillis: Long
        get() = store.getLong(KEY_LAST_REVIEW_CUTOFF, 0L)
        set(value) = store.edit().putLong(KEY_LAST_REVIEW_CUTOFF, value).apply()

    /** Set when a review attempt fails, so the next launch may retry instead of silently skipping. */
    var reviewFailed: Boolean
        get() = store.getBoolean(KEY_REVIEW_FAILED, false)
        set(value) = store.edit().putBoolean(KEY_REVIEW_FAILED, value).apply()

    /** Human-readable reason for the latest failed review; empty after a success. */
    val reviewFailureReason: String
        get() = store.getString(KEY_REVIEW_FAILURE_REASON, null).orEmpty()

    /** A failed attempt must never move the successful cutoff forward. */
    fun markReviewFailed(reason: String) {
        store.edit()
            .putBoolean(KEY_REVIEW_FAILED, true)
            .putString(KEY_REVIEW_FAILURE_REASON, reason.trim().take(500))
            .apply()
    }

    /** Only a fully persisted review may advance the cutoff and clear the fallback state. */
    fun markReviewSucceeded(cutoffMillis: Long) {
        store.edit()
            .putLong(KEY_LAST_REVIEW_CUTOFF, maxOf(store.getLong(KEY_LAST_REVIEW_CUTOFF, 0L), cutoffMillis))
            .putBoolean(KEY_REVIEW_FAILED, false)
            .putString(KEY_REVIEW_FAILURE_REASON, "")
            .apply()
    }

    var tomorrowOverride: TomorrowOverride
        get() = TomorrowOverride.entries.firstOrNull {
            it.name == store.getString(KEY_TOMORROW_OVERRIDE, null)
        } ?: TomorrowOverride.AUTO
        set(value) = store.edit().putString(KEY_TOMORROW_OVERRIDE, value.name).apply()

    // ----- DeepSeek billing monitor -----

    var billingMonth: String
        get() = store.getString(KEY_BILLING_MONTH, null)
            ?.takeIf(MONTH_KEY::matches)
            ?: YearMonth.now().toString()
        set(value) {
            if (MONTH_KEY.matches(value)) store.edit().putString(KEY_BILLING_MONTH, value).apply()
        }

    var monthStartBalance: Double
        get() = readDouble(KEY_MONTH_START_BALANCE, 0.0)
        set(value) = writeDouble(KEY_MONTH_START_BALANCE, value)

    var lastKnownBalance: Double
        get() = readDouble(KEY_LAST_KNOWN_BALANCE, -1.0)
        set(value) = writeDouble(KEY_LAST_KNOWN_BALANCE, value)

    val hasKnownBalance: Boolean
        get() = lastKnownBalance >= 0.0

    var monthlyInputTokens: Long
        get() = store.getLong(KEY_MONTHLY_INPUT_TOKENS, 0L).coerceAtLeast(0L)
        set(value) = store.edit().putLong(KEY_MONTHLY_INPUT_TOKENS, value.coerceAtLeast(0L)).apply()

    var monthlyOutputTokens: Long
        get() = store.getLong(KEY_MONTHLY_OUTPUT_TOKENS, 0L).coerceAtLeast(0L)
        set(value) = store.edit().putLong(KEY_MONTHLY_OUTPUT_TOKENS, value.coerceAtLeast(0L)).apply()

    var monthlyBudgetYuan: Double
        get() = readDouble(KEY_MONTHLY_BUDGET_YUAN, DEFAULT_MONTHLY_BUDGET_YUAN)
        set(value) = writeDouble(KEY_MONTHLY_BUDGET_YUAN, value.coerceAtLeast(0.0))

    var monthlyBudget80Alerted: Boolean
        get() = store.getBoolean(KEY_BUDGET_80_ALERTED, false)
        set(value) = store.edit().putBoolean(KEY_BUDGET_80_ALERTED, value).apply()

    var monthlyBudget100Alerted: Boolean
        get() = store.getBoolean(KEY_BUDGET_100_ALERTED, false)
        set(value) = store.edit().putBoolean(KEY_BUDGET_100_ALERTED, value).apply()

    /**
     * Rolls the token counters and reminder flags when the local month changes.
     * Balance values are intentionally not guessed; the billing refresh/calibration updates them.
     */
    fun ensureBillingMonth(): Boolean {
        val current = YearMonth.now().toString()
        val raw = store.getString(KEY_BILLING_MONTH, null)
        if (raw == null) {
            // Seed the key on first use so a later month boundary can reset counters.
            store.edit().putString(KEY_BILLING_MONTH, current).apply()
            return false
        }
        if (raw == current) return false
        store.edit()
            .putString(KEY_BILLING_MONTH, current)
            .remove(KEY_MONTH_START_BALANCE)
            .remove(KEY_LAST_KNOWN_BALANCE)
            .putLong(KEY_MONTHLY_INPUT_TOKENS, 0L)
            .putLong(KEY_MONTHLY_OUTPUT_TOKENS, 0L)
            .putBoolean(KEY_BUDGET_80_ALERTED, false)
            .putBoolean(KEY_BUDGET_100_ALERTED, false)
            .apply()
        return true
    }

    /** Returns true when the calendar month rolled over during this record. */
    fun recordTokenUsage(inputTokens: Long, outputTokens: Long): Boolean {
        val rolled = ensureBillingMonth()
        if (inputTokens > 0L) monthlyInputTokens += inputTokens
        if (outputTokens > 0L) monthlyOutputTokens += outputTokens
        return rolled
    }

    /** Manual recalibration after a top-up; last-known balance is updated at the same time. */
    fun calibrateBalance(balance: Double) {
        if (!balance.isFinite()) return
        monthStartBalance = balance
        lastKnownBalance = balance
    }

    // ----- Persona / long-term impression / biweekly anchor -----

    internal var characterPersona: CharacterPersona
        get() {
            val values = store.all
            return CharacterPersona(
                name = (values["characterName"] as? String).orEmpty().ifBlank { "七草荠" },
                userAddress = (values["characterUserAddress"] as? String).orEmpty().ifBlank { "西泽" },
                style = (values["characterStyle"] as? String).orEmpty(),
                constraints = (values["characterConstraints"] as? String).orEmpty(),
            )
        }
        set(persona) {
            store.edit()
                .putString("characterName", persona.name.trim().take(40))
                .putString("characterUserAddress", persona.userAddress.trim().take(40))
                .putString("characterStyle", persona.style.trim().take(300))
                .putString("characterConstraints", persona.constraints.trim().take(300))
                .apply()
        }

    /** User's optional extra Nazuna lines, appended to the system persona by later batches. */
    var userCustomQuotes: String
        get() = store.getString(KEY_CUSTOM_QUOTES, null).orEmpty()
        set(value) = store.edit().putString(KEY_CUSTOM_QUOTES, value.trim().take(4_000)).apply()

    /** Roughly 400 characters; future biweekly reviews may iterate this profile. */
    var userImpressionProfile: String
        get() = store.getString(KEY_IMPRESSION_PROFILE, null).orEmpty()
        set(value) = store.edit().putString(KEY_IMPRESSION_PROFILE, value.trim().take(400)).apply()

    var currentBiweeklyStartDate: String
        get() {
            val stored = store.getString(KEY_BIWEEKLY_START, null)
            if (stored != null && DATE_KEY.matches(stored)) return stored
            val start = biweeklyPeriodStart(LocalDate.now()).toString()
            store.edit().putString(KEY_BIWEEKLY_START, start).apply()
            return start
        }
        set(value) {
            if (DATE_KEY.matches(value)) store.edit().putString(KEY_BIWEEKLY_START, value).apply()
        }

    /** Prevents paying for the same second-Sunday biweekly settlement twice. */
    var lastBiweeklySettledPeriodStart: String
        get() = store.getString(KEY_LAST_BIWEEKLY_SETTLED, null).orEmpty()
        set(value) {
            if (DATE_KEY.matches(value)) store.edit().putString(KEY_LAST_BIWEEKLY_SETTLED, value).apply()
        }

    /** App-private replacement if present; otherwise the bundled vector placeholder. */
    fun imageFile(slot: ImageSlot): File? =
        File(app.filesDir, slot.filename).takeIf { it.isFile && it.length() > 0L }

    fun hasCustomImage(slot: ImageSlot): Boolean = imageFile(slot) != null

    /** Coil-compatible model: a private [File] or the vector drawable resource id. */
    fun imageModel(slot: ImageSlot): Any = imageFile(slot) ?: slot.fallbackRes

    /**
     * Copies a gallery image into the selected app-private slot and replaces it atomically.
     * This is blocking I/O; call it from Dispatchers.IO with a currently granted picker URI.
     * The URI itself is never retained.
     */
    fun replaceImage(slot: ImageSlot, uri: Uri): Boolean = synchronized(imageLock) {
        val rawCopy = File(app.cacheDir, "nightbook-gallery.input")
        val staged = File(app.filesDir, ".${slot.filename}.pending")
        val destination = File(app.filesDir, slot.filename)
        try {
            val copied = app.contentResolver.openInputStream(uri)?.use { source ->
                rawCopy.outputStream().use { sink ->
                    val buffer = ByteArray(COPY_BUFFER_BYTES)
                    var total = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count == -1) break
                        if (count <= 0) throw IOException("Invalid image stream")
                        total += count
                        if (total > MAX_INPUT_BYTES) throw IOException("Image exceeds size limit")
                        sink.write(buffer, 0, count)
                    }
                }
            }
            if (copied == null) throw IOException("Unable to open gallery image")

            val bitmap = decodeImage(rawCopy, slot.maxEdge)
            try {
                FileOutputStream(staged).use { output ->
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output)) {
                        throw IOException("JPEG encoding failed")
                    }
                    output.fd.sync()
                }
            } finally {
                bitmap.recycle()
            }
            if (staged.length() == 0L) throw IOException("Empty JPEG")

            // Both paths live in filesDir, so rename is atomic: readers see the old or new JPEG.
            Os.rename(staged.absolutePath, destination.absolutePath)
            true
        } catch (_: Exception) {
            false
        } catch (_: OutOfMemoryError) {
            false
        } finally {
            rawCopy.delete()
            staged.delete()
        }
    }

    /** Removes a custom replacement. A slot without a custom file is already reset. */
    fun resetImage(slot: ImageSlot): Boolean = synchronized(imageLock) {
        val file = File(app.filesDir, slot.filename)
        !file.exists() || file.delete()
    }

    /** Counters are kept across listener restarts and reset automatically on a new local day. */
    fun todayCounters(): WatchCounters = synchronized(counterLock) {
        ensureCounterDayLocked()
        readCountersLocked()
    }

    fun recordWatchedNotification(): WatchCounters = synchronized(counterLock) {
        ensureCounterDayLocked()
        val watched = store.getInt(KEY_WATCHED_COUNT, 0) + 1
        store.edit().putInt(KEY_WATCHED_COUNT, watched).apply()
        WatchCounters(watched, store.getInt(KEY_BLOCKED_CODE_COUNT, 0))
    }

    fun recordBlockedVerification(): WatchCounters = synchronized(counterLock) {
        ensureCounterDayLocked()
        val blocked = store.getInt(KEY_BLOCKED_CODE_COUNT, 0) + 1
        store.edit().putInt(KEY_BLOCKED_CODE_COUNT, blocked).apply()
        WatchCounters(store.getInt(KEY_WATCHED_COUNT, 0), blocked)
    }

    private fun ensureCounterDayLocked() {
        val today = LocalDate.now().toString()
        if (store.getString(KEY_COUNTER_DATE, null) != today) {
            store.edit()
                .putString(KEY_COUNTER_DATE, today)
                .putInt(KEY_WATCHED_COUNT, 0)
                .putInt(KEY_BLOCKED_CODE_COUNT, 0)
                .apply()
        }
    }

    private fun readCountersLocked() = WatchCounters(
        watched = store.getInt(KEY_WATCHED_COUNT, 0),
        blockedVerification = store.getInt(KEY_BLOCKED_CODE_COUNT, 0),
    )

    private fun decodeImage(source: File, maxEdge: Int): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(source)) { decoder, info, _ ->
                val width = info.size.width
                val height = info.size.height
                checkDimensions(width, height)
                val longest = maxOf(width, height)
                if (longest > maxEdge) {
                    val targetWidth = maxOf(1, (width.toLong() * maxEdge / longest).toInt())
                    val targetHeight = maxOf(1, (height.toLong() * maxEdge / longest).toInt())
                    decoder.setTargetSize(targetWidth, targetHeight)
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.path, bounds)
        checkDimensions(bounds.outWidth, bounds.outHeight)

        var sample = 1
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        while (longest / sample > maxEdge) sample *= 2

        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(source.path, options)
            ?: throw IOException("Unable to decode image")

        val orientation = try {
            ExifInterface(source.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)
        } catch (_: IOException) {
            1
        }
        val matrix = Matrix().apply {
            when (orientation) {
                2 -> setScale(-1f, 1f)
                3 -> setRotate(180f)
                4 -> { setRotate(180f); postScale(-1f, 1f) }
                5 -> { setRotate(90f); postScale(-1f, 1f) }
                6 -> setRotate(90f)
                7 -> { setRotate(270f); postScale(-1f, 1f) }
                8 -> setRotate(270f)
            }
        }
        if (matrix.isIdentity) return decoded

        return try {
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        } finally {
            decoded.recycle()
        }
    }

    private fun checkDimensions(width: Int, height: Int) {
        if (width !in 1..MAX_IMAGE_DIMENSION || height !in 1..MAX_IMAGE_DIMENSION ||
            width.toLong() * height > MAX_IMAGE_PIXELS
        ) {
            throw IOException("Invalid or oversized image")
        }
    }

    private fun nonBlank(key: String, fallback: String): String =
        store.getString(key, null)?.takeIf(String::isNotBlank) ?: fallback

    private fun readDouble(key: String, fallback: Double): Double =
        store.getString(key, null)?.toDoubleOrNull()?.takeIf(Double::isFinite) ?: fallback

    private fun writeDouble(key: String, value: Double) {
        if (value.isFinite()) store.edit().putString(key, value.toString()).apply()
    }

    private fun ensureModelPoolLocked(): List<AgentModel> {
        val raw = store.getString(KEY_MODEL_POOL, null)
        val parsed = parseModels(raw)
        if (parsed.isNotEmpty()) return parsed

        val legacy = store.getString(KEY_MODEL_NAME, null)?.trim()
        val seeded = DEFAULT_MODELS.toMutableList()
        if (!legacy.isNullOrBlank() && seeded.none { it.id == legacy }) {
            seeded += AgentModel(legacy, legacy)
        }
        val active = store.getString(KEY_ACTIVE_MODEL_ID, null)?.trim()
            ?.takeIf { id -> seeded.any { it.id == id } }
            ?: legacy?.takeIf { id -> seeded.any { it.id == id } }
            ?: seeded.first().id
        store.edit()
            .putString(KEY_MODEL_POOL, encodeModels(seeded))
            .putString(KEY_ACTIVE_MODEL_ID, active)
            .putString(KEY_MODEL_NAME, active)
            .apply()
        return seeded
    }

    private fun parseModels(raw: String?): List<AgentModel> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val id = item.optString("id", "").trim()
                    if (id.isBlank()) continue
                    val name = item.optString("displayName", "").trim().ifBlank { id }
                    if (none { it.id == id }) add(AgentModel(id, name))
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeModels(models: List<AgentModel>): String = JSONArray().apply {
        models.forEach { model ->
            put(
                JSONObject()
                    .put("id", model.id)
                    .put("displayName", model.displayName),
            )
        }
    }.toString()

    private fun defaultSmsPackage(): String? = try {
        Telephony.Sms.getDefaultSmsPackage(app)
    } catch (_: SecurityException) {
        null
    }

    private companion object {
        const val PREFS_NAME = "nightbook"
        val summaryPlanLock = Any()
        const val KEY_API_BASE_URL = "apiBaseUrl"
        const val KEY_API_KEY = "apiKey"
        const val KEY_MODEL_NAME = "modelName"
        const val KEY_MODEL_POOL = "modelPoolJson"
        const val KEY_ACTIVE_MODEL_ID = "activeModelId"
        const val KEY_REVIEW_TIME = "reviewTime"
        const val KEY_AUTO_SUMMARY_MODE = "autoSummaryMode"
        const val KEY_LAST_AUTO_SUMMARY = "lastAutoSummaryMillis"
        const val KEY_LISTENER_CREATED = "listenerServiceCreatedAt"
        const val KEY_LISTENER_CONNECTED = "listenerConnectedAt"
        const val KEY_LISTENER_DISCONNECTED = "listenerDisconnectedAt"
        const val KEY_AI_FILTER_ENABLED = "aiMessageFilterEnabled"
        const val KEY_LAST_FILTER_AT = "lastMessageFilterAt"
        const val KEY_LAST_FILTER_DELETED = "lastMessageFilterDeleted"
        const val KEY_LAST_FILTER_KEPT = "lastMessageFilterKept"
        const val KEY_BILLING_MONTH = "billingMonth"
        const val KEY_MONTH_START_BALANCE = "monthStartBalance"
        const val KEY_LAST_KNOWN_BALANCE = "lastKnownBalance"
        const val KEY_MONTHLY_INPUT_TOKENS = "monthlyInputTokens"
        const val KEY_MONTHLY_OUTPUT_TOKENS = "monthlyOutputTokens"
        const val KEY_MONTHLY_BUDGET_YUAN = "monthlyBudgetYuan"
        const val KEY_BUDGET_80_ALERTED = "monthlyBudget80Alerted"
        const val KEY_BUDGET_100_ALERTED = "monthlyBudget100Alerted"
        const val KEY_CUSTOM_QUOTES = "userCustomQuotes"
        const val KEY_IMPRESSION_PROFILE = "userImpressionProfile"
        const val KEY_BIWEEKLY_START = "currentBiweeklyStartDate"
        const val KEY_LAST_BIWEEKLY_SETTLED = "lastBiweeklySettledPeriodStart"
        const val KEY_WHITELIST = "notificationWhitelist"
        const val KEY_LAST_REVIEW_CUTOFF = "lastReviewCutoffMillis"
        const val KEY_REVIEW_FAILED = "reviewFailed"
        const val KEY_REVIEW_FAILURE_REASON = "reviewFailureReason"
        const val KEY_TOMORROW_OVERRIDE = "tomorrowOverride"
        const val KEY_COUNTER_DATE = "watchCounterDate"
        const val KEY_WATCHED_COUNT = "watchedNotificationCount"
        const val KEY_BLOCKED_CODE_COUNT = "blockedVerificationCount"

        const val DEFAULT_API_BASE_URL = "https://api.deepseek.com"
        const val DEFAULT_MODEL_NAME = "deepseek-chat"
        const val DEFAULT_REVIEW_TIME = "22:30"
        const val DEFAULT_MONTHLY_BUDGET_YUAN = 50.0
        const val DEFAULT_DAILY_AUTO_CALL_LIMIT = 24

        val DEFAULT_MODELS = listOf(
            AgentModel("deepseek-chat", "DeepSeek Chat"),
            AgentModel("deepseek-reasoner", "DeepSeek Reasoner"),
        )
        val MONTH_KEY = Regex("\\d{4}-(?:0[1-9]|1[0-2])")
        val DATE_KEY = Regex("\\d{4}-(?:0[1-9]|1[0-2])-(?:0[1-9]|[12][0-9]|3[01])")

        const val COPY_BUFFER_BYTES = 32 * 1024
        const val MAX_INPUT_BYTES = 48L * 1024L * 1024L
        const val MAX_IMAGE_DIMENSION = 65_535
        const val MAX_IMAGE_PIXELS = 160_000_000L

        val CLOCK = Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]")
        val imageLock = Any()
        val whitelistLock = Any()
        val counterLock = Any()
        val modelPoolLock = Any()

        val DEFAULT_PACKAGES = setOf(
            // Chat, payment and work apps.
            "com.tencent.mm",
            "com.eg.android.AlipayGphone",
            "com.unionpay",
            "com.alibaba.android.rimet",
            "com.ss.android.lark",
            // Common SMS handlers; the current default SMS app is added at first launch too.
            "com.android.mms",
            "com.android.messaging",
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            // Mainstream banks.
            "com.icbc",
            "com.chinamworld.main",
            "com.chinamworld.bocmbci",
            "com.android.bankabc",
            "cmb.pb",
            "com.bankcomm.Bankcomm",
            "com.yitong.mbank.psbc",
        )
    }
}
