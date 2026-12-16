# Fase 8, entrega 2: integración directa VERI*FACTU — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use `superpowers:subagent-driven-development` (recommended) or `superpowers:executing-plans`. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** emitir en el Core facturas completas del art. 6 (AEAT F1), simplificadas ordinarias (AEAT F2) y simplificadas cualificadas (presentación simplificada, AEAT F1), con registro/serie/hash correctos, QR y remisión directa recuperable a la AEAT en pruebas, sin permitir envíos de producción.

**Architecture:** el dominio decide tipo documental, datos y serie; la venta, el registro fiscal y la outbox fiscal se guardan juntos en Room cifrada. Un constructor XML probado contra los esquemas AEAT, un cliente SOAP aislado con certificado y un procesador serializado por la cadena se ejecutan fuera de la transacción de cobro. El estado y las respuestas se conservan; una pantalla de Gestión muestra los datos operativos sin revelar PII ni secretos.

**Tech Stack:** Kotlin 2.2.20, Android, Room 2.7.1 + SQLCipher 4.6.1, Hilt, Compose Material 3, corrutinas, API XML/TLS de Android/JVM y ZXing 3.5.3 ya incluido. No se incorpora un toolkit de facturación de terceros.

**Spec:** [Fase 8, entrega 2: envío directo VERI*FACTU](../specs/2026-12-11-fase8-fiscal-2-verifactu-directo-design.md), aprobada por el titular el 2026-12-11.

## Global Constraints

- El Core operativo es la tablet Samsung. Medium Phone es el emulador para datos sintéticos; no se necesita un tercer dispositivo.
- El perfil AEAT de **pruebas**, la selección del tipo legal (completa, simplificada ordinaria o cualificada) y el QR fiscal solo se exponen en `debug` con una base sintética. El transporte externo AEAT empieza deshabilitado y exige una sesión de prueba manual; las pruebas automatizadas usan `AeatPortFalso`. `release` conserva el comportamiento actual `rehearsal`, sin selector, QR ni envío. No existe endpoint de producción en ningún source set de esta entrega.
- La prueba con AEAT externa requiere certificado/datos sintéticos de pruebas y autorización expresa en el momento de ejecutarla. No enviar tickets reales, NIF/DNI real ni ventas del bar; no poner secretos en el chat.
- No se añade ni se remite ningún registro `rehearsal` histórico. Los registros viejos conservan su payload/estado; el primer alta `F1`/`F2` de pruebas usa una cadena sintética propia. Ninguna serie `T` o `F` crea una cadena hash independiente.
- La serie `T` corresponde a todo documento legalmente simplificado (ordinario o cualificado); la serie `F` corresponde a la factura completa del art. 6. El tipo legal del documento se modela separado de `TipoFactura` AEAT: simplificada ordinaria → `F2`; simplificada cualificada arts. 7.2/7.3 → `F1` con `FacturaSimplificadaArt7273=S` y `Destinatarios`, pero conserva serie y presentación simplificadas (`T`); completa art. 6 → `F1` serie `F`. Para operaciones elegibles de hostelería/restauración del art. 4.2.e), el documento simplificado no supera 3.000 € IVA incluido; una operación no elegible o sobre el límite exige factura completa, no un aviso. La tolerancia técnica AEAT de 10,00 € asociada a `1150` nunca amplía el límite legal del TPV.
- La cadena de huellas sigue el orden global del SIF. No se reinicia al cambiar de serie; la cuestión de si la cadena real parte vacía o continúa la de ensayo sigue bloqueando producción.
- El perfil de pruebas implementa solo VERI*FACTU; no añade Registro de Eventos ni firma XAdES. Si el producto pasa a NO VERI*FACTU o modo dual, detener esta línea y aprobar una SPEC separada.
- En `ModoFiscal.PRUEBAS`, una transacción local persiste venta, instantánea/registro fiscal y trabajo pendiente todos juntos, o ninguno; si falla una escritura, no se emite ni imprime esa factura. La llamada de red nunca ocurre dentro de la transacción de cobro. `release` conserva el camino actual `rehearsal` sin envío.
- El XML y el QR se generan desde la instantánea inmutable. Reintentar significa reenviar exactamente el mismo XML, número y huella; no significa emitir otra factura.
- Guardar `IdPeticion`, CSV, espera, estado global y resultado/error por registro antes de procesar otro lote. `AceptadoConErrores` no es rechazo. Lotes de hasta 1.000 y espera AEAT persistida (inicial de referencia: 60 s).
- SQLCipher sigue habilitado; la versión Room parte de 17, cada cambio lleva migración no destructiva, y las copias/restauraciones no reinician series ni bifurcan la cadena.
- No reutilizar el certificado autofirmado LAN del Core para AEAT. No almacenar claves/contraseñas en APK, `BuildConfig`, `local.properties`, outbox, payload, logs ni respuestas de soporte.
- El certificado cualificado de pruebas solo autentica el transporte SOAP según el servicio; no se usa para firmar el registro VERI*FACTU.
- No usar KubiFACTU, código de `@doscientos/verifactu` ni otra dependencia de facturación. No cambiar el protocolo de tarjeta; los datos F1/F2 deben recorrer los cobros existentes sin alterar el intercambio con el datáfono.
- El flujo posventa de devoluciones, rectificaciones y anulaciones queda fuera de esta entrega; no habilitar producción mientras no haya una ruta aprobada para esos casos.
- Textos/comentarios en español con tildes; ficheros UTF-8 y LF. Usar `rtk` en todos los comandos de shell; no ejecutar dos procesos Gradle simultáneamente.
- Gradle se ejecuta con `C:\Program Files\Java\jdk-21.0.12` (`JAVA_HOME`, ADR 0001), una ejecución cada vez. No usar `adb`, no leer `PRIVATE/`, `keystore.properties` ni `local.properties`, no ejecutar `git clean`, `reset`, amend, force-push ni push.
- `docs/fiscal` contiene archivos descargados por el titular sin seguimiento. Añadir a Git únicamente los esquemas/WSDL seleccionados que este Plan versiona; nunca hacer `git add docs/fiscal` ni incorporarlos todos de forma accidental.

## Review Focus

1. **Frontera documental:** `F2` elegible a 3.000 €, 3.000,01 € y operación no elegible; probar la elegibilidad en Tareas 2 y 4 y la regla técnica `1150` en Tarea 5, sin convertir un destinatario en excepción fiscal.
2. **Destinatario y privacidad:** simplificada ordinaria (`F2`) anónima, simplificada cualificada (registro `F1`, serie `T`) solicitada y completa (`F1`, serie `F`) con los datos exigidos; la instantánea/reimpresión los conserva y los logs/diagnóstico no los revelan (Tareas 2, 3, 4 y 9).
3. **Series y cadena:** ventas mezcladas `F1`/`F2`, reinicio y migración 17→18 conservan números y una sola cadena; los `rehearsal` no pasan a envío (Tareas 3 y 10).
4. **Respuesta ambigua:** timeout, SOAP Fault `Server`, duplicado, respuesta parcial, `Incorrecto` y `AceptadoConErrores`; no se duplica factura, no se avanza a otro lote antes de persistir y se respeta la espera (Tareas 7 y 8).
5. **QR físico:** el URL decodificado corresponde a la misma factura; QR de 30–40 mm, M y leyenda, impresión 58 mm/80 mm y reimpresión idéntica (Tareas 5, 6 y 10).

---

### Tarea 1: Versionar el contrato AEAT y validar XSD sin red

**Archivos:**
- Crear: `app/src/main/assets/verifactu/xsd/SuministroLR.xsd`
- Crear: `app/src/main/assets/verifactu/xsd/SuministroInformacion.xsd`
- Crear: `app/src/main/assets/verifactu/xsd/RespuestaSuministro.xsd`
- Crear: `app/src/main/assets/verifactu/xsd/ConsultaLR.xsd`
- Crear: `app/src/main/assets/verifactu/xsd/RespuestaConsultaLR.xsd`
- Crear: `app/src/main/assets/verifactu/xsd/xmldsig-core-schema.xsd`
- Crear: `docs/fiscal/aeat/2026-12-11/README.md` y copias WSDL oficiales de las operaciones usadas
- Crear: `app/src/test/java/es/laterraza/tpv/data/fiscal/AeatEsquemasTest.kt`
> Estado al 2026-12-15: Commit implementado: `a4430da`.


**Interfaces:**
- Produce: versión fijada de WSDL/XSD con URL oficial, fecha de consulta y SHA-256; un `LSResourceResolver` local que resuelve todos los imports sin acceder a Internet; `AeatXmlValidator.validar(xml: String): ResultadoValidacionXml`.
- Crear `data class ResultadoValidacionXml(val valido: Boolean, val errores: List<String>)`; los errores no contienen el XML completo ni PII.
- Los WSDL son artefactos de contrato/revisión, no se emplean para generar stubs JAX-WS Android ni contienen una ruta de producción ejecutable en la app.

