package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.categorias.Texto
import es.carteraconjunta.core.modelo.Fondo

/**
 * El nombre que pone Trade Republic a un ETF («Core MSCI World USD (Acc)») comparado con el de los ETF de Cartera
 * («Amundi Core MSCI World UCITS ETF Acc»). Los dos dicen el mismo índice con otras palabras alrededor: la gestora, la
 * moneda de la clase, «UCITS ETF»… Aquí se separa lo que dice qué se compra de lo que solo lo acompaña:
 *
 * - **El índice** («MSCI World Small Cap», «S&P 500»): sus palabras tienen que estar todas en el nombre del ETF, en orden.
 * - **Lo que acompaña** (gestora, moneda, «Acc», «UCITS»): puede faltar en uno de los dos, pero no llevarse la contraria
 *   (uno «Acc» y otro «Dist», uno en USD y otro en EUR).
 * - **Lo que lo cambia** («Small», «Hedged», «ex»…): si está en el ETF y Trade Republic no lo dice, es otro ETF.
 */
object NombreEtf {

    /**
     * El ISIN del ETF de [suyos] que mejor encaja con alguno de los [candidatos] (trozos de un concepto, en palabras de
     * [palabras]), o de [todos] si ninguno de la persona encaja y uno de los demás lo hace sin que sobre nada. null si no
     * encaja ninguno o si dos encajan igual.
     */
    fun mejor(candidatos: List<List<String>>, suyos: Collection<Fondo>, todos: Collection<Fondo>): String? {
        val dichos = candidatos.map(::Nombre).filter { it.indice.size >= 2 && it.indice.sumOf(String::length) >= 5 }
        if (dichos.isEmpty()) return null
        fun puntuar(fondos: Collection<Fondo>) = fondos.distinctBy { it.isin }.mapNotNull { f ->
            val delFondo = Nombre(palabras(f.nombre))
            dichos.mapNotNull { sobran(it, delFondo) }.minOrNull()?.let { f.isin to it }
        }
        val propios = puntuar(suyos)
        val menos = propios.minOfOrNull { it.second }
        if (menos != null) return propios.filter { it.second == menos }.singleOrNull()?.first
        return puntuar(todos).filter { it.second == 0 }.singleOrNull()?.first
    }

    /**
     * Si lo que dice un concepto ([candidatos]) es claramente otro índice que el del ETF [fondo]: los dos dicen de qué
     * mercado son y no es el mismo («Core MSCI EM IMI» y un ETF del S&P 500). Con un nombre que no se reconoce, no.
     */
    fun esOtroMercado(candidatos: List<List<String>>, fondo: Fondo): Boolean {
        val dichos = candidatos.mapNotNull(::mercado).toSet()
        val suyo = mercado(palabras(fondo.nombre)) ?: return false
        return dichos.isNotEmpty() && suyo !in dichos
    }

    /** Las palabras de un nombre, en minúsculas, sin acentos ni signos y con las variantes corrientes igualadas. */
    fun palabras(texto: String): List<String> =
        Texto.normalizar(texto).replace(Regex("[^a-z0-9&]+"), " ").trim()
            .replace(Regex("\\bs ?& ?p ?500\\b|\\bsp ?500\\b"), "s&p 500")
            .replace(Regex("\\bemerging markets?\\b|\\bmercados emergentes\\b"), "em")
            .split(' ').filter { it.isNotEmpty() }

    private class Nombre(palabras: List<String>) {
        val indice = palabras.filter { it !in ACOMPANAN && it != CORE }
        val core = CORE in palabras
        val gestoras = palabras.filterTo(HashSet()) { it in GESTORAS }
        val monedas = palabras.filterTo(HashSet()) { it in MONEDAS }
        val reparte = palabras.firstNotNullOfOrNull { REPARTO[it] }
    }

    /** Cuántas palabras de más tiene el ETF para ser el que dice Trade Republic; null si no puede serlo. */
    private fun sobran(dicho: Nombre, fondo: Nombre): Int? {
        if (!enOrden(dicho.indice, fondo.indice)) return null
        if (seContradicen(dicho.gestoras, fondo.gestoras) || seContradicen(dicho.monedas, fondo.monedas)) return null
        if (dicho.reparte != null && fondo.reparte != null && dicho.reparte != fondo.reparte) return null
        val deMas = fondo.indice.toMutableList().also { lista -> dicho.indice.forEach { lista.remove(it) } }
        if (deMas.any { it in LO_CAMBIAN }) return null
        return deMas.size + if (dicho.core != fondo.core) 1 else 0
    }

    private fun seContradicen(uno: Set<String>, otro: Set<String>) = uno.isNotEmpty() && otro.isNotEmpty() && uno.none { it in otro }

    /** Si todas las [palabras] están en [nombre], en el mismo orden. */
    private fun enOrden(palabras: List<String>, nombre: List<String>): Boolean {
        var i = 0
        for (palabra in nombre) if (i < palabras.size && palabras[i] == palabra) i++
        return i == palabras.size
    }

    /** El mercado que dice un nombre, si se reconoce; las empresas pequeñas van aparte de las del mismo índice. */
    private fun mercado(palabras: List<String>): String? {
        val base = MERCADOS.firstOrNull { (_, claves) -> palabras.containsAll(claves) }?.first ?: return null
        return if ("small" in palabras) "$base small" else base
    }

    // De lo más concreto a lo más general: «MSCI World ex USA» o «MSCI EM Asia» no se distinguen, y no hace falta.
    private val MERCADOS = listOf(
        "sp500" to listOf("s&p", "500"),
        "nasdaq" to listOf("nasdaq"),
        "todo" to listOf("all", "world"),
        "todo" to listOf("acwi"),
        "em" to listOf("em"),
        "europa" to listOf("europe"),
        "europa" to listOf("stoxx", "600"),
        "japon" to listOf("japan"),
        "world" to listOf("world"),
    )

    private const val CORE = "core"

    private val GESTORAS = setOf(
        "ishares", "amundi", "lyxor", "vanguard", "xtrackers", "invesco", "spdr", "ubs", "hsbc", "wisdomtree", "vaneck", "bnp",
        "jpmorgan", "jpm", "deka", "fidelity", "franklin",
    )
    private val MONEDAS = setOf("usd", "eur", "gbp", "chf")
    private val REPARTO = mapOf(
        "acc" to true, "accumulating" to true, "acumulacion" to true, "1c" to true,
        "dist" to false, "dis" to false, "distributing" to false, "distribucion" to false, "inc" to false, "1d" to false,
    )
    private val ACOMPANAN = GESTORAS + MONEDAS + REPARTO.keys + setOf(
        "ucits", "etf", "etfs", "the", "fund", "index", "plc", "public", "limited", "company", "paribas", "easy", "ii", "iii",
        "iv", "v", "vi", "vii",
    )

    /** Palabras que hacen de un ETF otro distinto: si el de Cartera las lleva y Trade Republic no las dice, no es ese. */
    private val LO_CAMBIAN = setOf(
        "small", "mid", "ex", "hedged", "equal", "leveraged", "2x", "3x", "short", "inverse", "momentum", "value", "quality",
        "volatility", "dividend", "imi",
    )
}
