# Pases en Gestión

Fecha: 2026-10-15. Cierra la [decisión abierta 6](../../planificacion.md#decisiones-abiertas)
(pases por defecto) y deja la política de marcha de la decisión 7 en un ajuste
de cada pase.

## Problema

Los pases (Entrantes, Principales, Postres…) salen de `carta-sala.json` solo
en el primer arranque de release. Gestión no los edita, en contra de la regla
de que las listas cerradas se gestionan en Gestión y se referencian por id.

## Qué se hace

En **Gestión › Carta**, un botón **Pases** junto a «Formatos» abre un diálogo
con la lista ordenada. Cada pase enseña su nombre y un interruptor «Sale al
enviar», y se puede renombrar, subir, bajar, dar de baja y recuperar. Abajo,
«Nuevo pase».

## Datos

- Base `version = 6`: `courses` gana `is_active INTEGER NOT NULL DEFAULT 1`
  (`MIGRACION_5_6`, probada en `MigracionTest`). Nada se borra.
- `hold_warning_minutes` no se toca aquí: es la parte de la decisión 7 que quedaba,
  hecha después como «Avisar tras … min» en este mismo diálogo.
- `Pase` gana `activo: Boolean = true`.
- La vista de Gestión observa `courses` con un `Flow`; antes los leía una vez.

## Reglas

- **Nombre:** obligatorio, 30 letras como mucho y distinto de los demás pases
  activos, comparado con `normalizar` (sin tildes ni mayúsculas).
- **Baja bloqueada** si:
  - algún plato activo lo tiene como pase;
  - alguna cuenta abierta tiene líneas de ese pase PENDIENTE o EN_ESPERA:
    hay que marcharlas, enviarlas, anularlas o cobrar antes;
  - es el último pase activo.
- **Recuperar** se bloquea solo si otro pase activo tiene el mismo nombre.
- **Ficha del plato:** solo ofrece los pases activos, más el suyo si está de
  baja. Guardar un plato con un pase de baja da error en el campo.
- **Recuperar un plato** con su pase de baja se bloquea, como con la familia o
  el formato.
- **«Sale al enviar»** vale para lo que se envíe desde ese momento; lo que ya
  está EN_ESPERA se marcha a mano.
- **Renombrar** cambia el nombre que se ve en las cuentas abiertas: las líneas
  guardan el id del pase. El ticket no imprime el pase.
- Enviar y marchar siguen leyendo todos los pases, también los de baja.
- Guardar un pase sin cambios no escribe ni audita.

## Registro

Eventos `PASE_CREADO`, `PASE_CAMBIADO`, `PASE_MOVIDO`, `PASE_BAJA` y
`PASE_RECUPERADO`, con `TipoEntidad.PASE`, leídos como «Pase nuevo», «Pase
cambiado», «Pase movido», «Pase dado de baja» y «Pase recuperado». El antes y el
después solo enseñan lo que cambió: «Nombre: …», «Sale al enviar: Sí/No».
Solo el encargado.

## Fuera de alcance

Editar los puestos. El aviso por tiempo en espera se añadió después (decisión 7).

## Pruebas

Validación y bloqueos en el dominio; los casos de uso con los fakes; textos del
Registro; `MigracionTest` de 5 a 6; prueba en la tablet con la app debug.