- [x] **Paso 1: Escribir las pruebas fallidas**
  - `todos los XSD locales se cargan sin red`: crea el validador y carga la cadena de imports, con un resolver que falla si intenta resolver una URL externa.
  - `un XML AEAT mínimo de fixture valida` y `un elemento fuera del XSD se rechaza`.
  - `cada artefacto tiene el hash y URL fuente declarados`.
- [x] **Paso 2: Ejecutarlas**

  Ejecutar: `rtk proxy .\gradlew.bat :app:testDebugUnitTest --tests "*AeatEsquemasTest"`
  Resultado esperado: FAIL porque todavía no hay contrato local/versionado ni validador.
- [x] **Paso 3: Incorporar el contrato oficial**
  - Obtener de la página WSDL AEAT vigente las definiciones de `RegFactuSistemaFacturacion` y `ConsultaFactuSistemaFacturacion` usadas por la SPEC.
  - Copiar únicamente los XSD/WSDL requeridos al directorio indicado, incluir XMLDSig local y anotar fuente, versión, fecha y SHA-256 en `README.md`.
  - Implementar el resolver y validación con entidades externas desactivadas; nunca descargar el esquema desde la app.
- [x] **Paso 4: Repetir pruebas**

  Ejecutar el mismo comando; resultado esperado: PASS, sin red externa.
- [x] **Paso 5: Revisar alcance de staging Git**

  Ejecutar: `rtk git status --short` y revisar que solo se añaden los seis esquemas, los WSDL y el README especificados, no el resto de `docs/fiscal`.
- [x] **Paso 6: Commit**

  Mensaje: `Fase 8: fijar contratos oficiales AEAT para VERI*FACTU`.

### Tarea 2: Modelar `F1`/`F2`, destinatario y elegibilidad fiscal

**Archivos:**
- Crear: `app/src/main/java/es/laterraza/tpv/domain/venta/Factura.kt`
- Crear: `app/src/main/java/es/laterraza/tpv/domain/fiscal/InstantaneaFiscal.kt`
- Crear: `app/src/main/java/es/laterraza/tpv/domain/fiscal/EstadosAeat.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/domain/venta/Venta.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/domain/fiscal/RegistroAlta.kt`
- Crear: `app/src/test/java/es/laterraza/tpv/domain/venta/FacturaTest.kt`
- Modificar: `app/src/test/java/es/laterraza/tpv/domain/venta/VentaTest.kt`
- Modificar: `app/src/test/java/es/laterraza/tpv/domain/fiscal/RegistroAltaTest.kt`
> Estado al 2026-12-15: Commits implementados: `e61006d` y `e8db3db`.


**Interfaces:**
- Crear `enum class TipoDocumentoFactura { COMPLETA_ART_6, SIMPLIFICADA_ORDINARIA, SIMPLIFICADA_CUALIFICADA_ART_7_2_7_3 }` como naturaleza legal/presentación, `enum class TipoFacturaAeat(val codigo: String) { F1("F1"), F2("F2") }`, más funciones exhaustivas `tipoFacturaAeat(tipoDocumento)` y `serieDe(tipoDocumento)`. Mapeo: completa art. 6 → F1/F; simplificada ordinaria → F2/T; simplificada cualificada art. 7.2/7.3 → F1/T con indicador y destinatario. No modelar el caso cualificado como F2.
- Crear `enum class OperacionFacturable { HOSTELERIA_RESTAURACION, NO_SIMPLIFICABLE }` y `sealed interface ErrorFiscal` con errores tipados para límite, operación no elegible y datos requeridos.
- Crear `enum class TipoIdOtroAeat(val codigo: String) { NIF_IVA("02"), PASAPORTE("03"), DOCUMENTO_OFICIAL_RESIDENCIA("04"), CERTIFICADO_RESIDENCIA("05"), OTRO_DOCUMENTO_PROBATORIO("06"), NO_CENSADO("07") }`, `data class IdentificacionDestinatario(val nif: String? = null, val codigoPais: String? = null, val idFiscalAlternativo: String? = null, val tipoIdOtro: TipoIdOtroAeat? = null)` y `data class DestinatarioFiscal(val nombreRazon: String, val domicilio: String, val identificacion: IdentificacionDestinatario? = null)`. `tipoIdOtro` se conserva explícitamente para `IDOtro`, no se deduce del país ni del valor.
- Crear `data class DatosFactura(val tipoDocumento: TipoDocumentoFactura, val destinatario: DestinatarioFiscal? = null, val numeroAcuerdoFacturacion: String? = null, val facturaSinIdentifDestinatarioArt61d: Boolean = false)`; no permitir combinaciones imposibles entre F2 y simplificada cualificada. `Venta` recibe `datosFactura` inmutable; la fábrica explícita de emisión valida antes de crearla y exige `serieDe(tipoDocumento)`. El overload legado conserva ventas `rehearsal`; T4 debe sustituirlo en todos los cobros VERI*FACTU antes de habilitar ese modo. No usar `clienteId`/`clienteNombre` de fiado como identidad fiscal.
- Crear `data class IdentidadSif(val nombreRazonProductor: String, val nifProductor: String, val nombreSistemaInformatico: String, val idSistemaInformatico: String, val version: String, val numeroInstalacion: String, val tipoUsoSoloVerifactu: Boolean, val tipoUsoMultiOT: Boolean, val indicadorMultiplesOT: Boolean)` con valores sintéticos para pruebas.
- Crear `data class DatosObligadoAeat(val nombreRazon: String, val nif: String)`, `data class CabeceraRemision(val obligado: DatosObligadoAeat, val tipo: TipoRemision, val incidencia: Boolean? = null)` y `enum class TipoRemision { VOLUNTARIA, REQUERIMIENTO }`. El perfil debug solo usa `VOLUNTARIA`.
- Crear `data class ReferenciaFacturaAnterior(val idEmisor: String, val numSerie: String, val fechaExpedicion: String, val huella: String)` y `data class EncadenamientoFiscal(val anterior: ReferenciaFacturaAnterior?)`; `null` representa el primer registro de la cadena configurada.
- Crear `data class InstantaneaFiscal(val venta: Venta, val emisor: Emisor, val sistema: IdentidadSif, val cabeceraRemision: CabeceraRemision, val encadenamiento: EncadenamientoFiscal, val registroAlta: RegistroAlta, val generadoTs: Long)`; se congela dentro de la transacción usando la versión de emisor asociada a la venta.
- `EstadosAeat.kt` define `EstadoGlobalAeat { CORRECTO, PARCIALMENTE_CORRECTO, INCORRECTO }`, `EstadoRegistroAeat { CORRECTO, ACEPTADO_CON_ERRORES, INCORRECTO }`, `EstadoTransporteFiscal { PENDIENTE, EN_CURSO, RESPUESTA_RECIBIDA, ERROR_REINTENTABLE, TIMEOUT_INDETERMINADO, ERROR_FINAL }` y `sealed interface ErrorEnvioFiscal` con configuración, SOAP Client/Server, timeout/red y respuesta inválida. Transporte y resultado AEAT permanecen separados.
- `RegistroAlta` sigue generando los ocho campos canónicos; `tipoFactura` toma `tipoFacturaAeat(datosFactura.tipoDocumento)`, por lo que la simplificada cualificada se informa como F1; el código AEAT no determina por sí solo la serie legal.
- Crear `fun validarDatosFactura(datos: DatosFactura, total: Cents, operacion: OperacionFacturable): List<ErrorFiscal>` con `OperacionFacturable.HOSTELERIA_RESTAURACION` como operación normal del TPV. Cualquier documento simplificado por encima de 3.000,00 € o en operación no elegible se rechaza y requiere factura completa; el destinatario cualificado nunca amplía el límite. F2 ordinaria y simplificada cualificada (registro F1) validan sus campos por separado. La tolerancia `1150` se prueba técnicamente con fixture F2 superior a 3.010,00 € sin excepciones, nunca como autorización del TPV.

- [x] **Paso 1: Añadir pruebas que fallen**
  - `f2 elegible acepta exactamente 3000 euros` y `f2 sin excepción no acepta 3000,01`.
  - La elegibilidad del TPV rechaza toda simplificada por encima de 3.000,00 €, incluido un caso superior a 3.010,00 €; no aplica tolerancias técnicas AEAT.
  - `simplificada cualificada se presenta como simplificada, usa serie T y se registra AEAT como F1 con destinatario e indicador Art7273`; los datos del destinatario no permiten superar el límite.
  - `F1 completa art. 6 exige los datos de destinatario requeridos por el XSD`; las identificaciones alternativas requieren `IDType` explícito y validan según esquema.
  - `operación no elegible nunca se expresa como F2`.
- Añadir al test de `RegistroAlta` casos F1/F2 y simplificada cualificada (código AEAT F1), conservando sin cambios los dos vectores hash AEAT de entrega 1; Tarea 5 prueba el orden/serialización XML del indicador y `Destinatarios`.
- [x] **Paso 2: Ejecutar pruebas de dominio**

  Ejecutar: `rtk proxy .\gradlew.bat :app:testDebugUnitTest --tests "*FacturaTest" --tests "*VentaTest" --tests "*RegistroAltaTest"`
  Resultado esperado: FAIL por tipos y validación nuevos.
