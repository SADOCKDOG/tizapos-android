# Formatos maestros, bajas con vínculos y trazabilidad de las ventas

| | |
|---|---|
| **Fecha** | 2026-10-14 |
| **Estado** | Propuesta; pendiente de revisión del documento |
| **Entregable** | Los nombres de formato salen de una lista maestra que el encargado gestiona; nada se da de baja si sigue vinculado a algo vivo; cada línea de cuenta y de venta guarda la familia y el maestro con que se vendió |
| **Depende de** | Gestión de la carta (`2026-10-11-gestion-carta-franjas-agotados-design.md`), rama `feat/gestion-carta` |

## 1. Objetivo y principios

Tres peticiones del dueño, revisadas contra el código y contra las fases 2–6:

1. **Nombres de formato maestros.** El nombre de un formato (Tapa, Media
   Ración, Plato, Caña…) se elige de una lista cerrada que el encargado
   gestiona desde Gestión: alta, cambiar nombre, orden, baja y recuperar.
2. **Bajas con vínculos.** Nada se da de baja mientras esté vinculado a algo
   vivo (una cuenta pendiente de cobro, platos activos…). La aplicación dice
   qué lo impide.
3. **Aviso de coste superior al precio** en la ficha del plato.

Principios que rigen esta entrega y las siguientes:

- **Datos maestros editables desde Gestión.** Todo valor que se repite es un
  maestro con id; los demás registros apuntan a su id, no a un texto libre.
- **Nada se borra; se da de baja.** «Eliminar» en la interfaz es una baja: el
  elemento desaparece de la carta, la Sala y los desplegables, la fila se queda
  y se puede recuperar. Sigue en vigor la prohibición de `@Delete`,
  `@Query("DELETE` y `REPLACE` en `data/db` (salvo `OutboxDao.kt`).
- **El histórico no cambia.** Lo emitido (ventas, tickets) guarda copia de lo
  que se vendió y no se reescribe al cambiar la carta (inalterabilidad, LGT
  art. 29.2.j; RD 1619/2012).
- **Coherencia de la configuración viva.** Un elemento activo no puede colgar
  de otro de baja.

## 2. Lo que ya está bien y no se toca

- `order_lines` y `sale_lines` copian nombre, nombre del formato, precio,
  coste e IVA. Cambiar la carta no altera ningún ticket.
- Quitar un formato de un plato lo deja `is_active = 0`; platos y familias se
  dan de baja con marca.
- Los ids son únicos y no se reutilizan (servirán para el Core Windows).

## 3. Formatos maestros

### 3.1 Modelo

Dominio (`domain/carta`):

```kotlin
data class NombreFormato(val id: String, val nombre: String, val orden: Int, val activo: Boolean = true)
```

`Formato` gana `nombreId: String`; `Formato.nombre` se mantiene como el nombre
vigente del maestro (lo usan la Sala, la comanda y las líneas).

`BorradorFormato(id, nombreId, precio, coste)`: el formulario ya no lleva
texto, lleva el id del maestro elegido.

Reglas (en el dominio):

- El maestro elegido existe y está activo. Error en `formato.$i.nombre`:
  «elige un nombre de formato».
- Un plato no repite maestro: dos formatos «Tapa» en el mismo plato es error
  (`formato.$i.nombre`: «este formato ya está en el plato»).
- Nombres de maestro: no en blanco, máx. 30 caracteres, y **únicos entre los
  activos** comparando sin mayúsculas, sin tildes y sin espacios sobrantes
  («Racion» choca con «Ración»).
- Las mismas comprobaciones de unicidad pasan a las **familias activas**.

### 3.2 Base de datos (migración 2 → 3)

```sql
CREATE TABLE format_names (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL,
                           sort_order INTEGER NOT NULL, is_active INTEGER NOT NULL);
ALTER TABLE product_formats ADD COLUMN format_name_id TEXT NOT NULL DEFAULT '';
```

`product_formats.name` se conserva como **copia** del nombre del maestro, para
que `CatalogDao` y la Sala sigan leyendo igual. El repositorio la mantiene: al
guardar un plato y al cambiar el nombre de un maestro (actualiza todos los
formatos con ese `format_name_id` en la misma transacción). La fuente de
verdad es `format_names`.

