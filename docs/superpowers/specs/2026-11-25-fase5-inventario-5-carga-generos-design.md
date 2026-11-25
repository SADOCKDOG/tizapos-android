# Fase 5, entrega 5: carga de los géneros desde la base preparada aparte

Fecha: 2026-11-25. Estado: revisado por un constructor; pendiente de aprobar por el titular. Resuelve la [decisión abierta 14](../../planificacion.md#decisiones-abiertas).

## 1. Intención

El titular quiere **empezar a contar el stock real y que las ventas descuenten**. La fase 5 ya tiene todo lo
necesario para guardarlo (géneros, recuentos, escandallos y avisos), pero hoy cada género se da de alta a mano,
uno a uno, en Gestión › Stock. El titular preparó aparte, en `C:\BARLATERRAZA\inventario-la-terraza.sqlite`
(fuera del repositorio), una base con 111 géneros sacados de la carta actual, y la auditoría la dio por
«integrable con cambios».

Esta entrega **carga los géneros de una vez** en la tablet. Lo demás sigue el camino que ya existe:

1. Importar los géneros (esta entrega).
2. Hacer un recuento con la función de recuentos de la fase 5 (entrega 3): fija las existencias reales.
3. Apuntar los escandallos en Gestión a medida que el titular mide cada plato: desde ese momento las ventas de
   ese formato descuentan.

El orden importa: un género con existencias 0, **sin mínimo y sin escandallo, no da aviso**
(`avisosDeStock`, fase 5, entrega 4). Importar a 0 y hacer el recuento antes de los escandallos evita la
avalancha de avisos de «Sin existencias».

## 2. Objetivos, no objetivos y lo que sería un fracaso

**Objetivos**
- Dar de alta en la tablet real los géneros revisados (98) con un botón, con vista previa y confirmación.
- Que cada alta quede igual que una hecha a mano: mismo caso de uso, mismo apunte en el Registro y mismo
  movimiento `INICIAL`.
- Poder repetir la importación sin duplicar ni pisar nada.

**No objetivos** (fuera de esta entrega)
- Escandallos: se apuntan a mano en Gestión cuando se midan (decisión del titular, opción C).
- Costes, mínimos y existencias: el coste entra a 0 y luego llega con las entradas de albarán o editando el
  género; las existencias, con el recuento; los mínimos, a mano.
- La carta que falta en la tablet (39 platos y 55 formatos de la carta impresa): la da de alta el titular en
  Gestión › Carta cuando quiera; son decisiones de negocio (precio, IVA, puesto y pase).
- Categoría, origen, estado, marca, proveedor y observaciones de la base: el TPV no los guarda.
- Cambiar géneros que ya existen, exportar o sincronizar con la base.

**Sería un fracaso aunque funcione**
- Que salten avisos masivos de «Sin existencias» o propuestas de agotado al importar.
- Que un género entre duplicado o con una unidad equivocada (la unidad no se cambia tras el alta).
- Que los datos del bar acaben en git.

## 3. Restricciones

- Esquema de base sin cambios (sigue en `version = 17`). Sin dependencias nuevas.
- Solo el encargado importa (la misma regla que dar de alta un género: `exigirEncargado`).
- Va en la release y en la app de pruebas: la tablet real la necesita.
- Los datos del negocio (nombres de los géneros y la revisión del titular) viven en `PRIVATE/`, nunca en git.
  En el repositorio solo van el código, el script y el formato del fichero.
- Textos en español con tildes; ficheros con LF.

## 4. Enfoques considerados

| Enfoque | Qué supone | Por qué sí o no |
|---|---|---|
| A. Importar todo (géneros y escandallos) | Importador que carga y vuelve a cargar escandallos con cantidades | Rápido para cientos de líneas, pero las cantidades se miden plato a plato en la barra: el importador de escandallos se usaría a trozos y tendría que no pisar lo apuntado a mano |
| B. Todo a mano | Sin código | Lento (98 géneros) y con riesgo de unidad equivocada |
| **C. Mixto (elegido por el titular)** | Importar solo los géneros, una vez; escandallos a mano en la tablet | Quita el tecleo grande sin construir un importador de escandallos |

Dentro de la C, el fichero que lee la tablet es un **JSON propio y sencillo** generado por un script desde la
base del titular, en lugar de leer la base SQLite directamente: así la app no depende de cómo está hecha la
base del titular, el formato se prueba aislado y la revisión del titular se aplica antes de llegar a la
tablet (decisión del asistente).

## 5. Lo decidido

### 5.1 Revisión de los géneros (hecha con el titular el 2026-11-25)

De los 111 géneros de la base, el titular revisó los 43 dudosos que señaló la auditoría:

- **Fuera (12):** los ingredientes que no se pueden medir por plato (sal, ajo, perejil, laurel, pimienta
  negra, agua para preparación), las 5 salsas que hace el titular (si se dieran de alta, descontar la salsa y sus
  ingredientes contaría dos veces) y el hielo.
- **Unidos en uno (2 → 1):** el pan de montao y el pan de serranito.
- **Unidad cambiada:** pan de molde y pan para tostas pasan de KG a **UD**.
- **Se quedan como están:** el resto, incluidos los quesos, los cortes de cerdo, las patatas, los vinos y las
  natas separados; el aceite de fritura (se controla con recuento y reposición, sin escandallo); los preparados
  comprados hechos; el helado en UD (individual: decisión del asistente, el titular puede corregirlo antes de
  importar); limón, azúcar y edulcorante.

Resultado: **98 géneros**. La lista exacta va en `PRIVATE/inventario/revision-generos.json` (§5.3), no aquí.

### 5.2 Lo que hace la tablet

En **Gestión › Stock**, un botón **«Importar géneros»** (solo encargado):

1. Lee `generos.json` de la carpeta propia de la app (`Android/data/<paquete>/files/`, la misma que ya usa
   `carta-sala.json`: se ve por USB y no pide permisos).
2. Comprueba el fichero entero y enseña una **vista previa** antes de tocar nada:
   - «Se darán de alta N géneros».
   - «M ya existen y se saltan» (mismo nombre, con la regla de nombres del alta: sin distinguir mayúsculas ni
     espacios de los extremos), con su lista. Cuentan **los activos y los de baja**: un género de baja con ese
     nombre no se vuelve a crear (se recupera a mano en Gestión si se quiere), y en la lista sale con «de baja».
   - Si uno que ya existe tiene **otra unidad** que la del fichero, sale marcado en esa lista («en la tablet
     KG, en el fichero L»). Es un aviso, no bloquea: se salta igual y el titular decide si darlo de baja y
     crearlo de nuevo a mano.
   - Errores, si los hay, con su lista (nombre vacío o de más de 60 caracteres, unidad desconocida, nombre
     repetido dentro del fichero, versión desconocida).
   - Botones «Importar» y «Cancelar». Con errores no se puede importar: se arregla el fichero.
3. Al confirmar, da de alta cada género nuevo con **`AltaProductoStock`** (el mismo caso de uso del alta a
   mano), con **coste 0, existencias iniciales 0 y sin mínimo**. Cada alta deja su `STOCK_ALTA` en el Registro
   y su movimiento `INICIAL`, como hoy.
4. Termina con «Importados N géneros». Si alguna alta falla en ese momento (por ejemplo, alguien creó un
   género con ese nombre entre la vista previa y la confirmación), las demás siguen y el resumen dice
   «Importados N géneros; no se pudieron dar de alta K» con su lista y el motivo.

Sin fichero: «No hay fichero de géneros en la tablet». La carpeta es la misma en la release y en la app de
pruebas: `getExternalFilesDir(null)` y, si no existe, `filesDir`, como la semilla de la carta. Volver a importar el mismo fichero no da de alta nada
(todos «ya existen»). Si se corta a mitad, repetir termina el trabajo sin duplicar.

### 5.3 El fichero y el script

**`generos.json`** (versión 1), lo que lee la tablet:

```json
{ "version": 1, "generos": [ { "nombre": "Aceite de oliva", "unidad": "L" } ] }
```

`unidad` es `UD`, `KG` o `L`, igual que `UnidadStock`. Nada más: ni coste, ni mínimo, ni existencias.

**`tools/inventario/generar_generos.py`** (en el repositorio, sin datos), con Python y solo la biblioteca
estándar:

- Lee la base del titular **en solo lectura** (`mode=ro`) y la revisión
  `PRIVATE/inventario/revision-generos.json`, y escribe `PRIVATE/inventario/generos.json`.
- La revisión dice qué hacer con los géneros por su `id` de la base: `excluir` (lista de ids), `unir`
  (id que se queda → ids que desaparecen en él) y `unidad` (id → unidad nueva).
- Falla con un mensaje claro si la revisión nombra un id que no existe en la base, o si el resultado tiene
  nombres repetidos o unidades fuera de `UD`, `KG` y `L`.
- Al terminar dice cuántos géneros salen, cuántos se excluyen y cuántos se unen.

### 5.4 Procedimiento en el bar (runbook)

1. En el PC: `python -I tools/inventario/generar_generos.py <base> PRIVATE/inventario/revision-generos.json
   PRIVATE/inventario/generos.json`.
2. Copiar `generos.json` a la carpeta de la app en la tablet real, por USB.
3. En la tablet: Gestión › Stock › «Importar géneros», revisar la vista previa e importar.
4. Recuento completo (fase 5, entrega 3).
5. Escandallos, plato a plato, a medida que se miden.

## 6. Pruebas

- Lectura del fichero: válido, versión desconocida, JSON roto, unidad desconocida, nombre vacío o largo,
  repetido dentro del fichero.
- Vista previa: cuenta bien los nuevos y los que ya existen (activos y de baja), marca los que tienen otra
  unidad, sin escribir nada.
- Un alta que falla al confirmar no para las demás y sale en el resumen.
- Importar: da de alta con coste 0, existencias 0 y sin mínimo; deja `STOCK_ALTA` y `INICIAL`; repetir no
  duplica; un camarero no puede importar.
- Después de importar no hay avisos de stock (sin escandallos ni mínimos).
- Script: con una base y una revisión pequeñas de prueba (sin datos del bar), excluye, une y cambia unidades, y
  falla con ids que no existen.
- **En el bar:** generar el fichero real, importar en la **tablet de pruebas**, comprobar los 98 en Gestión ›
  Stock y que no salen avisos, repetir la importación (0 altas) y hacer un recuento de prueba. Después, la
  release encima en la tablet real (con confirmación) y la importación real, que hace el titular.

## 7. Lo que queda al constructor

- Dónde va el botón exacto dentro de Gestión › Stock y cómo se ven la vista previa y su lista.
- Si las altas van en una transacción o una a una (vale cualquiera mientras repetir no duplique).
- La forma de los mensajes de error del script y de la lectura del fichero.
- Las pruebas del script (Python `unittest` o similar, sin dependencias).

## 8. Decisiones del asistente

- JSON propio generado por un script, en vez de leer la base SQLite desde la tablet (§4).
- Coste 0, existencias 0 y sin mínimo al importar (§5.2).
- El pan unido conserva el nombre y el id del pan de montao; el titular puede renombrarlo después en Gestión.
- Helado en UD (individual).
- Sin evento nuevo en el Registro: basta con los `STOCK_ALTA` de cada alta.
- Ubicación del fichero: la misma carpeta que `carta-sala.json`, en la release y en la app de pruebas.
- Un género **de baja** con el mismo nombre cuenta como «ya existe»: no se crea otro con el mismo nombre.
- Un género que ya existe con **otra unidad** se avisa en la vista previa pero no bloquea.
- Si un alta falla al confirmar, las demás siguen y el resumen lo cuenta.
