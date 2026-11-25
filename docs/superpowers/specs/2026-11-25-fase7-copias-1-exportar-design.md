# Fase 7, entrega 1: exportar la copia de seguridad y el aviso

Fecha: 2026-11-25. Estado: revisado por un constructor; pendiente de aprobar por el titular.

## 1. Intención

La caja guarda todo (ventas, Z, cadena fiscal, carta, stock, empleados, clientes del fiado) **solo dentro de la
tablet**. Si la tablet se rompe, se pierde o se borra, se pierde todo. El titular **no quiere nada en la nube**:
ni servidor propio ni proveedor que reciba datos del bar. Quiere que **no se pierda nada** con copias de seguridad
que el propietario guarda en una carpeta suya de **Google Drive**, que ya entra en su propia copia.

La fase 7 se redefine así (decisión del titular, 2026-11-25), en este orden:
1. **Exportar la copia y el aviso** (esta entrega).
2. Importar la copia, solo en una caja sin ventas.
3. Avisos locales de apagado: caja desenchufada o con poca batería, y «Caja apagada de … a …» en el Registro.
4. Pruebas automáticas en GitHub (solo el código; ningún dato del bar).

Se aparcan: servidor en la nube, sincronización de la `outbox`, alertas fuera del bar y ver las ventas desde casa.

## 2. Lo comprobado

- **Drive no deja fijar una carpeta.** En la tablet real (Android 16, Drive instalado) el selector de carpetas de
  Android muestra Drive, pero en «Drive» y en «Mi unidad» dice «No se puede usar esta carpeta». La app no puede
  recordar una carpeta de Drive para escribir en ella sin preguntar. Sí puede **crear un fichero** en Drive con
  «Guardar como» (el selector de documentos), y Drive lo sube cuando hay conexión.
- **La base no se puede copiar tal cual.** Está cifrada con SQLCipher con una clave del Android Keystore que no
  sale de esa tablet (`PassphraseManager`). Un fichero copiado tal cual no se abre en otra tablet. La copia tiene
  que ir cifrada con **una contraseña propia**.
- La cuenta de Google iniciada hoy en Drive en la tablet no es la del propietario; con qué cuenta se guardan las
  copias lo decide el propietario (fuera de esta entrega).

## 3. Objetivos, no objetivos y lo que sería un fracaso

**Objetivos**
- En Gestión, pestaña **«Copias»** (solo el encargado): fijar la contraseña de las copias, exportar una copia y
  ver cuándo fue la última.
- La copia contiene **toda** la base de la caja, de forma que la entrega 2 pueda dejar una tablet nueva igual que
  la vieja.
- Aviso después del Z si la última copia tiene más de 7 días.

**No objetivos**
- Importar (entrega 2). Pero el formato ya debe permitir que la importación compruebe, **antes de tocar nada**,
  que el fichero es una copia de esta app, su versión de esquema y la contraseña.
- Copias automáticas, programadas o sin intervención.
- Cualquier envío por red hecho por la app.

**Sería un fracaso**
- Que exportar bloquee o retrase un cobro, imprima o abra el cajón.
- Que una copia salga incompleta o incoherente (por ejemplo, una venta sin sus líneas) sin que nadie lo sepa.
- Que la contraseña o la copia sin cifrar queden en algún sitio legible: registros, Registro de Gestión, ficheros
  temporales que no se borran, o el propio fichero en claro.
- Que la app diga «Copia exportada» cuando el fichero no se escribió entero.

## 4. Enfoques considerados

| Enfoque | Por qué sí o no |
|---|---|
| **A. «Guardar como» cada vez (elegido)** | Funciona con Drive, pendrive o la tablet; el selector suele abrirse en la última carpeta usada; un toque más |
| B. Carpeta fija dentro de la tablet | Un toque, pero la copia se queda en la tablet y se pierde con ella |
| C. La app entra en Drive con su API | Sin selector, pero exige dar de alta la app en Google (una cuenta en la nube), descartado |

