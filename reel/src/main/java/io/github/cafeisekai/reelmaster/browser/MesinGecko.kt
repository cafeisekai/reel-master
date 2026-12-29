package io.github.cafeisekai.reelmaster.browser

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.edit
import io.github.cafeisekai.reelmaster.Reel
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.Autocomplete
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PromptDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate.ChoicePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse

private const val UBLOCK = "uBlock0@raymondhill.net"
private const val JEMBATAN = "jembatan@reelmaster"
private const val SEHARI = 24 * 3600_000L

/** Firefox (GeckoView). Semua fungsinya dipanggil dari thread utama. */
object MesinGecko : MesinWeb {
    private var runtime: GeckoRuntime? = null
    private val sesi = HashMap<Int, GeckoSession>()
    private var ublock: WebExtension? = null
    private var port: WebExtension.Port? = null
    private val menunggu = HashMap<Int, CompletableDeferred<String>>()
    private val nomor = AtomicInteger()
    private var jendelaPerisai: GeckoSession? = null
    private var tampak: TabWeb? = null
    private var layar: GeckoView? = null
    /** Tab yang alamatnya sudah diserahkan ke Firefox. Sesi yang terbuka saja belum tentu: tampilan membukanya kosong. */
    private val dimuat = HashSet<Int>()

    private fun mesin(): GeckoRuntime = runtime ?: GeckoRuntime.create(
        Reel.app,
        GeckoRuntimeSettings.Builder().aboutConfigEnabled(false).consoleOutput(false).remoteDebuggingEnabled(false)
            .preferredColorScheme(GeckoRuntimeSettings.COLOR_SCHEME_DARK).loginAutofillEnabled(false).build(),
    ).also {
        runtime = it
        it.autocompleteStorageDelegate = object : Autocomplete.StorageDelegate {
            override fun onLoginFetch(domain: String) = GeckoResult.fromValue(SimpananSandi.untuk(domain).map(::entri).toTypedArray())
            override fun onLoginFetch() = GeckoResult.fromValue(SimpananSandi.semua.map(::entri).toTypedArray())
        }
        pasangEkstensi(it.webExtensionController)
    }

    /** Tanpa keterangan formulir (ditambah sendiri oleh pemakai), berlaku untuk semua formulir di situs itu. */
    private fun entri(s: SandiWeb) = Autocomplete.LoginEntry.Builder().guid(s.id).origin(s.asal).username(s.nama).password(s.sandi)
        .formActionOrigin(s.aksi ?: if (s.realm == null) "" else null).httpRealm(s.realm).build()

    // ---------- ekstensi ----------

    private fun pasangEkstensi(c: WebExtensionController) {
        c.setPromptDelegate(object : WebExtensionController.PromptDelegate {
            override fun onInstallPromptRequest(e: WebExtension, izin: Array<String>, asal: Array<String>, data: Array<String>) =
                GeckoResult.fromValue(WebExtension.PermissionPromptResponse(e.id == UBLOCK, false, false))

            override fun onUpdatePrompt(e: WebExtension, izin: Array<String>, asal: Array<String>, data: Array<String>): GeckoResult<AllowOrDeny> =
                if (e.id == UBLOCK) GeckoResult.allow() else GeckoResult.deny()
        })
        c.ensureBuiltIn("resource://android/assets/browser/jembatan/", JEMBATAN).accept({ e ->
            e?.setMessageDelegate(object : WebExtension.MessageDelegate {
                override fun onConnect(p: WebExtension.Port) {
                    port = p
                    p.setDelegate(object : WebExtension.PortDelegate {
                        override fun onPortMessage(pesan: Any, p: WebExtension.Port) {
                            val o = pesan as? JSONObject ?: return
                            menunggu.remove(o.optInt("id"))?.complete(o.optString("kuki"))
                        }

                        override fun onDisconnect(p: WebExtension.Port) {
                            if (port === p) port = null
                        }
                    })
                }
            }, "reel")
        }, {})
        c.list().accept({ ada ->
            val terpasang = ada.orEmpty().firstOrNull { it.id == UBLOCK }
            if (terpasang != null) {
                pakaiUblock(terpasang)
                perbaruiUblock(c, terpasang)
            } else c.install("resource://android/assets/browser/ublock.xpi").accept({ it?.let(::pakaiUblock) }, ::gagalUblock)
        }, ::gagalUblock)
    }

