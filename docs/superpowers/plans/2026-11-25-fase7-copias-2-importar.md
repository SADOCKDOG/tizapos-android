# Fase 7, entrega 2: importar la copia de seguridad — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que el encargado, en una caja sin ventas, elija un fichero `.ltcopia`, lo abra con su contraseña, vea de qué es, escriba los últimos números impresos y sustituya toda la base por la de la copia, con la numeración siguiendo sin repetir.

**Architecture:** Las reglas (cabecera aceptable, números no menores, huecos y sus textos) son funciones puras del dominio. Un puerto `Restauracion` prepara la copia en dos fases:
- **En caliente**, se copia el fichero a la caché, se descifra a una base temporal con la clave de la tablet, se migra con Room, se comprueba, se ajustan numeración, comanderas y Registro, y se deja una marca.
- **Al arrancar de nuevo**, antes de abrir la base, se cambian los ficheros, con vuelta atrás si algo falla.

Los casos de uso los usa la pestaña Copias.

**Tech Stack:** Kotlin, Room/SQLCipher (`net.zetetic:sqlcipher-android` 4.6.1, esquema 17 sin cambios), Hilt, Compose M3 (`ActivityResultContracts.OpenDocument`), JUnit/Robolectric.

**Spec:** `docs/superpowers/specs/2026-11-25-fase7-copias-2-importar-design.md`

## Global Constraints

- Esquema sin cambios: sigue en `version = 17`. Sin dependencias nuevas.
- Nada por red. La copia elegida se copia a `cacheDir/importar/` (sigue cifrada) y todo temporal se borra al terminar, también si falla.
- Nunca en claro: la base temporal se cifra con la clave de esta tablet (`PassphraseManager.claveEnBruto(PassphraseManager.obtener(context))`). La contraseña no va en registros, mensajes, el Registro de Gestión ni texto SQL (usar argumentos enlazados, como `FotoCifradaSqlcipher`).
- Cabecera aceptable: `formato == 1` y `1 <= esquema <= version de la app (17)`.
- Solo se importa si la base no tiene filas en `sales`, `account_movements` ni `fiscal_records`, ni ningún `cash_shifts` con `z_number` no nulo.
- Numeración tras importar:
  - **Tickets:** `invoice_series.next_number` de la serie `T` = último ticket escrito + 1.
  - **Justificantes:** ajuste `Ajuste.ULTIMO_JUSTIFICANTE` (`"last_payment_receipt"`, ya existente) = último justificante escrito.
  - **Z:** ajuste nuevo `Ajuste.ULTIMO_Z` (`"last_z_number"`) = último Z escrito, y `siguienteNumeroZ()` pasa a ser `max(ULTIMO_Z, MAX(z_number)) + 1`.
- Los números escritos no pueden ser menores que los de la copia.
- Formatos de número: ticket `T-%06d`, Z `Z-%04d`, justificante `P-%06d`, como ya imprime la app.
- Al importar:
  - las comanderas de la copia quedan con `revoked_ts` puesto;
  - la contraseña usada pasa a ser la de las copias, sin revalidar;
  - «Última copia» queda vacía.
- El cambio de ficheros se hace **al arrancar**, antes de abrir la base. Hay que mover juntos `terraza.db`, `-wal` y `-shm`. Si algo falla, se deja la base anterior y se borran la marca y los temporales; la tablet nunca queda sin base.
- Textos exactos:
  - Botón «Importar copia».
  - Caja con ventas: «Solo se puede importar en una caja sin ventas.»
  - Errores de la copia:
    - «Este fichero no es una copia de La Terraza.»
    - «La copia es de una versión más nueva de la app: actualiza la app primero.»
    - «La contraseña no abre la copia.»
    - «La copia está dañada.»
  - Campo «Contraseña de la copia».
  - Resumen:
    - «Datos hasta: dd/MM/yyyy HH:mm» (el evento del Registro más reciente de la copia);
    - «Último ticket: T-000100» o «Último ticket: ninguno»;
    - «Último Z: Z-0010» o «Último Z: ninguno»;
    - «Último justificante: P-000003» o «Último justificante: ninguno».
  - Campos «Último ticket impreso», «Último Z impreso» y «Último justificante impreso», solo números.
  - Ayuda: «Si después de esta copia se imprimieron más, escribe los últimos números impresos (salen en el último Z o en el último ticket).»
  - Número menor: «No puede ser menor que el de la copia.»
  - Confirmación: «Se sustituye todo lo de esta tablet por la copia. No se puede deshacer.», con «Importar» y «Cancelar».
  - Eventos del Registro «Copia importada» (Después: el fichero) y «Tickets perdidos con la tablet anterior». En el segundo, Después son los rangos separados por « · », por ejemplo «T-000101 a T-000180 · Z-0011 a Z-0014», o «Sin números perdidos».
  - Si el cambio al arrancar falla: «No se pudo importar la copia. La caja sigue como estaba.»