- [x] **Paso 3: Implementar valores inmutables y validación**

  Mantener todos los importes en `Cents`; no deducir requisitos fiscales de `clienteId` o del método de pago. Normalizar/validar antes de construir la `Venta`.
- [x] **Paso 4: Repetir pruebas**

  Mismo comando; resultado esperado: PASS con ambos vectores AEAT idénticos a la entrega 1.
- [x] **Paso 5: Commit**

  Mensaje: `Fase 8: modelar facturas F1 F2 y destinatario fiscal`.

### Tarea 3: Guardar series, instantánea fiscal y cola con migración 17→18

**Archivos:**
- Modificar: `app/src/main/java/es/laterraza/tpv/data/db/FiscalRecordEntity.kt`
- Crear: `app/src/main/java/es/laterraza/tpv/data/db/FiscalOutboxEntity.kt`
- Crear: `app/src/main/java/es/laterraza/tpv/data/db/AeatSubmissionEntities.kt`
- Crear: `app/src/main/java/es/laterraza/tpv/application/fiscal/FiscalDeliveryRepository.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/data/db/States.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/data/db/Daos.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/data/db/PosDatabase.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/data/db/Migraciones.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/data/repo/Mapeos.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/data/repo/RoomSaleRepository.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/data/repo/RoomCadenaFiscal.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/data/seed/DatosDeReferencia.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/data/copias/BaseImportada.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/domain/copias/Copias.kt` si la importación manual de numeración incorpora la nueva serie F
- Test: `app/src/test/java/es/laterraza/tpv/data/repo/CadenaFiscalRoomTest.kt`
- Test: crear `app/src/test/java/es/laterraza/tpv/data/repo/EnvioFiscalRoomTest.kt`
- Test: `app/src/test/java/es/laterraza/tpv/data/MigracionTest.kt` y `app/src/test/java/es/laterraza/tpv/data/copias/BaseImportadaTest.kt`
> Estado al 2026-12-15: Commit implementado: `fef550b`.


**Interfaces:**
- FiscalRecordEntity.payload_json es la única instantánea fiscal completa/versionada (no se duplica PII en sales); JSON v1 contiene los ocho campos canónicos de RegistroAlta más un objeto snapshot con Venta, Emisor, SIF, cabecera, encadenamiento y timestamp. El lector conserva compatibilidad con el JSON canónico histórico. xml_payload guarda el fragmento exacto e inmutable; RoomSaleRepository.venta rehidrata datosFactura desde snapshot y las filas REHEARSAL antiguas se leen como F2 anónimas sin QR.
- Crear `FiscalOutboxEntity(record_id, state, created_ts, next_attempt_ts, attempts, lease_token, lease_until_ts, last_error)` con clave única por registro. No reutilizar `OutboxDao`: la cola fiscal no puede usar `deleteOldest` ni mezclar `sale`.
- Crear AeatSubmissionEntity por petición/lote con request_xml nullable hasta preparar el lote, timestamp, IdPeticion AEAT, CSV, estado global/espera/transporte y resumen estructurado; AeatSubmissionRecordEntity une petición y registro con estado/código/mensaje por línea. No guardar SOAP crudo si no es necesario.
- En FiscalDeliveryRepository.kt, definir RegistroFiscalPendiente, LoteFiscal(id, leaseToken, cabecera, registros, requestXml nullable), EstadoEnvioFiscal, ResultadoRegistroAeat y RespuestaRemision. El puerto reserva lote, guarda petición exacta, guarda respuesta, reprograma, informa próximo envío y observa estado. Cada mutación valida el leaseToken compartido por submission/outbox, invalidando trabajadores de reservas previas. Reservar devuelve el request_xml ya preparado si reanuda una submission; si es una reserva nueva, requestXml es nulo. La misma id local queda estable tras reintento.
- guardarRespuesta exige exactamente una línea de resultado para cada registro del lote. El procesador T7 mantiene un solo envío concurrente y limita el timeout total al lease o renueva el lease antes del vencimiento: el fencing no puede cancelar una petición de red ya iniciada.
- La cadena VERI*FACTU de pruebas inicia con huella anterior vacía y continúa solo sobre registros no REHEARSAL; al existir cadena fiscal, la comprobación activa omite el histórico REHEARSAL.
- Crear FiscalSaleRepository.registrarFiscal(venta, preparada) como API explícita, separada del registrar legado. EmisionFiscalPreparada contiene InstantaneaFiscal versionada, fragmento XML exacto y qrPayload. La API valida correspondencia venta/snapshot y hash previo, y persiste venta, outbox de sincronización, snapshot, registro, xml_payload y fiscal outbox en una transacción. Room no conoce ModoFiscal; el modo PRUEBAS invoca esta API más adelante; registrar legado mantiene REHEARSAL.
- Añadir estados tipados `AceptadoConErrores`, `Incorrecto`, errores de transporte y petición ambigua; conservar `REHEARSAL` para el histórico.
- Subir `PosDatabase.version` de 17 a 18 con `MIGRACION_17_18`. Añadir serie `F` (facturas completas del art. 6) junto a `T` (facturas simplificadas ordinarias y cualificadas) en semillas y restauración. Secuencias independientes sin bifurcar la cadena hash.
- Si la importación de una base vacía permite reconstruir números impresos manualmente, extender `Numeracion` para el último número F; la restauración de una copia íntegra conserva ambos contadores existentes.

- [x] **Paso 1: Pruebas de persistencia que fallan**
  - La API explícita registrarFiscal persiste venta, instantánea y outbox juntos o ninguno; un fallo en cada insert revierte todo sin llamada de red. El API legado registrar conserva el comportamiento no bloqueante ENSAYO y no inserta filas fiscales remitibles.
  - Secuencia `T/F/T` asigna números de cada serie por separado, pero encadena los tres registros en una sola secuencia hash del SIF.
  - Persistir XML exacto antes de red; tras reinicio se recupera el mismo XML; una escritura idéntica de petición es idempotente y una diferente se rechaza.
  - `migrar 17 a 18 conserva ventas rehearsal Z impresiones y series` y no crea outbox para ninguna fila anterior.
  - `restaurar copia conserva el siguiente T y el siguiente F y no reinicia la cadena`.
- [x] **Paso 2: Ejecutar pruebas Room/migración**

  Ejecutar: `rtk proxy .\gradlew.bat :app:testDebugUnitTest --tests "*EnvioFiscalRoomTest" --tests "*CadenaFiscalRoomTest" --tests "*MigracionTest" --tests "*BaseImportadaTest"`
  Resultado esperado: FAIL por entidades/migración nuevas.
- [x] **Paso 3: Implementar esquema y migración**

  Registrar entidades/DAOs en Room, exportar `app/schemas/es.laterraza.tpv.data.db.PosDatabase/18.json`, y añadir solo la columna/tabla necesaria con default compatible para las filas viejas. No hacer migración destructiva.
- [x] **Paso 4: Implementar escritura atómica**

  Persistir en `PRUEBAS` venta, instantánea completa, registro, XML inmutable y outbox en la misma transacción; generar QR antes del trabajo de impresión. Mantener el camino `rehearsal` no bloqueante y sin envío; nunca promocionar filas antiguas.
- [x] **Paso 5: Repetir pruebas y toda la suite de Room**

  Repetir el mismo comando; resultado esperado: PASS. Ejecutar también `rtk proxy .\gradlew.bat :app:testDebugUnitTest --tests "*AlmacenCopiasAndroidTest"` para verificar la copia cifrada.
- [x] **Paso 6: Commit**

  Mensaje: `Fase 8: persistir instantánea y outbox fiscal de forma atómica`.

### Tarea 4: Elegir factura y propagar datos por todos los cobros

**Archivos:**
- Modificar: `app/src/main/java/es/laterraza/tpv/application/cuenta/Cobrar.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/application/cuenta/Clientes.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/application/tarjeta/CobrosTarjeta.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/ui/core/cobro/CobroViewModel.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/ui/core/cobro/CobroPantalla.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/ui/core/cuenta/CobroACuentaViewModel.kt` y `DialogoCobroACuenta.kt`
- Test: `VentaTest.kt`, `CobroViewModelTest.kt`, `CobroPantallaTest.kt`, `CobroPantallaTarjetaTest.kt`, `ClientesTest.kt`, `CobrarConTarjetaManualTest.kt` y `CobrosTarjetaTest.kt`
> Estado al 2026-12-15: Commit implementado: `08a3355`.


