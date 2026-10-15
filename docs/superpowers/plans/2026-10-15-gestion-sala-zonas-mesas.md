# Gestión › Sala (zonas y mesas): plan de implementación

> **Para agentes:** SUB-SKILL OBLIGATORIA: usar superpowers:subagent-driven-development (recomendada) o superpowers:executing-plans para ejecutar este plan tarea a tarea. Los pasos usan casillas (`- [ ]`) para el seguimiento.

**Objetivo:** que el encargado dé de alta, edite, ordene, dé de baja y recupere zonas y mesas desde Gestión › Sala, sin que cambie el histórico.

**Arquitectura:** reglas puras en `domain/sala/EdicionSala.kt`; casos de uso en `application/gestion/EdicionSala.kt` con el patrón de `NombresFormato.kt` (sesión de encargado, validación, guardado y auditoría en una transacción); nuevo puerto `GestionSalaRepository` con implementación Room sin borrados; la cuenta guarda el nombre de su mesa (`orders.table_name`, migración 3 → 4) para que Tickets no dependa del nombre actual; pestaña «Sala» con su `SalaGestionViewModel`.

**Tecnología:** Kotlin, Jetpack Compose M3, Room sobre SQLCipher, Hilt, JUnit 4, Robolectric (`@Config(sdk = [34], application = Application::class)`), kotlinx-coroutines-test.

**Especificación:** `docs/superpowers/specs/2026-10-15-gestion-sala-zonas-mesas-design.md`

## Restricciones globales

- `domain/` y `application/` no importan Android, Hilt (salvo `javax.inject.Inject`) ni Room.
- En `data/db` están prohibidos `@Delete`, `@Query("DELETE` y `OnConflictStrategy.REPLACE` (salvo `OutboxDao.kt`); lo comprueba `SinBorradosTest`. Inserciones con `OnConflictStrategy.ABORT`; cambios con `@Update` o `UPDATE`.
- Nada se borra: la baja es `is_active = 0` y se puede recuperar.
- El histórico no cambia: cuentas cobradas o anuladas, ventas, tickets y Registro conservan el nombre de mesa que tenían.
- Zona: nombre recortado, no vacío, máximo 20 caracteres, único entre activas con `normalizar`. Mesa: máximo 8 caracteres, única entre las activas de todo el local; plazas de 1 a 99. Serie: `desde ≥ 0`, `hasta ≥ desde`, máximo 50 mesas.
- Barra (la única zona con `has_tables = false`, id `barra` si la crea `DatosDeReferencia`) no se da de baja nunca; las zonas nuevas siempre tienen mesas.
- Todos los casos de uso exigen la sesión con `exigirEncargado(sesion, "cambiar la sala")`.
- Textos de la interfaz en español, con tildes y comillas «».
- JDK para Gradle: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"`. Desde la raíz del repo (`C:/Users/yo/repo/LA_TERRAZA`).
- Batería completa: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug > "$TEMP/claude/gradle.log" 2>&1; echo $?` y, si falla, `grep -n "FAILED\|error:\|e: " "$TEMP/claude/gradle.log" | head -40`.
- Commits solo con la aprobación del usuario; el mensaje termina en `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Nada de push, amend ni force.
- Tablet: instalar con `adb install -r`; nunca `uninstall` ni `pm clear`.

Rutas abreviadas en este plan: `M = app/src/main/java/es/laterraza/tpv`, `T = app/src/test/java/es/laterraza/tpv`.

---

### Tarea 1: Reglas de zonas y mesas (dominio)

**Archivos:**
- Crear: `M/domain/sala/EdicionSala.kt`
- Test: `T/domain/sala/SalaEdicionTest.kt`

**Interfaces:**
- Consume: `Zona(id, nombre, tieneMesas, orden)` y `Mesa(id, zonaId, nombre, plazas, orden)` de `domain/sala/Sala.kt`; `ErrorCampo(campo, texto)`, `Bloqueo(vinculos, queHacer)` y `normalizar(texto)` de `domain/carta`.
- Produce: `ZonaGestion`, `MesaGestion`, `SalaGestion` (con `zonasActivas`, `mesasActivas`, `zona(id)`, `mesa(id)`, `mesasActivasDe(zonaId)`, `siguienteOrdenZona()`, `siguienteOrdenMesa(zonaId)`, `VACIA`), `erroresZona`, `erroresMesa`, `nombresSerie`, `erroresSerie`, `bloqueoBajaZona`, `bloqueoBajaMesa`, `bloqueoRecuperarMesa`, `reordenar`, y las constantes `ZONA_NOMBRE_MAXIMO`, `MESA_NOMBRE_MAXIMO`, `PLAZAS_MAXIMO`, `SERIE_MAXIMO`.

- [ ] **Paso 1: escribir el test que falla**

`T/domain/sala/SalaEdicionTest.kt`:

```kotlin
package es.laterraza.tpv.domain.sala

import es.laterraza.tpv.domain.carta.ErrorCampo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SalaEdicionTest {

    private val interior = Zona("z-int", "Interior", tieneMesas = true, orden = 1)
    private val barra = Zona("barra", "Barra", tieneMesas = false, orden = 2)
    private val activa = ZonaGestion(interior, true)

    @Test
    fun `nombre de zona obligatorio, corto y sin repetir`() {
        assertEquals(listOf(ErrorCampo("nombre", "falta el nombre")), erroresZona("  ", emptyList()))
        assertEquals(listOf(ErrorCampo("nombre", "como mucho 20 letras")), erroresZona("x".repeat(21), emptyList()))
        assertEquals(listOf(ErrorCampo("nombre", "ya hay una zona con ese nombre")), erroresZona(" térraza ", listOf("Terraza")))
        assertEquals(emptyList<ErrorCampo>(), erroresZona("Terraza", listOf("Interior")))
    }

    @Test
    fun `mesa con nombre, plazas y zona válidos`() {
        assertEquals(emptyList<ErrorCampo>(), erroresMesa("T4", 4, activa, listOf("T3")))
        assertEquals(
            listOf(ErrorCampo("nombre", "como mucho 8 letras"), ErrorCampo("plazas", "de 1 a 99"), ErrorCampo("zona", "elige una zona")),
            erroresMesa("Terraza10", 0, null, emptyList()),
        )
        assertEquals(listOf(ErrorCampo("nombre", "ya hay una mesa con ese nombre")), erroresMesa("t4", 4, activa, listOf("T4")))
        assertEquals(listOf(ErrorCampo("plazas", "de 1 a 99")), erroresMesa("T4", null, activa, emptyList()))
        assertEquals(listOf(ErrorCampo("zona", "la zona «Interior» está de baja")), erroresMesa("T4", 4, activa.copy(activa = false), emptyList()))
        assertEquals(listOf(ErrorCampo("zona", "la barra no tiene mesas")), erroresMesa("T4", 4, ZonaGestion(barra, true), emptyList()))
    }

    @Test
    fun `la serie genera los nombres sin ceros a la izquierda`() {
        assertEquals(listOf("T1", "T2", "T3"), nombresSerie(" T ", 1, 3))
        assertEquals(listOf("9", "10"), nombresSerie("", 9, 10))
    }

    @Test
    fun `la serie comprueba límites, longitud y choques`() {
        assertEquals(emptyList<ErrorCampo>(), erroresSerie("T", 1, 10, 4, activa, listOf("I1")))
        assertEquals(
            listOf(ErrorCampo("desde", "un número desde 0"), ErrorCampo("hasta", "un número desde 0")),
            erroresSerie("T", null, -1, 4, activa, emptyList()),
        )
        assertEquals(listOf(ErrorCampo("hasta", "igual o mayor que «desde»")), erroresSerie("T", 5, 4, 4, activa, emptyList()))
        assertEquals(listOf(ErrorCampo("hasta", "como mucho 50 mesas")), erroresSerie("T", 1, 51, 4, activa, emptyList()))
        assertEquals(listOf(ErrorCampo("prefijo", "los nombres pasan de 8 letras")), erroresSerie("Terraza", 9, 10, 4, activa, emptyList()))
        assertEquals(listOf(ErrorCampo("prefijo", "ya existen T3, T4")), erroresSerie("T", 1, 5, 4, activa, listOf("t3", "T4", "I1")))
        assertEquals(listOf(ErrorCampo("plazas", "de 1 a 99")), erroresSerie("T", 1, 2, 100, activa, emptyList()))
    }

    @Test
    fun `la barra no se da de baja y una zona con mesas tampoco`() {
        val b = bloqueoBajaZona(barra, emptyList())!!
        assertEquals(listOf("es la barra: siempre tiene que haber una"), b.vinculos)
        assertEquals("Puedes cambiarle el nombre o el orden.", b.queHacer)
        val una = bloqueoBajaZona(interior, listOf(Mesa("m1", interior.id, "I1", 4, 1)))!!
        assertEquals(listOf("tiene 1 mesa activa: I1"), una.vinculos)
        assertEquals("Dala de baja o muévela a otra zona antes.", una.queHacer)
        val dos = bloqueoBajaZona(interior, listOf(Mesa("m1", interior.id, "I1", 4, 1), Mesa("m2", interior.id, "I2", 4, 2)))!!
        assertEquals(listOf("tiene 2 mesas activas: I1, I2"), dos.vinculos)
        assertEquals("Dalas de baja o muévelas a otra zona antes.", dos.queHacer)
        assertNull(bloqueoBajaZona(interior, emptyList()))
    }

    @Test
    fun `una mesa con cuenta abierta no se da de baja y sin zona activa no se recupera`() {
        assertEquals("Cóbrala o anúlala antes.", bloqueoBajaMesa(true)!!.queHacer)
        assertNull(bloqueoBajaMesa(false))
        val r = bloqueoRecuperarMesa(activa.copy(activa = false))!!
        assertEquals(listOf("su zona «Interior» está de baja"), r.vinculos)
        assertEquals("Recupera antes la zona Interior.", r.queHacer)
        assertNull(bloqueoRecuperarMesa(activa))
    }

    @Test
    fun `reordenar renumera desde 1 y devuelve solo lo que cambia`() {
        val lista = listOf("a" to 1, "b" to 2, "c" to 5)
        assertEquals(mapOf("b" to 1, "a" to 2, "c" to 3), reordenar(lista, { it.first }, { it.second }, "b", -1))
        assertEquals(emptyMap<String, Int>(), reordenar(lista, { it.first }, { it.second }, "a", -1))
        assertEquals(emptyMap<String, Int>(), reordenar(lista, { it.first }, { it.second }, "x", 1))
    }

    @Test
    fun `el siguiente orden cuenta también lo dado de baja`() {
        val sala = SalaGestion(
            listOf(activa, ZonaGestion(barra.copy(orden = 7), false)),
            listOf(MesaGestion(Mesa("m1", interior.id, "I1", 4, 3), false), MesaGestion(Mesa("m2", interior.id, "I2", 4, 1), true)),
        )
        assertEquals(8, sala.siguienteOrdenZona())
        assertEquals(4, sala.siguienteOrdenMesa(interior.id))
        assertEquals(1, sala.siguienteOrdenMesa("otra"))
        assertEquals(listOf("I2"), sala.mesasActivasDe(interior.id).map { it.nombre })
        assertEquals(listOf(interior), sala.zonasActivas)
    }
}
```

> Las tres aserciones de `reordenar`: mover «b» arriba renumera las tres (`c` pasa de 5 a 3), mover «a» arriba no hace nada (borde) y un id inexistente no hace nada.

- [ ] **Paso 2: comprobar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.sala.SalaEdicionTest" > "$TEMP/claude/gradle.log" 2>&1; echo $?`
Esperado: código distinto de 0; en el log, `Unresolved reference: erroresZona` (y el resto).

- [ ] **Paso 3: implementar**

`M/domain/sala/EdicionSala.kt`:

