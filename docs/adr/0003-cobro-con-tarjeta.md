# ADR 0003 — Cobro con tarjeta: Comercia (DX4000) y SumUp tras un mismo puerto

- **Estado:** Aceptado
- **Fecha:** 2026-10-10 (actualizado el 2026-11-23 con la entrega 2 de la fase 6 y el 2026-12-30 con la conexión con Comercia)
- **Sustituye a:** la decisión **D3** ("sin SumUp, otro PSP") del
  [diseño técnico](../diseno/2026-10-09-terraza-tpv-design.md), y matiza la
  restricción 1 de [ADR 0001](0001-stack-tecnologico.md)
- **Relacionado:** [ADR 0002 — Core y comanderas](0002-core-y-comanderas.md)

## Contexto

- El bar cobra hoy con un **Ingenico AXIUM DX4000** de CaixaBank, operado por
  **Comercia Global Payments**. Comercia ofrece la **InStore Payment API** para
  que un TPV externo envíe el importe al datáfono.
- El albarán incluye un **SumUp Air**. La documentación anterior decía que era "un
  dispositivo cerrado". **Era incorrecto:** SumUp publica un SDK de Android que
  admite el Air. El motivo real para no usarlo en producción es que **el dueño no
  tiene cuenta SumUp y no quiere depender de SumUp para cobrar**. Un lector SumUp
  no se puede reutilizar con otro firmware: sus claves de pago son de SumUp.
- La apiKey de Comercia todavía no está y su integración tarda unos 21 días. Para
  no bloquear el desarrollo se ha abierto una **cuenta developer de SumUp** con un
  **lector virtual Solo**. Es una plataforma de pagos real contra la que validar
  nuestro lado de la integración.

La restricción "sin terceros para el cobro" de ADR 0001 no se sostiene: cobrar con
tarjeta exige siempre una entidad de pago. **Lo que se mantiene es "sin terceros
para la facturación":** el ticket y la cadena Veri*Factu los genera siempre nuestro
SIF, nunca el proveedor de pago.

## Decisión

### Un puerto, varios adaptadores

```kotlin
interface CardPaymentPort {
    val proveedor: ProveedorTarjeta

    /** Pide al terminal que cobre. Llama a alReferencia en cuanto el proveedor da su referencia, antes del resultado. */
    suspend fun charge(request: ChargeRequest, alReferencia: suspend (ProviderRef) -> Unit): ChargeResult

    /** Consulta el estado de un intento cuyo resultado fue Unknown. */
    suspend fun queryStatus(referenciaCliente: String, ref: ProviderRef?): ChargeResult

    /** Cancela, solo si el terminal aún no ha leído la tarjeta. */
    suspend fun cancel(ref: ProviderRef?): Boolean
}

sealed interface ChargeResult {
    data class Approved(val ref: ProviderRef, val codigoTransaccion: String, val importe: Cents? = null) : ChargeResult
    data class Declined(val ref: ProviderRef?, val motivo: String?) : ChargeResult
    data class Cancelled(val ref: ProviderRef?) : ChargeResult
    data class Unknown(val ref: ProviderRef?) : ChargeResult   // timeout, red, terminal ocupado
}
```

**Sin datos de tarjeta.** `Approved` ya no lleva `cardLast4` (la primera versión de este
ADR sí): la app no guarda número, caducidad ni últimos dígitos, ni en la tabla, ni en el
log, ni en el papel. Lo que identifica el cobro es el **código de transacción** del
proveedor, que sale en el ticket como «Op. <código>». `charge` avisa de la referencia del
proveedor con `alReferencia` en cuanto la tiene, para guardarla en el intento antes de que
llegue el resultado.

El importe viaja siempre en **`Cents`**: los tres proveedores trabajan en céntimos
enteros o aceptan decimales exactos.

| Adaptador | Proveedor y terminal | Canal | Uso |
|---|---|---|---|
| `FakeCardPayment` | — | En memoria | Tests y desarrollo. Simula aprobado, denegado, cancelado y **desconocido** |
| `SumUpCloudAdapter` | SumUp, lector **Solo** (virtual o real) | API Cloud de SumUp por internet, con clave API | **Banco de pruebas real** mientras no llega Comercia, **solo en la app de pruebas (debug)**. En producción, solo si el dueño contrata SumUp |
| `ComerciaRestAdapter` | Comercia, el terminal que diga su comercial | InStore Payment REST API 1.9.4 en la LAN (`https://<ip>:3000`) | **Producción**, cuando Comercia dé la clave. Sin probar con un terminal real |
| `SimuladorComercia` | — | El mismo protocolo, por HTTPS en `127.0.0.1` | Bar de ejemplo y app de pruebas: contesta a `ComerciaRestAdapter`, que es el de verdad |

