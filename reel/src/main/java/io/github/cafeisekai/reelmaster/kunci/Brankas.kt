package io.github.cafeisekai.reelmaster.kunci

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Rahasia yang disimpan di HP, dienkripsi AES-GCM dengan kunci di Android Keystore.
 * Nama rahasia ikut diautentikasi, jadi isinya tidak bisa ditukar antarnama.
 */
class Brankas(konteks: Context, private val kunciRahasia: () -> SecretKey = ::kunciKeystore) {
    private val sp = konteks.getSharedPreferences("reel_brankas", Context.MODE_PRIVATE)
    private val nomor = MutableStateFlow(0)

    /** Berubah tiap ada rahasia yang disimpan atau dihapus. */
    val perubahan: StateFlow<Int> = nomor

    @Synchronized
    fun ambil(nama: String): String? {
        val isi = sp.getString(nama, null) ?: return null
        return try {
            val data = Base64.decode(isi, Base64.NO_WRAP)
            val c = Cipher.getInstance(SANDI)
            c.init(Cipher.DECRYPT_MODE, kunciRahasia(), GCMParameterSpec(128, data, 0, IV))
            c.updateAAD(nama.toByteArray())
            String(c.doFinal(data, IV, data.size - IV))
        } catch (_: Exception) {
            null // Keystore dikosongkan sistem: anggap belum pernah diisi
        }
    }

    fun ada(nama: String) = sp.contains(nama)

    @Synchronized
    fun simpan(nama: String, nilai: String) {
        val c = Cipher.getInstance(SANDI)
        c.init(Cipher.ENCRYPT_MODE, kunciRahasia())
        c.updateAAD(nama.toByteArray())
        val data = c.iv + c.doFinal(nilai.toByteArray())
        sp.edit(commit = true) { putString(nama, Base64.encodeToString(data, Base64.NO_WRAP)) }
        nomor.value++
    }

    @Synchronized
    fun hapus(nama: String) {
        sp.edit(commit = true) { remove(nama) }
        nomor.value++
    }

    private companion object {
        const val SANDI = "AES/GCM/NoPadding"
        const val IV = 12
        const val ALIAS = "reel_brankas"

        fun kunciKeystore(): SecretKey {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
            val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            g.init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            return g.generateKey()
        }
    }
}
