#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Comprueba que todos los enlaces internos de los .md apuntan a algo que existe.

Un enlace roto en un README es la forma mas barata de perder a alguien: el
documento esta, pero nadie lo encuentra.

Uso:
    python tools/check_enlaces.py
"""
import io
import os
import re
import sys

RAIZ = "."

# Enlace markdown: [texto](destino)
PATRON = re.compile(r"\[([^\]]*)\]\(([^)]+)\)")


def main():
    md = []
    for dirpath, dirnames, filenames in os.walk(RAIZ):
        dirnames[:] = [
            d for d in dirnames if d not in (".git", "build", ".gradle", ".kotlin")
        ]
        for nombre in filenames:
            if nombre.endswith(".md"):
                md.append(os.path.join(dirpath, nombre))

    rotos = 0
    total = 0
    for ruta in sorted(md):
        base = os.path.dirname(ruta)
        texto = io.open(ruta, encoding="utf-8").read()
        for texto_enlace, destino in PATRON.findall(texto):
            destino = destino.strip()
            if destino.startswith(("http://", "https://", "#", "mailto:")):
                continue
            total += 1
            limpio = destino.split("#")[0]
            if not limpio:
                continue
            resuelto = os.path.normpath(os.path.join(base, limpio))
            if not os.path.exists(resuelto):
                rotos += 1
                print("%s -> %s" % (ruta, destino))

    print("\n%d enlace(s) interno(s) en %d fichero(s), %d roto(s)."
          % (total, len(md), rotos))
    return 1 if rotos else 0


if __name__ == "__main__":
    sys.exit(main())