**Interfaces:**
- Añadir `const val SERIE_FACTURAS_COMPLETAS = "F"` y una función pura `serieDe(tipoDocumento: TipoDocumentoFactura): String`; completa art. 6 usa F y cualquier simplificada usa T, con independencia del código AEAT F1/F2.
- `cerrarConVenta(..., datosFactura: DatosFactura, ...)` es el punto único para crear la venta y recibe la instantánea decidida antes del pago. Efectivo, tarjeta manual, tarjeta integrada y «a cuenta» pasan el mismo dato fiscal; la solicitud al datáfono sigue conteniendo solo importe y referencia de pago.
- La pantalla distingue «Factura simplificada» y «Factura completa»; simplificada cualificada (registro AEAT F1, serie T) recoge los campos de los arts. 7.2/7.3. Si no procede `F2`, no presenta el antiguo aviso como permiso para continuar: exige `F1` y los datos requeridos antes de cerrar/imprimir.
- T4 propaga DatosFactura por las rutas, pero no expone el selector/formulario en Compose: el gating aún no existe y ModoFiscal corresponde a T7. T7 completará el selector/formulario solo cuando el perfil sintético esté habilitado en debug; release seguirá en ENSAYO y conservará el ticket actual.

- [x] **Paso 1: Pruebas que fijan el contrato de cobro**
  - Simplificada ordinaria cobra F2/T; simplificada cualificada se presenta como simplificada y cobra F1/T; factura completa art. 6 cobra F1/F; numeración correlativa independiente por serie.
  - En 3.000 € elegibles se permite F2; en 3.000,01 € o una operación no elegible se exige F1 y no se gasta número ni se cierra cuenta si faltan datos obligatorios.
  - La simplificada cualificada conserva NIF/domicilio/indicador `FacturaSimplificadaArt7273`, pero no se envía como F2; esto se verifica en efectivo, PIN, tarjeta manual, integrada y «a cuenta».
  - El dato fiscal sobrevive a reabrir el diálogo y a resolver una tarjeta aprobada/indeterminada; no cambia el protocolo del datáfono.
- [x] **Paso 2: Ejecutar pruebas de cobro**

  Ejecutar: `rtk proxy .\gradlew.bat :app:testDebugUnitTest --tests "*VentaTest" --tests "*CobroViewModelTest" --tests "*CobroPantallaTest" --tests "*CobroPantallaTarjetaTest" --tests "*ClientesTest" --tests "*CobrarConTarjetaManualTest" --tests "*CobrosTarjetaTest"`
  Resultado esperado: FAIL por dato/serie documental ausentes.
- [x] **Paso 3: Propagar documento fiscal por la ruta única**

  Actualizar `Venta`/`cerrarConVenta` y las tres estrategias de pago sin bifurcar la lógica tributaria por método de pago. Mantener el protocolo y reconciliación externa de tarjeta tal cual.
- [x] **Paso 4: Mantener la interfaz de cobro sin exposición fiscal**

  En esta tarea no mostrar selector, formulario ni error fiscal nuevo en Compose. El ViewModel solo admite el dato tipado preparado por la futura puerta de T7; no inferir permiso desde una preferencia ni desde BuildConfig.DEBUG sin perfil sintético.
- [x] **Paso 5: Repetir pruebas**

  Mismo comando; resultado esperado: PASS. Ejecutar también `rtk proxy .\gradlew.bat :app:testDebugUnitTest --tests "*Cobrar*Test"` para detectar rutas de cobro omitidas.
- [x] **Paso 6: Commit**

  Mensaje: `Fase 8: elegir F1 F2 y guardar destinatario fiscal al cobrar`.

### Tarea 5: Construir XML AEAT, huella y URL/QR fiscal

**Archivos:**
- Crear: `app/src/main/java/es/laterraza/tpv/data/fiscal/aeat/AeatXmlBuilder.kt`
- Crear: `app/src/main/java/es/laterraza/tpv/data/fiscal/aeat/AeatXmlValidator.kt`
- Crear: `app/src/main/java/es/laterraza/tpv/domain/fiscal/QrTributario.kt`
- Crear: `app/src/main/java/es/laterraza/tpv/domain/venta/ClasificacionFiscalAeat.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/domain/venta/Venta.kt` para conservar clasificación explícita por línea
- Modificar: `app/src/main/java/es/laterraza/tpv/domain/fiscal/RegistroAlta.kt`
- Test: crear `app/src/test/java/es/laterraza/tpv/data/fiscal/AeatXmlBuilderTest.kt`
- Test: crear `app/src/test/java/es/laterraza/tpv/domain/fiscal/QrTributarioTest.kt`
- Test: `app/src/test/java/es/laterraza/tpv/domain/fiscal/RegistroAltaTest.kt`
> Estado al 2026-12-15: Commit implementado: `a619c8c`. El código XML/QR se implementó; las discrepancias semánticas sobre `1150`, art. 6.1.d), IVA 0 %, invitaciones/total cero y requerimientos siguen como bloqueos para la aceptación fiscal integral.


**Interfaces:**
- `fun construirRegistroFactura(instantanea: InstantaneaFiscal): String` devuelve el fragmento XML inmutable `<RegistroFactura>` para una factura. `fun construirPeticionRemision(cabecera: CabeceraRemision, registros: List<String>): String` lo envuelve en `RegFactuSistemaFacturacion`, preserva orden y rechaza listas vacías o mayores de 1.000. La secuencia de `CabeceraRemision` sigue los campos exactos del WSDL/XSD fijados en Tarea 1; no se añade `Incidencia` automáticamente por cualquier fallo de red.
- Crear `data class CriterioConsultaAeat(val idEmisor: String, val numSerie: String, val fechaExpedicion: String)` y `fun construirSolicitudConsulta(criterios: List<CriterioConsultaAeat>): String` para `ConsultaFactuSistemaFacturacion`; consulta solo se habilita en VERI*FACTU.
- En `QrTributario.kt`, definir `data class QrFiscal(val nifEmisor: String, val numSerie: String, val fechaExpedicion: String, val importeTotal: Cents)`; sus valores salen de `InstantaneaFiscal`, nunca de la configuración vigente posterior.
- `fun construirUrlVerificacion(qr: QrFiscal, baseOficial: URI): URI` produce parámetros `nif`, `numserie`, `fecha`, `importe` codificados UTF-8; fecha `dd-MM-yyyy`, importe con dos decimales y punto.
- La huella continúa basándose exclusivamente en los ocho campos canónicos y en la especificación v0.1.2; series distintas no alteran la cadena global.

- [x] **Paso 1: Pruebas fallidas de XML/QR**
  - Solicitud completa F1 con destinatario válido pasa XSD; F2 ordinaria sin destinatario pasa; la simplificada cualificada usa registro F1 con indicador `FacturaSimplificadaArt7273` y `Destinatarios`, y pasa las validaciones XSD/semánticas AEAT.
  - La validación semántica AEAT `1150` rechaza un fixture F2 superior a 3.010,00 € sin excepciones; fixtures independientes verifican acuerdo y art. 6.1.d). No confundir esta tolerancia con la elegibilidad del TPV.
  - Desglose de 10 % y 21 %, `F1`/`F2`, nombres con `&`, acentos y saltos no rompen el XML.
  - El snapshot separa el tipo impositivo de los códigos `S1/S2`, `N1/N2` y `E1`–`E8`; `IVA=0` no se convierte implícitamente en exento/no sujeto y `IVA=0` sin clasificación explícita se rechaza.
  - Exentas y no sujetas omiten tipo impositivo/cuota repercutida; sus fixtures pasan XSD offline. Esto no sustituye la validación semántica AEAT ni habilita esas categorías en el catálogo de ventas.
  - Invitaciones, líneas gratuitas y total cero se rechazan temporalmente por falta de política fiscal aprobada; se prueban los bloqueos y no se afirma que la ley prohíba emitirlas.
  - `AeatXmlValidator` valida una petición completa sin Internet, rechaza un orden/elemento incorrecto, resuelve `xmldsig-core-schema.xsd` desde assets y comprueba lote de 1 y de 1.000 (rechaza 0 y 1.001).
  - Solicitud de consulta por serie/número/fecha pasa `ConsultaLR.xsd`; una consulta con formato incorrecto falla localmente.
  - QR URL decodificada devuelve exactamente NIF emisor, número, `dd-MM-yyyy` e importe `0.00`/importe decimal; acentos y caracteres reservados se codifican una sola vez.
  - La huella de los ejemplos oficiales 1 y 2 sigue siendo exactamente la misma tras ampliar el modelo.
- [x] **Paso 2: Ejecutar pruebas**

  Ejecutar: `rtk proxy .\gradlew.bat :app:testDebugUnitTest --tests "*AeatXmlBuilderTest" --tests "*QrTributarioTest" --tests "*RegistroAltaTest"`
  Resultado esperado: FAIL porque no existe el serializador/QR completos.
- [x] **Paso 3: Implementar generadores puros y validador offline**

  Serializar solamente la instantánea inmutable; usar el XSD versionado en Tarea 1; impedir entidades externas y resolver imports desde assets. No generar firma XAdES para VERI*FACTU.
