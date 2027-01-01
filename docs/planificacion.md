# Planificación

## Principio

Cada fase deja el sistema **en un estado usable**. Nada de esperar al final para
tener algo que probar en el bar.

## Estado actual (2027-01-01)

La tablet real tiene la **0.11.0** (esquema 19) desde el 2027-01-01. Todavía no se cobra con ella en el bar. Qué trae cada
versión: [Versiones](versiones.md). La parte del servidor de la carta en la web está instalada y activada desde el mismo día.

| Fase | Estado | Qué hay en la caja real | Qué queda |
|---|---|---|---|
| 0. Cimientos | ✅ Hecha | Todo | — |
| 1. Carta, mesas y cuentas | ✅ Hecha | Todo | [Detalles menores](#estado-de-la-fase-1) |
| 2. Impresión | ✅ Hecha | Todo; impresora de la barra con cajón | Impresora de cocina: comprarla e instalarla |
| 3. Comanderas | ✅ Hecha | Todo | — |
| 4. Caja y empleados | ✅ Hecha | Todo | — |
| 5. Inventario | ✅ Hecha | Todo, con 98 géneros clasificados y a 0 € | Uso: recuento, costes y referencias |
| Revisión de carta e inventario | 🟡 En curso | Fases 1a, 1b, 2 y 3 (clasificación, carta íntegra, coste real y elaboraciones) | Hacer la fase 4 ([detalle](#estado-de-la-fase-5)) |
| 6. Pago con tarjeta | 🟡 En curso | Tarjeta (manual) con nº de operación | Entrega 3, Comercia: programada en la 0.10.0 y probada con un datáfono simulado. **Faltan la clave y un terminal real** |
| 7. Copias y avisos locales | ✅ Hecha | Todo | Comprobaciones sueltas, abajo |
| 8. Fiscal (VERI\*FACTU) | 🟡 En curso | Solo la cadena de ensayo, sin QR ni envíos | Entrega 2 programada en la [PR #54](https://github.com/SADOCKDOG/tizapos-android/pull/54), en borrador: **faltan el certificado y el asesor** |
| Opcional: QR y cámara | ⚪ Sin empezar | — | Sin fecha |
| TizaPOS, cambio de marca (0.8.0) | ✅ Hecha | Todo; el repositorio es `tizapos-android` | — |
| Ventana de inicio y bar de ejemplo (0.9.0) | ✅ Hecha | Instalada; una caja en uso no la enseña | Probar un móvil vinculado a un bar de ejemplo |
| Fuera de carta y carta en la web (0.11.0) | 🟡 En curso | La 0.11.0 en la tablet y el receptor en el servidor | [Medir el envío sin cargador](#carta-en-la-web-0110) |
| Compras y proveedores | ⚪ Idea | — | Proveedores, pedidos según stock y albaranes. Después de las fases actuales |

### Tareas pendientes

| Tarea | Quién | Bloqueada por | Fecha límite |
|---|---|---|---|
| Recuento del almacén y, después, los costes: los 98 géneros están a 0 € | Titular | — | Sin fecha |
| Poner la referencia a inventario a los 71 productos de la carta que no la tienen | Titular | Mejor después del recuento | Sin fecha |
| Crear las elaboraciones propias, apuntar su primer lote y cambiar las referencias que llevaban sus productos sueltos | Titular | Los costes puestos | Sin fecha |
| Revisar la carta que sale en la web: precios, alérgenos y qué dulces hay de verdad (los cinco cargados son de ejemplo) | Titular | — | Antes de abrir con la carta en la web |
| Volver a marcar el viernes en «Fin de semana» y el sábado en «Copas», quitados por el festivo del 1 de enero | El usuario, o Claude con él | — | **Antes del viernes 8 de enero de 2027** |
| Preguntar si el bar abre el miércoles 6 de enero (Reyes) y, si cierra, cambiar el calendario | Usuario → titular | — | 5 de enero de 2027 |
| Detalle del consumo y cuadre entre ventas y existencias (fase 4 de la revisión) | Claude | — | Sin fecha |
| Sacar un certificado nuevo de la FNMT (el actual sigue revocado) | Titular | — | Antes de probar el envío a la AEAT |
| Poner al día la [PR #54](https://github.com/SADOCKDOG/tizapos-android/pull/54) con `main`: sus versiones de base pasan a ser la 20 y la 21 (la 19 es de la 0.11.0) | Claude | — | Al retomarla |
| Enviar tres facturas de prueba al entorno de pruebas de la AEAT | Claude, con autorización del titular | El certificado | Antes de fusionar la [PR #54](https://github.com/SADOCKDOG/tizapos-android/pull/54) |
| **Preguntar al asesor qué hacer con los tickets de prueba** de la tablet ([pregunta 11](fiscal/consulta-asesor.md)) | Titular → asesor | El asesor | **Antes del primer cobro de verdad en el bar** |
| Resolver la [consulta al asesor](fiscal/consulta-asesor.md) | Titular → asesor | El asesor | Con margen antes del 1 de julio de 2027 |
| Declaración responsable e identidad del productor del programa | Titular, con el asesor | El asesor | Antes del 1 de julio de 2027 |
| Fusionar la [PR #54](https://github.com/SADOCKDOG/tizapos-android/pull/54) y preparar la versión de producción con VERI\*FACTU | Titular decide, Claude prepara | Las cinco anteriores | **1 de julio de 2027** |
| Conseguir de CaixaBank un terminal compatible con InStore Payment API y su clave | Titular y usuario | El comercial | Antes de conectar el datáfono |
| Conectar el datáfono de Comercia y hacer el primer cobro real, pequeño | Claude, con el usuario | El terminal y la clave | En la visita al bar |
| Comprar e instalar la impresora de cocina (TM-U220IIB) | Titular | — | Sin fecha |
| SAI para router y tablet | Titular | — | Sin fecha |
| Guardar una copia de seguridad fuera de la tablet (Drive o pendrive) con regularidad | Titular | — | Cada semana |
| Probar una comandera contra la caja después de un arranque automático | Titular, con Claude | — | Sin fecha |
| Revisar textos y campos que se descuadran en pantallas de móvil | Claude | Acordar el alcance con el titular | Sin fecha |

## Fases

El 2026-10-10 el proyecto pasó de TPV de mostrador a **hostelería con mesas y
comanderas** ([ADR 0002](adr/0002-core-y-comanderas.md)) y a **dos proveedores de
cobro con tarjeta** ([ADR 0003](adr/0003-cobro-con-tarjeta.md)). Las fases se
reordenaron en consecuencia.

| Fase | Contenido | Depende de | Entregable verificable | Estado |
|---|---|---|---|---|
| **0. Cimientos** | Proyecto en `es.laterraza.tpv`, dominio puro, `Cents`, esquema Room cifrado | — | Pruebas del dominio en verde | ✅ **Hecha** |
| **1. Carta, mesas y cuentas** | Esquema de hostelería, carta con puestos y pases, zonas y mesas, cuentas abiertas en el Core, cobro en efectivo | 0 | **Se abre una mesa, se pide y se cobra en la tablet, sin hardware** | ✅ **Hecha** |
| **2. Impresión** | `EscPosTcpAdapter`, cola de impresión, comandas por puesto, ticket, precuenta, cajón, respaldo | 1 | **Comanda en cocina, ticket en barra y cajón que abre** | ✅ **Hecha** |
| **3. Comanderas** | Servidor LAN en el Core, emparejamiento por QR, PIN, envío de comandas, marcha de pases, eventos en vivo | 1, 2 | **Un camarero pide desde el móvil y sale en cocina** | ✅ **Hecha** ([5 entregas](#estado-de-la-fase-3)) |
| **4. Caja y empleados** | Turnos, arqueo, descuadres, empleados y roles, dispositivos | 1 | Cierre de caja con descuadre visible, por empleado | ✅ **Hecha**: entregas 1 a 4 y [correcciones](#estado-de-la-fase-4), instaladas en la tablet real (esquema 12) |
| **5. Inventario** | Productos de stock, escandallos, movimientos, mermas, recuentos | 1 | Existencias que cuadran con un recuento real | ✅ **Hecha**: las cinco entregas fusionadas (PR #28, #29, #30, #31 y #38) y la última, instalada en la tablet real el 2026-11-25 ([estado](#estado-de-la-fase-5)) |
| **6. Pago con tarjeta** | `CardPaymentPort`: Fake → **sandbox de SumUp** → Comercia | Fake y SumUp: 1. Comercia: **apiKey** | Cobro aprobado contra el lector virtual Solo; después, contra el DX4000 | **En curso**: las entregas 1 y 2 hechas ([estado](#estado-de-la-fase-6)); la 3, con Comercia, bloqueada |
| **7. Copias y avisos locales** | Copia de seguridad cifrada, importarla en una caja sin ventas, avisos locales de apagado, pruebas automáticas en GitHub | 1 | **Una copia exportada que se abre con la contraseña y deja otra tablet igual** | ✅ **Hecha**: las entregas 1 a 3 están instaladas en la tablet real y la 4 está integrada en GitHub ([estado](#estado-de-la-fase-7)) |
| **8. Fiscal** | Cadena RRSIF, QR, firma, modo lectura | **Asesor fiscal** | Hashes encadenados verificables | **En curso**: la entrega 1, cadena de ensayo, instalada en la tablet real el 2026-11-25; la entrega 2, VERI\*FACTU, programada y sin fusionar ([estado](#estado-de-la-fase-8)) |
| Opcional: QR y cámara | CameraX + ML Kit, búsqueda por código | 1 | Escaneo real de un código | Sin fecha |

**Solo dos cosas dependen de terceros:** el adaptador de Comercia (la apiKey) y la
fase fiscal (el asesor). Todo lo demás se puede construir ya, y la fase 7 ya no
depende de ningún servicio en la nube. El cobro con tarjeta
se puede desarrollar y probar entero contra el sandbox de SumUp antes de que
llegue la apiKey.

**Por qué este orden.**

- **Primero el Core solo (fase 1).** Mesas, cuentas y cobro funcionan en la tablet
  de barra sin red ni impresoras. Es la base de todo lo demás y se prueba sin
  hardware.
- **Después la impresión (fase 2).** Una comanda que no sale en cocina no sirve de
  nada, y la impresión es la integración con hardware más arriesgada.
- **Después las comanderas (fase 3).** Son clientes del Core: cuando llegan, el
  Core ya sabe gestionar cuentas e imprimir.

## Estado de la fase 0

- [x] Proyecto limpio en `es.laterraza.tpv`
- [x] Dinero en céntimos enteros (`Cents`), sin `Double`
- [x] IVA con reparto explícito del redondeo (`VatRate`)
- [x] Carrito inmutable con invariantes (`Cart`)
- [x] Esquema Room v1 con `sale_lines` normalizado
- [x] Sin `fallbackToDestructiveMigration()`
- [x] 28 pruebas del dominio en verde
- [x] Wrapper de Gradle funcionando
- [x] Capa de inyección de dependencias (Hilt): sus módulos llegaron con la fase 1

## Estado de la fase 1

Plan: [2026-10-10-fase1-carta-mesas-cuentas](superpowers/plans/2026-10-10-fase1-carta-mesas-cuentas.md).
Especificación: [diseño de la fase 1](superpowers/specs/2026-10-10-fase1-carta-mesas-cuentas-design.md).

- [x] Esquema de hostelería en Room v1 (23 tablas), con alérgenos por producto
- [x] Dominio de carta, sala, cuenta y venta, en Kotlin puro
- [x] Casos de uso: abrir mesa o cuenta de barra, pedir, enviar, marchar pase,
      anular, invitar, precuenta y cobro en efectivo
- [x] Pantallas del Core: Sala, Cuenta, Cobro, Precuenta y Ticket
- [x] Prueba de aceptación: de abrir I1 a la mesa libre, con el ticket `T-000001`
- [x] **Adelantado el 2026-10-11:** la gestión de la carta (alta y edición de
      platos, familias y precios; calendario de franjas; no disponibles;
      agotados; PIN del encargado; registro de cambios) se hizo dentro de la
      fase 1, en la base `version = 2`. Ver
      [especificación](superpowers/specs/2026-10-11-gestion-carta-franjas-agotados-design.md)
      y el [impacto en las fases siguientes](#impacto-de-la-gestión-de-la-carta-en-las-fases-siguientes)
- [x] Nombres de formato de una lista maestra, bajas que respetan los vínculos y
      familia y maestro guardados en cada línea vendida. Ver
      [especificación](superpowers/specs/2026-10-14-formatos-maestros-bajas-trazabilidad-design.md)
- [x] **Sala en Gestión** (PR #2, base `version = 4`): alta, edición, orden, baja
      y recuperación de zonas y mesas, con la Barra fija. Ver
      [especificación](superpowers/specs/2026-10-15-gestion-sala-zonas-mesas-design.md)
- [x] **Datos del bar en Gestión** (PR #3, base `version = 5`): el ticket y la
      precuenta imprimen el emisor real y cada venta guarda el de su momento.
      Los tickets anteriores siguen con «Datos fiscales pendientes», a
      propósito. Ver
      [especificación](superpowers/specs/2026-10-15-emisor-ticket-design.md)
- [x] Carta, Sala y Datos del bar probados en la tablet, en la versión de
      depuración
- [x] Firma de release desde `keystore.properties`, fuera de git. Ver
      [desarrollo](desarrollo.md#firmar-release)
- [x] 539 pruebas en verde en debug y 526 en release
- [x] **Release instalado en la tablet** (`es.laterraza.tpv`) y validado con la
      primera venta en la tablet real, de prueba, T-000001: el encargado rellenó Datos del bar y creó
      su PIN, y el recorrido de Sala, Cuenta y Cobro funciona con SQLCipher y
      R8. Desde aquí release **solo se actualiza instalando encima**: nunca se
      desinstala ni se borran sus datos
- [x] Teclado en pantalla: la app se encoge para que no tape los campos,
      «Siguiente» pasa al campo siguiente y Enter en el último guarda. En
      Cobrar, Anular e Invitar, Enter solo cierra el teclado
- [x] Carta en Cuenta: nombres de hasta 3 líneas en cada tarjeta y familias
      en varias filas

Detalles menores que se dejaron para más adelante:

- La regla de «líneas sin enviar» está repetida en `CuentaViewModel`.
- `OutboxDao.deleteOldest` es peligrosa si se usa sin cuidado; nada la llama aún.
- Abrir una cuenta de barra no va en una transacción.
- Invitar o anular con la precuenta pedida no deja un evento propio de precuenta.
- Una cuenta vacía no se puede cerrar limpiamente: hay que anularla.
- `AbrirCuentaMesa` lee la sala con `observarSala().first()` en vez de una
  consulta puntual, sin prueba de Room, y reutiliza
  `ErrorCuenta.TransicionInvalida`.
- Falta una prueba de la semilla sobre una base vacía.
- La franja de datos fiscales pendientes parpadea al arrancar.
- `FakeEmisores` no desempata por `ts` como la base.
- La precuenta toma el emisor de `SalaViewModel.emisor`.

## Estado de la fase 3

Especificación: [diseño de la fase 3](superpowers/specs/2026-10-23-fase3-comanderas-design.md).
La fase se hizo en cinco entregas.

- [x] **Entrega 1, empleados y emparejamiento** (base `version = 8`). Plan:
      [2026-10-23-fase3-comanderas-1-emparejamiento](superpowers/plans/2026-10-23-fase3-comanderas-1-emparejamiento.md).
      Empleados con nombre y PIN, servidor TLS en el Core, emparejamiento por
      QR, sesión con PIN en el móvil, revocación y rol de la app (caja o
      comandera). Probada con la tablet como caja y un móvil real en release:
      emparejar, PIN, bloqueo tras 5 fallos, corte de Wi-Fi y revocación
- [x] **Entrega 2, mesas y comanda desde el móvil** (sin cambios de esquema).
      Plan: [2026-10-27-fase3-comanderas-2-mesas-comanda](superpowers/plans/2026-10-27-fase3-comanderas-2-mesas-comanda.md).
      Sala y cuenta en el móvil, carta con agotados y calendario al día,
      borrador cifrado en el móvil y envío idempotente a la caja, emparejar
      tecleando un código, y atrás coherente en la tablet y el móvil. Probada
      en el bar con la tablet como caja y un móvil en release: comandas en
      Barra y Cocina, cortes de Wi-Fi sin duplicados y cuenta ya cobrada
- [x] **Entrega 3, el resto de órdenes de la cuenta** (sin cambios de esquema).
      Plan: [2026-10-31-fase3-comanderas-3-resto-ordenes](superpowers/plans/2026-10-31-fase3-comanderas-3-resto-ordenes.md).
      Desde el móvil: marchar, precuenta, servir, anular, invitar, anular cuenta,
      cuentas de barra y agotados, con el PIN del encargado cuando hace falta;
      el móvil no cobra. Barra de navegación visible en toda la app. Probada con
      la tablet como caja y un móvil en release
- [x] **Entrega 4, eventos en vivo y robustez** (sin cambios de esquema).
      Plan: [2026-11-03-fase3-comanderas-4-en-vivo](superpowers/plans/2026-11-03-fase3-comanderas-4-en-vivo.md).
      Eventos por SSE, búsqueda de la caja por NSD, bandas de conexión y de
      impresoras en el móvil y cuenta de barra sin duplicados al reintentar.
      Probada con la tablet como caja y un móvil en release: cambios vistos en
      menos de 1 s, cortes de Wi-Fi y de la caja, impresora apagada y revocar
- [x] **Entrega 5, reparto de la app y versiones** (sin cambios de esquema).
      Plan: [2026-11-04-fase3-comanderas-5-reparto](superpowers/plans/2026-11-04-fase3-comanderas-5-reparto.md).
      Primera instalación con un QR desde Gestión › Dispositivos, actualización
      desde el móvil con descarga comprobada y bloqueo si la versión no es
      compatible. Probada con la tablet como caja, un móvil Xiaomi y el
      emulador: instalar desde cero, actualizar, cortar la descarga, cancelar,
      revocar y versiones incompatibles en los dos sentidos

## Estado de la fase 4

Caja y empleados. Se hace en cuatro entregas, cada una con su especificación y su PR,
más una tanda de correcciones.
La fase **está hecha**: las entregas 1 a 4 y las correcciones (PR #26) están fusionadas
en `main`. La release con todo ello está instalada en la tablet real desde el 2026-11-12,
con el esquema 12, y las pruebas en el bar de las correcciones se superaron.

- [x] **Entrega 1, turno y arqueo** (base `version = 9`).
      Plan: [2026-11-05-fase4-caja-1-turno-arqueo](superpowers/plans/2026-11-05-fase4-caja-1-turno-arqueo.md).
      Especificación: [2026-11-05-fase4-caja-1-turno-arqueo-design](superpowers/specs/2026-11-05-fase4-caja-1-turno-arqueo-design.md).
      Abrir con fondo, movimientos de caja, cierre con recuento ciego y descuadre,
      informes X y Z, jornada de negocio. Probada con la tablet como caja y la
      impresora real: migración 8 → 9 con los tickets intactos, abrir al primer
      cobro, entrada y salida, X, cierre con descuadre, caja de otro día y
      reimpresión del Z
- [x] **Entrega 2, roles y permisos** (sin cambios de esquema, sigue en `version = 9`).
      Plan: [2026-11-06-fase4-caja-2-roles-permisos](superpowers/plans/2026-11-06-fase4-caja-2-roles-permisos.md).
      Especificación: [2026-11-06-fase4-caja-2-roles-permisos-design](superpowers/specs/2026-11-06-fase4-caja-2-roles-permisos-design.md).
      «¿Quién eres?» en la tablet con sesión y cierre por inactividad, permisos por
      rol con dos interruptores (cobrar y abrir el cajón sin cobrar), motivos del
      cajón, PIN del encargado cuando falta el permiso y ventas por camarero (X, Z
      y Gestión). Fusionada en PR #23, release en la tablet real 2026-11-08.
- [x] **Entrega 3, fichaje** (base `version = 10`).
      Plan: [2026-11-08-fase4-caja-3-fichaje](superpowers/plans/2026-11-08-fase4-caja-3-fichaje.md).
      Especificación: [2026-11-08-fase4-caja-3-fichaje-design](superpowers/specs/2026-11-08-fase4-caja-3-fichaje-design.md).
      Entrada y salida de la jornada, temporales con vigencia, correcciones con
      motivo, exportación a papel y CSV. Fusionada en PR #24 (6aec8ec) y validada
      en el bar 2026-11-08/09.
- [x] **Entrega 4, fiado** (base `version = 11`).
      Plan: [2026-11-09-fase4-caja-4-fiado](superpowers/plans/2026-11-09-fase4-caja-4-fiado.md).
      Especificación: [2026-11-09-fase4-caja-4-fiado-design](superpowers/specs/2026-11-09-fase4-caja-4-fiado-design.md).
      Cuentas de cliente, cobro «a cuenta» y saldo posterior. Fusionada en PR #25
      (ddc41ec). La revisión posterior encontró fallos, que corrige la tanda de
      correcciones.
- [x] **Correcciones de la fase 4 y tarjeta manual** (base `version = 12`; fusionadas en PR #26).
      Plan: [2026-11-11-fase4-correcciones](superpowers/plans/2026-11-11-fase4-correcciones.md).
      Especificación: [2026-11-11-fase4-correcciones-design](superpowers/specs/2026-11-11-fase4-correcciones-design.md).
      **Tarjeta (manual)** en todos los cobros (sin cajón, línea propia en el X y el Z,
      fuera del esperado); saldar un fiado como **cobro con justificante `P-…`**, sin
      venta, desde la Sala y desde Gestión, con su bloque «Cobros de fiado» en el X y
      el Z; ticket «A cuenta: NOMBRE» con solo el id en los registros; sin saldos
      para el camarero, «Saldo por revisar» y anonimizar; Gestión › Clientes con
      permisos del encargado; fichaje con totales en horas y minutos y Registro de
      las exportaciones. Pruebas en el bar superadas.

**Qué hay instalado.** La fase 4 completa, desde el 2026-11-12.

## Estado de la fase 5

Inventario. Se hizo en **cuatro entregas**, cada una con su especificación y su PR, y se añade una quinta
(carga de géneros):

1. **Productos de stock y libro de movimientos** (base `version = 13`).
2. **Escandallos**: qué consume cada plato o bebida, y las ventas empiezan a descontar.
3. **Mermas y recuentos** (base `version = 15`).
4. **Avisos y agotado propuesto**: aviso de mínimos y de existencias agotadas, con el agotado propuesto
   (lo confirma una persona).
5. **Carga de géneros** desde la base preparada aparte (sin cambios de esquema).

La fase **está hecha** (las cinco entregas).

- [x] **Entrega 1, productos de stock** (base `version = 13`; fusionada en PR #28, release en la tablet
      real el 2026-11-15).
      Plan: [2026-11-12-fase5-inventario-1-productos](superpowers/plans/2026-11-12-fase5-inventario-1-productos.md).
      Especificación: [2026-11-12-fase5-inventario-1-productos-design](superpowers/specs/2026-11-12-fase5-inventario-1-productos-design.md).
      Gestión › Stock (solo el encargado): productos con unidad ud, kg o L, cantidades en
      milésimas, existencias como suma de un libro que solo admite inserciones (existencia
      inicial, entrada de mercancía y corrección), coste de la última entrada, mínimo con la
      marca «Bajo mínimos», baja y recuperar, todo en el Registro. Las ventas **no** descuentan
      existencias en esta entrega: las descuenta la entrega 2.
- [x] **Entrega 2, escandallos** (base `version = 14`; fusionada con squash en PR #29, 48a2c43; release en la
      tablet real el 2026-11-20).
      Plan: [2026-11-15-fase5-inventario-2-escandallos](superpowers/plans/2026-11-15-fase5-inventario-2-escandallos.md).
      Especificación: [2026-11-15-fase5-inventario-2-escandallos-design](superpowers/specs/2026-11-15-fase5-inventario-2-escandallos-design.md).
      Escandallo por formato en Gestión › Carta (solo el encargado, con el antes y el después en el
      Registro), coste calculado con el coste actual del stock y margen sobre el precio sin IVA, y
      **las ventas descuentan existencias al cobrar** (efectivo, tarjeta manual y a cuenta; con las
      invitaciones; sin lo anulado ni el saldar un fiado; sin bloquear nunca la venta). Gestión ›
      Stock enseña «Se usa en» y el libro con «Ver más», y no deja dar de baja un producto en uso.
- [x] **Entrega 3, mermas y recuentos** (base `version = 15`; fusionada con squash en PR #30, 7237ed0; release
      en la tablet real el 2026-11-21).
      Plan: [2026-11-20-fase5-inventario-3-mermas-recuentos](superpowers/plans/2026-11-20-fase5-inventario-3-mermas-recuentos.md).
      Especificación: [2026-11-20-fase5-inventario-3-mermas-recuentos-design](superpowers/specs/2026-11-20-fase5-inventario-3-mermas-recuentos-design.md).
      Merma a mano desde la ficha del producto (solo el encargado, con motivos fijos), **merma
      automática al anular** lo que se gastó (en la misma transacción, con el escandallo vigente),
      recuento del almacén **a ciegas** con borrador, diferencias con aviso, confirmar y descartar,
      recuentos pasados e informe de mermas entre dos jornadas. El libro sigue sin editarse ni
      borrarse.
- [x] **Entrega 4, avisos y agotado propuesto** (sin cambios de esquema, sigue en `version = 15`; fusionada con
      squash en PR #31, 22eb060; release en la tablet real el 2026-11-21).
      Plan: [2026-11-21-fase5-inventario-4-avisos-agotado](superpowers/plans/2026-11-21-fase5-inventario-4-avisos-agotado.md).
      Especificación: [2026-11-21-fase5-inventario-4-avisos-agotado-design](superpowers/specs/2026-11-21-fase5-inventario-4-avisos-agotado-design.md).
      Insignia «Avisos (N)» en la barra de la sala de la tablet, con tres avisos calculados al momento
      (Sin existencias, Bajo mínimo y Hay otra vez) y botones «Marcar agotado» y «Quitar el agotado» para
      quien puede marcar agotados. El sistema **propone y una persona confirma**: nunca marca solo.
- [x] **Entrega 5, carga de géneros** (sin cambios de esquema; fusionada con squash en PR #38, 13dcf9a; release
      en la tablet real el 2026-11-25).
      Plan: [2026-11-25-fase5-inventario-5-carga-generos](superpowers/plans/2026-11-25-fase5-inventario-5-carga-generos.md).
      Especificación: [2026-11-25-fase5-inventario-5-carga-generos-design](superpowers/specs/2026-11-25-fase5-inventario-5-carga-generos-design.md).
      Script `tools/inventario/generar_generos.py` que genera `generos.json` desde la base preparada aparte y
      la revisión del titular, y botón **Importar géneros** en Gestión › Stock (solo el encargado): vista
      previa con nuevos, ya existentes (activos y de baja) y errores, y alta de cada género con coste 0,
      existencias 0 y sin mínimo, repetible sin duplicar. Orden en el bar: importar, recuento y escandallos
      plato a plato. Resuelve la [decisión 14](#decisiones-cerradas). Aplazado: tras un fallo inesperado al
      importar, el botón dice «Cancelar» y no dice cuántos entraron.

**Qué hay instalado.** La tablet real recibió las cuatro primeras entregas el 2026-11-21 (esquema 15) y la quinta
el 2026-11-25, después de las entregas 1 y 2 de la fase 6 (esquemas 16 y 17; ver el
[estado de la fase 6](#estado-de-la-fase-6)). Ese día el titular **importó los 98 géneros** en la tablet real,
con el almacén vacío antes: están a 0 de existencias y de coste. Quedan el recuento y los escandallos, que
apunta el titular plato a plato.

**Revisión de carta e inventario, fase 1a: clasificación del stock (versión 0.4.0, base `version = 18`).**
Hecha: PR #68, en la tablet real el 2026-12-18. Ese día el titular importó el fichero de la versión 2 y los 98
géneros quedaron clasificados. Plan: [2026-12-18-inventario-1a-clasificacion](superpowers/plans/2026-12-18-inventario-1a-clasificacion.md).
Especificación: [2026-12-18-inventario-clasificacion-elaboraciones-trazabilidad-design](superpowers/specs/2026-12-18-inventario-clasificacion-elaboraciones-trazabilidad-design.md).
Trae la migración 17 → 18 (familias, proveedores, ubicaciones, clasificación de los productos de stock, el
detalle de consumo y el rendimiento, estos dos últimos sin uso todavía, y la protección contra descontar dos veces una venta), Gestión ›
Stock por familias con buscador, los maestros editables, la importación de géneros de la versión 2 (clasifica y
reclasifica) y «Elegir producto de inventario» con buscador. La **0.4.1** (PR #69) corrige el aspecto de Gestión › Stock (filtros en
una fila, menú «Más» y nombres legibles en las listas), sin cambio de esquema; en la tablet real desde el
2026-12-18.

**Revisión de carta e inventario, fase 1b: carta íntegra (versión 0.5.0, sin cambio de esquema).** Hecha: PR #70, en la tablet
real el 2026-12-22, con 71 productos de la carta aún sin referencia. Plan:
[2026-12-18-inventario-1b-carta-integra](superpowers/plans/2026-12-18-inventario-1b-carta-integra.md); la especificación es
la misma (§6). La referencia a inventario se guarda con el producto y es obligatoria en productos y formatos nuevos; lo que
ya estaba sin ella se sigue vendiendo y sale en «Sin referencia (n)». Trae también «+ Desde inventario», crear un producto de
inventario sin salir de la ficha, el aviso del coste que falta, exportar la carta y el menú «Más» de la carta. Aparte, el
aviso de una impresora que no está lista se quita solo. La **0.5.1** propone el formato «Unidad» en «+ Desde inventario»;
en la tablet real desde el 2026-12-22.

**Revisión de carta e inventario, fase 2: coste real (versión 0.6.0, sin cambio de esquema).** Fusionada con
squash en PR #72 (e7ecd2f) y en la tablet real desde el 2026-12-29. Plan:
[2026-12-22-inventario-2-coste-real](superpowers/plans/2026-12-22-inventario-2-coste-real.md); la especificación es la misma
(§5.4 y §5.5). Coste medio de compra calculado desde el libro, coste guardado en cada salida, cambiar el coste a mano como
corrección («Coste cambiado»), rendimiento en la referencia y «Más › Márgenes», pedida por el titular el 2026-12-22.

**Revisión de carta e inventario, fase 3: elaboraciones propias (versión 0.7.0, sin cambio de esquema).** Hecha,
instalada en la tablet real el 2026-12-30. Plan:
[2026-12-29-inventario-3-elaboraciones](superpowers/plans/2026-12-29-inventario-3-elaboraciones.md); la especificación es la
misma (§5.3). Elaborar un lote de una salsa, un fondo o un guiso, con su coste; repetir el último ajustando cantidades;
deshacerlo, y «Hay que elaborarlo» en los avisos.

**Sigue pendiente de la revisión** el detalle del consumo y el cuadre entre ventas y
existencias (fase 4). En el bar queda: hacer el recuento, probar «+ Desde inventario» con un refresco,
completar los que salen sin referencia y [separar por marcas](runbook.md#separar-por-marcas), y poner los
costes después del recuento. Con la 0.7.0: [elaborar](runbook.md#elaborar-salsas-fondos-y-guisos-hechos-en-casa) el primer lote
de cada salsa y cambiar las referencias que llevaban sus productos sueltos.

**Para cuando se hagan márgenes por ventas o por periodo** (sin fase asignada): la línea de la cuenta guarda un coste **a
medias** si falta el de algún producto de la referencia. Un bocadillo con jamón a 1,00 € y pan a 0 € guarda 1,00 €, mientras que
la ficha y «Márgenes» dicen «Falta el coste de Pan»; si no se sabe ninguno, guarda 0 €. Hoy ese dato no se enseña en ninguna
pantalla. Antes de usarlo habrá que distinguir «no se sabe» de un coste de verdad y decidir qué hacer con lo vendido hasta
entonces, que no lleva ninguna marca.

**Base de inventario preparada aparte (2026-11-25).** El titular dejó en `C:\BARLATERRAZA`, fuera del
repositorio, una base SQLite independiente (`inventario-la-terraza.sqlite`) hecha a partir de la carta actual,
con el TPV solo como referencia: 111 referencias de género, 54 platos de la carta con 88 formatos y 421
vínculos de escandallo, con los ids de los 46 platos y 69 formatos que coinciden con la carta del TPV en
campos aparte. Comparte unidades (`UD`, `KG`, `L`), milésimas y el escandallo por formato de venta. Una
auditoría en solo lectura la dio por **integrable con cambios**: no se carga hoy porque 405 de las 421
líneas de escandallo no tienen cantidad (el TPV exige mayor que cero), faltan en el TPV 39 platos y 55
formatos con precio, IVA, puesto y pase, y cargar existencias a 0 dispararía los avisos de la entrega 4.
El titular decidió el 2026-11-25 cargar solo los géneros (98 tras su revisión) y apuntar los escandallos a
mano: es la entrega 5, que cierra la [decisión 14](#decisiones-cerradas).

## Estado de la fase 6

Pago con tarjeta. El cobro integrado con el datáfono de Comercia está bloqueado: Comercia dijo que el APOS
A8 Pro no admite integraciones y la consulta a su departamento de partners se reenvió el 2026-11-21. Decisión
del usuario: **primero lo que sirve ya en el bar, después el cobro integrado contra el sandbox de SumUp**, y
Comercia cuando conteste. Se hace en **tres entregas**:

1. **Número de operación en «Tarjeta (manual)»** y lista para cuadrar con el cierre del datáfono (base
   `version = 16`).
2. **Cobro integrado**: `CardPaymentPort` ([ADR 0003](adr/0003-cobro-con-tarjeta.md)), intentos con la regla
   contra cobrar dos veces, pantalla que espera al datáfono, recuperación al arrancar, adaptadores falso y
   sandbox de SumUp.
3. **Adaptador de Comercia**: programado en la 0.10.0 según su especificación pública, con el asistente de **Gestión › Tarjeta** y un
   datáfono simulado. Plan: [2026-12-30-tizapos-0100-datafono](superpowers/plans/2026-12-30-tizapos-0100-datafono.md). **Falta** que
   Comercia diga qué terminal vale y dé la clave, y probarlo con él.

- [x] **Entrega 1, número de operación** (base `version = 16`; PR #33, fusionada con squash en 47fb614 el
      2026-11-23 e instalada en la tablet real).
      Plan: [2026-11-21-fase6-tarjeta-1-numero-operacion](superpowers/plans/2026-11-21-fase6-tarjeta-1-numero-operacion.md).
      Especificación: [2026-11-21-fase6-tarjeta-1-numero-operacion-design](superpowers/specs/2026-11-21-fase6-tarjeta-1-numero-operacion-design.md).
      Al cobrar o saldar un fiado con «Tarjeta (manual)» se pide el número de operación del recibo (o «Sin
      recibo»), que se guarda en una tabla aparte solo de inserciones (`card_op_refs`). El ticket lleva «Op.
      <n>». «Cerrar caja» tiene un paso nuevo, «Cobros con tarjeta del turno», con el número y el total de
      cobros para compararlos con el cierre del datáfono y los «Sin recibo» para completar; el X y el Z
      llevan «Sin nº de operación: N».
- [x] **Entrega 2, cobro integrado** (base `version = 17`; PR #35, fusionada con squash en 086be58 el
      2026-11-25 e instalada en la tablet real).
      Plan: [2026-11-23-fase6-tarjeta-2-cobro-integrado](superpowers/plans/2026-11-23-fase6-tarjeta-2-cobro-integrado.md).
      Especificación: [2026-11-23-fase6-tarjeta-2-cobro-integrado-design](superpowers/specs/2026-11-23-fase6-tarjeta-2-cobro-integrado-design.md).
      Puerto `CardPaymentPort`, tabla de intentos `card_payment_attempts` (esquema 17), la regla contra
      cobrar dos veces (intento guardado antes de llamar y cuenta bloqueada mientras está pendiente),
      recuperación al arrancar, adaptador del sandbox de SumUp **solo en la app de pruebas**, pantallas de
      espera, desconocido y «Resolver a mano», y el cierre de caja, que bloquea con un intento sin resolver.
      La **release no cambia a la vista**: no lleva adaptador ni claves. Probado en el bar con el Virtual
      Solo (aprobado, cancelado, wifi cortada, app cerrada a mitad, resolver a mano y cierre de caja).
      Aplazado para la entrega 3: si falla el cobro al crearlo, el lector podría seguir esperando; el
      refresco de 3 s del cierre; un aprobado tardío de un turno anterior; y que cancelar no deja rastro en
      el Registro.
- [ ] **Entrega 3, adaptador de Comercia.** Lo que depende de nosotros está hecho:
      - [x] Asistente de **Gestión › Tarjeta**, adaptador y datáfono simulado (0.10.0, PR #79).
      - [x] Validación del 2026-12-31 en el emulador, con la 0.10.0. Contra el lector virtual de SumUp: aprobado, denegado, cancelado y corte
            de internet con la tarjeta ya cobrada, que se resolvió solo con un único ticket. Con el simulador de Comercia, los mismos cuatro
            finales. También «Tarjeta (manual)» y el cierre, que cuadró.
      - [x] Los avisos del cobro se quedan a la vista (0.11.0).
      - [ ] Un terminal compatible con InStore Payment API y su clave, **de CaixaBank**.
      - [ ] Saber si `transactionNumber` es obligatorio en `payment` y si el certificado es propio de cada terminal.
      - [ ] Primer cobro real, pequeño, comprobado en el recibo y en el cierre del datáfono.
- [ ] **Cobrar en el móvil con TizaPOS:** sin programar. Antes hace falta que CaixaBank diga si lo ofrece a este comercio y cómo.

**Qué hay instalado.** La tablet real lleva el asistente y el adaptador de Comercia desde la 0.10.0, en «Datáfono o móvil aparte»: se cobra
con «Tarjeta (manual)». El adaptador de SumUp solo está en la app de pruebas.

## Estado de la fase 7

El 2026-11-25 el titular redefinió la fase 7: **nada en la nube**. No quiere servidor propio ni proveedor que
reciba datos del bar. Lo que quiere es que no se pierda nada, con copias de seguridad que el propietario guarda
en una carpeta suya. Se hace en **cuatro entregas**, en este orden:

1. **Exportar la copia y el aviso**: copia cifrada con una contraseña propia, guardada con «Guardar como», y
   un aviso tras el Z si hace más de 7 días que no hay copia.
2. **Importar la copia**, solo en una caja sin ventas.
3. **Avisos locales de apagado**: caja desenchufada o con poca batería, «Caja apagada» en el Registro y
   caja en marcha al encender la tablet.
4. **Pruebas automáticas en GitHub**: solo el código; ningún dato del bar.

**Aparcado** (ya no es parte de la fase): el servidor en la nube, la sincronización de la `outbox`, las alertas
fuera del bar y ver las ventas desde casa.

**Excepción, aceptada por el titular el 2026-12-31: la carta en la web.** La tablet puede enviar a la web del bar **solo los datos de la
carta**: los que ya se leen en la de papel, y si algo está agotado o la cocina cerrada. **Nunca ventas, clientes, empleados, costes ni
existencias.** Todo lo demás sigue sin salir del bar. Ver [Carta en la web](#carta-en-la-web-0110).

- [x] **Entrega 1, exportar la copia** (sin cambio de esquema, sigue en `version = 17`; fusionada con squash en
      PR #44, 94a8aac; release en la tablet real el 2026-11-25).
      Plan: [2026-11-25-fase7-copias-1-exportar](superpowers/plans/2026-11-25-fase7-copias-1-exportar.md).
      Especificación: [2026-11-25-fase7-copias-1-exportar-design](superpowers/specs/2026-11-25-fase7-copias-1-exportar-design.md).
      En Gestión hay una pestaña **Copias**, solo para el encargado: fija la contraseña de las copias (mínimo
      8 caracteres, escrita dos veces), exporta la copia y enseña la última. La copia es **toda la base**,
      cifrada con SQLCipher y esa contraseña, con una cabecera en claro mínima (marca de la app, formato y
      versión de esquema). Se hace con «Guardar como» (Drive, pendrive o la tablet), con la caja en servicio y
      sin frenar un cobro, y solo cuenta como hecha si el fichero escrito se relee y coincide. Tras el Z, si la
      última copia tiene más de 7 días naturales de Madrid o no hay ninguna, sale el aviso. La contraseña y la
      «Última copia» viven fuera de la base, así que no viajan en la copia.
- [x] **Entrega 2, importar la copia** (sin cambio de esquema, sigue en `version = 17`; fusionada con squash en
      PR #47, 33a22d0; release en la tablet real el 2026-11-26). Solo en una caja sin ventas; acepta copias de la
      misma versión de esquema o anteriores.
      Plan: [2026-11-25-fase7-copias-2-importar](superpowers/plans/2026-11-25-fase7-copias-2-importar.md).
      Especificación: [2026-11-25-fase7-copias-2-importar-design](superpowers/specs/2026-11-25-fase7-copias-2-importar-design.md).
      Probada en el emulador del ordenador con una copia de la app de pruebas: importación con hueco de números,
      reinicio solo, apuntes en el Registro y cadena fiscal bien. Sin probar en dispositivo: contraseña mala, número
      del siguiente ticket y copia de una versión anterior.
- [x] **Entrega 3, avisos locales de apagado** (sin cambio de esquema, sigue en `version = 17`; fusionada con
      squash en PR #49, b94c014; release en la tablet real el 2026-11-29).
      Plan: [2026-11-26-fase7-avisos-apagado](superpowers/plans/2026-11-26-fase7-avisos-apagado.md).
      Especificación: [2026-11-26-fase7-avisos-apagado-design](superpowers/specs/2026-11-26-fase7-avisos-apagado-design.md).
      En la Sala, una banda con la caja abierta y la tablet desenchufada; en el Registro, «Caja apagada» con la
      última señal y la hora de encendido; y la app real, con el rol Caja, se pone en marcha al encender la
      tablet y lo dice con una notificación (la caja pide el permiso de notificaciones una vez).
      Probada en el emulador (banda, notificación, apagado y arranque sin abrir la app) y en la tablet real: la
      banda con el cable de verdad (app de pruebas) y, con la release, el arranque solo tras reiniciar y tras
      apagarla 10 minutos (la caja se pone en marcha al desbloquear la tablet, sin abrir la app), con la
      notificación «Toca para abrir la caja» y el apunte «Caja apagada» en el Registro. Sin probar: un móvil
      conectando tras ese arranque y la banda con poca batería real (en la tablet no se puede simular).
- [x] **Entrega 4, pruebas automáticas en GitHub** (fusionada con squash el 2026-12-11 en el PR #51, `811006a`).
      Plan: [2026-12-01-fase7-pruebas-github](superpowers/plans/2026-12-01-fase7-pruebas-github.md).
      Especificación: [2026-12-01-fase7-pruebas-github-design](superpowers/specs/2026-12-01-fase7-pruebas-github-design.md).
      En cada PR a `main`, GitHub pasa las pruebas de debug y release y compila el APK de pruebas (si la PR toca
      algo más que documentación), y comprueba los enlaces de la documentación. Solo comprueba: sin secretos ni
      datos del bar; avisa, pero no bloquea la fusión ([Pruebas en GitHub](desarrollo.md#pruebas-en-github)).
      El 2026-12-01 los dos flujos pasaron en el [PR #51](https://github.com/SADOCKDOG/tizapos-android/pull/51).
      La [primera ejecución de Gradle](https://github.com/SADOCKDOG/tizapos-android/actions/runs/46745452077)
      tardó 20 min 31 s. Una prueba rota a propósito hizo fallar Gradle y dejó el informe adjunto en el
      [PR #52](https://github.com/SADOCKDOG/tizapos-android/pull/52), que se cerró sin fusionar.

**Qué hay instalado.** La tablet real lleva la entrega 1 desde el 2026-11-25. Ese día el titular fijó allí la
contraseña de las copias y exportó la primera. La misma release baja de 104 a 92 puntos el margen de impresión
del papel de 58 mm (PR #45, 448be84), y el titular dio de alta en la caja real la impresora de la barra, que no
estaba configurada: la prueba, el cajón y una comanda salieron bien. Desde el 2026-11-26 lleva también la entrega 2 y, desde el 2026-11-29, la 3.

## Carta en la web (0.11.0)

[Diseño](superpowers/specs/2026-12-31-carta-en-la-web-design.md) y [plan](superpowers/plans/2026-12-31-carta-en-la-web.md), aprobados el
2026-12-31.

- [x] Platos fuera de carta, descripción, «Alérgenos revisados» y «Se ve en la web» (esquema 19).
- [x] Envío desde la caja, firmado y aparte del cobro, con **Gestión › Carta en la web**.
- [x] Receptor y página de la web. El receptor se probó en el servidor real, en una carpeta de pruebas que ya se retiró.
- [x] Los avisos del cobro con tarjeta se quedan a la vista.
- [x] Ensayo en el emulador con la release firmada, contra una carpeta de pruebas del servidor: 0.10.0 → 0.11.0 encima, activar, sugerencia,
      agotado, precio, sin cocina, cerrado y volver a abrir. Los cambios se vieron en la web en 31 segundos como mucho. Sin internet se cobró
      en efectivo.
- [x] Fin del ensayo, a las 23:05 del 31/12/2026: sin noticias, la web dejó de decir qué había a los 15 minutos; al volver internet se
      recuperó sola en 78 segundos; «Dejar de enviar» llegó en 29. La app no se cerró ninguna vez.
- [x] Importar en la 0.11.0, en el emulador, una copia del esquema 18 (de la 0.9.0, el mismo que el de la 0.10.0): entra con la carta
      entera (2027-01-01).
- [x] Revisión final de la rama y sus correcciones: con una carta de más de 15 minutos la web no afirma alérgenos, y cambiar un plato obliga a
      volver a revisarlos.
- [x] Capturas y PDF de los manuales (2027-01-01).
- [x] Versión publicada (PR #81, fusionada con squash en fb8385a) e instalada en la tablet el 2027-01-01, con copia antes. En la tablet:
      calendario de verdad, pizzas en el puesto Barra, bebidas ocultas en la web y cinco descripciones.
- [x] Envío con la pantalla apagada y la tablet enchufada: tres seguidos, cada 5 minutos (2027-01-01).
- [ ] Lo mismo sin cargador. Es lo único del envío que queda sin probar.
- [x] Receptor y página instalados en el servidor el 2027-01-01, con copia antes. Desde fuera: la carta carga, la clave no se puede leer y
      una firma falsa se rechaza.
- [x] Activada en la tablet el 2027-01-01 a las 03:33: 66 productos, con los precios de la carta. Sin los alérgenos revisados, la web dice
      «Consúltanos».

**Decidido el 2026-12-31:** un plato fuera de carta se puede guardar sin referencia a inventario y completarla después. Al dejar de ser fuera
de carta, la exige.

**Siguientes mejoras**, para después de la 0.11.0:

- **Botón «Hoy cerramos»**, pedido el 2027-01-01. El calendario es semanal y no sabe de festivos: para cerrar un día hay que quitarlo de sus
  franjas y acordarse de volver a marcarlo. El botón cerraría la jornada entera, también el rato de después de medianoche, y se quitaría
  solo al empezar la siguiente, a las 6:00. La web diría «Ahora estamos cerrados». Por decidir: si sirve también para días futuros
  (Reyes, vacaciones) y si con el bar cerrado se puede seguir pidiendo en la tablet.
- **Avisar fuera de Gestión** cuando la carta no llega a la web. Hoy solo se ve en Gestión › Carta en la web.
- **Mantener despierta la tablet para enviar** (WakeLock), si la prueba con la pantalla apagada dice que hace falta.

## Estado de la fase 8

Fiscal (RRSIF). El negocio es un autónomo y la obligación llega el **1 de julio de 2027**. Las dudas se
resolvieron en fuentes oficiales y lo que sigue abierto va al asesor ([legal](legal.md),
[consulta al asesor](fiscal/consulta-asesor.md)). El envío a la AEAT o la firma dependen de la modalidad que se
elija con el asesor; la cadena de huellas, no, y se adelanta. El 2026-12-11 se aprobó la modalidad **VERI\*FACTU con
envío directo** desde la app para desarrollar y probar; emitir de verdad sigue pendiente del asesor.

- [x] **Entrega 1, cadena de ensayo** (sin cambio de esquema, sigue en `version = 17`; fusionada con squash en
      PR #40, 04c1b8d; release en la tablet real el 2026-11-25). Probada en la app de pruebas con tres cobros
      (tarjeta manual y a cuenta): «La cadena está bien: 3 registros».
      Plan: [2026-11-25-fase8-fiscal-1-cadena-ensayo](superpowers/plans/2026-11-25-fase8-fiscal-1-cadena-ensayo.md).
      Especificación: [2026-11-25-fase8-fiscal-1-cadena-ensayo-design](superpowers/specs/2026-11-25-fase8-fiscal-1-cadena-ensayo-design.md).
      Cada ticket genera su registro de alta con la huella oficial de la AEAT encadenada a la anterior
      (estado `rehearsal`). No se imprime QR, no se envía nada y no se firma; nunca bloquea un cobro. En
      Gestión hay una pestaña **Fiscal** con «Comprobar la cadena», solo para el encargado.
- [ ] **Entrega 2, integración directa VERI\*FACTU** (en la [PR #54](https://github.com/SADOCKDOG/tizapos-android/pull/54), en borrador, sin fusionar).
      En su rama la base está en `version = 19`, contada desde la 17. Como `main` ya usa la 18 para el inventario, al
      retomarla sus dos versiones pasan a ser la **20 y la 21**: la 19 es de la 0.11.0.
      El plan, la especificación y el detalle de commits y pruebas están en esa rama. Todo lo que factura o envía
      está solo en la app de pruebas: la release no lo lleva.

| Tarea | Estado a 2026-12-16 |
|---|---|
| T1. Contratos y validación contra los esquemas de la AEAT | ✅ Hecha |
| T2. Facturas simplificadas y completas, series T y F, destinatario | ✅ Hecha |
| T3. Instantánea fiscal, cola de envíos y migración de la base | ✅ Hecha |
| T4. Elegir el tipo de factura al cobrar | ✅ Hecha |
| T5. XML, huella y QR | ✅ Hecha. Sin cerrar: regla 1150, art. 6.1.d), IVA 0 %, invitaciones y total cero, requerimientos |
| T6. Ticket con QR y reimpresión | ✅ Hecha |
| T7. Certificado y conexión con la AEAT de pruebas | ✅ Hecha |
| T7b. Emitir la factura al cobrar | ✅ Hecha |
| T8. Cola de envíos, respuestas y reintentos | ✅ Hecha |
| T9. Estado de los envíos en Gestión › Fiscal | ✅ Hecha |
| T10. Aceptación | 🟡 Hecho: pruebas de punta a punta y en Android, tres facturas impresas en la tablet con QR de 35 mm legible y Z con las dos series. **Falta: el envío al entorno de pruebas de la AEAT** (se intentó el 2026-12-16; el certificado del titular está revocado) |

**Qué hay instalado.** La tablet real lleva la cadena de ensayo desde el 2026-11-25; las ventas anteriores no
tienen registro. Ese día se instaló también el arreglo de la comprobación con la cadena vacía, que no contestaba
en pantalla (PR #42, 41c63de), y el titular comprobó allí la cadena con el primer ticket registrado:
«La cadena está bien: 1 registro».

## Impacto de la gestión de la carta en las fases siguientes

La gestión de la carta no está en ninguna fase posterior: se adelantó a la fase 1
el 2026-10-11 y la carta ya no se edita «más adelante». Lo que cambia para las
demás:

| Fase | Qué cambia |
|---|---|
| **2. Impresión** y **3. Comanderas** | El agotado lo podrá marcar cocina desde su propio dispositivo con el mismo caso de uso, `MarcarAgotado`. Los empleados con nombre sustituirán al «camarero genérico» y al PIN único: el actor será cada empleado. La comanda puede avisar si un plato se agota con líneas pendientes |
| **4. Caja y empleados** | El aviso de reloj de Gestión y `ultimaVentaTs` sirven también para el cierre |
| **5. Inventario** | Los alérgenos en la tarjeta del producto quedan aplazados por decisión del usuario. El agotado por existencias no es automático: lo propone el aviso (entrega 4) y lo marca una persona, con el mismo `MarcarAgotado`. El coste del formato se puede editar a mano en Gestión; con escandallo (entrega 2) lo calcula el sistema y la ficha lo enseña como calculado. Las mermas (entrega 3) guardan el coste del momento |
| **Windows (proyecto aparte)** | `domain/` y `application/` de esta funcionalidad no dependen de Android, salvo el almacén del PIN, que tendrá su propia implementación |

## Decisiones abiertas

| # | Pregunta | Quién | Bloquea | Cuándo |
|---|---|---|---|---|
| 1 | **apiKey de Comercia** para la InStore Payment API, y si el terminal (APOS A8 Pro) admite integraciones: la consulta a su departamento de partners se reenvió el 2026-11-21 | Titular → Comercia | 6, entrega 3 (Comercia) | Cuando Comercia conteste |
| 2 | El resto de la [consulta al asesor](fiscal/consulta-asesor.md). La modalidad para desarrollar es VERI\*FACTU desde el 2026-12-11 | Asesor | 8, emitir de verdad | Antes del 2027-07-01 |
| 10 | **Comprar la TM-U220IIB (142)** para cocina | Titular | Imprimir en cocina: hoy sale todo por la barra | Sin fecha |
| 13 | **SAI** para router y Core | Titular | — | Sin fecha |

### Decisiones cerradas

| Decisión | Respuesta | Consecuencia |
|---|---|---|
| ¿SL o autónomo? | **Autónomo** | El RRSIF es obligatorio desde el **1 de julio de 2027**, no desde el 1 de enero. La fase fiscal (la 8) tiene seis meses de margen sobre la fecha que se suponía. Ver [legal](legal.md) |
| ¿Cifrar la base de datos? | **Sí, SQLCipher** | Implementado en la fase 0. `PassphraseManager` la envuelve con una clave del Android Keystore |
| ¿`shift_id` en `SaleEntity` ahora? | **Sí** | Implementado en la fase 0, con el esquema aún en `version = 1`. Añadirlo después habría costado una `Migration` |
| ¿Cómo se conecta la impresora de barra? | **Por Wi-Fi** | ESC/POS sobre TCP 9100, como ya estaba diseñado. El Core y la impresora comparten red y la impresora necesita **IP fija** |
| ¿Mostrador o servicio en mesa? | **Mesas, con comanderas Android y un Core en barra** | [ADR 0002](adr/0002-core-y-comanderas.md). Nuevo modelo de datos y nuevas fases |
| ¿Qué proveedores de pago? | **Comercia (DX4000) en producción y SumUp como banco de pruebas**, detrás de un mismo puerto | [ADR 0003](adr/0003-cobro-con-tarjeta.md). El SumUp Air no se usa en producción: el dueño no quiere depender de SumUp |
| ¿Alérgenos en la carta? | **Sí, en el TPV, introducidos a mano** | Tabla `product_allergens` con los 14 del Reglamento (UE) 1169/2011. En la fase 5 se calcularán desde el escandallo |
| NIF y datos fiscales del titular (antes decisión 3) | **Los escribe el encargado en Gestión, en Datos del bar** | Cada venta guarda el emisor vigente; un cambio no altera los tickets ya emitidos |
| IP fijas (antes decisión 12) | **Reserva DHCP en el router** para las dos impresoras, el Core y el datáfono | Los aparatos se quedan como vienen de fábrica. Las IP concretas las elige el instalador en el router el día de instalar; en la fase 2 la app pide en Gestión la IP de cada impresora |
| Red de la cocina (antes decisión 11) | **Cable Ethernet del router a la cocina** | Sin puente Wi-Fi: un aparato menos que pueda fallar. Hay que pasar el cable antes de instalar la impresora, y la impresora necesita IP fija |
| Roles y permisos (antes decisión 8) | **Anular lo ya enviado a cocina e invitar: el camarero, con el PIN del encargado en el momento. Abrir el cajón sin cobrar: cualquier camarero, con motivo, mientras el interruptor de Gestión › Permisos lo permita (por defecto sí; apagado, con el PIN del encargado). Cierre de caja: solo el encargado** | Todo queda en el Registro con quién lo pidió y quién lo autorizó. El cajón sin cobro cuenta en el arqueo. Se aplica en la fase 4, con los empleados con nombre. Corregido en la entrega 2: ya no pide el PIN del encargado salvo con el interruptor apagado, y el motivo es de una lista fija («Dar cambio», «Error en un cobro», «Otro» con nota) |
| Aviso por tiempo en espera (antes decisión 7) | **Cada pase que no sale al enviar puede llevar «Avisar tras … min»**, de 1 a 180, en Gestión › Carta › Más › Pases; vacío, sin aviso | La mesa o la cuenta de barra con líneas en espera más de ese rato sale en rojo en la Sala, con «Segundos en espera desde hace 25 min». Solo en pantalla: el sonido y la impresión quedan para las fases 2 y 3 |
| Pases y si salen al enviar (antes decisión 6 y parte de la 7) | **Los gestiona el encargado en Gestión › Carta › Más › Pases** | Alta, nombre, orden, «Sale al enviar», baja y recuperación, con su apunte en el Registro. Ver [especificación](superpowers/specs/2026-10-15-gestion-pases-design.md) |
| Carta, mesas y zonas (antes decisiones 4 y 5) | **Las da de alta el encargado en Gestión**, desde el papel | No hay nada que importar de la carta; la carta y la sala iniciales de release salen de `carta-sala.json`. El inventario sí tiene una base preparada aparte: [decisión 14](#decisiones-cerradas) |
| ¿Cargar la base de inventario preparada aparte? (antes decisión 14) | **Solo los géneros, de una vez** (98 tras la revisión del titular, con coste 0, existencias 0 y sin mínimo); los escandallos, a mano y plato a plato; la carta que falta, la da de alta el titular en Gestión | Fase 5, entrega 5: [especificación](superpowers/specs/2026-11-25-fase5-inventario-5-carga-generos-design.md). Orden en el bar: importar, recuento y escandallos |
| ¿Impresora de cocina? | **Epson TM-U220IIB (142)**, de impacto | Aguanta el calor de cocina. Va por cable Ethernet. Ver [hardware](hardware.md) |

## Riesgos

| Riesgo | Impacto | Mitigación |
|---|---|---|
| Que el prototipo se interprete como producto terminado | Se instala y falla el primer día | Los drivers son `delay()`, la nube está aparcada (no hay servidor hoy). Ver [Diagnóstico](diseno/2026-10-09-terraza-tpv-design.md) §3 |
| El formato RRSIF se implementa mal | Cadena inválida, facturas rechazadas | Partir del XSD oficial, no deducirlo. Validar con el asesor antes de emitir |
| La apiKey de Comercia tarda o el DX4000 no admite la API | Sin cobro integrado con el datáfono | Desarrollo completo contra el sandbox de SumUp; mientras tanto, cobro en el datáfono y registro como "tarjeta (manual)" |
| Cobrar dos veces por un resultado desconocido del datáfono | Cargo duplicado al cliente | Intento guardado antes de llamar al proveedor; no se lanza otro mientras haya uno sin resolver ([ADR 0003](adr/0003-cobro-con-tarjeta.md)) |
| Cae el router o el Wi-Fi en pleno servicio | Comanderas e impresoras sin conexión | Router y Core en SAI; comanda en papel como procedimiento de emergencia |
| Dos camareros modifican la misma mesa | Platos duplicados o perdidos | UUID por línea generado en la comandera y versión por cuenta |
| La impresora de cocina no responde | La cocina no recibe comandas | Cola con reintentos, aviso en barra y reimpresión en la de barra |
| Una impresora no está en red el día de instalación | Fase 2 bloqueada | Diagnóstico previo e **IP fija** antes del día de instalar |
| El Core se apaga o se queda sin batería | Se para todo el servicio | Siempre enchufado y servicio en primer plano; banda de batería, apunte «Caja apagada» y arranque al encender (fase 7, entrega 3, instalada) |
| La web enseña un precio viejo o un plato que no hay | Un cliente pide algo que no es así | A los 15 minutos sin noticias la web deja de decir qué hay; Gestión avisa a los 10. La carta fija dice de qué día son sus precios |
| Un producto parece no llevar alérgenos porque nadie los ha puesto | Riesgo para un cliente alérgico | Sin «Alérgenos revisados», la web dice «Consúltanos», nunca una lista vacía |
| Se rompe, se pierde o se borra la tablet de la caja | Se pierde todo lo guardado en ella | Copia de seguridad cifrada que el propietario guarda fuera de la tablet, y aviso tras el Z a los 7 días ([fase 7](#estado-de-la-fase-7)) |
| `fallbackToDestructiveMigration()` en producción | **Borrado de datos** | Eliminado en la fase 0; migraciones explícitas |

## Rendimiento: qué importa

Con unos pocos usuarios, el servidor **no es el cuello de botella**. Lo son el
táctil de la tablet y los ~200 ms de la impresora. Optimizar el backend sería
medir lo que no importa.

| Interacción | Presupuesto |
|---|---|
| Abrir la pantalla de venta | < 300 ms |
| Añadir un producto al carrito | < 50 ms |
| Enviar una comanda desde la comandera hasta que el Core la confirma | < 500 ms |
| Ver en una comandera un cambio hecho en otra | < 1 s |
| Calcular el total con 30 líneas | < 10 ms |
| Enviar el ticket e imprimir | < 1,5 s |
| Cerrar la venta completa | < 2 s |

## Monitorización

Sin nube no hay servidor que vigile: los avisos son **locales**, en la propia caja
(fase 7, entrega 3). Lo de la nube queda aparcado (ver [fase 7](#estado-de-la-fase-7)).

**Avisos que merecen la pena** (indican pérdida de dinero o imposibilidad de
cobrar):

```
AVISO     Hace más de 7 días que no hay copia de seguridad (tras el Z)
AVISO     Descuadre de caja superior a 5 € en un turno
AVISO     Impresora inaccesible durante más de 15 minutos
AVISO     Intento de cobro con tarjeta sin resolver durante más de 10 minutos
AVISO     Caja desenchufada o con poca batería, con la caja abierta (fase 7, entrega 3)
```

Hechos con esas condiciones están solo el primero y el último. Los otros tres se ven sin límite de importe ni de
tiempo: el descuadre, al cerrar la caja; la impresora, en la Sala en cuanto falla; y el cobro sin resolver bloquea el cierre.

**Caja apagada.** El caso más grave y más frecuente en un TPV de un solo local es
**la tablet apagada y nadie lo sabe hasta que un cliente pide pagar.** Sin nube, no
hay latido que alerte fuera del bar: la entrega 3 de la fase 7 avisa en la propia
tablet antes de que se agote la batería y deja en el Registro «Caja apagada», con la
última señal y la hora de encendido. La alerta fuera del bar queda aparcada.

Ver [Diseño técnico](diseno/2026-10-09-terraza-tpv-design.md) §12, §15 y §16, que
describe la monitorización con nube que ya no se hará.
