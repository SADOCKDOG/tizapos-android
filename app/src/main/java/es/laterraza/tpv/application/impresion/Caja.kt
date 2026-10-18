package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.domain.impresion.Impresora

const val SIN_IMPRESORA_CAJA = "Sin impresora configurada"

/** La impresora de caja, si está configurada y activa. */
suspend fun impresoraDeCaja(impresoras: PrinterRepository, ajustes: AjustesRepository): Impresora? =
    ajustes.valor(Ajuste.IMPRESORA_CAJA)?.let { impresoras.impresora(it) }?.takeIf { it.activa }
