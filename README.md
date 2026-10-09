# TPV Bar La Terraza

Sistema de punto de venta para **Bar La Terraza**, en Arroyomolinos de León
(Huelva, Andalucía), España.

Aplicación Android que **funciona sin conexión**, cobra, imprime ticket en una
impresora térmica ya instalada y sincroniza con la nube en segundo plano. El
negocio nunca deja de vender porque se caiga la fibra.

> **Estado: en construcción.** La fase 0 (cimientos) está completa y verificada.
> Las demás fases están documentadas y planificadas, no implementadas.
> Ver [Planificación](docs/planificacion.md).

## El negocio en números

| Dato | Valor |
|---|---|
| Local | Arroyomolinos de León, Huelva, Andalucía |
| Titular | **Autónomo** |
| Obligación fiscal | **RRSIF / Veri*Factu** desde el **1 de julio de 2027** |
| TicketBAI (País Vasco) | No aplica |
| SII (Andalucía) | No aplica, por volumen |
| Impresora | Epson TM-m30III, **por Wi-Fi**, ESC/POS sobre TCP 9100 |
| Cajón | APG ECD330B, pulso de 24 V desde la impresora |

Antes del 1 de julio de 2027 se está en *periodo de pruebas*, y no hay ninguna
obligación activa. Ver [Documentación legal](docs/legal.md).

---

## Qué hace

- **Venta** con carrito, descuentos y desglose de IVA
- **Inventario** con control de stock y avisos de reposición
- **Lectura de códigos** con la cámara (código de barras y QR), en el dispositivo
- **Impresión de tickets** en la Epson TM-m30III del propio bar
- **Apertura de cajón** de monedas
- **Turnos de caja** con arqueo y descuadre visible
- **Sincronización en la nube** que nunca bloquea el cobro
- **Facturación** con sistema propio adaptado al RRSIF (Veri*Factu)

## Qué NO hace, y por qué

| No hace | Motivo |
|---|---|
| No usa SumUp | Decisión del cliente: sin terceros para la facturación ni el cobro |
| No depende de internet para cobrar | Requisito: un corte de fibra no para el bar |
| No es un microservicios | Un local, una terminal. Serían 7 unidades de despliegue para 3-5 usuarios |

El prototipo heredado **simulaba** el hardware con `delay()` y `random()`, y la
nube no existía. Todo eso está documentado y reescrito en el diseño técnico.

---

## Documentación

| Documento | Para quién |
|---|---|
| [Diseño técnico completo](docs/diseno/README.md) | Referencia del proyecto |
| [Arquitectura](docs/arquitectura.md) | Cómo está construido el sistema |
| [Módulos](docs/modulos.md) | Qué hace cada parte y qué no hace |
| [Hardware](docs/hardware.md) | Los dispositivos del albarán y su integración |
| [UI/UX y layout](docs/ui-ux.md) | Pantallas, criterios y accesibilidad |
| [Modelo de datos](docs/modelo-datos.md) | Esquema, dinero e IVA |
| [Funciones](docs/funciones.md) | Comportamiento por pantalla |
| [API](docs/api.md) | Contrato del backend |
| [Documentación legal](docs/legal.md) | Veri*Factu, RRSIF y obligaciones |
| [Planificación](docs/planificacion.md) | Fases, entregables y riesgos |
| [Desarrollo](docs/desarrollo.md) | Montar el entorno y trabajar en el código |
| [Runbook](docs/runbook.md) | Qué hacer cuando algo falla en el bar |
| [ADRs](docs/adr/) | Decisiones técnicas y su porqué |
| [Albarán [retirado]](docs/ALBARAN-[retirado].jpg) | El documento original del hardware |
| [Auditoría](docs/auditoria.md) | Qué falta para operar en el bar |

## Documento de diseño

El documento que origina todo esto, con análisis del prototipo heredado, flujos
detallados y diagramas, está en:

**[docs/diseno/2026-10-09-terraza-tpv-design.md](docs/diseno/2026-10-09-terraza-tpv-design.md)**

---

## Estado del código

```
app/src/main/java/es/laterraza/tpv/
├── domain/                  Kotlin puro, sin Android. Testeable en la JVM.
│   ├── money/               Cents, VatRate
│   └── cart/                Cart, CartLine
└── data/db/                 Room: entidades, DAOs, base de datos cifrada
    ├── PassphraseManager.kt Clave de la base, envuelta por el Android Keystore
    └── PosDatabase.kt       Room + SQLCipher
```

**Fase 0 completada:**

- 28 pruebas del dominio en verde
- Esquema Room v1 exportado (6 tablas, 12 índices)
- **Base de datos cifrada con SQLCipher**: la clave es de 32 bytes generados al
  azar y se guarda cifrada con una clave AES del Android Keystore, que no se puede
  exportar. Quien tenga el APK no puede leer la base
- **`shift_id` en las ventas**, con clave foránea a `cash_shifts`: es lo que
  permite el arqueo de caja de la fase 4. Se añadió ahora, con el esquema todavía
  en `version = 1`, porque después habría costado una `Migration`
- Sin `fallbackToDestructiveMigration()`: la app **falla al abrir la base** antes
  que borrar el histórico fiscal
- Compilando con Gradle 9.5.0 + AGP 8.13.0 + Kotlin 2.2.20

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