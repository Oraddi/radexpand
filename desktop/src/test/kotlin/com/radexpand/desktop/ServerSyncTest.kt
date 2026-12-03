package com.radexpand.desktop

import com.radexpand.core.DataCodec
import com.radexpand.core.RadExpandData
import com.radexpand.core.ShortcutRecord
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Sunucu eşitlemesi: portaldaki /rx-esitle ile aynı kurallara uyan sahte sunucu
 * (ETag, If-None-Match → 304, If-Match uymazsa 412, anahtarsız 401).
 */
class ServerSyncTest {
    private val key = "rx_" + "A".repeat(43)
    private var body = DataCodec.encode(RadExpandData()).toByteArray()
    private var validKey = key
    /** Bir sonraki PUT'tan hemen önce "başka bilgisayar" yazsın (412 yarışını dene). */
    private var raceOnce: RadExpandData? = null
    private var puts = 0

    private fun etag(b: ByteArray) = "\"" + MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }.take(32) + "\""

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/rx-esitle") { ex ->
            val send = { code: Int, b: ByteArray?, tag: String? ->
                tag?.let { ex.responseHeaders.add("ETag", it) }
                ex.sendResponseHeaders(code, if (b == null) -1 else b.size.toLong())
                b?.let { ex.responseBody.write(it) }
                ex.close()
            }
            if (ex.requestHeaders.getFirst("X-RadExpand-Anahtar") != validKey) return@createContext send(401, "{}".toByteArray(), null)
            when (ex.requestMethod) {
                "GET" -> if (ex.requestHeaders.getFirst("If-None-Match") == etag(body)) send(304, null, etag(body)) else send(200, body, etag(body))
                "PUT" -> {
                    val incoming = ex.requestBody.readBytes()
                    raceOnce?.let { other -> body = DataCodec.encode(other).toByteArray(); raceOnce = null }
                    if (ex.requestHeaders.getFirst("If-Match") != etag(body)) send(412, "{}".toByteArray(), etag(body))
                    else { body = incoming; puts++; send(200, "{}".toByteArray(), etag(body)) }
                }
                else -> send(405, null, null)
            }
        }
        start()
    }
    private val url = "http://127.0.0.1:${server.address.port}/rx-esitle"

    @AfterTest fun stop() { ServerSync.disconnect(); server.stop(0) }

    private fun rec(id: String, at: Long, text: String = id.uppercase()) = ShortcutRecord(id = id, trigger = id + id, replacement = text, updatedAt = at)
    private fun remote() = DataCodec.decode(String(body)).shortcuts.associateBy { it.id }
    private fun local() = DesktopStore.data.value.shortcuts.associateBy { it.id }

    @Test fun `baglan, cek, gonder, cakismada yeniden dene`() {
        assertTrue(System.getenv("RADEXPAND_HOME") != null, "testler ayri veri klasorunde calismali")
        ServerSync.start()
        DesktopStore.update { it.copy(shortcuts = listOf(rec("a", 1))) }
        body = DataCodec.encode(RadExpandData(shortcuts = listOf(rec("c", 1)))).toByteArray()

        // Yanlış biçimler / yanlış anahtar bağlanmaz
        assertNotNull(ServerSync.connect("bozuk"))
        assertNotNull(ServerSync.connect("$url#rx_kisa"))
        assertNotNull(ServerSync.connect("$url#rx_" + "B".repeat(43)))
        assertNull(DesktopStore.prefs.value.serverUrl)

        // Bağlan: sunucudakiler gelir, bu bilgisayardakiler gider
        assertNull(ServerSync.connect("$url#$key"))
        ServerSync.awaitIdle()
        assertEquals(setOf("a", "c"), local().keys)
        assertEquals(setOf("a", "c"), remote().keys)
        // Anahtar düz metin saklanmaz
        val prefs = DesktopStore.prefs.value
        assertEquals(url, prefs.serverUrl)
        assertTrue(prefs.serverKeyProtected != null && !prefs.serverKeyProtected!!.contains(key))

        // Bu bilgisayarda değişiklik → gönderilir
        DesktopStore.update { it.copy(shortcuts = it.shortcuts + rec("b", 2)) }
        ServerSync.finishPending()
        assertEquals(setOf("a", "b", "c"), remote().keys)

        // Aynı anda başka bilgisayar da yazdı (412): hiçbir değişiklik kaybolmaz
        val other = DataCodec.decode(String(body))
        raceOnce = other.copy(shortcuts = other.shortcuts + rec("d", 3) + rec("a", 9, "BASKA"))
        DesktopStore.update { it.copy(shortcuts = it.shortcuts + rec("e", 4)) }
        ServerSync.finishPending()
        assertEquals(setOf("a", "b", "c", "d", "e"), remote().keys)
        assertEquals(setOf("a", "b", "c", "d", "e"), local().keys)
        assertEquals("BASKA", local()["a"]!!.replacement)
        assertEquals("BASKA", remote()["a"]!!.replacement)

        // Değişiklik yoksa gereksiz yazma yok
        val before = puts
        ServerSync.syncNow(); ServerSync.awaitIdle()
        assertEquals(before, puts)
        assertTrue(!ServerSync.state.value.error)

        // Silme de eşitlenir
        DesktopStore.update { d -> d.copy(shortcuts = d.shortcuts.map { if (it.id == "b") it.copy(deleted = true, updatedAt = 10) else it }) }
        ServerSync.finishPending()
        assertEquals(true, remote()["b"]!!.deleted)

        // Anahtar iptal edilirse hata gösterilir, veri bozulmaz
        validKey = "rx_" + "Z".repeat(43)
        ServerSync.syncNow(); ServerSync.awaitIdle()
        assertTrue(ServerSync.state.value.error)
        assertEquals(5, local().size)
    }

    /** Depodaki örnek sunucu (server/radexpand-server.mjs) ile gerçek uçtan uca deneme; Node yoksa atlanır. */
    @Test fun `ornek node sunucusuyla esitleme`() {
        val script = generateSequence(java.io.File("").absoluteFile) { it.parentFile }.map { java.io.File(it, "server/radexpand-server.mjs") }.firstOrNull { it.isFile } ?: return
        if (runCatching { ProcessBuilder("node", "--version").start().waitFor() }.getOrNull() != 0) return
        val dir = java.nio.file.Files.createTempDirectory("rx-srv").toFile()
        val port = java.net.ServerSocket(0).use { it.localPort }
        fun node(vararg a: String) = ProcessBuilder(listOf("node", script.absolutePath) + a).apply {
            environment()["RX_DIR"] = dir.absolutePath; environment()["RX_PORT"] = port.toString(); redirectErrorStream(true)
        }
        val out = node("key-add", "test-pc").start().let { p -> p.inputStream.bufferedReader().readText().also { p.waitFor() } }
        val k = Regex("rx_[A-Za-z0-9_-]{43}").find(out)!!.value
        val srv = node("serve").start()
        try {
            srv.inputStream.bufferedReader().readLine() // "RadExpand sync server: ..." = dinliyor
            ServerSync.start()
            DesktopStore.update { it.copy(shortcuts = it.shortcuts + rec("n1", 50)) }
            assertNull(ServerSync.connect("http://127.0.0.1:$port/rx-esitle#$k"))
            ServerSync.awaitIdle()
            val file = java.io.File(dir, "radexpand-sync.json")
            assertTrue(file.isFile)
            assertTrue("n1" in DataCodec.decode(file.readText()).shortcuts.map { it.id })

            // Başka bilgisayar (dosyayı doğrudan değiştirir; ör. Syncthing ile gelen tablet değişikliği)
            val d = DataCodec.decode(file.readText())
            file.writeText(DataCodec.encode(d.copy(shortcuts = d.shortcuts + rec("n2", 60))))
            DesktopStore.update { it.copy(shortcuts = it.shortcuts + rec("n3", 70)) }
            ServerSync.finishPending()
            val ids = DataCodec.decode(file.readText()).shortcuts.map { it.id }.toSet()
            assertTrue(ids.containsAll(setOf("n1", "n2", "n3")), ids.toString())
            assertTrue(local().keys.containsAll(setOf("n1", "n2", "n3")))
            assertTrue(!ServerSync.state.value.error, ServerSync.state.value.message)
        } finally {
            srv.destroy()
            ServerSync.disconnect()
        }
    }
}
