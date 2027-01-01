# Runbook

Qué hacer **cuando algo falla en el bar**, a las 21:30 de un viernes y con gente
esperando.

## Antes de nada

> **El bar sigue vendiendo.** Ninguna avería de este TPV impide cobrar en
> efectivo. Lo que falla es la comodidad, la copia o el informe. Si alguien está
> nervioso, que siga cobrando y que se mire después.

---

## Comanda en papel (procedimiento de emergencia)

Cuando las comanderas no llegan al Core (cae el Wi-Fi o el router) o el Core está
parado, **se vuelve al papel** sin esperar a que se arregle:

1. Los camareros apuntan la comanda en la libreta: **mesa, comensales, pase,
   cantidades y notas**, y la llevan a mano a cocina y a barra.
2. Se cobra en efectivo o en el datáfono **a mano**.
3. Cuando vuelve el sistema, se pasan las comandas en papel a sus mesas en el
   Core, para que la venta, el stock y la caja cuadren. La tarjeta cobrada a
   mano se registra como **tarjeta (manual)**.
4. Las hojas se guardan hasta el cierre de caja.

**Libreta y bolígrafo siempre en la barra.** Este procedimiento solo sirve si se
ha ensayado antes.

---

## Una comandera no conecta

| Síntoma | Causa probable | Solución |
|---|---|---|
| «Sin conexión con la caja» en un móvil | Ese móvil ha perdido el Wi-Fi | Activar el Wi-Fi y comprobar que está en la red del bar, no en datos móviles |
| Todas las comanderas sin conexión | Router o Wi-Fi caído, o el Core apagado | Mirar el Core; si está bien, reiniciar el router. Mientras, **comanda en papel** (las bandas, en [Las bandas de conexión del móvil](#las-bandas-de-conexión-del-móvil)) |
| «Este móvil se ha dado de baja» | El dispositivo se revocó | El encargado lo empareja de nuevo desde Gestión |
| La comanda no aparece en la mesa | No llegó a la caja: el móvil **no la envía solo** | Sigue guardada en el móvil: abrir la mesa y pulsar **Enviar** otra vez. No volver a teclearla; repetir el envío no duplica nada |

## El Core está apagado o colgado

**Todo depende de él.** Mientras no vuelve: comanda en papel.

1. Enchufar la tablet y encenderla (si está colgada, apagarla y volver a encenderla).
   Si tiene PIN o patrón de bloqueo, **desbloquearla**: hasta entonces la caja no se
   pone en marcha.
2. La caja **se pone en marcha sola** y atiende a los móviles sin abrir la app. Lo que
   quedara pendiente de imprimir puede salir en ese momento: eso **se pidió antes del
   apagado**. **Avisar a cocina y a barra**; lo que ya se haya hecho en papel **no se
   repite**. Sale la notificación **«Toca para abrir la caja»**, sin sonido.
3. Tocar la notificación (o el icono de la app) e identificarse, como siempre. Las
   cuentas abiertas siguen ahí: están guardadas en su base de datos.
4. Comprobar que las comanderas vuelven a conectar; cada móvil pide el PIN otra vez.
   **Si no conectan, abrir la app en la tablet.** Si siguen sin conectar, ver
   [Una comandera no conecta](#una-comandera-no-conecta).
5. Pasar al Core lo apuntado en papel.

**La caja no se pone en marcha sola** en estos casos; hay que abrir la app:

- Se ha **forzado la detención** de la app en los ajustes de Android. No volverá a
  arrancar al encender hasta que se abra otra vez.
- Se acaba de **actualizar** la app.
- Es la **app de pruebas**: solo la real arranca sola.

**Prevención:** el Core va siempre enchufado y en el SAI. **No hay avisos fuera del
bar:** una tablet apagada no avisa a nadie.

### El permiso de notificaciones

En Android 13 o posterior, la caja pide **una sola vez**, al abrirla, permiso para
enviar notificaciones: **aceptarlo**. Sin él todo funciona igual, pero no se ve
«Toca para abrir la caja»; se puede activar después en los ajustes de Android, en las
notificaciones de la app. Al abrir la app, la notificación pasa a «Atendiendo
comanderas». En Android 14 o posterior se puede descartar y la caja sigue en marcha.

### La banda de batería

Sale arriba en la **Sala** cuando la caja está abierta (hay turno) y la tablet **no
está enchufada**:

| Banda | Qué hacer |
|---|---|
| «Caja desenchufada · batería N %» (30 % o más) | Enchufar la tablet |
| «Batería baja: N %. Enchufa la caja ya» (menos del 30 %) | Enchufarla **ahora** y revisar el cargador, el cable y la corriente |

Se quita sola al enchufar o al cerrar la caja. Si la tablet está enchufada pero carga
mal, la banda no sale.

### «Caja apagada» en el Registro

Si la tablet se apagó (también por agotarse la batería), queda un apunte en
**Gestión › Registro**, a nombre de **«Caja»**, un minuto después de volver a ponerse
en marcha la app:

- «Caja apagada. Última señal HH:mm · encendida HH:mm»; si son días distintos,
  «Caja apagada. Última señal dd/MM HH:mm · encendida dd/MM HH:mm».
- «Caja apagada (la hora de la tablet no cuadra)»: revisar la fecha y la hora de la
  tablet.

**La última señal no es la hora exacta del apagado.** La caja la guarda cada minuto,
pero puede ser bastante anterior: con la pantalla apagada y desenchufada Android puede
retrasarla, incluso horas, y tampoco se guarda si la app estaba parada (por ejemplo,
actualizada y sin abrir). «Encendida» es la hora a la que se encendió la tablet, no a
la que se abrió la app.

Solo se apunta si la tablet **se reinició** y pasaron **5 minutos o más** entre la
última señal y el encendido (o si la hora no cuadra). Cerrar o actualizar la app sin
reiniciar la tablet no apunta nada.

## Se ha perdido un móvil de camarero

1. El gerente **revoca el dispositivo** en Gestión. Deja de poder conectar al
   instante.
2. Si el camarero sigue trabajando, empareja otro móvil.

El móvil perdido **no guarda ventas ni datos fiscales**: solo podía pedir cosas al
Core, y ya no puede.

---

## Comanderas

### Instalar la app en un móvil nuevo

No hace falta ordenador ni tienda de aplicaciones: la tablet reparte la app. El móvil y la
tablet tienen que estar en el **Wi-Fi del bar**.

1. En la tablet: **Gestión › Dispositivos › Repartir la app**. Sale un QR, el enlace escrito
   (algo como `http://192.168.1.x:8080/tizapos.apk`) y una cuenta atrás de 5 minutos.
2. En el móvil, leer el QR con la cámara y abrir el enlace. Si no tiene cámara, escribir el
   enlace en el navegador.
3. El navegador descarga el archivo y avisa de que puede ser dañino. Es normal: el enlace es de
   la tablet y no de internet. En el **navegador de Xiaomi** sale «El archivo puede ser dañino…
   ¿Desea descargar … de todos modos?»: pulsar **Descargar de todos modos**. Si ya se había
   descargado antes, pregunta «¿Desea descargar el archivo de nuevo?»: aceptar.
4. Ir a **Descargas** y abrir el archivo. Android pide permitir instalar desde el navegador:
   activarlo y volver.
5. Sale **Google Play Protect** con «Se recomienda analizar la aplicación». Pulsar **Más
   detalles** y luego **Instalar sin analizar**. **No pulsar «Analizar app»**: eso envía el archivo
   a Google.
6. Android pregunta «¿Quieres instalar esta aplicación?» (o «actualizar», si ya estaba): pulsar
   **Instalar**.
7. Abrir la app, elegir **Comandera** y [emparejarla](#emparejar-una-comandera).

**En el emulador, con Chrome**, es parecido: «Es posible que el archivo sea dañino» → **Descargar
de todos modos**; «Se necesita permiso» → **Ajustes** y permitir esta fuente; Play Protect igual.
Una instalación nueva pregunta además qué rol tiene la app.

- **Si el enlace no abre**: comprobar que el móvil está en el Wi-Fi del bar y no en datos
  móviles, y que la cuenta atrás no ha llegado a cero (si es así, el diálogo se cierra solo: volver a
  pulsar **Repartir la app**).
- Si la pantalla dice que **la tablet no tiene red**, revisar el Wi-Fi de la tablet. Si dice que
  **no se ha podido abrir**, reiniciar la app de la caja e intentarlo otra vez.
- El enlace funciona solo mientras la pantalla está abierta, y como mucho 5 minutos. Al
  salir de ella, se cierra.
- Si el navegador no deja descargar el archivo de ninguna manera, queda el plan B: instalarla por USB
  desde el ordenador, con el mismo APK que tiene la caja. En la tablet no hay ningún archivo que
  pasar: la caja reparte la app que tiene instalada.

### Actualizar un móvil

Cuando la caja tiene una versión más nueva, el móvil se lo dice al abrir la app, al meter el
PIN y al volver a conectar con la caja. **Nunca se obliga**, salvo que sea incompatible.

- **Banda «Hay una versión nueva: toca para actualizar»** en la Sala. Se puede ignorar y
  seguir trabajando. Para actualizar: tocarla.
- **Pantalla «Hay que actualizar»** (versión incompatible con la caja): el móvil no manda
  órdenes hasta actualizar. **Lo que no se había enviado se conserva.** Pulsar **Actualizar**.
- **Pantalla «Hay que actualizar la caja»**: la app del móvil es **más nueva** que la de la
  caja. No hay botón, porque no se puede volver a una versión antigua. **No hay nada que hacer en
  el móvil**: hay que actualizar la caja (por USB, desde el ordenador; ver [Publicar una versión
  nueva](#publicar-una-versión-nueva)). En cuanto la caja se reinicia con la versión buena, el
  móvil lo ve al reconectar y la pantalla desaparece sola. Mientras tanto, comanda en papel.

Al pulsar **Actualizar**:

1. Si hay un envío en camino, no se puede actualizar hasta que acabe: el botón **Actualizar**
   y **Reintentar** están desactivados, y la banda de la Sala dice «espera a que acabe el
   envío». Si quedan líneas sin enviar, se conservan.
2. La primera vez, el Xiaomi lleva a **«Instalar aplicaciones desconocidas»**: activar **Autorizar de
   esta fuente** y volver a la app; sigue sola.
3. Se descarga (barra de progreso; la pantalla no se apaga). Se comprueba que el archivo es
   el bueno, y si no lo es, se borra y se avisa.
4. **MIUI puede pedir una comprobación de seguridad**: un aviso de «Peligro» con una casilla y un botón **OK**
   que se activa tras unos segundos, o la huella o el PIN del propio móvil. Hacerla. Después sale la confirmación de Android
   («¿Quieres actualizar esta aplicación?») y Google Play Protect, igual que en la primera
   instalación: **Más detalles** y **Instalar sin analizar** (no «Analizar app»).
5. **Al instalar, la app se cierra** y hay que volver a abrirla: Android no la abre sola. Sigue
   emparejada y lo que no estaba enviado sigue ahí, pero **pide otra vez el PIN del camarero**: la sesión no se
   guarda en el móvil.

Se conservan el emparejamiento, el borrador y la caja guardada.

**Al terminar una actualización**, la app vuelve a la **Sala**, no a la mesa que estaba abierta.
Lo que se hubiera pedido sin enviar sigue guardado en el borrador de esa mesa.

Si algo falla:

| Mensaje | Qué hacer |
|---|---|
| «No se ha podido descargar» | Comprobar el Wi-Fi y pulsar **Reintentar** |
| «La caja está ocupada: inténtalo en un momento» | Ya hay 2 móviles descargando; esperar y **Reintentar** |
| «No hay espacio en el móvil» | Liberar espacio (fotos, descargas) y **Reintentar** |
| «La descarga no es correcta» | Se ha borrado el archivo; **Reintentar**. Si se repite, avisar |
| «No se ha podido instalar: avisa al encargado» | Ver [Si Android rechaza la instalación](#si-android-rechaza-la-instalación) |
| «Este móvil se ha dado de baja» | Estaba revocado: vuelve a la pantalla de emparejar; hay que [emparejarlo de nuevo](#emparejar-una-comandera) |

Mientras Android está instalando (**«Sigue los pasos de Android»**) hay un botón **Cancelar**. Sirve
si Android no llega a pedir la confirmación (por ejemplo, si se pulsó Inicio justo entonces): se
abandona la instalación y se vuelve a donde se estaba, con la misma banda o pantalla. Cancelar
la confirmación de Android tiene el mismo efecto.

Probado en el Xiaomi: si se corta el Wi-Fi a mitad de la descarga sale «No se ha podido
descargar» y el botón **Reintentar**. Si se cancela la confirmación de Android, se vuelve a la
pantalla de antes. Si el móvil estaba dado de baja y se pulsa **Actualizar**, vuelve a la pantalla
de emparejar.

El archivo de la app de pruebas (debug) pesa unos 51 MB; el de la versión definitiva (release), unos
30 MB. Con el Wi-Fi del bar la descarga tarda poco.

### Publicar una versión nueva

Quien prepara la release (con el ordenador, no en el bar):

1. **Subir siempre `versionCode`** en `app/build.gradle.kts` (y `versionName` si procede). Si no se
   sube, los móviles no ven la versión nueva: solo la ofrecen si el de la caja es mayor que el suyo.
   Android no avisa del descuido: rechaza un `versionCode` **menor**, pero uno **igual** se instala
   encima sin problema con `adb install -r`, y la caja y los móviles se quedan con APK distintos.
2. **Subir `PROTOCOLO_LAN` solo si se rompe la compatibilidad** entre móvil y caja
   (`domain/lan/Versiones.kt`). Añadir rutas no es romperla. Subirlo obliga a todos los móviles a
   actualizar antes de poder trabajar.
3. **Instalar la release encima, en la tablet, por USB.** La caja no se actualiza sola. Se instala
   con la misma firma, sin desinstalar (desinstalar borra la base de datos). Después, **abrir la app**
   en la tablet: tras actualizar no se pone en marcha sola.
4. Los móviles la ven **al reconectar con la caja** (al reiniciarse esta). Cada camarero decide
   cuándo actualizar, salvo que el protocolo haya cambiado.
5. **Escribir sus notas** en [versiones](versiones.md), para el bar.
6. **Guardar el instalable validado** en `PRIVATE/versiones/` con su número y commit
   (`tizapos-<versionName>-<commit>.apk`; hasta la 0.7.0, `laterraza-…`), fuera de git. Es el que se vuelve a instalar si hace falta.

| Versión | `versionCode` | Commit de `main` | Qué trae |
|---|---|---|---|
| 0.2.0 | 2 | hasta `9d86025` | Fases 1 a 7, fase 8 en ensayo, fiado con detalle e impresión y crear cliente al fiar |
| 0.3.0 | 3 | `edb0c8d` | Lo mismo que 0.2.0 en `9d86025`; primera con número propio |
| 0.3.1 | 4 | `89e9e7a` | Tiempo abierta en «d» y «h», formato único a la vista, la comandera vuelve a la sala sin preguntar si no queda nada sin enviar |
| 0.3.2 | 5 | `f5e7742` | La versión se ve en Gestión y en la sala del móvil; notas en [versiones](versiones.md) |
| 0.3.3 | 6 | `1dc0505` | Tickets de hoy en el móvil, solo para consultar |
| 0.3.4 | 7 | `d51250c` | «Producto» en la carta y «Referencia a inventario» en lugar de escandallo |
| 0.3.5 | 8 | `7c92fba` | Importar copia: se piden los últimos números emitidos, no los impresos |
| 0.3.6 | 9 | `8d2301e` | El botón «Actualizar» de los tickets del móvil se ve |
| 0.4.0 | 10 | `a802909` | Inventario clasificado (fase 1a): familias, tipo, proveedor y ubicación; importación v2; selector con buscador. La base pasa al esquema 18 |
| 0.4.1 | 11 | `aaec6ea` | Gestión › Stock: familias en una fila deslizable, menú «Más» y nombres legibles en las listas. Sin cambio de esquema |
| 0.5.0 | 12 | `17ac91c` | Carta íntegra (fase 1b): la referencia a inventario se guarda con el producto y es obligatoria en lo nuevo, «+ Desde inventario», «Sin referencia (n)», exportar la carta y menú «Más» en la carta; el aviso de una impresora se quita solo. Sin cambio de esquema |
| 0.5.1 | 13 | `36a5607` | «+ Desde inventario» propone el formato «Unidad». Sin cambio de esquema |
| 0.6.0 | 14 | `e7ecd2f` | Coste real (fase 2): coste medio de compra, coste guardado en cada salida, rendimiento en la referencia y «Más › Márgenes». Sin cambio de esquema |
| 0.7.0 | 15 | `337a841` | Elaboraciones propias (fase 3): elaborar un lote, repetirlo y deshacer el último; «Hay que elaborarlo» en los avisos. Sin cambio de esquema. En la tablet real desde el 2026-12-30 |
| 0.8.0 | 16 | `d301256` | TizaPOS: nombre e icono nuevos; las copias y la descarga para los móviles se llaman `tizapos-…`. Mismos datos, sin cambio de esquema. En la tablet real desde el 2026-12-30 |
| 0.9.0 | 17 | `c3bfaa4` | Ventana de inicio en una caja sin estrenar, restaurar sin PIN previo y bar de ejemplo que se puede borrar. Sin cambio de esquema. En la tablet real desde el 2026-12-30 |
| 0.10.0 | 18 | `a5c4d2a` | Gestión › Tarjeta: asistente de cobro, conexión con el datáfono de Comercia (sin probar con uno real) y datáfono simulado en el bar de ejemplo. Sin cambio de esquema. En la tablet real desde el 2026-12-31 |
| 0.11.0 | 19 | `fb8385a` | Platos fuera de carta, descripción, «Alérgenos revisados», [carta en la web](#la-carta-en-la-web) (apagada de fábrica) y avisos del cobro que se quedan a la vista. La base pasa al esquema 19. En la tablet real desde el 2027-01-01 |

Los móviles con `versionCode` 1 no tienen el actualizador: pasan a la 2 **una última vez por USB**.

> **La 0.4.0 cambia la base al esquema 18 y no tiene vuelta atrás.** Android no deja instalar una versión con
> `versionCode` menor encima, y una 0.3.x no sabe abrir una base del esquema 18. Para volver a la 0.3.x hay que
> desinstalar, instalar la 0.3.x e [importar una copia](#restaurar-una-copia-en-una-tablet-nueva) hecha **antes** de
> actualizar: una copia hecha con la 0.4.0 tampoco la abre («La copia es de una versión más nueva de la app»).
> Al importar esa copia se pierde todo lo hecho después de ella.
> **Haz una copia de seguridad antes de instalar la 0.4.0.** Ver
> [Al instalar encima: esquema 17 → 18](#al-instalar-encima-esquema-17--18).

> **La 0.11.0 cambia la base al esquema 19 y no tiene vuelta atrás.** Haz una copia de seguridad antes de instalarla. Una copia de la
> 0.10.0 se importa en la 0.11.0; una de la 0.11.0 no la abre la 0.10.0 («La copia es de una versión más nueva de la app»). Ver
> [Al instalar encima: esquema 18 → 19](#al-instalar-encima-esquema-18--19).

> **Una copia hecha con la 0.6.0 no se debe importar en una versión anterior.** El esquema es el mismo (18), así que una
> 0.4.x o una 0.5.x **la acepta sin avisar**, pero no conoce los apuntes «Coste cambiado» y no puede leer el libro de esos
> productos. Tampoco cuenta el rendimiento de las referencias. Instala antes la 0.6.0 o una posterior. Al revés no hay
> problema: una copia de la 0.5.1 se importa en la 0.6.0. Después, mira
> [lo que se ve nada más actualizar](#nada-más-actualizar-a-la-060).

> **Una copia hecha con la 0.7.0 no se debe importar en una versión anterior**, tampoco en la 0.6.0. El esquema sigue siendo
> el 18, así que **la acepta sin avisar**, pero no conoce los apuntes «Elaboración»: no puede leer el libro de lo elaborado ni
> el de lo que se gastó en ello. Instala antes la 0.7.0 o una posterior. Al revés no hay problema: una copia de la 0.6.0 se
> importa en la 0.7.0.

> **Antes de subir `PROTOCOLO_LAN` por primera vez** (hoy vale 1) hay que resolver dos cosas:
>
> - El sondeo de la pantalla «Hay que actualizar» no busca la caja de nuevo: si la caja cambia de
>   IP, el camarero se queda en la pantalla con «No se ha podido descargar» hasta salir de la app
>   y volver a abrirla.
> - La caja no comprueba el protocolo; la protección está solo en el móvil. Los móviles con
>   `versionCode` 1 no la tienen, así que todos deben haber pasado a la 2 antes de subirlo.

### Si Android rechaza la instalación

El móvil dice «No se ha podido instalar: avisa al encargado». Causas habituales:

| Causa | Qué hacer |
|---|---|
| Firma distinta (la misma app, compilada con otra clave; por ejemplo, la de pruebas hecha en otro PC) | Instalar el APK firmado con la misma clave. Desinstalar solo en una comandera (no guarda ventas) y volver a [instalarla](#instalar-la-app-en-un-móvil-nuevo) y emparejarla |
| Versión más antigua que la instalada | No se puede. Subir `versionCode` en la release y repartirla |
| Permiso de instalar desde esta fuente sin activar | Activarlo en los ajustes del móvil y repetir |
| Sin espacio en el móvil | Liberar espacio |

La app de pruebas y la real **no chocan**: son dos apps distintas para Android y se instalan una al lado de la otra. Un
móvil con la de pruebas emparejado con la caja real no se actualiza: al aceptar, se le instala aparte la real. Hay que abrir
esa, emparejarla y quitar la de pruebas del móvil.

**Nunca desinstalar la caja** para salir del paso: ver [Desinstalar y reinstalar](#desinstalar-y-reinstalar).

### Emparejar una comandera

1. En el móvil nuevo, [instalar la app](#instalar-la-app-en-un-móvil-nuevo) y elegir
   **Comandera** la primera vez (el rol no se cambia después).
2. En el Core: **Gestión › Dispositivos › Emparejar comandera**. Poner el nombre del
   móvil (por ejemplo «Móvil Ana»), elegir el empleado por defecto y pulsar
   «Mostrar QR».
3. En el móvil, escanear el QR. El código vale 5 minutos y sirve una sola vez.
4. En el Core aparece «¿Emparejar …?»: pulsar **Aceptar**.
5. En el móvil, elegir al camarero y poner su PIN.

El **escáner de QR** de Google se descarga la primera vez que se usa en cada
móvil: ese móvil necesita internet una vez.

### Emparejar con código (sin cámara)

Sirve si el QR no se lee, el móvil no tiene cámara o es el emulador.

1. En el Core, igual que antes: **Gestión › Dispositivos › Emparejar comandera**,
   nombre, empleado por defecto y «Mostrar QR». **Bajo el QR** salen la dirección
   (por ejemplo `192.168.1.x`), el código (`XXXX-XXXX`) y la huella corta
   (`XXXX-XXXX-XXXX-XXXX`).
2. En el móvil, en la pantalla de emparejar: **Emparejar con código**. Escribir la
   **dirección** y el **código** (da igual mayúsculas, guiones o espacios).
3. El móvil enseña la **huella** del certificado que ha encontrado. **Compararla con
   la de la tablet**: si no coincide, no seguir, porque no se está hablando con la
   caja.
4. Si coincide, confirmar. En el Core aparece «¿Emparejar …?»: **Aceptar**.
5. En el móvil, elegir al camarero y poner su PIN.

El código vale 5 minutos, sirve una sola vez y se anula tras 5 códigos mal puestos:
si el móvil dice que ha caducado, generar otro en el Core.

### Probar con el emulador

El emulador no ve el Wi-Fi del bar, pero llega a la tablet **a través del
ordenador**: usar la IP que la tablet tiene en el Wi-Fi (la que sale bajo el QR,
tipo `192.168.1.x`), con el ordenador en esa misma red. No tiene cámara, así que se
empareja **con código**. Una instalación limpia del emulador pregunta el rol:
elegir «Comandera».

### Revocar una comandera (móvil perdido o dado de baja)

**Gestión › Dispositivos › Revocar** en la fila del móvil. En la Sala o en una Cuenta, en unos 15 segundos como mucho
(la caja lo comprueba en cada latido del canal de eventos; sin canal, en menos de 30 segundos), el móvil muestra «Este móvil se ha dado de baja» y vuelve a emparejar.

### La IP de la tablet ha cambiado

Si el router le da otra IP a la tablet, el móvil la **encuentra solo por NSD**: en la
pantalla del PIN pone «Caja encontrada: vuelve a escribir el PIN» y basta con escribirlo.
Comprobado en móviles reales tras una caída del router.

- **Si el router bloquea NSD** (aislamiento de clientes entre dispositivos del Wi-Fi),
  el móvil no la encuentra y sigue en «Sin conexión con la caja». Solución: reservar
  la IP de la tablet en el router o **Emparejar de nuevo** en el móvil (el Core puede
  revocar antes la entrada vieja). Ojo: emparejar de nuevo **borra los pedidos sin enviar de
  ese móvil**; apuntarlos antes en papel.
- **Prevención:** reservar la IP de la tablet en el router (opción de DHCP,
  «reserva de dirección», tipo `192.168.1.x`). Así ni siquiera hace falta buscarla.

### Cambios de carta y calendario en las comanderas

Lo que se cambia en la tablet (franjas del **Calendario**, no disponibles, agotados,
platos) llega solo a los móviles, **sin salir de la mesa** en la que esté el
camarero: la caja avisa por el canal de eventos y la comandera vuelve a pedir la carta
al momento (solo la descarga si ha cambiado). Si el aviso se pierde, la pide igualmente
cada minuto. Probado el 31/10/2026: al ampliar «Cenas» en
Gestión › Calendario, el móvil pasó a «Cenas · hasta las 3:00» y mostró la carta de
cocina dentro de la mesa I2. Las capturas están en `PRIVATE/evidencias/`, fuera de
git.

La sala y la cuenta abierta se refrescan al momento con los avisos del canal de eventos.
Como red de seguridad, mientras están a la vista se releen cada 30 segundos con el canal
abierto y cada 5 sin él.

### El botón «Enviar» del móvil

- **Desactivado** (gris) cuando no hay nada sin enviar *de ese móvil*: la barra de
  abajo dice «Nada pendiente · total». Lo que se dejó sin enviar en la tablet se
  envía desde la tablet, o sale junto con lo siguiente que el móvil envíe en esa cuenta.
- **Activado** en cuanto se añade algo con la ventana de cantidad («N sin
  enviar · total»).
- Al pulsarlo sale **«Enviando…»** (no se puede cerrar ni volver a pulsar); si va
  bien, **«Enviada ✓»** y se cierra sola; si no, **«No se ha podido enviar»** con
  el motivo («Sin conexión con la caja. El pedido sigue guardado en el móvil», «Esta
  mesa ya se ha cobrado o anulado»…) y «Aceptar». El pedido sigue guardado en el móvil
  y se reintenta con «Enviar».

### Anular, invitar o anular cuenta desde el móvil

Piden el **PIN del encargado**: sale un campo en la ventana. Si quien tiene la sesión
del móvil es el **Encargado**, no se pide. La caja aplica en el móvil los mismos permisos
que en la tablet (ver [Qué puede hacer cada rol](#qué-puede-hacer-cada-rol)). Un PIN erróneo cuenta como en la tablet y, tras
varios fallos seguidos, bloquea la espera unos minutos.

### Sin conexión

Sin red entre el móvil y la caja, **marchar, precuenta, servir, anular, invitar y la
cuenta de barra no funcionan** (salen desactivados). **Añadir platos sí**: se guardan en
el móvil, pero no se envían solos: al volver la conexión hay que pulsar **«Enviar»**.

### Las bandas de conexión del móvil

El móvil mantiene un canal abierto con la caja. Cuando se pierde:

| Tiempo sin caja | Qué se ve |
|---|---|
| Hasta 3 s | Nada: un microcorte no se enseña |
| De 3 s a 15 s | «Buscando la caja…» |
| Desde los 15 s | «Sin conexión con la caja. Lo que añadas se guarda en el móvil» |

Al volver la caja, la banda se quita sola y el móvil relee la sala y las cuentas. Nada
se envía solo: lo añadido sin conexión espera a que el camarero pulse **«Enviar»**.

**Ojo:** si la red se cae sin un cierre limpio y nadie toca el móvil, la banda tarda
más. Medido una vez apagando el Wi-Fi de la tablet (2026-11-04): «Buscando la caja…» a
los 16 s y «Sin conexión» a los 26 s. Una caída del router no se ha cronometrado y puede
tardar algo más: el móvil espera hasta 35 s sin recibir nada antes de dar el canal por
muerto. Si el camarero toca algo antes, la comprobación es inmediata. Si se apaga el
Wi-Fi del propio móvil, «Buscando» sale a los 2-3 s y «Sin conexión» a los 15 s.

### Las bandas de impresora en el móvil

Si una impresora falla (sin papel, tapa abierta, no responde), el móvil enseña la misma
banda que la tablet, por ejemplo «Cocina: sin papel». Tocarla muestra cuántas comandas
quedan pendientes. **El móvil no reimprime**: se reimprime en la caja (Tickets ›
«Sin imprimir»). El móvil no ve la IP de la impresora ni el último error técnico: eso
está solo en la tablet.

### Reiniciar la caja

Al reiniciar la caja (la app del Core o la tablet), las sesiones se cierran: **cada móvil
pide el PIN otra vez**. No hace falta emparejar de nuevo. Tras reiniciar la tablet, la caja real
[se pone en marcha sola](#el-core-está-apagado-o-colgado).

### La caja real y la de pruebas a la vez

Si están abiertas las dos en la misma tablet, la segunda muestra «Las comanderas no
pueden conectarse» porque el puerto 8443 ya está ocupado. Cerrar la de pruebas. La real puede
estar en marcha sin verse, porque arranca sola al encender la tablet; la de pruebas no.

### La cuenta ha cambiado desde otro sitio

Alguien tocó la misma cuenta a la vez (la tablet u otro móvil) y la orden no se hizo. La
hoja ya enseña lo nuevo: revisarla y repetir la orden si sigue haciendo falta.

### El botón Atrás de la tablet

- En la **Sala** no hace nada (para no cerrar la caja sin querer).
- Dentro de una **cuenta** pide confirmación y, si se acepta, vuelve a la Sala en la
  pestaña de la zona de esa cuenta.

En el móvil, en la Sala tampoco hace nada. Dentro de una cuenta vuelve a la Sala sin
preguntar; solo pide confirmación si queda algo sin enviar.

### Reinstalar el Core

Cambia el certificado del Core: la huella fijada en las comanderas ya no vale.
Hay que revocar y **volver a emparejar todas las comanderas**.

### Primera vez en un dispositivo

- En una instalación nueva la app **pregunta el rol**: «Comandera» o «Caja (Core)».
  Solo hay una caja en el bar.
- Una instalación **que ya tiene base de datos** sigue siendo Core, sin preguntar.
- La **caja** pide además el [permiso de notificaciones](#el-permiso-de-notificaciones): aceptarlo.
- En la **debug**, para cargar la carta y la sala, copiar `carta-sala.json` a
  `/sdcard/Android/data/es.laterraza.tpv.debug/files/` **antes** de la primera
  apertura con base nueva. En Git Bash, anteponer `MSYS_NO_PATHCONV=1` a `adb`
  para que no cambie la ruta.
- En móviles **MIUI (Xiaomi)**, para instalar por USB hay que activar «Instalar vía
  USB» y «Depuración USB (ajustes de seguridad)» en las opciones de desarrollador.

---

## La impresora de cocina no imprime

1. Mirar el chip de la impresora en Sala o Cuenta: si pone «Sin respuesta», la
   impresora no contesta. Tocarlo enseña su estado, su IP y el último error.
2. No hay que desviar nada a mano: cuando una comanda agota sus intentos, la impresora
   queda caída y el Core manda solo las comandas al respaldo
   configurado del puesto (la de barra, para cocina) y lo dice en la banda
   «X no responde: las comandas salen por Y».
3. Arreglar la impresora (papel, tapa, cable, red) y tocar **Reintentar ahora**
   en el chip. Si no se toca, el Core la vuelve a mirar cada 30 s y la recupera
   solo cuando responde. Desde la 0.5.0 mira así todas las que no están listas, aunque no
   estén caídas: «Sin respuesta» (por ejemplo, apagada al abrir la app), «Sin papel»,
   «Tapa abierta» y «Con error» **se quitan solos** en unos 30 s, sin imprimir nada.
4. Lo que no llegó a salir está en Tickets › «Sin imprimir», con **Reimprimir**
   (el cajón no se reimprime: se abre con la llave).
5. Después, seguir el diagnóstico de la sección siguiente.

La TM-U220IIB es de impacto: si imprime muy claro, toca **cambiar la cinta**.

---

## El datáfono no responde o el resultado es dudoso

| Situación | Qué hacer |
|---|---|
| El datáfono no conecta | Cobrar en el datáfono a mano y registrar **tarjeta (manual)** (ver [Cobrar con tarjeta (manual)](#cobrar-con-tarjeta-manual)) |
| La app dice «No sabemos si se ha cobrado.» (solo con un datáfono conectado) | **No volver a cobrar.** Esperar a que la app consulte el estado o tocar **Comprobar ahora**; si no lo resuelve, mirar el datáfono y tocar **Resolver a mano** (ver [Cobrar con tarjeta integrada](#cobrar-con-tarjeta-integrada)) |
| «El datáfono no responde» o «no es el que se configuró» | **Gestión › Tarjeta › Probar la conexión**. Si el router le cambió la dirección, repetir el asistente con la nueva; la clave en blanco conserva la guardada. Mientras tanto, **tarjeta (manual)** |
| «Tarjeta denegada» o «Cobro cancelado», junto al total | La cuenta sigue sin cobrar. Cobrar otra vez o de otra forma. El aviso no se va solo: **Cerrar aviso** |
| «Cobro con tarjeta sin venta» | El datáfono ha cobrado y no hay venta. **Devolver el dinero en el datáfono** y después tocar **Ya lo he revisado** |
| El cliente dice que se le ha cobrado dos veces | Revisar los intentos de esa cuenta y los recibos del datáfono antes de devolver nada |

La app **no deja lanzar otro cobro** mientras haya un intento sin resolver, ni cambiar la cuenta, ni
cerrar la caja. Ver [ADR 0003](adr/0003-cobro-con-tarjeta.md).

---

## La impresora no imprime

### Diagnóstico

1. **Gestión › Impresoras › Imprimir de prueba** (solo el encargado). En la tablet sale el resultado
   («Última prueba: …»); el papel lleva la IP, el estado, las columnas y los puestos que la usan.
2. Desde un ordenador en la misma red, probar la conexión al puerto 9100
   ([cómo](manual-tecnico.md#4-red-local-y-puertos)).

### Causas y qué hacer

| Síntoma | Causa probable | Solución |
|---|---|---|
| No responde el 9100 | Impresora apagada o fuera de red | Comprobar que tiene luz y que está en la misma red |
| Responde pero sale en blanco | Sin papel, o papel mal puesto | Poner papel, abrir y cerrar la tapa |
| Sale `Ã±` en vez de `ñ` | Codificación | **Debe ser PC858** (`ESC t 19`). UTF-8 rompe los acentos |
| Imprime y se corta a medias | Papel gastado | Cambiar el rollo |
| Corta pero el cajón no abre | El cajón no está conectado a la impresora | El RJ-11 va del cajón a la impresora, no a la tablet |
| Va a medias y se para | Conexión intermitente | Verificar IP fija y que no cambie de IP por DHCP |

### Reintentos

Si no contesta, 3 intentos: 0 s, 2 s, 5 s. Si contesta que no tiene papel, que la tapa está
abierta o que hay un error, espera hasta 2 minutos. Después la impresora queda caída: las comandas salen
por el respaldo del puesto si lo tiene y, si no, el papel queda en Tickets ›
«Sin imprimir» para reimprimirlo a mano. La venta se conserva siempre. El sondeo
cada 30 s recupera la impresora sola cuando vuelve a responder. El mismo sondeo pone al
día el chip de las que no están listas sin haber caído; eso no cambia por dónde salen
las comandas. A la que tiene algo por imprimir no le pregunta: su estado se mira en cada intento.

---

## El cajón no abre

- **El cajón no tiene electrónica propia.** Es electromecánico y se acciona con
  un pulso de 24 V desde la impresora.
- Por eso **no hay conexión directa tablet-cajón**. Si el ticket sale bien y el
  cajón no, el problema es físico: el RJ-11 mal enchufado, o el cajón atascado
  con una moneda.
- Comando: `ESC p 0 25 250` = `0x1B 0x70 0x00 0x19 0xFA`.

---

## No hay conexión a internet

**No es una avería. Es el diseño.**

La app **no necesita internet para trabajar** y no envía ventas ni copias a ningún servidor. Lo único
que envía, si se ha activado, es [la carta a la web del bar](#la-carta-en-la-web). Sin internet sigue todo: cobrar, comanderas, comandas y mesas, imprimir, arqueo de
caja y exportar la copia a la tablet o a un pendrive.

| Qué sigue funcionando | Qué espera a que vuelva internet |
|---|---|
| Todo lo de la app | Que Drive suba la copia que ya está guardada en él |
| | Que la web del bar reciba la carta. A los 15 minutos sin noticias deja de decir qué hay hoy. Al volver, la caja la envía sola |

Ojo: **sin internet no es lo mismo que sin Wi-Fi**. Si el router sigue
encendido, la red local funciona y el servicio sigue entero.

---

## La carta en la web

Desde la 0.11.0, y solo si el encargado la activa en **Gestión › Carta en la web**. Qué hace y qué ve el cliente:
[funciones](funciones.md#gestión--carta-en-la-web-0110). Por dentro: [manual técnico](manual-tecnico.md#24-la-carta-en-la-web).

> **Si falla la web, el bar no se entera.** Se cobra, se pide y se imprime igual. No hay que parar nada para arreglarla.

### Qué dice la tablet y qué hacer

| Lo que dice | Qué hacer |
|---|---|
| **No hay conexión con la web** | Mirar si la tablet tiene internet y si la dirección está bien escrita. Se reintenta solo |
| **La conexión con la web no es segura** | Mirar la fecha y la hora de la tablet. Si están bien, el certificado de la web ha caducado o falla: avisar a quien la lleva |
| **La web no funciona ahora mismo** | Se reintenta solo. Si sigue, mirar en el servidor `clave.php` y los permisos de la carpeta (ver abajo) |
| **En esa dirección no contesta la web de la carta** | La Wi-Fi que pide entrar, la web en obras, la dirección mal escrita o que falta `recibir.php` |
| **La web no acepta la clave** | Escribirla otra vez, tal como está en el papel, y **Guardar la clave**. Si se cambió en el servidor, la nueva |
| **La tablet no puede leer la clave guardada** | Se reintenta solo. Si sigue, escribirla otra vez |
| **Otra caja está enviando la carta a esta web** | Hay otra tablet activada con esa web: dejar de enviar desde una de las dos |
| **La web no ha aceptado esta carta** | Se volverá a enviar al cambiar algo. Si sigue, es un fallo nuestro: avisar a quien lleva TizaPOS |
| **La caja no ha podido preparar la carta** | Se reintenta solo. Si sigue, cerrar TizaPOS y volver a abrirlo |
| **La carta no está llegando a la web** (más de 10 minutos) | **Enviar ahora**. Si no se arregla, cerrar TizaPOS y volver a abrirlo |
| **El envío está parado en esta tablet** | Cerrar TizaPOS y volver a abrirlo |
| **Desde aquí no se puede enviar a esa dirección** | Dejar de enviar y escribir otra. El bar de ejemplo y la app de pruebas solo envían a una dirección local |

**Se ve algo raro en la web y la tablet dice que va bien:**

| Qué se ve | Qué mirar |
|---|---|
| «Ahora estamos cerrados» con el bar abierto | **Gestión › Calendario**: a esa hora no hay ninguna franja |
| «Consúltanos» en los alérgenos de un producto | Falta la marca **Alérgenos revisados**. Se quita sola al cambiarle el nombre o la descripción sin mirar los alérgenos |
| «Consúltanos» en todos, y una hora vieja en «Carta actualizada el …» | Más de 15 minutos sin noticias de la caja: ya no se afirman |
| Salen familias que no deben | **Editar familia**, quitar **Se ve en la web** |
| Falta un plato fuera de carta | ¿Se ha tocado **Ofrecer hoy**? Se quita solo a las 6:00. ¿Su familia se ve en la web? |
| La carta con precios, sin decir qué está agotado | Más de 15 minutos sin noticias de la caja, o el servidor no manda las cabeceras `Date` y `Last-Modified` |
| La carta sin estilo, o siempre la carta fija | Algo ha modificado `carta/index.html` al subirlo o un plugin la cambia. Subirla tal como sale de `generar.py` |

### Instalar el receptor en el servidor

Lo hace quien lleva la web, **con el sí del titular**. Hace falta HTTPS y PHP 8. No usa base de datos.

1. **Copia de lo que hay.** Descarga la carpeta `carta/` del servidor y guárdala con la fecha.
2. **Genera la web** con los datos del bar, que están fuera de git ([web/LEEME.md](../web/LEEME.md)). Los precios de la carta fija tienen
   que ser los de la caja:

   ```
   python web/generar.py CARPETA_DEL_BAR CARPETA_DE_SALIDA
   ```

3. **Crea la clave** ([abajo](#crear-la-clave)).
4. **Prueba primero en otra carpeta** del servidor, con otra clave, y pasa `probar_receptor.py` contra ella
   ([desarrollo](desarrollo.md#probar-la-carta-en-la-web)). Al acabar, borra esa carpeta. **Nunca pases esa prueba contra la carta del bar:
   la sobrescribe.**
5. **Sube a `carta/`**, por este orden: `.htaccess`, `clave.php`, `recibir.php` y, al final, `index.html` **tal como sale**. No hace falta
   subir `clave.ejemplo.php`.
6. **Permisos:** PHP tiene que poder escribir en la carpeta y leer `clave.php`. Que nadie más pueda leer `clave.php`.
7. **Comprueba desde fuera**, con el navegador:
   - `carta/` enseña la carta fija;
   - `carta/clave.php` no enseña nada: página de error o en blanco;
   - `carta/recibir.php` contesta un error 405: solo admite envíos de la caja.
8. **Avisa a quien lleva el servidor** de que no borre ni cambie esos ficheros, y de que `carta.json` y los que empiezan por `.carta` los
   escribe la caja.
9. En la tablet, revisa **Lo que ve el cliente**, activa y mira la carta en un móvil. Marca un agotado y comprueba que sale en menos de un minuto.

La dirección `carta/` no se cambia: es la del QR impreso.

### Crear la clave

La clave **solo sirve para cambiar la carta**. No abre el servidor ni el resto de la web. Son 28 letras y números, en 7 grupos de 4.

```
python web/herramientas/clave.py --escribir CARPETA_FUERA_DE_GIT/clave.php
```

- La enseña **una sola vez**. Cópiala en papel, grupo a grupo, y dáselo al titular. No la mandes por mensaje ni le hagas una foto.
- Ese `clave.php` es el que se sube al servidor. No pisa uno que ya exista.
- La clave queda en tres sitios: el servidor, la tablet (cifrada) y el papel. No está en las copias de seguridad ni en el Registro.

### Cambiar la clave

Cuando se haya perdido la tablet o el papel, o la haya visto quien no debía.

1. Crea una nueva, como arriba, en un fichero nuevo.
2. Sustituye `clave.php` en el servidor. **Desde ese momento la anterior no vale.**
3. En la tablet, **Gestión › Carta en la web › Enviar ahora**. Dirá **La web no acepta la clave**: escribe la nueva y **Guardar la clave**.
4. Rompe el papel viejo.

Mientras tanto la web enseña la última carta; a los 15 minutos deja de decir qué hay hoy.

### Se ha perdido o roto la tablet

- **Perdida o robada: cambia la clave en el servidor cuanto antes.** Con eso la tablet perdida ya no puede tocar la carta.
- **Rota:** no hace falta cambiarla. Vale la del papel.

En la tablet nueva, después de [restaurar la copia](#restaurar-una-copia-en-una-tablet-nueva): **Gestión › Carta en la web**, dirección y clave, y
**Activar**. No va en la copia, así que hay que ponerlo a mano. **No borres nada en el servidor**: la numeración de los envíos sigue sola.

Mientras no haya tablet nueva, la web enseña los precios de la última carta, sin decir qué hay ni afirmar los alérgenos.

### Importar una copia con la carta en la web activada

> **Una copia de la 0.10.0 o anterior publica todas las familias**, también las bebidas: esas copias no saben qué familias se ocultan. Tampoco
> traen los alérgenos revisados.

La configuración de la web es de la tablet y no cambia al importar: la carta de la copia sale sola. Para que no pase:

1. **Antes de importar:** **Gestión › Carta en la web › Dejar de enviar**.
2. Importa la copia.
3. En **Gestión › Carta**, **Editar familia**: quita **Se ve en la web** en las que no deban salir.
4. Lee **Lo que ve el cliente** y activa otra vez.

Si ya se ha importado sin apagarla, oculta las familias cuanto antes: la web se corrige en menos de un minuto.

### Volver atrás

De menos a más. Prueba el primero antes que el siguiente.

1. **Dejar de enviar**, en la tablet. La web vuelve a la carta fija. Antes, mira que sus precios estén al día: es lo único que se verá.
2. **Si la tablet no está o no tiene internet:** cambia la clave y borra `carta.json` en el servidor. La página enseña la carta fija al
   momento. No borres `.carta.numero`.
3. **Si lo que falla es la página:** quita `recibir.php` y repón la carpeta `carta/` de la copia que hiciste al instalar.

La app no vuelve a la 0.10.0: el esquema de la base ya es el 19. No hace falta, porque con la carta en la web apagada no envía nada.

### Lo que no hay que hacer

- **Borrar `.carta.numero`** junto con `carta.json`: un envío antiguo volvería a valer.
- **Poner la carpeta `carta/` detrás de una caché** o de un plugin que comprima el HTML.
- **Editar `index.html` en el servidor.** Se cambia en el PC y se vuelve a generar.

Si un envío se corta a medias, el servidor se repone solo: en un minuto, normalmente, y en diez como mucho.

---

## La app se ha cerrado sola

Causas habituales:

| Causa | Cómo se comprueba |
|---|---|
| Batería agotada | Nivel de carga al llegar la tarde; si la tablet se apagó, [«Caja apagada» en el Registro](#caja-apagada-en-el-registro) |
| Falta de memoria | Cerrar otras apps |
| Un fallo real | Ver los logs |

**Prevención:** bloqueo de pantalla con espera larga y hacer caso a
[la banda de batería](#la-banda-de-batería). Una tablet que se apaga a mitad del
servicio es la avería más cara.

---

## Quién usa la tablet: identificarse, permisos y ventas por camarero

Desde la fase 4 (entrega 2) la tablet sabe **quién la usa**. Todo lo que se hace en
ella (abrir mesas, pedir, anular, cobrar, abrir la caja, el cajón, los informes) queda
en la venta, en la cuenta, en las líneas y en el Registro **a nombre de quien está
identificado**, no a nombre de un «Encargado» genérico. Especificación:
[roles y permisos](superpowers/specs/2026-11-06-fase4-caja-2-roles-permisos-design.md).

### Identificarse en la tablet

1. Al abrir la app sale **«¿Quién eres?»**: la lista de empleados en activo, el
   encargado incluido, y el teclado del PIN.
2. Toca tu nombre, escribe tu PIN y entra. Quien entra empieza en la Sala.
3. El **encargado** entra con el PIN de **Gestión › Permisos**; los **camareros**, con
   el PIN de su ficha en **Gestión › Personal**. Un camarero sin PIN no puede entrar:
   la tablet dice que hay que ponérselo en Gestión › Personal.
4. **Instalación nueva:** si el encargado aún no tiene PIN, al tocar su nombre la
   tablet pide **crearlo** y entra con él.
5. Un PIN erróneo usa el **mismo bloqueo que el móvil**: tras varios fallos seguidos
   hay que esperar unos minutos. Cada fallo queda en el Registro.

Arriba, en la Sala, aparece el nombre de quien está (por ejemplo **PACO ▾**). Al reiniciar la
app o al cerrarla con «Salir» se vuelve a pedir «¿Quién eres?». Un empleado dado de baja deja de salir en la lista y,
si tenía la sesión abierta, la pierde en la tablet y en el móvil.

### Cambiar de persona

Toca el nombre de arriba (**PACO ▾**) y **Cambiar de persona**. La tablet vuelve a «¿Quién
eres?»; las mesas y las líneas sin enviar no se tocan, siguen a nombre de quien las abrió.
Hazlo siempre al pasar la tablet a otro compañero: lo que se haga después se apunta al
que se identifique.

### La tablet vuelve a pedir quién eres

Pasa por cuatro motivos:

- **Se reinició la app.**
- **Se cerró con «Salir»** (botón de la Sala, «¿Cerrar el TPV?» › **Cerrar**). Cierra la sesión
  aunque no haya pasado el tiempo: al volver a abrir el TPV se pide otra vez. En el Registro
  queda «Salida de la tablet» con el motivo «Cierre de la app».
- **Pasó el tiempo sin tocarla.** Se fija en **Gestión › Permisos › «Cerrar la sesión de
  la tablet tras»**: 2, 5, 10, 15 o 30 minutos (por defecto 10). Cuenta desde el último
  toque (o la última tecla del teclado en pantalla). Con un **cobro o un diálogo abierto** la
  sesión **no caduca mientras se usa**; si se deja abandonado el tiempo entero, el **siguiente
  toque** cierra la sesión y sale «¿Quién eres?»: nadie puede seguir a nombre de otro con un
  cobro olvidado. Con **Gestión** abierta cuenta igual, y ahí un diálogo abandonado se cierra solo, sin esperar al
  siguiente toque. Hasta la 0.5.1 la sesión del encargado no se cerraba nunca con Gestión abierta. Lo ya guardado (mesas,
  líneas sin enviar) no se pierde. Si pasa en mitad de
  un recuento largo, basta identificarse otra vez. En el Registro queda «Salida de la
  tablet» con el motivo «Cierre por inactividad».
- **Se dio de baja al empleado** que estaba dentro («Salida de la tablet» con el motivo
  «Dado de baja»).

Cada entrada y cada salida queda en el Registro («Entrada en la tablet», «Salida de la
tablet»; con el motivo «Cambio de persona» al tocar **Cambiar de persona**).

### Qué puede hacer cada rol

| Acción | Camarero | Encargado |
|---|---|---|
| Abrir mesa o cuenta de barra; pedir, enviar, marchar, servir; precuenta | Sí | Sí |
| Quitar una línea sin enviar | Sí | Sí |
| Anular lo enviado, invitar, anular una cuenta con algo enviado | Con PIN del encargado | Sí |
| Anular una cuenta sin nada enviado (como quitar líneas sin enviar) | Sí | Sí |
| Cobrar en la tablet | Interruptor (por defecto sí) | Sí |
| Abrir la caja y apuntar entradas | Sí | Sí |
| Salidas de dinero | Con PIN del encargado | Sí |
| Abrir el cajón sin cobrar | Interruptor (por defecto sí), con motivo | Sí, con motivo |
| Informe X, cerrar la caja, reimprimir un Z | No (no se le ofrece) | Sí |
| Ver tickets del día y reimprimir un ticket | Sí | Sí |
| Marcar agotado | Interruptor existente | Sí |
| Entrar en Gestión | No (no se le ofrece) | Sí |
| Ventas por camarero | No | Sí |

- **Con PIN del encargado:** la tablet abre una ventana («Hace falta el encargado» al
  cobrar) y el **encargado escribe su PIN en ese momento**. En el Registro queda quién lo
  pidió y quién lo autorizó. Un PIN malo cuenta como fallo del camarero que lo pidió.
- **El encargado identificado** entra en Gestión sin escribir el PIN, y lo que necesita su
  autorización se hace sin pedirlo. **Salir de Gestión no cierra su sesión**: sigue en la tablet
  hasta que cambie de persona o caduque.
- **Solo hay un encargado**, el de la ficha fija del encargado. Una ficha de Personal con rol de
  encargado cuenta como camarero.
- Las **órdenes que llegan del móvil** siguen las mismas reglas: la caja las aplica al
  camarero que las envía.

### Interruptores de Gestión › Permisos

El encargado cambia tres ajustes en **Gestión › Permisos**. Cada cambio queda en el Registro
con el valor de antes y el de después.

| Ajuste | Qué hace | Por defecto |
|---|---|---|
| Los camareros pueden cobrar | Apagado: al pulsar **Cobrar**, el camarero necesita el PIN del encargado. Sin caja abierta no se comprueba el PIN, y tampoco en lo marcado «No» | Sí |
| Los camareros pueden abrir el cajón sin cobrar | Apagado: **Abrir cajón** pide el PIN del encargado | Sí |
| Cerrar la sesión de la tablet tras | 2, 5, 10, 15 o 30 minutos sin tocar la tablet. Se aplica al momento | 10 min |

Un cobro que sale adelante con el PIN del encargado deja en el Registro **«Cobro con PIN del
encargado»**, con el ticket y quién lo autorizó. Los cobros normales no añaden nada más.

### Motivos para abrir el cajón sin cobrar

**Abrir cajón** pide un motivo de una lista fija: **«Dar cambio»**, **«Error en un cobro»** u **«Otro»**.
Con «Otro» hay que escribir una **nota** y no abre sin ella. El PIN del encargado solo se pide si es
camarero y el interruptor está apagado. En el Registro queda el motivo (y la nota) y se guarda
en el turno, y el Z lo cuenta en las aperturas del cajón sin cobro.

### Ventas por camarero

- **Cuentan para quien abrió la mesa o la cuenta de barra**, no para quien cobró. Una mesa abierta en
  el móvil por Paco y cobrada en la tablet por el encargado cuenta para Paco; el cobro queda a
  nombre del encargado.
- Las cuentas **de antes de esta versión** y las que no tienen autor cuentan para el **encargado**.
- Solo se cuentan las **ventas completadas**, igual que en el Z (no las anuladas).
- **El X y el Z** llevan el bloque **«Por camarero»**: una línea por camarero con tickets e importe,
  de mayor a menor importe. El Z **guarda al cerrarse los nombres** de quien abrió, de quien cerró
  y de los camareros, y la copia sale con ellos aunque después se renombre una ficha. Un Z
  anterior a esta versión se reimprime como siempre, sin ese bloque.
- **Gestión › Ventas por camarero** (solo encargado): al entrar enseña la jornada de hoy.
  **Día anterior**, **Hoy** (vuelve a la jornada en curso) y **Día siguiente** mueven el día; **Elegir fechas** abre un
  calendario para un día o un rango de jornadas. Sale una tabla Camarero · Tickets · Importe con
  el **Total**, o «No hay ventas en esas fechas».

> **Aviso para probar:** cobrar, el cajón, el X y el cierre **imprimen o abren el cajón** de verdad.
> Avisa antes.

---

## Cobrar con tarjeta (manual)

Sin un datáfono conectado, se cobra en el
terminal y después se apunta en el TPV. La forma de pago se llama **«Tarjeta (manual)»**. La
«Tarjeta» sin «manual» solo sale con un datáfono activado en **Gestión › Tarjeta**
(ver [Cobrar con tarjeta integrada](#cobrar-con-tarjeta-integrada)).

1. **Cobra primero en el terminal** de Comercia y espera a que salga aprobado, con el comprobante en
   la mano.
2. En el cobro de la cuenta (mesa o barra), toca **Tarjeta (manual)**, junto a **Cobrar** (efectivo) y
   **A cuenta**. La tablet pide el **«Nº de operación del recibo»** del terminal: escríbelo en el
   teclado numérico (solo dígitos, de 1 a 20; los espacios se quitan). **Cobrar** solo se activa con un
   número válido. **Cancelar** vuelve sin cobrar y la cuenta sigue abierta.
3. Si no tienes el recibo a mano, toca **Sin recibo**: cobra igual, sin número, y el cobro queda
   marcado para completarlo al cerrar la caja.
4. Se cierra la cuenta como en efectivo y sale el ticket con **«Pagado con tarjeta · Op. 123456»**
   (sin número, solo «Pagado con tarjeta»). **No abre el cajón** y no pide entregado ni cambio. Ya no
   sale la pregunta «¿Cobrado en el terminal de tarjeta?».

Necesita la **caja abierta de la jornada** y los mismos permisos que cobrar: el interruptor «Los
camareros pueden cobrar» y, si está apagado, el PIN del encargado, que se pide **después** del número.
En el Registro queda «Cobro con tarjeta (manual)» con el número (o «sin recibo»), con quién lo pidió y,
si hubo PIN, quién lo autorizó.

**Saldar un fiado con tarjeta** funciona igual: con **Tarjeta (manual)**, antes de saldar sale el campo del número
y, si cambias el importe o la forma de pago, la tablet **olvida el número** escrito. El justificante
lleva «Op. 123456» fijo, tal como se escribió al cobrar.

Un número ya puesto **no se cambia**; un «Sin recibo» se puede completar después (ver el cierre).
La reimpresión del ticket (COPIA) enseña el número que haya en ese momento, aunque se completara
después del cobro. El justificante del fiado, no: sus datos se congelan al guardarlo.

**Al cerrar la caja**, la tarjeta manual sale en el X y en el Z en su **propia línea «Tarjeta (manual)»**
de «Por forma de pago» y **no entra en el esperado del cajón** (no es dinero que esté en él). Si queda
algún cobro sin número, el X y el Z añaden la línea **«Sin nº de operación: N»** (si N es 0, no sale).

### Cuadrar con el cierre del terminal

En **Cerrar caja** hay un paso **«Cobros con tarjeta del turno»**, después del aviso de cuentas abiertas
y **antes del recuento**. Solo sale si en el turno hubo cobros con tarjeta manual (de cuentas o de
fiados).

1. Arriba pone **«N cobros · total»** (en singular, «1 cobro»). **Compáralo con el cierre del terminal
   de Comercia**: su total y su número de operaciones.
2. Debajo, **«Sin recibo (n)»** va primero, con un botón **Añadir nº** en cada cobro. Después, **«Con
   número»**, por hora, con su «Op. …».
3. Para completar un «Sin recibo»: toca **Añadir nº**, escribe el número del recibo y toca **Guardar**.
   Solo sale el botón si quien está en la caja puede cobrar sin PIN; como el camarero no cierra caja,
   en la práctica es el encargado, que es quien cierra: a mitad del cierre no se pide PIN. Un número
   ya puesto se ve, pero no se cambia, y queda en el Registro como «Nº de operación añadido».
4. **Volver** regresa al aviso de cuentas abiertas si lo hubo; si no, sale del cierre. **Seguir al
   recuento** pasa al recuento ciego. No hace falta completar nada para seguir: lo que quede sin
   número sale en el Z.

**Si no cuadra con el terminal:**

- **Importe distinto:** falta apuntar un cobro o hay uno apuntado de más. Busca primero los
  **«Sin recibo»**: con el recibo del terminal delante, complétalos con **Añadir nº**.
- **Número distinto:** compara los «Op. …» de la lista con los del resumen del terminal; un número mal
  escrito no se puede cambiar; revisa el cobro en **Tickets**.
- Lo que siga sin cuadrar queda a la vista: el Z deja la línea **«Sin nº de operación: N»** con los
  cobros sin completar. El motivo del cierre solo aparece si el efectivo no cuadra y no sirve para
  explicar la tarjeta.

Los cobros con tarjeta manual anteriores a esta versión que sigan en el turno abierto al instalar
cuentan como «Sin recibo». Un cobro de un turno ya cerrado no sale en el cierre; se ve en Tickets.

> **Aviso para probar:** cobrar imprime el ticket. Avisa antes.

---

## Cobrar con tarjeta integrada

Hay tres maneras de tener datáfono:

| Datáfono | Dónde | Cómo se activa |
|---|---|---|
| **Comercia**, por la Wi-Fi | Cualquier caja | **Gestión › Tarjeta › Datáfono conectado (Comercia)**: dirección, certificado, clave, prueba y **Activar** |
| **Simulado** | Bar de ejemplo y app de pruebas | El mismo asistente, con **«Usar el datáfono simulado»** |
| **Lector virtual de SumUp** (sandbox) | Solo la app de pruebas, sin otro activado | Las tres claves de `local.properties` (ver [Desarrollo](desarrollo.md#claves-de-los-proveedores-de-pago)) |

**Con Comercia no se ha probado todavía ningún datáfono real.** El primer cobro, pequeño: comprueba el importe y el número en el
recibo del datáfono, y devuélvelo allí si era una prueba. TizaPOS no hace devoluciones de tarjeta.

En el bar de ejemplo y en la app de pruebas, un datáfono de Comercia real también usa sus pantallas de prueba: no cobra dinero.

Lo que sigue describe el cobro con el lector de SumUp; con los otros dos cambia solo dónde se aprueba.

> **Antes de probar:** el **Virtual Solo** (virtual-solo.sumup.com) debe estar **abierto en una pestaña del
> navegador**; con la pestaña cerrada el lector está OFFLINE y el cobro no llega. **Cobrar imprime el ticket**
> (sin abrir el cajón) y **cerrar la caja imprime el Z**: avisa antes.

### Cobrar

1. En el cobro de la cuenta, con datáfono, sale **«Tarjeta»** encima de **«Tarjeta (manual)»**. Sin datáfono
   (sin claves) no sale.
2. Toca **«Tarjeta»**. Hace falta la caja abierta de hoy y el permiso de cobrar (si el camarero no puede, pide
   el PIN del encargado **antes** de llamar al datáfono). Sale **«Tarjeta · <importe>»**, **«Esperando al
   datáfono…»** y **«Pide al cliente que pase la tarjeta»**.
3. En el Virtual Solo, aprueba con **Pay**. La cuenta se cierra sola, sale el ticket con **«Pagado con
   tarjeta · Op. <código>»** (el código de transacción de SumUp) y no se abre el cajón.
4. Otros finales: **«Tarjeta denegada»** (con el motivo si lo hay; también si SumUp rechaza la petición, con
   «SumUp rechazó el cobro (HTTP n)») y **«Cobro cancelado»**: la cuenta sigue abierta y se puede cobrar de
   otra forma, incluida **Tarjeta (manual)**. Desde la 0.11.0 el aviso **se queda junto al total**, con «La cuenta sigue sin
   cobrar.», hasta tocar **«Cerrar aviso»**, volver a cobrar o abrir otra cuenta. Si se canceló con **«Cancelar»** en la tablet,
   es un aviso breve.
5. **«Cancelar»** pide al datáfono que cancele, y **solo vale si el cliente aún no ha pasado la tarjeta**. Si
   el datáfono dice que no, la pantalla sigue esperando el resultado: no se da por cancelado sin que lo
   confirme.
6. **El cobro no depende de la pantalla:** si sales de ella, el cobro sigue y se aplica solo al acabar. Al volver a
   abrir el cobro de esa cuenta, la app vuelve a la pantalla de espera o a la de «No sabemos…».

Cada llamada al datáfono tiene un **tiempo máximo de 15 segundos**, y la espera del resultado llega hasta
**unos 90 segundos** con SumUp y **150 segundos** con Comercia. Pasado ese tiempo, o si se cae la red, el cobro pasa a «desconocido».

### Mientras hay un cobro sin acabar

La cuenta queda **bloqueada**: no se puede añadir, quitar, anular, invitar, mover ni cobrar de ninguna
forma, ni desde la tablet ni desde los móviles. El error es **«Hay un cobro con tarjeta en curso en esta
cuenta»**. Los móviles lo enseñan sin actualizarse (no cambia el protocolo). En la sala, la mesa se ve igual
que siempre.

### «No sabemos si se ha cobrado.»

Si no hay respuesta a tiempo, se corta la red o se cierra la app a mitad, sale **«No sabemos si se ha
cobrado.»** con **«Comprobando con el datáfono…»**. **No cobres otra vez.**

- La app consulta sola cada 10 segundos mientras la pantalla está abierta, y **al arrancar** retoma todos
  los intentos pendientes (uno cortado a mitad se trata como desconocido). Si la consulta da un resultado, se
  aplica solo: un aprobado cierra la cuenta con su venta y su ticket.
- **«Comprobar ahora»** fuerza la consulta (por ejemplo, al volver la wifi).
- Si no se aclara, **«Resolver a mano»**. Lo hace el **encargado**; el camarero necesita el PIN del encargado
  (permiso `RESOLVER_COBRO_TARJETA`). Pregunta **«Mira el datáfono: ¿se cobró este importe?»**:
  - **«Sí se cobró»**: pide el **número de operación del recibo** (o **Sin recibo**) y cierra la cuenta con su
    venta y su ticket. En el Registro queda «Cobro con tarjeta resuelto a mano».
  - **«No se cobró»**: la cuenta queda libre y se puede cobrar de otra forma.
  - **«Sí se cobró» vale con la caja abierta aunque sea de otro día**: la venta entra en esa caja (como un
    aprobado del datáfono) y así se puede cerrar. Sin ninguna caja abierta, queda como «Cobro con tarjeta sin
    venta» para devolverlo.
  - **No se resuelve a mano mientras el datáfono aún espera ese cobro** (el cliente todavía puede pasar la
    tarjeta): sale **«El datáfono aún está esperando este cobro»**. Si el cobro se quedó colgado y ya no
    espera, la pantalla de cobro lo enseña como desconocido, con «Comprobar ahora» y «Resolver a mano».
  - Un cobro resuelto a mano **no se vuelve a consultar** y no cambia. Pero si el datáfono aprueba **después**
    un cobro marcado «No se cobró», queda en el Registro como **«Cobro con tarjeta sin venta»** (motivo
    «resuelto a mano como no cobrado», importe y «Op. <código>») y en el aviso del cierre: **hay que
    devolverlo en el datáfono** (o, si la cuenta aún no se cobró de otra forma, comprobarlo con el cliente).
- **Caso sin consulta posible:** SumUp no deja poner una referencia propia al cobro del lector, así que si se
  pierde la respuesta justo al enviarlo, la app no puede buscarlo y **solo queda «Resolver a mano»**.

### Al cerrar la caja

- Si en **cualquier cuenta** hay un cobro con tarjeta sin resolver, **«Cerrar caja» no deja seguir**. Es el
  primer paso del cierre y dice **«Hay un cobro con tarjeta sin resolver en la mesa <X>»**, con el importe y
  **«Resolver a mano»** ahí mismo (sin abrir la mesa y sin necesidad de red). Solo se puede **Volver**. Al
  resolver, el cierre sigue solo; si fue «No se cobró», la cuenta abierta sale en «Hay cuentas sin cobrar».
  Si algo falla al resolver (por ejemplo, otro lo resolvió antes), el aviso sale en ese mismo paso.
- Un cobro que **aún espera al datáfono** sale con **«Esperando al datáfono…»** y sin «Resolver a mano»:
  sigue bloqueando el cierre. La lista se vuelve a leer sola cada pocos segundos; cuando el cliente paga o el
  datáfono deja de esperar, desaparece o pasa a tener «Resolver a mano».
- El paso **«Cobros con tarjeta del turno»** incluye también los cobros con **Tarjeta**: salen en «Con número»
  con su «Op. <código>» y cuentan en «N cobros · total». Los resueltos a mano con **Sin recibo** salen en «Sin
  recibo» y se completan con **Añadir nº**, igual que los de la tarjeta manual. Los automáticos ya traen su
  código y no se editan.
- Si un cobro aprobado no pudo crear la venta (la cuenta ya no estaba abierta o había cambiado), el mismo
  paso lo enseña como **«Cobro con tarjeta sin venta: revisa y devuelve en el datáfono»**, con hora e importe.
  También sale así un aprobado que llegó después de marcarlo «No se cobró».
  En la pantalla de cobro, desde la 0.11.0, el aviso **se queda** con el importe, la operación y la cuenta hasta tocar **«Ya lo he
  revisado»**. Tocarlo solo quita el aviso: **no devuelve el dinero**.
  No bloquea el cierre, pero **hay que devolver ese importe en el datáfono**.
- En el X y el Z, el total de tarjeta suma **Tarjeta** y **Tarjeta (manual)**.

### Registro

«Cobro con tarjeta» (con el ticket y «Op. <código>»), «Cobro con tarjeta sin venta» y «Cobro con tarjeta
resuelto a mano» (con quién resolvió y, si hizo falta el PIN, quién lo autorizó). **Ningún dato de tarjeta**
(ni número, ni caducidad, ni últimos dígitos) se guarda ni se imprime.

### Pruebas en el bar (tablet de pruebas)

| # | Prueba |
|---|---|
| 1 | Cobrar con «Tarjeta» y aprobar en el Virtual Solo: ticket con «Op. …» |
| 2 | Cobrar y denegar o cancelar en el lector: la cuenta sigue abierta |
| 3 | «Cancelar» en la tablet antes de pasar la tarjeta |
| 4 | Cortar la wifi a mitad: «No sabemos si se ha cobrado.»; volver la wifi y «Comprobar ahora» |
| 5 | Cerrar la app a mitad de un cobro y volver a abrirla: retoma el intento |
| 6 | «Resolver a mano»: «Sí se cobró» y «No se cobró» |
| 7 | Cerrar caja con un intento sin resolver (bloquea) y después resuelto |
| 8 | Instalar la release encima en la tablet real: sin cambios a la vista y la base pasa del esquema 16 al 17 |

---
## La caja del dinero: abrir, apuntar y cerrar

En esta parte, «la caja» es el cajón del dinero y su turno, no la tablet. Hay **un
turno por día de trabajo** (la jornada). Sin turno abierto de hoy **no se puede
cobrar ni abrir el cajón**; mesas, comandas, precuentas y comanderas funcionan igual.
Todo lo que se hace aquí queda en el Registro de Gestión.

> **Aviso:** el cobro en efectivo, los movimientos de caja y **Abrir cajón** **abren el cajón** de verdad.
> El informe X y el cierre **imprimen** (el Z), pero no abren el cajón. Avisa antes
> si hay clientes cerca o papel por cambiar.

### Abrir la caja

1. En la Sala, toca **Caja › Abrir caja**. También se abre sola la pregunta al
   cobrar o abrir el cajón sin turno.
2. Si el encargado ya fijó el fondo, la tablet dice «Comprueba que hay 150,00 € de
   cambio». Cuenta lo que hay y toca **Es correcto**.
3. Si no coincide, toca **No coincide**, escribe lo que hay de verdad y un motivo
   (es obligatorio). Ese pasa a ser el fondo del turno y queda apuntado.
4. Si el encargado aún no fijó el fondo, solo hay que escribir lo que hay.

Abrir la caja lo puede hacer cualquiera. La jornada cuenta desde la hora de inicio
(por defecto las 06:00): un turno abierto a las 02:00 del día 5 es del día 4. Esa hora y
el fondo fijo se cambian en **Gestión › Caja**.

### Movimientos de caja

Para meter o sacar dinero que no es una venta: **Caja › Movimiento de caja**.

1. Elige **Entrada** o **Salida**, escribe el importe y elige el motivo.
2. Entradas: Cambio, Reposición de fondo, Otro. Salidas: Pago a proveedor, Retirada a
   caja fuerte, Otro. Con «Otro» hay que escribir una nota.
3. Toca **Apuntar**. Una **salida pide el PIN del encargado** si quien está identificado es
   camarero (el encargado no lo escribe); una entrada, no. El cajón se abre.

Un movimiento apuntado no se puede borrar ni cambiar. Si te equivocas, apunta otro
que lo compense (con una nota que lo explique).

**Abrir el cajón sin cobrar** (botón **Abrir cajón** de la Sala; después **Abrir**) pide un **motivo de la
lista** («Dar cambio», «Error en un cobro» u «Otro», con nota) y, si el interruptor de los
camareros está apagado, el PIN del encargado. Queda en el turno y sale en el Z. Ver
[Quién usa la tablet](#quién-usa-la-tablet-identificarse-permisos-y-ventas-por-camarero).

### Informe X: cómo va el día

**Caja › Informe X**, solo para el encargado (al camarero no se le ofrece; el encargado
identificado no escribe el PIN). Imprime lo mismo que el cierre,
con la hora de **cuando se imprime**, pero sin recuento. No cierra nada y no se
guarda: se puede pedir las veces que haga falta.

### Cerrar la caja

Solo el encargado (al camarero no se le ofrece). **Caja › Cerrar caja**:

1. **Cuentas sin cobrar.** Si hay mesas o cuentas de barra abiertas, la tablet las
   enumera. Puedes **Cerrar igualmente**: no cuentan en este turno y se cobrarán
   en el siguiente.
2. **Cobros con tarjeta del turno** (solo si los hubo con tarjeta manual): se comparan con el
   cierre del terminal y se completan los «Sin recibo». Ver
   [Cuadrar con el cierre del terminal](#cuadrar-con-el-cierre-del-terminal). Toca **Seguir al
   recuento**.
3. **Recuento ciego.** Escribe cuántos billetes y monedas hay de cada tipo, o toca
   **Escribir el total** si ya lo sabes. Todavía **no se ve lo que debería haber**:
   así el recuento es honesto. Toca **Continuar**.
4. **Resultado.** Verás lo esperado (fondo + ventas en efectivo + cobros de fiado en
   efectivo + entradas − salidas), lo contado y la diferencia: **«Sobran»**, **«Faltan»** o **«Cuadra»**.
   Si no cuadra, elige el motivo de la lista (Cambio mal dado, Venta sin cobrar,
   Entrada o salida sin apuntar, Error al contar, Otro). Con «Otro», escribe una nota.
5. **Retirada.** La tablet dice «Retira X € y deja el fondo de 150,00 €». Retira ese
   dinero de la caja y deja el fondo. Si lo contado no llega al fondo, lo avisa y no
   hay nada que retirar.
6. Toca **Cerrar caja**. Se guarda todo de una vez y
   sale el **Z** (Z-0001, Z-0002…).

**Volver** en el resultado **borra el recuento**: hay que contar otra vez. Es a
propósito, para que el recuento siga siendo ciego. Volver antes de cerrar no guarda
nada. Si la tablet se reinicia en mitad del cierre, el recuento a medias se pierde;
el turno sigue abierto.

Una vez cerrado, el turno, el recuento y el Z **no se pueden cambiar**. Si algo
estaba mal, se explica en el motivo o se corrige en el turno siguiente con un
movimiento.

Si la impresora falla al sacar el Z, el cierre **ya está guardado**: reimprímelo
desde Tickets › Cierres.

Cuando el cierre termina, si hace **más de 7 días** que no hay copia (o no hay ninguna), sale el
aviso de [Copias de seguridad](#el-aviso-tras-el-z).

### Caja sin cerrar de otro día

Si ayer no se cerró, al cobrar o abrir el cajón sale «Hay una caja sin cerrar del
día 4: ciérrala antes». **No se cobra hasta que el encargado la cierre.**

1. **Caja**: la tablet enseña solo **Cerrar caja** (no deja apuntar movimientos).
   Un camarero no ve ni ese botón: el encargado tiene que identificarse
   (**Cambiar de persona**).
2. Haz el cierre como siempre, con recuento. El encargado identificado no escribe
   PIN. El Z es de la jornada de ayer, no de hoy.
3. Después, **Abrir caja** para el turno de hoy.

### Reimprimir un cierre

**Tickets › Cierres** lista los Z, del más reciente al más antiguo, con jornada, total
y descuadre. Toca uno para ver su resumen; **Reimprimir** (solo el encargado) saca otro. La copia sale
marcada **COPIA** si el original ya salió. Es siempre el mismo Z: no se recalcula, y
lleva los datos del bar de **cuando se cerró**, aunque después se hayan cambiado.
Si el Z anterior aún se está imprimiendo, espera a que termine.

### Lo que cuenta el Z

- **Por camarero:** tickets e importe según quien abrió cada cuenta (ver
  [Ventas por camarero](#ventas-por-camarero)). Los Z anteriores a la entrega 2 no lo llevan.
- **Anulaciones:** las líneas anuladas de las cuentas que se cobraron en este turno.
- **Invitaciones:** las invitadas valoradas al **precio de la carta de hoy** (si el
  plato ya no está en la carta, 0 €).
- **Cobros «a cuenta»:** salen en «Por forma de pago», pero no en las sumas de
  efectivo y tarjeta del turno.
- **Tarjeta (manual):** sale en «Por forma de pago» en su propia línea, **fuera del esperado**. Se
  compara con el cierre del terminal de Comercia (ver
  [Cobrar con tarjeta (manual)](#cobrar-con-tarjeta-manual)). Si queda algún cobro sin número de
  operación, añade la línea «Sin nº de operación: N».
- **Fiado pendiente:** el bloque **«Fiado pendiente»** da lo que deben **todos los clientes en ese momento**
  (**Total pendiente** y **Clientes con deuda**), no solo lo fiado en el turno: las deudas de días anteriores
  cuentan, y también las de un cliente dado de baja. Un cliente con **«Saldo por revisar»** no suma y se
  dice aparte. Los Z guardados antes de esta versión no lo llevan. El mismo total sale arriba de
  **Gestión › Clientes**.
- **Cobros de fiado:** el bloque **«Cobros de fiado»** da el número y el importe por forma de pago
  de los justificantes del turno. Solo sale si hubo cobros; sin ellos, el papel es el de siempre. Su
  **efectivo suma al esperado** del cajón; la tarjeta manual, no. No suman en «Ventas» ni en el IVA.
  Va en el X y en el Z; los Z guardados antes se reimprimen igual.
- Las **propinas** no pasan por la caja.

---

## Los descuadres de caja no cuadran

Esto **no es un fallo del sistema**: es información. Un descuadre es lo que el
arqueo sirve para detectar. Se calcula así: **contado − esperado**, y el esperado es
el fondo + las ventas en efectivo + los cobros de fiado en efectivo + las entradas − las salidas.

| Causa habitual | Cómo se comprueba |
|---|---|
| Entrada o salida sin apuntar | Repasar el Z (apartado «Entradas y salidas») y el Registro |
| Cobro hecho por error, o con otra forma de pago | Repasar los tickets del turno en Tickets. Una venta cobrada **no se puede anular** en la app |
| Cambio mal dado | Mirar los tickets en efectivo del turno y lo entregado |
| Fiado cobrado en efectivo | Mirar «Cobros de fiado» en el X o el Z: su efectivo está en el esperado |
| Cuenta cobrada en el turno equivocado | Una cuenta abierta antes de cerrar cuenta en el turno en el que se **cobra** |
| Fondo de apertura distinto | El Registro solo muestra «Fondo X», es decir, lo contado al abrir; no muestra el fondo fijo ni el motivo |
| Error al contar | Volver a contar en el siguiente cierre; el recuento guardado no se toca |
| Propinas mezcladas con la venta | Las propinas van fuera de la caja |

Al cerrar, la tablet obliga a elegir un motivo si no cuadra. El descuadre y su
motivo se guardan en el Z y se consultan en Tickets › Cierres. **No se borran ni se
corrigen.**

---

## Error «la base de datos no se puede abrir»

**Esto es grave. No reinstalar la app.**

La app se queda en una pantalla con «No se ha podido arrancar. …» y el motivo.

| Qué hacer | Por qué |
|---|---|
| **No** desinstalar ni reinstalar | Se perderían las ventas y la cadena fiscal |
| No borrar datos de la app ni restablecer la tablet | Igual que arriba; además se pierde la clave, y sin ella la base no se abre nunca más |
| Hacer una foto de la pantalla y, con un ordenador, guardar el [logcat](manual-tecnico.md#logs) | El motivo decide el arreglo |
| Después, reiniciar la tablet una vez | Puede ser un fallo pasajero; reiniciar no borra la base |
| Contactar, y seguir con la [comanda en papel](#comanda-en-papel-procedimiento-de-emergencia) | Si falta una migración, se arregla instalando **encima** una versión corregida |
| Buscar la última [copia exportada](#copias-de-seguridad) (`.ltcopia`) y su contraseña | Es lo único que se puede recuperar en otra tablet |

**Copiar el fichero de la base no sirve.** Está cifrado con una clave que vive en el Keystore de esa tablet y no se puede
sacar: en otro aparato no se abre. Además, Android no deja leer por USB los datos privados de la app real. Lo que hay dentro
solo lo puede abrir la app, en esa misma tablet.

Causa típica: se desplegó una versión con una migración que falta. Por eso el
proyecto **no usa `fallbackToDestructiveMigration()`**: sin él, Room falla al
abrir en vez de borrar los datos. Ver [Modelo de datos](modelo-datos.md).

---

## Un código QR no se lee

La app **no lee códigos de productos**: eso no está hecho. El único QR que lee es el de
[emparejar una comandera](#emparejar-una-comandera), con el escáner de Google Play Services, que necesita
internet la primera vez. Si no lo lee o el móvil no tiene esos servicios,
[emparejar con código](#emparejar-con-código-sin-cámara).

---

## Desinstalar y reinstalar

En una **comandera** no hay riesgo: no guarda ventas. Basta con emparejarla de
nuevo.

En el **Core**, **solo con autorización explícita**. Antes:

- [ ] No hay cuentas abiertas
- [ ] El turno de caja está cerrado
- [ ] **Se ha exportado una copia** (ver [Copias de seguridad](#copias-de-seguridad)) y el
      fichero está fuera de la tablet. Se recupera con [Restaurar una copia en una tablet nueva](#restaurar-una-copia-en-una-tablet-nueva)
- [ ] La contraseña de las copias está apuntada fuera de la tablet

Desinstalar borra la base de datos local, y con ella todas las ventas y toda la
cadena fiscal local. Lo único que lo salva es la copia exportada, que se importa en una caja sin ventas.

---

## Se ha perdido la clave de firma

Sin la clave de firma (`PRIVATE/firma/release.jks` y su contraseña), Android
no deja instalar una versión nueva encima de la que hay: rechaza el APK por
firma distinta. Lo primero es recuperar el almacén de la copia de seguridad y
volver a crear `keystore.properties` (ver [desarrollo](desarrollo.md#firmar-release)).

Si no hay copia, la única salida es desinstalar e instalar con una clave nueva,
y desinstalar borra la base de datos: antes, seguir la lista de
[Desinstalar y reinstalar](#desinstalar-y-reinstalar). **Nunca desinstalar para
salir del paso**. Hoy no hay servidor (la nube está aparcada): todas las ventas viven solo en la
tablet, y solo una [copia exportada](#copias-de-seguridad) las salva.

---

## Olvido del PIN del encargado

El PIN no se puede recuperar: se guarda derivado con PBKDF2 y cifrado con el
Keystore de la tablet. Si se olvida, se borra y la próxima vez que se elija al
encargado en «¿Quién eres?» la tablet pide crear uno nuevo. Hace falta la tablet conectada por USB con la depuración
activada.

    adb shell am broadcast -n es.laterraza.tpv/es.laterraza.tpv.data.gestion.BorrarPinReceiver -a es.laterraza.tpv.BORRAR_PIN

En la versión de depuración el paquete es `es.laterraza.tpv.debug`, pero la
clase del receptor sigue siendo la misma, así que hay que escribirla entera:

    adb shell am broadcast -n es.laterraza.tpv.debug/es.laterraza.tpv.data.gestion.BorrarPinReceiver -a es.laterraza.tpv.BORRAR_PIN

El receptor está protegido con el permiso `DUMP`: ninguna otra app puede lanzarlo. Queda el
evento «PIN borrado por adb» (`PIN_RESET`) en el registro. Los fallos y la
espera también se ponen a cero.

---

## Fichaje: entrar, salir y corregir

Desde la fase 4, entrega 3, los camareros **fichan** entrada y salida en la tablet, con su nombre y PIN. El encargado **no ficha** (es el titular). El móvil no ficha y las comanderas no cambian. Especificación: [fichaje](superpowers/specs/2026-11-08-fase4-caja-3-fichaje-design.md).

### Fichar

1. En «¿Quién eres?» pulsa **Fichar**, o en la Sala **PACO ▾ › Fichar**. Solo sale quien puede fichar: camareros en activo y dentro de su vigencia; el encargado no sale.
2. Elige el nombre y escribe el PIN (el mismo de la tablet y del móvil).
3. Sin tramo abierto, el botón dice **Fichar entrada**; con uno abierto, **Fichar salida · desde las HH:mm**.
4. Al confirmar se ve «Entrada fichada a las HH:mm · NOMBRE» (o «Salida fichada…») unos 3 segundos y se vuelve donde se estaba. **Fichar no abre la sesión** de la tablet: se puede fichar y luego entrar, o al revés.

**Salida pendiente:** si el camarero dejó un tramo abierto de otro día, al fichar la entrada nueva sale «Tu salida del 07/11 quedó sin fichar: díselo al encargado». El tramo viejo sigue «Sin salida».

**Varias entradas y salidas por jornada:** un tramo de 20:00 a 02:00 es de la jornada de su entrada (hora de inicio de jornada, 06:00 por defecto en **Gestión › Caja**).

### El aviso al entrar

Si un camarero entra en la tablet sin un tramo abierto de hoy, ve «No has fichado la entrada», con **Fichar ahora** (abre Fichar con él elegido) y **Seguir sin fichar**. No bloquea. El encargado nunca ve el aviso.

### Temporales y vigencia

En la ficha del empleado (**Gestión › Personal**) hay **Desde** (por defecto hoy) y **Hasta** (opcional; vacío = indefinido). **Alta rápida de un temporal:** nombre, PIN y Hasta, con «Indefinido», «Solo hoy», «Fin de semana» y «Elegir fecha». La vigencia se cuenta por jornada de negocio: «hasta el 08/11» trabaja hasta el inicio de la jornada del 09/11. La lista muestra «Indefinido», «Hasta el 08/11», «Vencido el 01/11» o «Desde el 10/11»; los vencidos van al final y se pueden ocultar.

Fuera de su vigencia no aparece en «¿Quién eres?», ni en Fichar, ni en la lista del móvil, y si tenía sesión en la tablet o en el móvil, la pierde. El encargado puede cambiar Desde y Hasta cuando quiera; cada cambio va al Registro con el antes y el después.

### Corregir, anular y añadir

En **Gestión › Fichajes** (solo el encargado): elige empleado (o todos) y día o rango de jornadas. La lista agrupa por jornada, con entrada, salida («Sin salida» destacado), duración y total del día. Las marcas «Corregido», «Añadido» y «Anulado» (tachado, sin sumar) aparecen en cada tramo; al tocar un corregido se ve su historial.

- **Corregir** la entrada y/o la salida (también pone la que falta).
- **Anular** un fichaje por error: queda tachado y no suma.
- **Añadir** un tramo para quien olvidó fichar: queda marcado «Añadido por el encargado».

Siempre con **motivo de lista fija**: «Olvidó fichar», «Fichó a otra hora», «Fichaje por error» y «Otro» (nota obligatoria). Se hacen en diálogos con teclado de hora; los errores del dominio se muestran y no se guarda nada si la salida es anterior a la entrada, hay horas futuras o se solapa con otro tramo vigente.

**Nada se borra:** corregir o anular **crea una versión nueva** y la anterior queda sustituida. En el Registro quedan «Fichaje corregido», «Fichaje anulado», «Fichaje añadido», «Entrada fichada», «Salida fichada» y «Vigencia cambiada».

### Exportar y sacar el CSV de la tablet

**Gestión › Fichajes › Exportar**: un empleado o todos, un mes o un rango de jornadas.

- **Imprimir** en la impresora de caja: por empleado y jornada, tramos con entrada y salida, total del día, **total por empleado** («Total NOMBRE») y total del periodo, y marcas «Corregido», «Añadido», «Anulado», «Sin salida», «En curso» y «Reloj dudoso». Las duraciones y los totales salen en **horas y minutos** («7 h 30 min», «45 min»). La cabecera dice «Empleado» a la izquierda y, a la derecha, el nombre o «Todos» (sin dos puntos). No abre el cajón. Si no hay impresora de caja, sale «Sin impresora configurada».
- **Guardar CSV** en la carpeta **Descargas** de la tablet: `fichajes_2026-11.csv` si es un mes entero, `fichajes_2026-11-01_2026-11-30.csv` si no. Separador `;`, UTF-8 con BOM, una fila por tramo vigente o anulado. Al guardar avisa «Guardado en Descargas: fichajes_2026-11.csv».

Mientras Imprimir o Guardar CSV trabajan, los botones se bloquean: una segunda pulsación no hace nada, así que no salen dos papeles ni dos ficheros.

Cada exportación va al Registro: «Fichajes exportados», con el **formato** (CSV o Papel), las **fechas** del rango (una sola si es un día) y el **fichero** si fue CSV.

Para sacar el CSV de la tablet:

1. Conecta la tablet al portátil **con un cable USB** y desbloquéala. Si la tablet pregunta para qué
   es la conexión, elige **Transferencia de archivos**.
2. En el portátil, abre la tablet en el explorador de archivos, entra en el almacenamiento interno,
   carpeta **Download** (Descargas), y copia el fichero `fichajes_*.csv`.
3. Ábrelo en el portátil con Excel (importar, separador `;`, origen UTF-8) o con un editor de texto. Las tildes salen intactas por el BOM.

En Android 9 o anterior (API 26–28) sale «Exportar CSV necesita Android 10 o superior». La tablet y el Xiaomi del bar son API 29 o más.

**Conservación 4 años.** Los fichajes no se borran nunca, lo que cubre la conservación de 4 años (RD-ley 8/2019; referencia a comprobar en el BOE).

### Al instalar encima: esquema 9 → 10

Instalar encima conserva empleados, ventas y Z. Los empleados que ya existen quedan **desde la jornada de negocio en curso al migrar, indefinidos** (el día anterior si se instala antes de la hora de inicio de la jornada); ninguno pierde su ficha. Se prueba instalando encima de una caja de pruebas que aún tenga el esquema anterior.

---

## Inventario: productos de stock y sus movimientos

Desde la fase 5, entrega 1, el encargado lleva en **Gestión › Stock** los productos que se
compran y se gastan (harina, aceite, cajas de refrescos…) y sus existencias. Especificación:
[inventario, entrega 1](superpowers/specs/2026-11-12-fase5-inventario-1-productos-design.md).
La pestaña es **solo del encargado** (identificado en la tablet o con su PIN).

> Las existencias cambian cuando alguien apunta algo aquí, **cuando se cobra una venta de un formato con
> escandallo** (ver [Escandallos](#referencias-a-inventario-escandallos-qué-gasta-cada-formato-y-cuándo-se-descuenta)), cuando
> se anula algo que se gastó, y cuando se confirma un recuento (ver
> [Mermas y recuentos](#mermas-y-recuentos-lo-que-se-pierde-y-lo-que-hay-de-verdad)).

### Dar de alta un producto

1. **Gestión › Stock › Añadir producto.** Escribe el **nombre** (no se puede repetir entre los
   productos activos, sin distinguir mayúsculas), elige la **unidad**, el **coste por unidad (€)**,
   la **existencia inicial** y, si quieres, el **mínimo**. Si no sabes el coste, pon 0: sale «Sin coste» hasta que se
   ponga (ver [El coste medio](#el-coste-medio-cuánto-cuesta-lo-que-hay)).
2. Clasifícalo (ver [Familias, tipo, proveedor y ubicación](#familias-tipo-proveedor-y-ubicación)): la
   **familia** es obligatoria («Elige la familia» si falta); el **tipo** viene como «Materia prima»; el
   **proveedor** y la **ubicación** son opcionales.
3. El alta deja el primer apunte del libro, «Existencia inicial», aunque sea 0. El alta queda en
   el Registro («Producto de stock dado de alta») con su familia, tipo, proveedor y ubicación.

### Familias, tipo, proveedor y ubicación

Desde la versión 0.4.0 (fase 1a de la revisión de carta e inventario; especificación:
[clasificación del stock](superpowers/specs/2026-12-18-inventario-clasificacion-elaboraciones-trazabilidad-design.md))
cada producto de stock lleva cuatro datos de clasificación, que son **solo del encargado** y quedan en el Registro:

- **Familia** (Cervezas, Vinos, Huerta…). Son 15 de serie, en este orden: Cervezas, Bebidas sin alcohol, Vinos,
  Licores y destilados, Cafetería, Aperitivos y snacks, Carnicería y casquería, Charcutería, Pescadería y marisco,
  Huerta, Huevos y lácteos, Panadería, Despensa y salsas, Congelados y elaborados, Consumibles y limpieza. No son
  las familias de la carta. Un producto antiguo puede seguir sin familia; se ve en el grupo **«Sin familia»**.
- **Tipo**: «Materia prima» (el que viene), «Elaboración propia» (se hace en casa: una salsa, un fondo) o «Mercancía» (se
  compra y se vende tal cual).
- **Proveedor**: opcional. No viene ninguno de serie: se dan de alta en **Más › Proveedores**.
- **Ubicación**: opcional. Vienen Almacén, Cámara, Congelador y Barra.

**La lista de Gestión › Stock.** Sale **agrupada por familia**, en el orden de las familias, con **«Sin familia»**
al final. Encima: el buscador «Buscar por nombre» (sin distinguir mayúsculas ni tildes), «Ocultar los de baja» y una
fila de chips, que se desliza con el dedo: **«Todas»**, una por cada familia que tiene algún producto a la vista (con «Ocultar los de baja» marcado, no sale la familia cuyos productos están todos de baja) y **«Sin familia»** si los hay. El buscador, el chip y
«Ocultar los de baja» se combinan. La ficha enseña «Familia: … · Tipo: …» y «Proveedor: … · Ubicación: …».

**«Familias», «Proveedores» y «Ubicaciones»**, en el botón **Más** (hasta la 0.4.0, a la vista), abren la lista de cada uno, con **«+ Nueva familia»**
(«+ Nuevo proveedor», «+ Nueva ubicación») y, en cada fila, **↑ ↓** (cambiar el orden), **Cambiar nombre** y
**Dar de baja** (o **Recuperar**). El nombre no se puede repetir en su lista (ni de baja, sin distinguir mayúsculas
ni tildes). **No se da de baja** una familia, un proveedor o una ubicación que usa algún producto de stock activo: la
tablet dice cuál («La usa 1 producto de inventario activo: …», «La usan 2 productos de inventario activos: …», o «Lo usa» / «Lo usan» si es un proveedor); cámbialos de familia antes. Nada se borra.

**Cambiar datos** de un producto (en su ficha) también cambia la clasificación. La familia no se puede quitar si ya
la tenía; el proveedor y la ubicación sí. Un producto antiguo sin familia se puede seguir editando (por ejemplo, solo
el coste) sin elegirla. Si lo que tiene un producto está de baja se conserva y sale «(de baja)», pero no se ofrece
a otros.

> **Para qué sirve el tipo.** «Mercancía» decide, desde la 0.5.0, qué ofrece
> [«+ Desde inventario»](#lo-que-se-vende-tal-como-se-compra--desde-inventario) en la carta. «Elaboración propia», desde la
> 0.7.0, pone el botón [«Elaborar»](#elaborar-salsas-fondos-y-guisos-hechos-en-casa) en la ficha y «Hay que elaborarlo» en
> los avisos. El proveedor y la ubicación se guardan y se ven, pero **de momento no cambian nada más**.
> **Todavía no está hecho** el cuadre entre ventas y existencias (llega en otra fase de la revisión).

### Las unidades

- Solo hay tres: **ud**, **kg** y **L**. No hay gramos ni mililitros: se escribe en la unidad
  grande, con coma decimal. **250 g se escribe 0,25 kg** y **33 cl se escribe 0,33 L**.
- Las cantidades admiten **hasta tres decimales** (1,25 kg, 0,333 L). En **ud** van **sin
  decimales**. Una cantidad mal escrita da «Cantidad no válida».
- La unidad **no se cambia** una vez creado el producto. Si te equivocaste, da de baja el producto
  y crea otro.

### Las existencias

- **No se editan a mano**: son la **suma del libro** del producto. Toca una fila para abrir su
  ficha y ver el libro, del más reciente al más antiguo, con fecha, tipo, cantidad con signo,
  coste, motivo o nota y quién lo apuntó.
- Los movimientos son ocho:
  - **Existencia inicial:** lo que había al dar de alta el producto.
  - **Entrada de mercancía:** suma lo que has recibido.
  - **Corrección:** suma o resta para corregir un error al apuntar.
  - **Venta:** lo que gastó una venta al cobrarse (ver [Escandallos](#referencias-a-inventario-escandallos-qué-gasta-cada-formato-y-cuándo-se-descuenta)).
  - **Merma:** lo que se perdió sin venderse (ver [Mermas y recuentos](#mermas-y-recuentos-lo-que-se-pierde-y-lo-que-hay-de-verdad)).
  - **Recuento:** el ajuste de un recuento confirmado.
  - **Coste cambiado:** se cambió el coste a mano con existencias. No lleva cantidad: «Coste cambiado · 0,45 €/ud».
  - **Elaboración:** un lote de una elaboración propia. Suma en lo elaborado y resta en lo gastado. Al deshacerlo sale
    «Elaboración deshecha», al revés (ver [Elaborar](#elaborar-salsas-fondos-y-guisos-hechos-en-casa)).
- **Desde la 0.6.0, cada salida guarda el coste que tenía el producto en ese momento.** Las ventas y las correcciones lo
  enseñan por unidad («Venta · T-000123 · -2 ud · 0,45 €/ud»); si no se sabía, no sale. Las mermas y los recuentos enseñan
  su valor. Lo apuntado antes de la 0.6.0 no se rellena: esas ventas y correcciones siguen sin coste.
- **Valor del almacén** (al pie de la lista): existencias × coste actual de cada producto activo (ver
  [El coste medio](#el-coste-medio-cuánto-cuesta-lo-que-hay)). Las existencias negativas cuentan como 0.

### El coste medio: cuánto cuesta lo que hay

Desde la 0.6.0, el coste de un producto es la **media de lo que costó lo que hay en el almacén**, no el de la última
compra. Un ejemplo con refrescos:

| Qué pasa | Existencias | Coste medio | Última compra |
|---|---|---|---|
| Hay 24 ud compradas a 0,40 € | 24 ud | 0,40 € | 0,40 € |
| Entran 24 ud a 0,50 € | 48 ud | **0,45 €** (21,60 € entre 48) | 0,50 € |
| Se venden 12 ud | 36 ud | 0,45 €: vender no lo cambia | 0,50 € |
| Llegan 12 ud de regalo, a 0 € | 48 ud | **0,34 €** (16,20 € entre 48) | 0,50 €: un regalo no es una compra |

- La **lista** enseña el coste actual. La **ficha**, los dos si son distintos («Coste medio: 0,45 €/ud · Última compra:
  0,50 €/ud»), o uno solo («Coste: 0,40 €/ud»).
- **Sin existencias, o en negativo, vale el de la última compra.** La entrada siguiente empieza la media de nuevo.
- **«Sin coste»** es un producto a 0 €: no se sabe lo que cuesta. Ese 0 **no entra en la media**. Si cuentas 50 ud sin coste
  y después entran 24 a 0,45 €, las 74 pasan a costar 0,45 €.
- Solo cambian la media una **entrada**, un **lote elaborado** con coste (y deshacerlo) y **cambiar el coste a mano**. Ventas,
  mermas, correcciones y recuentos, no.
- En una elaboración propia, la ficha dice **«Último lote»** en lugar de «Última compra».
- Con el coste actual se calculan el valor del almacén, el de las mermas y los recuentos, y el coste y el margen de la
  [carta](#el-coste-calculado-y-el-margen).
- Se redondea al céntimo por unidad.

**Orden recomendado la primera vez:** primero el [recuento](#hacer-un-recuento), después los costes (con **Cambiar datos**
en cada ficha) y por último las [referencias a inventario](#hacer-una-referencia-a-inventario) de la carta.

#### Nada más actualizar a la 0.6.0

- **Es normal** que los productos que estaban a 0,00 € salgan como **«Sin coste»**, y que en
  [«Márgenes»](#los-márgenes-de-toda-la-carta) casi toda la carta esté bajo **«Sin margen todavía»**. No se ha perdido nada:
  faltan los costes y las referencias, y cada producto sube a la lista en cuanto los tiene.
- **Revisa en la ficha los costes que cambiaste a mano antes de la 0.6.0** en productos que ya tuvieran entradas o existencias
  iniciales a otro precio. Aquellas versiones no apuntaban el cambio en el libro, y ahora la media sale del libro. Ejemplo:
  24 ud a 0,40 €, otras 24 apuntadas a 5,00 € por error y el coste corregido a 0,45 €. Al actualizar sale «Coste medio:
  2,70 €/ud · Última compra: 0,45 €/ud». Se arregla con **Cambiar datos**, poniendo otra vez 0,45.
- Si lo que había estaba a 0 € y le pusiste el coste a mano, no hay que hacer nada: la primera entrada lo cuenta. Con 50 ud
  a 0,45 € y 24 que entran a 0,60 €, el coste queda en 0,50 €. En el libro sale antes de la entrada un «Coste cambiado ·
  0,45 €/ud» que apunta la tablet sola; en el Registro solo está la entrada.

### Entrada de mercancía

1. En la ficha, **Entrada de mercancía**: escribe la **cantidad** (mayor que 0), el **coste por
   unidad** (viene relleno con el de la última compra) y, si quieres, una nota.
2. Mientras escribes, debajo del coste sale **cómo quedará**: «El coste medio pasará de 0,40 € a 0,45 €/ud». Si no había
   existencias, o la media aún no se sabía, dice «El coste pasará de…»; si el producto no tenía coste, «El coste será 0,45 €/ud». Si no cambia, no
   sale nada. **Si la cifra es rara, revisa el precio antes de guardar.**
3. Al guardar, las existencias suben, el coste medio se recalcula y el de esta entrada queda como **última compra**.
4. **Un regalo se apunta con coste 0.** La tablet pregunta antes de guardar y dice cómo queda: «¿Entrada sin coste? El coste
   medio pasará de 0,45 € a 0,34 €/ud». La última compra no cambia. Si no es un regalo, toca **Cancelar** y escribe el
   precio.
5. **Un regalo que llega sin existencias** no tiene con qué promediar: vale lo de la **última compra** y la entrada siguiente
   promedia con ese coste. Con la última compra a 1,20 €, entran 10 ud de regalo y cuestan 1,20 €; si después entran 10 a
   2,00 €, las 20 quedan a 1,60 €. Si quieres que el regalo cuente como gratis, pon el coste con **Cambiar datos** después
   de la segunda entrada (aquí, 1,00 €). Si tampoco había última compra, sigue «Sin coste».

**Una entrada con el precio mal escrito.** Hay 24 ud a 0,40 € y entran 24 a 0,50 €, pero se escribe 5,00: el coste medio
sale a 2,70 € en vez de a 0,45 €. Se arregla en la ficha, con **Cambiar datos**: escribe en **Coste por unidad (€)** lo que de
verdad cuesta de media lo que hay (0,45) y **Guardar**. Todas las existencias pasan a ese coste, y en el libro queda «Coste
cambiado · 0,45 €/ud». La entrada equivocada no se borra. Lo ya vendido conserva el coste con el que salió.

### Corregir un apunte

1. En la ficha, **Corrección**. **Elige «Sumar» o «Restar»**: no viene ninguno marcado, y sin
   elegir la tablet dice «Elige si se suma o se resta». Después, la cantidad y el motivo.
2. Los motivos son **«Error al apuntar»** (el que viene marcado) y **«Otro»**, que exige una nota.
3. La corrección **no cambia el coste**: guarda el que tiene el producto en ese momento.
4. **Para deshacer una entrada mal apuntada**, resta la misma cantidad con una corrección. **Mira después el coste en la
   ficha**: la entrada ya entró en la media y restar la cantidad no la devuelve a la de antes. Si no es el que toca, ponlo
   con **Cambiar datos** (ver [Entrada de mercancía](#entrada-de-mercancía)). El
   apunte equivocado no se borra ni se edita: el libro solo admite apuntes nuevos, y todos quedan
   en el Registro con quién y cuándo.
5. **La corrección no es para roturas ni desperdicios**: eso se apunta como **Merma** (ver
   [Mermas y recuentos](#mermas-y-recuentos-lo-que-se-pierde-y-lo-que-hay-de-verdad)). La corrección
   es solo para errores al apuntar.

### Existencias negativas

Si se resta más de lo que hay, las existencias salen **en rojo** y la tablet **no lo bloquea**: suele
significar que falta apuntar una entrada. Para el valor del almacén cuentan como 0. Apunta la entrada
que falta o corrige la cantidad.

### Bajo mínimos

Si el producto tiene **mínimo** y las existencias están por debajo del mínimo, la lista marca
**«Bajo mínimos»** (solo en los activos). Además, la tablet avisa desde la sala con la insignia
**«Avisos (N)»**: ver [Avisos de stock](#avisos-de-stock).

### Cambiar datos, dar de baja y recuperar

- **Cambiar datos** (en la ficha): nombre, coste, mínimo y la clasificación (familia, tipo, proveedor y
  ubicación). La unidad se enseña pero no se cambia. Queda en el Registro con lo de antes y lo de después.
- **Cambiar el coste**: viene relleno con el coste actual (el medio, si hay existencias). Si no lo tocas, no cambia nada del
  coste. Si pones otro, pasa a ser el de **todo lo que hay** y también el de la última compra, y el libro lo apunta como «Coste
  cambiado»; la entrada siguiente promedia desde ahí. Sin existencias solo cambia la última compra, sin apunte en el libro. Con 0
  queda «Sin coste».
- Si el coste medio es el bueno y lo que está mal es solo la **última compra**, guardar el mismo importe no la cambia: pon
  otro, guarda, y vuelve a poner el bueno.
- **Dar de baja** pregunta antes («¿Dar de baja “X”?»; Cancelar lo deja como estaba). No borra nada: el producto pasa al final de la lista con la marca «De baja»
  (se pueden ocultar con **Ocultar los de baja**) y su libro se conserva. **Un producto que está
  en algún escandallo no se da de baja**: ver [más abajo](#no-se-puede-dar-de-baja-un-producto-en-uso).
- Un producto **de baja no admite movimientos ni cambios**. Su ficha solo ofrece **Recuperar**; si
  otro producto activo ya usa su nombre, la tablet lo avisa con el nombre de ese producto y hay
  que cambiarle el nombre a uno de los dos antes de recuperarlo.
- Dar de baja, recuperar, cada entrada y cada corrección quedan en el Registro.

### Elaborar: salsas, fondos y guisos hechos en casa

Desde la 0.7.0 (fase 3 de la revisión; [plan](superpowers/plans/2026-12-29-inventario-3-elaboraciones.md)). Es **solo del
encargado**.

**El primer lote**

1. En la ficha del producto, **Cambiar datos** › **Tipo**: «Elaboración propia». Si no existe, dalo de alta con ese tipo,
   mejor en **kg** o **L**: el coste se guarda en céntimos por unidad y en unidades pequeñas el redondeo pesa mucho.
2. En la ficha, **Elaborar**. Escribe la **«Cantidad que ha salido»**.
3. En «Lo que lleva», **Añadir producto de inventario** y la cantidad de cada uno: **lo que sale del almacén**, sin
   rendimiento. Si se pelan 2 kg de patata, son 2 kg. No se ofrecen el propio producto, los ya puestos ni los de baja. Otra
   elaboración propia sí puede ir. Lo que no cuesta, como el agua, no se pone.
4. Abajo sale **«Coste del lote: 5,70 € · 4,75 €/kg»**. **Guardar**: «Lote apuntado».

| Gastado | Coste | Importe |
|---|---|---|
| Aceite, 1 L | 4,00 €/L | 4,00 € |
| Ajo, 0,1 kg | 5,00 €/kg | 0,50 € |
| Huevo, 6 ud | 0,20 €/ud | 1,20 € |
| **Lote de 1,2 kg** | **4,75 €/kg** | **5,70 €** |

- **El lote siguiente** sale con lo del último. Si cambia lo que ha salido, **Ajustar cantidades** pone lo gastado en
  proporción: para 2,4 kg, 2 L, 0,2 kg y 12 ud. Lo añadido a mano en esa ventana no se ajusta. Lo que esté de baja no se carga:
  «Ya no está en el inventario: …».
- **El lote cuenta para el coste medio como una compra** y pasa a ser el **«Último lote»**.
- **«Coste sin completar: falta el de Ajo»**: el lote se puede guardar, pero queda «Sin coste» y no cambia el coste medio ni el
  del último lote. Mejor poner antes el coste que falta.
- **«Quedará en negativo: Aceite (-0,4 L)»** no impide guardar. Suele faltar una entrada.
- **En el libro** de lo elaborado: «Elaboración · +1,2 kg · 4,75 €/kg» y debajo «Con: Aceite 1 L, Ajo 0,1 kg, Huevo 6 ud». En el
  de cada producto gastado: «Elaboración · -1 L · 4,00 €/L», con el nombre de lo elaborado.
- **En el Registro**: «Elaboración» y «Elaboración deshecha», con lo gastado o lo que vuelve.

**Deshacer el último lote.** El botón sale en la ficha si el lote es el último movimiento de lo elaborado: después no se ha
vendido, contado, corregido ni cambiado de coste. Pregunta antes. Quita lo que salió, devuelve lo gastado y deja el coste
medio como estaba. El último coste vuelve al anterior que conste en el libro; si no consta ninguno, queda «Sin coste». Si has
contado después alguno de los productos gastados, revisa sus existencias. Al volver a **Elaborar** sale lo del lote deshecho,
para corregirlo. Solo se deshace un lote, no el anterior.

Si ya no se puede deshacer, usa **Corrección** en lo elaborado y en cada producto gastado, y mira después el coste.

**Las referencias que ya había.** Si un producto de la carta lleva aceite, ajo y huevo **por el alioli**, después del primer
lote cámbialos por el alioli ([cómo](#hacer-una-referencia-a-inventario)). Si no, se restan dos veces: al elaborar y al
vender. Lo que ese producto lleve por otra razón se deja.

**Dar de baja** un producto gastado en un lote no está bloqueado: los lotes ya apuntados no cambian.

### Al instalar encima: esquema 12 → 13

Al actualizar la app encima de una caja con datos, la base pasa del esquema 12 al 13. Solo se
añaden las dos tablas de stock (productos y libro de movimientos); no cambia nada de lo anterior:
ventas, cobros, caja, fiado, fichajes y Registro siguen igual.

## Referencias a inventario (escandallos): qué gasta cada formato y cuándo se descuenta

Desde la fase 5, entrega 2, cada formato de la carta puede decir **qué productos de stock gasta una
unidad vendida** («una caña gasta 0,2 L de cerveza de barril»). Con eso, las ventas descuentan
existencias solas al cobrar y el coste de cada formato sale calculado. Especificación:
[escandallos](superpowers/specs/2026-11-15-fase5-inventario-2-escandallos-design.md). Todo es **solo del
encargado** (identificado en la tablet o con su PIN): quien no lo es ve el aviso «No tienes permiso para
cambiar la carta». En la pantalla se llama **«Referencia a inventario»**; aquí también
se dice escandallo, que es lo mismo.

### Dar de alta un producto en la carta

Desde la 0.5.0 **nada nuevo entra en la carta sin su referencia a inventario**, y se pone en la misma ficha, sin guardar
antes. La excepción, desde la 0.11.0, son los platos **fuera de carta**: se guardan sin ella, quedan en
[«Sin referencia (n)»](#los-que-faltan-sin-referencia-n) y se completan después.

1. **Gestión › Carta**, elige la familia y toca **+ Nuevo producto**. Escribe el nombre y revisa familia, puesto, pase e
   IVA: el puesto y el pase vienen como los de otro producto de la familia.
2. En **Formatos**, elige el formato y pon el **precio**. **Añadir formato** añade otro.
3. En **cada formato**, toca **Referencia a inventario** y di qué gasta (ver
   [Hacer una referencia a inventario](#hacer-una-referencia-a-inventario)). Debajo queda el resumen: «Pan 0,1 kg · Jamón
   0,05 kg», o «Sin referencia a inventario» si aún no la tiene.
4. **Guardar** guarda el producto y todas sus referencias **a la vez**. Si falta la de algún formato, sale «Falta la
   referencia a inventario» debajo de él y no se guarda nada; la ficha sigue abierta con lo escrito. Con cualquier error,
   encima de los botones dice «No se ha guardado: revisa lo marcado en rojo»: puede que haya que desplazar la ficha para
   verlo.

**En un producto que ya existe**:

- Se puede cambiar el precio, el nombre o el puesto **sin completar** las referencias que le falten: sigue vendiéndose.
- Un **formato nuevo** sí la exige, salvo en un plato fuera de carta. Quitar un formato y volver a añadirlo con el mismo nombre también es un formato nuevo;
  si se hace en el mismo guardado, el Registro lo dice («Quitado y vuelto a añadir: Ración»).
- Recuperar un producto dado de baja no la exige: vuelve como estaba.

### Lo que se vende tal como se compra: «+ Desde inventario»

Para refrescos, cervezas de botella, aguas y todo lo que se vende sin preparar:

1. **Gestión › Carta**, elige la familia de la carta y toca **+ Desde inventario** (junto a «+ Nuevo producto»).
2. Busca el producto y tócalo. Solo salen los de tipo **«Mercancía»**, en **ud** y activos. Si no hay ninguno, dice «No
   hay mercancía en unidades en el inventario. Se marca en Gestión › Stock, en el tipo del producto»: se cambia allí, con
   **Cambiar datos**. Si ya está en la carta, lo avisa («Ya en la carta: Refresco»), pero se puede elegir igual.
3. Se abre «Nuevo producto» con ese nombre y el formato **Unidad** (hasta la 0.5.0, Plato) con su referencia de
   **1 ud**. Cambia el formato si no es el que quieres, pon el **precio** y **Guardar**.

**Mejor con las existencias ya puestas.** Un producto a 0 en inventario sale como **«Sin existencias»** en los
[avisos de la sala](#avisos-de-stock), que proponen marcar agotado el de la carta, en cuanto está en la referencia de algo
que se vende. No impide venderlo, pero alguien puede marcarlo agotado: haz antes el [recuento](#hacer-un-recuento).

### Hacer una referencia a inventario

1. En la ficha del producto (**Gestión › Carta**), debajo del formato, toca **Referencia a inventario**. Sale en todos los
   formatos, también en los que aún no se han guardado.
2. En la ventana «Referencia a inventario · Producto · Formato», toca **Añadir producto de inventario**. Se abre
   **«Elegir producto de inventario»**: una lista de productos de stock **activos** (solo los que aún no están en
   este escandallo), **agrupada por familia** (los que no tienen, en «Sin familia») y con un campo **«Buscar»** (sin
   distinguir mayúsculas ni tildes). Toca el producto y se añade; **Cancelar** cierra sin añadir. Si no está, se puede
   [crear ahí mismo](#crear-un-producto-de-inventario-sin-salir-de-la-ficha).
3. Escribe la **cantidad por unidad vendida, en la unidad del producto de stock**: 0,2 L, 0,15 kg, 1 ud.
   Las mismas reglas que en Stock: hasta **tres decimales**, **mayor que 0** y, en **ud**, sin decimales.
   Una cantidad mal escrita da «Cantidad no válida» en su fila. Si el producto pierde al limpiarlo o pelarlo, pon
   también su [rendimiento](#el-rendimiento-lo-que-se-pierde-al-limpiar-o-pelar).
4. Repite con cada producto. **Quitar** saca una fila. Mientras escribes, la ventana enseña el **coste calculado** y el
   **margen** que saldrían, o el coste que falta.
5. **Aceptar** la deja en la ficha, **todavía sin guardar**; **Cancelar** cierra la ventana sin cambiar nada. Se guarda con
   el **Guardar** de la ficha. Si cancelas la ficha, la referencia tampoco se guarda.

**Una referencia ya guardada se cambia, pero no se vacía**: al aceptar sin ninguna fila sale «No se puede dejar sin
referencia a inventario».

Un producto no se puede repetir dentro del mismo escandallo, y no se admiten productos de baja. Cada
cambio queda en el Registro («Referencia a inventario cambiada») con **lo de antes y lo de después**; si guardas sin
cambiar nada, no se escribe nada.

### El rendimiento: lo que se pierde al limpiar o pelar

Desde la 0.6.0, en la ventana de la referencia los productos en **kg** y en **L** llevan debajo de la cantidad el campo
**«Rendimiento %»**: qué parte queda después de limpiar o pelar. Viene con **100** (no se pierde nada). En **ud** no sale.

Un ejemplo con patatas: una ración lleva **0,25 kg ya peladas**, y de cada kilo que se compra quedan 0,8 kg al pelarlo.

1. En **Cantidad** escribe **0,25**: la cantidad **ya limpia**.
2. En **Rendimiento %** escribe **80**. Debajo sale «Gasta 0,313 kg» (0,25 entre 0,8, redondeado a la milésima).
3. **Aceptar**. En la ficha se lee «Patata 0,25 kg (80 %)».

Cada ración descuenta **0,313 kg** de patata y dos, 0,626 kg. El coste sale de esa misma cantidad: con la patata a
1,20 €/kg son 0,38 €, y no los 0,30 € de los 0,25 kg limpios. Una merma por anulación gasta lo mismo.

- **Para saber el rendimiento**, pesa antes y después: si de 1 kg quedan 0,8 kg, es 80.
- **Si la cantidad que escribiste ya es la de sin limpiar, deja 100**: si no, la pérdida se contaría dos veces.
- Tiene que ser un número entero de 1 a 100; si no, al aceptar sale «El rendimiento de «Patata» tiene que ser un número
  entero entre 1 y 100 %.» En blanco cuenta como 100.
- Las referencias que ya estaban siguen al 100 %. El cambio de rendimiento queda en el Registro, como el de cantidad.

### Crear un producto de inventario sin salir de la ficha

1. En «Elegir producto de inventario», toca **+ Crear producto de inventario**. Lo que hubieras escrito en «Buscar» pasa a
   ser el nombre.
2. En «Nuevo producto de inventario», rellena el nombre, la **familia** (obligatoria), el tipo, la unidad y el **coste por
   unidad**. El coste se puede dejar en blanco: queda a 0 y la ficha avisa de que falta. Revisa la **unidad**, que después
   no se cambia.
3. **Guardar**. Sale «Producto de inventario «…» creado» y queda añadido a la referencia: falta la cantidad.

**Se guarda en el momento, con existencias 0**: aunque después canceles la ficha de la carta, el producto se queda en
Gestión › Stock. Allí se le ponen el mínimo, el proveedor, la ubicación y las existencias.

**Ponle las existencias cuanto antes**, con un [recuento](#hacer-un-recuento) o una
[entrada de mercancía](#entrada-de-mercancía): mientras esté a 0, desde que se guarda la ficha de la carta sale como **«Sin
existencias»** en los [avisos de la sala](#avisos-de-stock).

### Los que faltan: «Sin referencia (n)»

Los productos que ya estaban en la carta sin referencia, y los fuera de carta guardados sin ella, **se siguen vendiendo**, pero no descuentan existencias. Para
completarlos poco a poco:

- En la lista de la carta llevan «Sin referencia» debajo del nombre.
- En la columna de familias, el botón **Sin referencia (n)** abre «Productos sin referencia a inventario»: todos, por
  familia de la carta, con los formatos que les faltan («Falta en: Ración»). Toca uno para abrir su ficha; al guardar o
  cancelar se vuelve a la lista. Un producto sale de ella cuando todos sus formatos tienen referencia.
- Cuando no falta ninguno, el botón no sale. Los productos dados de baja no cuentan.

### Separar por marcas

Un «Refresco» genérico no dice qué se ha vendido ni cuánto queda de cada uno. Para llevar cada marca por su cuenta hace
falta **un producto de inventario por cada artículo que se compra y se cuenta aparte** (marca y sabor o tamaño) y **un
formato de la carta por cada uno, con 1 ud**. Sirve para refrescos, cervezas de botella, aguas y zumos. Mejor **con las
cuentas cobradas**, por ejemplo antes de abrir.

1. **Un producto de inventario por marca.** En **Gestión › Stock › Añadir producto**: nombre («Refresco de cola»,
   «Refresco de naranja»…), unidad **ud**, su familia, tipo **Mercancía**, coste y existencia inicial. Los que ya estén no
   se repiten.
2. **Un nombre de formato por marca.** En **Gestión › Carta › Más › Formatos › + Nuevo formato**: «Cola», «Naranja»… (30
   letras como mucho).
3. **Los formatos en el producto.** Abre la ficha de «Refresco» y, por cada marca: **Añadir formato**, elige su nombre, pon
   el **precio** y, en **Referencia a inventario**, añade su producto con cantidad **1** y **Aceptar**. Debajo tiene que
   leerse «Refresco de cola 1 ud».
4. **Dar de baja el formato genérico.** En la misma ficha, **Quitar** en el formato antiguo y **Guardar**. No se borra nada:
   las ventas hechas lo conservan. Si está en una cuenta abierta, sale «No se puede guardar «Refresco»» y dice en cuál:
   cóbrala y repítelo.
5. **El producto de inventario genérico**, si lo había. Pon sus existencias a 0 y las de cada marca a lo que haya de verdad
   (con un [recuento](#hacer-un-recuento)), y después **Dar de baja** en su ficha de Gestión › Stock. Si aún lo usa otro
   formato, dice cuál («Quítalo antes de: …»).
6. **Comprobar.** Al pedir «Refresco» sale una opción por marca, y al cobrar una baja 1 ud de la suya en Gestión › Stock.

- **El agotado es del producto entero, no de un formato**: marcar agotado «Refresco» los quita todos de la venta. Si falta
  una sola marca, no lo marques.
- **Los combinados**, igual: un formato por destilado («Ginebra nacional», «Ron especial»…), cada uno con la cantidad de su
  destilado y su refresco.

### Exportar la carta

**Gestión › Carta › Más › Exportar carta** guarda la carta en la carpeta **Descargas** de la tablet, para revisarla en el
ordenador. Avisa «Guardado en Descargas: carta_2026-12-18.csv» (la fecha es la de la jornada). Solo el encargado; queda en
el Registro como «Carta exportada», con el nombre del fichero.

- Lleva **lo que está a la venta** (nada de baja): familia, producto, formato, precio, IVA, puesto, pase, estado («Con
  referencia» o «Sin referencia») y, por cada producto de inventario, su nombre, cantidad, unidad, coste por unidad (el
  actual: el medio, si hay existencias) y, en la última columna, el rendimiento en %. La cantidad es la ya limpia. Un
  formato con tres productos de inventario ocupa tres filas.
- Es solo para mirarla: **no se puede volver a importar**. Los cambios se hacen en la tablet.
- Si falla, dice «No se pudo guardar el CSV: …» con el motivo. Para sacarlo de la tablet y abrirlo en Excel, igual que
  [el de fichajes](#exportar-y-sacar-el-csv-de-la-tablet).

### El coste calculado y el margen

- **Con escandallo**, el coste del formato es la suma de **cantidad × [coste actual](#el-coste-medio-cuánto-cuesta-lo-que-hay)
  de cada producto de stock**, contando lo que se pierde según su
  [rendimiento](#el-rendimiento-lo-que-se-pierde-al-limpiar-o-pelar) y redondeada al céntimo una sola vez al final. La ficha enseña «Coste: 0,24 € (calculado)» debajo de la
  referencia, junto al margen, y el campo de coste manual no sale.
- **Si algún producto del escandallo está a 0 €**, en lugar del coste y del margen sale «Coste sin completar: falta el
  de Pan» (varios, separados por comas): con un coste a medias, el margen sería falso. No impide guardar. Se arregla poniendo
  el coste en Gestión › Stock, con una [entrada de mercancía](#entrada-de-mercancía) o con **Cambiar datos**.
- **Sin escandallo**, el coste es el manual (si lo hay) y la venta **no descuenta nada**. El campo del coste manual solo
  sale en los formatos ya guardados que siguen sin escandallo; al ponerles uno deja de usarse. En blanco o a 0 € cuenta
  como que no se sabe.
- **El margen** es el **precio sin IVA menos el coste**, y el porcentaje es ese margen entre el precio
  sin IVA («Margen: 1,26 € · 84 %»). Sale **con el coste calculado o, si no hay escandallo, con el coste
  manual**. Si no hay ningún coste, no se muestra margen.
- **El coste de un producto de stock es el medio de lo que hay** y, sin existencias, el de la última compra. Cuando entra
  mercancía a otro precio o se cambia el coste a mano, el coste calculado
  de los formatos que lo usan cambia **para lo que se pida a partir de entonces**. **Lo ya pedido
  conserva su coste**: la línea guarda el del momento de pedir, así que no cambia el coste de las mesas
  abiertas ni de lo ya vendido.
- El libro de Stock guarda el coste del momento de **cobrar**. Si entra mercancía entre pedir y cobrar, puede diferir en
  céntimos del que guardó la cuenta: es normal.

### Los márgenes de toda la carta

**Gestión › Carta › Más › Márgenes** abre «Márgenes de la carta»: una fila por cada formato a la venta, con **Precio** (con
IVA), **Coste** y **Margen** sobre el precio sin IVA («1,55 € · 78 %»). Son las mismas cifras que la ficha, con lo
**guardado**.

- **Lo que menos deja va primero**, por porcentaje. Si se pierde dinero, el margen sale en negativo y **en rojo**.
- **«coste a mano»**, junto al formato: no tiene referencia y el margen sale del coste manual.
- Al final, bajo **«Sin margen todavía»**, los que no lo tienen: «Falta el coste de Pan» (se pone en Gestión › Stock) o «Sin
  referencia» (ni referencia ni coste a mano; un coste a mano de 0 € no cuenta).
- **Buscar** filtra por el nombre del producto, sin distinguir mayúsculas ni tildes.
- **Toca una fila** para abrir su ficha; al guardar o cancelar se vuelve a la lista, con las cifras nuevas.

Con un refresco a 2,20 € al 10 % de IVA son 2,00 € sin IVA: con un coste de 0,45 € deja 1,55 €, el 78 %.

### Qué descuenta y cuándo

- **Se descuenta al cobrar**, en la misma operación que la venta, con **cualquier forma de cobro**:
  efectivo, tarjeta manual y «a cuenta». Si el cobro falla, no se descuenta nada.
- Se apunta **un movimiento «Venta» por producto de stock y por venta**, en negativo, con la **suma** de
  todas las líneas de la venta que lo llevan (dos cañas y una jarra que usan la misma cerveza dan un solo
  movimiento). Guarda el coste del producto en ese momento. **Que falte el coste tampoco impide cobrar.**
- **Las invitaciones descuentan**: se sirvieron, aunque no se cobren.
- **Lo anulado no descuenta al cobrar.** Si lo anulado se tiró, es una merma y se apunta sola al anular
  (ver [Mermas y recuentos](#mermas-y-recuentos-lo-que-se-pierde-y-lo-que-hay-de-verdad)).
- **Saldar un fiado no descuenta**: no es una venta, es cobrar una deuda. Lo que se descontó fue al
  cobrar «a cuenta».
- Se usa **el escandallo vigente en el momento de cobrar**, no el de cuando se pidió. Si cambias un
  escandallo con mesas abiertas, esas mesas descontarán con el nuevo al cobrarse.
- Un formato **sin escandallo** no descuenta.
- **La venta nunca se bloquea por el stock**: si falta mercancía, las existencias quedan **negativas** (en
  rojo) y la venta sale igual. Un producto de stock de baja recibe su movimiento igualmente, porque la venta
  ya ocurrió. Ver [Existencias negativas](#existencias-negativas).
- **No se devuelven existencias al rectificar una venta**: eso queda para la fase fiscal.
- Las comanderas no cambian: no cobran.

### Lo que enseña la ficha del producto de stock

En **Gestión › Stock**, al tocar un producto:

- **Se usa en:** los formatos cuyo escandallo lo lleva, como «Plato · Formato». No sale si no está en
  ninguno. Un plato o un formato de baja no cuenta.
- **El libro** enseña los **50 movimientos más recientes**; **Ver más** carga los 50 siguientes, y así
  hasta que no queden. Las existencias siguen siendo la suma de todos, se vean o no.
- Un movimiento de venta se lee **«Venta · T-000123 · -0,4 L · 2,50 €/L»**: el número de ticket de la venta, lo que
  gastó y el coste por unidad que tenía el producto. Las ventas anteriores a la 0.6.0, y las de un producto sin coste, no
  llevan coste. Si no se encuentra la venta, pone «Venta» sin el número.

### No se puede dar de baja un producto en uso

Si un producto de stock está en el escandallo de algún formato, **Dar de baja** no lo da de baja y dice
dónde está: «Quítalo antes de: Caña · Jarra, Tapa · Ración». Es **«Plato · Formato»**. Quita el
producto de esos escandallos (Gestión › Carta) y vuelve a darlo de baja. Si es el único de un escandallo,
no se puede dejar vacío: cámbialo por otro, o quita ese formato de la ficha. Se hace así para que ninguna venta
siga gastando un producto que ya no existe. **Los platos y los formatos de baja no cuentan**: su escandallo
se conserva, pero no impide la baja.

### Al instalar encima: esquema 13 → 14

Al actualizar la app encima de una caja con datos, la base pasa del esquema 13 al 14. **Solo se añade la
tabla de escandallos (`recipe_lines`, vacía) y una columna** para la venta de cada movimiento de stock
(`sale_id`); no se borra ni cambia nada de lo anterior: carta, ventas, cobros, caja, fiado, fichajes,
productos de stock con su libro y Registro siguen igual. **Hasta que no hagas un escandallo, nada
descuenta y todo se cobra como antes.**

## Mermas y recuentos: lo que se pierde y lo que hay de verdad

Desde la fase 5, entrega 3, el TPV apunta lo que se pierde sin venderse y permite **contar el almacén**
para ajustar las existencias a lo que hay de verdad. Especificación:
[mermas y recuentos](superpowers/specs/2026-11-20-fase5-inventario-3-mermas-recuentos-design.md). La merma a
mano, el recuento y los informes son **solo del encargado** (identificado en la tablet o con su PIN). Nada se
edita ni se borra: todo son apuntes nuevos en el libro.

### Apuntar una merma a mano

1. En la ficha del producto (activo), toca **Merma**, junto a Entrada de mercancía y Corrección.
2. Escribe la **cantidad** (mayor que 0, con las mismas reglas que en Stock: hasta tres decimales y, en
   **ud**, sin decimales) y **elige un motivo**: no viene ninguno marcado, y sin elegir la tablet dice
   «Elige un motivo».
3. Los motivos son **«Rotura»**, **«Caducado o en mal estado»**, **«Consumo del personal»** y **«Otro»**,
   que exige una nota. En los demás la nota es opcional.
4. **Apuntar**. Las existencias bajan, sale «Merma apuntada» y **el coste del producto no cambia**. Queda en
   el Registro («Merma»). Un producto de baja no admite mermas.

En el libro se lee **«Merma · Rotura · -0,2 L · 0,60 €»**: el motivo, la cantidad y lo que valía lo perdido,
con el coste actual que tenía el producto **en ese momento** (el medio, si había existencias; no cambia si luego cambia el
coste). Con coste 0
vale 0,00 €.

### La merma que se apunta sola al anular

Al anular una línea o una cuenta entera, si **lo anulado se gastó** y el formato **tiene escandallo**, la
tablet apunta sola una merma por cada producto de stock del escandallo, en la misma operación que la
anulación (si la anulación falla, no queda merma). No hay que hacer nada.

- **Se apunta** con los motivos de anulación **«Rotura o caída»**, **«Devuelto por el cliente»** y
  **«Error de cocina o de barra»** (se gastó siempre), y con **«El cliente cambió de idea»** y **«Otro»**
  **solo si la línea ya estaba marchada o servida**.
- **No se apunta** con **«Error al pedir»** ni **«Producto agotado»**, ni con «El cliente cambió de idea» u
  «Otro» sobre una línea pendiente, que aún no se había preparado. Tampoco si el formato **no tiene
  escandallo**.
- Al anular una **cuenta**, si el mismo producto sale en varias líneas, sale **un solo movimiento** con la
  suma (dos cañas servidas dan «-0,4 L»).
- Vale **el escandallo del momento de anular**. Un producto de stock de baja se apunta igualmente.
- Lo mismo vale al anular **desde una comandera**.
- En el libro se lee **«Merma · Anulación · Rotura o caída · I1 · -0,2 L · 0,60 €»**: el motivo de anulación
  y la mesa («I1»); en la barra pone **«Barra»**. **Nunca sale el nombre del cliente.**
- No deja un evento propio en el Registro. La merma se ve en el **libro del producto**, con su nota, y queda
  unida a la cuenta anulada; el Registro guarda **la anulación** («Línea anulada» o «Cuenta anulada»), no la
  merma. Para saber qué se gastó, mira el libro del producto.

### Hacer un recuento

El recuento es **del almacén entero y a ciegas**: la lista no enseña lo que dice el TPV, para que cuentes
lo que ves y no lo que esperas.

**Cuenta y confirma con todas las cuentas cobradas o anuladas**, por ejemplo al cerrar. Lo vendido sale del
stock **al cobrar**, no al servir: una caña servida y sin cobrar ya no está en el barril, pero el TPV todavía
la cuenta en el teórico. Si confirmas así, el recuento la resta y, al cobrar la cuenta, la venta la vuelve a
restar: el stock queda por debajo de lo real. Lo pedido y aún sin enviar no importa, porque no ha salido del
almacén.

1. **Gestión › Stock › Recuento**. Abre el recuento en curso o, si no hay, empieza uno nuevo (queda en el
   Registro como «Recuento abierto»). **Solo hay un recuento abierto a la vez.**
2. Sale «Recuento del almacén» con **todos los productos activos**, su unidad y un campo **Contado**. El
   buscador («Buscar por nombre») ayuda a encontrarlos. Escribe lo que cuentas, con las reglas de siempre
   (hasta tres decimales; en **ud**, sin decimales).
3. **Lo escrito se guarda al salir de cada campo**: si la tablet se reinicia o sales de la pantalla, al
   volver a **Recuento** sigue donde lo dejaste.
4. **Un campo vacío es «no contado» y no se ajusta.** Para decir que no queda nada, **escribe 0**. Si
   borras lo escrito, el producto vuelve a «no contado».
5. **Ver diferencias**. Enseña, por producto contado, **Contado**, **Teórico** (lo que dice el TPV **en ese
   momento**), **Diferencia** (en rojo si falta) y **Valor** (la diferencia por el coste actual, el medio si hay existencias), y debajo el
   **Total** en euros. Los productos sin contar salen aparte, en «No contados: N».
6. **Aviso.** Si un producto tuvo **movimientos después de que escribieras su cantidad** (una venta, una
   entrada…), sale debajo de su fila **«Ha cambiado mientras contabas: cuéntalo otra vez o confirma»**. Cambiarle el coste
   no cuenta como movimiento.
   **Volver a contar** te lleva a la lista, con lo escrito y a ciegas otra vez, para que lo repases.
   **Cuentas abiertas.** Si hay cuentas abiertas con algo ya enviado (no anulado), arriba sale en rojo
   **«Hay N cuentas abiertas con lo servido sin cobrar. Cóbralas o anúlalas antes de confirmar: si no, el
   recuento restará dos veces lo servido.»** (con una, «Hay 1 cuenta abierta…»). No impide confirmar:
   cóbralas o anúlalas y vuelve a **Ver diferencias**.
7. **Confirmar**. Pregunta «Se apuntarán N ajustes por X €.» (N son los productos con diferencia) y, si hay
   cuentas abiertas con algo enviado, repite debajo el aviso. Al
   aceptar, en una sola operación, cada producto con diferencia recibe un apunte **«Recuento»** con la
   diferencia (con signo) y el coste de ese momento; el recuento queda confirmado y sale «Recuento
   confirmado». En el Registro queda «Recuento» con los productos contados, los ajustados y el valor total. Si
   todo cuadra, se confirma igual y no se apunta ningún movimiento.
8. **Descartar recuento** pregunta «¿Descartar el recuento? Lo escrito se pierde.» No ajusta nada y no se
   puede recuperar: para contar otra vez hay que empezar un recuento nuevo. Queda en el Registro («Recuento
   descartado»).

- El teórico es el de **cuando confirmas**, no el de cuando empezaste: si se vende mientras cuentas, cuenta
  lo vendido, y el aviso te lo señala.
- **Un recuento confirmado no se cambia.** Si contaste mal, haz otro recuento o una corrección.
- Un producto dado de alta con un recuento abierto aparece en la lista; uno dado de baja deja de contarse y
  no se ajusta.
- En la ficha del producto se lee **«Recuento · +0,4 L · 1,20 €»**.

### Recuentos pasados

**Gestión › Stock › Recuentos** lista los recuentos **confirmados**: fecha, quién, productos ajustados y
valor de la diferencia. Al tocar uno se ve su detalle, con **contado, teórico, diferencia y valor** de cada
producto contado. Los descartados no salen.

### El informe de mermas

**Gestión › Stock › Mermas** enseña lo perdido entre dos jornadas:

- **Desde** y **Hasta** (por defecto, **del primer al último día del mes en curso**). Toca cada fecha para
  cambiarla.
- **Total** en euros, **Por motivo** y **Por producto** (con cantidad y unidad).
- Las mermas automáticas cuentan bajo **«Anulación»** y, dentro, por el motivo de anulación.
- Un producto **sin coste** cuenta en cantidad y sale marcado **«sin coste»**.
- **Los ajustes de recuento no son mermas** y no salen aquí: están en Recuentos.
- Sin mermas en las fechas, dice «No hay mermas en esas fechas».
- Es **solo en pantalla**: no se imprime ni se guarda en CSV.

### Al instalar encima: esquema 14 → 15

Al actualizar la app encima de una caja con datos, la base pasa del esquema 14 al 15. **Solo se añaden dos
tablas de recuentos (vacías) y tres columnas** en los movimientos de stock; no se borra ni cambia nada de lo
anterior: carta, escandallos, ventas, cobros, caja, fiado, fichajes, productos de stock con su libro y
Registro siguen igual. **Hasta que no se anule algo gastado o se apunte una merma o un recuento, todo
funciona como antes.**

## Importar géneros de una vez

Desde la fase 5, entrega 5, el encargado puede dar de alta de golpe los géneros que tiene preparados en un
fichero, en lugar de uno a uno con «Añadir producto». Especificación:
[carga de géneros](superpowers/specs/2026-11-25-fase5-inventario-5-carga-generos-design.md). Solo importa el
**encargado** (identificado en la tablet o con su PIN), igual que el alta a mano. Va en la release y en la app
de pruebas.

**Lo que importa y lo que no.** Cada género nuevo entra con **coste 0, existencias 0 y sin mínimo**. Los
escandallos no se importan: se apuntan a mano, plato a plato, en Gestión › Carta (la lista
[«Sin referencia (n)»](#los-que-faltan-sin-referencia-n) dice cuáles quedan). Cada alta deja lo mismo que
una hecha a mano: «Producto de stock dado de alta» en el Registro y el apunte «Existencia inicial» en el libro.

**Desde la 0.4.0 el fichero es de la versión 2** (la 1 se sigue leyendo): cada género lleva **familia**, **tipo** y,
si se quiere, **ubicación**. Con ella la importación **clasifica los géneros nuevos** y **reclasifica los que ya
están** en la tablet (ver [Reclasificar los que ya existen](#reclasificar-los-que-ya-existen)). Un fichero de la
versión 1 da de alta los nuevos **sin familia** y no reclasifica nada.

### Procedimiento

1. **En el PC**, generar el fichero desde la base preparada y la revisión del titular (ambas fuera de git):
   `python -I tools/inventario/generar_generos.py <base> <revision.json> <salida.json>`. **Hay que volver a
   generarlo con el script de la 0.4.0**: el de antes escribe la versión 1, sin familia ni tipo. La revisión puede
   llevar `excluir` (géneros que no se cargan), `unir` (varios géneros que pasan a ser uno), `unidad`
   (cambio de unidad) y, nuevas, **`familias`** (fuerza la familia de un género: `{"id": "Vinos"}`) y **`tipos`**
   (fuerza su tipo: `MATERIA_PRIMA`, `ELABORACION_PROPIA` o `MERCANCIA`). El script traduce la categoría de la base a
   una de las 15 familias de la tablet (por ejemplo, «Aperitivos» pasa a «Aperitivos y snacks» y «Barra» a «Consumibles y
   limpieza»; «Postres» se reparte por el nombre del género), pone el tipo (**«Mercancía»** si el género, con los que
   se le unen, se gasta solo como «Una unidad por venta»; si no, «Materia prima») y la ubicación por defecto de su
   familia. Si una categoría no tiene traducción o un postre no se puede repartir, falla con un mensaje que lo
   nombra: se arregla con `familias` en la revisión. Dice cuántos géneros salen, cuántos se excluyen y cuántos se
   unen, y falla con un mensaje claro si la revisión nombra un género que no existe o si queda un nombre repetido.
2. **Copiar el fichero** a la tablet por USB, con el nombre **`generos.json`**, a la carpeta de la app:
   `/sdcard/Android/data/es.laterraza.tpv/files/` en la tablet real y
   `/sdcard/Android/data/es.laterraza.tpv.debug/files/` en la de pruebas. Es la misma carpeta que usa
   `carta-sala.json`; no pide permisos.
3. En la tablet: **Gestión › Stock › Más › Importar géneros** (en la 0.4.0, sin «Más»). Si no hay fichero, dice «No hay fichero de géneros en
   la tablet». Si el fichero está vacío (`"generos": []`), sale como error, bajo «El fichero tiene errores;
   arréglalo y vuelve a importar:», con «No hay géneros que importar». Si todos los géneros del fichero ya
   existen y ninguno cambiaría de familia, tipo o ubicación, «No hay géneros que importar» sale sin errores y
   **Importar** queda desactivado. Si alguno sí cambiaría, sale «Se reclasificarán N géneros» y **Importar** está activo.
4. **Revisar la vista previa**, que no escribe nada:
   - **«Se darán de alta N géneros»** (con 1, «Se dará de alta 1 género»).
   - **«Se reclasificarán N géneros»** (con 1, «Se reclasificará 1 género»), si el fichero es de la versión 2 y
     hay géneros que ya existen y cambiarían de familia, tipo o ubicación. Cada uno sale con lo que cambia, por
     ejemplo «Harina · Familia: Cervezas → Despensa y salsas · Tipo: Materia prima → Mercancía · Ubicación: sin
     ubicación → Almacén». Un género nuevo sale con su clasificación: «Cerveza · ud · Cervezas · Mercancía · Barra».
   - **«M ya existen y se saltan»** (con 1, «1 ya existe y se salta»), con su lista, con el nombre que ya tiene en la tablet: los que ya existen y **no**
     cambiarían. Cuentan los géneros
     **activos y los de baja**, con la regla del alta (sin distinguir mayúsculas ni espacios de los
     extremos). Uno de baja sale marcado **«de baja»** y no se vuelve a crear ni se reclasifica: si lo quieres, recupéralo a
     mano en Gestión › Stock.
   - Si uno que ya existe tiene **otra unidad** que la del fichero, sale marcado, por ejemplo «en la tablet
     kg, en el fichero L». Es un aviso: no bloquea y el género se salta igual. Como la unidad no se cambia,
     si quieres la del fichero hay que darlo de baja y crearlo de nuevo a mano.
   - **Errores**, si los hay, con su lista (nombre vacío o de más de 60 caracteres, unidad desconocida, tipo
     desconocido, nombre repetido dentro del fichero, versión desconocida: la app lee la 1 y la 2). **Con errores
     no se puede importar**: se arregla el fichero, se vuelve a copiar y se abre de nuevo.
   - **Familias o ubicaciones desconocidas**: si el fichero nombra una familia o una ubicación que no existe en la
     tablet o está de baja, sale «No se importará nada hasta corregir el fichero o crear o recuperar en Gestión lo que falta:»
     con «Familia que no existe o está de baja: Barra» (o «Ubicación…») y **Importar queda desactivado**: no
     entra ni un género. Se corrige el fichero, o se crea o se recupera lo que falta en Gestión › Stock
     (**Familias** o **Ubicaciones**), y se abre de nuevo.
5. **Importar** (o **Cancelar**, que no hace nada). Al terminar sale **«Importados N géneros»** (con 1,
   «Importado 1 género»), y si se reclasificaron, **«Importados N géneros; reclasificados M»** o, si no entró ninguno,
   **«Reclasificados M géneros»**. Si una alta o una reclasificación falla en ese momento, por ejemplo porque alguien
   creó un género con ese nombre entre la vista previa y la confirmación, las demás siguen y sale **«…; no se pudieron
   importar K»**, con su lista y el motivo. Si entre la vista previa y la confirmación alguien dio de baja una
   familia o una ubicación del fichero, no se escribe nada: sale «No se ha importado nada. Familia que no existe o
   está de baja: …».
6. **Repetir la importación no duplica nada**: los que ya están, y ya con esa clasificación, salen como «ya
   existen» y no se da de alta ni se cambia ninguno. Si se corta a mitad, volver a importar termina el trabajo.

### Reclasificar los que ya existen

Con un fichero de la versión 2, la importación también corrige la clasificación de lo que ya está cargado (por
ejemplo, los géneros importados con la versión 1, que están en «Sin familia»):

- **Qué cambia**: la **familia** y el **tipo** de cada género activo y de la misma unidad pasan a ser los del
  fichero. La **ubicación** del fichero solo se pone si el género **no tiene ninguna**: la que ya tiene no se toca.
- **Qué no toca nunca**: nombre, unidad, coste, existencias, mínimo y proveedor, ni el libro de movimientos. Tampoco
  los géneros **de baja** ni los que tienen **otra unidad** en la tablet (se saltan como «ya existen»).
- Cada reclasificación queda en el Registro («Producto de stock cambiado») con lo de antes y lo de después, igual
  que un «Cambiar datos» a mano, y es **solo del encargado**.

Nota: si la app de pruebas está en la misma tablet que la real, ciérrala antes de abrir la real: tiene
ocupado el puerto de las comanderas.

### Después de importar: el orden importa

1. **Recuento completo** (ver [Hacer un recuento](#hacer-un-recuento)): fija las existencias reales. Antes
   de él, todos los géneros están a 0.
2. **Costes**: los géneros entran «Sin coste». Pon el de cada uno con **Cambiar datos** en su ficha; vale para todo lo
   contado. A los que no lo tengan se lo pondrá su primera
   [entrada de mercancía](#entrada-de-mercancía) con precio. Los **mínimos** se ponen a mano, en la misma ventana.
3. **Escandallos, plato a plato**, a medida que se miden (ver
   [Escandallos](#referencias-a-inventario-escandallos-qué-gasta-cada-formato-y-cuándo-se-descuenta)). Desde que un formato tiene
   escandallo, sus ventas descuentan.

Hacerlo en este orden evita la avalancha de avisos de «Sin existencias»: un género a 0, **sin mínimo y sin
escandallo, no da aviso** (ver [Avisos de stock](#avisos-de-stock)). Con los escandallos puestos antes del
recuento, cada género a 0 que algún plato gaste avisaría.

### Notas

- **Los datos del bar no van a git.** El fichero `generos.json` y la revisión se guardan fuera del
  repositorio; en git solo están el script y sus pruebas, con datos inventados.
- **Formato del fichero** (versión 2), por si hay que escribirlo a mano:
  `{ "version": 2, "generos": [ { "nombre": "Aceite de ejemplo", "unidad": "L", "familia": "Despensa y salsas", "tipo": "MATERIA_PRIMA", "ubicacion": "Almacén" } ] }`.
  La unidad es `UD`, `KG` o `L`; la familia y la ubicación son el **nombre** de una existente en la tablet; el tipo,
  `MATERIA_PRIMA`, `ELABORACION_PROPIA` o `MERCANCIA`. `familia` y `tipo` son obligatorios en la versión 2;
  `ubicacion` es opcional (en blanco, sin ubicación). La versión 1 (`{ "version": 1, "generos": [ { "nombre": "…", "unidad": "L" } ] }`)
  se sigue leyendo y no lleva clasificación. Ninguna versión lleva coste, mínimo ni existencias.
- **La importación no cambia el esquema** de la base.

### Al instalar encima: esquema 17 → 18

La versión 0.4.0 pasa la base del esquema 17 al 18. **Antes de instalar, haz una copia de seguridad** (ver
[Copias de seguridad](#copias-de-seguridad)) y guárdala: **no hay vuelta atrás** a la 0.3.x con los mismos datos,
salvo desinstalar, instalar la 0.3.x e importar esa copia; al importarla se pierde todo lo hecho después de ella.

- **Solo se añade, no se borra ni se recrea nada:** las tablas `stock_families` (15 familias de serie), `suppliers`
  (vacía), `locations` (Almacén, Cámara, Congelador y Barra) y `stock_movement_details`; cuatro columnas en los
  productos de stock (familia, tipo con «Materia prima» por defecto, proveedor y ubicación); y una columna
  `rendimiento_milli` en las líneas de escandallo (por defecto 1000). Ventas, cobros, caja, carta, existencias y
  Registro siguen igual. **Los productos ya cargados quedan «Sin familia»** hasta que se clasifiquen.
- **`stock_movement_details`** guarda, desde la 0.7.0, lo gastado en cada lote de una elaboración propia. El detalle de las
  ventas es de una fase posterior (trazabilidad del consumo).
  `rendimiento_milli` se usa desde la 0.6.0 (ver
  [El rendimiento](#el-rendimiento-lo-que-se-pierde-al-limpiar-o-pelar)).
- **Una protección nueva** (el disparador `tr_stock_movements_venta_unica`) impide descontar dos veces el stock de la
  misma venta y el mismo producto. Si la base **ya tuviera** dos movimientos «Venta» iguales, se conservan tal cual: la
  protección solo actúa sobre los nuevos.
- Una copia hecha con la versión 17 se importa en la 0.4.0 sin problema y conserva libro, ventas y escandallos.

### Al instalar encima: esquema 18 → 19

La versión 0.11.0 pasa la base del esquema 18 al 19. **Antes, copia de seguridad fuera de la tablet**: no hay vuelta a la 0.10.0 con los
mismos datos, salvo desinstalar, instalar la 0.10.0 e importar esa copia. Al importarla se pierde todo lo hecho después de ella.

- **Solo se añade:** la descripción, «Fuera de carta» y «Alérgenos revisados» en los productos; «Se ve en la web» en las familias; y la tabla
  `daily_offers`. Carta, ventas, caja, existencias y Registro siguen igual.
- **Nada más actualizar no cambia nada a la vista.** Ningún producto queda fuera de carta, ninguno queda con los alérgenos revisados y la
  carta en la web está apagada.
- **Todas las familias quedan con «Se ve en la web»**, también las bebidas. Quítalo en las que no deban salir **antes** de activar la web.

## Avisos de stock

Desde la fase 5, entrega 4, la tablet te avisa cuando un producto de stock se acaba o baja de su mínimo,
sin entrar en Gestión › Stock. Especificación:
[avisos de stock y agotado propuesto](superpowers/specs/2026-11-21-fase5-inventario-4-avisos-agotado-design.md).

### La insignia «Avisos (N)»

- En la **barra de la sala de la tablet**, justo antes de **Tickets**, sale **«Avisos (N)»**, con N = el
  número de productos con aviso. **Con 0 avisos no sale.**
- Sale **destacada en rojo** si hay algún **«Sin existencias»**; normal si solo hay «Bajo mínimo» o «Hay otra
  vez». No suena ni salta: solo cambia el número.
- Al tocarla se abre la lista, con las secciones **Sin existencias**, **Bajo mínimo** y **Hay otra vez**, y el
  botón **Cerrar**. Mientras está abierta se sigue actualizando.
- **Los móviles no la tienen**: los avisos se ven solo en la tablet.
- Los avisos **no se guardan**: se calculan al momento con las existencias, los mínimos, los escandallos y los
  agotados. Se van solos cuando dejan de hacer falta, y no hay que descartarlos.

### Qué hacer con cada aviso

| Aviso | Qué significa | Qué hacer |
|---|---|---|
| **Sin existencias** | Las existencias del producto están en 0 o por debajo, y lo gasta algún plato o tiene mínimo | **Pide mercancía**, o elabóralo si pone **«Hay que elaborarlo»**. Si algún plato que lo gasta no se puede servir, toca **«Marcar agotado: plato»** |
| **Bajo mínimo** | Hay mínimo y las existencias están por debajo, pero por encima de 0 | **Pide mercancía**, o elabóralo si pone **«Hay que elaborarlo»**, antes de que se acabe. No tiene botones |
| **Hay otra vez** | El producto vuelve a tener existencias y un plato que lo gasta sigue agotado | Si el plato ya se puede servir, toca **«Quitar el agotado: plato»** |

- Un producto a 0 que **ningún plato gasta y no tiene mínimo** no da aviso: nadie ha pedido vigilarlo.
- Cada producto sale **una sola vez**. Si está a 0 sale como «Sin existencias», no también como «Bajo mínimo»;
  y «Hay otra vez» gana a «Bajo mínimo» y enseña el mínimo en el texto.
- «Sin existencias» propone **todos los platos que lo gastan**, aunque solo lo lleve uno de sus formatos (el
  agotado es por plato, no por formato). Decide tú: puede que el plato siga sirviéndose con otro formato.
- Si todos esos platos ya están agotados, el aviso sigue saliendo **sin botones** mientras el producto esté a 0:
  sirve para recordarte el pedido.
- «Hay otra vez» **no propone un plato que gasta otro producto de stock que sigue a 0** (por ejemplo, la Caña si
  vuelve a haber barril pero falta el gas): sigue sin poder servirse.

### El sistema nunca marca solo

- **Nunca se marca ni se quita un agotado sin que alguien pulse el botón.** Las existencias de la tablet van con
  retraso (se descuentan al cobrar, no al pedir) y pueden estar mal si falta apuntar una entrada: por eso el
  aviso **propone** y una persona decide. Tampoco bloquea ninguna venta.
- **Marcar agotado: plato** hace lo mismo que «Marcar agotado» en la cuenta de la tablet: queda a nombre de
  **quien está identificado en la caja**, dura **hasta las 6:00** siguientes (como cualquier agotado) y queda en
  el Registro. **Quitar el agotado: plato** lo deshace del mismo modo.
- **No se quita solo al entrar mercancía**: cuando el producto vuelve a haber, sale el aviso «Hay otra vez»
  para que lo quites tú. Si lo marcaste a mano por otra razón (falta otro ingrediente), no lo quites.
- Si **otro ya lo marcó** (por ejemplo, desde un móvil), el botón no hace nada y el aviso se actualiza.

### Quién ve los botones

- **Ver la insignia y la lista** puede cualquiera con sesión en la caja.
- Los botones **«Marcar agotado»** y **«Quitar el agotado»** salen solo a quien puede marcar agotados: el
  **encargado identificado en la tablet**, o los camareros **si el ajuste lo permite**. **Quien no puede ve el
  aviso, pero sin botones**: que se lo diga al encargado.

### Si el aviso no cuadra

- Si dice «Sin existencias» y hay mercancía en el bar, **falta apuntar una entrada**: apúntala en Gestión ›
  Stock (o haz un recuento) y el aviso se va solo.
- **El agotado caduca a las 6:00**: si el producto sigue a 0, el plato vuelve a salir con **«Marcar agotado»**
  (en menos de un minuto).
- **Sin cambios de esquema:** la base sigue en la versión 15; instalar encima no cambia nada de lo anterior.

---

## Fiado: cobrar «a cuenta» y saldar el saldo

Desde la fase 4, entrega 4, un cliente del bar puede pagar **«a cuenta»**: su
consumo queda apuntado como deuda y se cobra más tarde. Especificación:
[fiado](superpowers/specs/2026-11-09-fase4-caja-4-fiado-design.md).

### Dar de alta a un cliente

1. En **Gestión › Clientes › Añadir cliente**: escribe el **nombre** (obligatorio)
   y, si quieres, un **apodo** (opcional, por ejemplo «El del coche»).
2. No se puede repetir un nombre, aunque la ficha esté dada de baja.
3. El alta queda en el Registro («Cliente dado de alta»), solo con el id del cliente.
4. Dar de alta, dar de baja, recuperar, **cambiar nombre** y **anonimizar** exigen al **encargado**
   (identificado en la tablet o con su PIN) y quedan en el Registro («Cliente dado de baja», «Cliente
   recuperado», «Cliente renombrado», «Cliente anonimizado»).

### Abrir una cuenta de barra para un cliente de fiado

En **Barra › Nueva cuenta**, escribe un nombre como siempre o toca un **cliente de fiado** de la lista, que se filtra
al escribir. La cuenta pone «Cliente de fiado» y, al cobrarla **A cuenta**, ese cliente ya sale elegido: compruébalo y
confirma, o cámbialo. También lo reconoce si el nombre se escribió a mano igual que en su ficha.

### Cobrar «a cuenta»

1. En el cobro de la cuenta (mesa o barra), elige **A cuenta** junto a efectivo,
   **Tarjeta (manual)**, y **elige el cliente** de la lista de clientes activos. La lista
   enseña solo el nombre y el apodo: **el camarero no ve ningún saldo**. Un cliente con
   «Saldo por revisar» sale desactivado y no se le puede fiar.
2. Si el cliente no existe, toca **Crear cliente**: en una cuenta de barra el nombre viene escrito; cámbialo si
   hace falta y toca **Crear y elegir**. El encargado lo crea sin más; un camarero necesita el **PIN del
   encargado** (permiso `ALTA_CLIENTE`). Mismas reglas que en Gestión: nombre obligatorio y sin repetir. El apodo
   se pone después en **Gestión › Clientes**. En el Registro queda «Cliente dado de alta» y quién lo autorizó.
   Un cliente dado de baja no puede recibir cobros «a cuenta» nuevos.
3. Al confirmar se cierra la cuenta como al cobrar, sale el ticket con la línea
   **«A cuenta: NOMBRE»**, y **el cajón no se abre**. Necesita
   turno abierto y el permiso **COBRAR** (con el PIN del encargado si el camarero
   no lo tiene, igual que en efectivo).
4. En el cierre, «A cuenta» **no suma** en efectivo ni en tarjeta; sale en el Z
   en «Por forma de pago». En el Registro queda «Cobro a cuenta», con el **id** del cliente
   (la tablet lo enseña con su nombre actual).

### Saldar el saldo (cobrar fiado)

Saldar es un **cobro con justificante, no una venta**: no crea ticket ni lleva IVA (el IVA ya se
facturó al fiar) y **no entra en la serie T**. Cada pago lleva un número de justificante
**`P-000001`, `P-000002`…**, propio y correlativo. Se hace desde dos sitios:

- **Desde la Sala:** botón **Cobrar fiado**, para quien pueda cobrar (el camarero con el interruptor
  «Los camareros pueden cobrar» encendido; si está apagado, con el PIN del encargado). La lista
  enseña solo nombres y apodos (el encargado ve además lo que debe cada uno); al elegir un cliente se ve **su**
  saldo y de qué es. Salen los clientes activos y los dados de baja que aún deben algo.
- **Desde Gestión › Clientes** (encargado): **Ver ficha** y **Saldar**.

En los dos, el mismo diálogo. Arriba, **de qué es la deuda**: cada ticket sin pagar con fecha y hora, mesa o barra,
quién atendió y los productos. Salen hasta tres; el resto y los pagos, en **Ver todo el historial**. Los pagos se
descuentan de la deuda más antigua a la más reciente.

**Imprimir detalle** saca ese desglose por la impresora de caja, con «NO ES FACTURA», para que el cliente lo revise
antes de pagar. No cobra ni abre el cajón.

1. Escribe el **importe**, o toca **Todo** para el saldo entero; los parciales dejan el resto pendiente.
   Un importe **mayor que el saldo se rechaza** y la tablet dice cuál es el saldo. Un cliente dado de
   baja **sí puede saldar**.
2. Elige **Efectivo** o **Tarjeta (manual)**. Con efectivo escribe lo que **entrega** el cliente: la
   tablet calcula el **cambio** y **abre el cajón**. Con tarjeta, cobra antes en el terminal de Comercia
   (ver [Cobrar con tarjeta (manual)](#cobrar-con-tarjeta-manual)); antes de saldar pide el
   **Nº de operación del recibo** (o **Sin recibo**); no abre el cajón.
3. Necesita la **caja abierta de hoy**: sin ella, la tablet ofrece abrirla y repite el cobro. Si hay una
   caja sin cerrar de otro día, no se salda hasta cerrarla.
4. Al confirmar sale el **justificante** en la impresora de caja («Justificante de pago (no es factura)»,
   con número, fecha, cliente, importe, forma de pago, qué tickets paga y cuánto de cada uno, saldo pendiente y
   quién cobró) y la tablet avisa
   «Justificante P-000001 enviado a la impresora» (con efectivo, también el cambio: « · cambio 3,00 €»).
   Que lo envíe no quiere decir que haya salido: si la impresora está caída, reimprímelo desde la ficha.
   En el Registro queda «Pago del fiado».

**En la caja:** el pago entra en el turno abierto de hoy aunque la deuda sea de otro día. El **efectivo
suma al esperado** del cajón; la tarjeta manual, no. El X y el Z llevan el bloque **«Cobros de fiado»**
(solo si hay cobros). No suman en «Ventas» ni en el IVA.

**Reimprimir un justificante:** en la **ficha** del cliente, cada pago lista su número (`P-000001`) y
tiene el botón **Reimprimir**. Sale una **COPIA** igual que el original, aunque después cambie el
nombre del cliente. Si el original aún se está imprimiendo, espera. Si la impresora falló al cobrar, el
pago **ya está guardado**: reimprime desde la ficha. Hace falta el permiso de reimprimir tickets.

> **Aviso para probar:** saldar en efectivo **abre el cajón** de verdad y siempre **imprime** el
> justificante. Avisa antes.

### Saldo por revisar

Si el libro de un cliente no cuadra (los pagos suman más que las deudas), la tablet no se cae: enseña
**«Saldo por revisar»** en su ficha y en las listas. Mientras tanto **no se le puede fiar ni se le puede
saldar**. Hay que revisar sus movimientos con el encargado (Registro y ficha) antes de seguir.

### Anonimizar a un cliente

Para atender una petición de borrado de datos (RGPD). En **Gestión › Clientes › ficha › Anonimizar**
(solo el encargado, con confirmación):

- Solo se puede con el **saldo a 0**. Con saldo pendiente o «por revisar», la tablet no lo deja.
- El nombre pasa a **«Cliente 0001»** (el siguiente número libre) y el apodo se borra. La ficha, el
  libro y los justificantes siguen cuadrando, y no cambia si estaba activa o de baja.
- **También se limpia el nombre y el apodo** de los apuntes de alta antiguos del Registro. Es la
  **única escritura permitida sobre el Registro**, confirmada por el usuario: los eventos siguen
  existiendo y no cambian el id, la fecha, el autor ni el tipo. Queda «Cliente anonimizado», con
  cuántos eventos se limpiaron.
- Anonimizar una ficha ya anonimizada no hace nada.
- **Una ficha anonimizada no se puede renombrar:** su ficha ya no ofrece «Cambiar nombre» ni
  «Anonimizar», y la tablet lo rechaza («Una ficha anonimizada no se puede renombrar»). Así no vuelve a
  tener un nombre real que luego no se podría borrar.
- **Las copias ya impresas o encoladas conservan el nombre:** el ticket «A cuenta: NOMBRE» y el
  justificante guardan el nombre en su trabajo de impresión para que una copia salga igual que el
  original. Anonimizar no lo toca.

## La cadena fiscal de ensayo

Desde la fase 8 (entrega 1), cada ticket que emite el Core guarda un **registro fiscal de ensayo** con la
huella oficial de la AEAT encadenada a la del ticket anterior. **Es un ensayo: no se envía a la AEAT, no sale
en el ticket y no hay QR.** No cambia nada de lo que ve el cliente ni de cómo se cobra, y nunca impide un
cobro: si el registro falla, la venta se cierra igual. Contexto en [Legal](legal.md).

### Comprobar la cadena

Solo el encargado. En **Gestión › Fiscal**:

1. La pantalla enseña «Registros: N» y «Primero: … · Último: …». Sin ventas desde la instalación pone
   «Aún no hay registros».
2. Pulsar **«Comprobar la cadena»**. Recalcula cada huella y su enlace con la anterior (y, si las hay, enseña
   «Ventas sin registro: N»). No cambia nada y
   deja «Cadena fiscal comprobada» en el Registro. Si aún no hay registros, contesta «Comprobado: todavía no
   hay ningún ticket que revisar».
3. Resultado normal: **«La cadena está bien: N registros»**.

### Si la comprobación avisa

- **«La cadena se rompe en el ticket …: la huella no cuadra»** o **«no enlaza con el anterior»**: un
  registro no coincide con lo que se guardó. No se corrige a mano (los registros no se editan ni se borran).
  Anotar el ticket, [exportar una copia](#exportar-una-copia) y avisar.
- **«… falta el NIF del emisor»**: el ticket se emitió con «Datos del bar» sin NIF. Rellenarlo en Gestión
  para los siguientes; el registro ya creado no cambia.
- **«Ventas sin registro: N»**: ventas cerradas cuyo registro falló al crearse. El cobro fue válido; el
  motivo queda en el log. Avisar si crece.

Las ventas anteriores a instalar esta versión no tienen registro y no cuentan como fallo.

---

## Copias de seguridad

La tablet de la caja guarda todo (ventas, Z, cadena fiscal, carta, existencias, empleados y clientes del
fiado) **solo dentro de ella**. Si se rompe, se pierde o se borra, se pierde todo. La app **no envía nada por
red**: la copia es un fichero que el encargado guarda con «Guardar como» en una carpeta del propietario.
Va **cifrada** con una contraseña propia de las copias y lleva **toda la base**.

Solo el encargado ve **Gestión › Copias**, y solo en la caja (las comanderas no la tienen).

### Fijar y cambiar la contraseña

1. En **Gestión › Copias**, escribe la contraseña en **«Contraseña de las copias»** y otra vez en
   **«Repítela»** (mínimo 8 caracteres; vale con espacios, tildes y «ñ»). Toca **«Guardar contraseña»**:
   sale «Contraseña guardada».
2. **Apúntala fuera de la tablet.** La pantalla lo recuerda: si la tablet se rompe, sin ella la copia no
   sirve. No se puede volver a ver una vez guardada y nadie puede recuperarla.
3. Para cambiarla, el botón pasa a **«Cambiar contraseña»**. Sale «Contraseña cambiada. Las copias
   anteriores siguen con la contraseña antigua.»: **guarda también la antigua** mientras conserves copias
   hechas con ella.

Errores: «Mínimo 8 caracteres» y «Las dos contraseñas no coinciden». Sin contraseña, la pestaña dice «Fija
la contraseña de las copias para poder exportar.» y **«Exportar copia»** está desactivado.

### Exportar una copia

Se puede hacer **en pleno servicio**: cobrar sigue funcionando y la copia queda entera (una foto de un
instante, nunca una venta a medias).

1. En **Gestión › Copias**, toca **«Exportar copia»**.
2. Se abre el **«Guardar como»** de Android con el nombre propuesto
   `tizapos-copia-AAAA-MM-DD-HHMM.ltcopia` (hora de Madrid). Elige dónde guardarla; si lo renombras, se
   anota el nombre que elijas.
3. Mientras dura, el botón dice «Exportando…». Al acabar: **«Copia guardada: <fichero>»**, y arriba
   «Última copia: dd/MM/aaaa HH:mm · <fichero>». Queda «Copia exportada» en el Registro, con el nombre del
   fichero (nunca la contraseña).

Si cierras el selector sin elegir, no pasa nada: no sale ningún mensaje ni cuenta como copia.

### Dónde guardarla

| Destino | Cómo |
|---|---|
| **Google Drive** | En el «Guardar como», elige Drive y, en su cuenta, la carpeta. **La cuenta es la del propietario**, no la de la tablet; la elige él. Drive sube el fichero cuando hay conexión |
| **Pendrive** | Con el pendrive conectado a la tablet, elígelo en el «Guardar como». Guárdalo **fuera del bar** |
| **La propia tablet** | Funciona, pero **no sirve contra una tablet rota o perdida**: cópiala después a otro sitio |

Drive no deja fijar una carpeta para escribir sin preguntar, por eso se usa «Guardar como» cada vez. El
selector suele abrirse en la última carpeta usada.

Comprueba la primera vez que el fichero **aparece** donde lo has guardado. «Copia guardada» solo sale si la
app ha vuelto a leer lo escrito y coincide; lo que Drive haga después con el fichero ya no depende de la app.

### El aviso tras el Z

En el último paso del cierre de caja, mientras se imprime el Z, si la última copia tiene **más de 7 días
naturales** (hora de Madrid) o no hay ninguna, sale el aviso: **«Hace N días que no hay copia»** o **«Aún no
hay ninguna copia de seguridad»**.

- **Si cierra el encargado:** **«Exportar ahora»** abre Gestión › Copias y el «Guardar como» (si falta la
  contraseña, hay que fijarla antes), y **«Más tarde»** lo cierra.
- **Si cierra otra persona:** «El encargado la hace en Gestión › Copias.» y **«Entendido»**.

«Más tarde» no apunta nada: el aviso vuelve en el siguiente Z mientras sigan pasando de 7 días.

### Si algo falla

- **«No se pudo guardar la copia. Prueba otra vez o elige otra carpeta.»**: disco lleno, destino que falla a
  mitad o la base no está en modo WAL. El fichero a medias se borra y «Última copia» **no cambia**. Prueba
  otra vez, con otro destino o con más espacio. Si se repite con cualquier destino, avisa.
- **No hay temporales que limpiar:** la app los borra siempre, también si falla.

### Si se olvida la contraseña

**Las copias hechas con ella ya no se pueden abrir**: no hay forma de recuperarla. Fija **otra contraseña** en
Gestión › Copias (apúntala fuera de la tablet) y **exporta una copia ya**, para que haya una que sí se abra.
Mientras la tablet siga entera, la base no se ha perdido.

### Restaurar una copia en una tablet nueva

Solo se puede importar en una **caja sin ventas**: sin ventas, sin Z, sin movimientos de fiado y sin registros
fiscales. Una tablet recién instalada lo es. Si no lo es, el botón sale desactivado y dice «Solo se puede
importar en una caja sin ventas.»

Necesitas el fichero `.ltcopia` y la **contraseña de las copias**. **Sin la contraseña no se puede abrir la
copia**: no hay forma de saltársela ni de recuperarla.

1. Instala la app en la tablet nueva: la misma versión con la que se hizo la copia o una posterior (con las hechas desde la
   0.6.0, la app no siempre avisa: ver [Publicar una versión nueva](#publicar-una-versión-nueva)).
2. Elige **«Caja (Core)»**.
3. En **«¿Cómo quieres empezar?»**, toca **«Restaurar una copia»**. No hace falta crear antes el PIN: se crea al terminar.
   (Antes de la 0.9.0, o si ya hay PIN: **Gestión › Copias › «Importar copia»**.)
4. Elige el fichero `.ltcopia`. Escribe la **«Contraseña de la
   copia»**. Si hay un fallo, sale uno de estos:
   - «Este fichero no es una copia de TizaPOS.»
   - «La copia es de una versión más nueva de la app: actualiza la app primero.»
   - «La contraseña no abre la copia.»
   - «La copia está dañada.»
5. Revisa el resumen: **«Datos hasta: …»** (no sale si la copia no tiene eventos) y **«Último ticket»**, **«Último
   Z»** y **«Último justificante»** de la copia, o «ninguno».
6. Comprueba los **últimos números emitidos**: «Último ticket emitido», «Último Z emitido» y «Último justificante
   emitido». Cuentan aunque el papel no llegara a salir. Vienen rellenados con los de la copia; si después de
   la copia se emitieron más, sube el número. **Si no puedes confirmarlo, no lo adivines**: consulta antes de
   importar. Uno menor que el de la copia sale como «No puede ser menor que el de la copia.»
7. Confirma con **«Importar»**: «Se sustituye todo lo de esta tablet por la copia. No se puede deshacer.»
   **«Cancelar»**, o salir de la pantalla, descarta la copia leída y no cambia nada.
8. Espera a que la app **se reinicie**. El cambio se hace al arrancar.
9. [Empareja otra vez los móviles](#emparejar-una-comandera): las comanderas de la copia quedan dadas de
   baja.
10. Da de alta la **impresora** si no estaba en la copia.

Qué cambia en la tablet restaurada:

- **Los números siguen donde los escribiste:** el siguiente ticket, Z y justificante son los siguientes a los
  escritos.
- **La contraseña que usaste pasa a ser la de las copias.** «Última copia» queda vacía: exporta una copia
  nueva cuando puedas.
- **El PIN del encargado es el fijado en esta tablet**, no el de la copia.
- **Registro:** «Copia importada» (con el nombre del fichero) y «Tickets perdidos con la tablet anterior»,
  con los rangos, por ejemplo «T-000101 a T-000180 · Z-0011 a Z-0014», o «Sin números perdidos». Guárdalo:
  es el hueco que se pregunta al [asesor](fiscal/consulta-asesor.md).
- **La cadena fiscal de ensayo** sigue diciendo «La cadena está bien»: los tickets perdidos no existen en la
  base restaurada, así que no hay nada roto que ver.

Si sale **«No se pudo importar la copia. La caja sigue como estaba.»** (una sola vez, en Gestión › Copias): el
cambio al arrancar ha fallado y la tablet conserva lo que tenía. Prueba otra vez. Si la base original no se ha
podido devolver, la app **no arranca** antes que abrir una base vacía y sale el error de arranque de siempre:
**no reinstales**, avisa. Aun así, la contraseña de las copias ya es la de la copia y «Última copia» queda
vacía.

Si sale **«La contraseña no abre la copia.»** y estás seguro de la contraseña, el fichero puede estar
truncado (copiado a medias): prueba con otra copia.

Si falta la contraseña de la copia, mira [Si se olvida la contraseña](#si-se-olvida-la-contraseña).


---

## Contacto

| Situación | Dónde |
|---|---|
| Un dato está mal | Se corrige en la app, con su registro de auditoría |
| Fallo repetido | Logcat + [copia exportada](#exportar-una-copia) desde Gestión › Copias |
| Pregunta fiscal | Asesor fiscal. Ver [Legal](legal.md) |

Para cualquier informe, la información útil es: **versión de la app**, modelo de
la tablet, y **una descripción de qué se esperaba y qué pasó**. No hace falta el
`logcat` salvo que se pida expresamente.

---

Ver [Hardware](hardware.md) para los dispositivos y [Desarrollo](desarrollo.md)
para el entorno.