    private fun gagalUblock(e: Throwable?) {
        KeadaanBrowser.galatPerisai = "uBlock Origin gagal dipasang" + ((e as? WebExtension.InstallException)?.let { " (kode ${it.code})" } ?: "")
    }

    private fun pakaiUblock(e: WebExtension) {
        ublock = e
        KeadaanBrowser.perisaiSiap = true
        KeadaanBrowser.galatPerisai = null
        e.setActionDelegate(aksi)
        e.setTabDelegate(object : WebExtension.TabDelegate {
            override fun onNewTab(sumber: WebExtension, rincian: WebExtension.CreateTabDetails) = GeckoResult.fromValue(sesiFirefox(KeadaanBrowser.tabBaru(anak = true)))
            override fun onOpenOptionsPage(sumber: WebExtension) = setelanPerisai()
        })
        sesi.forEach { (_, s) -> s.webExtensionController.setActionDelegate(e, aksi) }
    }

    /** Daftar blokirnya diperbarui uBlock sendiri; ini untuk versi ekstensinya, paling sering sekali sehari. */
    private fun perbaruiUblock(c: WebExtensionController, e: WebExtension) {
        val sp = Reel.app.getSharedPreferences("reel_browser", Context.MODE_PRIVATE)
        val kini = System.currentTimeMillis()
        if (kini - sp.getLong("ublock_dicek", 0) < SEHARI) return
        sp.edit { putLong("ublock_dicek", kini) }
        c.update(e).accept({ it?.let(::pakaiUblock) }, {})
    }

    private val aksi = object : WebExtension.ActionDelegate {
        override fun onBrowserAction(e: WebExtension, s: GeckoSession?, a: WebExtension.Action) {
            if (s == null) {
                aksiUmum = a
                return
            }
            val tab = KeadaanBrowser.tabs.firstOrNull { sesi[it.id] === s } ?: return
            tab.diblokir = a.badgeText.orEmpty()
            aksiTab[tab.id] = a
        }

        override fun onTogglePopup(e: WebExtension, a: WebExtension.Action) = bukaJendela()
        override fun onOpenPopup(e: WebExtension, a: WebExtension.Action) = bukaJendela()
    }
    private val aksiTab = HashMap<Int, WebExtension.Action>()
    private var aksiUmum: WebExtension.Action? = null

