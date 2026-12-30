# Consulta al asesor fiscal

Solo lo que sigue abierto tras revisar las fuentes oficiales (ver [Legal](../legal.md)).
Lo ya resuelto no se pregunta: las fechas, que los tickets entran en el RRSIF, que la
precuenta se permite como documento sin validez fiscal y cómo se calcula la huella.

**Situación.** El negocio es un autónomo, así que el RRSIF le obliga desde el
**1 de julio de 2027**. El TPV, TizaPOS, lo desarrolla un tercero (pregunta 3) y solo
emite tickets (facturas simplificadas). Desde la entrega 1 de la fase 8 calcula una
**cadena de huellas de ensayo**: cada ticket genera su registro de alta con la huella
oficial, encadenada al anterior. No se envía a la AEAT, no se firma y no sale en el
ticket. Ver [especificación](../superpowers/specs/2026-11-25-fase8-fiscal-1-cadena-ensayo-design.md).

No se incluyen aquí datos del titular (NIF, nombre, dirección).

## Preguntas

**La más urgente es la 11:** hay que saberlo antes del primer cobro de verdad.

1. **Modalidad.** ¿VERI*FACTU (cada registro se remite a la AEAT) o NO VERI*FACTU (cada
   registro se firma y se conserva)? ¿Y cuándo conviene darse de alta? Quien opta por
   VERI*FACTU antes de la fecha obligatoria la mantiene al menos hasta el final del año
   natural del primer envío efectivo; durante el periodo de pruebas voluntario, sin
   obligación, los envíos de prueba no obligan a mantenerla
   ([FAQ «Sistemas VERI*FACTU»](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/preguntas-frecuentes/sistemas-verifactu.html)).
2. **La cadena de ensayo.** Cuando se active la modalidad real, el TPV empieza una cadena
   nueva con `Huella=` vacía en el primer registro, en vez de seguir la de ensayo. ¿Es
   correcto, o debe continuar la de ensayo?
3. **Declaración responsable.** El programa, TizaPOS, no es del bar: lo desarrolla un tercero que
   lo quiere ofrecer a otros bares. ¿Es ese desarrollador el productor que la firma? ¿Con qué contenido,
   dónde debe constar y qué le corresponde al bar?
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
   desde los últimos números emitidos, y la cadena de huellas sigue sin esos registros. ¿Cómo hay que tratar
   ese hueco? ¿Debe constar en algún sitio además del Registro de la app, donde queda como «Tickets perdidos
   con la tablet anterior»?
9. **Factura completa de tickets ya emitidos.** Dos casos: un cliente que paga y se va, y vuelve otro día a pedir
   factura; y un cliente de fiado que recibe un ticket (factura simplificada) cada vez y, al pagar, pide una factura de
   todos. La idea es emitir una factura nueva de la serie F que sustituya al ticket o tickets (tipo F3, «en sustitución
   de facturas simplificadas»), con los datos del cliente, sin tocar la caja ni el cobro y sin anular los tickets.
   - ¿Es el procedimiento correcto? ¿Hay un plazo para pedirla?
   - ¿Qué datos y referencias debe llevar (número y fecha de cada ticket sustituido)?
   - ¿Con qué fecha se emite si los tickets son de otro día o de otro trimestre?
   - ¿Cómo se evita que el IVA de esas ventas cuente dos veces en el libro registro y en las declaraciones?
   - ¿Se pueden guardar los datos fiscales del cliente (nombre o razón social, domicilio y NIF) para la siguiente
     vez, y con qué condiciones de protección de datos?
10. **Modo de demostración.** Desde la 0.9.0 una caja nueva se puede abrir con un bar de ejemplo, de datos inventados, para
    practicar. Va marcado desde que se crea: lo dice la pantalla de la tablet y cada papel («DEMOSTRACIÓN: SIN VALIDEZ»), y se
    puede borrar entero. Un bar de verdad no se puede convertir en ejemplo ni borrar. ¿Es compatible con el RRSIF que el
    mismo programa lo tenga? ¿Hay que decirlo en la declaración responsable?
11. **Tickets de prueba antes de empezar.** Mientras se preparaba la app, en la tablet del bar se han hecho unas pocas ventas de
    prueba, de pocos euros, entre el 15 de octubre y el 29 de diciembre de 2026: hasta el ticket T-000003 y un cierre de
    caja, el Z-0001. No hubo cliente ni consumo, pero son facturas simplificadas con los datos reales del titular, y cada una
    desde el 25 de noviembre tiene su registro en la cadena de ensayo. El bar aún no cobra con la app. No se pueden borrar
    sueltos; sí se puede dejar la tablet como nueva y volver a cargar la carta.
    - ¿Se puede empezar con la tablet limpia, y que el primer ticket de verdad sea el número 1? Si se puede, ¿qué hay que
      guardar de lo anterior (copia de seguridad, relación de los tickets, una nota que lo explique) y cuánto tiempo?
    - Si no, ¿cómo se tratan: se dejan y se sigue en el T-000004, se rectifican, o se empieza una serie nueva?
    - ¿Hay que declararlos o incluirlos en algún libro, o basta con dejar constancia de que fueron pruebas?

## Cómo se usará la respuesta

Cada respuesta se anota en [Legal](../legal.md) con su fuente y, si cambia el
comportamiento del TPV, se refleja en la fase 8 de la [planificación](../planificacion.md#estado-de-la-fase-8).
