package com.dual.iptvplayer.playlist

import com.dual.iptvplayer.data.model.ChannelEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.StringReader

class M3UParserTest {

    private var guideUrl: String? = null

    private fun parse(text: String): List<ChannelEntity> = runBlocking {
        val channels = ArrayList<ChannelEntity>()
        M3UParser().parseStreaming(
            reader = StringReader(text),
            playlistId = 1,
            onHeaderParsed = { guideUrl = it.epgUrl },
            onBatchParsed = { channels.addAll(it) }
        )
        channels
    }

    @Test
    fun `a BOM does not hide the guide of the header`() {
        parse("\uFEFF#EXTM3U url-tvg=\"http://g/epg.xml\"\n#EXTINF:-1,Uno\nhttp://t/1")
        assertEquals("http://g/epg.xml", guideUrl)
    }

    @Test
    fun `commas in the name and in quoted attributes are kept`() {
        val channels = parse(
            """
            #EXTINF:-1 tvg-id="a" group-title="Cine, Series",Noticias, Deportes y Más
            http://t/1
            #EXTINF:-1,Uno, Dos
            http://t/2
            """.trimIndent()
        )
        assertEquals("Noticias, Deportes y Más", channels[0].name)
        assertEquals("Cine, Series", channels[0].groupTitle)
        assertEquals("Uno, Dos", channels[1].name)
    }

    @Test
    fun `headers are read from attributes, VLC options and Kodi suffixes`() {
        val channels = parse(
            """
            #EXTINF:-1 http-referrer="http://a/" http-user-agent="UA-1",Uno
            http://t/1
            #EXTINF:-1,Dos
            #EXTVLCOPT:http-referrer=http://b/
            #EXTVLCOPT:http-user-agent=UA-2
            http://t/2
            #EXTINF:-1,Tres
            http://t/3.m3u8|User-Agent=UA%203&Referer=http%3A%2F%2Fc%2F
            #EXTINF:-1,Cuatro
            http://t/4
            """.trimIndent()
        )
        assertEquals(listOf("UA-1", "UA-2", "UA 3", null), channels.map { it.userAgent })
        assertEquals(listOf("http://a/", "http://b/", "http://c/", null), channels.map { it.httpReferrer })
        assertEquals("http://t/3.m3u8", channels[2].streamUrl)
    }

    @Test
    fun `EXTGRP gives the category when there is no group-title`() {
        val channels = parse("#EXTINF:-1,Uno\n#EXTGRP:Cine\nhttp://t/1\n#EXTINF:-1 group-title=\"TV\",Dos\n#EXTGRP:Cine\nhttp://t/2")
        assertEquals(listOf("Cine", "TV"), channels.map { it.groupTitle })
        assertNull(channels[0].userAgent)
    }
}
