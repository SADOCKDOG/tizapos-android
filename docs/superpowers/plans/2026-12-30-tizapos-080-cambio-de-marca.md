# 0.8.0, TizaPOS: cambio de marca — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans or superpowers:subagent-driven-development to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que la app, sus manuales y el repositorio se llamen TizaPOS, y que «Bar La Terraza» quede como lo que es: un cliente.

**Architecture:** Solo cambia lo que ve una persona. El `applicationId`, el paquete, la base, las claves, el certificado y el
protocolo de los móviles se quedan: TizaPOS se instala **encima** de la 0.7.0, sin copiar datos ni emparejar otra vez. Los
textos de marca salen de un único fichero, `Marca.kt`, y del recurso `app_name`; una prueba impide que vuelva el nombre antiguo.

**Tech Stack:** Kotlin, Jetpack Compose (M3), recursos Android (icono adaptativo vectorial, minSdk 26), Ktor, JUnit +
Robolectric (sdk 34), Python + Edge para los PDF, `gh` para el repositorio.

**Spec:** este documento; recoge lo acordado con el usuario el 2026-12-29 y el 2026-12-30.

## Global Constraints

- Nombre visible: **`TizaPOS`**, escrito así. App de pruebas: **`TizaPOS pruebas`**.
- Subtítulo de GitHub: **«TPV y gestión de sala offline-first para hostelería»**. Para el bar: **«TPV y gestión de sala que
  funciona sin internet»**.
- Repositorio: **`tizapos-android`**, privado como ahora.
- Base en la **versión 18**, sin migración. `PROTOCOLO_LAN` no sube. Versión **0.8.0**, `versionCode` **16**.
- El ticket, el Z y los justificantes llevan **el nombre del bar**, nunca «TizaPOS».
- Español con tildes; ficheros con LF; sin datos reales del bar en git. Nunca dos Gradle a la vez.
- Subir, fusionar, instalar y renombrar el repositorio: **solo con confirmación del usuario**.

## Lo que no se toca, y por qué

| Nombre interno | Si se cambiara |
|---|---|
| `applicationId`, `namespace` y paquete `es.laterraza.tpv` | Android la vería como otra app: sin datos y sin móviles |
| `terraza.db`, alias y preferencias `terraza_*`, `terraza-cifrada-v1` | No se abriría la base, o se perderían el PIN y los emparejamientos |
| `LTCOPIA;` y la extensión `.ltcopia` | No se abrirían las copias ya hechas |
| `_laterraza._tcp.`, el prefijo `terraza:1` del QR y las rutas `/lan/v1/…` | Los móviles con una versión anterior no encontrarían la caja |
| `CN=La Terraza Core` del certificado | Nada útil: no se ve. Se deja |
| Acción `es.laterraza.tpv.BORRAR_PIN` | Fallaría el procedimiento de olvido del PIN |
| `LaTerrazaApp`, `TemaTerraza` y etiquetas del log | Solo ruido en el código |
| Alias y certificado de la firma | Android rechazaría la actualización |
| `docs/superpowers/`, `docs/diseno/`, `docs/auditoria.md` y los ADR | Son historia: se escribieron con ese nombre |

## Decisiones de este plan

1. **Icono A, «Pizarra»**, salvo que el usuario elija otro o traiga un logo. Es vectorial y se cambia en un solo fichero.
2. **El concepto del cobro con datáfono es el nombre comercial del bar**, no «TizaPOS»: lo lee el cliente que paga. Sin datos
   del bar, «TizaPOS». Hoy ponía «La Terraza» fijo, y en otro bar habría sido falso. Solo afecta al cobro integrado.
3. **Las copias nuevas** se proponen como `tizapos-copia-….ltcopia`. Las antiguas se importan igual: se reconocen por dentro.
4. **La carpeta `C:\Users\yo\repo\LA_TERRAZA` no se renombra** en esta versión: de ella cuelgan los worktrees, `PRIVATE/` y la
   memoria del asistente.
5. **El productor del programa pasa a ser quien lo desarrolla**, no el bar: se corrige en la consulta al asesor y en `legal.md`.
   Es una pregunta para el asesor, no una afirmación legal nuestra.

## Review Focus

