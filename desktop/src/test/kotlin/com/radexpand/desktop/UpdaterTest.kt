package com.radexpand.desktop

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdaterTest {
    /** Guncelleme betigi: once "start /wait" ile beklenen is biter, sonra ikinci komut calisir (yeni surumu acma). */
    @Test fun `gizli betik sirayla calisir`() {
        val dir = Files.createTempDirectory("rx-upd").toFile()
        val out = File(dir, "sonuc.txt")
        val script = File(dir, "dene.cmd")
        script.writeText(
            "@echo off\r\nchcp 65001 >nul\r\nstart \"\" /wait cmd /c \"ping -n 2 127.0.0.1 >nul & echo bir>\"${out.absolutePath}\"\"\r\necho iki>>\"${out.absolutePath}\"\r\n",
            Charsets.UTF_8,
        )
        assertTrue(Updater.runHiddenCmd(script))
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline && !(out.isFile && out.readText().contains("iki"))) Thread.sleep(200)
        val lines = out.readLines().map { it.trim() }.filter { it.isNotEmpty() }
        assertTrue(lines == listOf("bir", "iki"), lines.toString())
    }

    /** Sessiz kurulum betigi: calisan surec kapanmadan kurulum BASLAMAZ; sonra yeni surum tepside acilir. */
    @Test fun `sessiz kurulum once uygulamanin kapanmasini bekler`() {
        val dir = Files.createTempDirectory("rxupd").toFile()
        val out = File(dir, "sonuc.txt")
        val fake = File(dir, "sahte.cmd").apply { writeText("@echo %*>>\"${out.absolutePath}\"\r\n@exit\r\n") }
        val app = ProcessBuilder("ping", "-n", "60", "127.0.0.1").redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        try {
            val msi = File(dir, "bosluklu yol\\RadExpand-9.9.9.msi")
            val text = Updater.installScript(msi, fake.absolutePath, silent = true, pid = app.pid())
            assertTrue("/qn /norestart" in text)
            // Gercek msiexec yerine cagrilari yazan sahte betik (test bilgisayara bir sey kurmaz)
            val script = File(dir, "g.cmd").apply { writeText(text.replace("msiexec", fake.absolutePath), Charsets.UTF_8) }
            assertTrue(Updater.runHiddenCmd(script))
            Thread.sleep(5000)
            assertFalse(out.exists(), "uygulama acikken kurulum basladi")
            app.destroyForcibly()
            val deadline = System.currentTimeMillis() + 20_000
            while (System.currentTimeMillis() < deadline && !(out.isFile && out.readLines().size >= 2)) Thread.sleep(200)
            val lines = out.readLines().map { it.trim() }
            assertEquals(2, lines.size, lines.toString())
            assertTrue(lines[0].startsWith("/i") && "/qn" in lines[0], lines[0])
            assertEquals("--minimized", lines[1])
        } finally {
            app.destroyForcibly()
        }
    }

    @Test fun `yalnizca MSI ile kurulan kopya kendini gunceller`() {
        val l = "C:\\Users\\x\\AppData\\Local"
        assertTrue(Updater.isInstalledCopy("$l\\RadExpand\\RadExpand.exe", l))
        assertFalse(Updater.isInstalledCopy("D:\\Tasinabilir\\RadExpand\\RadExpand.exe", l))
        assertFalse(Updater.isInstalledCopy(null, l))
        assertFalse(Updater.isInstalledCopy("$l\\RadExpand\\RadExpand.exe", null))
    }

    @Test fun `basarisiz surum sinirli sayida ve araliklarla denenir`() {
        val h = 60 * 60_000L
        val p = DesktopPrefs(autoUpdateVersion = "1.0.0", autoUpdateTries = 1, autoUpdateAt = 100 * h)
        assertFalse(Updater.mayTry(p, "1.0.0", 101 * h))
        assertTrue(Updater.mayTry(p, "1.0.0", 124 * h))
        assertFalse(Updater.mayTry(p.copy(autoUpdateTries = 3), "1.0.0", 900 * h))
        assertTrue(Updater.mayTry(p.copy(autoUpdateTries = 3), "1.0.1", 101 * h))
    }

    @Test fun `saglama ve bos sure`() {
        val f = File.createTempFile("rxupd", ".bin").apply { writeText("abc") }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Updater.sha256(f))
        assertTrue(com.radexpand.desktop.win.idleMillis() >= 0)
    }
}
