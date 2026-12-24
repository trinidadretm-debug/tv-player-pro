package com.dual.iptvplayer.epg

import android.util.Xml
import com.dual.iptvplayer.data.model.EpgProgramEntity
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.*
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

class XMLTVParser {

    companion object {
        private val DATE_FORMATS = listOf(
            "yyyyMMddHHmmss Z",
            "yyyyMMddHHmmssZ",
            "yyyyMMddHHmmss",
            "yyyyMMddHHmm Z",
            "yyyyMMddHHmmZ",
            "yyyyMMddHHmm",
            "yyyy-MM-dd HH:mm:ss Z",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm:ssZ",
            "yyyy-MM-dd'T'HH:mm:ss"
        )
    }

    suspend fun parse(
        inputStream: InputStream,
        isGzip: Boolean,
        onBatchParsed: suspend (List<EpgProgramEntity>) -> Unit
    ): Int {
        val buffered = if (inputStream.markSupported()) inputStream else BufferedInputStream(inputStream)
        buffered.mark(16)
        val magic = ByteArray(4)
        val count = buffered.read(magic)
        buffered.reset()

        val isMagicGzip = count >= 2 && magic[0] == 0x1f.toByte() && magic[1] == 0x8b.toByte()
        val isZip = count >= 2 && magic[0] == 'P'.code.toByte() && magic[1] == 'K'.code.toByte()

        val stream: InputStream = when {
            isMagicGzip -> GZIPInputStream(buffered)
            isZip -> {
                val zip = ZipInputStream(buffered)
                var entry = zip.nextEntry
                while (entry != null && (entry.isDirectory || !entry.name.endsWith(".xml", ignoreCase = true))) {
                    entry = zip.nextEntry
                }
                zip
            }
            else -> buffered
        }

        val parser = Xml.newPullParser()
        parser.setInput(stream, "UTF-8")

        var totalPrograms = 0
        val batch = ArrayList<EpgProgramEntity>(500)

        var eventType = parser.eventType
        var currentTag: String? = null

        var channelId: String? = null
        var startTimeMillis: Long = 0L
        var stopTimeMillis: Long = 0L
        var title: String? = null
        var description: String? = null
        var category: String? = null

        val now = System.currentTimeMillis()
        // The screens show the next 10 hours and the longest refresh interval is 48: a whole week was
        // over a million programs and a 300 MB database, too much for a TV stick
        val keepFrom = now - (3 * 60 * 60 * 1000L)
        val keepUntil = now + (60 * 60 * 60 * 1000L)

        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name
                    // Channel ↔ playlist matching is resolved at query time by EpgChannelMapper
                    if (currentTag.equals("programme", ignoreCase = true)) {
                        channelId = parser.getAttributeValue(null, "channel")?.trim()
                        val startStr = parser.getAttributeValue(null, "start")
                        val stopStr = parser.getAttributeValue(null, "stop")
                        startTimeMillis = parseXmlTvDate(startStr)
                        stopTimeMillis = parseXmlTvDate(stopStr)
                        title = null
                        description = null
                        category = null
                    }
                }

                XmlPullParser.TEXT -> {
                    val text = parser.text?.trim()
                    if (!text.isNullOrEmpty()) {
                        when (currentTag?.lowercase(Locale.ROOT)) {
                            "title" -> if (title == null) title = text
                            "desc" -> if (description == null) description = text
                            "category" -> if (category == null) category = text
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    val endTag = parser.name
                    if (endTag.equals("programme", ignoreCase = true)) {
                        if (!channelId.isNullOrBlank() && !title.isNullOrBlank()) {
                            val validTime = (startTimeMillis > 0L || stopTimeMillis > 0L) &&
                                            (stopTimeMillis == 0L || stopTimeMillis >= keepFrom) &&
                                            (startTimeMillis == 0L || startTimeMillis <= keepUntil)

                            if (validTime) {
                                val effectiveEnd = if (stopTimeMillis > 0L) stopTimeMillis else (startTimeMillis + 3600_000L)
                                val effectiveStart = if (startTimeMillis > 0L) startTimeMillis else (stopTimeMillis - 3600_000L)

                                val entity = EpgProgramEntity(
                                    channelTvgId = channelId!!,
                                    title = title!!,
                                    description = description,
                                    startEpochMillis = effectiveStart,
                                    endEpochMillis = effectiveEnd,
                                    category = category
                                )
                                batch.add(entity)
                                totalPrograms++

                                if (batch.size >= 1000) {
                                    onBatchParsed(ArrayList(batch))
                                    batch.clear()
                                }
                            }
                        }
                        channelId = null
                        title = null
                        description = null
                        category = null
                    }
                    currentTag = null
                }
            }
            eventType = parser.next()
        }

