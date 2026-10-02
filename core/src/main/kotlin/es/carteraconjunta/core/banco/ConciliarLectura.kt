package es.carteraconjunta.core.banco

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Movimiento
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** Fechas, las dos incluidas, entre las que una lectura completa manda sobre lo guardado. */
data class VentanaBajas(val desde: LocalDate, val hasta: LocalDate) {
    operator fun contains(fecha: LocalDate) = !fecha.isBefore(desde) && !fecha.isAfter(hasta)
}

/**
 * Qué hacer con los movimientos guardados que el banco ya no devuelve al releer una ventana.
 *
 * Un movimiento sin `entry_reference` se identifica por un hash de su fecha, importe, descripción y contraparte
 * ([NormalizarMovimientos.idPorHash]). Si el banco corrige uno de esos datos, el movimiento vuelve con otro
 * identificador y el antiguo se quedaría guardado para siempre, duplicado. Por eso, tras una lectura completa, los
 * guardados con identificador de hash de la ventana releída que ya no llegan se dan de baja. Si uno de ellos era la
 * versión anterior de un movimiento nuevo, el nuevo es su heredero: se queda con la categoría que se le puso a mano.
 *
 * Es una función pura y no depende del orden de las listas: los dos móviles llegan a lo mismo con los mismos datos.
 */
object ConciliarLectura {

    /**
     * Los primeros días de la ventana no se tocan: un banco que filtre por otra fecha (la de valor o la de la
     * operación) puede no devolver un movimiento cuya fecha de contabilización sí cae dentro.
     */
    const val MARGEN_DIAS = 3L

    /** Lo más que un banco mueve la fecha de un movimiento al corregirlo. */
    const val DIAS_CORRECCION = 5L

    /** Prefijo de los identificadores por hash. Los de `entry_reference` (`er:`) no cambian y nunca se dan de baja. */
    const val PREFIJO_HASH = "h:"

    /** Lo que hace falta saber de un movimiento ya guardado. */
    data class Guardado(
        val id: String,
        val fecha: LocalDate,
        val importe: Dinero,
        val descripcion: String,
        val contraparte: String?,
    )

    data class Resultado(
        /** Identificadores guardados que hay que dar de baja. */
        val bajas: List<String>,
        /** Identificador de un movimiento nuevo → el del guardado al que sustituye. */
        val herederos: Map<String, String>,
    ) {
        companion object {
            val NADA = Resultado(emptyList(), emptyMap())
        }
    }

    /**
     * Ventana en la que se dan bajas tras leer del banco de [desde] a [hasta], o null si no toca dar ninguna:
     * la lectura no fue completa, no tenía fechas (el historial) o no trajo ningún movimiento. Una respuesta vacía
     * es más fácil que sea un fallo del banco que la desaparición de todo lo que había.
     *
     * La ventana tampoco empieza más de [DIAS_CORRECCION] días antes del movimiento más antiguo que ha devuelto el
     * banco ([fechasLeidas]): si el banco da menos días de los pedidos sin avisar, lo anterior no ha desaparecido,
     * solo no se ha leído.
     */
    fun ventana(desde: LocalDate?, hasta: LocalDate?, completa: Boolean, fechasLeidas: Collection<LocalDate>): VentanaBajas? {
        if (!completa || desde == null || hasta == null || fechasLeidas.isEmpty()) return null
        val porMargen = desde.plusDays(MARGEN_DIAS)
        val porLoLeido = fechasLeidas.min().minusDays(DIAS_CORRECCION)
        val primero = if (porLoLeido.isAfter(porMargen)) porLoLeido else porMargen
        return if (primero.isAfter(hasta)) null else VentanaBajas(primero, hasta)
    }

    /**
     * @param guardados movimientos vivos de la cuenta que vinieron del banco. Solo cuentan los de identificador de
     *   hash con fecha dentro de [ventana]; el resto se ignora.
     * @param leidos lo que ha devuelto el banco en esta lectura.
     * @param nuevos identificadores de [leidos] que no estaban guardados (ni vivos ni dados de baja).
     */
    fun conciliar(
        guardados: Collection<Guardado>,
        leidos: Collection<Movimiento>,
        nuevos: Set<String>,
        ventana: VentanaBajas,
    ): Resultado {
        val llegados = leidos.mapTo(HashSet()) { it.id }
        val bajas = guardados
            .filter { it.id.startsWith(PREFIJO_HASH) && it.fecha in ventana && it.id !in llegados }
            .distinctBy { it.id }
            .sortedWith(compareBy({ it.fecha }, { it.id }))
        if (bajas.isEmpty()) return Resultado.NADA

        val libres = leidos.filter { it.id in nuevos }.distinctBy { it.id }
            .sortedWith(compareBy({ it.fecha }, { it.id }))
            .toMutableList()
        val herederos = LinkedHashMap<String, String>()
        val sinHeredero = mutableListOf<Guardado>()

        // 1. La fecha corregida: mismo importe y mismo texto, a pocos días. Gana el más cercano.
        for (baja in bajas) {
            val heredero = libres
                .filter { it.importe == baja.importe && mismoTexto(baja, it) && dias(baja.fecha, it.fecha) <= DIAS_CORRECCION }
                .minWithOrNull(compareBy({ dias(baja.fecha, it.fecha) }, { it.fecha }, { it.id }))
            if (heredero == null) {
                sinHeredero += baja
            } else {
                libres -= heredero
                herederos[heredero.id] = baja.id
            }
        }
        // 2. El texto corregido: mismo día y mismo importe, solo si no hay duda (uno que se va y uno que llega).
        for ((clave, delDia) in sinHeredero.groupBy { it.fecha to it.importe }) {
            val candidatos = libres.filter { it.fecha == clave.first && it.importe == clave.second }
            if (delDia.size == 1 && candidatos.size == 1) {
                libres -= candidatos.single()
                herederos[candidatos.single().id] = delDia.single().id
            }
        }
        return Resultado(bajas.map { it.id }, herederos)
    }

    /**
     * El texto que da el banco es el mismo que el guardado. Un texto vacío del banco no dice nada (Trade Republic
     * no da concepto y el guardado puede venir del CSV): entonces basta con el importe y la fecha.
     */
    private fun mismoTexto(guardado: Guardado, leido: Movimiento): Boolean =
        (leido.descripcion.isBlank() || leido.descripcion == guardado.descripcion) &&
            (leido.contraparte.isNullOrBlank() || leido.contraparte == guardado.contraparte)

    private fun dias(a: LocalDate, b: LocalDate): Long = abs(ChronoUnit.DAYS.between(a, b))
}
