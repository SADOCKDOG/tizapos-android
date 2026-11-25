# -*- coding: utf-8 -*-
"""Pruebas de generar_generos.py. Solo datos inventados, en bases temporales.

Uso (desde la raíz del repositorio):
    python -I tools/inventario/test_generar_generos.py -v
"""
import contextlib
import hashlib
import io
import json
import os
import sqlite3
import sys
import tempfile
import unittest

# Con `python -I` el directorio del script no entra solo en sys.path.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from generar_generos import ErrorRevision, generar, main  # noqa: E402


class PruebasGenerarGeneros(unittest.TestCase):
    def setUp(self):
        self.carpeta = tempfile.TemporaryDirectory()
        self.addCleanup(self.carpeta.cleanup)
        self.base = os.path.join(self.carpeta.name, "base.db")

    def crear_base(self, filas):
        con = sqlite3.connect(self.base)
        con.execute(
            "CREATE TABLE productos_stock (id TEXT PRIMARY KEY, nombre TEXT, unidad TEXT)"
        )
        con.executemany("INSERT INTO productos_stock VALUES (?, ?, ?)", filas)
        con.commit()
        con.close()

    def base_basica(self):
        self.crear_base([("a", "Aceite", "L"), ("b", "Pan", "UD")])

    def test_sin_revision_saca_todos_en_orden(self):
        self.base_basica()
        self.assertEqual(
            generar(self.base, {}),
            [{"nombre": "Aceite", "unidad": "L"}, {"nombre": "Pan", "unidad": "UD"}],
        )

    def test_excluir(self):
        self.base_basica()
        self.assertEqual(
            generar(self.base, {"excluir": ["a"]}),
            [{"nombre": "Pan", "unidad": "UD"}],
        )

    def test_unir_conserva_el_que_queda(self):
        self.crear_base(
            [("p1", "Pan de montao", "UD"), ("p2", "Pan de serranito", "UD")]
        )
        self.assertEqual(
            generar(self.base, {"unir": {"p1": ["p2"]}}),
            [{"nombre": "Pan de montao", "unidad": "UD"}],
        )

    def test_cambiar_unidad(self):
        self.base_basica()
        self.assertEqual(
            generar(self.base, {"unidad": {"b": "KG"}}),
            [{"nombre": "Aceite", "unidad": "L"}, {"nombre": "Pan", "unidad": "KG"}],
        )

    def test_id_desconocido_falla(self):
        self.base_basica()
        revisiones = [
            {"excluir": ["zzz"]},
            {"unir": {"zzz": ["a"]}},
            {"unir": {"a": ["zzz"]}},
            {"unidad": {"zzz": "KG"}},
        ]
        for revision in revisiones:
            with self.subTest(revision=revision):
                with self.assertRaises(ErrorRevision) as ctx:
                    generar(self.base, revision)
                self.assertIn("zzz", str(ctx.exception))

    def test_nombre_repetido_falla(self):
        self.crear_base([("a", "Pan", "UD"), ("b", "  pan ", "UD")])
        with self.assertRaises(ErrorRevision):
            generar(self.base, {})

    def test_unidad_no_valida_falla(self):
        self.base_basica()
        with self.assertRaises(ErrorRevision):
            generar(self.base, {"unidad": {"b": "CAJA"}})

    def test_base_se_abre_solo_lectura(self):
        self.base_basica()

        def huella():
            with open(self.base, "rb") as f:
                return hashlib.sha256(f.read()).hexdigest()

        antes = huella()
        generar(self.base, {"excluir": ["a"]})
        self.assertEqual(antes, huella())

    def test_main_escribe_el_fichero_y_resume(self):
        self.crear_base(
            [
                ("a", "Aceite", "L"),
                ("b", "Pan", "UD"),
                ("c", "Sal", "KG"),
                ("d", "Sal gorda", "KG"),
            ]
        )
        revision = os.path.join(self.carpeta.name, "revision.json")
        salida = os.path.join(self.carpeta.name, "generos.json")
        with open(revision, "w", encoding="utf-8") as f:
            json.dump({"excluir": ["a"], "unir": {"c": ["d"]}}, f)
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            codigo = main([self.base, revision, salida])
        self.assertEqual(codigo, 0)
        with open(salida, "rb") as f:
            crudo = f.read()
        self.assertFalse(crudo.startswith(b"\xef\xbb\xbf"))
        self.assertNotIn(b"\r", crudo)
        self.assertEqual(
            json.loads(crudo.decode("utf-8")),
            {
                "version": 1,
                "generos": [
                    {"nombre": "Pan", "unidad": "UD"},
                    {"nombre": "Sal", "unidad": "KG"},
                ],
            },
        )
        texto = out.getvalue()
        self.assertIn("2 géneros", texto)
        self.assertIn("1 excluido", texto)
        self.assertIn("1 unido", texto)

    def test_main_con_error_devuelve_1(self):
        self.base_basica()
        revision = os.path.join(self.carpeta.name, "revision.json")
        salida = os.path.join(self.carpeta.name, "generos.json")
        with open(revision, "w", encoding="utf-8") as f:
            json.dump({"excluir": ["zzz"]}, f)
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            codigo = main([self.base, revision, salida])
        self.assertEqual(codigo, 1)
        self.assertIn("zzz", out.getvalue())
        self.assertFalse(os.path.exists(salida))


if __name__ == "__main__":
    unittest.main()
