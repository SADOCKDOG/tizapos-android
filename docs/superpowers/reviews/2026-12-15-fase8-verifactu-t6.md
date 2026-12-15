# Informe Tarea 6 — QR fiscal y documentos ESC/POS

## Base y restricciones observadas

- Worktree: `C:\Users\yo\.codex\worktrees\fase8-verifactu-directo\LA_TERRAZA`
- Base: `a619c8cfb0346924a3944b636212aacb44f31fce`
- JDK usado: `C:\Program Files\Java\jdk-21.0.12`
- No se usaron `adb`, red, API AEAT, instalación APK ni impresión real.
- No se modificaron `docs/fiscal/**`, la SPEC ni el Plan. Los ficheros locales no versionados de esas rutas se dejaron fuera del staging.
- No se ejecutaron procesos Gradle simultáneos.

## Archivos y decisiones

### Archivos de alcance modificados

- `app/src/main/java/es/laterraza/tpv/domain/impresion/Documento.kt`
  - Añade `Bloque.CodigoQr(val url: String, val anchoDots: Int)`.
- `app/src/main/java/es/laterraza/tpv/domain/impresion/Ticket.kt`
  - `maquetaTicket` acepta `datosFactura` y `qrPayload`.
  - Mantiene la llamada legacy cuando no hay QR persistido.
  - F2 conserva el título simplificado.
  - F1 muestra `Factura completa`, destinatario, domicilio e identificación fiscal.
  - La ruta fiscal no muestra el aviso antiguo de 3.000 €.
  - Añade `QR tributario:`, bloque de 240 puntos y la leyenda `Factura verificable en la sede electronica de la AEAT · VERI*FACTU`.
  - Bloquea en la ruta fiscal invitaciones, líneas de importe cero y total cero; la ruta de ensayo existente no cambia.
  - `Documento.lineas` omite el raster QR de la previsualización textual.
- `app/src/main/java/es/laterraza/tpv/data/impresion/EscPosCodificador.kt`
  - Codifica ZXing con corrección M, `MARGIN=4` y UTF-8.
  - Rasteriza en monocromo mediante `GS v 0`, sin convertir los módulos a texto.
  - El ancho de 240 puntos equivale aproximadamente a 30 mm a 203 dpi y funciona con 58 mm (33 columnas) y 80 mm (48 columnas).
- `app/src/main/java/es/laterraza/tpv/application/impresion/ColaImpresion.kt`
  - Carga el QR desde la venta solo en `BuildConfig.DEBUG`.
  - En release, o sin QR persistido, conserva la maqueta legacy sin QR ni leyenda.
- `app/src/main/java/es/laterraza/tpv/ui/core/ticket/TicketViewModel.kt`
  - Propaga el QR congelado al estado de pantalla.
- `app/src/main/java/es/laterraza/tpv/ui/core/ticket/TicketPantalla.kt`
  - Usa los mismos datos fiscales y QR del estado, con la misma guarda debug/release.
  - No muestra el aviso de límite cuando está presentando una factura fiscal F1.

### Puente mínimo necesario para datos persistidos

El modelo/repository existentes tenían `FiscalRecordEntity.qrPayload`, pero `SaleRepository.venta` no lo exponía a impresión. Para que la reimpresión pueda recuperar exactamente el registro original se añadieron:

- `app/src/main/java/es/laterraza/tpv/domain/venta/Venta.kt`
  - `Venta.qrPayload`, nullable y con valor por defecto `null` para compatibilidad con ventas legacy/ensayo.
- `app/src/main/java/es/laterraza/tpv/data/repo/RoomSaleRepository.kt`
  - Hidrata `Venta.qrPayload` desde `FiscalRecordEntity.qrPayload` tanto en `venta` como en `ventaConSnapshot`.

No se modificó `Reimprimir.kt`: reencola por `ventaId`, y la cola vuelve a cargar la misma venta y el mismo registro fiscal inmutable.

## TDD y pruebas

### Paso rojo inicial

Comando exacto:

```text
rtk proxy powershell.exe -NoProfile -Command '$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.12"; & ".\gradlew.bat" ":app:testDebugUnitTest" "--tests" "*TicketTest" "--tests" "*ColaImpresionTest" "--tests" "*EscPosCodificadorTest" "--tests" "*ReimprimirTest"'
```

Resultado completo: `BUILD FAILED` en `:app:compileDebugUnitTestKotlin`, con referencias no resueltas a `Bloque.CodigoQr`, `qrPayload`, y los parámetros `datosFactura`/`qrPayload` de `maquetaTicket`. Esto confirmó el rojo antes de implementar.

