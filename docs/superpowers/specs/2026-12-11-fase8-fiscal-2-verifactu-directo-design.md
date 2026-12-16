# Fase 8, entrega 2: envío directo VERI*FACTU a la AEAT — diseño

Fecha: 2026-12-11. Estado: **aprobada por el titular el 2026-12-11**. El titular ha elegido la integración directa con la AEAT en Kotlin; esta SPEC no autoriza envíos reales ni instalaciones.

## 1. Intención

Completar la entrega 2 de la fase fiscal con el envío directo, desde el TPV Core Android, de los registros de facturación a los servicios oficiales VERI*FACTU de la AEAT. La aplicación conserva el SIF y la cadena fiscal; no delega la emisión en KubiFACTU ni en otra API privada.

La entrega 1 ya está instalada: cada ticket genera un registro de ensayo con la huella oficial, pero no se firma, no se envía y no imprime QR. Esta entrega prepara la modalidad VERI*FACTU sobre ese trabajo, sin reutilizar ni enviar automáticamente registros `rehearsal`.

El envío debe ser durable y recuperable, pero la llamada de red nunca formará parte de la transacción de cobro. La salida a producción queda desactivada hasta resolver con el asesor las decisiones fiscales pendientes, la declaración responsable y el certificado.

## 2. Estado actual del proyecto

- La fase 8, entrega 1 está fusionada e instalada en la tablet real desde el 2026-11-25. La cadena de ensayo y su comprobador funcionan; el esquema de Room es la versión 17.
- `RoomSaleRepository.registrar` guarda la venta, sus líneas, el pago y una fila `outbox` del tipo `sale` en una transacción; luego crea el registro fiscal de ensayo en la misma transacción.
- `FiscalRecordEntity` ya conserva `payload_json` con los ocho valores usados para la huella, la huella propia, la anterior, el estado, el QR, la firma y `sent_at`. `AeatStatus` incluye `pending`, `accepted`, `rejected`, `voided` y `rehearsal`.
- El TPV solo emite hoy tickets `F2`: no hay flujo para factura completa `F1`, identificación de destinatario en una `F2` cualificada ni series separadas de facturas completas. Si el total supera 3.000 €, se muestra «conviene hacer factura completa» y todavía se permite cobrar e imprimir el ticket; esa salida no se puede conservar al activar producción cuando la operación no admita factura simplificada.
- No existe flujo de devolución/rectificación posventa (`SaleStatus.REFUNDED` está reservado pero no se produce). Las ventas emitidas son inmutables; anular líneas/cuentas antes del cobro no equivale a anular una factura ya emitida.
- No existe todavía un adaptador Kotlin de envío SOAP a la AEAT ni un procesador de salida fiscal. `OutboxDao.dueForSync` existe, pero no se encontró un worker que envíe registros fiscales; la fila `sale` actual no acredita por sí sola que un registro fiscal se esté enviando.
- La decisión empresarial entre VERI*FACTU y NO VERI*FACTU, la forma de iniciar la cadena real, el certificado y otras preguntas siguen anotadas en `docs/fiscal/consulta-asesor.md`.

## 3. Enfoques considerados

| Enfoque | Resultado | Decisión |
|---|---|---|
| **A. Cliente SOAP Kotlin, conexión directa AEAT** | Mantiene el SIF en la app, usa los WSDL/XSD oficiales y conserva la cola cifrada local del Core. Es más trabajo de integración y obliga a gestionar con cuidado el certificado, los reintentos y las respuestas ambiguas. | **Elegido por el titular** el 2026-12-11; respeta la ADR 0001. |
| B. API intermediaria KubiFACTU | Su documentación declara `devapi.kubifactu.com` como servidor de pruebas y `api.kubifactu.com` como producción. Reduce trabajo SOAP, pero añade un proveedor, tratamiento externo de datos y una clave de empresa que no se debe incrustar en el APK. Cambiaría la ADR 0001 y exigiría resolver la custodia segura de la clave. | No elegido. No se llamará a la cuenta ni a la API durante esta entrega directa. |
| C. Biblioteca o API de `mdiago/VeriFactu` | El repositorio es C#/.NET, no una dependencia Kotlin lista para esta app. Declara AGPL-3.0 con licencia comercial separada; su propia API REST tiene condiciones distintas. Puede servir como referencia, pero integrarlo supondría otro runtime o un puente y una decisión de licencia. | No elegido como dependencia. Se permite consultar sus fuentes públicas como referencia técnica, sin copiar código. |
| D. Toolkit `@doscientos/verifactu` para Node.js | Incluye generación/validación XSD, hash, QR y cliente SOAP AEAT, pero es server-first, exige Node.js ≥22.18 y dependencias de Node; no se integra directamente en la app Android Kotlin. En el `main` revisado, construye `Destinatarios` para `F1`, pero no modela `FacturaSimplificadaArt7273` ni el destinatario opcional de una `F2` cualificada. Su DAL 1.0 permite uso comercial bajo condiciones de atribución y restringe modificación/derivados y redistribución; requeriría revisar la licencia antes de plantear empaquetarlo. | No elegido como dependencia de producción. Puede servir para comparar esquemas/comportamiento sin copiar código; la ruta elegida sigue siendo la implementación Kotlin directa y ADR 0001. |

