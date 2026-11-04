# Fase 3, entrega 5: reparto de la app y versiones

Fecha: 2026-11-04. Sigue a la entrega 4 (`2026-11-03-fase3-comanderas-4-en-vivo-design.md`) y
completa la fila 5 de `2026-10-23-fase3-comanderas-design.md`.

## 1. Objetivo

Un móvil nuevo instala la app desde la propia caja y sigue funcionando tras una actualización.
Sin PC, sin tienda de aplicaciones y sin cambios de esquema.

## 2. Decisiones

| # | Tema | Decisión |
|---|---|---|
| 1 | Qué se reparte | El APK instalado de la propia caja. Caja y comandera son el mismo APK, así que actualizar la caja deja lista la versión para los móviles |
| 2 | Primera instalación | QR con un enlace HTTP sin cifrar, abierto en el navegador del móvil, en una ventana de 5 minutos |
| 3 | Actualizaciones | Dentro de la app, por el canal TLS con huella fijada, comprobando tamaño y SHA-256 |
| 4 | Versión compatible | Banda con **Actualizar**. Nunca se obliga |
| 5 | Versión incompatible | Pantalla completa y sin órdenes. Lo no enviado se conserva |
| 6 | Confirmación | Android pide confirmar cada instalación. No se intenta evitar |
| 7 | Actualizar la caja | Sigue siendo por USB desde el PC. Fuera de esta entrega |
| 8 | Dependencias | Ninguna nueva |

**Riesgo aceptado (decisión 2):** quien esté en la red durante esa ventana podría cambiar el
archivo de la primera instalación. Se acepta porque la red es solo del bar (los clientes no se
conectan a ella), la ventana es corta y solo la abre quien entra en Gestión. HTTPS con el
certificado de la caja se descarta: obliga a saltarse el aviso del navegador y nadie comprobaría
la huella, así que no protege más. Las actualizaciones no tienen este riesgo (decisión 3).

## 3. Versiones

- `versionCode` pasa a **2** y `versionName` a **0.2.0**.
- Constante nueva `PROTOCOLO_LAN = 1`. Se sube a mano solo cuando un cambio rompe la
  compatibilidad entre móvil y caja. Esta entrega solo añade rutas, así que los móviles con
  `versionCode` 1 siguen funcionando contra una caja con la 2.
- Cada release nueva sube `versionCode`. Si no se sube, el móvil no ve versión nueva y Android
  rechaza la instalación.

### Decisión de versión

Función pura `decidirVersion(movil, caja?)`, con `caja` nula si no se ha podido leer:

| Caso | Resultado | Qué ve el camarero |
|---|---|---|
| `caja` nula: lectura fallida o caja antigua sin la ruta (404) | `SIN_CAMBIOS` | Nada. Se reintenta en la siguiente comprobación |
| Mismo protocolo, `versionCode` de la caja menor o igual | `SIN_CAMBIOS` | Nada |
| Mismo protocolo, `versionCode` de la caja mayor | `HAY_NUEVA` | Banda en la Sala: «Hay una versión nueva» y **Actualizar** |
| Protocolo de la caja mayor | `ACTUALIZAR_MOVIL` | Pantalla completa: «Hay que actualizar» y **Actualizar** |
| Protocolo de la caja menor | `ACTUALIZAR_CAJA` | Pantalla completa: «Hay que actualizar la caja», sin botón |

Android no deja instalar una versión más antigua encima: por eso `ACTUALIZAR_CAJA` no ofrece
descarga.

## 4. La caja

### 4.1 El APK

Se lee de `applicationInfo.sourceDir` y se envía por flujo, sin cargarlo en memoria. El SHA-256 se
calcula una vez por proceso, en segundo plano, a la primera petición. El APK no lleva secretos: el
plan incluye revisar el APK compilado.

### 4.2 Primera instalación

**Gestión › Dispositivos › «Repartir la app»**, botón junto a «Emparejar comandera»:

- Arranca un servidor HTTP aparte, sin TLS, en el puerto **8080**. Es independiente del servidor de
  la API y no comparte rutas con él.
- Solo sirve `GET /laterraza.apk`, con `application/vnd.android.package-archive` y
  `Content-Disposition: attachment`. Cualquier otra ruta da 404.
- La pantalla enseña un QR con el enlace, el enlace escrito y una cuenta atrás.
- El servidor se cierra al salir de la pantalla o a los **5 minutos**, lo que ocurra antes. Girar la
  pantalla no lo cierra. Se puede volver a abrir.
- Si el puerto está ocupado o la tablet no tiene red, la pantalla lo dice y no enseña el QR.

### 4.3 Rutas nuevas de la API

Por el servidor TLS actual:

| Ruta | Autenticación | Respuesta |
|---|---|---|
| `GET /lan/v1/version` | Ninguna | `{"versionCode":2,"versionName":"0.2.0","protocolo":1,"tamano":29545678,"sha256":"…"}` |
| `GET /lan/v1/app.apk` | Token del dispositivo, sin sesión de empleado | El APK |

- La descarga solo pide el token del dispositivo: un móvil tiene que poder actualizarse antes de
  entrar con su PIN, porque con versión incompatible no se llega a entrar. Un móvil revocado o sin
  emparejar recibe el mismo error que en el resto de la API.
- Como mucho **2 descargas a la vez**. La tercera recibe 503 y el móvil avisa de que reintente.
- No se reanudan descargas: reanudar pide una dependencia nueva, y 30 MB en la red local tardan poco.

## 5. El móvil

Solo con rol de comandera. La caja no enseña nada de esto.

### 5.1 Cuándo comprueba

