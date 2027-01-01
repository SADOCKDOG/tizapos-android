#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Genera la web de un bar: portada, carta y aviso legal. No sube nada.

Los datos del bar no están en el repositorio: se leen de la carpeta que se indica. Su forma está en web/LEEME.md, y en
web/pruebas/bar-inventado hay una de ejemplo.

Uso:
    python web/generar.py CARPETA_DEL_BAR CARPETA_DE_SALIDA

Sale con 0 si todo está completo y con 3 si la web se ha generado pero faltan datos del titular: así no se publica.
"""
import argparse
import base64
import datetime
import hashlib
import html
import json
import re
import shutil
import sys
import unicodedata
from pathlib import Path

AQUI = Path(__file__).resolve().parent
COLUMNAS = ("Tapa", "Plato", "Ración")
SIN_ROTULO = ("Unidad", "Plato")

CSS = '''*{box-sizing:border-box}html{-webkit-text-size-adjust:100%}
:root{--vino:#7a1f2b;--tinta:#33211d;--suave:#6b5750;--cal:#fffdf9;--teja:#a8452a;--raya:#e4d6c6;--rot:"Palatino Linotype",Palatino,"Book Antiqua","Iowan Old Style",Georgia,serif;--txt:"Segoe UI",system-ui,-apple-system,Roboto,"Helvetica Neue",sans-serif}
body{margin:0;background:var(--cal);color:var(--tinta);font:1.0625rem/1.55 var(--txt)}a{color:var(--vino)}h1,h2{font-family:var(--rot);font-weight:700;line-height:1.1;text-wrap:balance;margin:0}
:focus-visible{outline:3px solid var(--teja);outline-offset:3px}section:focus{outline:none}.vh{position:absolute;width:1px;height:1px;overflow:hidden;clip-path:inset(50%);white-space:nowrap}
.bt{display:inline-block;padding:.8rem 1.5rem;border-radius:.4rem;font-weight:600;text-decoration:none;border:2px solid var(--vino);color:var(--vino)}.bt.p{background:var(--vino);color:#fff}.bt:hover{background:#5d1620;border-color:#5d1620;color:#fff}
footer{background:var(--vino);color:#fbeee4;padding:2rem 1.25rem;text-align:center;font-size:.95rem}footer a{color:#fff}footer p{margin:.3rem 0}
'''
CSS_PORTADA = '''.hero{background:#bfdce3;text-align:center;padding-top:clamp(2rem,6vw,3.5rem)}.hero h1{font-size:clamp(2.7rem,9vw,5.2rem);color:var(--vino)}.hero p{margin:.6rem auto 0;font-size:clamp(1.05rem,2.6vw,1.3rem);padding:0 1.25rem}
.hero .ac{display:flex;gap:.8rem;justify-content:center;flex-wrap:wrap;margin:1.4rem 1.25rem 0}.hero .bt:not(.p){background:var(--cal)}.hero .bt:not(.p):hover{background:#5d1620}
.hero img{display:block;width:100%;height:clamp(19rem,54vw,46rem);object-fit:cover;object-position:82% 60%}.hero .ac{position:relative;z-index:1}
.datos{max-width:64rem;margin:0 auto;padding:clamp(2.5rem,7vw,4.5rem) 1.25rem;display:grid;gap:2rem;grid-template-columns:repeat(auto-fit,minmax(15rem,1fr))}.datos h2{font-size:1.5rem;color:var(--vino);margin-bottom:.5rem}.datos p{margin:.2rem 0}.datos .tel{font-size:1.35rem;font-weight:600;text-decoration:none}
'''
CSS_AVISO = '''.cab{background:var(--vino);color:#fff;text-align:center;padding:1.6rem 1.25rem 1.4rem}.cab a{color:#fbeee4;text-decoration:none}.cab a:hover{text-decoration:underline}.cab h1{font-size:clamp(1.9rem,7vw,2.8rem);margin-top:.2rem}
main{max-width:42rem;margin:0 auto;padding:1rem 1.25rem 3rem}h2{font-size:1.45rem;color:var(--vino);margin:2rem 0 .5rem}main p{margin:.5rem 0}dl{display:grid;grid-template-columns:auto 1fr;gap:.4rem 1.2rem;margin:0}dt{color:var(--suave)}dd{margin:0;overflow-wrap:anywhere}
'''


def e(texto):
    return html.escape(str(texto), quote=True)


def leer(ruta):
    # Con LF: el navegador también lo normaliza antes de comprobar el hash de la CSP.
    return ruta.read_text(encoding="utf-8-sig").replace("\r\n", "\n")


def huella(texto):
    return "'sha256-" + base64.b64encode(hashlib.sha256(texto.encode("utf-8")).digest()).decode("ascii") + "'"


def pagina(titulo, descripcion, css, cuerpo, js=""):
    estilo = CSS + css
    if "</" in estilo or "</script" in js.lower() or "<!--" in js:
        raise ValueError("el CSS o el JavaScript cerrarían su etiqueta")
    csp = "; ".join([
        "default-src 'none'", f"style-src {huella(estilo)}", "img-src 'self'",
        *([f"script-src {huella(js)}", "connect-src 'self'"] if js else []),
        "base-uri 'none'", "form-action 'none'",
    ])
    return f'''<!doctype html>
<html lang="es"><head><meta charset="utf-8"><meta http-equiv="Content-Security-Policy" content="{csp}"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>{e(titulo)}</title><meta name="description" content="{e(descripcion)}"><meta name="theme-color" content="#7a1f2b">
<style>{estilo}</style></head><body>{cuerpo}{f"<script>{js}</script>" if js else ""}</body></html>
'''


def lineas(textos):
    """Cada línea es un texto o una pareja [rótulo en negrita, texto]."""
    return "".join(f"<p>{e(t)}</p>" if isinstance(t, str) else f"<p><strong>{e(t[0])}</strong> {e(t[1])}</p>" for t in textos)


# La carta de reserva. Tiene que salir igual que la pintaría carta.js: probar_pagina.py compara las dos.

def importe(centimos):
    return f"{centimos // 100:,}".replace(",", ".") + f",{centimos % 100:02d}"


def euros(centimos):
    return importe(centimos) + " €"


def rotulo(formato):
    return "" if formato["nombre"] in SIN_ROTULO else formato["nombre"]


def nombre_y_detalle(p):
    detalle = p.get("descripcion")
    return e(p["nombre"]) + (f'<span class="det">{e(detalle)}</span>' if detalle else "")


def tabla(productos, titulo):
    cols = [c for c in COLUMNAS if any(f["nombre"] == c for p in productos for f in p["formatos"])]
    filas = ""
    for p in productos:
        precios = {f["nombre"]: f["centimos"] for f in p["formatos"]}
        filas += f'<tr><th scope="row">{nombre_y_detalle(p)}</th>' + "".join(
            f"<td>{importe(precios[c])}</td>" if c in precios else '<td class="no"><span class="vh">No hay</span></td>'
            for c in cols) + "</tr>"
    return (f'<table><caption class="vh">{e(titulo)}, precios en euros</caption><thead><tr><th scope="col"><span class="vh">Plato</span></th>'
            + "".join(f'<th scope="col">{c}</th>' for c in cols) + f"</tr></thead><tbody>{filas}</tbody></table>")


def precios(p):
    formatos = p["formatos"]
    if len(formatos) == 1 and not rotulo(formatos[0]):
        return f'<span class="pr">{euros(formatos[0]["centimos"])}</span>'
    return '<span class="pr fos">' + "".join(
        f'<span><span class="fo">{e(f["nombre"])}</span> <span class="im">{euros(f["centimos"])}</span></span>'
        for f in formatos) + "</span>"


def comun(productos):
    primero = productos[0]["formatos"][0]
    igual = len(productos) > 1 and len(primero["nombre"]) <= 20 and all(
        len(p["formatos"]) == 1 and p["formatos"][0]["nombre"] == primero["nombre"]
        and p["formatos"][0]["centimos"] == primero["centimos"] for p in productos)
    return f'{rotulo(primero)} {euros(primero["centimos"])}'.strip() if igual else ""


def en_columnas(productos):
    nombres = [[f["nombre"] for f in p["formatos"]] for p in productos]
    return any(len(n) > 1 for n in nombres) and all(set(n) <= set(COLUMNAS) and len(set(n)) == len(n) for n in nombres)


def lista(productos, precio_comun):
    filas = "".join(f'<li><span class="pl">{nombre_y_detalle(p)}</span>{"" if precio_comun else precios(p)}</li>' for p in productos)
    return f'<ul class="lista{" dos" if precio_comun and len(productos) > 4 else ""}">{filas}</ul>'


def a_id(nombre):
    plano = "".join(c for c in unicodedata.normalize("NFD", nombre) if not "\u0300" <= c <= "\u036f").lower()
    return re.sub(r"[^a-z0-9]+", "-", plano).strip("-") or "apartado"


def carta_de_reserva(reserva):
    """El menú y los apartados. Lo de fuera de carta es de un día y no vale para una carta fija."""
    menu = apartados = ""
    usados = set()
    for f in reserva["familias"]:
        productos = f["productos"]
        if not productos or f.get("fueraDeCarta"):
            continue
        titulo, ident = f.get("titulo", f["nombre"]), f.get("id") or a_id(f["nombre"])
        if ident in usados or a_id(ident) != ident or ident == "sugerencias":
            raise ValueError(f"el id «{ident}» está repetido, reservado o no es válido")
        usados.add(ident)
        precio = comun(productos)
        nota = lambda campo, clase: f'<p class="{clase}">{e(f[campo])}</p>' if f.get(campo) else ""
        menu += f'<a href="#{ident}">{e(f.get("corto", titulo))}</a>'
        apartados += (
            f'<section id="{ident}" tabindex="-1" data-familia="{e(f["nombre"])}"><header><h2>{e(titulo)}</h2>'
            + (f'<p class="todo">{e(precio)}</p>' if precio else "") + "</header>" + nota("nota", "nota")
            + (tabla(productos, titulo) if en_columnas(productos) else lista(productos, precio))
            + nota("notaFinal", "nota fin") + "</section>")
    if not apartados:
        raise ValueError("la carta de reserva está vacía")
    return menu, apartados


def fecha_de_reserva(reserva):
    """De cuándo son los precios. Una carta.json recibida no trae `fecha`, pero sí la hora en que la hizo la caja."""
    if reserva.get("fecha"):
        dia = datetime.date.fromisoformat(reserva["fecha"])
    elif reserva.get("generada"):
        dia = datetime.date.fromtimestamp(reserva["generada"] / 1000)
    else:
        raise ValueError('a reserva.json le falta la fecha de los precios: "fecha": "AAAA-MM-DD"')
    return dia.strftime("%d/%m/%Y")


def pagina_carta(bar, reserva):
    menu, apartados = carta_de_reserva(reserva)
    return pagina(f'Carta · {bar["nombre"]}', bar["descripcionCarta"], leer(AQUI / "carta" / "carta.css"), f'''<div class="cab"><a href="../">{e(bar["nombre"])}</a><h1>Nuestra carta</h1></div><nav aria-label="Apartados de la carta">{menu}</nav>
<main><p class="vh" role="status"></p><div class="bar" data-bar="CERRADO" hidden><p><strong>Ahora estamos cerrados</strong></p>{lineas(bar["horario"])}</div><div class="bar" data-bar="SIN_COCINA" hidden><p><strong>La cocina está cerrada ahora</strong></p></div><div class="cocina">{lineas(bar["avisoCocina"])}<p class="fecha">Carta actualizada el {fecha_de_reserva(reserva)}</p></div><button class="ver-ale" type="button" aria-pressed="false" hidden>Ver alérgenos</button><div class="apartados">{apartados}</div><div class="aviso"><p><strong>Alérgenos:</strong> si tienes alguna alergia o intolerancia, consúltanos antes de pedir.</p><p>Precios en euros, IVA incluido.</p></div></main>
{pie(bar, telefono=True)}''', leer(AQUI / "carta" / "carta.js"))


def direccion(bar):
    return f'{bar["calle"]} · {bar["localidad"]}'


def enlace_telefono(bar, clase=""):
    return f'<a{clase} href="tel:{e(bar["telefonoEnlace"])}">{e(bar["telefono"])}</a>'


def pie(bar, telefono):
    return (f'<footer><p>{e(direccion(bar))}</p>' + (f"<p>{enlace_telefono(bar)}</p>" if telefono else "")
            + '<p><a href="../aviso-legal/">Aviso legal y privacidad</a></p></footer>')


def pagina_portada(bar):
    foto = bar.get("imagen")
    img = (f'\n<img src="{e(foto["fichero"])}" alt="{e(foto["alt"])}" width="{int(foto["ancho"])}" height="{int(foto["alto"])}" fetchpriority="high">'
           if foto else "")
    return pagina(f'{bar["nombre"]} · {bar["pueblo"]}', bar["descripcion"], CSS_PORTADA, f'''<main><div class="hero"><h1>{e(bar["nombre"])}</h1><p>{e(bar["lema"])}</p>
<div class="ac"><a class="bt p" href="carta/">Ver la carta</a><a class="bt" href="{e(bar["mapa"])}">Cómo llegar</a></div>{img}</div>
<div class="datos"><section><h2>Dónde estamos</h2><p>{e(bar["calle"])}</p><p>{e(bar["localidad"])}</p><p><a href="{e(bar["mapa"])}">Abrir en el mapa</a></p></section>
<section><h2>Llámanos</h2><p>{enlace_telefono(bar, ' class="tel"')}</p></section>
<section><h2>Horario</h2>{lineas(bar["horario"])}{lineas(bar.get("horarioPortada", []))}</section></div></main><footer><p>{e(bar["nombre"])}</p><p>{e(direccion(bar))}</p><p><a href="aviso-legal/">Aviso legal y privacidad</a></p></footer>''')


def leer_titular(ruta):
    """Líneas «Campo: valor». Es el único sitio de los datos del titular."""
    if not ruta.is_file():
        return {}
    return {k.strip(): v.strip() for k, _, v in (l.partition(":") for l in leer(ruta).splitlines()) if k.strip()}


def pagina_aviso(bar, titular):
    v = lambda k: e(titular.get(k) or f"[FALTA: {k}]")
    mapa = "Google Maps" if "google." in bar["mapa"] else "otra web"
    correo = f'<dt>Correo</dt><dd><a href="mailto:{v("Correo")}">{v("Correo")}</a></dd>' if titular.get("Correo") else ""
    return pagina(f'Aviso legal y privacidad · {bar["nombre"]}', f'Datos del titular de la web de {bar["nombre"]}, condiciones de uso y privacidad.', CSS_AVISO, f'''<div class="cab"><a href="../">{e(bar["nombre"])}</a><h1>Aviso legal y privacidad</h1></div><main>
<h2>Quién es el titular</h2><dl><dt>Titular</dt><dd>{v("Nombre completo")}</dd><dt>NIF</dt><dd>{v("NIF")}</dd><dt>Nombre comercial</dt><dd>{e(bar["nombre"])}</dd><dt>Domicilio</dt><dd>{e(bar["calle"])}, {e(bar["localidad"])}</dd><dt>Teléfono</dt><dd>{enlace_telefono(bar)}</dd>{correo}</dl>
<h2>Para qué sirve esta web</h2><p>Informa sobre el bar, su horario y su carta. No se hacen pedidos, reservas ni pagos a través de ella.</p>
<p>Los precios están en euros e incluyen el IVA. La carta puede cambiar según el día y las existencias. Si ves alguna diferencia con la carta del local, pregúntanos.</p>
<h2>Contenidos</h2><p>El nombre, los textos y las ilustraciones no se pueden usar con fines comerciales sin permiso.</p>
<h2>Privacidad</h2><p>Esta web no tiene formularios ni pide datos personales. Si nos llamas, usaremos tus datos solo para atenderte.</p>
<p>El servidor, alojado en {e(bar["alojamiento"])}, puede registrar datos técnicos de las visitas, como la dirección IP, por seguridad y para que la web funcione.</p>
<p>Puedes pedir el acceso, la rectificación, la supresión, la limitación o la portabilidad de tus datos, u oponerte a su uso, en el teléfono o la dirección de arriba. Si crees que no los tratamos bien, puedes reclamar ante la <a href="https://www.aepd.es/">Agencia Española de Protección de Datos</a>.</p>
<h2>Cookies</h2><p>La portada, la carta y esta página no usan cookies ni herramientas de seguimiento.</p>
<p>Los enlaces al mapa llevan a {mapa}, que tiene sus propias condiciones.</p></main>
<footer><p>{e(direccion(bar))}</p><p><a href="../carta/">Ver la carta</a></p></footer>''')


def generar(datos, salida):
    """Escribe la web en [salida] y devuelve los datos del titular que faltan."""
    datos, salida = Path(datos), Path(salida)
    bar = json.loads(leer(datos / "bar.json"))
    reserva = json.loads(leer(datos / "reserva.json"))
    titular = leer_titular(datos / "titular.txt")
    # Todas antes de escribir ninguna: con un dato mal no queda media web.
    paginas = {"index.html": pagina_portada(bar), "carta/index.html": pagina_carta(bar, reserva),
               "aviso-legal/index.html": pagina_aviso(bar, titular)}
    for ruta, texto in paginas.items():
        destino = salida / ruta
        destino.parent.mkdir(parents=True, exist_ok=True)
        destino.write_text(texto, encoding="utf-8", newline="\n")
    if bar.get("imagen"):
        fichero = bar["imagen"]["fichero"]
        shutil.copyfile(datos / fichero, salida / Path(fichero).name)
    return [k for k in ("Nombre completo", "NIF") if not titular.get(k)]


def main():
    p = argparse.ArgumentParser(description="Genera la web de un bar: portada, carta y aviso legal.")
    p.add_argument("datos", help="carpeta con bar.json, reserva.json y titular.txt")
    p.add_argument("salida", help="carpeta donde se escribe la web")
    a = p.parse_args()
    falta = generar(a.datos, a.salida)
    print("Web generada en", a.salida)
    if falta:
        print("NO PUBLICAR: en titular.txt falta " + ", ".join(falta), file=sys.stderr)
        return 3
    return 0


if __name__ == "__main__":
    sys.exit(main())