    private fun bukaJendela(): GeckoResult<GeckoSession> {
        jendelaPerisai?.close()
        val s = GeckoSession()
        s.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onCloseRequest(s: GeckoSession) { KeadaanBrowser.perisai = false }
        }
        s.open(mesin())
        jendelaPerisai = s
        KeadaanBrowser.perisai = true
        return GeckoResult.fromValue(s)
    }

    override fun bukaPerisai(tab: TabWeb) {
        val a = aksiTab[tab.id] ?: aksiUmum
        if (a == null) return KeadaanBrowser.beriTahu(KeadaanBrowser.galatPerisai ?: "uBlock Origin belum siap, coba sebentar lagi")
        tandaiAktif(tab)
        a.click()
        // Kalau Firefox tidak menjawab, buka halaman jendelanya langsung.
        Reel.lingkup.launch(Dispatchers.Main) {
            delay(1200)
            if (KeadaanBrowser.perisai || KeadaanBrowser.aktif !== tab) return@launch
            val alamat = alamatUblock() ?: return@launch
            bukaJendela().accept { it?.loadUri(alamat + "popup-fenix.html") }
        }
    }

    /** Ditanyakan ulang setiap kali: alamat yang dicatat saat aplikasi dibuka masih kosong karena ekstensinya belum selesai dimulai. */
    private suspend fun alamatUblock(): String? =
        mesin().webExtensionController.list().tunggu().orEmpty().firstOrNull { it.id == UBLOCK }?.metaData?.baseUrl?.takeIf { it.isNotEmpty() }

    override fun setelanPerisai() {
        Reel.lingkup.launch(Dispatchers.Main) {
            val alamat = alamatUblock() ?: return@launch KeadaanBrowser.beriTahu("uBlock Origin belum siap, coba sebentar lagi")
            val t = KeadaanBrowser.tabBaru(anak = true)
            t.url = alamat + "dashboard.html"
            buka(t, t.url)
        }
    }

    // ---------- tab ----------

    private fun sesiBaru(tab: TabWeb): GeckoSession {
        val s = GeckoSession(GeckoSessionSettings.Builder().suspendMediaWhenInactive(true).build())
        aturMode(s, tab)
        val t = Pendengar(tab)
        s.contentDelegate = t
        s.navigationDelegate = t
        s.progressDelegate = t
        s.promptDelegate = t
        ublock?.let { s.webExtensionController.setActionDelegate(it, aksi) }
        sesi[tab.id] = s
        return s
    }

    /** Dibuka dan dimuat oleh Firefox sendiri. */
    private fun sesiFirefox(tab: TabWeb): GeckoSession {
        dimuat += tab.id
        return sesiBaru(tab)
    }

    private fun sesiTerbuka(tab: TabWeb): GeckoSession {
        val m = mesin()
        val s = sesi[tab.id] ?: sesiBaru(tab)
        if (!s.isOpen) s.open(m)
        return s
    }

    override fun buka(tab: TabWeb, url: String) {
        dimuat += tab.id
        sesiTerbuka(tab).loadUri(url)
        tandaiAktif(tab)
    }

    /** Tab dari pemakaian sebelumnya, atau yang berhenti sendiri, dimuat saat pertama dilihat. */
    private fun pastikanDimuat(tab: TabWeb) {
        if (tab.url.isNotEmpty() && tab.galat == null && tab.id !in dimuat) buka(tab, tab.url)
    }

    /** uBlock perlu tahu tab mana yang sedang dilihat. Sesi tab baru dibuka belakangan oleh Firefox, jadi ini diulang tiap halaman mulai dimuat. */
    private fun tandaiAktif(tab: TabWeb) {
        if (tampak !== tab) return
        sesi[tab.id]?.takeIf { it.isOpen }?.let {
            it.setActive(true)
            runtime?.webExtensionController?.setTabActive(it, true)
        }
    }

    override fun muatUlang(tab: TabWeb) {
        tab.galat = null
        val s = sesi[tab.id]
        if (s == null || !s.isOpen || tab.id !in dimuat) { if (tab.url.isNotEmpty()) buka(tab, tab.url) } else s.reload()
    }

    override fun berhenti(tab: TabWeb) { sesi[tab.id]?.stop() }
    override fun mundur(tab: TabWeb) { sesi[tab.id]?.goBack() }
    override fun maju(tab: TabWeb) { sesi[tab.id]?.goForward() }
    override fun keluarLayarPenuh(tab: TabWeb) { sesi[tab.id]?.exitFullScreen() }

    override fun tutup(tab: TabWeb) {
        aksiTab.remove(tab.id)
        dimuat -= tab.id
        sesi.remove(tab.id)?.close()
        if (tampak === tab) tampak = null
    }

    private fun aturMode(s: GeckoSession, tab: TabWeb) {
        s.settings.userAgentMode = if (tab.desktop) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        s.settings.viewportMode = if (tab.desktop) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
    }

    override fun modeDesktop(tab: TabWeb) {
        sesi[tab.id]?.let { aturMode(it, tab) }
        muatUlang(tab)
    }

    override fun tampilkan(tab: TabWeb?) {
        if (tampak !== tab) tampak?.let { lama ->
            sesi[lama.id]?.takeIf { it.isOpen }?.let {
                it.setActive(false)
                runtime?.webExtensionController?.setTabActive(it, false)
            }
        }
        tampak = tab
        if (tab == null) return
        mesin() // disiapkan sejak browser dibuka, supaya uBlock sudah terpasang sebelum halaman pertama
        pastikanDimuat(tab)
        tandaiAktif(tab)
    }

    // ---------- cookie ----------

    override suspend fun kuki(url: String): String {
        val p = port ?: return ""
        val id = nomor.incrementAndGet()
        val janji = CompletableDeferred<String>()
        menunggu[id] = janji
        p.postMessage(JSONObject().put("id", id).put("url", url))
        return withTimeoutOrNull(3_000) { janji.await() }.orEmpty().also { menunggu.remove(id) }
    }

    override suspend fun ua(tab: TabWeb): String = sesi[tab.id]?.takeIf { it.isOpen }?.userAgent?.tunggu() ?: GeckoSession.getDefaultUserAgent()

    override suspend fun hapusData() {
        mesin().storageController.clearData(StorageController.ClearFlags.ALL).tunggu()
    }

    private suspend fun <T> GeckoResult<T>.tunggu(): T? = suspendCancellableCoroutine { c ->
        accept({ if (c.isActive) c.resume(it) }, { if (c.isActive) c.resume(null) })
    }

    // ---------- tampilan ----------

    @Composable
    override fun Halaman(tab: TabWeb, modifier: Modifier) = AndroidView(
        { GeckoView(it).apply { setAutofillEnabled(false) } }, modifier,
        onRelease = {
            it.releaseSession()
            if (layar === it) layar = null
        },
        update = { v ->
            layar = v
            val s = sesiTerbuka(tab)
            if (v.session !== s) {
                v.releaseSession()
                v.setSession(s)
            }
            pastikanDimuat(tab)
        },
    )

    override suspend fun potret(tab: TabWeb): Boolean {
        val v = layar ?: return false
        if (tampak !== tab || v.session == null || v.session !== sesi[tab.id]) return false
        val asli = try {
            withTimeoutOrNull(1_000) { v.capturePixels().tunggu() }
        } catch (_: IllegalStateException) {
            null // belum siap menggambar
        } ?: return false
        val b = withContext(Dispatchers.Default) { if (polos(asli)) null else asli.copy(Bitmap.Config.RGB_565, false).also { asli.recycle() } } ?: return false
        KeadaanBrowser.simpanPotret(tab, b.asImageBitmap())
        return true
    }

    /** Satu warna saja: halamannya belum tergambar. */
    private fun polos(b: Bitmap): Boolean {
        val awal = b.getPixel(0, 0)
        for (y in 0 until 40) for (x in 0 until 20) if (b.getPixel(b.width * x / 20, b.height * y / 40) != awal) return false
        return true
    }

    @Composable
    override fun Perisai(modifier: Modifier) = AndroidView(
        { k -> GeckoView(k).apply { setViewBackend(GeckoView.BACKEND_TEXTURE_VIEW) } }, modifier,
        onRelease = {
            it.releaseSession()
            jendelaPerisai?.close()
            jendelaPerisai = null
        },
        update = { v -> jendelaPerisai?.let { s -> if (v.session !== s) { v.releaseSession(); v.setSession(s) } } },
    )

    // ---------- pendengar satu tab ----------

    private class Pendengar(val tab: TabWeb) :
        GeckoSession.ContentDelegate, GeckoSession.NavigationDelegate, GeckoSession.ProgressDelegate, PromptDelegate {
        override fun onTitleChange(s: GeckoSession, judul: String?) { tab.judul = judul.orEmpty() }

        override fun onFullScreen(s: GeckoSession, penuh: Boolean) { if (KeadaanBrowser.aktif === tab) KeadaanBrowser.layarPenuh = penuh }

        override fun onCloseRequest(s: GeckoSession) { if (tab.anak) KeadaanBrowser.tutup(tab) }

        override fun onContextMenu(s: GeckoSession, x: Int, y: Int, e: GeckoSession.ContentDelegate.ContextElement) {
            val http = { u: String? -> u?.takeIf { it.startsWith("http") } }
            val link = http(e.linkUri)
            val media = http(e.srcUri)
            if (link != null || media != null) KeadaanBrowser.tekanan = Tekanan(link, media, (e.linkText ?: e.title ?: e.altText).orEmpty().trim())
        }

        override fun onExternalResponse(s: GeckoSession, r: WebResponse) {
            fun kepala(nama: String) = r.headers.entries.firstOrNull { it.key.equals(nama, true) }?.value
            // HP tidak ikut mengunduh: sambungannya langsung ditutup. Firefox menahan alirannya sampai ada yang membaca,
            // dan aliran yang masih ditahan tidak ikut putus saat ditutup. Jadi baca satu byte dulu.
            Reel.lingkup.launch(Dispatchers.IO) {
                r.setReadTimeoutMillis(10_000)
                runCatching { r.body?.read() }
                runCatching { r.body?.close() }
            }
            KeadaanBrowser.tangkap(r.uri, namaBerkas(r.uri, kepala("Content-Disposition")), kepala("Content-Length")?.trim()?.toLongOrNull() ?: 0, true, tab)
        }

        override fun onCrash(s: GeckoSession) = mati()
        override fun onKill(s: GeckoSession) = mati()

        private fun mati() {
            sesi.remove(tab.id)?.close()
            dimuat -= tab.id
            aksiTab.remove(tab.id)
            tab.progres = 100
            tab.bisaMundur = false
            tab.bisaMaju = false
            tab.galat = "Halaman ini berhenti sendiri, biasanya karena RAM penuh."
        }

        override fun onLocationChange(s: GeckoSession, url: String?, izin: MutableList<GeckoSession.PermissionDelegate.ContentPermission>, diketuk: Boolean) {
            val u = url.orEmpty()
            if (u == "about:blank") return
            KeadaanBrowser.sampai(tab, u)
        }

        override fun onCanGoBack(s: GeckoSession, bisa: Boolean) { tab.bisaMundur = bisa }
        override fun onCanGoForward(s: GeckoSession, bisa: Boolean) { tab.bisaMaju = bisa }

        /** Link pembuka aplikasi lain (intent:, market:) diabaikan; itu cara iklan melompat keluar. */
        override fun onLoadRequest(s: GeckoSession, r: GeckoSession.NavigationDelegate.LoadRequest): GeckoResult<AllowOrDeny> =
            if (Regex("(?i)(https?|about|blob|data|javascript|moz-extension|view-source):.*", RegexOption.DOT_MATCHES_ALL).matches(r.uri) && !KeadaanBrowser.cegat(tab, r.uri, r.isDirectNavigation)) GeckoResult.allow() else GeckoResult.deny()

        override fun onNewSession(s: GeckoSession, url: String): GeckoResult<GeckoSession> =
            GeckoResult.fromValue(sesiFirefox(KeadaanBrowser.tabAnak(tab)))

        override fun onLoadError(s: GeckoSession, url: String?, e: WebRequestError): GeckoResult<String>? {
            tab.galat = when (e.code) {
                WebRequestError.ERROR_UNKNOWN_HOST -> "Situs ini tidak ditemukan. Periksa alamatnya, atau mungkin diblokir oleh operatormu."
                WebRequestError.ERROR_OFFLINE -> "HP sedang tidak tersambung ke internet."
                WebRequestError.ERROR_NET_TIMEOUT -> "Situs ini terlalu lama menjawab."
                WebRequestError.ERROR_CONNECTION_REFUSED, WebRequestError.ERROR_NET_RESET, WebRequestError.ERROR_NET_INTERRUPT -> "Sambungan ke situs ini diputus."
                WebRequestError.ERROR_SECURITY_BAD_CERT, WebRequestError.ERROR_SECURITY_SSL -> "Sertifikat situs ini tidak sah, jadi halamannya tidak dibuka."
                else -> "Halaman ini tidak bisa dibuka (kode ${e.code})."
            }
            if (!url.isNullOrEmpty()) tab.url = url
            KeadaanBrowser.perlihatkan(tab)
            return null
        }

        override fun onPageStart(s: GeckoSession, url: String) {
            tandaiAktif(tab)
            KeadaanBrowser.pilihanSandi?.takeIf { it.tab === tab }?.batal?.invoke()
            tab.progres = 5
            tab.diblokir = ""
        }

        override fun onPageStop(s: GeckoSession, berhasil: Boolean) {
            tab.progres = 100
            KeadaanBrowser.periksaAkun(tab)
            Reel.lingkup.launch(Dispatchers.Main) {
                delay(500)
                potret(tab)
            }
        }
        override fun onProgressChange(s: GeckoSession, persen: Int) { tab.progres = persen }
        override fun onSecurityChange(s: GeckoSession, i: GeckoSession.ProgressDelegate.SecurityInformation) { tab.aman = i.isSecure }

        // Sandi.

        /** Penyimpanan ditangani sendiri, jadi Firefox langsung dijawab: pertanyaannya tidak ikut hilang saat halamannya berganti. */
        override fun onLoginSave(s: GeckoSession, p: PromptDelegate.AutocompleteRequest<Autocomplete.LoginSaveOption>): GeckoResult<PromptResponse> {
            p.options.firstOrNull()?.value?.let { e -> KeadaanBrowser.tawarkanSandi(SandiWeb("", e.origin, e.username, e.password, e.formActionOrigin, e.httpRealm)) }
            return GeckoResult.fromValue(p.dismiss())
        }

        override fun onLoginSelect(s: GeckoSession, p: PromptDelegate.AutocompleteRequest<Autocomplete.LoginSelectOption>): GeckoResult<PromptResponse> {
            val pilihan = p.options.filter { it.hint and Autocomplete.SelectOption.Hint.GENERATED == 0 && !it.value.password.isNullOrEmpty() }
            KeadaanBrowser.pilihanSandi?.batal?.invoke()
            if (pilihan.isEmpty()) return GeckoResult.fromValue(p.dismiss())
            val hasil = GeckoResult<PromptResponse>()
            lateinit var q: PilihanSandi
            var dijawab = false
            fun selesai(r: PromptResponse?) {
                if (KeadaanBrowser.pilihanSandi === q) KeadaanBrowser.pilihanSandi = null
                if (!dijawab && r != null) hasil.complete(r)
                dijawab = true
            }
            q = PilihanSandi(
                tab, pilihan.map { SandiWeb(it.value.guid.orEmpty(), it.value.origin, it.value.username, it.value.password) },
                isikan = { i ->
                    if (!dijawab) selesai(p.confirm(pilihan[i]))
                    val e = pilihan[i].value
                    if (e.username.isNotEmpty()) port?.postMessage(JSONObject().put("nama", e.username).put("asal", e.origin))
                }, batal = { if (!dijawab) selesai(p.dismiss()) },
            )
            p.setDelegate(object : PromptDelegate.PromptInstanceDelegate {
                override fun onPromptDismiss(p: PromptDelegate.BasePrompt) = selesai(null)
            })
            KeadaanBrowser.pilihanSandi = q
            return hasil
        }

        // Pertanyaan dari halaman.

        private fun tanya(p: PromptDelegate.BasePrompt, buat: (jawab: (PromptResponse) -> Unit) -> Pertanyaan): GeckoResult<PromptResponse> {
            val hasil = GeckoResult<PromptResponse>()
            lateinit var q: Pertanyaan
            var dijawab = false // bukan p.isComplete: itu sudah true sejak jawabannya dibuat
            q = buat { r ->
                KeadaanBrowser.tanya.remove(q)
                if (!dijawab) hasil.complete(r)
                dijawab = true
            }
            p.setDelegate(object : PromptDelegate.PromptInstanceDelegate {
                override fun onPromptDismiss(p: PromptDelegate.BasePrompt) { KeadaanBrowser.tanya.remove(q) }
            })
            KeadaanBrowser.tanya += q
            return hasil
        }

        private val asal get() = situs(tab.url)

        override fun onAlertPrompt(s: GeckoSession, p: PromptDelegate.AlertPrompt) = tanya(p) { j ->
            Pertanyaan(p.title ?: asal, p.message.orEmpty(), Pertanyaan.Jenis.PESAN, jawab = { j(p.dismiss()) }, batal = { j(p.dismiss()) })
        }

        override fun onButtonPrompt(s: GeckoSession, p: PromptDelegate.ButtonPrompt) = tanya(p) { j ->
            Pertanyaan(
                p.title ?: asal, p.message.orEmpty(), Pertanyaan.Jenis.YAKIN,
                jawab = { j(p.confirm(PromptDelegate.ButtonPrompt.Type.POSITIVE)) }, batal = { j(p.confirm(PromptDelegate.ButtonPrompt.Type.NEGATIVE)) },
            )
        }

        override fun onTextPrompt(s: GeckoSession, p: PromptDelegate.TextPrompt) = tanya(p) { j ->
            Pertanyaan(p.title ?: asal, p.message.orEmpty(), Pertanyaan.Jenis.TEKS, p.defaultValue.orEmpty(), jawab = { j(p.confirm(it.first())) }, batal = { j(p.dismiss()) })
        }

        override fun onAuthPrompt(s: GeckoSession, p: PromptDelegate.AuthPrompt): GeckoResult<PromptResponse> {
            val sandiSaja = p.authOptions.flags and PromptDelegate.AuthPrompt.AuthOptions.Flags.ONLY_PASSWORD != 0
            return tanya(p) { j ->
                Pertanyaan(
                    p.title ?: "Masuk ke $asal", p.message.orEmpty(), Pertanyaan.Jenis.MASUK, p.authOptions.username.orEmpty(), hanyaSandi = sandiSaja,
                    jawab = { j(if (sandiSaja) p.confirm(it.last()) else p.confirm(it.first(), it.last())) }, batal = { j(p.dismiss()) },
                )
            }
        }

        override fun onChoicePrompt(s: GeckoSession, p: ChoicePrompt): GeckoResult<PromptResponse> {
            val isi = ArrayList<Pertanyaan.Opsi>()
            fun tambah(c: ChoicePrompt.Choice) {
                val anak = c.items
                if (c.separator) return
                isi += Pertanyaan.Opsi(c.id, c.label, c.selected, c.disabled, judul = anak != null)
                anak?.forEach(::tambah)
            }
            p.choices.forEach(::tambah)
            return tanya(p) { j ->
                Pertanyaan(
                    p.title.orEmpty(), p.message.orEmpty(), if (p.type == ChoicePrompt.Type.MULTIPLE) Pertanyaan.Jenis.BANYAK else Pertanyaan.Jenis.SATU, pilihan = isi,
                    jawab = { j(if (p.type == ChoicePrompt.Type.MULTIPLE) p.confirm(it.toTypedArray()) else p.confirm(it.first())) }, batal = { j(p.dismiss()) },
                )
            }
        }

        /** Jendela yang muncul tanpa diketuk. */
        override fun onPopupPrompt(s: GeckoSession, p: PromptDelegate.PopupPrompt): GeckoResult<PromptResponse> = GeckoResult.fromValue(p.confirm(AllowOrDeny.DENY))
    }
}
