package com.radexpand.desktop

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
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
}
