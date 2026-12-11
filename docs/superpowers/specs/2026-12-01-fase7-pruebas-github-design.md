# Fase 7, entrega 4: pruebas automáticas en GitHub

## Para qué

Que GitHub pase las pruebas solo en cada PR, para que un fallo se vea antes de fusionar y no al probar en
la tablet. Hasta ahora las PR salen «sin checks» y las pruebas solo se pasan en el PC.

## Qué decidió el usuario

- **Solo comprueba** (opción A). GitHub compila y prueba; la release firmada se sigue haciendo en el PC. La
  clave de firma no sale nunca del ordenador: ningún secreto en GitHub.
- **Un único trabajo, en orden** (opción 1): en cada PR a `main`, las pruebas de debug, las de release, el
  APK de pruebas y las comprobaciones de Python. Más un botón para lanzarlo a mano. No se repite al fusionar:
  con squash, `main` queda igual a lo probado en la PR.

### Enfoques que se descartaron

- **Fabricar también la release firmada (B):** obliga a subir la clave de firma a GitHub; si se filtra,
  alguien podría hacer actualizaciones que la tablet aceptaría.
- **Debug y release en paralelo (2):** espera menor (~10 min), pero cada máquina compila desde cero y gasta casi
  el doble de minutos.
- **Solo debug en la PR y release al fusionar (3):** un fallo propio de release llegaría ya a `main`.

## Objetivos

1. Un flujo de GitHub Actions que, en cada PR a `main` que toque algo fuera de la documentación, ejecute
   `:app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug` y salga en verde o en rojo en la PR.
2. Un flujo aparte, rápido, que en **toda** PR a `main` compruebe los enlaces internos de los `.md`
   (`tools/check_enlaces.py`) y pase las pruebas del generador de géneros
   (`tools/inventario/test_generar_generos.py`). Una PR que solo toque `docs/` pasa solo este.
3. Los dos se pueden lanzar a mano (`workflow_dispatch`).
4. Si fallan las pruebas, el informe de pruebas queda como adjunto de la ejecución durante unos días, para
   ver qué falló sin repetirlo en el PC.
5. Documentado: qué hacer cuando la PR sale en rojo, y que el resultado avisa pero no bloquea.

## Lo que no es

- No fabrica ni publica APK firmados ni releases; no instala nada en ninguna tablet.
- No usa secretos, ni `keystore.properties`, ni `local.properties`: sin ellos la release sale sin firmar y las
  claves del sandbox de SumUp quedan vacías, que es lo que las pruebas esperan.
- No despliega nada ni toca la nube (aparcada).
- No añade lint ni pruebas nuevas de la app.

## Lo que lo haría un fracaso aunque funcione

- Que suba a GitHub cualquier dato del bar (`PRIVATE/`, copias, bases) o cualquier clave. El flujo trabaja
  solo con lo que está en git, y lo adjunto son informes de pruebas con datos inventados.
- Que esté en rojo con el código bien (pruebas que dependen de la máquina): se pierde la confianza y se ignora.
- Que se coma los minutos del mes (unos 2.000 en un repositorio privado gratuito).

## Restricciones

- Repositorio **privado, plan gratuito**: no se puede exigir el verde para fusionar (la protección de rama es
  de pago). El resultado es un aviso; la decisión de fusionar sigue siendo del usuario.
- Robolectric descarga sus binarios de Android **en los servidores de GitHub**, no en el PC; la prohibición de
  descargar binarios en local sigue en pie. En el PC no cambia nada.
- El proyecto compila con JDK 21 en el PC y apunta a Java 17; en GitHub, JDK 21.
- `gradlew` está en git sin permiso de ejecución: el flujo lo lanza con `bash ./gradlew` (o le da el permiso
  en el paso) en vez de cambiar el modo en git.
- Ficheros con LF; textos en castellano con tildes.

## Decisiones mías (corregibles)

- **`tools/scan_texto.py` no entra.** Hoy da 212 avisos en `app/` y `docs/`, casi todos por caracteres que sí
  se usan a propósito (`›`, `▾`, `⋮`, nombres con `ç` o `ö`): en GitHub saldría siempre en rojo. Ajustarlo es
  otro trabajo.
- **Se guarda entre ejecuciones** la caché de Gradle y la de los binarios de Robolectric, para que las
  siguientes vayan más rápidas y gasten menos minutos.
- **Una ejecución por PR a la vez**: si llega un push nuevo a la misma PR, se cancela la anterior.
- **Zona horaria y región de Madrid** en el trabajo (`TZ=Europe/Madrid`, español), como el PC y la tablet, para
  que las pruebas den lo mismo que en local. Hoy ni el código ni las pruebas leen la zona por defecto de la
  máquina; es una red por si acaso.
- **Permisos mínimos** del flujo: solo lectura del repositorio.
- Las acciones de GitHub, las oficiales (`actions/*`, `gradle/actions`), por versión mayor.

## Cómo se comprueba

- En la propia PR de esta entrega: los dos flujos salen y terminan en verde, con unas 2.900 pruebas por
  variante, igual que en el PC.
- Que el rojo funciona: en una rama de usar y tirar, una prueba rota a propósito; el flujo sale en rojo y deja
  el informe. Después se borra la rama (con confirmación, porque está en GitHub).
- Una PR que solo toque `docs/` lanza solo el flujo rápido.
- El tiempo y los minutos de la primera ejecución quedan anotados en la planificación.

## Lo que queda al constructor

Los nombres de los flujos y de los pasos, la versión exacta de Python, cómo se cachea Robolectric y el
tiempo de retención de los informes adjuntos (unos 7 días).
