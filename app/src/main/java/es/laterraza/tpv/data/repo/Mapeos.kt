package es.laterraza.tpv.data.repo

import es.laterraza.tpv.data.db.CourseEntity
import es.laterraza.tpv.data.db.DiningAreaEntity
import es.laterraza.tpv.data.db.FamilyEntity
import es.laterraza.tpv.data.db.FormatNameEntity
import es.laterraza.tpv.data.db.IssuerVersionEntity
import es.laterraza.tpv.data.db.NotePresetEntity
import es.laterraza.tpv.data.db.OrderEntity
import es.laterraza.tpv.data.db.OrderLineEntity
import es.laterraza.tpv.data.db.PrepStationEntity
import es.laterraza.tpv.data.db.PrintJobEntity
import es.laterraza.tpv.data.db.PrinterEntity
import es.laterraza.tpv.data.db.ProductAllergenEntity
import es.laterraza.tpv.data.db.ProductEntity
import es.laterraza.tpv.data.db.ProductFormatEntity
import es.laterraza.tpv.data.db.SaleEntity
import es.laterraza.tpv.data.db.SaleLineEntity
import es.laterraza.tpv.data.db.SalePaymentEntity
import es.laterraza.tpv.data.db.SaleStatus
import es.laterraza.tpv.data.db.SyncState
import es.laterraza.tpv.data.db.TableEntity
import es.laterraza.tpv.data.db.VoidReasonEntity
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.Formato
import es.laterraza.tpv.domain.carta.NombreFormato
import es.laterraza.tpv.domain.carta.NotaRapida
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Anulacion
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.Gastado
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.cuenta.TipoCuenta
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.Puesto
import es.laterraza.tpv.domain.sala.Zona
import es.laterraza.tpv.domain.venta.LineaVenta
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.Venta

// Conversión entre las filas de Room y el dominio. Es el único sitio que sabe
// que los estados se guardan como el `name` del enum y el dinero como Long.

// --- Carta y sala ---

internal fun FamilyEntity.aDominio() = Familia(id, name, sortOrder, enWeb = webVisible)

internal fun ProductFormatEntity.aDominio() =
    Formato(id, productId, name, Cents(priceCents), costCents?.let(::Cents), sortOrder, nombreId = formatNameId)

internal fun FormatNameEntity.aDominio() = NombreFormato(id, name, sortOrder, isActive)
internal fun NombreFormato.aEntidad() = FormatNameEntity(id, nombre, orden, activo)

/** Null si el producto no tiene ningún formato activo: no se puede vender. */
internal fun ProductEntity.aDominio(
    formatos: List<ProductFormatEntity>,
    alergenos: List<ProductAllergenEntity>,
): Producto? {
    if (formatos.isEmpty()) return null
    return Producto(
        id = id,
        familiaId = familyId,
        nombre = name,
        iva = VatRate(vatRate),
        puestoId = stationId,
        paseId = defaultCourseId,
        formatos = formatos.sortedBy { it.sortOrder }.map { it.aDominio() },
        alergenos = alergenos.map { Alergeno(it.allergen) }.toSet(),
        orden = sortOrder,
        descripcion = description,
        fueraDeCarta = offMenu,
        alergenosRevisados = allergensReviewed,
    )
}

internal fun NotePresetEntity.aDominio() = NotaRapida(id, familyId, text, sortOrder)

internal fun DiningAreaEntity.aDominio() = Zona(id, name, hasTables, sortOrder)

internal fun TableEntity.aDominio() = Mesa(id, areaId, name, seats, sortOrder)

internal fun CourseEntity.aDominio() = Pase(id, name, sortOrder, fireOnSend, isActive, holdWarningMinutes)

internal fun PrepStationEntity.aDominio() = Puesto(id, name, notifyBarOrders, isKitchen, printerId, backupPrinterId)

internal fun VoidReasonEntity.aDominio() =
    MotivoAnulacion(id, text, Gastado.valueOf(consumed), requiresNote, sortOrder)

// --- Cuentas ---

internal fun Cuenta.aEntidad() = OrderEntity(
    id = id,
    kind = tipo.name,
    tableId = mesaId,
    areaId = zonaId,
    label = nombre,
    guests = comensales,
    status = estado.name,
    version = version,
    openedTs = abiertaTs,
    openedByEmployeeId = abiertaPor.empleadoId,
    openedByDeviceId = abiertaPor.dispositivoId,
    firstSentTs = primerEnvioTs,
    precheckTs = precuentaTs,
    closedTs = cerradaTs,
    saleId = ventaId,
    voidReasonId = anulacion?.motivoId,
    voidNote = anulacion?.nota,
    voidedByEmployeeId = anulacion?.empleadoId,
    tableName = mesaNombre,
)

