# Fase 3: Comanderas — diseño

- **Fecha:** 2026-10-23
- **Estado:** propuesto, pendiente de revisión
- **Parte de:** [planificación](../../planificacion.md), fase 3
- **Se apoya en:** [ADR 0002 — Core y comanderas](../../adr/0002-core-y-comanderas.md), [API local](../../api.md)

## 1. Objetivo y entregable

Un camarero pide desde su móvil y la comanda sale en cocina. El Core (la tablet de
barra) sigue siendo la única fuente de verdad; la comandera es un cliente ligero
que envía órdenes y recibe el estado.

Entregable verificable de la fase: **un camarero pide desde el móvil y sale en
cocina**.

## 2. Decisiones tomadas

| # | Decisión | Respuesta |
|---|---|---|
| 1 | Empleados en la fase 3 | **Mínimo:** alta de empleados con nombre y PIN; roles `ENCARGADO` y `CAMARERO`. Permisos finos, turnos y arqueo siguen en la fase 4 |
| 2 | Móviles | Android 10 o superior, con cámara y Google Play Services. Móvil de pruebas: Xiaomi con Android 14 |
| 3 | Qué hace la comandera | Todo lo de la pantalla de cuenta del Core salvo Gestión y lo que toque tickets ya cobrados: abrir mesa y cuenta de barra, añadir, cambiar cantidad, enviar, marchar pases, pedir precuenta, anular línea, invitar y anular cuenta (estas tres con el PIN del encargado) |
| 4 | Cobro | **La comandera no cobra** (se mantiene el ADR 0002) |
| 5 | Lógica compartida | **Casos de uso remotos detrás de las mismas interfaces:** la comandera usa los mismos ViewModels de Sala y Cuenta; en vez de los casos con Room recibe implementaciones que llaman al Core |
| 6 | Cuándo viajan las líneas | **Borrador en el móvil y envío en bloque:** las líneas nuevas esperan en el móvil con su UUID; «Enviar» las manda con la versión de la cuenta y el Core las añade y envía en una transacción. El resto de órdenes son llamadas directas |

Descartados: ViewModels propios de la comandera (duplican lógica y textos); una web
servida por el Core (contradice el ADR 0002); guardar cada «Añadir» en el Core al
momento (sin Wi-Fi no se podría ni anotar).

## 3. Entregas

| Entrega | Contenido | Se comprueba con |
|---|---|---|
| **1. Empleados y emparejamiento** | Empleados con nombre y PIN; servidor TLS en el Core; QR de un solo uso; rol «Comandera»; lector de QR; token en el Keystore; sesión con PIN; revocación | Un móvil se empareja, se identifica con PIN y una revocación lo echa |
| **2. Mesas y comanda** | Sala y Cuenta en el móvil con casos remotos; borrador local; «Enviar» idempotente con versión y conflicto 409 | Un camarero pide desde el móvil y sale en cocina |
| **3. El resto de órdenes** | Marchar, precuenta, cantidades, anular e invitar con PIN, anular cuenta, cuentas de barra | Todo lo de la pantalla de cuenta funciona desde el móvil |
| **4. En vivo y robustez** | Eventos en vivo por SSE (no WebSocket: el motor de Ktor para Android que usa el móvil no lo soporta); estado completo al reconectar; descubrimiento NSD con la IP del QR de respaldo; avisos de sin conexión; chips de impresora en el móvil | Un cambio en un móvil se ve en otro en menos de 1 s; cortar el Wi-Fi no pierde comandas |
| **5. Reparto de la app** | Repartir la app a los móviles desde la propia caja, también sus actualizaciones, y qué hace un móvil con una versión distinta a la de la caja | Un móvil nuevo instala la app desde la caja y sigue funcionando tras una actualización |

Este documento detalla la **entrega 1**. Las entregas 2 a 4 tendrán su propia
sección de diseño antes de su plan.

## 4. Entrega 1 — Empleados con nombre y PIN

### 4.1 Modelo

La tabla `employees` ya existe (`id`, `name`, `role`, `pin_hash`, `is_active`); no se
crea otra.

