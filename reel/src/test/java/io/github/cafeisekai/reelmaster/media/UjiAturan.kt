package io.github.cafeisekai.reelmaster.media

import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private fun j(isi: String) = JSONObject(isi)

private fun butir(id: String, nama: String, folder: String, ukuran: Int) =
    """{"t":"media","id":"$id","name":"$nama","folder_id":"$folder","size":$ukuran,"item":"i","file":"$id.mp4","created_at":1,"labels":[1]}"""

private fun halaman(head: Int, lagi: Boolean, rev: Int, id: String, vararg isi: String) =
    j("""{"head":$head,"base":"https://contoh/download","more":$lagi,"next":{"rev":$rev,"id":"$id"},"items":[${isi.joinToString(",")}]}""")

/** Port test/catalog, folders, labels, rename, dan avatar dari arsip/beta, ditambah aturan baru. */
class UjiAturan {
    @get:Rule
    val sementara = TemporaryFolder()

    private fun contoh(): Db = runBlocking {
        val hal = ArrayDeque(
            listOf(
                halaman(
                    2, true, 1, "m:a", """{"t":"folder","id":"f","parent_id":"","name":"Liburan"}""", """{"t":"label","id":1,"type":"tag","name":"pantai"}""",
                    butir("a", "Klip 10", "", 1), butir("b", "Klip 2", "", 5), butir("c", "Dalam", "f", 2),
                ),
                halaman(2, false, 2, "d:media:a"),
            )
        )
        sinkronDb(Db(), { _, _ -> hal.removeFirst() })
    }

    private fun Db.nama(folder: String, cari: String = "", urut: Urut = Urut.NAMA) =
        isiFolder(this, folder, cari, urut).let { i -> i.folder.map { it.nama } + i.media.map { it.nama } }

    @Test
    fun sinkron_isi_folder_urutan_dan_cari() = runBlocking {
        val db = contoh()
        assertEquals(listOf("Liburan", "Klip 2", "Klip 10"), db.nama(""))
        assertEquals(listOf("Liburan", "Klip 2", "Klip 10"), db.nama("", urut = Urut.UKURAN))
        assertEquals(listOf("Dalam"), db.nama("f"))
        assertEquals(listOf("Dalam", "Klip 2", "Klip 10"), db.nama("", cari = "PANTAI"))
        assertEquals(listOf("Liburan", "Dalam"), db.nama("", cari = "libur"))
        val sesudah = sinkronDb(db, { _, _ -> halaman(3, false, 3, "d:media:b", """{"t":"deleted","kind":"media","id":"b","rev":3}""") })
        assertNull(sesudah.media["b"])
        assertNotNull("db lama tidak diubah", db.media["b"])
    }

    @Test
    fun label_dan_folder_terhapus_head_mundur_dan_halaman_macet() = runBlocking {
        val db = contoh()
        val tanpa = sinkronDb(db, { _, _ ->
            halaman(3, false, 3, "d:label:1", """{"t":"deleted","kind":"label","id":"1","rev":3}""", """{"t":"deleted","kind":"folder","id":"f","rev":3}""")
        })
        assertTrue(tanpa.label.isEmpty())
        assertTrue(tanpa.folder.isEmpty())
        assertEquals("id label tak dikenal diabaikan", emptyList<Label>(), tanpa.labelDari(tanpa.media.getValue("a")))
        assertEquals(emptyList<String>(), tanpa.nama("", cari = "pantai"))

        val diminta = mutableListOf<Long>()
        val ulang = sinkronDb(db, { rev, _ ->
            diminta += rev
            halaman(1, false, 1, "m:z", butir("z", "Baru", "", 1))
        })
        assertEquals(listOf(2L, 0L), diminta)
        assertEquals(setOf("z"), ulang.media.keys)
        assertTrue(ulang.folder.isEmpty())

        assertThrows(IllegalStateException::class.java) { runBlocking { sinkronDb(Db(), { _, _ -> halaman(5, true, 0, "") }) } }
        Unit
    }

    @Test
    fun simpan_dan_muat_utuh_berkas_rusak_dianggap_kosong() {
        val berkas = File(sementara.root, "k.json")
        assertEquals(Db(), muatDb(berkas))
        val db = contoh().let { it.copy(label = it.label + (2 to Label(2, "actor", "A", "ff")) + (3 to Label(3, "actor", "B"))) }
        simpanDb(berkas, db)
        assertEquals(db, muatDb(berkas))
        assertEquals(listOf("k.json"), sementara.root.list()!!.toList())
        berkas.writeText("{")
        assertEquals(Db(), muatDb(berkas))
    }