        if (batch.isNotEmpty()) {
            onBatchParsed(batch)
        }

        return totalPrograms
    }

    private val utcZone = TimeZone.getTimeZone("UTC")
    private val reusableCalendar = ThreadLocal.withInitial { Calendar.getInstance(utcZone) }

    private fun parseXmlTvDate(dateStr: String?): Long {
        if (dateStr.isNullOrBlank()) return 0L
        val clean = dateStr.trim()
        val len = clean.length

        // 99.9% of XMLTV dates start with yyyyMMddHHmm (len >= 12, all digits); "yyyy-MM-dd..." goes to the fallback
        if (len >= 12 && (0 until 12).all { clean[it].isDigit() }) {
            try {
                val year = (clean[0] - '0') * 1000 + (clean[1] - '0') * 100 + (clean[2] - '0') * 10 + (clean[3] - '0')
                val month = (clean[4] - '0') * 10 + (clean[5] - '0')
                val day = (clean[6] - '0') * 10 + (clean[7] - '0')
                val hour = (clean[8] - '0') * 10 + (clean[9] - '0')
                val min = (clean[10] - '0') * 10 + (clean[11] - '0')
                val sec = if (len >= 14 && clean[12].isDigit() && clean[13].isDigit()) {
                    (clean[12] - '0') * 10 + (clean[13] - '0')
                } else {
                    0
                }

                val cal = reusableCalendar.get()!!
                cal.clear()
                cal.set(Calendar.YEAR, year)
                cal.set(Calendar.MONTH, month - 1)
                cal.set(Calendar.DAY_OF_MONTH, day)
                cal.set(Calendar.HOUR_OF_DAY, hour)
                cal.set(Calendar.MINUTE, min)
                cal.set(Calendar.SECOND, sec)
                var epoch = cal.timeInMillis

                // Handle timezone offset (e.g. " +0000", " -0400", " +00:00")
                var signIdx = -1
                for (i in 12 until len) {
                    val c = clean[i]
                    if (c == '+' || c == '-') {
                        signIdx = i
                        break
                    }
                }

                if (signIdx != -1) {
                    val isPlus = clean[signIdx] == '+'
                    // Convert local time to UTC: +0200 means local is ahead of UTC, so subtract 2h to get UTC
                    val sign = if (isPlus) -1L else 1L
                    var tzHour = 0
                    var tzMin = 0
                    var idx = signIdx + 1
                    // Read hour digits
                    if (idx + 1 < len && clean[idx].isDigit() && clean[idx + 1].isDigit()) {
                        tzHour = (clean[idx] - '0') * 10 + (clean[idx + 1] - '0')
                        idx += 2
                    }
                    if (idx < len && clean[idx] == ':') idx++
                    if (idx + 1 < len && clean[idx].isDigit() && clean[idx + 1].isDigit()) {
                        tzMin = (clean[idx] - '0') * 10 + (clean[idx + 1] - '0')
                    }
                    val offsetMs = (tzHour * 3600_000L + tzMin * 60_000L) * sign
                    epoch += offsetMs
                }
                return epoch
            } catch (_: Exception) {
                // Fallthrough to general parser
            }
        }

        // Fallback for uncommon custom date patterns
        var formatted = clean
        if (formatted.contains(":") && (formatted.endsWith("+") || formatted.contains("+") || formatted.contains("-"))) {
            formatted = formatted.replace(Regex("([+-]\\d{2}):(\\d{2})$"), "$1$2")
        }

        for (pattern in DATE_FORMATS) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                val parsed = sdf.parse(formatted)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {}
        }
        return 0L
    }
}

