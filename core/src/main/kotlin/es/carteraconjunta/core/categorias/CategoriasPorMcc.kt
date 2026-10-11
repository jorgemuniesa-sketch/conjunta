package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Categoria.COCHE
import es.carteraconjunta.core.modelo.Categoria.COMPRAS
import es.carteraconjunta.core.modelo.Categoria.CUIDADO_PERSONAL
import es.carteraconjunta.core.modelo.Categoria.DEPORTE
import es.carteraconjunta.core.modelo.Categoria.EDUCACION
import es.carteraconjunta.core.modelo.Categoria.EFECTIVO
import es.carteraconjunta.core.modelo.Categoria.HOGAR
import es.carteraconjunta.core.modelo.Categoria.IMPUESTOS
import es.carteraconjunta.core.modelo.Categoria.MASCOTAS
import es.carteraconjunta.core.modelo.Categoria.OCIO
import es.carteraconjunta.core.modelo.Categoria.REGALOS
import es.carteraconjunta.core.modelo.Categoria.RESTAURANTES
import es.carteraconjunta.core.modelo.Categoria.ROPA
import es.carteraconjunta.core.modelo.Categoria.SALUD
import es.carteraconjunta.core.modelo.Categoria.SEGUROS
import es.carteraconjunta.core.modelo.Categoria.SUMINISTROS
import es.carteraconjunta.core.modelo.Categoria.SUPERMERCADO
import es.carteraconjunta.core.modelo.Categoria.SUSCRIPCIONES
import es.carteraconjunta.core.modelo.Categoria.TELEFONO
import es.carteraconjunta.core.modelo.Categoria.TRANSPORTE
import es.carteraconjunta.core.modelo.Categoria.VIAJES
import es.carteraconjunta.core.modelo.Categoria.VIVIENDA

/**
 * Un tipo de comercio de la ISO 18245 (el MCC de un pago con tarjeta): lo que es, en pocas palabras y en minúsculas
 * («supermercados»), y la categoría de la app que le toca, o null si ninguna le va (un banco, un envío de dinero):
 * entonces el movimiento sigue sin regla, pero el detalle sigue diciendo qué es.
 */
data class TipoDeComercio(val mcc: String, val descripcion: String, val categoria: Categoria?)

/**
 * La tabla de los tipos de comercio con los que se paga con tarjeta (ISO 18245, con los nombres de Visa y Mastercard)
 * y la categoría de la app de cada uno. Sirve al paso 5 de *Categorías* (detrás de las palabras clave): un pago en un
 * 5411 es del supermercado aunque el banco no diga en qué supermercado.
 *
 * Los criterios son los de las palabras clave de [ReglasIniciales]: cada tipo de comercio a la categoría de lo que se
 * paga en él. Las aerolíneas, los hoteles, las agencias y el alquiler de coches, a viajes; los trenes, autobuses, metros
 * y taxis, a transporte; gasolineras, recarga eléctrica, aparcamientos, peajes, talleres, lavado, recambios y
 * concesionarios, a coche; la luz, el agua y el gas, a luz, agua y gas; inmobiliarias y alquileres, a vivienda; muebles,
 * electrodomésticos, bricolaje, ferreterías, jardinería, limpieza y los oficios de la casa, a hogar; tiendas de ropa y
 * zapaterías, a ropa y calzado; peluquerías, estética, spas y perfumerías, a cuidado personal; gimnasios, clubes y
 * tiendas de deporte, a deporte; colegios, academias, universidades, guarderías y papelerías, a educación; veterinarios
 * y tiendas de animales, a mascotas; cines, espectáculos, museos, parques, videojuegos, loterías y apuestas, a ocio;
 * floristerías, tiendas de regalos, ONG y organizaciones religiosas, a regalos y donaciones; lo digital (aplicaciones,
 * plataformas, servicios en línea), a suscripciones; lo demás que se compra (grandes almacenes, electrónica, bazares), a
 * compras; la gestoría y la administración, a impuestos y tasas; y el efectivo de un cajero, a efectivo. Lo que no es un
 * gasto de nada en concreto (bancos, cambio de divisa, brókeres, envíos de dinero, asociaciones, abogados) se queda sin
 * ella.
 */
