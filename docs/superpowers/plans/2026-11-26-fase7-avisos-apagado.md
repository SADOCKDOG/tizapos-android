# Fase 7, entrega 3: avisos de batería y de apagado, y arranque al encender — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que la caja avise en la sala cuando está desenchufada con la caja abierta, apunte en el Registro cuándo estuvo apagada y, al encender la tablet, vuelva a atender a las comanderas sin que nadie abra la app.

**Architecture:** Las reglas (banda, apagón y textos) son funciones puras del dominio. Un vigía en `application/` guarda una señal cada minuto a través de puertos (señal, datos de arranque, Registro). Los adaptadores Android leen la batería y el número de arranque y guardan la señal en preferencias; `LaTerrazaApp` arranca el vigía. Un receptor de arranque, declarado solo en la variante `release`, levanta `ServicioCore`.

**Tech Stack:** Kotlin, Compose M3, Hilt, Room/SQLCipher (esquema 17 sin cambios), `BroadcastReceiver`, servicio en primer plano `specialUse`, JUnit/Robolectric.

**Spec:** `docs/superpowers/specs/2026-11-26-fase7-avisos-apagado-design.md`

## Global Constraints

- Esquema sin cambios: sigue en `version = 17`. Sin dependencias nuevas. `minSdk 26`, `targetSdk 36`.
- Nada de esto bloquea ni retrasa un cobro. Ningún fallo de la vigilancia o del arranque tira la app: se registra en el log y la caja sigue.
- Sin alarmas, sin `WakeLock`, sin `AlarmManager` ni `WorkManager`.
- Permisos nuevos del manifiesto: solo `RECEIVE_BOOT_COMPLETED` y `POST_NOTIFICATIONS`.
- Banda: solo en la Sala, encima de las demás, con turno abierto y tablet sin enchufar. Textos exactos:
  - batería ≥ 30 %: «Caja desenchufada · batería N %»;
  - batería < 30 %: «Batería baja: N %. Enchufa la caja ya».
- Apagado: se apunta solo si cambió el número de arranque y entre la última señal y el encendido pasaron **5 minutos o más**, o si el encendido es anterior a la última señal.
- Textos exactos del Registro:
  - quién: «Caja»;
  - «Caja apagada. Última señal HH:mm · encendida HH:mm»;
  - si son días distintos (hora de `Europe/Madrid`): «Caja apagada. Última señal dd/MM HH:mm · encendida dd/MM HH:mm»;
  - hora que no cuadra: «Caja apagada (la hora de la tablet no cuadra)».
- Señal cada **60 s**; el apunte se escribe **60 s después** de ponerse en marcha; la última señal se lee antes de guardar ninguna nueva.
- Notificación: «Toca para abrir la caja» cuando el servicio arranca al encender; «Atendiendo comanderas» en cuanto se abre la pantalla. Canal silencioso (`IMPORTANCE_LOW`). Tocarla abre la app.
- El receptor de arranque **solo existe en la variante `release`**; la app de pruebas no recibe el aviso. Solo actúa con rol `CORE`.
- El permiso de notificaciones se pide **una sola vez**, en la caja, a partir de Android 13.
- Textos y comentarios en español con tildes; ficheros con LF.
- Pruebas: `$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.12"; ./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug` (PowerShell). Nunca dos Gradle a la vez.
- Commits con el pie `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>` (mensaje en fichero, `git commit -F`). Sin amend, reset, push, force push ni `git clean -x`. No tocar `wip/agp9-android-studio`.
- Prohibido usar adb, leer `PRIVATE/`, `keystore.properties` o `local.properties`, y descargar binarios.

## Review Focus

1. La tablet se apaga o la app muere durante el minuto de espera: el siguiente arranque apunta una sola vez, desde la señal antigua (tarea 2).
2. Actualizar la app o forzar su detención sin reiniciar la tablet: no se apunta nada (tareas 1 y 2).
3. La hora cambia al arrancar: la hora de encendido se calcula tras la espera, y un encendido anterior a la última señal da el texto de hora que no cuadra (tareas 1 y 2).
4. Aviso de batería sin nivel o con escala 0: no sale banda y no falla nada (tarea 3).
5. App de pruebas, comandera o rol sin elegir al encender: no se arranca nada (tarea 5).

---

