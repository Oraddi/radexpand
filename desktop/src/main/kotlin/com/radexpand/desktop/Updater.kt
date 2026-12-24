package com.radexpand.desktop

import com.radexpand.core.tx
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Windows guncelleme (E3). Ayri bir hizmet YOK: calisan uygulama acilistan 1 dk sonra ve gunde bir kez
 * GitHub'a tek bir kucuk istek atar. "Otomatik kur" aciksa yeni surumu indirir, dogrular (SHA-256) ve
 * bilgisayar [IDLE_MS] boyunca bosken sessizce kurup yeniden acar; kapaliysa yalnizca haber verir.
 * Gonderilen tek bilgi standart bir web istegidir (yazilan metin, kisayol vb. ASLA gonderilmez).
 */
object Updater {
    const val REPO = "Oraddi/radexpand"
    private const val API = "https://api.github.com/repos/$REPO/releases/latest"

    data class State(
        val checking: Boolean = false,
        val latest: String? = null,
        val notes: String = "",
        val installerUrl: String? = null,
        /** GitHub'in verdigi SHA-256 (kucuk harf onaltilik); yoksa otomatik kurulmaz. */
        val sha256: String? = null,
        val pageUrl: String = "https://github.com/$REPO/releases/latest",
        val message: String? = null,
        val downloading: Boolean = false,
        val progress: Float = 0f,
    ) {
        val updateAvailable: Boolean get() = latest != null && isNewer(latest, currentVersion)
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> get() = _state
    private val exec = Executors.newSingleThreadScheduledExecutor { Thread(it, "radexpand-update").apply { isDaemon = true } }
    private val http by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build() }

    /** Paketlenmis uygulamada jpackage verir; gelistirme sirasinda sabit. */
    val currentVersion: String get() = System.getProperty("jpackage.app-version") ?: System.getProperty("radexpand.version") ?: "0.0.0"

    /** Pencere gizli/kucultulmus ve yarim kalmis duzenleme yok mu (Main ayarlar). */
    @Volatile var uiFree: () -> Boolean = { false }
    /** Soru sormadan duzgun cikis (Main ayarlar). */
    @Volatile var quietExit: () -> Unit = {}

    private const val IDLE_MS = 10 * 60_000L
    private const val MAX_TRIES = 3
    private const val RETRY_MS = 20 * 60 * 60_000L

    /** Indirilip dogrulanmis, bos an bekleyen kurulum dosyasi. */
    private var ready: File? = null

    fun start() {
        val p = DesktopStore.prefs.value
        if (p.autoUpdateVersion != null && !isNewer(p.autoUpdateVersion, currentVersion)) {
            if (p.autoUpdateVersion == currentVersion)
                _state.value = _state.value.copy(message = tx("$currentVersion sürümüne otomatik güncellendi.", "Updated automatically to $currentVersion."))
            DesktopStore.updatePrefs { it.copy(autoUpdateVersion = null, autoUpdateTries = 0, autoUpdateAt = 0) }
        }
        exec.scheduleWithFixedDelay({
            runCatching {
                if (DesktopStore.data.value.settings.checkUpdates) {
                    check(quiet = true)
                    prepareAuto()
                }
            }
        }, 1, 24 * 60, TimeUnit.MINUTES)
        exec.scheduleWithFixedDelay({ runCatching { installIfIdle() } }, 2, 1, TimeUnit.MINUTES)
    }

    private fun autoWanted(): Boolean = DesktopStore.data.value.settings.let { it.checkUpdates && it.autoUpdate } &&
        isInstalledCopy(Autostart.exePath, System.getenv("LOCALAPPDATA"))

    /** Yalnizca MSI ile kurulan kopya kendini guncelleyebilir; ZIP'ten calisan kopyada MSI baska yere kurulurdu. */
    internal fun isInstalledCopy(exe: String?, localAppData: String?): Boolean =
        exe != null && !localAppData.isNullOrBlank() &&
            File(exe).absolutePath.equals(File(localAppData, "RadExpand\\RadExpand.exe").absolutePath, ignoreCase = true)

    /** Basarisiz olan surum en fazla [MAX_TRIES] kez ve arada [RETRY_MS] birakilarak denenir. */
    internal fun mayTry(p: DesktopPrefs, version: String, now: Long): Boolean =
        p.autoUpdateVersion != version || (p.autoUpdateTries < MAX_TRIES && now - p.autoUpdateAt >= RETRY_MS)

