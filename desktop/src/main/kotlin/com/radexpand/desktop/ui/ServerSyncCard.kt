package com.radexpand.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.radexpand.desktop.ServerSync
import com.radexpand.ui.Hint
import com.radexpand.ui.Ok
import com.radexpand.ui.SectionTitle
import com.radexpand.ui.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Kendi sunucunuzla otomatik eşitleme (ör. portaldaki RadExpand sayfası). */
@Composable
fun ServerSyncCard(say: (String) -> Unit) {
    val st by ServerSync.state.collectAsState()
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    SectionTitle(t("Sunucu ile eşitle (otomatik)", "Sync with a server (automatic)"))
    Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (st.url == null) {
                Hint(
                    t(
                        "Kendi sunucunuz varsa (ör. RadExpand portal sayfası) kısayollarınız ve öğrenilen kelimeler bütün bilgisayarlarda kendiliğinden aynı kalır. Portalda RadExpand → Bağlantılar → \"Anahtar oluştur\" deyin, çıkan tek satırı buraya yapıştırın. Her bilgisayara ayrı anahtar verin; kaybolan bilgisayarın anahtarını portaldan iptal edebilirsiniz.",
                        "If you have your own server (e.g. the RadExpand portal page), your shortcuts and learned words stay the same on every computer automatically. In the portal open RadExpand → Connections → \"Create key\" and paste the single line here. Give each computer its own key; you can revoke a lost computer's key in the portal.",
                    ),
                )
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, singleLine = true,
                    label = { Text(t("Bağlantı metni (adres#anahtar)", "Connection text (address#key)")) },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(enabled = text.isNotBlank() && !busy, onClick = {
                    busy = true
                    scope.launch {
                        val err = withContext(Dispatchers.IO) { ServerSync.connect(text) }
                        busy = false
                        if (err == null) { text = ""; say(t("Sunucuya bağlandı; eşitleniyor.", "Connected to the server; syncing.")) } else say(err)
                    }
                }) { Text(if (busy) t("Deneniyor…", "Trying…") else t("Bağlan", "Connect")) }
            } else {
                Text(t("Bağlı: ", "Connected: ") + st.url, style = MaterialTheme.typography.bodyMedium)
                when {
                    st.busy -> Text(t("Eşitleniyor…", "Syncing…"))
                    st.error -> Text("⚠ " + (st.message ?: ""), color = MaterialTheme.colorScheme.error)
                    st.lastSync != null -> Text("✓ " + (st.message ?: "") + t("  (son eşitleme ${st.lastSync})", "  (last sync ${st.lastSync})"), color = Ok)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { ServerSync.syncNow() }) { Text(t("Şimdi eşitle", "Sync now")) }
                    TextButton(onClick = { ServerSync.disconnect(); say(t("Sunucu bağlantısı kaldırıldı (kısayollar bu bilgisayarda kalır).", "Server connection removed (shortcuts stay on this computer).")) }) {
                        Text(t("Bağlantıyı kaldır", "Disconnect"))
                    }
                }
                Hint(t("Değişiklikler 2 sn içinde gönderilir; başka bilgisayardaki değişiklikler en geç 1 dakikada gelir. İnternet yokken çalışmaya devam eder, bağlantı gelince eşitler.", "Changes are sent within 2 s; changes from other computers arrive within a minute. Works offline and syncs when the connection returns."))
            }
        }
    }
}
