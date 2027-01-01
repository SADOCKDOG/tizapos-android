# Carta en la web, 0.11.0: plan de tareas

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** la carta de la web sigue a la de la caja, con agotados, cocina cerrada y platos fuera de carta.

**Architecture:** los datos nuevos viven en la caja (esquema 19). Un caso de uso arma la carta pública con una lista
cerrada de campos; un publicador del Core la firma y la envía aparte del cobro. En la web, un receptor PHP comprueba la
firma y sustituye un JSON que la página lee cada 30 segundos.

**Tech Stack:** Kotlin, Room 2.7.1, Compose M3, Ktor client 3.2.3, kotlinx.serialization; PHP 8 sin dependencias; HTML y JS sin dependencias.

**Spec:** [Diseño](../specs/2026-12-31-carta-en-la-web-design.md), aprobado el 2026-12-31.

## Global Constraints

- Versión 0.11.0, `versionCode` 19, base en el esquema 19. No cambian `applicationId`, `PROTOCOLO_LAN` ni el formato de las copias.
- Solo salen: familia, producto, descripción, formato, precio, alérgenos revisados, estado, y hora. Nunca costes, existencias, ventas, clientes, empleados ni ids internos.
- Apagado de fábrica. Ni el bar de ejemplo ni la app de pruebas envían a una dirección que no sea local.
- La clave no va a la base, a las copias, al Registro, al log ni a git.
- Ningún fallo de la web retrasa ni cambia una venta, una comanda o una impresión.
- Solo HTTPS, sin seguir redirecciones. Textos en español con tildes; ficheros con LF. Nunca dos Gradle a la vez.
- Subir, fusionar, instalar y tocar el servidor: cada cosa con confirmación del usuario.

## La clave de la web

No es un usuario: es **una clave que solo sirve para cambiar la carta**. No abre SSH, WordPress ni la base de datos.

- 26 caracteres al azar (130 bits) y 2 de comprobación, en 7 grupos de 4, del alfabeto `ABCDEFGHJKLMNPQRSTUVWXYZ23456789`. Los 2 últimos detectan un error al teclear.
- La crea `herramientas/clave.py` en el PC. Queda en el servidor, cifrada en la tablet y en un papel del dueño.
- La clave no viaja: cada envío lleva una firma HMAC-SHA256 hecha con ella.
- Si se pierde la tablet, se cambia la línea del servidor. Una tablet nueva solo necesita el papel.

## Review Focus

1. **Internet va y viene en pleno servicio:** la caja no se nota y al volver sale solo la última carta. → Tarea 5.
2. **El reloj de la tablet se atrasa, o se cambia de tablet:** los envíos no quedan rechazados para siempre. → Tareas 4 y 5.
3. **Plato fuera de carta con una línea ya pedida cuando dan las 6:00:** la cuenta se cobra igual. → Tarea 2.
4. **Nombre o descripción con `<`, comillas o emojis:** se ve tal cual y no rompe la página. → Tareas 4 y 6.
5. **El dueño cambia la familia a «no se ve en la web» o da de baja un plato:** desaparece también de la página abierta. → Tareas 3 y 6.

---

### Task 1: Datos nuevos en la base (esquema 19)

**Files:** Modify `data/db/CartaEntities.kt` (y donde estén `FamilyEntity` y `ProductEntity`), `PosDatabase.kt`, `Migraciones.kt`, `domain/carta/{Producto,Familia,EdicionCarta}.kt`, repositorio del catálogo, `data/seed/FicheroCarta.kt` y la exportación de la carta. Test: migración, repositorio y fichero de carta.

**Interfaces — Produces:**
- `products`: `description TEXT NOT NULL DEFAULT ''`, `off_menu INTEGER NOT NULL DEFAULT 0`, `allergens_reviewed INTEGER NOT NULL DEFAULT 0`; `families`: `web_visible INTEGER NOT NULL DEFAULT 1`.
- Tabla `daily_offers`, con las mismas columnas y reglas que la de agotados: `id, product_id, from_ts, until_ts, marked_by, cleared_ts, cleared_by`. Nunca se borran filas.
- `Producto(…, descripcion: String = "", fueraDeCarta: Boolean = false, alergenosRevisados: Boolean = false)`, `Familia(…, enWeb: Boolean = true)`, `MIGRACION_18_19`.

- [ ] Prueba `migrar18a19ConservaLaCarta`: una base 18 con un producto y su familia llega a la 19 con descripción vacía, `off_menu` 0, revisados 0 y `web_visible` 1. Prueba `descripcionDeMasDe200SeRechaza`. Prueba `ficheroSinCamposNuevosSigueCargando` con `carta-sala.json` de versión 1.
- [ ] Verlas fallar, implementar y verlas pasar. Esquema `19.json` en `app/schemas`.
- [ ] La exportación incluye `descripcion`, `fueraDeCarta`, `alergenosRevisados` y `enWeb` solo si no tienen el valor de fábrica; la importación los acepta.
- [ ] Commit.

### Task 2: Platos fuera de carta en la caja y los móviles