- Solo el encargado (`exigirEncargado`) y solo en el Core.
- Textos y comentarios en español con tildes; ficheros con LF.
- Pruebas: `$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.12"; ./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug` (PowerShell). Nunca dos Gradle a la vez.
- Commits con el pie `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` (mensaje en fichero, `git commit -F`). Sin amend, reset, push, force push ni `git clean -x`. No tocar `wip/agp9-android-studio`.
- Prohibido usar adb, leer `PRIVATE/`, `keystore.properties` o `local.properties`, y descargar binarios.

## Review Focus

1. Fallo a mitad del cambio de ficheros al arrancar (un rename falla, queda un `-wal` de la base vieja): la tablet arranca con la base anterior entera y sin marca (tarea 3).
2. Copia de un esquema anterior: se migra en la base temporal **antes** del cambio, y si la migración falla no se toca nada (tarea 3; se ve en el emulador, tarea 6).
3. Números escritos vacíos o con letras: el botón «Importar» no se activa y no se lanza ninguna excepción (tarea 4).
4. Copia sin ventas, sin Z ni justificantes («ninguno»): los campos vienen con 0, se aceptan y no hay hueco (tareas 1 y 2).
5. Cancelar o salir de la pantalla tras leer la copia: los temporales se borran y la base no cambia (tareas 2 y 4).

---

### Task 1: Reglas de la importación (dominio puro)

**Files:**
- Modify: `app/src/main/java/es/laterraza/tpv/domain/copias/Copias.kt`
- Test: `app/src/test/java/es/laterraza/tpv/domain/copias/ImportarReglasTest.kt`

**Interfaces:**
- Consumes: `CabeceraCopia`, `FORMATO_COPIA`.
- Produces:
  - `enum class ProblemaCabecera { NO_ES_COPIA, MAS_NUEVA }`, `fun comprobarCabecera(cabecera: CabeceraCopia?, esquemaApp: Int): ProblemaCabecera?` (null si vale).
  - `data class Numeracion(val ultimoTicket: Long, val ultimoZ: Int, val ultimoJustificante: Long)` (0 = ninguno).
  - `enum class CampoNumeracion { TICKET, Z, JUSTIFICANTE }`, `fun camposMenores(copia: Numeracion, escrita: Numeracion): Set<CampoNumeracion>`.
  - `fun numerosPerdidos(copia: Numeracion, escrita: Numeracion): List<String>`: rangos en orden ticket, Z, justificante, p. ej. `"T-000101 a T-000180"`, `"Z-0011 a Z-0014"`, `"P-000004 a P-000004"`; vacía si no hay hueco.

- [ ] **Step 1: Pruebas que fallan** (`ImportarReglasTest`):
  - `comprobarCabecera`:
    - null → `NO_ES_COPIA`;
    - `CabeceraCopia(2, 17)` → `NO_ES_COPIA`;
    - `CabeceraCopia(1, 18)` con app 17 → `MAS_NUEVA`;
    - `(1, 17)` → null;
    - `(1, 12)` → null;
    - `(1, 0)` → `NO_ES_COPIA`.
  - `camposMenores(Numeracion(100, 10, 3), Numeracion(99, 10, 3))` = `{TICKET}`; iguales → vacío; los tres menores → los tres.
  - `numerosPerdidos(Numeracion(100, 10, 3), Numeracion(180, 14, 3))` = `["T-000101 a T-000180", "Z-0011 a Z-0014"]`; iguales → vacía; `Numeracion(0, 0, 0)` a `(0, 0, 0)` → vacía (Review Focus 4); `(0, 0, 0)` a `(5, 0, 0)` → `["T-000001 a T-000005"]`.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*ImportarReglasTest"` → FAIL.
