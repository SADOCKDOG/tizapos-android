# Fase 7, entrega 4: pruebas automáticas en GitHub. Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que cada PR a `main` muestre en verde o en rojo si pasan las pruebas, sin secretos ni datos del bar.

**Architecture:** Dos flujos de GitHub Actions: `comprobaciones.yml` (Python, en toda PR) y `pruebas.yml`
(Gradle: pruebas de debug y release y APK de pruebas, en las PR que tocan algo fuera de la documentación).
Los dos, también a mano. Se documenta en `docs/desarrollo.md`.

**Tech Stack:** GitHub Actions (`ubuntu-latest`), `actions/checkout@v4`, `actions/setup-java@v4` (Temurin 21),
`gradle/actions/setup-gradle@v4`, `actions/cache@v4`, `actions/setup-python@v5`, `actions/upload-artifact@v4`.

**Spec:** [2026-12-01-fase7-pruebas-github-design](../specs/2026-12-01-fase7-pruebas-github-design.md)

## Global Constraints

- Disparadores: `pull_request` hacia `main` y `workflow_dispatch`. Nada en `push` a `main`.
- `pruebas.yml` ignora las PR que solo tocan `docs/**` o `**/*.md` (`paths-ignore`); `comprobaciones.yml` corre siempre.
- Orden Gradle, en una sola invocación: `bash ./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`
  (`gradlew` está en git como 100644: no se cambia su modo).
- Ningún secreto, ni `keystore.properties`, ni `local.properties`; nada de `PRIVATE/`.
- `permissions: contents: read` en los dos flujos.
- `concurrency`: grupo por flujo y PR (`${{ github.workflow }}-${{ github.event.pull_request.number || github.ref }}`), `cancel-in-progress: true`.
- Entorno del trabajo Gradle: `TZ: Europe/Madrid` y `JAVA_TOOL_OPTIONS: -Duser.language=es -Duser.country=ES -Dfile.encoding=UTF-8`.
- Caché: la de Gradle con `setup-gradle` (`cache-read-only: false`, para que también guarde desde las PR) y
  `~/.m2/repository/org/robolectric` con `actions/cache`, con clave por el hash de `gradle/libs.versions.toml`.
- Si falla Gradle: adjuntar `app/build/reports/tests/` como `informes-pruebas`, `retention-days: 7`, solo `if: failure()`.
- `timeout-minutes: 45` en el trabajo Gradle y `10` en el de Python.
- Python 3.12. Comprobaciones: `python -I tools/check_enlaces.py` y `python -I tools/inventario/test_generar_generos.py -v`.
  `tools/scan_texto.py` **no** entra (spec, «Decisiones mías»).