    private fun prepareAuto() {
        val s = _state.value
        val v = s.latest ?: return
        if (!s.updateAvailable || !autoWanted() || s.sha256 == null || s.installerUrl == null) return
        if (!mayTry(DesktopStore.prefs.value, v, System.currentTimeMillis())) return
        try {
            ready = download()
            _state.value = _state.value.copy(
                downloading = false,
                message = tx("$v indirildi. Bilgisayar 10 dakika boş kalınca (pencere kapalıyken) kendiliğinden kurulacak.", "$v is downloaded. It installs by itself once the computer has been idle for 10 minutes (with this window closed)."),
            )
        } catch (_: Exception) {
            _state.value = _state.value.copy(downloading = false, message = null) // yarin yeniden denenir
        }
    }

    private fun installIfIdle() {
        val file = ready ?: return
        val v = _state.value.latest ?: return
        if (!autoWanted() || Host.gameMode || !uiFree() || com.radexpand.desktop.win.idleMillis() < IDLE_MS) return
        ready = null
        // Dosya saatlerdir gecici klasorde bekliyor olabilir: kurmadan hemen once yeniden dogrula.
        if (!file.isFile || sha256(file) != _state.value.sha256) return
        DesktopStore.updatePrefs {
            it.copy(autoUpdateVersion = v, autoUpdateTries = if (it.autoUpdateVersion == v) it.autoUpdateTries + 1 else 1, autoUpdateAt = System.currentTimeMillis())
        }
        if (launchInstaller(file, silent = true)) quietExit()
    }

    internal fun sha256(f: File): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = i.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun checkNow() = exec.execute { check(quiet = false) }

    private fun check(quiet: Boolean) {
        _state.value = _state.value.copy(checking = true, message = null)
        try {
            val req = HttpRequest.newBuilder(URI(API)).header("Accept", "application/vnd.github+json")
                .header("User-Agent", "RadExpand-Updater").timeout(Duration.ofSeconds(15)).GET().build()
            val res = http.send(req, HttpResponse.BodyHandlers.ofString())
            if (res.statusCode() == 404) {
                _state.value = _state.value.copy(checking = false, message = tx("Henüz yayınlanmış bir sürüm yok.", "No release published yet."))
                return
            }
            if (res.statusCode() != 200) error("HTTP ${res.statusCode()}")
            val o = Json.parseToJsonElement(res.body()).jsonObject
            val tag = o["tag_name"]?.jsonPrimitive?.content?.removePrefix("v") ?: error("tag yok")
            if (!Regex("\\d+(\\.\\d+)*").matches(tag)) error("tag: $tag")
            val notes = o["body"]?.jsonPrimitive?.content.orEmpty()
            val page = o["html_url"]?.jsonPrimitive?.content ?: _state.value.pageUrl
            val asset = o["assets"]?.jsonArray?.map { it.jsonObject }
                ?.firstOrNull { it["name"]?.jsonPrimitive?.content?.endsWith(".msi", ignoreCase = true) == true }
            val msi = asset?.get("browser_download_url")?.jsonPrimitive?.content
                ?.takeIf { it.startsWith("https://github.com/$REPO/releases/download/") }
            val sha = asset?.get("digest")?.jsonPrimitive?.content?.lowercase()?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
            val newer = isNewer(tag, currentVersion)
            _state.value = _state.value.copy(
                checking = false, latest = tag, notes = notes, installerUrl = msi, sha256 = sha, pageUrl = page,
                message = if (newer) tx("Yeni sürüm var: $tag", "New version available: $tag") else tx("RadExpand güncel ($currentVersion).", "RadExpand is up to date ($currentVersion)."),
            )
        } catch (e: Exception) {
            _state.value = _state.value.copy(
                checking = false,
                message = if (quiet) null else tx("Kontrol edilemedi (internet bağlantısı?): ", "Could not check (internet connection?): ") + (e.message ?: e.javaClass.simpleName),
            )
        }
    }

