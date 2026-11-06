# Fase 4, entrega 2: roles y permisos

Fecha: 2026-11-06. Segunda entrega de la fase 4 (caja y empleados) de `docs/planificacion.md`. Sigue a
`2026-11-05-fase4-caja-1-turno-arqueo-design.md`.

## 1. Objetivo

Saber quién hace cada cosa también en la tablet, aplicar a cada uno los permisos de su rol y ver las
ventas por camarero.

## 2. Decisiones

| # | Tema | Decisión |
|---|---|---|
| 1 | Tablet | Quien la usa **se identifica** con su nombre y PIN, en una sesión como la del móvil |
| 2 | Ventas por camarero | Cada venta cuenta para **quien abrió la mesa** (o la cuenta de barra) |
| 3 | Permisos | **Tabla fija** por rol, con **interruptores** en Gestión › Permisos |
| 4 | Sin permiso | Se pide el PIN del encargado en ese momento, como hoy al anular |
| 5 | Motivo del cajón | Lista fija en lugar de texto libre |
| 6 | Encargados | Sigue habiendo uno, con su PIN en Gestión › Permisos. Varios encargados queda fuera |
| 7 | Esquema | Sin cambios: sigue en la versión 9 |
| 8 | Comanderas | No cambian |

## 3. Sesión en la tablet

- **Al arrancar** y **tras el tiempo sin uso**, la tablet muestra «¿Quién eres?»: la lista de empleados
  en activo (el encargado incluido) y el teclado del PIN, como en el móvil. El encargado entra con el
  PIN de Gestión › Permisos; los camareros, con el suyo de Gestión › Personal.
- Arriba, en la Sala, el nombre de quien está (por ejemplo **PACO ▾**). Al tocarlo: **Cambiar de
  persona**, que vuelve a «¿Quién eres?».
- **Cierre por inactividad:** Gestión › Permisos › «Cerrar la sesión de la tablet tras», con 2, 5, 10,
  15 o 30 minutos; por defecto 10. Cuenta desde el último toque, y los toques y las teclas dentro de un
  cobro o un diálogo también cuentan. Un cobro o un diálogo abierto **no hace caducar la sesión mientras se
  usa**. Si se deja sin tocar todo el tiempo fijado, el siguiente toque cierra la sesión y vuelve a pedir
  «¿Quién eres?» sin cobrar ni hacer nada a nombre de quien estaba. Así nadie sigue trabajando a nombre de
  otro con un cobro abandonado. *(Decidido durante la implementación: la primera redacción hacía que el
  cierre esperase a que el diálogo terminara.)*
- **Encargado identificado:** entra en Gestión sin volver a escribir el PIN, y lo que necesita su
  autorización se hace sin pedirlo.
- **Camarero identificado:** lo que necesita al encargado pide el PIN del encargado en ese momento.
- Los fallos de PIN usan el bloqueo que ya existe.
- Al reiniciar la app se vuelve a pedir «¿Quién eres?».
- Un empleado dado de baja con la sesión abierta pierde la sesión en la tablet y en el móvil.

## 4. Quién hace cada cosa

Todo lo que hoy firma la tablet como «Encargado» pasa a firmarse con quien esté identificado: abrir
mesas y cuentas de barra, pedir, enviar, marchar, servir, anular, invitar, cobrar, abrir y cerrar caja,
movimientos, aperturas del cajón e informes. Queda así en la venta, en la cuenta, en las líneas y en el
Registro. Cuando autoriza el encargado con su PIN, el Registro guarda quién lo pidió y quién lo
autorizó, como hoy.

## 5. Permisos

| Acción | Camarero | Encargado |
|---|---|---|
| Abrir mesa o cuenta de barra; pedir, enviar, marchar, servir; precuenta | Sí | Sí |
| Quitar una línea sin enviar | Sí | Sí |
| Anular lo enviado, invitar, anular una cuenta | Con PIN del encargado | Sí |
| Cobrar en la tablet | Interruptor (por defecto sí) | Sí |
| Abrir la caja y apuntar entradas | Sí | Sí |
| Salidas de dinero | Con PIN del encargado | Sí |
| Abrir el cajón sin cobrar | Interruptor (por defecto sí), con motivo | Sí, con motivo |
| Informe X, cerrar la caja, reimprimir un Z | No | Sí |
| Ver tickets del día y reimprimir un ticket | Sí | Sí |
| Marcar agotado | Interruptor existente | Sí |
| Entrar en Gestión | No | Sí |
| Informe de ventas por camarero | No | Sí |

