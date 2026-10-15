# Datos del bar (emisor real del ticket): plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** El encargado escribe en Gestión › Datos del bar los datos fiscales; el ticket imprime los de su venta, la precuenta los vigentes y la Sala avisa si faltan.

**Architecture:** Modelo y reglas puras en `domain/emisor`; tabla de versiones `issuer_versions` (solo inserción) y columna `sales.issuer_id` con la migración 4→5; puerto `EmisorRepository` con su adaptador Room; casos de uso `ConsultarEmisor`/`GuardarEmisor` en `application/gestion`; el cobro sella el emisor vigente en la venta dentro de su transacción; la interfaz añade la pestaña, la franja de la Sala y cambia la maqueta.

**Tech Stack:** Kotlin, Jetpack Compose M3, Room sobre SQLCipher, Hilt, JUnit 4, Robolectric, kotlinx-coroutines-test.

**Spec:** `docs/superpowers/specs/2026-10-15-emisor-ticket-design.md`

## Global Constraints

- `domain/` y `application/` no llevan Android, Hilt (salvo `@Inject` de javax, como el resto) ni Room.
- Prohibidos en `data/db` `@Delete`, `@Query("DELETE` y `OnConflictStrategy.REPLACE` (salvo `OutboxDao.kt`). La tabla nueva solo inserta, con `OnConflictStrategy.ABORT`.
- El histórico no cambia: un ticket ya emitido se ve siempre con el emisor de su venta.
- Datos privados: ningún dato real del titular en el código, los tests, la documentación ni git. Los tests usan DNI inventados con letra correcta: `12345678Z`, `00000000T`, `87654321X`, NIE `X1234567L`, `Y1234567X`, `Z1234567R`.
- Textos exactos de error: «El nombre comercial admite hasta 40 caracteres.», «Falta el nombre y apellidos del titular.», «El titular admite hasta 60 caracteres.», «Falta el NIF.», «El NIF debe ser un DNI o un NIE.», «La letra del NIF no corresponde al número.», «Cada línea de la dirección admite hasta 42 caracteres.», «El teléfono no es válido.»
- Otros textos exactos: «Datos fiscales pendientes», «Datos del bar» (pestaña), «Datos del bar cambiados» (Registro), «Faltan los datos fiscales del bar» (franja), «Datos del bar guardados», «No hay cambios que guardar», «cambiar los datos del bar» (permiso).
- Constantes: `TipoEvento.EMISOR_CAMBIADO = "ISSUER_UPDATED"`, `TipoEntidad.EMISOR = "issuer"`.
- Base de datos: pasa de la versión 4 a la 5; se exporta `app/schemas/es.laterraza.tpv.data.db.PosDatabase/5.json`.
- JDK: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"` antes de cada `./gradlew`.
- Batería completa: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`.
- Commits en español, terminados en la línea `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Sin amend, sin force push, sin push.
- Rutas abreviadas: `M` = `app/src/main/java/es/laterraza/tpv`, `T` = `app/src/test/java/es/laterraza/tpv`.

## Mapa de ficheros

| Fichero | Qué hace |
|---|---|
| `M/domain/emisor/Emisor.kt` (nuevo) | `Emisor`, `BorradorEmisor`, `validarNif`, `erroresEmisor`, `cabeceraTicket` |
| `M/data/db/IssuerVersionEntity.kt`, `M/data/db/IssuerDao.kt` (nuevos) | Tabla y DAO |
| `M/data/db/SaleEntity.kt`, `PosDatabase.kt`, `Migraciones.kt` | `issuer_id`, versión 5, `MIGRACION_4_5` |
| `M/data/repo/RoomEmisorRepository.kt` (nuevo), `Mapeos.kt`, `RoomSaleRepository.kt` | Adaptador y mapeos |
| `M/application/Puertos.kt` | `EmisorRepository`, constantes |
| `M/application/gestion/EdicionEmisor.kt` (nuevo) | `ConsultarEmisor`, `GuardarEmisor` |
| `M/application/cuenta/Cobrar.kt`, `M/domain/venta/Venta.kt` | El cobro sella `emisorId` |
| `M/ui/core/gestion/EmisorGestionViewModel.kt`, `EmisorGestionPantalla.kt` (nuevos) | Pestaña Datos del bar |
| `M/ui/core/sala/*`, `M/ui/core/Navegacion.kt`, `M/ui/core/MainActivity.kt` | Franja y navegación a la pestaña |
| `M/ui/core/ticket/*` | Maqueta y ticket con el emisor del dominio |

---

### Task 1: Modelo y reglas del emisor (dominio)

**Files:**
- Create: `M/domain/emisor/Emisor.kt`
- Test: `T/domain/emisor/EmisorTest.kt`

**Interfaces:**
- Consumes: `es.laterraza.tpv.domain.carta.ErrorCampo(campo: String, texto: String)`.
- Produces (paquete `es.laterraza.tpv.domain.emisor`):
  - `data class Emisor(id, nombreComercial: String?, titular: String, nif: String, direccion1: String?, direccion2: String?, telefono: String?, ts: Long, empleadoId: String)` con `fun borrador(): BorradorEmisor`, `fun resumen(): String`, `fun lineasCabecera(ancho: Int): List<String>`.
  - `data class BorradorEmisor(nombreComercial = "", titular = "", nif = "", direccion1 = "", direccion2 = "", telefono = "")` con `fun normalizado(): BorradorEmisor` y `fun aEmisor(id: String, ts: Long, empleadoId: String): Emisor`.
  - `sealed interface ResultadoNif { data class Valido(val nif: String); data object Vacio; data object Formato; data object Letra }`, `fun validarNif(texto: String): ResultadoNif`, `fun normalizarNif(texto: String): String`.
  - `fun erroresEmisor(b: BorradorEmisor): List<ErrorCampo>` con campos `"nombreComercial"`, `"titular"`, `"nif"`, `"direccion1"`, `"direccion2"`, `"telefono"`.
  - `const val SIN_DATOS_FISCALES = "Datos fiscales pendientes"` y `fun cabeceraTicket(emisor: Emisor?, ancho: Int): List<String>`.

- [ ] **Step 1: Escribir los tests que fallan**

`T/domain/emisor/EmisorTest.kt`:

```kotlin
package es.laterraza.tpv.domain.emisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmisorTest {

    private val completo = BorradorEmisor(
        nombreComercial = "Bar de Prueba",
        titular = "Ana Pérez Gómez",
        nif = "12345678Z",
        direccion1 = "Calle Mayor 1",
        direccion2 = "28001 Madrid",
        telefono = "600 000 000",
    )

    private fun campos(b: BorradorEmisor) = erroresEmisor(b).map { it.campo }
    private fun texto(b: BorradorEmisor, campo: String) = erroresEmisor(b).first { it.campo == campo }.texto

    @Test
    fun `un DNI y un NIE válidos pasan, con espacios, guiones, puntos y minúsculas`() {
        assertEquals(ResultadoNif.Valido("12345678Z"), validarNif("12.345.678-z"))
        assertEquals(ResultadoNif.Valido("00000000T"), validarNif(" 00000000 t "))
        assertEquals(ResultadoNif.Valido("87654321X"), validarNif("87654321X"))
        assertEquals(ResultadoNif.Valido("X1234567L"), validarNif("x-1234567-l"))
        assertEquals(ResultadoNif.Valido("Y1234567X"), validarNif("Y1234567X"))
        assertEquals(ResultadoNif.Valido("Z1234567R"), validarNif("Z 1234567 R"))
    }

    @Test
    fun `una letra que no corresponde se rechaza`() {
        assertEquals(ResultadoNif.Letra, validarNif("12345678A"))
        assertEquals(ResultadoNif.Letra, validarNif("X1234567Z"))
    }

    @Test
    fun `longitud mala, prefijo de NIE malo y CIF se rechazan por formato`() {
        assertEquals(ResultadoNif.Formato, validarNif("1234567Z"))
        assertEquals(ResultadoNif.Formato, validarNif("123456789Z"))
        assertEquals(ResultadoNif.Formato, validarNif("W1234567L"))
        assertEquals(ResultadoNif.Formato, validarNif("B12345678"))
        assertEquals(ResultadoNif.Vacio, validarNif("  - "))
    }

    @Test
    fun `una ficha completa no tiene errores`() {
        assertEquals(emptyList<String>(), campos(completo))
    }

    @Test
    fun `titular y NIF son obligatorios, los demás no`() {
        val vacio = BorradorEmisor()
        assertEquals(listOf("titular", "nif"), campos(vacio))
        assertEquals("Falta el nombre y apellidos del titular.", texto(vacio, "titular"))
        assertEquals("Falta el NIF.", texto(vacio, "nif"))
        assertEquals(emptyList<String>(), campos(BorradorEmisor(titular = "Ana Pérez", nif = "12345678Z")))
    }

    @Test
    fun `los mensajes del NIF dicen qué falla`() {
        assertEquals("El NIF debe ser un DNI o un NIE.", texto(completo.copy(nif = "B12345678"), "nif"))
        assertEquals("La letra del NIF no corresponde al número.", texto(completo.copy(nif = "12345678A"), "nif"))
    }

    @Test
    fun `los límites de longitud cuentan sin los espacios de los extremos`() {
        assertEquals(emptyList<String>(), campos(completo.copy(nombreComercial = "  " + "a".repeat(40) + "  ")))
        assertEquals("El nombre comercial admite hasta 40 caracteres.", texto(completo.copy(nombreComercial = "a".repeat(41)), "nombreComercial"))
        assertEquals(emptyList<String>(), campos(completo.copy(titular = "a".repeat(60))))
        assertEquals("El titular admite hasta 60 caracteres.", texto(completo.copy(titular = "a".repeat(61)), "titular"))
        assertEquals("Falta el nombre y apellidos del titular.", texto(completo.copy(titular = "   "), "titular"))
        assertEquals("Cada línea de la dirección admite hasta 42 caracteres.", texto(completo.copy(direccion1 = "a".repeat(43)), "direccion1"))
        assertEquals("Cada línea de la dirección admite hasta 42 caracteres.", texto(completo.copy(direccion2 = "a".repeat(43)), "direccion2"))
        assertEquals(emptyList<String>(), campos(completo.copy(direccion1 = "a".repeat(42), direccion2 = "b".repeat(42))))
    }

    @Test
    fun `el teléfono admite cifras, espacios y un más inicial, con 9 a 15 cifras`() {
        listOf("600000000", "+34 600 000 000", "912 34 56 78", "+".plus("1".repeat(15))).forEach {
            assertEquals(it, emptyList<String>(), campos(completo.copy(telefono = it)))
        }
        listOf("60000000", "1".repeat(16), "600-000-000", "600 000 00+0", "+ 600000000", "tel 600000000").forEach {
            assertEquals(it, "El teléfono no es válido.", texto(completo.copy(telefono = it), "telefono"))
        }
    }

    @Test
    fun `al normalizar se recortan los textos, el NIF va en mayúsculas y los vacíos quedan en nada`() {
        val e = BorradorEmisor(
            nombreComercial = "  ",
            titular = "  Ana   Pérez ",
            nif = "12 345 678-z",
            direccion1 = " Calle Mayor 1 ",
            telefono = " +34  600   000 000 ",
        ).aEmisor("em-1", 5L, "emp-encargado")
        assertEquals(Emisor("em-1", null, "Ana   Pérez", "12345678Z", "Calle Mayor 1", null, "+34 600 000 000", 5L, "emp-encargado"), e)
        assertEquals(e.borrador(), BorradorEmisor(titular = "Ana   Pérez", nif = "12 345 678-z", direccion1 = "Calle Mayor 1", telefono = "+34  600 000 000").normalizado())
    }

    @Test
    fun `el encabezado lleva nombre comercial, titular, NIF, dirección y teléfono, centrados`() {
        val e = completo.aEmisor("em-1", 0L, "emp")
        val lineas = e.lineasCabecera(42)
        assertEquals(listOf("Bar de Prueba", "Ana Pérez Gómez", "NIF: 12345678Z", "Calle Mayor 1", "28001 Madrid", "Tel. 600 000 000"), lineas.map { it.trim() })
        assertEquals(" ".repeat((42 - "NIF: 12345678Z".length) / 2) + "NIF: 12345678Z", lineas[2])
        lineas.forEach { assertTrue(it.length <= 42) }
    }

    @Test
    fun `sin opcionales el encabezado es titular y NIF`() {
        val e = BorradorEmisor(titular = "Ana Pérez", nif = "12345678Z").aEmisor("em-1", 0L, "emp")
        assertEquals(listOf("Ana Pérez", "NIF: 12345678Z"), e.lineasCabecera(42).map { it.trim() })
    }

    @Test
    fun `un titular largo se parte por palabras sin pasar del ancho`() {
        val titular = "María de los Ángeles Fernández-Villaverde de la Concepción" // 58 caracteres
        val e = BorradorEmisor(titular = titular, nif = "12345678Z").aEmisor("em-1", 0L, "emp")
        val lineas = e.lineasCabecera(42)
        assertEquals(listOf("María de los Ángeles Fernández-Villaverde", "de la Concepción", "NIF: 12345678Z"), lineas.map { it.trim() })
        lineas.forEach { assertTrue(it.length <= 42) }
    }

    @Test
    fun `una palabra más larga que el ancho se corta`() {
        val e = BorradorEmisor(titular = "a".repeat(50), nif = "12345678Z").aEmisor("em-1", 0L, "emp")
        assertEquals(listOf("a".repeat(42), "a".repeat(8), "NIF: 12345678Z"), e.lineasCabecera(42).map { it.trim() })
    }

    @Test
    fun `sin emisor el encabezado dice que faltan los datos fiscales`() {
        assertEquals(listOf(" ".repeat((42 - SIN_DATOS_FISCALES.length) / 2) + "Datos fiscales pendientes"), cabeceraTicket(null, 42))
        val e = completo.aEmisor("em-1", 0L, "emp")
        assertEquals(e.lineasCabecera(42), cabeceraTicket(e, 42))
    }

    @Test
    fun `el resumen para el Registro junta los datos que hay`() {
        assertEquals(
            "Bar de Prueba · Ana Pérez Gómez · NIF 12345678Z · Calle Mayor 1 · 28001 Madrid · Tel. 600 000 000",
            completo.aEmisor("em-1", 0L, "emp").resumen(),
        )
        assertEquals("Ana Pérez · NIF 12345678Z", BorradorEmisor(titular = "Ana Pérez", nif = "12345678Z").aEmisor("x", 0L, "e").resumen())
    }
}
```

- [ ] **Step 2: Ejecutar y comprobar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.emisor.EmisorTest"`
Expected: FAIL de compilación («Unresolved reference: BorradorEmisor»).

- [ ] **Step 3: Implementar**

`M/domain/emisor/Emisor.kt`:

```kotlin
package es.laterraza.tpv.domain.emisor

import es.laterraza.tpv.domain.carta.ErrorCampo

/**
 * Datos fiscales del bar en un momento dado. Cada cambio es una versión nueva;
 * la venta guarda el id de la que estaba vigente al cobrar.
 */
data class Emisor(
    val id: String,
    val nombreComercial: String?,
    val titular: String,
    val nif: String,
    val direccion1: String?,
    val direccion2: String?,
    val telefono: String?,
    val ts: Long,
    val empleadoId: String,
) {
    /** Lo que se escribe en la ficha; sirve también para saber si hay cambios. */
    fun borrador() = BorradorEmisor(
        nombreComercial.orEmpty(), titular, nif, direccion1.orEmpty(), direccion2.orEmpty(), telefono.orEmpty(),
    )

    /** Una línea para el Registro: «Bar · Titular · NIF … · Tel. …». */
    fun resumen(): String =
        listOfNotNull(nombreComercial, titular, "NIF $nif", direccion1, direccion2, telefono?.let { "Tel. $it" }).joinToString(" · ")

    /** Encabezado del ticket, centrado y sin pasar de [ancho] columnas. */
    fun lineasCabecera(ancho: Int): List<String> = buildList {
        nombreComercial?.let { addAll(partir(it, ancho)) }
        addAll(partir(titular, ancho))
        add("NIF: $nif")
        direccion1?.let { addAll(partir(it, ancho)) }
        direccion2?.let { addAll(partir(it, ancho)) }
        telefono?.let { add("Tel. $it") }
    }.map { centrar(it, ancho) }
}

/** La ficha tal como se escribe, sin validar. */
data class BorradorEmisor(
    val nombreComercial: String = "",
    val titular: String = "",
    val nif: String = "",
    val direccion1: String = "",
    val direccion2: String = "",
    val telefono: String = "",
) {
    fun normalizado() = BorradorEmisor(
        nombreComercial.trim(),
        titular.trim(),
        normalizarNif(nif),
        direccion1.trim(),
        direccion2.trim(),
        telefono.trim().replace(ESPACIOS, " "),
    )

    /** Solo para un borrador sin errores ([erroresEmisor] vacío). */
    fun aEmisor(id: String, ts: Long, empleadoId: String): Emisor {
        val n = normalizado()
        return Emisor(
            id, n.nombreComercial.ifEmpty { null }, n.titular, n.nif,
            n.direccion1.ifEmpty { null }, n.direccion2.ifEmpty { null }, n.telefono.ifEmpty { null }, ts, empleadoId,
        )
    }
}

sealed interface ResultadoNif {
    data class Valido(val nif: String) : ResultadoNif
    data object Vacio : ResultadoNif
    data object Formato : ResultadoNif
    data object Letra : ResultadoNif
}

private const val LETRAS_NIF = "TRWAGMYFPDXBNJZSQVHLCKE"
private val DNI = Regex("[0-9]{8}[A-Z]")
private val NIE = Regex("[XYZ][0-9]{7}[A-Z]")
private val TELEFONO = Regex("\\+?[0-9][0-9 ]*")
private val ESPACIOS = Regex("\\s+")

/** Mayúsculas, sin espacios, guiones ni puntos. */
fun normalizarNif(texto: String): String = texto.uppercase().filterNot { it.isWhitespace() || it == '-' || it == '.' }

/** DNI (8 cifras y letra) o NIE (X, Y o Z, 7 cifras y letra). Comprueba la letra, no que exista. */
fun validarNif(texto: String): ResultadoNif {
    val nif = normalizarNif(texto)
    val cifras = when {
        nif.isEmpty() -> return ResultadoNif.Vacio
        DNI.matches(nif) -> nif.take(8)
        NIE.matches(nif) -> "XYZ".indexOf(nif[0]).toString() + nif.substring(1, 8)
        else -> return ResultadoNif.Formato
    }
    return if (LETRAS_NIF[cifras.toInt() % 23] == nif.last()) ResultadoNif.Valido(nif) else ResultadoNif.Letra
}

fun erroresEmisor(b: BorradorEmisor): List<ErrorCampo> {
    val n = b.normalizado()
    return buildList {
        if (n.nombreComercial.length > 40) add(ErrorCampo("nombreComercial", "El nombre comercial admite hasta 40 caracteres."))
        when {
            n.titular.isEmpty() -> add(ErrorCampo("titular", "Falta el nombre y apellidos del titular."))
            n.titular.length > 60 -> add(ErrorCampo("titular", "El titular admite hasta 60 caracteres."))
        }
        when (validarNif(n.nif)) {
            ResultadoNif.Vacio -> add(ErrorCampo("nif", "Falta el NIF."))
            ResultadoNif.Formato -> add(ErrorCampo("nif", "El NIF debe ser un DNI o un NIE."))
            ResultadoNif.Letra -> add(ErrorCampo("nif", "La letra del NIF no corresponde al número."))
            is ResultadoNif.Valido -> Unit
        }
        if (n.direccion1.length > 42) add(ErrorCampo("direccion1", "Cada línea de la dirección admite hasta 42 caracteres."))
        if (n.direccion2.length > 42) add(ErrorCampo("direccion2", "Cada línea de la dirección admite hasta 42 caracteres."))
        if (n.telefono.isNotEmpty() && !(TELEFONO.matches(n.telefono) && n.telefono.count { it.isDigit() } in 9..15)) {
            add(ErrorCampo("telefono", "El teléfono no es válido."))
        }
    }
}

const val SIN_DATOS_FISCALES = "Datos fiscales pendientes"

/** Encabezado del ticket o de la precuenta; sin emisor, el aviso de que faltan los datos. */
fun cabeceraTicket(emisor: Emisor?, ancho: Int): List<String> =
    emisor?.lineasCabecera(ancho) ?: listOf(centrar(SIN_DATOS_FISCALES, ancho))

private fun centrar(texto: String, ancho: Int): String =
    " ".repeat(((ancho - texto.length) / 2).coerceAtLeast(0)) + texto

/** Parte por palabras; una palabra que no cabe se corta. */
private fun partir(texto: String, ancho: Int): List<String> {
    val lineas = mutableListOf<String>()
    var actual = ""
    texto.split(' ').filter { it.isNotEmpty() }.flatMap { it.chunked(ancho) }.forEach { trozo ->
        actual = when {
            actual.isEmpty() -> trozo
            actual.length + 1 + trozo.length <= ancho -> "$actual $trozo"
            else -> { lineas += actual; trozo }
        }
    }
    if (actual.isNotEmpty()) lineas += actual
    return lineas
}
```

