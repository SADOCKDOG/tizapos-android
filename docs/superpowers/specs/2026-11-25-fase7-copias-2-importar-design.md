# Fase 7, entrega 2: importar la copia de seguridad

Fecha: 2026-11-25. Estado: revisado por un constructor; pendiente de aprobar por el titular.

## 1. Intención

Desde la entrega 1 la caja exporta una copia cifrada de toda su base. Hoy esas copias **no se pueden
recuperar**. Esta entrega permite que, si la tablet de la caja se rompe o se pierde, se instale la app en otra
tablet, se importe la última copia y la caja quede como estaba en ese momento.

## 2. Lo que ya existe y condiciona el diseño

- La copia (`.ltcopia`) es la cabecera en claro `LTCOPIA;formato=1;esquema=<N>\n` seguida de una base SQLCipher
  completa cifrada con la contraseña de las copias (PBKDF2 de SQLCipher). La genera `FotoCifradaSqlcipher`.
- No viajan en la copia: el PIN del encargado, la clave del certificado de las comanderas, el rol de la tablet,
  la contraseña de las copias ni la «Última copia» (todo en preferencias, atado al Keystore).
- Numeración:
  - Tickets: `invoice_series.next_number` de la serie `T`.
  - Z: `MAX(z_number) + 1` en `cash_shifts`.
  - Justificantes del fiado: `MAX(receipt_number) + 1` en `account_movements`.
- Existe la tabla de ajustes clave–valor `settings`. No hace falta cambiar el esquema (sigue en 17).
- Las comanderas se emparejan contra el certificado de la tablet. En una tablet nueva el certificado es otro, y
  el runbook ya dice que hay que volver a emparejarlas.

## 3. Objetivos, no objetivos y lo que sería un fracaso

**Objetivos**
- En Gestión › Copias, **«Importar copia»**, solo en una caja **sin ventas y sin ningún Z**.
- Comprobar la copia (marca, versión de esquema igual o anterior, contraseña) **antes de tocar nada**.
- Enseñar de qué es la copia y pedir el **último ticket y el último Z impresos** para no repetir números.
- Sustituir la base, reiniciar la app y seguir la numeración desde lo que se escribió.

**No objetivos**
- Importar en una caja con ventas o con algún Z, ni mezclar datos de dos cajas.
- Recuperar los tickets posteriores a la copia (solo se deja constancia del hueco).
- Importar desde la pantalla de elegir rol: se hace después de elegir «Caja (Core)» y fijar el PIN del
  encargado, como en cualquier tablet nueva.

**Sería un fracaso**
- Que la tablet quede a medias: ni con la base vieja ni con la de la copia.
- Que, tras importar, la caja repita un número de ticket, de Z o de justificante ya impreso.
- Que una contraseña mala, un fichero roto o una copia de una versión más nueva cambien algo.
- Que la contraseña o la copia sin cifrar queden en algún sitio legible.
- Que los móviles de la tablet vieja sigan pudiendo enviar comandas a la nueva sin volver a emparejarlos.

## 4. Enfoques considerados

| Enfoque | Por qué sí o no |
|---|---|
| **A. Pedir el último ticket y el último Z impresos y seguir desde ahí (elegido por el titular)** | Nunca repite un número; el hueco queda explicado en el Registro |
| B. Seguir desde la copia sin preguntar | Repite números si hubo ventas después de la copia |

## 5. Lo decidido

### 5.1 Cuándo se puede importar

- Solo el encargado, en **Gestión › Copias**, y solo en la caja (Core).
- **«Importar copia»** está activo si la base no tiene **ninguna venta** (`sales`), **ningún Z** (`cash_shifts` con
  `z_number`), **ningún movimiento del fiado** (`account_movements`) ni **ningún registro fiscal**
  (`fiscal_records`). Si no, sale desactivado con el texto «Solo se puede importar en una caja sin ventas.»
- **Todo lo demás de la tablet nueva se sustituye** por lo de la copia: empleados, carta, sala, impresoras, turno
  abierto, Registro y comanderas. Los eventos «Copia importada» y «Tickets perdidos…» se escriben en la base ya
  nueva.
- Si hay una caja abierta sin ventas (por ejemplo, la de prueba de la tablet nueva), se puede importar igual:
  se sustituye.

### 5.2 Los pasos

1. «Importar copia» abre el selector de Android para **elegir un fichero** (`.ltcopia`).
2. Se pide la **contraseña de la copia**.
3. La app comprueba, **sin tocar la base actual**:
   - la cabecera: marca y formato conocidos, y esquema **igual o anterior** al de la app;
   - que la contraseña abre la base;
   - que la base está sana (`quick_check`).

   Si algo falla, lo dice y no cambia nada:
   - «Este fichero no es una copia de La Terraza.»
   - «La copia es de una versión más nueva de la app: actualiza la app primero.»
   - «La contraseña no abre la copia.»
   - «La copia está dañada.»
4. Enseña de qué es la copia: **fecha de la copia**, **último ticket**, **último Z** y **último justificante**
   del fiado (o «ninguno»).
5. Pide **el último ticket, el último Z y el último justificante impresos**, rellenos con los de la copia. No
   pueden ser menores que los de la copia. Texto: «Si después de esta copia se imprimieron más, escribe los
   últimos números impresos (salen en el último Z o en el último ticket).»
