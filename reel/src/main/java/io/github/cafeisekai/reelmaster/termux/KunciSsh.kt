package io.github.cafeisekai.reelmaster.termux

import io.github.cafeisekai.reelmaster.kunci.Brankas
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** Kunci SSH milik aplikasi: ECDSA P-256, dibuat sekali, disimpan terenkripsi di [Brankas]. */
object KunciSsh {
    private const val NAMA = "kunci_ssh"

    @Synchronized
    fun ambil(brankas: Brankas): KeyPair {
        brankas.ambil(NAMA)?.let { isi ->
            val (privat, publik) = isi.split(':', limit = 2).map { Base64.getDecoder().decode(it) }
            val kf = KeyFactory.getInstance("EC")
            return KeyPair(kf.generatePublic(X509EncodedKeySpec(publik)), kf.generatePrivate(PKCS8EncodedKeySpec(privat)))
        }
        val pasangan = KeyPairGenerator.getInstance("EC").run {
            initialize(ECGenParameterSpec("secp256r1"))
            generateKeyPair()
        }
        val b64 = Base64.getEncoder()
        brankas.simpan(NAMA, b64.encodeToString(pasangan.private.encoded) + ":" + b64.encodeToString(pasangan.public.encoded))
        return pasangan
    }

    /** Baris authorized_keys: `ecdsa-sha2-nistp256 AAAA... reel-master`. */
    fun barisPublik(pasangan: KeyPair): String {
        val titik = (pasangan.public as ECPublicKey).w
        val isi = ByteArrayOutputStream()
        val keluar = DataOutputStream(isi)
        fun tulis(data: ByteArray) {
            keluar.writeInt(data.size)
            keluar.write(data)
        }
        // Koordinat selalu 32 byte: buang byte tanda, tambah nol di depan.
        fun tetap(n: java.math.BigInteger): ByteArray {
            val b = n.toByteArray()
            return ByteArray(32).also { b.copyInto(it, maxOf(0, 32 - b.size), maxOf(0, b.size - 32)) }
        }
        tulis("ecdsa-sha2-nistp256".toByteArray())
        tulis("nistp256".toByteArray())
        tulis(byteArrayOf(4) + tetap(titik.affineX) + tetap(titik.affineY))
        return "ecdsa-sha2-nistp256 " + Base64.getEncoder().encodeToString(isi.toByteArray()) + " reel-master"
    }
}
