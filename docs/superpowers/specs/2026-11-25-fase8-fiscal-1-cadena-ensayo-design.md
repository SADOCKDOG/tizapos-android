# Fase 8, entrega 1: dudas aclaradas y cadena de huellas de ensayo

Fecha: 2026-11-25. Estado: revisado por un constructor; pendiente de aprobar por el titular.

## 1. Intención

El negocio es un autónomo y el Reglamento de sistemas informáticos de facturación (RRSIF, «Veri*Factu») le
obliga desde el **1 de julio de 2027** (Real Decreto-ley 15/2025, que modifica la disposición final cuarta del
RD 1007/2023). La fase 8 estaba bloqueada a la espera del asesor fiscal. El titular quiere adelantar, sin el
asesor, **las dos cosas que no dependen de él**:

1. **Dudas aclaradas** en fuentes oficiales (AEAT y BOE) y una consulta al asesor solo con lo que siga abierto.
2. **La cadena de huellas** calculada por el TPV desde ya, «de ensayo»: al cobrar, cada ticket genera su
   registro de alta con la huella oficial encadenada a la anterior y se guarda. **No se imprime QR, no se envía
   nada a la AEAT y no se firma nada.** Cuando el titular elija la modalidad con el asesor, se añade el envío
   (VERI*FACTU) o la firma (NO VERI*FACTU) sobre la misma cadena.

## 2. Lo verificado en fuentes oficiales (2026-11-25)