## 5. Lo decidido

### 5.1 La contraseña de las copias

- **Una sola**, la fija el encargado una vez en Gestión › Copias (escribirla dos veces). Mínimo 8 caracteres.
- La tablet la **recuerda**, cifrada con una clave del Keystore (como `CifradorKeystore`), para que exportar sea
  elegir carpeta y «Guardar».
- No se puede ver una vez guardada. Se puede **cambiar**: las copias anteriores siguen con la contraseña antigua, y
  la pantalla lo dice al cambiarla.
- Texto fijo junto al campo: el propietario debe **apuntarla fuera de la tablet**; si la tablet se rompe, sin ella
  la copia no sirve.
- Sin contraseña fijada no se puede exportar; la pestaña lo dice.

### 5.2 Exportar

- Botón **«Exportar copia»** en Gestión › Copias. Abre «Guardar como» con el nombre propuesto
  `laterraza-copia-AAAA-MM-DD-HHMM.ltcopia` (hora de Madrid).
- La copia es **toda la base** de la caja en un único fichero cifrado con la contraseña de las copias, coherente
  (una foto de un instante: nada a medias). Lleva una cabecera o metadatos sin cifrar mínimos para reconocerla
  como copia de esta app y saber su versión de esquema; nada de datos del bar en claro.
- Se puede exportar **en pleno servicio**; mientras se exporta, cobrar sigue funcionando.
- Al terminar: «Copia guardada: <nombre del fichero>». Si falla (cancelado, sin espacio, error al escribir), lo
  dice y **no** cuenta como copia hecha. Cancelar el selector no es un error: no dice nada.
- Queda en el Registro: **«Copia exportada»** con el nombre del fichero (sin contraseña ni ruta interna).
- Los ficheros temporales que haga falta crear se borran siempre, también si falla.

### 5.3 Última copia y aviso

- Gestión › Copias muestra **«Última copia: dd/MM/aaaa HH:mm · <nombre del fichero>»** o «Aún no hay ninguna
  copia».
- **Aviso tras el Z:** al terminar el cierre de caja, si la última copia tiene más de **7 días** (o no hay ninguna),
  sale «Hace N días que no hay copia» (o «Aún no hay ninguna copia de seguridad»):
  - si quien cierra es el **encargado**: «Exportar ahora» y «Más tarde»; «Exportar ahora» hace lo mismo que el
    botón de Copias (si falta la contraseña, lleva a fijarla);
  - si es **otra persona**: solo el texto con «el encargado la hace en Gestión › Copias» y «Entendido».
- «Más tarde» no apunta nada; el aviso vuelve en el siguiente Z mientras siga habiendo más de 7 días.

### 5.4 Documentación

- `planificacion.md`: la fase 7 redefinida (§1) y esta entrega; los puntos de nube quedan aparcados.
- `runbook.md`: cómo fijar la contraseña, exportar, dónde guardar y qué hacer si se olvida la contraseña.
- `funciones.md`: la pestaña Copias y el aviso.
- La copia lleva datos personales; `legal.md` (o donde corresponda) dice que va cifrada y se queda en una carpeta
  del propietario.

## 6. Pruebas

- La copia exportada se abre con la contraseña correcta y contiene las mismas filas que la base (al menos ventas,
  líneas, pagos, Z, registros fiscales, empleados y clientes); con otra contraseña no se abre.
- El fichero no contiene en claro datos conocidos de la base (por ejemplo, el nombre de un cliente o un NIF).
- Una venta cobrada mientras se exporta queda entera en la copia o fuera entera, nunca a medias.
- Un fallo al escribir no actualiza «Última copia» ni deja temporales.
- Contraseña: menos de 8 caracteres o las dos no coinciden no se guarda; cambiarla avisa.
- Aviso: con 8 días o sin copia aparece tras el Z; con 6 días no; el encargado ve «Exportar ahora», otro no.
- La pestaña solo la ve el encargado.
- **En el bar**, en la app de pruebas: fijar contraseña, exportar a Drive y a la tablet, comprobar que el fichero
  aparece en Drive; cerrar la caja de pruebas (imprime el Z, con aviso) para ver el aviso.

