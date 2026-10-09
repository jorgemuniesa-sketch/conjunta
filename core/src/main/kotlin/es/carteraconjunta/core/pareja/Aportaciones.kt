package es.carteraconjunta.core.pareja

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Texto
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Titular

/*
 * De dónde viene el dinero de la cuenta conjunta (ver *Cuenta conjunta de la pareja* en docs/PLAN.md). Kotlin puro y
 * sin efectos: de los movimientos, las cuentas y lo que cada móvil sabe de las dos personas salen las aportaciones.
 * Sirve para saber de dónde viene el dinero de la casa, no para comparar a las dos personas.
 */

/** Un movimiento se identifica por su cuenta y su id: el id solo es único dentro de su cuenta. */
data class ClaveMovimiento(val cuentaId: String, val id: String) {
    companion object {
        fun de(m: Movimiento) = ClaveMovimiento(m.cuentaId, m.id)
    }
}

/** Lo que una persona decide a mano sobre una entrada de la conjunta. Gana a cualquier regla. */
enum class AsignacionManual(val id: String, val persona: Persona?) {
    P1("p1", Persona.P1),
    P2("p2", Persona.P2),

    /** No es una aportación de nadie (un abono, un pago de un amigo…). */
    NO_ES("no", null);

    companion object {
        fun deId(id: String): AsignacionManual? = entries.firstOrNull { it.id == id }
        fun de(persona: Persona): AsignacionManual = if (persona == Persona.P1) P1 else P2
    }
}

/**
 * Lo que hace falta para reconocer de quién es cada aportación: los nombres de las dos personas, las palabras propias
 * de cada una (el texto con el que suelen llegar sus transferencias) y lo asignado a mano.
 */
data class ReglasPareja(
    val nombres: Map<Persona, String>,
    val palabras: Map<Persona, List<String>> = emptyMap(),
    val asignaciones: Map<ClaveMovimiento, AsignacionManual> = emptyMap(),
) {
    /** El nombre y las palabras propias de [persona], como se comparan con el texto del banco. Sin vacías ni repetidas. */
    fun pistasDe(persona: Persona): List<String> =
        (listOfNotNull(nombres[persona]) + palabras[persona].orEmpty())
            .map(Texto::normalizar)
            .filter { it.isNotEmpty() }
            .distinct()
}

/** Por qué una aportación es de quien es, o por qué no se sabe. */
enum class Pista {
    /** Asignada a mano en la app. */
    MANUAL,

    /** Es la entrada de un traspaso que sale de una cuenta de esa persona. */
    TRASPASO,

    /** El texto lleva su nombre o una de sus palabras. */
    TEXTO,

    /** Sin identificar: el texto no lleva nada de ninguna de las dos personas. */
    NINGUNA,

    /** Sin identificar: el texto lleva algo de las dos personas. */
    LAS_DOS,
}

/** Una entrada de dinero en la cuenta conjunta que cuenta como aportación. [persona] es null si está sin identificar. */
data class Aportacion(val movimiento: Movimiento, val persona: Persona?, val pista: Pista) {
    val importe: Dinero get() = movimiento.importe
    val clave: ClaveMovimiento get() = ClaveMovimiento.de(movimiento)
}

/** Por qué una entrada de la conjunta no cuenta como aportación. */
enum class MotivoAparte {
    /** Alguien ha dicho en la app que no es una aportación. */
    MANUAL,

    /** Intereses de la cuenta. */
    INTERESES,

    /** Una devolución o el abono de un comercio. */
    DEVOLUCION,

    /** Dinero que viene de otra cuenta conjunta: no lo pone nadie. */
    ENTRE_CONJUNTAS,
}

/** Una entrada de dinero en la cuenta conjunta que no es una aportación. */
data class EntradaAparte(val movimiento: Movimiento, val motivo: MotivoAparte) {
    val clave: ClaveMovimiento get() = ClaveMovimiento.de(movimiento)
}

/** Todas las entradas de las cuentas conjuntas, separadas en las que son aportaciones y las que no. */
data class EntradasConjunta(val aportaciones: List<Aportacion>, val aparte: List<EntradaAparte>) {
    companion object {
        val VACIAS = EntradasConjunta(emptyList(), emptyList())
    }
}

object Aportaciones {

    /**
     * Categorías con las que una entrada puede ser una aportación: las de ingreso que no son intereses, un traspaso,
     * un ingreso en efectivo y las que no tienen categoría. Con cualquier otra (supermercado, compras, impuestos…) la
     * entrada es el abono de un comercio o de un organismo: una devolución.
     */
    private val CATEGORIAS_DE_APORTACION = setOf(
        Categoria.NOMINA,
        Categoria.BIZUM,
        Categoria.EFECTIVO,
        Categoria.TRASPASO,
        Categoria.OTROS_INGRESOS,
    )

    /**
     * Trozos de palabra que delatan una devolución en el texto del banco, ya sin tildes ni mayúsculas. Van sin el
     * final para que valgan en singular y en plural (`devolucion`, `devoluciones`).
     */
    val TEXTOS_DE_DEVOLUCION = listOf("devoluc", "reembols", "refund", "anulacion", "retroces", "bonificac", "cashback")

    fun hayConjunta(cuentas: List<Cuenta>): Boolean = cuentas.any { it.titular == Titular.CONJUNTA }

