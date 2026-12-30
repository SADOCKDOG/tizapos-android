# 0.9.0: ventana de inicio y bar de ejemplo — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans or superpowers:subagent-driven-development to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que una caja sin estrenar pregunte cómo empezar (de cero, con una copia o con un bar de ejemplo), y que el ejemplo no
se pueda confundir con un bar de verdad y se pueda borrar para empezar en serio.

**Architecture:** La base se crea como ahora, vacía. Mientras la caja esté **sin estrenar** (una condición calculada, no un
ajuste nuevo), la tablet enseña `InicioPantalla` en vez de «¿Quién eres?». El ejemplo es una base normal **marcada desde que
nace** con un ajuste (`demo`), del que salen la banda en pantalla, el aviso en los papeles y el permiso para borrarla.
**Sin cambio de esquema**: el ajuste es una fila de la tabla de ajustes.

**Tech Stack:** Kotlin, Compose (M3), Room + SQLCipher, Hilt, kotlinx.serialization, JUnit + Robolectric (sdk 34).

**Spec:** este documento. Recoge lo pedido el 2026-12-29: «solicitar si quiere restaurar un backup, crear uno nuevo o importar
Base de Datos de Ejemplo (Bar la terraza)», y «el bar me autoriza a usar su carta, sin poner el nombre del propietario y el
NIF real».

## Global Constraints

- Base en la **versión 18**, sin migración. `PROTOCOLO_LAN` no sube. Versión **0.9.0**, `versionCode` **17**.
- **Una caja en uso nunca ve la ventana de inicio**, y **solo se puede borrar una base que nació como ejemplo**. Nada convierte
  una base real en ejemplo ni al revés.
- El ejemplo lleva el nombre «Bar La Terraza» y su carta con precios. **Inventados:** titular, NIF, dirección, teléfono,
  empleados, clientes, existencias y costes. No lleva alérgenos: inventarlos sería peligroso.
- Todo papel del ejemplo lleva **`*** DEMOSTRACIÓN: SIN VALIDEZ ***`** arriba y abajo.
- Textos: «Empezar de cero», «Restaurar una copia», «Probar con un bar de ejemplo», «Borrar la demostración».
- Español con tildes; ficheros con LF; nunca dos Gradle a la vez; subir, fusionar e instalar, con confirmación.

## Decisiones de este plan

1. **Sin estrenar** = no hay PIN del encargado **y** la carta no tiene productos **y** no hay zonas con mesas **y**
   `cajaVacia()` **y** el Registro no tiene más que apagados **y** no hay una copia lista para entrar. (Lo último lo añadió la
   revisión: unos datos del bar, un empleado o un género sin carta también son de un bar de verdad.) Así no hay nada que guardar: si se cierra la app a medias, vuelve a preguntar. Una caja preparada con
   `carta-sala.json` tampoco pregunta, como hasta ahora.
2. **«Empezar de cero»** lleva a crear el PIN y, justo después, a **Gestión › Datos del bar**, que es lo primero que hace falta.
3. **Restaurar no pide PIN** solo en una caja sin estrenar: no hay nada que proteger y la copia ya pide su contraseña. El PIN
   no viaja en la copia, así que después se crea uno nuevo, y hay que vincular otra vez los móviles.
4. **El ejemplo no trae ventas hechas.** Trae carta, mesas, inventario con costes, referencias y dos clientes; la primera venta
   la hace quien prueba. Inventar un historial obligaría a fabricar tickets y registros fiscales.
5. **El PIN del ejemplo es 1234 y se ve en la banda.** Es una demostración: no hay nada que proteger.
6. **En el ejemplo no se exportan copias**: una copia de mentira guardada junto a las buenas es una trampa.
7. **La cocina está abierta a todas horas** en el ejemplo. Con el horario normal, a media tarde no se podría pedir comida.
8. **Los móviles no enseñan la banda**: haría falta cambiar el protocolo. Lo que imprimen sí lleva el aviso.
9. **No se añade «borrar todo» para una caja real.** Borrar ventas es justo lo que la normativa fiscal persigue. Se añade a la
   consulta al asesor si el modo de demostración, separado y marcado, le parece correcto.

10. **En el ejemplo tampoco se importan copias**: una copia de verdad se quedaría con el PIN 1234.
11. **La base del ejemplo se borra al arrancar, no en marcha**: el servidor, la cola y el vigía la siguen usando. El encargado
    deja una orden y la app se reinicia; mientras la orden exista no se abre ninguna base. La «Última copia» y la señal del
    vigía no se tocan: el ejemplo no hace copias, y un apagado no estrena la caja.
12. **El ticket en pantalla no repite el aviso**: la banda está siempre a la vista.

## Review Focus

