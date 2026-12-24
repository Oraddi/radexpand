package com.radexpand.desktop

import com.radexpand.desktop.win.WinProcess
import com.sun.jna.Native
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinReg
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary

/**
 * On plandaki program oyun mu? Yalnizca tam ekran olmak YETMEZ: PACS/RIS, uzak masaustu ve tarayici da tam ekran
 * calisir ve orada RadExpand'in susmasi istenmez. Bakilanlar:
 *  1. Windows'un kendi oyun listesi (Oyun Cubugu'nun tanidigi programlar),
 *  2. bilinen oyun kitapligi klasorleri,
 *  3. ozel (exclusive) Direct3D tam ekran.
 */
object GameDetect {
    private interface Shell32X : StdCallLibrary {
        fun SHQueryUserNotificationState(state: IntByReference): Int

        companion object {
            val I: Shell32X = Native.load("shell32", Shell32X::class.java)
        }
    }

    private const val D3D_FULL_SCREEN = 3
    private const val STORE = "System\\GameConfigStore\\Children"

    private val libraries = listOf(
        "\\steamapps\\common\\", "\\epic games\\", "\\epicgameslibrary\\", "\\riot games\\", "\\xboxgames\\",
        "\\gog galaxy\\games\\", "\\gog games\\", "\\ea games\\", "\\origin games\\", "\\rockstar games\\",
        "\\ubisoft game launcher\\games\\",
    )

    /** Windows yanlislikla oyun saysa bile asla oyun sayilmayanlar. */
    private val never = BoldText.htmlPrograms + setOf(
        "winword.exe", "outlook.exe", "excel.exe", "powerpnt.exe", "notepad.exe", "explorer.exe", "mstsc.exe", "javaw.exe",
    )

    /** Tek basina yola bakan kural (testlerde de kullanilir). [known]: Windows'un listesi, kucuk harf. */
    fun isGamePath(path: String, known: Set<String>): Boolean {
        val p = path.lowercase()
        if (p.substringAfterLast('\\') in never) return false
        return p in known || libraries.any { it in p }
    }

    fun foregroundIsGame(): Boolean {
        val hwnd = User32.INSTANCE.GetForegroundWindow() ?: return false
        val pid = WinProcess.pidOf(hwnd)
        if (pid == WinProcess.ownPid()) return false
        val path = WinProcess.exePath(pid) ?: return false
        if (isGamePath(path, windowsGames())) return true
        if (path.lowercase().substringAfterLast('\\') in never) return false
        val st = IntByReference()
        return Shell32X.I.SHQueryUserNotificationState(st) == 0 && st.value == D3D_FULL_SCREEN
    }

    private var cached: Set<String> = emptySet()
    private var cachedAt = 0L

    @Synchronized
    private fun windowsGames(): Set<String> {
        val now = System.currentTimeMillis()
        if (now - cachedAt < 60_000) return cached
        cachedAt = now
        cached = runCatching {
            Advapi32Util.registryGetKeys(WinReg.HKEY_CURRENT_USER, STORE).mapNotNull { k ->
                runCatching { Advapi32Util.registryGetStringValue(WinReg.HKEY_CURRENT_USER, "$STORE\\$k", "MatchedExeFullPath").lowercase() }.getOrNull()
            }.toSet()
        }.getOrDefault(emptySet())
        return cached
    }
}
