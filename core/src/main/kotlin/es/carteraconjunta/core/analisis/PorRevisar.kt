package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Categorizador
import es.carteraconjunta.core.categorias.Concepto
import es.carteraconjunta.core.categorias.NombreComercio
import es.carteraconjunta.core.categorias.Texto
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.Vista
import java.time.LocalDate

/**
 * Un comercio que la app no ha sabido clasificar: sus movimientos de los últimos [PorRevisar.DIAS] días, lo que suman
 * y la palabra clave que se propone para la regla.
 */
data class GrupoPorRevisar(
    /** Lo que agrupa: el comercio sin números de operación ni fechas (ver [PorRevisar.comercio]). */
    val clave: String,
    /**
     * Lo que son ahora sus movimientos: otros gastos u otros ingresos o, en los de compras supuestas
     * ([PorRevisar.supuestos]), compras.
     */
    val categoria: Categoria,
    /** El texto del banco más repetido del grupo, tal cual; a igualdad, el más corto. */
    val nombre: String,
    /** Del más reciente al más antiguo. */
    val movimientos: List<Movimiento>,
    /** Lo que suman, en positivo. */
    val total: Dinero,
    /**
     * La palabra clave propuesta: está en el texto de los movimientos del grupo. Vacía si el texto no da para una (es
     * demasiado corto para servir de regla).
     */
    val palabra: String,
) {
    val cantidad: Int get() = movimientos.size
    val esGasto: Boolean get() = !categoria.esIngreso
}

/**
 * Todo lo que hay por revisar en una vista ([PorRevisar.revision]): los comercios que la app no ha sabido clasificar, las
 * salidas sin ningún concepto y las compras supuestas.
 */
data class Revision(
    /** Lo que quedó en otros gastos u otros ingresos sin saber de qué es ([PorRevisar.bandeja]). */
    val grupos: List<GrupoPorRevisar>,
    /** Las salidas sin ningún concepto ([PorRevisar.sinConcepto]), de la más reciente a la más antigua: todas. */
    val sinConcepto: List<Movimiento>,
    /** Las compras supuestas de comercios que vuelven o de importe alto ([PorRevisar.supuestos]). */
    val supuestos: List<GrupoPorRevisar>,
) {
    /** Cuántos movimientos hay por revisar, contando los de las tres partes. */
    val cantidad: Int = grupos.sumOf { it.cantidad } + sinConcepto.size + supuestos.sumOf { it.cantidad }

    /** Las salidas sin concepto que se enseñan: las [PorRevisar.MUESTRA_SIN_CONCEPTO] más recientes. */
    val sinConceptoALaVista: List<Movimiento> get() = sinConcepto.take(PorRevisar.MUESTRA_SIN_CONCEPTO)

    fun isEmpty(): Boolean = cantidad == 0
}

/**
 * La bandeja «Por revisar»: lo que quedó en otros gastos u otros ingresos porque ninguna regla lo reconoció, agrupado
 * por comercio; las salidas sin ningún concepto, una a una; y las compras supuestas, también por comercio. Sin efectos
 * secundarios.
 */
object PorRevisar {

    /** Cuántos días hacia atrás se mira, hoy incluido. */
    const val DIAS = 90L

    /** Palabras significativas, como mucho, de la palabra clave propuesta. */
    private const val PALABRAS = 2

    /** Largo máximo de una palabra clave (el de `category_rules`). */
    const val LARGO_MAXIMO = 40

    /** Lo más corto que puede ser un texto sin palabras para proponerlo entero como palabra clave. */
    private const val MINIMO_SIN_PALABRAS = 4

    /** Palabras de los bancos y de enlace que no dicen quién cobra. Las mismas que quita [Comercios.clave]. */
    private val RUIDO: Set<String> = Comercios.RUIDO

    /** Lo único que puede ir entre las dos palabras de una palabra clave: espacios, artículos y preposiciones. */
    private val ENLACES = setOf("de", "del", "el", "la", "los", "las", "y", "e", "en", "a")
    private val LETRAS = Regex("[a-z]+")
    private val ALGO = Regex("[a-z0-9]")

    /**
     * Cuántas salidas sin concepto se enseñan a la vez: las más recientes. Al decir de qué es una, sale la siguiente; sin
     * las notificaciones de Trade Republic serían todos sus pagos y la bandeja no se acabaría de leer.
     */
    const val MUESTRA_SIN_CONCEPTO = 5

    /** Cuántos comercios de compras supuestas, como mucho: los que más se repiten. */
    const val MAX_SUPUESTOS = 8

    /** Lo que tiene que sumar una compra supuesta suelta (de un comercio que no se repite) para salir. */
    val MINIMO_SUPUESTO_SUELTO: Dinero = Dinero(5_000)

    /** Primer día que entra en la bandeja. */
    fun desde(hoy: LocalDate): LocalDate = hoy.minusDays(DIAS - 1)

