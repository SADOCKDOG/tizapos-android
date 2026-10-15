package es.laterraza.tpv.domain.carta

private val NOMBRES: Map<Alergeno, String> = mapOf(
    Alergeno.GLUTEN to "Gluten",
    Alergeno.CRUSTACEOS to "Crustáceos",
    Alergeno.HUEVOS to "Huevos",
    Alergeno.PESCADO to "Pescado",
    Alergeno.CACAHUETES to "Cacahuetes",
    Alergeno.SOJA to "Soja",
    Alergeno.LACTEOS to "Lácteos",
    Alergeno.FRUTOS_CASCARA to "Frutos de cáscara",
    Alergeno.APIO to "Apio",
    Alergeno.MOSTAZA to "Mostaza",
    Alergeno.SESAMO to "Sésamo",
    Alergeno.SULFITOS to "Dióxido de azufre y sulfitos",
    Alergeno.ALTRAMUCES to "Altramuces",
    Alergeno.MOLUSCOS to "Moluscos",
)

/** Nombre legible de los 14 alérgenos del Reglamento 1169/2011; un código desconocido se muestra tal cual. */
val Alergeno.nombre: String get() = NOMBRES[this] ?: codigo