    /** Kurulum dosyasini indir ve (GitHub saglama verdiyse) SHA-256 ile dogrula. */
    private fun download(): File {
        val st = _state.value
        val url = st.installerUrl ?: error("adres yok")
        _state.value = st.copy(downloading = true, progress = 0f, message = tx("İndiriliyor…", "Downloading…"))
        val file = File(System.getProperty("java.io.tmpdir"), "RadExpand-${st.latest}.msi")
        val req = HttpRequest.newBuilder(URI(url)).header("User-Agent", "RadExpand-Updater").GET().build()
        val res = http.send(req, HttpResponse.BodyHandlers.ofInputStream())
        if (res.statusCode() != 200) error("HTTP ${res.statusCode()}")
        val total = res.headers().firstValueAsLong("Content-Length").orElse(-1L)
        res.body().use { input ->
            file.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    if (total > 0) _state.value = _state.value.copy(progress = done.toFloat() / total)
                }
            }
        }
        if (st.sha256 != null && sha256(file) != st.sha256) {
            file.delete()
            error(tx("indirilen dosya doğrulanamadı", "the downloaded file could not be verified"))
        }
        return file
    }

    /** "İndir ve kur" dugmesi: indir, kurulumu baslat ve uygulamayi kapat; kurulum bitince yeni surum acilir. */
    fun downloadAndInstall(onExit: () -> Unit) = exec.execute {
        if (_state.value.installerUrl == null) return@execute
        try {
            val file = download()
            ready = null
            _state.value = _state.value.copy(downloading = false, message = tx("Kurulum başlatılıyor…", "Starting the installer…"))
            // Pencere acmadan calistir; olmazsa msiexec'i dogrudan baslat (eski davranis).
            if (!launchInstaller(file, silent = false)) ProcessBuilder("msiexec", "/i", file.absolutePath, "/passive").start()
            Thread.sleep(800)
            onExit()
        } catch (e: Exception) {
            _state.value = _state.value.copy(downloading = false, message = tx("Güncelleme başarısız: ", "Update failed: ") + (e.message ?: e.javaClass.simpleName))
        }
    }

    private fun launchInstaller(msi: File, silent: Boolean): Boolean {
        val script = File(System.getProperty("java.io.tmpdir"), "radexpand-guncelle.cmd")
        script.writeText(installScript(msi, Autostart.exePath, silent, ProcessHandle.current().pid()), Charsets.UTF_8)
        return runHiddenCmd(script)
    }

    /**
     * msiexec eski surumu kaldirip yenisini kurar (ayni upgradeUuid); veriler %APPDATA%'da kalir.
     * Betik msiexec'i bekler, sonra RadExpand'i baslatir (kurulum basarisizsa eski surum yeniden acilir).
     * Sessiz kurulumda once calisan RadExpand'in kapanmasi beklenir (en cok ~30 sn) ve yeni surum tepside acilir.
     */
    internal fun installScript(msi: File, exe: String?, silent: Boolean, pid: Long): String = buildString {
        append("@echo off\r\nchcp 65001 >nul\r\n")
        if (silent) {
            append("for /l %%i in (1,1,30) do (\r\n")
            append("  %SystemRoot%\\System32\\tasklist.exe /fi \"PID eq $pid\" /nh 2>nul | %SystemRoot%\\System32\\find.exe \" $pid \" >nul || goto kur\r\n")
            append("  ping -n 2 127.0.0.1 >nul\r\n")
            append(")\r\n:kur\r\nping -n 3 127.0.0.1 >nul\r\n")
        }
        append("start \"\" /wait msiexec /i \"${msi.absolutePath}\" ${if (silent) "/qn" else "/passive"} /norestart\r\n")
        if (exe != null) append("start \"\" \"$exe\"${if (silent) " --minimized" else ""}\r\n")
    }

    /** .cmd dosyasini konsol penceresi acmadan, bu surecten bagimsiz calistir (CREATE_NO_WINDOW). */
    internal fun runHiddenCmd(script: File): Boolean = runCatching {
        com.sun.jna.platform.win32.Kernel32.INSTANCE.CreateProcess(
            null, "cmd.exe /c \"${script.absolutePath}\"", null, null, false,
            com.sun.jna.platform.win32.WinDef.DWORD(0x08000000L), null, null,
            com.sun.jna.platform.win32.WinBase.STARTUPINFO(), com.sun.jna.platform.win32.WinBase.PROCESS_INFORMATION(),
        )
    }.getOrDefault(false)

    /** "0.10.0" > "0.9.2" gibi surum karsilastirmasi. */
    fun isNewer(candidate: String, current: String): Boolean {
        fun parts(v: String) = v.trim().removePrefix("v").split('.', '-').map { it.toIntOrNull() ?: 0 }
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}
