package es.carteraconjunta.core.inicio

import es.carteraconjunta.core.pantallas.Disposicion
import es.carteraconjunta.core.pantallas.SeccionPantalla

/** Las tarjetas de la pestaña Inicio, en su orden de fábrica. El [id] es lo que se guarda: no se cambia. */
enum class TarjetaInicio(override val id: String) : SeccionPantalla {
    PATRIMONIO("patrimonio"),
    MERCADO("mercado"),
    DESTACADOS("destacados"),
    ESTE_MES("este_mes"),
    PROXIMOS("proximos"),
    CUENTAS("cuentas"),
    CONJUNTA("conjunta"),
    OBJETIVOS("objetivos"),

    /** «Vuestro colchón»: los meses cubiertos, lo que cuesta vivir un mes y lo que toca apartar para los anuales. */
    COLCHON("colchon"),
    EVOLUCION("evolucion"),
    REPARTO("reparto"),
    GANANCIA("ganancia"),
    DETALLE("detalle"),
}

/**
 * Qué tarjetas salen en Inicio y en qué orden. Es un gusto de cada persona: se guarda en su móvil y no viaja al otro.
 *
 * [orden] lleva siempre todas las tarjetas, una vez cada una; las de [ocultas] no se pintan pero conservan su sitio,
 * para que al volver a mostrarlas salgan donde estaban.
 *
 * Es la [Disposicion] de Inicio, la primera pantalla que se personalizó: se queda con su forma y su texto guardado
 * (`patrimonio,-este_mes,…`, en la preferencia de siempre) y hace lo mismo que la de cualquier otra pantalla.
 */
data class DisposicionInicio(val orden: List<TarjetaInicio>, val ocultas: Set<TarjetaInicio>) {

    init {
        require(orden.size == TarjetaInicio.entries.size && orden.toSet().size == orden.size) {
            "El orden tiene que llevar cada tarjeta una vez"
        }
    }

    /** La misma, como la de cualquier pantalla. */
    val general: Disposicion<TarjetaInicio> get() = Disposicion(TarjetaInicio.entries, orden, ocultas)

    /** Las que se pintan, en su orden. */
    val visibles: List<TarjetaInicio> get() = general.visibles

    fun estaVisible(tarjeta: TarjetaInicio): Boolean = general.estaVisible(tarjeta)

    fun mostrar(tarjeta: TarjetaInicio, visible: Boolean): DisposicionInicio = de(general.mostrar(tarjeta, visible))

    fun puedeSubir(tarjeta: TarjetaInicio): Boolean = general.puedeSubir(tarjeta)

    fun puedeBajar(tarjeta: TarjetaInicio): Boolean = general.puedeBajar(tarjeta)

    /** Un puesto más arriba; si ya es la primera, no cambia nada. */
    fun subir(tarjeta: TarjetaInicio): DisposicionInicio = de(general.subir(tarjeta))

    /** Un puesto más abajo; si ya es la última, no cambia nada. */
    fun bajar(tarjeta: TarjetaInicio): DisposicionInicio = de(general.bajar(tarjeta))

    /** Los ids en orden, separados por comas; una tarjeta oculta lleva un guion delante: `patrimonio,-este_mes,…`. */
    fun aTexto(): String = general.aTexto()

    companion object {
        val POR_DEFECTO = DisposicionInicio(TarjetaInicio.entries, emptySet())

        fun de(disposicion: Disposicion<TarjetaInicio>): DisposicionInicio = DisposicionInicio(disposicion.orden, disposicion.ocultas)

        /**
         * Lo guardado con [aTexto]. Nunca falla: un id que ya no existe se salta, uno repetido cuenta la primera vez y
         * una tarjeta que no estaba (la app la añadió después) entra visible detrás de la que la precede de fábrica.
         */
        fun deTexto(texto: String?): DisposicionInicio = de(Disposicion.deTexto(TarjetaInicio.entries, texto))
    }
}