- **Fechas:** 1 de enero de 2027 para sociedades y 1 de julio de 2027 para el resto (autónomos), por el RDL
  15/2025 ([BOE-A-2025-24446](https://www.boe.es/buscar/doc.php?id=BOE-A-2025-24446);
  [nota de la AEAT](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/nota-informativa-ampliacion-plazo-adaptacion-facturacion.html)).
- **Los tickets (facturas simplificadas) están sometidos al RRSIF** y llevan QR
  ([FAQ procedimientos de facturación](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/preguntas-frecuentes/procedimientos-facturacion.html)).
- **Dos modalidades, de elección voluntaria:** VERI*FACTU (cada registro se remite a la AEAT) y NO VERI*FACTU
  (cada registro se firma y se conserva). Quien opte por VERI*FACTU antes de la fecha obligatoria la mantiene al
  menos hasta el final del año natural del primer envío efectivo; durante el periodo de pruebas voluntario, sin
  obligación, los envíos de prueba no obligan a mantenerla
  ([FAQ «Sistemas VERI*FACTU»](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/preguntas-frecuentes/sistemas-verifactu.html)).
- **Software propio:** también se certifica, con una declaración responsable del productor que debe constar en el
  propio sistema; si lo desarrolla el propio negocio, el productor es el negocio
  ([FAQ declaración responsable](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/preguntas-frecuentes/certificacion-sistemas-informaticos-declaracion-responsable.html)).
- **Precuentas:** se permiten documentos proforma o sin validez fiscal si después se sustituyen por la factura
  o factura simplificada oficial y esta se entrega al cliente.
- **Huella** ([especificación de la AEAT, versión 0.1.2](https://www.agenciatributaria.es/static_files/AEAT_Desarrolladores/EEDD/IVA/VERI-FACTU/Veri-Factu_especificaciones_huella_hash_registros.pdf);
  [FAQ huella](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/preguntas-frecuentes/huella-hash.html)):
  - SHA-256 sobre la cadena UTF-8 `nombre=valor&nombre=valor&…`, resultado en hexadecimal en mayúsculas
    (64 caracteres).
  - Registro de **alta**, campos en este orden: `IDEmisorFactura`, `NumSerieFactura`,
    `FechaExpedicionFactura`, `TipoFactura`, `CuotaTotal`, `ImporteTotal`, `Huella` (la del registro
    anterior), `FechaHoraHusoGenRegistro`.
  - Los valores son los del XML sin espacios en los extremos; en los numéricos da igual uno o dos decimales;
    un campo sin valor se escribe solo como `nombre=`. En el primer registro del sistema, `Huella=` va vacío.
  - Ejemplos oficiales (sirven de prueba; el primero lo ha recalculado el asistente y coincide):
    1. `IDEmisorFactura=89890001K&NumSerieFactura=12345678/G33&FechaExpedicionFactura=01-01-2024&TipoFactura=F1&CuotaTotal=12.35&ImporteTotal=123.45&Huella=&FechaHoraHusoGenRegistro=2024-01-01T19:20:30+01:00`
       → `3C464DAF61ACB827C65FDA19F352A4E3BDC2C640E9E9FC4CC058073F38F12F60`.
    2. El mismo con `NumSerieFactura=12345679/G34`, `Huella=` la del ejemplo 1 y
       `FechaHoraHusoGenRegistro=2024-01-01T19:20:35+01:00` →
       `F7B94CFD8924EDFF273501B01EE5153E4CE8F259766F88CF6ACB8935802A2B97`.
  - Los sistemas NO VERI*FACTU deben ofrecer la comprobación de la cadena y verificar el registro anterior
    antes de generar uno nuevo.

## 3. Objetivos, no objetivos y lo que sería un fracaso

**Objetivos**
- `docs/legal.md` al día con lo verificado (con fuentes) y las preguntas que quedan resueltas.
- Un documento de consulta al asesor solo con lo que sigue abierto.
- Al emitir cada ticket, un registro de alta con la huella oficial encadenada, en la misma operación que la
  venta, guardado de forma inmutable.
- En Gestión, ver el estado de la cadena y **comprobarla**: recalcula cada huella y su enlace con la anterior.
- Funciona igual en la tablet real y en la de pruebas; en la real, **a la vista no cambia nada** salvo la
  pantalla nueva de Gestión.

**No objetivos**
- QR en el ticket, la leyenda «VERI*FACTU», envío a la AEAT, certificado electrónico, firma XAdES, registros de
  evento, declaración responsable dentro de la app: todo depende de la modalidad, que se decide con el asesor.
- Registros de anulación: el TPV no anula tickets ya emitidos.
- Generar registros de las ventas anteriores a esta entrega.

**Sería un fracaso**
- Que un cobro falle o se retrase por culpa de la cadena.
- Que el ticket impreso cambie o lleve algo que parezca un QR o una leyenda fiscal.
- Que se pueda editar o borrar un registro, o que la cadena se bifurque (dos registros con la misma anterior).
- Que la huella no cuadre con los ejemplos oficiales de la AEAT.

## 4. Enfoques considerados

| Enfoque | Por qué sí o no |
|---|---|
| **A. Cadena de ensayo (elegido por el titular)** | Sirve para las dos modalidades, no compromete nada ante la AEAT y valida el cálculo con datos reales |
| B. VERI*FACTU completo (envío al entorno de pruebas y QR) | Necesita certificado, ata a la modalidad si se envía a producción por error y adelanta una decisión del asesor |
| C. Solo papel | No cubre la cadena, que el titular quiere |

## 5. Lo decidido

### 5.1 El registro de cada ticket

Al crear **cualquier venta con número de ticket**, **dentro de la misma transacción** que la crea, se crea su
registro de alta. Para no depender de cada camino de cobro (efectivo, tarjeta manual, tarjeta integrada, «Sí
se cobró», «A cuenta», que hoy va por otro camino), el registro se engancha en **el único punto que escribe la
venta** en la base. También los tickets de 0 € (todo invitaciones): son tickets emitidos. Valores:

| Campo | Valor |
|---|---|
| `IDEmisorFactura` | NIF del emisor guardado en la venta (Datos del bar en ese momento); vacío si no hay, y el registro se crea igual |
| `NumSerieFactura` | La serie y el número **tal como salen en el ticket** (p. ej. `T-000010`) |
| `FechaExpedicionFactura` | Fecha del ticket en `dd-MM-yyyy`, hora de Madrid |
| `TipoFactura` | `F2` (factura simplificada) |
| `CuotaTotal` | La cuota total del ticket tal como se imprime (el desglose de IVA por tipo), con punto decimal y dos decimales |
| `ImporteTotal` | Total del ticket, con punto decimal y dos decimales |
| `Huella` | La huella del registro anterior de la cadena; vacía en el primero |
| `FechaHoraHusoGenRegistro` | Momento de generar el registro, ISO 8601 con segundos y huso (`2026-11-25T03:02:10+01:00`) |

Se guarda en la tabla `fiscal_records` (existe desde la fase 0 y no se usa):
- `invoice_id` = el id de la venta (ya es único): así se enlaza venta y registro **sin tocar la venta**, que
  se escribe una sola vez; `sales.fiscal_record_id` sigue vacío.
- `huella` y `prev_huella`: la propia y la del anterior.
- `payload_json`: los ocho valores exactos usados para la huella, en JSON; con ellos se recalcula al comprobar.
- `qr_payload` y `signature`: texto vacío; `sent_at`: vacío.
- `aeat_status`: un valor nuevo de ensayo (`rehearsal`), distinto de los que ya hay.

Con esto **no hay cambio de esquema** (sigue en 17).

El registro no se edita ni se borra nunca. La cadena es una sola: solo el Core crea ventas (las comanderas
no emiten tickets) y las escrituras de la base son una tras otra, así que no hay dos registros con la misma
anterior.

### 5.2 La cadena de ensayo

- Es una cadena **de ensayo**: su estado lo dice (p. ej. «ensayo», distinto de pendiente, aceptado o
  rechazado) y nada la envía. **Decisión del asistente, a confirmar con el asesor:** cuando se active la
  modalidad real, se empieza una cadena nueva con `Huella=` vacía en el primer registro, en vez de seguir
  la de ensayo.
- Antes de crear un registro se comprueba que el anterior está bien (su huella recalculada cuadra). Si no
  cuadra, **el registro se crea igual** encadenado a la huella guardada del anterior y el fallo queda
  apuntado para que lo vea la comprobación; el cobro sigue.
- **Nunca bloquea un cobro:** si generar el registro falla por cualquier motivo, la venta se cierra igual,
  sin registro, y la comprobación lo cuenta como «venta sin registro». Esto incluye un fallo al escribir el
  registro: no puede deshacer la venta (el constructor elige cómo, p. ej. calculando antes de escribir y
  aislando la escritura del registro), y hay prueba de ello.

### 5.3 En Gestión

Una pantalla «Cadena fiscal (ensayo)» (solo el encargado; ubicación exacta, al constructor) con:

- Número de registros, primer y último ticket encadenados y fecha del último.
- Botón **«Comprobar la cadena»**: recalcula cada huella desde los valores guardados y su enlace con la
  anterior, y dice «La cadena está bien: N registros» o el primer ticket donde se rompe y por qué (huella que
  no cuadra, enlace roto, NIF vacío, ventas posteriores sin registro).
- Un texto fijo que explique que es un ensayo: no se envía a la AEAT ni sale en el ticket.

Comprobar no cambia nada y deja su apunte en el Registro.

### 5.4 Documentación

- `docs/legal.md`: fechas con el RDL 15/2025; las preguntas 3 (tickets: sí entran) y 5 (precuenta: se permite
  como proforma) resueltas con su fuente; las modalidades y la declaración responsable; y las dos frases
  desfasadas (la fase fiscal es la 8, y la app no guarda datos de tarjeta).
- `docs/fiscal/consulta-asesor.md` (nuevo): solo lo abierto — modalidad (VERI*FACTU o NO VERI*FACTU) y
  cuándo darse de alta; si la cadena real empieza de cero o sigue la de ensayo; quién firma la declaración
  responsable y con qué contenido; las invitaciones a 0 € y las anulaciones antes de cobrar; dividir la cuenta;
  qué guardar de las facturas de proveedores; certificado electrónico si se elige VERI*FACTU.
- La planificación: fase 8 con su primera entrega.
- El comentario de `FiscalRecordEntity` que se contradice sobre qué huella guarda cada campo.

## 6. Pruebas

- La huella da exactamente los resultados de los ejemplos 1 y 2 de la AEAT.
- Formatos: fecha `dd-MM-yyyy` y huso de Madrid en invierno (`+01:00`) y en verano (`+02:00`); importes con dos
  decimales y punto; NIF y número de ticket recortados.
- Cobrar con cada forma de pago crea un registro encadenado al anterior; el primero lleva `Huella=` vacía.
- Un fallo al generar el registro no impide cerrar la venta y la comprobación lo detecta.
- La comprobación detecta una huella manipulada, un enlace roto y una venta sin registro.
- El ticket impreso no cambia.
- **En el bar:** en la tablet de pruebas, unos cobros (con aviso, porque imprimen) y comprobar la cadena;
  después, la release encima en la tablet real (con confirmación) y comprobar la cadena allí tras el primer
  servicio.

## 7. Lo que queda al constructor

- Dónde va la pantalla de la cadena en Gestión y su aspecto.
- Si basta la tabla actual o hace falta migración (sin borrar nada).
- Cómo se apunta el fallo de un registro anterior que no cuadra.

## 8. Decisiones del asistente

- Cadena de ensayo con estado propio; la real empezará de cero (a confirmar con el asesor).
- `TipoFactura` siempre `F2` (hoy solo se emiten tickets).
- `NumSerieFactura` igual al número impreso en el ticket.
- La cadena nunca bloquea un cobro.
- La consulta al asesor va en `docs/fiscal/consulta-asesor.md`, sin datos del titular.
- Venta y registro se enlazan por `invoice_id` = id de la venta, sin tocar la venta ni el esquema.
- También llevan registro los tickets de 0 € y los de NIF vacío (la comprobación avisa del NIF).
- `CuotaTotal` = la cuota del ticket impreso.
- Estado de ensayo `rehearsal`; QR y firma como texto vacío.
