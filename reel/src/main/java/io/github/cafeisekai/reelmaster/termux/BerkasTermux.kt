package io.github.cafeisekai.reelmaster.termux

import android.content.ContentResolver
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.Setelan
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val OTORITAS_TERMUX = "com.termux.documents"
const val RUMAH_TERMUX = "/data/data/com.termux/files/home"

/** [id] adalah id dokumen Termux, yaitu jalur penuhnya. */
data class Berkas(
    val id: String,
    val nama: String,
    val folder: Boolean,
    val ukuran: Long,
    val diubah: Long,
    val jenis: String,
    val bendera: Int,
) {
    val tersembunyi get() = nama.startsWith(".")
}

/** Kesalahan yang pesannya boleh langsung ditampilkan. */
class GalatBerkas(pesan: String) : IOException(pesan)

/** Akses File Termux lewat izin folder [pohon], dengan query DocumentsContract langsung. Semua memblokir. */
class BerkasTermux(private val resolver: ContentResolver, val pohon: Uri) {
    val akar: String = DocumentsContract.getTreeDocumentId(pohon)

    fun uri(id: String): Uri = DocumentsContract.buildDocumentUriUsingTree(pohon, id)

    fun daftar(folder: String): List<Berkas> {
        val anak = DocumentsContract.buildChildDocumentsUriUsingTree(pohon, folder)
        val kolom = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS,
        )
        val hasil = mutableListOf<Berkas>()
        val kursor = resolver.query(anak, kolom, null as Bundle?, null)
            ?: throw GalatBerkas("Folder Termux tidak bisa dibaca. Buka Termux sebentar, lalu coba lagi.")
        kursor.use { c ->
            while (c.moveToNext()) {
                val jenis = c.getString(2).orEmpty()
                hasil += Berkas(
                    c.getString(0), c.getString(1).orEmpty(), jenis == Document.MIME_TYPE_DIR,
                    c.getLong(3), c.getLong(4), jenis, c.getInt(5),
                )
            }
        }
        return hasil.sortedWith(compareByDescending<Berkas> { it.folder }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.nama })
    }

    fun folderBaru(di: String, nama: String) {
        DocumentsContract.createDocument(resolver, uri(di), Document.MIME_TYPE_DIR, nama)
            ?: throw GalatBerkas("Folder tidak bisa dibuat.")
    }

    fun hapusDokumen(id: String) {
        if (!DocumentsContract.deleteDocument(resolver, uri(id))) throw GalatBerkas("Tidak bisa dihapus.")
    }

    fun gantiNamaDokumen(id: String, nama: String) {
        DocumentsContract.renameDocument(resolver, uri(id), nama) ?: throw GalatBerkas("Nama tidak bisa diganti.")
    }

    fun awalIsi(id: String): String = runCatching {
        resolver.openInputStream(uri(id))?.use { masuk ->
            val b = ByteArray(100)
            val n = masuk.read(b)
            if (n <= 0) "" else String(b, 0, n, Charsets.ISO_8859_1)
        }
    }.getOrNull().orEmpty()

    fun simpanKe(id: String, tujuan: Uri) = salin(uri(id), tujuan)

    /** Salin satu file dari HP ke folder [di]. Nama kembar diberi angka oleh Termux, tidak ditimpa. */
    fun masukkan(dari: Uri, di: String) {
        var nama = "file"
        resolver.query(dari, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) nama = it.getString(0) ?: nama
        }
        val jenis = resolver.getType(dari) ?: "application/octet-stream"
        val baru = DocumentsContract.createDocument(resolver, uri(di), jenis, nama.replace('/', '_'))
            ?: throw GalatBerkas("File tidak bisa dibuat di Termux.")
        try {
            salin(dari, baru)
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, baru) }
            throw e
        }
    }

    private fun salin(dari: Uri, ke: Uri) {
        val masuk = resolver.openInputStream(dari) ?: throw GalatBerkas("File asal tidak bisa dibaca.")
        masuk.use {
            val keluar = resolver.openOutputStream(ke, "wt") ?: throw GalatBerkas("Tujuan tidak bisa ditulis.")
            keluar.use { o -> it.copyTo(o) }
        }
    }
}