```kotlin
package es.laterraza.tpv.domain.sala

import es.laterraza.tpv.domain.carta.Bloqueo
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.carta.normalizar

// Reglas de Gestión › Sala. Ver la especificación de 2026-10-15, §3.

const val ZONA_NOMBRE_MAXIMO = 20

/** Lo que cabe en la tarjeta de la mesa. */
const val MESA_NOMBRE_MAXIMO = 8
const val PLAZAS_MAXIMO = 99
const val SERIE_MAXIMO = 50

data class ZonaGestion(val zona: Zona, val activa: Boolean)
data class MesaGestion(val mesa: Mesa, val activa: Boolean)

/** La sala tal como la ve el encargado: también lo dado de baja. */
data class SalaGestion(val zonas: List<ZonaGestion>, val mesas: List<MesaGestion>) {

    val zonasActivas: List<Zona>
        get() = zonas.filter { it.activa }.map { it.zona }.sortedWith(compareBy({ it.orden }, { it.nombre }))

    val mesasActivas: List<Mesa>
        get() = mesas.filter { it.activa }.map { it.mesa }

    fun zona(id: String): ZonaGestion? = zonas.firstOrNull { it.zona.id == id }

    fun mesa(id: String): MesaGestion? = mesas.firstOrNull { it.mesa.id == id }

    fun mesasActivasDe(zonaId: String): List<Mesa> =
        mesasActivas.filter { it.zonaId == zonaId }.sortedWith(compareBy({ it.orden }, { it.nombre }))

    /** Al final de todo, contando lo dado de baja: recuperar no choca con nadie. */
    fun siguienteOrdenZona(): Int = (zonas.maxOfOrNull { it.zona.orden } ?: 0) + 1

    fun siguienteOrdenMesa(zonaId: String): Int =
        (mesas.filter { it.mesa.zonaId == zonaId }.maxOfOrNull { it.mesa.orden } ?: 0) + 1

    companion object {
        val VACIA = SalaGestion(emptyList(), emptyList())
    }
}

private fun errorNombre(nombre: String, maximo: Int, otrasActivas: List<String>, repetido: String): ErrorCampo? {
    val n = nombre.trim()
    val texto = when {
        n.isEmpty() -> "falta el nombre"
        n.length > maximo -> "como mucho $maximo letras"
        otrasActivas.any { normalizar(it) == normalizar(n) } -> repetido
        else -> null
    }
    return texto?.let { ErrorCampo("nombre", it) }
}

private fun errorPlazas(plazas: Int?): ErrorCampo? =
    if (plazas == null || plazas !in 1..PLAZAS_MAXIMO) ErrorCampo("plazas", "de 1 a $PLAZAS_MAXIMO") else null

private fun errorZonaDeMesa(zona: ZonaGestion?): ErrorCampo? = when {
    zona == null -> ErrorCampo("zona", "elige una zona")
    !zona.activa -> ErrorCampo("zona", "la zona «${zona.zona.nombre}» está de baja")
    !zona.zona.tieneMesas -> ErrorCampo("zona", "la barra no tiene mesas")
    else -> null
}

/** [otrasActivas]: nombres de las demás zonas activas. */
fun erroresZona(nombre: String, otrasActivas: List<String>): List<ErrorCampo> =
    listOfNotNull(errorNombre(nombre, ZONA_NOMBRE_MAXIMO, otrasActivas, "ya hay una zona con ese nombre"))

/** [otrasActivas]: nombres de las demás mesas activas de todo el local; el camarero dice «la T4» sin la zona. */
fun erroresMesa(nombre: String, plazas: Int?, zona: ZonaGestion?, otrasActivas: List<String>): List<ErrorCampo> =
    listOfNotNull(
        errorNombre(nombre, MESA_NOMBRE_MAXIMO, otrasActivas, "ya hay una mesa con ese nombre"),
        errorPlazas(plazas),
        errorZonaDeMesa(zona),
    )

/** «T», 1, 3 → T1, T2, T3. */
fun nombresSerie(prefijo: String, desde: Int, hasta: Int): List<String> = (desde..hasta).map { prefijo.trim() + it }

/** [activas]: nombres de todas las mesas activas. Si un nombre choca, no se crea ninguna. */
fun erroresSerie(prefijo: String, desde: Int?, hasta: Int?, plazas: Int?, zona: ZonaGestion?, activas: List<String>): List<ErrorCampo> {
    val errores = mutableListOf<ErrorCampo>()
    val desdeVale = desde != null && desde >= 0
    if (!desdeVale) errores += ErrorCampo("desde", "un número desde 0")
    val errorHasta = when {
        hasta == null || hasta < 0 -> "un número desde 0"
        desdeVale && hasta < desde!! -> "igual o mayor que «desde»"
        desdeVale && hasta - desde!! + 1 > SERIE_MAXIMO -> "como mucho $SERIE_MAXIMO mesas"
        else -> null
    }
    errorHasta?.let { errores += ErrorCampo("hasta", it) }
    if (desdeVale && errorHasta == null) {
        val nombres = nombresSerie(prefijo, desde!!, hasta!!)
        val choques = nombres.filter { n -> activas.any { normalizar(it) == normalizar(n) } }
        when {
            nombres.any { it.length > MESA_NOMBRE_MAXIMO } -> errores += ErrorCampo("prefijo", "los nombres pasan de $MESA_NOMBRE_MAXIMO letras")
            choques.isNotEmpty() -> errores += ErrorCampo("prefijo", "ya existen ${choques.joinToString(", ")}")
        }
    }
    errorPlazas(plazas)?.let { errores += it }
    errorZonaDeMesa(zona)?.let { errores += it }
    return errores
}

/** Barra nunca; una zona, solo sin mesas activas. */
fun bloqueoBajaZona(zona: Zona, mesasActivas: List<Mesa>): Bloqueo? = when {
    !zona.tieneMesas -> Bloqueo(listOf("es la barra: siempre tiene que haber una"), "Puedes cambiarle el nombre o el orden.")
    mesasActivas.isEmpty() -> null
    mesasActivas.size == 1 -> Bloqueo(listOf("tiene 1 mesa activa: ${mesasActivas[0].nombre}"), "Dala de baja o muévela a otra zona antes.")
    else -> Bloqueo(
        listOf("tiene ${mesasActivas.size} mesas activas: ${mesasActivas.joinToString(", ") { it.nombre }}"),
        "Dalas de baja o muévelas a otra zona antes.",
    )
}

/** Abierta es pendiente de cobro, con o sin precuenta. */
fun bloqueoBajaMesa(tieneCuentaAbierta: Boolean): Bloqueo? =
    if (tieneCuentaAbierta) Bloqueo(listOf("tiene una cuenta abierta"), "Cóbrala o anúlala antes.") else null

fun bloqueoRecuperarMesa(zona: ZonaGestion?): Bloqueo? =
    if (zona != null && !zona.activa) {
        Bloqueo(listOf("su zona «${zona.zona.nombre}» está de baja"), "Recupera antes la zona ${zona.zona.nombre}.")
    } else null

/**
 * Mueve [id] [delta] puestos dentro de [lista] (ya ordenada) y renumera de 1 a n.
 * Devuelve el orden nuevo solo de los que cambian; vacío si no se mueve (borde o id desconocido).
 */
fun <T> reordenar(lista: List<T>, idDe: (T) -> String, ordenDe: (T) -> Int, id: String, delta: Int): Map<String, Int> {
    val i = lista.indexOfFirst { idDe(it) == id }
    val j = i + delta
    if (i < 0 || j !in lista.indices || delta == 0) return emptyMap()
    val nueva = lista.toMutableList().apply { add(j, removeAt(i)) }
    return nueva.withIndex().filter { (k, x) -> ordenDe(x) != k + 1 }.associate { (k, x) -> idDe(x) to k + 1 }
}
```

- [ ] **Paso 4: comprobar que pasa**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.sala.SalaEdicionTest" > "$TEMP/claude/gradle.log" 2>&1; echo $?`
Esperado: `0`.

- [ ] **Paso 5: commit (con aprobación)**

```bash
git add app/src/main/java/es/laterraza/tpv/domain/sala/EdicionSala.kt app/src/test/java/es/laterraza/tpv/domain/sala/SalaEdicionTest.kt
git commit -m "Gestión › Sala: reglas de zonas, mesas y series

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Tarea 2: El nombre de la mesa queda guardado en la cuenta (migración 3 → 4)

**Archivos:**
- Modificar: `M/data/db/Migraciones.kt` (añadir `MIGRACION_3_4` al final)
- Modificar: `M/data/db/PosDatabase.kt:69-71` (comentario y `version = 4`) y `:121` (`.addMigrations(MIGRACION_1_2, MIGRACION_2_3, MIGRACION_3_4)`)
- Modificar: `M/data/db/CuentaEntities.kt:66` (`OrderEntity` gana `tableName` al final)
- Modificar: `M/domain/cuenta/Cuenta.kt:32` (`mesaNombre` al final del constructor) y `:258-262` (`deMesa`)
- Modificar: `M/data/repo/Mapeos.kt:94-135` (los dos sentidos)
- Modificar: `M/application/ticket/ConsultarTickets.kt:50`
- Se genera: `app/schemas/es.laterraza.tpv.data.db.PosDatabase/4.json` (lo escribe la compilación; se añade al commit)
- Test: `T/application/ConsultarTicketsTest.kt`, `T/data/MigracionTest.kt`

**Interfaces:**
- Produce: `Cuenta.mesaNombre: String?` (null en barra), `OrderEntity.tableName: String?`, `MIGRACION_3_4`.

- [ ] **Paso 1: tests que fallan**

Añadir a `T/application/ConsultarTicketsTest.kt` (dentro de la clase):

```kotlin
    @Test
    fun `renombrar la mesa no cambia los tickets ya cobrados`() = runTest {
        cobrarMesa()
        val renombrada = FakeCatalogo(mesas = listOf(Ejemplos.I1.copy(nombre = "I9")))
        val tickets = ConsultarTickets(e.ventas, e.cuentas, renombrada, e.reloj).delDia()
        assertEquals(listOf("Mesa I1"), tickets.map { it.donde })
    }
```

> Si `delDia()` necesita argumentos en la versión actual, usa la misma llamada que los otros tests del archivo.

Añadir a `T/data/MigracionTest.kt` (dentro de la clase):

```kotlin
    @Test
    fun `de la 3 a la 4 guarda en cada cuenta de mesa el nombre que tiene hoy su mesa`() {
        ayudante.createDatabase(nombre, 3).apply {
            execSQL("INSERT INTO dining_areas (id, name, has_tables, sort_order, is_active) VALUES ('zona-int', 'Interior', 1, 1, 1), ('zona-barra', 'Barra', 0, 2, 1)")
            execSQL("INSERT INTO tables (id, area_id, name, seats, sort_order, is_active) VALUES ('mesa-i3', 'zona-int', 'I3', 4, 1, 1)")
            execSQL(
                "INSERT INTO orders (id, kind, table_id, area_id, status, version, opened_ts, opened_by_employee_id, opened_by_device_id) VALUES " +
                    "('de-mesa', 'MESA', 'mesa-i3', 'zona-int', 'COBRADA', 1, 0, 'e', 'd'), ('de-barra', 'BARRA', NULL, 'zona-barra', 'ABIERTA', 1, 0, 'e', 'd')",
            )
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 4, true, MIGRACION_3_4)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
        assertEquals(listOf("de-barra:NULL", "de-mesa:I3"), texto("SELECT id || ':' || COALESCE(table_name, 'NULL') FROM orders ORDER BY id"))
        db.close()
    }
```

Añadir `import es.laterraza.tpv.data.db.MIGRACION_3_4` junto a los otros imports de migraciones.

- [ ] **Paso 2: comprobar que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.application.ConsultarTicketsTest" --tests "es.laterraza.tpv.data.MigracionTest" > "$TEMP/claude/gradle.log" 2>&1; echo $?`
Esperado: distinto de 0; `Unresolved reference: MIGRACION_3_4`.

- [ ] **Paso 3: implementar**

`M/data/db/Migraciones.kt`, al final:

```kotlin
/**
 * Versión 4: cada cuenta de mesa guarda el nombre de su mesa, para que renombrar
 * una mesa no cambie los tickets de días anteriores. Hasta hoy ninguna mesa se ha
 * renombrado: el nombre actual es el que tenían. Barra queda nula.
 */
val MIGRACION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `orders` ADD COLUMN `table_name` TEXT")
        db.execSQL(
            "UPDATE `orders` SET `table_name` = (SELECT `name` FROM `tables` WHERE `tables`.`id` = `orders`.`table_id`) " +
                "WHERE `table_id` IS NOT NULL",
        )
    }
}
```

`M/data/db/PosDatabase.kt`: el comentario de la versión pasa a

```kotlin
    // Versión 4: la cuenta guarda el nombre de su mesa (ver `MIGRACION_3_4`).
    // Toda subida de versión lleva su migración probada en `MigracionTest`; nunca destructive fallback.
    version = 4,
```

y `.addMigrations(MIGRACION_1_2, MIGRACION_2_3, MIGRACION_3_4)` (con su import si hace falta: está en el mismo paquete, no hace falta).

`M/data/db/CuentaEntities.kt`, última propiedad de `OrderEntity`:

```kotlin
    @ColumnInfo(name = "voided_by_employee_id") val voidedByEmployeeId: String?,
    /** Nombre de la mesa al abrir; se actualiza solo mientras la cuenta está abierta. Nulo en barra. */
    @ColumnInfo(name = "table_name") val tableName: String? = null,
)
```

`M/domain/cuenta/Cuenta.kt`, último parámetro del constructor:

```kotlin
    val lineas: List<LineaCuenta> = emptyList(),
    /** Nombre de la mesa: el de la apertura, o el nuevo si se renombró con la cuenta abierta. Nulo en barra. */
    val mesaNombre: String? = null,
) {
```

y en `deMesa`:

```kotlin
            return Cuenta(
                id = id, tipo = TipoCuenta.MESA, mesaId = mesa.id, zonaId = mesa.zonaId,
                nombre = null, comensales = comensales, estado = EstadoCuenta.ABIERTA,
                version = 0, abiertaTs = ts, abiertaPor = actor, mesaNombre = mesa.nombre,
            )
```

`M/data/repo/Mapeos.kt`: en `Cuenta.aEntidad()` añadir `tableName = mesaNombre,` tras `voidedByEmployeeId = anulacion?.empleadoId,`; en `OrderEntity.aDominio(lineas)` añadir `mesaNombre = tableName,` como último argumento de `Cuenta(...)`.

`M/application/ticket/ConsultarTickets.kt:50`:

```kotlin
"Mesa " + (cuenta.mesaNombre ?: mesas.getOrPut(cuenta.mesaId) { catalogo.mesa(cuenta.mesaId)?.nombre } ?: "")
```

(Respeta la forma exacta de la línea actual: solo se antepone `cuenta.mesaNombre ?:`.)

- [ ] **Paso 4: comprobar que pasan, y el resto**

Run: la batería completa (Restricciones globales).
Esperado: `0`. Comprobar que existe `app/schemas/es.laterraza.tpv.data.db.PosDatabase/4.json` con `git status --short app/schemas`.

- [ ] **Paso 5: commit (con aprobación)**