Al abrir la app, al entrar con el PIN y cada vez que se abre el canal. Actualizar la caja obliga a
reiniciarla, así que el móvil lo ve al reconectar. Con `SIN_CAMBIOS` no se muestra nada. Un resultado
ya conocido no se pierde porque falle una lectura posterior: una lectura fallida no quita la banda ni
la pantalla.

### 5.2 Pantallas

- **Banda `HAY_NUEVA`:** en la Sala, junto a las de conexión. No aparece dentro de una cuenta.
- **Pantalla `ACTUALIZAR_MOVIL` o `ACTUALIZAR_CAJA`:** sustituye a toda la comandera, también a la
  elección de empleado y al PIN. Mientras esté, no se lanza ninguna orden. El borrador no se toca.
- Si una comprobación posterior da compatible (se ha actualizado la caja), la pantalla desaparece sola.

### 5.3 Actualizar

1. **Botón:** se desactiva con un envío en camino. Si hay líneas sin enviar, recuerda que se
   conservan y deja seguir.
2. **Permiso:** con `canRequestPackageInstalls()` en falso, explica qué activar y lleva a
   `ACTION_MANAGE_UNKNOWN_APP_SOURCES`. Al volver, sigue por donde iba.
3. **Descarga:** a `cacheDir`, con barra de progreso, por el cliente con huella fijada. Pantalla
   encendida mientras dure.
4. **Comprobación:** tamaño y SHA-256 con los de `/version`. Si no coinciden, borra el archivo y
   avisa. Nunca se intenta instalar un archivo sin comprobar.
5. **Instalación:** `PackageInstaller` por sesión, con la confirmación de Android. Antes avisa:
   «Cuando termine, vuelve a abrir la app», porque Android cierra la app y no la vuelve a abrir.

### 5.4 Fallos

| Caso | Qué pasa |
|---|---|
| Se corta la descarga | Borra lo descargado. «No se ha podido descargar» y **Reintentar** |
| Sin espacio | «No hay espacio en el móvil» y **Reintentar** |
| 503, demasiadas descargas | «La caja está ocupada: inténtalo en un momento» y **Reintentar** |
| Móvil revocado | Lo mismo que en el resto de la app: vuelve a emparejar |
| SHA-256 o tamaño distintos | Borra el archivo. «La descarga no es correcta» y **Reintentar** |
| El camarero cancela la instalación | Vuelve a donde estaba, con la misma banda o pantalla |
| Android la rechaza (firma distinta, versión anterior) | «No se ha podido instalar: avisa al encargado» |

El APK descargado se borra al terminar o, como muy tarde, en el siguiente arranque.

### 5.5 Qué se conserva

Android instala encima: se conservan el emparejamiento, el borrador cifrado y la caja guardada. La
sesión de empleado puede perderse al cerrarse la app; en ese caso pide el PIN como en cualquier
arranque. Se comprueba en las pruebas (punto 4).

### 5.6 Permiso nuevo

`REQUEST_INSTALL_PACKAGES`. También lo lleva la tablet, por ser el mismo APK, pero no lo usa.

## 6. Pruebas

### 6.1 Automáticas

- `decidirVersion`: toda la tabla del punto 3.
- Rutas: `/version` sin token; `/app.apk` con móvil emparejado, sin token y revocado; el límite de 2.
- Servidor de reparto: sirve el APK, 404 en lo demás, se cierra al parar y al caducar, avisa con el
  puerto ocupado.
- Descarga: correcta, tamaño o SHA-256 erróneos, corte a medias, limpieza del archivo.
- Pantallas: banda, pantalla completa, botones, y borrador intacto.

### 6.2 En el bar

Las actualizaciones de prueba usan la caja **debug**, con otro paquete y otra firma. La release de
la tablet real no se toca hasta instalar la versión definitiva, encima y con confirmación.

| # | Prueba | Dónde |
|---|---|---|
| 1 | Móvil sin la app: leer el QR, descargar con el navegador e instalar | Emulador o móvil sin instalar |
| 2 | Avisos del navegador con HTTP en una IP local, y comportamiento de MIUI | Xiaomi |
| 3 | Actualización real, con una compilación de prueba de `versionCode` mayor que no se sube a `main` | Xiaomi con caja debug |
| 4 | Emparejamiento y borrador conservados tras actualizar | Xiaomi |
| 5 | Cortar la descarga a mitad y cancelar la instalación | Xiaomi |
| 6 | Versión incompatible en los dos sentidos, con `PROTOCOLO_LAN` cambiado solo para la prueba | Xiaomi con caja debug |
| 7 | Móvil revocado intentando descargar | Xiaomi |

Los móviles con `versionCode` 1 no tienen actualizador: el Xiaomi pasa a la 2 por USB una última vez.

Si la prueba 1 o 2 muestra que el navegador no deja descargar por HTTP, se vuelve a esta spec antes de
seguir: la alternativa es enviar el APK a mano con Quick Share desde la tablet, y documentarlo.

## 7. Documentación

- `docs/api.md`: las dos rutas y el servidor de reparto.
- `docs/runbook.md`: repartir la app, actualizar un móvil, publicar una versión (subir `versionCode`
  y, si toca, `PROTOCOLO_LAN`), y qué hacer si Android rechaza la instalación.
- `docs/adr/0002-core-y-comanderas.md`: HTTP sin cifrar en la primera instalación y su riesgo aceptado.
- `docs/planificacion.md`: entrega 5 hecha, al terminar.

## 8. Fuera de esta entrega

Actualizar la caja sin PC. Reanudar descargas. Instalar sin confirmación. Los menores de la entrega 4:
enviar lo pedido en la tablet, el cajón con cobro de 0,00 €, la errata «Hay 1 líneas» y el texto del
detalle de impresora con la impresora ya lista.