### Suite focal final

Comando exacto:

```text
rtk proxy powershell.exe -NoProfile -Command '$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.12"; & ".\gradlew.bat" ":app:testDebugUnitTest" "--tests" "*TicketTest" "--tests" "*ColaImpresionTest" "--tests" "*EscPosCodificadorTest" "--tests" "*ReimprimirTest"'
```

Resultado: `BUILD SUCCESSFUL in 39s`; `38 actionable tasks: 9 executed, 29 up-to-date`.

La suite focal cubre:

- F2 con QR, rótulo y leyenda.
- F1 con tipo, destinatario e identificación, sin el aviso antiguo.
- Cola debug con QR persistido y copia idéntica.
- Release mediante la misma prueba parametrizada por `BuildConfig.DEBUG`, sin QR cuando la variante no es debug.
- Raster 58/80 mm, 240 puntos, 30 bytes por fila y decodificación al mismo URL.
- Reimpresión sin mutar el QR ni los datos documentales.
- Precuenta, comanda, justificante, cierre y resto de maqueta existente mediante los tests ya presentes.

### Suite completa debug

Comando exacto:

```text
rtk proxy powershell.exe -NoProfile -Command '$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.12"; & ".\gradlew.bat" ":app:testDebugUnitTest"'
```

Resultado: `BUILD SUCCESSFUL in 2m 21s`; `38 actionable tasks: 1 executed, 37 up-to-date`.

Resultados XML de `app/build/test-results/testDebugUnitTest`:

- Ficheros de suite: 282
- Tests: 2.997
- Fallos: 0
- Errores: 0
- Skipped: 0

### Suite completa release

Comando exacto:

```text
rtk proxy powershell.exe -NoProfile -Command '$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.12"; & ".\gradlew.bat" ":app:testReleaseUnitTest"'
```

Resultado: `BUILD SUCCESSFUL in 4m 56s`; `39 actionable tasks: 16 executed, 2 from cache, 21 up-to-date`.

Resultados XML de `app/build/test-results/testReleaseUnitTest`:

- Ficheros de suite: 279
- Tests: 2.953
- Fallos: 0
- Errores: 0
- Skipped: 0

La compilación de tests emitió únicamente warnings preexistentes de opt-in de `kotlinx.coroutines.ExperimentalCoroutinesApi`; no hubo warnings nuevos de esta tarea que impidieran la ejecución.

### Verificaciones finales

Comandos:

```text
rtk proxy git.exe diff --check
rtk proxy git.exe status --short
```

`git diff --check` no produjo salida ni errores. `git status --short` mostró únicamente los 12 archivos de código/tests de Tarea 6 y este informe como cambios de trabajo, además de los ficheros locales preexistentes no versionados bajo `docs/fiscal/**`, SPEC y Plan, que se mantienen fuera del staging.

## Riesgos y límites

1. La emisión fiscal, el modo `ModoFiscal` y el transporte AEAT siguen fuera de Tarea 6/T7. La guarda efectiva implementada aquí es `BuildConfig.DEBUG`; una futura selección fiscal debe mantener una única puerta de activación y no usar una preferencia UI para habilitar producción.
2. No se validó una impresora física ni un modelo real; el raster se validó sintéticamente con ZXing y el protocolo ESC/POS `GS v 0`.
3. La previsualización textual de `TicketPantalla` muestra rótulos/leyenda, pero no dibuja el bitmap del QR; el bitmap solo lo genera `EscPosCodificador` para el dispositivo de impresión.
4. No se hizo ninguna llamada AEAT ni se verificó un endpoint real. Los QR y facturas de prueba son sintéticos.
5. El puente `Venta.qrPayload` y su hidratación Room es el único cambio auxiliar fuera de los ficheros enumerados de impresión; se añadió porque sin exponer `FiscalRecordEntity.qrPayload` la reimpresión no podría conservar el QR original.

## Fix round 1 — 2026-12-15

Base de revisión: `e7b6c7b92499d070784ad09f7073c45204654981`. Se conservaron SPEC, Plan y `docs/fiscal/**`; no se implementó `ModoFiscal` ni se tocó producción porque los hallazgos se resuelven con pruebas más fieles y el código existente ya satisface esos casos con datos persistidos.

### Cambios de pruebas

