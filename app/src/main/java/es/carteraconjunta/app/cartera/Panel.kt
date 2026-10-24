package es.carteraconjunta.app.cartera

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.inversiones.Cifras
import es.carteraconjunta.core.inversiones.FotoDiaria
import es.carteraconjunta.core.inversiones.HistoricoPrecios
import es.carteraconjunta.core.inversiones.Mercado
import es.carteraconjunta.core.inversiones.MercadoDePeriodo
import es.carteraconjunta.core.inversiones.PeriodoMercado
import es.carteraconjunta.core.inversiones.RentabilidadCartera
import es.carteraconjunta.core.inversiones.Tir
import es.carteraconjunta.core.inversiones.Valoracion
import es.carteraconjunta.core.inversiones.ValoracionEtf
import es.carteraconjunta.core.inversiones.ValoracionTotal
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Foto
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.precios.AntiguedadPrecio
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate

/*
 * Lógica de presentación del panel y de la cartera, en funciones puras para probarla con JUnit.
 * Los importes siguen en Dinero y los precios en BigDecimal; solo el gráfico pasa a fracciones de pantalla.
 */

/** Lo que el panel necesita leer de la base de datos. */
data class DatosPanel(
    val partida: List<Participaciones> = emptyList(),
    val compras: List<Compra> = emptyList(),
    val precios: List<Precio> = emptyList(),
    val cuentas: List<Cuenta> = emptyList(),
    val fotos: List<Foto> = emptyList(),
    val nombres: Map<String, String> = emptyMap(),
    /** Los cuadres con Trade Republic: las participaciones de verdad de cada persona en cada ETF un día. */
    val cuadres: List<Cuadre> = emptyList(),
)

/** Una fila por ETF en el panel. */
data class FilaEtf(
    val isin: String,
    val nombre: String,
    val participaciones: BigDecimal,
    val valor: Dinero,
    val invertido: Dinero,
    val ganancia: Dinero,
    val rentabilidad: BigDecimal?,
    val sinPrecio: Boolean,
    /** Va con un cierre anterior al día de la valoración: lleva más de una semana sin precio (ver [ValoracionTotal.atrasados]). */
    val precioAtrasado: Boolean = false,
    /** El día del cuadre con Trade Republic que manda en la posición; null si aún manda la partida. */
    val cuadre: LocalDate? = null,
    /**
     * Hay compras deducidas desde el último dato real (la partida o el último cuadre): cuentan con el cierre de su día y
     * cuadrar con Trade Republic las deja exactas. No se enseña como marca: solo decide si se ofrece cuadrar.
     */
    val conCompras: Boolean = false,
)

data class CifrasPanel(
    val patrimonio: Dinero,
    val efectivo: Dinero,
    val valor: Dinero,
    val invertido: Dinero,
    val ganancia: Dinero,
    val rentabilidad: BigDecimal?,
    val etfs: List<FilaEtf>,
    /** Compras sin ETF asignado de la vista: cuentan a coste. */
    val sinAsignar: Dinero,
    val conCartera: Boolean,
    /**
     * Día de los cierres con los que se valora la cartera, el mismo para todos los ETF y todas las vistas (ver
     * [ValoracionTotal.fechaPrecios]). null en la conjunta, que no tiene cartera, o si no hay ningún precio.
     */
    val fechaPrecios: LocalDate? = null,
    /** ISIN de los ETF de la vista con el precio atrasado, para que la pantalla pueda avisar. */
    val preciosAtrasados: List<String> = emptyList(),
    /**
     * Lo ganado (o perdido, en negativo) al vender: lo cobrado menos el coste medio de lo vendido ([Cifras.realizada]).
     * [ganancia] es la de lo que queda; las dos juntas, la ganancia total.
     */
    val realizada: Dinero = Dinero.CERO,
)

object Panel {

    /**
     * La cartera el día [hoy], con todo lo que se sabe: la partida, los cuadres con Trade Republic, las compras deducidas
     * de las salidas de Trade Republic y lo invertido que aún no tiene ETF, a su importe. Solo depende de las tablas que
     * viajan entre los móviles y de [hoy]: con los mismos datos, los dos móviles dan lo mismo al céntimo.
     */
    fun valorar(datos: DatosPanel, hoy: LocalDate): ValoracionTotal =
        Valoracion.valorar(hoy, datos.partida, datos.compras, HistoricoPrecios(datos.precios), datos.cuadres)

    /** Cifras de una vista: patrimonio = cartera de la vista + saldos de sus cuentas. */
    fun cifras(valoracion: ValoracionTotal, cuentas: List<Cuenta>, vista: Vista, nombres: Map<String, String>): CifrasPanel {
        val cartera: Cifras = valoracion.vista(vista)
        val etfs: List<ValoracionEtf> = when (vista) {
            Vista.P1 -> valoracion.p1.etfs
            Vista.P2 -> valoracion.p2.etfs
            Vista.CONJUNTA -> emptyList()
            Vista.TOTAL -> valoracion.etfs
        }
        val sinAsignar = when (vista) {
            Vista.P1 -> valoracion.p1.sinAsignar
            Vista.P2 -> valoracion.p2.sinAsignar
            Vista.CONJUNTA -> Dinero.CERO
            Vista.TOTAL -> valoracion.sinAsignar
        }
        val patrimonio = Totales.patrimonio(cuentas, vista, cartera.valor)
        val filas = etfs.filter { it.participaciones.signum() != 0 || it.invertido != Dinero.CERO }.map { e ->
            FilaEtf(
                e.isin, nombres[e.isin] ?: e.isin, e.participaciones, e.valor, e.invertido, e.ganancia,
                e.rentabilidad, e.sinPrecio, e.isin in valoracion.atrasados, e.cuadre, conCompras = e.estimada,
            )
        }
        return CifrasPanel(
            patrimonio = patrimonio,
            efectivo = patrimonio - cartera.valor,
            valor = cartera.valor,
            invertido = cartera.invertido,
            ganancia = cartera.ganancia,
            rentabilidad = cartera.rentabilidad,
            etfs = filas,
            sinAsignar = sinAsignar,
            conCartera = vista != Vista.CONJUNTA,
            fechaPrecios = valoracion.fechaPrecios.takeIf { vista != Vista.CONJUNTA },
            preciosAtrasados = filas.filter { it.precioAtrasado }.map { it.isin },
            realizada = cartera.realizada,
        )
    }

