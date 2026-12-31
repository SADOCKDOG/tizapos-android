#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Lo que probar_receptor.py no puede provocar por HTTP: cartas dañadas, cerrojos y temporales abandonados, claves que no
valen y dos envíos que se pisan con esperas metidas a propósito, como en un disco en red.

Necesita PHP y Linux. Copia el receptor a una carpeta temporal y lo sirve con el servidor de pruebas de PHP, solo en
127.0.0.1. No toca ninguna carta de verdad.

Uso:
    python3 web/pruebas/probar_local.py [--receptor RUTA/recibir.php]
"""
import argparse
import atexit
import json
import os
import shutil
import signal
import socket
import subprocess
import sys
import tempfile
import threading
import time

import probar_receptor as pr

ESPERAS = """
function pausa(): void { usleep(random_int(0, 120000)); }
function escribirLento($f, string $s) { pausa(); $n = fwrite($f, $s); pausa(); return $n; }
function renombrarLento(string $a, string $b): bool { pausa(); return rename($a, $b); }
function leerUltimoLento(): int { $n = leerUltimo(); pausa(); return $n; }
"""


def con_esperas(php):
    """Una espera al azar entre leer, escribir y renombrar."""
    for a, b in (("fwrite(", "escribirLento("), ("rename(", "renombrarLento("), ("= leerUltimo()", "= leerUltimoLento()")):
        assert a in php, a
        php = php.replace(a, b)
    return php + ESPERAS


def sin_cerrojo(php):
    """El cerrojo no excluye a nadie, como flock en el disco del servidor."""
    hechos = 0
    for a, b in (
        ("!flock($cerrojo, LOCK_EX)", "false"),
        ("= tomarCerrojo($ahora)", "= 'nadie'"), ("idCerrojo() !== $cerrojo", "false"),
    ):
        hechos += php.count(a)
        php = php.replace(a, b)
    assert hechos in (1, 2), hechos
    return php


class Servidor:
    def __init__(self, php, clave):
        self.base = tempfile.mkdtemp(prefix="carta-local-")
        self.carpeta = os.path.join(self.base, "carta")
        os.mkdir(self.carpeta)
        self.poner("recibir.php", php)
        self.poner("clave.php", "<?php\nreturn '%s';\n" % clave)
        with socket.socket() as s:
            s.bind(("127.0.0.1", 0))
            puerto = s.getsockname()[1]
        self.proceso = subprocess.Popen(
            ["php", "-d", "opcache.enable=0", "-S", "127.0.0.1:%d" % puerto, "-t", self.base],
            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, start_new_session=True,
            env=dict(os.environ, PHP_CLI_SERVER_WORKERS="10"),
        )
        atexit.register(self.cerrar)
        self.url = "http://127.0.0.1:%d/carta/" % puerto
        for _ in range(100):
            try:
                socket.create_connection(("127.0.0.1", puerto), 1).close()
                return
            except OSError:
                time.sleep(0.05)
        raise RuntimeError("PHP no arranca")

    def ruta(self, nombre):
        return os.path.join(self.carpeta, nombre)

    def poner(self, nombre, contenido, hace=0):
        datos = contenido.encode("utf-8") if isinstance(contenido, str) else contenido
        with open(self.ruta(nombre), "wb") as f:
            f.write(datos)
        self.envejecer(nombre, hace)

    def carpeta_en(self, nombre, hace=0):
        os.mkdir(self.ruta(nombre))
        self.envejecer(nombre, hace)

    def envejecer(self, nombre, hace):
        t = time.time() - hace
        os.utime(self.ruta(nombre), (t, t))

    def leer(self, nombre="carta.json"):
        with open(self.ruta(nombre), "rb") as f:
            return f.read()

    def restos(self):
        return sorted(n for n in os.listdir(self.carpeta) if n.startswith(".carta.") and n != ".carta.numero")

    def cerrar(self):
        atexit.unregister(self.cerrar)
        os.killpg(self.proceso.pid, signal.SIGKILL)
        self.proceso.wait()
        shutil.rmtree(self.base)


class Vigia(threading.Thread):
    """Lee carta.json sin parar: en ningún momento puede estar vacía, a medias o mezclada."""

    def __init__(self, servidor, validas):
        super().__init__()
        self.servidor, self.validas = servidor, validas
        self.malas, self.leidas, self.fin = 0, 0, threading.Event()

    def run(self):
        while not self.fin.is_set():
            try:
                c = json.loads(self.servidor.leer())
                c.pop("numero")
                bien = c in self.validas
            except (OSError, ValueError, KeyError):
                bien = False
            self.leidas += 1
            self.malas += not bien
            time.sleep(0.002)


def codigos(respuestas):
    return sorted(r.codigo for r in respuestas)


class Local:
    def __init__(self, php):
        self.php = php
        self.hechas = self.fallos = 0

    def abrir(self, php=None, clave=None):
        clave = clave or pr.herramienta.crear()
        s = Servidor(php or self.php, clave)
        return s, pr.Prueba(pr.Web(s.url), clave)

    def cerrar(self, s, p):
        self.hechas += p.hechas
        self.fallos += p.fallos
        s.cerrar()

    def simultaneos(self, titulo, php, excluye):
        print(titulo)
        s, p = self.abrir(php)
        a, b = pr.CARTA_COMPLETA, pr.carta(pr.producto("B" * 150), pr.producto("C"))
        p.aceptada("primera carta", a)
        vigia = Vigia(s, [a, b])
        vigia.start()
        vistos = []
        for _ in range(15):
            n = p.ultimo + 1
            mismo = codigos(p.juntos((n, a), (n, b)))
            distinto = p.juntos((n + 1, a), (n + 2, b))
            vistos.append(mismo == [200, 409] and distinto[1].codigo == 200 and distinto[0].codigo in (200, 409) and p.tiene(b, n + 2)
                          if excluye else set(mismo + codigos(distinto)) <= {200, 409})
            p.ultimo = n + 2
        vigia.fin.set()
        vigia.join()
        p.comprobar("15 rondas con la respuesta debida", all(vistos), "%d mal" % vistos.count(False))
        p.comprobar("carta.json siempre completa (%d lecturas)" % vigia.leidas, vigia.malas == 0, "%d mal" % vigia.malas)
        p.aceptada("después sigue recibiendo", a)
        p.comprobar("no quedan restos", s.restos() == [], str(s.restos()))
        self.cerrar(s, p)

    def danada(self):
        print("Carta dañada")
        s, p = self.abrir()
        p.aceptada("primera carta", pr.carta())
        for que, contenido in (
            ("vacía", b""), ("a medias", b'{"version":1,"gen'), ("sin número", b"{}"), ("nula", b"null"),
            ("con un número de texto", b'{"numero":"5"}'), ("con un número imposible", b'{"numero":9000000000000000000}'), ("con basura", b"\xff\x00\xfe"),
        ):
            s.poner("carta.json", contenido)
            p.respuesta("%s: el repetido sigue sin entrar" % que, p.enviar(p.ultimo, pr.carta()), 409, {"ultimo": p.ultimo})
            p.aceptada("%s: entra el siguiente" % que, pr.carta())
        for contenido in (b"", b"hola\n", b"9999999", b"-3\n"):
            s.poner(".carta.numero", contenido)
            p.respuesta("número aparte dañado %r: manda el de la carta" % contenido, p.enviar(p.ultimo, pr.carta()), 409, {"ultimo": p.ultimo})
        s.poner(".carta.numero", "%d\n" % (p.ultimo + 50))
        p.respuesta("se usa el mayor de los dos", p.enviar(p.ultimo + 50, pr.carta()), 409, {"ultimo": p.ultimo + 50})
        s.poner("carta.json", b"")
        s.poner(".carta.numero", b"")
        p.ultimo = 0
        p.aceptada("sin ningún número legible, acepta", pr.carta())
        self.cerrar(s, p)

    def cerrojo(self):
        print("Cerrojo")
        s, p = self.abrir()
        p.aceptada("primera carta", pr.carta())
        s.carpeta_en(".carta.cerrojo")
        antes, t = s.leer(), time.time()
        p.respuesta("cogido por otro: 503", p.enviar(p.ultimo + 1, pr.APAGADA), 503)
        p.comprobar("espera con límite", 2 < time.time() - t < 8, "%.1f s" % (time.time() - t))
        p.comprobar("no toca la carta ni el cerrojo ajeno", s.leer() == antes and s.restos() == [".carta.cerrojo"], str(s.restos()))
        s.envejecer(".carta.cerrojo", 3600)
        p.aceptada("abandonado: se toma", pr.carta())
        s.carpeta_en(".carta.cerrojo", -3600)
        p.aceptada("con fecha futura: se toma", pr.carta())

        s.carpeta_en(".carta.cerrojo", 3600)
        estado = os.stat(s.ruta(".carta.cerrojo"))
        relevo = ".carta.relevo.%d-%d" % (estado.st_ino, estado.st_mtime)
        s.carpeta_en(relevo, 3600)
        p.aceptada("abandonado dos veces, a mitad del relevo: se toma", pr.carta())
        p.comprobar("no quedan restos", s.restos() == [], str(s.restos()))

        # rename falla con carta.json convertida en carpeta: un error a mitad tiene que soltar el cerrojo.
        os.remove(s.ruta("carta.json"))
        s.carpeta_en("carta.json")
        s.poner("carta.json/x", "x")
        p.respuesta("error al guardar", p.enviar(p.ultimo + 1, pr.carta()), 500)
        p.comprobar("el error suelta el cerrojo y borra lo suyo", s.restos() == [], str(s.restos()))
        shutil.rmtree(s.ruta("carta.json"))
        p.ultimo += 1
        p.aceptada("y después sigue recibiendo", pr.carta())
        self.cerrar(s, p)

        s, p = self.abrir(con_esperas(self.php))
        p.aceptada("primera carta", pr.carta())
        mal = []
        for _ in range(8):
            s.carpeta_en(".carta.cerrojo", 3600)
            n = p.ultimo + 1
            c = codigos(p.juntos(*[(n, pr.carta(pr.producto("P%d" % i))) for i in range(6)]))
            if c != [200] + [409] * 5:
                mal.append(c)
            p.ultimo = n
        p.comprobar("seis a la vez con uno abandonado: entra uno solo, 8 rondas", not mal, str(mal))
        self.cerrar(s, p)

    def temporales(self):
        print("Temporales y hora")
        s, p = self.abrir()
        s.poner(".carta.tmp", "de la versión anterior", 3600)
        s.poner(".carta.tmp.viejo", "a medias", 3600)
        s.poner(".carta.tmp.reciente", "de otro", 30)
        s.carpeta_en(".carta.relevo.1-1", 3600)
        p.aceptada("carta", pr.carta())
        p.comprobar("borra solo los abandonados", s.restos() == [".carta.tmp.reciente"], str(s.restos()))
        os.remove(s.ruta(".carta.tmp.reciente"))
        horas = []
        for i in range(4):
            p.enviar(p.ultimo + 1, pr.carta())
            p.ultimo += 1
            horas.append(int(os.stat(s.ruta("carta.json")).st_mtime))
        p.comprobar("cuatro seguidos, cuatro horas distintas", horas == sorted(set(horas)), str(horas))
        p.enviar(p.ultimo, pr.carta())
        p.comprobar("un 409 no deja restos", s.restos() == [], str(s.restos()))
        self.cerrar(s, p)

    def claves(self):
        print("Claves que no valen")
        with open(os.path.join(pr.AQUI, "vector.json"), encoding="utf-8") as f:
            publica = json.load(f)["clave"]
        for que, clave in (("la pública de vector.json", publica), ("la del ejemplo", "AQUI-VA-LA-CLAVE-DE-28-CARACTERES")):
            s, p = self.abrir(clave=clave)
            p.respuesta(que, p.enviar(1, pr.carta()), 500)
            p.comprobar("%s: no guarda nada" % que, not os.path.exists(s.ruta("carta.json")))
            self.cerrar(s, p)


def main():
    a = argparse.ArgumentParser(description="Pruebas locales del receptor de la carta (Linux con PHP).")
    a.add_argument("--receptor", default=os.path.join(pr.AQUI, "..", "carta", "recibir.php"))
    with open(a.parse_args().receptor, encoding="utf-8") as f:
        php = f.read()
    local = Local(php)
    local.simultaneos("Dos a la vez", php, True)
    local.simultaneos("Dos a la vez, con esperas", con_esperas(php), True)
    local.simultaneos("Dos a la vez, con esperas y sin cerrojo", con_esperas(sin_cerrojo(php)), False)
    local.danada()
    local.cerrojo()
    local.temporales()
    local.claves()
    print("\n%d comprobaciones, %d fallos." % (local.hechas, local.fallos))
    return 1 if local.fallos else 0


if __name__ == "__main__":
    sys.exit(main())