**Files:** Modify `domain/carta/Disponibilidad.kt`, `application/carta/Disponibles.kt`, `application/pantalla/{CartaActual,Locales,Puertos}.kt`, `domain/cuenta/ErrorCuenta.kt`, `application/Puertos.kt`; Create `application/gestion/OfrecerHoy.kt` y su repositorio Room. Test junto a los de agotados.

**Interfaces:**
- Consumes: Tarea 1; `finDeAgotado(t, zona)`.
- Produces: `MotivoNoDisponible.NO_OFRECIDO_HOY`, comprobado justo después de `DADO_DE_BAJA`; `disponibilidad(…, ofrecidos: Set<String>)`; `interface OfertasRepository` con la forma de `AgotadosRepository`; `OfrecerHoy(productoId, nombre)` y `DejarDeOfrecer(productoId, nombre)`, solo con sesión de encargado; eventos `OFFERED_TODAY` y `OFFER_WITHDRAWN`; familia calculada `Familia("fam-fuera-de-carta", "Fuera de carta", orden = -1)`.

- [ ] Pruebas: sin ofrecer no se puede pedir y dice «*X* no se ofrece hoy»; ofrecido a las 23:00 vale hasta las 6:00 siguientes, también la noche del cambio de hora; ofrecer dos veces no duplica; un camarero recibe `SinPermiso`; agotado y ofrecido sale tachado; **una línea ya pedida se marcha y se cobra después de las 6:00**; la familia calculada sale primera, solo si hay platos ofrecidos, y el plato no se repite en la suya.
- [ ] Prueba con el móvil: `CartaVigenteDto` lleva la familia calculada sin campos nuevos.
- [ ] Ver fallar, implementar, ver pasar y commit.

### Task 3: Ficha del producto y la carta pública

**Files:** Modify `ui/core/gestion/CartaGestion{Pantalla,ViewModel}.kt`, `application/gestion/EdicionCarta.kt`; Create `application/web/CartaPublica.kt`. Test: pantalla, ViewModel y `CartaPublicaTest`.

**Interfaces — Produces:** `class ArmarCartaPublica { suspend operator fun invoke(): CartaPublica }` y

```kotlin
@Serializable data class CartaPublica(val version: Int = 1, val generada: Long, val bar: EstadoBar, val familias: List<FamiliaPublica>)
@Serializable enum class EstadoBar { ABIERTO, SIN_COCINA, CERRADO }
@Serializable data class FamiliaPublica(val nombre: String, val fueraDeCarta: Boolean, val productos: List<ProductoPublico>)
@Serializable data class ProductoPublico(val nombre: String, val descripcion: String, val formatos: List<FormatoPublico>, val alergenos: List<String>?, val estado: EstadoProducto)
@Serializable enum class EstadoProducto { DISPONIBLE, AGOTADO, SIN_COCINA, NO_AHORA }
@Serializable data class FormatoPublico(val nombre: String, val centimos: Long)
```

`alergenos` es `null` si nadie los ha revisado. `CERRADO` cuando la franja en curso es «Fuera de servicio».

- [ ] Ficha: «Descripción», «Fuera de carta» con «Ofrecer hoy» / «Dejar de ofrecer», y «Alérgenos revisados». Familia: «Se ve en la web». Pruebas de que se guardan y de que cancelar no guarda.
- [ ] Prueba `soloSalenLosCamposPermitidos`: serializa una carta con costes, existencias, clientes y empleados de nombre reconocible, y comprueba la lista exacta de claves del JSON y que esos valores no aparecen.
- [ ] Pruebas: familia no visible, producto de baja y fuera de carta sin ofrecer no salen; sin revisar, `alergenos` es `null` y no `[]`; un plato de cocina con la cocina cerrada sale `SIN_COCINA`; en una familia no visible, un plato fuera de carta tampoco sale.
- [ ] Commit.

### Task 4: El receptor de la web

**Files:** Create `web/carta/recibir.php`, `web/carta/clave.ejemplo.php`, `web/herramientas/clave.py`, `web/pruebas/probar_receptor.py`. `clave.php` va en `.gitignore`.

**Interfaces — Produces:** `POST recibir.php`, cuerpo JSON de `CartaPublica`, cabeceras `X-Carta-Numero` (entero) y `X-Carta-Firma` (`hex(HMAC-SHA256(clave, numero + "\n" + cuerpo))`).

| Caso | Respuesta |
|---|---|
| Bien | 200 `{"ok":true}` |
| Firma mala o ausente | 401 |
| Número no mayor que el último | 409 `{"ultimo":n}` |
| Más de 256 KB | 413 |
| JSON o forma no válidos | 422 |
| Otro método | 405 |

- [ ] La firma se compara con `hash_equals` **antes** de leer el JSON o decir el último número. No se usa la hora de la tablet: solo el número creciente, así que un reloj atrasado se arregla con el 409.
- [ ] Bloqueo con `flock`, escritura en un temporal y `rename`. Una carta mala no toca la anterior.
- [ ] Acepta también `{"version":1,"apagada":true}` firmado, para «Dejar de enviar».
- [ ] `probar_receptor.py` comprueba toda la tabla, el envío repetido, dos envíos a la vez, los textos con `<script>` y que `clave.php` no enseña nada. En este PC no hay PHP: se ejecuta contra una carpeta de pruebas del servidor, **con confirmación del usuario**, y se retira al acabar.
- [ ] Commit.