Nota: el titular se recorta solo en los extremos («Ana   Pérez» conserva los espacios interiores); `partir` los colapsa al imprimir. El test de normalización lo fija así a propósito.

- [ ] **Step 4: Ejecutar y comprobar que pasa**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.domain.emisor.EmisorTest"`
Expected: PASS (15 tests).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/es/laterraza/tpv/domain/emisor/Emisor.kt app/src/test/java/es/laterraza/tpv/domain/emisor/EmisorTest.kt
git commit -m "Emisor: modelo, validación del NIF y encabezado del ticket

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: Tabla de versiones del emisor y migración 4→5

**Files:**
- Create: `M/data/db/IssuerVersionEntity.kt`, `M/data/db/IssuerDao.kt`
- Modify: `M/data/db/SaleEntity.kt` (índices y última columna), `M/data/db/PosDatabase.kt`, `M/data/db/Migraciones.kt`, `M/data/repo/Mapeos.kt` (`Venta.aEntidad`, `SaleEntity.aDominio`), `M/domain/venta/Venta.kt`
- Create (generado): `app/schemas/es.laterraza.tpv.data.db.PosDatabase/5.json`
- Test: `T/data/MigracionTest.kt`

**Interfaces:**
- Consumes: nada de tareas anteriores.
- Produces:
  - `IssuerVersionEntity(id, ts, employeeId, tradeName?, holderName, nif, addressLine1?, addressLine2?, phone?)`.
  - `IssuerDao`: `fun observeCurrent(): Flow<IssuerVersionEntity?>`, `suspend fun current(): IssuerVersionEntity?`, `suspend fun byId(id: String): IssuerVersionEntity?`, `suspend fun insert(row: IssuerVersionEntity)`.
  - `PosDatabase.issuers(): IssuerDao`, `MIGRACION_4_5`, `SaleEntity.issuerId: String?`.
  - `Venta.emisorId: String? = null` (último parámetro), mapeado a `sales.issuer_id` en los dos sentidos.

- [ ] **Step 1: Escribir el test de migración que falla**

Añadir al final de `T/data/MigracionTest.kt` (antes de la llave que cierra la clase), e importar `es.laterraza.tpv.data.db.MIGRACION_4_5` junto a los otros imports de migraciones:

```kotlin
    @Test
    fun `de la 4 a la 5 las ventas quedan sin emisor y la tabla de emisores vacía`() {
        ayudante.createDatabase(nombre, 4).apply {
            execSQL(
                "INSERT INTO sales (id, ticket_number, ts, order_id, series_id, number, subtotal_cents, vat_cents, total_cents, status, employee_id, device_id, shift_id, fiscal_record_id, sync_state) " +
                    "VALUES ('venta','T-1',0,'cobrada','serie',1,1636,164,1800,'EMITIDA','e','d',NULL,NULL,'PENDIENTE')",
            )
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 5, true, MIGRACION_4_5)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
        assertEquals(listOf("venta:NULL"), texto("SELECT id || ':' || COALESCE(issuer_id, 'NULL') FROM sales"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM issuer_versions"))
        db.close()
    }
```

- [ ] **Step 2: Ejecutar y comprobar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.data.MigracionTest"`
Expected: FAIL de compilación («Unresolved reference: MIGRACION_4_5»).

- [ ] **Step 3: Implementar la tabla, el DAO y la migración**

`M/data/db/IssuerVersionEntity.kt`:

```kotlin
package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Una versión de los datos fiscales del bar. Solo se insertan; la vigente es la de mayor `ts`. */
@Entity(tableName = "issuer_versions", indices = [Index(value = ["ts"])])
data class IssuerVersionEntity(
    @PrimaryKey val id: String,
    val ts: Long,
    @ColumnInfo(name = "employee_id") val employeeId: String,
    @ColumnInfo(name = "trade_name") val tradeName: String?,
    @ColumnInfo(name = "holder_name") val holderName: String,
    val nif: String,
    @ColumnInfo(name = "address_line1") val addressLine1: String?,
    @ColumnInfo(name = "address_line2") val addressLine2: String?,
    val phone: String?,
)
```

`M/data/db/IssuerDao.kt`:

```kotlin
package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface IssuerDao {
    @Query("SELECT * FROM issuer_versions ORDER BY ts DESC, rowid DESC LIMIT 1")
    fun observeCurrent(): Flow<IssuerVersionEntity?>

    @Query("SELECT * FROM issuer_versions ORDER BY ts DESC, rowid DESC LIMIT 1")
    suspend fun current(): IssuerVersionEntity?

    @Query("SELECT * FROM issuer_versions WHERE id = :id")
    suspend fun byId(id: String): IssuerVersionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(row: IssuerVersionEntity)
}
```

`M/data/db/SaleEntity.kt`: en el array `indices = [ ... ]` de `@Entity`, añadir `Index(value = ["issuer_id"]),` tras `Index(value = ["shift_id"]),`; y como último parámetro del constructor:

```kotlin
    /** Versión del emisor vigente al cobrar (`issuer_versions.id`); NULL en las ventas anteriores a la versión 5. */
    @ColumnInfo(name = "issuer_id") val issuerId: String? = null,
```

`M/data/db/PosDatabase.kt`:
- en `entities = [...]`, tras `FormatNameEntity::class`, añadir `// Datos del bar (versión 5)` y `IssuerVersionEntity::class,`;
- `version = 4` pasa a `version = 5`;
- añadir `abstract fun issuers(): IssuerDao` tras `abstract fun gestion(): GestionDao`;
- `.addMigrations(MIGRACION_1_2, MIGRACION_2_3, MIGRACION_3_4)` pasa a `.addMigrations(MIGRACION_1_2, MIGRACION_2_3, MIGRACION_3_4, MIGRACION_4_5)`.

`M/data/db/Migraciones.kt`, al final:

```kotlin
/** Datos del bar: versiones del emisor y, en cada venta, la que estaba vigente. No toca datos. */
val MIGRACION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `issuer_versions` (`id` TEXT NOT NULL, `ts` INTEGER NOT NULL, `employee_id` TEXT NOT NULL, " +
                "`trade_name` TEXT, `holder_name` TEXT NOT NULL, `nif` TEXT NOT NULL, `address_line1` TEXT, `address_line2` TEXT, " +
                "`phone` TEXT, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_issuer_versions_ts` ON `issuer_versions` (`ts`)")
        db.execSQL("ALTER TABLE `sales` ADD COLUMN `issuer_id` TEXT")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sales_issuer_id` ON `sales` (`issuer_id`)")
    }
}
```

`M/domain/venta/Venta.kt`: añadir como último parámetro de `data class Venta(...)`:

```kotlin
    /** Versión de los datos del bar con que se emitió; null si aún no estaban escritos. */
    val emisorId: String? = null,
```

`M/data/repo/Mapeos.kt`: en `Venta.aEntidad()` añadir `issuerId = emisorId,` tras `syncState = SyncState.PENDING.value,`; en `SaleEntity.aDominio(lineas, pagos)` añadir `emisorId = issuerId,` tras `pago = pagos.first().aDominio(),`.

- [ ] **Step 4: Compilar para exportar `5.json` y compararlo con la migración**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL y aparece `app/schemas/es.laterraza.tpv.data.db.PosDatabase/5.json`.
Comprobar a mano que el `createSql` de `issuer_versions` en `5.json` lleva las mismas columnas, tipos y `NOT NULL` que el `CREATE TABLE` de `MIGRACION_4_5` (con `${TABLE_NAME}` en lugar del nombre), y que hay índices `index_issuer_versions_ts` e `index_sales_issuer_id`. Si difieren, copiar el del JSON.

- [ ] **Step 5: Ejecutar y comprobar que pasa**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.data.*"`
Expected: PASS (incluidas las migraciones 1→2, 2→3, 3→4 y la nueva 4→5, y el resto de pruebas de Room).

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/es/laterraza/tpv/data app/src/main/java/es/laterraza/tpv/domain/venta/Venta.kt app/schemas app/src/test/java/es/laterraza/tpv/data/MigracionTest.kt
git commit -m "Datos: versiones del emisor y emisor de cada venta (base 5)

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: Puerto `EmisorRepository`, adaptador Room y doble de pruebas

**Files:**
- Modify: `M/application/Puertos.kt`, `M/data/repo/Mapeos.kt`, `M/di/RepositoryModule.kt`, `T/application/Fakes.kt`, `T/domain/Ejemplos.kt`
- Create: `M/data/repo/RoomEmisorRepository.kt`
- Test: `T/data/RoomEmisorRepositoryTest.kt`

**Interfaces:**
- Consumes: `Emisor` (Task 1); `IssuerDao`, `IssuerVersionEntity`, `PosDatabase.issuers()` (Task 2).
- Produces:
  - `interface EmisorRepository { fun observar(): Flow<Emisor?>; suspend fun vigente(): Emisor?; suspend fun insertar(e: Emisor); suspend fun emisor(id: String): Emisor? }` en `es.laterraza.tpv.application`.
  - `class RoomEmisorRepository @Inject constructor(db: PosDatabase) : EmisorRepository`.
  - `class FakeEmisores : EmisorRepository` con `val flujo: MutableStateFlow<List<Emisor>>`; `Escenario.emisores: FakeEmisores`.
  - `Ejemplos.EMISOR: Emisor` (titular «Ana Pérez Gómez», NIF `12345678Z`).

