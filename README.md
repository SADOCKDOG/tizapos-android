# TizaPOS

**TPV y gestión de sala offline-first para hostelería.**

Aplicación Android para **hostelería con servicio en mesa**: los camareros toman
comandas en sus móviles (comanderas), que se imprimen en cocina y en barra, y la
caja cobra en la tablet de barra (TPV Core). Todo funciona en la red local del
bar: **el servicio nunca depende de internet**. Las ventas y los demás datos se quedan en
la tablet y se guardan con copias de seguridad que hace el encargado. Lo único que puede salir a
internet es la carta, para la web del bar, y solo si el encargado lo activa.

> **Estado a 2027-01-01: instalada en la caja del primer cliente, [Bar La Terraza](docs/instalaciones/bar-la-terraza.md); aún no se cobra con ella.** Tiene la versión **0.11.0**, con las fases 0 a 5 (carta,
> mesas, impresión, comanderas, caja y empleados, inventario), el coste medio y los márgenes, el cobro con tarjeta manual y las copias de seguridad con
> avisos locales. La carta en la web está instalada en la tablet y en el servidor, **pendiente de activar**. Siguen en curso la revisión
> de carta e inventario, el cobro integrado con el datáfono (a la espera de Comercia) y la facturación VERI\*FACTU, que
> **no está en la caja real**. Qué trae cada versión: [Versiones](docs/versiones.md). Las tareas pendientes:
> [Planificación](docs/planificacion.md).

## Qué hace

### Hecho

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
- **Platos fuera de carta**, que se ofrecen solo el día que los hay (0.11.0)
- **La carta en la web del bar**, con los precios de la caja, lo agotado y si la cocina está cerrada (0.11.0; se activa en Gestión)
- **Cadena fiscal de ensayo**: registra y encadena, pero no envía nada ni imprime QR

### En desarrollo o aparcado

| Qué | Estado |
|---|---|
| **Coste medio, rendimiento y márgenes de la carta** | Hecho (0.6.0) |
| **Elaboraciones propias** (salsas, fondos y guisos con su coste) | Hecho, en la caja real desde la 0.7.0 (2026-12-30) |
| **Cuadre entre ventas y existencias** | Siguiente fase de la revisión de carta e inventario |
| **Facturación VERI\*FACTU** (QR, envío a la AEAT) | En desarrollo, [PR 54](https://github.com/SADOCKDOG/tizapos-android/pull/54) en borrador. **No está en la caja real.** Faltan un certificado nuevo, probar el envío y las dudas del asesor |
| **Cobro integrado con el datáfono** | Programado (0.10.0) y probado con un datáfono simulado y con el lector virtual de SumUp. Faltan un terminal compatible de Comercia y su clave: el actual no admite integraciones |
| **Sincronización en la nube** | Aparcada por decisión del titular (2026-11-25). Única excepción, aceptada el 2026-12-31: los datos de la carta, para la web del bar |
| **Dividir una cuenta, moverla de mesa o juntar mesas** | Sin hacer |
| **Lectura de códigos con la cámara** | Opcional, sin fecha |
| **Compras y proveedores** | Idea, después de las fases actuales |

## Qué NO hace, y por qué

| No hace | Motivo |
|---|---|
| No factura con terceros | El ticket y la cadena Veri*Factu los genera el propio TPV. El cobro con tarjeta sí pasa por la entidad de pago ([ADR 0003](docs/adr/0003-cobro-con-tarjeta.md)) |
| No usa el SumUp Air en producción | Decisión del dueño: no quiere depender de SumUp. SumUp solo se usa como banco de pruebas |
| No depende de internet para el servicio | Requisito: un corte de fibra no para el bar. Comanderas, impresoras y datáfono trabajan en la red local. La carta en la web sí usa internet, pero si falla no afecta a la caja |
| No es un microservicios | Un local, un Core y unas pocas comanderas. Serían 7 unidades de despliegue para 3-5 usuarios |

El prototipo heredado **simulaba** el hardware con `delay()` y `random()`, y la
nube no existía. Todo eso está documentado y reescrito en el diseño técnico.

---

> **El nombre.** Hasta la 0.7.0 se llamaba «La Terraza TPV», y el paquete sigue siendo `es.laterraza.tpv`:
> [por qué no cambia](docs/manual-tecnico.md#nombres-internos-que-no-cambian).

## Documentación

| Documento | Para quién |
|---|---|
| [Diseño técnico completo](docs/diseno/README.md) | Referencia del proyecto |
| [Arquitectura](docs/arquitectura.md) | Cómo está construido el sistema |
| [Módulos](docs/modulos.md) | Qué hace cada parte y qué no hace |
| [Bar La Terraza](docs/instalaciones/bar-la-terraza.md) | El primer cliente: local, equipos y plazos |
| [Hardware](docs/hardware.md) | Los dispositivos, la red del bar y su integración |
| [UI/UX y layout](docs/ui-ux.md) | Pantallas, criterios y accesibilidad |
| [Modelo de datos](docs/modelo-datos.md) | Esquema, dinero e IVA |
| [Funciones](docs/funciones.md) | Comportamiento por pantalla |
| [API](docs/api.md) | API local Core ↔ comanderas y contrato del backend |
| [Documentación legal](docs/legal.md) | Veri*Factu, RRSIF y obligaciones |
| [Planificación](docs/planificacion.md) | Fases, entregables y riesgos |
| [Desarrollo](docs/desarrollo.md) | Montar el entorno y trabajar en el código |
| [La web de un bar](web/LEEME.md) | Generar la portada y la carta, y qué instala el servidor |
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

web/                 La web de un bar: la página de la carta, el receptor en PHP y sus pruebas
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
git clone https://github.com/SADOCKDOG/tizapos-android.git
cd tizapos-android
./gradlew :app:testDebugUnitTest
```

Instrucciones completas en [docs/desarrollo.md](docs/desarrollo.md).

## Fuentes oficiales

La normativa de este proyecto se cita siempre desde la fuente oficial. Ver
[docs/legal.md](docs/legal.md) para los enlaces y las fechas verificadas.