### 5.5 Lo que entra en la copia y lo que no (tras la revisión del constructor)

- **Entra la base de la caja entera**, como base SQLCipher completa cifrada con la contraseña de las copias, con
  su versión de esquema. La entrega 2 aceptará copias de la misma versión o anteriores (las migra con las
  migraciones de Room que ya existen) y rechazará las de una versión posterior.
- **No entra lo que vive fuera de la base y está atado al Keystore de la tablet:** el PIN del encargado, la clave
  del certificado de las comanderas, el rol de la tablet y lo guardado en los móviles. En una tablet restaurada,
  el encargado vuelve a fijar su PIN la primera vez (puede ser el mismo) y las comanderas se vuelven a emparejar,
  como ya dice el runbook al reinstalar.
- **La contraseña de las copias y la «Última copia» se guardan fuera de la base** (preferencias, la contraseña
  cifrada con el Keystore), para que no viajen dentro de la copia ni la copia diga una «Última copia» que no es
  ella.
- **Cifrado:** el de SQLCipher con contraseña (PBKDF2-HMAC-SHA512, 256.000 iteraciones por defecto, sal propia).

### 5.6 Más detalles fijados tras la revisión

- **Sin parar los cobros:** la foto se toma sin bloquear la escritura más de un instante (un cobro no puede
  esperar más de 1 s por la copia); si choca con una escritura, se reintenta, y si no se puede, falla con un
  mensaje sin dejar nada a medias.
- **Comprobar lo escrito:** antes de decir «Copia guardada», se vuelve a leer el fichero escrito y se comprueba
  que se abre con la contraseña y tiene la versión esperada. Que Drive lo suba después no es cosa de la app.
- **El aviso tras el Z** sale cuando el cierre ya ha terminado (Z impreso y cajón resuelto), solo en la caja
  (Core), sin bloquear nada. Quien cierra se toma de la sesión de la tablet en ese momento: si tiene rol de
  encargado ve «Exportar ahora»; si no (un camarero con permiso de cerrar caja), solo el texto.
- **Copias solo en la caja (Core)**: el «Guardar como» necesita la pantalla de la tablet; las comanderas no tienen
  esta pestaña.
- **Días:** días naturales en hora de Madrid entre la fecha de la última copia y hoy; más de 7 avisa.

## 7. Lo que queda al constructor

- Cómo se hace la foto coherente (por ejemplo, `sqlcipher_export` a una base adjunta, o copia de la base en modo
  WAL) y el formato exacto del fichero (cabecera mínima en claro: marca de la app y versión de formato).
- Si muestra progreso mientras exporta (la base hoy ocupa pocos MB).

## 8. Decisiones del asistente

- Pestaña «Copias» en Gestión, solo para el encargado.
- Extensión `.ltcopia` y nombre con fecha y hora de Madrid.
- Mínimo de 8 caracteres para la contraseña.
- Aviso tras el Z con umbral de 7 días; quien no es encargado solo ve el texto.
- «Más tarde» no se apunta; el aviso vuelve en cada Z.
- Evento «Copia exportada» en el Registro, con el nombre del fichero.
- La copia es la base entera; el PIN del encargado y el emparejamiento de las comanderas no viajan (§5.5).
- Contraseña y «Última copia» fuera de la base.
- La entrega 2 acepta copias de la misma versión de esquema o anteriores, no posteriores.
- Se relee el fichero para comprobarlo antes de dar la copia por hecha.
- Días naturales de Madrid; aviso solo en la caja y después de terminar el cierre.