- [ ] **Step 1: Escribir el test que falla**

`T/data/RoomEmisorRepositoryTest.kt`:

```kotlin
package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomEmisorRepository
import es.laterraza.tpv.domain.Ejemplos
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RoomEmisorRepositoryTest {

    private lateinit var db: PosDatabase
    private lateinit var repo: RoomEmisorRepository

    @Before
    fun abrir() {
        db = baseEnMemoria()
        repo = RoomEmisorRepository(db)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `sin versiones no hay emisor vigente`() = runBlocking<Unit> {
        assertNull(repo.vigente())
        assertNull(repo.observar().first())
    }

    @Test
    fun `el vigente es la versión más reciente y las anteriores se siguen leyendo por id`() = runBlocking<Unit> {
        val a = Ejemplos.EMISOR
        val b = a.copy(id = "emisor-2", nombreComercial = null, telefono = null, ts = a.ts + 1)
        repo.insertar(a)
        repo.insertar(b)
        assertEquals(b, repo.vigente())
        assertEquals(b, repo.observar().first())
        assertEquals(a, repo.emisor("emisor-1"))
        assertNull(repo.emisor("no-existe"))
    }
}
```

- [ ] **Step 2: Ejecutar y comprobar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.data.RoomEmisorRepositoryTest"`
Expected: FAIL de compilación («Unresolved reference: RoomEmisorRepository»).

- [ ] **Step 3: Implementar**

`M/application/Puertos.kt`: importar `es.laterraza.tpv.domain.emisor.Emisor` y añadir tras `SaleRepository`:

```kotlin
/** Versiones de los datos fiscales del bar; nunca se cambian ni se borran. */
interface EmisorRepository {
    /** El vigente (la versión más reciente) o null si aún no hay datos. */
    fun observar(): Flow<Emisor?>
    suspend fun vigente(): Emisor?
    suspend fun insertar(e: Emisor)
    /** Cualquier versión, también las antiguas: la usa el ticket de una venta pasada. */
    suspend fun emisor(id: String): Emisor?
}
```

`M/data/repo/Mapeos.kt`: importar `IssuerVersionEntity` y `Emisor`, y añadir:

```kotlin
internal fun Emisor.aEntidad() = IssuerVersionEntity(
    id = id, ts = ts, employeeId = empleadoId, tradeName = nombreComercial, holderName = titular, nif = nif,
    addressLine1 = direccion1, addressLine2 = direccion2, phone = telefono,
)

internal fun IssuerVersionEntity.aDominio() = Emisor(
    id = id, nombreComercial = tradeName, titular = holderName, nif = nif,
    direccion1 = addressLine1, direccion2 = addressLine2, telefono = phone, ts = ts, empleadoId = employeeId,
)
```

`M/data/repo/RoomEmisorRepository.kt`:

```kotlin
package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.EmisorRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.emisor.Emisor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Las transacciones las abre el caso de uso. */
class RoomEmisorRepository @Inject constructor(db: PosDatabase) : EmisorRepository {
    private val dao = db.issuers()

    override fun observar(): Flow<Emisor?> = dao.observeCurrent().map { it?.aDominio() }
    override suspend fun vigente(): Emisor? = dao.current()?.aDominio()
    override suspend fun insertar(e: Emisor) = dao.insert(e.aEntidad())
    override suspend fun emisor(id: String): Emisor? = dao.byId(id)?.aDominio()
}
```

`M/di/RepositoryModule.kt`: añadir (con sus imports):

```kotlin
    @Binds abstract fun emisores(impl: RoomEmisorRepository): EmisorRepository
```

`T/domain/Ejemplos.kt`: importar `es.laterraza.tpv.domain.emisor.Emisor` y añadir dentro de `object Ejemplos`, después de `ACTOR`:

```kotlin
    /** Datos inventados: el DNI 12345678Z tiene la letra bien, pero no es de nadie del bar. */
    val EMISOR = Emisor(
        "emisor-1", "Bar de Prueba", "Ana Pérez Gómez", "12345678Z",
        "Calle Mayor 1", "28001 Madrid", "600 000 000", T0, "emp-encargado",
    )
```

`T/application/Fakes.kt`: importar `es.laterraza.tpv.domain.emisor.Emisor` y añadir:

```kotlin
class FakeEmisores : EmisorRepository {
    val flujo = MutableStateFlow<List<Emisor>>(emptyList())
    override fun observar(): Flow<Emisor?> = flujo.map { it.maxByOrNull { e -> e.ts } }
    override suspend fun vigente(): Emisor? = flujo.value.maxByOrNull { it.ts }
    override suspend fun insertar(e: Emisor) {
        check(flujo.value.none { it.id == e.id }) { "emisor repetido: ${e.id}" }
        flujo.value = flujo.value + e
    }
    override suspend fun emisor(id: String): Emisor? = flujo.value.firstOrNull { it.id == id }
}
```

Y en `class Escenario`, justo antes de `val cobrar = ...`: `val emisores = FakeEmisores()`.

(`maxByOrNull` devuelve el primero de los empatados; en Room el empate lo deshace `rowid DESC`. Los tests no dependen del empate: `GuardarEmisor` nunca repite `ts`, ver Task 4.)

- [ ] **Step 4: Ejecutar y comprobar que pasa**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.data.RoomEmisorRepositoryTest"`
Expected: PASS (2 tests). Después `./gradlew :app:assembleDebug` para que Hilt valide el `@Binds`: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/es/laterraza/tpv/application/Puertos.kt app/src/main/java/es/laterraza/tpv/data/repo app/src/main/java/es/laterraza/tpv/di/RepositoryModule.kt app/src/test/java/es/laterraza/tpv/application/Fakes.kt app/src/test/java/es/laterraza/tpv/domain/Ejemplos.kt app/src/test/java/es/laterraza/tpv/data/RoomEmisorRepositoryTest.kt
git commit -m "Emisor: puerto, repositorio Room y doble de pruebas

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 4: Casos de uso `ConsultarEmisor` y `GuardarEmisor`, y texto del Registro

**Files:**
- Create: `M/application/gestion/EdicionEmisor.kt`
- Modify: `M/application/Puertos.kt` (`TipoEvento`, `TipoEntidad`), `M/ui/core/gestion/RegistroViewModel.kt` (`queEs`), `T/ui/core/gestion/RegistroViewModelTest.kt` (umbral)
- Test: `T/application/gestion/EmisorCasosTest.kt`

**Interfaces:**
- Consumes: `BorradorEmisor`, `erroresEmisor`, `Emisor.borrador()`, `Emisor.resumen()`, `BorradorEmisor.aEmisor` (Task 1); `EmisorRepository`, `FakeEmisores`, `Escenario.emisores` (Task 3); `Transaccion`, `SesionEncargado`, `AuditLog`, `Clock`, `IdGenerator`, `exigirEncargado`, `nuevoEvento` (existentes).
- Produces:
  - `class ConsultarEmisor @Inject constructor(emisores: EmisorRepository) { operator fun invoke(): Flow<Emisor?> }`.
  - `class GuardarEmisor @Inject constructor(tx, emisores, sesion, auditoria, reloj, ids) { suspend operator fun invoke(borrador: BorradorEmisor): Boolean }` — `true` si guardó una versión nueva, `false` si no había cambios; lanza `ErrorCuenta.SinPermiso` o `ErrorCuenta.DatosNoValidos`.
  - `TipoEvento.EMISOR_CAMBIADO = "ISSUER_UPDATED"`, `TipoEntidad.EMISOR = "issuer"`.

Decisión de este plan (no está en la especificación, la refuerza): la versión nueva lleva `ts = max(reloj.ahora(), anterior.ts + 1)`. Si el reloj de la tablet se atrasa, la versión recién guardada sigue siendo la de mayor `ts`, que es la regla de «vigente» de §3.

- [ ] **Step 1: Escribir los tests que fallan**

`T/application/gestion/EmisorCasosTest.kt`:

```kotlin
package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.emisor.BorradorEmisor
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class EmisorCasosTest {

    private val e = Escenario()
    private val guardar by lazy { GuardarEmisor(e.tx, e.emisores, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val consultar by lazy { ConsultarEmisor(e.emisores) }
    private val ana = BorradorEmisor(nombreComercial = "Bar de Prueba", titular = "Ana Pérez Gómez", nif = "12345678z", telefono = "600 000 000")

    private fun cambios() = e.auditoria.eventos.filter { it.tipo == TipoEvento.EMISOR_CAMBIADO }

    @Before
    fun dentro() = e.sesion.abrir()

    @Test
    fun `sin la sesión del encargado no se pueden cambiar los datos del bar`() = runTest {
        e.sesion.cerrar()
        esperaError<ErrorCuenta.SinPermiso> { guardar(ana) }
        assertTrue(e.emisores.flujo.value.isEmpty())
        assertTrue(cambios().isEmpty())
    }

    @Test
    fun `una ficha con errores no guarda nada y dice qué campos fallan`() = runTest {
        val error = esperaError<ErrorCuenta.DatosNoValidos> { guardar(BorradorEmisor(nif = "12345678A")) }
        assertEquals(listOf("titular", "nif"), error.errores.map { it.campo })
        assertTrue(e.emisores.flujo.value.isEmpty())
        assertTrue(cambios().isEmpty())
    }

    @Test
    fun `la primera vez guarda una versión normalizada y lo registra`() = runTest {
        assertTrue(guardar(ana))

        val v = consultar().first()!!
        assertEquals("12345678Z", v.nif)
        assertEquals("Ana Pérez Gómez", v.titular)
        assertEquals(Ejemplos.T0, v.ts)
        assertEquals("emp-encargado", v.empleadoId)
        val evento = cambios().single()
        assertEquals(TipoEntidad.EMISOR, evento.tipoEntidad)
        assertEquals(v.id, evento.entidadId)
        assertEquals(mapOf("nombre" to "Ana Pérez Gómez", "antes" to "", "despues" to v.resumen()), evento.datos)
    }

    @Test
    fun `guardar lo mismo, aunque se escriba distinto, no crea versión ni evento`() = runTest {
        guardar(ana)
        assertFalse(guardar(ana.copy(titular = "  Ana Pérez Gómez ", nif = "12.345.678-Z", telefono = "600  000 000")))
        assertEquals(1, e.emisores.flujo.value.size)
        assertEquals(1, cambios().size)
    }

    @Test
    fun `un cambio guarda otra versión, deja la anterior y registra antes y después`() = runTest {
        guardar(ana)
        val antes = consultar().first()!!
        e.reloj.ts = Ejemplos.T0 + 60_000
        assertTrue(guardar(ana.copy(direccion1 = "Calle Mayor 1")))

        val despues = consultar().first()!!
        assertEquals("Calle Mayor 1", despues.direccion1)
        assertEquals(antes, e.emisores.emisor(antes.id))
        assertEquals(2, e.emisores.flujo.value.size)
        assertEquals(mapOf("nombre" to "Ana Pérez Gómez", "antes" to antes.resumen(), "despues" to despues.resumen()), cambios().last().datos)
    }

    @Test
    fun `si el reloj se atrasa la versión nueva sigue siendo la vigente`() = runTest {
        guardar(ana)
        e.reloj.ts = Ejemplos.T0 - 3_600_000
        guardar(ana.copy(titular = "Ana Pérez"))
        assertEquals("Ana Pérez", consultar().first()!!.titular)
        assertEquals(Ejemplos.T0 + 1, consultar().first()!!.ts)
    }

    @Test
    fun `sin versiones no hay emisor`() = runTest {
        assertNull(consultar().first())
    }
}
```