### Task 1: Reglas de la banda y del apagado (dominio puro)

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/domain/apagado/Apagado.kt`
- Test: `app/src/test/java/es/laterraza/tpv/domain/apagado/ApagadoTest.kt`

**Interfaces:**
- Produces:
  - `data class EstadoBateria(val porcentaje: Int, val enchufada: Boolean)`
  - `const val LIMITE_BATERIA_BAJA = 30`, `const val MINIMO_APAGADO_MS = 300_000L`
  - `fun avisoBateria(bateria: EstadoBateria?, cajaAbierta: Boolean): String?`
  - `data class Senal(val ts: Long, val arranque: Int)`
  - `data class Apagon(val ultimaSenal: Long, val encendida: Long)` con `val horaDudosa: Boolean get() = encendida < ultimaSenal`
  - `fun apagonDesde(anterior: Senal?, arranqueActual: Int?, encendida: Long): Apagon?`
  - `fun textoApagon(apagon: Apagon, zona: ZoneId): String`

- [ ] **Step 1: Pruebas que fallan** (`ApagadoTest`):
  - `avisoBateria`: `(EstadoBateria(82, false), true)` → «Caja desenchufada · batería 82 %»; 30 → «Caja desenchufada · batería 30 %»; 29 → «Batería baja: 29 %. Enchufa la caja ya»; 0 → batería baja; enchufada → null (también al 5 %); caja cerrada → null; `null` → null.
  - `apagonDesde`: sin señal anterior → null; mismo número de arranque aunque pasen horas → null (Review Focus 2); `arranqueActual = null` → null; reinicio con 4 min 59 s → null; con 5 min exactos → `Apagon(ts, encendida)`; encendida 1 s antes de la señal → apagón con `horaDudosa` true (Review Focus 3); número de arranque menor que el guardado (tablet restaurada) → cuenta como reinicio.
  - `textoApagon` en `Europe/Madrid`: mismo día → «Caja apagada. Última señal 23:00 · encendida 23:30»; días distintos → «Caja apagada. Última señal 25/11 23:00 · encendida 26/11 08:00»; instantes a las 23:30 UTC y 00:30 UTC del mismo día UTC que en Madrid son días distintos → forma con fecha; hora dudosa → «Caja apagada (la hora de la tablet no cuadra)».
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*ApagadoTest"` → FAIL.
- [ ] **Step 3: Implementar** con `java.time` y `Locale.ROOT`.
- [ ] **Step 4:** mismo comando → PASS.
- [ ] **Step 5: Commit** («Apagado: reglas de la banda de batería y del apunte»).

---