## 4. Fuentes técnicas, versiones y límites

La implementación se basará en los documentos oficiales guardados en `docs/fiscal` y en la publicación oficial vigente de la AEAT, no en una API privada ni en una serialización deducida:

- Fuentes oficiales: [WSDL AEAT](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/informacion-tecnica/wsdl-servicios-web.html), [esquemas](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/informacion-tecnica/esquemas.html), [especificación de remisión y validaciones](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/informacion-tecnica/especificaciones-servicios-remision-voluntaria-registros-validaciones.html) y [Portal de Pruebas externas](https://preportal.aeat.es). El [índice versionado de contratos usados](../../fiscal/aeat/2026-12-11/README.md) identifica la versión y los hashes de WSDL/XSD incluidos en el repositorio. Los PDF y ficheros auxiliares originales descargados (huella, QR, servicios web, validaciones, FAQ, firma, XSD completos, XLSX y ejemplos) permanecen como documentación local bajo `docs/fiscal/`; **no se versionan ni son necesarios para compilar**.
- El WSDL consultado el 2026-12-11 define SOAP 1.1 *document/literal* y las operaciones `RegFactuSistemaFacturacion` y `ConsultaFactuSistemaFacturacion`. Define servicios de prueba `prewww1.aeat.es`/`prewww10.aeat.es` y producción `www1.agenciatributaria.gob.es`/`www10.agenciatributaria.gob.es`. `ConsultaFactuSistemaFacturacion` solo está disponible en VERI*FACTU. En el directorio descargado hay XSD, pero no el WSDL; por ello, el Plan deberá fijar la copia/versionado exactos del WSDL que se use.
- `SuministroLR.xsd` admite hasta 1.000 `RegistroFactura` por petición. La respuesta incluye resultado global y por registro, `TiempoEsperaEnvio`, `IdPeticion` y CSV. El tiempo de espera inicial documentado es 60 segundos y puede actualizarse en cada respuesta; se respeta el intervalo o se envía al alcanzar el máximo por petición, según la regla del servicio. El CSV debe persistirse al recibirlo: no se recupera mediante consultas posteriores.
- Estados AEAT por línea: `Correcto`, `AceptadoConErrores` o `Incorrecto`; el envío global puede ser `Correcto`, `ParcialmenteCorrecto` o `Incorrecto`. `AceptadoConErrores` significa que el registro puede estar ya registrado y requiere atención; no es un rechazo ordinario ni permite recrear la factura. Los SOAP Fault `Client`, `Server` y la falta de respuesta tienen tratamiento distinto.
- El catálogo local contiene el código AEAT `1150`, relativo al límite de determinados registros `F2`. La guía de validaciones 1.2.2 (08-04-2026), §15.8, documenta una tolerancia técnica de 10,00 € en la suma del desglose y excepciones expresas; esa tolerancia AEAT no amplía la elegibilidad legal del TPV, cuyo límite de hostelería sigue siendo 3.000,00 € IVA incluido.
- Versiones de los documentos locales: servicios web 1.0.3 (28-07-2025), FAQ de desarrolladores 1.3 (04-12-2025), validaciones 1.2.2 (08-04-2026), huella 0.1.2, declaración de ejemplo 0.5.1, firma 0.1.5 y hoja de diseño de registros 1.0 (28-10-2024). El PDF “Información técnica” es un índice/captura fechado 11-12-2026, no un contrato técnico de los servicios. El PDF del QR indica 0.5.0 en portada y conserva un pie 0.4.2 en su última página.
- Hay diferencias entre la hoja de diseño 2024 y los XSD en campos obligatorios y enumeraciones. Se usará el XSD AEAT vigente para estructura y orden XML, más la guía de validaciones/FAQ vigente para reglas semánticas; ante una discrepancia no se deducirá una regla del XLSX antiguo sin confirmación en una fuente AEAT más reciente.
- Los XML de ejemplo firmados sirven para estudiar estructura/firma, pero uno contiene un descuadre aritmético: las cuotas de desglose suman 31,4 mientras `CuotaTotal` indica 41,4. No se usará como vector de importes. La firma de `SigPolicyHash` también exige distinguir el hash de la política AGE del algoritmo de firma del registro.
- El PDF de declaración responsable es un ejemplo de software comercial VERI*FACTU, no una declaración cumplimentada para este SIF propio. No se copiará como declaración del TPV.
- El archivo `errores.properties` contiene 247 códigos y está en Windows-1252; incluye textos incompletos/erratas. El producto mapeará códigos/estados, conservará la respuesta original necesaria y no tratará esas cadenas como normativa.
- El plazo obligatorio documentado para este autónomo es el 2027-07-01 ([BOE, RDL 15/2025](https://www.boe.es/buscar/doc.php?id=BOE-A-2025-24446); [nota AEAT](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/nota-informativa-ampliacion-plazo-adaptacion-facturacion.html)). Esto no equivale a una autorización para activar producción.

## 5. Objetivos

- Mantener una identidad estable del SIF en el Core: obligado/fabricante, `IdSistemaInformatico`, versión y número de instalación. El número de instalación no se reutiliza al formatear/reinstalar; la identidad y la cadena sobreviven a copia/restauración.
- Al emitir una factura simplificada o completa, generar el `RegistroAlta` y el QR con la instantánea fiscal local completa. La estructura XML y el orden salen del XSD oficial; la huella se calcula con los ocho campos canónicos que ya usa la entrega 1. No reconstruir registros históricos desde la carta o los datos fiscales vigentes.
- El alcance distingue el tipo legal del documento del código AEAT `TipoFactura`: la factura simplificada ordinaria se informa como `F2`; la factura simplificada cualificada de los arts. 7.2/7.3 conserva su naturaleza y presentación simplificadas, pero se informa a la AEAT como `F1` con `FacturaSimplificadaArt7273=S` y `Destinatarios`; la factura completa del art. 6 se informa como `F1` sin ese indicador. La serie `T` identifica documentos legalmente simplificados (ordinarios y cualificados) y la serie `F` facturas completas del art. 6, manteniendo series diferentes cuando se emiten ambas clases en el año conforme al art. 7.1.a). Para hostelería/restauración del art. 4.2.e), la simplificada solo se permite hasta 3.000 € IVA incluido cuando la operación encaja en ese supuesto; sobre el límite o ante exclusiones se exige factura completa `F1`. El producto debe pedir los datos necesarios y seleccionar el tipo documental antes de finalizar/imprimir, no dejar solo un aviso.
- En VERI*FACTU, no se firma electrónicamente el registro de alta/anulación. Sí se autentica el envío con un certificado electrónico cualificado admitido por la AEAT. No implementar XAdES para el registro de factura en esta entrega.
- La modalidad es una configuración del SIF completo, no un selector que pueda cambiarse por ticket o sesión. Esta SPEC prepara el modo VERI*FACTU; no declara que el titular ya haya tomado la decisión fiscal definitiva.
- Según la FAQ de desarrolladores local (p. 30), un SIF exclusivamente VERI*FACTU no está obligado a implementar el Registro de Eventos; la exigencia corresponde al funcionamiento NO VERI*FACTU de sistemas duales. El evento voluntario, su envío y firma no forman parte de esta entrega. Si se decide un sistema dual, requiere otra SPEC.
- Encolar el envío durablemente junto con la venta y el registro. La llamada SOAP nunca se ejecuta dentro de la transacción de cobro. Tras emitir/imprimir la factura, el Core inicia la remisión inmediatamente; si no hay conectividad, la guarda y reintenta según las reglas de AEAT y la contingencia aprobada.
- Procesar en el Core, en orden por SIF/cadena, lotes de hasta 1.000 registros y respetar `TiempoEsperaEnvio` (inicialmente 60 s y actualizado por respuesta; el umbral de lote también gobierna cuándo se puede enviar).
- Persistir `IdPeticion`, CSV, resultado global, respuesta y estado de cada línea, errores por registro y la última espera indicada. El CSV no puede recuperarse mediante una consulta posterior.
- Separar estado del transporte del estado AEAT. Distinguir `Correcto`, `AceptadoConErrores` e `Incorrecto` por registro, además de `Correcto`, `ParcialmenteCorrecto` e `Incorrecto` globales. `AceptadoConErrores` significa que el registro puede estar ya en AEAT y nunca se trata como un rechazo simple.
- Clasificar `SOAP Fault Client`, `SOAP Fault Server` y falta de respuesta. Un fallo de cliente exige corregir la petición; en fallos de servidor/timeout se sigue el procedimiento oficial de reenvío, conservando el mismo XML, número, cadena e identificadores. En VERI*FACTU se consulta/reconcilia cuando el estado siga siendo ambiguo; se procesan las respuestas de duplicado sin crear otra factura.
- Mostrar en Gestión el estado, la espera, errores accionables y el resultado de la comprobación de cadena, sin exponer certificado, NIF/DNI en logs ni respuestas completas con datos personales.
- Probar primero con el WSDL/certificado/empresa de pruebas AEAT y datos sintéticos. Producción debe estar deshabilitada por construcción durante desarrollo y no poder activarse por cambiar una URL o por error de configuración.

## 6. Flujo propuesto

```text
Cobro/emisión F1 o F2 en el Core
      │
      ├─ una transacción Room: venta + líneas + instantánea AEAT + registro + trabajo pendiente
      │
      ├─ genera el QR local y emite/imprime la factura con él
                    │
      └─ inmediatamente después: procesador durable del Core
                    │ HTTPS/SOAP + certificado cualificado
                    ▼
        AEAT: RegFactuSistemaFacturacion
                    │ respuesta global y por línea
          ┌─────────┼─────────────────┐
          ▼         ▼                 ▼
       correcto  aceptado con      fallo o resultado
                 errores              incierto
          │         │                 │
          └─────────┴─persistir───────┘
                 CSV, IdPeticion,
                 estado y espera
                    │
          consulta/reenvío conforme a AEAT
```

El registro y el QR deben existir de forma simultánea a la factura y no puede quedar factura emitida sin registro/QR ni registro huérfano. La FAQ AEAT admite la arquitectura en la que primero se imprime/entrega la factura y, a continuación, se remite el registro inmediatamente; ese es el flujo propuesto para el TPV. El cobro no espera a la respuesta remota. Si no hay red, el trabajo queda durable y se reintenta periódicamente conforme al procedimiento de contingencia que confirme el asesor.

La respuesta se guarda antes de procesar el siguiente lote: `IdPeticion`, CSV, `TiempoEsperaEnvio`, estado global y cada línea/error. En caso de fallo de transporte no se genera otro número, otra huella ni un XML diferente. Se reenvía exactamente el mismo registro cuando lo indiquen las reglas oficiales; en VERI*FACTU se consulta y reconcilia si el resultado sigue ambiguo, y se trata expresamente el duplicado que devuelve la petición anterior.

## 7. Requisitos de datos y persistencia

- Los registros existentes `rehearsal` son históricos de ensayo: no se migran silenciosamente a producción, no se reenvían y no se marcan como aceptados.
- Los nuevos registros deben conservar dos vistas inmutables: (a) los ocho campos canónicos que forman la huella y (b) la instantánea completa para generar el XML. La segunda incluye tipo legal del documento, serie y número, código AEAT `TipoFactura` (`F1`/`F2`), identificación del emisor y destinatario, incluyendo `IDType` explícito cuando corresponda `IDOtro`, y `FacturaSimplificadaArt7273`; operación, desglose fiscal, importes, encadenamiento, `SistemaInformatico` y valores de huella aplicables. Una simplificada cualificada conserva tipo legal simplificado y serie `T`, pero su registro AEAT lleva `F1`, indicador y destinatario. No reconstruir estos datos desde Datos del bar actuales.
- Las facturas completas del art. 6 usan serie `F`; todos los documentos legalmente simplificados (ordinarios y cualificados) usan serie `T`. El tipo legal del documento y el código AEAT `TipoFactura` se conservan como campos distintos e inmutables: una simplificada cualificada usa `T` aunque su registro AEAT sea `F1`. Una reimpresión conserva ambos, el destinatario y su QR. No se reclasifica ni cambia una factura ya emitida.
- Las series `F` y `T` no crean cadenas hash independientes: la huella se encadena conforme a la cadena del SIF, con independencia del código AEAT `F1`/`F2`. El valor anterior vacío corresponde al primer registro de la cadena real, no al primero de cada serie; la decisión pendiente solo es si esa cadena real comienza nueva o continúa la de ensayo.
- La serie/número, fecha, huella y payload de un envío son inmutables. Una subsanación/anulación, si finalmente se incorpora, crea otro registro y enlaza la relación correspondiente; nunca modifica o borra el original.
- Se conserva la respuesta original suficiente por petición y línea: `IdPeticion`, CSV, marca temporal, estado global/por registro, códigos/descripciones de error y `TiempoEsperaEnvio`. El CSV se persiste al recibirlo porque no se puede recuperar mediante consulta posterior.
- Las esperas del servidor sobreviven a reinicio. El procesador mantiene el orden de cadena, agrupa como máximo 1.000 `RegistroFactura` y respeta el tiempo recibido; no asume que 60 s sea un valor constante.
- La identidad del SIF (OEF/NIF, `IdSistemaInformatico` y número de instalación) se fija y conserva con los datos de entorno. El número de instalación no se reutiliza al formatear/reinstalar. Pruebas y producción tienen identidad/configuración separadas; una restauración no puede reiniciar ni bifurcar una cadena.
- Los secretos del certificado, su contraseña y cualquier clave privada nunca se guardan en la outbox, el ticket, los logs ni el repositorio. La clave privada se usa solo en el Core y mediante el mecanismo de custodia aprobado.
- Cualquier migración de Room debe preservar las ventas, la cadena de ensayo, el número de ticket, los cierres Z y las copias existentes. No se permite reiniciar o borrar la base para activar la función.
- La outbox genérica existente contiene ventas, no un worker fiscal. El envío fiscal requiere una cola/procesador durable del Core que no borre un registro hasta persistir la respuesta y su estado por línea. Solo podrá reutilizar la tabla `outbox` si la implementación conserva explícitamente orden, estado AEAT, `TiempoEsperaEnvio`, respuestas y reconciliación de resultados ambiguos.

## 8. Alcance y exclusiones

**Incluye:**

- Remisión directa a la AEAT de los registros `RegistroAlta` de facturas completas (`F1`), simplificadas ordinarias (`F2`) y simplificadas cualificadas (`F1` con `FacturaSimplificadaArt7273=S` y destinatario) que emita el TPV; no se reutiliza ni remite el histórico `rehearsal`.
- Consulta y reconciliación de registros en VERI*FACTU, cuando proceda según el servicio oficial, más la gestión durable de respuestas, esperas, reenvíos y duplicados.
- QR de verificación de la factura generado desde los datos fiscales inmutables. Se construye con la URL oficial vigente y los parámetros `nif`, `numserie`, `fecha` e `importe`; los valores se codifican como URL en UTF-8. En papel se respeta la norma ISO/IEC 18004:2015, el rótulo «QR tributario:» encima, el tamaño de 30–40 mm, corrección de errores M y la zona de silencio definida por el estándar. En modalidad VERI*FACTU, debajo se imprime «Factura verificable en la sede electrónica de la AEAT» o «VERI*FACTU». No se inventa una URL ni se deriva el contenido del QR del XML de envío.
- Configuración separada de pruebas, uso del certificado en el Core y panel de estado/diagnóstico para el encargado, sin mostrar secretos ni datos personales innecesarios.

La factura simplificada ordinaria se registra como `F2` y puede no identificar al destinatario. En los supuestos de los arts. 7.2/7.3 del RD 1619/2012, la factura sigue siendo legalmente simplificada y se presenta como tal, pero el registro AEAT usa `TipoFactura=F1`, `FacturaSimplificadaArt7273=S` y `Destinatarios`; la guía AEAT prohíbe esa combinación de campos con `F2`. Las simplificadas ordinarias y cualificadas usan la serie `T`; las facturas completas del art. 6 usan `F`. Para hostelería/restauración, el art. 4.2.e) permite factura simplificada hasta 3.000 € IVA incluido solo para las operaciones que describe; sobre el límite o ante exclusiones el TPV exige factura completa `F1` con los datos obligatorios. No se permite continuar con una factura simplificada acompañada solo de una advertencia.

