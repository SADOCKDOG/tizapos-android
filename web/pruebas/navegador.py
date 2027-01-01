# -*- coding: utf-8 -*-
"""Lo justo del protocolo de depuración de Chrome y Edge, solo con la biblioteca estándar."""
import base64
import json
import os
import shutil
import socket
import struct
import subprocess
import tempfile
import time
import urllib.request

RUTAS = [
    r"C:\Program Files\Google\Chrome\Application\chrome.exe",
    r"C:\Program Files (x86)\Google\Chrome\Application\chrome.exe",
    r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
    "google-chrome", "chromium", "microsoft-edge",
]


class Canal:
    """Un WebSocket de cliente."""

    def __init__(self, url):
        servidor, ruta = url[len("ws://"):].split("/", 1)
        maquina, puerto = servidor.split(":")
        self.s = socket.create_connection((maquina, int(puerto)), timeout=30)
        clave = base64.b64encode(os.urandom(16)).decode()
        self.s.sendall((f"GET /{ruta} HTTP/1.1\r\nHost: {servidor}\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                        f"Sec-WebSocket-Key: {clave}\r\nSec-WebSocket-Version: 13\r\n\r\n").encode())
        self.f = self.s.makefile("rb")
        if b"101" not in self.f.readline():
            raise RuntimeError("el navegador no acepta la conexión")
        while self.f.readline().strip():
            pass

    def enviar(self, texto):
        datos, mascara = texto.encode(), os.urandom(4)
        n = len(datos)
        cabeza = b"\x81" + (bytes([0x80 | n]) if n < 126 else b"\xfe" + struct.pack(">H", n) if n < 65536
                            else b"\xff" + struct.pack(">Q", n))
        self.s.sendall(cabeza + mascara + bytes(b ^ mascara[i % 4] for i, b in enumerate(datos)))

    def recibir(self):
        entero = b""
        while True:
            a, b = self.f.read(2)
            n = b & 127
            if n == 126:
                n = struct.unpack(">H", self.f.read(2))[0]
            elif n == 127:
                n = struct.unpack(">Q", self.f.read(8))[0]
            datos = self.f.read(n)
            if a & 15 in (0, 1):
                entero += datos
                if a & 0x80:
                    return entero.decode()
            elif a & 15 == 8:
                raise RuntimeError("el navegador ha cerrado la conexión")


class Navegador:
    def __init__(self):
        exe = next((r for r in map(lambda r: r if os.path.isfile(r) else shutil.which(r), RUTAS) if r), None)
        if not exe:
            raise RuntimeError("no hay Chrome ni Edge instalados")
        self.perfil = tempfile.mkdtemp(prefix="carta-navegador-")
        self.proceso = subprocess.Popen([
            exe, "--headless=new", "--remote-debugging-port=0", f"--user-data-dir={self.perfil}", "--no-first-run",
            "--no-default-browser-check", "--disable-extensions", "--disable-sync", "--disable-component-update",
            "--disable-background-networking", "--hide-scrollbars",
            # Con varias pestañas, los relojes de las que no están delante irían a saltos.
            "--disable-background-timer-throttling", "--disable-renderer-backgrounding", "--disable-backgrounding-occluded-windows",
            # Nada sale de este equipo, tampoco lo que el navegador quiera pedir por su cuenta.
            "--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1", "about:blank",
        ], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        try:
            fichero = os.path.join(self.perfil, "DevToolsActivePort")
            limite = time.time() + 30
            while not (os.path.exists(fichero) and open(fichero).read().count("\n")):
                if time.time() > limite:
                    raise RuntimeError("el navegador no arranca")
                time.sleep(0.1)
            self.puerto = open(fichero).read().split("\n")[0]
        except BaseException:
            self.cerrar()
            raise

    def _http(self, ruta, metodo="GET"):
        peticion = urllib.request.Request(f"http://127.0.0.1:{self.puerto}{ruta}", method=metodo)
        with urllib.request.build_opener(urllib.request.ProxyHandler({})).open(peticion, timeout=30) as r:
            return json.loads(r.read())

    def pestana(self):
        nueva = self._http("/json/new?about:blank", "PUT")
        return Pestana(nueva["webSocketDebuggerUrl"], lambda: any(p["id"] == nueva["id"] for p in self._http("/json/list")))

    def cerrar(self):
        """Cierra este navegador y borra su perfil. Los del usuario son otros procesos."""
        try:
            canal = Canal(self._http("/json/version")["webSocketDebuggerUrl"])
            canal.enviar(json.dumps({"id": 1, "method": "Browser.close"}))
            self.proceso.wait(15)
        except Exception:
            self.proceso.kill()
            self.proceso.wait(15)
        for _ in range(20):
            shutil.rmtree(self.perfil, ignore_errors=True)
            if not os.path.exists(self.perfil):
                break
            time.sleep(0.25)


class Pestana:
    def __init__(self, url, sigue):
        self.canal, self.n, self.consola, self.sigue = Canal(url), 0, [], sigue
        for dominio in ("Page", "Runtime", "Network", "Log"):
            self.orden(dominio + ".enable")

    def orden(self, metodo, **parametros):
        self.n += 1
        self.canal.enviar(json.dumps({"id": self.n, "method": metodo, "params": parametros}))
        while True:
            m = json.loads(self.canal.recibir())
            if m.get("method") == "Runtime.exceptionThrown":
                self.consola.append(json.dumps(m["params"]["exceptionDetails"], ensure_ascii=False)[:600])
            if m.get("id") == self.n:
                if "error" in m:
                    raise RuntimeError(f"{metodo}: {m['error']}")
                return m["result"]

    def js(self, codigo):
        r = self.orden("Runtime.evaluate", expression=codigo, returnByValue=True, awaitPromise=True)
        if "exceptionDetails" in r:
            raise RuntimeError(json.dumps(r["exceptionDetails"], ensure_ascii=False)[:800])
        return r["result"].get("value")

    def antes_de_cargar(self, codigo):
        self.orden("Page.addScriptToEvaluateOnNewDocument", source=codigo)

    def tamano(self, ancho, alto):
        self.orden("Emulation.setDeviceMetricsOverride", width=ancho, height=alto, deviceScaleFactor=1, mobile=ancho < 700)

    def capturar(self, ruta):
        with open(ruta, "wb") as f:
            f.write(base64.b64decode(self.orden("Page.captureScreenshot", format="png")["data"]))

    def cerrar(self):
        try:
            self.orden("Page.close")
        except (RuntimeError, OSError, ValueError):
            pass
        self.canal.s.close()
        # Hasta que no desaparece sigue leyendo carta.json, y se mezclaría con la siguiente.
        fin = time.time() + 10
        while self.sigue() and time.time() < fin:
            time.sleep(0.02)
