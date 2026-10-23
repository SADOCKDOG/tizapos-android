# API

Hay **dos APIs**, con papeles muy distintos:

| API | Entre | Para qué | ¿Bloquea el servicio si falla? |
|---|---|---|---|
| **Local** | Comanderas ↔ TPV Core, en la LAN del bar | Comandas, mesas, marcha | Sí: si cae, se pasa a la comanda en papel |
| **Nube** | TPV Core → backend | Copia, informes, latido | **Nunca** |

**El diseño de los contratos importa ahora, aunque no existan todavía**: la app no
se puede escribir contra un contrato que cambia cada semana.

---

# API local (Core ↔ comanderas)

Servidor **Ktor (Netty)** dentro de la app del Core. Decisión y motivos en el
[ADR 0002](adr/0002-core-y-comanderas.md).

## Descubrimiento y transporte

- El Core se anuncia por **NSD/mDNS**; si no aparece, la comandera usa la **IP fija**
  configurada.
- **TLS** con el certificado del Core **fijado** en la comandera durante el
  emparejamiento. Nada viaja en claro por el Wi-Fi.
- Peticiones HTTP para las órdenes y un **WebSocket** para los eventos en vivo.

## Emparejamiento

```
1. El gerente pulsa "Emparejar dispositivo" en el Core → muestra un QR
   (dirección del Core, huella del certificado, código de un solo uso)
2. La comandera lee el QR y envía su identificador
3. El gerente confirma con su PIN en el Core
4. El Core devuelve un token de dispositivo; la comandera lo guarda cifrado
   con el Android Keystore
```

El token identifica **el dispositivo**; el **PIN** identifica al empleado que lo
usa. Revocar el dispositivo en el Core invalida el token al instante.

## Órdenes

```http
POST /lan/v1/orders/{orderId}/lines
Authorization: Bearer <token-del-dispositivo>
X-Employee-Session: <sesión abierta con PIN>

{
  "expected_version": 7,
  "lines": [
    { "id": "uuid-generado-en-la-comandera", "product_id": "...",
      "qty": 2, "course_id": "...", "notes": "sin cebolla" }
  ]
}
```

| Situación | Respuesta | Qué hace la comandera |
|---|---|---|
| Versión correcta | `200` con la cuenta y `version: 8` | Marca la comanda como enviada |
| Línea ya recibida (mismo UUID) | `200`, sin duplicar | Igual: **idempotente** |
| Otra comandera cambió la cuenta | `409` con el estado actual | Muestra el estado y reintenta lo que falte |
| Dispositivo revocado | `401` | Pide emparejar de nuevo |

Otras órdenes, con el mismo esquema de versión: abrir mesa, cambiar comensales,
marchar pase, anular línea (con permiso), pedir precuenta.

**La comandera no cobra.** No hay órdenes de cobro en la API local.

## Eventos (WebSocket)

```json
{ "type": "order.updated", "order_id": "...", "table_id": "...", "version": 8 }
{ "type": "table.status",  "table_id": "...", "status": "OCCUPIED" }
{ "type": "printer.status", "station": "COCINA", "reachable": false }
```

Al reconectar, la comandera pide el estado completo de sus mesas: no se fía de
haber recibido todos los eventos.

---

# API de la nube (Core → backend)

## Principios

1. **La nube nunca bloquea el cobro.** Todo lo que falla aquí se degrada, no
   rompe la venta.
2. **Idempotencia por identificador del cliente.** La app genera el UUID; el
   servidor responde igual si recibe la misma venta dos veces.
3. **Los importes viajan en céntimos enteros**, nunca en coma flotante.
4. **Las fechas en UTC ISO-8601**, con el desfase del local aplicado solo al
   mostrar.

## Autenticación

```http
POST /v1/auth/token
Content-Type: application/json

{
  "device_id": "uuid-del-core",
  "secret": "..."
}
```

Respuesta: `{"access_token": "...", "expires_in": 86400}`

**Solo el Core habla con la nube, con un token propio.** Las comanderas nunca se
conectan al backend. Los empleados y sus permisos se gestionan en el Core; la nube
recibe el `employee_id` de cada venta, pero no autentica empleados. Lo importante
es que el token no caduque en mitad de un servicio. El token se renueva con
refresco automático y, si falla, la app **sigue vendiendo** y sincroniza luego.

## Venta