En `T/ui/core/gestion/RegistroViewModelTest.kt`, línea `assertEquals(true, tipos.size >= 32)` pasa a `assertEquals(true, tipos.size >= 33)`.

- [ ] **Step 2: Ejecutar y comprobar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.application.gestion.EmisorCasosTest"`
Expected: FAIL de compilación («Unresolved reference: GuardarEmisor»).

- [ ] **Step 3: Implementar**

`M/application/Puertos.kt`: en `object TipoEvento`, tras `MESA_RECUPERADA`: `const val EMISOR_CAMBIADO = "ISSUER_UPDATED"`. En `object TipoEntidad`, tras `MESA`: `const val EMISOR = "issuer"`.

`M/application/gestion/EdicionEmisor.kt`:

```kotlin
package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.EmisorRepository
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.emisor.BorradorEmisor
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.emisor.erroresEmisor
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

private const val QUE = "cambiar los datos del bar"

/** Los datos del bar vigentes, o null si aún no se han escrito. */
class ConsultarEmisor @Inject constructor(private val emisores: EmisorRepository) {
    operator fun invoke(): Flow<Emisor?> = emisores.observar()
}

class GuardarEmisor @Inject constructor(
    private val tx: Transaccion,
    private val emisores: EmisorRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    /** Guarda una versión nueva si cambia algo. Devuelve false si no había cambios. */
    suspend operator fun invoke(borrador: BorradorEmisor): Boolean = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val errores = erroresEmisor(borrador)
        if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
        val antes = emisores.vigente()
        if (antes?.borrador() == borrador.normalizado()) return@ejecutar false
        // La vigente es la de mayor ts: aunque el reloj se atrase, la nueva va detrás.
        val ts = maxOf(reloj.ahora(), antes?.ts?.plus(1) ?: Long.MIN_VALUE)
        val actor = sesion.actor()
        val nuevo = borrador.aEmisor(ids.nuevo(), ts, actor.empleadoId)
        emisores.insertar(nuevo)
        auditoria.registrar(
            nuevoEvento(
                ids, ts, actor, TipoEvento.EMISOR_CAMBIADO, TipoEntidad.EMISOR, nuevo.id,
                mapOf("nombre" to nuevo.titular, "antes" to (antes?.resumen() ?: ""), "despues" to nuevo.resumen()),
            ),
        )
        true
    }
}
```

`M/ui/core/gestion/RegistroViewModel.kt`, en `queEs`, tras `TipoEvento.MESA_RECUPERADA -> "Mesa recuperada"`:

```kotlin
    TipoEvento.EMISOR_CAMBIADO -> "Datos del bar cambiados"
```

- [ ] **Step 4: Ejecutar y comprobar que pasa**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.application.gestion.EmisorCasosTest" --tests "es.laterraza.tpv.ui.core.gestion.RegistroViewModelTest"`
Expected: PASS (7 + los del Registro).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/es/laterraza/tpv/application app/src/main/java/es/laterraza/tpv/ui/core/gestion/RegistroViewModel.kt app/src/test/java/es/laterraza/tpv/application/gestion/EmisorCasosTest.kt app/src/test/java/es/laterraza/tpv/ui/core/gestion/RegistroViewModelTest.kt
git commit -m "Emisor: consultar y guardar los datos del bar, con su registro

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 5: El cobro sella el emisor vigente en la venta

**Files:**
- Modify: `M/application/cuenta/Cobrar.kt`, `M/data/repo/RoomSaleRepository.kt` (`cuerpo`), `T/application/Fakes.kt` (línea de `val cobrar`), `app/src/testDebug/java/es/laterraza/tpv/AceptacionFase1Test.kt` (construcción de `CobrarEnEfectivo`)
- Test: `T/application/cuenta/CobroEmisorTest.kt`, `T/data/EmisorEnVentasTest.kt`

**Interfaces:**
- Consumes: `Venta.emisorId`, `SaleEntity.issuerId` y mapeos (Task 2); `EmisorRepository`, `RoomEmisorRepository`, `FakeEmisores`, `Ejemplos.EMISOR` (Task 3).
- Produces: `CobrarEnEfectivo(tx, cuentas, ventas, emisores: EmisorRepository, reloj, ids, actor)`; la venta cobrada lleva `emisorId` = id del vigente o null; el JSON de la outbox lleva `"emisorId"`.

- [ ] **Step 1: Escribir los tests que fallan**

`T/application/cuenta/CobroEmisorTest.kt`:

```kotlin
package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.money.Cents
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CobroEmisorTest {

    private val e = Escenario()

    private suspend fun cobrarUnaCana() = run {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        e.cobrar(c.id, c.version, Cents.of(5)).venta
    }

    @Test
    fun `sin datos del bar la venta queda sin emisor`() = runTest {
        assertNull(cobrarUnaCana().emisorId)
    }

    @Test
    fun `la venta guarda el emisor vigente al cobrar`() = runTest {
        e.emisores.insertar(Ejemplos.EMISOR)
        val venta = cobrarUnaCana()
        assertEquals(Ejemplos.EMISOR.id, venta.emisorId)
        assertEquals(Ejemplos.EMISOR.id, e.ventas.venta(venta.id)!!.emisorId)
    }
}
```

`T/data/EmisorEnVentasTest.kt` (Room de extremo a extremo):

```kotlin
package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.application.FakeIds
import es.laterraza.tpv.application.FakeReloj
import es.laterraza.tpv.application.cuenta.CobrarEnEfectivo
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomEmisorRepository
import es.laterraza.tpv.data.repo.RoomGestionSalaRepository
import es.laterraza.tpv.data.repo.RoomOrderRepository
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.repo.RoomTransaccion
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.sala.Mesa
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EmisorEnVentasTest {

    private lateinit var db: PosDatabase

    @Before
    fun abrir() {
        db = baseEnMemoria()
        cargarFixture(db)
        DatosDeReferencia.cargar(db)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `cada venta conserva el emisor que estaba vigente al cobrarla`() = runBlocking<Unit> {
        val reloj = FakeReloj(Ejemplos.T0)
        val cuentas = RoomOrderRepository(db, reloj)
        val ventas = RoomSaleRepository(db)
        val emisores = RoomEmisorRepository(db)
        val cobrar = CobrarEnEfectivo(RoomTransaccion(db), cuentas, ventas, emisores, reloj, FakeIds(), Ejemplos.ACTOR)
        val mesa = Mesa("m-e1", Ejemplos.INTERIOR.id, "E1", 4, 50)
        RoomGestionSalaRepository(db).insertarMesa(mesa)

        suspend fun cobrarCuenta(id: String) = Cuenta.deMesa(id, mesa, 2, reloj.ts, Ejemplos.ACTOR)
            .let { it.copy(lineas = listOf(Ejemplos.linea(Ejemplos.CANA).copy(estado = EstadoLinea.SERVIDA))) }
            .also { cuentas.insertar(it) }
            .let { cobrar(it.id, it.version, Cents.of(20)).venta }

        val a = Ejemplos.EMISOR
        emisores.insertar(a)
        val primera = cobrarCuenta("cuenta-e1")

        reloj.ts += 60_000
        val b = a.copy(id = "emisor-2", titular = "Luis Pérez Gómez", nif = "87654321X", ts = reloj.ts)
        emisores.insertar(b)
        val segunda = cobrarCuenta("cuenta-e2")

        assertEquals("emisor-1", ventas.venta(primera.id)!!.emisorId)
        assertEquals("emisor-2", ventas.venta(segunda.id)!!.emisorId)
        assertEquals(a, emisores.emisor(ventas.venta(primera.id)!!.emisorId!!))
        assertEquals(b, emisores.emisor(ventas.venta(segunda.id)!!.emisorId!!))
    }
}
```

Si `Ejemplos.linea(Ejemplos.CANA)` repite el id de línea entre las dos cuentas y Room lo rechaza por clave primaria, darle a la segunda un id propio con `.copy(id = "linea-e2")` sobre la línea; el test de `RepositoriosGestionTest` que sirve de patrón solo crea una cuenta.

- [ ] **Step 2: Ejecutar y comprobar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.application.cuenta.CobroEmisorTest" --tests "es.laterraza.tpv.data.EmisorEnVentasTest"`
Expected: FAIL de compilación (`CobrarEnEfectivo` no admite `emisores`).

- [ ] **Step 3: Implementar**

`M/application/cuenta/Cobrar.kt`: importar `es.laterraza.tpv.application.EmisorRepository`; en el constructor, tras `private val ventas: SaleRepository,`, añadir `private val emisores: EmisorRepository,`; y la línea de la venta pasa a:

```kotlin
        // El emisor vigente se lee dentro de la misma transacción: el ticket sale con el de este momento.
        val venta = Venta.deCuenta(cuenta, ventaId, SERIE_TICKETS, numero, ts, actor, pago, ids::nuevo)
            .copy(emisorId = emisores.vigente()?.id)
```

`M/data/repo/RoomSaleRepository.kt`, en `cuerpo(venta)`, tras `put("dispositivoId", venta.dispositivoId)`:

```kotlin
        put("emisorId", venta.emisorId)
```

`T/application/Fakes.kt`: `val cobrar = CobrarEnEfectivo(tx, cuentas, ventas, reloj, ids, actor)` pasa a `val cobrar = CobrarEnEfectivo(tx, cuentas, ventas, emisores, reloj, ids, actor)`.

`app/src/testDebug/java/es/laterraza/tpv/AceptacionFase1Test.kt`: `cobrar = CobrarEnEfectivo(tx, cuentas, ventas, reloj, ids, actor)` pasa a `cobrar = CobrarEnEfectivo(tx, cuentas, ventas, RoomEmisorRepository(db), reloj, ids, actor)`, con el import `es.laterraza.tpv.data.repo.RoomEmisorRepository`.

Comprobar con `grep -rn "CobrarEnEfectivo(" app/src` que no queda otra construcción con la firma vieja.

- [ ] **Step 4: Ejecutar y comprobar que pasa**

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest`
Expected: PASS, toda la batería unitaria (incluida `AceptacionFase1Test` en debug).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/es/laterraza/tpv/application/cuenta/Cobrar.kt app/src/main/java/es/laterraza/tpv/data/repo/RoomSaleRepository.kt app/src/test app/src/testDebug
git commit -m "Cobro: cada venta guarda el emisor vigente

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 6: Pestaña Gestión › Datos del bar

**Files:**
- Create: `M/ui/core/gestion/EmisorGestionViewModel.kt`, `M/ui/core/gestion/EmisorGestionPantalla.kt`
- Modify: `M/ui/core/gestion/GestionViewModel.kt` (`CasosGestion`), `M/ui/core/gestion/GestionPantalla.kt`, `M/ui/core/MainActivity.kt`, `T/ui/core/gestion/CasosDePrueba.kt`
- Test: `T/ui/core/gestion/EmisorGestionViewModelTest.kt`

**Interfaces:**
- Consumes: `ConsultarEmisor`, `GuardarEmisor` (Task 4); `BorradorEmisor`, `cabeceraTicket`, `erroresEmisor` (Task 1); `ANCHO_PAPEL` de `es.laterraza.tpv.ui.core.ticket`; `Campo(etiqueta, valor, error, modifier, alCambiar)` de `CartaGestionPantalla.kt`; `VistaModeloBase`.
- Produces:
  - `CasosGestion.consultarEmisor: ConsultarEmisor`, `CasosGestion.guardarEmisor: GuardarEmisor` (parámetros nuevos al final del constructor, tras `zona`).
  - `data class VistaEmisorGestion(vigente: Emisor?, borrador: BorradorEmisor, errores: List<ErrorCampo>, cargada: Boolean)` con `val vistaPrevia: List<String>`.
  - `class EmisorGestionViewModel(casos: CasosGestion) : VistaModeloBase()` con `estado: StateFlow<VistaEmisorGestion>`, `fun cambiar(b: BorradorEmisor)`, `fun guardar()`.
  - `Pestana.DATOS_BAR("Datos del bar")`, al final del enum.
  - `GestionPantalla(vm, carta, sala, calendario, registro, emisor: EmisorGestionViewModel, alVolver)`.

- [ ] **Step 1: Escribir el test que falla**

`T/ui/core/gestion/EmisorGestionViewModelTest.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.emisor.BorradorEmisor
import es.laterraza.tpv.domain.emisor.SIN_DATOS_FISCALES
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class EmisorGestionViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val e = Escenario()
    private val vm by lazy { EmisorGestionViewModel(casosGestion(e)) }
    private val ana = BorradorEmisor(titular = "Ana Pérez Gómez", nif = "12 345 678-z")

    @Before
    fun dentro() = e.sesion.abrir()

    @Test
    fun `sin datos la ficha está vacía y la vista previa avisa`() = runTest {
        assertTrue(vm.estado.value.cargada)
        assertEquals(BorradorEmisor(), vm.estado.value.borrador)
        assertEquals(listOf(SIN_DATOS_FISCALES), vm.estado.value.vistaPrevia.map { it.trim() })
    }

    @Test
    fun `con datos la ficha muestra los vigentes`() = runTest {
        e.emisores.insertar(Ejemplos.EMISOR)
        assertEquals(Ejemplos.EMISOR.borrador(), vm.estado.value.borrador)
    }

    @Test
    fun `la vista previa sigue lo que se escribe`() = runTest {
        vm.cambiar(ana)
        assertEquals(listOf("Ana Pérez Gómez", "NIF: 12345678Z"), vm.estado.value.vistaPrevia.map { it.trim() })
    }

    @Test
    fun `guardar avisa y la ficha enseña el NIF normalizado`() = runTest {
        vm.cambiar(ana)
        vm.guardar()
        assertEquals("Datos del bar guardados", vm.mensaje.value)
        assertEquals(1, e.emisores.flujo.value.size)
        assertEquals("12345678Z", vm.estado.value.borrador.nif)
    }

    @Test
    fun `guardar sin cambios lo dice`() = runTest {
        vm.cambiar(ana)
        vm.guardar()
        vm.descartarMensaje()
        vm.guardar()
        assertEquals("No hay cambios que guardar", vm.mensaje.value)
        assertEquals(1, e.emisores.flujo.value.size)
    }

    @Test
    fun `los errores salen bajo cada campo y no se guarda nada`() = runTest {
        vm.cambiar(BorradorEmisor(nif = "12345678A"))
        vm.guardar()
        assertEquals(listOf("titular", "nif"), vm.estado.value.errores.map { it.campo })
        assertTrue(e.emisores.flujo.value.isEmpty())
    }

    @Test
    fun `sin la sesión del encargado avisa de que no hay permiso`() = runTest {
        e.sesion.cerrar()
        vm.cambiar(ana)
        vm.guardar()
        assertEquals("No tienes permiso para cambiar los datos del bar", vm.mensaje.value)
    }
}
```

- [ ] **Step 2: Ejecutar y comprobar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.ui.core.gestion.EmisorGestionViewModelTest"`
Expected: FAIL de compilación («Unresolved reference: EmisorGestionViewModel»).

- [ ] **Step 3: Implementar el ViewModel y el cableado**

`M/ui/core/gestion/GestionViewModel.kt`: en `CasosGestion`, tras `val zona: ZoneId,`, añadir (con los imports de `es.laterraza.tpv.application.gestion.ConsultarEmisor` y `GuardarEmisor`):

```kotlin
    val consultarEmisor: ConsultarEmisor,
    val guardarEmisor: GuardarEmisor,
```

`T/ui/core/gestion/CasosDePrueba.kt`: en `casosGestion(e)`, como últimos argumentos de `CasosGestion(...)` (tras `zona = ...`):

```kotlin
    consultarEmisor = ConsultarEmisor(e.emisores),
    guardarEmisor = GuardarEmisor(e.tx, e.emisores, e.sesion, e.auditoria, e.reloj, e.ids),
```

`M/ui/core/gestion/EmisorGestionViewModel.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.emisor.BorradorEmisor
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.emisor.cabeceraTicket
import es.laterraza.tpv.domain.emisor.erroresEmisor
import es.laterraza.tpv.ui.core.VistaModeloBase
import es.laterraza.tpv.ui.core.ticket.ANCHO_PAPEL
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class VistaEmisorGestion(
    val vigente: Emisor? = null,
    val borrador: BorradorEmisor = BorradorEmisor(),
    val errores: List<ErrorCampo> = emptyList(),
    val cargada: Boolean = false,
) {
    /** El encabezado tal como saldría con lo escrito; con titular o NIF sin rellenar, el aviso. */
    val vistaPrevia: List<String>
        get() {
            val valido = erroresEmisor(borrador).none { it.campo == "titular" || it.campo == "nif" }
            return cabeceraTicket(if (valido) borrador.aEmisor("", 0L, "") else null, ANCHO_PAPEL)
        }
}

/** Lo que se ha escrito y aún no se ha guardado; null es «lo que hay guardado». */
private data class EdicionEmisor(val borrador: BorradorEmisor? = null, val errores: List<ErrorCampo> = emptyList())

class EmisorGestionViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val local = MutableStateFlow(EdicionEmisor())

    val estado: StateFlow<VistaEmisorGestion> = combine(casos.consultarEmisor(), local) { vigente, l ->
        VistaEmisorGestion(vigente, l.borrador ?: vigente?.borrador() ?: BorradorEmisor(), l.errores, cargada = true)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaEmisorGestion())

    fun cambiar(b: BorradorEmisor) {
        local.value = local.value.copy(borrador = b)
    }

    fun guardar() {
        val b = estado.value.borrador
        lanzar {
            try {
                if (casos.guardarEmisor(b)) {
                    // Sin edición pendiente, la ficha enseña lo guardado: el NIF ya normalizado.
                    local.value = EdicionEmisor()
                    avisar("Datos del bar guardados")
                } else {
                    local.value = local.value.copy(errores = emptyList())
                    avisar("No hay cambios que guardar")
                }
            } catch (e: ErrorCuenta.DatosNoValidos) {
                local.value = local.value.copy(errores = e.errores)
            }
        }
    }
}
```