    /**
     * Clasifica cada entrada de dinero de las cuentas de titular conjunta que hay en [movimientos]. Para reconocer los
     * traspasos, [movimientos] tiene que llevar también las salidas de las cuentas personales. El resultado va del
     * movimiento más reciente al más antiguo.
     *
     * Para cada entrada gana lo primero que encaja:
     * 1. lo asignado a mano ([ReglasPareja.asignaciones]);
     * 2. si es la entrada de un traspaso emparejado: de la persona de cuya cuenta sale; si sale de otra conjunta, no es
     *    una aportación;
     * 3. lo que no es aportación: intereses, y devoluciones y abonos de comercios (por categoría o por texto);
     * 4. el texto (descripción y contraparte): si lleva el nombre o una palabra de una sola persona, es suya; si lleva
     *    algo de las dos o de ninguna, queda sin identificar.
     */
    fun clasificar(movimientos: List<Movimiento>, cuentas: List<Cuenta>, reglas: ReglasPareja): EntradasConjunta {
        val titulares = cuentas.associate { it.id to it.titular }
        if (titulares.values.none { it == Titular.CONJUNTA }) return EntradasConjunta.VACIAS

        val salidasPorPar = HashMap<String, Movimiento>()
        movimientos.forEach { m -> if (m.parId != null && m.importe.centimos < 0) salidasPorPar[m.parId] = m }
        val pistas = Persona.entries.associateWith(reglas::pistasDe)

        val aportaciones = ArrayList<Aportacion>()
        val aparte = ArrayList<EntradaAparte>()
        movimientos
            .filter { it.importe.centimos > 0 && titulares[it.cuentaId] == Titular.CONJUNTA }
            .sortedWith(compareByDescending<Movimiento> { it.fecha }.thenBy { it.cuentaId }.thenBy { it.id })
            .forEach { m ->
                when (val r = decidir(m, titulares, salidasPorPar, pistas, reglas)) {
                    is Decision.Es -> aportaciones += Aportacion(m, r.persona, r.pista)
                    is Decision.NoEs -> aparte += EntradaAparte(m, r.motivo)
                }
            }
        return EntradasConjunta(aportaciones, aparte)
    }

    private sealed interface Decision {
        data class Es(val persona: Persona?, val pista: Pista) : Decision
        data class NoEs(val motivo: MotivoAparte) : Decision
    }

    private fun decidir(
        m: Movimiento,
        titulares: Map<String, Titular>,
        salidasPorPar: Map<String, Movimiento>,
        pistas: Map<Persona, List<String>>,
        reglas: ReglasPareja,
    ): Decision {
        when (val manual = reglas.asignaciones[ClaveMovimiento.de(m)]) {
            null -> Unit
            AsignacionManual.NO_ES -> return Decision.NoEs(MotivoAparte.MANUAL)
            else -> return Decision.Es(manual.persona, Pista.MANUAL)
        }

        // La otra pata del traspaso. Si no está (su cuenta ya no existe o quedó fuera de lo leído), se sigue por el texto.
        when (m.parId?.let(salidasPorPar::get)?.let { titulares[it.cuentaId] }) {
            Titular.P1 -> return Decision.Es(Persona.P1, Pista.TRASPASO)
            Titular.P2 -> return Decision.Es(Persona.P2, Pista.TRASPASO)
            Titular.CONJUNTA -> return Decision.NoEs(MotivoAparte.ENTRE_CONJUNTAS)
            null -> Unit
        }

        val texto = Texto.normalizar(listOfNotNull(m.descripcion, m.contraparte).joinToString(" "))
        if (m.categoria == Categoria.INTERESES) return Decision.NoEs(MotivoAparte.INTERESES)
        if (m.categoria != null && m.categoria !in CATEGORIAS_DE_APORTACION) return Decision.NoEs(MotivoAparte.DEVOLUCION)
        if (TEXTOS_DE_DEVOLUCION.any { texto.contains(it) }) return Decision.NoEs(MotivoAparte.DEVOLUCION)

        return porTexto(texto, pistas)
    }

    /**
     * De quién habla [texto] (ya normalizado). Las pistas cuentan solo como palabra completa: `ana` no está en
     * `mariana` ni `luis` en `luisa`. Si la pista de una persona aparece dentro de una más larga de la otra (`ana`
     * dentro de `ana maria`), ahí manda la larga.
     */
    private fun porTexto(texto: String, pistas: Map<Persona, List<String>>): Decision.Es {
        val apariciones = pistas.mapValues { (_, suyas) -> suyas.flatMap { apariciones(texto, it) } }
        fun encaja(persona: Persona): Boolean {
            val deLaOtra = apariciones.getValue(persona.otra)
            return apariciones.getValue(persona).any { r ->
                deLaOtra.none { o -> o != r && o.first <= r.first && o.last >= r.last }
            }
        }
        val p1 = encaja(Persona.P1)
        val p2 = encaja(Persona.P2)
        return when {
            p1 && p2 -> Decision.Es(null, Pista.LAS_DOS)
            p1 -> Decision.Es(Persona.P1, Pista.TEXTO)
            p2 -> Decision.Es(Persona.P2, Pista.TEXTO)
            else -> Decision.Es(null, Pista.NINGUNA)
        }
    }

    /** Dónde está [palabra] en [texto] como palabra completa, con la misma regla que [Texto.contiene]. */
    private fun apariciones(texto: String, palabra: String): List<IntRange> {
        if (palabra.isEmpty()) return emptyList()
        val lista = ArrayList<IntRange>()
        var desde = 0
        while (true) {
            val inicio = texto.indexOf(palabra, desde)
            if (inicio < 0) return lista
            val fin = inicio + palabra.length
            val libreAntes = inicio == 0 || !texto[inicio - 1].isLetterOrDigit()
            val libreDespues = fin == texto.length || !texto[fin].isLetterOrDigit()
            if (libreAntes && libreDespues) lista += inicio until fin
            desde = inicio + 1
        }
    }
}
