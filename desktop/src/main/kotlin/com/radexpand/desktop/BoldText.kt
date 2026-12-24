package com.radexpand.desktop

import com.sun.jna.Pointer
import com.sun.jna.platform.win32.COM.COMLateBindingObject
import com.sun.jna.platform.win32.COM.Dispatch
import com.sun.jna.platform.win32.COM.IDispatch
import com.sun.jna.platform.win32.COM.Unknown
import com.sun.jna.platform.win32.Guid
import com.sun.jna.platform.win32.Ole32
import com.sun.jna.platform.win32.OleAuto
import com.sun.jna.platform.win32.Variant
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.ptr.PointerByReference
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Kalin yazma. Ctrl+B gonderilmez: Turkce Word'de kalin Ctrl+K'dir, bazi programlarda Ctrl+B baska is yapar ve
 * zaten kalin yazilan yerde kalini kapatir.
 *  - Word: metin normal yazilir, sonra Word'un kendi arayuzuyle (COM) yalnizca o parca kalin yapilir.
 *  - Tarayicilar: HTML pano yapistirma (duz metin alanlari duz metni alir).
 *  - Diger programlar: duz metin.
 */
object BoldText {
    const val WORD = "winword.exe"

    val htmlPrograms = setOf(
        "chrome.exe", "msedge.exe", "firefox.exe", "brave.exe", "opera.exe", "vivaldi.exe", "olk.exe",
    )

    fun html(text: String, bold: Int): String {
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>")
        val n = bold.coerceIn(0, text.length)
        val rest = if (n < text.length) "<span style=\"font-weight:normal\">${esc(text.substring(n))}</span>" else ""
        return "<span style=\"white-space:pre-wrap\"><b>${esc(text.substring(0, n))}</b>$rest</span>"
    }

    // Word yanit vermezse klavye kuyrugu beklemesin diye COM cagrilari ayri is parcaciginda ve sureli.
    private val com = Executors.newSingleThreadExecutor { r ->
        Thread({
            Ole32.INSTANCE.CoInitializeEx(Pointer.NULL, Ole32.COINIT_MULTITHREADED)
            r.run()
        }, "radexpand-word").apply { isDaemon = true }
    }

    @Volatile
    private var busy = false

    /** Imlecin [back] karakter sagindan geriye dogru yazilmis [text]'in ilk [bold] karakterini kalin yap. Sonucu (tani icin) dondurur. */
    fun applyInWord(text: String, bold: Int, back: Int): String {
        if (busy) return "Word meşgul, düz bırakıldı"
        busy = true
        val f = com.submit<String> {
            try {
                boldInWord(text, bold, back)
            } catch (t: Throwable) {
                "yapılamadı (${t.javaClass.simpleName})"
            } finally {
                busy = false
            }
        }
        return try {
            f.get(1500, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            "Word yanıt vermedi"
        }
    }

    private class Obj(d: IDispatch) : COMLateBindingObject(d), AutoCloseable {
        fun obj(name: String) = Obj(getAutomationProperty(name))
        fun int(name: String): Int = getIntProperty(name)
        fun str(name: String): String = getStringProperty(name) ?: ""
        fun set(name: String, v: Int) = setProperty(name, v)
        fun call(name: String, a: Int, b: Int) {
            invoke(name, Variant.VARIANT(a), Variant.VARIANT(b))
        }

        override fun close() {
            iDispatch.Release()
        }
    }

    private fun activeWord(): Obj? {
        val clsid = Guid.CLSID.ByReference()
        if (Ole32.INSTANCE.CLSIDFromProgID("Word.Application", clsid).toInt() != 0) return null
        val p = PointerByReference()
        // Yalnizca ACIK olan Word; yeni bir Word baslatilmaz.
        if (OleAuto.INSTANCE.GetActiveObject(clsid, null, p).toInt() != 0) return null
        val unk = Unknown(p.value)
        try {
            val d = PointerByReference()
            if (unk.QueryInterface(Guid.REFIID(IDispatch.IID_IDISPATCH), d).toInt() != 0) return null
            return Obj(Dispatch(d.value))
        } finally {
            unk.Release()
        }
    }

    private fun boldInWord(text: String, bold: Int, back: Int): String {
        val app = activeWord() ?: return "açık Word bulunamadı"
        val want = text.replace("\r", "").replace('\n', '\r')
        app.use {
            app.obj("Selection").use { sel ->
                // Gonderilen tuslar Word'e sonradan ulasabilir: metin belgede gorunene kadar kisa sure bekle.
                val until = System.nanoTime() + 1_000_000_000L
                while (true) {
                    sel.obj("Range").use { r ->
                        if (r.int("Start") == r.int("End")) {
                            r.call("MoveEnd", 1, back)
                            r.call("MoveStart", 1, back - want.length)
                            // Word cumle basini kendisi buyutebilir; harf buyuklugu disinda ayni olmali.
                            if (r.str("Text").equals(want, ignoreCase = true)) {
                                sel.obj("Font").use { font ->
                                    val before = font.int("Bold")
                                    if (bold < want.length) r.call("MoveEnd", 1, bold - want.length)
                                    r.set("Bold", 1)
                                    // Sonradan yazilanlar kalin devam etmesin (sablon alaninin icindeyse etsin).
                                    if (back == 0) font.set("Bold", before)
                                }
                                return "tamam"
                            }
                        }
                    }
                    if (System.nanoTime() > until) return "metin eşleşmedi, düz bırakıldı"
                    Thread.sleep(25)
                }
                @Suppress("UNREACHABLE_CODE")
                ""
            }
        }
        @Suppress("UNREACHABLE_CODE")
        return ""
    }
}
