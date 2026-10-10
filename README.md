# TPV Bar La Terraza

Sistema de punto de venta para **Bar La Terraza**, en Arroyomolinos de León
(Huelva, Andalucía), España.

Aplicación Android para **hostelería con servicio en mesa**: los camareros toman
comandas en sus móviles (comanderas), que se imprimen en cocina y en barra, y la
caja cobra en la tablet de barra (TPV Core). Todo funciona en la red local del
bar: **el servicio nunca depende de internet**, y la nube se sincroniza en segundo
plano.

> **Estado: en construcción.** Las fases 0 (cimientos) y 1 (carta, mesas y
> cuentas) están completas y probadas en la JVM. La versión de release todavía no
> sirve para el bar: falta el emisor real del ticket y cargar la carta y las mesas
> reales. Las demás fases están documentadas y planificadas, no implementadas.
> Ver [Planificación](docs/planificacion.md).

## El negocio en números

| Dato | Valor |
|---|---|
| Local | Arroyomolinos de León, Huelva, Andalucía |
| Titular | **Autónomo** |
| Obligación fiscal | **RRSIF / Veri*Factu** desde el **1 de julio de 2027** |
| TicketBAI (País Vasco) | No aplica |
| SII (Andalucía) | No aplica, por volumen |
| Zonas | Interior y terraza |
| Dispositivos | Tablet Android en barra (Core) y móviles Android (comanderas) |
| Impresora de barra | Epson TM-m30III, **por Wi-Fi**, ESC/POS sobre TCP 9100 |
| Impresora de cocina | Epson TM-U220IIB (142), de impacto, **por comprar** |
| Cajón | APG ECD330B, pulso de 24 V desde la impresora de barra |
| Datáfono | Ingenico DX4000 de CaixaBank (Comercia), integración pendiente de la apiKey |

Antes del 1 de julio de 2027 se está en *periodo de pruebas*, y no hay ninguna
obligación activa. Ver [Documentación legal](docs/legal.md).

---

## Qué hace

- **Mesas y cuentas** por zona, con número de comensales
- **Comandas desde el móvil** del camarero, con **pases** configurables que se
  marchan a cocina cuando toca
- **Comandas impresas por puesto**: comida en cocina, bebida en barra
- **Cobro en barra** de mesas y pedidos de barra, en efectivo o con tarjeta
  (datáfono integrado), con división de cuenta
- **Empleados y dispositivos** dados de alta por el gerente, con PIN
- **Inventario** de cocina y de barra, con escandallos y mermas
- **Impresión de tickets y precuentas** en la Epson TM-m30III de barra
- **Apertura de cajón** de monedas
- **Lectura de códigos** con la cámara (opcional, sin fecha)
- **Turnos de caja** con arqueo y descuadre visible
- **Sincronización en la nube** que nunca bloquea el cobro
- **Facturación** con sistema propio adaptado al RRSIF (Veri*Factu)

## Qué NO hace, y por qué

| No hace | Motivo |
|---|---|
| No factura con terceros | El ticket y la cadena Veri*Factu los genera el propio TPV. El cobro con tarjeta sí pasa por la entidad de pago ([ADR 0003](docs/adr/0003-cobro-con-tarjeta.md)) |
| No usa el SumUp Air en producción | Decisión del dueño: no quiere depender de SumUp. SumUp solo se usa como banco de pruebas |
| No depende de internet para el servicio | Requisito: un corte de fibra no para el bar. Comanderas, impresoras y datáfono trabajan en la red local |
| No es un microservicios | Un local, un Core y unas pocas comanderas. Serían 7 unidades de despliegue para 3-5 usuarios |

El prototipo heredado **simulaba** el hardware con `delay()` y `random()`, y la
nube no existía. Todo eso está documentado y reescrito en el diseño técnico.

---

## Documentación

