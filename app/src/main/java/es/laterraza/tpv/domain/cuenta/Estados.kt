package es.laterraza.tpv.domain.cuenta

// En el dominio son `enum` para que el compilador obligue a tratar todos los
// casos. En la base se guardan como texto (ver docs/modelo-datos.md, «Estados
// como String, no como enum»): la conversión está en data/repo/Mapeos.kt.

enum class TipoCuenta { MESA, BARRA }

enum class EstadoCuenta {
    ABIERTA, PRECUENTA, COBRADA, ANULADA;

    /** Cómo se dice en un aviso al camarero. */
    val etiqueta: String
        get() = when (this) {
            ABIERTA -> "abierta"
            PRECUENTA -> "con la precuenta pedida"
            COBRADA -> "cobrada"
            ANULADA -> "anulada"
        }

    /** Una cuenta viva todavía admite cambios y ocupa su mesa. */
    val viva: Boolean get() = this == ABIERTA || this == PRECUENTA
}

enum class EstadoLinea { PENDIENTE, EN_ESPERA, MARCHADA, SERVIDA, ANULADA }

/** Si el producto de una línea anulada se llegó a gastar. En la fase 5 será una merma. */
enum class Gastado { SI, NO, SEGUN_ESTADO }

enum class TipoComanda { COMANDA, MARCHA, ANULACION }