- [ ] **Step 3: Implementar** con `Locale.ROOT`; reutilizar los formatos `T-%06d`, `Z-%04d` y `P-%06d`.
- [ ] **Step 4:** mismo comando → PASS.
- [ ] **Step 5: Commit** («Copias: reglas de la importación»).

---

### Task 2: Casos de uso de la importación

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/application/copias/Importar.kt`
- Modify: `application/copias/Copias.kt` (`AlmacenCopias.borrarUltima()`), `application/Puertos.kt` (`TipoEvento.COPIA_IMPORTADA = "BACKUP_IMPORTED"`, `TipoEvento.NUMEROS_PERDIDOS = "NUMBERS_LOST"`, `Ajuste.ULTIMO_Z = "last_z_number"`), `ui/core/gestion/RegistroViewModel.kt` (solo `queEs`: «Copia importada» y «Tickets perdidos con la tablet anterior», porque `RegistroViewModelTest` exige etiqueta para cada evento)
- Modify: `app/src/test/java/es/laterraza/tpv/application/Fakes.kt` (falsos y su sitio en `Escenario`)
- Test: `app/src/test/java/es/laterraza/tpv/application/copias/ImportarCasosTest.kt`

**Interfaces:**
- Consumes: tarea 1; `AlmacenCopias`, `exigirEncargado`, `AuditLog`, `Clock`, `IdGenerator`, `nuevoEvento`, `TipoEntidad.COPIA`.
- Produces:
  - `data class CopiaLeida(val id: String, val fichero: String?, val datosHasta: Long?, val numeracion: Numeracion)`: `id` identifica los temporales.
  - `interface Restauracion`:
    - `suspend fun cajaVacia(): Boolean`;
    - `suspend fun leer(origen: String, contrasena: String): CopiaLeida`, que lanza `ErrorImportar`;
    - `suspend fun preparar(copia: CopiaLeida, escrita: Numeracion, eventos: List<EventoAuditoria>)`;
    - `suspend fun descartar(copia: CopiaLeida)`;
    - `fun reiniciar()`.
  - `sealed class ErrorImportar(mensaje: String, causa: Throwable? = null) : Exception(mensaje, causa)` con `CajaConVentas`, `NoEsCopia`, `MasNueva`, `ContrasenaMala`, `Danada(causa)` y `NumerosMenores(val campos: Set<CampoNumeracion>)`. Sus mensajes son los textos de Global Constraints; para `NumerosMenores`, «No puede ser menor que el de la copia.».
  - `class PuedeImportar` → `suspend operator fun invoke(): Boolean`, que exige encargado.
  - `class LeerCopia` → `suspend operator fun invoke(origen: String, contrasena: String): CopiaLeida`. Exige encargado y `cajaVacia()`, y si no, lanza `CajaConVentas`.
  - `class ImportarCopia` → `suspend operator fun invoke(copia: CopiaLeida, escrita: Numeracion, contrasena: String)`. Pasos:
    1. Exige encargado y vuelve a comprobar `cajaVacia()`.
    2. Comprueba `camposMenores`; si no está vacío, `NumerosMenores` y `descartar` no se llama.
    3. Construye dos eventos:
       - `COPIA_IMPORTADA`: entidad `COPIA`, id = fichero o `"copia"`, datos `{"fichero", "datosHasta"}`;
       - `NUMEROS_PERDIDOS`: datos `{"rangos": rangos unidos por " · " o vacío}`.
    4. Llama a `preparar(copia, escrita, eventos)`.
    5. Llama a `almacen.guardarContrasena(contrasena)` y `almacen.borrarUltima()`.
    6. Llama a `reiniciar()`.

    Si `preparar` falla: `descartar(copia)` (sin tapar el error), la contraseña no cambia y se relanza.
  - `class DescartarCopia` → `suspend operator fun invoke(copia: CopiaLeida)`.

- [ ] **Step 1: Pruebas que fallan** (`ImportarCasosTest`, con un `FakeRestauracion`):
  - `PuedeImportar` y `LeerCopia` sin encargado → error de permiso de siempre.
  - Caja con ventas → `PuedeImportar` false y `LeerCopia` lanza `CajaConVentas` sin llamar a `leer`.
  - `ImportarCopia` con números válidos:
    - `preparar` recibe la numeración escrita y los dos eventos, con los rangos «T-000101 a T-000180 · Z-0011 a Z-0014»;
    - la contraseña queda guardada;
    - `ultima()` queda null;
    - `reiniciar` se llama una vez y después de `preparar`.
  - Sin hueco: los datos del evento llevan `rangos` vacío.
  - Número menor → `NumerosMenores({TICKET})`; no se llama a `preparar` ni a `reiniciar`; la contraseña no cambia.
  - `preparar` falla → `descartar` llamado; no `reiniciar`; contraseña sin cambiar; el error se propaga (Review Focus 5).
  - Ningún evento ni mensaje contiene la contraseña.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*ImportarCasosTest"` → FAIL.
