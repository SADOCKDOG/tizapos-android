# TPV Bar La Terraza

Sistema de punto de venta para **Bar La Terraza**, en Arroyomolinos de León
(Huelva, Andalucía), España.

Aplicación Android para **hostelería con servicio en mesa**: los camareros toman
comandas en sus móviles (comanderas), que se imprimen en cocina y en barra, y la
caja cobra en la tablet de barra (TPV Core). Todo funciona en la red local del
bar: **el servicio nunca depende de internet**. No hay nada en la nube: los datos se quedan en
la tablet y se guardan con copias de seguridad que hace el encargado.

> **Estado a 2026-12-29: instalada en la tablet de la caja, aún no se cobra con ella.** Tiene la versión **0.6.0**, con las fases 0 a 5 (carta,
> mesas, impresión, comanderas, caja y empleados, inventario), el coste medio y los márgenes, el cobro con tarjeta manual y las copias de seguridad con
> avisos locales. Siguen en curso la revisión
> de carta e inventario, el cobro integrado con el datáfono (a la espera de Comercia) y la facturación VERI\*FACTU, que
> **no está en la caja real**. Qué trae cada versión: [Versiones](docs/versiones.md). Las tareas pendientes:
> [Planificación](docs/planificacion.md).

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
| Datáfono | De CaixaBank (Comercia). El modelo actual (APOS A8 Pro) no admite integraciones: consulta abierta con el banco. Mientras, se cobra con «Tarjeta (manual)» |

Antes del 1 de julio de 2027 se está en *periodo de pruebas*, y no hay ninguna
obligación activa. Ver [Documentación legal](docs/legal.md).

---

## Qué hace

### En uso en el bar

- **Mesas y cuentas** por zona, con número de comensales
- **Comandas desde el móvil** del camarero, con **pases** configurables que se marchan a cocina cuando toca
- **Comandas impresas por puesto**. Hoy sale todo por la impresora de barra; la de cocina está por comprar
- **Cobro en barra** de mesas y pedidos de barra: efectivo, **tarjeta manual** (se cobra en el datáfono y se
  apunta, con el número de operación) y **a cuenta** (fiado), con el saldo de cada cliente
- **Tickets de hoy en el móvil**, para consultarlos, y **actualización de los móviles desde la caja**
- **Empleados y dispositivos** dados de alta por el encargado, con PIN, y **fichaje**
- **Inventario** de cocina y de barra, por familias: cada producto de la carta con su referencia a inventario, que se
  descuenta al cobrar; mermas, recuentos y avisos de stock
- **Exportar la carta** a un fichero para Excel, con precios, costes y referencias
- **Tickets y precuentas** en la Epson TM-m30III de barra, y **apertura del cajón**
- **Turnos de caja** con arqueo, descuadre visible, informe X y cierre Z
- **Copias de seguridad** cifradas, con avisos y restauración en una tablet nueva
- **Avisos locales** de batería baja y de caja apagada, y arranque al encender la tablet
- **Cadena fiscal de ensayo**: registra y encadena, pero no envía nada ni imprime QR

### En desarrollo o aparcado

| Qué | Estado |
|---|---|
| **Coste medio, rendimiento y márgenes de la carta** | Hecho (0.6.0) |
| **Elaboraciones propias** (salsas, fondos y guisos con su coste) | Hecho en la 0.7.0, pendiente de instalar en la caja real |
| **Cuadre entre ventas y existencias** | Siguiente fase de la revisión de carta e inventario |
| **Facturación VERI\*FACTU** (QR, envío a la AEAT) | En desarrollo, [PR 54](https://github.com/SADOCKDOG/LA_TERRAZA/pull/54) en borrador. **No está en la caja real.** Faltan un certificado nuevo, probar el envío y las dudas del asesor |
| **Cobro integrado con el datáfono** | A la espera de Comercia: el terminal actual no admite integraciones |
| **Sincronización en la nube** | Aparcada por decisión del titular (2026-11-25): nada sale del bar |
| **Dividir una cuenta, moverla de mesa o juntar mesas** | Sin hacer |
| **Lectura de códigos con la cámara** | Opcional, sin fecha |
| **Compras y proveedores** | Idea, después de las fases actuales |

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
| Manual del camarero ([texto](docs/manuales/camareros.md), [PDF](docs/manuales/pdf/camareros.pdf)) | Atender, pedir, enviar y cobrar, en la tablet y en el móvil |
| Manual del encargado ([texto](docs/manuales/encargado.md), [PDF](docs/manuales/pdf/encargado.pdf)) | Caja, carta, stock, personal, móviles y copias |
| Manual de instalación ([texto](docs/manuales/instalacion.md), [PDF](docs/manuales/pdf/instalacion.pdf)) | Red, impresoras Epson, app, primeros pasos y cambio de red |
| [Manual técnico](docs/manual-tecnico.md) | Montar, configurar y actualizar el sistema |
| [Versiones](docs/versiones.md) | Qué trae cada versión de la app, para el bar |
| [Runbook](docs/runbook.md) | Qué hacer cuando algo falla en el bar |
| [ADRs](docs/adr/) | Decisiones técnicas y su porqué |
| [Auditoría](docs/auditoria.md) | Qué falta para operar en el bar |

## Documento de diseño

El documento que origina todo esto, con análisis del prototipo heredado, flujos
detallados y diagramas, está en:

**[docs/diseno/2026-10-09-terraza-tpv-design.md](docs/diseno/2026-10-09-terraza-tpv-design.md)**

---

## Estructura del código

```
app/src/main/java/es/laterraza/tpv/
├── domain/          Kotlin puro, sin Android. Testeable en la JVM: dinero, carta, sala, cuenta, venta,
│                    caja, personal, inventario, copias, fiscal, impresión...
├── application/     Puertos y casos de uso, sin Android
├── data/            Room + SQLCipher, repositorios, servidor LAN, copias, descargas, impresión
├── di/              Módulos Hilt
└── ui/
    ├── core/        Compose de la tablet de la caja (Sala, Cuenta, Cobro, Caja, Gestión...)
    ├── comandera/   Compose de los móviles de camarero
    └── rol/         La pregunta de «¿cómo se va a usar este dispositivo?»
```

Lo que hay hecho, fase a fase, y lo que falta: [Planificación](docs/planificacion.md). Cómo está
construido: [Arquitectura](docs/arquitectura.md). Dos decisiones que conviene conocer:

- **La base de datos va cifrada con SQLCipher.** La clave son 32 bytes al azar, guardados cifrados con una
  clave del Android Keystore que no se puede exportar: quien tenga el APK no puede leer la base.
- **Sin `fallbackToDestructiveMigration()`.** La app falla al abrir la base antes que borrar el histórico.
  Todos los cambios de esquema llevan su migración y su prueba.

Se compila con Gradle 9.5.0, AGP 8.13.0 y Kotlin 2.2.20.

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