package com.dual.iptvplayer.playlist

import com.dual.iptvplayer.data.model.ChannelEntity
import java.io.BufferedReader
import java.io.Reader
import java.net.URLDecoder
import java.util.regex.Pattern

data class ParsedM3UHeader(
    val epgUrl: String? = null,
    val allDetectedEpgUrls: List<String> = emptyList()
)

class M3UParser {

    companion object {
        // Regex patterns for extracting EXTINF attributes
        private val TVG_ID_PATTERN = Pattern.compile("tvg-id=\"([^\"]*)\"", Pattern.CASE_INSENSITIVE)
        private val TVG_NAME_PATTERN = Pattern.compile("tvg-name=\"([^\"]*)\"", Pattern.CASE_INSENSITIVE)
        private val TVG_LOGO_PATTERN = Pattern.compile("tvg-logo=\"([^\"]*)\"", Pattern.CASE_INSENSITIVE)
        private val GROUP_TITLE_PATTERN = Pattern.compile("group-title=\"([^\"]*)\"", Pattern.CASE_INSENSITIVE)
        private val TVG_CHNO_PATTERN = Pattern.compile("tvg-chno=\"([^\"]*)\"", Pattern.CASE_INSENSITIVE)
        private val TVG_URL_PATTERN = Pattern.compile(
            "(?:tvg-url|url-tvg|x-tvg-url|epg-url)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s,>]+))",
            Pattern.CASE_INSENSITIVE
        )
        private val GROUP_TAG = "#EXTGRP:"
        private val USER_AGENT_ATTR_PATTERN = Pattern.compile("(?:http-)?user-agent=\"([^\"]*)\"", Pattern.CASE_INSENSITIVE)
        private val REFERRER_ATTR_PATTERN = Pattern.compile("(?:http-)?referr?er=\"([^\"]*)\"", Pattern.CASE_INSENSITIVE)
        private val USER_AGENT_PATTERN = Pattern.compile("http-user-agent=(.*)", Pattern.CASE_INSENSITIVE)
        private val REFERRER_PATTERN = Pattern.compile("http-referrer=(.*)", Pattern.CASE_INSENSITIVE)
    }

    suspend fun parseStreaming(
        reader: Reader,
        playlistId: Long,
        onHeaderParsed: (ParsedM3UHeader) -> Unit = {},
        onEpgUrlsDetected: (Set<String>) -> Unit = {},
        onBatchParsed: suspend (List<ChannelEntity>) -> Unit
    ): Int {
        val bufferedReader = if (reader is BufferedReader) reader else BufferedReader(reader)
        var totalChannels = 0
        val batch = ArrayList<ChannelEntity>(500)
        val allDetectedEpgUrls = LinkedHashSet<String>()

        var currentTvgId: String? = null
        var currentTvgName: String? = null
        var currentTvgLogo: String? = null
        var currentGroupTitle: String? = null
        var currentChNo = 0
        var currentChannelName: String? = null
        var currentUserAgent: String? = null
        var currentReferrer: String? = null
        var currentTvgUrl: String? = null
        var orderIndex = 0

        var rawLine: String? = bufferedReader.readLine()
        while (rawLine != null) {
            // A UTF-8 BOM would hide the #EXTM3U header (and with it the guide URLs)
            val line = rawLine.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) {
                rawLine = bufferedReader.readLine()
                continue
            }

            if (line.startsWith("#EXTM3U", ignoreCase = true)) {
                val headerEpg = extractEpgUrl(line)
                if (!headerEpg.isNullOrBlank()) {
                    headerEpg.split(",").forEach { u ->
                        val trimmed = u.trim()
                        if (trimmed.isNotEmpty()) allDetectedEpgUrls.add(trimmed)
                    }
                }
                onHeaderParsed(
                    ParsedM3UHeader(
                        epgUrl = headerEpg,
                        allDetectedEpgUrls = allDetectedEpgUrls.toList()
                    )
                )
                rawLine = bufferedReader.readLine()
                continue
            }

            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                // Extract attributes
                currentTvgId = extractAttribute(TVG_ID_PATTERN, line)
                currentTvgName = extractAttribute(TVG_NAME_PATTERN, line)
                currentTvgLogo = extractAttribute(TVG_LOGO_PATTERN, line)
                currentGroupTitle = extractAttribute(GROUP_TITLE_PATTERN, line)?.trim()
                if (currentGroupTitle.isNullOrBlank()) {
                    currentGroupTitle = "General"
                }

                val chNoStr = extractAttribute(TVG_CHNO_PATTERN, line)
                currentChNo = chNoStr?.toIntOrNull() ?: (orderIndex + 1)

                // Extract channel-specific guide URL (tvg-url, url-tvg, epg-url)
                currentTvgUrl = extractEpgUrl(line)
                if (!currentTvgUrl.isNullOrBlank()) {
                    currentTvgUrl.split(",").forEach { u ->
                        val trimmed = u.trim()
                        if (trimmed.isNotEmpty()) allDetectedEpgUrls.add(trimmed)
                    }
                }

                extractAttribute(USER_AGENT_ATTR_PATTERN, line)?.takeIf { it.isNotBlank() }?.let { currentUserAgent = it.trim() }
                extractAttribute(REFERRER_ATTR_PATTERN, line)?.takeIf { it.isNotBlank() }?.let { currentReferrer = it.trim() }

                currentChannelName = extractDisplayName(line)
                    ?: currentTvgName?.takeIf { it.isNotBlank() }
                    ?: "Canal ${orderIndex + 1}"
                rawLine = bufferedReader.readLine()
                continue
            }