- [ ] **Step 3: Implementar** (`@Inject constructor`), los falsos y `borrarUltima` en el falso de `AlmacenCopias`.
- [ ] **Step 4:** mismo comando → PASS; batería completa en verde.
- [ ] **Step 5: Commit** («Copias: casos de uso de la importación»).

---

### Task 3: Restauración en Android, numeración del Z y arranque

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/data/copias/RestauracionSqlcipher.kt` (implementa `Restauracion`)
- Create: `app/src/main/java/es/laterraza/tpv/data/copias/CambioDeBase.kt` (el cambio de ficheros al arrancar, sin SQLCipher, para poder probarlo en la JVM)
- Modify: `data/copias/AlmacenCopiasAndroid.kt` (`borrarUltima`), `data/repo/RoomTurnosRepository.kt` (`siguienteNumeroZ` con `Ajuste.ULTIMO_Z`), `data/db/PosDatabase.kt` (exponer las migraciones como lista reutilizable, sin cambiarlas), `LaTerrazaApp.kt` (aplicar el cambio pendiente en `arrancarCore`, en `Dispatchers.IO`, **antes** de pedir nada que abra la base), `di/CopiasModule.kt`
- Test: `app/src/test/java/es/laterraza/tpv/data/copias/CambioDeBaseTest.kt`, prueba de `siguienteNumeroZ` (Robolectric con la base de pruebas), `AlmacenCopiasAndroidTest` (borrarUltima)

**Interfaces:**
- Consumes: tareas 1 y 2; `leerCabecera`, `comprobarCabecera`, `PosDatabase.NOMBRE_BASE`, `PassphraseManager`, `NO_BORRAR`, `sinContrasena`.
- Produces:
  - `object CambioDeBase`:
    - `fun pendiente(dir: File): Boolean`;
    - `fun aplicar(dirBases: File, dirTrabajo: File): ResultadoCambio`, con `enum class ResultadoCambio { NADA, APLICADO, FALLIDO }`. `dirTrabajo` contiene `nueva.db` y la marca `listo`.
  - `RestauracionSqlcipher(context)`. En `leer`:
    1. Copia el URI a `cacheDir/importar/<id>/copia.ltcopia`.
    2. `leerCabecera` + `comprobarCabecera` → `NoEsCopia` / `MasNueva`.
    3. Abre la base cifrada con la contraseña (argumento enlazado). Si no abre → `ContrasenaMala`.
    4. `ATTACH` + `sqlcipher_export` a `nueva.db` con la clave en bruto de la tablet y `user_version` copiado.
    5. Abre `nueva.db` con Room (mismas migraciones) para migrarla, ejecuta `quick_check` y cierra. Si falla → `Danada`.
    6. Lee la numeración:
       - ticket: `next_number - 1` de la serie `T`;
       - Z: `MAX(z_number)`, o 0 si no hay;
       - justificante: el mayor entre `MAX(receipt_number)` y `Ajuste.ULTIMO_JUSTIFICANTE`;
       - `datosHasta`: `MAX(audit_events.ts)`.
    7. Devuelve el nombre del fichero (`DISPLAY_NAME`).

    `preparar` escribe en `nueva.db`, en una transacción:
    - la serie `T`;
    - `ULTIMO_Z` y `ULTIMO_JUSTIFICANTE`;
    - `revoked_ts` en `devices` sin revocar;
    - los eventos.

    Después crea la marca `listo` y borra `copia.ltcopia`. `descartar` borra el directorio. `reiniciar` relanza la actividad principal en una tarea nueva y termina el proceso. `cajaVacia` consulta la base actual con las cuatro condiciones de Global Constraints.
  - `aplicar`, sin marca → `NADA`. Con marca:
    1. Mueve `terraza.db`, `-wal` y `-shm` a `anterior/`.
    2. Mueve `nueva.db` a `terraza.db`.
    3. Borra `anterior/` y el directorio de trabajo → `APLICADO`.

    Si cualquier paso falla, devuelve lo movido a su sitio, borra la marca y `nueva.db` → `FALLIDO`. Un `APLICADO` o `FALLIDO` se guarda para que la UI lo diga una vez (ajuste en preferencias `copias`, clave `resultado_importar`).

- [ ] **Step 1: Pruebas que fallan:**
  - `CambioDeBaseTest`, con ficheros de texto en un directorio temporal:
    - sin marca → `NADA` y nada cambia;
    - con marca → `APLICADO`: `terraza.db` tiene el contenido de `nueva.db`, no quedan `-wal`/`-shm` viejos, y se borran `anterior/` y el directorio de trabajo;
    - un fallo simulado al mover `nueva.db` (por ejemplo, `nueva.db` es un directorio) → `FALLIDO`, `terraza.db`, `-wal` y `-shm` originales en su sitio y sin marca (Review Focus 1).
  - `siguienteNumeroZ`: sin ajuste y sin Z → 1; con Z-0003 y `ULTIMO_Z = 14` → 15; con Z-0020 y `ULTIMO_Z = 14` → 21.
  - `AlmacenCopiasAndroid.borrarUltima` → `ultima()` null.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*CambioDeBaseTest" --tests "*copias*" --tests "*Turnos*"` → FAIL.