    @Test
    fun katalog_versi_lama_diunduh_ulang_tanpa_hilang_dari_layar() {
        val berkas = File(sementara.root, "k.json")
        val db = Db(rev = 9, idAkhir = "m:a", media = mapOf("a" to Media("a", nama = "S.001.jpg", jenis = "image", seri = "s", part = 1)))
        simpanDb(berkas, db)
        assertEquals(db, muatDb(berkas))
        berkas.writeText(JSONObject(berkas.readText()).apply { remove("versi") }.toString())
        val lama = muatDb(berkas)
        assertEquals(0L to "", lama.rev to lama.idAkhir)
        assertEquals(db.media, lama.media)
    }

    @Test
    fun playlist_judul_urutan_dan_album() {
        fun m(id: String, nama: String, seri: String? = "s", part: Int? = 1, jenis: String = "image", bergerak: Boolean = false) =
            Media(id, nama = nama, seri = seri, part = part, jenis = jenis, bergerak = bergerak)
        fun db(vararg m: Media) = Db(media = m.associateBy { it.id })
        val diam = db(m("a", "Senja.Part-10.jpg", part = 10), m("b", "Senja.Part-02.jpg", part = 2), m("c", "Lain.jpg", part = 1), m("d", "Bebas.001.jpg", null, null))
        val p = daftarPlaylist(diam).values.single()
        assertEquals("Senja" to listOf("c", "b", "a"), p.judul to p.media.map { it.id })
        assertTrue(p.album)
        assertEquals("Senja · part 2", teksPart(diam.media.getValue("b"), daftarPlaylist(diam)))
        assertNull(teksPart(diam.media.getValue("d"), daftarPlaylist(diam)))
        assertEquals("Kucing", daftarPlaylist(db(m("a", "Kucing.jpg"))).values.single().judul)
        assertEquals("S.2", daftarPlaylist(db(m("a", "S.2.001.mp4"))).values.single().judul)
        // GIF dan WebP bergerak bukan gambar diam; satu isi bukan album.
        assertEquals("Akan tampil sebagai album", teksTampil(listOf(m("a", "a"), m("b", "b"))))
        assertEquals("Akan tampil sebagai Daftar Putar", teksTampil(listOf(m("a", "a"), m("b", "b", bergerak = true))))
        assertEquals("Akan tampil sebagai Daftar Putar", teksTampil(listOf(m("a", "a"), m("b", "b", jenis = "video"))))
        assertEquals(false, tampilAlbum(listOf(m("a", "a"))))
    }

    @Test
    fun alamat_file_dan_pratinjau() {
        val db = Db(base = "https://x/d")
        val m = Media("a", nama = "n", item = "it em", file = "klip.v2.mp4")
        assertEquals("https://x/d/it%20em/klip.v2.mp4", db.alamatFile(m))
        assertEquals("https://x/d/it%20em/klip.v2_t.webp", db.alamatKecil(m))
        assertEquals("https://x/d/it%20em/klip.v2_p.webp", db.alamatPoster(m))
    }

    @Test
    fun urutan_alami_setara_intl_collator() {
        // Urutan yang dihasilkan new Intl.Collator('en', {numeric:true, sensitivity:'base'}).
        val urut = listOf(" awal", "_x", "-x", "(x)", "#x", "1", "2", "02b", "10", "a", "a 2", "a-2", "a.2", "a2", "a10", "ä11", "B", "b1", "éclair", "zeta", "Ω", "あ")
        assertEquals(urut, urut.shuffled(java.util.Random(1)).sortedWith(::bandingAlami))
        assertEquals(0, bandingAlami("Klip 02", "klip 2"))
        assertEquals(0, bandingAlami("Café", "cafe"))
        assertEquals(0, bandingAlami("cafe\u0301", "CAFÉ"))
        assertTrue(bandingAlami("x99999999999999999999", "x100000000000000000000") < 0)
        assertEquals("abc 1", kunciNama("  ＡＢＣ\u00a0１ "))
    }

