# Manuales en PDF: camareros, encargado e instalación

Fecha: 2026-12-29. Estado: índices aprobados por el titular ese día y **los tres manuales redactados**, pendientes de su lectura.

## Qué se pide

Tres manuales, cada uno también en PDF y con capturas de los pasos que lo necesiten:

1. **Camareros** (comanderos).
2. **Encargado** (Gestión).
3. **Instalación técnica**: red de las impresoras Epson, cómo llevarlas a una red nueva y vincularlas a la caja, instalación
   de la app y primeros pasos.

## Auditoría de lo que hay

Se han revisado [manual-usuario.md](../../manuales/encargado.md) (1.210 líneas) y
[manual-tecnico.md](../../manual-tecnico.md) (866), ya contrastados con el código el 2026-12-23.

| Nº | Hallazgo | Qué se hace |
|---|---|---|
| 1 | Un solo manual para camareros y encargado: un camarero tiene que buscar lo suyo entre 22 capítulos | Partirlo en dos |
| 2 | **Ninguna captura**, y no existe versión PDF | Capturas y generador de PDF |
| 3 | No explica **cómo conectar una impresora Epson a la red**. El técnico da por hecho que ya tiene IP reservada; el de usuario dice «te los da quien instale la impresora» | Capítulo nuevo |
| 4 | No hay procedimiento para un **cambio de router o de local**: impresoras, tablet y móviles | Capítulo nuevo |
| 5 | La primera instalación supone un PC de desarrollo que compila la app | Partir de la app ya firmada, con los pasos del PC desde cero |
| 6 | El manual técnico mezcla instalar con desarrollar (compilar, migraciones, CI, SumUp de pruebas) | Lo de instalar pasa al nuevo; el resto se queda como referencia del desarrollador |
| 7 | 33 enlaces del técnico y 3 del de usuario van al runbook: en papel no sirven | Cada PDF se entiende solo |
| 8 | Decía que en el móvil las mesas no se ponen rojas. Falso desde la 0.6.0 | Corregido el 2026-12-29 |
| 9 | Avisa de que no se ha seguido paso a paso | Al hacer las capturas se sigue cada paso y se quita el aviso solo de lo comprobado |

Seguido en la tablet real el 2026-12-29 (0.6.0): anular una cuenta, cerrar una caja antigua (Z), abrir caja, recuento,
cambiar el coste, aviso de una entrada, referencia a inventario, márgenes, venta en efectivo y descuento en Stock. Los
textos de esos pasos coinciden con el manual.

## Los tres manuales

### 1. Manual del camarero

Corto, para leer en un rato y consultar en la barra. Primera página: la chuleta del día, para pegar junto a la caja.

1. Chuleta: un turno normal.
2. Entrar, cambiar de persona y fichar.
3. Mesas y barra: colores, abrir y volver.
4. Pedir: producto, formato, cantidad, nota y agotados.
5. Enviar, pases y marchar.
6. Quitar, anular e invitar: qué puedes y qué pide el PIN del encargado.
7. Precuenta y cobrar en la tablet: efectivo, tarjeta manual y a cuenta.
8. El móvil: uso diario, tickets de hoy, sin conexión y actualizar.
9. Si algo falla: impresora, sin conexión, apagón y papel.

Capturas: unas 20 (mitad tablet, mitad móvil).

### 2. Manual del encargado

Da por sabido el del camarero.

1. Chuleta: abrir y cerrar el día.
2. La caja: abrir, movimientos, cajón, informe X, cierre Z y descuadres. Caja de otro día sin cerrar.
3. Tickets, reimprimir y fiado.
4. La carta: producto nuevo, referencia, «Desde inventario», formatos, pases y calendario.
5. Stock: recuento, costes, entradas, mermas, márgenes y avisos.
6. Personal, permisos, fichajes y clientes.
7. Los móviles: emparejar, repartir la app, revocar.
8. Copias de seguridad y restaurar.
9. Registro, datos del bar y fiscal.
10. Averías y glosario.

Capturas: unas 35.

### 3. Manual de instalación técnica

Para quien monta el sistema, sin saber programar.

1. **Qué hace falta** y esquema de la red.
2. **La red:** misma red para tablet, móviles e impresoras; sin red de invitados ni aislamiento de clientes; reserva DHCP;
   ningún puerto abierto a internet.
