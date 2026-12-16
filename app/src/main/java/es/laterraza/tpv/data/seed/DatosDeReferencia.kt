package es.laterraza.tpv.data.seed

import es.laterraza.tpv.application.cuenta.SERIE_TICKETS
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.data.db.DiningAreaEntity
import es.laterraza.tpv.data.db.EmployeeEntity
import es.laterraza.tpv.data.db.FormatNameEntity
import es.laterraza.tpv.data.db.InvoiceSeriesEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.ServiceSlotEntity
import es.laterraza.tpv.data.db.SettingEntity
import es.laterraza.tpv.data.db.VoidReasonEntity

/**
 * Lo mínimo para poder cobrar, también en `release`: la serie de tickets, los
 * motivos de anulación (especificación, §3.3) y los dos empleados de la fase 1:
 * el encargado (con PIN) y el camarero genérico; las franjas y el ajuste de partida.
 * Se inserta en cada arranque con IGNORE: lo que ya existe no se toca.
 */
object DatosDeReferencia {

    const val ENCARGADO_ID = SesionEncargado.ENCARGADO_ID

    /** El Core es la tablet de barra. Las comanderas tendrán su propio id en la fase 2. */
    const val DISPOSITIVO_CORE = "core"

    val MOTIVOS = listOf(
        VoidReasonEntity("vr-rotura", "Rotura o caída", "SI", requiresNote = false, sortOrder = 1),
        VoidReasonEntity("vr-devuelto", "Devuelto por el cliente", "SI", requiresNote = false, sortOrder = 2),
        VoidReasonEntity("vr-error-cocina", "Error de cocina o de barra", "SI", requiresNote = false, sortOrder = 3),
        VoidReasonEntity("vr-error-pedir", "Error al pedir", "NO", requiresNote = false, sortOrder = 4),
        VoidReasonEntity("vr-cambio-idea", "El cliente cambió de idea", "SEGUN_ESTADO", requiresNote = false, sortOrder = 5),
        VoidReasonEntity("vr-agotado", "Producto agotado", "NO", requiresNote = false, sortOrder = 6),
        VoidReasonEntity("vr-otro", "Otro", "SEGUN_ESTADO", requiresNote = true, sortOrder = 7),
    )

    val ENCARGADO = EmployeeEntity(ENCARGADO_ID, "Encargado", role = "ENCARGADO")

    const val CAMARERO_ID = SesionEncargado.CAMARERO_ID

    val CAMARERO = EmployeeEntity(CAMARERO_ID, "Camarero", role = "CAMARERO")

    /** Las franjas de partida (especificación, §3.1); las mismas que inserta `MIGRACION_1_2`. */
    val FRANJAS = listOf(
        ServiceSlotEntity("franja-comidas", "Comidas", 127, 780, 990, hasKitchen = true, isDefault = false, sortOrder = 1),
        ServiceSlotEntity("franja-cenas", "Cenas", 127, 1230, 0, hasKitchen = true, isDefault = false, sortOrder = 2),
        ServiceSlotEntity("franja-fuera", "Fuera de servicio", 0, 0, 0, hasKitchen = false, isDefault = true, sortOrder = 99),
    )

    val AJUSTES = listOf(SettingEntity("waiters_can_mark_sold_out", "1"))

    /** Maestros fijos; el resto los crea la semilla o el encargado. */
    val NOMBRES_FORMATO_FIJOS = listOf(
        FormatNameEntity("fn-tapa", "Tapa", 1),
        FormatNameEntity("fn-media-racion", "Media Ración", 2),
        FormatNameEntity("fn-plato", "Plato", 3),
    )

    val SERIE = InvoiceSeriesEntity(SERIE_TICKETS, "Facturas simplificadas", nextNumber = 1, isRectifying = false)
    const val SERIE_FACTURAS_COMPLETAS = "F"
    val SERIE_COMPLETAS = InvoiceSeriesEntity(SERIE_FACTURAS_COMPLETAS, "Facturas completas", nextNumber = 1, isRectifying = false)

    suspend fun cargar(db: PosDatabase) {
        db.catalog().insertVoidReasons(MOTIVOS)
        db.catalog().insertEmployees(listOf(ENCARGADO, CAMARERO))
        db.gestion().insertSlotsIgnore(FRANJAS)
        db.gestion().insertSettingsIgnore(AJUSTES)
        db.gestion().insertFormatNamesIgnore(NOMBRES_FORMATO_FIJOS)
        db.sales().insertSeries(SERIE)
        db.sales().insertSeries(SERIE_COMPLETAS)
    }

    const val ID_BARRA = "barra"

    /**
     * Siempre hay una zona sin mesas (especificación de Gestión › Sala, §3.1). Si no hay
     * ninguna activa, recupera la que creó esta función o crea «Barra» al final del orden.
     */
    suspend fun asegurarBarra(db: PosDatabase) {
        val c = db.catalog()
        if (c.barArea() != null) return
        if (c.areaAny(ID_BARRA) != null) {
            c.setAreaActive(ID_BARRA, true)
        } else {
            c.insertAreas(listOf(DiningAreaEntity(ID_BARRA, "Barra", hasTables = false, sortOrder = c.maxAreaOrder() + 1)))
        }
    }
}