La migración, con los datos reales de la tablet:

1. Crea los maestros Tapa (1), Media Ración (2) y Plato (3).
2. Por cada nombre distinto de `product_formats.name` (comparado sin
   mayúsculas ni espacios sobrantes) que no sea uno de esos tres, crea un
   maestro con ese nombre tal cual, ordenados alfabéticamente desde el 4.
   Id: `lower(hex(randomblob(16)))`.
3. Rellena `product_formats.format_name_id` de cada formato, activos e
   inactivos, con su maestro. Ningún formato queda con `''`.
4. No cambia ningún nombre, precio ni coste.

Prueba en `MigracionTest`: base v2 con formatos «Ración», «tapa», «Caña» →
maestros Tapa, Media Ración, Plato, Caña, Ración; el formato «tapa» apunta al
maestro Tapa; ningún `format_name_id` vacío.

### 3.3 Semilla y `carta-sala.json`

La carga (`CargaCarta`, `DatosDeReferencia`) sigue leyendo el nombre del
formato como texto y lo resuelve contra los maestros: si existe uno activo con
ese nombre (comparación normalizada) lo usa; si no, lo crea. La semilla incluye
Tapa, Media Ración y Plato. El formato del JSON no cambia.

### 3.4 Casos de uso (`application/gestion`)

`GuardarNombreFormato(id?, nombre)`, `MoverNombreFormato(id, arriba)`,
`DarDeBajaNombreFormato(id)`, `RecuperarNombreFormato(id)`. Todos con PIN de
encargado (`exigirEncargado`), en transacción y con auditoría:

| Evento | `TipoEvento` | Datos |
|---|---|---|
| Alta | `FORMAT_NAME_CREATED` | despues |
| Cambio de nombre u orden | `FORMAT_NAME_UPDATED` | antes, despues, platos afectados |
| Baja | `FORMAT_NAME_DEACTIVATED` | nombre |
| Recuperación | `FORMAT_NAME_REACTIVATED` | nombre |

`TipoEntidad.NOMBRE_FORMATO = "format_name"`. El Registro los muestra como
«Formato creado», «Formato cambiado»…

Puerto nuevo en `GestionCartaRepository`: `nombresFormato()`,
`guardarNombreFormato(n)`, `activarNombreFormato(id, activo)`. `CartaGestion`
incluye la lista.

### 3.5 Interfaz

- **Gestión › Carta**, columna Familias, debajo de «+ Nueva familia»: botón
  **«Formatos»**. Abre un diálogo con la lista de maestros en su orden: nombre,
  «(de baja)» en gris si lo está, ↑, «Cambiar nombre», «Dar de baja» o
  «Recuperar»; al final, «+ Nuevo formato».
- **Ficha del plato**: el campo «Nombre» de cada formato pasa a ser un
  desplegable con los maestros activos. Un plato nuevo empieza con un formato
  «Plato» (el maestro, por id). «Añadir formato» propone el primer maestro
  activo que el plato aún no tenga.
- Si un plato existente (de baja) tiene un formato cuyo maestro está de baja,
  el desplegable lo muestra como «Tapa (de baja)» y obliga a elegir otro para
  guardar.

## 4. Bajas con vínculos

### 4.1 Reglas

Una baja o un cambio que deje algo vivo colgando de algo inactivo se
rechaza con `ErrorCuenta.EnUso(que, vinculos: List<String>)`, y la pantalla
muestra el mensaje con la lista: «No se puede dar de baja «Croquetas»: está en
la cuenta abierta de la mesa I1. Cóbrala o anula esas líneas antes».

| Acción | Se rechaza si… |
|---|---|
| Dar de baja un **plato** | tiene líneas vivas (no anuladas) en una cuenta `ABIERTA` o `PRECUENTA` · *calendario: ver §4.2* |
| **Quitar un formato** de un plato (al guardar la ficha) | ese formato tiene líneas vivas en una cuenta abierta |
| Dar de baja una **familia** | tiene platos activos (hay que darlos de baja antes, y cada uno pasa su propia regla) |
| Dar de baja un **maestro de formato** | lo usa algún formato activo de un plato activo |
| **Crear un plato**, o pasar un plato activo a otra familia | la familia de destino está de baja |
| **Recuperar un plato** | su familia está de baja, o el maestro de algún formato activo está de baja |
| Recuperar una familia o un maestro | solo si otro activo ya tiene el mismo nombre |