**No incluye en esta entrega:** NO VERI*FACTU ni sistemas duales, Registro de Eventos, KubiFACTU, dependencias de terceros para facturación, cambios al protocolo o integración del datáfono, compartir datos de tarjetas, enviar ventas históricas de ensayo, ni el flujo posventa de devoluciones, facturas rectificativas (`R1`–`R5`) y `RegistroAnulacion`. La elección de `F1`/`F2` y sus datos sí debe acompañar los recorridos de cobro existentes (efectivo, tarjeta manual, tarjeta integrada y «a cuenta»), sin alterar su protocolo de pago. La app no ofrece hoy devoluciones ni rectificativas; se mantienen fuera de alcance inmediato, pero su política debe quedar documentada. No se habilitará producción si el TPV permite modificar/eliminar una factura emitida o procesar devoluciones sin su correspondiente flujo fiscal definido. Una ampliación de esa funcionalidad requerirá SPEC propia antes de codificarse.

**No autoriza:** enviar registros reales desde la Samsung, activar producción, probar con tickets del bar, incorporar el NIF/DNI real a ejemplos o fixtures, o distribuir una versión con la opción de producción habilitada.

## 9. Seguridad y operación

- El dispositivo Core operativo es la tablet Samsung. Las comanderas nunca reciben certificado ni credenciales AEAT y no remiten registros. Medium Phone es el emulador para desarrollo/pruebas sintéticas; no se requiere un tercer dispositivo ni se instala en el emulador una credencial de producción.
- La base local del Core ya usa SQLCipher. El certificado se importará y utilizará en el Core mediante un mecanismo seguro que se concretará antes de la prueba de extremo a extremo; no se empaqueta en el APK, Gradle, `local.properties`, outbox, tickets, registros de aplicación ni documentación. La clave privada se usa para la autenticación que exija el servicio, no para firmar el registro VERI*FACTU.
- `EntornoAEAT.PRUEBAS` será el único entorno alcanzable en las compilaciones de desarrollo. Producción quedará deshabilitada por construcción y separada del endpoint de pruebas; cambiar una URL, una preferencia o una configuración local no bastará para activarla. Cualquier futura habilitación requerirá una SPEC/decisión expresa posterior y verificación visible.
- Las solicitudes y respuestas SOAP completas pueden incluir datos personales y no se registran en texto claro. Se conserva solo lo necesario para trazabilidad fiscal; los logs contienen estados/códigos técnicos minimizados y se redactan antes de compartir diagnósticos.
- Las pruebas de extremo a extremo usarán el portal y certificado de pruebas de la AEAT, datos sintéticos y numeración de test, con autorización explícita para la conexión. Nunca se usará la cuenta KubiFACTU con datos reales como sustituto del entorno oficial directo.
- No se inventa un plazo máximo de contingencia. El TPV imprime/entrega la factura con QR y remite inmediatamente después, de acuerdo con la FAQ; si el servicio no está disponible, conserva el trabajo y aplica el reintento periódico y el procedimiento que valide el asesor.