            if (line.startsWith(GROUP_TAG, ignoreCase = true)) {
                // Category on its own line; group-title wins when both are present
                val group = line.substring(GROUP_TAG.length).trim()
                if (group.isNotEmpty() && (currentGroupTitle == null || currentGroupTitle == "General")) {
                    currentGroupTitle = group
                }
                rawLine = bufferedReader.readLine()
                continue
            }

            if (line.startsWith("#EXTVLCOPT:", ignoreCase = true)) {
                val vlcOpt = line.substring("#EXTVLCOPT:".length).trim()
                val uaMatcher = USER_AGENT_PATTERN.matcher(vlcOpt)
                if (uaMatcher.find()) {
                    currentUserAgent = uaMatcher.group(1)?.trim()?.trim('"')?.takeIf { it.isNotEmpty() }
                }
                val refMatcher = REFERRER_PATTERN.matcher(vlcOpt)
                if (refMatcher.find()) {
                    currentReferrer = refMatcher.group(1)?.trim()?.trim('"')?.takeIf { it.isNotEmpty() }
                }
                rawLine = bufferedReader.readLine()
                continue
            }

            if (line.startsWith("#")) {
                // Ignore other comments/directives
                rawLine = bufferedReader.readLine()
                continue
            }

            // Line is a stream URL
            if (line.startsWith("http://", ignoreCase = true) ||
                line.startsWith("https://", ignoreCase = true) ||
                line.startsWith("rtmp://", ignoreCase = true) ||
                line.startsWith("rtsp://", ignoreCase = true)
            ) {
                // Kodi style "url|User-Agent=...&Referer=...": the options are not part of the address
                val streamUrl = line.substringBefore('|').trim()
                parsePipeOptions(line.substringAfter('|', "")).forEach { (key, value) ->
                    when (key.lowercase()) {
                        "user-agent" -> currentUserAgent = value
                        "referer", "referrer" -> currentReferrer = value
                    }
                }
                val name = currentChannelName ?: currentTvgName ?: "Canal ${orderIndex + 1}"

                val channel = ChannelEntity(
                    playlistId = playlistId,
                    streamUrl = streamUrl,
                    name = name,
                    logoUrl = currentTvgLogo,
                    groupTitle = currentGroupTitle ?: "General",
                    tvgId = currentTvgId,
                    tvgName = currentTvgName,
                    channelNumber = currentChNo,
                    userAgent = currentUserAgent,
                    httpReferrer = currentReferrer,
                    epgUrl = currentTvgUrl,
                    orderIndex = orderIndex++
                )

                batch.add(channel)
                totalChannels++

                if (batch.size >= 500) {
                    onBatchParsed(ArrayList(batch))
                    batch.clear()
                }

                // Reset per-channel temp attributes
                currentTvgId = null
                currentTvgName = null
                currentTvgLogo = null
                currentGroupTitle = null
                currentChannelName = null
                currentUserAgent = null
                currentReferrer = null
                currentTvgUrl = null
            }
            rawLine = bufferedReader.readLine()
        }

        if (batch.isNotEmpty()) {
            onBatchParsed(batch)
        }

        if (allDetectedEpgUrls.isNotEmpty()) {
            onEpgUrlsDetected(allDetectedEpgUrls)
        }

        return totalChannels
    }

    /** Text after the comma that closes the attributes; commas inside quotes or in the name itself don't count */
    private fun extractDisplayName(line: String): String? {
        var insideQuotes = false
        var commaIndex = -1
        for (i in line.indices) {
            when (line[i]) {
                '"' -> insideQuotes = !insideQuotes
                ',' -> if (!insideQuotes) {
                    commaIndex = i
                }
            }
            if (commaIndex != -1) break
        }
        if (commaIndex == -1) commaIndex = line.lastIndexOf(',') // unbalanced quotes
        if (commaIndex == -1) return null
        return line.substring(commaIndex + 1).trim().takeIf { it.isNotEmpty() }
    }

    private fun parsePipeOptions(options: String): List<Pair<String, String>> =
        options.split('&').mapNotNull { option ->
            val key = option.substringBefore('=', "").trim()
            val value = option.substringAfter('=', "").trim()
            if (key.isEmpty() || value.isEmpty()) return@mapNotNull null
            key to runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
        }

    private fun extractAttribute(pattern: Pattern, text: String): String? {
        val matcher = pattern.matcher(text)
        return if (matcher.find()) matcher.group(1) else null
    }

    private fun extractEpgUrl(text: String): String? {
        val matcher = TVG_URL_PATTERN.matcher(text)
        if (matcher.find()) {
            val url = matcher.group(1) ?: matcher.group(2) ?: matcher.group(3)
            return url?.trim()?.takeIf { it.isNotEmpty() }
        }
        return null
    }
}
