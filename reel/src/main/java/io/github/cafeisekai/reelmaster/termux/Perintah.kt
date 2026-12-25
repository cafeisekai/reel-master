package io.github.cafeisekai.reelmaster.termux

import org.json.JSONArray
import org.json.JSONObject

// Logika murni layar Termux: perintah penyambungan, perintah cepat, baris tombol, nama sesi, berkas rahasia.

/** Perintah penyambungan dari PRD, persis; hanya KUNCI_APLIKASI yang diganti. */
private const val SAMBUNG = """pkg install -y openssh tmux >/dev/null && (umask 077; D=${'$'}HOME/.reelmaster; mkdir -p "${'$'}D" "${'$'}HOME/.termux"; P=${'$'}HOME/.termux/termux.properties; touch "${'$'}P"; if grep -qE '^[[:space:]]*allow-external-apps[[:space:]]*=' "${'$'}P"; then sed -i -E 's/^[[:space:]]*allow-external-apps[[:space:]]*=.*/allow-external-apps = true/' "${'$'}P"; else printf '\nallow-external-apps = true\n' >> "${'$'}P"; fi; [ -f "${'$'}D/host" ] || ssh-keygen -q -t ed25519 -N '' -f "${'$'}D/host"; printf '%s\n' 'Port 8023' 'ListenAddress 127.0.0.1' "HostKey ${'$'}D/host" "AuthorizedKeysFile ${'$'}D/kunci" "PidFile ${'$'}D/sshd.pid" 'PasswordAuthentication no' 'KbdInteractiveAuthentication no' 'PubkeyAuthentication yes' > "${'$'}D/sshd_config"; K='KUNCI_APLIKASI'; grep -qxF "${'$'}K" "${'$'}D/kunci" 2>/dev/null || printf '%s\n' "${'$'}K" >> "${'$'}D/kunci"; printf '%s\n' "#!${'$'}PREFIX/bin/sh" "D=${'$'}D" 'kill -0 "${'$'}(cat ${'$'}D/sshd.pid 2>/dev/null)" 2>/dev/null || '"${'$'}PREFIX/bin/sshd"' -f ${'$'}D/sshd_config' > "${'$'}D/nyalakan"; chmod 700 "${'$'}D/nyalakan"; command -v termux-reload-settings >/dev/null && termux-reload-settings; "${'$'}D/nyalakan" && echo "Siap. Kode sidik server:" && ssh-keygen -lf "${'$'}D/host.pub")"""

fun perintahPenyambungan(barisKunci: String): String = SAMBUNG.replace("KUNCI_APLIKASI", barisKunci)

/** Teks yang diketikkan tidak boleh membawa Enter atau karakter kendali lain: pemakai yang menekan Enter. */
fun tanpaKendali(teks: String): String = teks.filterNot { it.isISOControl() }

data class PerintahCepat(val nama: String, val perintah: String)

val PERINTAH_BAWAAN = listOf(
    PerintahCepat("Masuk VPS", "ssh vps"),
    PerintahCepat("Atur rclone di VPS", "ssh -t vps rclone config"),
    PerintahCepat("Lihat preset", "ssh vps reelctl preset"),
    PerintahCepat("Lihat antrean", "ssh vps reelctl daftar"),
)

/** Kosong = belum pernah disimpan, pakai bawaan. */
fun bacaPerintah(json: String): List<PerintahCepat> {
    if (json.isEmpty()) return PERINTAH_BAWAAN
    return runCatching {
        val a = JSONArray(json)
        List(a.length()) { a.getJSONObject(it).run { PerintahCepat(getString("nama"), getString("perintah")) } }
    }.getOrDefault(PERINTAH_BAWAAN)
}

fun tulisPerintah(daftar: List<PerintahCepat>): String =
    JSONArray(daftar.map { JSONObject().put("nama", it.nama).put("perintah", it.perintah) }).toString()

/** Geser satu butir [dari] posisinya sejauh [arah]; di luar batas tidak berubah. */
fun <T> List<T>.geser(dari: Int, arah: Int): List<T> {
    val ke = dari + arah
    if (dari !in indices || ke !in indices) return this
    return toMutableList().also { it.add(ke, it.removeAt(dari)) }
}

/** Urutan bawaan dibagi dua baris berisi enam: panah membentuk T terbalik seperti di Termux. */
enum class TombolTambahan(val label: String, val ket: String) {
    ESC("Esc", "Escape"), TAB("Tab", "Tab"), MIRING("/", "Garis miring"), ATAS("\u2191", "Panah atas"), STRIP("-", "Strip"), PIPA("|", "Garis tegak"),
    CTRL("Ctrl", "Ctrl"), ALT("Alt", "Alt"), KIRI("\u2190", "Panah kiri"), BAWAH("\u2193", "Panah bawah"), KANAN("\u2192", "Panah kanan"), TEMPEL("Tempel", "Tempel"),
}

/** Urutan tersimpan; tombol yang belum ada di simpanan ditaruh di belakang. */
fun bacaTombol(teks: String): List<TombolTambahan> {
    val tersimpan = teks.split(',').mapNotNull { n -> TombolTambahan.entries.firstOrNull { it.name == n } }.distinct()
    return tersimpan + TombolTambahan.entries.filterNot { it in tersimpan }
}

const val SESI_UTAMA = "reel"

/** reel, reel-2, reel-3, ...: nama pertama yang belum dipakai. */
fun namaSesiBaru(dipakai: Collection<String>): String =
    if (SESI_UTAMA !in dipakai) SESI_UTAMA else generateSequence(2) { it + 1 }.map { "$SESI_UTAMA-$it" }.first { it !in dipakai }

/** Nama sesi hanya huruf, angka, dan strip, jadi aman disisipkan ke perintah shell. */
fun namaSesiSah(nama: String) = Regex("[A-Za-z0-9-]{1,40}").matches(nama)

/** Kutip untuk shell POSIX. */
fun kutip(teks: String) = "'" + teks.replace("'", "'\\''") + "'"

/** Berkas yang isinya mungkin kunci: membuka atau membagikannya meminta konfirmasi. [jalur] jalur penuh. */
fun tampakRahasia(jalur: String, awalIsi: String = ""): Boolean {
    val bagian = jalur.split('/')
    val nama = bagian.last().lowercase()
    val diSsh = ".ssh" in bagian.dropLast(1)
    return nama.endsWith(".pem") || nama.endsWith(".key") || nama.startsWith("id_") ||
        (diSsh && '.' !in nama) ||
        Regex("-----BEGIN [A-Z0-9 ]*PRIVATE KEY").containsMatchIn(awalIsi)
}
