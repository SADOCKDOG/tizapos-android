package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.lan.Secretos
import es.laterraza.tpv.domain.lan.CodigoEmparejamiento
import java.security.SecureRandom
import java.util.Base64
import javax.inject.Inject

class SecretosSeguros @Inject constructor() : Secretos {
    private val azar = SecureRandom()
    override fun nuevo(bytes: Int): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(bytes).also { azar.nextBytes(it) })

    override fun codigoCorto(): String = CodigoEmparejamiento.nuevo { tope -> azar.nextInt(tope) }
}
