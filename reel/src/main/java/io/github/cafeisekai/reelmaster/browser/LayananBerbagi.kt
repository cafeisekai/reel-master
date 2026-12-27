package io.github.cafeisekai.reelmaster.browser

/**
 * Link berbagi yang diunduh sendiri oleh mesin VPS dari alamat halamannya. Bentuknya mengikuti `mesin/layanan.py` dan
 * `mesin/mega.py` di reeloff-server; tambahkan di sini juga bila di sana bertambah.
 */
private val BENTUK = listOf(
    "Mega" to """(?:www\.)?mega(?:\.co)?\.nz/(?:(?:file/[\w-]{8}#|#![\w-]{8}!)[\w-]{43}|(?:folder/[\w-]{8}#|#F![\w-]{8}!)[\w-]{22})(?![\w-])""",
    "Bunkr" to """(?:[\w-]+\.)*?bunkr+\.[a-z]{2,12}(?::\d+)?/[afvid]/[^/?#\s]+""",
    "Turbo" to """(?:[\w-]+\.)*?(?:turbo(?:vid)?\.cr|saint\d*\.(?:su|pk|cr|to))/(?:a|d|v|embed)/[\w-]+""",
    "Gofile" to """(?:[\w-]+\.)*?gofile\.io/d/[\w-]+""",
    "Filester" to """(?:[\w-]+\.)*?filester\.(?:me|s[hi]|gg)/[df]/[^/?#\s]+""",
    "Pixeldrain" to """(?:[\w-]+\.)*?pixeldra(?:in\.(?:com|net|dev)|\.in)/(?:api/)?(?:u|l|d|file|list|filesystem)/[^?#\s]+""",
    "MediaFire" to """(?:[\w-]+\.)*?mediafire\.com/(?:(?:file|file_premium|view|download|folder)/|\?)[a-z0-9]{11,15}(?![a-z0-9])""",
    "Terabox" to """(?:[\w-]+\.)*?(?:\w*terabox\w*|1024tera|tera(?:share|file)\w*|(?:mirro|nepho|4fun|momery|tibi)box)\.[a-z]{2,4}/(?:[a-z-]+/)??""" +
        """(?:s/1[\w-]+|(?:sharing|wap/share|share)/\w+\?(?:[^#\s]*&)?surl=[\w-]+)""",
    "UC" to """(?:[\w-]+\.)*?(?:drive|fast|pan)\.uc\.cn/s/[0-9a-z]+""",
).map { (nama, pola) -> nama to Regex("(?i)^https?://$pola") }

/** Nama layanannya, atau null bila [url] bukan link berbagi yang dikenal mesin. */
fun layananBerbagi(url: String): String? = if (url.length > 2000) null else BENTUK.firstOrNull { it.second.containsMatchIn(url) }?.first

/** Terabox dan UC menolak tamu. Mesin memakai cookie dari Config sumber, yang diisi [SambunganAkun]. */
fun perluAkun(layanan: String?) = layanan == "Terabox" || layanan == "UC"
