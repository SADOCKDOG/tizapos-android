# ADR 0002 — TPV Core en barra y comanderas Android en la red local

- **Estado:** Aceptado
- **Fecha:** 2026-10-10
- **Sustituye a:** la decisión **D2** ("1 local, 1 terminal") del
  [diseño técnico](../diseno/2026-10-09-terraza-tpv-design.md)
- **Relacionado:** [ADR 0003 — Cobro con tarjeta](0003-cobro-con-tarjeta.md)

## Contexto

El diseño original era un TPV de **mostrador**: una tablet, un carrito, cobrar,
imprimir. Bar La Terraza funciona como **hostelería con servicio en mesa**:

- Los camareros toman comandas en **varios teléfonos Android** junto a la mesa.
- Las mesas están en dos zonas, **interior y terraza**, y se registra el número de
  **comensales**.
- La comida se imprime en **cocina** y la bebida en **barra**, cada una en su
  impresora.
- La cocina trabaja por **pases** (primeros, segundos…), y el camarero decide
  cuándo **marcha** cada uno. El procedimiento exacto lo pactan gerente, cocina y
  camareros, así que tiene que ser **configurable**.
- En barra hay una caja que cobra las **mesas cerradas** y los **pedidos de
  barra**.
- El gerente **da de alta cada dispositivo** y lo asocia a un empleado.

D2 no admite nada de esto: no hay cuentas abiertas, ni varios dispositivos, ni
más de una impresora.

## Decisión

### Topología

```
                         Wi-Fi del bar (LAN)
   ┌───────────────┐                              ┌────────────────────────┐
   │ Comandera 1   │──┐                       ┌──►│ Epson TM-m30III (barra)│──RJ-11──► Cajón APG
   │ (móvil)       │  │   HTTP + eventos      │   │ bebidas + tickets      │
   └───────────────┘  │   ┌────────────────┐  │   └────────────────────────┘
   ┌───────────────┐  ├──►│   TPV CORE     │──┤   ┌────────────────────────┐
   │ Comandera 2   │──┤   │ (tablet barra) │  ├──►│ Epson TM-U220IIB       │
   └───────────────┘  │   │ Room cifrada   │  │   │ (cocina, impacto)      │
   ┌───────────────┐  │   │ servidor LAN   │  │   └────────────────────────┘
   │ Comandera N   │──┘   │ cola impresión │  │   ┌────────────────────────┐
   └───────────────┘      │ pagos · fiscal │  └──►│ Datáfono DX4000        │
                          └───────┬────────┘      │ (REST :3000)           │
                                  │ internet (opcional)└────────────────────────┘
                                  ▼
                        Backend en la nube (copia, panel, AEAT)
```

### El Core es la única fuente de verdad

El **TPV Core** es la tablet de barra (D1 sigue vigente). Hace todo lo que exige
coherencia:

- Guarda la base de datos (Room + SQLCipher). **Es la única base con datos de
  negocio.**
- Expone un **servidor HTTP en la LAN** para las comanderas.
- Gestiona la **cola de impresión** de todas las impresoras.
- Habla con el **datáfono** ([ADR 0003](0003-cobro-con-tarjeta.md)).
- Lleva la **cadena fiscal** y la **outbox** hacia la nube.

Las **comanderas son clientes ligeros**: muestran la carta y las mesas, envían
comandas y reciben el estado en vivo. **No guardan ventas ni datos fiscales.**

### Un solo código, dos roles

Es una sola app con el dominio compartido. El rol (**Core** o **Comandera**) se
fija al emparejar el dispositivo y no se cambia desde la interfaz del camarero.

Se descartó hacer dos apps porque duplicaría el modelo de carta, mesas y pases, y
lo que más importa es que el camarero y la caja vean exactamente lo mismo.

### Protocolo Core ↔ comandera

| Aspecto | Decisión |
|---|---|
| Transporte | HTTP/JSON sobre la LAN con TLS. Servidor embebido en el Core (Ktor, motor Netty: CIO no admite HTTPS, falla al arrancar con «CIO Engine does not currently support HTTPS») |
| Estado en vivo | Canal de eventos (WebSocket) para mesas, líneas y avisos de cocina |
| Descubrimiento | NSD/mDNS, con **IP fija del Core** como respaldo |
| Cifrado | TLS con certificado propio del Core, **fijado en el emparejamiento** |
| Idempotencia | Cada comanda y cada línea llevan un **UUID generado en la comandera**. Un reintento por Wi-Fi inestable nunca duplica un plato |
| Concurrencia | Cada cuenta lleva un **número de versión**. Si dos camareros tocan la misma mesa, el segundo recibe un conflicto y ve el estado actualizado, en vez de pisar al primero |

> **Nota del 2026-11-04:** el canal de eventos se ha hecho con **SSE** y no con WebSocket: el motor de Ktor que usa el móvil soporta SSE y no WebSocket, y el móvil no necesita mandar nada por el canal. Los eventos solo avisan de qué ha cambiado, sin datos. Ver la [spec de la entrega 4](../superpowers/specs/2026-11-03-fase3-comanderas-4-en-vivo-design.md), §2 y §3.

