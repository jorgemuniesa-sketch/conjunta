package es.carteraconjunta.core.cartera

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.Participaciones

/**
 * Los ETF y las participaciones de partida escritos como texto, para no teclearlos uno a uno en el móvil. Una línea
 * por dato, con los campos separados por `;`:
 *
 * ```
 * ETF;ISIN;ticker;nombre;índice;TER
 * PARTIDA;persona;ISIN;participaciones;precio medio;a fecha
 * ```
 *
 * - El índice es uno de los de [Indice] (`sp500`, `world`, `europe`, `em`, `worldew`, `otro`) y el TER puede ir vacío.
 * - La persona es `yo` (quien usa el móvil), `p1` o `p2`.
 * - Las líneas vacías y las que empiezan por `#` no cuentan.
 *
 * Cada dato pasa por la misma validación que los formularios de la pantalla ([FormularioFondo] y
 * [FormularioParticipaciones]). Si alguna línea no vale no se importa nada: se dice cuál y por qué.
 */
object DatosDePartida {

    data class Leidos(val fondos: List<Fondo>, val participaciones: List<Participaciones>)

    sealed interface Lectura {
        data class Valida(val datos: Leidos) : Lectura

        /** Número de línea (desde 1) y motivo de cada una que no vale. */
        data class Errores(val porLinea: List<Pair<Int, String>>) : Lectura
    }

    /** Lo más que se admite: muy por encima de cualquier cartera de dos personas. */
    const val MAXIMO_LINEAS = 200

    /**
     * Si [texto] tiene la forma de unos datos de partida: su primera línea con contenido empieza por `ETF;` o por
     * `PARTIDA;`. Sirve para reconocer el archivo cuando llega por el botón del CSV de Trade Republic, cuya primera
     * línea es una cabecera con nombres de columnas.
     */
    fun loParece(texto: String): Boolean {
        val primera = texto.lineSequence()
            .map { it.trim().removePrefix("\uFEFF").trim() }
            .firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: return false
        val inicio = primera.substringBefore(';').trim().uppercase()
        return ';' in primera && (inicio == "ETF" || inicio == "PARTIDA")
    }

    /**
     * [yo] es quien usa este móvil (para la persona `yo`) y [isinConocidos], los ETF que ya están en la app: una
     * participación tiene que ser de uno de ellos o de un ETF del propio texto.
     */
    fun leer(texto: String, yo: Persona?, isinConocidos: Set<String> = emptySet()): Lectura {
        val lineas = texto.lines()
        if (lineas.size > MAXIMO_LINEAS) return Lectura.Errores(listOf(0 to "Demasiadas líneas: como mucho $MAXIMO_LINEAS"))
        val errores = Anotador()
        val fondos = LinkedHashMap<String, Fondo>()
        val partidas = LinkedHashMap<Pair<Persona, String>, Participaciones>()
        val pendientes = ArrayList<Pair<Int, List<String>>>()

        // Primero los ETF, estén donde estén: así una participación puede ir antes que su ETF.
        lineas.forEachIndexed { i, cruda ->
            val numero = i + 1
            val linea = cruda.trim().removePrefix("\uFEFF")
            if (linea.isEmpty() || linea.startsWith("#")) return@forEachIndexed
            val campos = linea.split(';').map { it.trim() }
            when (campos[0].uppercase()) {
                "ETF" -> {
                    val f = leerFondo(campos, numero, errores)
                    if (f != null && fondos.put(f.isin, f) != null) errores.anotar(numero, "El ETF ${f.isin} está dos veces")
                }
                "PARTIDA" -> pendientes += numero to campos
                else -> errores.anotar(numero, "La línea tiene que empezar por ETF o por PARTIDA")
            }
        }
        for ((numero, campos) in pendientes) {
            val p = leerPartida(campos, yo, isinConocidos + fondos.keys, numero, errores) ?: continue
            if (partidas.put(p.persona to p.isin, p) != null) {
                errores.anotar(numero, "Esa persona ya tiene participaciones de ${p.isin} más arriba")
            }
        }
        if (errores.lista.isNotEmpty()) return Lectura.Errores(errores.lista.sortedBy { it.first })
        if (fondos.isEmpty() && partidas.isEmpty()) return Lectura.Errores(listOf(0 to "No hay ningún dato que importar"))
        return Lectura.Valida(Leidos(fondos.values.toList(), partidas.values.toList()))
    }

    private class Anotador {
        val lista = ArrayList<Pair<Int, String>>()

        /** Anota el error y devuelve null, para escribir `?: return errores.anotar(...)`. */
        fun anotar(linea: Int, motivo: String): Nothing? {
            lista += linea to motivo
            return null
        }
    }

    private fun leerFondo(campos: List<String>, linea: Int, errores: Anotador): Fondo? {
        if (campos.size !in 5..6) return errores.anotar(linea, "Un ETF lleva: ETF;ISIN;ticker;nombre;índice;TER")
        val indice = Indice.entries.firstOrNull { it.id == campos[4].lowercase() }
            ?: return errores.anotar(linea, "Índice desconocido. Vale uno de: " + Indice.entries.joinToString(", ") { it.id })
        return when (val r = FormularioFondo.validar(campos[1], campos[2], campos[3], indice, campos.getOrElse(5) { "" })) {
            is Resultado.Valido -> r.valor
            is Resultado.Errores -> errores.anotar(linea, r.porCampo.values.joinToString(". "))
        }
    }

    private fun leerPartida(campos: List<String>, yo: Persona?, isinValidos: Set<String>, linea: Int, errores: Anotador): Participaciones? {
        if (campos.size != 6) {
            return errores.anotar(linea, "Una partida lleva: PARTIDA;persona;ISIN;participaciones;precio medio;fecha")
        }
        val persona = when (campos[1].lowercase()) {
            "yo" -> yo ?: return errores.anotar(linea, "La app aún no sabe quién usa este móvil: escribid p1 o p2")
            Persona.P1.id -> Persona.P1
            Persona.P2.id -> Persona.P2
            else -> return errores.anotar(linea, "La persona tiene que ser yo, p1 o p2")
        }
        val isin = Isin.normalizar(campos[2])
        if (isin !in isinValidos) return errores.anotar(linea, "El ETF $isin no está en la app ni en este texto")
        return when (val r = FormularioParticipaciones.validar(persona, isin, campos[3], campos[4], campos[5])) {
            is Resultado.Valido -> r.valor
            is Resultado.Errores -> errores.anotar(linea, r.porCampo.values.joinToString(". "))
        }
    }
}