Si hay más de un adaptador activo, la configuración marca uno **por defecto** y la
caja puede elegir otro al cobrar. Desde la 0.10.0 lo decide **Gestión › Tarjeta**: `DatafonoConfigurado`
lee la configuración en cada cobro, así que un cambio vale sin reiniciar. En la app de pruebas, si no hay
nada configurado, queda el adaptador de SumUp cuando están las tres claves de `local.properties`. Con
`null` la pantalla de cobro no enseña «Tarjeta» y es idéntica a la de antes.

### Comercia: lo que se decidió en la 0.10.0

- **La configuración vive fuera de la base** (`ConfigDatafonoFichero`): la clave, cifrada con el Keystore. No viaja en las
  copias ni sale en el Registro.
- **El certificado se fija la primera vez**, cuando el encargado lo confirma. Con otro certificado no se manda ni la clave ni el
  importe.
- **La configuración no cambia con un cobro sin resolver**: se consulta en el terminal que lo empezó. Sí se pueden corregir la
  dirección y la clave del mismo terminal (el mismo certificado); si no, no se podría consultar.
- **«No se cobró» espera 3 minutos** desde que empezó el cobro: si se cae la red con el cliente metiendo el PIN, el banco puede
  aprobar después. Antes de aceptarlo se pregunta una vez más al terminal, y después, al arrancar y tras cada cobro, se vuelve a
  preguntar durante dos días. Si resulta aprobado, queda «Cobro con tarjeta sin venta» para devolverlo.
- **`cancelTransaction` no dice qué cobro cancela**: solo se manda si el último cobro enviado al terminal es ese.
- **Nunca se cobra de mentira en un bar de verdad.** El simulador y la aplicación `dummy` del terminal solo cobran cuentas en el
  bar de ejemplo y en la app de pruebas. Ahí, un terminal real también usa `dummy`: sin dinero.
- **Ante la duda, `Unknown`.** Solo es `Declined` lo que el terminal dice que no cobró o lo que falló antes de `payment`.
  Que `getTransaction` no encuentre la operación **no** prueba que no se cobrara. Un aprobado por otro importe, sin
  identificador o con un `status` que no sea −1001 o −1002 tampoco cierra la cuenta.
- **Un cobro no se repite solo:** una conexión por llamada y ningún reintento de `payment`.
- **No se leen los datos de tarjeta** que trae la respuesta (`additionalData`).
- **Quedan fuera** las devoluciones, el emparejado por QR con la librería de Comercia (no es pública) y cobrar en el móvil: el
  asistente solo dice si el aparato cumple y da la huella de firma que pide Comercia.

### La regla que evita cobrar dos veces

Antes de llamar al proveedor, el Core **guarda el intento** en
`card_payment_attempts` con estado `IN_PROGRESS`. Después:

```
charge() ──► Approved  ──► intento APPROVED ──► se cierra la cuenta, Sale + ticket
         ├─► Declined  ──► intento DECLINED ──► la cuenta sigue abierta
         ├─► Cancelled ──► intento CANCELLED ──► la cuenta sigue abierta
         └─► Unknown   ──► intento UNKNOWN  ──► queryStatus() hasta resolverlo
                                               o «Resolver a mano» (encargado)
```

**Mientras una cuenta tenga un intento `IN_PROGRESS` o `UNKNOWN`, no se permite
iniciar otro cobro con tarjeta sobre ella.** Si la app se cierra a mitad de un
cobro, al arrancar el Core retoma los intentos pendientes y los consulta. Esto
cubre:

- el resultado `0` (desconocido) de Comercia;
- un timeout de red;
- el terminal ocupado;
- una operación con PIN que tarda más de un minuto.

La venta **no se crea hasta saber que se cobró**: el diseño preveía una venta
`PENDIENTE_DE_CONFIRMAR`, pero en la entrega 2 la cuenta queda **bloqueada** mientras hay un
intento `IN_PROGRESS` o `UNKNOWN` («Hay un cobro con tarjeta en curso en esta cuenta»). Así el
importe cobrado es siempre el total de la cuenta al cerrarla, y sin cobro no hay venta ni baja
de stock.

El cobro corre en un ámbito del Core, no en la pantalla: si el camarero sale, el cobro sigue y
se aplica solo al acabar.

### Resultado que no se aclara: resolver a mano

Si el proveedor no deja aclarar un `UNKNOWN` (red caída, o una respuesta perdida a la que no se
puede preguntar), el **encargado mira el datáfono** y marca «Sí se cobró» o «No se cobró»
(permiso `RESOLVER_COBRO_TARJETA`: encargado sí, camarero con el PIN del encargado):