object CategoriasPorMcc {

    /** El tipo de comercio de [mcc] (cuatro cifras), o null si no es un MCC o la tabla no lo conoce. */
    fun tipo(mcc: String?): TipoDeComercio? {
        val numero = mcc?.takeIf { it.length == 4 && it.all(Char::isDigit) }?.toInt() ?: return null
        val entrada = TABLA.firstOrNull { numero in it.desde..it.hasta } ?: return null
        return TipoDeComercio(mcc, entrada.descripcion, entrada.categoria)
    }

    /** La categoría que le toca a [mcc], o null si no tiene (o no se conoce). */
    fun categoria(mcc: String?): Categoria? = tipo(mcc)?.categoria

    private class Entrada(val desde: Int, val hasta: Int, val descripcion: String, val categoria: Categoria?)

    private fun uno(mcc: Int, descripcion: String, categoria: Categoria?) = Entrada(mcc, mcc, descripcion, categoria)

    private fun rango(desde: Int, hasta: Int, descripcion: String, categoria: Categoria?) =
        Entrada(desde, hasta, descripcion, categoria)

    /** Ningún código está en dos entradas (lo comprueban las pruebas). */
    private val TABLA: List<Entrada> = listOf(
        // Agricultura y oficios de la casa
        uno(742, "veterinarios", MASCOTAS),
        uno(763, "cooperativas agrícolas", null),
        uno(780, "jardinería y paisajismo", HOGAR),
        uno(1520, "reformas y construcción", HOGAR),
        uno(1711, "fontanería, calefacción y aire acondicionado", HOGAR),
        uno(1731, "electricistas", HOGAR),
        uno(1740, "albañilería y alicatado", HOGAR),
        uno(1750, "carpintería", HOGAR),
        uno(1761, "tejados y chapa", HOGAR),
        uno(1771, "obras de hormigón", HOGAR),
        uno(1799, "reformas y oficios", HOGAR),
        uno(2741, "imprentas y editoriales", null),
        uno(2791, "composición tipográfica", null),
        uno(2842, "limpieza especializada", HOGAR),

        // Viajes: cada aerolínea, empresa de alquiler de coches y cadena hotelera tiene su código
        rango(3000, 3350, "aerolíneas", VIAJES),
        rango(3351, 3500, "alquiler de coches", VIAJES),
        rango(3501, 3999, "hoteles y alojamientos", VIAJES),

        // Transporte, teléfono y suministros
        uno(4011, "ferrocarril", TRANSPORTE),
        uno(4111, "transporte público", TRANSPORTE),
        uno(4112, "trenes", TRANSPORTE),
        uno(4119, "ambulancias", SALUD),
        uno(4121, "taxis y VTC", TRANSPORTE),
        uno(4131, "autobuses", TRANSPORTE),
        uno(4214, "mudanzas y transporte de mercancías", HOGAR),
        uno(4215, "mensajería", COMPRAS),
        uno(4225, "trasteros y almacenaje", VIVIENDA),
        uno(4411, "cruceros y navieras", VIAJES),
        uno(4457, "alquiler de barcos", OCIO),
        uno(4468, "puertos deportivos", OCIO),
        uno(4511, "aerolíneas", VIAJES),
        uno(4582, "aeropuertos", VIAJES),
        uno(4722, "agencias de viajes", VIAJES),
        uno(4723, "viajes organizados", VIAJES),
        uno(4784, "peajes", COCHE),
        uno(4789, "servicios de transporte", TRANSPORTE),
        uno(4812, "tiendas de telefonía", TELEFONO),
        uno(4813, "llamadas telefónicas", TELEFONO),
        uno(4814, "telefonía", TELEFONO),
        uno(4815, "llamadas telefónicas", TELEFONO),
        uno(4816, "servicios en línea", SUSCRIPCIONES),
        uno(4821, "telegramas", TELEFONO),
        uno(4829, "envíos de dinero", null),
        uno(4899, "televisión de pago y plataformas", SUSCRIPCIONES),
        uno(4900, "luz, gas y agua", SUMINISTROS),

        // Venta al por mayor
        uno(5013, "recambios de coche", COCHE),
        uno(5021, "mobiliario de oficina", COMPRAS),
        uno(5039, "materiales de construcción", HOGAR),
        uno(5044, "material de oficina y fotografía", COMPRAS),
        uno(5045, "informática", COMPRAS),
        uno(5046, "equipamiento comercial", COMPRAS),
        uno(5047, "material sanitario", SALUD),
        uno(5051, "metales", null),
        uno(5065, "material eléctrico", COMPRAS),
        uno(5072, "ferretería", HOGAR),
        uno(5074, "fontanería y calefacción", HOGAR),
        uno(5085, "suministros industriales", null),
        uno(5094, "joyería y relojería", COMPRAS),
        uno(5099, "bienes duraderos", COMPRAS),
        uno(5111, "papelería y material de oficina", COMPRAS),
        uno(5122, "productos farmacéuticos", SALUD),
        uno(5131, "tejidos y mercería", COMPRAS),
        uno(5137, "uniformes", ROPA),
        uno(5139, "calzado", ROPA),
        uno(5169, "productos químicos", null),
        uno(5172, "combustibles", COCHE),
        uno(5192, "libros y prensa", OCIO),
        uno(5193, "floristerías y viveros", HOGAR),
        uno(5198, "pinturas y barnices", HOGAR),
        uno(5199, "bienes de consumo", COMPRAS),

        // Tiendas
        uno(5200, "bricolaje y hogar", HOGAR),
        uno(5211, "maderas y materiales de construcción", HOGAR),
        uno(5231, "vidrio, pintura y papel pintado", HOGAR),
        uno(5251, "ferreterías", HOGAR),
        uno(5261, "jardinería y viveros", HOGAR),
        uno(5262, "plataformas de venta en línea", COMPRAS),
        uno(5271, "casas prefabricadas", null),
        uno(5300, "venta al por mayor", SUPERMERCADO),
        uno(5309, "tiendas libres de impuestos", COMPRAS),
        uno(5310, "tiendas de descuento", COMPRAS),
        uno(5311, "grandes almacenes", COMPRAS),
        uno(5331, "bazares", COMPRAS),
        uno(5399, "comercio general", COMPRAS),
        uno(5411, "supermercados", SUPERMERCADO),
        uno(5422, "carnicerías", SUPERMERCADO),
        uno(5441, "dulces y confitería", SUPERMERCADO),
        uno(5451, "lácteos", SUPERMERCADO),
        uno(5462, "panaderías y pastelerías", SUPERMERCADO),
        uno(5499, "alimentación", SUPERMERCADO),
        uno(5511, "concesionarios de coches", COCHE),
        uno(5521, "coches de segunda mano", COCHE),
        uno(5531, "recambios y accesorios de coche", COCHE),
        uno(5532, "neumáticos", COCHE),
        uno(5533, "recambios de coche", COCHE),
        uno(5541, "gasolineras", COCHE),
        uno(5542, "gasolineras automáticas", COCHE),
        uno(5551, "náutica", OCIO),
        uno(5552, "recarga de coches eléctricos", COCHE),
        uno(5561, "caravanas y remolques", COCHE),
        uno(5571, "motos", COCHE),
        uno(5592, "autocaravanas", COCHE),
        uno(5598, "motos de nieve", OCIO),
        uno(5599, "vehículos", COCHE),
        uno(5611, "ropa de hombre", ROPA),
        uno(5621, "ropa de mujer", ROPA),
        uno(5631, "complementos", ROPA),
        uno(5641, "ropa infantil", ROPA),
        uno(5651, "ropa", ROPA),
        uno(5655, "ropa deportiva", DEPORTE),
        uno(5661, "zapaterías", ROPA),
        uno(5681, "peleterías", ROPA),
        uno(5691, "ropa", ROPA),
        uno(5697, "arreglos de ropa", ROPA),
        uno(5698, "pelucas", CUIDADO_PERSONAL),
        uno(5699, "ropa y complementos", ROPA),
        uno(5712, "muebles y decoración", HOGAR),
        uno(5713, "suelos y alfombras", HOGAR),
        uno(5714, "cortinas y tapicería", HOGAR),
        uno(5718, "chimeneas", HOGAR),
        uno(5719, "decoración", HOGAR),
        uno(5722, "electrodomésticos", HOGAR),
        uno(5732, "electrónica", COMPRAS),
        uno(5733, "instrumentos musicales", OCIO),
        uno(5734, "software", COMPRAS),
        uno(5735, "discos y música", OCIO),
        uno(5811, "catering", RESTAURANTES),
        uno(5812, "restaurantes", RESTAURANTES),
        uno(5813, "bares y copas", RESTAURANTES),
        uno(5814, "comida rápida", RESTAURANTES),
        uno(5815, "libros, música y películas digitales", SUSCRIPCIONES),
        uno(5816, "juegos digitales", OCIO),
        uno(5817, "aplicaciones", SUSCRIPCIONES),
        uno(5818, "contenidos digitales", SUSCRIPCIONES),
        uno(5912, "farmacias", SALUD),
        uno(5921, "vinos y licores", SUPERMERCADO),
        uno(5931, "segunda mano", COMPRAS),
        uno(5932, "antigüedades", COMPRAS),
        uno(5933, "casas de empeño", null),
        uno(5935, "desguaces", null),
        uno(5937, "reproducciones de antigüedades", COMPRAS),
        uno(5940, "bicicletas", DEPORTE),
        uno(5941, "deportes", DEPORTE),
        uno(5942, "librerías", OCIO),
        uno(5943, "papelerías", EDUCACION),
        uno(5944, "joyerías y relojerías", COMPRAS),
        uno(5945, "juguetes y juegos", COMPRAS),
        uno(5946, "fotografía", COMPRAS),
        uno(5947, "regalos y recuerdos", REGALOS),
        uno(5948, "marroquinería y maletas", COMPRAS),
        uno(5949, "mercerías y telas", COMPRAS),
        uno(5950, "menaje y cristalería", HOGAR),
        uno(5960, "seguros por teléfono o correo", SEGUROS),
        uno(5961, "venta por correo", COMPRAS),
        uno(5962, "viajes por teléfono", VIAJES),
        uno(5963, "venta a domicilio", COMPRAS),
        uno(5964, "venta por catálogo", COMPRAS),
        uno(5965, "venta por catálogo", COMPRAS),
        uno(5966, "televenta", COMPRAS),
        uno(5967, "servicios por teléfono", null),
        uno(5968, "suscripciones", SUSCRIPCIONES),
        uno(5969, "venta a distancia", COMPRAS),
        uno(5970, "bellas artes y manualidades", COMPRAS),
        uno(5971, "galerías de arte", COMPRAS),
        uno(5972, "filatelia y numismática", COMPRAS),
        uno(5973, "artículos religiosos", COMPRAS),
        uno(5975, "audífonos", SALUD),
        uno(5976, "ortopedia", SALUD),
        uno(5977, "perfumerías y cosmética", CUIDADO_PERSONAL),
        uno(5978, "máquinas de escribir", COMPRAS),
        uno(5983, "combustible para el hogar", SUMINISTROS),
        uno(5992, "floristerías", REGALOS),
        uno(5993, "estancos", COMPRAS),
        uno(5994, "quioscos", COMPRAS),
        uno(5995, "tiendas de animales", MASCOTAS),
        uno(5996, "piscinas", HOGAR),
        uno(5997, "afeitadoras eléctricas", COMPRAS),
        uno(5998, "toldos y tiendas de campaña", HOGAR),
        uno(5999, "tiendas", COMPRAS),

        // Bancos, seguros e inmobiliarias
        uno(6010, "retirada de efectivo en ventanilla", EFECTIVO),
        uno(6011, "cajeros automáticos", EFECTIVO),
        uno(6012, "entidades financieras", null),
        uno(6050, "casi efectivo", null),
        uno(6051, "cambio de divisas y criptomonedas", null),
        uno(6211, "brókeres y sociedades de valores", null),
        uno(6300, "seguros", SEGUROS),
        uno(6381, "seguros", SEGUROS),
        uno(6399, "seguros", SEGUROS),
        uno(6513, "inmobiliarias y alquileres", VIVIENDA),
        rango(6529, 6540, "recargas y envíos de dinero", null),

        // Servicios
        uno(7011, "hoteles y alojamientos", VIAJES),
        uno(7012, "multipropiedad", VIAJES),
        uno(7032, "campamentos", OCIO),
        uno(7033, "cámpings", VIAJES),
        uno(7210, "lavanderías", HOGAR),
        uno(7211, "lavanderías", HOGAR),
        uno(7216, "tintorerías", HOGAR),
        uno(7217, "limpieza de alfombras y tapicerías", HOGAR),
        uno(7221, "estudios fotográficos", COMPRAS),
        uno(7230, "peluquerías y estética", CUIDADO_PERSONAL),
        uno(7251, "zapateros", ROPA),
        uno(7261, "funerarias", null),
        uno(7273, "citas", SUSCRIPCIONES),
        uno(7276, "asesoría fiscal", IMPUESTOS),
        uno(7277, "asesoramiento personal", null),
        uno(7278, "clubes de compras", null),
        uno(7296, "alquiler de ropa", ROPA),
        uno(7297, "masajes", CUIDADO_PERSONAL),
        uno(7298, "balnearios y spas", CUIDADO_PERSONAL),
        uno(7299, "servicios personales", null),
        uno(7311, "publicidad", null),
        uno(7321, "informes de crédito", null),
        uno(7333, "fotografía y diseño", COMPRAS),
        uno(7338, "copisterías", COMPRAS),
        uno(7339, "servicios de secretaría", null),
        uno(7342, "control de plagas", HOGAR),
        uno(7349, "limpieza y mantenimiento", HOGAR),
        uno(7361, "agencias de empleo", null),
        uno(7372, "servicios informáticos", SUSCRIPCIONES),
        uno(7375, "servicios de información", SUSCRIPCIONES),
        uno(7379, "reparación de ordenadores", COMPRAS),
        uno(7392, "consultoría", null),
        uno(7393, "seguridad y alarmas", HOGAR),
        uno(7394, "alquiler de equipos", null),
        uno(7395, "revelado de fotos", COMPRAS),
        uno(7399, "servicios a empresas", null),
        uno(7511, "áreas de servicio para camiones", COCHE),
        uno(7512, "alquiler de coches", VIAJES),
        uno(7513, "alquiler de furgonetas", VIAJES),
        uno(7519, "alquiler de autocaravanas", VIAJES),
        uno(7523, "aparcamientos", COCHE),
        uno(7524, "aparcamientos", COCHE),
        uno(7531, "chapa y pintura", COCHE),
        uno(7534, "neumáticos", COCHE),
        uno(7535, "pintura de coches", COCHE),
        uno(7538, "talleres de coches", COCHE),
        uno(7542, "lavado de coches", COCHE),
        uno(7549, "grúas", COCHE),
        uno(7622, "reparación de electrónica", COMPRAS),
        uno(7623, "reparación de aire acondicionado", HOGAR),
        uno(7629, "reparación de electrodomésticos", HOGAR),
        uno(7631, "relojeros", COMPRAS),
        uno(7641, "restauración de muebles", HOGAR),
        uno(7692, "soldadura", null),
        uno(7699, "reparaciones", null),

        // Ocio
        uno(7800, "loterías", OCIO),
        uno(7801, "casinos en línea", OCIO),
        uno(7802, "carreras de caballos", OCIO),
        uno(7829, "producción audiovisual", null),
        uno(7832, "cines", OCIO),
        uno(7841, "videoclubs", OCIO),
        uno(7911, "escuelas de baile", DEPORTE),
        uno(7922, "espectáculos y entradas", OCIO),
        uno(7929, "orquestas y espectáculos", OCIO),
        uno(7932, "billares", OCIO),
        uno(7933, "boleras", OCIO),
        uno(7941, "clubes deportivos", DEPORTE),
        uno(7991, "museos y atracciones", OCIO),
        uno(7992, "campos de golf", DEPORTE),
        uno(7993, "videojuegos", OCIO),
        uno(7994, "salones recreativos", OCIO),
        uno(7995, "apuestas y loterías", OCIO),
        uno(7996, "parques de atracciones", OCIO),
        uno(7997, "clubes deportivos y gimnasios", DEPORTE),
        uno(7998, "acuarios y zoos", OCIO),
        uno(7999, "ocio", OCIO),

        // Salud
        uno(8011, "médicos", SALUD),
        uno(8021, "dentistas", SALUD),
        uno(8031, "osteópatas", SALUD),
        uno(8041, "quiroprácticos", SALUD),
        uno(8042, "oftalmólogos y optometristas", SALUD),
        uno(8043, "ópticas", SALUD),
        uno(8049, "podólogos", SALUD),
        uno(8050, "residencias y cuidados", SALUD),
        uno(8062, "hospitales", SALUD),
        uno(8071, "laboratorios clínicos", SALUD),
        uno(8099, "servicios sanitarios", SALUD),

        // Profesionales, educación y asociaciones
        uno(8111, "abogados", null),
        uno(8211, "colegios", EDUCACION),
        uno(8220, "universidades", EDUCACION),
        uno(8241, "enseñanza a distancia", EDUCACION),
        uno(8244, "escuelas de negocios", EDUCACION),
        uno(8249, "formación profesional", EDUCACION),
        uno(8299, "academias y formación", EDUCACION),
        uno(8351, "guarderías", EDUCACION),
        uno(8398, "ONG y donativos", REGALOS),
        uno(8641, "asociaciones", null),
        uno(8651, "partidos políticos", REGALOS),
        uno(8661, "organizaciones religiosas", REGALOS),
        uno(8675, "clubes de automovilistas", COCHE),
        uno(8699, "asociaciones", null),
        uno(8734, "laboratorios de ensayo", null),
        uno(8911, "arquitectura e ingeniería", null),
        uno(8931, "gestorías y contabilidad", IMPUESTOS),
        uno(8999, "servicios profesionales", null),

        // Administración
        uno(9211, "juzgados", IMPUESTOS),
        uno(9222, "multas", IMPUESTOS),
        uno(9223, "fianzas", IMPUESTOS),
        uno(9311, "impuestos", IMPUESTOS),
        uno(9399, "administración pública", IMPUESTOS),
        uno(9402, "correos", COMPRAS),
        uno(9405, "administración pública", IMPUESTOS),
        uno(9406, "loterías públicas", OCIO),
        uno(9700, "servicios automatizados", null),
        uno(9702, "servicios de emergencia", null),
        uno(9751, "supermercados", SUPERMERCADO),
        uno(9752, "gasolineras", COCHE),
        uno(9754, "apuestas", OCIO),
        uno(9950, "compras internas", null),
    )

    /** Para las pruebas: cada código de la tabla, con su entrada. */
    internal fun todos(): List<TipoDeComercio> =
        TABLA.flatMap { e -> (e.desde..e.hasta).map { TipoDeComercio(it.toString().padStart(4, '0'), e.descripcion, e.categoria) } }
}
