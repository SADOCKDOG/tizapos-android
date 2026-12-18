#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Genera `generos.json` (lo que lee la tablet) desde la base del titular.

Lee la base en solo lectura (tablas `productos_stock`: `id`, `nombre`, `categoria`,
`unidad`; y `escandallos`: `producto_stock_id`, `estado_cantidad`), aplica la
revisión y escribe el fichero. Solo biblioteca estándar.

Uso (§5.4 de la especificación de la carga de géneros, §5.1 de la de clasificación):
    python -I tools/inventario/generar_generos.py <base> <revision.json> <generos.json>

Revisión (JSON, todas las claves son opcionales; los ids son los de la base):
    {
      "excluir":  ["id", ...],                       géneros que no salen
      "unir":     {"id_que_queda": ["id_que_desaparece", ...]},
      "unidad":   {"id": "UD" | "KG" | "L"},         unidad nueva
      "familias": {"id": "<una de las 15 familias>"},  fuerza la familia
      "tipos":    {"id": "MATERIA_PRIMA" | "ELABORACION_PROPIA" | "MERCANCIA"}
    }

Clasificación:
  - La familia sale de `categoria` con el mapa de consolidación (las 15 familias
    de la tablet): `Aperitivos y destilados` -> `Licores y destilados`,
    `Aperitivos` -> `Aperitivos y snacks`, `Barra` -> `Consumibles y limpieza` y
    `Postres` por el nombre del género (cobertura -> `Despensa y salsas`; gofre o
    helado -> `Congelados y elaborados`; otro, error). Una categoría sin
    traducción es un error que la nombra, salvo que la revisión fije la familia.
  - El tipo es MERCANCIA si el género y los que se unen a él tienen, juntos, algún
    escandallo y TODOS son «Una unidad por venta»; si no, MATERIA_PRIMA. Nunca
    sale ELABORACION_PROPIA (solo con `tipos`).
  - La ubicación es la de su familia por defecto.

