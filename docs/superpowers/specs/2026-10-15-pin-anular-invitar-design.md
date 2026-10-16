# PIN del encargado al anular e invitar

Fecha: 2026-10-15. Cierra parte de la [decisión 8](../../planificacion.md#decisiones-abiertas)
(roles): adelanta a la fase 1 la autorización del encargado para anular lo ya
enviado e invitar.

## Problema

Hoy cualquier camarero anula una línea que ya salió a cocina, anula una cuenta
entera o invita sin que nadie lo autorice. Solo queda el motivo en el Registro.
Es la puerta más fácil para que se pierda dinero o género.

## Qué se hace

- **Anular una línea** pide el PIN del encargado si la línea está En espera,
  Marchada o Servida. Una línea Sin enviar se anula como ahora, solo con motivo.
- **Invitar** pide siempre el PIN.
- **Anular la cuenta** pide el PIN si alguna línea viva no está Sin enviar.
- El PIN se pide cada vez, aunque la sesión de Gestión esté abierta, y
  comprobarlo **no** abre la sesión de Gestión.

En `DialogoAnular` y `DialogoInvitar` aparece el campo «PIN del encargado»
(teclado numérico, oculto, 6 cifras como mucho) solo cuando hace falta. El botón
no se activa hasta que hay 4 cifras.

- Con el PIN incorrecto el diálogo **no se cierra**: el error sale bajo el campo,
  el PIN se vacía y se conservan el motivo y la nota.
- Con el PIN bloqueado sale el tiempo que falta.
- Sin PIN creado: «Crea antes el PIN del encargado en Gestión».
- Cualquier otro error cierra el diálogo y sale como mensaje, como hasta ahora.

## Reglas

- `AnularLinea`, `Invitar` y `AnularCuenta` reciben `pin: String?`.
- Si llega un PIN, se comprueba **antes** de tocar la cuenta y fuera de la
  transacción, para que el fallo quede en la auditoría aunque el caso falle.
- Dentro de `editor.editar`, con la cuenta real, el caso decide si hacía falta.
  Si hacía falta y no se comprobó, lanza `ErrorCuenta.PinNecesario`. Así una
  línea que pasa de Sin enviar a enviada mientras el diálogo está abierto no se
  anula sin PIN.
- La comprobación es la misma que la de Gestión (`verificar` en `Pin.kt`): el
  mismo contador de fallos, el mismo bloqueo y el mismo cerrojo. La hace un caso
  nuevo, `AutorizarEncargado`, que no llama a `sesion.abrir()`.
- Sin PIN creado, `AutorizarEncargado` lanza `ErrorCuenta.PinSinCrear` sin
  contar un fallo.
- Cuándo hace falta lo dicen dos funciones de `application/cuenta`, que también
  usa la pantalla para enseñar el campo: `pideEncargado(linea)` y
  `Cuenta.anularPideEncargado()`.

## Registro

- El actor sigue siendo el camarero.
- Los eventos `LINEA_ANULADA`, `INVITACION` y `CUENTA_ANULADA` añaden
  `autorizadoPor = emp-encargado` cuando se comprobó el PIN, y el Registro lo lee
  como «Autorizó: encargado».
- El PIN nunca va a la auditoría. Los fallos quedan como `PIN_FALLIDO`, igual
  que al entrar en Gestión.
- En la fase 4 `autorizadoPor` será el empleado con nombre.

## Fuera de alcance

El cajón y el cierre de caja (fase 4). La comandera (fase 3).

## Pruebas

- Casos de uso con los fakes:
  - una línea Sin enviar se anula sin PIN y una enviada no;
  - invitar siempre lo pide;
  - anular la cuenta lo pide solo si hay algo enviado;
  - el PIN incorrecto no anula y deja `PIN_FALLIDO`;
  - el PIN bloqueado y la falta de PIN creado;
  - la línea que se envía entre la lectura y la anulación;
  - `autorizadoPor` en los tres eventos y la sesión de Gestión sigue cerrada.
- El texto «Autorizó: encargado» en el Registro.
- El ViewModel: el error de PIN no cierra el diálogo y el resto sí.
- Prueba en la tablet con la app debug, en una mesa de debug.
