content = open(r'C:\Users\yo\repo\LA_TERRAZA\app\src\main\java\es\laterraza\tpv\ui\core\sala\SalaViewModel.kt').read()
old = \"    fun elegirZona(id: String) {\n        _zonaElegida.value = id\n    }\n\n    /** \comensales\ es null si el camarero se salta la pregunta. */\"
new = \"    fun elegirZona(id: String) {\n        _zonaElegida.value = id\n    }\n\n    /** Vuelve al estado inicial (por revocación del móvil). */\n    fun cerrar() {\n        _zonaElegida.value = null\n    }\n\n    /** \comensales\ es null si el camarero se salta la pregunta. */\"
if old in content:
    content2 = content.replace(old, new)
    open(r'C:\Users\yo\repo\LA_TERRAZA\app\src\main\java\es\laterraza\tpv\ui\core\sala\SalaViewModel.kt','w').write(content2)
    print('done')
else:
    print('not found')
