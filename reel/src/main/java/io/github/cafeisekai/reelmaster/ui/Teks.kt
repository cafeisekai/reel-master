package io.github.cafeisekai.reelmaster.ui

import java.text.DateFormat
import java.util.Date
import java.util.Locale

private val ID: Locale = Locale.forLanguageTag("id")

/** 1.5 MB, 820 KB. Satuan 1024 seperti pengelola file. */
fun teksUkuran(byte: Long): String = when {
    byte < 1024 -> "$byte B"
    byte < 1024 * 1024 -> "${maxOf(1, Math.round(byte / 1024.0))} KB"
    byte < 1024L * 1024 * 1024 -> String.format(ID, "%.1f MB", byte / 1048576.0)
    else -> String.format(ID, "%.2f GB", byte / 1073741824.0)
}

/** 1:23:45 atau 3:05. */
fun teksDurasi(ms: Long): String {
    val d = (ms + 500) / 1000
    return if (d >= 3600) String.format(ID, "%d:%02d:%02d", d / 3600, d / 60 % 60, d % 60) else String.format(ID, "%d:%02d", d / 60, d % 60)
}

/** 3 hari 4 jam, 12 menit. Untuk lama menyala. */
fun teksLama(detik: Long): String = when {
    detik < 60 -> "$detik detik"
    detik < 3600 -> "${detik / 60} menit"
    detik < 86400 -> "${detik / 3600} jam ${detik / 60 % 60} menit"
    else -> "${detik / 86400} hari ${detik / 3600 % 24} jam"
}

fun teksTanggal(detikUnix: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, ID).format(Date(detikUnix * 1000))
