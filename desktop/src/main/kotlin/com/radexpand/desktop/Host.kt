package com.radexpand.desktop

import com.radexpand.core.undoCombo
import com.radexpand.core.searchCombo
import com.radexpand.core.Shortcut
import com.radexpand.core.ShortcutSearch
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.radexpand.core.DiagSink
import com.radexpand.core.EditorPort
import com.radexpand.core.EngineConfig
import com.radexpand.core.EngineObserver
import com.radexpand.core.ExpansionEngine
import com.radexpand.core.FieldInfo
import com.radexpand.core.KeyCombo
import com.radexpand.core.RadExpandData
import com.radexpand.core.TriggerKey
import com.radexpand.desktop.win.Injector
import com.radexpand.desktop.win.KeyboardHook
import com.radexpand.desktop.win.Vk
import com.radexpand.desktop.win.WinKeys
import com.radexpand.desktop.win.WinProcess
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.io.File
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import com.radexpand.core.tx

/** Motorun istedigi duzenlemeler; kancanin icinde degil, ayri is parcaciginda uygulanir. */
sealed interface Action {
    /** [bold]: metnin basindan kac karakter kalin (0 = duz). */
    data class Replace(val del: Int, val text: String, val back: Int, val bold: Int = 0) : Action
    data class Key(val key: TriggerKey) : Action
    data class Move(val delta: Int) : Action
}

/** Windows'ta editorun metni okunamaz: textBeforeCursor her zaman null (motor kendi tamponunu kullanir). */
private class RecordingPort : EditorPort {
    val actions = ArrayList<Action>()
    override fun textBeforeCursor(n: Int): CharSequence? = null
    override fun replaceBeforeCursor(deleteCount: Int, insert: CharSequence, cursorBack: Int, boldLength: Int): Boolean {
        actions += Action.Replace(deleteCount, insert.toString(), cursorBack, boldLength)
        return true
    }
    override fun sendKey(key: TriggerKey) {
        actions += Action.Key(key)
    }
    override fun moveCursor(delta: Int) {
        actions += Action.Move(delta)
    }
}

/** Bellekte tani kaydi (diske yazilmaz). Yazilan metin girmez. */
object DesktopDiag : DiagSink {
    /** Ayarlardan kapatilabilir. */
    @Volatile
    var enabled = true
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> get() = _lines

    @Synchronized
    override fun log(event: String) {
        if (!enabled) return
        _lines.value = (_lines.value + (fmt.format(Date()) + "  " + event)).takeLast(400)
    }

    fun clear() {
        _lines.value = emptyList()
    }
}

/** Uygulama (.exe) bazinda genisletme / geri alma sayilari + kisayol bazinda kullanim (yalnizca sayi). */
object DesktopStats : EngineObserver {
    data class S(val expansions: Int = 0, val undos: Int = 0)

    private val _m = MutableStateFlow<Map<String, S>>(emptyMap())
    val stats: StateFlow<Map<String, S>> get() = _m

    private val usageSer = MapSerializer(String.serializer(), Int.serializer())
    private val usageFile = File(DesktopStore.dir, "usage.json")
    private val _usage = MutableStateFlow(runCatching { Json.decodeFromString(usageSer, usageFile.readText()) }.getOrDefault(emptyMap()))
    val usage: StateFlow<Map<String, Int>> get() = _usage
    private val saver = Executors.newSingleThreadScheduledExecutor { Thread(it, "radexpand-usage").apply { isDaemon = true } }
    private var pending: ScheduledFuture<*>? = null

    override fun onExpansion(packageName: String, trigger: String) {
        _m.value = _m.value + (packageName to (_m.value[packageName] ?: S()).let { it.copy(expansions = it.expansions + 1) })
        _usage.value = _usage.value + (trigger to (_usage.value[trigger] ?: 0) + 1)
        scheduleSave()
    }

    override fun onUndo(packageName: String, trigger: String) {
        _m.value = _m.value + (packageName to (_m.value[packageName] ?: S()).let { it.copy(undos = it.undos + 1) })
        _usage.value[trigger]?.let { n -> _usage.value = _usage.value + (trigger to maxOf(0, n - 1)) }
        scheduleSave()
    }

