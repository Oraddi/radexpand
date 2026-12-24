package com.radexpand.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BoldTest {
    private fun engine(s: Shortcut) = ExpansionEngine(ShortcutIndex(listOf(s))).also {
        it.onStartInput(FieldInfo("test", false, false, true), 0, 0)
    }

    private fun type(e: ExpansionEngine, ed: FakeEditor, s: String) {
        for (c in s) {
            val key = if (c == ' ') KeyInput.Trigger(TriggerKey.SPACE) else KeyInput.Typed(c)
            if (!e.onKey(key, ed)) ed.insert(c.toString())
        }
    }

    @Test
    fun `kalin kisayolda yalniz metin kalindir, eklenen bosluk degil`() {
        val ed = FakeEditor()
        type(engine(Shortcut("snc", "SONUÇ:", bold = true)), ed, "snc ")
        assertEquals("SONUÇ: ", ed.text.toString())
        assertEquals("SONUÇ:", ed.lastBold)
    }

    @Test
    fun `duz kisayolda kalin istenmez`() {
        val ed = FakeEditor()
        type(engine(Shortcut("snc", "SONUÇ:")), ed, "snc ")
        assertEquals("", ed.lastBold)
    }

    @Test
    fun `sablon isaretleri kalin uzunluguna girmez`() {
        val ed = FakeEditor()
        type(engine(Shortcut("krc", "Boyut \$|\$ mm", bold = true)), ed, "krc ")
        assertEquals("Boyut  mm", ed.lastBold)
        assertEquals("Boyut ".length, ed.cursor)
    }

    private val rec = ShortcutRecord(id = "a", trigger = "snc", replacement = "SONUÇ:", updatedAt = 100, bold = true)

    @Test
    fun `eski dosya okunur, kalin alani kaydedilir`() {
        val d = DataCodec.decode("""{"format":"radexpand","shortcuts":[{"id":"a","trigger":"x","replacement":"y"}]}""")
        assertFalse(d.shortcuts[0].bold)
        assertTrue(DataCodec.decode(DataCodec.encode(RadExpandData(shortcuts = listOf(rec)))).shortcuts[0].bold)
    }

    @Test
    fun `eski surumun dusurdugu kalin isareti geri gelir, bilerek kapatma korunur`() {
        val dropped = rec.copy(bold = false)
        assertTrue(SyncMerge.merge(listOf(dropped), listOf(rec)).let { it.changed && it.shortcuts[0].bold })
        assertTrue(SyncMerge.merge(listOf(rec), listOf(dropped)).let { it.fromLocal == 1 && it.shortcuts[0].bold })
        val off = rec.copy(bold = false, updatedAt = 200)
        assertFalse(SyncMerge.merge(listOf(rec), listOf(off)).shortcuts[0].bold)
        assertFalse(SyncMerge.merge(listOf(off), listOf(rec)).shortcuts[0].bold)
    }
}
