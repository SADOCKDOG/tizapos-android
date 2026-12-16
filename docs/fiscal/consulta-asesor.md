# Consulta al asesor fiscal

Solo lo que sigue abierto tras revisar las fuentes oficiales (ver [Legal](../legal.md)).
Lo ya resuelto no se pregunta: las fechas, que los tickets entran en el RRSIF, que la
precuenta se permite como documento sin validez fiscal y cómo se calcula la huella.

**Situación.** El negocio es un autónomo, así que el RRSIF le obliga desde el
**1 de julio de 2027**. El TPV es software propio, hecho por el propio negocio, y solo
emite tickets (facturas simplificadas). Desde la entrega 1 de la fase 8 calcula una
**cadena de huellas de ensayo**: cada ticket genera su registro de alta con la huella
oficial, encadenada al anterior. No se envía a la AEAT, no se firma y no sale en el
ticket. Ver [especificación](../superpowers/specs/2026-11-25-fase8-fiscal-1-cadena-ensayo-design.md).

No se incluyen aquí datos del titular (NIF, nombre, dirección).

**Estado de desarrollo (2026-12-15).** La rama de trabajo contiene una implementación parcial de la
integración directa VERI*FACTU (T1–T6), todavía no desplegada ni conectada a AEAT. Las preguntas que afectan
a la cadena real, la modalidad, certificado, declaración y operaciones con IVA 0 %, invitaciones o casos
especiales siguen sin convertirse en autorización de producción. Véase el [estado de fase 8](../planificacion.md#estado-de-la-fase-8).

## Preguntas

1. **Modalidad.** ¿VERI*FACTU (cada registro se remite a la AEAT) o NO VERI*FACTU (cada
   registro se firma y se conserva)? ¿Y cuándo conviene darse de alta? Quien opta por
   VERI*FACTU antes de la fecha obligatoria la mantiene al menos hasta el final del año
   natural del primer envío efectivo; durante el periodo de pruebas voluntario, sin
   obligación, los envíos de prueba no obligan a mantenerla
   ([FAQ «Sistemas VERI*FACTU»](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/preguntas-frecuentes/sistemas-verifactu.html)).
2. **La cadena de ensayo.** Cuando se active la modalidad real, el TPV empieza una cadena
   nueva con `Huella=` vacía en el primer registro, en vez de seguir la de ensayo. ¿Es
   correcto, o debe continuar la de ensayo?
3. **Declaración responsable.** Al ser software propio, el productor es el negocio. ¿Quién la
   firma, con qué contenido y dónde debe constar en el sistema?
4. **Invitaciones y anulaciones.** ¿Cómo se tratan las invitaciones, que salen a 0 €?
   Hoy llevan registro igual que cualquier ticket. Y las anulaciones de líneas antes de
   cobrar: ¿generan algún registro, o basta con que no llegue a emitirse el ticket?
5. **Dividir la cuenta.** Al dividir una cuenta por platos, ¿basta con un ticket
   (factura simplificada) por comensal?
6. **Facturas de proveedores.** ¿Qué hay que guardar de las facturas que recibe el
   negocio y en qué forma?
7. **Certificado electrónico.** Si se elige VERI*FACTU, ¿qué certificado hace falta, a nombre
   de quién y quién lo gestiona?
8. **Hueco de números tras restaurar una copia.** Si la tablet se pierde y se restaura una copia, los
   tickets, Z y justificantes hechos después de la copia no están en la base nueva. Se retoma la numeración
   desde los últimos números impresos, y la cadena de huellas sigue sin esos registros. ¿Cómo hay que tratar
   ese hueco? ¿Debe constar en algún sitio además del Registro de la app, donde queda como «Tickets perdidos
   con la tablet anterior»?

## Cómo se usará la respuesta

Cada respuesta se anota en [Legal](../legal.md) con su fuente y, si cambia el
comportamiento del TPV, se refleja en la fase 8 de la [planificación](../planificacion.md#estado-de-la-fase-8).
