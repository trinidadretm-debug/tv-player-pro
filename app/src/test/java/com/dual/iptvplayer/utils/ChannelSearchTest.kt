package com.dual.iptvplayer.utils

import com.dual.iptvplayer.data.model.ChannelEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelSearchTest {

    private var nextId = 1L

    private fun channel(name: String, group: String = "General", number: Int = 0) = ChannelEntity(
        id = nextId++,
        playlistId = 1,
        streamUrl = "http://example.test/$name",
        name = name,
        groupTitle = group,
        channelNumber = number
    )

    private val channels = listOf(
        channel("Pluto TV Cine Acción", "Pluto TV Latino", 1021),
        channel("Telemicro", "República Dominicana", 5),
        channel("Canal Pequeño", "España", 40),
        channel("ESPN 2 HD", "Estados Unidos", 300),
        channel("Acción Total", "México", 77),
        channel("Noticias SIN", "República Dominicana", 18)
    )

    private fun names(query: String) = ChannelSearch.search(channels, query).map { it.name }

    @Test
    fun `normalize strips accents case and symbols`() {
        assertEquals("pluto tv cine accion", ChannelSearch.normalize("Pluto TV: Cine ACCIÓN!"))
        assertEquals("canal pequeno", ChannelSearch.normalize("Canal Pequeño"))
    }

    @Test
    fun `query without accents finds accented names`() {
        assertEquals(listOf("Acción Total", "Pluto TV Cine Acción"), names("accion"))
        assertEquals(listOf("Canal Pequeño"), names("PEQUENO"))
    }

    @Test
    fun `accented query finds the same channels`() {
        assertEquals(names("accion"), names("Acción"))
    }

    @Test
    fun `name prefix ranks before word match and substring`() {
        // "Acción Total" starts with the query, "Pluto TV Cine Acción" only has it as a later word
        assertEquals("Acción Total", names("acci").first())
    }

    @Test
    fun `every word must match name or category`() {
        assertEquals(listOf("Pluto TV Cine Acción"), names("cine latino"))
        assertTrue(names("cine dominicana").isEmpty())
    }

    @Test
    fun `category matches are included after name matches`() {
        assertEquals(listOf("Telemicro", "Noticias SIN"), names("dominicana"))
    }

    @Test
    fun `exact channel number ranks first`() {
        assertEquals("Telemicro", names("5").first())
        assertEquals("ESPN 2 HD", names("300").first())
    }

    @Test
    fun `blank query returns nothing`() {
        assertTrue(names("   ").isEmpty())
    }

    @Test
    fun `matches is accent insensitive`() {
        assertTrue(ChannelSearch.matches(channels[2], "pequeno"))
        assertFalse(ChannelSearch.matches(channels[2], "telemicro"))
    }

    @Test
    fun `bundled playlist search is fast and finds real channels`() {
        val playlist = java.io.File("src/main/assets/iptv_Global.m3u")
        val parsed = ArrayList<ChannelEntity>()
        kotlinx.coroutines.runBlocking {
            com.dual.iptvplayer.playlist.M3UParser().parseStreaming(playlist.reader(), playlistId = 1) { parsed.addAll(it) }
        }
        val all = parsed.mapIndexed { i, ch -> ch.copy(id = i + 1L) }

        val start = System.nanoTime()
        val accion = ChannelSearch.search(all, "cine accion") // first call also builds the index
        val telemicro = ChannelSearch.search(all, "telemicro")
        val elapsedMs = (System.nanoTime() - start) / 1_000_000

        println("bundled: ${all.size} channels, 'cine accion' → ${accion.take(3).map { it.name }}, ${elapsedMs}ms")
        assertTrue(accion.any { it.name == "Pluto TV Cine Acción" })
        assertEquals("Telemicro", telemicro.first().name)
        assertTrue("search too slow: ${elapsedMs}ms", elapsedMs < 1_000)
    }

    @Test
    fun `index is rebuilt when the channel list changes`() {
        assertEquals(1, ChannelSearch.search(channels, "telemicro").size)
        val updated = channels + channel("Telemicro Internacional", "República Dominicana", 6)
        assertEquals(2, ChannelSearch.search(updated, "telemicro").size)
    }
}
