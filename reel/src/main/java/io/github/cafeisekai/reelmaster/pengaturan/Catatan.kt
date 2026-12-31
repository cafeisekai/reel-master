package io.github.cafeisekai.reelmaster.pengaturan

/** "Yang baru" versi terpasang. Sama dengan butir di docs/rilis/v<versi>.md; ubah keduanya bersamaan. */
object Catatan {
    val YANG_BARU = listOf(
        "Kunci ReelOFF di Pengaturan: buat satu kunci untuk satu orang, dan cabut kapan saja tanpa mengganggu yang lain",
        "Kuncinya bisa diwajibkan, sehingga daftar mediamu tidak lagi bisa dibaca umum",
        "Cloud Transfer di Remoter, tombolnya di sebelah browser: tempel link, pilih akun rclone dan foldernya, lalu VPS mengirim filenya apa adanya",
        "Antreannya terpisah dari job ReelOFF, jadi tidak menunggu encode. Saat jaringan berebut, ReelOFF didahulukan",
        "File dari satu cloud bisa dikirim langsung ke cloud lain tanpa memakai disk VPS",
        "Arsip RAR, ZIP, dan 7z bisa diekstrak dulu sebelum dikirim, termasuk yang bersandi",
        "Di browser, link bisa langsung dikirim ke cloud lewat tombol Kirim ke Cloud",
    )
}