- [ ] **Step 3: Implementar.** `RestauracionSqlcipher` usa la librería nativa y no se prueba en la JVM; se prueba en el emulador (tarea 6). Que deje el log con duraciones y motivo sin contraseña, como `FotoCifradaSqlcipher`.
- [ ] **Step 4:** mismo comando → PASS; batería completa y `assembleDebug` en verde.
- [ ] **Step 5: Commit** («Copias: restauración, cambio de base al arrancar y Z con mínimo»).

---

### Task 4: Importar en la pestaña Copias

**Files:**
- Modify: `ui/core/gestion/CopiasPantalla.kt`, `CopiasViewModel.kt`, `GestionViewModel.kt` (`CasosGestion` con los casos de la tarea 2), `RegistroViewModel.kt` («Después:» de los dos eventos), `MainActivity.kt` (si hace falta para el aviso tras el arranque)
- Test: `app/src/test/java/es/laterraza/tpv/ui/core/gestion/ImportarPantallaTest.kt`

**Interfaces:**
- Consumes: tarea 2; `ActivityResultContracts.OpenDocument` con `arrayOf("*/*")` (Android no conoce el tipo `.ltcopia`).
- Produces: en `CopiasViewModel`:
  - `puedeImportar` en el estado;
  - `elegirCopia(origen: String)`;
  - `leerCopia(contrasena: String)`;
  - `importar(ultimoTicket: String, ultimoZ: String, ultimoJustificante: String)`;
  - `cancelarImportacion()`, que llama a `DescartarCopia` si ya se leyó.

  Pasos en la pantalla:
  1. Botón «Importar copia», activo solo con `puedeImportar`; si no, el texto de caja con ventas.
  2. Selector de fichero y diálogo con «Contraseña de la copia».
  3. Resumen (Datos hasta, Último ticket, Z y justificante), los tres campos rellenos con los de la copia y la ayuda.
  4. Confirmación con su texto y «Importar» / «Cancelar».

  Si los campos no son números enteros ≥ 0, «Importar» queda desactivado (Review Focus 3). Al salir de la pestaña con una copia leída, se descarta (Review Focus 5). Si al arrancar quedó `FALLIDO`, Gestión › Copias lo dice una vez con su texto. Si quedó `APLICADO`, no dice nada: los eventos están en el Registro.

