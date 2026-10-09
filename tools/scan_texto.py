#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Escaner de corrupcion de texto para LA_TERRAZA.

He escrito el texto en castellano en varios sitios a lo largo del proyecto y se
me han colado caracteres de otros alfabetos (CJK sobre todo) y palabras pegadas
("queorigina", "sinred"). Este script detecta los dos casos.

No es un linter de estilo: solo busca texto que NO deberia existir en un
documento en castellano, o en un fichero Kotlin.

Uso:
    python tools/scan_texto.py            # escanea todo
    python tools/scan_texto.py docs       # escanea un arbol de directorio
"""
import os
import re
import sys

# Caracteres que SI son legítimos en castellano / en código / en los diagramas.
PERMITIDOS = set(
    "áéíóúüñÁÉÍÓÚÜÑ"
    "€·«»—–…¡¿°"
    "→←↑↓↔─│┌┐└┘├┤┬┴┼═║╔╗╚╝▀▄█"
    "“”‘’‚„"
    "×÷±≈≠≤≥∞√∑"
    # Diagramas: flechas de flujo y referencias a secciones del diseño.
    "▲▼►◄↣▸▪▫"
    # Signos que aparecen en la prosa: referencias (§), avisos y marcas de estado.
    "§¶†‡•‣"
    "⚠✓✔✗✘✅❌⚙⏱🔒"
    # Signo menos tipográfico en fórmulas de IVA.
    "−"
    # Ordinal masculino: "1º", "2º".
    "ºª"
    # Doble barra vertical: concatenación en el esquema de la cadena de hash.
    "‖"
    # 'Ã' y '±' juntos son el ejemplo intencionado de mojibake CP437/UTF-8.
    "ÃÂ"
    # Selector de emoji y otros marcadores de variación.
    "️‍"
)

# Rangos de alfabetos que no deben aparecer en un TPV en castellano.
SOSPECHOSOS = [
    (0x3000, 0x303F, "CJK: puntuacion"),
    (0x3040, 0x30FF, "CJK: hiragana/katakana"),
    (0x3400, 0x4DBF, "CJK: extension A"),
    (0x4E00, 0x9FFF, "CJK: ideogramas"),
    (0xF900, 0xFAFF, "CJK: compatibilidad"),
    (0xFF00, 0xFFEF, "CJK: ancho completo"),
    (0x0400, 0x04FF, "Cirílico"),
    (0x0600, 0x06FF, "Árabe"),
    (0x3040, 0x309F, "Kana"),
    (0xAC00, 0xD7AF, "Coreano"),
    (0x0590, 0x05FF, "Hebreo"),
    (0x0370, 0x03FF, "Griego"),
]

EXT = (".md", ".kt", ".kts", ".json", ".toml", ".properties", ".yml", ".yaml")

# Palabras castsdas que se han colado antes. Se comprueban literalmente.
COLADAS = [
    "de为数",
    "de枚举",
    "美国",
    "第一次",
    "queRigina",
    "esicycle",
    "unicycle",
    "cuestanLatencia",
    "buydan",
    "extrava",
    "sinred",
]


def sospecha_rango(cp: int):
    for ini, fin, nombre in SOSPECHOSOS:
        if ini <= cp <= fin:
            return nombre
    return None


def escanea(ruta: str):
    problemas = []
    with open(ruta, encoding="utf-8") as f:
        lineas = f.readlines()

    for n, linea in enumerate(lineas, 1):
        for col, ch in enumerate(linea, 1):
            cp = ord(ch)
            nombre = sospecha_rango(cp)
            if nombre:
                problemas.append(
                    (n, "%s en col %d: %r (U+%04X)" % (nombre, col, ch, cp))
                )
            elif cp > 127 and ch not in PERMITIDOS:
                problemas.append(
                    (n, "carácter no permitido en col %d: %r (U+%04X)" % (col, ch, cp))
                )

        for colada in COLADAS:
            if colada in linea:
                problemas.append((n, "palabra pegada: %r" % colada))

    return problemas


def main():
    raiz = sys.argv[1] if len(sys.argv) > 1 else "."
    if os.path.isfile(raiz):
        archivos = [raiz]
    else:
        archivos = []
        for dirpath, dirnames, filenames in os.walk(raiz):
            dirnames[:] = [
                d for d in dirnames if d not in (".git", "build", ".gradle", ".kotlin")
            ]
            for nombre in filenames:
                if nombre.endswith(EXT):
                    archivos.append(os.path.join(dirpath, nombre))

    total = 0
    for ruta in sorted(archivos):
        problemas = escanea(ruta)
        if problemas:
            total += len(problemas)
            print("\n%s" % ruta)
            for n, texto in problemas:
                print("  linea %d: %s" % (n, texto))

    print("\n%d fichero(s) revisados, %d problema(s)." % (len(archivos), total))
    return 1 if total else 0


if __name__ == "__main__":
    sys.exit(main())