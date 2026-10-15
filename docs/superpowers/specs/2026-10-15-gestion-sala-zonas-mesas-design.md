# Gestión › Sala: alta y edición de zonas y mesas

| | |
|---|---|
| **Fecha** | 2026-10-15 |
| **Estado** | Propuesta; pendiente de revisión del documento |
| **Entregable** | El encargado da de alta, edita, ordena, da de baja y recupera zonas y mesas desde Gestión, sin perder histórico |
| **Depende de** | Formatos maestros, bajas y trazabilidad (`2026-10-14-formatos-maestros-bajas-trazabilidad-design.md`), rama `feat/gestion-carta` (PR #1) |
| **Rama** | `feat/gestion-sala`, sacada de `feat/gestion-carta` |

## 1. Objetivo y principios

Los datos del bar solo existen en papel; el dueño los da de alta a mano. La
carta ya se gestiona desde Gestión, pero las zonas y las mesas no tienen
pantalla. Es lo que más falta para usar la app en el bar.

Rigen los principios de la especificación anterior (§1):

- **Datos maestros editables desde Gestión**, referenciados por id.
- **Nada se borra; se da de baja.** La fila queda inactiva y se puede
  recuperar. Sigue prohibido en `data/db` usar `@Delete`, `@Query("DELETE` y
  `OnConflictStrategy.REPLACE` (salvo `OutboxDao.kt`).
- **El histórico no cambia.** Editar o dar de baja una zona o una mesa no
  altera cuentas cobradas, ventas, tickets ni el Registro (§5).
- `domain/` y `application/` no llevan Android, Hilt ni Room.

Decisiones tomadas con el usuario:

| Pregunta | Decisión |
|---|---|
| Colocación de las mesas | Rejilla ordenada, como la Sala actual; sin plano libre |
| Zona de barra | Una sola y fija: se cambia el nombre y el orden, no se da de baja |
| Alta de mesas | De una en una y en serie (prefijo + desde/hasta + plazas) |

## 2. Lo que ya está bien y no se toca

- Las tablas `dining_areas` y `tables` ya tienen nombre, orden y `is_active`;
  `dining_areas.has_tables` distingue Barra.
- La Sala observa la base de datos: los cambios se ven sin reiniciar.
- `CatalogDao.table(id)` no filtra por activas: una cuenta antigua sigue
  encontrando su mesa aunque esté de baja.
- Ventas y tickets emitidos no guardan la mesa; el ticket impreso no la
  muestra.

## 3. Modelo y reglas (`domain/sala`)

### 3.1 Zonas

- Nombre recortado, no vacío, máximo 20 caracteres.
- Único entre las zonas activas, comparando con `normalizar` (minúsculas, sin
  tildes, espacios colapsados), igual que en la carta.
- Orden: subir y bajar entre las zonas activas. El orden es el de las pestañas
  de la Sala.
- **Barra** (la única zona con `has_tables = false`): se le cambia el nombre y
  el orden; nunca se da de baja. Si al arrancar no hay ninguna zona sin mesas
  activa, `DatosDeReferencia` crea «Barra» (id `barra`) al final del orden.
- Las zonas nuevas siempre tienen mesas (`has_tables = true`).
- **Baja de zona:** bloqueada si tiene mesas activas: «La zona Terraza tiene 6
  mesas activas. Dalas de baja o muévelas antes». Bloqueada siempre en Barra.
- **Recuperar zona:** rechazado si otra zona activa tiene el mismo nombre
  normalizado. Vuelve al final del orden.

### 3.2 Mesas

- Nombre recortado, no vacío, máximo 8 caracteres (cabe en la tarjeta).
- Único entre las mesas activas **de todo el local**, con `normalizar`: el
  camarero dice «la T4» sin nombrar la zona.
- Plazas: entero de 1 a 99.
- Zona: una zona activa con mesas. Mover de zona la pone al final de la zona
  de destino.
- Orden: subir y bajar dentro de su zona.
- **Baja de mesa:** bloqueada si tiene una cuenta abierta (pendiente de cobro,
  con o sin precuenta): «La mesa T4 tiene una cuenta abierta. Cóbrala o
  anúlala antes».
- **Cambiar nombre, plazas o zona con una cuenta abierta:** permitido. La
  cuenta apunta a la mesa por id; su nombre guardado se actualiza (§5).
- **Recuperar mesa:** rechazado si otra mesa activa tiene el mismo nombre, o si
  su zona está de baja («Recupera antes la zona Interior»). Vuelve al final de
  su zona.

### 3.3 Alta en serie

- Datos: prefijo (puede ir vacío), desde, hasta, plazas y zona.
- Genera `prefijo + n` para cada `n` de desde a hasta, sin ceros a la
  izquierda: «T», 1–10 → T1…T10.
- `desde ≥ 0`, `hasta ≥ desde`, como máximo 50 mesas por serie, y cada nombre
  cumple §3.2.
- Si algún nombre choca con una mesa activa, no se crea ninguna y el aviso
  lista los que chocan: «Ya existen T3, T4».
- Las mesas nuevas van al final de la zona, en el orden de la serie.

Las reglas son funciones puras en `domain/sala` (errores con `ErrorCampo`,
bloqueos con texto), como `domain/carta`.

## 4. Casos de uso (`application/gestion/EdicionSala.kt`)

Mismo patrón que `EdicionCarta.kt`: cada caso exige la sesión de encargado
(`exigirEncargado(sesion, "cambiar la sala")`), comprueba las reglas, guarda y
audita en la misma transacción.

| Caso | Evento del Registro |
|---|---|
| `GuardarZona` (alta y cambio de nombre) | `AREA_CREATED` / `AREA_UPDATED` |
| `OrdenarZona` (subir/bajar) | `AREA_REORDERED` |
| `BajaZona` / `RecuperarZona` | `AREA_DEACTIVATED` / `AREA_REACTIVATED` |
| `GuardarMesa` (alta y cambios) | `TABLE_CREATED` / `TABLE_UPDATED` |
| `CrearSerieMesas` | un `TABLE_CREATED` por mesa |
| `OrdenarMesa` (subir/bajar) | `TABLE_REORDERED` |
| `BajaMesa` / `RecuperarMesa` | `TABLE_DEACTIVATED` / `TABLE_REACTIVATED` |

- `TipoEntidad` gana `ZONA = "dining_area"` y `MESA = "table"`.
- El detalle de cada evento guarda los nombres (y plazas y zona) de antes y de
  después en texto, para que el Registro no dependa del estado actual.
- Nuevo puerto `GestionSalaRepository` (observar zonas y mesas, activas y de
  baja; insertar; actualizar). Implementación Room con `@Insert` sin
  `REPLACE` y `@Update`.
- El Registro (`RegistroViewModel`) muestra textos legibles: «Zona nueva»,
  «Mesa cambiada», «Mesa dada de baja»…

## 5. Histórico: el nombre de la mesa queda guardado en la cuenta

Hoy la lista de Tickets compone «Mesa I3» con el nombre **actual** de la mesa
(`ConsultarTickets.kt`, `catalogo.mesa(cuenta.mesaId)?.nombre`). Renombrar I3
a T1 cambiaría los tickets de ayer. Se corrige así:

- **Migración 3 → 4:** `orders` gana `table_name TEXT` (nulo en barra). La
  migración la rellena con el nombre actual de su mesa, que hasta hoy nunca
  ha cambiado.
- **Al abrir una cuenta de mesa** se copia el nombre de la mesa.
- **Al renombrar una mesa**, en la misma transacción se actualiza
  `table_name` solo en sus cuentas abiertas. Las cobradas o anuladas no se
  tocan nunca.
- **Tickets** usa `table_name` y deja de consultar la mesa.
- `dondeEstan` (textos de bloqueo de la carta) puede seguir con el nombre
  actual: habla de cuentas abiertas.
- Las zonas no necesitan copia: ninguna vista de histórico muestra la zona.
- Mover una mesa de zona no cambia `orders.area_id` de cuentas cerradas; en
  las abiertas se actualiza también, para que la Sala la muestre en su zona
  nueva.

## 6. Interfaz (Gestión › Sala)

- Nueva pestaña **«Sala»** entre «Carta» y «Calendario».
- **Columna izquierda: zonas activas** en su orden; Barra con la marca
  «fija». Botones: «Nueva zona», «Cambiar nombre», «Subir», «Bajar», «Dar de
  baja» (desactivado en Barra). Debajo, plegado, «Dadas de baja» con
  «Recuperar».
- **Derecha: mesas de la zona elegida** en rejilla, como la Sala. Botones
  «Nueva mesa» y «Nueva serie». Al tocar una mesa, diálogo con nombre,
  plazas y zona, y acciones «Subir», «Bajar», «Dar de baja». Debajo,
  plegado, «Mesas dadas de baja» con «Recuperar».
- Con Barra elegida no hay rejilla: un texto explica que sus cuentas van por
  nombre de cliente.
- Los diálogos siguen los de Gestión › Carta: errores bajo el campo, bloqueos
  antes de confirmar, aviso de éxito con tipo y nombre («Mesa T4 dada de
  baja»).

## 7. Pruebas

- **Dominio:** validación de nombres y plazas, unicidad normalizada, reglas
  de baja y recuperación, generación de la serie (límites, prefijo vacío,
  choques).
- **Casos de uso** con dobles: sesión exigida, auditoría en la misma
  transacción, bloqueo por cuenta abierta, Barra no se da de baja, el
  renombrado actualiza `table_name` solo en cuentas abiertas.
- **Room (Robolectric):** DAO nuevo y migración 3 → 4 (rellena `table_name`,
  barra queda nula).
- **Histórico:** cobrar una cuenta en T4, renombrar T4 a T9 y comprobar que
  Tickets sigue mostrando «Mesa T4».
- **Tablet:** alta de una serie, renombrar, mover de zona, intento de baja de
  una mesa con cuenta abierta, Tickets con el nombre antiguo y el Registro.

## 8. Fuera de esta entrega

- Plano libre con posiciones.
- Varias barras.
- Unir o dividir mesas.
- Emisor real del ticket (bloqueante de release aparte).