- [ ] **Step 1: Pruebas que fallan** (`ImportarPantallaTest`, Robolectric con `Escenario` y `FakeRestauracion`):
  - con ventas, el botón está desactivado y se ve el texto;
  - leer con una contraseña mala enseña «La contraseña no abre la copia.»;
  - leída, se ven «Último ticket: T-000100» y los campos con 100, 10 y 3;
  - escribir 99 en el ticket enseña «No puede ser menor que el de la copia.» y no prepara;
  - con «12a», «Importar» queda desactivado;
  - confirmar llama a `preparar` y a `reiniciar` una vez;
  - cancelar tras leer llama a `descartar`;
  - con «ninguno» (todo 0) se ve «Último ticket: ninguno» y se importa sin hueco;
  - la contraseña no aparece en ningún texto;
  - el Registro enseña «Copia importada» y «Tickets perdidos con la tablet anterior» con «T-000101 a T-000180 · Z-0011 a Z-0014» o «Sin números perdidos»;
  - con resultado `FALLIDO` guardado, sale «No se pudo importar la copia. La caja sigue como estaba.» una vez.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*ImportarPantallaTest"` → FAIL.
- [ ] **Step 3: Implementar.**
- [ ] **Step 4:** mismo comando → PASS; batería completa en verde.
- [ ] **Step 5: Commit** («Copias: importar desde la pestaña de Gestión»).

---

### Task 5: Documentación

**Files:**
- Modify: `docs/runbook.md`: sección «Restaurar una copia en una tablet nueva». Los pasos:
  1. Instalar.
  2. Elegir «Caja (Core)».
  3. Fijar el PIN del encargado.
  4. Gestión › Copias › «Importar copia», con la contraseña.
  5. Escribir los últimos números impresos, que salen en el último Z o el último ticket.
  6. Confirmar y esperar a que se reinicie.
  7. Emparejar otra vez los móviles.
  8. Dar de alta la impresora si falta.

  Incluye también:
  - qué hacer sin la contraseña: no se puede;
  - qué hacer si sale «No se pudo importar…»: la caja sigue como estaba.

  En «Desinstalar y reinstalar» y «Copias de seguridad», quitar que la importación «llega en la entrega 2».
- Modify: `docs/funciones.md` (importar en la pestaña Copias), `docs/planificacion.md` (fase 7, entrega 2 en curso con plan y spec), `docs/fiscal/consulta-asesor.md` (pregunta: cómo tratar el hueco de números tras restaurar una copia, y si debe constar en algún sitio además del Registro).

- [ ] **Step 1:** Escribir los cambios; comprobar los enlaces internos de los ficheros tocados (script Python de la biblioteca estándar en `C:\Users\yo\AppData\Local\Temp`, sin commitearlo).
- [ ] **Step 2: Commit** («Documentación: importar una copia»).

---

### Task 6: Prueba en el emulador (la hace el controlador, no un subagente)

Decidido por el titular: el **emulador de Android del ordenador**, nunca la caja real ni la app de pruebas de la tablet. Lo que imprime en la tablet se avisa antes.

1. En la app de pruebas de la tablet (con permiso del titular): Gestión › Copias › «Exportar copia» a Descargas, y bajar el fichero al ordenador con `adb pull`.
2. En el emulador:
   - instalar la debug y elegir «Caja (Core)»;
   - fijar el PIN del encargado (el titular);
   - subir la copia con `adb push` a Descargas del emulador.
3. «Importar copia»:
   - con una contraseña mala, sale el mensaje;
   - con la buena, salen el resumen y los números de la copia;
   - poner un ticket mayor (hueco).
4. Confirmar. La app se reinicia y queda como la caja de pruebas:
   - empleados, carta y tickets;
   - el siguiente ticket sigue desde el escrito;
   - en el Registro, «Copia importada» y el hueco;
   - comanderas dadas de baja;
   - Gestión › Fiscal «La cadena está bien».
5. Comprobar con `run-as` que no quedan temporales en `cache/importar` ni `anterior/`.
6. Borrar la copia del ordenador y de Descargas de la tablet y del emulador.
