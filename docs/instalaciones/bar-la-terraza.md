# Bar La Terraza

El primer cliente de TizaPOS, en Arroyomolinos de León (Huelva). Aquí va lo que es propio de este local; lo que vale para
cualquier bar está en el resto de la documentación. Los datos del titular, los números de serie y la red están en `PRIVATE/`,
que no se versiona.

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
| Web | bar-laterraza.es: páginas fijas, y la carta en `/carta/`, que es la dirección del QR de las mesas. La actualizará la caja cuando se active |
| Datáfono | De CaixaBank (Comercia). El modelo actual (APOS A8 Pro) no admite integraciones: hace falta otro, compatible con InStore Payment API, y su clave. Mientras, se cobra con «Tarjeta (manual)» |

Antes del 1 de julio de 2027 se está en *periodo de pruebas*, y no hay ninguna
obligación activa. Ver [Documentación legal](../legal.md).

Las decisiones que tomó el dueño (por ejemplo, no depender de SumUp) y el estado de su tablet están en la
[planificación](../planificacion.md).
