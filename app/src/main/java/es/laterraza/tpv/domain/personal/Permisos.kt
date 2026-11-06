package es.laterraza.tpv.domain.personal

/** Lo que el rol puede hacer en la tablet y en las órdenes del móvil (spec §5). */
enum class Permiso {
    OPERAR_CUENTA, QUITAR_SIN_ENVIAR, ANULAR_ENVIADO, INVITAR, ANULAR_CUENTA,
    COBRAR, ABRIR_CAJA, ENTRADA_CAJA, SALIDA_CAJA, CAJON_SIN_COBRO,
    INFORME_X, CERRAR_CAJA, REIMPRIMIR_Z, VER_TICKETS, REIMPRIMIR_TICKET,
    ENTRAR_GESTION, VENTAS_POR_CAMARERO,
}

/** SI: se hace sin más. CON_PIN: pide el PIN del encargado en ese momento. NO: no se le ofrece. */
enum class Decision { SI, CON_PIN, NO }

/** Los dos interruptores de Gestión › Permisos; por defecto, encendidos. */
data class AjustesPermisos(val camarerosCobran: Boolean, val camarerosAbrenCajon: Boolean)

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
        -> Decision.CON_PIN
        Permiso.INFORME_X,
        Permiso.CERRAR_CAJA,
        Permiso.REIMPRIMIR_Z,
        Permiso.ENTRAR_GESTION,
        Permiso.VENTAS_POR_CAMARERO,
        -> Decision.NO
    }
}
