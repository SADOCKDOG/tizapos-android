# Fase 7, entrega 3: avisos de batería y de apagado, y arranque al encender

Fecha: 2026-11-26. Estado: revisado por un constructor; pendiente de aprobar por el titular.

## 1. Intención

El titular quiere que la caja «avise si se apaga» sin nada fuera del bar (entrega 1, §1). Una tablet apagada no
puede avisar a nadie, así que la caja **avisa antes de quedarse sin batería**, **deja constancia de cuándo estuvo
apagada** y, al encenderla, **vuelve a atender a los móviles de los camareros** sin que nadie tenga que abrir la
app.

## 2. Lo comprobado

- `ServicioCore` (servicio en primer plano, `specialUse`) mantiene vivo el proceso de la caja; lo arranca la
  actividad. No hay ningún receptor de arranque: **hoy la app no arranca sola al encender la tablet**, aunque
  `docs/runbook.md` dice que sí. El runbook habla además de una alerta por latido que está aparcada.
- La app no mira la batería ni el cargador.
- La app apunta con `targetSdk = 36` y **no pide el permiso de notificaciones**: en la tablet real las
  notificaciones están bloqueadas, así que la notificación fija del servicio no se ha visto nunca.
- `LaTerrazaApp.onCreate` ya levanta datos, servidor y cola cuando el rol es Core: basta con que Android cree el
  proceso y haya un servicio en primer plano que lo mantenga.
- La caja real y la de pruebas usan el mismo puerto (8443): si las dos arrancaran solas, una dejaría a los móviles
  sin conexión.
- La tablet real estuvo desenchufada una noche entera (23:10–06:32) y gastó un 3 % de batería.

## 3. Objetivos, no objetivos y lo que sería un fracaso

**Objetivos**
- Una banda en la sala cuando la caja está abierta y la tablet está desenchufada, más urgente con poca batería.
- Un apunte en el Registro cuando la tablet ha estado apagada, con la última señal y la hora de encendido, también si
  se agotó la batería.
- Tras encender la tablet, los móviles conectan sin que nadie abra la app, y una notificación invita a abrirla.
- Runbook al día.

**No objetivos**
- Avisos en los móviles de los camareros, sonidos, impresión o avisos fuera del bar.
- Que la pantalla de la caja se abra sola, o convertir la tablet en un aparato solo de caja.
- Informes o gráficas de apagados; apagar o encender nada.
- Arrancar sola tras actualizar la app.

**Sería un fracaso**
- Que algo de esto bloquee o retrase un cobro.
- Apuntar «Caja apagada» porque se cerró, se actualizó o Android paró la app, sin que la tablet se apagara.
- Que la banda salga con la tablet enchufada o con la caja cerrada.
- Que el arranque al encender cree o toque la base de forma distinta a abrir la app (rol sin elegir, comandera,
  importación pendiente), o que la tablet entre en un bucle de fallos al encender.
- Que vigilar la batería la gaste: nada de alarmas ni de mantener la tablet despierta.

## 4. Enfoques considerados

**Saber cuánto estuvo apagada**

| Enfoque | Por qué sí o no |
|---|---|
| **A. Guardar la hora cada minuto y compararla al volver (elegido por el titular)** | Funciona aunque se agote la batería o se apague de golpe; solo se sabe la última señal, no la hora exacta de apagado |
| B. Apuntar solo cuando Android avisa de que se apaga | Hora exacta, pero no apunta nada si se agota la batería |
| C. Pedir el historial a Android | Exige un permiso especial |

**Al encender la tablet**

| Enfoque | Por qué sí o no |
|---|---|
| **1. Poner la caja en marcha por detrás, con aviso para abrirla (elegido por el titular)** | Los móviles conectan solos; Android no deja abrir la pantalla |
| 2. La app como pantalla de inicio | Se abre sola, pero la tablet deja de usarse normalmente |
| 3. Nada | Seguir abriéndola a mano |

## 5. Lo decidido

### 5.1 La banda de batería (solo en la caja)

- Sale en la **Sala**, encima de las demás bandas, cuando se cumple todo: la **caja está abierta** (hay turno
  abierto, decidido por el titular) y la tablet **no está enchufada** a ninguna fuente.
- Texto:
  - batería del 30 % o más: «Caja desenchufada · batería N %»;
  - por debajo del 30 %: «Batería baja: N %. Enchufa la caja ya».
- La ven todos los que usan la tablet; no se toca ni abre nada; desaparece sola al enchufar o al cerrar la caja.
- Se actualiza sola cuando cambian el cargador o el porcentaje. Enchufada pero cargando mal cuenta como
  enchufada. Si Android no da el dato, no sale nada.
- No usa permisos nuevos.

### 5.2 «Caja apagada»

- Mientras la app de la caja está en marcha, **guarda cada minuto** la hora y el número de arranque de la tablet,
  fuera de la base (preferencias). También cuando Android avisa de que la tablet se va a apagar, para afinar.
