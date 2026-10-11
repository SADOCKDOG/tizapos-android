package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.SettingEntity
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

class RoomAjustesRepository @Inject constructor(db: PosDatabase) : AjustesRepository {
    private val dao = db.gestion()
    override fun observar(clave: String): Flow<String?> = dao.observeSetting(clave)
    override suspend fun valor(clave: String): String? = dao.setting(clave)
    override suspend fun guardar(clave: String, valor: String) = dao.upsertSetting(SettingEntity(clave, valor))
}
