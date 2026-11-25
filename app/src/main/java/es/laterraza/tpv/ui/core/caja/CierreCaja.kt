package es.laterraza.tpv.ui.core.caja

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import es.laterraza.tpv.application.cuenta.CobroConTarjeta
import es.laterraza.tpv.application.cuenta.CobrosDelTurno
import es.laterraza.tpv.application.copias.AvisoCopia
import es.laterraza.tpv.data.sistema.RelojDelSistema
import es.laterraza.tpv.domain.caja.DENOMINACIONES
import es.laterraza.tpv.domain.caja.MotivoDescuadre
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.caja.numeroZ
import es.laterraza.tpv.domain.gestion.ReglasPin
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet
import es.laterraza.tpv.ui.core.cobro.leerImporte
import es.laterraza.tpv.ui.core.cobro.COBRO_SIN_VENTA
import es.laterraza.tpv.ui.core.cobro.DialogoNumeroOperacion
import es.laterraza.tpv.ui.core.cobro.DialogoResolverTarjeta
import es.laterraza.tpv.ui.core.cuenta.CampoPinEncargado
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

private const val LIMITE_NOTA_CIERRE = 80

/** Etiqueta de la cantidad de una denominación en las pruebas: `cantidad-500`. */
internal fun etiquetaCantidad(denominacion: Long) = "cantidad-$denominacion"

internal const val ETIQUETA_TOTAL_ESCRITO = "total-escrito"

/** «Sobran 5,50 €», «Faltan 5,50 €» o «Cuadra». */
internal fun textoDescuadre(descuadre: Cents): String = when {
    descuadre.isZero() -> "Cuadra"
    descuadre.isPositive() -> "Sobran ${descuadre.format()}"
    else -> "Faltan ${Cents(-descuadre.value).format()}"
}

/** Lo que se retira: «Retira 294,00 € y deja el fondo de 150,00 €», o el aviso si no llega. */
internal fun textoRetirada(retirada: Cents, contado: Cents, fondoFijo: Cents?): String = when {
    fondoFijo == null -> "Retira ${retirada.format()}"
    contado < fondoFijo -> "Lo contado no llega al fondo de ${fondoFijo.format()}: no se retira nada"
    retirada.isZero() -> "No se retira nada: queda el fondo de ${fondoFijo.format()}"
    else -> "Retira ${retirada.format()} y deja el fondo de ${fondoFijo.format()}"
}

/**
 * El cierre de caja a pantalla completa, por pasos: cuentas abiertas, recuento ciego y resultado con
 * la retirada (y el PIN del encargado si [pidePin]; el encargado identificado no lo escribe y se entrega
 * `null`). Antes del resultado no se enseña el importe esperado. Atrás vuelve un paso sin guardar nada.
 */
@Composable
fun CierreCaja(
    paso: PasoCierre,
    errorPin: String?,
    ocupado: Boolean,
    alCerrarIgualmente: () -> Unit,
    alSeguirAlRecuento: () -> Unit,
    errorNumero: String?,
    alAnadirNumero: (cobro: CobroConTarjeta, numero: String, alTerminar: () -> Unit) -> Unit,
    alDescartarErrorNumero: () -> Unit,
    alContar: (Recuento) -> Unit,
    alCerrarCaja: (pin: String?, motivo: MotivoDescuadre?, nota: String?) -> Unit,
    alVolver: () -> Unit,
    alTerminar: () -> Unit,
    pidePin: Boolean,
    alResolverTarjeta: (intentoId: String, cobrado: Boolean, numero: String?, pin: String?, alTerminar: () -> Unit) -> Unit =
        { _, _, _, _, _ -> },
    pidePinResolver: Boolean = false,
    alRefrescarTarjeta: () -> Unit = {},
    alExportarCopia: () -> Unit = {},
    zona: ZoneId = RelojDelSistema.ZONA_BAR,
) {
    Dialog(
        onDismissRequest = if (paso is PasoCierre.Hecho) alTerminar else alVolver,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        Surface(Modifier.fillMaxSize().dialogoDeTablet(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Cierre de caja", style = MaterialTheme.typography.headlineMedium)
                when (paso) {
                    is PasoCierre.TarjetaSinResolver ->
                        PasoSinResolver(paso, ocupado, errorPin, pidePinResolver, alResolverTarjeta, alRefrescarTarjeta, alVolver)
                    is PasoCierre.CuentasAbiertas -> PasoCuentasAbiertas(paso.nombres, alCerrarIgualmente, alVolver)
                    is PasoCierre.Tarjeta -> PasoTarjeta(
                        paso, ocupado, errorNumero, zona, alAnadirNumero, alDescartarErrorNumero, alSeguirAlRecuento, alVolver,
                    )
                    PasoCierre.Recuento -> PasoRecuento(ocupado, alContar, alVolver)
                    is PasoCierre.Resultado -> PasoResultado(paso, pidePin, errorPin, ocupado, alCerrarCaja, alVolver)
                    is PasoCierre.Hecho -> PasoHecho(paso.numeroZ, paso.avisoCopia, alExportarCopia, alTerminar)
                    PasoCierre.Ninguno -> Unit
                }
            }
        }
    }
}

