# ADR 0001 — Stack tecnológico del TPV de Bar La Terraza

- **Estado:** Aceptado
- **Fecha:** 2026-10-09
- **Contexto de referencia:** [Diseño técnico del TPV](../diseno/2026-10-09-terraza-tpv-design.md)

## Contexto

Necesitamos un TPV para Android que funcione **sin conexión**, guarde la venta en el
momento en que el cliente paga, y sincronice después. Es un monolito modular (§4 del
documento de diseño), no microservicios: un solo terminal, un solo dispositivo.

> **Actualización (2026-10-10):** el sistema pasa a tener un TPV Core y varias
> comanderas en la red local ([ADR 0002](0002-core-y-comanderas.md)). El stack de
> esta ADR no cambia: todos los dispositivos ejecutan la misma app.

Dos restricciones del proyecto condicionan el stack desde el principio:

1. **Sin dependencias de terceros para facturación ni pago.** Nada de SumUp ni
   similares. La impresora se habla por ESC/POS puro y el TPV implementa su propio
   SIF/VeriFactu (§6.5).

   > **Matizada por [ADR 0003](0003-cobro-con-tarjeta.md):** cobrar con tarjeta
   > exige siempre una entidad de pago, así que el pago se integra con Comercia y
   > SumUp detrás de `CardPaymentPort`. Se mantiene sin terceros la
   > **facturación**: el ticket y la cadena Veri*Factu los genera siempre nuestro SIF.
2. **Fuente oficial para toda la normativa.** Las fechas de VeriFactu están
   confirmadas contra la AEAT, no de memoria.

## Decisión

| Capa | Elección | Versión |
|---|---|---|
| Gradle | Gradle | 9.5.0 |
| Plugin Android | AGP | 8.13.0 |
| Kotlin | kotlin-android | 2.2.20 |
| Procesamiento de anotaciones | KSP | 2.2.20-2.0.4 |
| Inyección | Hilt | 2.56.2 |
| Interfaz | Jetpack Compose (BOM) | 2025.06.00 |
| Persistencia | Room | 2.7.1 |
| Pruebas | JUnit 4 + Turbine + coroutines-test | — |
| Pruebas de Room y de Android | Robolectric + androidx.test:core | 4.14.1 · 1.6.1 |
| Estado de la interfaz | lifecycle-runtime-compose + lifecycle-viewmodel-ktx | 2.9.1 |
| Servidor y cliente LAN | Ktor (servidor Netty, cliente Android) | 3.2.3 |
| Certificado del Core | BouncyCastle (bcpkix-jdk18on) | 1.80.2 |
| QR | ZXing core · escáner de Google Play Services | 3.5.3 · 16.1.0 |

`minSdk = 26`, `targetSdk = 36`, `compileSdk = 36`, Java 17.

No se usa `hilt-navigation-compose`: la navegación de la fase 1 es un estado en
`MainActivity` y los ViewModels se crean con `vistaModelo`, así que no hace
falta otra dependencia.

## Por qué estas versiones y no las últimas

Esta es la parte que no es obvious, y es la razón de existir este ADR. **Las tres
versiones están fijadas por conflictos reales entre plugins, no por gusto.** Subir
cualquiera de las tres rompe la compilación:

**AGP 8.13.0, no 9.x.** AGP 9 elimina el plugin clásico `kotlin-android` a favor de
un Kotlin integrado, y ese Kotlin integrado **no es compatible con KSP**, que Room y
Hilt necesitan. Es un callejón sin salida: AGP 9 sin KSP, o KSP que no funciona.

**Hilt 2.56.2, no 2.57+.** Las versiones 2.57 en adelante exigen AGP ≥ 9.0. Como
hemos fijado AGP 8.13, la última versión utilizable es 2.56.2. El propio plugin de
Hilt falla con un mensaje explícito si se intenta una combinación imposible.

**Gradle 9.5.0, no 9.6+.** AGP 8.13 usa una API interna de Gradle,
`org.gradle.api.problems.internal.InternalProblems`, que **fue eliminada en Gradle
9.6.0**. Con Gradle ≥ 9.6 la compilación falla al cargar el plugin.

Estas tres restricciones forman un sistema cerrado: **AGP 8.13 es el eje**. Cambiarlo
obliga a revisar las tres. La primera combinación que funciona entre las tres es
AGP 8.13 + Kotlin 2.2.20 + Hilt 2.56.2 sobre Gradle 9.5.0.

> Todas las versiones se han elegido por estar **ya presentes en la caché local** de
> Gradle, de modo que el proyecto compila sin descargas. No es un criterio de
> calidad: es una restricción del entorno de trabajo.

> **Excepción (2026-10-23, fase 3):** Ktor 3.2.3 y ZXing core 3.5.3 no estaban en la
> caché y se descargaron de Maven Central con la autorización del usuario.

## Decisiones que se descartaron

- **AGP 9.x + Kotlin integrado.** Descartado: incompatible con KSP.
- **Hilt 2.60.1 (la última).** Descartado: exige AGP ≥ 9.
- **Gradle 9.7.1.** Descartado: usa la API interna eliminada en 9.6.
- **Microservicios.** Descartado en la §4 del documento de diseño. Un terminal no
  justifica el coste operativo.

## Notas de entorno

### `local.properties`: barras oblicuas, siempre

Este detalle costó horas de depuración y merece quedar escrito. AGP lee
`local.properties` con `java.util.Properties`, que interpreta `\` como carácter de
escape y **los elimina**:

```
escrito:    sdk.dir=C:\Users\yo\AppData\Local\Android\Sdk
leído:      sdk.dir=C:UsersyoAppDataLocalAndroidSdk      ← sin un solo backslash
isAbsolute: false                                            ← deja de ser ruta absoluta
```

AGP entonces lo resuelve contra la raíz del proyecto y `getCanonicalFile()` falla
con un error de Windows desconcertante:

> El nombre de archivo, el nombre de directorio o la sintaxis de la etiqueta del
> volumen no son correctos

**Ese error no dice nada sobre la ruta.** Dice que la ruta que el código ha recibido
no es la que creías haber escrito. La corrección es usar barras oblicuas:

```
sdk.dir=C:/Users/yo/AppData/Local/Android/Sdk
```

`local.properties` está en `.gitignore` porque contiene rutas de la máquina de cada
uno. Android Studio lo regenera solo, pero si se genera a mano, con barras
oblicuas.

### `JAVA_HOME` de esta máquina

El `JAVA_HOME` global apunta a un JBR de Android Studio **dañado** (le falta
`lib/jvm.cfg`). Compilar con él falla de forma poco descriptiva. Mientras no se
arregle, hay que exportar antes de construir:

```bash
export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"
```

## Consecuencias

**A favor**

- Compila sin descargas, con todo en caché.
- Las tres versiones están probadas juntas por esta compilación: 168 pruebas en
  verde al cerrar la fase 1.

**En contra**

- Quedamos por detrás de AGP 9 y de Hilt 2.57+. Cuando Room y KFP dé soporte a la
  actualización, habrá que mover las tres a la vez.

**Cómo saber que este ADR ha caducado**

Si alguien sube AGP, Hilt o Gradle por separado y la compilación falla, la primera
sospecha es este documento. El orden correcto para reintentarlo es: subir Gradle a
9.5.x mientras AGP siga en 8.13, y no tocar nada más hasta que Room tenga una
versión con KSP2 compatible con el Kotlin integrado de AGP 9.

## Verificación

```bash
./gradlew :app:testDebugUnitTest
```