```bash
git add app/src app/schemas
git commit -m "Cuentas: guardan el nombre de su mesa (base de datos 4)

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Tarea 3: Persistencia de la sala para Gestión

**Archivos:**
- Modificar: `M/data/db/CatalogDao.kt` (sección «Gestión»)
- Modificar: `M/data/db/OrderDao.kt` (tras `openOfTable`)
- Modificar: `M/application/Puertos.kt` (nuevo puerto tras `GestionCartaRepository`, línea ~211)
- Crear: `M/data/repo/RoomGestionSalaRepository.kt`
- Modificar: `M/di/RepositoryModule.kt`
- Modificar: `T/application/Fakes.kt` (nuevo `FakeGestionSala` y campo en `Escenario`)
- Test: `T/data/RepositoriosGestionTest.kt`

**Interfaces:**
- Consume: `SalaGestion`, `ZonaGestion`, `MesaGestion` (Tarea 1); `OrderEntity.tableName`, `Cuenta.mesaNombre` (Tarea 2).
- Produce:

```kotlin
interface GestionSalaRepository {
    fun observar(): Flow<SalaGestion>
    suspend fun sala(): SalaGestion
    suspend fun insertarZona(z: Zona)
    /** Cambia nombre y orden; `has_tables` no se toca. */
    suspend fun actualizarZona(z: Zona)
    suspend fun activarZona(id: String, activa: Boolean)
    suspend fun insertarMesa(m: Mesa)
    /** Si cambian el nombre o la zona, también en sus cuentas abiertas (y sube su versión). */
    suspend fun actualizarMesa(m: Mesa)
    suspend fun activarMesa(id: String, activa: Boolean)
}
```

`FakeGestionSala(cuentas: FakeCuentas, zonas: List<Zona> = listOf(Ejemplos.INTERIOR, Ejemplos.BARRA), mesas: List<Mesa> = listOf(Ejemplos.I1))` con `val flujo: MutableStateFlow<SalaGestion>`; `Escenario.gestionSala`.

- [ ] **Paso 1: test que falla**

Añadir a `T/data/RepositoriosGestionTest.kt` (con imports `es.laterraza.tpv.data.repo.RoomGestionSalaRepository`, `es.laterraza.tpv.data.repo.RoomOrderRepository`, `es.laterraza.tpv.application.FakeReloj`, `es.laterraza.tpv.domain.Ejemplos`, `es.laterraza.tpv.domain.cuenta.Cuenta`, `es.laterraza.tpv.domain.sala.Mesa`, `es.laterraza.tpv.domain.sala.Zona`):

```kotlin
    @Test
    fun `la sala de gestión trae también lo dado de baja`() = runBlocking<Unit> {
        val repo = RoomGestionSalaRepository(db)
        repo.insertarZona(Zona("z-ter", "Terraza", tieneMesas = true, orden = 9))
        repo.insertarMesa(Mesa("m-t1", "z-ter", "T1", 2, 1))
        repo.activarMesa("m-t1", false)
        repo.actualizarZona(Zona("z-ter", "Patio", tieneMesas = false, orden = 4))
        val sala = repo.observar().first()
        val ter = sala.zona("z-ter")!!
        assertEquals("Patio", ter.zona.nombre)
        assertEquals(4, ter.zona.orden)
        assertTrue("has_tables no cambia", ter.zona.tieneMesas)
        assertFalse(sala.mesa("m-t1")!!.activa)
        assertEquals(sala, repo.sala())
    }

    @Test
    fun `renombrar una mesa cambia solo sus cuentas abiertas`() = runBlocking<Unit> {
        val cuentas = RoomOrderRepository(db, FakeReloj())
        cuentas.insertar(Cuenta.deMesa("vieja", Ejemplos.I1, 2, Ejemplos.T0, Ejemplos.ACTOR))
        db.openHelper.writableDatabase.execSQL("UPDATE orders SET status = 'COBRADA' WHERE id = 'vieja'")
        cuentas.insertar(Cuenta.deMesa("abierta", Ejemplos.I1, 2, Ejemplos.T0, Ejemplos.ACTOR))
        val antes = cuentas.cuenta("abierta")!!.version

        RoomGestionSalaRepository(db).actualizarMesa(Ejemplos.I1.copy(nombre = "I9"))

        assertEquals("I9", cuentas.cuenta("abierta")!!.mesaNombre)
        assertEquals(antes + 1, cuentas.cuenta("abierta")!!.version)
        assertEquals("I1", cuentas.cuenta("vieja")!!.mesaNombre)
        assertEquals("I9", db.catalog().table(Ejemplos.I1.id)!!.name)
    }
```

> El fixture (`cargarFixture`) ya tiene `zona-interior` y `mesa-i1`, que son `Ejemplos.INTERIOR` y `Ejemplos.I1`. Si `RoomOrderRepository` tiene otra firma de constructor, usa la que tenga (búscala con `grep -n "class RoomOrderRepository" -A3`).

- [ ] **Paso 2: comprobar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.data.RepositoriosGestionTest" > "$TEMP/claude/gradle.log" 2>&1; echo $?`
Esperado: distinto de 0; `Unresolved reference: RoomGestionSalaRepository`.

- [ ] **Paso 3: implementar**

`M/data/db/CatalogDao.kt`, en la sección «Gestión», tras los `@Update` existentes:

```kotlin
    @Query("SELECT * FROM dining_areas ORDER BY sort_order, name")
    fun observeAllAreas(): Flow<List<DiningAreaEntity>>

    @Query("SELECT * FROM dining_areas ORDER BY sort_order, name")
    suspend fun allAreas(): List<DiningAreaEntity>

    @Query("SELECT * FROM dining_areas WHERE id = :id")
    suspend fun areaAny(id: String): DiningAreaEntity?

    @Query("SELECT * FROM tables ORDER BY sort_order, name")
    fun observeAllTables(): Flow<List<TableEntity>>

    @Query("SELECT * FROM tables ORDER BY sort_order, name")
    suspend fun allTables(): List<TableEntity>

    @Query("SELECT COALESCE(MAX(sort_order), 0) FROM dining_areas")
    suspend fun maxAreaOrder(): Int

    @Update
    suspend fun updateArea(row: DiningAreaEntity)

    @Update
    suspend fun updateTable(row: TableEntity)

    @Query("UPDATE dining_areas SET is_active = :active WHERE id = :id")
    suspend fun setAreaActive(id: String, active: Boolean)

    @Query("UPDATE tables SET is_active = :active WHERE id = :id")
    suspend fun setTableActive(id: String, active: Boolean)
```

`M/data/db/OrderDao.kt`, tras `openOfTable`:

```kotlin
    /** Al renombrar o mover una mesa: solo sus cuentas abiertas; las cobradas y anuladas no se tocan. */
    @Query(
        "UPDATE orders SET table_name = :nombre, area_id = :zonaId, version = version + 1 " +
            "WHERE table_id = :mesaId AND status IN ('ABIERTA', 'PRECUENTA')",
    )
    suspend fun updateOpenOfTable(mesaId: String, nombre: String, zonaId: String)
```

`M/application/Puertos.kt`, tras `GestionCartaRepository` (con imports `es.laterraza.tpv.domain.sala.SalaGestion`, `...Zona`, `...Mesa` si no están):

```kotlin
/** Zonas y mesas tal como las ve el encargado: también lo dado de baja. */
interface GestionSalaRepository {
    fun observar(): Flow<SalaGestion>
    suspend fun sala(): SalaGestion
    suspend fun insertarZona(z: Zona)
    /** Cambia nombre y orden; `has_tables` no se toca. */
    suspend fun actualizarZona(z: Zona)
    suspend fun activarZona(id: String, activa: Boolean)
    suspend fun insertarMesa(m: Mesa)
    /** Si cambian el nombre o la zona, también en sus cuentas abiertas (y sube su versión). */
    suspend fun actualizarMesa(m: Mesa)
    suspend fun activarMesa(id: String, activa: Boolean)
}
```

`M/data/repo/RoomGestionSalaRepository.kt`:

```kotlin
package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.GestionSalaRepository
import es.laterraza.tpv.data.db.DiningAreaEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.TableEntity
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.MesaGestion
import es.laterraza.tpv.domain.sala.SalaGestion
import es.laterraza.tpv.domain.sala.Zona
import es.laterraza.tpv.domain.sala.ZonaGestion
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * La sala tal como la ve el encargado: también lo dado de baja. Nada se borra:
 * la baja es `is_active = 0`. Las transacciones las abre el caso de uso.
 */
class RoomGestionSalaRepository @Inject constructor(db: PosDatabase) : GestionSalaRepository {

    private val dao = db.catalog()

    private val cuentas = db.orders()

    private fun sala(zonas: List<DiningAreaEntity>, mesas: List<TableEntity>) = SalaGestion(
        zonas.map { ZonaGestion(it.aDominio(), it.isActive) },
        mesas.map { MesaGestion(it.aDominio(), it.isActive) },
    )

    override fun observar(): Flow<SalaGestion> = combine(dao.observeAllAreas(), dao.observeAllTables(), ::sala)

    override suspend fun sala(): SalaGestion = sala(dao.allAreas(), dao.allTables())

    override suspend fun insertarZona(z: Zona) =
        dao.insertAreas(listOf(DiningAreaEntity(z.id, z.nombre, z.tieneMesas, z.orden)))

    override suspend fun actualizarZona(z: Zona) {
        val fila = dao.areaAny(z.id) ?: throw ErrorCuenta.NoEncontrado("la zona ${z.id}")
        dao.updateArea(fila.copy(name = z.nombre, sortOrder = z.orden))
    }

    override suspend fun activarZona(id: String, activa: Boolean) = dao.setAreaActive(id, activa)

    override suspend fun insertarMesa(m: Mesa) =
        dao.insertTables(listOf(TableEntity(m.id, m.zonaId, m.nombre, m.plazas, m.orden)))

    override suspend fun actualizarMesa(m: Mesa) {
        val fila = dao.table(m.id) ?: throw ErrorCuenta.NoEncontrado("la mesa ${m.id}")
        dao.updateTable(fila.copy(areaId = m.zonaId, name = m.nombre, seats = m.plazas, sortOrder = m.orden))
        if (fila.name != m.nombre || fila.areaId != m.zonaId) cuentas.updateOpenOfTable(m.id, m.nombre, m.zonaId)
    }

    override suspend fun activarMesa(id: String, activa: Boolean) = dao.setTableActive(id, activa)
}
```

> `aDominio()` de `DiningAreaEntity` y `TableEntity` ya existen en `Mapeos.kt:81` (`internal`, mismo módulo). Si `insertAreas`/`insertTables` devuelven algo distinto de `Unit`, convierte esas dos funciones a cuerpo con llaves.

`M/di/RepositoryModule.kt`: import `es.laterraza.tpv.application.GestionSalaRepository` y `es.laterraza.tpv.data.repo.RoomGestionSalaRepository`, y junto a `gestionCarta`:

```kotlin
    @Binds abstract fun gestionSala(impl: RoomGestionSalaRepository): GestionSalaRepository
```

`T/application/Fakes.kt`, tras `FakeGestionCarta` (imports de `GestionSalaRepository`, `SalaGestion`, `ZonaGestion`, `MesaGestion`, `Zona`, `Mesa` si faltan):

```kotlin
class FakeGestionSala(
    private val cuentas: FakeCuentas,
    zonas: List<Zona> = listOf(Ejemplos.INTERIOR, Ejemplos.BARRA),
    mesas: List<Mesa> = listOf(Ejemplos.I1),
) : GestionSalaRepository {
    val flujo = MutableStateFlow(SalaGestion(zonas.map { ZonaGestion(it, true) }, mesas.map { MesaGestion(it, true) }))

    override fun observar(): Flow<SalaGestion> = flujo
    override suspend fun sala(): SalaGestion = flujo.value

    override suspend fun insertarZona(z: Zona) {
        flujo.value = flujo.value.copy(zonas = flujo.value.zonas + ZonaGestion(z, true))
    }

    override suspend fun actualizarZona(z: Zona) {
        flujo.value = flujo.value.copy(
            zonas = flujo.value.zonas.map { if (it.zona.id == z.id) it.copy(zona = it.zona.copy(nombre = z.nombre, orden = z.orden)) else it },
        )
    }

    override suspend fun activarZona(id: String, activa: Boolean) {
        flujo.value = flujo.value.copy(zonas = flujo.value.zonas.map { if (it.zona.id == id) it.copy(activa = activa) else it })
    }

    override suspend fun insertarMesa(m: Mesa) {
        flujo.value = flujo.value.copy(mesas = flujo.value.mesas + MesaGestion(m, true))
    }

    override suspend fun actualizarMesa(m: Mesa) {
        val antes = flujo.value.mesa(m.id)?.mesa ?: throw ErrorCuenta.NoEncontrado("la mesa ${m.id}")
        flujo.value = flujo.value.copy(mesas = flujo.value.mesas.map { if (it.mesa.id == m.id) it.copy(mesa = m) else it })
        if (antes.nombre != m.nombre || antes.zonaId != m.zonaId) {
            cuentas.cuentas.value = cuentas.cuentas.value.mapValues { (_, c) ->
                if (c.mesaId == m.id && c.estado.viva) c.copy(mesaNombre = m.nombre, zonaId = m.zonaId, version = c.version + 1) else c
            }
        }
    }

    override suspend fun activarMesa(id: String, activa: Boolean) {
        flujo.value = flujo.value.copy(mesas = flujo.value.mesas.map { if (it.mesa.id == id) it.copy(activa = activa) else it })
    }
}
```

> `EstadoCuenta.viva` ya existe (ABIERTA o PRECUENTA); lo usa `FakeCuentas.abiertaDeMesa`.

En `Escenario`, tras `val gestionCarta = FakeGestionCarta(catalogo)`:

```kotlin
    val gestionSala = FakeGestionSala(cuentas)
```

- [ ] **Paso 4: comprobar que pasa, y la batería**

Run: la batería completa. Esperado: `0` (incluido `SinBorradosTest`).

- [ ] **Paso 5: commit (con aprobación)**

