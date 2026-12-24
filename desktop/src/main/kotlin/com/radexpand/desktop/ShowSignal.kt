package com.radexpand.desktop

import com.sun.jna.Native
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinBase
import com.sun.jna.platform.win32.WinNT
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.W32APIOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.awt.Window

/**
 * RadExpand calisirken yeniden acilirsa (Baslat menusu, masaustu simgesi) ikinci kopya calisana "pencereyi goster"
 * der ve kapanir. Adli bir Windows olayi kullanilir: ag baglantisi yok, beklerken islemci kullanmaz.
 */
object ShowSignal {
    private interface K32 : StdCallLibrary {
        fun OpenEvent(access: Int, inherit: Boolean, name: String): WinNT.HANDLE?

        companion object {
            val I: K32 = Native.load("kernel32", K32::class.java, W32APIOptions.DEFAULT_OPTIONS)
        }
    }

    private interface U32 : StdCallLibrary {
        fun AllowSetForegroundWindow(pid: Int): Boolean

        companion object {
            val I: U32 = Native.load("user32", U32::class.java, W32APIOptions.DEFAULT_OPTIONS)
        }
    }

    /** Veri klasorune ozgu ad: test icin baska klasorle calisan kopya karismaz. */
    private val name = "Local\\RadExpand-Show-" + Integer.toHexString(DesktopStore.dir.absolutePath.lowercase().hashCode())

    private val _requests = MutableStateFlow(0)
    val requests: StateFlow<Int> get() = _requests

    fun listen() {
        val h = Kernel32.INSTANCE.CreateEvent(null, false, false, name) ?: return
        Thread({
            while (Kernel32.INSTANCE.WaitForSingleObject(h, WinBase.INFINITE) == WinBase.WAIT_OBJECT_0) _requests.value++
        }, "radexpand-show").apply { isDaemon = true }.start()
    }

    /** Calisan kopyaya haber ver; dinleyen yoksa (eski surum) false. */
    fun send(): Boolean = runCatching {
        val h = K32.I.OpenEvent(0x0002 /* EVENT_MODIFY_STATE */, false, name) ?: return@runCatching false
        // Kullanicinin actigi bu surecin on plana gecme hakkini calisan kopyaya devret.
        U32.I.AllowSetForegroundWindow(-1)
        Kernel32.INSTANCE.SetEvent(h).also { Kernel32.INSTANCE.CloseHandle(h) }
    }.getOrDefault(false)
}

/** Pencereyi diger pencerelerin onune getirir. */
fun bringToFront(w: Window) {
    w.toFront()
    w.requestFocus()
    val hwnd = com.sun.jna.platform.win32.WinDef.HWND(Native.getWindowPointer(w))
    if (User32.INSTANCE.GetForegroundWindow() != hwnd && !User32.INSTANCE.SetForegroundWindow(hwnd)) {
        // Windows odagi vermediyse pencere en azindan ustte gorunsun.
        w.isAlwaysOnTop = true
        w.isAlwaysOnTop = false
    }
}