- [x] **Paso 4: Fijar `xml_payload` y QR al emitir**

  Incorporar el fragmento `RegistroFactura` a Tarea 3 y guardarlo en `FiscalRecordEntity.xml_payload`; antes del primer envío guardar también el XML completo del lote en `AeatSubmissionEntity.request_xml`. Los reintentos leen el mismo request persistido; no regeneran XML desde la carta o emisor vigente.
- [x] **Paso 5: Repetir pruebas**

  Mismo comando; resultado esperado: PASS y todos los XML pasan el XSD offline.
- [x] **Paso 6: Commit** — `a619c8c` (`Fase 8: serializar registros AEAT y generar QR tributario`); revisión independiente del código realizada; la aceptación fiscal integral conserva las discrepancias anotadas en el estado de T5. `docs/fiscal/**`, SPEC y Plan permanecen fuera del commit y sin staging.

  Mensaje: `Fase 8: serializar registros AEAT y generar QR tributario`.

### Tarea 6: Imprimir QR y facturas simplificadas/completas en ESC/POS

**Archivos:**
- Modificar: `app/src/main/java/es/laterraza/tpv/domain/impresion/Documento.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/domain/impresion/Ticket.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/data/impresion/EscPosCodificador.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/application/impresion/ColaImpresion.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/ui/core/ticket/TicketViewModel.kt` y `TicketPantalla.kt`
- Test: `app/src/test/java/es/laterraza/tpv/domain/impresion/TicketTest.kt`
- Test: `app/src/test/java/es/laterraza/tpv/application/impresion/ColaImpresionTest.kt`
- Test: `app/src/test/java/es/laterraza/tpv/data/impresion/EscPosCodificadorTest.kt`
- Test: `app/src/test/java/es/laterraza/tpv/application/impresion/ReimprimirTest.kt`
> Estado al 2026-12-15: Commits implementados: `e7b6c7b` y `0017fe7`. El fix round añadió pruebas de coherencia QR/documento, reimpresión intercalada de dos ventas y codificación/quiet zone. La puerta `ModoFiscal` sigue trasladada a T7; no hay aceptación física.


**Interfaces:**
- Añadir un bloque `Bloque.CodigoQr(val url: String, val anchoDots: Int)` a `Documento`; `maquetaTicket` recibe `DatosFactura` y `qrPayload` persistidos, no los reconstruye.
- Codificar QR ISO/IEC 18004:2015 con ZXing existente, corrección M y zona de silencio de cuatro módulos; imprimir imagen raster ESC/POS a 30 mm (tamaño dentro de 30–40 mm, válido en 58/80 mm), con «QR tributario:» encima y leyenda VERI*FACTU debajo.
- La reimpresión carga exactamente el mismo tipo, destinatario y `qr_payload` del registro original. Precuentas y justificantes mantienen su maqueta actual.
- En `release` `ModoFiscal.ENSAYO` deja la maqueta de ticket actual sin QR ni leyenda; la nueva impresión fiscal solo se activa en el perfil `debug` de pruebas.

- [x] **Paso 1: Pruebas que fallan**
  - `Factura F2 imprime QR tributario y leyenda`: incluye QR de 30 mm, texto previo y `VERI*FACTU`/leyenda completa.
  - `Factura F1 imprime su tipo y destinatario` y el ticket no muestra la advertencia antigua de 3.000 €.
  - En `release` la impresión sigue sin QR/leyenda y el ticket de ensayo conserva su formato actual.
  - `precuenta comanda y justificante no cambian`.
  - `raster ESC/POS se puede decodificar de vuelta al mismo URL`; comprueba ancho/píxeles para 58 mm y 80 mm.
  - `reimpresión conserva el mismo número QR y destinatario`.
- [x] **Paso 2: Ejecutar pruebas**

  Ejecutar: `rtk proxy .\gradlew.bat :app:testDebugUnitTest --tests "*TicketTest" --tests "*ColaImpresionTest" --tests "*EscPosCodificadorTest" --tests "*ReimprimirTest"`
  Resultado esperado: FAIL porque no hay bloque ni codificación QR.
- [x] **Paso 3: Implementar QR ESC/POS**

  Codificar la matriz como raster de monocromo usando los comandos ESC/POS compatibles con TM-m30III/TM-U220IIB; no convertir el QR a texto ni transliterar sus módulos.
- [x] **Paso 4: Repetir pruebas de impresión**

  Mismo comando; resultado esperado: PASS. Los textos/cortes existentes para comanda, precuenta, Z y justificante siguen iguales.
- [x] **Paso 5: Commit**

  Mensaje: `Fase 8: imprimir QR fiscal y preservar reimpresiones`.

> **Límite de revisión de T6:** la revisión inicial pidió una puerta explícita para `ModoFiscal.ENSAYO`; las pruebas nuevas cubren coherencia del QR, separación entre ventas, UTF-8 y zona de silencio. Una revisión posterior del vínculo QR/instantánea no halló bloqueantes en ese control, pero no reejecutó Gradle ni cerró la aceptación integral. T7 debe aplicar la puerta: solo `PRUEBAS` en debug puede imprimir QR; `ENSAYO` en debug y todas las variantes release no. Véase [informe de subagentes](../reviews/2026-12-15-fase8-verifactu-subagentes.md) y [reporte T6](../reviews/2026-12-15-fase8-verifactu-t6.md).

### Tarea 7: Certificado de pruebas y transporte SOAP AEAT

> **Hecha el 2026-12-16.** Cambios respecto a lo escrito abajo:
>
> - El cliente SOAP, el lector de respuestas, el certificado y la dirección de la AEAT están en `src/debug`, como
>   SumUp, y no en `main`: la release no lleva esas clases. `FiscalEnvironmentReleaseTest` lo comprueba, y también
>   que ningún código de `main` o `release` nombra un servicio de envío.
> - `AeatPort` devuelve `ResultadoEnvio` (`Recibida` o `Fallo`), no excepciones. `ErrorEnvioFiscal` lleva el código de
>   la AEAT y una `clave` para guardar. `Red` es que no salió nada; `Timeout`, que salió y no se sabe.
> - La AEAT identifica cada línea por emisor, número y fecha, no por nuestro id: se empareja con el XML guardado, y si
>   falta, sobra o se repite alguna, la respuesta entera es `RespuestaInvalida`.
> - El nombre del servidor se comprueba en el saludo TLS, sin depender del verificador de `HttpsURLConnection`, que es
>   común a toda la app: con él relajado por otra librería, el cliente aceptaba a un impostor. Hay prueba.
> - La respuesta al envío no trae `IdPeticion` (solo la consulta y los duplicados): queda a null y manda el CSV.
> - Un duplicado dice además cómo consta en la AEAT (`ResultadoRegistroAeat.duplicado`), para T8.
> - El QR depende de `ModoFiscal`, no de `BuildConfig.DEBUG`, en el papel y en la pantalla.
> - El selector de factura está solo en la pantalla de cobro y vale también para «A cuenta»; ese diálogo no lo repite.
> - Falta la forma de elegir el certificado, activar el perfil sintético y abrir la sesión desde la app: va en T9.
> - No se ha llamado a la AEAT. El cliente se probó contra un servidor HTTPS local con certificados inventados y el TLS
>   de Java; con el de Android falta probarlo en el emulador (Tarea 10, paso 4).

**Archivos:**
- Crear: `app/src/main/java/es/laterraza/tpv/application/fiscal/AeatPort.kt`
- Crear: `app/src/main/java/es/laterraza/tpv/data/fiscal/aeat/AndroidKeyChainCertificateProvider.kt`
- Crear: `app/src/main/java/es/laterraza/tpv/data/fiscal/aeat/AeatSoapClient.kt`
- Crear: `app/src/main/java/es/laterraza/tpv/data/fiscal/aeat/AeatResponseParser.kt`
- Crear: `app/src/main/java/es/laterraza/tpv/application/fiscal/ModoFiscal.kt`
- Completar aquí el selector/formulario fiscal de CobroPantalla.kt y DialogoCobroACuenta.kt, inicialmente aplazado por la ausencia de ModoFiscal durante T4.
- Ampliar tests CobroPantallaTest.kt, CobroPantallaTarjetaTest.kt y tests del diálogo a los modos ENSAYO/PRUEBAS.
- Crear: `app/src/debug/java/es/laterraza/tpv/di/FiscalEnvironmentModule.kt`
- Crear: `app/src/release/java/es/laterraza/tpv/di/FiscalEnvironmentModule.kt`
- Crear: `app/src/testRelease/java/es/laterraza/tpv/data/fiscal/FiscalEnvironmentReleaseTest.kt`
- Modificar: `app/src/main/AndroidManifest.xml` solo si el selector KeyChain requiere declarar integración/documentación del certificado; no añadir permiso para exponer claves
- Test: crear `app/src/test/java/es/laterraza/tpv/data/fiscal/AndroidKeyChainCertificateProviderTest.kt`
- Test: crear `app/src/test/java/es/laterraza/tpv/data/fiscal/AeatSoapClientTest.kt`

