package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.ReglaCategoria

/**
 * Palabras clave con las que empieza `category_rules` (tabla de *Categorías* en docs/PLAN.md).
 *
 * La tabla va en orden de prioridad: cada categoría tiene un bloque de [PASO] puntos, más alto cuanto
 * antes sale en la tabla, para que `uber eats` (restaurantes) gane a `uber` (transporte) y
 * `amazon prime` (suscripciones) a `amazon` (compras). Las reglas que se añadan desde la app pueden
 * usar cualquier prioridad intermedia. Los identificadores no cambian nunca: la app los siembra una
 * vez y la sincronización los une por id.
 */
object ReglasIniciales {
    const val PASO = 100

    private val TABLA: List<Pair<Categoria, List<String>>> = listOf(
        Categoria.NOMINA to listOf("nomina", "salario", "payroll", "haberes"),
        Categoria.INTERESES to listOf("interes", "intereses", "interest", "rendimiento"),
        Categoria.SUPERMERCADO to listOf(
            "mercadona", "carrefour", "lidl", "alcampo", "eroski", "aldi", "consum", "ahorramas",
            "hipercor", "supercor", "bonpreu", "condis", "dia",
        ),
        Categoria.RESTAURANTES to listOf(
            "restaurante", "cafeteria", "glovo", "just eat", "uber eats", "mcdonald", "burger king",
            "telepizza", "foodhero", "bar",
        ),
        Categoria.TRANSPORTE to listOf(
            "renfe", "repsol", "cepsa", "galp", "gasolinera", "cabify", "uber", "metro", "emt", "alsa",
            "parking", "peaje", "bp",
        ),
        Categoria.HOGAR to listOf(
            "iberdrola", "endesa", "naturgy", "totalenergies", "holaluz", "agua", "comunidad", "alquiler",
            "hipoteca", "gas",
        ),
        Categoria.TELEFONO to listOf(
            "movistar", "vodafone", "orange", "digi", "simyo", "pepephone", "o2", "masmovil", "lowi",
        ),
        Categoria.SUSCRIPCIONES to listOf(
            "netflix", "spotify", "hbo", "disney", "prime video", "amazon prime", "apple.com",
            "google storage", "youtube",
        ),
        Categoria.COMPRAS to listOf(
            "amazon", "zara", "el corte ingles", "decathlon", "ikea", "aliexpress", "shein", "primark",
            "mediamarkt",
        ),
        Categoria.SALUD to listOf(
            "farmacia", "clinica", "dentista", "sanitas", "adeslas", "dkv", "hospital", "optica",
        ),
        Categoria.SEGUROS to listOf("seguro", "mapfre", "mutua", "axa", "allianz", "linea directa", "generali"),
        Categoria.IMPUESTOS to listOf("agencia tributaria", "aeat", "ayuntamiento", "dgt", "hacienda", "tasa"),
        Categoria.EFECTIVO to listOf("cajero", "retirada", "atm"),
        Categoria.BIZUM to listOf("bizum"),
    )

    /** Las reglas en el orden de la tabla, de más a menos prioridad. */
    val reglas: List<ReglaCategoria> = TABLA.flatMapIndexed { indice, (categoria, palabras) ->
        val prioridad = (TABLA.size - indice) * PASO
        palabras.map { palabra ->
            ReglaCategoria(
                id = "inicial-${categoria.id}-${palabra.replace(Regex("[^a-z0-9]+"), "-")}",
                palabra = palabra,
                categoria = categoria,
                prioridad = prioridad,
            )
        }
    }
}