## 10. Criterios de aceptación

- El `RegistroAlta` serializado y sus elementos/orden pasan el XSD AEAT vigente; las reglas semánticas se prueban contra las validaciones oficiales actuales. La huella calculada coincide con los vectores oficiales ya verificados en la entrega 1.
- Las pruebas cubren factura simplificada ordinaria (`TipoFactura=F2`), simplificada cualificada (tipo legal simplificado, serie `T`, registro `TipoFactura=F1` con `FacturaSimplificadaArt7273=S` y destinatario) y factura completa (art. 6, serie `F`, `TipoFactura=F1`), además de uno y varios tipos de IVA, tipos cero explícitamente clasificados, exentas y no sujetas. El tipo impositivo y la clasificación AEAT son dimensiones distintas: nunca inferir exención o no sujeción a partir de `IVA=0`. En tanto no se concrete con el asesor el tratamiento de invitaciones, líneas gratuitas y documentos de total cero, el perfil de pruebas debe rechazarlos explícitamente antes de producir XML fiscal; las pruebas verifican este bloqueo. En la frontera se prueba que una simplificada de hostelería de 3.000,00 € puede emitirse si es elegible, y a 3.000,01 € se exige factura completa; nunca se usa la tolerancia técnica para permitir una simplificada fuera del límite legal. La prueba técnica de `1150` usa un fixture F2 superior a 3.010,00 € sin excepciones; las excepciones de esquema se cubren separadamente sin habilitarlas en el TPV. Se validan destinatario y campos requeridos conforme a reglas/XSD.
- El payload del QR coincide con los cuatro parámetros y la URL oficial; las pruebas cubren fecha `dd-MM-yyyy`, importe con dos decimales y separador punto, codificación UTF-8/URL, acentos y caracteres reservados. La impresión cumple ISO/IEC 18004:2015, tamaño 30–40 mm, corrección M, zona de silencio y leyenda oficial; una reimpresión conserva exactamente el mismo QR. No se fija una medida en milímetros para la zona de silencio salvo que la AEAT la exija expresamente en una revisión vigente.
- Venta, registro fiscal y trabajo pendiente quedan persistidos de forma coherente antes de cualquier red. La llamada SOAP nunca forma parte de la transacción de venta; reiniciar el proceso conserva la cola y las esperas.
- Las respuestas de prueba cubren estado global y por registro: `Correcto`, `ParcialmenteCorrecto`, `Incorrecto`, `AceptadoConErrores` y `Incorrecto` por línea, con persistencia de `IdPeticion`, CSV, `TiempoEsperaEnvio`, marcas temporales y errores. Se demuestra que `AceptadoConErrores` no se trata como rechazo ni genera otra factura.
- Las pruebas del procesador verifican lotes de hasta 1.000 registros, respeto de la espera devuelta por AEAT (incluido el valor inicial documentado de 60 s), orden de cadena y persistencia de la espera a través de un reinicio.
- Las pruebas separan SOAP Fault `Client`, SOAP Fault `Server`, respuesta de validación `Incorrecto` y ausencia de respuesta. Un fallo ambiguo conserva el mismo número, huella y contenido fiscal; consulta/reenvío/duplicado siguen el procedimiento AEAT aplicable, sin emitir otra factura ni alterar el registro original.
- Un fallo de red conserva el trabajo; al volver Internet se reanuda conforme a las reglas de espera y contingencia, sin duplicar registros ni prometer un plazo no aprobado.
- La migración desde esquema 17 conserva ventas, tickets, cierres Z, copias y todas las filas `rehearsal`; ninguna fila de ensayo pasa a la cola de remisión.
- Pruebas unitarias, XML/XSD, QR, Room y seguridad pasan sin API privada. La prueba integrada con AEAT de pruebas es una fase separada, usa Medium Phone o el entorno autorizado con datos sintéticos y requiere habilitación explícita del titular; nunca se prueba contra producción.
- El cambio de impresión se limita al QR/leyendas fiscales y al contenido requerido por el tipo `F1`/`F2`. Precuentas, justificantes y documentos fuera del alcance no cambian.