Salida: {"version": 2, "generos": [{"nombre": "...", "unidad": "UD|KG|L",
"familia": "...", "tipo": "...", "ubicacion": "..."}, ...]} en UTF-8 sin BOM, con
LF y en el orden de la base. Los datos del bar viven solo en PRIVATE/, nunca en git.
"""
import json
import sqlite3
import sys
from pathlib import Path

UNIDADES = ("UD", "KG", "L")
TIPOS = ("MATERIA_PRIMA", "ELABORACION_PROPIA", "MERCANCIA")
UNA_UNIDAD = "Una unidad por venta"

# Las 15 familias sembradas en la tablet, con su ubicación por defecto.
UBICACION_DE_FAMILIA = {
    "Cervezas": "Barra",
    "Bebidas sin alcohol": "Barra",
    "Vinos": "Barra",
    "Licores y destilados": "Barra",
    "Cafetería": "Barra",
    "Aperitivos y snacks": "Barra",
    "Carnicería y casquería": "Cámara",
    "Charcutería": "Cámara",
    "Pescadería y marisco": "Cámara",
    "Huerta": "Cámara",
    "Huevos y lácteos": "Cámara",
    "Panadería": "Almacén",
    "Despensa y salsas": "Almacén",
    "Congelados y elaborados": "Congelador",
    "Consumibles y limpieza": "Almacén",
}
FAMILIAS = tuple(UBICACION_DE_FAMILIA)

# Las 16 categorías de la base de trabajo y su familia; `Postres` se reparte por nombre.
FAMILIA_DE_CATEGORIA = {
    **{f: f for f in FAMILIAS if f not in (
        "Aperitivos y snacks", "Licores y destilados", "Consumibles y limpieza")},
    "Aperitivos": "Aperitivos y snacks",
    "Aperitivos y destilados": "Licores y destilados",
    "Barra": "Consumibles y limpieza",
}
POSTRES = "Postres"


class ErrorRevision(Exception):
    """La revisión o el resultado no son válidos; el mensaje dice por qué."""


def _familia_de_postre(nombre):
    minusculas = nombre.lower()
    # Primero «cobertura»: una real se llama «cobertura ... para gofre».
    if "cobertura" in minusculas:
        return "Despensa y salsas"
    if "gofre" in minusculas or "helado" in minusculas:
        return "Congelados y elaborados"
    return None


def _familia(categoria, nombre):
    """La familia de la tablet, o None si la categoría (o el postre) no tiene traducción."""
    categoria = (categoria or "").strip()
    if categoria == POSTRES:
        return _familia_de_postre(nombre)
    return FAMILIA_DE_CATEGORIA.get(categoria)


def _abrir_solo_lectura(base):
    ruta = Path(base).resolve()
    return sqlite3.connect(f"{ruta.as_uri()}?mode=ro", uri=True)


def generar(base, revision):
    con = _abrir_solo_lectura(base)
    try:
        filas = con.execute(
            "SELECT id, nombre, categoria, unidad FROM productos_stock ORDER BY rowid"
        ).fetchall()
        usos = con.execute(
            "SELECT producto_stock_id, estado_cantidad FROM escandallos"
        ).fetchall()
    finally:
        con.close()

    ids = {str(fila[0]) for fila in filas}

    def exigir(id_):
        if str(id_) not in ids:
            raise ErrorRevision(f"La revisión nombra un id que no está en la base: {id_}")

    excluir = {str(i) for i in revision.get("excluir", [])}
    unir = revision.get("unir", {})
    cambios = revision.get("unidad", {})
    familias = revision.get("familias", {})
    tipos = revision.get("tipos", {})

    for id_ in excluir:
        exigir(id_)
    desaparecen = set()
    for queda, otros in unir.items():
        exigir(queda)
        for otro in otros:
            exigir(otro)
            desaparecen.add(str(otro))
    for id_ in cambios:
        exigir(id_)
    for id_, familia in familias.items():
        exigir(id_)
        if familia not in UBICACION_DE_FAMILIA:
            raise ErrorRevision(
                f"Familia no válida para {id_}: «{familia}»; debe ser una de las 15 familias"
            )
    for id_, tipo in tipos.items():
        exigir(id_)
        if tipo not in TIPOS:
            raise ErrorRevision(
                f"Tipo no válido para {id_}: {tipo!r}; debe ser {', '.join(TIPOS)}"
            )

    # Un género es mercancía si tiene al menos un uso y TODOS son «Una unidad por venta». Al unir, los usos del que
    # queda y los de los unidos se cuentan juntos.
    usado = {}
    for producto, estado in usos:
        usado.setdefault(str(producto), []).append(estado)

    def es_mercancia(*productos):
        estados = [e for p in productos for e in usado.get(str(p), [])]
        return bool(estados) and all(e == UNA_UNIDAD for e in estados)

    mercancia = {id_ for id_ in ids if es_mercancia(id_)}
    for queda, otros in unir.items():
        if es_mercancia(queda, *otros):
            mercancia.add(str(queda))
        else:
            mercancia.discard(str(queda))

    generos = []
    vistos = {}
    problemas = []
    for id_, nombre, categoria, unidad in filas:
        id_ = str(id_)
        if id_ in excluir or id_ in desaparecen:
            continue
        nombre = (nombre or "").strip()
        unidad = cambios.get(id_, unidad)
        if not nombre:
            raise ErrorRevision(f"El género {id_} no tiene nombre")
        if unidad not in UNIDADES:
            raise ErrorRevision(
                f"Unidad no válida para «{nombre}» ({id_}): {unidad!r}; "
                f"debe ser {', '.join(UNIDADES)}"
            )
        clave = nombre.lower()
        if clave in vistos:
            raise ErrorRevision(
                f"Nombre repetido tras la revisión: «{nombre}» ({vistos[clave]} y {id_})"
            )
        vistos[clave] = id_
        familia = familias.get(id_) or _familia(categoria, nombre)
        if familia is None:
            if (categoria or "").strip() == POSTRES:
                problemas.append(
                    f"«{nombre}» ({id_}) está en Postres y no es cobertura, gofre ni helado"
                )
            else:
                problemas.append(
                    f"«{nombre}» ({id_}): categoría sin traducción «{categoria}»"
                )
            continue
        tipo = tipos.get(id_) or ("MERCANCIA" if id_ in mercancia else "MATERIA_PRIMA")
        generos.append(
            {
                "nombre": nombre,
                "unidad": unidad,
                "familia": familia,
                "tipo": tipo,
                "ubicacion": UBICACION_DE_FAMILIA[familia],
            }
        )
    if problemas:
        raise ErrorRevision(
            "No se puede decidir la familia (usa «familias» en la revisión): "
            + "; ".join(problemas)
        )
    return generos


def _plural(n, singular, plural):
    return f"{n} {singular if n == 1 else plural}"


def main(argv):
    if len(argv) != 3:
        print("Uso: generar_generos.py <base> <revision.json> <generos.json>")
        return 2
    base, ruta_revision, salida = argv
    try:
        with open(ruta_revision, "r", encoding="utf-8") as f:
            revision = json.load(f)
        generos = generar(base, revision)
    except ErrorRevision as e:
        print(f"Error: {e}")
        return 1

    contenido = json.dumps(
        {"version": 2, "generos": generos}, ensure_ascii=False, indent=2
    )
    with open(salida, "w", encoding="utf-8", newline="\n") as f:
        f.write(contenido + "\n")

    excluidos = len({str(i) for i in revision.get("excluir", [])})
    unidos = len({str(o) for otros in revision.get("unir", {}).values() for o in otros})
    print(
        f"{_plural(len(generos), 'género sale', 'géneros salen')}; "
        f"{_plural(excluidos, 'excluido', 'excluidos')}; "
        f"{_plural(unidos, 'unido', 'unidos')}."
    )
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
