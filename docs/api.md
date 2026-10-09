# API

Contrato del backend. **El diseño del contrato importa ahora, aunque el backend
todavía no exista**: la app no se puede escribir contra un contrato que cambia
cada semana.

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
  "device_id": "uuid-de-la-terminal",
  "secret": "..."
}
```

Respuesta: `{"access_token": "...", "expires_in": 86400}`

**Un token por terminal, no por usuario.** Un bar con un camarero y un encargado
no necesita RBAC sophistication; necesita que la tablet funcione sola y que el
token no caduque en mitad de un servicio. El token se renueva con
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
  "payment_method": "CASH",
  "cash_given_cents": 2000,
  "cash_change_cents": 760,
  "shift_id": "...",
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
  "printer_reachable": true,
  "shift_open": true,
  "ts": "2026-10-09T20:15:00Z"
}
```

Cada 5 minutos. **Sin latido durante 30 minutos salta una alerta crítica.** Es la
forma de detectar el fallo más frecuente en un TPV de un solo local: la terminal
está apagada y nadie lo sabe hasta que un cliente pide pagar.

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
- **Nunca** datos de tarjeta: solo `last4`, `psp_tx_id`, `psp_auth_code`. El PAN
  no pasa por esta API en ningún momento.
- Filtro explícito de logs sobre el cuerpo de las peticiones.
- Token en almacenamiento cifrado de Android, nunca en texto plano en
  preferencias.

## Lo que este contrato **no** tiene

- **Endpoints de facturación.** El módulo fiscal es local y propio; la nube recibe
  el registro ya firmado, no lo genera.
- **Gestión de usuarios.** Un local, una terminal.
- **Webhooks.** No hay nada más que notificar: la app pregunta.

Ver [Arquitectura](arquitectura.md) y [Legal](legal.md).