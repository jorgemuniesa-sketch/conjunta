package es.carteraconjunta.app.escritorio

import es.carteraconjunta.app.cartera.DatosPanel
import es.carteraconjunta.app.cartera.Panel
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.analisis.PrevisionDelMes
import es.carteraconjunta.core.banco.CuentasParadas
import es.carteraconjunta.core.inversiones.HistoricoPrecios
import es.carteraconjunta.core.inversiones.Mercado
import es.carteraconjunta.core.inversiones.PeriodoMercado
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import java.time.LocalDate
import java.time.Instant
import java.time.YearMonth

/** Los tres widgets de la pantalla de inicio. */
internal enum class TipoWidget { ESTE_MES, CUENTAS, CARTERA }

/** Lo que enseña un widget: sus cifras o, si aún no hay nada, por qué. */
internal sealed interface ContenidoWidget {
    val tipo: TipoWidget

    data class EsteMes(val cifras: CifrasEsteMes) : ContenidoWidget {
        override val tipo: TipoWidget get() = TipoWidget.ESTE_MES
    }

    data class Cuentas(val cifras: CifrasCuentas) : ContenidoWidget {
        override val tipo: TipoWidget get() = TipoWidget.CUENTAS
    }

    data class Cartera(val cifras: CifrasCartera) : ContenidoWidget {
        override val tipo: TipoWidget get() = TipoWidget.CARTERA
    }

    /**
     * Con las cifras tapadas porque la app está bloqueada (ver [VentanaCifras]): sin ninguna cifra, ni siquiera tantos
     * por ciento. Tocarlo abre la app, que pide la huella.
     */
    data class Bloqueado(override val tipo: TipoWidget) : ContenidoWidget

    /** Sin nada que enseñar todavía. El widget dice qué hacer y abre la app. */
    data class Vacio(override val tipo: TipoWidget, val motivo: MotivoVacio) : ContenidoWidget
}

/** Por qué un widget aún no tiene cifras. */
internal enum class MotivoVacio {
    /** En este móvil aún no se ha pasado el primer arranque. */
    SIN_ESTRENAR,

    /** No hay ninguna cuenta conectada (en «Este mes» y en «Cuentas»). */
    SIN_CUENTAS,

    /** La vista no tiene cuentas, aunque haya otras. */
    SIN_CUENTAS_EN_LA_VISTA,

    /** Los bancos no se han leído este mes: un cero sería mentira (en «Este mes»). */
    SIN_LEER,

    /** No hay participaciones de partida ni compras (en «Cartera»). */
    SIN_CARTERA,
}

/**
 * Todo lo que leen los widgets, leído de una vez, y lo que se calcula con ello para cada vista: cada cifra se calcula
 * la primera vez que un widget la pide y vale para todos los que la enseñan. Sin Android: se prueba con JUnit.
 *
 * [datos] son los del panel (participaciones de partida, compras, precios, cuentas, cuadres y nombres de los ETF);
 * [movimientos], los vivos del mes pasado y del de [hoy]; [estrenada], si en este móvil ya se ha pasado el primer
 * arranque; [previsiones], lo que falta por llegar este mes en cada vista, para el ahorro previsto.
 */
internal class CalculoEscritorio(
    val hoy: LocalDate,
    private val estrenada: Boolean,
    private val datos: DatosPanel,
    private val movimientos: List<Movimiento>,
    /** Lo que falta por llegar este mes en cada vista (la previsión de «Próximos cargos»); vacío si no se ha podido leer. */
    private val previsiones: Map<Vista, PrevisionDelMes> = emptyMap(),
    private val ahora: Instant = Instant.now(),
) {
    // Con estimaciones, como Inicio al abrirse.
    private val valoracion by lazy { Panel.valorar(datos, hoy) }
    private val historico by lazy { HistoricoPrecios(datos.precios) }
    private val delMes = HashMap<Vista, CifrasEsteMes>()
    private val deCartera = HashMap<Vista, CifrasCartera>()

    private val sinCartera get() = datos.partida.isEmpty() && datos.compras.isEmpty()

    fun contenido(tipo: TipoWidget, vista: Vista): ContenidoWidget {
        if (!estrenada) return ContenidoWidget.Vacio(tipo, MotivoVacio.SIN_ESTRENAR)
        return when (tipo) {
            TipoWidget.ESTE_MES, TipoWidget.CUENTAS -> when {
                datos.cuentas.isEmpty() -> ContenidoWidget.Vacio(tipo, MotivoVacio.SIN_CUENTAS)
                datos.cuentas.none { vista.incluye(it.titular) } -> ContenidoWidget.Vacio(tipo, MotivoVacio.SIN_CUENTAS_EN_LA_VISTA)
                tipo == TipoWidget.ESTE_MES && sinLeer(vista) -> ContenidoWidget.Vacio(tipo, MotivoVacio.SIN_LEER)
                tipo == TipoWidget.ESTE_MES -> ContenidoWidget.EsteMes(esteMes(vista))
                else -> ContenidoWidget.Cuentas(Escritorio.cuentas(vista, datos.cuentas))
            }
            TipoWidget.CARTERA -> if (sinCartera) {
                ContenidoWidget.Vacio(tipo, MotivoVacio.SIN_CARTERA)
            } else {
                ContenidoWidget.Cartera(cartera(vista))
            }
        }
    }

    /** Si del mes en curso no se sabe nada en [vista], porque no se ha leído ninguna de sus cuentas. */
    private fun sinLeer(vista: Vista): Boolean {
        val c = esteMes(vista)
        val nada = c.gastado.centimos == 0L && c.ingresado.centimos == 0L && c.invertido.centimos == 0L
        val ultimas = datos.cuentas.filter { vista.incluye(it.titular) }.map { it.ultimaLectura }
        return nada && CuentasParadas.mesSinLeer(ultimas, YearMonth.from(hoy), ahora) != null
    }

    /** El mes en curso de [vista] frente al mes pasado. */
    fun esteMes(vista: Vista): CifrasEsteMes = delMes.getOrPut(vista) { Escritorio.esteMes(vista, movimientos, datos.cuentas, hoy, previsiones[vista]) }

    /** La cartera de [vista]; la conjunta no tiene, y con ella se enseña la total. */
    fun cartera(vista: Vista): CifrasCartera {
        val suya = if (vista == Vista.CONJUNTA) Vista.TOTAL else vista
        return deCartera.getOrPut(suya) {
            val cifras = Panel.cifras(valoracion, datos.cuentas, suya, datos.nombres)
            // Solo los dos periodos de «Cómo va la bolsa» que enseña el widget, hasta el último cierre.
            val personas = if (suya == Vista.P1) setOf(Persona.P1) else if (suya == Vista.P2) setOf(Persona.P2) else Persona.entries.toSet()
            val hasta = valoracion.fechaPrecios
            fun periodo(p: PeriodoMercado) = hasta?.let { Mercado.calcular(p, personas, datos.partida, datos.compras, datos.cuadres, historico, it) }
            Escritorio.cartera(suya, cifras.valor, periodo(PeriodoMercado.DIA), periodo(PeriodoMercado.MES), datos.nombres)
        }
    }
}