Cambiar el precio, el nombre o la familia de un plato que está en una cuenta
abierta **sí se permite**: las líneas ya llevan su copia.

La comprobación vive en el dominio como función pura que recibe los datos
(`domain/carta/Vinculos.kt`) y el caso de uso le pasa lo que lee de los
repositorios dentro de la misma transacción. Nuevo en `CuentaRepository` (o
puerto equivalente): `lineasVivasAbiertasDe(productoId | formatoId)` que
devuelve cuenta y mesa o barra.

En la interfaz, una familia de baja ya no muestra «+ Nuevo plato».

### 4.2 El calendario: no bloquea (decidido)

En nuestro modelo el calendario parte de **la carta entera** y solo guarda
excepciones (`slot_unavailable`): un plato activo se ofrece en todas las
franjas salvo donde se haya quitado. Bloquear la baja por el calendario
obligaría a quitar el plato a mano de cada franja sin proteger ningún dato.

**Decisión del dueño (2026-10-14):** la baja no se bloquea por el calendario.
La confirmación de la baja dice en qué franjas se ofrece ahora (§6). La regla
del calendario se revisará cuando se valide ese módulo.

## 5. Trazabilidad de las líneas (familia y maestro)

Hoy las líneas no guardan la familia ni el maestro. El informe Z de la fase 4
agrupa por familia y, sin copia, mover un plato de familia falsearía las ventas
pasadas.

Migración 2 → 3, en la misma:

```sql
ALTER TABLE order_lines ADD COLUMN family_id TEXT;
ALTER TABLE order_lines ADD COLUMN family_name_snapshot TEXT;
ALTER TABLE order_lines ADD COLUMN format_name_id TEXT;
ALTER TABLE sale_lines  ADD COLUMN family_id TEXT;
ALTER TABLE sale_lines  ADD COLUMN family_name_snapshot TEXT;
ALTER TABLE sale_lines  ADD COLUMN format_name_id TEXT;
```

- Las líneas nuevas los rellenan siempre al crearse (`LineaCuenta`) y se copian
  a la venta al cobrar (`LineaVenta`).
- Las líneas de **cuentas abiertas** (`ABIERTA`, `PRECUENTA`) se rellenan en la
  migración con la familia y el maestro actuales: aún no son documento
  emitido.
- Las líneas de **cuentas cerradas y de ventas** se quedan a `NULL`. Son
  registro fiscal emitido y no se reescriben; además no se puede asegurar qué
  familia tenía el plato en ese momento. Los informes mostrarán esas ventas como
  «Sin familia (anterior al 14/10/2026)».

## 6. Diálogos de Gestión › Carta

Hoy la baja de un plato o una familia es inmediata, sin confirmación; los
errores salen en un aviso inferior que desaparece solo; y la ficha del plato se
cierra **perdiendo los cambios** si se toca fuera del diálogo o se pulsa Atrás
(`onDismissRequest = vm::cerrarFicha`). Se unifica así:

