package io.github.cafeisekai.reelmaster.pembaruan

import org.json.JSONArray
import org.json.JSONObject

/** Isi latest.json di rilis terbaru (lihat alat/latest_json.py). */
data class Rilis(
    val versi: String, val kode: Long, val paket: String, val apk: String,
    val ukuran: Long, val sha256: String, val catatan: List<String>,
) {
    fun keJson(): JSONObject = JSONObject().put("version", versi).put("versionCode", kode).put("package", paket).put("apk", apk)
        .put("size", ukuran).put("sha256", sha256).put("notes", JSONArray(catatan))

    companion object {
        private val SHA = Regex("[0-9a-f]{64}")
        private const val MAKS = 500L * 1024 * 1024

        /** Melempar bila isiannya tidak lengkap atau tidak masuk akal. */
        fun dari(o: JSONObject): Rilis {
            val catatan = o.optJSONArray("notes")
            val r = Rilis(
                o.getString("version"), o.getLong("versionCode"), o.getString("package"), o.getString("apk"),
                o.getLong("size"), o.getString("sha256").trim().lowercase(),
                (0 until (catatan?.length() ?: 0)).map { catatan!!.getString(it) },
            )
            require(r.ukuran in 1..MAKS && SHA.matches(r.sha256) && r.kode > 0) { "latest.json tidak sah" }
            return r
        }
    }
}

/** Identitas sebuah APK, terpasang atau berkas. */
data class InfoApk(val paket: String, val kode: Long, val tanda: Set<String>)

/** Null bila [apk] boleh dipasang menggantikan [terpasang]; selain itu alasannya. */
fun cocokkan(apk: InfoApk?, terpasang: InfoApk, rilis: Rilis): String? = when {
    apk == null -> "Berkas yang diunduh bukan APK yang bisa dibaca."
    apk.paket != terpasang.paket || rilis.paket != terpasang.paket -> "Nama paket APK berbeda."
    apk.kode <= terpasang.kode || apk.kode != rilis.kode -> "Versi APK tidak sesuai."
    terpasang.tanda.isEmpty() || apk.tanda != terpasang.tanda -> "Tanda tangan APK berbeda."
    else -> null
}
