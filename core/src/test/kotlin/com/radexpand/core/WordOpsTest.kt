package com.radexpand.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WordOpsTest {
    private fun w(word: String, n: Int, t: Long, x: Long = 0) = LearnedWord(word, n, t, x)

    @Test fun `silinen kelime baska cihazdan geri gelmez`() {
        val a = listOf(w("mutlaka", 5, 100), w("karaciğer", 3, 100))
        val b = a // diger cihaz ayni listeye sahip
        val aDel = WordOps.delete(a, setOf("mutlaka"), 200)
        val m = WordMerge.merge(b, 0, aDel, 0)
        assertTrue(m.changed)
        assertTrue(m.words.first { it.w == "mutlaka" }.deleted)
        assertEquals(listOf("karaciğer"), WordOps.visible(m.words).map { it.w })
        // Ters yön de ayni sonucu verir
        assertTrue(WordMerge.merge(aDel, 0, b, 0).words.first { it.w == "mutlaka" }.deleted)
    }

    @Test fun `silinen kelime yazilinca yeniden ogrenilmez, elle eklenince geri gelir`() {
        val l = WordLearner()
        l.mergeFrom(WordOps.delete(listOf(w("mutlaka", 5, 100)), setOf("mutlaka"), 200), 0)
        l.learn("mutlaka", 300)
        assertTrue(l.withPrefix("mut").isEmpty())
        assertTrue(l.isBlocked("mutlaka"))
        val back = assertNotNull(WordOps.add(l.snapshot(), "Mutlaka", 400))
        val r = back.single { it.w == "mutlaka" }
        assertFalse(r.deleted)
        assertEquals(MANUAL_WORD_COUNT, r.n)
        // eklenme silmeden yeni: baska cihazdaki eski silme kaydi onu yeniden silmez
        val m = WordMerge.merge(back, 0, listOf(w("mutlaka", 5, 100, 200)), 0)
        assertFalse(m.words.single { it.w == "mutlaka" }.deleted)
    }

    @Test fun `silinen kelime hicbir kaynaktan onerilmez`() {
        val l = WordLearner()
        val sug = Suggester(listOf("mutfak", "mutlu"), emptyList(), emptyList(), l)
        assertTrue("mutfak" in sug.suggest("mut"))
        l.mergeFrom(WordOps.delete(emptyList(), setOf("mutfak"), 50), 0)
        assertFalse("mutfak" in sug.suggest("mut"))
        assertTrue("mutlu" in sug.suggest("mut"))
    }

    @Test fun `elle ekleme, duzeltme ve gecersiz kelime`() {
        assertNull(WordOps.add(emptyList(), "iki kelime", 1))
        assertNull(WordOps.add(emptyList(), "x", 1))
        val a = assertNotNull(WordOps.add(emptyList(), "Parankim", 10))
        assertEquals(listOf("parankim"), WordOps.visible(a).map { it.w })
        val r = assertNotNull(WordOps.rename(listOf(w("parenkim", 9, 5)), "parenkim", "parankim", 20))
        assertEquals(listOf("parankim"), WordOps.visible(r).map { it.w })
        assertEquals(9, r.single { it.w == "parankim" }.n)
        assertTrue(r.single { it.w == "parenkim" }.deleted)
    }

    @Test fun `silme isareti dosyaya yazilir, silinmemiste yazilmaz`() {
        val json = DataCodec.encode(RadExpandData(words = listOf(w("bir", 2, 5), w("iki", 1, 5, 9))))
        assertFalse(Regex("\"w\":\\s*\"bir\"[^}]*\"x\"").containsMatchIn(json))
        assertTrue(Regex("\"w\":\\s*\"iki\"[^}]*\"x\"").containsMatchIn(json))
        val back = DataCodec.decode(json)
        assertTrue(back.words.single { it.w == "iki" }.deleted)
    }
}
