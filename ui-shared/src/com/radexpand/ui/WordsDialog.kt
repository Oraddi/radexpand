package com.radexpand.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.radexpand.core.RadExpandData
import com.radexpand.core.TurkishCase
import com.radexpand.core.WordOps

/**
 * Ogrenilen kelimeler: ara, toplu sec ve sil, elle ekle, duzelt. Silinen kelime hicbir kaynaktan onerilmez ve
 * senkronla (sunucu / Drive / senkron dosyasi) diger cihazlarda da silinir.
 */
@Composable
fun WordsDialog(data: RadExpandData, store: DataStore, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var newWord by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var editing by remember { mutableStateOf<String?>(null) }
    var editText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var askClear by remember { mutableStateOf(false) }

    val all = remember(data.words) { WordOps.visible(data.words) }
    val q = TurkishCase.lower(query.trim())
    val list = if (q.isEmpty()) all else all.filter { it.w.contains(q) }

    fun add() {
        val r = WordOps.add(data.words, newWord, now())
        if (r == null) { error = t("Yalnızca harflerden oluşan tek bir kelime yazın (2–30 harf).", "Type a single word of letters only (2–30 letters)."); return }
        store.update { it.copy(words = r) }
        newWord = ""; error = null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Öğrenilen kelimeler (${all.size})", "Learned words (${all.size})")) },
        text = {
            Column(Modifier.widthIn(min = 320.dp, max = 640.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Hint(t(
                    "Sildiğiniz kelime artık hiçbir listeden önerilmez ve senkronla diğer cihazlarınızdan da silinir. Elle eklediğiniz kelime hemen önerilmeye başlar. Bir kelimeye dokunarak düzeltebilirsiniz.",
                    "A word you delete is no longer suggested from any list and is deleted on your other devices through sync. A word you add is suggested right away. Tap a word to correct it.",
                ))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(newWord, { newWord = it; error = null }, singleLine = true, label = { Text(t("Yeni kelime", "New word")) }, modifier = Modifier.weight(1f))
                    TextButton(enabled = newWord.isNotBlank(), onClick = { add() }) { Text(t("Ekle", "Add")) }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                OutlinedTextField(query, { query = it }, singleLine = true, label = { Text(t("Ara", "Search")) }, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t("${selected.size} seçili", "${selected.size} selected"), fontWeight = FontWeight.Bold)
                    TextButton(onClick = { selected = selected + list.map { it.w } }) { Text(t("Görünenleri seç", "Select shown")) }
                    if (selected.isNotEmpty()) {
                        TextButton(onClick = { selected = emptySet() }) { Text(t("Seçimi kaldır", "Clear selection")) }
                        TextButton(onClick = {
                            val keys = selected
                            store.update { it.copy(words = WordOps.delete(it.words, keys, now())) }
                            selected = emptySet()
                        }) { Text(t("Seçilenleri sil", "Delete selected"), color = MaterialTheme.colorScheme.error) }
                    }
                }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(list.take(2000), key = { it.w }) { w ->
                        Row(
                            Modifier.fillMaxWidth().clickable { editing = w.w; editText = w.w; error = null }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(w.w in selected, { c -> selected = if (c) selected + w.w else selected - w.w })
                            Text(w.w, modifier = Modifier.weight(1f))
                            Text(t("${w.n} kez", "${w.n}×"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HorizontalDivider()
                    }
                }
                if (list.size > 2000) Hint(t("İlk 2000 kelime gösteriliyor; aramayla daraltın.", "Showing the first 2000 words; narrow down with search."))
                if (all.isNotEmpty()) OutlinedButton(onClick = { askClear = true }) { Text(t("Hepsini sil…", "Delete all…"), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t("Kapat", "Close")) } },
    )

    editing?.let { from ->
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(t("Kelimeyi düzelt", "Correct word")) },
            text = {
                Column {
                    OutlinedTextField(editText, { editText = it; error = null }, singleLine = true)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val r = WordOps.rename(data.words, from, editText, now())
                    if (r == null) error = t("Yalnızca harflerden oluşan tek bir kelime yazın.", "Type a single word of letters only.")
                    else { store.update { it.copy(words = r) }; editing = null }
                }) { Text(t("Kaydet", "Save")) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { store.update { it.copy(words = WordOps.delete(it.words, setOf(from), now())) }; editing = null }) {
                        Text(t("Sil", "Delete"), color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { editing = null }) { Text(t("Vazgeç", "Cancel")) }
                }
            },
        )
    }

    if (askClear) {
        AlertDialog(
            onDismissRequest = { askClear = false },
            title = { Text(t("Bütün öğrenilen kelimeler silinsin mi?", "Delete all learned words?")) },
            text = { Text(t("Diğer cihazlarınızda da silinir. Hazır listelerdeki kelimeler önerilmeye devam eder.", "They are deleted on your other devices too. Words from the built-in lists are still suggested.")) },
            confirmButton = {
                TextButton(onClick = {
                    store.update { it.copy(words = it.words.filter { w -> w.deleted }, wordsClearedAt = now()) }
                    askClear = false; selected = emptySet()
                }) { Text(t("Hepsini sil", "Delete all"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { askClear = false }) { Text(t("Vazgeç", "Cancel")) } },
        )
    }
}
