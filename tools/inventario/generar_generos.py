#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Genera `generos.json` (lo que lee la tablet) desde la base del titular.

Lee la base en solo lectura (tabla `productos_stock`: `id`, `nombre`, `unidad`),
aplica la revisión y escribe el fichero. Solo biblioteca estándar.

Uso (§5.4 de la especificación de la carga de géneros):
    python -I tools/inventario/generar_generos.py <base> <revision.json> <generos.json>

Revisión (JSON, las tres claves son opcionales; los ids son los de la base):
    {
      "excluir": ["id", ...],                       géneros que no salen
      "unir":    {"id_que_queda": ["id_que_desaparece", ...]},
      "unidad":  {"id": "UD" | "KG" | "L"}          unidad nueva
    }

Salida: {"version": 1, "generos": [{"nombre": "...", "unidad": "UD|KG|L"}, ...]}
en UTF-8 sin BOM, con LF y en el orden de la base. Los datos del bar viven
solo en PRIVATE/, nunca en git.
"""
import json
import sqlite3
import sys
from pathlib import Path

UNIDADES = ("UD", "KG", "L")


class ErrorRevision(Exception):
    """La revisión o el resultado no son válidos; el mensaje dice por qué."""


def _abrir_solo_lectura(base):
    ruta = Path(base).resolve()
    return sqlite3.connect(f"{ruta.as_uri()}?mode=ro", uri=True)


def generar(base, revision):
    con = _abrir_solo_lectura(base)
    try:
        filas = con.execute(
            "SELECT id, nombre, unidad FROM productos_stock ORDER BY rowid"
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

    generos = []
    vistos = {}
    for id_, nombre, unidad in filas:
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
        generos.append({"nombre": nombre, "unidad": unidad})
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
        {"version": 1, "generos": generos}, ensure_ascii=False, indent=2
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
