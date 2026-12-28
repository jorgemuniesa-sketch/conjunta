package es.carteraconjunta.core.busqueda

import es.carteraconjunta.core.Decimales
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Texto
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.etiquetas.Anotacion
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.etiquetas.Etiquetas
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.suma
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/**
 * Búsqueda y filtros de movimientos. Sin efectos secundarios: recibe los movimientos y las cuentas y devuelve lo que
 * cumple el [Filtro], ordenado, con sus totales y agrupado por día.
 */
object Buscador {

    /**
     * Movimientos de cuentas conocidas que cumplen todo el [filtro]. El texto se parte en palabras y cada una tiene
     * que aparecer (sin tildes ni mayúsculas) en el concepto, la contraparte, la categoría, la nota o las etiquetas, o
     * ser el importe; una palabra que empieza por `#` solo se busca en las etiquetas. [anotaciones] son las notas y las
     * etiquetas de los movimientos.
     */
    fun filtrar(
        movimientos: List<Movimiento>,
        cuentas: List<Cuenta>,
        filtro: Filtro,
        hoy: LocalDate,
        anotaciones: Anotaciones = Anotaciones.NINGUNA,
    ): List<Movimiento> {
        val (desde, hasta) = filtro.fechas(hoy)
        val enVista = cuentas.filter { filtro.vista.incluye(it.titular) }.mapTo(HashSet()) { it.id }
        val palabras = palabras(filtro.texto)
        val (minimo, maximo) = limites(filtro.minimo, filtro.maximo)
        return movimientos.filter { m ->
            m.cuentaId in enVista &&
                (filtro.cuentas.isEmpty() || m.cuentaId in filtro.cuentas) &&
                (desde == null || !m.fecha.isBefore(desde)) &&
                (hasta == null || !m.fecha.isAfter(hasta)) &&
                (filtro.categorias.isEmpty() || categoriaEfectiva(m) in filtro.categorias) &&
                (filtro.etiquetas.isEmpty() || filtro.etiquetas.any { anotaciones.tiene(m, it) }) &&
                (filtro.tipos.isEmpty() || TipoMovimiento.de(m) in filtro.tipos) &&
                (minimo == null || absoluto(m) >= minimo.centimos) &&
                (maximo == null || absoluto(m) <= maximo.centimos) &&
                (palabras.isEmpty() || anotaciones.de(m).let { anotacion -> palabras.all { coincide(m, it, anotacion) } })
        }.ordenados(filtro.orden)
    }

    /** Ingresos, gastos e inversión de lo filtrado, como en *Totales* de docs/PLAN.md. */
    fun totales(movimientos: List<Movimiento>): TotalesFiltro {
        // Las mismas cuentas que *Totales*: lo devuelto resta del gasto de su categoría hasta dejarlo en cero, y lo que
        // sobra cuenta como ingreso de esa categoría, salvo el de Bizum, que resta de los gastos en total. Lo que vuelve
        // de la cartera no resta de lo invertido. Mes a mes, como el resumen del año y las etiquetas: lo que se devuelve en
        // diciembre resta de diciembre, no del gasto de noviembre.
        val porMes = movimientos.groupBy { YearMonth.from(it.fecha) }.values.map(Totales::sumar)
        return TotalesFiltro(porMes.map { it.ingresos }.suma(), porMes.map { it.gastos }.suma(), porMes.map { it.invertido }.suma(), movimientos.size)
    }

    /** Por fecha, un grupo por día en el orden de la lista; por importe, un único grupo sin fecha. */
    fun agrupar(movimientos: List<Movimiento>, orden: Orden): List<Grupo> = when {
        movimientos.isEmpty() -> emptyList()
        orden.porFecha -> movimientos.groupBy { it.fecha }.map { (fecha, delDia) -> Grupo(fecha, delDia) }
        else -> listOf(Grupo(null, movimientos))
    }

    /** La categoría con la que cuenta en los totales: sin categoría, «Otros ingresos» u «Otros gastos». */
    fun categoriaEfectiva(m: Movimiento): Categoria =
        m.categoria ?: if (m.importe.centimos > 0) Categoria.OTROS_INGRESOS else Categoria.OTROS_GASTOS

    fun palabras(texto: String): List<String> = Texto.normalizar(texto).split(' ').filter { it.isNotEmpty() }