- **Roles:** `ENCARGADO` y `CAMARERO`.
- **PIN:** las mismas reglas que el del encargado (`ReglasPin`: de 4 a 6 cifras),
  guardado como hash PBKDF2 con sal, con el mismo esquema que el PIN del encargado
  (`AlmacenPin`). Nunca en claro.
- **El encargado** sigue siendo el empleado `emp-encargado`; su PIN es el de
  `AlmacenPin`, sin moverlo. Le sirve para entrar en una comandera y para autorizar.
- **`emp-camarero`** (genérico) se queda para lo que se hace en la tablet del Core,
  que en esta fase no pide PIN por persona.

### 4.2 Gestión › «Personal»

Pestaña nueva, detrás del PIN del encargado como el resto de Gestión.

- **«Añadir empleado»:** nombre, PIN y «Repetir PIN». Nombre obligatorio y único entre
  los activos.
- Por empleado: **«Cambiar PIN»**, **«Dar de baja»** y **«Recuperar»**. Nunca se borra.
- Altas, bajas y cambios de PIN quedan en Gestión › Registro, sin el PIN.

### 4.3 Identificarse en la comandera

- El móvil muestra los nombres de los empleados activos, con el empleado por defecto
  del dispositivo ya marcado, y un teclado de PIN.
- Cinco fallos seguidos bloquean a ese empleado unos minutos, con el mismo mecanismo
  de bloqueo del PIN del encargado.
- El PIN no tiene que ser único: primero se elige el nombre.
- La sesión dura hasta «Cerrar sesión» o 12 horas. Todo lo que se haga desde el
  móvil queda firmado con ese empleado y ese dispositivo (`Actor`).
- Si dan de baja a un empleado con sesión abierta, su sesión se corta.

## 5. Entrega 1 — Dispositivos y emparejamiento

### 5.1 Modelo

Tabla nueva `devices` (migración de Room de la 7 a la 8): `id`, `name`,
`default_employee_id`, `token_hash`, `created_ts`, `last_seen_ts`, `revoked_ts`.

El Core guarda solo el **hash SHA-256 del token**. El token en claro solo existe en
el móvil.

### 5.2 Gestión › «Dispositivos»

- Lista de comanderas: nombre, empleado por defecto, último contacto («hace 2 min») y
  estado (activa o revocada).
- **«Emparejar comandera»:**
  1. El encargado escribe un nombre («Móvil de Paco») y elige el empleado por defecto.
  2. El Core muestra un **QR** con su dirección (IP y puerto), la **huella SHA-256 de
     su certificado** y un **código de un solo uso** de 128 bits. Caduca a los
     **5 minutos** o al primer uso, con cuenta atrás visible.
  3. El móvil escanea y se conecta por TLS comprobando la huella.
  4. En el Core aparece «¿Emparejar "Móvil de Paco" (modelo)?» con **«Aceptar»** y
     **«Rechazar»**: una foto robada del QR no basta.
  5. Al aceptar, el Core genera un token aleatorio de 256 bits, guarda su hash y se lo
     entrega al móvil, que lo guarda cifrado con el Android Keystore.
- **«Revocar»** (con confirmación): el token deja de valer al instante y se cierran sus
  conexiones abiertas.
- **«Cambiar empleado por defecto»** y **«Cambiar nombre»**.
- Emparejar, revocar y los cambios quedan en Registro, sin el token.

No hay emparejamiento sin el QR del Core y su «Aceptar», ni forma de recuperar un
token perdido: se revoca y se empareja de nuevo.

## 6. Entrega 1 — Servidor en el Core

### 6.1 Motor y TLS

El ADR 0002 eligió Ktor con motor CIO, pero es probable que **el servidor CIO no
admita HTTPS**. La primera tarea de la entrega es una **prueba de viabilidad en la
tablet**:

1. Ktor CIO con TLS.
2. Si no puede, Ktor Netty.
3. Si ninguno sirve, se para y se decide con el usuario.