- Al ponerse en marcha, si la tablet **se ha reiniciado** desde la última señal (el número de arranque ha
  cambiado) y pasaron **5 minutos o más** entre la última señal y el momento en que volvió a encenderse, se apunta
  en el Registro:
  - quién: «Caja»;
  - qué: «Caja apagada. Última señal HH:mm · encendida HH:mm», o «Caja apagada. Última señal dd/MM HH:mm ·
    encendida dd/MM HH:mm» si son días distintos. Decidido por el titular: se dice **solo lo que se sabe**, porque la
    última señal puede ser anterior al apagado (app actualizada sin abrir, parada por Android o señal retrasada).
- La hora de «encendida» es la de encendido de la tablet, no la de apertura de la app.
- Se apunta una sola vez por apagado, a cualquier hora, con la caja abierta o cerrada. Varios reinicios seguidos
  sin que la app llegue a ponerse en marcha dan un solo apunte.
- Sin reinicio (app cerrada, actualizada o parada por Android) no se apunta nada. La primera vez, tampoco.
- Si la hora de la tablet no cuadra (la de encendido es anterior a la última señal), se apunta «Caja apagada (la
  hora de la tablet no cuadra)».
- La última señal suele quedar a un minuto del apagado. Sin alarmas ni mantener la tablet despierta, con la pantalla
  apagada y desenchufada Android puede retrasarla mucho más, incluso horas; el aviso de apagado de Android la acerca
  si la app seguía en marcha.
- El apunte se escribe **un minuto después** de ponerse en marcha, para dar tiempo a que la tablet ajuste su hora;
  la última señal se lee antes de guardar ninguna nueva.

### 5.3 Arranque al encender

- Cuando la tablet termina de encenderse, **solo si el rol es Caja (Core)**, la app arranca el servicio en primer
  plano; con eso quedan en marcha los datos, el servidor de las comanderas y la cola de impresión, igual que al
  abrirla (incluida la importación pendiente y la negativa a arrancar sin base).
- Una comandera, o una instalación sin rol elegido, no hace nada.
- La notificación dice **«Toca para abrir la caja»** hasta que se abre la pantalla; después, «Atendiendo
  comanderas», como hasta ahora. Tocarla abre la app. Al abrirla hay que identificarse, como siempre.
- Para que la notificación se vea, la caja **pide el permiso de notificaciones** una vez, al abrirla. Si se
  niega, todo lo demás funciona igual.
- **Solo la app real arranca sola.** La de pruebas **ni siquiera recibe** el aviso de arranque (si Android creara su
  proceso, ya levantaría el servidor), para no quitarle el puerto a la real en la tablet.
- La notificación sigue siendo silenciosa. En Android 14 o posterior se puede descartar; no se vuelve a insistir.
- Si alguien **fuerza la detención** de la app, Android no la arranca al encender hasta que se abra otra vez; el
  runbook lo dice.
- Si la tablet tiene PIN o patrón de bloqueo, el arranque ocurre al desbloquearla por primera vez.
- Si algo falla al arrancar en segundo plano, queda en el registro del sistema y la app sigue pudiendo abrirse a
  mano; nunca un bucle de reinicios.

### 5.4 Documentación

- `runbook.md`: «El Core está apagado o colgado» (arranque al encender, qué hacer si los móviles no conectan,
  permiso de notificaciones, ajustes de batería de Samsung si los pide la prueba) y quitar la alerta por latido.
- `funciones.md` (la banda y el apunte) y `planificacion.md` (entrega 3).

## 6. Pruebas

- Banda: aparece con turno abierto y desenchufada; texto según el porcentaje (30 y 29); no aparece enchufada, con
  la caja cerrada o sin dato.
- Apagado: sin señal previa, mismo arranque, menos de 5 minutos, 5 minutos o más, días distintos y hora rara;
  no se repite; el Registro enseña los textos.
- Arranque: el receptor solo arranca el servicio con rol Caja y en la app real.
- **En dispositivo:** la banda en la tablet de pruebas desenchufando el cable; el arranque y el apunte en el
  emulador reiniciándolo, con la versión real instalada allí. En la tablet real, con permiso del titular, un
  reinicio después de instalar: la notificación, un móvil conectando sin abrir la app y el apunte del Registro.

## 7. Lo que queda al constructor

- Cómo se escucha la batería y dónde vive esa lógica.
- Cómo se guarda la señal y cómo se sabe el número de arranque.
- Cómo distingue la notificación el arranque en segundo plano de la app abierta.
- Cómo se evita que la app de pruebas arranque sola.

## 8. Decisiones del asistente

- Banda solo en la Sala; límite de poca batería en «menos del 30 %»; textos de §5.1 y §5.2.
- Señal cada minuto más el aviso de apagado de Android; mínimo de 5 minutos; apunte a cualquier hora.
- Pedir el permiso de notificaciones (la notificación fija no se veía).
- Tras la revisión del constructor: esperar un minuto antes de apuntar; la app de pruebas no recibe el aviso de
  arranque; notificación silenciosa.
- Solo la app real arranca sola.
- Nada de arrancar tras actualizar la app.
