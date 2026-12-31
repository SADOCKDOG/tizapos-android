package es.laterraza.tpv.domain.cuenta

import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.carta.MotivoNoDisponible
import es.laterraza.tpv.domain.money.Cents

/**
 * Errores de negocio. Son excepciones, y no un `Result`, por una razón
 * concreta: dentro de una transacción de Room una excepción deshace todo lo
 * escrito. Un error de negocio a mitad de un cobro no puede dejar media venta.
 *
 * El mensaje es el que ve el camarero.
 */
sealed class ErrorCuenta(mensaje: String) : Exception(mensaje) {

    class MesaOcupada(val mesa: String) :
        ErrorCuenta("La mesa $mesa ya tiene una cuenta abierta")

    /** Ya hay una cuenta con ese id: lo detecta el repositorio al insertar, dentro de su transacción. */
    class IdRepetido(val id: String) : ErrorCuenta("Ya existe una cuenta con ese identificador")

    class CuentaModificada(val esperada: Long, val actual: Long) :
        ErrorCuenta("La cuenta ha cambiado desde otro sitio; revisa los cambios y repite")

    class MotivoObligatorio(detalle: String) : ErrorCuenta(detalle)

    class TransicionInvalida(detalle: String) : ErrorCuenta(detalle)

    /** La comandera envía a una cuenta que ya se cobró o se anuló. */
    class CuentaCerrada(val estado: EstadoCuenta) : ErrorCuenta("Esta mesa ya se ha cobrado o anulado")

    /** Una línea del borrador del móvil ya no se puede pedir; [lineaId] es su UUID. */
    class LineaNoDisponible(val lineaId: String, detalle: String) : ErrorCuenta(detalle)

    class ImporteInsuficiente(val total: Cents, val entregado: Cents) :
        ErrorCuenta("Faltan ${(total - entregado).format()}: entregado ${entregado.format()}, total ${total.format()}")

    class LineasSinEnviar(val cuantas: Int) :
        ErrorCuenta(
            if (cuantas == 1) "Queda 1 línea sin enviar: envíala o anúlala antes de cobrar"
            else "Quedan $cuantas líneas sin enviar: envíalas o anúlalas antes de cobrar",
        )

    /** Algo activo depende de lo que se quiere dar de baja (o de lo que falta para recuperar). */
    class EnUso(
        val que: String,
        val vinculos: List<String>,
        val queHacer: String,
        val accion: String = "dar de baja",
    ) : ErrorCuenta("No se puede $accion «$que»: ${vinculos.joinToString("; ")}. $queHacer") {
        val titulo: String get() = "No se puede $accion «$que»"
    }

    class NombreObligatorio : ErrorCuenta("La cuenta de barra necesita un nombre o un apodo")

    class NoEncontrado(que: String) : ErrorCuenta("No existe $que")

    class NoDisponible(val nombre: String, val motivo: MotivoNoDisponible) : ErrorCuenta(
        when (motivo) {
            MotivoNoDisponible.AGOTADO -> "Agotado hoy: $nombre"
            MotivoNoDisponible.SIN_COCINA -> "$nombre: ahora no hay cocina"
            MotivoNoDisponible.NO_DISPONIBLE_EN_FRANJA -> "$nombre no está disponible en esta franja"
            MotivoNoDisponible.DADO_DE_BAJA -> "$nombre está dado de baja"
            MotivoNoDisponible.NO_OFRECIDO_HOY -> "$nombre no se ofrece hoy"
        },
    )

    class SinPermiso(que: String) : ErrorCuenta("No tienes permiso para $que")

    class DatosNoValidos(val errores: List<ErrorCampo>) : ErrorCuenta("Revisa los datos marcados")

    class PinIncorrecto : ErrorCuenta("PIN incorrecto")

    class PinBloqueado(val esperaMs: Long) :
        ErrorCuenta("Demasiados intentos. Espera ${(esperaMs + 59_999) / 60_000} min")

    /** Anular lo enviado o invitar sin que el encargado haya puesto su PIN. */
    class PinNecesario : ErrorCuenta("Hace falta el PIN del encargado")

    class PinSinCrear : ErrorCuenta("Crea antes el PIN del encargado en Gestión")

    class FranjasSePisan(val choques: List<String>) : ErrorCuenta(choques.joinToString("\n"))
}
