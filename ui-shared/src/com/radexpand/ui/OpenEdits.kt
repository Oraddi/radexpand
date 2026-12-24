package com.radexpand.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import java.util.concurrent.atomic.AtomicInteger

/** Acik duzenleme penceresi sayisi: yarim kalmis bir duzenleme varken otomatik guncelleme uygulamayi kapatmasin. */
object OpenEdits {
    val count = AtomicInteger(0)

    @Composable
    fun Track() = DisposableEffect(Unit) {
        count.incrementAndGet()
        onDispose { count.decrementAndGet() }
    }
}
