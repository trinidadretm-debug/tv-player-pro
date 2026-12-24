package com.dual.iptvplayer.data.preferences

import android.content.Context
import com.dual.iptvplayer.data.model.ChannelEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** What must not appear in the channel lists right now */
data class ChannelFilter(
    val deadUrls: Set<String> = emptySet(),
    val lockedCategories: Set<String> = emptySet()
) {
    val isEmpty get() = deadUrls.isEmpty() && lockedCategories.isEmpty()
    fun isLocked(channel: ChannelEntity) = channel.groupTitle in lockedCategories
    fun allows(channel: ChannelEntity) = !isLocked(channel) && channel.streamUrl !in deadUrls
}

data class ParentalState(
    val hasPin: Boolean = false,
    val isUnlocked: Boolean = false,
    val lockedCategories: Set<String> = emptySet()
)

data class ProgramReminder(
    val channelUrl: String,
    val channelName: String,
    val title: String,
    val startsAt: Long,
    val endsAt: Long
)

/**
 * User data that belongs to channels but must outlive them: a playlist update recreates every channel with
 * a new id, so everything here is keyed by address, category or identity instead.
 */
class LibraryStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("tv_library", Context.MODE_PRIVATE)

    private class Failure(val count: Int, val lastAt: Long)

    private val failures = HashMap<String, Failure>()
    private var wrongPins = 0
    private var pinBlockedUntil = 0L

    private val _hideDead = MutableStateFlow(prefs.getBoolean(KEY_HIDE_DEAD, true))
    val hideDead: StateFlow<Boolean> = _hideDead.asStateFlow()

    private val _parental = MutableStateFlow(
        ParentalState(
            hasPin = prefs.contains(KEY_PIN_HASH),
            lockedCategories = prefs.getStringSet(KEY_LOCKED, emptySet()).orEmpty().toSet()
        )
    )
    val parental: StateFlow<ParentalState> = _parental.asStateFlow()

    private val _deadUrls = MutableStateFlow(loadFailures())
    val deadUrls: StateFlow<Set<String>> = _deadUrls.asStateFlow()

    private val _filter = MutableStateFlow(buildFilter())
    val filter: StateFlow<ChannelFilter> = _filter.asStateFlow()

    private val _favoriteOrder = MutableStateFlow(readStrings(KEY_FAVORITE_ORDER))
    val favoriteOrder: StateFlow<List<String>> = _favoriteOrder.asStateFlow()

    private val _reminders = MutableStateFlow(loadReminders())
    val reminders: StateFlow<List<ProgramReminder>> = _reminders.asStateFlow()

    private fun buildFilter(): ChannelFilter {
        val p = _parental.value
        return ChannelFilter(
            deadUrls = if (_hideDead.value) _deadUrls.value else emptySet(),
            lockedCategories = if (p.hasPin && !p.isUnlocked) p.lockedCategories else emptySet()
        )
    }

    private fun refreshFilter() {
        _filter.value = buildFilter()
    }

    // ── Channels that are down ──

    fun setHideDead(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HIDE_DEAD, enabled).apply()
        _hideDead.value = enabled
        refreshFilter()
    }

    /** The channel failed while the user watched it: hidden from the second time, on separate occasions */
    @Synchronized
    fun recordFailure(url: String, now: Long = System.currentTimeMillis()) {
        val previous = failures[url]
        if (previous != null && now - previous.lastAt < FAILURE_GAP_MS) return
        failures[url] = Failure((previous?.count ?: 0) + 1, now)
        saveFailures()
    }

    @Synchronized
    fun recordSuccess(url: String) {
        if (failures.remove(url) != null) saveFailures()
    }

    /** Result of a full check */
    @Synchronized
    fun recordCheck(dead: Collection<String>, alive: Collection<String>, now: Long = System.currentTimeMillis()) {
        alive.forEach { failures.remove(it) }
        dead.forEach { failures[it] = Failure(FAILURES_TO_HIDE, now) }
        saveFailures()
    }

    @Synchronized
    fun forgetDead() {
        failures.clear()
        saveFailures()
    }

    private fun saveFailures() {
        val json = JSONObject()
        failures.forEach { (url, f) -> json.put(url, "${f.count},${f.lastAt}") }
        prefs.edit().putString(KEY_FAILURES, json.toString()).apply()
        _deadUrls.value = hiddenNow()
        refreshFilter()
    }

    private fun hiddenNow(): Set<String> =
        failures.entries.filter { it.value.count >= FAILURES_TO_HIDE }.mapTo(HashSet()) { it.key }

    /** Channels come back on their own: after a week they get another chance */
    private fun loadFailures(): Set<String> {
        val now = System.currentTimeMillis()
        runCatching {
            val json = JSONObject(prefs.getString(KEY_FAILURES, null) ?: return emptySet())
            json.keys().forEach { url ->
                val (count, at) = json.getString(url).split(",")
                if (now - at.toLong() < DEAD_FOR_MS) failures[url] = Failure(count.toInt(), at.toLong())
            }
        }
        return hiddenNow()
    }

    // ── Parental control ──

    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit().putString(KEY_PIN_SALT, salt.toHex()).putString(KEY_PIN_HASH, hash(pin, salt)).apply()
        wrongPins = 0
        _parental.update { it.copy(hasPin = true, isUnlocked = true) }
        refreshFilter()
    }

    /** True when the PIN is right; the locked categories are then visible until [lock] or leaving the app */
    fun unlock(pin: String, now: Long = System.currentTimeMillis()): Boolean {
        if (now < pinBlockedUntil) return false
        val salt = prefs.getString(KEY_PIN_SALT, null)?.hexToBytes() ?: return false
        val expected = prefs.getString(KEY_PIN_HASH, null) ?: return false
        if (!MessageDigest.isEqual(hash(pin, salt).toByteArray(), expected.toByteArray())) {
            if (++wrongPins >= MAX_WRONG_PINS) {
                wrongPins = 0
                pinBlockedUntil = now + PIN_BLOCK_MS
            }
            return false
        }
        wrongPins = 0
        _parental.update { it.copy(isUnlocked = true) }
        refreshFilter()
        return true
    }

    fun pinBlockedSeconds(now: Long = System.currentTimeMillis()): Long =
        ((pinBlockedUntil - now + 999) / 1000).coerceAtLeast(0)

    fun lock() {
        if (!_parental.value.isUnlocked) return
        _parental.update { it.copy(isUnlocked = false) }
        refreshFilter()
    }

    /** Only from the unlocked state */
    fun removePin() {
        if (!_parental.value.isUnlocked) return
        prefs.edit().remove(KEY_PIN_HASH).remove(KEY_PIN_SALT).remove(KEY_LOCKED).apply()
        _parental.value = ParentalState()
        refreshFilter()
    }

    fun toggleCategoryLock(category: String) {
        if (!_parental.value.isUnlocked) return
        _parental.update {
            val locked = if (category in it.lockedCategories) it.lockedCategories - category else it.lockedCategories + category
            prefs.edit().putStringSet(KEY_LOCKED, locked).apply()
            it.copy(lockedCategories = locked)
        }
        refreshFilter()
    }

    private fun hash(pin: String, salt: ByteArray): String =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, 20_000, 160)).encoded.toHex()

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
    private fun String.hexToBytes() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    // ── Favorites order ──

    fun setFavoriteOrder(keys: List<String>) {
        prefs.edit().putString(KEY_FAVORITE_ORDER, JSONArray(keys).toString()).apply()
        _favoriteOrder.value = keys
    }

    private fun readStrings(key: String): List<String> = runCatching {
        val array = JSONArray(prefs.getString(key, null) ?: return emptyList())
        List(array.length()) { array.getString(it) }
    }.getOrDefault(emptyList())

    // ── Program reminders ──

    /** Adds the reminder, or removes it when it was already set. Returns true if it is now set */
    fun toggleReminder(reminder: ProgramReminder): Boolean {
        val existing = _reminders.value.firstOrNull { it.isSameProgram(reminder) }
        saveReminders(if (existing != null) _reminders.value - existing else (_reminders.value + reminder).sortedBy { it.startsAt })
        return existing == null
    }

    fun removeReminder(reminder: ProgramReminder) = saveReminders(_reminders.value.filterNot { it.isSameProgram(reminder) })

    private fun ProgramReminder.isSameProgram(other: ProgramReminder) =
        channelUrl == other.channelUrl && startsAt == other.startsAt

    private fun saveReminders(list: List<ProgramReminder>) {
        val array = JSONArray()
        list.forEach {
            array.put(
                JSONObject().put("url", it.channelUrl).put("channel", it.channelName).put("title", it.title)
                    .put("start", it.startsAt).put("end", it.endsAt)
            )
        }
        prefs.edit().putString(KEY_REMINDERS, array.toString()).apply()
        _reminders.value = list
    }

    private fun loadReminders(): List<ProgramReminder> = runCatching {
        val array = JSONArray(prefs.getString(KEY_REMINDERS, null) ?: return emptyList())
        val now = System.currentTimeMillis()
        List(array.length()) { array.getJSONObject(it) }
            .map { ProgramReminder(it.getString("url"), it.getString("channel"), it.getString("title"), it.getLong("start"), it.getLong("end")) }
            .filter { it.endsAt > now }
    }.getOrDefault(emptyList())

    // ── Movies and episodes: where each one was left ──

    fun vodPosition(key: String): Long = prefs.getLong(VOD_PREFIX + key, 0L)

    fun setVodPosition(key: String, positionMs: Long) {
        prefs.edit().apply { if (positionMs > 0) putLong(VOD_PREFIX + key, positionMs) else remove(VOD_PREFIX + key) }.apply()
    }

    private companion object {
        const val KEY_HIDE_DEAD = "hide_dead"
        const val KEY_FAILURES = "failures"
        const val KEY_PIN_HASH = "pin_hash"
        const val KEY_PIN_SALT = "pin_salt"
        const val KEY_LOCKED = "locked_categories"
        const val KEY_FAVORITE_ORDER = "favorite_order"
        const val KEY_REMINDERS = "reminders"
        const val VOD_PREFIX = "vod_"
        const val FAILURES_TO_HIDE = 2
        const val FAILURE_GAP_MS = 10 * 60 * 1000L
        const val DEAD_FOR_MS = 7 * 24 * 3600 * 1000L
        const val MAX_WRONG_PINS = 5
        const val PIN_BLOCK_MS = 60 * 1000L
    }
}