1. Actualizar de la 0.7.0 a la 0.8.0 con datos: mismos tickets, PIN y móviles. → T4.
2. Un móvil con la 0.7.0 ante una caja 0.8.0: conecta, ofrece actualizar y se actualiza. → T4.
3. Importar en la 0.8.0 una copia llamada `laterraza-copia-….ltcopia`. → prueba en T1 y ensayo en T4.
4. Cobro con datáfono sin datos del bar, o con el nombre comercial en blanco: concepto «TizaPOS», sin fallar. → T1.
5. Icono recortado en círculo, y el de la notificación, que Android pinta de un solo color. → T2.

---

### Task 1: El nombre dentro de la app

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/domain/Marca.kt`, `app/src/main/res/values/strings.xml`,
  `app/src/debug/res/values/strings.xml`
- Modify: `app/src/main/AndroidManifest.xml` (label y su comentario sobre `res/`), `ServicioCore.kt`,
  `application/copias/Importar.kt`, `domain/copias/Copias.kt`, `data/lan/ServidorReparto.kt`,
  `ui/core/gestion/DispositivosGestionViewModel.kt`, `application/tarjeta/CobrosTarjeta.kt`, `ui/rol/ElegirRolPantalla.kt`,
  `settings.gradle.kts`, `app/build.gradle.kts` (versión)
- Test: `app/src/test/java/es/laterraza/tpv/MarcaTest.kt` y las que hoy esperan el nombre antiguo (`CopiasTest`,
  `ServidorRepartoTest`, `ImportarCasosTest`, `ImportarPantallaTest`, `CopiasPantallaTest`,
  `DispositivosGestionViewModelTest`, `ServicioCoreTest`, `CobrosTarjetaConRoomTest`)

**Interfaces:**
- Produces, en `Marca.kt`: `const val MARCA = "TizaPOS"`, `const val LEMA = "TPV y gestión de sala que funciona sin internet"`,
  `const val FICHERO_APK = "tizapos.apk"`.
- `CobrosTarjeta` recibe además `emisores: EmisorRepository`.

- [ ] **Step 1: Pruebas en rojo**

`MarcaTest`:

```kotlin
@Test fun `ningún texto del código lleva el nombre del primer cliente`() {
    val textos = Regex("\"[^\"\\n]*La Terraza[^\"\\n]*\"")
    val hallados = File("src/main/java").walkTopDown().filter { it.extension == "kt" }
        .flatMap { f -> textos.findAll(f.readText()).map { "${f.name}: ${it.value}" } }.toList()
    // El CN del certificado no se ve, y cambiarlo no aporta nada.
    assertEquals(listOf("CertificadoLan.kt: \"CN=La Terraza Core\""), hallados)
}
@Test fun `el nombre visible es TizaPOS y en la app de pruebas lo dice`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val esperado = if (BuildConfig.DEBUG) "TizaPOS pruebas" else "TizaPOS"
    assertEquals(esperado, app.packageManager.getApplicationLabel(app.applicationInfo).toString())
}
```

En las existentes:
- `CopiasTest`: `tizapos-copia-2026-11-25-1330.ltcopia` y `tizapos-copia-2026-11-01-0030.ltcopia`.
- `ServidorRepartoTest`: `/tizapos.apk`, `attachment; filename=tizapos.apk`; `/laterraza.apk` da 404.
- `Importar*Test`: «Este fichero no es una copia de TizaPOS.». Los que importan `laterraza-copia.ltcopia` **se quedan con ese
  nombre**: prueban que las copias antiguas valen.
- `ServicioCoreTest`: el título (`Notification.EXTRA_TITLE`) es «TizaPOS».
- `CobrosTarjetaConRoomTest`: con el emisor «Bar Ejemplo» el `ChargeRequest` lleva «Bar Ejemplo»; sin emisor, y con nombre
  comercial nulo o en blanco, «TizaPOS».

- [ ] **Step 2: Verlas fallar** — `./gradlew :app:testDebugUnitTest --tests '*MarcaTest' --tests '*CopiasTest' --tests '*ServidorRepartoTest' --tests '*Importar*' --tests '*ServicioCoreTest' --tests '*CobrosTarjeta*'`. Fallan por el nombre, no por compilación ajena.
- [ ] **Step 3: Implementar.** `app_name` en los dos `strings.xml` y `android:label="@string/app_name"`; el resto usa
  `Marca.kt`. Concepto: `emisores.vigente()?.nombreComercial?.trim()?.takeIf { it.isNotEmpty() } ?: MARCA`, leído **antes** de
  lanzar el cobro; si leerlo falla, `MARCA`: nunca impide cobrar. `ElegirRolPantalla` lleva encima de la pregunta `MARCA`
  (`headlineLarge`) y `LEMA` (`bodyLarge`). `rootProject.name = "TizaPOS"`. `versionCode = 16`, `versionName = "0.8.0"`.
- [ ] **Step 4: Verlas pasar**, con el mismo comando.
- [ ] **Step 5: Commit** — `TizaPOS: el nombre de la app, las copias y el reparto`

### Task 2: El icono

**Files:**
- Create: `app/src/main/res/values/colors.xml`, `res/drawable/ic_marca.xml`, `res/drawable/ic_notificacion.xml`,
  `res/mipmap-anydpi-v26/ic_launcher.xml`, `app/src/debug/res/values/colors.xml`
- Modify: `AndroidManifest.xml` (`android:icon`, `android:roundIcon`), `ServicioCore.kt` (`setSmallIcon`)
- Test: `MarcaTest.kt`, `ServicioCoreTest.kt`

**Interfaces:** Produces `R.mipmap.ic_launcher`, `R.drawable.ic_notificacion`, `@color/marca_fondo`.

- [ ] **Step 1: Pruebas en rojo**: `app.applicationInfo.icon == R.mipmap.ic_launcher`; el drawable es `AdaptiveIconDrawable`; el
  aviso de `ServicioCore` usa `R.drawable.ic_notificacion` (`aviso(s).smallIcon.resId`).
- [ ] **Step 2: Verlas fallar.**
- [ ] **Step 3: Dibujar.** Lienzo de 108 × 108; todo queda dentro del círculo central de 66. Fondo `marca_fondo` `#24453B`
  (en debug `#7A3E9D`, para no confundir la de pruebas con la real). Trazos redondeados:

| Trazo | `pathData` | Color | Grosor |
|---|---|---|---|
| Barra de la T | `M33,38 Q54,35 75,37` | `#F6F3E8` | 9 |
| Palo de la T | `M54,38 Q53,56 54,74` | `#F6F3E8` | 9 |
| Subrayado | `M36,82 Q54,79 73,81` | `#F2B441` | 4 |

  `ic_launcher` lleva `background`, `foreground` y `monochrome` (`ic_marca`). `ic_notificacion`: 24 × 24 dp, solo la T, en blanco
  sobre transparente.
- [ ] **Step 4: Verlas pasar** y mirar el icono en el emulador: lanzador, ajustes y barra de notificaciones.
- [ ] **Step 5: Commit** — `TizaPOS: icono propio, también en la notificación`

### Task 3: Manuales, documentos y PDF

**Files:**
- Create: `docs/instalaciones/bar-la-terraza.md` (los datos del bar que hoy están en el README: local, zonas, equipos,
  obligación fiscal; sin nombre del titular ni NIF)
- Modify: `README.md`, `docs/{versiones,runbook,planificacion,funciones,desarrollo,manual-tecnico,api,legal}.md`,
  `docs/fiscal/consulta-asesor.md`, `docs/manuales/{camareros,encargado,instalacion}.md`, `docs/manuales/img/`,
  `docs/manuales/pdf/`, `tools/manuales/{generar_pdf.py,estilo.css}`, `tools/{sumup_sandbox,scan_texto}.py`

- [ ] **Step 1: README como producto**: título `# TizaPOS`, el subtítulo, qué hace, estado y enlaces. Corregir de paso que la
  tablet tiene la 0.6.0: tiene la 0.7.0 desde el 2026-12-30.
- [ ] **Step 2: Manuales**: «La Terraza TPV» → «TizaPOS»; portada «TizaPOS · versión 0.8.0»; pie «TizaPOS»; `tizapos-….apk`;
  `tizapos-copia-….ltcopia`, y una línea: las que empiezan por `laterraza-copia-` siguen valiendo. Cabeceras `versión: 0.8.0`.
- [ ] **Step 3: Capturas** que cambian, con «Bar Ejemplo»: `instalar-rol`, `instalar-rol-confirmar`, `movil-rol`,
  `instalar-repartir` y `enc-copias`. Mirar las demás una a una y rehacer cualquiera que enseñe el nombre antiguo.