1. Actualizar la 0.8.0 en uso: entra en «¿Quién eres?», nunca en la ventana de inicio. → T3.
2. Olvido del PIN (`BORRAR_PIN`) en una caja con carta y ventas: pide crear PIN, no enseña la ventana. → T3.
3. Corte o cierre mientras se carga el ejemplo: o entero, o nada y vuelve a preguntar. → T2.
4. Corte mientras se borra: al abrir hay ejemplo o caja sin estrenar, nunca una base a medias. → T5.
5. Contraseña mala o fichero que no es una copia, desde la ventana de inicio: lo dice y deja elegir otra cosa. → T3.

---

### Task 1: La marca de ejemplo y el aviso en los papeles

**Files:** Modify `application/Puertos.kt`, `application/impresion/ColaImpresion.kt`, `ui/core/ticket/TicketPantalla.kt` y su ViewModel;
Create `domain/impresion/AvisoDemo.kt`; Test `domain/impresion/AvisoDemoTest.kt`, `ColaImpresionTest.kt`, `TicketPantallaTest.kt`.

**Interfaces — Produces:** `Ajuste.DEMO = "demo_mode"` (valor `"1"`), `suspend fun AjustesRepository.esDemo(): Boolean`,
`fun conAvisoDemo(d: Documento, columnas: Int): Documento`, `const val AVISO_DEMO = "*** DEMOSTRACIÓN: SIN VALIDEZ ***"`.

- [ ] **Step 1: Pruebas en rojo.** El aviso es el primer texto y el último antes del corte, partido si no cabe (33 y 40
  columnas); con el ajuste puesto lo llevan ticket, copia, precuenta, comanda, X, Z, justificante, detalle de fiado y
  fichajes; sin él, cada documento sale **idéntico** a hoy; un trabajo de solo cajón no imprime nada.
- [ ] **Step 2: Verlas fallar.** **Step 3: Implementar** en un solo punto de la cola, donde el documento pasa al codificador,
  no en cada maqueta. **Step 4: Verlas pasar.** **Step 5: Commit** — `Ejemplo: los papeles dicen que son una demostración`

### Task 2: El bar de ejemplo

**Files:** Create `app/src/main/assets/demo/carta.json` (formato de `leerFicheroCarta`), `app/src/main/assets/demo/bar.json`,
`data/seed/SemillaDemo.kt`, `application/inicio/CargarDemo.kt`; Test `data/seed/SemillaDemoTest.kt`.

**Interfaces — Produces:** `class CargarDemo { suspend operator fun invoke() }`, `const val PIN_DEMO = "1234"`.

**Contenido:** la carta del 30/12/2026 (53 productos de comida, ocho pizzas a 8,50 € y las 18 bebidas), sala con Terraza (T1–T4),
Interior (I1–I6) y Barra; emisor «Bar La Terraza», «Titular de Ejemplo», NIF `00000000T`, «Calle de Ejemplo, 1», «600 000 000»;
camareros Ana y Luis; clientes «Peña de ejemplo» y «Cliente de ejemplo», sin deuda; unos 35 productos de inventario con existencias,
coste y dos bajo mínimo; referencias en todas las bebidas, pizzas y montaos; alioli como elaboración propia.

- [ ] **Step 1: Pruebas en rojo**, con la base de verdad: los dos ficheros se leen sin errores; los totales de arriba; cada
  bebida, pizza y montao tiene referencia y margen calculable; hay cocina a cualquier hora; el emisor es el inventado; queda
  `esDemo()` y el PIN 1234; el libro de existencias cuadra con las existencias. **Atomicidad:** si falla el inventario, no queda
  ni un producto ni el ajuste, y la caja sigue sin estrenar. **En una caja que no está sin estrenar lanza y no toca nada.**
- [ ] **Step 2: Prueba de privacidad:** los ficheros no contienen el teléfono, la calle ni el pueblo de la carta real.
- [ ] **Step 3: Verlas fallar.** **Step 4: Implementar** en una sola transacción, con el ajuste `demo` como **primera** escritura;
  el PIN, al final. **Step 5: Verlas pasar.** **Step 6: Commit** — `Ejemplo: Bar La Terraza con datos inventados`

### Task 3: La ventana de inicio

**Files:** Create `application/inicio/Estreno.kt`, `ui/core/inicio/InicioPantalla.kt`, `ui/core/inicio/InicioViewModel.kt`; Modify
`application/copias/Importar.kt`, `ui/core/gestion/CopiasPantalla.kt` (el diálogo de importar, compartido), `ui/core/MainActivity.kt`, `di/`;
Test `EstrenoTest.kt`, `InicioPantallaTest.kt`, `ImportarCasosTest.kt`.

**Interfaces — Produces:** `class SinEstrenar { suspend operator fun invoke(): Boolean }`. `LeerCopia`, `ImportarCopia` y `PuedeImportar` admiten al
encargado **o** una caja sin estrenar, comprobado en cada llamada; en ese caso el Registro los firma el encargado del Core.