- «Sí se cobró» cierra la cuenta con una venta `TARJETA`, con el número de operación del recibo
  (o «Sin recibo») en `card_op_refs`, y el intento queda `APPROVED` con resolución `MANUAL`.
- «No se cobró» deja el intento `FAILED` con resolución `MANUAL` y la cuenta libre.

Un intento resuelto a mano no se vuelve a consultar. Además, **el cierre de caja no deja
seguir** con un intento sin resolver en ninguna cuenta.

- No se resuelve a mano un intento cuyo cobro **aún espera al datáfono** en el proceso: el
  cliente podría pagar justo después y se cobraría dos veces. En el cierre sale «Esperando al
  datáfono…» sin botón. Un IN_PROGRESS que ya no espera (colgado) sí se resuelve.
- Si aun así llega un aprobado para un intento marcado «No se cobró», el intento no cambia
  (es final) pero queda el evento COBRO_TARJETA_SIN_VENTA para devolverlo en el datáfono.
- «Sí se cobró» usa la misma comprobación de caja que el aprobado automático (la caja abierta,
  aunque sea de otro día): exigir la de hoy dejaría sin salida honrada el cierre de una caja de
  otro día.

Un caso sin salida automática en SumUp: el `checkout` del lector **no admite referencia propia
ni clave de idempotencia** (campos del cuerpo: importe, descripción, `return_url`, tipo de
tarjeta, cuotas, propinas, `aade` y `affiliate`; el `client_transaction_id` solo se devuelve).
Si se pierde la respuesta del `checkout`, no hay forma de buscar el cobro y solo queda
«Resolver a mano». Mejora posible: una clave de afiliado y `affiliate.foreign_transaction_id`.

### Plan de contingencia: cobro manual

Si el datáfono no se comunica con el TPV pero puede cobrar por su cuenta, la caja
cobra **directamente en el datáfono** y registra el pago como **"tarjeta
(manual)"**, con el número de operación del recibo. Queda marcado para revisar en
el cierre. Un fallo de integración nunca debe impedir cobrar.

### Credenciales

- **Fuera del repositorio**: la apiKey de Comercia y la clave API de SumUp.
- **En desarrollo**: en `local.properties`, que está ignorado por git. Pasan a `BuildConfig` **solo en la variante debug**: la release no lleva el adaptador de SumUp ni los campos `SUMUP_*` (una prueba lo comprueba). La clave del sandbox queda dentro del APK de pruebas, que solo va a la tablet de pruebas.
- **En el Core de producción** (entrega 3, con Comercia): cifradas con el **Android Keystore**,
  igual que la clave de la base de datos, y se introducen en Gestión. **Todavía no existe.**
- **Sin OAuth2**: el TPV cobra solo para la cuenta del propio bar, así que basta la
  clave API.

## Lo que queda abierto

- **Comercia:** confirmar que el DX4000 portátil admite la API (la ficha cita el
  "DX4000 Desktop"), obtener la apiKey y saber si hay terminal de preproducción.
- **SumUp en producción:** solo si el dueño cambia de opinión, y con dos caminos:
  - **Solo + API Cloud**: encaja con la red local, pero depende de internet en el
    Core.
  - **Air + SDK de Android por Bluetooth**: su documentación pide versiones de AGP
    y Kotlin superiores a las fijadas en [ADR 0001](0001-stack-tecnologico.md).
    Habría que verificarlo antes de adoptarlo.
- **Comisiones:** el dueño las compara con sus contratos. No es una decisión
  técnica.

## Alternativas descartadas

- **Teclear el importe a mano en el datáfono.** Es lo que se hace hoy, y es la
  fuente de descuadres entre caja y banco. Queda solo como contingencia.
- **Liberar el firmware del SumUp Air.** Es imposible y no tendría sentido: el
  hardware borra sus claves si se manipula, y sin las claves del proveedor no hay
  cobro.
- **Sandbox PSD2 de CaixaBank (API Store).** Es banca abierta (cuentas y
  transferencias), no cobro con tarjeta en el datáfono.

## Fuentes

- [Comercia: pagos integrados en TPV](https://docs.globalpayments.es/en/docs/pos-integrated-payments/)
- [Comercia: InStore Payment REST API](https://docs.globalpayments.es/en/docs/pos-integrated-payments/payment-integrated-with-android-pos/instore-payment-rest-api/)
- [Comercia: InStore Payment API Android](https://docs.globalpayments.es/en/docs/pos-integrated-payments/payment-integrated-with-android-pos/instore-payment-api-android/)
- [SumUp: autenticación](https://developer.sumup.com/api/authentication)
- [SumUp: Android Reader SDK](https://developer.sumup.com/terminal-payments/sdks/android-sdk/)