3. **Impresora de barra, Epson TM-m30III, por Wi-Fi:** sacar la hoja de estado, conectarla con Epson TM Utility, ver su
   dirección y reservarla en el router, cable del cajón al conector DK y rollo de 58 u 80 mm.
4. **Impresora de cocina, Epson TM-U220IIB, por cable:** conexión al router, dirección desde el navegador, papel de 76 mm y
   autotest.
5. **Instalar la app en la tablet** desde un PC, y ajustes de Android (batería, notificaciones, arranque).
6. **Primeros pasos:** elegir Caja, PIN del encargado, datos del bar, zonas y mesas.
7. **Vincular las impresoras con la caja:** añadirlas en Gestión, prueba, «Usar para caja», puestos y respaldo.
8. **Los móviles:** repartir la app, instalar y emparejar.
9. **Cambio de red o de router**, en orden: anotar lo que hay, tablet, impresoras, nuevas direcciones en Gestión, móviles y
   prueba.
10. **Prueba final** con lista para marcar.
11. **Actualizar** y **restaurar una copia en otra tablet**.
12. **Averías** de red e impresoras, y **hoja de datos** de la instalación para rellenar a mano. Rellena no va a git.

Capturas: unas 25, más fotos de las impresoras y sus conectores.

## Capturas

- **Ninguna de la tablet real.** El ticket enseña el nombre, el NIF y la dirección del titular, y la sala, los nombres de los
  empleados. Se hacen con un bar inventado («Bar Ejemplo»).
- **Tablet:** app de pruebas en un emulador del tamaño de la tablet, siguiendo cada paso del manual.
- **Móvil:** lo mismo con la comandera, o dibujando las pantallas desde las pruebas, como en la 0.4.1 y la 0.6.0.
- **Impresoras y router:** fotos propias, tapando número de serie, MAC, nombre del Wi-Fi e IP.
- Con flechas o números solo donde haga falta señalar un botón.

## Cómo se hace el PDF

- El texto se escribe una vez, en Markdown, en `docs/manuales/`, con las imágenes en `docs/manuales/img/`.
- `tools/manuales/generar_pdf.py` lo pasa a PDF en A4 con Edge, que ya está en el PC: portada, versión, índice, pie con
  número de página y letra grande.
- El script falla si falta una imagen o un enlace interno.
- Los PDF se guardan en `docs/manuales/pdf/` y se regeneran en cada versión que cambie algo de lo que cuentan.
- `manual-usuario.md` desaparece cuando estén los dos que lo sustituyen. `manual-tecnico.md` se queda para desarrollo.

Descartado: escribirlos en Word (habría dos textos que mantener) y un PDF único (es el problema de ahora).

## Lo que aún no se sabe de las Epson

Consultado el 2026-12-29:

- La guía oficial de la **TM-U220II** confirma la conexión por cable a la red, que la dirección se cambia desde el navegador y
  que existe un autotest. Para el detalle de red **remite a la guía de la tarjeta de red**, sin consultar todavía.
- La de la **TM-m30III** se descargó con permiso del titular. De ella salen los pasos de red de su capítulo.
- La referencia de la impresora de barra, `TI-C31CK50191`, **no aparece en las páginas de Epson** encontradas. Hay que mirar en
  el aparato qué conexiones tiene.
- La TM-U220IIB **consta como «por comprar»** en [Hardware](../../hardware.md). Sin ella, su capítulo sale de la guía oficial y se
  marca como no probado.

No se escribirá de memoria ninguna dirección, usuario ni contraseña de fábrica.

## Orden de trabajo

1. Generador de PDF y plantilla, con la chuleta del camarero como muestra.
2. Bar inventado y capturas.
3. Manual del camarero, luego el del encargado.
4. Manual de instalación, con las guías de Epson.
5. Contraste de cada paso con la app, lectura del titular y PR.

## Qué falta decidir

1. Si la impresora de cocina ya está comprada: su capítulo está sin probar.
2. Quién hace las fotos de las impresoras y sus conectores. De momento van sin fotos.
3. Los pasos de red de la TM-m30III salen de la guía de Epson: falta seguirlos con el aparato delante.
