package es.carteraconjunta.core.cartera

import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Texto
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan

/**
 * Los ETF, las participaciones de partida y los planes escritos como texto, para no teclearlos uno a uno en el móvil. Una línea
 * por dato, con los campos separados por `;`:
 *
 * ```
 * ETF;ISIN;ticker;nombre;índice;TER
 * PARTIDA;persona;ISIN;participaciones;precio medio;a fecha
 * PLAN;persona;ISIN;importe;día;desde
 * ```
 *
 * - El índice es uno de los de [Indice] (`sp500`, `world`, `europe`, `em`, `worldew`, `otro`) y el TER puede ir vacío.
 * - La persona es `yo` (quien usa el móvil), `p1` o `p2`.
 * - El día del plan es el de la semana (`lunes`…) o `cualquiera` si Trade Republic lo ejecuta cada semana en uno distinto.
 *   Las líneas `PLAN` son todos los planes de esa persona desde ese día: ver [PlanesDelArchivo].
 * - Las líneas vacías y las que empiezan por `#` no cuentan.
 *
 * Cada dato pasa por la misma validación que los formularios de la pantalla ([FormularioFondo],
 * [FormularioParticipaciones] y [FormularioPlan]). Si alguna línea no vale no se importa nada: se dice cuál y por qué.
 */
object DatosDePartida {

    data class Leidos(val fondos: List<Fondo>, val participaciones: List<Participaciones>, val planes: List<Plan> = emptyList())

    sealed interface Lectura {
        data class Valida(val datos: Leidos) : Lectura

        /** Número de línea (desde 1) y motivo de cada una que no vale. */
        data class Errores(val porLinea: List<Pair<Int, String>>) : Lectura
    }

    /** Lo más que se admite: muy por encima de cualquier cartera de dos personas. */
    const val MAXIMO_LINEAS = 200

    /**
     * Si [texto] tiene la forma de unos datos de partida: su primera línea con contenido empieza por `ETF;`,
     * `PARTIDA;` o `PLAN;`. Sirve para reconocer el archivo cuando llega por el botón del CSV de Trade Republic, cuya primera
     * línea es una cabecera con nombres de columnas.
     */
    fun loParece(texto: String): Boolean {
        val primera = texto.lineSequence()
            .map { it.trim().removePrefix("\uFEFF").trim() }
            .firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: return false
        val inicio = primera.substringBefore(';').trim().uppercase()
        return ';' in primera && inicio in TIPOS
    }

    /**
     * [yo] es quien usa este móvil (para la persona `yo`) y [isinConocidos], los ETF que ya están en la app: una
     * participación o un plan tiene que ser de uno de ellos o de un ETF del propio texto.
     */
    fun leer(texto: String, yo: Persona?, isinConocidos: Set<String> = emptySet()): Lectura {
        val lineas = texto.lines()
        if (lineas.size > MAXIMO_LINEAS) return Lectura.Errores(listOf(0 to "Demasiadas líneas: como mucho $MAXIMO_LINEAS"))
        val errores = Anotador()
        val fondos = LinkedHashMap<String, Fondo>()
        val partidas = LinkedHashMap<Pair<Persona, String>, Participaciones>()
        val planes = LinkedHashMap<String, Plan>()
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
                "PARTIDA", "PLAN" -> pendientes += numero to campos
                else -> errores.anotar(numero, "La línea tiene que empezar por ETF, PARTIDA o PLAN")
            }
        }
        val isines = isinConocidos + fondos.keys
        for ((numero, campos) in pendientes) {
            if (campos[0].uppercase() == "PLAN") {
                val plan = leerPlan(campos, yo, isines, numero, errores) ?: continue
                if (planes.put(plan.id, plan) != null) errores.anotar(numero, "Ese plan está dos veces")
                continue
            }
            val p = leerPartida(campos, yo, isines, numero, errores) ?: continue
            if (partidas.put(p.persona to p.isin, p) != null) {
                errores.anotar(numero, "Esa persona ya tiene participaciones de ${p.isin} más arriba")
            }
        }
        if (errores.lista.isNotEmpty()) return Lectura.Errores(errores.lista.sortedBy { it.first })
        if (fondos.isEmpty() && partidas.isEmpty() && planes.isEmpty()) return Lectura.Errores(listOf(0 to "No hay ningún dato que importar"))
        return Lectura.Valida(Leidos(fondos.values.toList(), partidas.values.toList(), planes.values.toList()))
    }

    private val TIPOS = setOf("ETF", "PARTIDA", "PLAN")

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
        val persona = leerPersona(campos[1], yo, linea, errores) ?: return null
        val isin = Isin.normalizar(campos[2])
        if (isin !in isinValidos) return errores.anotar(linea, "El ETF $isin no está en la app ni en este texto")
        return when (val r = FormularioParticipaciones.validar(persona, isin, campos[3], campos[4], campos[5])) {
            is Resultado.Valido -> r.valor
            is Resultado.Errores -> errores.anotar(linea, r.porCampo.values.joinToString(". "))
        }
    }

    private fun leerPersona(campo: String, yo: Persona?, linea: Int, errores: Anotador): Persona? = when (campo.lowercase()) {
        "yo" -> yo ?: errores.anotar(linea, "La app aún no sabe quién usa este móvil: escribid p1 o p2")
        Persona.P1.id -> Persona.P1
        Persona.P2.id -> Persona.P2
        else -> errores.anotar(linea, "La persona tiene que ser yo, p1 o p2")
    }

    /**
     * El plan lleva un id que sale de lo que dice: importar dos veces el mismo archivo, o en los dos móviles, da el mismo.
     * Va como detectado porque lo lleva la app: si deja de ejecutarse, termina solo.
     */
    private fun leerPlan(campos: List<String>, yo: Persona?, isinValidos: Set<String>, linea: Int, errores: Anotador): Plan? {
        if (campos.size != 6) return errores.anotar(linea, "Un plan lleva: PLAN;persona;ISIN;importe;día;desde")
        val persona = leerPersona(campos[1], yo, linea, errores) ?: return null
        val isin = Isin.normalizar(campos[2])
        if (isin !in isinValidos) return errores.anotar(linea, "El ETF $isin no está en la app ni en este texto")
        val dia = Texto.normalizar(campos[4]).let { dicho ->
            if (dicho in CUALQUIERA) Plan.CUALQUIER_DIA else Fechas.DIAS.indexOfFirst { Texto.normalizar(it) == dicho }.takeIf { it >= 0 }?.plus(1)
        } ?: return errores.anotar(linea, "El día es uno de la semana (lunes, martes…) o cualquiera")
        return when (val r = FormularioPlan.validar("", persona, isin, campos[3], dia, campos[5], "", OrigenPlan.DETECTADO)) {
            is Resultado.Valido -> r.valor.copy(id = "archivo-${persona.id}-$isin-${r.valor.importe.centimos}-$dia-${r.valor.inicio}")
            is Resultado.Errores -> errores.anotar(linea, r.porCampo.values.joinToString(". "))
        }
    }

    private val CUALQUIERA = setOf("cualquiera", "cualquier dia", "variable")
}
