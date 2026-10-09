# Planificación

## Principio

Cada fase deja el sistema **en un estado usable**. Nada de esperar al final para
tener algo que probar en el bar.

## Fases

| Fase | Contenido | Depende de | Entregable verificable | Estado |
|---|---|---|---|---|
| **0. Cimientos** | Proyecto en `es.laterraza.tpv`, dominio puro, `Cents`, esquema Room con `sale_lines` | — | Pruebas del dominio en verde | ✅ **Hecha** |
| **1. Venta e inventario** | Pantalla de venta, carrito, totales, IVA, stock | 0 | **Se vende sin hardware** | Pendiente |
| **2. Impresión y cajón** | `EscPosTcpAdapter`, corte, pulso de cajón, reintentos | 1 | **Ticket real y cajón que abre** | Pendiente |
| **3. QR y cámara** | CameraX + ML Kit, antirrebote, búsqueda por código | 1 | Escaneo real de un código | Pendiente |
| **4. Caja** | Turnos, arqueo, descuadres | 1 | Cierre de caja con descuadre visible | Pendiente |
| **5. Nube y CI/CD** | Backend, `outbox`, idempotencia, despliegue, alertas | 1 | Sincronización real y alerta que suena | Pendiente |
| **6. Pago con tarjeta** | `CardPaymentPort` y adaptador del proveedor | **Contrato firmado** | Cobro real contra tarjeta | Bloqueada |
| **7. Fiscal** | Cadena RRSIF, QR, firma, modo lectura | **Asesor fiscal** | Hashes encadenados verificables | Bloqueada |

**Las fases 1 a 5 no dependen de ninguna decisión externa.** Las 6 y 7 están
bloqueadas por un contrato y por un asesor, y por eso van al final.

**Por qué este orden.** La fase 2 entrega más valor por hora de trabajo que
ninguna otra: convierte el prototipo en algo que **imprime de verdad** y demuestra
que la integración ESC/POS funciona sobre el hardware real, antes de que haya nada
más construido encima.

## Estado de la fase 0

- [x] Proyecto limpio en `es.laterraza.tpv`
- [x] Dinero en céntimos enteros (`Cents`), sin `Double`
- [x] IVA con reparto explícito del redondeo (`VatRate`)
- [x] Carrito inmutable con invariantes (`Cart`)
- [x] Esquema Room v1 con `sale_lines` normalizado
- [x] Sin `fallbackToDestructiveMigration()`
- [x] 28 pruebas del dominio en verde
- [x] Wrapper de Gradle funcionando
- [ ] **Capa de inyección de dependencias (Hilt)** — declarado, sin módulos todavía

## Decisiones abiertas

Ninguna bloquea las fases 1 a 5.

| # | Pregunta | Bloquea | Cuándo |
|---|---|---|---|
| 1 | ¿Qué proveedor de pagos? Necesitamos SDK y contrato | 6 | Antes de la 6 |
| 2 | ¿El asesor fiscal autoriza software propio? | 7 | Antes de la 7 |
| 3 | ~~¿En qué red está la impresora?~~ **Resuelto: Wi-Fi.** Falta solo la **IP** | 2 | Antes de instalar |
| 4 | NIF del negocio y datos fiscales del titular | 1, 7 | Antes de emitir |
| 5 | ¿Qué roles de usuario habrá? (camarero, encargado) | 4 | Antes de la 4 |
| 6 | Carta de productos y precios para la carga inicial | 1 | Antes de la 1 |

### Decisiones cerradas

| Decisión | Respuesta | Consecuencia |
|---|---|---|
| ¿SL o autónomo? | **Autónomo** | El RRSIF es obligatorio desde el **1 de julio de 2027**, no desde el 1 de enero. La fase 7 tiene tres meses de margen sobre la fecha que se suponía. Ver [legal](legal.md) |
| ¿Cifrar la base de datos? | **Sí, SQLCipher** | Implementado en la fase 0. `PassphraseManager` la envuelve con una clave del Android Keystore |
| ¿`shift_id` en `SaleEntity` ahora? | **Sí** | Implementado en la fase 0, con el esquema aún en `version = 1`. Añadirlo después habría costado una `Migration` |
| ¿Cómo se conecta la impresora? | **Por Wi-Fi** | ESC/POS sobre TCP 9100, como ya estaba diseñado. La tablet y la impresora comparten red y la impresora necesita **IP fija** |

## Riesgos

| Riesgo | Impacto | Mitigación |
|---|---|---|
| Que el prototipo se interprete como producto terminado | Se instala y falla el primer día | Los drivers son `delay()`, la nube no existe. Ver [Diagnóstico](diseno/2026-10-09-terraza-tpv-design.md) §3 |
| El formato RRSIF se implementa mal | Cadena inválida, facturas rechazadas | Partir del XSD oficial, no deducirlo. Validar con el asesor antes de emitir |
| El proveedor de pago tarda | Fase 6 bloqueada | `CardPaymentPort` permite cobrar en efectivo mientras tanto |
| La impresora no está en red el día de instalación | Fase 2 bloqueada | Diagnóstico previo e **IP fija** antes del día de instalar |
| La tablet se queda sin batería o se apaga | Se para el local | Bloqueo de pantalla con espera larga y aviso de carga |
| `fallbackToDestructiveMigration()` en producción | **Borrado de datos** | Eliminado en la fase 0; migraciones explícitas |

## Rendimiento: qué importa

Con unos pocos usuarios, el servidor **no es el cuello de botella**. Lo son el
táctil de la tablet y los ~200 ms de la impresora. Optimizar el backend sería
medir lo que no importa.

| Interacción | Presupuesto |
|---|---|
| Abrir la pantalla de venta | < 300 ms |
| Añadir un producto al carrito | < 50 ms |
| Calcular el total con 30 líneas | < 10 ms |
| Enviar el ticket e imprimir | < 1,5 s |
| Cerrar la venta completa | < 2 s |

## Monitorización

**Alertas que merecen la pena** (indican pérdida de dinero o imposibilidad de
cobrar):

```
AVISO     Cola de sincronización con más de 50 ventas pendientes de más de 1 hora
AVISO     Descuadre de caja superior a 5 € en un turno
AVISO     Impresora inaccesible durante más de 15 minutos
CRÍTICA   Terminal sin latido durante más de 30 minutos
CRÍTICA   Backend caído
```

**Latido de la terminal.** La tablet envía un latido cada 5 minutos. Si pasan 30
sin recibir ninguno, salta la alerta crítica. Detecta el caso más grave y más
frecuente en un TPV de un solo local: **la tablet está apagada y nadie lo sabe
hasta que un cliente pide pagar.**

Ver [Diseño técnico](diseno/2026-10-09-terraza-tpv-design.md) §12, §15 y §16.