    @Test
    fun urutan_dan_saringan() {
        val db = Db(
            media = listOf(
                Media("a", nama = "a", jenis = "video", dim = "2D", durasiMs = 5, dibuat = 1, ukuran = 3, label = listOf(1, 2)),
                Media("b", nama = "b", jenis = "image", dim = "3D", dibuat = 3, ukuran = 1, label = listOf(1)),
                Media("c", folder = "f", nama = "c", dim = "Real", durasiMs = 9, dibuat = 2, ukuran = 2, label = listOf(2)),
            ).associateBy { it.id },
            folder = mapOf("f" to Folder("f", "", "F")),
            label = mapOf(1 to Label(1, "tag", "satu"), 2 to Label(2, "actor", "dua")),
        )
        fun id(urut: Urut = Urut.NAMA, naik: Boolean = urut.naikBawaan, s: Saring = Saring()) = isiFolder(db, "", "", urut, naik, s).media.map { it.id }
        assertEquals(listOf("b", "a"), id(Urut.TANGGAL))
        assertEquals(listOf("a", "b"), id(Urut.TANGGAL, naik = true))
        assertEquals(listOf("a", "b"), id(Urut.UKURAN))
        assertEquals(listOf("a", "b"), id(Urut.DURASI))
        assertEquals(listOf("b", "a"), id(naik = false))
        assertEquals(listOf("b"), id(s = Saring(jenis = setOf("image"))))
        assertEquals(listOf("a"), id(s = Saring(dim = setOf("2D", "Real"))))
        // Label berlaku di semua folder dan harus punya semuanya.
        assertEquals(listOf("a", "c"), id(s = Saring(label = setOf(2))))
        assertEquals(listOf("a"), id(s = Saring(label = setOf(1, 2))))
        assertTrue(isiFolder(db, "", saring = Saring(label = setOf(1))).folder.isEmpty())
    }

    @Test
    fun pohon_folder_isi_folder_dan_jalur() {
        val db = Db(
            folder = listOf(Folder("a", "", "A"), Folder("b", "a", "B"), Folder("c", "", "C")).associateBy { it.id },
            media = listOf(Media("m", folder = "b", nama = "m"), Media("n", nama = "n")).associateBy { it.id },
        )
        fun baris(x: String? = null) = pohonFolder(db, setOfNotNull(x)).map { "${it.dalam}${it.id}" }
        assertEquals(listOf("0", "1a", "2b", "1c"), baris())
        assertEquals(listOf("0", "1c"), baris("a"))
        assertEquals(listOf("m"), mediaDalam(db, "b"))
        assertEquals(listOf("a", "b"), jalurFolder(db, "b").map { it.id })
    }

    @Test
    fun label_sebagian_tidak_tersentuh_kecuali_diketuk() {
        val db = Db(
            label = mapOf(1 to Label(1, "tag", "a"), 2 to Label(2, "tag", "b"), 3 to Label(3, "actor", "c")),
            media = mapOf("x" to Media("x", nama = "x", label = listOf(1, 2)), "y" to Media("y", nama = "y", label = listOf(1))),
        )
        val baris = barisLabel(db, listOf("x", "y"))
        assertEquals(listOf(Keadaan.SEMUA, Keadaan.SEBAGIAN, Keadaan.TIDAK), baris.map { it.awal })
        assertEquals(0, perubahanLabel(baris, emptyMap()).jumlah)
        val ubah = perubahanLabel(baris, mapOf("tag:a" to Keadaan.TIDAK, "actor:c" to Keadaan.SEMUA))
        assertEquals(listOf("actor:c"), ubah.tambah.map { it.kunci })
        assertEquals(listOf("tag:a"), ubah.buang.map { it.kunci })
        assertEquals(Keadaan.SEMUA, keadaanBerikut(Keadaan.SEBAGIAN, Keadaan.SEBAGIAN))
        assertEquals(Keadaan.TIDAK, keadaanBerikut(Keadaan.SEMUA, Keadaan.SEBAGIAN))
        assertEquals(Keadaan.SEBAGIAN, keadaanBerikut(Keadaan.TIDAK, Keadaan.SEBAGIAN))
    }

    @Test
    fun ganti_nama_massal_urutan_alami_nomor_ekstensi_bentrok() {
        fun m(id: String, nama: String) = Media(id, nama = nama, file = "$id.mp4")
        val db = Db(media = listOf(m("a", "klip 10"), m("b", "klip 2"), m("c", "Baru.Part-02.mp4")).associateBy { it.id })
        assertEquals(
            listOf(BarisNama("b", "klip 2", "baru.Part-01.mp4", false), BarisNama("a", "klip 10", "baru.Part-02.mp4", true)),
            pratinjauNama(db, listOf("a", "b"), " baru ", GayaNama.PART),
        )
        assertEquals("X.001.mp4", pratinjauNama(db, listOf("a"), "X", GayaNama.ANGKA)[0].ke)
        val banyak = Db(media = (1..100).map { m("$it", "n $it") }.associateBy { it.id })
        assertEquals("T.Part-001.mp4", pratinjauNama(banyak, banyak.media.keys, "T", GayaNama.PART)[0].ke)
    }