## 11. Decisiones y dependencias todavía abiertas

La selección de **transporte directo AEAT en Kotlin** sí está tomada. No equivale a elegir fiscalmente VERI*FACTU ni a activar producción. Las siguientes cuestiones no se resuelven por elegir el transporte:

1. Confirmación del asesor de que el negocio optará por VERI*FACTU y fecha de activación. La opción puede tener consecuencias de permanencia desde el primer envío efectivo; se revisará la FAQ oficial vigente antes de activar.
2. Si la cadena real empieza con `Huella=` vacía o continúa la cadena de ensayo. Los registros de ensayo no se enviarán en ninguno de los casos.
3. Tipo, titular, obtención, custodia, desbloqueo y renovación del certificado cualificado en la tablet Samsung Core. Nunca se solicitarán ni pegarán claves privadas o contraseñas en el chat.
4. Declaración responsable del productor del SIF propio: razón social/titular que figura como productor, contenido, firmante y forma de constancia en el sistema. Al ser software desarrollado para uso propio, confirmar con asesor cómo aplica la regla temporal de nueve meses para productores/comercializadores, mantenida por el RDL 15/2025, y su relación con la fecha límite del usuario. La fecha «29-07-2025» del documento genérico no se trasladará sin esa comprobación.
5. Si se puede emitir e imprimir antes de recibir la respuesta AEAT (la FAQ permite remitir inmediatamente después) y el procedimiento de contingencia cuando la AEAT esté inaccesible o persistan errores. No se fijará un plazo de espera inventado.
6. Confirmación asesora de las operaciones concretas del bar que encajan en el límite de `F2` del art. 4.2.e) y sus exclusiones. La recomendación del diseño será admitir factura simplificada ordinaria (`F2`) y cualificada (registro AEAT `F1`, serie legal `T`) y exigir factura completa (`F1`, serie `F`), con datos obligatorios, cuando no proceda simplificada; no dejar el comportamiento actual de advertir «conviene hacer factura completa» y continuar como `F2`. Hay que concretar también invitaciones, líneas gratuitas, facturas de total cero, cuentas divididas, copias/restauraciones y anulaciones antes del cobro. Hasta entonces, el constructor fiscal bloquea invitaciones/líneas de importe cero y totales cero; no se confunde este bloqueo conservador del perfil de pruebas con una conclusión legal de que esas operaciones no puedan facturarse.
10. Configuración de la clasificación fiscal por línea en el catálogo. El modelo AEAT separa clasificación de operación y tipo impositivo; el snapshot conserva los códigos explícitos `S1/S2`, `N1/N2` o `E1`–`E8`. El catálogo actual solo conserva el porcentaje, por lo que `IVA=0` sin clasificación explícita se rechaza. Antes de habilitar categorías exentas/no sujetas o tipos cero en ventas reales se debe definir su origen editable, validación y persistencia; los fixtures estructurales XSD no acreditan por sí solos la validez semántica AEAT ni la procedencia fiscal del dato.
7. Datos ficticios y autorización para el entorno de pruebas AEAT, incluido el certificado de test y el perfil de titular que corresponda. Para el desarrollo local bastan fixtures sintéticos; se necesitan credenciales de pruebas antes de la prueba integrada.
8. Fijar en el Plan la versión vigente del WSDL y XSD descargados de la AEAT que se usarán y conservarlos/versionarlos en el repositorio de manera reproducible. Los documentos locales incluyen XSD, pero no el WSDL.
9. Resolver con asesor/producto el procedimiento ante errores irreparables y operaciones posventa. Como la app no tiene hoy devoluciones ni rectificativas, mi recomendación es mantenerlas fuera de esta entrega, bloquear cambios/borrados de facturas emitidas y no habilitar producción hasta que haya una ruta aprobada (una entrega fiscal posterior o un procedimiento alternativo documentado) para cualquier devolución, rectificación o anulación que llegue a producirse.