Interruptores nuevos en Gestión › Permisos, con su apunte en el Registro:
- «Los camareros pueden cobrar» (por defecto sí).
- «Los camareros pueden abrir el cajón sin cobrar» (por defecto sí).

Con un interruptor desactivado, el camarero puede hacer esa acción con el PIN del encargado en ese
momento. Las acciones marcadas «No» no se le ofrecen al camarero.

**Motivos para abrir el cajón sin cobrar** (lista fija): «Dar cambio», «Error en un cobro», «Otro»
(con nota obligatoria).

Las mismas reglas valen para las órdenes que llegan desde el móvil: el móvil ya envía quién es cada
camarero y la caja aplica estos permisos.

## 6. Ventas por camarero

- **El X y el Z** ganan el bloque «Por camarero»: una línea por camarero con número de tickets e
  importe, según quién abrió la mesa de cada venta. Los Z guardados antes se reimprimen igual que
  entonces, sin ese bloque.
- **Gestión › Ventas por camarero** (apartado nuevo, solo encargado): elegir un día o un rango de fechas
  (jornadas de negocio) y ver, por camarero, número de tickets e importe, con el total.
- Las cuentas abiertas en la tablet antes de esta versión (firmadas por el camarero genérico), las que no
  tienen autor y las que ya no existen figuran como abiertas por el encargado. Las que el móvil abrió antes
  ya llevaban a su camarero y cuentan para él (corregido en la revisión final).

## 7. Casos raros

| Caso | Qué pasa |
|---|---|
| Mesa abierta en el móvil y cobrada en la tablet | La venta cuenta para quien la abrió; el cobro queda a nombre de quien cobró |
| Camarero sin permiso para cobrar | Al pulsar Cobrar se pide el PIN del encargado |
| Sesión inactiva con un cobro o un diálogo abierto | No caduca mientras se usa. Si pasa el tiempo fijado sin tocar nada, el siguiente toque cierra la sesión y pide «¿Quién eres?» (decidido durante la implementación) |
| Empleado dado de baja | No sale en «¿Quién eres?»; si tenía sesión, la pierde |

## 8. Pruebas

### 8.1 Automáticas

- Cada fila de la tabla de permisos, para camarero y encargado, en la tablet y en las órdenes del móvil.
- Los dos interruptores, y el PIN del encargado cuando están desactivados.
- La sesión: entrar, cambiar de persona, caducar con un cobro o un diálogo abierto (no caduca mientras se usa; abandonado, el siguiente toque cierra la sesión), reinicio, baja.
- El autor de cada acción en la venta, la cuenta, las líneas y el Registro.
- Ventas por camarero con mesas abiertas en el móvil y en la tablet, y en un rango de jornadas.
- Bloque «Por camarero» en el X y el Z; un Z guardado sin ese bloque se reimprime igual.
- Motivos del cajón.

### 8.2 En el bar

Con la caja de pruebas y su impresora. **Imprime y abre el cajón**: se avisa antes.

| # | Prueba |
|---|---|
| 1 | Entrar como camarero y como encargado; cambiar de persona |
| 2 | Un camarero cobra; con el interruptor apagado, pide el PIN del encargado |
| 3 | Un camarero anula: pide el PIN del encargado; el Registro guarda quién pidió y quién autorizó |
| 4 | La sesión caduca a los minutos fijados |
| 5 | Mesa abierta desde el móvil y cobrada en la tablet: «Por camarero» en el X |
| 6 | Gestión › Ventas por camarero de un día |

## 9. Documentación

- `docs/runbook.md`: identificarse en la tablet, permisos, interruptores, ventas por camarero.
- `docs/funciones.md`: roles y permisos.
- `docs/planificacion.md`: estado de la fase 4; corregir la decisión de roles (cajón sin cobrar).