/** El aviso de un cobro con tarjeta sin resolver (spec §6). */
internal fun textoSinResolver(mesa: String): String = "Hay un cobro con tarjeta sin resolver en la mesa $mesa"

/** Cada cuánto se vuelve a mirar, en el cierre, si los cobros que esperan al datáfono han acabado. */
private const val CADA_REFRESCO_ESPERA_MS = 3_000L

/**
 * Los cobros con tarjeta sin resolver (spec §6): bloquean el cierre. Cada uno con «Resolver a mano», el mismo diálogo
 * que en la pantalla de cobro, sin abrir la mesa; el que aún espera al datáfono, con «Esperando al datáfono…» y sin
 * botón (el cliente aún puede pagar), y la lista se vuelve a leer sola hasta que acaba. El error al resolver uno
 * sale aquí. Resueltos todos, el cierre sigue solo.
 */
@Composable
private fun ColumnScope.PasoSinResolver(
    paso: PasoCierre.TarjetaSinResolver,
    ocupado: Boolean,
    errorPin: String?,
    pidePin: Boolean,
    alResolver: (String, Boolean, String?, String?, () -> Unit) -> Unit,
    alRefrescar: () -> Unit,
    alVolver: () -> Unit,
) {
    // El intento que se está resolviendo; se olvida al resolverlo o cancelar.
    var resolviendo by remember { mutableStateOf<IntentoCobroTarjeta?>(null) }
    if (paso.esperando.isNotEmpty()) {
        LaunchedEffect(paso.esperando) {
            while (true) {
                delay(CADA_REFRESCO_ESPERA_MS)
                alRefrescar()
            }
        }
    }
    paso.error?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error) }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for ((intento, mesa) in paso.pendientes) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    textoSinResolver(mesa),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
                Text(intento.importe.format(), style = MaterialTheme.typography.titleMedium)
                if (intento.id in paso.esperando) {
                    Text("Esperando al datáfono…", style = MaterialTheme.typography.titleMedium)
                } else {
                    OutlinedButton(onClick = { resolviendo = intento }, enabled = !ocupado) { Text("Resolver a mano") }
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        OutlinedButton(onClick = alVolver) { Text("Volver") }
    }

    resolviendo?.let { i ->
        DialogoResolverTarjeta(
            importe = i.importe,
            ocupado = ocupado,
            alResolver = { cobrado, numero, pin -> alResolver(i.id, cobrado, numero, pin) { resolviendo = null } },
            alCancelar = { resolviendo = null },
            pidePin = pidePin,
            errorPin = errorPin,
        )
    }
}

@Composable
private fun ColumnScope.PasoCuentasAbiertas(nombres: List<String>, alCerrarIgualmente: () -> Unit, alVolver: () -> Unit) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Hay cuentas sin cobrar", style = MaterialTheme.typography.titleLarge)
        Text("Si cierras ahora, no cuentan en este turno y se cobrarán en el siguiente.")
        for (nombre in nombres) Text("· $nombre", style = MaterialTheme.typography.titleMedium)
    }
    BotonesDelPaso(alVolver) { Button(onClick = alCerrarIgualmente) { Text("Cerrar igualmente") } }
}

/** «3 cobros · 50,50 €»: lo que se compara con el número de operaciones y el total del cierre del datáfono. */
internal fun textoCobrosTarjeta(cobros: CobrosDelTurno): String =
    "${cobros.numero} ${if (cobros.numero == 1) "cobro" else "cobros"} · ${cobros.total.format()}"

private val HORA = DateTimeFormatter.ofPattern("HH:mm")

/**
 * Los cobros con tarjeta manual del turno, antes del recuento (spec §4): arriba cuántos y el total; los «Sin recibo»
 * primero, destacados y con «Añadir nº» si quien cierra puede cobrar sin PIN; después los que tienen número. No
 * exige completar nada.
 */
