package com.dual.iptvplayer.playlist

import com.dual.iptvplayer.data.database.dao.ChannelKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChannelRelinkerTest {

    private val relinker = ChannelRelinker(
        listOf(
            ChannelKey(1, "http://a/same", "Same.do", "Canal Uno"),
            ChannelKey(2, "http://a/same", "Same.do", "Canal Dos"),
            ChannelKey(3, "http://b/new-url", "Telemicro.do", "Telemicro HD"),
            ChannelKey(4, "http://c/new-url", null, "Cine Acción"),
            ChannelKey(5, "http://d/new-url", "Rebrand.do", "Nombre Nuevo")
        )
    )

    @Test
    fun `same url picks the entry with the same name`() {
        assertEquals(2L, relinker.findId("http://a/same", "Same.do", "Canal Dos"))
    }

    @Test
    fun `changed url falls back to tvg id and name`() {
        assertEquals(3L, relinker.findId("http://old/1", "Telemicro.do", "Telemicro HD"))
    }

    @Test
    fun `changed url falls back to name ignoring accents`() {
        assertEquals(4L, relinker.findId("http://old/2", null, "CINE ACCION"))
    }

    @Test
    fun `changed url and name falls back to tvg id`() {
        assertEquals(5L, relinker.findId("http://old/3", "Rebrand.do", "Nombre Viejo"))
    }

    @Test
    fun `channel removed from the list is not linked`() {
        assertNull(relinker.findId("http://old/4", "Gone.do", "Canal Eliminado"))
    }
}