### Task 5: El envío desde la caja

**Files:** Create `application/web/{ConfigWeb,PublicadorCarta}.kt`, `data/web/{ConfigWebFichero,CarteroHttp}.kt`, `di/WebModule.kt`; Modify `ServicioCore.kt`, borrado del bar de ejemplo.

**Interfaces — Produces:** `ConfigWeb(activa: Boolean, direccion: String?)`; `AlmacenConfigWeb` con la forma de `AlmacenConfigDatafono` (preferencias `web`, clave con `Cifrador`); `interface Cartero { suspend fun enviar(numero: Long, cuerpo: String): ResultadoEnvio }`; `ResultadoEnvio { Ok, ClaveMala, Atrasado(ultimo), NoEsLaWeb, SinConexion }`; `PublicadorCarta.estado: StateFlow<EstadoWeb>` con la hora del último envío y el último fallo; `claveBien(texto): Boolean`.

- [ ] Pruebas con reloj virtual: tres cambios en 3 segundos dan un envío; sin cambios, uno cada 5 minutos; tras fallar espera 10 s, 30 s, 1 min y 5 min, y al volver envía **solo la última**; con `Atrasado(n)` reenvía con `n + 1`; con `ClaveMala` se para y lo dice; al dar las 6:00 o cambiar de franja se envía sin que nadie toque nada.
- [ ] Prueba `unaWebColgadaNoRetrasaElCobro`: con el cartero bloqueado, se cobra y se imprime igual.
- [ ] Pruebas del cartero con un servidor TLS de prueba: firma igual a la de un vector fijo calculado con Python; no sigue redirecciones; plazo de 10 s; la clave no sale en ningún mensaje ni excepción.
- [ ] El bar de ejemplo y la app de pruebas solo aceptan direcciones locales. Borrar el ejemplo olvida la configuración.
- [ ] Commit.

### Task 6: La carta de la web

**Files:** Create `web/carta/{index.html,carta.js}`, `web/generar.py` (desde `PRIVATE/web-bar/generar.py`, sin datos del titular). Test: `web/pruebas/probar_pagina.py` con un servidor local.

**Interfaces — Consumes:** `carta.json` de la Tarea 4 y la forma de la Tarea 3.

- [ ] Lee `carta.json` cada 30 s, solo con la página a la vista. La antigüedad es `Date` menos `Last-Modified` de la respuesta, así no depende del reloj del móvil.
- [ ] Casos, cada uno con su captura a 375 px y en PC: normal, agotado, cocina cerrada, bar cerrado, más de 15 minutos sin noticias, apagada, JSON roto, sin JavaScript y sin conexión.
- [ ] «Fuera de carta hoy» va primero. Los estados se leen como texto, no solo por el color. Contraste mínimo 4,5:1 también en gris.
- [ ] Al actualizar no se mueve la página ni se pierde el apartado que se está mirando.
- [ ] Textos solo con `textContent`. Prueba con `<img onerror>` en el nombre y la descripción.
- [ ] La dirección `/carta/` no cambia: es la del QR impreso. Commit.

### Task 7: Gestión › Carta en la web

**Files:** Create `ui/core/gestion/WebGestion{Pantalla,ViewModel}.kt`; Modify `GestionPantalla.kt`, `RegistroViewModel.kt`.

- [ ] Pide dirección y clave, avisa si la clave está mal tecleada, y prueba con «Enviar ahora». Enseña «Última carta enviada a las …» o el fallo en palabras: sin conexión, clave equivocada, esa dirección no es la de la carta.
- [ ] Antes de activar enseña qué va a salir: número de productos, familias que no se ven y **cuántos están sin alérgenos revisados**.
- [ ] «Dejar de enviar» manda la carta apagada; si no hay conexión, lo dice y reintenta.
- [ ] La clave no se enseña una vez guardada. En el Registro queda «Carta en la web activada» o «desactivada», sin la clave. Commit.

### Task 8: Cierre

- [ ] `versionName` 0.11.0 y `versionCode` 19. Versiones, funciones, runbook, planificación, manual técnico y los manuales del encargado y de instalación, con capturas y PDF. En la planificación, la excepción a «nada en la nube» con la fecha del sí del dueño.
- [ ] Suites completas de debug y release, y revisión final de la rama por un agente aparte.
- [ ] Ensayo en el emulador: 0.10.0 con datos → 0.11.0 encima; importar una copia de la 0.10.0; circuito con una web de prueba; cortar internet durante un cobro.
- [ ] **Con confirmación, y por este orden:** PR y fusión; instalar en la tablet, apagado; receptor y página en el servidor, con copia antes; activar en la tablet cuando estén el sí del dueño y los datos de verdad.
- [ ] Prueba final con el móvil y el QR: marcar un agotado y ver el cambio en menos de un minuto. Quitar la clave SSH cuando el usuario lo diga.