### Task 2: Vigía del apagado y su apunte en el Registro

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/application/apagado/VigiaApagado.kt` (puertos, vigía)
- Modify: `application/Puertos.kt` (`TipoEvento.CAJA_APAGADA = "POWER_GAP"`, `TipoEntidad.TABLET = "tablet"`), `ui/core/gestion/RegistroViewModel.kt` (etiqueta, texto completo en «qué», quién «Caja»)
- Modify: `app/src/test/java/es/laterraza/tpv/application/Fakes.kt` (falsos de los puertos y su sitio en `Escenario`)
- Test: `app/src/test/java/es/laterraza/tpv/application/apagado/VigiaApagadoTest.kt`, y los casos nuevos del Registro en `RegistroViewModelTest` o una prueba aparte junto a ella

**Interfaces:**
- Consumes: tarea 1; `AuditLog`, `Clock`, `IdGenerator`, `Transaccion`, `nuevoEvento`, `Actor`.
- Produces:
  - `interface AlmacenSenal { fun leer(): Senal?; fun guardar(senal: Senal) }`
  - `interface DatosDeArranque { fun numero(): Int?; fun encendida(): Long }`
  - `const val EMPLEADO_CAJA = "caja"`
  - `class VigiaApagado @Inject constructor(almacen: AlmacenSenal, arranque: DatosDeArranque, tx: Transaccion, auditoria: AuditLog, reloj: Clock, ids: IdGenerator)` con:
    - `suspend fun vigilar()`: no termina hasta que se cancela.
    - `fun senalar()`: guarda una señal ahora; no hace nada hasta que `vigilar` haya resuelto el apunte pendiente.
  - `const val ESPERA_APUNTE_MS = 60_000L`, `const val CADA_SENAL_MS = 60_000L`

`vigilar`:
1. Lee la señal anterior.
2. Si el número de arranque cambió respecto a ella, espera `ESPERA_APUNTE_MS`; calcula `apagonDesde(anterior, numero, arranque.encendida())` **después** de la espera; si hay apagón, lo apunta en una transacción: actor `Actor(EMPLEADO_CAJA, "core")`, tipo `CAJA_APAGADA`, entidad `TABLET`, id `"core"`, datos `{"ultimaSenal": "<ts>", "encendida": "<ts>"}`.
3. Marca la vigilancia como lista y guarda `Senal(reloj.ahora(), numero)`; repite cada `CADA_SENAL_MS`.

Sin número de arranque (`null`) no guarda señales ni apunta. Si apuntar falla, no guarda señales: el siguiente ciclo lo reintenta. Un fallo al guardar una señal no detiene el bucle. `CancellationException` se propaga siempre.

En el Registro: quién «Caja» para `EMPLEADO_CAJA`; «qué» = `textoApagon(Apagon(...), zona)` leyendo los dos datos; si faltan o no son números, «Caja apagada».

- [ ] **Step 1: Pruebas que fallan** (`VigiaApagadoTest`, con tiempo virtual):
  - primera vez: guarda señal enseguida y cada 60 s; no apunta.
  - mismo arranque (app actualizada o parada): no apunta, ni tras una hora (Review Focus 2).
  - reinicio con 2 h apagada: no apunta antes de 60 s; a los 60 s un solo evento con esos datos y actor `("caja", "core")`; después guarda señales; no hay segundo apunte.
  - cancelar a los 30 s y volver a lanzar: no se guardó señal nueva y al final hay exactamente un apunte desde la señal antigua (Review Focus 1).
  - `senalar()` antes de resolver el pendiente no guarda; después sí.
  - la hora de encendido se toma tras la espera: si el falso cambia `encendida()` durante la espera, el apunte lleva la nueva (Review Focus 3).
  - reinicio de menos de 5 min: no apunta y guarda señal.
  - apuntar falla una vez: no guarda señal; al siguiente ciclo apunta una vez.
  - guardar una señal falla: el bucle sigue.
  - Registro: «Caja» y el texto completo; datos rotos → «Caja apagada».
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*VigiaApagadoTest" --tests "*Registro*"` → FAIL.
- [ ] **Step 3: Implementar** vigía, falsos y Registro.
- [ ] **Step 4:** mismo comando → PASS; batería completa en verde.
- [ ] **Step 5: Commit** («Apagado: vigía y apunte en el Registro»).

---

### Task 3: Batería, señal y arranque del vigía en Android

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/data/apagado/AlmacenSenalAndroid.kt`, `DatosDeArranqueAndroid.kt`, `BateriaAndroid.kt`, `app/src/main/java/es/laterraza/tpv/di/ApagadoModule.kt`
- Modify: `application/apagado/VigiaApagado.kt` (puerto `Bateria`), `LaTerrazaApp.kt`
- Test: `app/src/test/java/es/laterraza/tpv/data/apagado/AlmacenSenalAndroidTest.kt`, `BateriaAndroidTest.kt`, `DatosDeArranqueAndroidTest.kt` (Robolectric)

**Interfaces:**
- Consumes: tareas 1 y 2.
- Produces:
  - `interface Bateria { fun observar(): Flow<EstadoBateria?> }`
  - `AlmacenSenalAndroid(prefs)`: preferencias `apagado` (`const val PREFERENCIAS = "apagado"`), `commit()`; sin las dos claves → `null`.
  - `DatosDeArranqueAndroid(context)`: `Settings.Global.BOOT_COUNT` (sin él → `null`); `encendida()` = `System.currentTimeMillis() - SystemClock.elapsedRealtime()`.
  - `BateriaAndroid(context)`: `callbackFlow` sobre `ACTION_BATTERY_CHANGED` (sin exportar), se da de baja al cerrar; `porcentaje = level * 100 / scale`; `enchufada = EXTRA_PLUGGED != 0`; sin `level`, `scale <= 0` o sin `plugged` → `null`; solo emite cambios.
  - `ApagadoModule`: enlaza los tres puertos como `@Singleton`.
  - En `LaTerrazaApp.arrancarCore`, después de `datos.await()`: lanza `vigia.vigilar()` en `alcance`, con `try/catch` que registre el fallo y reintente tras `ESPERA_AVERIA_MS`; registra una vez un receptor de `Intent.ACTION_SHUTDOWN` que llama a `vigia.senalar()`. `VigiaApagado` se inyecta como `Provider`, igual que la cola.

- [ ] **Step 1: Pruebas que fallan:**
  - almacén: sin nada → `null`; guardar y leer; sobrevive a crear otro almacén sobre las mismas preferencias.
  - batería (enviando el aviso con Robolectric): `level 41, scale 100, plugged 0` → `EstadoBateria(41, false)`; `level 50, scale 200, plugged 1` → `(25, true)`; sin `level` o `scale 0` → `null` (Review Focus 4); dos avisos iguales emiten una vez; al cancelar no queda receptor registrado.
  - arranque: con `BOOT_COUNT = 7` → 7; sin él → `null`; `encendida()` ≈ ahora − tiempo encendido.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*data.apagado.*"` → FAIL.
