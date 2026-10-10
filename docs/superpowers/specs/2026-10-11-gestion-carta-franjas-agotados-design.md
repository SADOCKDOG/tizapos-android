# Gestión de la carta: franjas, no disponibles y agotados

| | |
|---|---|
| **Fecha** | 2026-10-11 |
| **Estado** | Diseño aprobado por secciones; pendiente de revisión del documento |
| **Entregable** | El encargado edita la carta y su calendario con PIN; los camareros autorizados marcan agotados; el camarero solo ve lo que se puede pedir |
| **Depende de** | Fase 1 (carta, cuentas e importación desde `carta-sala.json`) |

## 1. Objetivo y alcance

Hasta ahora la carta solo se carga, desde la semilla o desde `carta-sala.json`,
y no se puede cambiar en la tablet. Esta entrega añade:

- **Gestión de la carta** por el encargado, con PIN: alta, edición y baja de
  familias y platos, precios, formatos, IVA y alérgenos.
- **Calendario semanal de franjas**: qué se ofrece a cada hora de cada día.
- **No disponibles por franja**, que decide el encargado antes o durante el
  servicio y se mantienen de un día para otro.
- **Agotados del día**, que marcan los empleados autorizados durante el
  servicio y caducan solos a las 6:00.
- **Registro** de todos los cambios.

La regla de fondo: **un plato que no se puede servir no se puede pedir**. Así
nunca se marcha algo que luego hay que decirle al cliente que no hay.

**Fuera, con su fase:**

| Qué | Dónde |
|---|---|
| Marcar agotado desde un aparato de cocina | Fase 3 (comanderas y LAN) |
| Encargado y camareros como empleados con rol propio | Fase 4 |
| Alérgenos visibles en la tarjeta del producto | Fase de alta e inventario (5) |
| Edición de zonas, mesas, puestos y pases | Sin fase; siguen en `carta-sala.json` |
| Agotado por formato (solo la ración, por ejemplo) | Descartado: se agota el plato entero |

## 2. Quién puede hacer qué

| Quién | Agotado de hoy | No disponibles de una franja | Alta, edición, precios, alérgenos, calendario | Permisos |
|---|---|---|---|---|
| **Encargado** (con PIN) | Sí | **Solo él** | **Solo él** | **Solo él** |
| **Camareros** | Si el encargado lo permite | No | Nunca | No |
| **Cocina** (fase 3) | Si el encargado lo permite | No | Nunca | No |

Los autorizados pueden **marcar y desmarcar** un agotado (si vuelve a haber
para la cena, por ejemplo). No pueden tocar los no disponibles de la franja,
que son decisión del encargado: así nadie pisa la decisión de otro.

## 3. Franjas y disponibilidad

### 3.1. Franja

Una franja tiene:

- **nombre**, por ejemplo «Comidas entre semana»;
- **días de la semana** en que se aplica;
- **hora de inicio y de fin**. Puede cruzar la medianoche (20:00 a 0:30): la
  parte posterior a medianoche pertenece al día en que empezó;
- **con cocina** o **sin cocina**;
- su lista de **platos no disponibles**.

Cada franja parte de la carta global entera. El encargado solo marca lo que no
hay; no elige uno a uno lo que entra.

**Fuera de servicio** es una franja especial, sin días ni horas, siempre sin
cocina: cubre todas las horas que no cubre ninguna otra. Tiene su propia lista
de no disponibles (para quitar, por ejemplo, una tosta a media tarde). No se
puede borrar.

Dos franjas **no pueden pisarse** el mismo día a la misma hora. Al guardar, se
rechaza y se dice cuál choca con cuál.

**Franjas de partida**, creadas por la migración; el encargado ajusta las horas:

| Franja | Días | Horario | Cocina |
|---|---|---|---|
| Comidas | Todos | 13:00 – 16:30 | Sí |
| Cenas | Todos | 20:30 – 0:00 | Sí |
| Fuera de servicio | Resto | Resto | No |

### 3.2. Cuándo se puede pedir un plato

Un plato se puede pedir en el instante `t` si se cumplen, en este orden:

1. **No está dado de baja** en la carta global.
2. **Hay cocina o no la necesita**: si la franja de `t` es sin cocina, el plato
   no puede tener como puesto uno de cocina. Así, a las 18:00 no aparece el
   cocido sin que nadie lo marque.
3. **No está entre los no disponibles** de la franja de `t`. Esta lista se
   mantiene de un día para otro hasta que el encargado la cambie.
4. **No está agotado hoy**.

La respuesta del dominio no es solo sí o no: da el **motivo** (`DADO_DE_BAJA`,
`SIN_COCINA`, `NO_DISPONIBLE_EN_FRANJA`, `AGOTADO`) para que la interfaz lo
explique.

