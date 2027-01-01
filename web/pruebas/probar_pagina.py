#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Prueba la página de la carta en un navegador de verdad, sin ventana, contra un servidor local.

Genera el bar inventado en una carpeta temporal, sirve cada caso de carta.json en 127.0.0.1 y mira lo que queda en la
página. No sale a internet. Necesita Chrome o Edge instalado.

Uso:
    python web/pruebas/probar_pagina.py [--capturas CARPETA] [--solo TEXTO]

Sale con 0 si todo va bien, con 1 si falla alguna comprobación y con 2 si --solo no coincide con ningún caso.
"""
import argparse
import copy
import email.utils
import http.server
import json
import re
import sys
import tempfile
import threading
import time
import traceback
from pathlib import Path

AQUI = Path(__file__).resolve().parent
sys.path[:0] = [str(AQUI), str(AQUI.parent)]
import generar  # noqa: E402
from navegador import Navegador  # noqa: E402

MIN = 60
# La hora de carta(), en la de España, y la de la reserva, que solo tiene día.
AL_DIA = "Carta actualizada el 31/12/2026 a las 07:53"
DE_RESERVA = "Carta actualizada el 31/12/2026"
XSS = '<img src=x onerror="window.__xss=1">'

# Se ejecuta antes que la página. __prisa acorta sus esperas; __salto adelanta sus dos relojes y __parado para uno;
# __visible la esconde. __hechas cuenta las lecturas acabadas: cada una deja programada la siguiente.
GANCHOS = """
window.__csp = []; document.addEventListener('securitypolicyviolation', e => __csp.push(e.violatedDirective + ' ' + e.blockedURI));
window.__prisa = %d; window.__salto = 0; window.__visible = true; window.__hechas = 0; window.__parado = {};
const st = window.setTimeout, ct = window.clearTimeout, enEspera = new Map();
window.setTimeout = (f, t) => {
  if (f.name === 'leer' && t >= 30000) window.__hechas++;
  const n = st(() => { enEspera.delete(n); f(); }, (t || 0) / window.__prisa);
  enEspera.set(n, f.name);
  return n;
};
window.clearTimeout = n => { enEspera.delete(n); ct(n); };
window.__espera = nombre => [...enEspera.values()].includes(nombre);
const pn = performance.now.bind(performance), dn = Date.now;
performance.now = () => 'p' in window.__parado ? window.__parado.p : pn() + window.__salto;
Date.now = () => 'd' in window.__parado ? window.__parado.d : dn() + window.__salto;
Object.defineProperty(document, 'visibilityState', {get: () => window.__visible ? 'visible' : 'hidden'});
// Los cambios de verdad, al abrir y cerrar otras pestañas, provocarían lecturas que la prueba no espera.
document.addEventListener('visibilitychange', e => { if (e.isTrusted) e.stopImmediatePropagation(); }, true);
window.__ver = v => { window.__visible = v; document.dispatchEvent(new Event('visibilitychange')); };
"""


def producto(nombre, *formatos, estado="DISPONIBLE", descripcion="", alergenos=None):
    return {"nombre": nombre, "descripcion": descripcion, "formatos": [{"nombre": n, "centimos": c} for n, c in formatos],
            "alergenos": alergenos, "estado": estado}


def familia(nombre, *productos, fuera=False):
    return {"nombre": nombre, "fueraDeCarta": fuera, "productos": list(productos)}


def carta(*familias, bar="ABIERTO"):
    return {"version": 1, "generada": 1798700000000, "bar": bar, "familias": list(familias), "numero": 7}


def normal():
    """La reserva del bar inventado tal como la mandaría la caja, con sugerencias y bebidas."""
    reserva = json.loads((AQUI / "bar-inventado" / "reserva.json").read_text(encoding="utf-8"))
    familias = [familia(f["nombre"], *(producto(p["nombre"], *((x["nombre"], x["centimos"]) for x in p["formatos"]),
                                                descripcion=p.get("descripcion", "")) for p in f["productos"]))
                for f in reserva["familias"]]
    familias[0]["productos"][0]["alergenos"] = ["Gluten", "Lácteos"]
    familias[0]["productos"][1]["alergenos"] = []
    return carta(
        familia("Fuera de carta", producto("Rabo de toro en salsa", ("Plato", 1200), descripcion="Guisado a fuego lento"),
                producto("Tarta de queso casera", ("Unidad", 400)), fuera=True),
        *familias, familia("Bebidas", producto("Caña", ("Normal", 150), ("Tubo", 180)), producto("Agua", ("0,5 L", 120))))


def buscar(c, nombre):
    return next(p for f in c["familias"] for p in f["productos"] if p["nombre"] == nombre)


def sin_cocina():
    c = normal()
    c["bar"] = "SIN_COCINA"
    for f in c["familias"]:
        if f["nombre"] not in ("Bebidas", "Postres"):
            for p in f["productos"]:
                p["estado"] = "SIN_COCINA"
    buscar(c, "Tarta de galletas")["estado"] = "NO_AHORA"
    return c


def agotado():
    c = normal()
    for n in ("Lomo a la plancha", "Tarta de queso casera", "Tosta de jamón", "Flan de la casa"):
        buscar(c, n)["estado"] = "AGOTADO"
    return c


def cerrado():
    # Con el bar cerrado la caja sigue mandando estados: la página no los cree.
    c = agotado()
    c["bar"] = "CERRADO"
    return c


class Servidor:
    """Sirve la web generada, y carta.json según lo que se le pida en cada momento."""

    def __init__(self, raiz):
        dueno = self

        class Peticion(http.server.BaseHTTPRequestHandler):
            protocol_version = "HTTP/1.1"

            def log_message(self, *a):
                pass

            def responder(self, codigo, cuerpo=b"", tipo="text/html; charset=utf-8", **cabeceras):
                self.send_response_only(codigo)
                for k, v in cabeceras.items():
                    if v:
                        self.send_header(k.replace("_", "-"), v)
                if codigo != 304:
                    self.send_header("Content-Type", tipo)
                    self.send_header("Content-Length", str(len(cuerpo)))
                self.end_headers()
                self.wfile.write(cuerpo)

            def do_GET(self):
                ruta = self.path.split("?")[0]
                if ruta == "/carta/carta.json":
                    return dueno.dar_carta(self)
                fichero = raiz / (ruta.lstrip("/") + ("index.html" if ruta.endswith("/") else ""))
                if not fichero.is_file():
                    return self.responder(404)
                self.responder(200, fichero.read_bytes(),
                               "image/svg+xml" if fichero.suffix == ".svg" else "text/html; charset=utf-8")

        class Http(http.server.ThreadingHTTPServer):
            daemon_threads = True

            def handle_error(self, *a):
                pass

        self.http = Http(("127.0.0.1", 0), Peticion)
        self.url = f"http://127.0.0.1:{self.http.server_port}"
        self.cerrojo = threading.Lock()
        self.poner(None)
        threading.Thread(target=self.http.serve_forever, daemon=True).start()

    def poner(self, datos, hace=0, codigo=200, con_date=True, con_lm=True, lm_en_304=False, demora=0.0):
        """[datos] es una carta, un texto tal cual o None (404); [hace], los segundos desde el último envío."""
        cuerpo = datos if isinstance(datos, str) else json.dumps(datos, ensure_ascii=False)
        self.modo = dict(cuerpo=None if datos is None else cuerpo.encode(), lm=int(time.time()) - hace, codigo=codigo,
                         con_date=con_date, con_lm=con_lm, lm_en_304=lm_en_304, demora=demora, a_la_vez=0, maximo=0)
        self.peticiones = []

    def dar_carta(self, h):
        # Una respuesta que se quedó colgada en un caso anterior no cuenta en el de ahora.
        m, peticiones = self.modo, self.peticiones
        with self.cerrojo:
            m["a_la_vez"] += 1
            m["maximo"] = max(m["maximo"], m["a_la_vez"])
        try:
            time.sleep(m["demora"])
            lm = email.utils.formatdate(m["lm"], usegmt=True)
            comunes = {"Cache_Control": "no-cache", "Date": email.utils.formatdate(usegmt=True) if m["con_date"] else None}
            codigo = 404 if m["cuerpo"] is None else m["codigo"]
            if codigo == 200 and m["con_lm"] and h.headers.get("If-Modified-Since") == lm:
                codigo = 304
            peticiones.append((time.time(), codigo))
            if codigo == 304:
                h.responder(304, Last_Modified=lm if m["lm_en_304"] else None, **comunes)
            elif codigo == 200:
                h.responder(200, m["cuerpo"], "application/json", Last_Modified=lm if m["con_lm"] else None, **comunes)
            else:
                h.responder(codigo, **comunes)
        finally:
            with self.cerrojo:
                m["a_la_vez"] -= 1

    def cerrar(self):
        self.http.shutdown()
        self.http.server_close()


LEER = r"""(() => {
const t = e => e ? e.innerText.replace(/\s+/g, ' ').trim() : null;
return {
  avisos: [...document.querySelectorAll('.bar')].filter(e => e.offsetParent).map(t),
  menu: [...document.querySelectorAll('nav a')].map(a => a.textContent),
  destinos: [...document.querySelectorAll('nav a')].every(a => document.getElementById(a.getAttribute('href').slice(1))),
  apartados: [...document.querySelectorAll('.apartados section')].map(s => ({
    titulo: t(s.querySelector('h2')), sub: t(s.querySelector('.sub')), precio: t(s.querySelector('.todo')),
    columnas: [...s.querySelectorAll('thead th')].slice(1).map(t), notas: [...s.querySelectorAll('.nota')].map(t),
    filas: [...s.querySelectorAll('li,tbody tr')].map(t), grises: s.querySelectorAll('.nd').length})),
  marcas: [...document.querySelectorAll('.est')].map(t),
  alergenos: [...document.querySelectorAll('.ale')].map(e => e.textContent),
  alergenosVisibles: [...document.querySelectorAll('.ale')].filter(e => e.offsetParent).length,
  boton: !!document.querySelector('.ver-ale').offsetParent,
  fecha: [...document.querySelectorAll('.fecha')].filter(e => e.offsetParent).map(t),
  general: t(document.querySelector('.aviso')),
  voz: document.querySelector('[role=status]').textContent,
  actual: t(document.querySelector('nav [aria-current]')),
  imagenes: document.images.length, xss: window.__xss || 0, csp: window.__csp || [],
  ancho: document.documentElement.scrollWidth - innerWidth, y: scrollY};
})()"""

# Todo texto visible contra el primer fondo opaco que tiene detrás.
CONTRASTE = r"""(() => {
const rgb = c => c.match(/[\d.]+/g).map(Number);
const lum = c => { const [r, g, b] = c.slice(0, 3).map(v => (v /= 255) <= .03928 ? v / 12.92 : ((v + .055) / 1.055) ** 2.4); return .2126 * r + .7152 * g + .0722 * b; };
const malos = []; const w = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
while (w.nextNode()) {
  const e = w.currentNode.parentElement; if (!w.currentNode.data.trim() || !e.offsetParent || e.closest('.vh,script')) continue;
  let f = e; while (f && (rgb(getComputedStyle(f).backgroundColor)[3] === 0)) f = f.parentElement;
  const a = lum(rgb(getComputedStyle(e).color)), b = lum(rgb(getComputedStyle(f || document.body).backgroundColor));
  const c = (Math.max(a, b) + .05) / (Math.min(a, b) + .05);
  if (c < 4.5) malos.push(c.toFixed(2) + ' ' + w.currentNode.data);
}
return malos; })()"""


class Pruebas:
    def __init__(self, servidor, navegador, capturas):
        self.s, self.nav, self.capturas = servidor, navegador, capturas
        self.bien, self.mal = 0, []
        self.caso, self.abiertas = "", []

    def ok(self, condicion, que, visto=None):
        if condicion:
            self.bien += 1
        else:
            self.mal.append(f"{self.caso}: {que}")
            print(f"  FALLA: {que}" + (f" — {json.dumps(visto, ensure_ascii=False)[:500]}" if visto is not None else ""))

    def igual(self, visto, esperado, que):
        self.ok(visto == esperado, que, {"visto": visto, "esperado": esperado})

    def abrir(self, ancho=375, alto=812, prisa=1, js=True, ruta="/carta/", acabar=True):
        p = self.nav.pestana()
        self.abiertas.append(p)
        p.tamano(ancho, alto)
        p.antes_de_cargar(GANCHOS % prisa)
        if not js:
            p.orden("Emulation.setScriptExecutionDisabled", value=True)
        p.orden("Page.navigate", url=self.s.url + ruta)
        self.hasta(p, "document.readyState === 'complete' && location.href !== 'about:blank'")
        if js and acabar:
            self.hasta(p, "__hechas >= 1")
        return p

    def hasta(self, p, condicion, plazo=8):
        fin = time.time() + plazo
        while time.time() < fin:
            if p.js(f"!!({condicion})"):
                return True
            time.sleep(0.04)
        self.ok(False, f"no llega a cumplirse: {condicion}")
        return False

    def hasta_peticiones(self, n, plazo=8):
        fin = time.time() + plazo
        while len(self.s.peticiones) < n and time.time() < fin:
            time.sleep(0.02)
        self.ok(len(self.s.peticiones) >= n, f"se esperaban {n} lecturas", len(self.s.peticiones))

    def en_vuelo(self, n=1):
        fin = time.time() + 8
        while self.s.modo["a_la_vez"] < n and time.time() < fin:
            time.sleep(0.02)
        self.igual(self.s.modo["a_la_vez"], n, "lecturas a medias")

    def releer(self, p, acabar=True):
        """Una lectura nueva ya, como al recuperar la conexión, sin esperar los 30 segundos."""
        n = p.js("window.__salto += 6000; dispatchEvent(new Event('online')); __hechas")
        if acabar:
            self.hasta(p, f"__hechas > {n}")

    def sana(self, p, v):
        self.igual(p.consola, [], "sin errores de JavaScript")
        self.igual(v["csp"], [], "la CSP no bloquea nada propio")
        self.igual((v["imagenes"], v["xss"]), (0, 0), "nada de lo recibido se ejecuta")
        self.ok(v["ancho"] <= 0, "la página no se sale por el lado", v["ancho"])
        self.ok(v["destinos"], "cada enlace del menú lleva a un apartado")
        self.igual(p.js(CONTRASTE), [], "contraste de 4,5:1")
        self.ok("consúltanos antes de pedir" in v["general"], "el aviso general de alérgenos está siempre")

    def en_los_dos(self, nombre, comprobar, js=True):
        for ancho, alto in ((375, 1500), (1280, 1300)):
            self.s.peticiones.clear()
            p = self.abrir(ancho, alto, js=js)
            v = p.js(LEER)
            self.sana(p, v)
            comprobar(p, v)
            p.capturar(self.capturas / f"{nombre}-{ancho}.png")

    def apartado(self, v, titulo):
        return next((a for a in v["apartados"] if a["titulo"] == titulo), {"filas": [], "titulo": None})

    def es_reserva(self, p, v):
        self.igual(v["menu"], ["Carnes", "Pescados", "Tostas", "Montaos", "Combinados", "Postres"], "se ve la carta de reserva")
        self.igual(v["fecha"], [DE_RESERVA], "la reserva dice de cuándo es")
        self.igual((v["marcas"], v["avisos"], v["boton"]), ([], [], False), "la reserva no dice qué hay")

    # ---- Casos ----

    def caso_normal(self):
        self.s.poner(normal())

        def comprobar(p, v):
            self.igual(v["menu"], ["Sugerencias", "Carnes", "Pescados", "Tostas", "Montaos", "Combinados", "Postres", "Bebidas"], "menú")
            a = v["apartados"][0]
            self.igual((a["titulo"], a["sub"]), ("Sugerencias del día", "Fuera de carta"), "las sugerencias van primero")
            self.igual(a["filas"], ["Rabo de toro en salsa Guisado a fuego lento 12,00 €", "Tarta de queso casera 4,00 €"], "sugerencias")
            carnes = self.apartado(v, "Carnes")
            self.igual(carnes["columnas"], ["Tapa", "Plato", "Ración"], "columnas")
            self.igual(carnes["filas"][:2], ["Carne en salsa 4,00 8,00 15,00", "Lomo a la plancha No hay 8,50 16,00"], "filas de la tabla")
            self.igual(self.apartado(v, "Tostas")["precio"], "6,00 €", "precio común en el título")
            self.igual(self.apartado(v, "Tostas")["filas"][0], "Tosta de salmón", "sin repetir el precio")
            self.igual(self.apartado(v, "Platos combinados")["notas"], ["Todos llevan ensalada y pan de pueblo."], "nota fija")
            self.igual(self.apartado(v, "Postres y café")["notas"], ["Los dulces cambian cada semana."], "nota final")
            self.igual(self.apartado(v, "Montaos y hamburguesas")["filas"][0], "Montao de lomo Con patatas fritas 4,00 €", "descripción")
            self.igual(self.apartado(v, "Bebidas")["filas"], ["Caña Normal 1,50 € Tubo 1,80 €", "Agua 0,5 L 1,20 €"], "varios formatos")
            self.igual((v["marcas"], v["avisos"], v["voz"], v["fecha"]), ([], [], "", [AL_DIA]), "sin marcas ni avisos, y con su fecha y hora")
            self.ok(p.js("!!(document.querySelector('.fecha').compareDocumentPosition(document.querySelector('.apartados')) & 4)"), "la fecha, antes de los platos")
            self.igual(v["alergenos"][2:5], ["Alérgenos: Gluten, Lácteos", "Sin alérgenos declarados", "Alérgenos: Consúltanos"], "alérgenos")
            self.igual((v["alergenosVisibles"], v["boton"]), (0, True), "los alérgenos se piden con el botón")
        self.en_los_dos("normal", comprobar)

    def caso_alergenos(self):
        self.s.poner(normal())
        for ancho in (375, 1280):
            p = self.abrir(ancho, 1500)
            p.js("document.querySelector('.ver-ale').click()")
            v = p.js(LEER)
            self.sana(p, v)
            self.igual(v["alergenosVisibles"], len(v["alergenos"]), "se ven todos")
            self.igual(p.js("document.querySelector('.ver-ale').getAttribute('aria-pressed')"), "true", "botón pulsado")
            p.capturar(self.capturas / f"alergenos-{ancho}.png")
            self.s.poner(agotado(), hace=-2)
            self.releer(p)
            v = p.js(LEER)
            self.ok(v["marcas"] and v["alergenosVisibles"] == len(v["alergenos"]), "siguen a la vista al actualizar")
            self.s.poner(normal())

    def caso_agotado(self):
        self.s.poner(agotado())

        def comprobar(p, v):
            self.igual(v["marcas"], ["Agotado hoy"] * 4, "cuatro agotados")
            self.igual(self.apartado(v, "Carnes")["filas"][1], "Lomo a la plancha Agotado hoy", "en la tabla, en vez de los precios")
            self.igual(v["apartados"][0]["filas"][1], "Tarta de queso casera Agotado hoy 4,00 €", "en la lista, con precio")
            self.igual(self.apartado(v, "Tostas")["filas"][2], "Tosta de jamón Agotado hoy", "con precio común")
            self.igual(sum(a["grises"] for a in v["apartados"]), 4, "solo esos en gris")
        self.en_los_dos("agotado", comprobar)

    def caso_sin_cocina(self):
        self.s.poner(sin_cocina())

        def comprobar(p, v):
            self.igual(v["avisos"], ["La cocina está cerrada ahora"], "aviso arriba")
            self.igual(self.apartado(v, "Carnes")["filas"][0], "Carne en salsa Cocina cerrada 4,00 8,00 15,00", "marcado y con precios")
            self.igual(self.apartado(v, "Postres y café")["filas"], ["Flan de la casa 3,00 €", "Tarta de galletas Ahora no 3,50 €"], "postres")
            self.igual(self.apartado(v, "Bebidas")["grises"], 0, "las bebidas, sin marcar")
        self.en_los_dos("sin-cocina", comprobar)

    def caso_cerrado(self):
        self.s.poner(cerrado())

        def comprobar(p, v):
            self.igual(v["avisos"], ["Ahora estamos cerrados De miércoles a lunes, de 12:00 a 23:00 Martes, cerrado"], "aviso con el horario")
            self.igual((v["marcas"], sum(a["grises"] for a in v["apartados"])), ([], 0), "nada marcado")
            self.igual(v["menu"][0], "Carnes", "sin sugerencias")
            self.igual((v["alergenos"][0], v["fecha"]), ("Alérgenos: Gluten, Lácteos", [AL_DIA]), "los alérgenos sí: la carta es reciente")
        self.en_los_dos("cerrado", comprobar)

    def caso_caducada(self):
        c = agotado()
        c["bar"] = "SIN_COCINA"
        c["generada"] -= 3 * 24 * 60 * MIN * 1000
        buscar(c, "Carne en salsa")["formatos"][0]["centimos"] = 425
        self.s.poner(c, hace=15 * MIN + 5)

        def comprobar(p, v):
            self.igual((v["avisos"], v["marcas"]), ([], []), "no dice qué hay")
            self.igual(v["menu"][0], "Carnes", "sin sugerencias")
            self.igual(self.apartado(v, "Carnes")["filas"][0], "Carne en salsa 4,25 8,00 15,00", "los precios recibidos, no los de reserva")
            self.igual(v["fecha"], ["Carta actualizada el 28/12/2026 a las 07:53"], "dice de cuándo son esos precios, no los de la reserva")
            self.igual(sorted(set(v["alergenos"])), ["Alérgenos: Consúltanos"], "no afirma ningún alérgeno, tampoco que no lleva")
        self.en_los_dos("mas-de-15-minutos", comprobar)
        self.s.poner(c, hace=14 * MIN)
        v = self.abrir().js(LEER)
        self.ok(v["marcas"], "con 14 minutos todavía lo dice")
        self.igual((v["fecha"], v["alergenos"][2:4]), (["Carta actualizada el 28/12/2026 a las 07:53"], ["Alérgenos: Gluten, Lácteos", "Sin alérgenos declarados"]), "y los alérgenos")

        # Una página abierta: otra carta también vieja cambia la fecha, y al apagarse vuelve la de la reserva.
        self.s.poner(c, hace=16 * MIN)
        p = self.abrir()
        self.s.poner(c | {"generada": c["generada"] + 24 * 60 * MIN * 1000}, hace=15 * MIN + 30)
        self.releer(p)
        self.igual(p.js(LEER)["fecha"], ["Carta actualizada el 29/12/2026 a las 07:53"], "la fecha sigue a la carta aunque no cambie nada más")
        self.s.poner('{"version":1,"apagada":true,"numero":9}')
        self.releer(p)
        self.es_reserva(p, p.js(LEER))

    def caso_la_hora_sigue_a_los_envios(self):
        """La caja confirma la carta cada 5 minutos: cambia la hora y nada más, sin volver a pintar ni avisar."""
        c = normal()
        self.s.poner(c)
        p = self.abrir()
        p.js("window.__cambios = 0; new MutationObserver(m => { __cambios += m.length; }).observe(document.querySelector('.apartados'),"
             " {subtree: true, childList: true, attributes: true, characterData: true})")
        self.s.poner(c | {"generada": c["generada"] + 5 * MIN * 1000}, hace=-2)
        self.releer(p)
        v = p.js(LEER)
        self.igual((v["fecha"], v["voz"], p.js("__cambios")), (["Carta actualizada el 31/12/2026 a las 07:58"], "", 0), "solo la hora")
        self.s.poner({k: x for k, x in c.items() if k != "generada"}, hace=-4)
        self.releer(p)
        self.igual(p.js(LEER)["fecha"], [], "sin la hora de la caja no se inventa una")

    def caso_antiguedad_sin_datos(self):
        for que, modo in (("Date", {"con_date": False}), ("Last-Modified", {"con_lm": False})):
            self.s.poner(agotado(), **modo)
            v = self.abrir().js(LEER)
            self.igual((v["marcas"], v["menu"][0], "Bebidas" in v["menu"]), ([], "Carnes", True), f"sin {que}: precios y nada más")
            self.igual((sorted(set(v["alergenos"])), v["fecha"]), (["Alérgenos: Consúltanos"], [AL_DIA]), f"sin {que}: ni alérgenos")
        self.s.poner(agotado(), hace=-600)
        self.ok(self.abrir().js(LEER)["marcas"], "una antigüedad negativa es 0")

    def caso_reserva(self):
        rotas = {
            "apagada": '{"version":1,"apagada":true,"numero":9}', "json-roto": '{"version":1,"bar":"ABI', "sin-carta": None,
        }
        for nombre, datos in rotas.items():
            self.s.poner(datos)
            self.en_los_dos(nombre, self.es_reserva)
        for que, cambio in (("versión 2", {"version": 2}), ("bar desconocido", {"bar": "FIESTA"}), ("familias nulas", {"familias": None}),
                            ("familias vacías", {"familias": []}), ("producto roto", {"familias": [familia("A", {"nombre": "x"})]}),
                            ("estado raro", {"familias": [familia("A", producto("x", ("U", 1), estado="constructor"))]})):
            self.s.poner(normal() | cambio)
            p = self.abrir()
            self.es_reserva(p, p.js(LEER))
            self.igual(p.consola, [], que)
        for cuerpo in ("null", "[]", "7", '""', ""):
            self.s.poner(cuerpo)
            p = self.abrir()
            self.es_reserva(p, p.js(LEER))
            self.igual(p.consola, [], f"cuerpo {cuerpo!r}")

    def caso_apagada_despues(self):
        self.s.poner(agotado())
        p = self.abrir()
        self.ok(p.js(LEER)["marcas"], "primero, al día")
        self.s.poner('{"version":1,"apagada":true,"numero":9}', hace=-2)
        self.releer(p)
        self.es_reserva(p, p.js(LEER))
        for ancho in (375, 1280):
            p.tamano(ancho, 800)
            p.js("scrollTo(0, document.body.scrollHeight)")
            p.capturar(self.capturas / f"apagada-pie-{ancho}.png")

    def caso_sin_javascript(self):
        self.s.poner(agotado())
        self.en_los_dos("sin-javascript", self.es_reserva, js=False)
        self.igual(self.s.peticiones, [], "no se pide carta.json")

    def caso_sin_conexion(self):
        self.s.poner(agotado())
        p = self.abrir(375, 1500)
        sin_red = lambda si: p.orden("Network.emulateNetworkConditions", offline=si, latency=0, downloadThroughput=-1, uploadThroughput=-1)
        sin_red(True)
        self.releer(p)
        self.igual(len(p.js(LEER)["marcas"]), 4, "recién cortada, vale lo último")
        p.js("window.__salto += 16 * 60000; __ver(true)")
        v = p.js(LEER)
        self.igual((v["marcas"], v["menu"][0]), ([], "Carnes"), "a los 15 minutos sin red deja de decirlo, antes de preguntar")
        self.igual(self.apartado(v, "Carnes")["filas"][0], "Carne en salsa 4,00 8,00 15,00", "y quedan los precios")
        p.capturar(self.capturas / "sin-conexion-375.png")
        p.tamano(1280, 1300)
        p.capturar(self.capturas / "sin-conexion-1280.png")
        p.tamano(375, 1500)
        n = len(self.s.peticiones)
        p.js("window.__salto += 6000")
        sin_red(False)
        p.js("dispatchEvent(new Event('online'))")
        self.hasta_peticiones(n + 1)
        self.hasta(p, "document.querySelectorAll('.est').length === 4")
        self.igual(p.js(LEER)["menu"][0], "Sugerencias", "al volver se pone al día sola")
        self.igual(p.consola, [], "sin errores")

        # Cargada antes y con la carta.json inalcanzable desde el principio.
        self.s.poner(normal(), codigo=503)
        p = self.abrir()
        self.es_reserva(p, p.js(LEER))

    def caso_caduca_sola(self):
        """
        El plazo vence con una lectura colgada: nada más vuelve a pintar la página, solo su reloj. En una pestaña anda
        performance.now y en la otra Date.now, porque cada uno tiene que bastar.
        """
        self.s.poner(agotado(), hace=15 * MIN - 9)
        pestanas = {"performance.now": self.abrir(), "Date.now": self.abrir()}
        pestanas["performance.now"].js("__parado.d = Date.now()")
        self.s.poner(agotado(), demora=25)
        for p in pestanas.values():
            p.js("dispatchEvent(new Event('online'))")  # Pregunta a los 5 segundos de la anterior.
        pestanas["Date.now"].js("__parado.p = performance.now()")
        self.en_vuelo(2)
        for que, p in pestanas.items():
            self.igual(len(p.js(LEER)["marcas"]), 4, f"antes de vencer lo dice ({que})")
        for que, p in pestanas.items():
            self.caso = f"caduca sola, solo con {que}"
            self.hasta(p, "!document.querySelector('.est')")
            v = p.js(LEER)
            self.igual((v["menu"][0], p.js("__hechas")), ("Carnes", 1), "sin sugerencias y sin haber acabado otra lectura")
            self.igual((sorted(set(v["alergenos"])), v["fecha"]), (["Alérgenos: Consúltanos"], [AL_DIA]), "ni alérgenos, y con fecha")
        self.igual(self.s.peticiones, [], "el servidor no ha contestado")

    def caso_dormida_a_medias(self):
        """El móvil se duerme dos horas con una lectura en vuelo: lo que llega al despertar es de hace dos horas."""
        c = agotado()
        self.s.poner(c, demora=1)
        p = self.abrir(acabar=False)
        self.en_vuelo()
        p.js("window.__salto += 2 * 3600000")
        self.hasta(p, "__hechas >= 1")
        v = p.js(LEER)
        self.igual((v["marcas"], v["menu"][0], v["boton"]), ([], "Carnes", True), "con un 200, precios y nada más")
        self.s.modo["demora"] = 0
        self.releer(p)
        v = p.js(LEER)
        self.igual((len(v["marcas"]), self.s.peticiones[-1][1]), (4, 304), "la siguiente lectura lo repone")
        self.ok("Alérgenos: Gluten, Lácteos" in v["alergenos"] and v["fecha"] == [AL_DIA], "también los alérgenos")
        self.s.modo["demora"] = 1
        self.releer(p, acabar=False)
        self.en_vuelo()
        n = p.js("window.__salto += 2 * 3600000; __hechas")
        self.hasta(p, f"__hechas > {n}")
        v = p.js(LEER)
        self.igual((v["marcas"], v["menu"][0], self.s.peticiones[-1][1]), ([], "Carnes", 304), "con un 304, lo mismo")

        # Quien vuelve con una lectura a medias no espera otros 30 segundos (aquí, 3) para estar al día.
        self.abiertas.pop().cerrar()
        self.s.poner(c, demora=0.5)
        p = self.abrir(prisa=10, acabar=False)
        self.en_vuelo()
        p.js("window.__salto += 2 * 3600000; __ver(false); __ver(true)")
        self.hasta_peticiones(1)
        inicio = time.time()
        self.hasta_peticiones(2)
        self.ok(time.time() - inicio < 2, "pregunta otra vez enseguida", time.time() - inicio)
        self.hasta(p, "document.querySelectorAll('.est').length === 4")

    def caso_voz_sin_estado(self):
        """Lo que se dijo del bar no se queda en la zona de aviso cuando ya no se sabe."""
        for que in ("caduca", "se apaga"):
            self.s.poner(normal())
            p = self.abrir()
            self.s.poner(sin_cocina(), hace=-2)
            self.releer(p)
            self.igual(p.js(LEER)["voz"], "La cocina está cerrada ahora", "se anuncia")
            if que == "caduca":
                p.js("window.__salto += 16 * 60000; __ver(false)")
                self.s.poner(sin_cocina(), hace=16 * MIN)
                p.js("__ver(true)")
            else:
                self.s.poner('{"version":1,"apagada":true,"numero":9}', hace=-4)
                self.releer(p)
            v = p.js(LEER)
            self.igual((v["voz"], v["avisos"]), ("", []), f"vacía cuando {que}")

    def caso_304(self):
        for con_lm in (False, True):
            self.s.poner(agotado(), hace=14 * MIN + 50, lm_en_304=con_lm)
            p = self.abrir()
            self.releer(p)
            self.igual([c for _, c in self.s.peticiones], [200, 304], "la segunda lectura es un 304")
            self.igual(len(p.js(LEER)["marcas"]), 4, "un 304 reciente no cambia nada")
            # El servidor sigue vivo pero la caja no: los 304 van contando la antigüedad con su Date.
            original = email.utils.formatdate
            email.utils.formatdate = lambda t=None, usegmt=False: original(time.time() + 60 if t is None else t, usegmt=usegmt)
            try:
                self.releer(p)
            finally:
                email.utils.formatdate = original
            self.igual(self.s.peticiones[-1][1], 304, "otro 304")
            self.igual(p.js(LEER)["marcas"], [], f"un 304 pasados los 15 minutos quita los estados (Last-Modified en el 304: {con_lm})")

    def caso_ritmo(self):
        self.s.poner(normal(), demora=0.3)
        p = self.abrir(prisa=30)  # 30 s pasan a ser 1
        self.hasta_peticiones(4)
        horas = [t for t, _ in self.s.peticiones]
        pausas = [b - a for a, b in zip(horas, horas[1:])]
        self.ok(all(1.2 < x < 2.2 for x in pausas), "lee cada 30 s después de acabar la anterior", pausas)
        p.js("__ver(false)")
        self.igual(p.js("__espera('leer')"), False, "escondida no tiene ninguna lectura programada")
        p.js("__ver(true)")
        n = len(self.s.peticiones)
        self.en_vuelo()
        p.js("__ver(false)")
        self.hasta_peticiones(n + 1)
        self.hasta(p, "!__espera('')")  # El plazo de la lectura, que se quita al acabar.
        self.igual(p.js("__espera('leer')"), False, "acabada la que estaba a medias, tampoco programa otra")
        n = len(self.s.peticiones)
        p.js("for (let i = 0; i < 20; i++) { __ver(false); __ver(true); dispatchEvent(new Event('online')); }")
        self.hasta_peticiones(n + 1, 1)
        self.igual(self.s.modo["maximo"], 1, "nunca hay dos lecturas a la vez")
        self.ok(len(self.s.peticiones) <= n + 2, "volver muchas veces no son muchas lecturas", len(self.s.peticiones) - n)

        self.abiertas.pop().cerrar()
        self.s.poner(normal(), codigo=500)
        self.abrir(prisa=30)
        self.hasta_peticiones(3, 12)
        horas = [t for t, _ in self.s.peticiones]
        self.ok(1.6 < horas[1] - horas[0] < 3 and 3.5 < horas[2] - horas[1] < 5.5, "si falla espera cada vez más", horas)

    def caso_inyeccion(self):
        c = carta(familia(XSS, producto(XSS, ("Unidad", 100), descripcion=XSS), producto('"><script>window.__xss=1</script>', (XSS, 200), ("B", 300))),
                  familia("Mesa", producto("Tapa «rara» & más 🍤", ("Tapa", 100), ("Plato", 300), descripcion=XSS, alergenos=[XSS])),
                  familia(XSS, producto(XSS, (XSS, 100)), fuera=True))
        self.s.poner(c)

        def comprobar(p, v):
            p.js("document.querySelector('.ver-ale').click()")
            v = p.js(LEER)
            self.sana(p, v)
            self.igual(v["apartados"][1]["titulo"], XSS, "la familia se ve tal cual")
            self.ok(XSS + " " + XSS in v["apartados"][1]["filas"][0], "nombre y descripción, tal cual", v["apartados"][1]["filas"][0])
            self.ok("🍤" in v["apartados"][2]["filas"][0], "emojis")
            self.igual(p.js("document.querySelectorAll('.apartados script, .apartados img').length"), 0, "sin etiquetas nuevas")
        self.en_los_dos("inyeccion", comprobar)

    def caso_familias_raras(self):
        largo = "Hamburguesa doble de vacuno madurado con queso curado de oveja, cebolla caramelizada al vino y salsa de la casa " * 2
        c = carta(
            familia("Vacía"),
            familia("Vinos", producto("Vino de la tierra", *((n, 200 + i * 135) for i, n in enumerate(
                ("Copa", "Media botella", "Botella", "Botella mágnum de edición limitada numerada", "Jarra", "Media jarra", "Catavinos", "Porrón")))),
                    producto("Mosto", ("Copa", 150)), producto("Vino caro", ("Botella", 999999))),
            familia(largo[:200], producto(largo[:200], ("Unidad", 1250)), producto("Supercalifragilisticoespialidoso" * 5, ("Unidad", 900), estado="AGOTADO")),
            familia("Copas", producto("Vermut", ("Copa", 300)), producto("Fino", ("Copa", 300))),
            familia("Copas", producto("Fino", ("Copa", 300)), producto("Fino", ("Copa", 350))),
            familia("Largos en tabla", producto(largo[:200], ("Tapa", 400), ("Ración", 99999)), producto("Pincho", ("Tapa", 200), estado="AGOTADO")),
            familia("Rótulo largo", producto("Uno", (largo[:200], 500)), producto("Dos", (largo[:200], 500))),
            familia("Platos combinados", producto("Uno", ("Plato", 100))), familia("Platos combinados", producto("Dos", ("Plato", 200))),
            familia("Mezcla", producto("Jamón", ("Tapa", 400), ("Ración", 1600)), producto("Pan", ("Unidad", 100))),
            familia("Repetidos", producto("Queso", ("Tapa", 400), ("Tapa", 500))),
            familia("Sugerencias", producto("Otra cosa", ("Unidad", 100))),
            familia("¡¿?!", producto("Solo signos", ("Unidad", 100))))
        self.s.poner(c)

        def comprobar(p, v):
            self.ok("Vacía" not in v["menu"], "la familia vacía no sale")
            self.igual(self.apartado(v, "Vinos")["filas"][0].count("€"), 8, "ocho formatos")
            self.igual(self.apartado(v, "Vinos")["filas"][2], "Vino caro Botella 9.999,99 €", "precio máximo")
            copas = [a for a in v["apartados"] if a["titulo"] == "Copas"]
            self.igual((copas[0]["precio"], copas[1]["filas"]), ("Copa 3,00 €", ["Fino Copa 3,00 €", "Fino Copa 3,50 €"]), "familias y platos repetidos")
            self.igual(self.apartado(v, "Largos en tabla")["columnas"], ["Tapa", "Ración"], "solo las columnas que se usan")
            self.igual(self.apartado(v, "Rótulo largo")["precio"], None, "un formato de nombre largo no va al título")
            self.igual([a["notas"] for a in v["apartados"] if a["titulo"] == "Platos combinados"], [["Todos llevan ensalada y pan de pueblo."], []],
                       "dos familias con el mismo nombre no repiten las notas")
            self.igual(self.apartado(v, "Mezcla")["columnas"], [], "si no encajan, lista")
            self.igual(self.apartado(v, "Repetidos")["filas"], ["Queso Tapa 4,00 € Tapa 5,00 €"], "formatos repetidos, lista")
            self.igual(p.js("new Set([...document.querySelectorAll('[id]')].map(e => e.id)).size === document.querySelectorAll('[id]').length"), True, "ids únicos")
        self.en_los_dos("familias-raras", comprobar)
        # Volver a pintar lo mismo con un repetido menos no mezcla las filas.
        p = self.abrir()
        c["familias"][4]["productos"].pop(0)
        self.s.poner(c, hace=-2)
        self.releer(p)
        self.igual([a["filas"] for a in p.js(LEER)["apartados"] if a["titulo"] == "Copas"][1], ["Fino Copa 3,50 €"], "queda el que toca")

    def caso_a_mitad_de_lectura(self):
        for ancho, alto in ((375, 700), (1280, 700)):
            base = normal()
            base["familias"].pop(0)
            self.s.poner(base)
            p = self.abrir(ancho, alto)
            p.js("""document.querySelector('nav a[href="#postres"]').focus({preventScroll: true});
                document.getElementById('montaos').scrollIntoView(); 0""")
            self.hasta(p, "document.querySelector('nav [aria-current]').textContent === 'Montaos'")
            fila = "[...document.querySelectorAll('.apartados li')].find(l => l.textContent.startsWith('Montao de lomo'))"
            p.js(f"""window.__fila = {fila}; window.__top = __fila.getBoundingClientRect().top; window.__foco = document.activeElement;
                window.__navx = document.querySelector('nav [aria-current]').getBoundingClientRect().left; window.__cambios = [];
                new MutationObserver(ms => __cambios.push(...ms.map(m => m.target.nodeName))).observe(document.querySelector('main'),
                {{subtree: true, childList: true, characterData: true, attributes: true}}); 0""")
            antes = p.js(LEER)
            p.capturar(self.capturas / f"a-mitad-antes-{ancho}.png")

            nueva = sin_cocina()
            nueva["familias"][1]["productos"].insert(0, producto("Plato nuevo", ("Plato", 900), descripcion="Recién añadido"))
            self.s.poner(nueva, hace=-2)
            self.releer(p)
            v = p.js(LEER)
            self.sana(p, v)
            self.ok(v["y"] > antes["y"] + 100, "ha entrado contenido por encima", (antes["y"], v["y"]))
            self.ok(abs(p.js("__fila.getBoundingClientRect().top - __top")) <= 1 and p.js(f"__fila === {fila}"), "la fila que se leía no se mueve")
            self.igual((antes["actual"], v["actual"]), ("Montaos", "Montaos"), "sigue el apartado marcado")
            if ancho < 700:  # En el PC el menú cabe entero: no hay desplazamiento con el que compensar.
                self.ok(abs(p.js("document.querySelector('nav [aria-current]').getBoundingClientRect().left - __navx")) <= 1, "el menú no se desliza")
            self.igual(p.js("document.activeElement === __foco && __foco.textContent"), "Postres", "el foco sigue en su enlace")
            self.igual(v["voz"], "La cocina está cerrada ahora", "aviso cortés del cambio del bar")
            p.capturar(self.capturas / f"a-mitad-despues-{ancho}.png")

            # Un solo plato: no se toca nada más.
            otra = copy.deepcopy(nueva)
            buscar(otra, "Flan de la casa")["estado"] = "AGOTADO"
            p.js("__cambios.length = 0")
            self.s.poner(otra, hace=-4)
            self.releer(p)
            self.igual(p.js("[...new Set(__cambios)].sort()"), ["LI", "SPAN"], "solo cambia esa fila")
            self.ok(p.js("__cambios.length") <= 3, "y con pocos cambios", p.js("__cambios"))
            self.igual(p.js(LEER)["voz"], "La cocina está cerrada ahora", "no se anuncia nada más")
            p.js("__cambios.length = 0")
            self.releer(p)
            self.igual(p.js("__cambios"), [], "sin novedades no se toca la página")

            # El plato y la familia que desaparecen en la caja desaparecen de la página abierta.
            menos = normal()
            menos["familias"] = [f for f in menos["familias"][1:] if f["nombre"] not in ("Pescados", "Postres")]
            self.s.poner(menos, hace=-6)
            self.releer(p)
            v = p.js(LEER)
            self.ok("Pescados" not in v["menu"] and "Postres" not in v["menu"], "familias retiradas", v["menu"])
            self.ok(abs(p.js("__fila.getBoundingClientRect().top - __top")) <= 1, "tampoco se mueve al quitar")
            self.ok(p.js("document.querySelector('nav').contains(document.activeElement)"), "el foco del enlace retirado queda en el menú")
            self.igual(v["voz"], "La cocina ya está abierta.", "aviso al abrir la cocina")

    def caso_arriba_del_todo(self):
        """Con la página arriba, lo nuevo se ve: no se esconde desplazando."""
        base = normal()
        base["familias"].pop(0)
        self.s.poner(base)
        p = self.abrir(375, 700)
        self.s.poner(normal(), hace=-2)
        self.releer(p)
        v = p.js(LEER)
        self.igual((v["y"], v["actual"], v["menu"][0]), (0, "Sugerencias", "Sugerencias"), "se ven las sugerencias")

    def caso_reserva_igual(self):
        """La reserva la escribe Python y la carta al día, JavaScript: con los mismos datos tiene que salir lo mismo."""
        self.s.poner(None)
        leer = """(() => { const a = document.querySelector('.apartados').cloneNode(true); a.querySelectorAll('.ale').forEach(e => e.remove());
            const n = document.querySelector('nav').cloneNode(true); n.querySelectorAll('a').forEach(e => e.removeAttribute('aria-current'));
            return n.innerHTML + a.innerHTML.replace(/ data-familia="[^"]*"/g, '').replace(/<(section) [^>]*>/g, m => '<section ' + /id="[^"]*"/.exec(m)[0] + '>')
              .replace(/ class=""/g, ''); })()"""
        fija = self.abrir().js(leer)
        c = normal()
        c["familias"] = c["familias"][1:-1]
        self.s.poner(c)
        self.igual(self.abrir().js(leer), fija, "mismo contenido y mismas etiquetas")

    def caso_menu(self):
        self.s.poner(normal())
        p = self.abrir(375, 700)
        p.js("document.querySelector('nav a[href=\"#montaos\"]').click()")
        self.hasta(p, "scrollY > 0")
        self.ok(p.js("document.querySelector('#montaos h2').getBoundingClientRect().top >= document.querySelector('nav').getBoundingClientRect().bottom"),
                "el menú fijo no tapa el título")
        self.igual(p.js(LEER)["actual"], "Montaos", "señala el apartado")

    def caso_csp_y_peso(self):
        self.s.poner(normal())
        p = self.abrir()
        p.js("""const s = document.createElement('script'); s.textContent = 'window.__xss = 2'; document.body.append(s);
            const e = document.createElement('style'); e.textContent = 'body{display:none}'; document.head.append(e); 0""")
        self.hasta(p, "__csp.length >= 2")
        self.ok(not p.js("window.__xss") and p.js("getComputedStyle(document.body).display") == "block" and len(p.js("__csp")) >= 2,
                "la CSP para lo que no es de la página", p.js("__csp"))
        peso = p.js("fetch('./').then(r => r.arrayBuffer()).then(b => b.byteLength)") + len(json.dumps(normal(), ensure_ascii=False).encode())
        self.ok(peso < 60 * 1024, "la página y su carta pesan menos de 60 KB", peso)
        print(f"  Página más carta.json: {peso / 1024:.1f} KB")
        self.ok(not re.search(r"innerHTML|outerHTML|insertAdjacentHTML|document\.write|eval\(", (AQUI.parent / "carta" / "carta.js").read_text(encoding="utf-8")),
                "carta.js no escribe HTML")

    def caso_otras_paginas(self):
        self.s.poner(normal())
        for ruta, nombre in (("/", "portada"), ("/aviso-legal/", "aviso-legal")):
            for ancho in (375, 1280):
                p = self.nav.pestana()
                self.abiertas.append(p)
                p.tamano(ancho, 1000)
                p.antes_de_cargar(GANCHOS % 1)
                p.orden("Page.navigate", url=self.s.url + ruta)
                self.hasta(p, "document.readyState === 'complete' && location.href !== 'about:blank'")
                self.igual(p.js("__csp"), [], "CSP")
                self.ok(p.js("getComputedStyle(document.body).backgroundColor") == "rgb(255, 253, 249)", "con su estilo")
                self.ok(p.js("[...document.images].every(i => i.naturalWidth > 0)"), "con su imagen")
                self.igual(p.js(CONTRASTE), [], "contraste")
                p.capturar(self.capturas / f"{nombre}-{ancho}.png")

    def pasar(self, solo):
        for nombre in casos(solo):
            self.caso = nombre[5:].replace("_", " ")
            print(self.caso)
            try:
                getattr(self, nombre)()
            except Exception:
                self.ok(False, "error de la prueba: " + traceback.format_exc())
            for p in self.abiertas:
                p.cerrar()
            self.abiertas = []


def casos(solo):
    return [n for n in dir(Pruebas) if n.startswith("caso_") and solo.replace(" ", "_") in n[5:]]


def main():
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    a = argparse.ArgumentParser(description="Prueba la página de la carta en un navegador sin ventana.")
    a.add_argument("--capturas", help="carpeta de las capturas; si no se dice, una temporal")
    a.add_argument("--solo", default="", help="solo los casos cuyo nombre contenga este texto")
    opciones, a = a, a.parse_args()
    if not casos(a.solo):
        opciones.error(f"ningún caso contiene «{a.solo}»; hay: " + ", ".join(n[5:] for n in casos("")))
    capturas = Path(a.capturas or tempfile.mkdtemp(prefix="carta-capturas-"))
    capturas.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="carta-web-") as sitio:
        falta = generar.generar(AQUI / "bar-inventado", sitio)
        servidor = Servidor(Path(sitio))
        try:
            navegador = Navegador()
            try:
                pruebas = Pruebas(servidor, navegador, capturas)
                pruebas.ok(falta == ["Nombre completo", "NIF"], "sin titular.txt avisa de que no se publique", falta)
                pruebas.pasar(a.solo)
            finally:
                navegador.cerrar()
        finally:
            servidor.cerrar()
    print(f"\n{pruebas.bien} comprobaciones bien, {len(pruebas.mal)} mal. Capturas en {capturas}")
    for m in pruebas.mal:
        print(" -", m.splitlines()[0])
    return 1 if pruebas.mal else 0


if __name__ == "__main__":
    sys.exit(main())
