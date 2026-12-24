# Değişiklikler / Changelog

## 0.9.0

**Türkçe**
- **Windows: otomatik güncelleme:** yeni sürüm indirilir, doğrulanır ve bilgisayar 10 dakika boş kalınca (RadExpand penceresi kapalı, oyun açık değilken) sormadan kurulur; RadExpand tepside yeniden açılır. Yarım kalmış bir kısayol düzenlemesi varken kurulmaz.
  - **Varsayılan olarak açıktır.** Kapatmak için: Ayarlar → Güncelleme → "Yeni sürümü kendiliğinden kur".
  - Yalnızca MSI ile kurulan RadExpand'de çalışır; ZIP sürümü eskisi gibi yalnızca haber verir.
- Windows: "İndir ve kur" da artık indirilen dosyayı kurmadan önce doğrular.

**English**
- **Windows: automatic updates:** a new version is downloaded, verified and installed without asking once the computer has been idle for 10 minutes (RadExpand window closed, no game open); RadExpand reopens in the tray. It does not install while a shortcut edit is unfinished.
  - **On by default.** To turn it off: Settings → Updates → "Install new versions automatically".
  - Works only when installed with the MSI; the ZIP version still only notifies you.
- Windows: "Download and install" now also verifies the downloaded file before installing.

## 0.8.0

**Türkçe**
- **Kalın yazı:** kısayol penceresinde "Kalın yaz" seçeneği; metnin tamamı kalın yazılır, arkasından yazdıklarınız düz devam eder.
  - Word'de yalnızca eklenen metin kalın yapılır, yazı tipi değişmez.
  - Tarayıcılarda (Chrome, Edge, Firefox, Brave…) pano ile biçimli yapıştırılır; panonun önceki içeriği geri konur.
  - Biçimi desteklemeyen ya da listede olmayan programlarda aynı metin düz yazılır. Android'de sonuç uygulamaya bağlıdır.