    /**
     * Rentabilidad de la cartera de la vista contando cuándo entró cada euro (ver [Tir]). null en la vista conjunta,
     * que no tiene cartera, y cuando no hay base para calcularla.
     */
    fun rentabilidadAnual(datos: DatosPanel, valoracion: ValoracionTotal, vista: Vista, hoy: LocalDate): RentabilidadCartera? {
        val personas = when (vista) {
            Vista.P1 -> setOf(Persona.P1)
            Vista.P2 -> setOf(Persona.P2)
            Vista.TOTAL -> setOf(Persona.P1, Persona.P2)
            Vista.CONJUNTA -> return null
        }
        val aportaciones = Tir.aportaciones(personas, datos.partida, datos.compras, HistoricoPrecios(datos.precios), hoy) ?: return null
        return Tir.calcular(aportaciones, valoracion.vista(vista).valor, hoy)
    }

    /**
     * Cómo le ha ido la bolsa a la cartera de la vista en cada periodo que se puede contar ([Mercado]), hasta el día
     * de los cierres de la [valoracion]. Vacío en la conjunta, que no tiene cartera, o si no hay precios.
     */
    fun mercado(datos: DatosPanel, valoracion: ValoracionTotal, vista: Vista, precios: HistoricoPrecios): Map<PeriodoMercado, MercadoDePeriodo> {
        val personas = when (vista) {
            Vista.P1 -> setOf(Persona.P1)
            Vista.P2 -> setOf(Persona.P2)
            Vista.TOTAL -> setOf(Persona.P1, Persona.P2)
            Vista.CONJUNTA -> return emptyMap()
        }
        val hasta = valoracion.fechaPrecios ?: return emptyMap()
        return Mercado.calcular(personas, datos.partida, datos.compras, datos.cuadres, precios, hasta)
    }

    /** Valor de la cartera de la vista en cada foto. La conjunta no tiene cartera: serie vacía. */
    fun serie(fotos: List<Foto>, vista: Vista): List<Pair<LocalDate, Dinero>> = fotos.sortedBy { it.fecha }.mapNotNull { f ->
        when (vista) {
            Vista.P1 -> f.fecha to f.valorP1
            Vista.P2 -> f.fecha to f.valorP2
            Vista.TOTAL -> f.fecha to f.valorCartera
            Vista.CONJUNTA -> null
        }
    }

    /**
     * Puntos del gráfico en fracciones de 0 a 1 (x: tiempo, y: valor, 0 abajo). Con un solo punto o todos los valores
     * iguales, la línea queda en el centro.
     */
    fun puntos(serie: List<Pair<LocalDate, Dinero>>): List<Pair<Float, Float>> {
        if (serie.isEmpty()) return emptyList()
        val x0 = serie.first().first.toEpochDay()
        val dias = (serie.last().first.toEpochDay() - x0).coerceAtLeast(1)
        val minimo = serie.minOf { it.second.centimos }
        val rango = serie.maxOf { it.second.centimos } - minimo
        return serie.map { (fecha, valor) ->
            val x = if (serie.size == 1) 0.5f else (fecha.toEpochDay() - x0).toFloat() / dias
            val y = if (rango == 0L) 0.5f else (valor.centimos - minimo).toFloat() / rango
            x to y
        }
    }

    /** `+1,23 %`, `-0,50 %` o `—` si no hay nada invertido. */
    fun porcentaje(valor: BigDecimal?): String {
        if (valor == null) return "—"
        val signo = if (valor.signum() > 0) "+" else ""
        return signo + valor.setScale(2, RoundingMode.HALF_UP).toPlainString().replace('.', ',') + "\u00A0%"
    }

    /** Ganancia con signo explícito: `+12,30 €`. */
    fun conSigno(d: Dinero): String = (if (d.centimos > 0) "+" else "") + d.formatear()

    /**
     * Foto del día de [instante] con los datos actuales, como la valoración del panel. La fecha es la de Madrid en ese instante ([FotoDiaria.hacer]): quien pide la foto no puede equivocarse de día.
     */
    fun foto(datos: DatosPanel, instante: Instant): Foto =
        FotoDiaria.hacer(instante, datos.partida, datos.compras, HistoricoPrecios(datos.precios), datos.cuentas, datos.cuadres)
}

/** Último precio de un ETF y si está antiguo (más de [MAX_DIAS_RETRASO] días de negociación sin cierre). */
data class EstadoPrecio(val ultimo: Precio?, val antiguo: Boolean)

object EstadoPrecios {
    const val MAX_DIAS_RETRASO = 3

    fun de(isins: List<String>, precios: List<Precio>, ahora: Instant): Map<String, EstadoPrecio> {
        val ultimos = precios.groupBy { it.isin }.mapValues { (_, l) -> l.maxBy { it.fecha } }
        return isins.associateWith { isin ->
            val ultimo = ultimos[isin]
            EstadoPrecio(ultimo, AntiguedadPrecio.esAntiguo(ultimo?.fecha, ahora, MAX_DIAS_RETRASO))
        }
    }
}
