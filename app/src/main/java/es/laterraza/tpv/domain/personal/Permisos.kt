package es.laterraza.tpv.domain.personal

/** Lo que el rol puede hacer en la tablet y en las órdenes del móvil (spec §5). */
enum class Permiso {
    OPERAR_CUENTA, QUITAR_SIN_ENVIAR, ANULAR_ENVIADO, INVITAR, ANULAR_CUENTA,
    COBRAR, ABRIR_CAJA, ENTRADA_CAJA, SALIDA_CAJA, CAJON_SIN_COBRO,
    INFORME_X, CERRAR_CAJA, REIMPRIMIR_Z, VER_TICKETS, REIMPRIMIR_TICKET,
    ENTRAR_GESTION, VENTAS_POR_CAMARERO,

    /** Dar por cobrado o no un cobro con tarjeta integrado que el datáfono no resolvió (fase 6). */
    RESOLVER_COBRO_TARJETA,

    /** Dar de alta un cliente de fiado al cobrar «A cuenta», sin pasar por Gestión. */
    ALTA_CLIENTE,
}

/** SI: se hace sin más. CON_PIN: pide el PIN del encargado en ese momento. NO: no se le ofrece. */
enum class Decision { SI, CON_PIN, NO }

/** El único encargado (decisión 6 de la spec): su ficha es esta, con el PIN de Gestión › Permisos. */
const val ENCARGADO_ID = "emp-encargado"

/**
 * Si quien opera es el encargado. Un solo criterio para la tablet, los permisos y el móvil: el id, no el rol de
 * la ficha. Cualquier otra ficha, aunque tenga rol de encargado, cuenta como camarero.
 */
fun esEncargado(empleadoId: String): Boolean = empleadoId == ENCARGADO_ID

/** El rol con el que se aplica la tabla de permisos a [empleadoId]. */
fun rolDe(empleadoId: String): RolEmpleado = if (esEncargado(empleadoId)) RolEmpleado.ENCARGADO else RolEmpleado.CAMARERO

/** Los dos interruptores de Gestión › Permisos; por defecto, encendidos. */
data class AjustesPermisos(val camarerosCobran: Boolean, val camarerosAbrenCajon: Boolean) {
    companion object {
        /** Apagado es `"0"`; sin valor (o cualquier otro), encendido. */
        private const val APAGADO = "0"

        /** Los interruptores tal como se guardan en los ajustes. */
        fun deGuardados(cobran: String?, abrenCajon: String?) =
            AjustesPermisos(camarerosCobran = cobran != APAGADO, camarerosAbrenCajon = abrenCajon != APAGADO)
    }
}

/** La tabla fija por rol, con los interruptores aplicados a las dos filas que dependen de ellos. */
fun decidir(rol: RolEmpleado, permiso: Permiso, a: AjustesPermisos): Decision = when (rol) {
    RolEmpleado.ENCARGADO -> Decision.SI
    RolEmpleado.CAMARERO -> when (permiso) {
        Permiso.OPERAR_CUENTA,
        Permiso.QUITAR_SIN_ENVIAR,
        Permiso.ABRIR_CAJA,
        Permiso.ENTRADA_CAJA,
        Permiso.VER_TICKETS,
        Permiso.REIMPRIMIR_TICKET,
        -> Decision.SI
        Permiso.COBRAR -> if (a.camarerosCobran) Decision.SI else Decision.CON_PIN
        Permiso.CAJON_SIN_COBRO -> if (a.camarerosAbrenCajon) Decision.SI else Decision.CON_PIN
        Permiso.ANULAR_ENVIADO,
        Permiso.INVITAR,
        Permiso.ANULAR_CUENTA,
        Permiso.SALIDA_CAJA,
        Permiso.RESOLVER_COBRO_TARJETA,
        Permiso.ALTA_CLIENTE,
        -> Decision.CON_PIN
        Permiso.INFORME_X,
        Permiso.CERRAR_CAJA,
        Permiso.REIMPRIMIR_Z,
        Permiso.ENTRAR_GESTION,
        Permiso.VENTAS_POR_CAMARERO,
        -> Decision.NO
    }
}