**Interfaces:**
- En T7, AeatPort.kt define AeatPort.registrar/consultar y RespuestaConsulta, y reutiliza ResultadoRegistroAeat/RespuestaRemision definidos en T3; no volver a declarar esos DTO.
- `interface ProveedorCertificadoAeat { fun obtenerMaterialTls(): MaterialCertificadoAeat? }` y `data class MaterialCertificadoAeat(val clavePrivada: PrivateKey, val cadena: List<X509Certificate>)` transfieren el material solo en memoria al `SSLContext`; nunca se serializa.
- `AeatResponseParser` vive en `data/` y solo convierte SOAP/XML a esos DTO del puerto de aplicación; no expone el XML crudo a la capa de aplicación.
- `ErrorEnvioFiscal` distingue configuración/`Client`, `Server`, timeout/red, respuesta XML inválida y rechazo por registro; cada caso determina si se corrige, consulta, reintenta o requiere atención.
- `AeatSoapClient` implementa SOAP 1.1 document/literal con `HttpsURLConnection` y `SSLContext` desde `AndroidKeyChainCertificateProvider`; conserva validación normal de cadena/hostname y no reutiliza `ClienteLan`/`ConfianzaFijada`.
- El certificado de pruebas se instala mediante Android KeyChain fuera de la app; la app guarda solo el alias/concesión que permita recuperar la cadena y clave privada. No guardar P12 ni contraseña en preferencias, base, outbox o logs. `AndroidKeyChainCertificateProvider` es independiente de `CertificadoLan`; si el certificado AEAT de pruebas no se puede usar mediante KeyChain, no introducir otra custodia sin revisar seguridad y volver al titular. La custodia de producción no se implementa ni configura en esta entrega.
- En `debug`, Hilt expone por defecto `AeatPortFalso`; un control de sesión de pruebas explícito puede usar `AeatSoapClient` con hostnames AEAT fijados y datos sintéticos. En `release`, Hilt expone `AeatPortDeshabilitado`; no compila hostnames ni selector de producción. Ningún endpoint AEAT se lee de BuildConfig/local.properties.
- `enum class ModoFiscal { ENSAYO, PRUEBAS }`; `debug` exige el perfil sintético explícito para pasar a `PRUEBAS`, `release` entrega siempre `ENSAYO` y `AeatPortDeshabilitado`.

- [x] **Paso 1: Pruebas de contrato y seguridad que fallan**
  - Cliente crea envelope con SOAPAction/header según WSDL y manda XML original byte por byte.
  - Acepta solo hostnames de pruebas fijados; hostname incorrecto, certificado de servidor inválido, certificado cliente ausente/malo y timeout producen error tipado, sin desactivar validación TLS.
  - Parser distingue respuesta normal, respuesta XML malformada y SOAP Fault `Client`/`Server`; parser deshabilita DOCTYPE/entidades externas.
  - El grafo `release` entrega `AeatPortDeshabilitado` y no contiene endpoints AEAT; el grafo `debug` solo permite el perfil `PRUEBAS` fijado.
  - El perfil `debug` recién instalado usa `AeatPortFalso` y no abre sockets; activar el transporte externo requiere iniciar explícitamente una sesión de pruebas.
  - El proveedor obtiene clave y cadena solo tras concesión KeyChain, no persiste P12/contraseña y no expone secretos en logs/SharedPreferences no cifrado.
- [x] **Paso 2: Ejecutar pruebas del adaptador**

  Ejecutar: `rtk proxy .\gradlew.bat :app:testDebugUnitTest --tests "*AndroidKeyChainCertificateProviderTest" --tests "*AeatSoapClientTest"`
  Resultado esperado: FAIL por puerto, almacén y cliente ausentes.
  Ejecutar después, sin paralelismo: `rtk proxy .\gradlew.bat :app:testReleaseUnitTest --tests "*FiscalEnvironmentReleaseTest"`; la variante release debe devolver solo `AeatPortDeshabilitado`.
- [x] **Paso 3: Implementar transporte de pruebas**

  Implementar solo endpoints AEAT `PRUEBAS` fijados por contrato y enlazarlo solo desde el módulo Hilt `debug`; límites de conexión/lectura explícitos; bodies SOAP generados por tarea previa; parseo namespace-aware con DTD/XXE prohibidos. No registrar cuerpo, NIF, contraseña, clave privada o XML completo.
- [x] **Paso 4: Repetir pruebas**

  Repetir los comandos debug y release; resultado esperado: PASS con servidor HTTPS local y certificado sintético, y release deshabilitado. No se llama a AEAT en esta tarea.
- [x] **Paso 5: Commit**

  Mensaje: `Fase 8: añadir cliente SOAP AEAT de pruebas con TLS`.

### Correcciones de T3, T4 y T6 (2026-12-16)

Una revisión del código de T1–T6 encontró fallos que las pruebas no veían. Corregidos en `21b5873`, `08a0869` y
`cccc8ae`, cada uno con su prueba vista en rojo:

- [x] El QR impreso medía 22,5 mm: ZXing reparte los 240 puntos entre símbolo, silencio y relleno. Ahora el
  símbolo mide de 30 a 40 mm sin contar la zona de silencio, y va centrado. `Bloque.CodigoQr(url)` ya no lleva ancho.
- [x] Un lote reprogramado volvía a salir al momento, un registro posterior lo adelantaba y podía haber dos lotes en
  vuelo. `reservarLote` devuelve `null` mientras haya un lote sin respuesta en vuelo o antes de su hora.
- [x] La espera de la AEAT se guardaba, pero no se aplicaba. Se respeta (60 s si la respuesta no la trae) salvo con un
  lote lleno de 1.000.
- [x] En un lote parcialmente correcto, las líneas `INCORRECTO` quedaban como enviadas. El estado en la cola sale
  ahora de cada línea; `INCORRECTO` y `ACEPTADO_CON_ERRORES` quedan en `attention`.
- [x] Una copia con facturas de la serie F no se podía importar: faltaba su campo en la pantalla.

El esquema de la rama es el **19**, no el 18: T4 añadió `MIGRACION_18_19` (`invoice_data_json` en los intentos de
cobro con tarjeta). Donde este Plan dice 17→18, léase 17→19.

### Tarea 7b: Emitir la factura fiscal al cobrar en `PRUEBAS`

> **Hecha el 2026-12-16.** Ninguna tarea conectaba el cobro con `registrarFiscal` ni decía de dónde sale la identidad
> del SIF.

**Cómo quedó:**
- Todos los cobros guardan su venta por `SaleRepository.registrar`, así que es ahí donde se emite. En `debug` lo
  implementa `VentasFiscales`: en `ENSAYO` hace lo de siempre y en `PRUEBAS` encadena, construye XML y QR, valida con los
  XSD y llama a `registrarFiscal`, dentro de la transacción del cobro. Si algo falla, el cobro entero se deshace.
- En `release`, `SaleRepository` es directamente `RoomSaleRepository`, como antes: esa clase no está en la app real.
- `SaleRepository.comprobarFactura` ensaya la factura entera sin guardar nada. `CobrosTarjeta` lo llama **antes del
  datáfono**, para que no se cobre en la tarjeta algo que luego no se pueda facturar.
- `PerfilFiscal.SINTETICO` tiene la identidad inventada del SIF y un NIF inventado. Si los datos fiscales de la app no
  llevan ese NIF, no se factura: el de verdad no puede acabar en un registro. La identidad de producción sigue abierta.
- `motivosNoFacturable` (dominio) reúne lo que bloquea: invitaciones, líneas a cero e IVA 0 % sin clasificar, además de
  los datos del documento. La pantalla de cobro lo enseña y desactiva los botones.

**Pruebas:** `VentasFiscalesTest` recorre los cuatro cobros con la base de verdad y los XSD oficiales.

**Límites:** la primera factura tras arrancar compila los esquemas y tarda más; hay que medirlo en la tablet (Tarea 10).
Un cobro con el datáfono ya aprobado cuya factura falle por otra causa queda «desconocido», como cualquier otro fallo al
guardar, y se resuelve a mano.

### Tarea 8: Respuestas, lote durable, espera y procesador solo en Core

> **Hecha el 2026-12-16.** Cómo quedó:
>
> - `ProcesadorFiscal` sigue el cuadro de la AEAT (descripción del servicio web 1.0.3, §5.1): avería suya o sin respuesta,
>   **reenviar el mismo mensaje**; `Client`, **corregir antes de reenviar**.
> - Esperas tras un fallo: 1, 2, 4… minutos hasta 1 hora; sin red, cada minuto. La AEAT pide «reintentos periódicos» en
>   las FAQ y no fija cuánto: estos tiempos son decisión nuestra y hay que contrastarlos antes de producción.
> - Un error `Client` **detiene la cola** (`ERROR_FINAL`): ni se repite ni la adelanta una factura posterior, hasta
>   `reanudar`. El botón va en T9 y el motivo está en `EstadoEnvioFiscal.detenidaPor`.
> - Un **duplicado** se aclara consultando la factura: si la huella es la nuestra, llegó en un envío anterior y se da por
>   aceptada; si es otra, hay dos facturas con el mismo número (p. ej. tras restaurar una copia antigua) y pide atención.
> - El arranque usa `TareaFiscal`: en `debug` es el procesador; en `release` no hace nada. `LaTerrazaApp` lo pone en
>   marcha solo en el Core, después de los datos, y un fallo suyo no afecta a la caja.
> - No hace falta vigilar la conexión: sin red no sale nada y se vuelve a probar al minuto.
> - Sin resolver: `Incidencia=S` en la cabecera de lo que se envía tarde. La petición ya guardada no se cambia; habrá que
>   decidirlo para los lotes nuevos con la orden delante.