@Composable
private fun ColumnScope.PasoTarjeta(
    paso: PasoCierre.Tarjeta,
    ocupado: Boolean,
    errorNumero: String?,
    zona: ZoneId,
    alAnadirNumero: (CobroConTarjeta, String, () -> Unit) -> Unit,
    alDescartarErrorNumero: () -> Unit,
    alSeguirAlRecuento: () -> Unit,
    alVolver: () -> Unit,
) {
    // El cobro al que se está añadiendo el número; se olvida al guardar o cancelar.
    var anadiendo by remember { mutableStateOf<CobroConTarjeta?>(null) }
    val sinNumero = paso.cobros.cobros.filter { it.numero == null }
    val conNumero = paso.cobros.cobros.filter { it.numero != null }

    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Cobros con tarjeta del turno", style = MaterialTheme.typography.titleLarge)
        if (paso.cobros.cobros.isNotEmpty()) {
            Text(textoCobrosTarjeta(paso.cobros), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("Compáralo con el cierre del datáfono.", style = MaterialTheme.typography.bodyMedium)
        }
        // Aprobados que no dejaron venta (spec §4.2): no bloquean, pero hay que devolverlos en el datáfono.
        for (i in paso.sinVenta) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(Instant.ofEpochMilli(i.actualizadoTs).atZone(zona).format(HORA), style = MaterialTheme.typography.titleMedium)
                Text(
                    COBRO_SIN_VENTA,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
                Text(i.importe.format(), style = MaterialTheme.typography.titleMedium)
            }
        }
        if (sinNumero.isNotEmpty()) {
            Text(
                "Sin recibo (${sinNumero.size})",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.error,
            )
            for (c in sinNumero) {
                FilaCobroTarjeta(c, zona, destacada = true) {
                    if (paso.puedeAnadir) {
                        OutlinedButton(onClick = { alDescartarErrorNumero(); anadiendo = c }, enabled = !ocupado) { Text("Añadir nº") }
                    }
                }
            }
        }
        if (conNumero.isNotEmpty()) {
            Text("Con número", style = MaterialTheme.typography.titleMedium)
            for (c in conNumero) FilaCobroTarjeta(c, zona, destacada = false) { Text("Op. ${c.numero}") }
        }
    }
    BotonesDelPaso(alVolver) { Button(onClick = alSeguirAlRecuento, enabled = !ocupado) { Text("Seguir al recuento") } }

    anadiendo?.let { c ->
        DialogoNumeroOperacion(
            titulo = "${c.etiqueta} · ${c.importe.format()}",
            textoConfirmar = "Guardar",
            ocupado = ocupado,
            alConfirmar = { numero -> alAnadirNumero(c, numero) { anadiendo = null } },
            alCancelar = {
                anadiendo = null
                alDescartarErrorNumero()
            },
            error = errorNumero,
        )
    }
}

@Composable
private fun FilaCobroTarjeta(c: CobroConTarjeta, zona: ZoneId, destacada: Boolean, fin: @Composable () -> Unit) {
    val estilo = if (destacada) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(Instant.ofEpochMilli(c.ts).atZone(zona).format(HORA), style = estilo)
        Text(c.etiqueta, style = estilo, modifier = Modifier.weight(1f))
        Text(c.importe.format(), style = estilo)
        fin()
    }
}

@Composable
private fun ColumnScope.PasoRecuento(ocupado: Boolean, alContar: (Recuento) -> Unit, alVolver: () -> Unit) {
    // Los textos se quedan aquí: al salir del paso se olvidan, y al volver desde el resultado se cuenta de nuevo.
    var cantidades by rememberSaveable { mutableStateOf(List(DENOMINACIONES.size) { "" }) }
    var escribiendoTotal by rememberSaveable { mutableStateOf(false) }
    var totalEscrito by rememberSaveable { mutableStateOf("") }

    val piezas = DENOMINACIONES.indices.associate { DENOMINACIONES[it] to (cantidades[it].toIntOrNull() ?: 0) }
    val recuento = if (escribiendoTotal) {
        leerImporte(totalEscrito)?.let(Recuento::deTotal)
    } else {
        Recuento.dePiezas(piezas)
    }

    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Cuenta lo que hay en la caja", style = MaterialTheme.typography.titleLarge)
        if (escribiendoTotal) {
            OutlinedTextField(
                value = totalEscrito,
                onValueChange = { totalEscrito = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(10) },
                label = { Text("Total contado (€)") },
                singleLine = true,
                isError = totalEscrito.isNotEmpty() && recuento == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth().testTag(ETIQUETA_TOTAL_ESCRITO),
            )
            OutlinedButton(onClick = { escribiendoTotal = false }) { Text("Contar por billetes y monedas") }
        } else {
            for (par in DENOMINACIONES.indices.chunked(3)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    for (i in par) {
                        OutlinedTextField(
                            value = cantidades[i],
                            onValueChange = { v -> cantidades = cantidades.toMutableList().also { it[i] = v.filter(Char::isDigit).take(4) } },
                            label = { Text(Cents(DENOMINACIONES[i]).format()) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                            modifier = Modifier.weight(1f).testTag(etiquetaCantidad(DENOMINACIONES[i])),
                        )
                    }
                }
            }
            OutlinedButton(onClick = { escribiendoTotal = true }) { Text("Escribir el total") }
        }
        Text(
            "Total contado: ${(recuento?.total ?: Cents.ZERO).format()}",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
    }
    BotonesDelPaso(alVolver) {
        Button(onClick = { alContar(recuento!!) }, enabled = !ocupado && recuento != null) { Text("Continuar") }
    }
}