internal fun OrderEntity.aDominio(lineas: List<OrderLineEntity>) = Cuenta(
    id = id,
    tipo = TipoCuenta.valueOf(kind),
    mesaId = tableId,
    zonaId = areaId,
    nombre = label,
    comensales = guests,
    estado = EstadoCuenta.valueOf(status),
    version = version,
    abiertaTs = openedTs,
    abiertaPor = Actor(openedByEmployeeId, openedByDeviceId),
    primerEnvioTs = firstSentTs,
    precuentaTs = precheckTs,
    cerradaTs = closedTs,
    ventaId = saleId,
    // La cuenta se anula y se cierra en el mismo instante: la hora es closed_ts.
    anulacion = voidReasonId?.let {
        Anulacion(
            ts = checkNotNull(closedTs) { "Cuenta $id anulada sin closed_ts" },
            motivoId = it,
            nota = voidNote,
            empleadoId = checkNotNull(voidedByEmployeeId) { "Cuenta $id anulada sin empleado" },
        )
    },
    lineas = lineas.map { it.aDominio() },
    mesaNombre = tableName,
)

internal fun LineaCuenta.aEntidad(cuentaId: String) = OrderLineEntity(
    id = id,
    orderId = cuentaId,
    productId = productoId,
    formatId = formatoId,
    nameSnapshot = nombre,
    formatNameSnapshot = nombreFormato,
    qty = cantidad,
    unitPriceCents = precioUnitario.value,
    unitCostCents = costeUnitario?.value,
    vatRate = iva.percent,
    notes = nota,
    courseId = paseId,
    stationId = puestoId,
    isInvitation = esInvitacion,
    invitationReason = motivoInvitacion,
    status = estado.name,
    createdTs = creadaTs,
    createdByEmployeeId = creadaPor.empleadoId,
    createdByDeviceId = creadaPor.dispositivoId,
    sentTs = enviadaTs,
    firedTs = marchadaTs,
    voidedTs = anulacion?.ts,
    voidReasonId = anulacion?.motivoId,
    voidNote = anulacion?.nota,
    voidedByEmployeeId = anulacion?.empleadoId,
    familyId = familiaId,
    familyNameSnapshot = nombreFamilia,
    formatNameId = nombreFormatoId,
)

internal fun OrderLineEntity.aDominio() = LineaCuenta(
    familiaId = familyId,
    nombreFamilia = familyNameSnapshot,
    nombreFormatoId = formatNameId,
    id = id,
    productoId = productId,
    formatoId = formatId,
    nombre = nameSnapshot,
    nombreFormato = formatNameSnapshot,
    cantidad = qty,
    precioUnitario = Cents(unitPriceCents),
    costeUnitario = unitCostCents?.let(::Cents),
    iva = VatRate(vatRate),
    nota = notes,
    paseId = courseId,
    puestoId = stationId,
    creadaTs = createdTs,
    creadaPor = Actor(createdByEmployeeId, createdByDeviceId),
    estado = EstadoLinea.valueOf(status),
    esInvitacion = isInvitation,
    motivoInvitacion = invitationReason,
    enviadaTs = sentTs,
    marchadaTs = firedTs,
    anulacion = voidReasonId?.let {
        Anulacion(
            ts = checkNotNull(voidedTs) { "Línea $id anulada sin voided_ts" },
            motivoId = it,
            nota = voidNote,
            empleadoId = checkNotNull(voidedByEmployeeId) { "Línea $id anulada sin empleado" },
        )
    },
)

// --- Ventas ---

internal fun Venta.aEntidad() = SaleEntity(
    id = id,
    ticketNumber = ticket,
    timestamp = ts,
    orderId = cuentaId,
    seriesId = serieId,
    number = numero,
    subtotalCents = base.value,
    vatCents = cuota.value,
    totalCents = total.value,
    status = SaleStatus.COMPLETED.value,
    employeeId = empleadoId,
    deviceId = dispositivoId,
    shiftId = turnoId,
    fiscalRecordId = null,
    syncState = SyncState.PENDING.value,
    issuerId = emisorId,
    clientId = clienteId,
)

