content = open(r'C:\Users\yo\repo\LA_TERRAZA\app\src\main\java\es\laterraza\tpv\ui\core\sala\SalaViewModel.kt').read()
old = '''    fun elegirZona(id: String) {
        _zonaElegida.value = id
    }

    /** \comensales\ es null si el camarero se salta la pregunta. */'''
new = '''    fun elegirZona(id: String) {
        _zonaElegida.value = id
    }

    /** Vuelve al estado inicial (por revocación del móvil). */
    fun cerrar() {
        _zonaElegida.value = null
    }

    /** \comensales\ es null si el camarero se salta la pregunta. */'''
if old in content:
    content2 = content.replace(old, new)
    open(r'C:\Users\yo\repo\LA_TERRAZA\app\src\main\java\es\laterraza\tpv\ui\core\sala\SalaViewModel.kt','w').write(content2)
    print('done')
else:
    print('not found')