| Documento | Para quién |
|---|---|
| [Diseño técnico completo](docs/diseno/README.md) | Referencia del proyecto |
| [Arquitectura](docs/arquitectura.md) | Cómo está construido el sistema |
| [Módulos](docs/modulos.md) | Qué hace cada parte y qué no hace |
| [Hardware](docs/hardware.md) | Los dispositivos, la red del bar y su integración |
| [UI/UX y layout](docs/ui-ux.md) | Pantallas, criterios y accesibilidad |
| [Modelo de datos](docs/modelo-datos.md) | Esquema, dinero e IVA |
| [Funciones](docs/funciones.md) | Comportamiento por pantalla |
| [API](docs/api.md) | API local Core ↔ comanderas y contrato del backend |
| [Documentación legal](docs/legal.md) | Veri*Factu, RRSIF y obligaciones |
| [Planificación](docs/planificacion.md) | Fases, entregables y riesgos |
| [Desarrollo](docs/desarrollo.md) | Montar el entorno y trabajar en el código |
| [Runbook](docs/runbook.md) | Qué hacer cuando algo falla en el bar |
| [ADRs](docs/adr/) | Decisiones técnicas y su porqué |
| [Auditoría](docs/auditoria.md) | Qué falta para operar en el bar |

## Documento de diseño

El documento que origina todo esto, con análisis del prototipo heredado, flujos
detallados y diagramas, está en:

**[docs/diseno/2026-10-09-terraza-tpv-design.md](docs/diseno/2026-10-09-terraza-tpv-design.md)**

---

## Estado del código

```
app/src/main/java/es/laterraza/tpv/
├── domain/          Kotlin puro, sin Android. Testeable en la JVM.
│   ├── money/       Cents, VatRate
│   ├── cart/        Cart, CartLine
│   ├── carta/       Familias, productos, formatos y alérgenos
│   ├── sala/        Zonas, mesas, pases y puestos
│   ├── cuenta/      Cuenta, líneas, estados y errores
│   └── venta/       Venta, pagos y desglose de IVA
├── application/     Puertos y casos de uso: abrir, pedir, anular, cobrar
├── data/
│   ├── db/          Room + SQLCipher: entidades y DAOs
│   ├── repo/        Repositorios Room que implementan los puertos
│   ├── seed/        Datos de referencia que necesita cualquier instalación
│   └── sistema/     Reloj del sistema
├── di/              Módulos Hilt
└── ui/core/         Compose: Sala, Cuenta, Cobro y Ticket (tablet de barra)
```

**Fase 1 completada** (carta, mesas y cuentas):

- Se abre una mesa o una cuenta de barra, se pide, se envía, se marchan los pases,
  se anula o se invita con motivo, se pide la precuenta y se cobra en efectivo.
  El ticket y la precuenta se ven en pantalla con la maqueta de impresión; la
  impresora llega en la fase 2
- Esquema de hostelería en Room v1: 23 tablas y 31 índices, sin migración porque
  no hay ninguna instalación en producción. Ver [modelo de datos](docs/modelo-datos.md)
- Las anulaciones, las invitaciones y los cambios sobre una precuenta ya entregada
  quedan en `audit_events`, con quién, cuándo y el motivo cuando lo hay
- 172 pruebas en verde en debug (165 en release), con una prueba de aceptación que
  recorre la fase entera. Room se prueba en la JVM con Robolectric
- La carta y las mesas de debug son de ejemplo (`SemillaDebug`). Release arranca
  sin carta ni mesas: las reales se cargarán desde datos privados, fuera de git

**Fase 0 completada** (cimientos):

- **Base de datos cifrada con SQLCipher**: la clave es de 32 bytes generados al
  azar y se guarda cifrada con una clave AES del Android Keystore, que no se puede
  exportar. Quien tenga el APK no puede leer la base
- **`shift_id` en las ventas**, con clave foránea a `cash_shifts`: es lo que
  permite el arqueo de caja de la fase 4
- Sin `fallbackToDestructiveMigration()`: la app **falla al abrir la base** antes
  que borrar el histórico fiscal
- Compilando con Gradle 9.5.0 + AGP 8.13.0 + Kotlin 2.2.20 + Hilt 2.56.2

---

## Empezar

Requisitos: JDK 17 o superior, Android SDK con la API 36.

```bash
git clone https://github.com/SADOCKDOG/LA_TERRAZA.git
cd LA_TERRAZA
./gradlew :app:testDebugUnitTest
```

Instrucciones completas en [docs/desarrollo.md](docs/desarrollo.md).

## Fuentes oficiales

La normativa de este proyecto se cita siempre desde la fuente oficial. Ver
[docs/legal.md](docs/legal.md) para los enlaces y las fechas verificadas.