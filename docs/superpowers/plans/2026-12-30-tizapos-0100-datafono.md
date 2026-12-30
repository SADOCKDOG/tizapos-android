# 0.10.0: asistente de cobro con tarjeta y conexión con Comercia — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans or superpowers:subagent-driven-development to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que Gestión tenga un asistente que deje listo el cobro con tarjeta en cualquiera de sus formas, y que la conexión con un
datáfono de Comercia esté programada y se pueda probar entera sin tener el aparato.

**Architecture:** `ComerciaRestAdapter` implementa el `CardPaymentPort` que ya existe (ADR 0003) contra la InStore Payment REST
API del terminal, por la Wi-Fi del bar. `CobrosTarjeta` no cambia sus reglas: sigue guardando el intento antes de llamar. Un
**simulador** habla el mismo protocolo por HTTPS dentro de la app, así que el asistente y el adaptador que se prueban son los de
verdad. **Sin cambio de esquema**: el proveedor se guarda por nombre.

**Tech Stack:** Kotlin, Compose (M3), Ktor 3.2.3 (cliente Android y servidor Netty, ya en el proyecto), Android Keystore, JUnit + Robolectric.

**Spec:** este documento, el [ADR 0003](../../adr/0003-cobro-con-tarjeta.md) y la especificación pública
[instore-payment-webapi 1.9.4](https://app.swaggerhub.com/apis-docs/IngenicoIPS/instore-payment-webapi/1.9.4).

## Global Constraints

- Base en la **versión 18**, sin migración. `PROTOCOLO_LAN` no sube. Versión **0.10.0**, `versionCode` **18**.
- **Un cobro simulado nunca cierra una cuenta de un bar de verdad.** El simulador solo cobra en el bar de ejemplo y en la app de
  pruebas. En una caja real, la aplicación de pago `dummy` solo sirve para la prueba del asistente, que no crea ninguna venta.
- **Ante la duda, `Unknown`.** Nunca se da por no cobrado algo que el terminal pudo cobrar.
- Importes en céntimos enteros (`Cents`); moneda `EUR`.
- No se guarda, enseña ni registra ningún dato de tarjeta. La respuesta trae número y caducidad en `additionalData`: se descartan
  al leerla y el cuerpo nunca va al log.
- La clave (`x-apikey`) la escribe el usuario. Se guarda cifrada con el Keystore, **fuera de la base**: no viaja en las copias, ni
  se enseña después, ni va al Registro. La de la colección de Postman no se usa ni se copia.
- No se envían a Comercia nombres de camareros, clientes ni mesas: solo el importe y una referencia.
- Español con tildes; ficheros con LF; nunca dos Gradle a la vez; subir, fusionar e instalar, con confirmación.

## Lo que verá el encargado: Gestión › Tarjeta

| Forma | Qué hace el asistente | Al terminar |
|---|---|---|
| **1. Datáfono o móvil aparte** | Explica los pasos, pregunta con qué se cobra y recuerda apuntar el número de operación | Cobro con «Tarjeta (manual)», como ahora |
| **2. Datáfono conectado (Comercia)** | Dirección → certificado → clave → datos del terminal → cobro de prueba | Aparece «Tarjeta» al cobrar |
| **3. Cobrar en el móvil con TizaPOS** | Dice si ese dispositivo cumple (NFC, Android 9, 64 bits) y da la huella de firma que pide Comercia | Queda como «Pendiente de Comercia»: no activa nada |

Opciones de conexión de la forma 2:

| Conexión | En la 0.10.0 |
|---|---|
| Por la Wi-Fi, directa al terminal (`https://<dirección>:3000`) | **Sí** |
| Datáfono simulado, dentro de la app | **Sí**, en el bar de ejemplo y en la app de pruebas |
| Emparejado por QR con la librería Android de Comercia | No: hace falta su paquete, que no es público |
| A través de un ordenador con Windows | No: en el bar no hay |

## Decisiones de este plan

1. **El simulador habla HTTPS de verdad** en `127.0.0.1`, con su certificado y su clave. Enseña una ventana, «Datáfono simulado»,
   con «Aprobar», «Denegar», «Cancelar» y «Cortar la conexión». Así se ve todo el camino, también cuando falla.
2. **El certificado se fija la primera vez**, como con los móviles (`ConfianzaFijada`): el del terminal es propio y ninguna
   autoridad lo avala. Si cambia, no se cobra y el asistente pide confirmarlo otra vez.
3. **La configuración no cambia con un cobro pendiente**: el intento se consulta en el terminal que lo empezó.
4. **`ProveedorDatafono` deja de guardarse al arrancar**: hoy `CobrosTarjeta` lo lee una sola vez y no vería la configuración nueva.
5. **El recibo de la tarjeta lo imprime el datáfono** (`printReceipt: 0`). El ticket de TizaPOS sale por la impresora de siempre.
6. **Sin devoluciones, preautorizaciones ni tarjetas guardadas.** Una devolución se hace en el datáfono, como hoy.
7. **La prueba en una caja real no cobra**: usa `dummy` y, si se quiere probar el cobro bancario, se avisa antes de que mueve
   dinero de verdad y hay que devolverlo en el datáfono.
8. **SumUp se queda como está**, solo en la app de pruebas.

## Traducción de resultados

| Lo que contesta el terminal | `ChargeResult` |
|---|---|
| `result` 100, mismo importe y `transactionNumber` | `Approved(ref, transactionNumber)` |
| `result` 100 sin `transactionNumber`, o con otro importe | `Unknown` |
| `result` 101 con `status` −1020 o −1021 | `Cancelled` |
| `result` 101 con `status` −1022, −1023, −1024 o −1 | `Unknown`: se cortó la comunicación |
| `result` 101 con otro `status` | `Declined` con el motivo en español |
| `result` 0, 5xx, tiempo agotado o respuesta ilegible | `Unknown` |
| `errCode` −1, −2, −3, −4, −6, −7, −8, −12 en `payment` | `Declined`: no llegó a empezar |
| Otro `errCode` | `Unknown` |
| `getTransaction` con 404 | `Unknown`: que el terminal no lo encuentre no prueba que no se cobrara |

## Review Focus

1. Se corta la Wi-Fi con la tarjeta ya leída: queda pendiente, al volver se consulta y no se cobra dos veces. → T1.
2. Alguien activa el simulador en un bar de verdad: imposible, también restaurando una copia. → T2.
3. El router le da otra dirección al datáfono: lo dice claro y lleva al asistente. → T3.
4. Clave mal escrita: lo dice como tal, no «sin conexión». → T3.
5. Otro aparato contesta en esa dirección: el certificado no coincide y no se manda ni la clave ni el importe. → T1.

---

### Task 1: Conexión con Comercia y simulador

**Files:** Create `data/tarjeta/ComerciaRestAdapter.kt`, `data/tarjeta/SimuladorComercia.kt`; Modify `domain/tarjeta/IntentoCobro.kt`
(`ProveedorTarjeta.COMERCIA`); Test `data/tarjeta/ComerciaRestAdapterTest.kt`.

**Interfaces:** Produces
`class ComerciaRestAdapter(cliente: HttpClient, base: String, apiKey: String, paymentApp: String, esperaCobroMs: Long = 150_000) : CardPaymentPort`,
`suspend fun version(): PruebaConexion`, `suspend fun modelo(): String?`,
`sealed interface PruebaConexion { Ok(version); ClaveMala; CertificadoDistinto; SinRespuesta; NoEsUnDatafono }`,
`class SimuladorComercia { fun arrancar(): Int; val pendiente: StateFlow<CobroSimulado?>; fun responder(r: RespuestaSimulada); fun parar() }`.

- [ ] Pruebas que fallan: una por fila de la tabla de resultados; `createTransaction` va antes de `payment` y su id llega a
      `alReferencia` antes del cobro; `cancel` solo es cierto con `result` 1; con certificado distinto no sale ninguna petición; ni
      `toString` ni las excepciones llevan la clave o un número de tarjeta.
- [ ] Verlas fallar, implementar, verlas pasar. Espera del cobro: 150 s (la especificación pide 2 minutos como mínimo).
- [ ] Commit.

### Task 2: Configuración guardada y proveedor vivo

**Files:** Create `application/tarjeta/ConfigDatafono.kt`, `data/tarjeta/ConfigDatafonoFichero.kt`; Modify `di/DatafonoModule.kt`
(debug y release), `application/tarjeta/CobrosTarjeta.kt`; Test `application/tarjeta/ConfigDatafonoTest.kt`, `testRelease/.../SinSumUpEnReleaseTest.kt`.

**Interfaces:** Produces `enum class FormaTarjeta { APARTE, COMERCIA, SIMULADO }`,
`data class ConfigDatafono(forma, direccion: String?, huella: String?, modelo: String?)`,
`interface AlmacenConfigDatafono { fun observar(): Flow<ConfigDatafono>; suspend fun guardar(c: ConfigDatafono, clave: String?); suspend fun clave(): String?; suspend fun borrar() }`.

- [ ] Pruebas: `SIMULADO` se rechaza fuera del bar de ejemplo y de la app de pruebas, y si aparece guardado se trata como `APARTE`;
      no se guarda con un intento pendiente; el cambio se nota sin reiniciar; una copia exportada no contiene ni clave ni dirección;
      sin configurar, la pantalla de cobro es idéntica a la de la 0.9.0.
- [ ] Implementar y commit.

### Task 3: Asistente en Gestión › Tarjeta

**Files:** Create `ui/core/gestion/TarjetaGestionPantalla.kt`, `TarjetaGestionViewModel.kt`; Modify `GestionPantalla.kt`; Test los dos.

- [ ] Pasos de la forma 2: dirección (valida que sea de la red local) → «¿Coincide el certificado?» → clave (tapada) → modelo y versión
      → «Hacer cobro de prueba». Se puede volver atrás y salir sin cambiar lo que ya funcionaba.
- [ ] Pruebas de cada error de `PruebaConexion` con su texto y su solución; diálogos con `Modifier.dialogoDeTablet()`; el Registro
      apunta el cambio de forma sin dirección ni clave.
- [ ] Formas 1 y 3 completas, con las comprobaciones reales de NFC, versión y firma. Commit.

### Task 4: Cobro simulado de principio a fin

**Files:** Create `ui/core/cobro/DatafonoSimuladoDialogo.kt`; Test `data/CobroComerciaConRoomTest.kt`.

- [ ] Con Room y el simulador: aprobar cierra la cuenta con su número de operación; denegar y cancelar la dejan abierta; cortar la
      deja pendiente y al reconectar se resuelve con una sola venta; matar la app a mitad la recupera al arrancar.
- [ ] Commit.

### Task 5: Documentos, versión y ensayo

- [ ] Manual del encargado (asistente, qué hacer si no responde), instalación (datos que pedir a Comercia, dirección fija en el
      router), ADR 0003, runbook, versiones; PDF.
- [ ] Suites completas, instalable firmado, revisión aparte del camino del dinero y revisión final de la rama.
- [ ] Ensayo en el emulador: bar de ejemplo, asistente con el simulador, los cuatro finales, y actualización de una 0.9.0 en uso.

## Lo que solo se sabrá con el terminal real

Si Comercia da la clave, si el certificado se comporta como dice su documentación, cuánto tarda en contestar y qué números trae
el recibo. Por eso, en el bar, el primer cobro real será pequeño y se comprobará en el extracto del datáfono.