@Composable
private fun ColumnScope.PasoResultado(
    paso: PasoCierre.Resultado,
    pidePin: Boolean,
    errorPin: String?,
    ocupado: Boolean,
    alCerrarCaja: (String?, MotivoDescuadre?, String?) -> Unit,
    alVolver: () -> Unit,
) {
    var motivo by rememberSaveable { mutableStateOf<MotivoDescuadre?>(null) }
    var nota by rememberSaveable { mutableStateOf("") }
    // El PIN no se guarda en el estado de la actividad; un PIN malo lo vacía para reintentar.
    var pin by remember { mutableStateOf("") }
    LaunchedEffect(errorPin) { if (errorPin != null) pin = "" }
    val descuadre = paso.descuadre
    val hayDescuadre = !descuadre.isZero()

    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Esperado: ${paso.arqueo.esperado.format()}", style = MaterialTheme.typography.titleMedium)
        Text("Contado: ${paso.contado.format()}", style = MaterialTheme.typography.titleMedium)
        Text(
            textoDescuadre(descuadre),
            style = MaterialTheme.typography.headlineSmall,
            color = if (hayDescuadre) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        if (hayDescuadre) {
            Text("¿Por qué no cuadra?", style = MaterialTheme.typography.titleMedium)
            for (m in MotivoDescuadre.entries) {
                Row(
                    Modifier.fillMaxWidth().selectable(selected = motivo == m, role = Role.RadioButton, onClick = { motivo = m }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = motivo == m, onClick = null)
                    Text(m.texto, modifier = Modifier.padding(start = 8.dp))
                }
            }
            // La nota es opcional con cualquier motivo y obligatoria con «Otro» (spec §5.1).
            OutlinedTextField(
                value = nota,
                onValueChange = { nota = it.take(LIMITE_NOTA_CIERRE) },
                label = { Text(if (motivo?.pideNota == true) "Nota" else "Nota (opcional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Text(
            textoRetirada(paso.retirada, paso.contado, paso.fondoFijo),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        if (pidePin) CampoPinEncargado(pin, errorPin) { pin = it }
    }
    BotonesDelPaso(alVolver) {
        val completo = (!pidePin || pin.length >= ReglasPin.MINIMO) &&
            (!hayDescuadre || (motivo != null && (motivo?.pideNota != true || nota.isNotBlank())))
        Button(
            onClick = { alCerrarCaja(pin.takeIf { pidePin }, motivo.takeIf { hayDescuadre }, nota.takeIf { hayDescuadre }) },
            enabled = !ocupado && completo,
        ) { Text("Cerrar caja") }
    }
}

/** «Hace N días que no hay copia» o «Aún no hay ninguna copia de seguridad». */
internal fun textoAvisoCopia(dias: Int?): String =
    if (dias == null) "Aún no hay ninguna copia de seguridad" else "Hace $dias días que no hay copia"

@Composable
private fun ColumnScope.PasoHecho(numeroZ: Int, aviso: AvisoCopia?, alExportarCopia: () -> Unit, alTerminar: () -> Unit) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Caja cerrada · ${numeroZ(numeroZ)}", style = MaterialTheme.typography.headlineMedium)
        Text("El Z se está imprimiendo.")
        if (aviso != null) {
            Text(textoAvisoCopia(aviso.dias), style = MaterialTheme.typography.titleMedium)
            if (!aviso.puedeExportar) Text("El encargado la hace en Gestión › Copias.")
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        when {
            aviso == null -> Button(onClick = alTerminar) { Text("Listo") }
            aviso.puedeExportar -> {
                OutlinedButton(onClick = alTerminar) { Text("Más tarde") }
                Spacer(Modifier.width(12.dp))
                Button(onClick = alExportarCopia) { Text("Exportar ahora") }
            }
            else -> Button(onClick = alTerminar) { Text("Entendido") }
        }
    }
}

@Composable
private fun BotonesDelPaso(alVolver: () -> Unit, principal: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        OutlinedButton(onClick = alVolver) { Text("Volver") }
        principal()
    }
}