- **Windows: oyun açıkken pasif:** oyun ön plandayken RadExpand klavyeyi ve fareyi hiç dinlemez, çıkınca kendiliğinden devam eder (Ayarlar → Windows'tan kapatılabilir). Yalnızca tam ekran olmak oyun sayılmaz; PACS/RIS ve tarayıcı etkilenmez.
- **Windows: yeniden açınca pencere gelir:** RadExpand tepside çalışırken Başlat menüsünden ya da masaüstünden açılırsa "zaten çalışıyor" uyarısı yerine penceresi öne gelir.
- Windows: yazma sırasında oluşan bir hata artık klavye kuyruğunu kilitleyemez.

**English**
- **Bold text:** a "Write in bold" option in the shortcut dialog; the whole text is written in bold and what you type next stays plain.
  - In Word only the inserted text is made bold; the font does not change.
  - In browsers (Chrome, Edge, Firefox, Brave…) it is pasted with formatting via the clipboard; the previous clipboard content is restored.
  - In programs without formatting support, or not on the list, the same text is written plain. On Android the result depends on the app.
- **Windows: inactive while a game is open:** while a game is in front RadExpand does not listen to the keyboard or mouse at all and resumes by itself afterwards (can be turned off in Settings → Windows). Full screen alone does not count as a game; PACS/RIS and browsers are not affected.
- **Windows: opening it again shows the window:** starting RadExpand from the Start menu or desktop while it runs in the tray brings up its window instead of an "already running" message.
- Windows: an error while writing can no longer block the keyboard queue.

## 0.7.0

**Türkçe**
- **Öğrenilen kelimeleri yönetme:** Ayarlar → Kelime önerisi → "Kelimeleri yönet": arama, toplu seçim, seçilenleri silme, elle kelime ekleme, kelime düzeltme. Aynı işlemler portal sayfasında da var.
  - Silinen kelime artık hiçbir listeden (tıp terimleri, genel liste dahil) önerilmez, senkronla diğer cihazlarda da silinir ve yazılınca yeniden öğrenilmez. Geri getirmek için elle ekleyin.
  - Elle eklenen kelime hemen önerilmeye başlar.
  - "Tümünü sil" daha önce silinen kelimeleri yeniden önermez.
- **Kısayolları kategoriler arasında taşıma:** listede görünür bir "Seç" düğmesi (toplu seçim → kategoriye taşı, pasif/aktif yap, sil) ve her satırda "⋮" menüsüyle tek dokunuşla taşıma. Kategori penceresinde mevcut kategoriye dokunmak yeterli; "Kategorisiz" seçeneği de var.
- **Güncelleme ayarların en üstünde** (Windows: indir ve kur; Android: son sürümü indir).
- **Windows:** güncelleme kurulunca RadExpand kendiliğinden yeniden açılır (0.7.0'dan sonraki güncellemelerde geçerli).
- **Yeni görünümler:** temalar Sepya (kâğıt), Gece mavisi, Tam siyah, Yüksek karşıtlık; renkler Kırmızı, Pembe, Çivit, Turkuaz, Kehribar, Kahve, Arduvaz.
- Android: güncellemede izinlerle uğraşmamak için ayarlarda adım adım açıklama.

**English**
- **Managing learned words:** Settings → Word suggestions → "Manage words": search, multi-select, delete selected, add a word by hand, correct a word. The portal page has the same actions.
  - A deleted word is no longer suggested from any list (medical terms and the general list included), is deleted on your other devices through sync and is not learned again when typed. Add it by hand to bring it back.
  - A word added by hand is suggested right away.
  - "Delete all" keeps earlier deleted words blocked.
- **Moving shortcuts between categories:** a visible "Select" button in the list (multi-select → move to category, activate/deactivate, delete) and a "⋮" menu on each row for one-tap moves. In the category dialog, tapping an existing category is enough; "No category" is available too.
- **Updates are at the top of Settings** (Windows: download and install; Android: download latest version).
- **Windows:** RadExpand reopens by itself after an update is installed (applies to updates after 0.7.0).
- **New looks:** themes Sepia (paper), Night blue, Pure black, High contrast; colours Red, Pink, Indigo, Cyan, Amber, Brown, Slate.
- Android: step-by-step note in Settings so updates do not need permission toggling.

## 0.6.0

**Türkçe**
- **Kendi sunucunuzla otomatik eşitleme (Windows):** Aktar → "Sunucu ile eşitle" bölümüne sunucunuzdan aldığınız tek satırlık bağlantı metnini (`adres#anahtar`) yapıştırın. Kısayollar ve öğrenilen kelimeler bütün bilgisayarlarda kendiliğinden aynı kalır:
  - program açılınca ve penceresi açıldığında sunucudan çeker; değişiklikleri 2 sn içinde gönderir; dakikada bir yalnızca "değişen var mı" diye sorar;
  - iki bilgisayar aynı anda yazarsa ikinci yazan önce sunucudakini alıp birleştirir, hiçbir değişiklik kaybolmaz; internet yokken çalışmaya devam eder;
  - her bilgisayarın ayrı anahtarı vardır, sunucudan tek tek iptal edilebilir; anahtar bilgisayarda Windows şifrelemesiyle saklanır.
- Depoya bağımlılıksız küçük bir eşitleme sunucusu eklendi: `server/radexpand-server.mjs` (Node.js). Herkes kendi sunucusunda kullanabilir.
- Sürüm sayfasında her zaman en yeni sürümü indiren sabit adlı dosyalar: `RadExpand-Windows.msi`, `RadExpand-Windows.zip` (APK için `RadExpand.apk` zaten vardı).
- Android uygulaması değişmedi ve internete çıkmaz; tablet aynı dosyayı Syncthing gibi bir uygulamayla alabilir.

**English**
- **Automatic sync with your own server (Windows):** paste the one-line connection text (`address#key`) from your server into Import → "Sync with a server". Shortcuts and learned words then stay the same on every computer:
  - pulls when the program starts and when its window opens; sends changes within 2 s; asks only "anything changed?" once a minute;
  - if two computers write at the same time, the second first takes the server's version and merges, so no change is lost; keeps working offline;
  - each computer has its own key, revocable one by one on the server; the key is stored with Windows encryption.
- A small dependency-free sync server was added to the repository: `server/radexpand-server.mjs` (Node.js), usable by anyone on their own server.
- The release page now has fixed-name files that always download the newest version: `RadExpand-Windows.msi`, `RadExpand-Windows.zip` (the APK already had `RadExpand.apk`).
- The Android app is unchanged and never goes online; the tablet can receive the same file with an app such as Syncthing.

## 0.5.2

**Türkçe**
- **Çift kısayol önlemi:** Aynı kısayol (aynı kısaltma ve aynı metin) farklı cihazlarda ayrı ayrı oluşturulduysa (ör. Espanso dosyası ya da örnek paket iki cihazda ayrı içe aktarıldıysa) senkron, "Drive'dan al" ve JSON içe aktarmada artık tek kayıt kalır. Kategorisi olan kopya tutulur; fazlası silinir ve bu silme diğer cihazlara da taşınır. Aynı kısaltmanın farklı metinli kayıtlarına dokunulmaz.

**English**
- **Duplicate shortcut prevention:** if the same shortcut (same abbreviation and same text) was created separately on different devices (e.g. the Espanso file or the sample pack imported on both), sync, "Get from Drive" and JSON import now keep a single record. The copy with a category is kept; the extra one is deleted and the deletion travels to the other devices. Records with the same abbreviation but different text are left alone.

## 0.5.1

**Türkçe**
- Kelime önerisi: **art arda Tab sıradaki öneriye geçer.** İlk Tab birinci öneriyi yazar; hemen tekrar Tab onu ikinciyle, sonra üçüncüyle değiştirir, sonra başa döner. Bir sonraki Tab'in yazacağı öneri çubukta/kutuda ⇥ ile işaretlidir. Başka bir tuşa basınca döngü biter.
- Öğrenme yalnızca kelime bittiğinde (boşluk, noktalama) olur; Tab ile denenip geçilen öneriler sayılmaz.

**English**
- Word suggestions: **pressing Tab again moves to the next suggestion.** The first Tab writes the first suggestion; Tab again right away replaces it with the second, then the third, then wraps around. The suggestion the next Tab will write is marked with ⇥ in the bar/box. Any other key ends the cycle.
- Words are learned only when finished (space, punctuation); suggestions skipped with Tab are not counted.

## 0.5.0

**Türkçe**
- **Kelime önerisi** (Google Dokümanlar gibi): bir kelimenin ilk 3 harfini yazınca tamamı önerilir, **Tab** ile kabul edilir. Yazdığınız şey bir kısayolsa Tab her zaman önce kısayolu genişletir.
  - Kaynaklar: yazdığınız kelimeler (öğrenilir), yaklaşık 950 tıp/radyoloji terimi, kısayol metinlerinizdeki kelimeler, yaklaşık 47.000 kelimelik Türkçe genel liste.
  - Tablette ekranın altında ince bir öneri çubuğu, Windows'ta yazı imlecinin altında küçük bir kutu çıkar; kelimeye dokunmak/tıklamak da yazar.
  - Öğrenilen kelimeler yalnızca cihazda ve kendi senkron / Drive dosyanızda durur, cihazlar arasında taşınır; parola alanlarında ve kapalı uygulamalarda öğrenilmez. Ayarlardan kapatılabilir ve silinebilir.
- Windows: Alt + Space arama penceresi odak almadan çalışır (0.4.3'teki düzeltme).

**English**
- **Word suggestions** (like Google Docs): after the first 3 letters of a word the whole word is suggested; accept with **Tab**. If what you typed is a shortcut, Tab always expands the shortcut first.
  - Sources: words you type (learned), about 950 medical/radiology terms, words in your shortcut texts, and a ~47,000-word general Turkish list.
  - On the tablet a thin suggestion bar appears at the bottom of the screen; on Windows a small box under the text cursor. Tapping/clicking a word also inserts it.
  - Learned words stay only on the device and in your own sync / Drive file and travel between your devices; never learned in password fields or turned-off apps. Can be turned off and deleted in Settings.
- Windows: the Alt + Space search window works without taking focus (fix from 0.4.3).

## 0.4.3

**Türkçe**
- Windows: **Alt + Space arama penceresi düzeltildi.** Windows, arka planda çalışan bir programın odak almasına çoğu zaman izin vermediği için pencere açılıyor ama yazılanları ve Esc'i almıyordu. Artık pencere odak almaz; panel açıkken tuşları RadExpand doğrudan işler: yazarak arama, ↑↓, Enter, Esc. Başka bir yere tıklayınca ya da Alt+Tab ile panel kapanır.

**English**
- Windows: **fixed the Alt + Space search window.** Windows usually does not let a background program take focus, so the window opened but did not receive typing or Esc. The window no longer takes focus; while it is open RadExpand handles the keys itself: type to search, ↑↓, Enter, Esc. Clicking elsewhere or Alt+Tab closes it.

## 0.4.2

**Türkçe**
- Android: Ayarlar → Güncelleme → **"Son sürümü indir"**: GitHub'daki en yeni APK tarayıcıda indirilir, bildirime dokunup "Güncelle" denir. Kısayollar ve ayarlar korunur. Uygulamanın kendisi yine internete bağlanmaz.
- Her sürümde sabit adlı `RadExpand.apk` da yayımlanır (her zaman en yeni sürüm).

**English**
- Android: Settings → Updates → **"Download latest version"**: the newest APK is downloaded from GitHub in the browser; tap the notification and choose "Update". Shortcuts and settings are kept. The app itself still does not connect to the internet.
- Every release also includes a fixed-name `RadExpand.apk` (always the newest version).

## 0.4.1

**Türkçe**
- Windows: **"Drive'a gönder" / "Drive'dan al"**, Drive masaüstü programı kurulamayan bilgisayarlar için elle taşıma. Kısayollar İndirilenler'e sabit adla kaydedilir, dosya seçili gösterilir ve tarayıcıda Drive açılır; diğer bilgisayarda indirilen dosya tek tıkla birleştirilir. RadExpand internete bağlanmaz.
- Gönderilmemiş değişiklik varsa ana pencerenin üstünde uyarı ve çıkışta "Şimdi gönderilsin mi?" sorusu.

**English**
- Windows: **"Send to Drive" / "Get from Drive"**, moving shortcuts by hand for computers where the Drive desktop program cannot be installed. Shortcuts are saved to Downloads under a fixed name, the file is shown selected and Drive opens in the browser; on the other computer the downloaded file is merged in one click. RadExpand does not connect to the internet.
- A warning at the top of the main window and an "Send now?" question on exit when there are unsent changes.

## 0.4.0

**Türkçe**
- **Kısayol arama paneli (Alt + Space)**, Espanso'daki gibi: kayıtlı kısayollar listelenir, yazarak arayın, ↑↓ ile seçin, Enter ile yazdırın, Esc ile kapatın. Android'de klavye alanında, Windows'ta küçük bir pencerede açılır. Ayarlardan kapatılabilir ya da başka bir tuşa alınabilir.
- Android: **fiziksel klavye ayrılınca ekran klavyesine otomatik geçiş** artık varsayılan; önce Samsung Klavye, yoksa Gboard seçilir (sesle yazma atlanır). Alt çubukta "Ekran klavyesi" ve "Hep otomatik geç" düğmeleri.
- Android: isteğe bağlı **"Ekran klavyesine geçiş tuşu"**: fiziksel klavyedeyken seçim penceresi açmadan Samsung Klavye'ye geçer.

**English**
- **Shortcut search panel (Alt + Space)**, like Espanso: lists your saved shortcuts; type to search, ↑↓ to select, Enter to insert, Esc to close. On Android it opens in the keyboard area, on Windows in a small window. It can be turned off or moved to another key in Settings.
- Android: **switching to the on-screen keyboard when the physical keyboard is disconnected** is now the default; Samsung Keyboard is preferred, otherwise Gboard (voice typing is skipped). The bottom bar has "On-screen keyboard" and "Always switch" buttons.
- Android: optional **"switch to on-screen keyboard" key**: switches to Samsung Keyboard without the picker while on the physical keyboard.

## 0.3.2

**Türkçe**
- **Backspace artık her zaman normal siler.** Genişletmeyi geri almak (kısa hâle dönmek) için ayrı bir tuş kullanılır: varsayılan **Shift + Backspace**. Word, Google Dokümanlar ve tarayıcılarda Shift+Backspace normal silme gibi çalışır; Ctrl+Z ile de çakışmaz. Geri alma tuşu yalnızca genişletmeden hemen sonra iş görür; başka zaman tuş normal işini yapar.
- Ayarlar → "Genişletmeyi geri alma": Shift + Backspace / özel tuş (ör. F4) / Backspace (eski davranış) / Kapalı.
- Ayarlar → "Uygulama bazında kapatma": Chrome, Word, Excel, Google Dokümanlar, Gmail, Outlook, WhatsApp, Samsung Notes, parola yöneticileri gibi yaygın uygulamalar hazır listede (Android'de yalnızca yüklü olanlar gösterilir). Windows'ta program adları büyük/küçük harf farkı gözetmeden eşleşir.

**English**
- **Backspace now always deletes normally.** A separate key undoes an expansion (back to the short form): **Shift + Backspace** by default. In Word, Google Docs and browsers Shift+Backspace works like a normal delete, and it does not clash with Ctrl+Z. The undo key only acts right after an expansion; at any other time it does its normal job.
- Settings → "Undo an expansion": Shift + Backspace / custom key (e.g. F4) / Backspace (old behaviour) / Off.
- Settings → "Turn off per app": common apps such as Chrome, Word, Excel, Google Docs, Gmail, Outlook, WhatsApp, Samsung Notes and password managers are listed ready to switch off (on Android only installed ones are shown). On Windows, program names match regardless of letter case.

## 0.3.1

**Türkçe**
- Ayarlar → "Kısayol büyük harfle yazılınca" bölümüne yeni seçenek: **Metin olduğu gibi**. `Rp` + Space yazınca `Rapor` değil, kayıttaki gibi `rapor` yazılır. Diğer seçenekler: Genişlemesin / İlk harf büyük / İlk harf + tamamı büyük.
- "Nasıl kullanılır" rehberinde ve açıklama sayfasında daha genel örnekler (`rp` → rapor, `rpt` → report); örnek pakete bu kısayollar ve bir toplantı şablonu eklendi.

**English**
- New option in Settings → "When a shortcut is typed with capitals": **Text as saved**. Typing `Rpt` + Space gives `report` exactly as saved instead of `Report`. Other options: Don't expand / First letter capital / First letter + all caps.
- More general examples in the "How to use" guide and on the project page (`rp` → rapor, `rpt` → report); the sample pack now includes them plus a meeting template.

## 0.3.0 — ilk herkese açık sürüm / first public release

**Türkçe**
- Uygulamanın yeni adı **RadExpand**.
- Arayüz **Türkçe ve İngilizce**; dil ilk açılışta sorulur.
- Yeni **Ayarlar**:
  - Space / Enter / Tab görevleri ve özel genişletme tuşu;
  - kelime kuralları (kesme işareti, tire, eğik çizgi), büyük harf;
  - tema, renk, yazı boyutu;
  - yedek sayısı, senkron, güvenlik, sıfırlama.
- Uygulama içinde **Nasıl kullanılır** rehberi ve isteğe bağlı **örnek radyoloji paketi**.
- Şablonlarda birden fazla `$|$` (Tab ile sonraki alana geçiş), `{tarih}` / `{saat}` değişkenleri.
- Kısayol başına kullanım sayısı, "en çok kullanılan önce" sıralaması, "hiç kullanılmayanlar" filtresi.
- Sık kullanılan kelimeye benzeyen kısayollar için uyarı.
- Android:
  - bildirim panelinde aç/kapa kutucuğu;
  - klavye ayrılınca önceki klavyeye geçme seçeneği.
- Windows:
  - kurulum dosyası (.msi, yönetici izni gerekmez);
  - güncelleme kontrolü ve "İndir ve kur";
  - duraklat kısayolu, yazma hızı, uzun metni pano ile yapıştırma;
  - Espanso ya da eski MedExpand çalışıyorsa uyarı.

**English**
- The app is now called **RadExpand**.
- **Turkish and English** interface; the language is chosen at first launch.
- New **Settings**:
  - what Space / Enter / Tab do, plus a custom expand key;
  - word rules (apostrophe, hyphen, slash) and capitalisation;
  - theme, colour, text size;
  - backup count, sync, security, reset.
- In-app **How to use** guide and an optional **sample radiology pack**.
- Multiple `$|$` fields in templates (Tab jumps to the next one); `{date}` / `{time}` variables.
- Per-shortcut usage count, "most used first" sort and a "never used" filter.
- A warning when a shortcut looks like a common word.
- Android:
  - Quick Settings on/off tile;
  - option to switch back to the previous keyboard when the physical keyboard disconnects.
- Windows:
  - installer (.msi, no admin rights);
  - update check with "Download and install";
  - pause hotkey, typing speed, paste long texts via the clipboard;
  - a warning when Espanso or the old MedExpand is running.