- [ ] **Step 4: Documentos técnicos**: direcciones a `github.com/SADOCKDOG/tizapos-android`; una tabla «Nombres internos que no
  cambian» en el manual técnico, con la de este plan; `versiones.md` con la 0.8.0, para el bar: cambian el nombre y el icono,
  y **no hay que hacer nada**; fila del runbook; planificación con la 0.8.0 y la 0.9.0.
- [ ] **Step 5: Consulta al asesor**, punto 3: «El programa, TizaPOS, lo desarrolla un tercero que lo ofrece a varios
  bares. ¿Es ese desarrollador el productor que firma la declaración responsable? ¿Con qué contenido, dónde debe constar y
  qué le corresponde al bar?». `legal.md`: el bar ya no es el productor; pendiente del asesor.
- [ ] **Step 6: Comprobar** — `python tools/manuales/generar_pdf.py`, `python -I tools/check_enlaces.py` (0 rotos) y
  `git grep -n "La Terraza TPV\|laterraza\.apk\|SADOCKDOG/LA_TERRAZA" -- README.md docs tools ':!docs/superpowers' ':!docs/auditoria.md' ':!docs/diseno' ':!docs/adr'`
  sin más resultados que los nombres internos y la firma. Ver las páginas cambiadas de los tres PDF.
- [ ] **Step 7: Commit** — `TizaPOS: manuales, documentos y PDF`

### Task 4: Suites, instalable y ensayo

- [ ] **Step 1:** Suites completas de debug y release, 0 fallos contados en los XML, e instalable firmado como
  `PRIVATE/versiones/tizapos-0.8.0-<commit>.apk`, con la misma firma que la 0.7.0.
- [ ] **Step 2:** Revisión final de toda la rama por un agente nuevo.
- [ ] **Step 3: Ensayo en el emulador**, partiendo de la **0.7.0 release con datos**: instalar encima, abrir dos veces, 0 cierres;
  mismo último ticket, mismo PIN, y «La cadena está bien»; icono y nombre nuevos; notificación «TizaPOS».
- [ ] **Step 4: Móvil**: con una comandera 0.7.0 ya emparejada, la caja 0.8.0 la atiende, le ofrece actualizar y, ya con la
  0.8.0, entra sin emparejar de nuevo.
- [ ] **Step 5: Copia**: exportar en la 0.7.0 e importar ese fichero, con su nombre antiguo, en una 0.8.0 sin ventas.
- [ ] **Step 6:** Contar al usuario lo visto y lo que no, y **pedir confirmación**.

### Task 5: Publicar y renombrar el repositorio (con confirmación)

- [ ] **Step 1:** Subir `tizapos`, abrir la PR, fusionar en verde y comprobar que `main` es idéntico a lo compilado.
- [ ] **Step 2:** Justo después: `gh repo rename tizapos-android -R SADOCKDOG/LA_TERRAZA --yes` y
  `gh repo edit SADOCKDOG/tizapos-android --description "TPV y gestión de sala offline-first para hostelería"`.
- [ ] **Step 3:** `git remote set-url origin https://github.com/SADOCKDOG/tizapos-android.git` (vale para todos los worktrees).
  Comprobar: `git fetch`, sigue **privado**, las PR #54 y #67 siguen abiertas y la dirección antigua redirige.
  **No crear nunca otro repositorio llamado `LA_TERRAZA`**: rompería la redirección.
- [ ] **Step 4:** Instalar en la tablet encima de la 0.7.0, abrir dos veces y, con el encargado dentro, ver sala, último ticket,
  impresora en verde e icono. La app se queda en su sitio de la pantalla de inicio o, si Samsung lo mueve, se vuelve a poner.
- [ ] **Step 5:** Runbook con el commit y la fecha de instalación, en la siguiente PR.

## Fuera de esta versión

- La ventana de inicio y el bar de ejemplo: **0.9.0**, con su plan.
- Renombrar la carpeta del ordenador, el paquete del código y publicar en Google Play. Si algún día se publica, el
  `applicationId` ya no se podrá cambiar.
- Registrar la marca y comprobarla en la OEPM: lo hace el usuario.