/** Keadaan File Termux yang bertahan saat pindah tab. */
class KeadaanBerkas private constructor(private val setelan: Setelan) {
    val pohon = setelan.teks("termux_pohon", "")
    val tampilSembunyi = setelan.saklar("termux_sembunyi", true)

    /** Folder yang sedang dibuka; kosong = akar. */
    var folder by mutableStateOf("")
    var sibuk by mutableStateOf<String?>(null)
        private set
    var pesan by mutableStateOf<String?>(null)

    /** Naik setiap isi berubah, supaya daftar dibaca ulang. */
    var versi by mutableIntStateOf(0)

    var jalankanDiTermux: suspend (String) -> Pair<Int, String> = { PengelolaSesi.satu.jalankanSekali(it) }

    fun izin(uri: Uri) {
        pohon.atur(uri.toString())
        folder = ""
    }

    /** Jalankan pekerjaan file yang harus selesai walau layarnya ditinggalkan. */
    fun kerjakan(apa: String, kerja: suspend () -> String?) {
        if (sibuk != null) {
            pesan = "Tunggu, masih ${sibuk!!.lowercase()}"
            return
        }
        sibuk = apa
        Reel.lingkup.launch(Dispatchers.Main) {
            pesan = try {
                kerja()
            } catch (e: CancellationException) {
                throw e
            } catch (e: GalatBerkas) {
                e.message
            } catch (_: Exception) {
                "Gagal. Buka Termux sebentar, lalu coba lagi."
            }
            sibuk = null
            versi++
        }
    }

    /**
     * Termux tidak bisa menghapus folder berisi lewat izin folder. Menghapus isinya satu per satu akan menembus
     * tautan (misalnya ~/storage ke penyimpanan HP), jadi dipakai `rm -rf` yang hanya membuang tautannya.
     */
    suspend fun hapus(akses: BerkasTermux, berkas: Berkas) {
        val jalur = jalurAman(berkas.id)
        val berisi = berkas.folder && withContext(Dispatchers.IO) { akses.daftar(berkas.id) }.isNotEmpty()
        if (berisi) diTermux("rm -rf -- ${kutip(jalur)}", "Menghapus folder berisi butuh sambungan ke Termux. Buka tab Termux dulu.")
        else withContext(Dispatchers.IO) { akses.hapusDokumen(berkas.id) }
    }

    suspend fun gantiNama(akses: BerkasTermux, berkas: Berkas, nama: String) {
        if (berkas.bendera and Document.FLAG_SUPPORTS_RENAME != 0) {
            withContext(Dispatchers.IO) { akses.gantiNamaDokumen(berkas.id, nama) }
            return
        }
        val lama = jalurAman(berkas.id)
        val baru = lama.substringBeforeLast('/') + "/" + nama
        diTermux(
            "[ ! -e ${kutip(baru)} ] && mv -- ${kutip(lama)} ${kutip(baru)}",
            "Ganti nama butuh sambungan ke Termux. Buka tab Termux dulu.",
        )
    }

    private suspend fun diTermux(perintah: String, takTersambung: String) {
        val (kode, _) = try {
            jalankanDiTermux(perintah)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            throw GalatBerkas(takTersambung)
        }
        if (kode != 0) throw GalatBerkas("Termux menolak perintahnya. Periksa apakah namanya sudah dipakai.")
    }

    private fun jalurAman(id: String): String {
        if (!id.startsWith("$RUMAH_TERMUX/") || id.split('/').any { it == ".." }) throw GalatBerkas("Berkas ini di luar folder Termux.")
        return id
    }

    companion object {
        private var simpanan: KeadaanBerkas? = null
        val satu: KeadaanBerkas
            get() = simpanan?.takeIf { it.setelan === Reel.setelan } ?: KeadaanBerkas(Reel.setelan).also { simpanan = it }
    }
}

/** Nama file atau folder yang boleh dipakai; null = sah. */
fun periksaNama(nama: String, sudahAda: Collection<String>): String? = when {
    '/' in nama || nama.any { it.isISOControl() } -> "Nama tidak boleh memakai /"
    nama.trim() == "." || nama.trim() == ".." -> "Nama itu tidak bisa dipakai"
    nama.trim() in sudahAda -> "Nama sudah dipakai"
    else -> null
}