- [ ] **Step 3: Implementar.**
- [ ] **Step 4:** mismo comando → PASS; batería completa y `assembleDebug` en verde (Hilt resuelve).
- [ ] **Step 5: Commit** («Apagado: batería, señal y número de arranque en Android»).

---

### Task 4: Banda de batería en la Sala

**Files:**
- Modify: `ui/core/sala/SalaPantalla.kt` (parámetro `bateria: Flow<EstadoBateria?>`, obligatorio), `ui/core/CasosCore.kt` (`val bateria: Bateria`), `ui/core/MainActivity.kt`
- Test: `app/src/test/java/es/laterraza/tpv/ui/core/sala/BandaBateriaTest.kt`; ajustar las pruebas que ya montan `SalaPantalla`

**Interfaces:**
- Consumes: `avisoBateria`, `Bateria`, `estadoCaja.turno` (ya lo observa la Sala).

La banda usa el estilo de las demás (`errorContainer`, ancho completo, sin clic) y va **la primera** de la columna. En `MainActivity` el flujo se crea una vez con `remember`. Si el flujo falla, no hay banda y la Sala sigue.

- [ ] **Step 1: Pruebas que fallan** (`BandaBateriaTest`, Robolectric, montando la Sala como `SalaPantallaCajaTest`):
  - caja abierta y `(82, false)` → se ve «Caja desenchufada · batería 82 %»;
  - cambia a `(28, false)` → «Batería baja: 28 %. Enchufa la caja ya» y no la anterior;
  - cambia a `(28, true)` → ninguna de las dos;
  - caja cerrada y `(10, false)` → nada;
  - `null` → nada;
  - flujo que lanza → la Sala se ve y no hay banda.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*BandaBateriaTest"` → FAIL.
- [ ] **Step 3: Implementar.**
- [ ] **Step 4:** mismo comando → PASS; batería completa en verde.
- [ ] **Step 5: Commit** («Apagado: banda de batería en la sala»).

---

