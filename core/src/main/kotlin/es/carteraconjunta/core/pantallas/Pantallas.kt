package es.carteraconjunta.core.pantallas

import es.carteraconjunta.core.inicio.TarjetaInicio

/*
 * Las pantallas que cada persona ordena a su gusto y sus secciones, en el orden de fábrica. El id de cada sección es lo
 * que se guarda en el móvil: no se cambia nunca. Una sección nueva se añade en su sitio de la lista y entra visible
 * detrás de la que la precede (ver `Disposicion.deTexto`).
 */

/** La pestaña Movimientos, debajo del selector de vista. El mes va en la cabecera. */
enum class SeccionMovimientos(override val id: String, override val ocultable: Boolean = true) : SeccionPantalla {
    /** El mes en una frase y en qué se ha ido, en una tira. */
    RESUMEN("resumen"),

    /** Los accesos al análisis, las etiquetas y las palabras clave. */
    ACCESOS("accesos"),

    /** Lo que la app no ha sabido clasificar. Solo sale si hay algo. */
    POR_REVISAR("por_revisar"),

    /** Los movimientos del mes, por día: son la pestaña, así que no se ocultan. */
    LISTA("lista", ocultable = false),
}

/** El análisis del mes (dentro de Movimientos), debajo del título y del selector de vista. */
enum class SeccionAnalisis(override val id: String) : SeccionPantalla {
    /** El mes en una frase, su dibujo frente a lo habitual y sus cifras. */
    RESUMEN("resumen"),

    /** Lo gastado en cada categoría, con su media. */
    CATEGORIAS("categorias"),
    PRESUPUESTOS("presupuestos"),
    COMERCIOS("comercios"),

    /** Los últimos 12 meses. */
    INGRESOS_Y_GASTOS("ingresos_y_gastos"),
    ANO("ano"),
}

/** La pestaña Cartera, debajo del selector de vista. */
enum class SeccionCartera(override val id: String, override val ocultable: Boolean = true) : SeccionPantalla {
    /** Lo que vale y lo que ha ganado, con su dibujo: lo primero, para que se vea sin desplazar aunque haya algo pendiente. */
    RESUMEN("resumen"),

    /**
     * Planes detectados, compras sin ETF y lo demás que espera una decisión, plegado en una línea debajo del resumen:
     * Inicio manda aquí a resolverlos, así que no se ocultan.
     */
    PENDIENTE("pendiente", ocultable = false),

    /** El aviso de cuadrar las participaciones con Trade Republic. Solo sale si hace falta. */
    CUADRE("cuadre"),
    ETF("etf"),
    MERCADO("mercado"),
    PROYECCION("proyeccion"),
    GESTION("gestion"),
}

/** La pantalla de un ETF, debajo de su nombre. Sus botones (precio a mano, editar, borrar) van siempre al final. */
enum class SeccionEtf(override val id: String) : SeccionPantalla {
    POSICION("posicion"),
    PRECIO("precio"),
    COMPRAS("compras"),
    PLANES("planes"),
    COSTE("coste"),
}

/** La pantalla de una cuenta, debajo de su nombre y de los avisos de su conexión, que van siempre arriba. */
enum class SeccionCuenta(override val id: String) : SeccionPantalla {
    SALDO("saldo"),
    MES("mes"),
    MOVIMIENTOS("movimientos"),
    CONEXION("conexion"),
    AJUSTES("ajustes"),
}

/** Una pantalla que se personaliza: su [id] (de él sale dónde se guarda) y sus secciones en el orden de fábrica. */
class PantallaPersonalizable<S : SeccionPantalla> private constructor(val id: String, val secciones: List<S>) {

    /** Lo guardado para esta pantalla, sin fallar nunca (ver [Disposicion.deTexto]). */
    fun deTexto(texto: String?): Disposicion<S> = Disposicion.deTexto(secciones, texto)

    val deFabrica: Disposicion<S> get() = Disposicion.deFabrica(secciones)

    override fun toString(): String = id

    companion object {
        val INICIO = PantallaPersonalizable("inicio", TarjetaInicio.entries)
        val MOVIMIENTOS = PantallaPersonalizable("movimientos", SeccionMovimientos.entries)
        val ANALISIS = PantallaPersonalizable("analisis", SeccionAnalisis.entries)
        val CARTERA = PantallaPersonalizable("cartera", SeccionCartera.entries)
        val ETF = PantallaPersonalizable("etf", SeccionEtf.entries)
        val CUENTA = PantallaPersonalizable("cuenta", SeccionCuenta.entries)

        /** Todas, en el orden en que se enseñan en Ajustes: las pestañas y después sus pantallas interiores. */
        val TODAS: List<PantallaPersonalizable<*>> = listOf(INICIO, MOVIMIENTOS, ANALISIS, CARTERA, ETF, CUENTA)

        fun deId(id: String): PantallaPersonalizable<*>? = TODAS.firstOrNull { it.id == id }
    }
}

/** La pestaña con la que se abre la app. Ajustes no: es a donde se va a cambiar algo, no a mirar. */
enum class PestanaEntrada(val id: String) {
    INICIO("inicio"),
    MOVIMIENTOS("movimientos"),
    CARTERA("cartera"),
    ;

    companion object {
        /** Lo guardado; sin nada, o con algo que esta versión no conoce, Inicio. */
        fun deId(id: String?): PestanaEntrada = entries.firstOrNull { it.id == id } ?: INICIO
    }
}