```http
POST /v1/sales
Authorization: Bearer <token>
Idempotency-Key: <uuid-de-la-venta>

{
  "id": "9f1c...",
  "ticket_number": 1042,
  "ts": "2026-10-09T20:14:33Z",
  "total_cents": 1240,
  "shift_id": "...",
  "order_id": "...",
  "employee_id": "...",
  "device_id": "...",
  "payments": [
    { "method": "EFECTIVO", "amount_cents": 1240,
      "cash_given_cents": 2000, "cash_change_cents": 760 }
  ],
  "lines": [
    {
      "product_id": "...",
      "name_snapshot": "Cerveza rubia",
      "qty": 2,
      "unit_price_cents": 225,
      "vat_rate": 21,
      "line_total_cents": 450
    }
  ]
}
```

```http
201 Created
{
  "id": "9f1c...",
  "received_at": "2026-10-09T20:14:34Z",
  "sync_state": "SYNCED",
  "fiscal_record_id": "..."
}
```

| Situación | Respuesta | Qué hace la app |
|---|---|---|
| Venta nueva | `201` | Marca sincronizada |
| Misma venta repetida | `200` con el mismo cuerpo | **Idempotente: no duplica** |
| Token caducado | `401` | Renueva y reintenta una vez |
| Validación fallida | `422` con el campo | Lo guarda en cuarentena y avisa |

**El 422 es importante.** Si una venta se rechaza por un dato inválido, mandarla
en bucle nunca prosperará. Pasa a **cuarentena** y se avisa, en vez de bloquear
la cola detrás de un elemento que siempre va a fallar.

## Sincronización por lotes

```http
POST /v1/sync
```

```json
{
  "terminal_id": "...",
  "sales": [ /* … */ ],
  "shifts": [ /* … */ ],
  "stock_movements": [ /* … */ ]
}
```

Respuesta por elemento:

```json
{
  "results": [
    { "id": "9f1c...", "status": "OK" },
    { "id": "3a2b...", "status": "QUARANTINE", "reason": "line_total_mismatch" }
  ],
  "server_time": "2026-10-09T20:14:40Z"
}
```

| `status` | Significado |
|---|---|
| `OK` | Aceptada, se borra de la `outbox` |
| `QUARANTINE` | Rechazada de forma permanente, requiere revisión |
| `RETRY` | Error temporal, se reintenta con retroceso |

## Turnos y caja

```http
POST   /v1/shifts/open
POST   /v1/shifts/{id}/close
GET    /v1/shifts/{id}
```

## Catálogo

```http
GET /v1/products?updated_since=<iso>
```

Solo lectura. El catálogo se edita desde la app; el servidor es la copia
consolidada. El parámetro `updated_since` permite bajar solo lo que cambió.

## Latido

```http
POST /v1/heartbeat
```

```json
{
  "terminal_id": "...",
  "app_version": "1.0.0",
  "pending_sync": 3,
  "printers_reachable": { "BARRA": true, "COCINA": true },
  "waiter_devices_connected": 3,
  "open_orders": 5,
  "card_attempts_unresolved": 0,
  "shift_open": true,
  "ts": "2026-10-09T20:15:00Z"
}
```

Cada 5 minutos. **Sin latido durante 30 minutos salta una alerta crítica.** Es la
forma de detectar el fallo más frecuente en un TPV de un solo local: el Core
está apagado y nadie lo sabe hasta que un cliente pide pagar.

## Códigos de estado que importan

| Código | Significado | Reacción en la app |
|---|---|---|
| `200` / `201` | Correcto | Limpia la `outbox` |
| `401` | Token caducado | Renueva y reintenta **una vez** |
| `409` | Conflicto de versión | Recarga el recurso |
| `422` | Validación | Cuarentena, no reintentar |
| `429` | Límite de tasa | Espera y reintenta |
| `5xx` | Servidor caído | Reintenta con retroceso |

## Reintentos

| Reintento | Espera |
|---|---|
| 1.º | 0 s |
| 2.º | 2 s |
| 3.º | 5 s |
| 4.º | 15 s |
| 5.º | 60 s |
| Después | Backoff exponencial, hasta 30 min |

## Seguridad

- Todo por **HTTPS** con validación de certificado.
- **Nunca** datos de tarjeta: solo `card_last4`, `provider_tx_id` y `auth_code`.
  El número de tarjeta no sale del datáfono, así que no pasa por ninguna de las
  dos APIs.
- Filtro explícito de logs sobre el cuerpo de las peticiones.
- Token en almacenamiento cifrado de Android, nunca en texto plano en
  preferencias.

## Lo que este contrato **no** tiene

- **Endpoints de facturación.** El módulo fiscal es local y propio; la nube recibe
  el registro ya firmado, no lo genera.
- **Gestión de usuarios.** Empleados y dispositivos se gestionan en el Core.
- **Webhooks.** No hay nada más que notificar: la app pregunta.

Ver [Arquitectura](arquitectura.md) y [Legal](legal.md).