### Task 5: Arranque al encender, notificación y permiso

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/ArranqueReceiver.kt`, `app/src/main/java/es/laterraza/tpv/ui/core/PermisoNotificaciones.kt`
- Modify: `app/src/main/AndroidManifest.xml` (los dos permisos), `app/src/release/AndroidManifest.xml` (receptor; créalo si no existe), `ServicioCore.kt`, `ui/core/MainActivity.kt`
- Test: `app/src/test/java/es/laterraza/tpv/ArranqueReceiverTest.kt`, `ServicioCoreTest.kt`, `ui/core/PermisoNotificacionesTest.kt`; `app/src/testRelease/java/es/laterraza/tpv/ManifiestoArranqueTest.kt` y `app/src/testDebug/java/es/laterraza/tpv/ManifiestoArranqueTest.kt`

**Interfaces:**
- Consumes: `AlmacenRol`, `rolInicial`, `PosDatabase.NOMBRE_BASE`, `ServicioCore`.
- Produces:
  - `fun arrancaAlEncender(accion: String?, rol: Rol?): Boolean` (true solo con `Intent.ACTION_BOOT_COMPLETED` y `Rol.CORE`).
  - `class ArranqueReceiver : BroadcastReceiver()`: calcula el rol como `LaTerrazaApp.onCreate` (`rolInicial(guardado, existe la base)`) y llama a `ServicioCore.arrancarAlEncender(context)`; cualquier fallo, al log.
  - `ServicioCore.arrancarAlEncender(context)` además de `arrancar(context)`; extra `EXTRA_AL_ENCENDER`. Con él, texto «Toca para abrir la caja»; sin él (o con intent nulo), «Atendiendo comanderas». Siempre con `contentIntent` a `MainActivity` (`FLAG_IMMUTABLE`).
  - `fun hayQuePedirNotificaciones(sdk: Int, concedido: Boolean, yaPedido: Boolean): Boolean` (true solo con `sdk >= 33`, sin conceder y sin haberlo pedido).
  - `@Composable fun PedirPermisoNotificaciones()`: pide una vez y apunta `notificaciones_pedidas` en las preferencias `apagado` **antes** de lanzar el diálogo; se llama desde `Core` en `MainActivity`.

En `release`, el receptor va con `android:exported="true"` e `intent-filter` de `android.intent.action.BOOT_COMPLETED` (lo envía el sistema).

- [ ] **Step 1: Pruebas que fallan:**
  - `arrancaAlEncender`: (BOOT_COMPLETED, CORE) → true; (BOOT_COMPLETED, COMANDERA) → false; (BOOT_COMPLETED, null) → false; (otra acción, CORE) → false; acción null → false (Review Focus 5).
  - receptor (Robolectric): con rol CORE arranca `ServicioCore` con el extra; con comandera o sin rol y sin base, no arranca ningún servicio.
  - servicio: con extra, la notificación dice «Toca para abrir la caja» y su `contentIntent` abre `MainActivity`; un segundo arranque sin extra la deja en «Atendiendo comanderas»; canal `IMPORTANCE_LOW`.
  - permiso: las cuatro combinaciones (32, concedido, ya pedido, caso que pide).
  - manifiesto: en `testRelease`, `queryBroadcastReceivers(Intent(ACTION_BOOT_COMPLETED))` incluye `ArranqueReceiver`; en `testDebug`, no incluye ninguno de la app (Review Focus 5). Ambos: el manifiesto declara los dos permisos.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest` → FAIL en las nuevas.
- [ ] **Step 3: Implementar.**
- [ ] **Step 4:** mismo comando → PASS; batería completa y `assembleDebug` en verde.
- [ ] **Step 5: Commit** («Apagado: la caja arranca al encender la tablet»).

---

### Task 6: Documentación

**Files:**
- Modify: `docs/runbook.md`, `docs/funciones.md`, `docs/planificacion.md`

- [ ] **Step 1:** Escribir:
  - runbook «El Core está apagado o colgado»: al encender, la caja atiende sola a los móviles y sale «Toca para abrir la caja» (si la tablet tiene PIN o patrón, tras desbloquearla); aceptar el permiso de notificaciones; tras «forzar detención» hay que abrir la app; si los móviles no conectan, abrirla; la banda y el apunte; quitar la alerta por latido y cualquier otra mención a avisos fuera del bar que ya no existan.
  - funciones: la banda y el apunte «Caja apagada», con sus textos exactos y límites (señal aproximada).
  - planificacion: entrega 3 en curso con plan y spec.
- [ ] **Step 2:** comprobar los enlaces internos de los ficheros tocados (script Python de la biblioteca estándar en `C:\Users\yo\AppData\Local\Temp`, sin commitearlo).
- [ ] **Step 3: Commit** («Documentación: avisos de batería, apagado y arranque»).

---

### Task 7: Pruebas en dispositivo (las hace el controlador, no un subagente)

Cada paso que toque la tablet real, imprima o reinicie se avisa y se pide permiso antes. Mientras se maneja el emulador, el titular no lo toca.

1. **Tablet, app de pruebas:** abrir la caja y, desenchufando el cable (el titular), ver la banda; enchufar y ver que se va. Cerrar la caja y comprobar que desenchufada no sale. No debe salir nada impreso salvo el Z si se cierra la caja (avisar).
2. **Emulador, versión real:** instalarla, elegir «Caja (Core)», PIN (el titular), aceptar notificaciones. Apagar el emulador, esperar más de 5 minutos y encenderlo **en frío** (sin restaurar instantánea). Comprobar: servidor en marcha sin abrir la app, «Toca para abrir la caja», y en el Registro «Caja apagada. Última señal … · encendida …».
3. **Tablet real** (tras la release, con permiso): aceptar notificaciones; apagarla más de 5 minutos y encenderla; sin abrir la app, un móvil conecta; notificación; apunte en el Registro. Si Samsung impide el arranque, anotar el ajuste necesario en el runbook.
