package com.dual.iptvplayer.utils

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** java.time formatters: unlike SimpleDateFormat they can be shared between threads */
object TimeUtils {
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val dateFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.US)

    fun formatTime(epochMillis: Long): String =
        if (epochMillis <= 0L) "--:--" else timeFormat.format(atLocalZone(epochMillis))

    fun formatDateTime(epochMillis: Long): String =
        if (epochMillis <= 0L) "Nunca" else dateFormat.format(atLocalZone(epochMillis))

    /** 1:05:09, or 5:09 under an hour */
    fun formatDuration(millis: Long): String {
        val seconds = millis.coerceAtLeast(0) / 1000
        val tail = "${(seconds / 60 % 60).toString().padStart(if (seconds >= 3600) 2 else 1, '0')}:${(seconds % 60).toString().padStart(2, '0')}"
        return if (seconds >= 3600) "${seconds / 3600}:$tail" else tail
    }

    // Zone read on every call: it may change while the app runs
    private fun atLocalZone(epochMillis: Long) = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
}
