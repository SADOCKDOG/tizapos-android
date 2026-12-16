package es.laterraza.tpv.data.fiscal

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.fiscal.EstadoEnvioFiscal
import es.laterraza.tpv.application.fiscal.FacturaConAviso
import es.laterraza.tpv.application.fiscal.FiscalDeliveryRepository
import es.laterraza.tpv.application.gestion.GuardarEmisor
import es.laterraza.tpv.data.fiscal.aeat.AndroidKeyChainCertificateProvider
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.emisor.BorradorEmisor
import es.laterraza.tpv.ui.core.acceso.dialogoDeTablet
import es.laterraza.tpv.ui.core.gestion.SeccionEnvios
import es.laterraza.tpv.ui.core.gestion.actividad
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

internal data class VistaEnvios(
    val pruebas: Boolean,
    val conectada: Boolean,
    val conCertificado: Boolean,
    val cola: EstadoEnvioFiscal,
    val avisos: List<FacturaConAviso>,
)

/** Qué pasó en el último intento, para quien está en la caja. La clave es la de `ErrorEnvioFiscal`. */
internal fun textoDelError(clave: String): String = when (clave.substringBefore(':')) {
    "CONFIGURACION" -> "Falta el certificado o la AEAT no lo acepta"
    "RED" -> "No hay conexión a internet"
    "TIMEOUT" -> "La AEAT no contestó: se reenviará lo mismo"
    "RESPUESTA_INVALIDA" -> "La AEAT contestó algo que no se entiende: se reenviará lo mismo"
    "SOAP_SERVER" -> "La AEAT tiene una avería"
    "SOAP_CLIENT" -> "La AEAT no admite la petición" + clave.substringAfter(':', "").let { if (it.isEmpty()) "" else " (código $it)" }
    else -> "Fallo al enviar"
}

internal fun textoDelAviso(a: FacturaConAviso): String =
    "${a.numSerie}: " + (if (a.aceptada) "aceptada con errores" else "rechazada por la AEAT") +
        (if (a.codigos.isEmpty()) "" else a.codigos.joinToString(prefix = " (código ", postfix = ")"))

/**
 * Los envíos a la AEAT en Gestión › Fiscal de la app de pruebas: activar las facturas con datos inventados, elegir el
 * certificado, conectarse al entorno de pruebas y ver cómo va la cola. No enseña ningún NIF ni lo que se envía.
 */