**Archivos:**
- Crear: `app/src/main/java/es/laterraza/tpv/application/fiscal/ProcesadorFiscal.kt`
- Crear: `app/src/main/java/es/laterraza/tpv/data/fiscal/aeat/MapeoErroresAeat.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/LaTerrazaApp.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/data/db/Daos.kt` solo si la interfaz del repositorio requiere consultas `Flow` pendientes
- Modificar: `app/src/main/java/es/laterraza/tpv/data/repo/RoomSaleRepository.kt` solo para señal posterior al commit, sin red
- Crear: `app/src/test/java/es/laterraza/tpv/application/fiscal/ProcesadorFiscalTest.kt`
- Reutilizar: prueba `EnvioFiscalRoomTest.kt` creada en la Tarea 3

**Interfaces:**
- La cola ya respeta orden, esperas y un solo lote en vuelo (correcciones de 2026-12-16): el procesador no repite esa
  lógica.
- `LoteFiscal` y `RegistroFiscalPendiente` son `data class` con NIF y XML: nunca se escriben en el log.
- `data class ResultadoProcesamiento(val enviados: Int, val pendientes: Int, val proximoIntentoTs: Long?)` vive junto al procesador; `LoteFiscal` y `RegistroFiscalPendiente` los define `FiscalDeliveryRepository.kt` en la Tarea 3.
- `ProcesadorFiscal.procesarPendientes(): ResultadoProcesamiento` reclama secuencialmente la cadena, máximo 1.000 registros y un solo envío concurrente.
- ProcesadorFiscal usa el request_xml recuperado de LoteFiscal si ya estaba preparado. Para lote nuevo construye la petición, llama guardarPeticion(idLocal, requestXml) y confirma persistencia antes de AeatPort.registrar; tras reinicio nunca regenera una solicitud ya guardada.
- Tras cada respuesta, persiste en una transacción `IdPeticion`, CSV, espera, resultado global y estado/error de cada línea antes de consultar el siguiente lote.
- El retraso/reintento se basa en `TiempoEsperaEnvio` persistido y en la clasificación oficial; espera inicial 60 s; enviar pronto solo si el batch llegó a 1.000 o la regla AEAT lo indica. Un timeout/`Server` conserva `xml_payload`, serie, número y huella; consulta/reenvía el mismo registro según el procedimiento AEAT.
- `AceptadoConErrores` pasa a atención requerida, no se reintenta como rechazo. `Incorrecto` y SOAP Fault `Client` se presentan como error accionable; no se crea otra factura automáticamente.
- `LaTerrazaApp.arrancarCore`, después de `datos.await()`, arranca un loop fiscal serializado igual que los otros procesadores del Core; no se pone en `ServicioCore` ni se inicia en las comanderas. En reinicio vuelve a leer la outbox cifrada; no depende de estado solo en memoria.

- [x] **Paso 1: Pruebas del estado y concurrencia**
  - Los pendientes sobreviven al reinicio; se envía primero el registro más antiguo de la cadena y solo hay una petición en vuelo.
  - Un lease caducado al morir el proceso se puede reclamar; uno vigente bloquea una segunda instancia.
  - El lote de petición completa se detiene en 1.000 `RegistroFactura`; no se elimina hasta persistir los resultados de todas sus líneas.
  - La espera AEAT se conserva al recrear el procesador, parte del valor de referencia de 60 s y permite el envío anticipado al alcanzar 1.000 según la regla oficial.
  - Las respuestas falsas cubren `Correcto`, `ParcialmenteCorrecto`, `Incorrecto`, `AceptadoConErrores`, SOAP Fault `Client`/`Server`, timeout y duplicado; `AceptadoConErrores` nunca se clasifica como rechazo.
  - Timeout seguido de duplicado/consulta conserva un único número/huella/XML y el CSV recibido en la primera respuesta.
  - El rol Core procesa; la Comandera nunca abre cliente AEAT; una segunda instancia del procesador no duplica envíos.
- [x] **Paso 2: Ejecutar pruebas**

  Ejecutar: `rtk proxy .\gradlew.bat :app:testDebugUnitTest --tests "*ProcesadorFiscalTest" --tests "*EnvioFiscalRoomTest"`
  Resultado esperado: FAIL porque faltan las operaciones de procesador/repositorio.
- [x] **Paso 3: Implementar worker/loop**

  El almacenamiento manda; el loop solo despierta ante outbox disponible, conectividad o `next_attempt_ts`. Toda llamada va fuera de transacciones. Si una respuesta no se puede persistir, no se borra ni se reclama el trabajo siguiente.
- [x] **Paso 4: Repetir pruebas y verificar arranque Core/Comandera**

  Mismo comando; resultado esperado: PASS. Probar un reinicio del procesador sobre la misma base, no un reinicio destructivo.
- [x] **Paso 5: Commit**

  Mensaje: `Fase 8: procesar outbox fiscal AEAT con reintentos durables`.

### Tarea 9: Mostrar remisión y diagnóstico en Gestión › Fiscal

> **Hecha el 2026-12-16.** Cómo quedó:
>
> - Todo el panel está en `debug` (`EnviosDePruebas`). `main` solo tiene el hueco `SeccionEnvios`, y la release pone
>   `SeccionEnvios.Ninguna`: la pestaña Fiscal de la caja real es la de antes.
> - «Facturar con datos inventados» se confirma y cambia los datos fiscales del bar con `GuardarEmisor`, así que pide la
>   sesión del encargado y queda en el Registro. Al apagarlo se cierra la conexión; los datos inventados se quedan.
> - «Conectar con la AEAT de pruebas» exige certificado, se confirma y se desconecta al cerrar la app.
> - La cola enseña lo pendiente, el próximo envío, el último fallo y el último CSV. Detenida, el código de la AEAT y
>   «Volver a enviar». Las facturas rechazadas o aceptadas con errores salen con su número y su código.
> - No enseña ningún NIF, ni el nombre del certificado, ni el XML.
> - «Pendientes» ya no cuenta las que piden atención: van aparte.

**Archivos:**
- Modificar: `app/src/main/java/es/laterraza/tpv/application/Puertos.kt` y `app/src/main/java/es/laterraza/tpv/ui/core/gestion/GestionViewModel.kt` para exponer consulta/acción fiscal
- Modificar: `app/src/main/java/es/laterraza/tpv/ui/core/gestion/FiscalViewModel.kt`
- Modificar: `app/src/main/java/es/laterraza/tpv/ui/core/gestion/FiscalPantalla.kt`
- Modificar: `app/src/debug/java/es/laterraza/tpv/di/FiscalEnvironmentModule.kt` para proporcionar la acción de seleccionar certificado de pruebas
- Test: `app/src/test/java/es/laterraza/tpv/ui/core/gestion/FiscalPantallaTest.kt`
- Test: crear `app/src/test/java/es/laterraza/tpv/application/fiscal/FiscalEstadoTest.kt`

**Interfaces:**
- Extender `VistaFiscal` con cantidad/estado de pendientes, última espera, último CSV/IdPeticion, estado de certificado y resumen por registro; solo exponer NIF de forma redactada o no mostrarlo.
- Con la cola detenida (`detenidaPor`), decir el código de la AEAT y ofrecer «Volver a enviar» (`reanudar`).
- En `debug`, mostrar acción «Seleccionar certificado de pruebas» que abre Android KeyChain y guarda solo alias/concesión
  (`AndroidKeyChainCertificateProvider.alias`), el interruptor del perfil sintético (`ModoFiscalDePruebas`; al
  activarlo, guardar unos datos fiscales con el NIF de `PerfilFiscal.SINTETICO`) y abrir o
  cerrar la sesión con la AEAT de pruebas (`SesionAeatPruebas`). En `release` nada de eso existe.
- La vista es solo para encargado; estados de red, `Incorrecto`, `AceptadoConErrores`, duplicado, próxima hora de intento y resultado de la cadena tienen textos operativos distintos. No ofrecer toggle a producción.