La versión de Ktor es la 3.x compatible con Kotlin 2.2.20 ([ADR 0001](../../adr/0001-stack-tecnologico.md)).
El resultado se apunta en el ADR 0002.

### 6.2 Certificado

- Se genera la primera vez que arranca el servidor: clave EC P-256 y certificado
  autofirmado válido 20 años, construido con BouncyCastle (ya en la caché de Gradle;
  Android no trae un generador de certificados).
- Va en un almacén PKCS12 en la carpeta privada de la app; su contraseña es aleatoria
  y se guarda cifrada con el Android Keystore, como la clave de SQLCipher.
- Su huella SHA-256 viaja en el QR.
- Si se reinstala el Core, el certificado cambia y hay que volver a emparejar todas las
  comanderas (lo dice el runbook).

### 6.3 Funcionamiento

- Puerto **8443**, en la red local.
- Arranca con la app, después de que la base esté lista, en el mismo alcance que la
  cola de impresión. Si se cae, se vuelve a levantar.
- **Servicio en primer plano** con notificación fija («La Terraza: atendiendo
  comanderas») para que Android no lo pare con la pantalla apagada.

### 6.4 Rutas

Todas bajo `/lan/v1`, en JSON (kotlinx.serialization).

| Ruta | Autenticación | Qué hace |
|---|---|---|
| `POST /pair` | código del QR | Pide emparejar; queda pendiente del «Aceptar» en el Core |
| `GET /pair/{id}` | código del QR | Devuelve el token, o «rechazado», o «caducado» |
| `GET /employees` | token del dispositivo | Empleados activos (id y nombre) |
| `POST /session` | token del dispositivo | Nombre + PIN → sesión de 12 h |
| `DELETE /session` | token + sesión | Cierra la sesión |
| `GET /me` | token + sesión | Dispositivo y empleado; sirve también de comprobación de conexión |

Errores con forma única `{ "error": "codigo", "mensaje": "texto para el camarero" }`
y códigos 401 (dispositivo revocado o sesión caducada), 403, 409, 410 y 423
(empleado bloqueado). El móvil enseña `mensaje` tal cual.

### 6.5 Capas

- Las rutas de Ktor son un adaptador en `data/lan`; no tienen reglas.
- Casos de uso nuevos en `application/`, sin Android: `PedirEmparejamiento`,
  `AceptarEmparejamiento`, `RechazarEmparejamiento`, `RevocarDispositivo`,
  `AbrirSesionEmpleado`, `CerrarSesionEmpleado` y los de empleados (`AltaEmpleado`,
  `CambiarPinEmpleado`, `BajaEmpleado`, `RecuperarEmpleado`).
- Las sesiones de empleado viven **solo en memoria**: tras reiniciar el Core se vuelve a
  meter el PIN.

## 7. Entrega 1 — El móvil

### 7.1 Rol

- Una instalación **que ya tiene base de datos** sigue siendo Core sin preguntar (la
  tablet, la release con T-000001 y la debug).
- En una instalación nueva, la primera pantalla pregunta «¿Cómo se va a usar este
  dispositivo?»: **«Caja (Core)»** (con confirmación) o **«Comandera»**.
- El rol no se cambia desde la app: solo borrando datos o reinstalando.
- Una comandera **no crea ni abre la base cifrada** ni carga datos de ejemplo; guarda
  su token y la dirección del Core.

### 7.2 QR y conexión

- Lector: **escáner de códigos de Google Play Services** (sin permiso de cámara).
- El Core dibuja el QR con la librería ZXing (solo generación).
- Cliente Ktor por HTTPS que **solo acepta el certificado con la huella del QR**; no
  usa autoridades ni comprueba el nombre (es una IP local).
- Token cifrado con una clave del Android Keystore; la sesión de empleado, solo en
  memoria.

### 7.3 Pantallas de esta entrega

1. **Emparejar:** «Escanear el QR de la caja» → escáner → «Esperando a que el
   encargado acepte en la caja…». Si lo rechazan o caduca, lo dice y deja volver a
   escanear.