`M/ui/core/gestion/EmisorGestionPantalla.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.ui.core.Cargando

private fun List<ErrorCampo>.de(campo: String) = firstOrNull { it.campo == campo }?.texto

@Composable
fun EmisorGestionPantalla(vm: EmisorGestionViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    if (!v.cargada) return Cargando()
    val b = v.borrador
    Row(
        Modifier.fillMaxSize().padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Los datos que imprime el ticket. El NIF y el titular son obligatorios.", style = MaterialTheme.typography.bodyMedium)
            Campo("Nombre comercial", b.nombreComercial, v.errores.de("nombreComercial"), Modifier.fillMaxWidth()) { vm.cambiar(b.copy(nombreComercial = it)) }
            Campo("Nombre y apellidos del titular", b.titular, v.errores.de("titular"), Modifier.fillMaxWidth()) { vm.cambiar(b.copy(titular = it)) }
            Campo("NIF (DNI o NIE)", b.nif, v.errores.de("nif"), Modifier.fillMaxWidth()) { vm.cambiar(b.copy(nif = it)) }
            Campo("Dirección (línea 1)", b.direccion1, v.errores.de("direccion1"), Modifier.fillMaxWidth()) { vm.cambiar(b.copy(direccion1 = it)) }
            Campo("Dirección (línea 2)", b.direccion2, v.errores.de("direccion2"), Modifier.fillMaxWidth()) { vm.cambiar(b.copy(direccion2 = it)) }
            Campo("Teléfono", b.telefono, v.errores.de("telefono"), Modifier.fillMaxWidth()) { vm.cambiar(b.copy(telefono = it)) }
            Button(onClick = vm::guardar, modifier = Modifier.height(56.dp)) { Text("Guardar") }
        }
        Column(Modifier.width(360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Así sale en el ticket", style = MaterialTheme.typography.titleMedium)
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    v.vistaPrevia.forEach { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }
}
```

Si `Cargando()` no devuelve `Unit` usable con `return`, escribir `if (!v.cargada) { Cargando(); return }`.

`M/ui/core/gestion/GestionPantalla.kt`:
- el enum pasa a `enum class Pestana(val titulo: String) { CARTA("Carta"), SALA("Sala"), CALENDARIO("Calendario"), PERMISOS("Permisos"), REGISTRO("Registro"), DATOS_BAR("Datos del bar") }`;
- la firma pasa a `fun GestionPantalla(vm: GestionViewModel, carta: CartaGestionViewModel, sala: SalaGestionViewModel, calendario: CalendarioViewModel, registro: RegistroViewModel, emisor: EmisorGestionViewModel, alVolver: () -> Unit)`;
- tras `MostrarMensaje(calendario, avisos)`, añadir `MostrarMensaje(emisor, avisos)`;
- en el `when (pestana)`, tras `Pestana.REGISTRO -> RegistroPantalla(registro)`, añadir `Pestana.DATOS_BAR -> EmisorGestionPantalla(emisor)`.

`M/ui/core/MainActivity.kt`:
- tras `val registroGestion = ...`, añadir `val emisorGestion = remember { vistaModelo { EmisorGestionViewModel(casos.gestion) } }`;
- la rama de Gestión pasa a `Destino.Gestion -> GestionPantalla(gestion, cartaGestion, salaGestion, calendarioGestion, registroGestion, emisorGestion, alVolver = navegacion::volver)`.

- [ ] **Step 4: Ejecutar y comprobar que pasa**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.ui.core.gestion.*"` y después `./gradlew :app:assembleDebug`
Expected: PASS y BUILD SUCCESSFUL (Hilt resuelve `ConsultarEmisor` y `GuardarEmisor` por `@Inject`).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/es/laterraza/tpv/ui/core app/src/test/java/es/laterraza/tpv/ui/core/gestion
git commit -m "Gestión: pestaña Datos del bar con vista previa del encabezado

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 7: Aviso en la Sala y acceso directo a la pestaña

**Files:**
- Modify: `M/ui/core/sala/SalaViewModel.kt`, `M/ui/core/sala/SalaPantalla.kt`, `M/ui/core/Navegacion.kt`, `M/ui/core/gestion/GestionPantalla.kt`, `M/ui/core/MainActivity.kt`, `T/ui/core/sala/SalaViewModelTest.kt`

**Interfaces:**
- Consumes: `ConsultarEmisor` (Task 4), `CasosGestion.consultarEmisor` (Task 6), `Pestana.DATOS_BAR` (Task 6).
- Produces:
  - `data class EmisorVigente(val emisor: Emisor? = null, val cargado: Boolean = false)` en `es.laterraza.tpv.ui.core.sala`.
  - `SalaViewModel(catalogo, cuentas, abrirCuentaMesa, abrirCuentaBarra, consultarEmisor: ConsultarEmisor)` con `val emisor: StateFlow<EmisorVigente>`.
  - `SalaPantalla(vm, reloj, alAbrirCuenta, alTickets, alGestion, alDatosFiscales: () -> Unit, alSalir)`.
  - `Destino.Gestion` pasa a `data class Gestion(val pestana: Pestana? = null) : Destino`.
  - `GestionPantalla(..., emisor, pestanaInicial: Pestana = Pestana.CARTA, alVolver)`.

- [ ] **Step 1: Escribir los tests que fallan**

En `T/ui/core/sala/SalaViewModelTest.kt`:
- cada `SalaViewModel(e.catalogo, e.cuentas, e.abrirMesa, e.abrirBarra)` (líneas 24 y 67–68) pasa a `SalaViewModel(e.catalogo, e.cuentas, e.abrirMesa, e.abrirBarra, ConsultarEmisor(e.emisores))`, con el import `es.laterraza.tpv.application.gestion.ConsultarEmisor`;
- añadir estos tests (imports: `es.laterraza.tpv.domain.Ejemplos` si no está, `org.junit.Assert.assertNull`, `org.junit.Assert.assertTrue`, `org.junit.Assert.assertEquals`):

```kotlin
    @Test
    fun `sin datos del bar la sala lo sabe en cuanto carga`() = runTest {
        assertTrue(vm.emisor.value.cargado)
        assertNull(vm.emisor.value.emisor)
    }

    @Test
    fun `al guardar los datos del bar desaparece el aviso`() = runTest {
        e.emisores.insertar(Ejemplos.EMISOR)
        assertEquals(Ejemplos.EMISOR, vm.emisor.value.emisor)
    }
```

(Usa el nombre del ViewModel que ya tenga el test en la línea 24; si no se llama `vm`, adapta las dos líneas.)

- [ ] **Step 2: Ejecutar y comprobar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.ui.core.sala.SalaViewModelTest"`
Expected: FAIL de compilación (el constructor no admite el quinto argumento).

- [ ] **Step 3: Implementar**

`M/ui/core/sala/SalaViewModel.kt`: imports `es.laterraza.tpv.application.gestion.ConsultarEmisor`, `es.laterraza.tpv.domain.emisor.Emisor`, `kotlinx.coroutines.flow.map`; añadir el parámetro `consultarEmisor: ConsultarEmisor` al final del constructor y:

```kotlin
/** `cargado` evita que el aviso parpadee antes de leer la base. */
data class EmisorVigente(val emisor: Emisor? = null, val cargado: Boolean = false)
```

y dentro de la clase:

```kotlin
    val emisor: StateFlow<EmisorVigente> = consultarEmisor()
        .map { EmisorVigente(it, cargado = true) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, EmisorVigente())
```

`M/ui/core/sala/SalaPantalla.kt`: añadir el parámetro `alDatosFiscales: () -> Unit,` tras `alGestion`; leer `val emisor by vm.emisor.collectAsStateWithLifecycle()` junto a `estado`; y como primer hijo de `Column(Modifier.padding(relleno).fillMaxSize()) {`, antes del `when`:

```kotlin
            if (emisor.cargado && emisor.emisor == null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth().clickable(onClick = alDatosFiscales),
                ) {
                    Text(
                        "Faltan los datos fiscales del bar",
                        modifier = Modifier.padding(12.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
```

(imports que falten: `androidx.compose.foundation.clickable`, `androidx.compose.foundation.layout.fillMaxWidth`, `androidx.compose.material3.Surface`, `androidx.compose.material3.MaterialTheme`.)

`M/ui/core/Navegacion.kt`: `data object Gestion : Destino` pasa a

```kotlin
    /** [pestana] null abre Gestión en la primera pestaña. */
    data class Gestion(val pestana: Pestana? = null) : Destino
```

con el import `es.laterraza.tpv.ui.core.gestion.Pestana`.

`M/ui/core/gestion/GestionPantalla.kt`: añadir el parámetro `pestanaInicial: Pestana = Pestana.CARTA,` antes de `alVolver`; `var pestana by remember { mutableStateOf(Pestana.CARTA) }` pasa a `var pestana by remember(pestanaInicial) { mutableStateOf(pestanaInicial) }`.

`M/ui/core/MainActivity.kt`:
- `vistaModelo { SalaViewModel(casos.catalogo, casos.cuentas, casos.abrirMesa, casos.abrirBarra) }` pasa a `vistaModelo { SalaViewModel(casos.catalogo, casos.cuentas, casos.abrirMesa, casos.abrirBarra, casos.gestion.consultarEmisor) }`;
- en `SalaPantalla(...)`: `alGestion = { navegacion.ir(Destino.Gestion) },` pasa a `alGestion = { navegacion.ir(Destino.Gestion()) },` y se añade debajo `alDatosFiscales = { navegacion.ir(Destino.Gestion(Pestana.DATOS_BAR)) },`;
- `Destino.Gestion -> GestionPantalla(gestion, cartaGestion, salaGestion, calendarioGestion, registroGestion, emisorGestion, alVolver = navegacion::volver)` pasa a `is Destino.Gestion -> GestionPantalla(gestion, cartaGestion, salaGestion, calendarioGestion, registroGestion, emisorGestion, pestanaInicial = d.pestana ?: Pestana.CARTA, alVolver = navegacion::volver)`;
- import `es.laterraza.tpv.ui.core.gestion.Pestana`.

Comprobar con `grep -rn "Destino.Gestion" app/src` que no queda ningún `Destino.Gestion` sin paréntesis (salvo `is Destino.Gestion`).

La pestaña se abre tras el PIN porque `GestionPantalla` pide el PIN antes de enseñar las pestañas; `pestanaInicial` solo elige cuál se ve al entrar.

- [ ] **Step 4: Ejecutar y comprobar que pasa**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.ui.core.*"` y `./gradlew :app:assembleDebug`
Expected: PASS y BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/es/laterraza/tpv/ui/core app/src/test/java/es/laterraza/tpv/ui/core/sala/SalaViewModelTest.kt
git commit -m "Sala: aviso de datos fiscales que lleva a Gestión › Datos del bar

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 8: Ticket y precuenta con el emisor real; fuera `EMISOR_EJEMPLO`