internal fun LineaVenta.aEntidad(ventaId: String) = SaleLineEntity(
    id = id,
    saleId = ventaId,
    productId = productoId,
    formatId = formatoId,
    nameSnapshot = nombre,
    formatNameSnapshot = nombreFormato,
    quantity = cantidad,
    unitPriceCents = precioUnitario.value,
    unitCostCents = costeUnitario?.value,
    discountPercent = 0,
    vatRate = iva.percent,
    lineTotalCents = importe.value,
    isInvitation = esInvitacion,
    familyId = familiaId,
    familyNameSnapshot = nombreFamilia,
    formatNameId = nombreFormatoId,
)

/** En la fase 1 una venta tiene un solo pago; los pagos mixtos llegan con la tarjeta. */
internal fun Venta.pagoAEntidad() = SalePaymentEntity(
    id = "$id-1",
    saleId = id,
    method = pago.metodo.name,
    amountCents = pago.importe.value,
    cashGivenCents = pago.entregado?.value,
    cashChangeCents = pago.cambio?.value,
)

internal fun SaleLineEntity.aDominio() = LineaVenta(
    id = id,
    productoId = productId,
    formatoId = formatId,
    nombre = nameSnapshot,
    nombreFormato = formatNameSnapshot,
    cantidad = quantity,
    precioUnitario = Cents(unitPriceCents),
    costeUnitario = unitCostCents?.let(::Cents),
    iva = VatRate(vatRate),
    esInvitacion = isInvitation,
    familiaId = familyId,
    nombreFamilia = familyNameSnapshot,
    nombreFormatoId = formatNameId,
)

internal fun SalePaymentEntity.aDominio() = Pago(
    metodo = MetodoPago.valueOf(method),
    importe = Cents(amountCents),
    entregado = cashGivenCents?.let(::Cents),
    cambio = cashChangeCents?.let(::Cents),
)

internal fun SaleEntity.aDominio(lineas: List<SaleLineEntity>, pagos: List<SalePaymentEntity>) = Venta(
    id = id,
    serieId = seriesId,
    numero = number,
    cuentaId = orderId,
    ts = timestamp,
    empleadoId = employeeId,
    dispositivoId = deviceId,
    lineas = lineas.map { it.aDominio() },
    pago = pagos.first().aDominio(),
    emisorId = issuerId,
    turnoId = shiftId,
    clienteId = clientId,
)

internal fun Emisor.aEntidad() = IssuerVersionEntity(
    id = id, ts = ts, employeeId = empleadoId, tradeName = nombreComercial, holderName = titular, nif = nif,
    addressLine1 = direccion1, addressLine2 = direccion2, phone = telefono,
)

internal fun IssuerVersionEntity.aDominio() = Emisor(
    id = id, nombreComercial = tradeName, titular = holderName, nif = nif,
    direccion1 = addressLine1, direccion2 = addressLine2, telefono = phone, ts = ts, empleadoId = employeeId,
)

internal fun PrinterEntity.aDominio() = Impresora(id, name, host, port, columns, hasDrawer, isActive, createdTs)

internal fun Impresora.aEntidad() = PrinterEntity(id, nombre, host, puerto, columnas, tieneCajon, activa, creadaTs)

// --- Trabajos de impresión ---

internal fun PrintJobEntity.aDominio() = TrabajoImpresion(
    id = id,
    tipo = TipoTrabajo.valueOf(kind),
    origenId = sourceId,
    puestoId = stationId,
    esCopia = isCopy,
    estado = EstadoTrabajo.valueOf(status),
    intentos = attempts,
    siguienteIntentoTs = nextAttemptTs,
    ultimoError = lastError,
    desviado = diverted,
    impresoEnId = printedOnPrinterId,
    creadoTs = createdTs,
    impresoTs = printedTs,
    creadoPor = createdByEmployeeId,
    textoExtra = extraText,
)

internal fun TrabajoImpresion.aEntidad() = PrintJobEntity(
    id = id,
    kind = tipo.name,
    sourceId = origenId,
    stationId = puestoId,
    isCopy = esCopia,
    status = estado.name,
    attempts = intentos,
    nextAttemptTs = siguienteIntentoTs,
    lastError = ultimoError,
    diverted = desviado,
    printedOnPrinterId = impresoEnId,
    createdTs = creadoTs,
    printedTs = impresoTs,
    createdByEmployeeId = creadoPor,
    extraText = textoExtra,
)
