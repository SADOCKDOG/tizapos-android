# ADR 0003 — Cobro con tarjeta: Comercia (DX4000) y SumUp tras un mismo puerto

- **Estado:** Aceptado
- **Fecha:** 2026-10-10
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
    /** Pide al terminal que cobre. Devuelve en cuanto hay un resultado definitivo o desconocido. */
    suspend fun charge(request: ChargeRequest): ChargeResult

    /** Consulta el estado de un intento cuyo resultado fue Unknown. */
    suspend fun queryStatus(attemptRef: ProviderRef): ChargeResult

    /** Cancela, solo si el terminal aún no ha leído la tarjeta. */
    suspend fun cancel(attemptRef: ProviderRef): Boolean
}

sealed interface ChargeResult {
    data class Approved(val ref: ProviderRef, val authCode: String?, val cardLast4: String?) : ChargeResult
    data class Declined(val ref: ProviderRef?, val reason: String) : ChargeResult
    data class Cancelled(val ref: ProviderRef?) : ChargeResult
    data class Unknown(val ref: ProviderRef) : ChargeResult   // timeout, red, terminal ocupado
}
```

El importe viaja siempre en **`Cents`**: los tres proveedores trabajan en céntimos
enteros o aceptan decimales exactos.

| Adaptador | Proveedor y terminal | Canal | Uso |
|---|---|---|---|
| `FakeCardPayment` | — | En memoria | Tests y desarrollo. Simula aprobado, denegado, cancelado y **desconocido** |
| `SumUpCloudAdapter` | SumUp, lector **Solo** (virtual o real) | API Cloud de SumUp por internet, con clave API | **Banco de pruebas real** mientras no llega Comercia. En producción, solo si el dueño contrata SumUp |
| `ComerciaRestAdapter` | Comercia, **DX4000** | InStore Payment REST API en la LAN (`https://<ip>:3000`) | **Producción** |

Si hay más de un adaptador activo, la configuración marca uno **por defecto** y la
caja puede elegir otro al cobrar.

### La regla que evita cobrar dos veces

Antes de llamar al proveedor, el Core **guarda el intento** en
`card_payment_attempts` con estado `IN_PROGRESS`. Después:

```
charge() ──► Approved  ──► intento APPROVED ──► se cierra la cuenta, Sale + ticket
         ├─► Declined  ──► intento DECLINED ──► la cuenta sigue abierta
         ├─► Cancelled ──► intento CANCELLED ──► la cuenta sigue abierta
         └─► Unknown   ──► intento UNKNOWN  ──► queryStatus() hasta resolverlo
```

**Mientras una cuenta tenga un intento `IN_PROGRESS` o `UNKNOWN`, no se permite
iniciar otro cobro con tarjeta sobre ella.** Si la app se cierra a mitad de un
cobro, al arrancar el Core retoma los intentos pendientes y los consulta. Esto
cubre:

- el resultado `0` (desconocido) de Comercia;
- un timeout de red;
- el terminal ocupado;
- una operación con PIN que tarda más de un minuto.

La venta queda `PENDIENTE_DE_CONFIRMAR` hasta saberlo: es el estado que ya
preveía el diseño.

### Plan de contingencia: cobro manual

Si el datáfono no se comunica con el TPV pero puede cobrar por su cuenta, la caja
cobra **directamente en el datáfono** y registra el pago como **"tarjeta
(manual)"**, con el número de operación del recibo. Queda marcado para revisar en
el cierre. Un fallo de integración nunca debe impedir cobrar.

### Credenciales

- **Fuera del repositorio**: la apiKey de Comercia y la clave API de SumUp.
- **En desarrollo**: en `local.properties`, que está ignorado por git.
- **En el Core**: cifradas con el **Android Keystore**, igual que la clave de la
  base de datos.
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
