---
título: Manual de instalación
para: Para montar el sistema en un bar o llevarlo a una red nueva: red, impresoras Epson, app, primeros pasos y móviles.
versión: 0.11.0
---
## 1. Antes de empezar

### Qué hace falta

- La **tablet** de la caja, con su cargador. Se queda siempre enchufada.
- El **router** del bar y poder entrar en su configuración.
- La **impresora de barra**, Epson TM-m30III, con su papel.
- El **cajón**, con su cable a la impresora.
- La **impresora de cocina**, Epson TM-U220IIB, y un cable de red hasta el router.
- Los **móviles** de los camareros.
- Un **ordenador con Windows** y un cable USB, para instalar la app en la tablet.
- El fichero de la app, `tizapos-0.11.0-….apk`. Te lo da quien lleva el programa.

### Cómo se conecta todo

| De | A | Cómo |
|---|---|---|
| Tablet | Router | Wi-Fi |
| Móviles | Router | Wi-Fi, la misma red que la tablet |
| Impresora de barra | Router | Wi-Fi o cable de red |
| Impresora de cocina | Router | Cable de red |
| Cajón | Impresora de barra | Cable propio, al conector **DK** |

La app funciona dentro del bar. **No necesita internet** para vender. Solo lo usa, si se activa, para enviar [la carta a la web](#14-la-carta-en-la-web-opcional).

### El orden

1. Red.
2. Impresoras.
3. App en la tablet y primeros pasos.
4. Vincular las impresoras con la caja.
5. Móviles.
6. Prueba final.
7. Si el bar la quiere, [la carta en la web](#14-la-carta-en-la-web-opcional).

Ten a mano la [hoja de datos](#12-hoja-de-datos-de-la-instalación) y rellénala según avanzas.

## 2. La red

1. La tablet, los móviles y las impresoras tienen que estar en **la misma red**.
2. **No uses la red de invitados.** En el router, desactiva el «aislamiento de clientes» (a veces, *AP isolation*): con él, los aparatos no se ven entre sí.
3. Reserva una dirección fija en el router para **la tablet**, para **cada impresora** y, si se conecta, para **el datáfono**. Suele llamarse «reserva DHCP» o «reserva de dirección».
4. **No abras ningún puerto a internet.**

> **¿Por qué reservar la dirección?** La caja busca cada impresora por su dirección. Si el router se la cambia, deja de imprimir.

La app solo admite direcciones privadas, las que empiezan por `192.168.`, por `10.` o de `172.16.` a `172.31.`. Para las impresoras, evita `172.16.`: la TM-m30III la usa para su configuración.

## 3. Impresora de barra: Epson TM-m30III

Pasos según la guía técnica de Epson de este modelo.

### Prepararla

1. Pon el papel y cierra la tapa.
2. Enchufa el cable del cajón al conector **DK** de la impresora. **Nunca al de red**, aunque se parezcan.
3. Enciéndela.

### Saber qué dirección tiene: la hoja de estado

1. Con la impresora encendida, abre la tapa del papel.
2. Mantén pulsado el botón **Feed** al menos un segundo.
3. Cierra la tapa. Sale un papel que empieza por **Next Action**, con una lista numerada.
4. Pulsa **Feed** tantas veces como diga el número de la hoja que quieres (Wi-Fi o Ethernet). Después, mantenlo pulsado al menos un segundo.

En esa hoja está la dirección IP.

### La contraseña

Para cambiar la configuración pide una contraseña. De fábrica es la de la **etiqueta de contraseña** de la impresora. Si no lleva etiqueta, es el **número de serie**: 10 letras y números, respetando las mayúsculas.

Cámbiala después en la página de la impresora: **Advanced Settings › Product Security › Administrator Password**.

### Conectarla al Wi-Fi

**Quita antes el cable de red**: si está puesto, el Wi-Fi no funciona.

**Con el móvil y la app de Epson** (lo más fácil)

1. Instala **Epson TM Utility** desde la tienda del móvil.
2. Ábrela y elige **Wi-Fi Setup Wizard**.
3. Sigue los pasos: elige el Wi-Fi del bar y escribe su contraseña.

**Sin la app, desde el navegador**

1. Enciende la impresora. Si nunca ha tenido Wi-Fi, saca sola un papel que pone **SimpleAP Start**. Si no sale:
   - Abre la tapa, mantén **Feed** hasta que parpadee la luz del papel, suelta y cierra.
   - Pulsa **Feed** cinco veces, cortas, y después mantenlo pulsado más de un segundo.
2. Con el móvil, lee el QR de ese papel para conectarte a la impresora. Si no puedes, busca el Wi-Fi que pone en el papel. Empieza por `DIRECT-TM-m30III-`.
3. Se abre la página de la impresora. Si no se abre, escribe en el navegador la dirección del papel. De fábrica es `172.16.10.1`.
4. Entra en **Wi-Fi** y pon la contraseña.
5. Elige el Wi-Fi del bar, escribe su contraseña y **OK**.
6. Cuando se queda encendida la luz de Wi-Fi, ya está.

El navegador puede avisar de que la página no es segura. Es normal: la página es de la propia impresora.

### Conectarla por cable

Enchufa el cable de red de la impresora al router. De fábrica pide la dirección sola y la imprime. Si no encuentra router, se queda con `192.168.192.168`.

### Fijar la dirección

1. Saca otra vez la hoja de estado y apunta la dirección.
2. En el router, reserva esa dirección para la impresora.
3. Apágala, enciéndela y comprueba en la hoja que sigue igual.

### Empezar de cero

Si viene de otro bar o no recuerdas cómo estaba:

1. Apágala y cierra la tapa del papel.
2. Quita la tapa de abajo si la lleva.
3. Mantén pulsado el botón de la **hoja de estado** mientras la enciendes.

Sale un papel que lo confirma. Se borra solo la configuración de conexión.

## 4. Impresora de cocina: Epson TM-U220IIB

> **Capítulo sin probar con el aparato.** Sale de la guía técnica de Epson. La configuración detallada de la red está en otra guía, la de su tarjeta de red.

1. Pon el papel, de **76 mm**, y la cinta.
2. Conecta el cable de red al router. **No uses un cable de cajón ni de teléfono** en ese conector.
3. Enciéndela.
4. Busca su dirección en la lista de aparatos conectados del router.
5. Reserva esa dirección en el router.
6. Si hay que cambiar la configuración, escribe su dirección en el navegador del ordenador.

Esta impresora no tiene Wi-Fi propio.

## 5. Instalar la app en la tablet

Solo para una tablet **que no tiene la app**. Si ya la tiene, ve a [Actualizar la app](#10-actualizar-la-app).

### Preparar la tablet

1. Conéctala al Wi-Fi del bar.
2. Comprueba la fecha, la hora y la zona: Madrid.
3. En **Ajustes › Acerca de la tablet › Información de software**, toca siete veces **Número de compilación**.
4. En **Ajustes › Opciones de desarrollador**, activa **Depuración por USB**.

### Preparar el ordenador

1. Descarga **SDK Platform-Tools** para Windows de la página oficial de Android: `developer.android.com/tools/releases/platform-tools`.
2. Descomprímelo en una carpeta y copia ahí el fichero de la app.
3. Abre esa carpeta, haz clic derecho en un hueco y elige **Abrir en Terminal**.

### Instalar

1. Une la tablet al ordenador con el cable. En la tablet, acepta **¿Permitir depuración por USB?**
2. Comprueba que se ven. Debe salir una línea que acaba en `device`:

```
.\adb devices
```

3. Comprueba que la app no está ya. No debe salir nada:

```
.\adb shell pm list packages es.laterraza.tpv
```

4. Instala, con el nombre de tu fichero. Debe decir `Success`:

```
.\adb install tizapos-0.11.0-xxxxxxx.apk
```

> **Si la tablet ya se ha usado como caja, no desinstales la app nunca.** Se perderían las ventas. Se actualiza encima.

### Ajustes de Android

- Batería de la app: **Sin restricciones**.
- Tablet siempre enchufada.
- Actualizaciones del sistema, fuera del horario del bar.

Cuando termines la instalación, desactiva la **Depuración por USB**.

## 6. Primeros pasos

### Elegir «Caja»

1. Abre **TizaPOS**.
2. Toca **Caja (Core)** y después **Usar como caja**.

![Primera pantalla: la tablet de la barra es la «Caja (Core)»](img/instalar-rol.png)

![Confirmar que es la caja](img/instalar-rol-confirmar.png)

> En el bar solo hay una caja. Los móviles son siempre **Comandera**.

3. Acepta las notificaciones.

### Elegir cómo empezar

Una caja sin estrenar pregunta **¿Cómo quieres empezar?**

![Las tres formas de empezar](img/instalar-inicio.png)

| Opción | Cuándo |
|---|---|
| **Empezar de cero** | Es un bar nuevo |
| **Restaurar una copia** | El bar ya usaba TizaPOS en otra tablet |
| **Probar con un bar de ejemplo** | Quieres enseñarlo o practicar antes |

**Restaurar una copia.** Elige el fichero `.ltcopia`, escribe su contraseña y revisa los últimos números. Cómo se hace, paso a paso, está en el manual del encargado, en «Restaurar una copia». La app se reinicia. Después, en **¿Quién eres?**, toca **Encargado** y crea un PIN nuevo: el de antes no viaja en la copia. Hay que **vincular otra vez los móviles**.

**Probar con un bar de ejemplo.** Trae carta, mesas e inventario. El nombre y la carta son los de un bar de verdad; el titular, el NIF, los costes y los clientes son inventados. **No lleva alérgenos.**

![El bar de ejemplo, con su banda al pie](img/instalar-demo.png)

- El PIN del encargado es **1234**. Los camareros son **Ana** (1111) y **Luis** (2222).
- Abajo se ve siempre la banda **DEMOSTRACIÓN**, y cada papel dice **DEMOSTRACIÓN: SIN VALIDEZ**. En los móviles no sale la banda.
- No se hacen copias.
- **Para empezar de verdad:** entra como **Encargado** y toca **Borrar la demostración**, en la banda. Se borra todo lo del ejemplo y vuelve a preguntar cómo empezar.

> **No uses el ejemplo para cobrar de verdad**, ni un solo día. Al borrarlo se pierden sus tickets.

### Crear el PIN del encargado

Si has elegido **Empezar de cero**, te pide crear el PIN del encargado, de 4 a 6 cifras.

![Crear el PIN del encargado](img/instalar-pin.png)

Apúntalo en un sitio seguro. No se puede recuperar desde la app.

### Datos del bar

Al crear el PIN se abre **Gestión › Datos del bar**. El titular y el NIF son obligatorios: salen en el ticket. A la derecha ves cómo queda.

![Datos del bar, con el ticket de muestra](img/enc-datos-bar.png)

### Facturas, QR y VERI\*FACTU

**No hay nada que configurar en esta versión.** Los tickets salen con número, datos del bar e IVA, pero sin código QR, y la app no envía nada a Hacienda. **Gestión › Fiscal** es solo un ensayo.

- **No instales el certificado digital del titular en la tablet:** la app aún no lo usa.
- Díselo claro al titular: con esta versión el bar **no** cumple todavía con VERI\*FACTU. Es obligatorio adaptarse desde el 1 de enero de 2027 para las sociedades y desde el 1 de julio de 2027 para los autónomos.
- Para activarlo harán falta otra versión de la app, el certificado del titular en vigor y el visto bueno del asesor.

### Zonas y mesas

**Gestión › Sala**. Crea las zonas y después las mesas, una a una o varias a la vez con **Nueva serie**.

![Zonas y mesas](img/enc-sala.png)

### Personal

**Gestión › Personal › Añadir empleado**. Cada camarero, con su PIN.

![Alta de un camarero](img/enc-empleado.png)

### Lo que sigue

La carta, el inventario y los permisos los prepara el encargado. Está en su manual.

## 7. Vincular las impresoras con la caja

### Añadirlas

1. **Gestión › Impresoras › Añadir impresora**.
2. Rellena los datos y **Guardar**.

![Añadir una impresora: nombre, dirección y columnas](img/instalar-impresora-nueva.png)

| Campo | Qué pones |
|---|---|
| **Nombre** | «Barra», «Cocina» |
| **IP** | La que has reservado en el router |
| **Puerto** | `9100`. Déjalo como está |
| **Columnas** | 48 con papel de 80 mm; 33 con papel de 58 mm; 40 en la de cocina |
| **Tiene cajón** | Solo en la que lleva el cajón enchufado |

### Probarlas

1. Toca **Imprimir de prueba** en cada una.
2. Mira que se lean bien las tildes, la ñ y el €, que ninguna línea se parta y que corte el papel. Si el ancho no cuadra, cambia **Columnas**.
3. En la de barra, toca **Usar para caja**: es la que saca los tickets y abre el cajón.

![Impresora dada de alta](img/instalar-impresoras.png)

### Decir qué sale por cada una

En **Gestión › Sala › Puestos**, elige para cada puesto su impresora principal y la de respaldo. Por ejemplo:

| Puesto | Principal | Respaldo |
|---|---|---|
| Barra | Barra | Ninguna |
| Cocina | Cocina | Barra |

![Qué impresora usa cada puesto](img/instalar-puestos.png)

Si falla la principal, los papeles salen por la de respaldo.

### Si no imprime

1. ¿Está encendida, con papel y la tapa cerrada?
2. Saca la hoja de estado. ¿Es la misma dirección que has puesto en la app?
3. ¿Están la tablet y la impresora en la misma red?
4. Desde el ordenador, en el mismo Wi-Fi, abre PowerShell y escribe, con la dirección de tu impresora:

```
Test-NetConnection 192.168.1.50 -Port 9100
```

Si pone `TcpTestSucceeded : True`, la impresora responde y hay que mirar los datos en la app. Si pone `False`, el problema es la red.

## 8. Los móviles de los camareros

El móvil tiene que estar en el Wi-Fi del bar, y el camarero, dado de alta en **Personal**.

### Instalar la app en el móvil

1. En la tablet: **Gestión › Dispositivos › Repartir la app**. Sale un QR que dura 5 minutos.

![El QR para instalar la app en un móvil](img/instalar-repartir.png)

2. Léelo con la cámara del móvil, descarga la app e instálala. Android avisa de que no viene de la tienda: permítelo.
3. Ábrela y elige **Comandera**.

### Vincularlo con la caja

1. En la tablet: **Gestión › Dispositivos › Emparejar comandera**.
2. Escribe un nombre para el móvil, elige el camarero y toca **Mostrar QR**.

![El QR para vincular un móvil, con el código por si no hay cámara](img/instalar-qr.png)

3. En el móvil, **Escanear el QR de la caja**.

![En el móvil: escanear el QR o usar el código](img/movil-emparejar.png)

4. En la tablet, toca **Aceptar**.

![La tablet pide confirmar el móvil nuevo](img/instalar-aceptar.png)

5. En el móvil sale **¿Quién eres?** Ya está.

**Si la cámara no va:** en el móvil, **Emparejar con código**. Copia la dirección y el código que salen bajo el QR. Después, comprueba que la huella es la misma en los dos.

![Comprobar que la huella coincide con la de la tablet](img/movil-huella.png)

El QR caduca a los 5 minutos. Si se pasa, saca otro.

### Conectar el datáfono (opcional)

Sin este paso se cobra igual: en el datáfono, y después **Tarjeta (manual)**. Solo vale para un datáfono de **Comercia** (CaixaBank) con el cobro por red activado.

> **Aún no se ha probado con un datáfono real.** Está hecho según la documentación de Comercia. Hazlo con tiempo y con el bar cerrado.

**Pide antes a Comercia o al comercial del banco:**

- Si ese modelo admite la **InStore Payment REST API** instalada en el propio datáfono.
- Que la activen, y la **clave** (la llaman *API key*).
- La huella SHA-256 de su certificado, para compararla.

**Conéctalo:**

1. Pon el datáfono en la misma Wi-Fi que la tablet y reserva su dirección en el router.
2. En **Gestión › Tarjeta**, toca **Datáfono conectado (Comercia)**.
3. Escribe la dirección y toca **Buscar el datáfono**.
4. Compara el certificado. Si es el suyo, **Sí, es el mío**. Desde entonces la app solo cobra con ese aparato.
5. Escribe la clave y toca **Conectar**. Se guarda cifrada y no se vuelve a enseñar. No la mandes por mensaje.
6. Toca **Hacer cobro de prueba**: sale 1,00 € en las pantallas de prueba del datáfono. No cobra dinero ni crea una venta.
7. Toca **Activar**.

El primer cobro de verdad, hazlo pequeño y compáralo con el recibo del datáfono.

| Lo que dice | Qué miras |
|---|---|
| **El datáfono no contesta** | ¿Encendido? ¿En la misma Wi-Fi? ¿Le ha cambiado la dirección el router? |
| **No contesta como un datáfono de Comercia** | La dirección, o que Comercia no ha activado el cobro por red |
| **No acepta la clave** | Escríbela otra vez. Si sigue igual, pide otra a Comercia |
| **Contesta otro aparato, o ha cambiado su certificado** | Repite el asistente y vuelve a comparar el certificado |

La clave **no va en las copias de seguridad**: al cambiar de tablet hay que volver a ponerla.

## 9. Cambio de router o de local

Hazlo con el bar cerrado y **haz antes una copia de seguridad** en **Gestión › Copias**.

1. Apunta la dirección y las columnas de cada impresora, en **Gestión › Impresoras**.
2. Pon en marcha el router nuevo. Repasa el capítulo [La red](#2-la-red).
3. Conecta **la tablet** al Wi-Fi nuevo y reserva su dirección.
4. **Impresora de barra:** conéctala al Wi-Fi nuevo. Si no lo consigues, [empieza de cero](#empezar-de-cero). Saca la hoja de estado y reserva su dirección.
5. **Impresora de cocina:** cambia el cable al router nuevo y reserva su dirección.
6. En **Gestión › Impresoras**, toca **Editar** en cada una, pon la dirección nueva y haz una prueba. Si hay un **datáfono conectado**, ponlo en el Wi-Fi nuevo y repite su asistente en **Gestión › Tarjeta**, con la clave en blanco.
7. Conecta **los móviles** al Wi-Fi nuevo. **No hay que vincularlos otra vez**: buscan la caja solos. Cuando el móvil diga que la ha encontrado, el camarero vuelve a escribir su PIN.
8. Haz la [prueba final](#11-prueba-final).

> **Truco:** si el router nuevo tiene el mismo nombre de Wi-Fi, la misma contraseña y las mismas direcciones que el viejo, no hay que tocar casi nada.

## 10. Actualizar la app

### La tablet

1. Haz una copia en **Gestión › Copias**. Que no quede ninguna venta a medias.
2. Une la tablet al ordenador y activa la **Depuración por USB**.
3. Instala **encima**. La `-r` conserva los datos:

```
.\adb install -r tizapos-xxxxx.apk
```

4. Si no dice `Success`, **para y avisa**. No desinstales nada.
5. Abre la app: después de actualizar no arranca sola.

### Los móviles

Se actualizan solos desde la tablet. Sale un aviso en cada móvil: se toca y se siguen los pasos.

### Cambiar de tablet

La tablet nueva se instala como en el capítulo 5 y se le pasa la copia de seguridad. Está en el manual del encargado, en «Copias de seguridad». Después hay que **vincular otra vez todos los móviles** y, si se usaba, activar otra vez **la carta en la web** con su clave.

## 11. Prueba final

Avisa antes en el bar: salen papeles y se abre el cajón.

| Prueba | Bien |
|---|---|
| Las impresoras salen en verde en la Sala | ☐ |
| La prueba de cada impresora se lee bien y corta el papel | ☐ |
| Un móvil abre una mesa y se ve en la tablet | ☐ |
| Al enviar un plato, sale en cocina | ☐ |
| Al enviar una bebida, sale en barra | ☐ |
| **Precuenta** saca el papel | ☐ |
| **Abrir cajón** abre el cajón | ☐ |
| Se reinicia la tablet, se desbloquea y, sin abrir la app, sale su aviso | ☐ |
| Tras el reinicio, el móvil vuelve a conectar | ☐ |
| Hay una copia de seguridad fuera de la tablet | ☐ |

> **No hagas cobros de prueba.** Cada cobro es una venta de verdad, con su número de ticket. Anula la mesa de la prueba con **Anular cuenta**.

## 12. Hoja de datos de la instalación

Rellénala a mano y guárdala en un sitio seguro. **No la fotografíes ni la mandes por mensaje**: lleva datos privados del bar.

| Dato | Valor |
|---|---|
| Fecha y quién la hizo | |
| Nombre del Wi-Fi | |
| Marca y modelo del router | |
| Dirección de la tablet | |
| Dirección de la impresora de barra | |
| Columnas de la impresora de barra | |
| Dirección de la impresora de cocina | |
| Columnas de la impresora de cocina | |
| Dónde está guardada la contraseña de las impresoras | |
| Dónde está guardado el PIN del encargado | |
| Dónde está guardada la contraseña de las copias | |
| Dirección del datáfono, si está conectado | |
| Dónde está guardada la clave de Comercia | |
| Dirección de la carta en la web | |
| Dónde está guardada la clave de la carta en la web | |
| Quién lleva la web, y su teléfono | |
| Versión de la app | |
| Móviles vinculados | |
| Teléfono de quien lleva el programa | |

## 13. Averías de la instalación

| Qué pasa | Qué miras |
|---|---|
| `adb devices` no enseña nada | Otro cable: algunos solo cargan. ¿Está activada la depuración por USB? |
| Pone `unauthorized` | Acepta el aviso en la pantalla de la tablet |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | El fichero no es de la misma procedencia que la app instalada. **No desinstales.** Pide el fichero correcto |
| La impresora ponía **Lista** y ahora **Sin respuesta** | Puede haber cambiado de dirección. Saca la hoja de estado y mira la reserva del router |
| La impresora no se conecta al Wi-Fi | ¿Tiene el cable de red puesto? Quítalo. ¿Hay buena señal? El microondas de la cocina molesta |
| El texto sale cortado o partido | Cambia **Columnas** |
| No se abre el cajón | ¿El cable va al conector **DK**? ¿Está marcado **Tiene cajón** y **Usar para caja**? |
| El móvil no encuentra la caja | ¿Misma red? ¿Red de invitados o aislamiento de clientes? ¿Está abierta la app en la tablet? |
| El QR ha caducado | Saca otro: dura 5 minutos |
| Olvido del PIN del encargado | Llama a quien lleva el programa: hace falta un ordenador |

## 14. La carta en la web (opcional)

La tablet envía la carta a la web del bar y el cliente la ve en su móvil. Se cobra igual sin ella. Hazlo al final, cuando todo lo demás funcione.

**Hace falta:**

- El sí del dueño a que su carta salga a la web.
- La web del bar, con **HTTPS** y **PHP 8**, y alguien que pueda subir ficheros al servidor.
- Internet en la tablet.
- Los precios, los alérgenos y las horas del **Calendario** ya puestos y revisados por el dueño.

**En el servidor**, lo hace quien lleva el programa. Los pasos completos están en el *runbook*, en «Instalar el receptor en el servidor». En resumen:

1. Guardar una copia de lo que haya en la carpeta `carta`.
2. Crear la **clave**: 28 letras y números. Copiarla en un papel para el dueño. **No se manda por mensaje ni se fotografía.**
3. Subir la página y los ficheros que reciben la carta.
4. Avisar a quien lleva el servidor de que no los borre ni los cambie.

**En la tablet:**

1. **Gestión › Carta**, **Editar familia**: quita **Se ve en la web** en las familias que el dueño no quiera enseñar. De serie se ven todas.
2. **Gestión › Carta en la web**. Lee **Lo que ve el cliente** con el dueño delante.
3. Escribe la **Dirección de la carta**, que empieza por `https://`, y la **Clave** del papel. **Ver lo que escribo** ayuda a no equivocarse.
4. Toca **Activar** y espera a **Última carta enviada a las...**.

**Compruébalo con un móvil**, usando los datos del móvil y no el Wi-Fi:

| Prueba | Bien |
|---|---|
| El QR del bar abre la carta | ☐ |
| Los precios son los de la tablet | ☐ |
| No sale ninguna familia que no deba | ☐ |
| Marcas un producto agotado y en menos de un minuto pone **Agotado hoy** | ☐ |
| Lo quitas y vuelve a estar bien | ☐ |
| Con la pantalla de la tablet apagada media hora, la hora de **Última carta enviada** sigue avanzando | ☐ |

| Qué pasa | Qué miras |
|---|---|
| **La web no acepta la clave** | Compárala con el papel, grupo a grupo |
| **En esa dirección no contesta la web de la carta** | La dirección. ¿Acaba en la carpeta de la carta? ¿Están subidos los ficheros? |
| **La web no funciona ahora mismo** | En el servidor: la clave o el permiso para escribir en la carpeta |
| **La conexión con la web no es segura** | La fecha de la tablet y el certificado de la web |
| La carta se ve sin colores ni diseño | Algo ha cambiado la página al subirla. Hay que subirla tal como sale |

La dirección y la clave **no van en las copias de seguridad**. Si la tablet se pierde, hay que **cambiar la clave en el servidor**.