    @Test
    fun ekstensi_dan_nama_bentrok_satuan() {
        assertEquals(".mp4", ekstensiNama(Media("a", nama = "Klip.mp4", file = "a.mp4")))
        assertEquals(".MKV", ekstensiNama(Media("a", nama = "Klip.MKV", file = "a.mp4")))
        for (nama in listOf("Judul.001", "Judul.Part-01", "Klip 2", "v1.2", ".mp4")) assertEquals(nama, "", ekstensiNama(Media("a", nama = nama, file = "a.mp4")))
        val db = Db(media = mapOf("a" to Media("a", nama = "Satu.mp4"), "b" to Media("b", nama = "Dua.mp4")))
        assertEquals("Nama sudah digunakan", bentrokNama(db, "a", " ＤＵＡ.MP4 "))
        assertNull(bentrokNama(db, "a", "satu.mp4"))
        assertNotNull(periksaNama("x".repeat(201)))
        assertNotNull(periksaNama("a\nb"))
    }

    @Test
    fun daftar_kreator() {
        val db = Db(
            label = mapOf(1 to Label(1, "actor", "Kreator 10", "abc"), 2 to Label(2, "actor", "Kreator 2"), 3 to Label(3, "tag", "Kreator palsu")),
            media = listOf(Media("a", nama = "a", label = listOf(1, 3)), Media("b", nama = "b", label = listOf(1)), Media("c", nama = "c")).associateBy { it.id },
        )
        assertEquals(listOf(Kreator(2, "Kreator 2", null, 0), Kreator(1, "Kreator 10", "abc", 2)), daftarKreator(db))
        assertEquals(listOf(1), daftarKreator(db, " TOR 10 ").map { it.id })
        assertEquals(listOf(1, 2), daftarKreator(db, menurutJumlah = true).map { it.id })
        assertEquals(listOf(3), daftarKreator(db, jenis = "tag").map { it.id })
        assertEquals(listOf("Lala", "Lili"), bacaAlias(" Lala, lala,\nLili , RARA,,", "Rara"))
        assertEquals(Kotak(0, 60, 800), kotakBulat(800, 1200))
        assertEquals(Kotak(200, 0, 800), kotakBulat(1200, 800))
        assertEquals(null, jenisGambar("GIF89a......".toByteArray()))
        assertEquals(listOf("tag", "pemeran", "label"), listOf("tag", "character", null).map(::sebutan))
        assertEquals(2, mediaTerdampak(db, setOf(1, 3)))
    }

    @Test
    fun mutu_foto_turun_sampai_muat() {
        assertTrue(MAKS_FOTO < 60 * 1024)
        val dicoba = mutableListOf<Int>()
        val hasil = kecilkan { mutu ->
            dicoba += mutu
            ByteArray(if (mutu > 65) MAKS_FOTO else MAKS_FOTO - 1)
        }
        assertEquals(MAKS_FOTO - 1, hasil.size)
        assertEquals(listOf(90, 80, 70, 60), dicoba)
        assertArrayEquals(ByteArray(3), kecilkan { ByteArray(3) })
        assertThrows(IllegalStateException::class.java) { kecilkan { ByteArray(MAKS_FOTO) } }
        Unit
    }

    @Test
    fun potongan_persegi_di_tengah_dan_tidak_keluar_gambar() {
        assertEquals(Kotak(50, 0, 300), Potongan().kotak(400, 300, 600f))
        assertEquals(Kotak(0, 51, 300), Potongan().kotak(300, 401, 600f))
        val diperbesar = Potongan().ubah(2f, 0f, 0f, 400, 300, 600f)
        assertEquals(Kotak(125, 75, 150), diperbesar.kotak(400, 300, 600f))
        val mentok = diperbesar.ubah(1f, 1e6f, -1e6f, 400, 300, 600f)
        assertEquals(Kotak(0, 150, 150), mentok.kotak(400, 300, 600f))
        assertEquals(1f, mentok.ubah(0.01f, 0f, 0f, 400, 300, 600f).zoom)
    }

    @Test
    fun link_berurutan_nama() {
        val db = Db(base = "https://x", media = mapOf("a" to Media("a", nama = "b 10", item = "i", file = "1.mp4"), "b" to Media("b", nama = "b 2", item = "i", file = "2.mp4")))
        assertEquals("https://x/i/2.mp4\nhttps://x/i/1.mp4", linkMedia(db, listOf("a", "b")))
    }
}
