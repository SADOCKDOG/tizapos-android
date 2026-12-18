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

    def crear_base(self, filas, escandallos=()):
        """filas: (id, nombre, categoria, unidad); escandallos: (producto_stock_id, estado_cantidad)."""
        con = sqlite3.connect(self.base)
        con.execute(
            "CREATE TABLE productos_stock (id TEXT PRIMARY KEY, nombre TEXT NOT NULL, "
            "categoria TEXT, unidad TEXT NOT NULL, notas TEXT)"
        )
        con.execute(
            "CREATE TABLE escandallos (id INTEGER PRIMARY KEY, producto_stock_id TEXT, "
            "estado_cantidad TEXT)"
        )
        con.executemany(
            "INSERT INTO productos_stock (id, nombre, categoria, unidad) VALUES (?, ?, ?, ?)", filas
        )
        con.executemany(
            "INSERT INTO escandallos (producto_stock_id, estado_cantidad) VALUES (?, ?)", escandallos
        )
        con.commit()
        con.close()

    def base_basica(self):
        self.crear_base([("a", "Aceite", "Despensa y salsas", "L"), ("b", "Pan", "Panadería", "UD")])

    def test_sin_revision_saca_todos_en_orden_con_su_clasificacion(self):
        self.base_basica()
        self.assertEqual(
            generar(self.base, {}),
            [
                {"nombre": "Aceite", "unidad": "L", "familia": "Despensa y salsas",
                 "tipo": "MATERIA_PRIMA", "ubicacion": "Almacén"},
                {"nombre": "Pan", "unidad": "UD", "familia": "Panadería",
                 "tipo": "MATERIA_PRIMA", "ubicacion": "Almacén"},
            ],
        )

    def test_excluir(self):
        self.base_basica()
        self.assertEqual([g["nombre"] for g in generar(self.base, {"excluir": ["a"]})], ["Pan"])

    def test_unir_conserva_el_que_queda(self):
        self.crear_base(
            [("p1", "Pan A", "Panadería", "UD"), ("p2", "Pan B", "Panadería", "UD")]
        )
        self.assertEqual(
            [g["nombre"] for g in generar(self.base, {"unir": {"p1": ["p2"]}})], ["Pan A"]
        )

    def test_cambiar_unidad(self):
        self.base_basica()
        self.assertEqual(
            [(g["nombre"], g["unidad"]) for g in generar(self.base, {"unidad": {"b": "KG"}})],
            [("Aceite", "L"), ("Pan", "KG")],
        )

    def test_id_desconocido_falla(self):
        self.base_basica()
        revisiones = [
            {"excluir": ["zzz"]},
            {"unir": {"zzz": ["a"]}},
            {"unir": {"a": ["zzz"]}},
            {"unidad": {"zzz": "KG"}},
            {"familias": {"zzz": "Huerta"}},
            {"tipos": {"zzz": "MERCANCIA"}},
        ]
        for revision in revisiones:
            with self.subTest(revision=revision):
                with self.assertRaises(ErrorRevision) as ctx:
                    generar(self.base, revision)
                self.assertIn("zzz", str(ctx.exception))

    def test_nombre_repetido_falla(self):
        self.crear_base([("a", "Pan", "Panadería", "UD"), ("b", "  pan ", "Panadería", "UD")])
        with self.assertRaises(ErrorRevision):
            generar(self.base, {})

    def test_unidad_no_valida_falla(self):
        self.base_basica()
        with self.assertRaises(ErrorRevision):
            generar(self.base, {"unidad": {"b": "CAJA"}})

    # --- clasificación (versión 2) ---

    def familias_de(self, filas, revision=None):
        self.crear_base(filas)
        return {g["nombre"]: g["familia"] for g in generar(self.base, revision or {})}

    def test_las_categorias_se_traducen_con_el_mapa_de_consolidacion(self):
        categorias = {
            "Aperitivos y destilados": "Licores y destilados",
            "Aperitivos": "Aperitivos y snacks",
            "Barra": "Consumibles y limpieza",
            "Cervezas": "Cervezas",
            "Bebidas sin alcohol": "Bebidas sin alcohol",
            "Vinos": "Vinos",
            "Cafetería": "Cafetería",
            "Carnicería y casquería": "Carnicería y casquería",
            "Charcutería": "Charcutería",
            "Pescadería y marisco": "Pescadería y marisco",
            "Huerta": "Huerta",
            "Huevos y lácteos": "Huevos y lácteos",
            "Panadería": "Panadería",
            "Despensa y salsas": "Despensa y salsas",
            "Congelados y elaborados": "Congelados y elaborados",
        }
        filas = [(f"id{i}", f"Género {i}", c, "UD") for i, c in enumerate(categorias)]
        resultado = self.familias_de(filas)
        self.assertEqual(
            list(resultado.values()), list(categorias.values())
        )

    def test_postres_se_reparte_por_el_nombre(self):
        resultado = self.familias_de(
            [
                ("a", "Cobertura de chocolate para gofre", "Postres", "KG"),
                ("b", "Gofre preparado", "Postres", "UD"),
                ("c", "Helado de vainilla", "Postres", "L"),
            ]
        )
        self.assertEqual(
            resultado,
            {
                "Cobertura de chocolate para gofre": "Despensa y salsas",
                "Gofre preparado": "Congelados y elaborados",
                "Helado de vainilla": "Congelados y elaborados",
            },
        )

    def test_un_postre_que_no_es_cobertura_gofre_ni_helado_falla_nombrandolo(self):
        self.crear_base([("a", "Tarta de queso", "Postres", "UD")])
        with self.assertRaises(ErrorRevision) as ctx:
            generar(self.base, {})
        self.assertIn("Tarta de queso", str(ctx.exception))

    def test_una_categoria_sin_traduccion_falla_nombrandola(self):
        self.crear_base([("a", "Algo", "Misceláneo", "UD")])
        with self.assertRaises(ErrorRevision) as ctx:
            generar(self.base, {})
        self.assertIn("Misceláneo", str(ctx.exception))

    def test_la_revision_puede_forzar_la_familia(self):
        self.crear_base(
            [("a", "Algo", "Misceláneo", "UD"), ("b", "Tarta de queso", "Postres", "UD"),
             ("c", "Pan", "Panadería", "UD")]
        )
        generos = generar(
            self.base, {"familias": {"a": "Huerta", "b": "Congelados y elaborados", "c": "Vinos"}}
        )
        self.assertEqual(
            [(g["familia"], g["ubicacion"]) for g in generos],
            [("Huerta", "Cámara"), ("Congelados y elaborados", "Congelador"), ("Vinos", "Barra")],
        )

    def test_una_familia_forzada_fuera_de_las_15_falla(self):
        self.base_basica()
        with self.assertRaises(ErrorRevision) as ctx:
            generar(self.base, {"familias": {"a": "Postres"}})
        self.assertIn("Postres", str(ctx.exception))

    def test_cada_familia_lleva_su_ubicacion_por_defecto(self):
        esperadas = {
            "Cervezas": "Barra", "Bebidas sin alcohol": "Barra", "Vinos": "Barra",
            "Licores y destilados": "Barra", "Cafetería": "Barra", "Aperitivos y snacks": "Barra",
            "Carnicería y casquería": "Cámara", "Charcutería": "Cámara",
            "Pescadería y marisco": "Cámara", "Huerta": "Cámara", "Huevos y lácteos": "Cámara",
            "Panadería": "Almacén", "Despensa y salsas": "Almacén",
            "Consumibles y limpieza": "Almacén", "Congelados y elaborados": "Congelador",
        }
        # Tres familias se llaman distinto como categoría de la base de trabajo.
        categoria = {
            "Licores y destilados": "Aperitivos y destilados",
            "Aperitivos y snacks": "Aperitivos",
            "Consumibles y limpieza": "Barra",
        }
        self.crear_base([(f"i{n}", f"G{n}", categoria.get(f, f), "UD") for n, f in enumerate(esperadas)])
        generos = generar(self.base, {})
        self.assertEqual({g["familia"]: g["ubicacion"] for g in generos}, esperadas)
        self.assertEqual(len(esperadas), 15)

    def tipos_de(self, filas, escandallos, revision=None):
        self.crear_base(filas, escandallos)
        return {g["nombre"]: g["tipo"] for g in generar(self.base, revision or {})}

    def test_los_de_una_unidad_por_venta_son_mercancia_y_el_resto_materia_prima(self):
        filas = [
            ("a", "Cerveza", "Cervezas", "UD"),
            ("b", "Harina", "Despensa y salsas", "KG"),
            ("c", "Sal", "Despensa y salsas", "KG"),
            ("d", "Refresco", "Bebidas sin alcohol", "UD"),
            ("e", "Hielo", "Barra", "KG"),
        ]
        escandallos = [
            ("a", "Una unidad por venta"),
            ("b", "Medida"),
            ("d", "Una unidad por venta"),
            ("d", "Pendiente"),
            ("e", "Una unidad por venta"),
            ("e", "Una unidad por venta"),
        ]
        self.assertEqual(
            self.tipos_de(filas, escandallos),
            {
                "Cerveza": "MERCANCIA",
                "Harina": "MATERIA_PRIMA",
                "Sal": "MATERIA_PRIMA",
                "Refresco": "MATERIA_PRIMA",
                "Hielo": "MERCANCIA",
            },
        )

    def test_nunca_sale_elaboracion_propia_salvo_que_la_revision_lo_fuerce(self):
        filas = [("a", "Salsa", "Despensa y salsas", "L"), ("b", "Cerveza", "Cervezas", "UD")]
        escandallos = [("b", "Una unidad por venta")]
        self.assertNotIn("ELABORACION_PROPIA", self.tipos_de(filas, escandallos).values())
        forzado = {g["nombre"]: g["tipo"] for g in generar(self.base, {"tipos": {"a": "ELABORACION_PROPIA"}})}
        self.assertEqual(forzado["Salsa"], "ELABORACION_PROPIA")

    def test_un_tipo_forzado_no_valido_falla(self):
        self.base_basica()
        with self.assertRaises(ErrorRevision) as ctx:
            generar(self.base, {"tipos": {"a": "OTRA"}})
        self.assertIn("OTRA", str(ctx.exception))

    def test_al_unir_el_que_queda_es_mercancia_si_lo_es_alguno_de_los_unidos(self):
        filas = [("a", "Cerveza", "Cervezas", "UD"), ("b", "Cerveza 33", "Cervezas", "UD"),
                 ("c", "Harina", "Despensa y salsas", "KG"), ("d", "Harina 1kg", "Despensa y salsas", "KG")]
        escandallos = [("b", "Una unidad por venta"), ("d", "Medida")]
        tipos = self.tipos_de(filas, escandallos, {"unir": {"a": ["b"], "c": ["d"]}})
        self.assertEqual(tipos, {"Cerveza": "MERCANCIA", "Harina": "MATERIA_PRIMA"})

    def test_al_unir_un_usado_en_otra_receta_con_cantidad_no_aporta_mercancia(self):
        filas = [("a", "Cerveza", "Cervezas", "UD"), ("b", "Cerveza 33", "Cervezas", "UD")]
        escandallos = [("b", "Una unidad por venta"), ("b", "Medida")]
        tipos = self.tipos_de(filas, escandallos, {"unir": {"a": ["b"]}})
        self.assertEqual(tipos, {"Cerveza": "MATERIA_PRIMA"})

    def test_al_unir_cuentan_todos_los_usos_juntos(self):
        casos = [
            # (usos del que queda, usos del unido, tipo esperado)
            (["Medida"], ["Una unidad por venta"], "MATERIA_PRIMA"),
            (["Una unidad por venta"], ["Medida"], "MATERIA_PRIMA"),
            ([], ["Una unidad por venta"], "MERCANCIA"),
            (["Una unidad por venta"], ["Una unidad por venta"], "MERCANCIA"),
            ([], [], "MATERIA_PRIMA"),
        ]
        for queda, unido, esperado in casos:
            with self.subTest(queda=queda, unido=unido):
                if os.path.exists(self.base):
                    os.remove(self.base)
                escandallos = [("a", e) for e in queda] + [("b", e) for e in unido]
                filas = [("a", "Cerveza", "Cervezas", "UD"), ("b", "Cerveza 33", "Cervezas", "UD")]
                tipos = self.tipos_de(filas, escandallos, {"unir": {"a": ["b"]}})
                self.assertEqual(tipos, {"Cerveza": esperado})

    def test_un_tipo_forzado_manda_sobre_los_escandallos(self):
        filas = [("a", "Cerveza", "Cervezas", "UD")]
        tipos = self.tipos_de(filas, [("a", "Una unidad por venta")], {"tipos": {"a": "MATERIA_PRIMA"}})
        self.assertEqual(tipos, {"Cerveza": "MATERIA_PRIMA"})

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
                ("a", "Aceite", "Despensa y salsas", "L"),
                ("b", "Pan", "Panadería", "UD"),
                ("c", "Sal", "Despensa y salsas", "KG"),
                ("d", "Sal gorda", "Despensa y salsas", "KG"),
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
                "version": 2,
                "generos": [
                    {"nombre": "Pan", "unidad": "UD", "familia": "Panadería",
                     "tipo": "MATERIA_PRIMA", "ubicacion": "Almacén"},
                    {"nombre": "Sal", "unidad": "KG", "familia": "Despensa y salsas",
                     "tipo": "MATERIA_PRIMA", "ubicacion": "Almacén"},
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