**Qué es «puesto de cocina».** Cada puesto lleva un indicador `esCocina`. En
la migración, el puesto `puesto-cocina` lo tiene y los demás no. Con el
fichero, el campo opcional `cocina` del puesto (por defecto, falso).

### 3.3. Agotado de hoy

- Lo marca un autorizado o el encargado. Dura hasta **las 6:00 siguientes**: si
  se marca a las 3:00, dura hasta las 6:00 de ese mismo día; si se marca a las
  14:00, hasta las 6:00 del día siguiente.
- Un plato que se agota en la comida sigue agotado en la cena del mismo día,
  salvo que alguien lo desmarque.
- Desmarcarlo no borra el registro: lo cierra con la hora y quién lo hizo.
- Las **líneas ya pedidas** antes del agotado no cambian. Si alguien marca
  agotado un plato mientras otro lo está pidiendo, gana lo que ya está en la
  cuenta.

### 3.4. Cambios de la carta y cuentas abiertas

Cada línea de cuenta guarda su nombre, formato, precio, coste e IVA en el
momento de pedirla (`OrderLineEntity`, `SaleLineEntity`). Cambiar un precio o
un nombre **no afecta** a las cuentas abiertas ni a las ventas cobradas.

Un plato o una familia **nunca se borran**: se dan de baja (`is_active = 0`) y
se pueden recuperar. Una familia dada de baja oculta todos sus platos.

## 4. PIN del encargado

- **Primera vez:** al entrar en Gestión, la app pide crear el PIN, de 4 a 6
  cifras, escrito dos veces.
- **Guardado:** derivado con PBKDF2 y sal aleatoria, y cifrado con una clave
  del Android Keystore, aparte de la base. Nunca en claro ni en la base.
- **Sesión:** se cierra a los 5 minutos sin tocar nada o al salir de Gestión.
- **Fallos:** tras 5 seguidos, bloqueo de 1 minuto; cada bloqueo siguiente
  dobla la espera, hasta un máximo de 30 minutos. Un acierto pone el contador a
  cero. El contador sobrevive a reiniciar la app.
- **Olvido:** no se recupera desde la tablet. El procedimiento técnico (borrar
  solo el PIN con adb, sin tocar ventas ni carta) se documenta en
  `docs/operacion.md`.
- **Cambiar PIN:** desde Permisos, pidiendo el actual.

Mientras no haya empleados (fase 4), el actor de las acciones es
`encargado` cuando se entra con PIN y el camarero genérico del dispositivo en
lo demás, como ya hace la fase 1.

## 5. Pantallas

**Entrada:** botón «Gestión» en la pantalla de Sala, que pide el PIN.

**Inicio de Gestión**, con cuatro apartados:

1. **Carta.**
   - Familias a la izquierda: alta, cambio de nombre, orden y baja.
   - Platos de la familia a la derecha; los dados de baja en gris con
     «Recuperar».
   - Ficha del plato: nombre, familia, puesto, pase, IVA (tipos admitidos),
     formatos (nombre, precio, coste opcional; añadir, quitar y ordenar) y los
     14 alérgenos en casillas con su nombre legal.
   - Al guardar se valida con las mismas reglas que el fichero; los errores se
     ven junto a su campo y no se guarda nada.
2. **Calendario.**
   - Semana en siete columnas, con las franjas como bloques.
   - Al tocar una: nombre, días, horas, con o sin cocina.
   - «No disponibles en esta franja»: la carta por familias con un interruptor
     por plato, y «Copiar de…» otra franja.
3. **Permisos.**
   - «Los camareros pueden marcar agotado» (sí/no, por defecto sí).
   - «Cambiar PIN».
4. **Registro.**
   - Cambios por fecha, del más reciente al más antiguo: quién, qué, antes y
     después.

**En la carta del camarero** (pantalla de Cuenta):

- Arriba, la franja en curso: «Comidas · hasta las 16:30» o «Fuera de
  servicio · sin cocina».
- Los platos con motivo `DADO_DE_BAJA`, `SIN_COCINA` o
  `NO_DISPONIBLE_EN_FRANJA` **no aparecen**.
- Los `AGOTADO` aparecen tachados con la etiqueta «Agotado»; al tocarlos no se
  añaden y sale el aviso «Agotado hoy».
- Mantener pulsado un plato, con permiso: «Marcar agotado» o «Ya hay otra vez».
- La carta se recalcula al cambiar de franja aunque la pantalla siga abierta.

**Aviso de reloj:** si la hora de la tablet es anterior a la última venta
registrada, Gestión muestra un aviso, porque las franjas dependen de la hora.

## 6. Arquitectura

### 6.1. Dominio (`domain/`, sin Android)

- `domain/carta/Franja.kt`: `Franja`, `Calendario` (qué franja toca en `t`,
  qué franjas se pisan) y la franja Fuera de servicio.
- `domain/carta/Disponibilidad.kt`: `disponibilidad(producto, t, ...)` que
  devuelve `Disponible` o `NoDisponible(motivo)`; y `finDeAgotado(t)` (las 6:00
  siguientes, en la zona horaria del dispositivo).