- [ ] **Step 1: Pruebas en rojo.** `SinEstrenar` es falso si se cumple cualquiera de: hay PIN, un producto, una zona con mesas,
  una venta (una prueba por cada una); PIN borrado en una caja con carta → falso. Importar sin sesión: vale sin estrenar y se
  rechaza en cualquier otra caja. Pantalla: tres botones con su explicación; «Empezar de cero» lleva a crear el PIN y, al
  crearlo, a Datos del bar; copia mala o contraseña mala → su texto y se puede volver a elegir; al volver de una importación
  fallida lo dice.
- [ ] **Step 2: Verlas fallar.** **Step 3: Implementar**: `InicioPantalla` va delante de `TabletIdentificada`. **Step 4: Verlas
  pasar.** **Step 5: Commit** — `Ventana de inicio: de cero, con una copia o con un ejemplo`

### Task 4: Que se note que es una demostración

**Files:** Create `ui/core/inicio/BandaDemo.kt`; Modify `ui/core/MainActivity.kt`, `ui/core/gestion/CopiasPantalla.kt`, `application/copias/Copias.kt`,
`ui/core/caja/` (recordatorio de copia al cerrar); Test `BandaDemoTest.kt`, `CopiasCasosTest.kt`.

- [ ] **Step 1: Pruebas en rojo.** Con el ajuste, banda ámbar fija en todas las pantallas de la tablet, también en «¿Quién eres?»:
  **«DEMOSTRACIÓN · nada de esto es real · PIN del encargado: 1234»**, con el botón «Borrar la demostración» solo si está el
  encargado; sin él, nada. Exportar una copia lanza «En la demostración no se hacen copias», en el caso de uso y no solo en el
  botón. Cerrar la caja no recuerda hacer copia.
- [ ] **Step 2: Verlas fallar.** **Step 3: Implementar.** **Step 4: Verlas pasar** y mirar que la banda no tapa nada en la tablet.
  **Step 5: Commit** — `Ejemplo: banda fija y sin copias`

### Task 5: Borrar la demostración

**Files:** Create `application/inicio/BorrarDemo.kt`, `data/inicio/BorradoDemo.kt`; Test `BorrarDemoTest.kt`, `BorradoDemoTest.kt` (con SQLCipher si la prueba
lo admite; si no, con ficheros).

**Interfaces — Produces:** `class BorrarDemo { suspend operator fun invoke() }`.

- [ ] **Step 1: Pruebas en rojo.** Sin sesión de encargado → rechazado. **Con `demo` ausente, `"0"` o cualquier otro valor →
  lanza y no toca ni un fichero.** Con `demo = "1"`: se cierra la base, se borran `-wal`, `-shm`, `-journal` y **la última**
  `terraza.db`, se olvidan el PIN, la «Última copia» y la señal del vigía, y se reinicia. Cortado tras cada paso: al abrir hay
  ejemplo o caja sin estrenar. Se conservan el rol, la clave de la base y el certificado.
- [ ] **Step 2: Verlas fallar.** **Step 3: Implementar.** La comprobación de `demo` se hace **dentro**, con la base abierta, justo
  antes de borrar. Aviso: «Se borrará todo lo de esta demostración. No se puede deshacer.» **Step 4: Verlas pasar.**
- [ ] **Step 5: Revisión propia por un agente nuevo**, solo de esta tarea: es la única parte de la app que borra una base.
- [ ] **Step 6: Commit** — `Ejemplo: borrarlo para empezar de verdad`

### Task 6: Manuales, versión y ensayo

- [ ] **Step 1:** Manual de instalación, capítulo 6: «Cómo quieres empezar», con captura de cada camino; manual del encargado,
  «Restaurar una copia», con el camino nuevo; `versiones.md`, runbook, manual técnico y planificación; pregunta sobre el modo de
  demostración en la consulta al asesor. PDF y enlaces.
- [ ] **Step 2:** Suites de debug y release, 0 fallos; instalable firmado; revisión final de toda la rama.
- [ ] **Step 3: Ensayo en el emulador:** (a) 0.8.0 en uso → 0.9.0: «¿Quién eres?» y su venta; (b) limpia → ejemplo: vender,
  papel con el aviso en la impresora falsa, márgenes, cierre Z; (c) borrar → ventana de inicio; (d) limpia → restaurar una copia de
  la 0.8.0 sin PIN; (e) limpia → de cero hasta Datos del bar.
- [ ] **Step 4:** Contar al usuario lo visto y **pedir confirmación** para subir e instalar.

## Fuera de esta versión

- Varios bares de ejemplo, o cargar el ejemplo desde un fichero.
- La banda en los móviles.
- Dejar limpia la tablet de Bar La Terraza: depende de lo que diga el asesor, y se haría a mano, no con esta función.
