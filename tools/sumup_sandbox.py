#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Prueba el cobro con lector contra el sandbox de SumUp, sin intermediarios.

Hace las mismas llamadas que hara el adaptador de SumUp en la app (ADR 0003):
mandar un importe al lector, consultar el resultado y cancelar. Sirve para
validar la clave y el flujo antes de escribir el adaptador.

La clave se lee de local.properties (ignorado por git) y solo viaja a
api.sumup.com. Nunca se imprime.

    sumup.apiKey=...
    sumup.merchantCode=...     # opcional: si falta, se busca con "comercios"

Uso:
    python tools/sumup_sandbox.py                       # comercios y lectores
    python tools/sumup_sandbox.py comercios
    python tools/sumup_sandbox.py lectores
    python tools/sumup_sandbox.py cobrar 100 [reader_id]   # 1,00 EUR
    python tools/sumup_sandbox.py estado <client_transaction_id>
    python tools/sumup_sandbox.py cancelar <reader_id>
"""
import io
import json
import os
import sys
import urllib.error
import urllib.request

BASE = "https://api.sumup.com"
PROPIEDADES = os.path.join(os.path.dirname(__file__), "..", "local.properties")


def leer_propiedades():
    props = {}
    if not os.path.exists(PROPIEDADES):
        return props
    for linea in io.open(PROPIEDADES, encoding="utf-8"):
        linea = linea.strip()
        if not linea or linea.startswith("#") or "=" not in linea:
            continue
        clave, valor = linea.split("=", 1)
        # Un comentario al final de la linea no forma parte del valor.
        props[clave.strip()] = valor.split(" #")[0].strip()
    return props


def llamar(metodo, ruta, clave, cuerpo=None):
    datos = json.dumps(cuerpo).encode("utf-8") if cuerpo is not None else None
    peticion = urllib.request.Request(BASE + ruta, data=datos, method=metodo)
    peticion.add_header("Authorization", "Bearer " + clave)
    peticion.add_header("Accept", "application/json")
    peticion.add_header("User-Agent", "la-terraza-tpv/sandbox")
    if datos is not None:
        peticion.add_header("Content-Type", "application/json")
    try:
        with urllib.request.urlopen(peticion, timeout=20) as r:
            texto = r.read().decode("utf-8")
            return r.status, json.loads(texto) if texto else None
    except urllib.error.HTTPError as e:
        texto = e.read().decode("utf-8", "replace")
        try:
            return e.code, json.loads(texto)
        except ValueError:
            return e.code, texto


def mostrar(estado, datos):
    print("HTTP %d" % estado)
    print(json.dumps(datos, indent=2, ensure_ascii=False)
          if not isinstance(datos, str) else datos)


def comercios(clave):
    estado, datos = llamar("GET", "/v0.1/memberships", clave)
    if estado != 200:
        mostrar(estado, datos)
        return []
    codigos = []
    for m in (datos or {}).get("items", []):
        recurso = m.get("resource", {})
        if recurso.get("type") == "merchant":
            codigos.append(recurso.get("id"))
            print("Comercio: %s  (%s, %s)" % (
                recurso.get("id"), recurso.get("name", "sin nombre"),
                m.get("status", "?")))
    if not codigos:
        print("La clave no tiene ningun comercio asociado.")
    return codigos


def lectores(clave, comercio):
    estado, datos = llamar(
        "GET", "/v0.1/merchants/%s/readers" % comercio, clave)
    if estado != 200:
        mostrar(estado, datos)
        return []
    items = (datos or {}).get("items", [])
    for r in items:
        print("Lector: %s  nombre=%s  estado=%s  modelo=%s" % (
            r.get("id"), r.get("name"), r.get("status"),
            (r.get("device") or {}).get("model")))
    if not items:
        print("No hay lectores. Crea el lector virtual en el panel del sandbox.")
    return [r.get("id") for r in items]


def main(args):
    props = leer_propiedades()
    clave = props.get("sumup.apiKey")
    if not clave or clave == "...":
        print("Falta sumup.apiKey en local.properties.")
        return 1
    if clave.startswith("sup_pk_"):
        # La clave publica es para widgets web; la API siempre responde 401.
        print("sumup.apiKey es la clave publica (sup_pk_). Usa la secreta (sup_sk_).")
        return 1

    orden = args[0] if args else "todo"
    comercio = props.get("sumup.merchantCode")
    if orden == "comercios":
        return 0 if comercios(clave) else 1
    if not comercio:
        encontrados = comercios(clave)
        if len(encontrados) != 1:
            print("Pon sumup.merchantCode en local.properties.")
            return 1
        comercio = encontrados[0]
        print("Usando el comercio %s. Anotalo en local.properties.\n" % comercio)

    if orden in ("todo", "lectores"):
        return 0 if lectores(clave, comercio) else 1

    if orden == "cobrar":
        if len(args) < 2 or not args[1].isdigit() or int(args[1]) <= 0:
            print("Indica el importe en centimos: cobrar 100")
            return 1
        lector = args[2] if len(args) > 2 else None
        if not lector:
            ids = lectores(clave, comercio)
            if len(ids) != 1:
                print("Indica el lector: cobrar %s <reader_id>" % args[1])
                return 1
            lector = ids[0]
        cuerpo = {
            "description": "Prueba TPV La Terraza",
            "total_amount": {
                "currency": "EUR", "minor_unit": 2, "value": int(args[1])},
        }
        estado, datos = llamar(
            "POST", "/v0.1/merchants/%s/readers/%s/checkout"
            % (comercio, lector), clave, cuerpo)
        mostrar(estado, datos)
        if estado in (200, 201):
            print("\nAprueba en el lector y consulta: estado %s"
                  % ((datos or {}).get("data") or {}).get(
                      "client_transaction_id", "<client_transaction_id>"))
        return 0 if estado in (200, 201) else 1

    if orden == "estado" and len(args) == 2:
        # La Cloud API no expone el estado del checkout: el resultado es la
        # transaccion que crea, buscada por el id que devolvio "cobrar".
        estado, datos = llamar(
            "GET", "/v2.1/merchants/%s/transactions?client_transaction_id=%s"
            % (comercio, args[1]), clave)
        if estado == 200 and isinstance(datos, dict):
            print("Transaccion %s: %s  %.2f %s" % (
                datos.get("transaction_code"), datos.get("status"),
                datos.get("amount", 0), datos.get("currency")))
            return 0
        mostrar(estado, datos)
        return 1

    if orden == "cancelar" and len(args) == 2:
        estado, datos = llamar(
            "POST", "/v0.1/merchants/%s/readers/%s/terminate"
            % (comercio, args[1]), clave)
        mostrar(estado, datos)
        return 0 if estado in (200, 202, 204) else 1

    print(__doc__)
    return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