```bash
git add app/src
git commit -m "Gestión › Sala: repositorio de zonas y mesas, también las de baja

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Tarea 4: Siempre hay una Barra

**Archivos:**
- Modificar: `M/data/seed/DatosDeReferencia.kt`
- Modificar: `M/data/seed/Inicializador.kt` (`asegurarDatos`)
- Modificar: `M/data/seed/SemillaDesdeFichero.kt:30`
- Test: `T/data/InicializadorTest.kt`

**Interfaces:**
- Consume: `CatalogDao.barArea()`, `areaAny(id)`, `setAreaActive`, `maxAreaOrder()`, `insertAreas` (Tarea 3).
- Produce: `DatosDeReferencia.ID_BARRA = "barra"` y `DatosDeReferencia.asegurarBarra(db: PosDatabase)`.

- [ ] **Paso 1: tests que fallan**

Añadir a `T/data/InicializadorTest.kt` (usa el ayudante `filas(tabla)` de la línea 45 y el estilo de los tests de ese archivo; si `filas` devuelve otra cosa que un número, cuenta con `db.catalog().allAreas()`):

```kotlin
    @Test
    fun `sin semilla crea la Barra, y arrancar otra vez no crea otra`() = runBlocking<Unit> {
        Inicializador(db, SemillaVacia()).asegurarDatos()
        Inicializador(db, SemillaVacia()).asegurarDatos()
        val sinMesas = db.catalog().allAreas().filter { !it.hasTables }
        assertEquals(listOf(DatosDeReferencia.ID_BARRA), sinMesas.map { it.id })
        assertEquals("Barra", sinMesas.single().name)
        assertTrue(sinMesas.single().isActive)
    }

    @Test
    fun `si ya hay barra no se crea otra`() = runBlocking<Unit> {
        cargarFixture(db)
        Inicializador(db, SemillaVacia()).asegurarDatos()
        assertEquals(listOf("zona-barra"), db.catalog().allAreas().filter { !it.hasTables }.map { it.id })
    }

    @Test
    fun `una barra dada de baja se recupera en lugar de duplicarse`() = runBlocking<Unit> {
        Inicializador(db, SemillaVacia()).asegurarDatos()
        db.catalog().setAreaActive(DatosDeReferencia.ID_BARRA, false)
        Inicializador(db, SemillaVacia()).asegurarDatos()
        val sinMesas = db.catalog().allAreas().filter { !it.hasTables }
        assertEquals(1, sinMesas.size)
        assertTrue(sinMesas.single().isActive)
    }
```

Y en `T/data/SemillaDesdeFicheroTest.kt`, un test con el fichero de ejemplo que ya usa ese archivo:

```kotlin
    @Test
    fun `si ya hay barra, la del fichero no se añade`() = runBlocking<Unit> {
        Inicializador(db, SemillaVacia()).asegurarDatos()
        // copia aquí la creación de la semilla de fichero que usan los demás tests del archivo
        Inicializador(db, semilla).asegurarDatos()
        assertEquals(1, db.catalog().allAreas().count { !it.hasTables })
    }
```

> Sustituye `semilla` por la forma en que el archivo construye `SemillaDesdeFichero` (con su fichero temporal). Imports: `DatosDeReferencia`, `Inicializador`, `SemillaVacia`, `assertTrue`.

- [ ] **Paso 2: comprobar que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.data.InicializadorTest" --tests "es.laterraza.tpv.data.SemillaDesdeFicheroTest" > "$TEMP/claude/gradle.log" 2>&1; echo $?`
Esperado: distinto de 0; `Unresolved reference: ID_BARRA`.

- [ ] **Paso 3: implementar**

`M/data/seed/DatosDeReferencia.kt`, dentro del `object`:

```kotlin
    const val ID_BARRA = "barra"

    /**
     * Siempre hay una zona sin mesas (especificación de Gestión › Sala, §3.1). Si no hay
     * ninguna activa, recupera la que creó esta función o crea «Barra» al final del orden.
     */
    suspend fun asegurarBarra(db: PosDatabase) {
        val c = db.catalog()
        if (c.barArea() != null) return
        if (c.areaAny(ID_BARRA) != null) {
            c.setAreaActive(ID_BARRA, true)
        } else {
            c.insertAreas(listOf(DiningAreaEntity(ID_BARRA, "Barra", hasTables = false, sortOrder = c.maxAreaOrder() + 1)))
        }
    }
```

(Import `es.laterraza.tpv.data.db.DiningAreaEntity` si falta.)

`M/data/seed/Inicializador.kt`:

```kotlin
    suspend fun asegurarDatos() = db.withTransaction {
        DatosDeReferencia.cargar(db)
        if (db.catalog().countProducts() == 0) semilla.cargar(db)
        DatosDeReferencia.asegurarBarra(db)
    }
```

(Conserva la forma actual de la función; solo se añade la última línea.)

`M/data/seed/SemillaDesdeFichero.kt:30`:

```kotlin
        // Barra solo hay una: si ya existe (la creó `asegurarBarra`), la del fichero sobra.
        val hayBarra = c.barArea() != null
        c.insertAreas(carta.zonas.filter { it.tieneMesas || !hayBarra }.map { DiningAreaEntity(it.id, it.nombre, it.tieneMesas, it.orden) })
```

- [ ] **Paso 4: comprobar que pasan, y la batería**

Run: la batería completa. Esperado: `0`.

- [ ] **Paso 5: commit (con aprobación)**

