package com.radexpand.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DedupTest {
    private fun r(id: String, t: String, text: String, cat: String, at: Long) =
        ShortcutRecord(id = id, trigger = t, replacement = text, category = cat, updatedAt = at)

    @Test fun `farkli cihazda ayri olusturulan ayni kisayol tek kalir`() {
        val pc = listOf(r("a1", "bel", "belirginleşme", "GENEL TERMİNOLOJİ", 10))
        val tablet = listOf(r("b9", "bel", "belirginleşme", "base", 20), r("b8", "ri", "hiperintens", "Örnek: Genel", 20))
        val res = SyncMerge.merge(pc + r("a2", "ri", "hiperintens", "GENEL", 5), tablet)
        val active = res.shortcuts.filter { !it.deleted }
        assertEquals(listOf("a1", "a2"), active.map { it.id }.sorted(), "kategorili olanlar kalir")
        assertEquals(2, res.deduplicated)
        assertTrue(res.changed)
        // Silme kaydi diger cihazdaki kopyadan daha yeni: o cihazda da silinir
        val back = SyncMerge.merge(tablet, res.shortcuts)
        assertEquals(listOf("a1", "a2"), back.shortcuts.filter { !it.deleted }.map { it.id }.sorted())
    }

    @Test fun `ayni tetik farkli metin teklestirilmez`() {
        val res = SyncMerge.merge(listOf(r("a", "kd", "Karaciğer", "X", 1)), listOf(r("b", "kd", "Kalp", "Y", 2)))
        assertEquals(2, res.shortcuts.count { !it.deleted })
        assertEquals(0, res.deduplicated)
    }

    @Test fun `her iki cihaz ayni kopyayi secer`() {
        val a = listOf(r("x1", "iz", "izlendi.", "", 1))
        val b = listOf(r("x2", "iz", "izlendi.", "", 1))
        val ab = SyncMerge.merge(a, b).shortcuts.filter { !it.deleted }.map { it.id }
        val ba = SyncMerge.merge(b, a).shortcuts.filter { !it.deleted }.map { it.id }
        assertEquals(ab, ba)
        assertEquals(listOf("x1"), ab)
    }
}
