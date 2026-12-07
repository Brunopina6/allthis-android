package com.allthis.core.iptv

import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelQueryTest {
    private fun ch(id: String, name: String, group: String?, at: Long, status: CheckStatus? = null, latency: Long? = null, fav: Boolean = false) =
        IptvChannel(id, IptvEntry(name, "https://tv.example/$id.m3u8?token=secreto", group = group), fav, at,
            if (status == null) emptyList() else listOf(CheckResult(status, latencyMs = latency)))

    private val list = listOf(
        ch("a", "Ñandú TV", "Infantil", 1, CheckStatus.ACCESSIBLE, 300),
        ch("b", "Atlántico", "Noticias", 2, CheckStatus.HTTP_ERROR, 50, fav = true),
        ch("c", "Cine clásico", null, 3),
        ch("d", "Boletín", "noticias", 4, CheckStatus.VALID_FORMAT, 120, fav = true),
    )

    @Test fun ordenaPorCadaCriterio() {
        fun ids(s: ChannelSort) = ChannelQuery.apply(list, ChannelFilter(), s).map { it.id }
        assertEquals(listOf("b", "d", "c", "a"), ids(ChannelSort.NAME))
        assertEquals(listOf("a", "b", "d", "c"), ids(ChannelSort.CATEGORY))
        assertEquals(listOf("d", "c", "b", "a"), ids(ChannelSort.IMPORTED))
        assertEquals(listOf("d", "a", "b", "c"), ids(ChannelSort.STATUS))
        assertEquals("solo cuenta la latencia de los que responden", listOf("d", "a", "b", "c"), ids(ChannelSort.LATENCY))
    }

    @Test fun filtrosYBuscador() {
        fun ids(f: ChannelFilter) = ChannelQuery.apply(list, f, ChannelSort.NAME).map { it.id }
        assertEquals(listOf("b"), ids(ChannelFilter(text = "atlantico")))
        assertEquals(listOf("a"), ids(ChannelFilter(text = "NANDU")))
        assertEquals("la URL no se busca (puede llevar secretos)", emptyList<String>(), ids(ChannelFilter(text = "secreto")))
        assertEquals(listOf("b", "d"), ids(ChannelFilter(group = "NOTICIAS")))
        assertEquals(listOf("c"), ids(ChannelFilter(group = IptvNormalize.NO_GROUP)))
        assertEquals(listOf("b", "d"), ids(ChannelFilter(onlyFavorites = true)))
        assertEquals(listOf("c"), ids(ChannelFilter(onlyUnchecked = true)))
        assertEquals(listOf("d"), ids(ChannelFilter(status = CheckStatus.VALID_FORMAT)))
        assertEquals(listOf("Infantil" to 1, "Noticias" to 2, IptvNormalize.NO_GROUP to 1), ChannelQuery.groups(list))
        assertEquals(1, ChannelQuery.summary(list)[CheckStatus.HTTP_ERROR])
    }

    @Test fun historialLimitado() {
        var c = list[2]
        repeat(15) { c = c.withResult(CheckResult(CheckStatus.TIMEOUT, checkedAt = it.toLong())) }
        assertEquals(IptvChannel.HISTORY, c.history.size)
        assertEquals(14L, c.last!!.checkedAt)
    }
}