| Situación | Diálogo | Botones |
|---|---|---|
| Dar de baja un plato, una familia o un formato maestro | **«¿Dar de baja «Croquetas»?»** Deja de verse en la Sala y en la carta. Las ventas y tickets anteriores no cambian. Se puede recuperar. Para un plato: «Se ofrece ahora en Comidas y Cenas». Para un maestro: «No lo usa ningún plato activo» | **Cancelar** (a la izquierda) · **Dar de baja** (en rojo) |
| La baja o el guardado choca con un vínculo (§4.1) | **«No se puede dar de baja «Croquetas»»** con la lista de lo que lo impide y qué hacer: «Está en la cuenta abierta de la mesa I1 (2 líneas). Cóbrala o anula esas líneas antes». No desaparece solo | **Entendido** |
| Cancelar, Atrás o tocar fuera de una ficha **con cambios sin guardar** (plato, familia, maestro) | **«¿Descartar los cambios?»** Lo que has cambiado en «Croquetas» se perderá | **Seguir editando** · **Descartar** |
| Lo mismo **sin cambios** | Se cierra sin preguntar | — |
| Cambiar el nombre de un maestro que usan platos | **«¿Cambiar «Plato» por «Ración»?»** Cambiará en 12 platos de la carta y en la Sala. Los tickets ya emitidos no cambian | **Cancelar** · **Cambiar** |
| Guardar, dar de baja, recuperar con éxito | Aviso inferior breve: «Plato «Croquetas» guardado», «Familia «Bebidas» dada de baja», «Formato «Caña» recuperado» | — |
| Recuperar, marcar agotado, «Ya hay otra vez» | Sin confirmación: son reversibles y el agotado se usa en pleno servicio | — |
| Quitar un formato dentro de la ficha | Sin confirmación: no se aplica hasta «Guardar», y ahí pasa la regla de vínculos | — |

Criterios:

- **«Dar de baja», no «Eliminar».** Nada se elimina; el texto dice lo que
  pasa de verdad y que se puede recuperar.
- La acción peligrosa va a la derecha y en rojo; «Cancelar» es la otra opción
  y el diálogo no se cierra tocando fuera.
- Un bloqueo es un diálogo, no un aviso que se va: hay que leerlo y saber qué
  hacer.
- Los diálogos son componentes comunes en `ui/core/gestion`
  (`ConfirmarBaja`, `NoSePuede`, `DescartarCambios`) para reutilizarlos en el
  calendario y en los módulos siguientes. La ficha de la franja del calendario
  tiene el mismo fallo de cerrar sin preguntar y se corrige con el mismo
  componente.
- El ViewModel decide si hay cambios comparando el borrador con el original.

## 7. Aviso de coste superior al precio

En la validación del formato, si coste > precio, se devuelve un **aviso**, no
un error: el texto «El coste supera el precio de venta» aparece bajo el campo
Coste en color de advertencia y se puede guardar (hay ventas a pérdida
legítimas: promociones, producto gancho). El dominio separa `errores` (impiden
guardar) de `avisos` (se muestran). Al guardar con aviso, el evento de
auditoría lo anota (`"aviso": "coste>precio formato Tapa"`).

## 8. Pruebas

- **Dominio:** validación de maestros (blanco, longitud, duplicado normalizado),
  formato con maestro de baja, maestro repetido en un plato, aviso de coste,
  cada fila de la tabla de §4.1 a favor y en contra.
- **Aplicación (con `Escenario`):** cada caso de uso de maestros con PIN y sin
  él, auditoría escrita; baja de plato con cuenta abierta rechazada y
  aceptada tras cobrar; quitar formato en uso; familia con platos activos;
  recuperar plato con familia de baja; cambio de nombre de maestro que cambia
  el nombre en la Sala pero no en un ticket ya emitido; línea nueva con familia
  y maestro copiados hasta la venta.
- **ViewModel:** hay cambios / no hay cambios en la ficha; la baja pide
  confirmación antes de llamar al caso de uso; un `EnUso` abre el diálogo de
  bloqueo con sus vínculos.
- **Datos:** `MigracionTest` 2 → 3 (§3.2 y relleno de cuentas abiertas; ventas
  a `NULL`); repositorio Room que sincroniza `product_formats.name`.
- **Comprobación de la regla de borrado:** `grep` en `data/db` sin `@Delete`,
  `DELETE` ni `REPLACE`.
- **Tablet:** sin borrar datos; la migración corre sobre los datos reales de la
  versión debug. Se prueban los flujos de §3.5 y §4.1 a mano.

## 9. Fuera de esta entrega

| Qué | Dónde |
|---|---|
| Historial de precios con fecha de vigencia (hoy queda solo en la auditoría) | Fase 5, junto a las versiones fechadas del escandallo |
| Artículo de inventario separado del plato | Fase 5 |
| Informes por familia y por formato (Z) | Fase 4; usarán las columnas de §5 |
| Otros maestros (notas rápidas, puestos, motivos de anulación) editables | Se aplica el mismo principio cuando se aborde cada uno |
