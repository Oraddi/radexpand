package com.radexpand.desktop

import com.radexpand.core.DataCodec
import com.radexpand.core.DataMerge
import com.radexpand.core.RadExpandData
import com.radexpand.core.forSync
import com.radexpand.core.tx
import com.sun.jna.platform.win32.Crypt32Util
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.text.SimpleDateFormat
import java.time.Duration
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Sunucu ile eşitleme (kullanıcının kendi sunucusu; ör. portal: https://<sunucu>/rx-esitle).
 * Bağlantı metni: "<adres>#rx_<anahtar>" (portaldaki RadExpand sayfası → Bağlantılar → Anahtar oluştur).
 *
 * - Program açılınca hemen çeker; sonra dakikada bir "değişti mi?" diye sorar (ETag/304: birkaç yüz bayt).
 * - Bu bilgisayarda değişiklik olunca 2 sn sonra gönderir: önce sunucudaki en yeni hâli alır, birleştirir, sonra
 *   If-Match ile yazar; araya başka bilgisayar girerse (412) yeniden okur ve tekrar dener. Hiçbir değişiklik kaybolmaz.
 * - Anahtar bilgisayarda Windows'un kullanıcıya özel şifrelemesiyle (DPAPI) saklanır.
 */
object ServerSync {
    data class State(
        val url: String? = null,
        val lastSync: String? = null,
        val message: String? = null,
        val error: Boolean = false,
        val busy: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> get() = _state

    private val exec = Executors.newSingleThreadScheduledExecutor { Thread(it, "radexpand-sunucu").apply { isDaemon = true } }
    private val http by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build() }
    private var pendingPush: ScheduledFuture<*>? = null
    private var etag: String? = null
    /** Sunucudaki son hâlin (kısayol + kelime) parmak izi: aynıysa göndermeye gerek yok. */
    private var remoteStamp: String? = null
    @Volatile private var applying = false

    private val device: String get() = (System.getenv("COMPUTERNAME") ?: "Windows").take(60)

    // ---------------------------------------------------------------- bağlantı bilgisi (DPAPI ile şifreli)
    private fun key(): String? = DesktopStore.prefs.value.serverKeyProtected?.let { enc ->
        runCatching { String(Crypt32Util.cryptUnprotectData(Base64.getDecoder().decode(enc)), Charsets.UTF_8) }.getOrNull()
    }

    /** "<adres>#rx_..." ya da ayrı adres + anahtar. @return hata metni ya da null */
    fun connect(text: String): String? {
        val t = text.trim()
        val i = t.lastIndexOf('#')
        if (i <= 0) return tx("Bağlantı metni \"adres#anahtar\" biçiminde olmalı (portaldaki RadExpand sayfasından kopyalayın).", "The connection text must look like \"address#key\" (copy it from the RadExpand page in your portal).")
        val url = t.substring(0, i).trim()
        val k = t.substring(i + 1).trim()
        if (!url.startsWith("https://") && !url.startsWith("http://127.0.0.1") && !url.startsWith("http://localhost")) return tx("Adres https:// ile başlamalı.", "The address must start with https://.")
        if (!Regex("^rx_[A-Za-z0-9_-]{43}$").matches(k)) return tx("Anahtar geçersiz görünüyor.", "The key looks invalid.")
        // Önce dene: anahtar doğru mu, sunucu hazır mı
        val r = runCatching { request(url, k, "GET", null, null) }.getOrElse { return tx("Sunucuya ulaşılamadı: ", "Could not reach the server: ") + (it.message ?: it.javaClass.simpleName) }
        when (r.statusCode()) {
            200 -> Unit
            401 -> return tx("Anahtar kabul edilmedi (iptal edilmiş olabilir).", "The key was not accepted (it may have been revoked).")
            503 -> return tx("Sunucu klasörü henüz kurulmamış.", "The server folder is not set up yet.")
            else -> return tx("Sunucu yanıtı: ", "Server response: ") + r.statusCode()
        }
        val enc = Base64.getEncoder().encodeToString(Crypt32Util.cryptProtectData(k.toByteArray(Charsets.UTF_8)))
        DesktopStore.updatePrefs { it.copy(serverUrl = url, serverKeyProtected = enc) }
        etag = null
        remoteStamp = null
        _state.value = State(url = url)
        syncNow()
        return null
    }

    fun disconnect() {
        DesktopStore.updatePrefs { it.copy(serverUrl = null, serverKeyProtected = null) }
        etag = null
        remoteStamp = null
        _state.value = State()
    }

    fun start() {
        _state.value = State(url = DesktopStore.prefs.value.serverUrl)
        exec.execute { runCatching { pull() } }
        exec.scheduleWithFixedDelay({ runCatching { pull() } }, 60, 60, TimeUnit.SECONDS)
        DesktopStore.addListener { if (!applying) schedulePush() }
    }

    fun syncNow() = exec.execute { runCatching { pull(force = true) } }

    /** Test için: sıradaki işler bitene kadar bekle. */
    internal fun awaitIdle() { exec.submit { }.get(30, TimeUnit.SECONDS) }

    /** Çıkışta: bekleyen gönderim varsa hemen yap (en çok 8 sn bekle). */
    fun finishPending() {
        val p = pendingPush ?: return
        if (p.isDone || DesktopStore.prefs.value.serverUrl == null) return
        p.cancel(false)
        runCatching { exec.submit { runCatching { push() } }.get(8, TimeUnit.SECONDS) }
    }

    private fun schedulePush() {
        if (DesktopStore.prefs.value.serverUrl == null) return
        pendingPush?.cancel(false)
        pendingPush = exec.schedule({ runCatching { push() } }, 2, TimeUnit.SECONDS)
    }

    // ---------------------------------------------------------------- HTTP
    private fun request(url: String, key: String, method: String, body: String?, match: String?): HttpResponse<String> {
        val b = HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(20))
            .header("X-RadExpand-Anahtar", key)
            .header("X-RadExpand-Surum", Updater.currentVersion)
            .header("X-RadExpand-Cihaz", device)
            .header("User-Agent", "RadExpand/${Updater.currentVersion}")
        when (method) {
            "GET" -> { b.GET(); if (match != null) b.header("If-None-Match", match) }
            "PUT" -> { b.PUT(HttpRequest.BodyPublishers.ofString(body ?: "", Charsets.UTF_8)); b.header("Content-Type", "application/json"); b.header("If-Match", match ?: "\"\"") }
        }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString(Charsets.UTF_8))
    }

    /** Sunucu yanıtı gerçekten bir RadExpand dosyası mı (boş/yabancı JSON "boş liste" sanılmasın). */
    private fun decodeRemote(body: String): RadExpandData {
        require(Regex("\"format\"\\s*:\\s*\"(radexpand|medexpand)\"").containsMatchIn(body)) { "not a RadExpand file" }
        return DataCodec.decode(body)
    }

    private fun stamp(d: RadExpandData): String = DataCodec.encode(
        d.forSync().copy(shortcuts = d.shortcuts.sortedBy { it.id }, words = d.words.sortedBy { it.w }),
    ).hashCode().toString()

    private fun done(msg: String?) {
        val t = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.US).format(Date())
        _state.value = _state.value.copy(lastSync = t, message = msg ?: _state.value.message, error = false, busy = false)
    }

    private fun fail(msg: String) {
        _state.value = _state.value.copy(message = msg, error = true, busy = false)
        DesktopDiag.log("SUNUCU hata")
    }

    /** Sunucudan çek ve birleştir; bu bilgisayarda sunucuda olmayan değişiklik varsa gönder. */
    private fun pull(force: Boolean = false) {
        val url = DesktopStore.prefs.value.serverUrl ?: return
        val k = key() ?: return fail(tx("Bağlantı anahtarı okunamadı: yeniden bağlanın.", "Could not read the connection key: connect again."))
        if (force) _state.value = _state.value.copy(busy = true)
        val r = try { request(url, k, "GET", null, if (force) null else etag) } catch (e: Exception) {
            return fail(tx("Sunucuya ulaşılamadı (internet?): ", "Could not reach the server (internet?): ") + (e.message ?: e.javaClass.simpleName))
        }
        when (r.statusCode()) {
            304 -> { if (force) done(tx("Güncel.", "Up to date.")) else _state.value = _state.value.copy(busy = false); return }
            200 -> Unit
            401 -> return fail(tx("Anahtar iptal edilmiş: portaldan yeni anahtar alıp yeniden bağlanın.", "The key was revoked: get a new key from the portal and connect again."))
            else -> return fail(tx("Sunucu yanıtı: ", "Server response: ") + r.statusCode())
        }
        etag = r.headers().firstValue("ETag").orElse(null)
        val remote = runCatching { decodeRemote(r.body()) }.getOrElse { return fail(tx("Sunucudaki dosya okunamadı.", "The server file could not be read.")) }
        remoteStamp = stamp(remote)
        val m = DataMerge.merge(DesktopStore.data.value, remote)
        if (m.changed) {
            if (m.shortcuts.changed && DesktopStore.data.value.settings.backupBeforeSync) DesktopStore.backup("sunucu-oncesi")
            applying = true
            try {
                DesktopStore.update { it.copy(shortcuts = m.data.shortcuts, words = m.data.words, wordsClearedAt = m.data.wordsClearedAt) }

            } finally { applying = false }
        }
        val msg = if (m.shortcuts.fromRemote > 0) tx("Sunucudan ${m.shortcuts.fromRemote} değişiklik alındı.", "${m.shortcuts.fromRemote} changes received from the server.") else tx("Güncel.", "Up to date.")
        if (stamp(DesktopStore.data.value) != remoteStamp) push() else done(msg)
    }

    /** Birleştirip gönder (çakışmada yeniden dene). */
    private fun push() {
        val url = DesktopStore.prefs.value.serverUrl ?: return
        val k = key() ?: return
        Host.flushWords()
        repeat(4) {
            // en yeni sunucu hâli
            val g = try { request(url, k, "GET", null, null) } catch (e: Exception) {
                return fail(tx("Gönderilemedi (internet?); bağlantı gelince yeniden denenecek.", "Could not send (internet?); will retry when online."))
            }
            if (g.statusCode() != 200) return fail(tx("Sunucu yanıtı: ", "Server response: ") + g.statusCode())
            val remote = runCatching { decodeRemote(g.body()) }.getOrElse { return fail(tx("Sunucudaki dosya okunamadı.", "The server file could not be read.")) }
            val tag = g.headers().firstValue("ETag").orElse(null)
            val m = DataMerge.merge(DesktopStore.data.value, remote)
            if (m.changed) {
                applying = true
                try { DesktopStore.update { it.copy(shortcuts = m.data.shortcuts, words = m.data.words, wordsClearedAt = m.data.wordsClearedAt) } } finally { applying = false }
            }
            val local = DesktopStore.data.value
            if (stamp(local) == stamp(remote)) {
                etag = tag
                remoteStamp = stamp(remote)
                return done(tx("Güncel.", "Up to date."))
            }
            val p = try { request(url, k, "PUT", DataCodec.encode(local.forSync()), tag) } catch (e: Exception) {
                return fail(tx("Gönderilemedi (internet?); bağlantı gelince yeniden denenecek.", "Could not send (internet?); will retry when online."))
            }
            when (p.statusCode()) {
                200 -> {
                    etag = p.headers().firstValue("ETag").orElse(null)
                    remoteStamp = stamp(local)
                    return done(tx("Değişiklikler sunucuya gönderildi.", "Changes sent to the server."))
                }
                412 -> Unit // araya başka bilgisayar girdi: yeniden oku, birleştir, dene
                401 -> return fail(tx("Anahtar iptal edilmiş.", "The key was revoked."))
                else -> return fail(tx("Sunucu yanıtı: ", "Server response: ") + p.statusCode())
            }
        }
        fail(tx("Sunucu sürekli değişiyor; birazdan yeniden denenecek.", "The server keeps changing; will retry shortly."))
    }
}
