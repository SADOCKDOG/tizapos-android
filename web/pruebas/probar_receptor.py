#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Prueba el receptor de la carta (web/carta/recibir.php) ya instalado en una carpeta de pruebas del servidor.

ATENCIÓN: sobrescribe la carta de esa carpeta con datos inventados y la deja apagada. No se usa nunca contra la carta
del bar; por eso exige --si-es-de-pruebas. En la carpeta tienen que estar recibir.php, .htaccess y un clave.php propio.

Antes de escribir lee carta.json, y se niega si no es de estas pruebas o no está apagada.

La clave se lee del clave.php de este PC, no viaja y no se imprime nunca.

Uso:
    python web/pruebas/probar_receptor.py https://ejemplo.es/carta-pruebas/ RUTA/clave.php --si-es-de-pruebas

Con --recuperar-danada solo prueba que el receptor se repone: antes hay que vaciar a mano la carta.json de la carpeta
de pruebas, después de haber pasado la prueba normal al menos una vez.

Sale con 0 si todo va bien, con 1 si falla alguna comprobación y con 2 si no se ha podido probar.
"""
import argparse
import copy
import hashlib
import hmac
import http.client
import json
import os
import re
import sys
import threading
import time
import urllib.parse

AQUI = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(AQUI, "..", "herramientas"))
import clave as herramienta  # noqa: E402

TAMANO_MAXIMO = 256 * 1024
PLAZO = 20
LOCALES = ("localhost", "127.0.0.1", "::1")
# Solo está en los datos de prueba: si aparece en un fichero auxiliar, ese fichero enseña la carta.
MARCA = "PLATO-DE-PRUEBA"
# Todas las cartas de prueba llevan esta hora; una de la caja, prácticamente nunca.
HORA_DE_PRUEBA = 1798700000000
RONDAS = 20
AUXILIARES = (
    "clave.php", "clave.ejemplo.php", "clave.php.bak", "clave.php~", "clave.bak", "clave.txt", "Clave.php",
    ".carta.numero", ".carta.cerrojo", ".carta.tmp", ".htaccess",
)


def producto(nombre, **cambios):
    p = {
        "nombre": nombre, "descripcion": "", "formatos": [{"nombre": "Ración", "centimos": 1200}],
        "alergenos": None, "estado": "DISPONIBLE",
    }
    p.update(cambios)
    return p


def carta(*productos, **cambios):
    c = {
        "version": 1, "generada": HORA_DE_PRUEBA, "bar": "ABIERTO",
        "familias": [{"nombre": "Carnes", "fueraDeCarta": False, "productos": list(productos) or [producto(MARCA)]}],
    }
    c.update(cambios)
    return c


APAGADA = {"version": 1, "apagada": True}

CARTA_COMPLETA = {
    "version": 1, "generada": HORA_DE_PRUEBA, "bar": "SIN_COCINA",
    "familias": [
        {"nombre": "Fuera de carta", "fueraDeCarta": True, "productos": [
            producto("Rabo de toro «al vino»", descripcion="Con piñones, jamón y pingüino \"de broma\" \\ 100 %", estado="AGOTADO"),
        ]},
        {"nombre": "Carnes & <b>brasa</b>", "fueraDeCarta": False, "productos": [
            producto("<script>alert('" + MARCA + "')</script>", descripcion="</script><img src=x onerror=alert(1)>", alergenos=[]),
            producto(
                "Secreto \U0001F969\U0001F525 \U0001F468\u200D\U0001F373", descripcion="ñ" * 200,
                alergenos=["Lácteos", "Dióxido de azufre y sulfitos"], estado="SIN_COCINA",
                formatos=[{"nombre": "Tapa", "centimos": 1}, {"nombre": "½ ración", "centimos": 999999}],
            ),
            producto("Línea\nnueva\u2028y\ttabulador", descripcion="\U0001F354" * 200, estado="NO_AHORA"),
        ]},
    ],
}


def con(ruta, valor):
    """Una carta normal con el campo de [ruta] cambiado o añadido."""
    c = copy.deepcopy(carta())
    destino = c
    for paso in ruta[:-1]:
        destino = destino[paso]
    destino[ruta[-1]] = valor
    return c


def sin(ruta):
    c = copy.deepcopy(carta())
    destino = c
    for paso in ruta[:-1]:
        destino = destino[paso]
    del destino[ruta[-1]]
    return c


FAMILIA = ("familias", 0)
PRODUCTO = FAMILIA + ("productos", 0)
FORMATO = PRODUCTO + ("formatos", 0)

FORMAS_MALAS = [
    ("cuerpo vacío", b""),
    ("no es JSON", b"esto no es JSON"),
    ("JSON cortado", json.dumps(carta()).encode()[:-1]),
    ("UTF-8 roto", json.dumps(carta()).replace(MARCA, "X").encode().replace(b'"X"', b'"\xff\xfe"')),
    ("demasiados niveles", b"[" * 100 + b"]" * 100),
    ("clave con carácter nulo", b'{"\\u0000a":1}'),
    ("null", None), ("un número", 7), ("una lista", []), ("objeto vacío", {}),
    ("versión 2", con(("version",), 2)), ("versión como texto", con(("version",), "1")), ("versión 1.0", con(("version",), 1.0)),
    ("sin versión", sin(("version",))), ("sin familias", sin(("familias",))), ("sin hora", sin(("generada",))),
    ("hora como texto", con(("generada",), "1798700000000")), ("hora negativa", con(("generada",), -1)),
    ("hora enorme", con(("generada",), 10 ** 30)),
    ("bar desconocido", con(("bar",), "LLENO")), ("bar nulo", con(("bar",), None)),
    ("campo desconocido en la carta", con(("ventas",), 5)), ("número dentro de la carta", con(("numero",), 5)),
    ("campo desconocido en la familia", con(FAMILIA + ("id",), "fam-1")),
    ("campo desconocido en el producto", con(PRODUCTO + ("coste",), 100)),
    ("campo desconocido en el formato", con(FORMATO + ("coste",), 100)),
    ("familias como objeto", con(("familias",), {})), ("familias nulas", con(("familias",), None)),
    ("demasiadas familias", con(("familias",), [{"nombre": "F", "fueraDeCarta": False, "productos": []}] * 101)),
    ("familia que es texto", con(FAMILIA, "Carnes")), ("familia sin nombre", con(FAMILIA + ("nombre",), "")),
    ("fueraDeCarta como número", con(FAMILIA + ("fueraDeCarta",), 1)),
    ("demasiados productos", con(FAMILIA + ("productos",), [producto("P")] * 501)),
    ("producto sin estado", sin(PRODUCTO + ("estado",))), ("estado desconocido", con(PRODUCTO + ("estado",), "BARATO")),
    ("nombre en blanco", con(PRODUCTO + ("nombre",), "   ")), ("nombre numérico", con(PRODUCTO + ("nombre",), 5)),
    ("nombre de 201", con(PRODUCTO + ("nombre",), "ñ" * 201)),
    ("descripción nula", con(PRODUCTO + ("descripcion",), None)), ("descripción de 201", con(PRODUCTO + ("descripcion",), "ñ" * 201)),
    ("sin alérgenos en el producto", sin(PRODUCTO + ("alergenos",))), ("alérgenos como texto", con(PRODUCTO + ("alergenos",), "Soja")),
    ("alérgeno desconocido", con(PRODUCTO + ("alergenos",), ["Kiwi"])), ("alérgeno repetido", con(PRODUCTO + ("alergenos",), ["Soja", "Soja"])),
    ("sin formatos", con(PRODUCTO + ("formatos",), [])),
    ("demasiados formatos", con(PRODUCTO + ("formatos",), [{"nombre": "Tapa", "centimos": 1}] * 51)),
    ("precio 0", con(FORMATO + ("centimos",), 0)), ("precio negativo", con(FORMATO + ("centimos",), -100)),
    ("precio con decimales", con(FORMATO + ("centimos",), 9.5)), ("precio como texto", con(FORMATO + ("centimos",), "900")),
    ("precio demasiado alto", con(FORMATO + ("centimos",), 1000000)), ("precio cierto", con(FORMATO + ("centimos",), True)),
    ("apagada falsa", {"version": 1, "apagada": False}), ("apagada con más campos", dict(carta(), apagada=True)),
    ("apagada sin versión", {"apagada": True}), ("apagada de otra versión", {"version": 2, "apagada": True}),
]


def en_bytes(dato):
    if isinstance(dato, bytes):
        return dato
    return json.dumps(dato, ensure_ascii=False, separators=(",", ":")).encode("utf-8")


def firmar(clave, numero, cuerpo):
    return hmac.new(clave.encode("ascii"), str(numero).encode("ascii") + b"\n" + cuerpo, hashlib.sha256).hexdigest()


class NoSePuedeProbar(Exception):
    pass


class Respuesta:
    def __init__(self, codigo, cabeceras, cuerpo):
        self.codigo = codigo
        self.cabeceras = cabeceras
        self.cuerpo = cuerpo

    def cabecera(self, nombre):
        return self.cabeceras.get(nombre) or ""

    def json(self):
        try:
            return json.loads(self.cuerpo.decode("utf-8"))
        except ValueError:
            return None


class Web:
    def __init__(self, url):
        partes = urllib.parse.urlsplit(url)
        if partes.scheme not in ("http", "https") or not partes.hostname:
            raise NoSePuedeProbar("la dirección tiene que empezar por https://")
        if partes.scheme == "http" and partes.hostname not in LOCALES:
            raise NoSePuedeProbar("fuera de este PC, solo https://")
        if partes.query or partes.fragment or partes.username:
            raise NoSePuedeProbar("la dirección es la de la carpeta, sin usuario, «?» ni «#»")
        self.partes = partes
        self.carpeta = partes.path.rstrip("/") + "/"

    def pedir(self, metodo, fichero, cuerpo=None, cabeceras=None, a_trozos=False, salida=None):
        """Una petición, sin seguir redirecciones. Con [salida], conecta antes y espera ahí a las demás."""
        tipo = http.client.HTTPSConnection if self.partes.scheme == "https" else http.client.HTTPConnection
        conexion = tipo(self.partes.hostname, self.partes.port, timeout=PLAZO)
        todas = {"User-Agent": "TizaPOS-pruebas", "Cache-Control": "no-cache"}
        todas.update(cabeceras or {})
        try:
            if salida:
                try:
                    conexion.connect()
                finally:
                    salida.wait()
            if a_trozos:
                trozos = (cuerpo[i:i + 8192] for i in range(0, len(cuerpo), 8192))
                conexion.request(metodo, self.carpeta + fichero, trozos, todas, encode_chunked=True)
            else:
                conexion.request(metodo, self.carpeta + fichero, cuerpo, todas)
            r = conexion.getresponse()
            return Respuesta(r.status, r.headers, r.read())
        except (OSError, http.client.HTTPException) as e:
            # Un fallo de red cuenta como respuesta 0: la comprobación falla y las demás siguen.
            return Respuesta(0, {}, ("sin respuesta: %s" % type(e).__name__).encode())
        finally:
            conexion.close()


class Prueba:
    def __init__(self, web, clave):
        self.web = web
        self.clave = clave
        self.ultimo = 0
        self.hechas = 0
        self.fallos = 0

    # --- Informe -----------------------------------------------------------------------------------------------

    def limpio(self, texto):
        """El texto sin la clave, por si el servidor la devolviera."""
        for forma in (self.clave, self.clave.lower(), herramienta.en_grupos(self.clave)):
            texto = texto.replace(forma, "(CLAVE)")
        return texto

    def comprobar(self, que, bien, detalle=""):
        self.hechas += 1
        if bien:
            print("  bien   %s" % que)
        else:
            self.fallos += 1
            print("  FALLA  %s%s" % (que, "  ->  " + self.limpio(detalle) if detalle else ""))
        return bien

    # --- Peticiones --------------------------------------------------------------------------------------------

    def enviar(self, numero, dato, firma=None, **opciones):
        cuerpo = en_bytes(dato)
        cabeceras = {
            "Content-Type": "application/json; charset=utf-8",
            "X-Carta-Numero": str(numero),
            "X-Carta-Firma": firma if firma is not None else firmar(self.clave, numero, cuerpo),
        }
        return self.web.pedir("POST", "recibir.php", cuerpo, cabeceras, **opciones)

    def leer(self):
        return self.web.pedir("GET", "carta.json")

    def tiene(self, dato, numero):
        """¿carta.json es [dato] con el número [numero]?"""
        return self.leer().json() == dict(dato, numero=numero)

    # --- Comprobaciones ----------------------------------------------------------------------------------------

    def respuesta(self, que, r, codigo, dato=None):
        """El código, el JSON y que la respuesta no cuente nada del servidor."""
        mal = []
        if r.codigo != codigo:
            mal.append("código %s en vez de %s" % (r.codigo, codigo))
        else:
            if r.json() != ({"ok": False} if dato is None else dato):
                mal.append("cuerpo inesperado")
            if not r.cabecera("Content-Type").lower().startswith("application/json"):
                mal.append("Content-Type «%s»" % r.cabecera("Content-Type"))
            if "no-store" not in r.cabecera("Cache-Control").lower():
                mal.append("Cache-Control «%s»" % r.cabecera("Cache-Control"))
            if r.cabecera("X-Powered-By"):
                mal.append("dice la versión de PHP")
        if mal:
            mal.append(repr(r.cuerpo[:200].decode("utf-8", "replace")))
        return self.comprobar(que, not mal, "; ".join(mal))

    def aceptada(self, que, dato):
        """Envía con el número siguiente y comprueba que la carta es esa."""
        r = self.enviar(self.ultimo + 1, dato)
        if self.respuesta(que, r, 200, {"ok": True}):
            self.ultimo += 1
            self.comprobar("%s: carta.json es lo enviado" % que, self.tiene(dato, self.ultimo), "no coincide")

    def arranque(self):
        """Averigua el último número de la carpeta con el 1, que solo vale en una sin estrenar."""
        r = self.enviar(1, carta())
        if r.codigo == 200:
            self.ultimo = 1
        elif r.codigo == 409 and isinstance((r.json() or {}).get("ultimo"), int):
            self.ultimo = r.json()["ultimo"]
        else:
            pista = {
                0: "no hay conexión", 401: "la clave no es la de esa carpeta",
                404: "no está recibir.php", 500: "falta clave.php, su clave no vale o no se puede escribir en la carpeta",
            }.get(r.codigo, "respuesta inesperada")
            if 300 <= r.codigo < 400:
                pista = "la dirección redirige a otra"
            elif r.codigo in (403, 406):
                pista = "puede ser el cortafuegos del hosting"
            raise NoSePuedeProbar("el receptor responde %s: %s" % (r.codigo, pista))

    def todo(self):
        print("Envíos buenos")
        self.aceptada("una carta normal", carta())
        self.aceptada("<script>, comillas, emojis y textos al límite", CARTA_COMPLETA)
        self.comprobar("en carta.json no hay ningún «<» suelto", b"<" not in self.leer().cuerpo)
        self.aceptada("sin familias", carta(familias=[]))
        self.aceptada("apagada", APAGADA)
        self.aceptada("encendida otra vez", carta())

        print("Hora y caché de carta.json")
        antes = self.leer()
        time.sleep(2.1)
        self.aceptada("la misma carta otra vez", carta())
        despues = self.leer()
        self.comprobar(
            "Last-Modified cambia aunque la carta sea igual",
            bool(antes.cabecera("Last-Modified")) and antes.cabecera("Last-Modified") != despues.cabecera("Last-Modified"),
            "«%s» y «%s»" % (antes.cabecera("Last-Modified"), despues.cabecera("Last-Modified")),
        )
        self.comprobar(
            "carta.json va con no-cache", "no-cache" in despues.cabecera("Cache-Control").lower(),
            "Cache-Control «%s»: puede que el servidor no lea .htaccess" % despues.cabecera("Cache-Control"),
        )
        self.comprobar(
            "carta.json va como JSON", despues.cabecera("Content-Type").lower().startswith("application/json"),
            "Content-Type «%s»" % despues.cabecera("Content-Type"),
        )

        # Todo lo que sigue se rechaza: al final, la carta tiene que ser esta.
        n = self.ultimo + 1
        otra = carta(producto("OTRA"))

        print("Métodos")
        r = self.web.pedir("GET", "recibir.php")
        self.respuesta("GET", r, 405)
        self.comprobar("GET dice qué método vale", r.cabecera("Allow") == "POST", "Allow «%s»" % r.cabecera("Allow"))
        r = self.web.pedir("HEAD", "recibir.php")
        self.comprobar("HEAD", r.codigo == 405 and not r.cuerpo, "código %s" % r.codigo)
        # Hay hostings que cortan PUT antes de llegar a PHP.
        r = self.web.pedir("PUT", "recibir.php", en_bytes(otra))
        self.comprobar("PUT", r.codigo in (403, 405, 501), "código %s" % r.codigo)

        print("Firma")
        cuerpo = en_bytes(otra)
        buena = firmar(self.clave, n, cuerpo)
        ajena = herramienta.crear()
        self.respuesta("firmada con otra clave", self.enviar(n, otra, firmar(ajena, n, cuerpo)), 401)
        self.respuesta("firma de otro número", self.enviar(n + 1, otra, buena), 401)
        self.respuesta("firma de otro cuerpo", self.enviar(n, carta(), buena), 401)
        self.respuesta("firma cortada", self.enviar(n, otra, buena[:-1]), 401)
        self.respuesta("firma vacía", self.enviar(n, otra, ""), 401)
        self.respuesta("sin cabeceras", self.web.pedir("POST", "recibir.php", cuerpo), 401)
        self.respuesta("sin firma", self.web.pedir("POST", "recibir.php", cuerpo, {"X-Carta-Numero": str(n)}), 401)
        self.respuesta("sin número", self.web.pedir("POST", "recibir.php", cuerpo, {"X-Carta-Firma": buena}), 401)
        self.respuesta("sin firma no dice que el JSON está mal", self.enviar(n, b"{", "0" * 64), 401)
        self.respuesta("sin firma no dice el último número", self.enviar(1, otra, "0" * 64), 401)
        for malo in ("0", "-5", "007", "1.5", "1e9", "abc", "9" * 19):
            self.respuesta("número «%s» bien firmado" % malo, self.enviar(malo, otra), 401)

        print("Número")
        self.respuesta("repetido", self.enviar(self.ultimo, carta()), 409, {"ultimo": self.ultimo})
        self.respuesta("repetido con otra carta", self.enviar(self.ultimo, otra), 409, {"ultimo": self.ultimo})
        self.respuesta("antiguo", self.enviar(1, otra), 409, {"ultimo": self.ultimo})

        print("Tamaño")
        self.respuesta("256 KB justos llegan a leerse", self.enviar(n, b" " * TAMANO_MAXIMO), 422)
        self.respuesta("un byte de más", self.enviar(n, b" " * (TAMANO_MAXIMO + 1)), 413)
        self.respuesta("un byte de más sin firma", self.enviar(n, b" " * (TAMANO_MAXIMO + 1), ""), 413)
        r = self.enviar(n, b" " * (TAMANO_MAXIMO + 1), a_trozos=True)
        if r.codigo == 411:
            self.comprobar("un byte de más sin Content-Length: lo corta el servidor", True)
        else:
            self.respuesta("un byte de más sin Content-Length", r, 413)

        print("Forma")
        for que, dato in FORMAS_MALAS:
            self.respuesta(que, self.enviar(n, dato), 422)
        self.respuesta("un número de 18 cifras se admite", self.enviar("9" * 18, {}), 422)

        self.comprobar("nada de lo rechazado ha tocado la carta", self.tiene(carta(), self.ultimo), "carta.json ha cambiado")
        self.aceptada("lo rechazado no gasta el número", carta())

        self.a_la_vez()
        self.seguidos()
        self.auxiliares()

        print("Final")
        self.aceptada("la carpeta queda apagada", APAGADA)

    def juntos(self, *envios):
        """Manda los envíos a la vez, uno por hilo."""
        salida = threading.Barrier(len(envios))  # Con la conexión ya abierta, para que coincidan de verdad.
        respuestas = [None] * len(envios)

        def uno(i, numero, dato):
            respuestas[i] = self.enviar(numero, dato, salida=salida)

        hilos = [threading.Thread(target=uno, args=(i, n, d)) for i, (n, d) in enumerate(envios)]
        for h in hilos:
            h.start()
        for h in hilos:
            h.join()
        return respuestas

    def a_la_vez(self):
        print("Dos envíos a la vez, %d rondas" % RONDAS)
        for ronda in range(1, RONDAS + 1):
            n = self.ultimo + 1
            cartas = [carta(producto("A%d" % ronda)), carta(producto("B%d" % ronda))]
            codigos = [x.codigo for x in self.juntos((n, cartas[0]), (n, cartas[1]))]
            queda = self.leer().json()
            self.comprobar("ronda %d, mismo número: entra uno" % ronda, sorted(codigos) == [200, 409], str(codigos))
            self.comprobar(
                "ronda %d: queda entera la que entró" % ronda,
                any(c == 200 and queda == dict(dato, numero=n) for c, dato in zip(codigos, cartas)), "no coincide",
            )

            codigos = [x.codigo for x in self.juntos((n + 1, cartas[0]), (n + 2, cartas[1]))]
            self.comprobar("ronda %d, dos números: entra el mayor" % ronda, codigos[1] == 200 and codigos[0] in (200, 409), str(codigos))
            self.comprobar("ronda %d: queda entero el mayor" % ronda, self.tiene(cartas[1], n + 2), "no coincide")
            self.ultimo = n + 2

    def seguidos(self):
        print("Dos envíos en el mismo segundo")
        for _ in range(8):
            # Recién empezado un segundo del servidor hay sitio para los dos.
            time.sleep(1 - time.time() % 1)
            a = self.enviar(self.ultimo + 1, carta(producto("PRIMERO")))
            hora = self.leer().cabecera("Last-Modified")
            b = self.enviar(self.ultimo + 2, carta(producto("SEGUNDO")))
            self.ultimo += 2
            if a.codigo != 200 or b.codigo != 200 or a.cabecera("Date") == b.cabecera("Date"):
                break
        self.comprobar("entran los dos", (a.codigo, b.codigo) == (200, 200), "%s y %s" % (a.codigo, b.codigo))
        self.comprobar("queda el segundo", self.tiene(carta(producto("SEGUNDO")), self.ultimo), "no coincide")
        if a.cabecera("Date") != b.cabecera("Date"):
            print("  aviso  la conexión es lenta y no han caído en el mismo segundo")
        # Apache no enseña horas futuras: la del segundo se ve cuando llega.
        time.sleep(2.1)
        despues = self.leer().cabecera("Last-Modified")
        self.comprobar("Last-Modified es otro", bool(hora) and hora != despues, "«%s» y «%s»" % (hora, despues))

    def de_pruebas(self):
        """Se niega a seguir si en la carpeta hay una carta que no sea de aquí."""
        r = self.leer()
        c = r.json()
        if r.codigo == 404:
            return
        if r.codigo != 200:
            raise NoSePuedeProbar("no se sabe qué carta hay: carta.json responde %s" % r.codigo)
        if not isinstance(c, dict):
            raise NoSePuedeProbar("carta.json está dañada y no se sabe si era de pruebas: bórrala, o usa --recuperar-danada")
        if c.get("apagada") is not True and c.get("generada") != HORA_DE_PRUEBA:
            raise NoSePuedeProbar("la carta de esa carpeta NO es de estas pruebas ni está apagada. No se ha enviado nada")

    def recuperar(self):
        """La carta se ha dañado a mano: el número guardado aparte vale, y el siguiente envío la repone."""
        r = self.leer()
        if r.codigo != 200 or isinstance(r.json(), dict):
            raise NoSePuedeProbar("carta.json no está dañada (responde %s): vacíala antes. No se ha enviado nada" % r.codigo)
        print("Recuperación de una carta dañada")
        r = self.enviar(1, carta())
        ultimo = (r.json() or {}).get("ultimo")
        if self.comprobar("el número no se ha perdido", r.codigo == 409 and isinstance(ultimo, int), "código %s" % r.codigo):
            self.ultimo = ultimo
        else:
            self.ultimo = 1
        self.aceptada("el siguiente envío la repone", carta())
        self.aceptada("la carpeta queda apagada", APAGADA)

    def auxiliares(self):
        print("Ficheros que no deben enseñar nada")
        self.aceptada("carta con la marca de prueba", carta())
        for fichero in AUXILIARES:
            r = self.web.pedir("GET", fichero)
            texto = r.cuerpo.decode("utf-8", "replace")
            mal = []
            if r.codigo == 200 and texto:
                mal.append("devuelve contenido")
            elif r.codigo not in (200, 403, 404):
                mal.append("código %s" % r.codigo)
            if self.limpio(texto) != texto:
                mal.append("ENSEÑA LA CLAVE")
            if "<?php" in texto or MARCA in texto:
                mal.append("enseña su contenido")
            if r.cabecera("X-Powered-By"):
                mal.append("dice la versión de PHP")
            self.comprobar("%s (%s)" % (fichero, r.codigo), not mal, "; ".join(mal))


def leer_clave(ruta):
    try:
        with open(ruta, encoding="utf-8") as f:
            texto = f.read()
    except (OSError, UnicodeDecodeError):
        raise NoSePuedeProbar("no se puede leer el fichero de la clave")
    m = re.search(r"^\s*return\s+(['\"])(.*?)\1\s*;", texto, re.MULTILINE)
    if not m or not herramienta.clave_bien(m.group(2)):
        raise NoSePuedeProbar("en ese fichero no hay una clave válida (se crea con web/herramientas/clave.py)")
    return m.group(2)


def comprobar_vector(clave):
    """La firma de este programa y la de la caja salen del mismo vector, y su clave, que es pública, no se usa."""
    with open(os.path.join(AQUI, "vector.json"), encoding="utf-8") as f:
        v = json.load(f)
    if not herramienta.clave_bien(v["clave"]) or firmar(v["clave"], v["numero"], v["cuerpo"].encode("utf-8")) != v["firma"]:
        raise NoSePuedeProbar("vector.json no cuadra: la firma de este programa no es la acordada")
    if clave == v["clave"]:
        raise NoSePuedeProbar("esa clave es la pública de vector.json: crea otra con web/herramientas/clave.py")


def main():
    p = argparse.ArgumentParser(description="Prueba el receptor de la carta en una carpeta de PRUEBAS. Sobrescribe su carta.")
    p.add_argument("url", help="dirección de la carpeta de pruebas")
    p.add_argument("clave", help="ruta del clave.php de esa carpeta en este PC")
    p.add_argument("--si-es-de-pruebas", action="store_true", help="confirma que la carta de esa carpeta se puede perder")
    p.add_argument("--recuperar-danada", action="store_true", help="solo prueba a reponer una carta.json vaciada a mano")
    args = p.parse_args()
    # Una consola de Windows en otra codificación no debe parar la prueba a medias.
    sys.stdout.reconfigure(errors="replace")

    print("Esta prueba SOBRESCRIBE la carta de %s y la deja apagada." % args.url)
    if not args.si_es_de_pruebas:
        print("Si es una carpeta de pruebas, repite la orden con --si-es-de-pruebas. No se ha enviado nada.")
        return 2
    try:
        clave = leer_clave(args.clave)
        comprobar_vector(clave)
        prueba = Prueba(Web(args.url), clave)
        if args.recuperar_danada:
            prueba.recuperar()
        else:
            prueba.de_pruebas()
            prueba.arranque()
            prueba.todo()
    except NoSePuedeProbar as e:
        print("No se puede probar: %s." % e)
        return 2
    print("\n%d comprobaciones, %d fallos." % (prueba.hechas, prueba.fallos))
    return 1 if prueba.fallos else 0


if __name__ == "__main__":
    sys.exit(main())