```bash
git add app/src
git commit -m "Sala: siempre hay una Barra

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Tarea 5: Casos de uso de la sala y eventos del Registro

**Archivos:**
- Modificar: `M/application/Puertos.kt` (`TipoEvento` tras `PIN_BORRADO`; `TipoEntidad` tras `PIN`)
- Crear: `M/application/gestion/EdicionSala.kt`
- Test: `T/application/gestion/SalaCasosTest.kt`

**Interfaces:**
- Consume: Tarea 1 (reglas), Tarea 3 (`GestionSalaRepository`, `FakeGestionSala`, `Escenario.gestionSala`), `OrderRepository.abiertaDeMesa(mesaId)`, `nombreRepetidoAlRecuperar(nombre)` (`NombresFormato.kt`, `internal`), `nuevoEvento`, `exigirEncargado`, `Bloqueo.enUso(que, accion)`.
- Produce (constructor común `(tx: Transaccion, gestion: GestionSalaRepository, sesion: SesionEncargado, auditoria: AuditLog, reloj: Clock, ids: IdGenerator)`; `BajaMesa` añade `cuentas: OrderRepository` al final):

| Clase | Firma |
|---|---|
| `GuardarZona` | `suspend operator fun invoke(id: String?, nombre: String): Zona` |
| `OrdenarZona` | `suspend operator fun invoke(id: String, delta: Int)` |
| `BajaZona` | `suspend fun comprobar(id: String)` y `suspend operator fun invoke(id: String)` |
| `RecuperarZona` | `suspend operator fun invoke(id: String)` |
| `GuardarMesa` | `suspend operator fun invoke(id: String?, nombre: String, plazas: Int?, zonaId: String): Mesa` |
| `CrearSerieMesas` | `suspend operator fun invoke(prefijo: String, desde: Int?, hasta: Int?, plazas: Int?, zonaId: String): List<Mesa>` |
| `OrdenarMesa` | `suspend operator fun invoke(id: String, delta: Int)` |
| `BajaMesa` | `suspend fun comprobar(id: String)` y `suspend operator fun invoke(id: String)` |
| `RecuperarMesa` | `suspend operator fun invoke(id: String)` |

- `TipoEvento`: `ZONA_CREADA = "AREA_CREATED"`, `ZONA_CAMBIADA = "AREA_UPDATED"`, `ZONA_MOVIDA = "AREA_REORDERED"`, `ZONA_BAJA = "AREA_DEACTIVATED"`, `ZONA_RECUPERADA = "AREA_REACTIVATED"`, `MESA_CREADA = "TABLE_CREATED"`, `MESA_CAMBIADA = "TABLE_UPDATED"`, `MESA_MOVIDA = "TABLE_REORDERED"`, `MESA_BAJA = "TABLE_DEACTIVATED"`, `MESA_RECUPERADA = "TABLE_REACTIVATED"`.
- `TipoEntidad`: `ZONA = "dining_area"`, `MESA = "table"`.

- [ ] **Paso 1: test que falla**

`T/application/gestion/SalaCasosTest.kt`:

```kotlin
package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SalaCasosTest {

    private val e = Escenario()
    private val g = e.gestionSala
    private val guardarZona by lazy { GuardarZona(e.tx, g, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val ordenarZona by lazy { OrdenarZona(e.tx, g, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val bajaZona by lazy { BajaZona(e.tx, g, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val recuperarZona by lazy { RecuperarZona(e.tx, g, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val guardarMesa by lazy { GuardarMesa(e.tx, g, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val serie by lazy { CrearSerieMesas(e.tx, g, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val ordenarMesa by lazy { OrdenarMesa(e.tx, g, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val bajaMesa by lazy { BajaMesa(e.tx, g, e.sesion, e.auditoria, e.reloj, e.ids, e.cuentas) }
    private val recuperarMesa by lazy { RecuperarMesa(e.tx, g, e.sesion, e.auditoria, e.reloj, e.ids) }

    @Before
    fun dentro() = e.sesion.abrir()

    @Test
    fun `sin sesión de encargado no se cambia la sala`() = runTest {
        e.sesion.cerrar()
        esperaError<ErrorCuenta.SinPermiso> { guardarZona(null, "Terraza") }
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `una zona nueva tiene mesas, va al final y queda en el Registro`() = runTest {
        val z = guardarZona(null, " Terraza ")
        assertEquals("Terraza", z.nombre)
        assertTrue(z.tieneMesas)
        assertEquals(Ejemplos.BARRA.orden + 1, z.orden)
        val ev = e.auditoria.eventos.last()
        assertEquals(TipoEvento.ZONA_CREADA, ev.tipo)
        assertEquals(TipoEntidad.ZONA, ev.entidad)
        assertEquals(mapOf("despues" to "Terraza"), ev.datos)
    }

    @Test
    fun `renombrar la zona guarda antes y después; con nombre repetido no`() = runTest {
        guardarZona(Ejemplos.BARRA.id, "Barra fuera")
        assertEquals(mapOf("antes" to "Barra", "despues" to "Barra fuera"), e.auditoria.eventos.last().datos)
        val err = esperaError<ErrorCuenta.DatosNoValidos> { guardarZona(Ejemplos.BARRA.id, "interior") }
        assertEquals(listOf(ErrorCampo("nombre", "ya hay una zona con ese nombre")), err.errores)
    }

    @Test
    fun `subir una zona la cambia de posición`() = runTest {
        ordenarZona(Ejemplos.BARRA.id, -1)
        assertEquals(listOf(Ejemplos.BARRA.id, Ejemplos.INTERIOR.id), g.sala().zonasActivas.map { it.id })
        val ev = e.auditoria.eventos.last()
        assertEquals(TipoEvento.ZONA_MOVIDA, ev.tipo)
        assertEquals(mapOf("nombre" to "Barra", "despues" to "posición 1"), ev.datos)
        val n = e.auditoria.eventos.size
        ordenarZona(Ejemplos.BARRA.id, -1)
        assertEquals("en el borde no escribe", n, e.auditoria.eventos.size)
    }

    @Test
    fun `la barra no se da de baja y una zona con mesas tampoco`() = runTest {
        val barra = esperaError<ErrorCuenta.EnUso> { bajaZona.comprobar(Ejemplos.BARRA.id) }
        assertEquals("No se puede dar de baja «Barra»", barra.titulo)
        esperaError<ErrorCuenta.EnUso> { bajaZona(Ejemplos.INTERIOR.id) }
        assertTrue(g.sala().zona(Ejemplos.INTERIOR.id)!!.activa)
    }

    @Test
    fun `una zona vacía se da de baja y se recupera al final`() = runTest {
        val z = guardarZona(null, "Terraza")
        bajaZona(z.id)
        assertFalse(g.sala().zona(z.id)!!.activa)
        assertEquals(TipoEvento.ZONA_BAJA, e.auditoria.eventos.last().tipo)
        recuperarZona(z.id)
        assertTrue(g.sala().zona(z.id)!!.activa)
        assertEquals(TipoEvento.ZONA_RECUPERADA, e.auditoria.eventos.last().tipo)
    }

    @Test
    fun `una mesa nueva va al final de su zona`() = runTest {
        val m = guardarMesa(null, "I2", 6, Ejemplos.INTERIOR.id)
        assertEquals(Ejemplos.I1.orden + 1, m.orden)
        assertEquals(mapOf("despues" to "I2 · 6 plazas · Interior"), e.auditoria.eventos.last().datos)
    }

    @Test
    fun `mesa con datos no válidos no se guarda`() = runTest {
        val err = esperaError<ErrorCuenta.DatosNoValidos> { guardarMesa(null, "i1", 0, Ejemplos.BARRA.id) }
        assertEquals(listOf("nombre", "plazas", "zona"), err.errores.map { it.campo })
        assertEquals(1, g.sala().mesas.size)
    }

    @Test
    fun `renombrar una mesa con cuenta abierta cambia el nombre de la cuenta`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        guardarMesa(Ejemplos.I1.id, "I9", 4, Ejemplos.INTERIOR.id)
        assertEquals("I9", e.cuenta(c.id).mesaNombre)
        assertEquals(c.version + 1, e.cuenta(c.id).version)
        assertEquals(
            mapOf("antes" to "I1 · 4 plazas · Interior", "despues" to "I9 · 4 plazas · Interior"),
            e.auditoria.eventos.last().datos,
        )
    }

    @Test
    fun `guardar sin cambios no escribe en el Registro`() = runTest {
        val n = e.auditoria.eventos.size
        guardarMesa(Ejemplos.I1.id, "I1", 4, Ejemplos.INTERIOR.id)
        assertEquals(n, e.auditoria.eventos.size)
    }

    @Test
    fun `mover de zona pone la mesa al final de la otra`() = runTest {
        val ter = guardarZona(null, "Terraza")
        guardarMesa(null, "T1", 2, ter.id)
        val m = guardarMesa(Ejemplos.I1.id, "I1", 4, ter.id)
        assertEquals(2, m.orden)
        assertEquals(ter.id, g.sala().mesa(Ejemplos.I1.id)!!.mesa.zonaId)
    }

    @Test
    fun `la serie crea todas o ninguna`() = runTest {
        val creadas = serie("I", 2, 4, 4, Ejemplos.INTERIOR.id)
        assertEquals(listOf("I2", "I3", "I4"), creadas.map { it.nombre })
        assertEquals(listOf(2, 3, 4), creadas.map { it.orden })
        assertEquals(3, e.auditoria.eventos.count { it.tipo == TipoEvento.MESA_CREADA })
        val err = esperaError<ErrorCuenta.DatosNoValidos> { serie("I", 4, 6, 4, Ejemplos.INTERIOR.id) }
        assertEquals(listOf(ErrorCampo("prefijo", "ya existen I4")), err.errores)
        assertEquals(4, g.sala().mesas.size)
    }

    @Test
    fun `bajar una mesa dentro de su zona`() = runTest {
        serie("I", 2, 3, 4, Ejemplos.INTERIOR.id)
        ordenarMesa(Ejemplos.I1.id, 1)
        assertEquals(listOf("I2", "I1", "I3"), g.sala().mesasActivasDe(Ejemplos.INTERIOR.id).map { it.nombre })
        assertEquals(TipoEvento.MESA_MOVIDA, e.auditoria.eventos.last().tipo)
    }

    @Test
    fun `una mesa con cuenta abierta no se da de baja`() = runTest {
        e.abrirMesa(Ejemplos.I1.id, 2)
        val err = esperaError<ErrorCuenta.EnUso> { bajaMesa.comprobar(Ejemplos.I1.id) }
        assertEquals(listOf("tiene una cuenta abierta"), err.vinculos)
        esperaError<ErrorCuenta.EnUso> { bajaMesa(Ejemplos.I1.id) }
        assertTrue(g.sala().mesa(Ejemplos.I1.id)!!.activa)
    }

    @Test
    fun `una mesa sin cuenta se da de baja; con su zona de baja no se recupera`() = runTest {
        val ter = guardarZona(null, "Terraza")
        val t1 = guardarMesa(null, "T1", 2, ter.id)
        bajaMesa(t1.id)
        assertEquals(TipoEvento.MESA_BAJA, e.auditoria.eventos.last().tipo)
        bajaZona(ter.id)
        val err = esperaError<ErrorCuenta.EnUso> { recuperarMesa(t1.id) }
        assertEquals("No se puede recuperar «T1»", err.titulo)
        recuperarZona(ter.id)
        recuperarMesa(t1.id)
        assertTrue(g.sala().mesa(t1.id)!!.activa)
        assertEquals(TipoEvento.MESA_RECUPERADA, e.auditoria.eventos.last().tipo)
    }

    @Test
    fun `no se recupera una mesa si otra activa tiene su nombre`() = runTest {
        val i2 = guardarMesa(null, "I2", 4, Ejemplos.INTERIOR.id)
        bajaMesa(i2.id)
        guardarMesa(null, "I2", 4, Ejemplos.INTERIOR.id)
        esperaError<ErrorCuenta.EnUso> { recuperarMesa(i2.id) }
    }
}
```

> `esperaError` está en `T/Errores.kt`: `inline fun <reified T : Throwable> esperaError(bloque: () -> Unit): T`. Al ser `inline`, el bloque puede llamar a funciones `suspend` dentro de `runTest`. `e.sesion.cerrar()` existe (lo usa `GestionViewModel.salir`).

- [ ] **Paso 2: comprobar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.application.gestion.SalaCasosTest" > "$TEMP/claude/gradle.log" 2>&1; echo $?`
Esperado: distinto de 0; `Unresolved reference: GuardarZona`.

- [ ] **Paso 3: implementar**

`M/application/Puertos.kt`, en `object TipoEvento` tras `PIN_BORRADO`:

```kotlin
    const val ZONA_CREADA = "AREA_CREATED"
    const val ZONA_CAMBIADA = "AREA_UPDATED"
    const val ZONA_MOVIDA = "AREA_REORDERED"
    const val ZONA_BAJA = "AREA_DEACTIVATED"
    const val ZONA_RECUPERADA = "AREA_REACTIVATED"
    const val MESA_CREADA = "TABLE_CREATED"
    const val MESA_CAMBIADA = "TABLE_UPDATED"
    const val MESA_MOVIDA = "TABLE_REORDERED"
    const val MESA_BAJA = "TABLE_DEACTIVATED"
    const val MESA_RECUPERADA = "TABLE_REACTIVATED"
```

y en `object TipoEntidad` tras `PIN`:

```kotlin
    const val ZONA = "dining_area"
    const val MESA = "table"
```

`M/application/gestion/EdicionSala.kt`:

```kotlin
package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.GestionSalaRepository
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.carta.enUso
import es.laterraza.tpv.domain.carta.normalizar
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.SalaGestion
import es.laterraza.tpv.domain.sala.Zona
import es.laterraza.tpv.domain.sala.ZonaGestion
import es.laterraza.tpv.domain.sala.bloqueoBajaMesa
import es.laterraza.tpv.domain.sala.bloqueoBajaZona
import es.laterraza.tpv.domain.sala.bloqueoRecuperarMesa
import es.laterraza.tpv.domain.sala.erroresMesa
import es.laterraza.tpv.domain.sala.erroresSerie
import es.laterraza.tpv.domain.sala.erroresZona
import es.laterraza.tpv.domain.sala.nombresSerie
import es.laterraza.tpv.domain.sala.reordenar
import javax.inject.Inject

// Gestión › Sala. Ver la especificación de 2026-10-15, §3 y §4.

private const val QUE = "cambiar la sala"

/** «T4 · 4 plazas · Terraza»: el Registro no depende de cómo esté la sala después. */
private fun describir(m: Mesa, zona: ZonaGestion?) =
    "${m.nombre} · ${m.plazas} ${if (m.plazas == 1) "plaza" else "plazas"} · ${zona?.zona?.nombre ?: m.zonaId}"

private fun SalaGestion.zonaO(id: String) = zona(id) ?: throw ErrorCuenta.NoEncontrado("la zona $id")
private fun SalaGestion.mesaO(id: String) = mesa(id) ?: throw ErrorCuenta.NoEncontrado("la mesa $id")

class GuardarZona @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionSalaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    /** Con [id] nulo, una zona nueva con mesas al final; si no, solo cambia el nombre. */
    suspend operator fun invoke(id: String?, nombre: String): Zona = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val sala = gestion.sala()
        val antes = id?.let { sala.zonaO(it).zona }
        val otras = sala.zonas.filter { it.activa && it.zona.id != id }.map { it.zona.nombre }
        val errores = erroresZona(nombre, otras)
        if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
        val limpio = nombre.trim()
        if (antes == null) {
            val z = Zona(ids.nuevo(), limpio, tieneMesas = true, orden = sala.siguienteOrdenZona())
            gestion.insertarZona(z)
            auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.ZONA_CREADA, TipoEntidad.ZONA, z.id, mapOf("despues" to z.nombre)))
            z
        } else if (antes.nombre == limpio) {
            antes
        } else {
            val z = antes.copy(nombre = limpio)
            gestion.actualizarZona(z)
            auditoria.registrar(
                nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.ZONA_CAMBIADA, TipoEntidad.ZONA, z.id, mapOf("antes" to antes.nombre, "despues" to z.nombre)),
            )
            z
        }
    }
}

/** Sube ([delta] = -1) o baja (+1) entre las zonas activas; en el borde no escribe ni audita. */
class OrdenarZona @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionSalaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String, delta: Int) = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val sala = gestion.sala()
        val z = sala.zonaO(id).zona
        val lista = sala.zonasActivas
        val cambios = reordenar(lista, { it.id }, { it.orden }, id, delta)
        if (cambios.isEmpty()) return@ejecutar
        lista.filter { it.id in cambios }.forEach { gestion.actualizarZona(it.copy(orden = cambios.getValue(it.id))) }
        val posicion = lista.indexOfFirst { it.id == id } + delta + 1
        auditoria.registrar(
            nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.ZONA_MOVIDA, TipoEntidad.ZONA, id, mapOf("nombre" to z.nombre, "despues" to "posición $posicion")),
        )
    }
}

/** Barra nunca; una zona, solo sin mesas activas. [comprobar] avisa antes de pedir confirmación. */
class BajaZona @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionSalaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    private fun exigir(sala: SalaGestion, z: Zona) {
        bloqueoBajaZona(z, sala.mesasActivasDe(z.id))?.let { throw it.enUso(z.nombre) }
    }

    suspend fun comprobar(id: String) {
        exigirEncargado(sesion, QUE)
        val sala = gestion.sala()
        exigir(sala, sala.zonaO(id).zona)
    }

    suspend operator fun invoke(id: String) = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val sala = gestion.sala()
        val z = sala.zonaO(id)
        if (!z.activa) return@ejecutar
        exigir(sala, z.zona)
        gestion.activarZona(id, false)
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.ZONA_BAJA, TipoEntidad.ZONA, id, mapOf("nombre" to z.zona.nombre)))
    }
}

/** Vuelve al final del orden; se rechaza si otra zona activa tiene el mismo nombre. */
class RecuperarZona @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionSalaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String) = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val sala = gestion.sala()
        val z = sala.zonaO(id)
        if (z.activa) return@ejecutar
        if (sala.zonasActivas.any { normalizar(it.nombre) == normalizar(z.zona.nombre) }) throw nombreRepetidoAlRecuperar(z.zona.nombre)
        gestion.actualizarZona(z.zona.copy(orden = sala.siguienteOrdenZona()))
        gestion.activarZona(id, true)
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.ZONA_RECUPERADA, TipoEntidad.ZONA, id, mapOf("nombre" to z.zona.nombre)))
    }
}

/**
 * Alta o cambio de nombre, plazas y zona. Mover de zona la pone al final de la de destino.
 * Con una cuenta abierta se permite: el repositorio actualiza el nombre guardado en ella.
 */
class GuardarMesa @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionSalaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String?, nombre: String, plazas: Int?, zonaId: String): Mesa = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val sala = gestion.sala()
        val antes = id?.let { sala.mesaO(it).mesa }
        val zona = sala.zona(zonaId)
        val otras = sala.mesas.filter { it.activa && it.mesa.id != id }.map { it.mesa.nombre }
        val errores = erroresMesa(nombre, plazas, zona, otras)
        if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
        val orden = if (antes != null && antes.zonaId == zonaId) antes.orden else sala.siguienteOrdenMesa(zonaId)
        val m = Mesa(antes?.id ?: ids.nuevo(), zonaId, nombre.trim(), plazas!!, orden)
        when {
            antes == null -> {
                gestion.insertarMesa(m)
                auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.MESA_CREADA, TipoEntidad.MESA, m.id, mapOf("despues" to describir(m, zona))))
            }
            antes != m -> {
                gestion.actualizarMesa(m)
                auditoria.registrar(
                    nuevoEvento(
                        ids, reloj.ahora(), sesion.actor(), TipoEvento.MESA_CAMBIADA, TipoEntidad.MESA, m.id,
                        mapOf("antes" to describir(antes, sala.zona(antes.zonaId)), "despues" to describir(m, zona)),
                    ),
                )
            }
        }
        m
    }
}

/** Todas o ninguna: si un nombre choca, no se crea ninguna. Van al final de la zona, en el orden de la serie. */
class CrearSerieMesas @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionSalaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(prefijo: String, desde: Int?, hasta: Int?, plazas: Int?, zonaId: String): List<Mesa> = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val sala = gestion.sala()
        val zona = sala.zona(zonaId)
        val errores = erroresSerie(prefijo, desde, hasta, plazas, zona, sala.mesasActivas.map { it.nombre })
        if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
        val primero = sala.siguienteOrdenMesa(zonaId)
        nombresSerie(prefijo, desde!!, hasta!!).mapIndexed { i, n ->
            Mesa(ids.nuevo(), zonaId, n, plazas!!, primero + i).also { m ->
                gestion.insertarMesa(m)
                auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.MESA_CREADA, TipoEntidad.MESA, m.id, mapOf("despues" to describir(m, zona))))
            }
        }
    }
}

/** Sube ([delta] = -1) o baja (+1) dentro de su zona; en el borde no escribe ni audita. */
class OrdenarMesa @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionSalaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String, delta: Int) = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val sala = gestion.sala()
        val m = sala.mesaO(id).mesa
        val lista = sala.mesasActivasDe(m.zonaId)
        val cambios = reordenar(lista, { it.id }, { it.orden }, id, delta)
        if (cambios.isEmpty()) return@ejecutar
        lista.filter { it.id in cambios }.forEach { gestion.actualizarMesa(it.copy(orden = cambios.getValue(it.id))) }
        val posicion = lista.indexOfFirst { it.id == id } + delta + 1
        auditoria.registrar(
            nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.MESA_MOVIDA, TipoEntidad.MESA, id, mapOf("nombre" to m.nombre, "despues" to "posición $posicion")),
        )
    }
}

/** Bloqueada con una cuenta abierta (con o sin precuenta). [comprobar] avisa antes de pedir confirmación. */
class BajaMesa @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionSalaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val cuentas: OrderRepository,
) {
    private suspend fun exigir(m: Mesa) {
        bloqueoBajaMesa(cuentas.abiertaDeMesa(m.id) != null)?.let { throw it.enUso(m.nombre) }
    }

    suspend fun comprobar(id: String) {
        exigirEncargado(sesion, QUE)
        exigir(gestion.sala().mesaO(id).mesa)
    }

    suspend operator fun invoke(id: String) = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val m = gestion.sala().mesaO(id)
        if (!m.activa) return@ejecutar
        exigir(m.mesa)
        gestion.activarMesa(id, false)
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.MESA_BAJA, TipoEntidad.MESA, id, mapOf("nombre" to m.mesa.nombre)))
    }
}

/** Primero la zona (tiene que estar activa) y luego el nombre. Vuelve al final de su zona. */
class RecuperarMesa @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionSalaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String) = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val sala = gestion.sala()
        val m = sala.mesaO(id)
        if (m.activa) return@ejecutar
        bloqueoRecuperarMesa(sala.zona(m.mesa.zonaId))?.let { throw it.enUso(m.mesa.nombre, "recuperar") }
        if (sala.mesasActivas.any { normalizar(it.nombre) == normalizar(m.mesa.nombre) }) throw nombreRepetidoAlRecuperar(m.mesa.nombre)
        gestion.actualizarMesa(m.mesa.copy(orden = sala.siguienteOrdenMesa(m.mesa.zonaId)))
        gestion.activarMesa(id, true)
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.MESA_RECUPERADA, TipoEntidad.MESA, id, mapOf("nombre" to m.mesa.nombre)))
    }
}
```

> `tx.ejecutar { … }` devuelve el valor del bloque, como en `GuardarNombreFormato`. Si el compilador no infiere el tipo en `GuardarZona` por el `if/else if/else`, añade `<Zona>` a `tx.ejecutar`.

- [ ] **Paso 4: comprobar que pasa, y la batería**

Run: la batería completa. Esperado: `0`. (Si el test por reflexión de `RegistroViewModelTest` falla porque los tipos nuevos no tienen texto, es lo que arregla la Tarea 6: hazla en el mismo ciclo antes de dar la batería por buena, o ejecuta aquí solo `SalaCasosTest`.)

- [ ] **Paso 5: commit (con aprobación)**

```bash
git add app/src
git commit -m "Gestión › Sala: casos de uso de zonas y mesas

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Tarea 6: El Registro habla de zonas y mesas

**Archivos:**
- Modificar: `M/ui/core/gestion/RegistroViewModel.kt` (`queEs`, antes de `else -> tipo`, línea ~46)
- Test: `T/ui/core/gestion/RegistroViewModelTest.kt:74` y test nuevo

**Interfaces:**
- Consume: las constantes de `TipoEvento` de la Tarea 5.

- [ ] **Paso 1: test que falla**

En `RegistroViewModelTest.kt`, línea 74: `assertEquals(true, tipos.size >= 32)`. Y añadir:

```kotlin
    @Test
    fun `los eventos de la sala se leen en español`() {
        assertEquals("Zona nueva", queEs(TipoEvento.ZONA_CREADA))
        assertEquals("Zona cambiada", queEs(TipoEvento.ZONA_CAMBIADA))
        assertEquals("Zona movida", queEs(TipoEvento.ZONA_MOVIDA))
        assertEquals("Zona dada de baja", queEs(TipoEvento.ZONA_BAJA))
        assertEquals("Zona recuperada", queEs(TipoEvento.ZONA_RECUPERADA))
        assertEquals("Mesa nueva", queEs(TipoEvento.MESA_CREADA))
        assertEquals("Mesa cambiada", queEs(TipoEvento.MESA_CAMBIADA))
        assertEquals("Mesa movida", queEs(TipoEvento.MESA_MOVIDA))
        assertEquals("Mesa dada de baja", queEs(TipoEvento.MESA_BAJA))
        assertEquals("Mesa recuperada", queEs(TipoEvento.MESA_RECUPERADA))
    }
```

- [ ] **Paso 2: comprobar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.ui.core.gestion.RegistroViewModelTest" > "$TEMP/claude/gradle.log" 2>&1; echo $?`
Esperado: distinto de 0; `expected:<Zona nueva> but was:<AREA_CREATED>`.

- [ ] **Paso 3: implementar**

En `queEs`, antes de `else -> tipo`:

```kotlin
    TipoEvento.ZONA_CREADA -> "Zona nueva"
    TipoEvento.ZONA_CAMBIADA -> "Zona cambiada"
    TipoEvento.ZONA_MOVIDA -> "Zona movida"
    TipoEvento.ZONA_BAJA -> "Zona dada de baja"
    TipoEvento.ZONA_RECUPERADA -> "Zona recuperada"
    TipoEvento.MESA_CREADA -> "Mesa nueva"
    TipoEvento.MESA_CAMBIADA -> "Mesa cambiada"
    TipoEvento.MESA_MOVIDA -> "Mesa movida"
    TipoEvento.MESA_BAJA -> "Mesa dada de baja"
    TipoEvento.MESA_RECUPERADA -> "Mesa recuperada"
```

> Si el Registro tiene además una función que nombra la entidad (por ejemplo, para la columna «qué»), añade `TipoEntidad.ZONA -> "Zona"` y `TipoEntidad.MESA -> "Mesa"` con el mismo patrón; búscala con `grep -n "TipoEntidad\." M/ui/core/gestion/RegistroViewModel.kt`.

- [ ] **Paso 4: comprobar que pasa, y la batería**

Run: la batería completa. Esperado: `0`.

- [ ] **Paso 5: commit (con aprobación)**

```bash
git add app/src
git commit -m "Registro: textos de los cambios de zonas y mesas

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Tarea 7: `SalaGestionViewModel`

**Archivos:**
- Modificar: `M/ui/core/gestion/GestionViewModel.kt:48-77` (`CasosGestion`, tras `recuperarNombreFormato`)
- Modificar: `T/ui/core/gestion/CasosDePrueba.kt` (`casosGestion`)
- Crear: `M/ui/core/gestion/SalaGestionViewModel.kt`
- Test: `T/ui/core/gestion/SalaGestionViewModelTest.kt`

**Interfaces:**
- Consume: casos de la Tarea 5, `GestionSalaRepository`, `SalaGestion`.
- Produce (para la Tarea 8):

```kotlin
enum class TipoSala { ZONA, MESA }
sealed interface DialogoSala {
    data class ConfirmarBaja(val tipo: TipoSala, val id: String, val nombre: String) : DialogoSala
    data class NoSePuede(val titulo: String, val vinculos: List<String>, val queHacer: String) : DialogoSala
    data class Descartar(val nombre: String) : DialogoSala
}
data class FichaZona(val id: String?, val original: String, val nombre: String, val errores: List<ErrorCampo> = emptyList())
data class BorradorMesa(val nombre: String, val plazas: String, val zonaId: String)
data class FichaMesa(val id: String?, val original: BorradorMesa, val borrador: BorradorMesa, val errores: List<ErrorCampo> = emptyList())
data class FichaSerie(val prefijo: String = "", val desde: String = "1", val hasta: String = "", val plazas: String = "4", val zonaId: String, val errores: List<ErrorCampo> = emptyList())
data class VistaSalaGestion(sala, zonaId, fichaZona, fichaMesa, fichaSerie, dialogo) // + zonas, zonasDeBaja, zonaElegida, mesas, mesasDeBaja, zonasConMesas
class SalaGestionViewModel(casos: CasosGestion) : VistaModeloBase()
```

Métodos públicos: `elegirZona(id)`, `nuevaZona()`, `editarZona(id)`, `cambiarNombreZona(texto)`, `guardarZona()`, `ordenarZona(id, delta)`, `nuevaMesa()`, `editarMesa(id)`, `cambiarMesa(b: BorradorMesa)`, `guardarMesa()`, `ordenarMesa(id, delta)`, `nuevaSerie()`, `cambiarSerie(f: FichaSerie)`, `crearSerie()`, `pedirBaja(tipo, id)`, `confirmarBaja()`, `recuperar(tipo, id)`, `pedirCerrarFicha()`, `descartar()`, `cerrarDialogo()`; `estado: StateFlow<VistaSalaGestion>`.

- [ ] **Paso 1: ampliar `CasosGestion` y `casosGestion`**

En `CasosGestion`, tras `val recuperarNombreFormato: RecuperarNombreFormato,` (con sus imports de `es.laterraza.tpv.application.GestionSalaRepository` y de `es.laterraza.tpv.application.gestion.*` uno a uno, como el archivo):

```kotlin
    val gestionSala: GestionSalaRepository,
    val guardarZona: GuardarZona,
    val ordenarZona: OrdenarZona,
    val bajaZona: BajaZona,
    val recuperarZona: RecuperarZona,
    val guardarMesa: GuardarMesa,
    val crearSerieMesas: CrearSerieMesas,
    val ordenarMesa: OrdenarMesa,
    val bajaMesa: BajaMesa,
    val recuperarMesa: RecuperarMesa,
```

En `T/ui/core/gestion/CasosDePrueba.kt`, en la llamada a `CasosGestion(...)`, tras `recuperarNombreFormato = …,` (con imports):

```kotlin
    gestionSala = e.gestionSala,
    guardarZona = GuardarZona(e.tx, e.gestionSala, e.sesion, e.auditoria, e.reloj, e.ids),
    ordenarZona = OrdenarZona(e.tx, e.gestionSala, e.sesion, e.auditoria, e.reloj, e.ids),
    bajaZona = BajaZona(e.tx, e.gestionSala, e.sesion, e.auditoria, e.reloj, e.ids),
    recuperarZona = RecuperarZona(e.tx, e.gestionSala, e.sesion, e.auditoria, e.reloj, e.ids),
    guardarMesa = GuardarMesa(e.tx, e.gestionSala, e.sesion, e.auditoria, e.reloj, e.ids),
    crearSerieMesas = CrearSerieMesas(e.tx, e.gestionSala, e.sesion, e.auditoria, e.reloj, e.ids),
    ordenarMesa = OrdenarMesa(e.tx, e.gestionSala, e.sesion, e.auditoria, e.reloj, e.ids),
    bajaMesa = BajaMesa(e.tx, e.gestionSala, e.sesion, e.auditoria, e.reloj, e.ids, e.cuentas),
    recuperarMesa = RecuperarMesa(e.tx, e.gestionSala, e.sesion, e.auditoria, e.reloj, e.ids),
```

> Si `casosGestion` usa argumentos posicionales en lugar de nombrados, inserta estos en la misma posición (tras `recuperarNombreFormato`).

- [ ] **Paso 2: test que falla**

`T/ui/core/gestion/SalaGestionViewModelTest.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class SalaGestionViewModelTest {

    @get:Rule val main = ReglaMain()
    private val e = Escenario()
    private val vm by lazy { SalaGestionViewModel(casosGestion(e)) }

    @Before
    fun dentro() = e.sesion.abrir()

    @Test
    fun `empieza con la primera zona y sus mesas`() = runTest {
        val v = vm.estado.value
        assertEquals(Ejemplos.INTERIOR.id, v.zonaId)
        assertEquals(listOf("I1"), v.mesas.map { it.nombre })
        assertEquals(listOf(Ejemplos.INTERIOR), v.zonasConMesas)
    }

    @Test
    fun `crear una zona cierra la ficha y avisa`() = runTest {
        vm.nuevaZona()
        vm.cambiarNombreZona("Terraza")
        vm.guardarZona()
        assertNull(vm.estado.value.fichaZona)
        assertEquals("Zona «Terraza» guardada", vm.mensaje.value)
        assertTrue(vm.estado.value.zonas.any { it.nombre == "Terraza" })
    }

    @Test
    fun `los errores de la mesa salen en la ficha`() = runTest {
        vm.nuevaMesa()
        vm.cambiarMesa(vm.estado.value.fichaMesa!!.borrador.copy(nombre = "I1", plazas = "x"))
        vm.guardarMesa()
        assertEquals(
            listOf(ErrorCampo("nombre", "ya hay una mesa con ese nombre"), ErrorCampo("plazas", "de 1 a 99")),
            vm.estado.value.fichaMesa!!.errores,
        )
    }

    @Test
    fun `la serie crea las mesas y avisa cuántas`() = runTest {
        vm.nuevaSerie()
        vm.cambiarSerie(vm.estado.value.fichaSerie!!.copy(prefijo = "I", desde = "2", hasta = "4"))
        vm.crearSerie()
        assertNull(vm.estado.value.fichaSerie)
        assertEquals("3 mesas creadas: I2 a I4", vm.mensaje.value)
        assertEquals(listOf("I1", "I2", "I3", "I4"), vm.estado.value.mesas.map { it.nombre })
    }

    @Test
    fun `la baja bloqueada avisa antes de preguntar`() = runTest {
        e.abrirMesa(Ejemplos.I1.id, 2)
        vm.pedirBaja(TipoSala.MESA, Ejemplos.I1.id)
        val d = vm.estado.value.dialogo as DialogoSala.NoSePuede
        assertEquals("No se puede dar de baja «I1»", d.titulo)
        assertEquals(listOf("tiene una cuenta abierta"), d.vinculos)
    }

    @Test
    fun `la baja confirmada pasa la mesa a dadas de baja`() = runTest {
        vm.pedirBaja(TipoSala.MESA, Ejemplos.I1.id)
        assertEquals(DialogoSala.ConfirmarBaja(TipoSala.MESA, Ejemplos.I1.id, "I1"), vm.estado.value.dialogo)
        vm.confirmarBaja()
        assertNull(vm.estado.value.dialogo)
        assertEquals("Mesa «I1» dada de baja", vm.mensaje.value)
        assertEquals(listOf("I1"), vm.estado.value.mesasDeBaja.map { it.nombre })
        vm.recuperar(TipoSala.MESA, Ejemplos.I1.id)
        assertEquals("Mesa «I1» recuperada", vm.mensaje.value)
    }

    @Test
    fun `cerrar la ficha con cambios pregunta antes de descartar`() = runTest {
        vm.editarMesa(Ejemplos.I1.id)
        vm.pedirCerrarFicha()
        assertNull("sin cambios se cierra", vm.estado.value.fichaMesa)
        vm.editarMesa(Ejemplos.I1.id)
        vm.cambiarMesa(vm.estado.value.fichaMesa!!.borrador.copy(plazas = "6"))
        vm.pedirCerrarFicha()
        assertEquals(DialogoSala.Descartar("I1"), vm.estado.value.dialogo)
        vm.descartar()
        assertNull(vm.estado.value.fichaMesa)
        assertNull(vm.estado.value.dialogo)
    }

    @Test
    fun `con Barra elegida no hay mesas y una mesa nueva va a una zona con mesas`() = runTest {
        vm.elegirZona(Ejemplos.BARRA.id)
        assertFalse(vm.estado.value.zonaElegida!!.tieneMesas)
        assertTrue(vm.estado.value.mesas.isEmpty())
        vm.nuevaMesa()
        assertEquals(Ejemplos.INTERIOR.id, vm.estado.value.fichaMesa!!.borrador.zonaId)
    }
}
```

> `ReglaMain` y `vm.mensaje` existen (los usa `CartaGestionViewModelTest` y `VistaModeloBase`).

- [ ] **Paso 3: comprobar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.ui.core.gestion.SalaGestionViewModelTest" > "$TEMP/claude/gradle.log" 2>&1; echo $?`
Esperado: distinto de 0; `Unresolved reference: SalaGestionViewModel`.

- [ ] **Paso 4: implementar**

`M/ui/core/gestion/SalaGestionViewModel.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.SalaGestion
import es.laterraza.tpv.domain.sala.Zona
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

enum class TipoSala { ZONA, MESA }

sealed interface DialogoSala {
    data class ConfirmarBaja(val tipo: TipoSala, val id: String, val nombre: String) : DialogoSala
    data class NoSePuede(val titulo: String, val vinculos: List<String>, val queHacer: String) : DialogoSala
    data class Descartar(val nombre: String) : DialogoSala
}

/** Ficha de alta o cambio de nombre de una zona. */
data class FichaZona(val id: String?, val original: String, val nombre: String, val errores: List<ErrorCampo> = emptyList())

/** Lo que se escribe en la ficha de la mesa: las plazas como texto, tal cual. */
data class BorradorMesa(val nombre: String, val plazas: String, val zonaId: String)

data class FichaMesa(val id: String?, val original: BorradorMesa, val borrador: BorradorMesa, val errores: List<ErrorCampo> = emptyList())

data class FichaSerie(
    val prefijo: String = "",
    val desde: String = "1",
    val hasta: String = "",
    val plazas: String = "4",
    val zonaId: String,
    val errores: List<ErrorCampo> = emptyList(),
)

data class VistaSalaGestion(
    val sala: SalaGestion = SalaGestion.VACIA,
    val zonaId: String? = null,
    val fichaZona: FichaZona? = null,
    val fichaMesa: FichaMesa? = null,
    val fichaSerie: FichaSerie? = null,
    val dialogo: DialogoSala? = null,
) {
    val zonas: List<Zona> get() = sala.zonasActivas
    val zonasDeBaja: List<Zona> get() = sala.zonas.filter { !it.activa }.map { it.zona }.sortedBy { it.nombre }
    val zonaElegida: Zona? get() = zonas.firstOrNull { it.id == zonaId }
    val mesas: List<Mesa> get() = zonaId?.let(sala::mesasActivasDe).orEmpty()
    val mesasDeBaja: List<Mesa> get() = sala.mesas.filter { !it.activa && it.mesa.zonaId == zonaId }.map { it.mesa }.sortedBy { it.nombre }
    val zonasConMesas: List<Zona> get() = zonas.filter { it.tieneMesas }
}

private enum class Hecho(val texto: String) { GUARDADA("guardada"), BAJA("dada de baja"), RECUPERADA("recuperada") }

/** «Zona «Terraza» guardada», «Mesa «T4» dada de baja». */
private fun textoHecho(tipo: TipoSala, nombre: String, hecho: Hecho) = when (tipo) {
    TipoSala.ZONA -> "Zona «$nombre» ${hecho.texto}"
    TipoSala.MESA -> "Mesa «$nombre» ${hecho.texto}"
}

class SalaGestionViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val local = MutableStateFlow(VistaSalaGestion())

    val estado: StateFlow<VistaSalaGestion> = combine(casos.gestionSala.observar(), local) { sala, l ->
        // Si la zona elegida se da de baja, se elige la primera.
        val elegida = l.zonaId?.takeIf { id -> sala.zonasActivas.any { it.id == id } } ?: sala.zonasActivas.firstOrNull()?.id
        l.copy(sala = sala, zonaId = elegida)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaSalaGestion())

    private fun fijar(cambio: (VistaSalaGestion) -> VistaSalaGestion) { local.value = cambio(local.value) }

    private fun noSePuede(e: ErrorCuenta.EnUso) = fijar { it.copy(dialogo = DialogoSala.NoSePuede(e.titulo, e.vinculos, e.queHacer)) }

    private fun nombreDe(tipo: TipoSala, id: String): String? = when (tipo) {
        TipoSala.ZONA -> estado.value.sala.zona(id)?.zona?.nombre
        TipoSala.MESA -> estado.value.sala.mesa(id)?.mesa?.nombre
    }

    fun elegirZona(id: String) = fijar { it.copy(zonaId = id) }

    // Zonas

    fun nuevaZona() = fijar { it.copy(fichaZona = FichaZona(null, "", "")) }

    fun editarZona(id: String) {
        val nombre = nombreDe(TipoSala.ZONA, id) ?: return
        fijar { it.copy(fichaZona = FichaZona(id, nombre, nombre)) }
    }

    fun cambiarNombreZona(texto: String) = fijar { v -> v.copy(fichaZona = v.fichaZona?.copy(nombre = texto)) }

    fun guardarZona() = lanzar {
        val f = local.value.fichaZona ?: return@lanzar
        try {
            val z = casos.guardarZona(f.id, f.nombre)
            fijar { it.copy(fichaZona = null, zonaId = if (f.id == null) z.id else it.zonaId) }
            avisar(textoHecho(TipoSala.ZONA, z.nombre, Hecho.GUARDADA))
        } catch (e: ErrorCuenta.DatosNoValidos) {
            fijar { v -> v.copy(fichaZona = v.fichaZona?.copy(errores = e.errores)) }
        }
    }

    fun ordenarZona(id: String, delta: Int) = lanzar { casos.ordenarZona(id, delta) }

    // Mesas

    /** En la zona elegida si tiene mesas; si no (Barra), en la primera que tenga. */
    fun nuevaMesa() {
        val v = estado.value
        val zona = v.zonaElegida?.takeIf { it.tieneMesas } ?: v.zonasConMesas.firstOrNull() ?: return
        val b = BorradorMesa("", "4", zona.id)
        fijar { it.copy(fichaMesa = FichaMesa(null, b, b)) }
    }

    fun editarMesa(id: String) {
        val m = estado.value.sala.mesa(id)?.mesa ?: return
        val b = BorradorMesa(m.nombre, m.plazas.toString(), m.zonaId)
        fijar { it.copy(fichaMesa = FichaMesa(id, b, b)) }
    }

    fun cambiarMesa(b: BorradorMesa) = fijar { v -> v.copy(fichaMesa = v.fichaMesa?.copy(borrador = b)) }

    fun guardarMesa() = lanzar {
        val f = local.value.fichaMesa ?: return@lanzar
        val b = f.borrador
        try {
            val m = casos.guardarMesa(f.id, b.nombre, b.plazas.trim().toIntOrNull(), b.zonaId)
            fijar { it.copy(fichaMesa = null) }
            avisar(textoHecho(TipoSala.MESA, m.nombre, Hecho.GUARDADA))
        } catch (e: ErrorCuenta.DatosNoValidos) {
            fijar { v -> v.copy(fichaMesa = v.fichaMesa?.copy(errores = e.errores)) }
        }
    }

    fun ordenarMesa(id: String, delta: Int) = lanzar { casos.ordenarMesa(id, delta) }

    fun nuevaSerie() {
        val v = estado.value
        val zona = v.zonaElegida?.takeIf { it.tieneMesas } ?: v.zonasConMesas.firstOrNull() ?: return
        fijar { it.copy(fichaSerie = FichaSerie(zonaId = zona.id)) }
    }

    fun cambiarSerie(f: FichaSerie) = fijar { it.copy(fichaSerie = f) }

    fun crearSerie() = lanzar {
        val f = local.value.fichaSerie ?: return@lanzar
        try {
            val creadas = casos.crearSerieMesas(f.prefijo, f.desde.trim().toIntOrNull(), f.hasta.trim().toIntOrNull(), f.plazas.trim().toIntOrNull(), f.zonaId)
            fijar { it.copy(fichaSerie = null, zonaId = f.zonaId) }
            avisar(
                if (creadas.size == 1) "1 mesa creada: ${creadas[0].nombre}"
                else "${creadas.size} mesas creadas: ${creadas.first().nombre} a ${creadas.last().nombre}",
            )
        } catch (e: ErrorCuenta.DatosNoValidos) {
            fijar { v -> v.copy(fichaSerie = v.fichaSerie?.copy(errores = e.errores)) }
        }
    }

    // Bajas y recuperaciones

    /** Si está bloqueada lo dice ya, antes de preguntar. */
    fun pedirBaja(tipo: TipoSala, id: String) = lanzar {
        val nombre = nombreDe(tipo, id) ?: return@lanzar
        try {
            when (tipo) {
                TipoSala.ZONA -> casos.bajaZona.comprobar(id)
                TipoSala.MESA -> casos.bajaMesa.comprobar(id)
            }
            fijar { it.copy(dialogo = DialogoSala.ConfirmarBaja(tipo, id, nombre)) }
        } catch (e: ErrorCuenta.EnUso) {
            noSePuede(e)
        }
    }

    fun confirmarBaja() = lanzar {
        val d = local.value.dialogo as? DialogoSala.ConfirmarBaja ?: return@lanzar
        fijar { it.copy(dialogo = null) }
        try {
            when (d.tipo) {
                TipoSala.ZONA -> casos.bajaZona(d.id)
                TipoSala.MESA -> casos.bajaMesa(d.id)
            }
            fijar { it.copy(fichaMesa = if (d.tipo == TipoSala.MESA) null else it.fichaMesa) }
            avisar(textoHecho(d.tipo, d.nombre, Hecho.BAJA))
        } catch (e: ErrorCuenta.EnUso) {
            noSePuede(e)
        }
    }

    fun recuperar(tipo: TipoSala, id: String) = lanzar {
        val nombre = nombreDe(tipo, id) ?: return@lanzar
        try {
            when (tipo) {
                TipoSala.ZONA -> casos.recuperarZona(id)
                TipoSala.MESA -> casos.recuperarMesa(id)
            }
            avisar(textoHecho(tipo, nombre, Hecho.RECUPERADA))
        } catch (e: ErrorCuenta.EnUso) {
            noSePuede(e)
        }
    }

    // Fichas y diálogos

    /** Con cambios sin guardar pregunta; si no, cierra. */
    fun pedirCerrarFicha() {
        val v = local.value
        val nombre = when {
            v.fichaZona != null && v.fichaZona.nombre != v.fichaZona.original -> v.fichaZona.original.ifBlank { "la zona nueva" }
            v.fichaMesa != null && v.fichaMesa.borrador != v.fichaMesa.original -> v.fichaMesa.original.nombre.ifBlank { "la mesa nueva" }
            v.fichaSerie != null && v.fichaSerie.copy(errores = emptyList()) != FichaSerie(zonaId = v.fichaSerie.zonaId) -> "la serie"
            else -> null
        }
        if (nombre != null) fijar { it.copy(dialogo = DialogoSala.Descartar(nombre)) } else descartar()
    }

    fun descartar() = fijar { it.copy(fichaZona = null, fichaMesa = null, fichaSerie = null, dialogo = null) }

    fun cerrarDialogo() = fijar { it.copy(dialogo = null) }
}
```

- [ ] **Paso 5: comprobar que pasa, y la batería**

Run: la batería completa. Esperado: `0`. (Hilt: `CasosGestion` recibe los casos nuevos por `@Inject`; `GestionSalaRepository` lo da `RepositoryModule` desde la Tarea 3.)

- [ ] **Paso 6: commit (con aprobación)**

```bash
git add app/src
git commit -m "Gestión › Sala: estado y acciones de la pantalla

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Tarea 8: Pantalla «Sala» y cableado

**Archivos:**
- Modificar: `M/ui/core/gestion/CartaGestionPantalla.kt` (`Campo` y `Elegir` pasan de `private` a `internal`)
- Modificar: `M/ui/core/gestion/Dialogos.kt` (`SIN_TOQUE_FUERA` pasa de `private` a `internal`)
- Crear: `M/ui/core/gestion/SalaGestionPantalla.kt`
- Modificar: `M/ui/core/gestion/GestionPantalla.kt:38` (pestaña), `:41` (firma), `:59-61` (`MostrarMensaje`), `:91-96` (`when`)
- Modificar: `M/MainActivity.kt:115` y `:140` (busca la ruta exacta con `grep -rn "CartaGestionViewModel(casos.gestion)" app/src/main`)

**Interfaces:**
- Consume: todo lo de la Tarea 7; `Campo(etiqueta, valor, error, modifier, alCambiar)`, `Elegir(etiqueta, opciones: List<Pair<String, String>>, elegido, error, modifier, alElegir)`, `DescartarCambios(nombre, alSeguir, alDescartar)`, `SIN_TOQUE_FUERA`.

> Antes de escribir, abre `CartaGestionPantalla.kt` y `Dialogos.kt` y copia el orden exacto de parámetros de `Campo`, `Elegir` y `DescartarCambios` (el plan los cita de memoria del código; si el orden difiere, manda el código).

- [ ] **Paso 1: visibilidad**

En `CartaGestionPantalla.kt`: `private fun Campo(` → `internal fun Campo(` y `private fun Elegir(` → `internal fun Elegir(` (con su `@Composable` y `@OptIn` intactos). En `Dialogos.kt`: `private val SIN_TOQUE_FUERA` → `internal val SIN_TOQUE_FUERA`.

- [ ] **Paso 2: la pantalla**

`M/ui/core/gestion/SalaGestionPantalla.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.domain.carta.ErrorCampo

private fun List<ErrorCampo>.de(campo: String) = firstOrNull { it.campo == campo }?.texto

@Composable
fun SalaGestionPantalla(vm: SalaGestionViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxSize()) {
        ColumnaZonas(v, vm)
        VerticalDivider()
        Column(Modifier.weight(1f).padding(16.dp)) {
            val zona = v.zonaElegida
            when {
                zona == null -> Text("Crea una zona para empezar.")
                !zona.tieneMesas -> Text("${zona.nombre} no tiene mesas: sus cuentas van por el nombre del cliente.")
                else -> MesasDeZona(v, vm)
            }
        }
    }
    v.fichaZona?.let { FichaZonaVista(it, vm) }
    v.fichaMesa?.let { FichaMesaVista(it, v, vm) }
    v.fichaSerie?.let { FichaSerieVista(it, v, vm) }
    v.dialogo?.let { DialogoSalaVista(it, vm) }
}

@Composable
private fun ColumnaZonas(v: VistaSalaGestion, vm: SalaGestionViewModel) {
    var verBaja by remember { mutableStateOf(false) }
    Column(Modifier.width(260.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        v.zonas.forEach { z ->
            val elegida = z.id == v.zonaId
            Text(
                if (z.tieneMesas) z.nombre else "${z.nombre} (fija)",
                Modifier.fillMaxWidth()
                    .then(if (elegida) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier)
                    .clickable { vm.elegirZona(z.id) }
                    .padding(12.dp),
            )
        }
        OutlinedButton(onClick = vm::nuevaZona, modifier = Modifier.fillMaxWidth()) { Text("Nueva zona") }
        v.zonaElegida?.let { z ->
            OutlinedButton(onClick = { vm.editarZona(z.id) }, modifier = Modifier.fillMaxWidth()) { Text("Cambiar nombre") }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = { vm.ordenarZona(z.id, -1) }, modifier = Modifier.weight(1f)) { Text("Subir") }
                OutlinedButton(onClick = { vm.ordenarZona(z.id, 1) }, modifier = Modifier.weight(1f)) { Text("Bajar") }
            }
            OutlinedButton(onClick = { vm.pedirBaja(TipoSala.ZONA, z.id) }, enabled = z.tieneMesas, modifier = Modifier.fillMaxWidth()) { Text("Dar de baja") }
        }
        if (v.zonasDeBaja.isNotEmpty()) {
            TextButton(onClick = { verBaja = !verBaja }) { Text(if (verBaja) "Ocultar dadas de baja" else "Dadas de baja (${v.zonasDeBaja.size})") }
            if (verBaja) v.zonasDeBaja.forEach { z ->
                Row(Modifier.fillMaxWidth().padding(start = 12.dp)) {
                    Text(z.nombre, Modifier.weight(1f).padding(top = 12.dp))
                    TextButton(onClick = { vm.recuperar(TipoSala.ZONA, z.id) }) { Text("Recuperar") }
                }
            }
        }
    }
}

@Composable
private fun MesasDeZona(v: VistaSalaGestion, vm: SalaGestionViewModel) {
    var verBaja by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = vm::nuevaMesa) { Text("Nueva mesa") }
        OutlinedButton(onClick = vm::nuevaSerie) { Text("Nueva serie") }
    }
    LazyVerticalGrid(
        GridCells.Adaptive(150.dp),
        Modifier.weight(1f).padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(v.mesas, key = { it.id }) { m ->
            Card(Modifier.clickable { vm.editarMesa(m.id) }) {
                Column(Modifier.padding(16.dp)) {
                    Text(m.nombre, style = MaterialTheme.typography.titleLarge)
                    Text("${m.plazas} ${if (m.plazas == 1) "plaza" else "plazas"}")
                }
            }
        }
    }
    if (v.mesasDeBaja.isNotEmpty()) {
        TextButton(onClick = { verBaja = !verBaja }) { Text(if (verBaja) "Ocultar mesas dadas de baja" else "Mesas dadas de baja (${v.mesasDeBaja.size})") }
        if (verBaja) v.mesasDeBaja.forEach { m ->
            Row(Modifier.fillMaxWidth()) {
                Text(m.nombre, Modifier.weight(1f).padding(top = 12.dp))
                TextButton(onClick = { vm.recuperar(TipoSala.MESA, m.id) }) { Text("Recuperar") }
            }
        }
    }
}

@Composable
private fun FichaZonaVista(f: FichaZona, vm: SalaGestionViewModel) {
    AlertDialog(
        onDismissRequest = vm::pedirCerrarFicha,
        properties = SIN_TOQUE_FUERA,
        title = { Text(if (f.id == null) "Nueva zona" else "Cambiar nombre") },
        text = { Campo("Nombre", f.nombre, f.errores.de("nombre"), Modifier.fillMaxWidth(), vm::cambiarNombreZona) },
        confirmButton = { Button(onClick = vm::guardarZona) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::pedirCerrarFicha) { Text("Cancelar") } },
    )
}

@Composable
private fun FichaMesaVista(f: FichaMesa, v: VistaSalaGestion, vm: SalaGestionViewModel) {
    val b = f.borrador
    AlertDialog(
        onDismissRequest = vm::pedirCerrarFicha,
        properties = SIN_TOQUE_FUERA,
        title = { Text(if (f.id == null) "Nueva mesa" else "Mesa ${f.original.nombre}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Campo("Nombre", b.nombre, f.errores.de("nombre"), Modifier.fillMaxWidth()) { vm.cambiarMesa(b.copy(nombre = it)) }
                Campo("Plazas", b.plazas, f.errores.de("plazas"), Modifier.fillMaxWidth()) { vm.cambiarMesa(b.copy(plazas = it)) }
                Elegir("Zona", v.zonasConMesas.map { it.id to it.nombre }, b.zonaId, f.errores.de("zona"), Modifier.fillMaxWidth()) {
                    vm.cambiarMesa(b.copy(zonaId = it))
                }
                f.id?.let { id ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.ordenarMesa(id, -1) }) { Text("Subir") }
                        OutlinedButton(onClick = { vm.ordenarMesa(id, 1) }) { Text("Bajar") }
                        OutlinedButton(onClick = { vm.pedirBaja(TipoSala.MESA, id) }) { Text("Dar de baja") }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = vm::guardarMesa) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::pedirCerrarFicha) { Text("Cancelar") } },
    )
}

@Composable
private fun FichaSerieVista(f: FichaSerie, v: VistaSalaGestion, vm: SalaGestionViewModel) {
    AlertDialog(
        onDismissRequest = vm::pedirCerrarFicha,
        properties = SIN_TOQUE_FUERA,
        title = { Text("Nueva serie de mesas") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Campo("Prefijo (p. ej. T)", f.prefijo, f.errores.de("prefijo"), Modifier.fillMaxWidth()) { vm.cambiarSerie(f.copy(prefijo = it)) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Campo("Desde", f.desde, f.errores.de("desde"), Modifier.weight(1f)) { vm.cambiarSerie(f.copy(desde = it)) }
                    Campo("Hasta", f.hasta, f.errores.de("hasta"), Modifier.weight(1f)) { vm.cambiarSerie(f.copy(hasta = it)) }
                }
                Campo("Plazas de cada mesa", f.plazas, f.errores.de("plazas"), Modifier.fillMaxWidth()) { vm.cambiarSerie(f.copy(plazas = it)) }
                Elegir("Zona", v.zonasConMesas.map { it.id to it.nombre }, f.zonaId, f.errores.de("zona"), Modifier.fillMaxWidth()) {
                    vm.cambiarSerie(f.copy(zonaId = it))
                }
            }
        },
        confirmButton = { Button(onClick = vm::crearSerie) { Text("Crear") } },
        dismissButton = { TextButton(onClick = vm::pedirCerrarFicha) { Text("Cancelar") } },
    )
}

@Composable
private fun DialogoSalaVista(d: DialogoSala, vm: SalaGestionViewModel) {
    when (d) {
        is DialogoSala.ConfirmarBaja -> AlertDialog(
            onDismissRequest = vm::cerrarDialogo,
            properties = SIN_TOQUE_FUERA,
            title = { Text("¿Dar de baja «${d.nombre}»?") },
            text = { Text("Deja de salir en la Sala. Las cuentas y los tickets de antes no cambian, y se puede recuperar.") },
            confirmButton = {
                Button(onClick = vm::confirmarBaja, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Dar de baja") }
            },
            dismissButton = { TextButton(onClick = vm::cerrarDialogo) { Text("Cancelar") } },
        )
        is DialogoSala.NoSePuede -> AlertDialog(
            onDismissRequest = vm::cerrarDialogo,
            properties = SIN_TOQUE_FUERA,
            title = { Text(d.titulo) },
            text = { Column { d.vinculos.forEach { Text("• $it") }; Text(d.queHacer, Modifier.padding(top = 8.dp)) } },
            confirmButton = { Button(onClick = vm::cerrarDialogo) { Text("Entendido") } },
        )
        is DialogoSala.Descartar -> DescartarCambios(d.nombre, alSeguir = vm::cerrarDialogo, alDescartar = vm::descartar)
    }
}
```

> El campo de plazas, desde y hasta: si `Campo` admite `keyboardOptions`, pásale `KeyboardOptions(keyboardType = KeyboardType.Number)`; si no, déjalo como está (la validación ya rechaza lo que no es número).

- [ ] **Paso 3: cableado**

`GestionPantalla.kt`:

```kotlin
enum class Pestana(val titulo: String) { CARTA("Carta"), SALA("Sala"), CALENDARIO("Calendario"), PERMISOS("Permisos"), REGISTRO("Registro") }

@Composable
fun GestionPantalla(vm: GestionViewModel, carta: CartaGestionViewModel, sala: SalaGestionViewModel, calendario: CalendarioViewModel, registro: RegistroViewModel, alVolver: () -> Unit) {
```

tras `MostrarMensaje(carta, avisos)`: `MostrarMensaje(sala, avisos)`; y en el `when (pestana)`, tras `Pestana.CARTA -> CartaGestionPantalla(carta)`: `Pestana.SALA -> SalaGestionPantalla(sala)`.

`MainActivity.kt`, tras la línea de `cartaGestion`:

```kotlin
        val salaGestion = remember { vistaModelo { SalaGestionViewModel(casos.gestion) } }
```

y en la llamada a `GestionPantalla(...)` pasa `salaGestion` justo detrás de `cartaGestion` (posicional o `sala = salaGestion`, según cómo esté escrita la llamada). Import `es.laterraza.tpv.ui.core.gestion.SalaGestionViewModel` si el archivo importa los ViewModel uno a uno.

- [ ] **Paso 4: batería**

Run: la batería completa. Esperado: `0` (compila `assembleDebug` con la pantalla).

- [ ] **Paso 5: commit (con aprobación)**

```bash
git add app/src
git commit -m "Gestión › Sala: pestaña de zonas y mesas

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Tarea 9: Prueba en la tablet

Sin código nuevo salvo correcciones. Los cambios en datos reales los hace o los confirma el usuario; el PIN de encargado se introduce desde el transcript sin mostrarlo (ver memoria de la sesión) y después `unset P`.

- [ ] **Paso 1: instalar sin borrar datos**

```bash
ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb"
"$ADB" devices
"$ADB" install -r app/build/outputs/apk/debug/app-debug.apk
```

Esperado: `Success`. La app arranca; la base pasa a la versión 4 sin perder nada (abrir Tickets: los del día siguen con su «Mesa …»).

- [ ] **Paso 2: recorrido (el usuario confirma cada cambio de datos)**

1. Gestión › Sala: la columna de zonas muestra las de siempre y Barra con «(fija)»; «Dar de baja» está desactivado en Barra.
2. Nueva serie en una zona de prueba (por ejemplo «Pruebas», T1 a T3, 2 plazas): aparecen T1, T2, T3 al final; el aviso dice «3 mesas creadas: T1 a T3».
3. Repetir la serie: aviso «ya existen T1, T2, T3» y no se crea nada.
4. Renombrar T1 a T9 y moverla a otra zona: aparece al final de la zona nueva; en la Sala de servicio sale en su sitio.
5. Abrir una cuenta en T9 desde la Sala, volver a Gestión e intentar darla de baja: «No se puede dar de baja «T9»» con «tiene una cuenta abierta».
6. Renombrar T9 con la cuenta abierta: la cuenta enseña el nombre nuevo. El usuario cobra o anula la cuenta (las acciones de cobro las lanza el usuario).
7. Renombrar la mesa otra vez: en Tickets, el ticket cobrado sigue con el nombre que tenía al cobrar.
8. Dar de baja T2 y T3, luego la zona «Pruebas»; recuperar la zona y una mesa.
9. Gestión › Registro: salen «Mesa nueva», «Mesa cambiada», «Mesa dada de baja», «Zona recuperada»… con antes y después.

- [ ] **Paso 3: dejar los datos como quiera el usuario**

Preguntar si las zonas y mesas de prueba se quedan dadas de baja o se recuperan. No se borra nada.

- [ ] **Paso 4: commit de correcciones si las hubo (con aprobación)**