**Files:**
- Modify: `M/ui/core/ticket/Maqueta.kt`, `M/ui/core/ticket/TicketViewModel.kt`, `M/ui/core/ticket/TicketPantalla.kt`, `M/ui/core/CasosCore.kt`, `M/ui/core/MainActivity.kt`, `T/ui/core/ticket/MaquetaTest.kt`, `T/ui/core/ticket/TicketViewModelTest.kt`

**Interfaces:**
- Consumes: `Emisor`, `cabeceraTicket`, `SIN_DATOS_FISCALES` (Task 1); `EmisorRepository`, `FakeEmisores`, `Ejemplos.EMISOR` (Task 3); `Venta.emisorId` sellado por el cobro (Task 5); `SalaViewModel.emisor` (Task 7).
- Produces:
  - `maquetaTicket(venta: Venta, emisor: Emisor?, zona: ZoneId, ancho: Int = ANCHO_PAPEL)` y `maquetaPrecuenta(cuenta, titulo, ts, emisor: Emisor?, zona, ancho)`, con `es.laterraza.tpv.domain.emisor.Emisor`.
  - `data class VistaTicket(ventaId, venta, emisor: Emisor? = null, cargada)`; `TicketViewModel(ventas: SaleRepository, emisores: EmisorRepository)`.
  - `PrecuentaPantalla(vm, cuentaId, emisor: Emisor?, zona, alVolver, alCobrar)`.
  - `CasosCore.emisores: EmisorRepository`.
  - Desaparecen `ui.core.ticket.Emisor` y `EMISOR_EJEMPLO`.

- [ ] **Step 1: Escribir los tests que fallan**

`T/ui/core/ticket/MaquetaTest.kt`:
- importar `es.laterraza.tpv.domain.emisor.SIN_DATOS_FISCALES` (y `Ejemplos` si no está);
- las tres llamadas con `EMISOR_EJEMPLO` pasan a `Ejemplos.EMISOR`;
- `assertTrue(t.any { it.contains("NIF pendiente") })` pasa a `assertTrue(t.any { it.trim() == "NIF: 12345678Z" })`;
- añadir:

```kotlin
    @Test
    fun `el ticket lleva arriba los datos del bar y debajo la raya`() = runTest {
        val t = maquetaTicket(venta(), Ejemplos.EMISOR, madrid)
        assertEquals(Ejemplos.EMISOR.lineasCabecera(ANCHO_PAPEL), t.take(6))
        assertEquals("-".repeat(ANCHO_PAPEL), t[6])
    }

    @Test
    fun `sin datos del bar el ticket y la precuenta dicen que faltan`() = runTest {
        val t = maquetaTicket(venta(), null, madrid)
        assertEquals(SIN_DATOS_FISCALES, t.first().trim())
        assertEquals("-".repeat(ANCHO_PAPEL), t[1])
        assertCabe(t)

        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        val p = maquetaPrecuenta(c, "Mesa I1", c.abiertaTs, null, madrid)
        assertEquals(SIN_DATOS_FISCALES, p.first().trim())
    }
```

`T/ui/core/ticket/TicketViewModelTest.kt`:
- `TicketViewModel(e.ventas)` pasa a `TicketViewModel(e.ventas, e.emisores)`;
- `TicketViewModel(object : SaleRepository by e.ventas { ... })` pasa a `TicketViewModel(object : SaleRepository by e.ventas { ... }, e.emisores)`;
- añadir:

```kotlin
    @Test
    fun `el ticket trae el emisor de su venta aunque luego cambien los datos del bar`() = runTest {
        e.emisores.insertar(Ejemplos.EMISOR)
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        val venta = e.cobrar(c.id, c.version, Cents.of(5)).venta
        e.emisores.insertar(Ejemplos.EMISOR.copy(id = "emisor-2", titular = "Otro Titular", ts = Ejemplos.T0 + 1))

        vm.abrir(venta.id)
        assertEquals(Ejemplos.EMISOR, vm.estado.value.emisor)
    }

    @Test
    fun `una venta sin emisor se abre sin emisor`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        val venta = e.cobrar(c.id, c.version, Cents.of(5)).venta

        vm.abrir(venta.id)
        assertTrue(vm.estado.value.cargada)
        assertNull(vm.estado.value.emisor)
    }
```

- [ ] **Step 2: Ejecutar y comprobar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "es.laterraza.tpv.ui.core.ticket.*"`
Expected: FAIL de compilación (`TicketViewModel` no admite `emisores`; `maquetaTicket` no admite `null`).

- [ ] **Step 3: Implementar**

`M/ui/core/ticket/Maqueta.kt`:
- borrar `data class Emisor(val nombre: String, val nif: String)`, el comentario de `EMISOR_EJEMPLO` y `val EMISOR_EJEMPLO = ...`;
- importar `es.laterraza.tpv.domain.emisor.Emisor` y `es.laterraza.tpv.domain.emisor.cabeceraTicket`;
- en `maquetaTicket` y `maquetaPrecuenta`, `emisor: Emisor` pasa a `emisor: Emisor?`;
- `cabecera` pasa a:

```kotlin
private fun MutableList<String>.cabecera(emisor: Emisor?, ancho: Int) {
    addAll(cabeceraTicket(emisor, ancho))
    add(raya(ancho))
}
```

`M/ui/core/ticket/TicketViewModel.kt`:

```kotlin
package es.laterraza.tpv.ui.core.ticket

import es.laterraza.tpv.application.EmisorRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class VistaTicket(
    val ventaId: String? = null,
    val venta: Venta? = null,
    val emisor: Emisor? = null,
    val cargada: Boolean = false,
)

/** La venta no cambia una vez emitida: se lee una vez, sin observarla, con el emisor de su momento. */
class TicketViewModel(private val ventas: SaleRepository, private val emisores: EmisorRepository) : VistaModeloBase() {

    private val _estado = MutableStateFlow(VistaTicket())
    val estado: StateFlow<VistaTicket> = _estado.asStateFlow()

    fun abrir(ventaId: String) {
        if (_estado.value.ventaId == ventaId) return
        _estado.value = VistaTicket(ventaId)
        lanzar {
            val (venta, emisor) = try {
                val v = ventas.venta(ventaId)
                v to v?.emisorId?.let { emisores.emisor(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Sin venta la pantalla enseña «No se encuentra este ticket» en vez del spinner sin fin.
                if (_estado.value.ventaId == ventaId) _estado.value = VistaTicket(ventaId, cargada = true)
                throw e
            }
            if (_estado.value.ventaId == ventaId) _estado.value = VistaTicket(ventaId, venta, emisor, cargada = true)
        }
    }
}
```

`M/ui/core/ticket/TicketPantalla.kt`:
- `maquetaTicket(venta, EMISOR_EJEMPLO, zona)` pasa a `maquetaTicket(venta, v.emisor, zona)`;
- `PrecuentaPantalla` gana el parámetro `emisor: Emisor?,` tras `cuentaId: String,`, y `maquetaPrecuenta(cuenta, v.titulo, ts, EMISOR_EJEMPLO, zona)` pasa a `maquetaPrecuenta(cuenta, v.titulo, ts, emisor, zona)`;
- importar `es.laterraza.tpv.domain.emisor.Emisor` y quitar el import de `EMISOR_EJEMPLO` si lo hay.

`M/ui/core/CasosCore.kt`: añadir `val emisores: EmisorRepository,` tras `val ventas: SaleRepository,` (import `es.laterraza.tpv.application.EmisorRepository`).

`M/ui/core/MainActivity.kt`:
- `vistaModelo { TicketViewModel(casos.ventas) }` pasa a `vistaModelo { TicketViewModel(casos.ventas, casos.emisores) }`;
- tras `val destino by navegacion.actual.collectAsStateWithLifecycle()`, añadir `val emisorVigente by sala.emisor.collectAsStateWithLifecycle()`;
- en `is Destino.Precuenta -> PrecuentaPantalla(...)`, tras `cuentaId = d.cuentaId,`, añadir `emisor = emisorVigente.emisor,`.

Comprobar con `grep -rn "EMISOR_EJEMPLO\|NIF pendiente" app/src` que no queda nada (salida vacía).

- [ ] **Step 4: Ejecutar y comprobar que pasa**

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`
Expected: PASS y BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/es/laterraza/tpv/ui/core app/src/test/java/es/laterraza/tpv/ui/core/ticket
git commit -m "Ticket: emisor de la venta y precuenta con el vigente; fuera el de ejemplo

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 9: Prueba en la tablet

Sin código. La hace el controlador con el usuario; no se borra ningún dato de la tablet.

- [ ] **Step 1: Batería completa**

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`
Expected: PASS y BUILD SUCCESSFUL.

- [ ] **Step 2: Instalar sin borrar datos**

```bash
ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb"
"$ADB" install -r app/build/outputs/apk/debug/app-debug.apk
```

Expected: `Success`. Nunca `uninstall` ni `pm clear`. Al abrir, Room aplica la migración 4→5 sobre los datos que ya hay.

- [ ] **Step 3: Comprobaciones en la tablet (las acciones con datos reales las hace el usuario)**

1. La Sala enseña la franja «Faltan los datos fiscales del bar».
2. Un ticket ya emitido antes de la migración muestra «Datos fiscales pendientes».
3. Tocar la franja pide el PIN y abre Gestión en «Datos del bar».
4. El usuario escribe sus datos; la vista previa cambia al escribir; un NIF con la letra mal enseña el error bajo el campo; «Guardar» avisa «Datos del bar guardados» y el NIF queda en mayúsculas y sin separadores.
5. Al volver a la Sala, la franja ha desaparecido.
6. La precuenta de una cuenta abierta lleva los datos nuevos.
7. El usuario cobra una cuenta: el ticket lleva los datos nuevos; el ticket viejo sigue con «Datos fiscales pendientes».
8. Registro muestra «Datos del bar cambiados».

- [ ] **Step 4: Anotar el resultado en el ledger** y pasar a superpowers:finishing-a-development-branch con la base `main`.
