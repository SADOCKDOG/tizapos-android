#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Crea la clave de la carta en la web.

Son 28 caracteres: 26 al azar (130 bits) y 2 de comprobación, que detectan un error al teclearla. Se enseña una sola
vez, para copiarla en el papel del dueño y teclearla en la tablet, y no se guarda en ningún sitio salvo en el
clave.php que se pida.

Uso:
    python web/herramientas/clave.py                                 # solo la enseña
    python web/herramientas/clave.py --escribir web/carta/clave.php  # y además escribe el fichero del servidor
"""
import argparse
import hashlib
import os
import secrets
import sys

ALFABETO = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
AL_AZAR = 26
LARGO = 28


def comprobacion(al_azar):
    """Los 10 primeros bits de SHA-256 de los 26 caracteres en ASCII, en dos grupos de 5 bits."""
    resumen = hashlib.sha256(al_azar.encode("ascii")).digest()
    bits = int.from_bytes(resumen[:2], "big") >> 6
    return ALFABETO[bits >> 5] + ALFABETO[bits & 31]


def crear():
    al_azar = "".join(secrets.choice(ALFABETO) for _ in range(AL_AZAR))
    return al_azar + comprobacion(al_azar)


def clave_bien(clave):
    return (
        len(clave) == LARGO
        and all(c in ALFABETO for c in clave)
        and clave[AL_AZAR:] == comprobacion(clave[:AL_AZAR])
    )


def en_grupos(clave):
    return " ".join(clave[i:i + 4] for i in range(0, LARGO, 4))


def escribir(clave, ruta):
    """Crea clave.php. Falla si ya existe: pisarla dejaría a la caja sin poder enviar."""
    descriptor = os.open(ruta, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    with open(descriptor, "w", encoding="ascii", newline="\n") as f:
        # Abierto desde fuera sale en blanco, y así tampoco dice la versión de PHP.
        f.write("<?php\n\nheader_remove('X-Powered-By');\n\nreturn '%s';\n" % clave)


def main():
    p = argparse.ArgumentParser(description="Crea la clave de la carta en la web.")
    p.add_argument("--escribir", metavar="RUTA", help="además, crea ahí el clave.php del servidor")
    args = p.parse_args()

    clave = crear()
    if args.escribir:
        try:
            escribir(clave, args.escribir)
        except FileExistsError:
            print("Ya existe %s. Bórralo antes si de verdad quieres cambiar la clave." % args.escribir, file=sys.stderr)
            return 1
        except OSError as e:
            print("No se puede escribir %s: %s" % (args.escribir, e.strerror), file=sys.stderr)
            return 1
    print(en_grupos(clave))
    return 0


if __name__ == "__main__":
    sys.exit(main())
