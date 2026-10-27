package es.laterraza.tpv.application.lan

import java.security.MessageDigest

/** Valores aleatorios para códigos y tokens, en texto (Base64 URL sin relleno). */
interface Secretos {
    fun nuevo(bytes: Int): String
}

/** SHA-256 en hexadecimal minúscula: así guarda el Core los tokens. */
fun sha256(texto: String): String =
    MessageDigest.getInstance("SHA-256").digest(texto.toByteArray()).joinToString("") { "%02x".format(it) }
