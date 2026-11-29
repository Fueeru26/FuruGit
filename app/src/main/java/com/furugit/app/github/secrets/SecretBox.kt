package com.furugit.app.github.secrets

import android.util.Base64
import com.furugit.app.core.common.GitUserError
import com.goterl.lazysodium.LazySodiumAndroid
import com.goterl.lazysodium.SodiumAndroid
import com.goterl.lazysodium.interfaces.Box

/** Enkripsi nilai secret dengan sealed box libsodium (crypto_box_seal), seperti yang diminta GitHub. */
object SecretBox {
    private val sodium by lazy { LazySodiumAndroid(SodiumAndroid()) }

    /** Mengembalikan nilai terenkripsi dalam base64 untuk kunci publik repo [publicKeyBase64]. */
    fun seal(message: String, publicKeyBase64: String): String {
        val pk = Base64.decode(publicKeyBase64, Base64.DEFAULT)
        val msg = message.toByteArray(Charsets.UTF_8)
        val cipher = ByteArray(Box.SEALBYTES + msg.size)
        if (!sodium.cryptoBoxSeal(cipher, msg, msg.size.toLong(), pk)) throw GitUserError("Gagal mengenkripsi nilai secret.")
        return Base64.encodeToString(cipher, Base64.NO_WRAP)
    }
}