    fun resetUsage() {
        _usage.value = emptyMap()
        scheduleSave()
    }

    @Synchronized
    private fun scheduleSave() {
        pending?.cancel(false)
        pending = saver.schedule({ runCatching { usageFile.writeText(Json.encodeToString(usageSer, _usage.value)) } }, 3, TimeUnit.SECONDS)
    }
}

/**
 * Kanca <-> motor <-> SendInput baglantisi.
 *
 * Siralama garantisi: RadExpand metin yazarken (injecting) gelen fiziksel tuslar YUTULUR ve kuyruga
 * alinir; yazma bitince sirayla motordan gecirilip uygulamaya tekrar gonderilir. Boylece hizli yazarken
 * karakter kaybolmaz ve sira karismaz.
 */
object Host {
    private const val OWN_APP = "RadExpand"
    private const val GAME_POLL_MS = 1500L
    private const val GAME_RECHECK_MS = 3000L
    private val lock = Any()
    private lateinit var engine: ExpansionEngine
    private val port = RecordingPort()
    private val swallowedUp = HashSet<Int>()
    private val queue = ArrayDeque<IntArray>() // [vk, scan, flags, down(1/0)]
    private var injecting = false
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "radexpand-inject").apply { isDaemon = true } }
    private var lastHwnd: Any? = null
    private var ownWindow = false
    private val ownPid = WinProcess.ownPid()
    private var baseConfig = EngineConfig()
    @Volatile
    private var settings = com.radexpand.core.AppSettings()
    private var specialCombo: KeyCombo? = null
    private var undoCombo: KeyCombo? = null
    private var searchCombo: KeyCombo? = null

    /**
     * Kisayol arama paneli (Alt+Space). Pencere odak ALMAZ (Windows arka plandaki programin odak almasina
     * cogu zaman izin vermez); panel acikken tuslar klavye kancasindan buraya gelir, yazilan programa gitmez.
     * [target]: secilen metnin yazilacagi pencere (odak zaten onda kalir).
     */
    data class SearchState(
        val target: WinDef.HWND?,
        val exe: String,
        val shortcuts: List<Shortcut>,
        val query: String = "",
        val selected: Int = 0,
        val results: List<Shortcut> = emptyList(),
    )

    private val _search = MutableStateFlow<SearchState?>(null)
    val search: StateFlow<SearchState?> get() = _search

    /** Kelime onerisi kutusu: oneriler ve yazi imlecinin ekran konumu (piksel). */
    data class SuggestionState(val words: List<String>, val x: Int, val y: Int, val next: Int = 0)

    private val _suggestion = MutableStateFlow<SuggestionState?>(null)
    val suggestion: StateFlow<SuggestionState?> get() = _suggestion

    /** Ogrenilen kelimeler (bellekte); duzenli araliklarla veri dosyasina yazilir. */
    val learner = com.radexpand.core.WordLearner()
    private var suggesterKey: Any? = null
    private val flusher = Executors.newSingleThreadScheduledExecutor { Thread(it, "radexpand-words").apply { isDaemon = true } }
    private var pauseCombo: KeyCombo? = null
    private var hook: KeyboardHook? = null

    /** Ayarlarda "tusa bas" ile tus atanirken: bir sonraki tus buraya gelir (uygulamaya gitmez). */
    @Volatile
    var captureKey: ((KeyCombo, String) -> Unit)? = null

    var paused by mutableStateOf(false)

    /** Test ekrani acikken RadExpand kendi penceresinde de genisletir (duzenleme ekranlarinda genisletmez). */
    @Volatile
    var testScreenActive = false

    private val _recentApps = MutableStateFlow<List<String>>(emptyList())
    val recentApps: StateFlow<List<String>> get() = _recentApps

    val hookActive: Boolean get() = gameMode || hook?.isActive == true

    /** On planda oyun var: kancalar kaldirildi, RadExpand hicbir tusu gormez. Oyundan cikinca kendiliginden kapanir. */
    var gameMode by mutableStateOf(false)
        private set

    @Volatile
    private var lastGameCheck = 0L

    @Volatile
    private var stopped = false

    fun start(store: DesktopStore) {
        val d = store.data.value
        engine = ExpansionEngine(d.buildIndex(), d.settings.toEngineConfig(), DesktopDiag)
        engine.observer = DesktopStats
        learner.mergeFrom(d.words, d.wordsClearedAt)
        engine.onWordCompleted = { w -> if (settings.learnWords) learner.learn(w, System.currentTimeMillis()) }
        engine.onSuggestions = { list, _, next ->
            _suggestion.value = if (list.isEmpty()) null else WinProcess.caretScreenPos()?.let { (x, y) -> SuggestionState(list, x, y, next) }
        }
        flusher.scheduleWithFixedDelay({ runCatching { flushWords() } }, 60, 60, java.util.concurrent.TimeUnit.SECONDS)
        apply(d)
        store.addListener { nd -> synchronized(lock) { apply(nd) } }
        startHook()
        DesktopDiag.log(tx("RadExpand başladı", "RadExpand started") + " (${d.buildIndex().size})")
    }

    fun stop() {
        stopped = true
        runCatching { flushWords() }
        synchronized(lock) { hook?.stop() }
    }

    private fun startHook() {
        hook = KeyboardHook(::onKey, ::onMouseDown).also { it.start() }
    }

    /** Kanca icinde beklememek icin oyun denetimi arka planda yapilir. */
    private fun scheduleGameCheck() {
        if (!settings.pauseInGames) return
        lastGameCheck = System.currentTimeMillis()
        flusher.execute { runCatching { if (!gameMode && settings.pauseInGames && GameDetect.foregroundIsGame()) enterGame() } }
    }

    private fun enterGame() {
        synchronized(lock) {
            if (stopped || gameMode) return
            gameMode = true
            hook?.stop()
            hook = null
            swallowedUp.clear()
            engine.onExternalCursorMove()
            _search.value = null
            _suggestion.value = null
        }
        DesktopDiag.log(tx("OYUN algılandı → pasif", "GAME detected → inactive"))
        flusher.schedule(::pollGame, GAME_POLL_MS, TimeUnit.MILLISECONDS)
    }

    /** Yalnizca oyun modundayken calisir: oyun on plandan cikinca kancalari geri kurar. */
    private fun pollGame() {
        val still = settings.pauseInGames && runCatching { GameDetect.foregroundIsGame() }.getOrDefault(false)
        if (still) {
            flusher.schedule(::pollGame, GAME_POLL_MS, TimeUnit.MILLISECONDS)
            return
        }
        synchronized(lock) {
            if (stopped) return
            lastHwnd = null
            startHook()
            gameMode = false
        }
        DesktopDiag.log(tx("OYUNDAN çıkıldı → etkin", "GAME left → active"))
    }

    /** Ogrenilen kelimeleri (degistiyse) veri dosyasina yaz; senkron ve Drive'a gonderme bunu tasir. */
    fun flushWords() {
        if (!learner.dirty) return
        val words = learner.snapshot()
        DesktopStore.update { it.copy(words = words, wordsClearedAt = maxOf(it.wordsClearedAt, learner.clearedAt)) }
    }

    private fun apply(d: RadExpandData) {
        settings = d.settings
        specialCombo = KeyCombo.parse(d.settings.specialKey)
        undoCombo = d.settings.undoCombo(Vk.BACK)
        searchCombo = d.settings.searchCombo(Vk.SPACE)
        pauseCombo = KeyCombo.parse(d.settings.pauseHotkey)
        DesktopDiag.enabled = d.settings.diagnosticsEnabled
        // .exe adlari buyuk/kucuk harf farki gozetmeden karsilastirilir
        baseConfig = d.settings.toEngineConfig().let { c -> c.copy(disabledPackages = c.disabledPackages.map { it.lowercase() }.toSet(), blindPackages = c.blindPackages.map { it.lowercase() }.toSet()) }
        engine.index = d.buildIndex()
        engine.config = effectiveConfig()
        learner.mergeFrom(d.words, d.wordsClearedAt)
        // Oneri kaynaklari yalnizca ilgili ayar ya da kisayol metinleri degisince yeniden kurulur.
        val s = d.settings
        val general = s.suggestGeneralList && com.radexpand.core.Lang.defaultFor(s.language) == "tr"
        val texts = d.active.filter { it.enabled }.map { it.replacement }
        val key = Triple(general, s.suggestMedicalList, texts.hashCode())
        if (key != suggesterKey) {
            suggesterKey = key
            engine.suggester = com.radexpand.core.Suggester(
                if (general) com.radexpand.core.WordLists.turkishGeneral else emptyList(),
                if (s.suggestMedicalList) com.radexpand.core.WordLists.turkishMedical + com.radexpand.core.WordLists.englishMedical else emptyList(),
                com.radexpand.core.Suggester.wordsOf(texts),
                learner,
            )
        }
    }

    private fun effectiveConfig() = if (ownWindow && !testScreenActive) baseConfig.copy(enabled = false) else baseConfig

    // ------------------------------------------------------------------ kanca geri cagrilari

    private fun onKey(vk: Int, scan: Int, flags: Int, down: Boolean, ours: Boolean): Boolean {
        if (ours) return false
        synchronized(lock) {
            if (injecting) {
                queue.addLast(intArrayOf(vk, scan, flags, if (down) 1 else 0))
                return true
            }
            val (consumed, actions) = decide(vk, scan, down)
            if (actions.isNotEmpty()) {
                injecting = true
                worker.execute { runActions(actions) }
            }
            return consumed
        }
    }

    private fun onMouseDown() {
        val overOwn = WinProcess.cursorOverPid(ownPid)
        synchronized(lock) {
            // RadExpand'in kendi kutularina (oneri, arama) tiklama yazinin yerini degistirmez.
            if (::engine.isInitialized && !overOwn) engine.onExternalCursorMove()
            // Panel acikken baska bir yere tiklanirsa paneli kapat (panelin kendisine tiklama secim icindir).
            if (_search.value != null && !overOwn) {
                _search.value = null
                DesktopDiag.log("ARAMA paneli kapandı (tıklama)")
            }
        }
    }

    /** lock icinde cagrilir. */
    private fun decide(vk: Int, scan: Int, down: Boolean): Pair<Boolean, List<Action>> {
        if (!down) return swallowedUp.remove(vk) to emptyList()
        if (vk in swallowedUp) return true to emptyList() // yutulan tusun basili tutma tekrari
        // Ayarlarda tus atama
        captureKey?.let { cb ->
            if (vk !in Vk.MODIFIERS) {
                captureKey = null
                swallowedUp += vk
                val combo = KeyCombo(vk, WinKeys.mods())
                cb(combo, WinKeys.label(combo))
                return true to emptyList()
            }
        }
        // Genel duraklat / devam kisayolu
        if (WinKeys.isCombo(vk, pauseCombo)) {
            paused = !paused
            swallowedUp += vk
            DesktopDiag.log(if (paused) tx("DURAKLATILDI (kısayol)", "PAUSED (hotkey)") else tx("DEVAM (kısayol)", "RESUMED (hotkey)"))
            return true to emptyList()
        }
        // Arama paneli acikken tuslar panele gider.
        _search.value?.let { st -> return searchKey(st, vk, scan) }
        checkForeground()
        if (paused) return false to emptyList()
        // Kisayol arama paneli (varsayilan Alt+Space). RadExpand'in kendi penceresinde ve kapali programlarda acilmaz.
        if (WinKeys.isCombo(vk, searchCombo) && engine.config.enabled && !ownWindow) {
            val (hwnd, exe) = WinProcess.foreground()
            if (exe.lowercase() !in baseConfig.disabledPackages) {
                swallowedUp += vk
                // Alt tek basina birakilinca Word vb. menu kisayollarini acmasin: atanmamis bir tus (0xE8) araya girer.
                worker.execute { Injector.send(Injector.tap(0xE8)) }
                val all = engine.index.byTrigger.values.toList()
                _search.value = SearchState(hwnd, exe.lowercase(), all, results = ShortcutSearch.find(all, "", DesktopStats.usage.value))
                DesktopDiag.log("ARAMA paneli açıldı")
                return true to emptyList()
            }
        }
        val base = if (WinKeys.isCombo(vk, specialCombo)) com.radexpand.core.KeyInput.Trigger(TriggerKey.SPECIAL) else WinKeys.map(vk, scan)
        // Geri alma tusu (varsayilan Shift+Backspace): genisletme yoksa normal tus olarak islenir.
        val key = if (WinKeys.isCombo(vk, undoCombo)) com.radexpand.core.KeyInput.Undo(base) else base
        port.actions.clear()
        val consumed = engine.onKey(key, port)
        if (consumed) swallowedUp += vk
        return consumed to port.actions.toList()
    }

    private fun checkForeground() {
        val (hwnd, exeRaw) = WinProcess.foreground()
        val exe = exeRaw.lowercase()
        if (hwnd != lastHwnd || System.currentTimeMillis() - lastGameCheck > GAME_RECHECK_MS) scheduleGameCheck()
        if (hwnd == lastHwnd) {
            val want = effectiveConfig()
            if (engine.config != want) engine.config = want
            return
        }
        lastHwnd = hwnd
        ownWindow = WinProcess.pidOf(hwnd) == ownPid
        val name = if (ownWindow) OWN_APP else exe
        if (!ownWindow && exe != "?") _recentApps.value = (listOf(exe) + _recentApps.value.filter { it != exe }).take(20)
        engine.config = effectiveConfig()
        engine.onStartInput(FieldInfo(name, isPassword = false, isNullType = false, multiLine = true, inputTypeHex = "win"), -1, -1)
    }

    private fun runActions(first: List<Action>) {
        perform(first)
        while (true) {
            val k: IntArray
            val decision: Pair<Boolean, List<Action>>
            synchronized(lock) {
                val n = queue.removeFirstOrNull()
                if (n == null) {
                    injecting = false
                    return
                }
                k = n
                decision = decide(k[0], k[1], k[3] == 1)
            }
            if (decision.first) perform(decision.second)
            else Injector.replay(k[0], k[1], up = k[3] == 0, extended = (k[2] and 0x01) != 0)
        }
    }

    /** lock icinde: panel acikken gelen tus. Harfler aramaya yazilir; ↑↓ secer; Enter/Tab yazdirir; Esc kapatir. */
    private fun searchKey(st: SearchState, vk: Int, scan: Int): Pair<Boolean, List<Action>> {
        if (vk in Vk.MODIFIERS) return false to emptyList()
        val mods = WinKeys.mods()
        if (mods and (KeyCombo.CTRL or KeyCombo.ALT or KeyCombo.META) != 0) {
            // Alt+Space tekrar: kapat. Alt+Tab, Ctrl+..., Win+...: paneli kapat, tus normal isini yapsin.
            _search.value = null
            if (WinKeys.isCombo(vk, searchCombo)) {
                swallowedUp += vk
                return true to emptyList()
            }
            return false to emptyList()
        }
        swallowedUp += vk
        fun moveTo(i: Int) {
            _search.value = st.copy(selected = i.coerceIn(0, (st.results.size - 1).coerceAtLeast(0)))
        }
        fun setQuery(q: String) {
            _search.value = st.copy(query = q, selected = 0, results = ShortcutSearch.find(st.shortcuts, q, DesktopStats.usage.value))
        }
        when (vk) {
            0x1B -> { // Esc
                _search.value = null
                DesktopDiag.log("ARAMA paneli kapandı (Esc)")
            }
            Vk.RETURN, Vk.TAB -> {
                _search.value = null
                val s = st.results.getOrNull(st.selected) ?: return true to emptyList()
                return true to searchOutput(st, s)
            }
            0x26 -> moveTo(st.selected - 1) // yukari
            0x28 -> moveTo(st.selected + 1) // asagi
            0x21 -> moveTo(st.selected - 8) // Page Up
            0x22 -> moveTo(st.selected + 8) // Page Down
            Vk.BACK -> if (st.query.isNotEmpty()) setQuery(st.query.dropLast(1))
            else -> when (val k = WinKeys.map(vk, scan)) {
                is com.radexpand.core.KeyInput.Typed -> if (st.query.length < 60) setQuery(st.query + k.ch)
                is com.radexpand.core.KeyInput.Trigger -> if (k.key == TriggerKey.SPACE && st.query.isNotEmpty()) setQuery(st.query + " ")
                else -> Unit
            }
        }
        return true to emptyList()
    }

    /** lock icinde: secilen kisayolun yazilacak metni. */
    private fun searchOutput(st: SearchState, s: Shortcut): List<Action> {
        val (text, back) = ShortcutSearch.output(s)
        engine.onExternalCursorMove()
        DesktopStats.onExpansion(st.exe, s.trigger)
        DesktopDiag.log("ARAMA ile yazıldı '${s.trigger}'")
        return listOf(Action.Replace(0, text, back, if (s.bold) text.length else 0))
    }

    /** Oneri kutusunda tiklanan kelimeyi yaz. */
    fun acceptSuggestionAt(index: Int) {
        val actions: List<Action>
        synchronized(lock) {
            val w = _suggestion.value?.words?.getOrNull(index) ?: return
            port.actions.clear()
            if (!engine.acceptSuggestion(w, port)) return
            actions = port.actions.toList()
            injecting = true
        }
        worker.execute { runActions(actions) }
    }

    /** Paneli kapat (ornegin pencere kapatilirsa). */
    fun closeSearch() {
        synchronized(lock) { _search.value = null }
    }

    /** Panelde fareyle tiklanan satiri yaz. Tiklama odagi panele aldiysa once eski pencereye donulur. */
    fun pickSearchAt(index: Int) {
        val actions: List<Action>
        val st: SearchState
        synchronized(lock) {
            st = _search.value ?: return
            val s = st.results.getOrNull(index) ?: return
            _search.value = null
            actions = searchOutput(st, s)
        }
        worker.execute {
            val t = st.target
            if (t != null && User32.INSTANCE.GetForegroundWindow() != t) {
                User32.INSTANCE.SetForegroundWindow(t)
                Thread.sleep(150)
            }
            synchronized(lock) { injecting = true }
            runActions(actions)
        }
    }

    /** Hata olsa bile kuyruk islemeye devam eder; yoksa klavye kilitli kalirdi. */
    private fun perform(actions: List<Action>) {
        runCatching { performUnsafe(actions) }.onFailure { DesktopDiag.log("HATA: yazma ${it.javaClass.simpleName}") }
    }

    private fun performUnsafe(actions: List<Action>) {
        val s = settings
        val delay = s.typingDelayMs.coerceIn(0, 200)
        for (a in actions) {
            when (a) {
                is Action.Replace -> {
                    Injector.send(Injector.backspaces(a.del), delay)
                    val exe = if (a.bold > 0) WinProcess.foreground().second.lowercase() else ""
                    val html = if (a.bold > 0 && exe in BoldText.htmlPrograms) BoldText.html(a.text, a.bold) else null
                    val long = s.pasteLongerThan > 0 && a.text.length > s.pasteLongerThan
                    // Pano kullanilamazsa metin yine de yazilir.
                    val pasted = (html != null || long) && Injector.paste(a.text, html)
                    if (!pasted) Injector.send(Injector.text(a.text), delay)
                    Injector.send(Injector.lefts(a.back), delay)
                    // Word: metin her zamanki gibi yazilir, sonra yalnizca o parca kalin yapilir (yazi tipi degismez).
                    if (exe == BoldText.WORD) DesktopDiag.log("KALIN (Word): " + BoldText.applyInWord(a.text, a.bold, a.back))
                }
                is Action.Key -> Injector.send(Injector.tap(if (a.key == TriggerKey.TAB) Vk.TAB else Vk.RETURN), delay)
                is Action.Move -> Injector.send(if (a.delta > 0) Injector.rights(a.delta) else Injector.lefts(-a.delta), delay)
            }
        }
    }
}
