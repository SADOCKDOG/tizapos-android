package es.laterraza.tpv.data.db

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Genera y custodia la passphrase con la que se cifra la base de datos.
 *
 * ## Por qué esto existe
 *
 * La base guarda ventas, importes y la cadena de huellas fiscales en curso. Sin
 * cifrar, cualquiera con acceso de lectura al almacenamiento de la tablet obtiene
 * el histórico económico del bar. El diseño ya lo daba por hecho; este fichero es
 * lo que lo hace verdad.
 *
 * ## Por qué es en dos niveles
 *
 * La clave de cifrado de la base **no puede ser una constante en el código**: el
 * código es legible por cualquiera que tenga el APK. Y no puede estar guardada en
 * claro en las preferencias, porque entonces el cifrado no aporta nada sobre un
 * dispositivo sin rooting.
 *
 * Por eso hay dos niveles:
 *
 * ```
 *   Clave maestra AES
 *        │  (vive DENTRO del Android Keystore: no sale del dispositivo,
 *        │   hardware-backed cuando el fabricante lo da, no exportable)
 *        ▼
 *   passphrase de 32 bytes, generada al azar la primera vez
 *        │  (guardada cifrada con la clave maestra, en SharedPreferences)
 *        ▼
 *   base de datos cifrada con SQLCipher
 * ```
 *
 * Quien tenga el APK obtiene el código, pero no la passphrase: descifrarla exige
 * la clave maestra, que el Keystore no deja exportar.
 *
 * ## Por qué no se usa `androidx.security-crypto`
 *
 * `EncryptedSharedPreferences` está obsoleto desde 2023 y sus sustitutos oficiales
 * son, en la práctica, el Keystore directamente. Se usa el Keystore por debajo de
 * una clase propia para que la dependencia desaparezca sin reescribir el resto del
 * sistema cuando el componente se retire.
 *
 * Ver docs/auditoria.md, hallazgo C4.
 */
object PassphraseManager {

    /** La clave maestra del Keystore con la que se envuelve la passphrase. */
    private const val ALIAS_CLAVE_MAESTRA = "terraza_db_clave_maestra"

    private const val PREFERENCIAS = "terraza_db_passphrase"
    private const val CLAVE_PASSPHRASE = "passphrase_cifrada"

    /**
     * 32 bytes (256 bits) de entropía de [SecureRandom].
     *
     * Es directamente la clave de AES-256 (ver [claveEnBruto]). No se usa texto
     * legible porque una passphrase con estructura se ataca por diccionario.
     */
    private const val LONGITUD_PASSPHRASE = 32

    /** Etiqueta de instancia: el método con el que Android crea la base. */
    const val FACTORY_ETIQUETA = "terraza-cifrada-v1"

    /**
     * Devuelve la passphrase de la base, generándola la primera vez.
     *
     * Es idempotente: todas las llamadas devuelven el mismo valor mientras la
     * clave maestra siga en el Keystore. Si el usuario la pierde (cambio de
     * pantalla, restablecimiento de fábrica), **la base deja de poder abrirse** y
     * la app no arranca.
     *
     * Eso es preferible a la alternativa: si la clave se regenerara en silencio,
     * se crearía una base nueva y vacía, y el histórico fiscal desaparecería sin
     * que nadie lo notase. Que la app no abra es un fallo visible; una base
     * vacía sobre la anterior es pérdida de información fiscal silenciosa.
     */
    fun obtener(context: Context): ByteArray {
        val preferencias = context.getSharedPreferences(PREFERENCIAS, Context.MODE_PRIVATE)
        val guardada = preferencias.getString(CLAVE_PASSPHRASE, null)
        if (guardada != null) {
            return descifrar(context, guardada)
        }

        val passphrase = ByteArray(LONGITUD_PASSPHRASE).also { SecureRandom().nextBytes(it) }
        // commit(), no apply(): si la app muere entre el generate() y el apply(),
        // la preferences quedaría vacía y en el siguiente arranque se generaría
        // OTRA passphrase que no abre la base ya cifrada. commit() es síncrono y
        // elimina esa ventana.
        preferencias.edit().putString(CLAVE_PASSPHRASE, cifrar(context, passphrase)).commit()
        return passphrase
    }

    /**
     * La passphrase en el formato de clave en bruto de SQLCipher: `x'<64 hex>'`.
     *
     * Con una passphrase normal, SQLCipher aplica PBKDF2 (256.000 iteraciones)
     * en **cada conexión** que abre. En el emulador eso eran ~1 s por conexión
     * con el hilo de la base bloqueado, y Room abre varias al arrancar. La
     * derivación protege contraseñas débiles; estos 32 bytes ya son aleatorios,
     * así que se usan tal cual como clave y la seguridad no cambia.
     *
     * Ojo: cambiar este formato cambia la clave. Una base cifrada con el
     * formato anterior ya no abre.
     */
    fun claveEnBruto(passphrase: ByteArray): ByteArray {
        require(passphrase.size == LONGITUD_PASSPHRASE) { "La passphrase debe tener $LONGITUD_PASSPHRASE bytes" }
        val hex = passphrase.joinToString("") { "%02X".format(it.toInt() and 0xFF) }
        return "x'$hex'".toByteArray(Charsets.US_ASCII)
    }

    /** Cifra la passphrase con la clave maestra del Keystore. */
    private fun cifrar(context: Context, datos: ByteArray): String {
        val clave = claveMaestra(context)
        val cipher = Cipher.getInstance(TRANSFORMACION)
        cipher.init(Cipher.ENCRYPT_MODE, clave)

        val iv = cipher.iv
        val cifrado = cipher.doFinal(datos)

        // El IV precede a los datos. Es público y necesita estar para descifrar;
        // no protege el secreto, solo evita reutilizar el mismo vector.
        return Base64.encodeToString(iv + cifrado, Base64.NO_WRAP)
    }

    /** Revierte [cifrar]. Lanza si la clave maestra ya no está en el dispositivo. */
    private fun descifrar(context: Context, empaquetado: String): ByteArray {
        val bruto = Base64.decode(empaquetado, Base64.NO_WRAP)
        val iv = bruto.copyOfRange(0, TAMANO_IV)
        val cifrado = bruto.copyOfRange(TAMANO_IV, bruto.size)

        val cipher = Cipher.getInstance(TRANSFORMACION)
        cipher.init(Cipher.DECRYPT_MODE, claveMaestra(context), GCMParameterSpec(TAG_GCM, iv))
        return cipher.doFinal(cifrado)
    }

    /**
     * Devuelve la clave maestra del Keystore, creándola si no existe.
     *
     * Se usa el perfil de AndroidKeyStore, que puede residir en hardware
     * (StrongBox o TEE según el dispositivo) y no permite exportar la clave.
     */
    private fun claveMaestra(context: Context): SecretKey {
        val almacen = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (almacen.getEntry(ALIAS_CLAVE_MAESTRA, null) as? KeyStore.SecretKeyEntry)
            ?.let { return it.secretKey }

        val generador = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE,
        )
        generador.init(
            KeyGenParameterSpec.Builder(
                ALIAS_CLAVE_MAESTRA,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                // Sin esto, la clave se invalida en cada cambio de bloqueo de
                // pantalla y la base dejaría de abrir a mitad de un turno.
                .setUserAuthenticationRequired(false)
                .build(),
        )
        return generador.generateKey()
    }

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"

    /** AES/GCM: cifra y autentica a la vez, de modo que un IV alterado se detecta. */
    private const val TRANSFORMACION = "AES/GCM/NoPadding"

    private const val TAMANO_IV = 12

    private const val TAG_GCM = 128
}