- [x] **Paso 1: Escribir tests de vista y permisos**
  - cola vacía / pendiente / aceptada / aceptada con errores / incorrecta / timeout muestra el copy correspondiente.
  - NIF, XML completo, contraseña y clave privada no aparecen en texto/captura/log de estado.
  - usuario sin rol encargado no accede a la pantalla ni a acciones.
  - el encargado puede seleccionar el certificado de pruebas; la UI solo confirma que hay uno configurado y no muestra DN/NIF/clave/contraseña.
  - la pestaña de cadena existente y su botón siguen funcionando; los textos de ensayo siguen siendo correctos para registros antiguos.
- [x] **Paso 2: Ejecutar pruebas**

  Ejecutar: `rtk proxy .\gradlew.bat :app:testDebugUnitTest --tests "*FiscalPantallaTest" --tests "*FiscalEstadoTest"`
  Resultado esperado: FAIL por el modelo de remisión.
- [x] **Paso 3: Implementar estado y mensajes**

  Consumir solo campos minimizados de Room; no exponer payload ni respuestas SOAP crudas en UI.
- [x] **Paso 4: Repetir pruebas**

  Mismo comando; resultado esperado: PASS en los casos y roles definidos.
- [x] **Paso 5: Commit**

  Mensaje: `Fase 8: mostrar estados y errores de remisión fiscal`.

### Tarea 10: Aceptación sintética, puertas de producción y documentación

> **En curso desde el 2026-12-16.** Hecho sin dispositivo:
>
> - `AceptacionFiscalTest`: ensayo previo, F2, F1 cualificada y F1 completa; corte sin respuesta, reinicio con la base
>   cerrada y abierta, reenvío del mismo mensaje, CSV y avisos guardados; y seguir con una copia importada.
> - Migración de 9 a 19 y de 17 a 19 (la de la tablet real) sin perder ventas, Z ni cadena de ensayo.
> - **Fallo encontrado:** el Z mezclaba las dos series («Primero T-000001, Último F-000001»). Ahora las facturas
>   completas llevan sus propias líneas. Sin ellas el Z es igual que antes.
> - `AeatEnAndroidTest` en el emulador (Android 16), con un servidor propio: certificado aceptado y rechazado, servidor
>   desconocido o con el nombre cambiado, corte, sin respuesta y sin red. **Fallo encontrado:** con TLS 1.3 Android
>   se entera del certificado rechazado al leer la respuesta, y salía como `TIMEOUT`. Ya sale como `CONFIGURACION`.
> - Los XSD se compilan y validan en Android. La primera factura tras abrir la app tarda de 2 a 4 s más en el
>   emulador; las siguientes, unas décimas. Desde el 2026-12-16 se compilan en segundo plano al arrancar la app, o al
>   activar la facturación. Queda medirlo en la tablet antes de producción.
>
> - Recorrido en la tablet el mismo día, en la app de pruebas y con su impresora: F2, F1 cualificada y F1 completa
>   cobradas e impresas, los tres QR leídos de fotos del papel, la cola a cero con la AEAT de mentira, la cadena bien
>   y el Z con las dos series separadas. De ahí salieron la tilde de la leyenda y que Fiscal enseñara los registros
>   de ensayo como si fueran facturas; corregidos.
>
> - El QR impreso mide 35 mm de lado, medido con regla por el titular (la AEAT pide entre 30 y 40).
>
> - El bar imprime siempre en el mismo rollo (confirmado por el titular): no se prueba otro ancho.
>
> Falta: la puerta de la AEAT (paso 5).

**Archivos:**
- Modificar: `app/src/test/java/es/laterraza/tpv/data/MigracionTest.kt` y `app/src/test/java/es/laterraza/tpv/data/copias/BaseImportadaTest.kt` para cierre/restore con datos F1/F2 y outbox
- Crear: `app/src/testDebug/java/es/laterraza/tpv/AceptacionFiscalTest.kt` para la prueba vertical y las guardas de variante, sin modificar la configuración de producción
- Modificar: `docs/planificacion.md` y `docs/desarrollo.md` con límites y estado aprobados
- Modificar la SPEC solo si una prueba del contrato oficial descubre una discrepancia: volver al titular para aprobar el cambio, sin ampliar silenciosamente la posventa.

**Interfaces:**
- `AceptacionFiscalTest` recorre entrada completa F1, simplificada ordinaria F2 y simplificada cualificada F1/serie T → venta+registro+outbox → XML/XSD+QR → respuesta SOAP falsa → estado persistido en UI, con datos sintéticos y `AeatPort` falso.
- Las pruebas de migración/restauración sin conexión conservan `rehearsal`, siguiente número de serie T/F, tipo legal, código AEAT, instantánea fiscal, QR y marcas de la cola.
- Release no contiene endpoint de producción ni puede habilitarlo; el endpoint de pruebas en debug requiere un perfil explícito. La conexión externa AEAT es una puerta manual separada.

- [x] **Paso 1: Prueba vertical sintética que falla**
  - Una factura nacida del cobro existe junto con instantánea fiscal, QR y un trabajo outbox antes de llamar al transporte falso.
  - Una respuesta correcta falsa guarda estado global/por línea, CSV, `IdPeticion`, espera y estado de pantalla; la reimpresión conserva URL/píxeles/serie.
  - Tras reiniciar el proceso se recuperan los pendientes y se omiten filas `rehearsal` sin cambiar recuento/huella.
  - Release no puede instanciar `AeatPort` para producción; el perfil de pruebas no lee filas `rehearsal`.
- [ ] **Paso 2: Ejecutar comprobaciones completas en serie**

  Ejecutar `rtk proxy .\gradlew.bat :app:testDebugUnitTest` y después `rtk proxy .\gradlew.bat :app:testReleaseUnitTest :app:assembleDebug :app:assembleRelease`.
  Resultado esperado: ambos `BUILD SUCCESSFUL`; sin llamadas a AEAT ni API de terceros.
  Con R8 activo, Xerces carga clases por nombre y no tiene reglas propias: comprobar sobre el APK de release que
  arranca, y si el validador llega a usarse en release, añadir sus reglas y una prueba. GitHub no compila la release.
- [x] **Paso 3: Revisar la migración y el comportamiento de copias**

  Migrar a 18 una base de esquema 17 con ventas, cierres Z y cadena `rehearsal`; restaurarla y comparar recuentos, números, huellas y cola. Resultado esperado: ningún histórico perdido, ningún envío de `rehearsal` y ninguna cadena reiniciada.
- [ ] **Paso 4: Pruebas visuales en emulador y dispositivo con Android Studio**

  En Medium Phone, usar solo facturas sintéticas y transporte falso para recorrer F1 completa, F2 ordinaria, simplificada cualificada (AEAT F1/serie T), timeout y UI. En Samsung Core, usar únicamente el paquete `.debug` con base sintética separada y configurar su impresora de prueba para comprobar un QR impreso de 58 mm/80 mm; no tocar la base release ni enviar tickets reales del bar o usar credenciales de producción. Sin tercer dispositivo y sin `adb`.
  Además, en el emulador y contra un servidor HTTPS local: certificado aceptado, certificado rechazado, nombre de
  servidor cambiado y envío sin respuesta. Android usa Conscrypt y clasifica esos cortes con otras excepciones que el
  Java del PC; un certificado rechazado tiene que salir como `CONFIGURACION` y no como `TIMEOUT`.
- [ ] **Paso 5: Puerta manual de preproducción AEAT (no automática)**

  Solo cuando el titular aporte un certificado de pruebas por un flujo aprobado, identidad/valores sintéticos y autorización expresa para la petición, usar Medium Phone o la Samsung autorizada con endpoint fijo de preproducción. Guardar CSV/IdPeticion localmente y verificar F1 completa, F2 ordinaria, simplificada cualificada (AEAT F1/serie T), timeout/reintento y categorías de respuesta. Si falta un prerrequisito, dejar la puerta pendiente; no sustituir por KubiFACTU ni tickets reales.
- [ ] **Paso 6: Documentación y verificación final**

  Actualizar el estado de fase 8 sin marcar producción como habilitada; añadir un runbook breve para instalar certificado de pruebas, estados pendientes/error, recuperación de cola y puerta de producción. Ejecutar `rtk proxy py -3.14 -I tools/check_enlaces.py`, `rtk git diff --check` y revisar `rtk git status --short` para asegurar que solo se añaden los archivos previstos.
- [ ] **Paso 7: Commit**

  Mensaje: `Fase 8: aceptar envío VERI*FACTU en pruebas y documentar guardas`.

## Reglas de ejecución de este Plan

- El plan define trabajo local con pruebas sintéticas. La conexión real al portal externo queda en la Tarea 10, Paso 5 y requiere autorización explícita en ese momento; no se ejecuta automáticamente por completar el resto del Plan.
- El certificado de producción, endpoint de producción, primera cadena real, modalidad definitiva, declaración responsable (incluida la consulta sobre la regla temporal del productor de software) y posventa no se resuelven aquí. La app permanecerá sin capacidad de enviar a producción tras terminar este Plan.
- Un fallo de selección de tipo, instantánea, transacción, QR, validación XSD, transporte o persistencia detiene el paso afectado; no se permite saltarse pruebas ni instalar por encima de los datos del Core sin autorización separada.

