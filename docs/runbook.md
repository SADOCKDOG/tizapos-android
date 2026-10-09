# Runbook

Qué hacer **cuando algo falla en el bar**, a las 21:30 de un viernes y con gente
esperando.

## Antes de nada

> **El bar sigue vendiendo.** Ninguna avería de este TPV impide cobrar en
> efectivo. Lo que falla es la comodidad, la copia o el informe. Si alguien está
> panicked, que siga cobrando y que se mire después.

---

## La impresora no imprime

### Diagnóstico

1. **Imprimir de prueba** desde Configuración. Dice la IP, el estado y la versión.
2. Desde la tablet, probar la conexión a `IP:puerto 9100`.

### Causas y qué hacer

| Síntoma | Causa probable | Solución |
|---|---|---|
| No responde el 9100 | Impresora apagada o fuera de red | Comprobar que tiene luz y que está en la misma red |
| Responde pero sale en blanco | Sin papel, o papel mal puesto | Poner papel, abrir y cerrar la tapa |
| Sale `Ã±` en vez de `ñ` | Codificación | **Debe ser CP437.** UTF-8 rompe los acentos |
| Imprime y se corta a medias | Papel gastado | Cambiar el rollo |
| Corta pero el cajón no abre | El cajón no está conectado a la impresora | El RJ-11 va del cajón a la impresora, no a la tablet |
| Va a medias y se para | Conexión intermitente | Verificar IP fija y que no cambie de IP por DHCP |

### Reintentos

3 intentos: 0 s, 2 s, 5 s. Después la venta se conserva y el ticket queda
**pendiente de reimpresión**. Se reimprime desde el menú de tickets.

---

## El cajón no abre

- **El cajón no tiene electrónica propia.** Es electromecánico y se acciona con
  un pulso de 24 V desde la impresora.
- Por eso **no hay conexión directa tablet-cajón**. Si el ticket sale bien y el
  cajón no, el problema es físico: el RJ-11 mal enchufado, o el cajón atascado
  con una moneda.
- Comando: `ESC p 0 25 250` = `0x1B 0x70 0x00 0x19 0xFA`.

---

## No hay conexión a internet

**No es una avería. Es el diseño.**

| Qué sigue funcionando | Qué deja de funcionar |
|---|---|
| Cobrar | Informes en la nube |
| Imprimir tickets | Envío del parte diario |
| Escaneo de códigos | Respaldo remoto |
| Arqueo de caja | La copia consolidada |

La app sigue vendiendo y la cola de sincronización crece. Cuando vuelve la
conexión, sube sola.

**Aviso al responsable:** 50 ventas pendientes durante más de una hora.

---

## La app se ha cerrado sola

Causas habituales:

| Causa | Cómo se comprueba |
|---|---|
| Batería agotada | Nivel de carga al llegar la tarde |
| Falta de memoria | Cerrar otras apps |
| Un fallo real | Ver los logs |

**Prevención:** bloqueo de pantalla con espera larga y aviso de carga. Una tablet
que se apaga a mitad del servicio es la avería más cara.

---

## Los descuadres de caja no cuadran

Esto **no es un fallo del sistema**: es información. Un descuadre es lo que el
arqueo sirve para detectar.

| Causa habitual | Cómo se comprueba |
|---|---|
| Entrada de dinero sin anotar | Revisar entradas y salidas del turno |
| Venta anulada ya cobrada | Revisar anulaciones del turno |
| Cambio mal dado | Revisar ventas en efectivo con `cash_given` sospechoso |
| Propinas tratadas como venta | Revisar tickets de las últimas horas |

El descuadre se guarda y se puede consultar después. No se borra.

---

## Error «la base de datos no se puede abrir»

**Esto es grave. No reinstalar la app.**

| Qué hacer | Por qué |
|---|---|
| **No** reinstalar | Se perderían las ventas sin sincronizar y la cadena fiscal |
| No borrar datos de la app | Igual que arriba |
| Copiar la base de datos a un sitio seguro | Preservar las ventas pendientes |
| Reiniciar la tablet | Solo **después** de copiar |
| Contactar | Con la copia ya se puede reconstruir |

Causa típica: se desplegó una versión con una migración que falta. Por eso el
proyecto **no usa `fallbackToDestructiveMigration()`**: sin él, Room falla al
abrir en vez de borrar los datos. Ver [Modelo de datos](modelo-datos.md).

---

## Un código QR no se lee

| Síntoma | Causa | Solución |
|---|---|---|
| No suena | Sonido desactivado | Activarlo en Configuración |
| Suena dos veces | El antirrebote está en 1,5 s | Normal si se pasa rápido |
| Suena y no añade | Código no está en el catálogo | Darlo de alta en Inventario |
| Suena por el producto equivocado | Se ha escaneado el producto de al lado | Alejar la cámara |

La cámara usa **ML Kit bundled**: funciona sin internet y sin Google Play
Services.

---

## Desinstalar y reinstalar

**Solo con autorización explícita.** Antes:

- [ ] La cola de sincronización está vacía
- [ ] El turno de caja está cerrado
- [ ] La base de datos está copiada

Desinstalar borra la base de datos local, y con ella las ventas que no hayan
llegado al servidor y toda la cadena fiscal local.

---

## Contacto

| Situación | Dónde |
|---|---|
| Un dato está mal | Se corrige en la app, con su registro de auditoría |
| Fallo repetido | Logcat + copia de la base de datos |
| Pregunta fiscal | Asesor fiscal. Ver [Legal](legal.md) |

Para cualquier informe, la información útil es: **versión de la app**, modelo de
la tablet, y **una descripción de qué se esperaba y qué pasó**. No hace falta el
`logcat` salvo que se pida expresamente.

---

Ver [Hardware](hardware.md) para los dispositivos y [Desarrollo](desarrollo.md)
para el entorno.