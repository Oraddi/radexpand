package com.radexpand.desktop

import com.sun.jna.platform.win32.COM.COMLateBindingObject
import com.sun.jna.platform.win32.COM.IDispatch
import com.sun.jna.platform.win32.Ole32
import com.sun.jna.platform.win32.Variant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BoldAndGameTest {
    @Test
    fun `html parcasi kacislidir ve yalniz istenen kisim kalindir`() {
        assertEquals(
            "<span style=\"white-space:pre-wrap\"><b>A &lt; B<br>C</b><span style=\"font-weight:normal\"> </span></span>",
            BoldText.html("A < B\nC ", 7),
        )
    }

    @Test
    fun `oyunlar taninir, rapor programlari taninmaz`() {
        val known = setOf("d:\\oyunlar\\deneme\\oyun.exe", "c:\\x\\chrome.exe")
        assertTrue(GameDetect.isGamePath("D:\\Oyunlar\\Deneme\\Oyun.exe", known))
        assertTrue(GameDetect.isGamePath("E:\\SteamLibrary\\steamapps\\common\\A\\a.exe", emptySet()))
        assertFalse(GameDetect.isGamePath("C:\\x\\chrome.exe", known))
        assertFalse(GameDetect.isGamePath("C:\\Program Files\\PACS\\viewer.exe", known))
        assertFalse(GameDetect.isGamePath("C:\\Program Files\\Microsoft Office\\Root\\Office16\\WINWORD.EXE", known))
        GameDetect.foregroundIsGame() // yerel cagrilar hata vermemeli
    }

    @Test
    fun `ikinci acilis calisan kopyaya haber verir`() {
        assertFalse(ShowSignal.send())
        ShowSignal.listen()
        assertTrue(ShowSignal.send())
        val until = System.currentTimeMillis() + 3000
        while (ShowSignal.requests.value == 0 && System.currentTimeMillis() < until) Thread.sleep(20)
        assertEquals(1, ShowSignal.requests.value)
    }

    private class Com : COMLateBindingObject {
        constructor(progId: String) : super(progId, false)
        constructor(d: IDispatch) : super(d)

        fun obj(n: String) = Com(getAutomationProperty(n))
        fun call(n: String) { invoke(n) }
        fun call(n: String, a: Int) { invoke(n, Variant.VARIANT(a)) }
        fun call(n: String, a: Int, b: Int) { invoke(n, Variant.VARIANT(a), Variant.VARIANT(b)) }
        fun call(n: String, s: String) { invoke(n, Variant.VARIANT(s)) }
        fun set(n: String, v: Int) = setProperty(n, v)
        fun int(n: String): Int = getIntProperty(n)
        fun str(n: String): String = getStringProperty(n)
        fun itemAt(i: Int): IDispatch = invoke("Item", Variant.VARIANT(i)).value as IDispatch
    }

    /** Gercek Word ister (gizli acilir): RADEXPAND_WORD_TEST=1. Baska Word aciksa calistirma. */
    @Test
    fun `gercek Word'de yalniz yazilan parca kalin olur`() {
        if (System.getenv("RADEXPAND_WORD_TEST") != "1") return
        Ole32.INSTANCE.CoInitializeEx(null, Ole32.COINIT_MULTITHREADED)
        val app = Com("Word.Application")
        try {
            app.obj("Documents").call("Add")
            val doc = app.obj("ActiveDocument")
            val sel = app.obj("Selection")
            val font = sel.obj("Font")
            font.set("Size", 13)
            sel.call("TypeText", "Once SONUÇ: ")
            assertEquals("tamam", BoldText.applyInWord("SONUÇ: ", 6, 0))
            sel.call("TypeText", "sonra ")
            // Tab ile genisletme: sonda bosluk yok; devami duz olmali
            sel.call("TypeText", "KARAR")
            assertEquals("tamam", BoldText.applyInWord("KARAR", 5, 0))
            sel.call("TypeText", "lar\r")
            // Sablon: imlec metnin icinde
            sel.call("TypeText", "Boyut  mm")
            sel.call("MoveLeft", 1, 3)
            assertEquals("tamam", BoldText.applyInWord("Boyut  mm", 9, 3))
            // Cok satirli
            sel.call("EndKey", 6)
            sel.call("TypeText", "\rA satiri\rB satiri")
            assertEquals("tamam", BoldText.applyInWord("A satiri\nB satiri", 17, 0))
            // Belgede olmayan metin: hicbir sey degismez
            assertTrue("eşleşmedi" in BoldText.applyInWord("baska metin", 11, 0))

            val all = doc.obj("Content")
            val chars = all.obj("Characters")
            val sb = StringBuilder()
            val names = HashSet<String>()
            for (i in 1..chars.int("Count")) {
                val r = Com(chars.itemAt(i))
                sb.append(if (r.int("Bold") != 0) "#" else ".")
                names += r.obj("Font").str("Name")
            }
            val t = all.str("Text")
            val expect = ".....######" + "......." + "#####" + "....".take(3)
            println("WORD: " + t.replace('\r', '|') + "\n      " + sb + "  " + names)
            assertEquals(expect, sb.substring(0, expect.length))
            assertEquals("#########", t.indexOf("Boyut").let { sb.substring(it, it + 9) })
            assertEquals("########", t.indexOf("A satiri").let { sb.substring(it, it + 8) })
            assertEquals("########", t.indexOf("B satiri").let { sb.substring(it, it + 8) })
            assertEquals(1, names.size, "yazi tipi degismemeli")
        } finally {
            app.obj("ActiveDocument").set("Saved", 1)
            app.call("Quit")
        }
    }
}
