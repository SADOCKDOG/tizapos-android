package es.laterraza.tpv.data.copias

import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.cuenta.SERIE_TICKETS
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.SettingEntity
import es.laterraza.tpv.data.repo.RoomAuditLog
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.domain.copias.Numeracion

/*
 * Lo que la importación lee y escribe con SQL de Room, sin SQLCipher: así se prueba en la JVM con la base de
 * pruebas. Las bases son siempre de la versión actual (la copia ya está migrada).
 */

/** Si la caja no tiene ventas, movimientos de cuenta, registros fiscales ni Z cerrados. */
internal fun cajaVaciaEn(db: SupportSQLiteDatabase): Boolean =
    enteroONulo(
        db,
        "SELECT EXISTS (SELECT 1 FROM sales) OR EXISTS (SELECT 1 FROM account_movements) " +
            "OR EXISTS (SELECT 1 FROM fiscal_records) OR EXISTS (SELECT 1 FROM cash_shifts WHERE z_number IS NOT NULL)",
    ) == 0L

/**
 * Los últimos números de la base: ticket, el anterior al siguiente de la serie T; Z y justificante, el mayor entre
 * lo escrito en los turnos o en el libro y el ajuste que fija una importación anterior. 0 si no hay ninguno.
 */
internal fun numeracionDe(db: SupportSQLiteDatabase): Numeracion {
    val siguiente = enteroONulo(db, "SELECT next_number FROM invoice_series WHERE id = ?", SERIE_TICKETS) ?: 1L
    val siguienteF = enteroONulo(db, "SELECT next_number FROM invoice_series WHERE id = ?", DatosDeReferencia.SERIE_FACTURAS_COMPLETAS) ?: 1L
    val z = maxOf(
        enteroONulo(db, "SELECT MAX(z_number) FROM cash_shifts") ?: 0L,
        ajuste(db, Ajuste.ULTIMO_Z),
    )
    val justificante = maxOf(
        enteroONulo(db, "SELECT MAX(receipt_number) FROM account_movements") ?: 0L,
        ajuste(db, Ajuste.ULTIMO_JUSTIFICANTE),
    )
    return Numeracion(
        ultimoTicket = (siguiente - 1).coerceAtLeast(0),
        ultimoZ = z.toInt(),
        ultimoJustificante = justificante,
        ultimoF = (siguienteF - 1).coerceAtLeast(0),
    )
}

/** El evento del Registro más reciente (milisegundos), o null si no hay ninguno. */
internal fun datosHastaDe(db: SupportSQLiteDatabase): Long? = enteroONulo(db, "SELECT MAX(ts) FROM audit_events")

/**
 * Deja la base de la copia lista para usarla aquí, en una transacción: la serie T sigue tras el último ticket
 * [escrita], los últimos Z y justificante quedan en sus ajustes, las comanderas de la copia quedan revocadas en
 * [ts] (no son de esta tablet) y se apuntan los [eventos] del Registro.
 */
internal suspend fun escribirImportacion(db: PosDatabase, escrita: Numeracion, eventos: List<EventoAuditoria>, ts: Long) {
    db.withTransaction {
        val sql = db.openHelper.writableDatabase
        // La serie existe en toda base que haya cobrado; si no, se crea como la crearía el arranque.
        db.sales().insertSeries(DatosDeReferencia.SERIE)
        db.sales().insertSeries(DatosDeReferencia.SERIE_COMPLETAS)
        sql.execSQL("UPDATE invoice_series SET next_number = ? WHERE id = ?", arrayOf<Any>(escrita.ultimoTicket + 1, SERIE_TICKETS))
        sql.execSQL(
            "UPDATE invoice_series SET next_number = ? WHERE id = ?",
            arrayOf<Any>(escrita.ultimoF + 1, DatosDeReferencia.SERIE_FACTURAS_COMPLETAS),
        )
        db.gestion().upsertSetting(SettingEntity(Ajuste.ULTIMO_Z, escrita.ultimoZ.toString()))
        db.gestion().upsertSetting(SettingEntity(Ajuste.ULTIMO_JUSTIFICANTE, escrita.ultimoJustificante.toString()))
        sql.execSQL("UPDATE devices SET revoked_ts = ? WHERE revoked_ts IS NULL", arrayOf<Any>(ts))
        val registro = RoomAuditLog(db)
        eventos.forEach { registro.registrar(it) }
    }
}

private fun ajuste(db: SupportSQLiteDatabase, clave: String): Long =
    db.query("SELECT value FROM settings WHERE `key` = ?", arrayOf<Any>(clave)).use { c ->
        if (c.moveToFirst() && !c.isNull(0)) c.getString(0).toLongOrNull() ?: 0L else 0L
    }

private fun enteroONulo(db: SupportSQLiteDatabase, sql: String, vararg args: Any): Long? =
    db.query(sql, args).use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null }
