@file:OptIn(ExperimentalSerializationApi::class)

package com.radexpand.core

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import java.util.Locale
import java.util.TreeMap

/**
 * Ogrenilmis kelime: [w] kucuk harf, [n] kac kez yazildi, [t] son yazilma/eklenme zamani (ms),
 * [x] silinme zamani (ms; 0 = hic silinmedi). [x] >= [t] ise kelime silinmistir: listede gorunmez, hicbir kaynaktan
 * onerilmez ve senkronda baska cihazdan geri gelmez. Yazilinca yeniden ogrenilmez; ancak elle eklenirse ([t] > [x]) geri gelir.
 */
@Serializable
data class LearnedWord(
    val w: String,
    val n: Int = 1,
    val t: Long = 0,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val x: Long = 0,
) {
    val deleted: Boolean get() = x > 0 && x >= t
}

private val TR: Locale = Locale.forLanguageTag("tr")

internal fun lowerTr(s: String) = s.lowercase(TR)

/** Elle eklenen kelimenin baslangic sayisi (oneride hemen ve one cikarak gorunsun). */
const val MANUAL_WORD_COUNT = 5

/** Iki kaydin birlesimi: en yeni yazma ve en yeni silme; silmeden onceki sayim gecersizdir. */
internal fun mergeWord(a: LearnedWord, b: LearnedWord): LearnedWord {
    val t = maxOf(a.t, b.t)
    val x = maxOf(a.x, b.x)
    val n = listOf(a, b).filter { it.t > x }.maxOfOrNull { it.n } ?: 0
    return LearnedWord(a.w, n, t, x)
}

/**
 * Kullanicinin yazdigi kelimeleri ogrenir (yalnizca cihazda ve kullanicinin kendi senkron dosyasinda durur).
 * Sadece harflerden olusan 4-30 harfli kelimeler; parola alanlarinda ve kapali uygulamalarda motor cagirmaz.
 * Silinen kelimeler silme isaretiyle tutulur (senkronda geri gelmesin).
 */
class WordLearner(private val maxWords: Int = 20_000) {
    private val map = TreeMap<String, LearnedWord>()

    /** Son "ogrenilenleri sil" zamani; bundan eski kayitlar senkronda geri gelmez. */
    @Volatile
    var clearedAt: Long = 0
        private set

    /** Kaydedilmemis degisiklik var mi. */
    @Volatile
    var dirty = false
        private set

    /** Gorunen (silinmemis) kelime sayisi. */
    val size: Int @Synchronized get() = map.values.count { !it.deleted }

    /** Kayitli (ya da senkrondan gelen) listeyi birlestir. */
    @Synchronized
    fun mergeFrom(words: List<LearnedWord>, cleared: Long) {
        if (cleared > clearedAt) {
            clearedAt = cleared
            map.values.removeIf { !it.deleted && it.t < cleared }
        }
        for (r in words) {
            if (!r.deleted && r.t < clearedAt) continue
            val k = lowerTr(r.w)
            val l = map[k]
            map[k] = if (l == null) r.copy(w = k) else mergeWord(l, r.copy(w = k))
        }
    }

    @Synchronized
    fun learn(word: String, now: Long) {
        if (word.length !in 4..30 || !word.all { it.isLetter() }) return
        val k = lowerTr(word)
        val l = map[k]
        // Kullanicinin sildigi kelime yazilinca yeniden ogrenilmez (elle eklenene kadar onerilmez)
        if (l != null && l.deleted) return
        map[k] = LearnedWord(k, (l?.n ?: 0) + 1, now, l?.x ?: 0)
        dirty = true
        trim()
    }

    private fun trim() {
        if (map.size <= maxWords) return
        // Once en eski silme isaretleri, sonra en az kullanilan ve en eski kelimeler
        map.values.sortedWith(compareBy<LearnedWord>({ !it.deleted }, { it.n }, { maxOf(it.t, it.x) }))
            .take(map.size - maxWords).forEach { map.remove(it.w) }
    }

    @Synchronized
    fun clear(now: Long) {
        // Silme isaretleri kalir: kullanicinin engelledigi kelimeler yine onerilmez
        map.values.removeIf { !it.deleted }
        clearedAt = now
        dirty = true
    }

