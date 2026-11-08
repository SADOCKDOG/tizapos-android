# Fase 4, entrega 3: fichaje

Fecha: 2026-11-08. Tercera entrega de la fase 4 (caja y empleados) de `docs/planificacion.md`. Sigue a
`2026-11-06-fase4-caja-2-roles-permisos-design.md`.

## 1. Objetivo

Llevar el registro de jornada de los camareros (entrada y salida de cada día), dar de alta a los
temporales con fechas de vigencia, que el encargado corrija los olvidos con motivo y sin borrar nada, y
exportarlo para la gestoría o una inspección.

## 2. Decisiones

| # | Tema | Decisión |
|---|---|---|
| 1 | Dónde se ficha | Botón **Fichar** en la tablet, con nombre y PIN. El móvil no ficha |
| 2 | Tramos | **Varias entradas y salidas** por jornada; las horas del día son la suma de los tramos |
| 3 | Salida olvidada | El tramo queda **«Sin salida»** y lo corrige el encargado con motivo. No se inventan horas |
| 4 | Temporales | Fechas **desde / hasta** en la ficha; fuera de ellas no aparece ni ficha |
| 5 | Exportación | **Imprimir** un resumen y **guardar un CSV** en Descargas |
| 6 | Fichar y trabajar | Independientes. Entrar en la tablet sin entrada fichada muestra un **aviso**, no bloquea |
| 7 | Encargado | **No ficha** (es el titular) |
| 8 | Correcciones | **Tramos con versiones**: corregir crea una versión nueva y la anterior queda sustituida |
| 9 | Esquema | De la versión 9 a la 10, con una migración que no borra nada |
| 10 | Comanderas | No cambian |

## 3. Fichar en la tablet

- En «¿Quién eres?» hay un botón **Fichar**, aparte de Entrar. También en la Sala, en el menú del
  nombre (**PACO ▾ › Fichar**).
- Sale la lista de quien puede fichar: camareros activos y dentro de su vigencia (§4). El encargado no
  sale.
- Se elige el nombre y se escribe el PIN (el mismo de la tablet y del móvil). Si no tiene un tramo
  abierto, el botón dice **Fichar entrada**; si lo tiene, **Fichar salida · desde las 12:03**.
- Al confirmar se ve «Entrada fichada a las 12:03 · PACO» unos segundos y se vuelve a donde estaba.
- **Fichar no abre la sesión** de la tablet: se puede fichar y luego entrar, o al revés.
- **Salida pendiente de otra jornada:** al fichar la entrada avisa «Tu salida del 07/11 quedó sin fichar:
  díselo al encargado», y deja fichar la nueva entrada. El tramo viejo sigue «Sin salida».
- **Aviso al entrar:** si un camarero entra en la tablet sin un tramo abierto, sale «No has fichado la
  entrada» con **Fichar ahora** y **Seguir sin fichar**. No bloquea. En el móvil no hay aviso.
- Los fallos de PIN usan el bloqueo que ya existe y quedan en el Registro. Fichar no necesita permiso de
  rol.
- La hora es la de la tablet en ese momento. Si la tablet tiene el aviso de reloj activo, el tramo lo
  guarda, como las ventas.
- Un tramo pertenece a la **jornada de negocio de su entrada** (hora de inicio de jornada, 06:00 por
  defecto): un tramo de 20:00 a 02:00 es de la jornada en la que empezó.

## 4. Vigencia y alta de temporales

- La ficha del empleado (Gestión › Personal) gana **Desde** (por defecto hoy) y **Hasta** (opcional;
  vacío = indefinido).
- **Alta rápida de un temporal:** nombre, PIN y Hasta, con atajos «Solo hoy», «Fin de semana» y
  «Elegir fecha».
- La vigencia se cuenta por **jornada de negocio**: «hasta el 08/11» trabaja hasta el inicio de la
  jornada del 09/11.
- **Fuera de su vigencia:** no sale en «¿Quién eres?», ni en Fichar, ni en la lista del móvil; si tenía
  sesión en la tablet o en el móvil, la pierde, como con una baja. Un tramo que deje abierto queda
  «Sin salida».
- El encargado puede cambiar Desde y Hasta cuando quiera; cada cambio va al Registro con el antes y el
  después.
- La lista de Personal muestra el estado: «Indefinido», «Hasta el 08/11», «Vencido el 01/11». Los
  vencidos van al final y se pueden ocultar; no se borran.
- Los empleados que ya existen quedan **desde el día de la migración, indefinidos**. La baja de la
  entrega 2 no cambia y es independiente de la vigencia.

## 5. Correcciones del encargado

- **Gestión › Fichajes** (pestaña nueva, solo encargado): empleado y día o rango de jornadas; tramos con
  entrada, salida («Sin salida» destacado), duración y total del día.
- Acciones sobre un tramo:
  - **Corregir** la entrada y/o la salida (también poner la salida que falta).
  - **Anular** un tramo fichado por error: queda tachado y no suma.
  - **Añadir tramo** para quien olvidó fichar: queda marcado «añadido por el encargado».