- Nombres que se ven en la PR: flujo «Pruebas» con trabajo «Gradle»; flujo «Comprobaciones» con trabajo «Python».
- Ficheros con LF; textos en castellano con tildes. Pie de commit: `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- Nada de `adb`, ni descargar binarios en el PC, ni push sin confirmación del usuario.

## Review Focus

- **PR solo de documentación:** debe salir solo «Comprobaciones»; si «Pruebas» saliera, gastaría ~20 minutos por nada (Task 4, paso 4).
- **Una prueba que falla:** el flujo debe acabar en rojo y dejar `informes-pruebas` (Task 4, paso 3).
- **Push nuevo a una PR con la anterior aún corriendo:** la anterior se cancela (lo da `concurrency`; se mira en Task 4 si ocurre).
- **Máquina en UTC e inglés:** las pruebas deben dar lo mismo que en el PC; el entorno de Madrid lo cubre (Task 2).
- **Caché vacía en la primera ejecución:** debe funcionar igual, solo más lenta (Task 4, paso 2).

Sobre la caché: GitHub solo comparte entre PR la caché guardada desde `main`. Desde una PR, sirve para los
siguientes push de esa misma PR. Lanzar el flujo a mano sobre `main` la siembra para todas (se anota en Task 3).

---

### Task 1: Flujo «Comprobaciones»

**Files:**
- Create: `.github/workflows/comprobaciones.yml`

**Interfaces:**
- Produces: el flujo «Comprobaciones», trabajo «Python».

- [ ] **Step 1: Comprobar que hoy pasan en local**

Run: `python -I tools/check_enlaces.py` → `0 roto(s)`, exit 0.
Run: `python -I tools/inventario/test_generar_generos.py -v` → `OK`, exit 0.

- [ ] **Step 2: Escribir `.github/workflows/comprobaciones.yml`** según Global Constraints: checkout, `setup-python` 3.12 y los dos comandos, cada uno en su paso con nombre en castellano («Enlaces de la documentación», «Pruebas del generador de géneros»).

- [ ] **Step 3: Validar el YAML**

Run: `python -c "import sys,yaml; d=yaml.safe_load(open(sys.argv[1],encoding='utf-8')); print(d['name'], list(d[True].keys()), list(d['jobs']))" .github/workflows/comprobaciones.yml`
Expected: `Comprobaciones ['pull_request', 'workflow_dispatch'] [...]` (PyYAML lee `on` como `True`).

- [ ] **Step 4: Commit** (`Fase 7, entrega 4: flujo de comprobaciones de Python`).

### Task 2: Flujo «Pruebas»

**Files:**
- Create: `.github/workflows/pruebas.yml`

**Interfaces:**
- Produces: el flujo «Pruebas», trabajo «Gradle», adjunto `informes-pruebas` al fallar.

- [ ] **Step 1: Escribir `.github/workflows/pruebas.yml`** según Global Constraints: checkout, `setup-java`
  (temurin, 21), caché de Robolectric, `setup-gradle`, el comando Gradle con el entorno de Madrid y la subida
  del informe al fallar.

- [ ] **Step 2: Validar el YAML** con el mismo comando de Task 1, paso 3.
Expected: `Pruebas ['pull_request', 'workflow_dispatch'] [...]`, y `paths-ignore` con `docs/**` y `**/*.md`.

- [ ] **Step 3: Comprobar que el flujo no lee nada privado**

Run: `git grep -nE "secrets\.|keystore|local\.properties|PRIVATE" -- .github`
Expected: sin resultados.

- [ ] **Step 4: Commit** (`Fase 7, entrega 4: flujo de pruebas con Gradle`).

### Task 3: Documentación

**Files:**
- Modify: `docs/desarrollo.md` (sección «Comprobaciones antes de subir cambios», líneas ~205-215, y una nueva
  «Pruebas en GitHub» justo después)
- Modify: `docs/planificacion.md` (entrega 4: «en curso», con enlaces al plan y a la spec)

- [ ] **Step 1: «Comprobaciones antes de subir cambios»**: añadir `:app:testReleaseUnitTest` y las dos
  comprobaciones de Python; el escáner de texto queda como comprobación manual (da avisos por caracteres que se
  usan a propósito).

- [ ] **Step 2: Nueva «Pruebas en GitHub»**: qué flujo sale en qué PR; que avisa pero **no bloquea** la fusión
  (plan gratuito con repositorio privado); qué hacer si sale en rojo (abrir la ejecución, descargar
  `informes-pruebas`, reproducir en el PC con el mismo comando); que no usa secretos ni datos del bar; los
  minutos del mes; y que lanzarlo a mano sobre `main` siembra la caché.

- [ ] **Step 3: Planificación**: entrega 4 «en curso» con enlaces al plan y a la spec.

- [ ] **Step 4: Verificar enlaces**

Run: `python -I tools/check_enlaces.py` → `0 roto(s)`.

- [ ] **Step 5: Commit** (`Fase 7, entrega 4: documentación de las pruebas en GitHub`).

### Task 4: Comprobación en GitHub (la hace el controlador; cada paso exterior, con confirmación)

- [ ] **Step 1: Push de `feat/pruebas-github` y PR a `main`** (con confirmación del usuario).

- [ ] **Step 2: Verde en la PR**: salen «Pruebas / Gradle» y «Comprobaciones / Python», los dos en verde.
  Anotar duración y número de pruebas por variante (debe rondar 2.917 en debug y 2.874 en release).
  Si algo falla solo en GitHub: depurar en la rama (sin amend ni force push) y repetir.

- [ ] **Step 3: El rojo funciona** (con confirmación): rama de usar y tirar desde `feat/pruebas-github` con una
  aserción rota a propósito en una prueba de dominio y una **PR borrador** de esa rama a `main` (el lanzamiento a
  mano solo existe cuando el flujo ya está en `main`); debe acabar en rojo con el adjunto `informes-pruebas`.
  Después cerrar la PR sin fusionar y borrar la rama en GitHub y en local.

- [ ] **Step 4: Solo documentación**: la PR de planificación posterior (solo `docs/`) debe lanzar únicamente
  «Comprobaciones». Se mira al abrirla.

- [ ] **Step 5: Planificación al final**: entrega 4 hecha, con el tiempo y los minutos de la primera ejecución.