- `app/src/test/java/es/laterraza/tpv/domain/impresion/TicketTest.kt`
  - F1/F2 ya no comparten `qrSintetico` fijo. Cada caso construye una `InstantaneaFiscal` sintética, genera `QrFiscal.desde(snapshot)` y llama a `construirUrlVerificacion`.
  - Comprueba que el bloque impreso contiene esa URL y que `nif`, serie/número, fecha e importe decodificados coinciden con la venta/documento; F1 usa serie `F` y F2 serie `T`.
- `app/src/test/java/es/laterraza/tpv/application/impresion/ReimprimirTest.kt`
  - Añade dos ventas fiscales sintéticas con series/números y destinatarios distintos. Reimprime A, B y A intercaladamente; para cada copia comprueba el identificador de venta en la cola, el mismo QR original, la serie/número, el destinatario correcto y la ausencia del otro destinatario.
- `app/src/test/java/es/laterraza/tpv/data/impresion/EscPosCodificadorTest.kt`
  - Construye una URL cuyo componente de serie contiene `Ñ`, espacio y `&`, y verifica `%C3%91%20%26`.
  - Compara cada píxel del raster ESC/POS con ZXing configurado explícitamente en UTF-8, corrección M y `MARGIN=4`; además decodifica de vuelta la misma URL percent-encoded.

No se modificó código de producción. En la primera ejecución del caso de dos ventas el fixture intentó configurar dos veces la misma impresora; se ajustó el fixture para configurarla una vez y marcar cada copia como impresa antes de solicitar la siguiente. La primera compilación también detectó un import faltante en el test, corregido antes de validar comportamiento.

### Prueba focal

Comando exacto:

```text
rtk proxy powershell.exe -NoProfile -Command '$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.12"; & ".\gradlew.bat" ":app:testDebugUnitTest" "--tests" "*TicketTest" "--tests" "*ColaImpresionTest" "--tests" "*EscPosCodificadorTest" "--tests" "*ReimprimirTest"'
```

Resultado final completo: `BUILD SUCCESSFUL in 13s`; `38 actionable tasks: 4 executed, 34 up-to-date`; los XML focales registran 123 tests, 0 fallos, 0 errores y 0 omitidos. No se ejecutó la suite completa en esta ronda, conforme al alcance solicitado.

### Privacidad y gate trasladado a T7

- El diff de esta ronda solo añade/ajusta pruebas: no añade logs, telemetría ni estado productivo. La inspección de la ruta de T6 encontró `VistaTicket.qrPayload` ya existente en `TicketViewModel`, que contiene la URL durante la pantalla de ticket; no se registra ni se envía a auditoría. No se encontró una exposición nueva de URL/NIF en esta ronda.
- **Gate obligatorio antes de aprobar el conjunto fiscal:** T7 implementará y probará `ModoFiscal`; únicamente `ModoFiscal.PRUEBAS` en `debug` puede entregar QR/leyenda a impresión. `ModoFiscal.ENSAYO` en `debug` y cualquier `release` deben conservar la maqueta actual sin QR ni leyenda. La guarda actual `BuildConfig.DEBUG` no demuestra por sí sola este requisito. No se implementó `ModoFiscal` en T6.
- Sin impresión física, dispositivo, `adb`, red ni llamada a AEAT. Los registros, ventas y destinatarios usados son sintéticos.

Riesgo pendiente: hasta que T7 cierre el gate anterior, una compilación `debug` en modo ENSAYO podría llegar a la ruta de QR si una venta conserva `qrPayload`; T6 sigue sin aprobación global aunque los hallazgos de cobertura de esta ronda estén atendidos.


## Verificación completa final — 2026-12-15

Tras integrar los cambios del fix round, se ejecutaron de nuevo las suites completas en serie desde el worktree de esta rama, con JDK 21.0.12:

1. `:app:testDebugUnitTest` — `BUILD SUCCESSFUL`; resultados XML: 282 suites, 2.999 pruebas, 0 fallos, 0 errores y 0 omitidas.
2. `:app:testReleaseUnitTest` — `BUILD SUCCESSFUL`; resultados XML: 279 suites, 2.955 pruebas, 0 fallos, 0 errores y 0 omitidas.

Estos resultados verifican las pruebas unitarias JVM del estado actual de la rama. No son una prueba de impresora física, dispositivo Android, conectividad AEAT ni cumplimiento jurídico; T7–T10 siguen pendientes.

> **Corrección del 2026-12-16.** Los 240 puntos no daban 30 mm: con la zona de silencio y el relleno de ZXing, el símbolo
> medía 22,5 mm. Corregido en `21b5873`.