Estas dependencias no impiden aprobar la integración directa ni diseñar/probar el módulo con fixtures sintéticos. La aplicación de los tipos `F1`/`F2`, sus datos y series se implementará como parte de esta entrega; las confirmaciones de operación del bar y el procedimiento posventa deberán cerrarse antes de producción. Las decisiones de modalidad, certificado, declaración y contingencia también son bloqueantes para cualquier envío real. **La configuración de producción permanecerá inhabilitada** hasta que se documenten y aprueben expresamente.

## 12. Referencias

- [Estado de la fase 8](../../planificacion.md#estado-de-la-fase-8), [legal actual](../../legal.md), [consulta al asesor](../../fiscal/consulta-asesor.md) y [ADR 0001](../../adr/0001-stack-tecnologico.md).
- Fuentes web oficiales: [WSDL AEAT](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/informacion-tecnica/wsdl-servicios-web.html), [esquemas oficiales](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/informacion-tecnica/esquemas.html), [especificaciones de remisión y validaciones](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/informacion-tecnica/especificaciones-servicios-remision-voluntaria-registros-validaciones.html) y [Portal de Pruebas externas](https://preportal.aeat.es).
- Documentación AEAT de referencia descargada y leída íntegramente durante el análisis: `Veri-Factu_Descripcion_SWeb.pdf`, `Validaciones_Errores_Veri-Factu.pdf`, `FAQs-Desarrolladores.pdf`, `DetalleEspecificacTecnCodigoQRfactura.pdf`, `Veri-Factu_especificaciones_huella_hash_registros.pdf`, `EspecTecGenerFirmaElectRfact.pdf`, `EjemplosDeclaracionResponsable(V0.5.1).pdf` e `Información_técnica.pdf`, además de XSD, XLSX y ejemplos auxiliares. Son archivos locales bajo `docs/fiscal/` y se excluyen deliberadamente de Git; el [índice de contratos AEAT versionados](../../fiscal/aeat/2026-12-11/README.md) es la referencia reproducible dentro de esta PR.
- Toolkit revisado como alternativa técnica, no adoptada: [`doscientos-es/verifactu`](https://github.com/doscientos-es/verifactu), [guía de integración](https://github.com/doscientos-es/verifactu/blob/main/docs/INTEGRATION.es.md) y [licencia DAL 1.0](https://github.com/doscientos-es/verifactu/blob/main/LICENSE). La revisión no constituye una auditoría de seguridad ni certifica su conformidad integral.
- Esquemas y referencias locales: `docs/fiscal/SuministroLR.xsd`, `SuministroInformacion.xsd`, `RespuestaSuministro.xsd`, `ConsultaLR.xsd`, `RespuestaConsultaLR.xsd`, `RespuestaValRegistNoVeriFactu.xsd`, `EventosSIF.xsd`, `DsRegistroVeriFactu.xlsx`, `errores.properties` y los ejemplos XML de `docs/fiscal/AnexosEjemplosFirmaRegFact/`. El XSD AEAT vigente prevalece para la estructura XML; las validaciones y FAQ oficiales vigentes, para las reglas semánticas. La hoja XLSX de 2024 no prevalece sobre ellos.
- [Especificación oficial de huella, v0.1.2](https://www.agenciatributaria.es/static_files/AEAT_Desarrolladores/EEDD/IVA/VERI-FACTU/Veri-Factu_especificaciones_huella_hash_registros.pdf), preservada en la [entrega 1](2026-11-25-fase8-fiscal-1-cadena-ensayo-design.md).
- [Reglamento de facturación, RD 1619/2012](https://www.boe.es/buscar/act.php?id=BOE-A-2012-14696), en particular arts. 4 y 7; [RD 254/2025](https://www.boe.es/buscar/doc.php?id=BOE-A-2025-6600), [RDL 15/2025](https://www.boe.es/buscar/doc.php?id=BOE-A-2025-24446) y [nota AEAT de ampliación de plazo](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/nota-informativa-ampliacion-plazo-adaptacion-facturacion.html).

---

**Aprobación registrada:** el titular aprobó esta SPEC el 2026-12-11. El [Plan de implementación](../plans/2026-12-11-fase8-fiscal-2-verifactu-directo.md) se revisa por separado. Esta aprobación no habilita envíos reales, producción ni pruebas externas con datos reales.


## Estado de implementación — 2026-12-15

La aprobación de diseño del 2026-12-11 se mantiene. La implementación local de T1–T6 está en la rama
`codex/fase8-verifactu-implementation`; T7–T10 siguen pendientes según el [Plan](../plans/2026-12-11-fase8-fiscal-2-verifactu-directo.md).
Esta SPEC no certifica que el módulo esté completo, no autoriza la prueba externa y no habilita producción.

La revisión de implementación detectó cuestiones de validación AEAT que deben permanecer bloqueadas hasta
resolverlas con el contrato oficial y, cuando corresponda, con asesoría fiscal: regla `1150`, supuesto del
art. 6.1.d), clasificación explícita del IVA 0 %, invitaciones y operaciones de total cero, y remisión por
requerimiento. El builder actual rechaza conservadoramente los casos no resueltos; no se debe interpretar el
rechazo técnico como una conclusión legal definitiva. T7 debe además cerrar la guarda de `ModoFiscal`: solo
`PRUEBAS` en debug puede exponer QR a impresión, mientras `ENSAYO` en debug y cualquier release permanecen
sin QR ni leyenda.

El historial de revisión por subagentes y sus límites está en [informe de revisión](../reviews/2026-12-15-fase8-verifactu-subagentes.md).