    /** Silinmemis ve [prefix] ile baslayan kelimeler (kucuk harf). */
    @Synchronized
    fun withPrefix(prefix: String, limit: Int = 50): List<LearnedWord> {
        val out = ArrayList<LearnedWord>()
        for ((k, v) in map.tailMap(prefix, true)) {
            if (!k.startsWith(prefix)) break
            if (v.deleted) continue
            out += v
            if (out.size >= limit) break
        }
        return out
    }

    /** Kullanicinin sildigi kelime mi (hicbir kaynaktan onerilmez). */
    @Synchronized
    fun isBlocked(w: String): Boolean = map[w]?.deleted == true

    /** Kaydetmek icin anlik liste (silme isaretleri dahil); [dirty] temizlenir. */
    @Synchronized
    fun snapshot(): List<LearnedWord> {
        dirty = false
        return map.values.toList()
    }
}

/** Kelime listesi uzerinde kullanici islemleri (ayarlar ekrani ve portal ayni kurallari kullanir). */
object WordOps {
    /** Gorunen kelimeler (silinmemis), cok kullanilan once. */
    fun visible(words: List<LearnedWord>): List<LearnedWord> =
        words.filter { !it.deleted }.sortedWith(compareByDescending<LearnedWord> { it.n }.thenBy { it.w })

    /** Secilen kelimeleri sil (silme isareti; diger cihazlarda da silinir, onerilmez). */
    fun delete(words: List<LearnedWord>, keys: Set<String>, now: Long): List<LearnedWord> {
        val k = keys.map { lowerTr(it) }.toSet()
        val have = words.map { it.w }.toSet()
        // Listede olmayan (ör. genel listeden gelen) kelime de engellenebilir
        val extra = k.filter { it !in have }.map { LearnedWord(it, 0, 0, now) }
        return words.map { if (it.w in k && !it.deleted) it.copy(x = maxOf(now, it.t)) else it } + extra
    }

    /** Elle kelime ekle (ya da silinmisi geri getir). Gecersizse null. */
    fun add(words: List<LearnedWord>, word: String, now: Long): List<LearnedWord>? {
        val k = lowerTr(word.trim())
        if (k.length !in 2..30 || !k.all { it.isLetter() }) return null
        val old = words.firstOrNull { it.w == k }
        val n = maxOf(MANUAL_WORD_COUNT, if (old != null && !old.deleted) old.n else 0)
        val rec = LearnedWord(k, n, maxOf(now, (old?.x ?: 0) + 1), old?.x ?: 0)
        return words.filter { it.w != k } + rec
    }

    /** Kelimeyi duzelt: eskisi silinir, yenisi eski sayimiyla eklenir. */
    fun rename(words: List<LearnedWord>, from: String, to: String, now: Long): List<LearnedWord>? {
        val f = lowerTr(from)
        val k = lowerTr(to.trim())
        if (k == f) return words
        val n = words.firstOrNull { it.w == f && !it.deleted }?.n ?: MANUAL_WORD_COUNT
        val added = add(delete(words, setOf(f), now), to, now + 1) ?: return null
        return added.map { if (it.w == k) it.copy(n = maxOf(it.n, n)) else it }
    }
}

/** Uygulama icindeki hazir kelime listeleri (core/src/main/resources/dict). */
object WordLists {
    private fun load(name: String): List<String> = runCatching {
        WordLists::class.java.getResourceAsStream("/dict/$name")?.bufferedReader(Charsets.UTF_8)?.useLines { lines ->
            lines.map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.map { lowerTr(it) }.toList()
        }
    }.getOrNull() ?: emptyList()

    /** Turkce genel liste, siklik sirasinda (FrequencyWords, CC BY-SA 4.0). */
    val turkishGeneral: List<String> by lazy { load("tr_general.txt") }
    val turkishMedical: List<String> by lazy { load("tr_medical.txt") }
    val englishMedical: List<String> by lazy { load("en_medical.txt") }
}

/** Siralanmis bir kelime listesinde onekle arama (ikili arama). */
internal class PrefixList(words: List<String>) {
    /** Kelime -> siklik sirasi (0 = en sik). */
    private val rank = HashMap<String, Int>(words.size * 2)
    private val sorted: Array<String>