- Siempre con **motivo** de una lista fija: «Olvidó fichar», «Fichó a otra hora», «Fichaje por error»,
  «Otro» (nota obligatoria).
- Corregir o anular **crea una versión nueva** del tramo, con el motivo, quién y cuándo; la anterior queda
  guardada como sustituida. En pantalla se ve la vigente con la marca «corregido», y al tocarla, su
  historial.
- **Comprobaciones:** la salida es posterior a la entrada; los tramos vigentes de un empleado no se
  solapan; no hay horas futuras. Si no cuadra, no se guarda y se dice por qué.
- Cada corrección, anulación o tramo añadido va también al Registro. El camarero no corrige nada.

## 6. Exportación

Gestión › Fichajes › **Exportar**: un empleado o todos, y un mes o un rango de jornadas.

- **Imprimir** en la impresora de caja: por empleado y jornada, los tramos con su entrada y su salida,
  el total del día y del periodo, y las marcas «corregido», «añadido», «anulado» y «sin salida».
- **Guardar CSV** en la carpeta **Descargas** de la tablet (`fichajes_2026-11.csv` o
  `fichajes_2026-11-01_2026-11-30.csv`), separado por punto y coma, en UTF-8 con BOM. Una fila por tramo
  vigente o anulado: empleado, jornada, entrada, salida, minutos, estado, y si hubo corrección, la entrada
  y la salida originales, el motivo, la nota, quién y cuándo.
- Cada exportación va al Registro.

## 7. Datos

Esquema de Room de la versión 9 a la 10, con una migración que no borra nada:
- `employees`: columnas `valid_from` (fecha) y `valid_to` (fecha, opcional). Las filas existentes quedan
  con `valid_from` = fecha de la migración y `valid_to` vacío.
- Tabla nueva `work_periods`: `id`, empleado, jornada de negocio, entrada, salida (vacía si está abierto),
  origen (fichado / añadido), aviso de reloj, `replaces_id`, `superseded`, estado (vigente / anulado),
  motivo, nota, quién y cuándo de la corrección.
- La única escritura sobre una fila existente es rellenar la salida de un tramo abierto y marcar
  `superseded` al sustituirlo. Todo lo demás son filas nuevas.
- Los motivos son una lista fija de la app.
- Los fichajes no se borran nunca: cubre la conservación de 4 años (RD-ley 8/2019; referencia a
  comprobar en el BOE, anotada en el runbook).

## 8. Casos raros

| Caso | Qué pasa |
|---|---|
| Fichar la entrada con un tramo abierto de otra jornada | Avisa de la salida pendiente; abre el tramo nuevo; el viejo sigue «Sin salida» |
| Fichar dos veces seguidas por error | La segunda es la salida (tramo de segundos); el encargado lo anula si hace falta |
| Temporal que vence con un tramo abierto | Pierde la sesión; el tramo queda «Sin salida» |
| Empleado dado de baja | No ficha; sus tramos se conservan y se exportan |
| Tablet reiniciada con tramos abiertos | Siguen abiertos; se puede fichar la salida |
| Hora de la tablet cambiada | El tramo guarda el aviso de reloj; el encargado lo revisa |

## 9. Pruebas

### 9.1 Automáticas

- Fichar entrada y salida; varios tramos en una jornada; tramo que cruza la medianoche y la jornada.
- Salida pendiente de otra jornada; sin solapes; sin horas futuras.
- Vigencia por jornada de negocio: aparece, desaparece, pierde la sesión.
- Correcciones, anulaciones y tramos añadidos: versiones, historial, motivo obligatorio con «Otro».
- Totales por día y por periodo, sin contar los anulados ni los sustituidos.
- CSV: columnas, separador, BOM, tildes; impresión del resumen.
- Migración 9 → 10 sobre una base con empleados y ventas, sin perder datos.
- Pantallas: Fichar, aviso al entrar, alta rápida de temporal, Gestión › Fichajes.

### 9.2 En el bar

Con la caja de pruebas y su impresora. **Imprime** el resumen; no abre el cajón.

| # | Prueba |
|---|---|
| 1 | Fichar entrada y salida de un camarero; aviso al entrar sin fichar |
| 2 | Alta rápida de un temporal «Solo hoy»; ficha; al día siguiente no aparece |
| 3 | Salida olvidada: aviso al fichar la entrada siguiente y corrección del encargado con motivo |
| 4 | Anular un tramo y añadir uno; historial visible |
| 5 | Exportar: resumen impreso y CSV en Descargas, abierto en el portátil |
| 6 | Instalar encima de una caja con esquema 9: empleados, ventas y Z intactos |

## 10. Documentación

- `docs/modelo-datos.md`: columnas y tabla nuevas.
- `docs/runbook.md`: fichar, temporales, corregir, exportar y conservación.
- `docs/funciones.md`: fichaje.
- `docs/planificacion.md`: estado de la fase 4.