6. Aviso y confirmación: **«Se sustituye todo lo de esta tablet por la copia. No se puede deshacer.»** con
   «Importar» y «Cancelar».
7. Al confirmar, la app sustituye la base y **se reinicia sola**. Al volver a entrar, la caja está como en la
   copia (migrada a la versión actual si la copia era de una anterior).

### 5.3 La numeración tras importar

- **Tickets:** `invoice_series.next_number` de la serie `T` = último ticket escrito + 1.
- **Z y justificantes:** se guarda en `settings` un mínimo (`z_minimo_siguiente`, `justificante_minimo_siguiente`).
  El siguiente número es el mayor entre ese mínimo y `MAX + 1`. Los números del hueco no se usan nunca; el mínimo
  no se vuelve a tocar.
- Los campos piden **el número** del último impreso (por ejemplo 180 y 14), con el prefijo `T-` o `Z-` a la
  vista.
- Si hay hueco, queda en el Registro un evento **«Tickets perdidos con la tablet anterior»** con los rangos:
  «T-000101 a T-000180», «Z-0011 a Z-0014», y lo mismo para los justificantes si los hay. Sin hueco, el evento
  dice «Sin números perdidos».
- Siempre queda en el Registro **«Copia importada»** con el nombre del fichero y la fecha de la copia.

### 5.4 Lo que se ajusta al importar

- La **contraseña usada** (sin volver a validarla) pasa a ser la contraseña de las copias de esta tablet. «Última copia» queda vacía
  hasta que se exporte una nueva.
- El **PIN del encargado** sigue siendo el que se fijó en esta tablet: vive en preferencias y el encargado es
  siempre el mismo empleado fijo (`ENCARGADO_ID`), así que se puede entrar en Gestión tras reiniciar.
- **Las comanderas de la copia quedan dadas de baja** (`revoked_ts`), para que haya que emparejarlas otra vez.
- La cadena fiscal de ensayo sigue desde el último registro de la copia: el siguiente registro enlaza con él,
  así que la comprobación sigue dando «La cadena está bien» (los tickets perdidos no existen en la base). El salto
  de números se añade como pregunta en `docs/fiscal/consulta-asesor.md`.

### 5.5 Seguridad del cambio de base

- El fichero elegido se copia primero a `cacheDir` (sigue cifrado) para no depender de que Drive lo sirva
  entero; se borra al terminar.
- La copia se descifra a una base temporal **cifrada con la clave de esta tablet** (nunca en claro), **se le
  aplican las migraciones de Room hasta la versión actual** y se comprueba. Solo entonces se cierra la base actual, se aparta y se pone la nueva.
- Si algo falla después de apartar la base actual, se vuelve a poner la anterior. La tablet nunca queda sin
  base.
- Los temporales y la base apartada se borran al terminar bien.

### 5.6 Documentación

- `runbook.md`: «Restaurar una copia en una tablet nueva», paso a paso, incluido emparejar otra vez los
  móviles y qué hacer si no se tiene la contraseña.
- `funciones.md`, `planificacion.md` (entrega 2) y `consulta-asesor.md` (el hueco en la cadena).

## 6. Pruebas

- Una copia exportada por la entrega 1 se importa en una base vacía y deja las mismas filas, incluido el
  esquema migrado si era anterior.
- Contraseña mala, cabecera ajena, esquema posterior y fichero truncado: mensaje y la base no cambia.
- Con una venta o un Z en la base, «Importar copia» está desactivado y el caso de uso lo rechaza.
- Numeración: sin hueco sigue la de la copia; con hueco, siguiente ticket, Z y justificante desde lo escrito,
  y evento con los rangos. No acepta números menores que los de la copia.
- Las comanderas de la copia quedan dadas de baja; la contraseña de las copias queda fijada.
- Un fallo al poner la base nueva deja la anterior.
- **En el bar (decidido por el titular):** exportar una copia en la app de pruebas de la tablet, pasarla al
  **emulador de Android del ordenador** (el de las pruebas de la fase 3) e importarla allí en una instalación de
  pruebas nueva. Nunca en la caja real ni en la app de pruebas de la tablet, que tiene ventas.

## 7. Lo que queda al constructor

- Cómo se cierra Room, se cambia el fichero y se reinicia la app.
- Cómo se descifra la copia (por ejemplo, `ATTACH ... KEY` y `sqlcipher_export` a una base con la clave de la
  tablet) y cómo se aplican las migraciones de Room a una copia anterior.

## 8. Decisiones del asistente

- Importar en Gestión › Copias, tras elegir rol y fijar el PIN.
- «Sin ventas y sin ningún Z» como condición; una caja abierta sin ventas se puede sustituir.
- También se pide el último justificante del fiado, que es otra numeración impresa.
- Mínimos de Z y justificantes en `settings`, sin cambiar el esquema.
- La contraseña usada pasa a ser la de las copias; las comanderas de la copia, dadas de baja.
- Textos de los mensajes de §5.1–5.3.
- Tras la revisión del constructor: qué cuenta como «sin ventas», que todo lo de la tablet nueva se sustituye, el
  fichero copiado a la caché, migrar y comprobar en la base temporal antes del cambio, números sin prefijo en los
  campos y mínimos que no se vuelven a tocar.
