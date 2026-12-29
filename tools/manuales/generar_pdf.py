#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Pasa a PDF los manuales de docs/manuales. Necesita `pip install markdown` y Edge o Chrome.

    python tools/manuales/generar_pdf.py            # todos
    python tools/manuales/generar_pdf.py camareros  # uno

Cada manual es un .md con cabecera `título:`, `para:` y `versión:` entre líneas `---`. Falla si falta una imagen o si un
enlace no lleva a un apartado del mismo manual: en papel no se puede seguir un enlace a otro fichero.
"""
import html
import re
import subprocess
import sys
import tempfile
from pathlib import Path

import markdown

RAIZ = Path(__file__).resolve().parents[2] / "docs" / "manuales"
ESTILO = Path(__file__).with_name("estilo.css")
NAVEGADORES = [
    r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
    r"C:\Program Files\Google\Chrome\Application\chrome.exe",
]


def ancla(texto, _sep="-"):
    """Igual que GitHub: minúsculas, sin signos y con guiones."""
    return re.sub(r"\s", "-", re.sub(r"[^\w\s-]", "", texto.strip().lower()))


def leer(fichero):
    texto = fichero.read_text(encoding="utf-8")
    _, cabecera, cuerpo = texto.split("---\n", 2)
    return dict(l.split(": ", 1) for l in cabecera.strip().splitlines()), cuerpo


def errores_de(cuerpo_html):
    ids = set(re.findall(r'\bid="([^"]+)"', cuerpo_html))
    for src in re.findall(r'<img[^>]*src="([^"]+)"', cuerpo_html):
        if not (RAIZ / src).is_file():
            yield f"falta la imagen {src}"
    for destino in re.findall(r'<a[^>]*href="([^"]+)"', cuerpo_html):
        destino = html.unescape(destino)
        if destino.startswith("#"):
            if destino[1:] not in ids:
                yield f"el enlace {destino} no lleva a ningún apartado"
        elif not destino.startswith("http"):
            yield f"el enlace {destino} sale del manual"


def clase(nombre):
    """Las del móvil, estrechas; las de pantalla completa, a todo el ancho; las ventanas, más pequeñas."""
    if nombre.startswith("movil-"):
        return "movil"
    ancho = int.from_bytes((RAIZ / "img" / nombre).read_bytes()[16:20], "big") if (RAIZ / "img" / nombre).is_file() else 0
    return "pantalla" if ancho >= 1400 else ""


def generar(fichero):
    datos, cuerpo = leer(fichero)
    md = markdown.Markdown(
        tab_length=3,  # las listas dentro de otras van con tres espacios
        extensions=["tables", "toc", "fenced_code", "sane_lists"],
        extension_configs={"toc": {"slugify": ancla}},
    )
    contenido = md.convert(cuerpo)
    # Una imagen sola en su párrafo es una figura con su pie.
    contenido = re.sub(
        r'<p><img alt="([^"]*)" src="(img/([^"]+))" ?/?></p>',
        lambda m: f'<figure class="{clase(m[3])}"><img alt="{m[1]}" src="{m[2]}">'
                  f"<figcaption>{m[1]}</figcaption></figure>",
        contenido,
    )
    fallos = list(errores_de(contenido))
    if fallos:
        raise SystemExit(f"{fichero.name}: " + "; ".join(fallos))
    indice = "".join(
        f'<li><a href="#{t["id"]}">{re.sub(r"^\d+\. ", "", t["name"])}</a></li>'
        for t in md.toc_tokens if t["level"] == 2
    )
    pagina = f"""<!doctype html><html lang="es"><head><meta charset="utf-8"><title>{datos['título']}</title>
<base href="{RAIZ.as_uri()}/"><style>{ESTILO.read_text(encoding='utf-8')}</style></head><body>
<section class="portada"><h1>{datos['título']}</h1><p class="para">{datos['para']}</p>
<p class="pie">Bar La Terraza · versión {datos['versión']} de la app</p></section>
<section class="indice"><h1>Contenido</h1><ol>{indice}</ol></section>{contenido}</body></html>"""
    # Los enlaces internos necesitan la propia página, no la base.
    pagina = pagina.replace(f'<base href="{RAIZ.as_uri()}/">', "").replace('src="img/', f'src="{RAIZ.as_uri()}/img/')
    navegador = next((n for n in NAVEGADORES if Path(n).is_file()), None)
    if navegador is None:
        raise SystemExit("No encuentro Edge ni Chrome")
    pdf = RAIZ / "pdf" / f"{fichero.stem}.pdf"
    pdf.parent.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as tmp:
        origen = Path(tmp) / "manual.html"
        origen.write_text(pagina, encoding="utf-8")
        nuevo = Path(tmp) / "manual.pdf"
        subprocess.run(
            [navegador, "--headless=new", "--disable-gpu", "--no-first-run", f"--user-data-dir={tmp}/perfil",
             "--no-pdf-header-footer", f"--print-to-pdf={nuevo}", origen.as_uri()],
            check=True, capture_output=True, timeout=120,
        )
        if not nuevo.is_file():
            raise SystemExit(f"{fichero.name}: el navegador no ha creado el PDF")
        pdf.write_bytes(nuevo.read_bytes())
    print(f"{pdf.relative_to(RAIZ.parents[1])}: {pdf.stat().st_size // 1024} KB")


if __name__ == "__main__":
    nombres = sys.argv[1:] or sorted(f.stem for f in RAIZ.glob("*.md") if f.stem != "README")
    for nombre in nombres:
        generar(RAIZ / f"{nombre}.md")