    init {
        words.forEachIndexed { i, w -> rank.putIfAbsent(w, i) }
        sorted = rank.keys.toTypedArray().also { it.sort() }
    }

    val size get() = sorted.size

    fun rankOf(w: String) = rank[w] ?: Int.MAX_VALUE

    fun withPrefix(prefix: String, limit: Int = 400): List<String> {
        var i = sorted.binarySearch(prefix).let { if (it < 0) -it - 1 else it }
        val out = ArrayList<String>()
        while (i < sorted.size && sorted[i].startsWith(prefix) && out.size < limit) out += sorted[i++]
        return out
    }
}

/**
 * Kelime onerisi ("mut" -> "mutfak"). Kaynaklar ve agirliklari:
 * ogrenilen kelimeler (en az 2 kez yazilmis) > tip/radyoloji terimleri > kisayol metinlerindeki kelimeler >
 * Turkce genel liste (siklik sirasina gore).
 */
class Suggester(
    general: List<String>,
    medical: List<String>,
    shortcutWords: Collection<String>,
    private val learner: WordLearner?,
) {
    private val general = PrefixList(general)
    private val medical = PrefixList(medical)
    private val fromShortcuts = PrefixList(shortcutWords.map { lowerTr(it) }.filter { it.length >= 4 && it.all(Char::isLetter) })

    /**
     * [typed]: imlecten onceki yarim kelime (ornegin "Mut"). Donus: buyuk/kucuk harfi [typed]'a uydurulmus
     * en fazla [max] oneri; her biri en az 2 harf ekler.
     */
    fun suggest(typed: String, max: Int = 3): List<String> {
        val p = lowerTr(typed)
        if (p.isEmpty()) return emptyList()
        val score = HashMap<String, Double>()
        fun add(w: String, s: Double) {
            if (w.length < p.length + 2) return
            if ((score[w] ?: -1.0) < s) score[w] = s
        }
        learner?.withPrefix(p)?.forEach { lw -> if (lw.n >= 2) add(lw.w, 10_000.0 + minOf(lw.n, 500) * 10.0) }
        medical.withPrefix(p).forEach { add(it, 5_000.0) }
        fromShortcuts.withPrefix(p).forEach { add(it, 4_000.0) }
        if (general.size > 0) general.withPrefix(p).forEach { w -> add(w, 3_000.0 * (1.0 - general.rankOf(w).toDouble() / general.size)) }
        // Tek kez yazilmis ogrenilen kelime: yalnizca baska kaynak da biliyorsa (yazim hatasi onerilmesin)
        learner?.withPrefix(p)?.forEach { lw -> if (lw.n == 1 && score.containsKey(lw.w)) score[lw.w] = score[lw.w]!! + 1_000.0 }
        // Kullanicinin sildigi kelimeler hicbir kaynaktan onerilmez
        if (learner != null) score.keys.removeAll { learner.isBlocked(it) }
        val style = TurkishCase.styleOf(typed)
        return score.entries.sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key.length })
            .take(max)
            .map { TurkishCase.apply(it.key, style) }
    }

    companion object {
        /** Kisayol metinlerindeki kelimeler (oneri kaynagi). */
        fun wordsOf(texts: Collection<String>): Set<String> =
            texts.flatMap { t -> t.split(Regex("[^\\p{L}]+")) }.filter { it.length >= 4 }.map { lowerTr(it) }.toSet()
    }
}

/** Ogrenilen kelimelerin cihazlar arasi birlestirilmesi. */
object WordMerge {
    data class Result(val words: List<LearnedWord>, val clearedAt: Long, val changed: Boolean)

    fun merge(local: List<LearnedWord>, localCleared: Long, remote: List<LearnedWord>, remoteCleared: Long): Result {
        val l = WordLearner(Int.MAX_VALUE)
        l.mergeFrom(local, localCleared)
        val before = l.snapshot().toSet()
        l.mergeFrom(remote, remoteCleared)
        val after = l.snapshot()
        return Result(after, maxOf(localCleared, remoteCleared), after.toSet() != before || remoteCleared > localCleared)
    }
}
