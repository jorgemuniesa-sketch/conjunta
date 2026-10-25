package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.NombreComercio
import es.carteraconjunta.core.categorias.Texto
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.suma
import java.math.BigDecimal

/** Comercio o contraparte con lo que se le ha pagado en un periodo. */
data class Comercio(
    /** Texto del banco más repetido del grupo, tal cual (sin espacios de más). */
    val nombre: String,
    /** Clave normalizada que agrupa los movimientos (ver [Comercios.clave]). */
    val clave: String,
    val total: Dinero,
    val veces: Int,
    /** Categoría más repetida del grupo, o null si ninguno la tiene. */
    val categoria: Categoria?,
    /** Parte del gasto del periodo, en tanto por ciento con un decimal. */
    val peso: BigDecimal,
)

object Comercios {

    const val TOP = 5

    /**
     * Palabras de los bancos que no dicen quién cobra: se quitan antes de agrupar. También la clase de la transferencia
     * («Transferencia Interna», «enviada», «SEPA»…: [NombreComercio.CLASES_DE_OPERACION]), que no nombra a nadie.
     */
    internal val RUIDO: Set<String> = setOf(
        "compra", "compras", "tarj", "tarjeta", "pago", "pagos", "recibo", "adeudo", "cargo", "card", "transaccion",
        "transferencia", "de", "del", "el", "la", "los", "las", "en", "con", "a", "y", "sa", "sl", "slu", "s", "l", "u",
        "www", "com", "es", "eu", "ref", "num", "n", "mensual", "domiciliacion", "transf", "trf", "favor", "un", "una",
    ) + NombreComercio.CLASES_DE_OPERACION
    private val NO_LETRAS = Regex("[^a-z ]+")
    private val ESPACIOS = Regex("\\s+")

    /** Palabras significativas que se usan como clave. */
    private const val PALABRAS_CLAVE = 2

    /**
     * Las equis de un número de tarjeta tapado («5402XXXXXXXX1234»), que sin las cifras parecen una palabra: no dicen
     * quién cobra.
     */
    fun esTarjetaTapada(palabra: String): Boolean = palabra.length >= 3 && palabra.all { it == 'x' }

    /** Quién cobra según el banco: la contraparte si la hay; si no, la descripción. */
    fun texto(m: Movimiento): String =
        (m.contraparte?.takeIf { it.isNotBlank() } ?: m.descripcion).trim().replace(ESPACIOS, " ")

    /**
     * Clave para agrupar movimientos del mismo comercio aunque cambien la tarjeta, la referencia o la ciudad:
     * `"COMPRA TARJ. 1234 Mercadona Valencia"` → `"mercadona valencia"`, `"Netflix.com 0915"` → `"netflix"`. Las
     * cifras y signos se quitan y se quedan las dos primeras palabras significativas. Vacía si no queda nada.
     */
    fun clave(texto: String): String =
        Texto.normalizar(texto).replace(NO_LETRAS, " ").split(' ')
            .filter { it.isNotEmpty() && it !in RUIDO && !esTarjetaTapada(it) }
            .take(PALABRAS_CLAVE)
            .joinToString(" ")

    /**
     * La clave con la que [m] va en «Dónde más gastáis» ([top]) y en la lista de su comercio: [clave] y, si su texto solo
     * dice qué operación es («Transferencia Interna»), el texto entero normalizado, para que no se junte con los que no
     * traen texto.
     */
    fun claveDeGrupo(m: Movimiento): String = texto(m).let { t -> clave(t).ifEmpty { Texto.normalizar(t) } }

    /**
     * Los [cuantos] comercios con más gasto en [gastos] (gastos ya filtrados de la vista y el periodo), de mayor a
     * menor; a igual gasto, por nombre. Los movimientos sin texto útil van juntos bajo su descripción vacía.
     */
    fun top(gastos: List<Movimiento>, cuantos: Int = TOP): List<Comercio> {
        val totalPeriodo = gastos.map { -it.importe }.suma()
        return gastos.groupBy(::claveDeGrupo)
            .map { (clave, grupo) -> comercio(clave, grupo, totalPeriodo) }
            .sortedWith(compareByDescending<Comercio> { it.total }.thenBy { it.nombre })
            .take(cuantos)
    }

    private fun comercio(clave: String, grupo: List<Movimiento>, totalPeriodo: Dinero): Comercio {
        val total = grupo.map { -it.importe }.suma()
        return Comercio(
            nombre = masRepetido(grupo.map(::texto)) ?: "",
            clave = clave,
            total = total,
            veces = grupo.size,
            categoria = masRepetido(grupo.mapNotNull { it.categoria }),
            peso = Analisis.porcentaje(total, totalPeriodo) ?: BigDecimal.ZERO.setScale(1),
        )
    }

    /** El valor más repetido; a igualdad, el primero en orden natural, para que no dependa del orden de lectura. */
    internal fun <T : Comparable<T>> masRepetido(valores: List<T>): T? =
        valores.groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<T, Int>> { it.value }.thenBy { it.key })
            .firstOrNull()?.key
}
