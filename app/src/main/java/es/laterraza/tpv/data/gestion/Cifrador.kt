package es.laterraza.tpv.data.gestion

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject

interface Cifrador {
    fun cifrar(datos: ByteArray): ByteArray
    fun descifrar(datos: ByteArray): ByteArray
}

/** Cifra con una clave del Keystore que no sale del dispositivo. Mismo esquema que `PassphraseManager`. */
class CifradorKeystore @Inject constructor() : Cifrador {

    override fun cifrar(datos: ByteArray): ByteArray {
        val c = Cipher.getInstance(TRANSFORMACION).apply { init(Cipher.ENCRYPT_MODE, clave()) }
        return c.iv + c.doFinal(datos)
    }

    override fun descifrar(datos: ByteArray): ByteArray {
        val c = Cipher.getInstance(TRANSFORMACION)
        c.init(Cipher.DECRYPT_MODE, clave(), GCMParameterSpec(TAG_GCM, datos, 0, IV))
        return c.doFinal(datos, IV, datos.size - IV)
    }

    /** Sincronizada: dos llamadas en el primer arranque no crean dos claves. */
    @Synchronized
    private fun clave(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(false)
                .build(),
        )
        return gen.generateKey()
    }

    private companion object {
        const val ALIAS = "terraza_pin_clave"
        const val TRANSFORMACION = "AES/GCM/NoPadding"
        const val IV = 12
        const val TAG_GCM = 128
    }
}