    /**
     * Si la app no ha sabido clasificarlo: otros gastos u otros ingresos puestos por la app (no a mano ni por una
     * regla) y con algún texto. Los movimientos de Trade Republic, que llegan sin texto, no entran: no hay comercio
     * que reconocer.
     */
    fun esPorRevisar(m: Movimiento): Boolean =
        (m.categoria == Categoria.OTROS_GASTOS || m.categoria == Categoria.OTROS_INGRESOS) &&
            m.origenCategoria == OrigenCategoria.AUTO &&
            ALGO.containsMatchIn(Texto.normalizar(textoCompleto(m)))

    /**
     * Lo que agrupa los movimientos de un mismo comercio: [Comercios.clave] (sin cifras, signos ni palabras de relleno,
     * las dos primeras palabras que quedan), para que el comercio sea el mismo aquí y en «Dónde más gastáis». Si no
     * queda ninguna letra (un texto que es solo un número), el texto entero normalizado.
     */
    fun comercio(m: Movimiento): String {
        val texto = Comercios.texto(m).ifBlank { textoCompleto(m) }
        return Comercios.clave(texto).ifEmpty { Texto.normalizar(texto) }
    }

    /**
     * Los grupos por revisar de la [vista] entre [desde] ([hoy] menos [DIAS] días) y [hoy], de mayor a menor importe;
     * a igual importe, por nombre. Los gastos y los ingresos de un mismo comercio van en grupos distintos.
     */
    fun bandeja(movimientos: List<Movimiento>, cuentas: List<Cuenta>, vista: Vista, hoy: LocalDate): List<GrupoPorRevisar> {
        val primero = desde(hoy)
        return agrupar(Totales.deLaVista(movimientos, cuentas, vista).filter { !it.fecha.isBefore(primero) && !it.fecha.isAfter(hoy) && esPorRevisar(it) })
    }

    /**
     * Todo lo que hay por revisar en la [vista] entre [desde] ([hoy] menos [DIAS] días) y [hoy]: [bandeja],
     * [sinConcepto] y [supuestos].
     */
    fun revision(movimientos: List<Movimiento>, cuentas: List<Cuenta>, vista: Vista, hoy: LocalDate): Revision {
        val primero = desde(hoy)
        val recientes = Totales.deLaVista(movimientos, cuentas, vista).filter { !it.fecha.isBefore(primero) && !it.fecha.isAfter(hoy) }
        return Revision(
            grupos = agrupar(recientes.filter(::esPorRevisar)),
            sinConcepto = recientes.filter(::esSinConcepto)
                .sortedWith(compareByDescending<Movimiento> { it.fecha }.thenBy { it.cuentaId }.thenBy { it.id }),
            supuestos = supuestos(recientes),
        )
    }

    /**
     * Si [m] es una salida sin ningún concepto que la app ha dejado en otros gastos: el banco no dice nada de ella
     * ([Concepto.de] es null). Pasa con Trade Republic cuando no hay notificación que ponga el concepto: un Bizum enviado
     * desde Trade Republic no deja ninguna. No hay comercio con el que hacer una regla: se dice de qué es cada una.
     */
    fun esSinConcepto(m: Movimiento): Boolean =
        m.importe.centimos < 0 && m.categoria == Categoria.OTROS_GASTOS && m.origenCategoria == OrigenCategoria.AUTO && Concepto.de(m) == null

    /**
     * Si [m] es una compra supuesta: un pago con tarjeta que está en compras solo porque nada reconoce su comercio (paso 5
     * bis de *Categorías*, [Categorizador.esPagoConTarjetaSinCategoria]). Puede ser de cualquier cosa: una regla con su
     * comercio lo pone en su sitio.
     */
    fun esSupuesto(m: Movimiento): Boolean =
        m.importe.centimos < 0 && m.categoria == Categoria.COMPRAS && m.origenCategoria == OrigenCategoria.AUTO && m.parId == null &&
            Categorizador.esPagoConTarjetaSinCategoria(m)

    /**
     * Las compras supuestas de [movimientos] ([esSupuesto]), agrupadas por comercio, solo las que merecen una regla: de
     * comercios con dos pagos o más, o de una que suma [MINIMO_SUPUESTO_SUELTO] o más. Las que más se repiten primero (a
     * igualdad, las que más suman), y como mucho [MAX_SUPUESTOS]: no inundan la bandeja. El comercio y la palabra
     * propuesta son los de [NombreComercio], que sabe quitar lo que pone el banco delante («PAGO MOVIL EN»).
     */
    fun supuestos(movimientos: List<Movimiento>): List<GrupoPorRevisar> =
        movimientos.filter(::esSupuesto)
            .groupBy { NombreComercio.de(it)?.palabra ?: comercio(it) }
            .map { (clave, grupo) -> grupo(clave, Categoria.COMPRAS, grupo, palabra = NombreComercio.de(grupo.first())?.palabra) }
            .filter { it.cantidad >= 2 || it.total >= MINIMO_SUPUESTO_SUELTO }
            .sortedWith(compareByDescending<GrupoPorRevisar> { it.cantidad }.thenByDescending { it.total }.thenBy { it.nombre })
            .take(MAX_SUPUESTOS)