- `domain/carta/EdicionCarta.kt`: valida un plato o una familia editados
  reutilizando las reglas de `CargaCarta.errores()`, sin repetirlas. Se extraen
  a funciones comunes las de producto, formato y familia.
- `domain/gestion/Pin.kt`: reglas del PIN (longitud, cifras, espera tras
  fallos). El cifrado es un puerto.

### 6.2. Casos de uso (`application/`)

Uno por acción: `MarcarAgotado`, `QuitarAgotado`, `GuardarPlato`,
`DarDeBajaPlato`, `RecuperarPlato`, `GuardarFamilia`, `GuardarFranja`,
`CambiarNoDisponibles`, `CambiarPermisoAgotado`, `CrearPin`, `ComprobarPin`,
`CambiarPin`.

Cada uno comprueba el permiso, guarda y escribe su evento de auditoría **en la
misma transacción**. Los nuevos puertos (`GestionCartaRepository`,
`CalendarioRepository`, `AgotadosRepository`, `AjustesRepository`,
`AlmacenPin`) se declaran en `domain/Puertos.kt`.

### 6.3. Datos (Room v1 → v2)

Tablas nuevas:

| Tabla | Columnas |
|---|---|
| `service_slots` | `id`, `name`, `days_mask` (lunes = bit 0), `start_min`, `end_min`, `has_kitchen`, `is_default`, `sort_order` |
| `slot_unavailable` | `slot_id`, `product_id` (clave compuesta) |
| `sold_out` | `id`, `product_id`, `from_ts`, `until_ts`, `marked_by`, `cleared_ts`, `cleared_by` |
| `settings` | `key`, `value` |

Columna nueva: `prep_stations.is_kitchen`.

`CatalogDao` gana `@Update` para familias, productos y formatos, y consultas
que incluyen los dados de baja para Gestión. La carta del camarero sigue
leyendo solo los activos.

**Migración 1 → 2**, escrita a mano y probada con `MigrationTestHelper`, con
datos dentro. Crea las tablas, las tres franjas de partida y
`is_kitchen = 1` para `puesto-cocina`. Sigue sin haber
`fallbackToDestructiveMigration()`.

**Auditoría:** `audit_events`, que ya existe y solo admite añadir. Tipos nuevos:
`PRODUCT_CREATED`, `PRODUCT_UPDATED`, `PRODUCT_DEACTIVATED`,
`PRODUCT_REACTIVATED`, `FAMILY_*` igual, `SLOT_SAVED`,
`SLOT_UNAVAILABLE_CHANGED`, `SOLD_OUT_MARKED`, `SOLD_OUT_CLEARED`,
`SETTING_CHANGED`, `PIN_CREATED`, `PIN_CHANGED`, `PIN_FAILED`. El
`payload_json` lleva el antes y el después.

### 6.4. Fichero de carta

`carta-sala.json` sigue siendo la carga inicial. Cambios compatibles:

- `PuestoJson` gana `cocina: Boolean = false`.
- Las franjas no van en el fichero: se crean con la migración y se editan en
  Gestión.

## 7. Errores

| Situación | Qué pasa |
|---|---|
| Plato editado no válido | No se guarda; errores junto a cada campo |
| Franjas que se pisan | No se guarda; «Cenas viernes choca con Cenas fin de semana el viernes de 20:30 a 0:00» |
| Camarero sin permiso mantiene pulsado | No sale el menú |
| Agotado mientras otro pide | Lo ya añadido a la cuenta se queda |
| PIN incorrecto | «PIN incorrecto»; tras 5, la espera |
| Reloj atrasado | Aviso en Gestión |
| Fallo al guardar | La transacción se revierte entera: ni cambio ni registro |

## 8. Pruebas

- **Dominio, con reloj falso:** franja que cruza la medianoche; cambio de
  franja en el minuto exacto; fin de semana frente a entre semana; Fuera de
  servicio; franjas que se pisan; agotado marcado a las 3:00 y a las 14:00;
  orden de los motivos; validación de un plato editado; espera del PIN.
- **Migración 1 → 2** con datos de la v1.
- **Casos de uso:** con y sin permiso; el evento de auditoría siempre se
  escribe, y nunca sin el cambio.
- **Interfaz (Robolectric/Compose):** crear y comprobar el PIN; editar un
  precio; mantener pulsado para marcar agotado; plato tachado que no se añade;
  plato fuera de franja que no aparece.

## 9. Orden de entrega

Cada paso deja la app utilizable:

1. Dominio (franjas, disponibilidad, validación) y base v2 con migración.
2. Agotado desde la carta del camarero, y la carta filtrada por franja.
3. PIN y edición de la carta (familias y platos).
4. Calendario y no disponibles por franja; permisos.
5. Registro.
