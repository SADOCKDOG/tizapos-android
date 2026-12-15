package es.laterraza.tpv.ui.core.cobro

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.DatosFactura
import es.laterraza.tpv.domain.venta.DestinatarioFiscal
import es.laterraza.tpv.domain.venta.ErrorFiscal
import es.laterraza.tpv.domain.venta.IdentificacionDestinatario
import es.laterraza.tpv.domain.venta.OperacionFacturable
import es.laterraza.tpv.domain.venta.TipoDocumentoFactura
import es.laterraza.tpv.domain.venta.TipoIdOtroAeat
import es.laterraza.tpv.domain.venta.validarDatosFactura
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet

internal fun nombreDe(tipo: TipoDocumentoFactura): String = when (tipo) {
    TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA -> "Factura simplificada"
    TipoDocumentoFactura.SIMPLIFICADA_CUALIFICADA_ART_7_2_7_3 -> "Simplificada con datos del cliente"
    TipoDocumentoFactura.COMPLETA_ART_6 -> "Factura completa"
}

internal fun textoDe(e: ErrorFiscal): String = when (e) {
    is ErrorFiscal.LimiteSimplificada -> "Pasa de 3.000 €: hace falta factura completa"
    ErrorFiscal.OperacionNoElegible -> "Esta venta necesita factura completa"
    ErrorFiscal.DatosDestinatarioRequeridos -> "Faltan el nombre y el domicilio del cliente"
    ErrorFiscal.IdentificacionDestinatarioRequerida -> "Falta el NIF o el documento del cliente"
    ErrorFiscal.TipoIdentificacionAlternativaRequerido -> "Elige el tipo de documento"
    ErrorFiscal.CodigoPaisRequerido -> "Falta el país del documento"
    ErrorFiscal.CombinacionIdentificacionInvalida -> "Ese tipo de documento no vale para ese país"
    ErrorFiscal.IdentificacionInconsistente -> "Escribe el NIF o el otro documento, no los dos"
}

private fun nombreDe(tipo: TipoIdOtroAeat): String = when (tipo) {
    TipoIdOtroAeat.NIF_IVA -> "NIF-IVA"
    TipoIdOtroAeat.PASAPORTE -> "Pasaporte"
    TipoIdOtroAeat.DOCUMENTO_OFICIAL_RESIDENCIA -> "Documento de su país"
    TipoIdOtroAeat.CERTIFICADO_RESIDENCIA -> "Certificado de residencia"
    TipoIdOtroAeat.OTRO_DOCUMENTO_PROBATORIO -> "Otro probatorio"
    TipoIdOtroAeat.NO_CENSADO -> "No censado"
}

private val NIF = Regex("[A-Z0-9]{9}")
private val PAIS = Regex("[A-Z]{2}")

/**
 * Qué factura se hace al cobrar y, si hace falta, los datos del cliente. Solo se abre emitiendo facturas (la app de
 * pruebas con el perfil sintético). Lo escrito vive aquí y no se guarda hasta «Usar esta factura»; los datos no se
 * sacan de la ficha del fiado.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DialogoFactura(inicial: DatosFactura, total: Cents, alUsar: (DatosFactura) -> Unit, alCancelar: () -> Unit) {
    val cliente = inicial.destinatario
    var tipo by remember { mutableStateOf(inicial.tipoDocumento) }
    var nombre by remember { mutableStateOf(cliente?.nombreRazon.orEmpty()) }
    var domicilio by remember { mutableStateOf(cliente?.domicilio.orEmpty()) }
    var conNif by remember { mutableStateOf(cliente?.identificacion?.idFiscalAlternativo == null) }
    var nif by remember { mutableStateOf(cliente?.identificacion?.nif.orEmpty()) }
    var otro by remember { mutableStateOf(cliente?.identificacion?.idFiscalAlternativo.orEmpty()) }
    var pais by remember { mutableStateOf(cliente?.identificacion?.codigoPais.orEmpty()) }
    var tipoOtro by remember { mutableStateOf(cliente?.identificacion?.tipoIdOtro) }

    val conCliente = tipo != TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA
    val datos = if (!conCliente) {
        DatosFactura(tipo)
    } else {
        DatosFactura(
            tipo,
            DestinatarioFiscal(
                nombre.trim(), domicilio.trim(),
                if (conNif) {
                    IdentificacionDestinatario(nif = nif.normal().ifEmpty { null })
                } else {
                    IdentificacionDestinatario(
                        codigoPais = pais.normal().ifEmpty { null },
                        idFiscalAlternativo = otro.trim().ifEmpty { null },
                        tipoIdOtro = tipoOtro,
                    )
                },
            ),
        )
    }
    val nifMalo = conCliente && conNif && nif.isNotBlank() && !NIF.matches(nif.normal())
    val paisMalo = conCliente && !conNif && pais.isNotBlank() && !PAIS.matches(pais.normal())
    val errores = validarDatosFactura(datos, total, OperacionFacturable.HOSTELERIA_RESTAURACION)

    AlertDialog(
        onDismissRequest = alCancelar,
        modifier = Modifier.dialogoDeTablet(),
        title = { Text("¿Qué factura se hace?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TipoDocumentoFactura.entries.forEach { t ->
                        FilterChip(selected = t == tipo, onClick = { tipo = t }, label = { Text(nombreDe(t)) })
                    }
                }
                if (conCliente) {
                    Campo("Nombre o razón social", nombre) { nombre = it }
                    Campo("Domicilio", domicilio) { domicilio = it }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = conNif, onClick = { conNif = true }, label = { Text("NIF español") })
                        FilterChip(selected = !conNif, onClick = { conNif = false }, label = { Text("Otro documento") })
                    }
                    if (conNif) {
                        Campo("NIF", nif, error = "Son 9 letras y números".takeIf { nifMalo }, ultimo = true) { nif = it }
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TipoIdOtroAeat.entries.forEach { t ->
                                FilterChip(selected = t == tipoOtro, onClick = { tipoOtro = t }, label = { Text(nombreDe(t)) })
                            }
                        }
                        Campo("Número del documento", otro) { otro = it }
                        Campo("País (dos letras)", pais, error = "Por ejemplo, FR".takeIf { paisMalo }, ultimo = true) { pais = it }
                    }
                }
                errores.forEach { Text(textoDe(it)) }
            }
        },
        confirmButton = {
            TextButton(onClick = { alUsar(datos) }, enabled = errores.isEmpty() && !nifMalo && !paisMalo) {
                Text("Usar esta factura")
            }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}

private fun String.normal() = trim().uppercase()

@Composable
private fun Campo(etiqueta: String, valor: String, error: String? = null, ultimo: Boolean = false, alCambiar: (String) -> Unit) {
    OutlinedTextField(
        value = valor,
        onValueChange = alCambiar,
        label = { Text(etiqueta) },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Words,
            imeAction = if (ultimo) ImeAction.Done else ImeAction.Next,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}