    /** Los movimientos por revisar agrupados por comercio, de mayor a menor importe (ver [bandeja]). */
    private fun agrupar(movimientos: List<Movimiento>): List<GrupoPorRevisar> =
        movimientos.groupBy { comercio(it) to it.categoria!! }
            .map { (par, grupo) -> grupo(par.first, par.second, grupo) }
            .sortedWith(compareByDescending<GrupoPorRevisar> { it.total }.thenBy { it.nombre }.thenBy { it.categoria.ordinal })

    private fun grupo(clave: String, categoria: Categoria, movimientos: List<Movimiento>, palabra: String? = null): GrupoPorRevisar {
        val ordenados = movimientos.sortedWith(compareByDescending<Movimiento> { it.fecha }.thenBy { it.cuentaId }.thenBy { it.id })
        val total = ordenados.fold(Dinero.CERO) { suma, m -> suma + if (m.importe.esNegativo) -m.importe else m.importe }
        return GrupoPorRevisar(
            clave = clave,
            categoria = categoria,
            nombre = nombre(ordenados.map { Comercios.texto(it).ifBlank { textoCompleto(it).trim() } }),
            movimientos = ordenados,
            total = total,
            // Un texto sin palabras (solo un número) se propone entero: es lo que tienen en común los del grupo. Uno que solo
            // dice qué operación es («Transferencia Interna») no: esa palabra encajaría con cualquier transferencia.
            palabra = palabra ?: palabraPara(ordenados).ifEmpty {
                clave.take(LARGO_MAXIMO).trim().takeIf { it.length >= MINIMO_SIN_PALABRAS && !LETRAS.containsMatchIn(it) }.orEmpty()
            },
        )
    }

    /** El texto más repetido; a igualdad, el más corto (el que menos relleno lleva) y después por orden alfabético. */
    private fun nombre(textos: List<String>): String =
        textos.groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.length }.thenBy { it.key })
            .firstOrNull()?.key.orEmpty()

    /**
     * La palabra clave que se propone para unos movimientos del mismo comercio: de las que salen de sus textos, la que
     * está en más de ellos; a igualdad, la más larga (más concreta) y después por orden alfabético, para que no dependa
     * del orden de lectura. Vacía si de ningún texto sale una.
     */
    fun palabraPara(movimientos: List<Movimiento>): String {
        val textos = movimientos.map { Texto.normalizar(textoCompleto(it)) }
        return movimientos.flatMap { candidatas(Comercios.texto(it).ifBlank { textoCompleto(it) }) }.distinct()
            .sortedWith(
                compareByDescending<String> { palabra -> textos.count { it.contains(palabra) } }
                    .thenByDescending { it.length }
                    .thenBy { it },
            )
            .firstOrNull().orEmpty()
    }

    /**
     * La palabra clave que se propone para un texto del banco: el comercio, sin las palabras de relleno de delante ni
     * los números de operación, las fechas o la ciudad de detrás. Es un trozo seguido del texto normalizado, para que
     * la regla lo encuentre: `"COMPRA TARJ. 4821 FRUTERIA EL HUERTO 03/10"` → `"fruteria el huerto"`. Vacía si el texto
     * no tiene ninguna palabra que valga.
     */
    fun palabraPropuesta(texto: String): String = candidatas(texto).firstOrNull().orEmpty()

    /** De más a menos concreta: las dos primeras palabras del comercio si van seguidas, y la primera sola. */
    private fun candidatas(texto: String): List<String> {
        val normal = Texto.normalizar(texto)
        val palabras = LETRAS.findAll(normal).toList()
        val primera = palabras.indexOfFirst { significativa(it.value) }
        if (primera < 0) return emptyList()
        val inicio = palabras[primera].range.first
        var fin = palabras[primera].range.last
        var contadas = 1
        var i = primera + 1
        while (contadas < PALABRAS && i < palabras.size) {
            val palabra = palabras[i]
            // Entre una palabra y la siguiente solo puede haber espacios: una cifra o un signo cortan el comercio.
            if (normal.substring(palabras[i - 1].range.last + 1, palabra.range.first).isNotBlank()) break
            if (significativa(palabra.value)) {
                fin = palabra.range.last
                contadas++
            } else if (palabra.value !in ENLACES) {
                break
            }
            i++
        }
        val sola = normal.substring(inicio, palabras[primera].range.last + 1)
        val larga = normal.substring(inicio, fin + 1).takeIf { it.length <= LARGO_MAXIMO } ?: sola
        return listOf(larga, sola).map { it.take(LARGO_MAXIMO) }.distinct()
    }

    /** Una palabra que dice algo del comercio: no es de relleno ni una letra suelta. */
    private fun significativa(palabra: String): Boolean = palabra.length > 1 && palabra !in RUIDO && !Comercios.esTarjetaTapada(palabra)

    /** El texto sobre el que se comparan las reglas: la descripción más la contraparte. */
    private fun textoCompleto(m: Movimiento): String = listOfNotNull(m.descripcion, m.contraparte).joinToString(" ")
}