    /**
     * Una palabra (ya normalizada, ver [palabras]) coincide si está en el concepto, la contraparte, el nombre de la
     * categoría, la nota o una etiqueta de la [anotacion], o si es el importe: `12,50` o `12.5` encuentran los
     * movimientos de 12,50 € (entren o salgan) y `12`, todos los de 12,xx €. Con `#` delante solo se busca en las
     * etiquetas: `#lisboa` encuentra la etiqueta `viaje-lisboa`, pero no el concepto `HOTEL LISBOA`.
     */
    fun coincide(m: Movimiento, palabra: String, anotacion: Anotacion? = null): Boolean {
        val etiquetas = anotacion?.etiquetas.orEmpty().map(Etiquetas::clave)
        if (palabra.startsWith('#')) {
            val buscada = palabra.trimStart('#')
            return buscada.isEmpty() || etiquetas.any { it.contains(buscada) }
        }
        val texto = Texto.normalizar(
            (listOfNotNull(m.descripcion, m.contraparte, m.categoria?.nombre, anotacion?.nota) + etiquetas).joinToString(" "),
        )
        return Texto.contiene(texto, palabra, completa = false) || esElImporte(m, palabra)
    }

    private fun esElImporte(m: Movimiento, palabra: String): Boolean {
        val valor = numero(palabra.removePrefix("-").removePrefix("+"))?.abs() ?: return false
        if (valor.scale() > 2) return false
        // Con más cifras de las que tiene ningún importe no es un importe (y convertirlo a céntimos daría un error).
        if (valor.precision() - valor.scale() > MAXIMO_CIFRAS) return false
        val centimos = absoluto(m)
        return if (valor.scale() <= 0) {
            centimos / 100 == valor.toBigInteger().toLong()
        } else {
            centimos == valor.movePointRight(2).setScale(0).longValueExact()
        }
    }

    private fun absoluto(m: Movimiento): Long = Math.absExact(m.importe.centimos)

    /** Si los dos límites están puestos al revés, se cambian. Se comparan sin signo. */
    private fun limites(minimo: Dinero?, maximo: Dinero?): Pair<Dinero?, Dinero?> {
        val a = minimo?.let { Dinero(Math.absExact(it.centimos)) }
        val b = maximo?.let { Dinero(Math.absExact(it.centimos)) }
        return if (a != null && b != null && a > b) b to a else a to b
    }

    private fun List<Movimiento>.ordenados(orden: Orden): List<Movimiento> {
        val desempate = compareBy<Movimiento>({ it.cuentaId }, { it.id })
        val porFecha = compareByDescending<Movimiento> { it.fecha }.then(desempate)
        return when (orden) {
            Orden.FECHA_RECIENTE -> sortedWith(porFecha)
            Orden.FECHA_ANTIGUA -> sortedWith(compareBy<Movimiento> { it.fecha }.then(desempate))
            Orden.IMPORTE_MAYOR -> sortedWith(compareByDescending<Movimiento> { absoluto(it) }.then(porFecha))
            Orden.IMPORTE_MENOR -> sortedWith(compareBy<Movimiento> { absoluto(it) }.then(porFecha))
        }
    }

    /** Céntimos de un importe escrito por el usuario (`12,50`, `1.234`); null si no es un número válido. */
    fun leerImporte(texto: String): Dinero? {
        val valor: BigDecimal = numero(texto)?.abs() ?: return null
        if (valor.precision() - valor.scale() > MAXIMO_CIFRAS) return null
        return runCatching { Dinero.deEuros(valor) }.getOrNull()
    }

    /**
     * El número que alguien escribe en el buscador. Un punto seguido de justo tres cifras es de miles, como se escribe
     * aquí: `1.000` son mil euros, no uno. En lo demás, las reglas de [Decimales.parsear] (`12.5` son doce y medio).
     */
    private fun numero(texto: String): BigDecimal? {
        val t = Decimales.sinEspacios(texto).replace("€", "")
        return if (MILES.matches(t)) BigDecimal(t.replace(".", "")) else Decimales.parsear(t)
    }

    private val MILES = Regex("-?\\d{1,3}\\.\\d{3}")

    /** Cifras enteras que admite un importe escrito: de sobra para cualquier cuenta y lejos del tope de un `Long`. */
    private const val MAXIMO_CIFRAS = 12
}
