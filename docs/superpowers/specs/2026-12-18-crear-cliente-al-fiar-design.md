# Fiado: crear el cliente al cobrar «A cuenta»

Fecha: 2026-12-18. Estado: acordado con el titular ese día. Sigue a
[cliente en la barra, detalle e impresión](2026-12-17-fiado-cliente-barra-design.md).

## Problema

Al cobrar «A cuenta» solo se puede elegir un cliente ya dado de alta. Si no existe, la tablet dice que hay que darlo de
alta en Gestión, y en plena barra eso obliga a dejar el cobro a medias.

## Qué se hace

- En el diálogo «¿Cobrar a cuenta?», el botón **«Crear cliente»** abre un campo con el nombre. Si la cuenta es de barra,
  viene escrito con su nombre; se puede cambiar.
- Al crearlo queda **elegido**; el cobro sigue pidiendo su confirmación, como siempre.
- Está siempre, haya clientes o no. Sin ninguno, el aviso ya no manda a Gestión: ofrece crearlo.
- **Quién:** el encargado, sin más; un camarero, con el **PIN del encargado** en ese momento. Es un permiso nuevo,
  `ALTA_CLIENTE` (encargado sí, camarero con PIN), como `RESOLVER_COBRO_TARJETA`.
- Las mismas reglas que el alta de Gestión: nombre obligatorio, sin repetir (sin distinguir mayúsculas, aunque la ficha
  esté de baja). Solo el nombre: el apodo se pone después en Gestión › Clientes.
- En el Registro queda «Cliente dado de alta», solo con el id, y `autorizadoPor` si lo autorizó el PIN del encargado.

## Fuera

| Qué | Por qué |
|---|---|
| Crear el cliente desde «Nueva cuenta de barra» | No hace falta: al cobrar «A cuenta» ya viene el nombre de la cuenta |
| Apodo al crear | Se añade en Gestión; aquí estorba |
| Comanderas | No cobran «A cuenta» |

Sin cambios en el esquema de la base.

## Pruebas

- Permiso: el camarero necesita PIN; el encargado no.
- Caso de uso: encargado sin PIN; camarero sin PIN (no crea), con PIN malo (no crea) y con PIN bueno (crea y queda
  `autorizadoPor`); nombre vacío o repetido se rechaza.
- Diálogo: crear deja al cliente elegido; sin PIN lo pide; el nombre de la barra viene escrito.