2. **¿Quién eres?:** lista de nombres con el del dispositivo marcado y teclado de PIN.
3. **Inicio (provisional hasta la entrega 2):** «Hola, Paco · Conectado a la caja» y
   «Cerrar sesión». Comprueba la conexión cada 30 s; si falla, banda «Sin conexión con
   la caja». Si el Core contesta «revocado», borra el token y vuelve a Emparejar.

### 7.4 Dirección del Core

En esta entrega la IP del QR es la única: si la tablet cambia de IP, hay que volver a
emparejar. El descubrimiento NSD llega en la entrega 4. El runbook dirá que se
**reserve la IP de la tablet en el router**.

## 8. Entrega 1 — Errores y seguridad

### 8.1 Seguridad

- Nada viaja en claro por el Wi-Fi. Sin token válido, 401 en todas las rutas salvo el
  emparejamiento.
- Core: hash del token, hash PBKDF2 del PIN, certificado con contraseña cifrada.
  Móvil: token cifrado y huella del Core. Nada de esto va a logs ni al Registro.
- Fuerza bruta: PIN con bloqueo tras 5 fallos; código del QR de un solo intento y 5
  minutos; emparejar exige además el «Aceptar» en el Core.
- Los empleados de baja no salen en la lista ni pueden abrir sesión.

### 8.2 Qué ve cada uno

| Situación | Móvil | Core |
|---|---|---|
| QR caducado o usado | «El código ha caducado: genera otro en la caja» | — |
| Huella distinta | «La caja no es la del QR: no se conecta» (no envía nada) | — |
| Rechazado | «La caja ha rechazado el emparejamiento» | — |
| Dispositivo revocado | Vuelve a Emparejar: «Este móvil se ha dado de baja: hay que emparejarlo otra vez» | — |
| PIN incorrecto o bloqueado | «PIN incorrecto» / «Bloqueado N min» | — |
| Sin conexión con la caja | Banda «Sin conexión con la caja» y reintento cada 30 s | — |
| El servidor no arranca | — | Banda en Sala: «Las comanderas no pueden conectarse» y log |

## 9. Entrega 1 — Pruebas

### 9.1 Automáticas (JVM)

- Casos de uso: emparejar (caducado, usado, rechazado, aceptado), revocar, sesión (PIN
  bueno y malo, bloqueo, empleado de baja, caducidad de 12 h), empleados (alta, baja,
  recuperar, cambio de PIN, nombre repetido).
- Rutas Ktor con el servidor de pruebas: autenticación, códigos de error, JSON.
- Fijado del certificado: el cliente rechaza un servidor TLS con otra huella
  (integración con un servidor real en un puerto local).
- Migración de Room de la 7 a la 8.

### 9.2 En el bar (las lanza Claude por adb, el usuario revisa)

Con tablet y móvil conectados, cada dispositivo se elige por su modelo; nunca se
muestran números de serie.

1. Viabilidad: el servidor TLS arranca en la tablet.
2. Instalar en el móvil, elegir «Comandera», emparejar con el QR de la debug del Core
   y aceptar en la tablet.
3. Alta de un camarero, entrada con su PIN desde el móvil y bloqueo tras 5 fallos.
4. Revocar en el Core: el móvil vuelve a Emparejar.
5. Wi-Fi del móvil apagado: banda «Sin conexión con la caja»; al volver, desaparece.
6. La debug y la release ya instaladas en la tablet siguen siendo Core sin preguntar
   (en la release solo se instala encima, con confirmación del usuario).

## 10. Documentación que se actualiza

- `docs/api.md`: rutas reales, formato de errores, puerto.
- ADR 0002: motor elegido (CIO o Netty).
- `docs/modelo-datos.md`: `devices`.
- `docs/runbook.md`: reservar la IP de la tablet, volver a emparejar tras reinstalar el
  Core, revocar un móvil perdido.

## 11. Fuera de la entrega 1

Sala y Cuenta en el móvil, órdenes de comanda, eventos en vivo, NSD, permisos finos
por rol, turnos y arqueo.