class EnviosDePruebas(
    private val modo: ModoFiscalDePruebas,
    private val sesion: SesionAeatPruebas,
    private val certificado: AndroidKeyChainCertificateProvider,
    private val entrega: FiscalDeliveryRepository,
    private val guardarEmisor: GuardarEmisor,
    private val reloj: Clock,
    private val zona: ZoneId,
    private val elegirEnAndroid: (Activity, (alias: String?) -> Unit) -> Unit,
) : SeccionEnvios {

    override val emite: StateFlow<Boolean> = modo.perfil

    internal val estado: Flow<VistaEnvios> =
        combine(modo.perfil, sesion.estado, certificado.elegido, entrega.observarEstado(), entrega.observarAvisos(), ::VistaEnvios)

    /** Pone los datos fiscales inventados (pide sesión del encargado, como cualquier cambio) y empieza a facturar. */
    internal suspend fun activar() {
        guardarEmisor(BorradorEmisor(nombreComercial = "BAR DE PRUEBAS", titular = "TITULAR SINTETICO", nif = PerfilFiscal.SINTETICO.nif))
        modo.perfilSintetico = true
    }

    internal fun desactivar() {
        sesion.cerrar()
        modo.perfilSintetico = false
    }

    private val hora = DateTimeFormatter.ofPattern("HH:mm")

    @Composable
    override fun Contenido() {
        val v = remember { estado }.collectAsState(null).value ?: return
        val alcance = rememberCoroutineScope()
        val pantalla = LocalContext.current.actividad()
        var confirmando by remember { mutableStateOf<Confirmacion?>(null) }
        var fallo by remember { mutableStateOf<String?>(null) }
        fun hacer(bloque: suspend () -> Unit) {
            fallo = null
            alcance.launch {
                try {
                    bloque()
                } catch (e: ErrorCuenta) {
                    fallo = e.message
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            HorizontalDivider()
            Text("Envíos a la AEAT (app de pruebas)", style = MaterialTheme.typography.titleMedium)
            Interruptor("Facturar con datos inventados", v.pruebas, TAG_FACTURAR) { si ->
                if (si) confirmando = Confirmacion.FACTURAR else hacer { desactivar() }
            }
            if (v.pruebas) {
                Text(
                    if (v.conCertificado) "Certificado de pruebas: elegido" else "Certificado de pruebas: sin elegir",
                    style = MaterialTheme.typography.bodyLarge,
                )
                OutlinedButton(onClick = { pantalla?.let { a -> elegirEnAndroid(a) { alias -> if (alias != null) certificado.alias = alias } } }) {
                    Text("Elegir certificado de pruebas")
                }
                Interruptor("Conectar con la AEAT de pruebas", v.conectada, TAG_CONECTAR, activo = v.conCertificado || v.conectada) { si ->
                    if (si) confirmando = Confirmacion.CONECTAR else sesion.cerrar()
                }
                Text(
                    if (v.conectada) "Los envíos salen al entorno de pruebas de la AEAT." else "Sin conectar: contesta una AEAT de mentira.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Cola(v) { hacer { entrega.reanudar(reloj.ahora()) } }
            }
            fallo?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }

        confirmando?.let { c ->
            AlertDialog(
                onDismissRequest = { confirmando = null },
                modifier = Modifier.dialogoDeTablet(),
                title = { Text(c.titulo) },
                text = { Text(c.texto) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmando = null
                        hacer { if (c == Confirmacion.FACTURAR) activar() else sesion.abrir() }
                    }) { Text(c.boton) }
                },
                dismissButton = { TextButton(onClick = { confirmando = null }) { Text("Cancelar") } },
            )
        }
    }

    private enum class Confirmacion(val titulo: String, val texto: String, val boton: String) {
        FACTURAR(
            "¿Facturar con datos inventados?",
            "Los datos fiscales del bar de esta app se cambian por unos inventados, y cada cobro saca su factura con QR. Los tickets no valen.",
            "Facturar en pruebas",
        ),
        CONECTAR(
            "¿Conectar con la AEAT de pruebas?",
            "Las facturas inventadas pendientes se enviarán por internet al entorno de pruebas de la AEAT con tu certificado. Se desconecta sola al cerrar la app.",
            "Conectar",
        ),
    }

    @Composable
    private fun Cola(v: VistaEnvios, alReanudar: () -> Unit) {
        val cola = v.cola
        Text("Pendientes de enviar: ${cola.pendientes}", style = MaterialTheme.typography.bodyLarge)
        val parada = cola.detenidaPor
        if (parada != null) {
            Text(
                "Envíos detenidos. ${textoDelError(parada)}. No sale nada hasta volver a enviar.",
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge,
            )
            Button(onClick = alReanudar) { Text("Volver a enviar") }
        } else {
            cola.ultimoError?.let { Text("${textoDelError(it)}.", style = MaterialTheme.typography.bodyMedium) }
            cola.proximoIntentoTs?.let {
                val cuando = if (it <= reloj.ahora()) "ahora" else Instant.ofEpochMilli(it).atZone(zona).format(hora)
                Text("Próximo envío: $cuando", style = MaterialTheme.typography.bodyLarge)
            }
        }
        cola.ultimoCsv?.let { Text("Último justificante (CSV): $it", style = MaterialTheme.typography.bodyMedium) }
        v.avisos.forEach { Text(textoDelAviso(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge) }
    }

    @Composable
    private fun Interruptor(texto: String, puesto: Boolean, tag: String, activo: Boolean = true, alCambiar: (Boolean) -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Switch(puesto, alCambiar, modifier = Modifier.testTag(tag), enabled = activo)
            Text(texto, style = MaterialTheme.typography.bodyLarge)
        }
    }

    internal companion object {
        const val TAG_FACTURAR = "facturar-en-pruebas"
        const val TAG_CONECTAR = "conectar-aeat"
    }
}