### Dispositivos y empleados

1. **Emparejamiento.** El gerente crea el dispositivo en el Core, y el Core muestra
   un **QR de un solo uso**. La comandera lo escanea y recibe su token y la huella
   del certificado. El Core guarda solo el **hash** del token.
2. **Asociación.** Cada dispositivo se asocia a un empleado por defecto, como pidió
   el gerente.
3. **Identificación.** Al empezar el turno, el empleado introduce su **PIN**. Así
   un móvil compartido o prestado sigue registrando quién hizo cada cosa.
4. **Revocación.** Un móvil perdido se da de baja en el Core y su token deja de
   valer al instante.

Toda acción queda registrada con **dispositivo + empleado + hora**: comanda,
marcha, anulación y cobro.

### Qué pasa cuando algo falla

| Fallo | Comportamiento |
|---|---|
| **Cae internet** | Nada cambia en el servicio. Solo se retrasa la sincronización con la nube |
| **Una comandera pierde el Wi-Fi** | La comanda queda en borrador en el móvil, con aviso visible, y se reintenta sola. Nunca se da por enviada sin confirmación del Core |
| **No responde la impresora de cocina** | El trabajo queda en cola. Tras los reintentos, el Core avisa en barra y ofrece **reimprimir en la impresora de barra** |
| **Cae el router o el Wi-Fi** | El Core sigue cobrando en barra, pero comanderas e impresoras dependen de la LAN. Mitigación: **router y Core en un SAI**, y comanda en papel como procedimiento de emergencia (ver [runbook](../runbook.md)) |
| **El Core se apaga** | Se para el servicio en mesa. Mitigación: Core **siempre enchufado**, servicio en primer plano, exento de optimización de batería, y alerta de latido |

> El principio "el cobro nunca depende de la red" pasa a ser **"el servicio nunca
> depende de internet"**. La LAN del bar es ahora infraestructura crítica, igual
> que la luz.

### Reparto de la app y primera instalación (nota del 2026-11-05)

Un móvil nuevo instala la app desde la propia caja, sin PC ni tienda de aplicaciones. Caja y
comandera son el mismo APK, así que la caja reparte su APK instalado.

- **Primera instalación: HTTP sin cifrar.** **Gestión › Dispositivos › Repartir la app** abre
  durante 5 minutos, como mucho, un servidor aparte en el puerto 8080 que solo sirve
  `GET /laterraza.apk`. El móvil lo descarga con su navegador leyendo un QR.
- **Riesgo aceptado:** quien esté en la red durante esa ventana podría cambiar el archivo de la
  primera instalación. Se acepta porque la red es solo del bar (los clientes no se conectan a
  ella), la ventana es corta y solo la abre quien entra en Gestión.
- **Por qué no HTTPS:** con el certificado de la caja el navegador avisa y obliga a saltarse el
  aviso; nadie comprobaría la huella, así que no protegería más. Y un móvil sin la app aún no
  puede fijarla.
- **Actualizaciones:** sin ese riesgo. Van dentro de la app por el canal TLS con la huella
  fijada, comprobando tamaño y SHA-256, y Android pide confirmar cada instalación.
- **Permiso nuevo:** `REQUEST_INSTALL_PACKAGES`. También lo lleva la tablet, por ser el mismo
  APK, pero no lo usa.

Detalle en la [spec de la entrega 5](../superpowers/specs/2026-11-04-fase3-comanderas-5-reparto-design.md).

## Alternativas descartadas

- **Base de datos en la nube como centro.** Un corte de fibra pararía las
  comandas: es justo lo que el proyecto quiere evitar.
- **Comanderas que se sincronizan entre ellas (P2P).** Dos camareros editando la
  misma mesa sin un árbitro producen conflictos que nadie sabría resolver en
  plena hora punta.
- **Un miniPC como servidor.** Es más robusto como servidor, pero añade otra
  plataforma (otro lenguaje o despliegue) y un aparato más. Se deja como
  evolución: las comanderas solo conocen la API del Core, así que mover el Core a
  otro hardware no las afecta.

## Consecuencias

- **Nuevo modelo de datos de hostelería**: zonas, mesas, cuentas abiertas, líneas
  con pase y estado, puestos de preparación, cola de impresión, dispositivos,
  empleados e inventario. Ver [modelo de datos](../modelo-datos.md).
  El esquema sigue en `version = 1`, así que **no hace falta migración**.
- **Nueva dependencia:** servidor HTTP embebido. Su versión tiene que ser
  compatible con el eje de versiones de [ADR 0001](0001-stack-tecnologico.md)
  (Kotlin 2.2.20).
- **La planificación se reordena**: ver [planificación](../planificacion.md).
- **Los documentos de funciones, módulos y UI** describen todavía el modelo de
  mostrador y se reescriben en la fase correspondiente.
