package es.carteraconjunta.app.escritorio

import es.carteraconjunta.app.cartera.DatosPanel
import es.carteraconjunta.app.cartera.Panel
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.Presupuesto
import java.time.LocalDate
import java.time.YearMonth

/** Los dos widgets de la pantalla de inicio. */
internal enum class TipoWidget { ESTE_MES, PATRIMONIO }

/** Lo que enseña un widget: sus cifras o, si aún no hay nada, por qué. */
internal sealed interface ContenidoWidget {
    val tipo: TipoWidget

    data class EsteMes(val cifras: CifrasEsteMes) : ContenidoWidget {
        override val tipo: TipoWidget get() = TipoWidget.ESTE_MES
    }

    data class Patrimonio(val cifras: CifrasPatrimonio) : ContenidoWidget {
        override val tipo: TipoWidget get() = TipoWidget.PATRIMONIO
    }

    /**
     * Sin nada que enseñar todavía: la app está sin estrenar en este móvil ([sinEstrenar]) o aún no tiene ni cuentas
     * (en «Este mes») ni cuentas ni cartera (en «Patrimonio»). El widget invita a abrirla.
     */
    data class Vacio(override val tipo: TipoWidget, val sinEstrenar: Boolean) : ContenidoWidget
}

/**
 * Todo lo que leen los widgets, leído de una vez, y lo que se calcula con ello para cada vista: cada cifra se calcula
 * la primera vez que un widget la pide y vale para todos los que la enseñan. Sin Android: se prueba con JUnit.
 *
 * [datos] son los del panel (participaciones de partida, compras, precios, cuentas y cuadres); [movimientos], los vivos
 * desde [HistoriaPatrimonio.desdeMovimientos] hasta el final del mes de [hoy]; [primerMovimiento], la fecha del más
 * antiguo de cada cuenta; [estrenada], si en este móvil ya se ha pasado el primer arranque.
 */
internal class CalculoEscritorio(
    val hoy: LocalDate,
    private val estrenada: Boolean,
    private val datos: DatosPanel,
    private val movimientos: List<Movimiento>,
    private val presupuestos: List<Presupuesto>,
    private val primerMovimiento: Map<String, LocalDate>,
) {
    private val mes = YearMonth.from(hoy)
    private val valoracion by lazy { Panel.valorar(datos, hoy, conEstimadas = true) }
    private val historia by lazy { HistoriaPatrimonio(hoy, datos, movimientos, primerMovimiento) }
    private val delMes = HashMap<Vista, CifrasEsteMes>()
    private val patrimonio = HashMap<Vista, CifrasPatrimonio>()

    private val sinCuentas get() = datos.cuentas.isEmpty()
    private val sinCartera get() = datos.partida.isEmpty() && datos.compras.isEmpty()

    fun contenido(tipo: TipoWidget, vista: Vista): ContenidoWidget = when {
        !estrenada -> ContenidoWidget.Vacio(tipo, sinEstrenar = true)
        tipo == TipoWidget.ESTE_MES && sinCuentas -> ContenidoWidget.Vacio(tipo, sinEstrenar = false)
        tipo == TipoWidget.PATRIMONIO && sinCuentas && sinCartera -> ContenidoWidget.Vacio(tipo, sinEstrenar = false)
        tipo == TipoWidget.ESTE_MES -> ContenidoWidget.EsteMes(esteMes(vista))
        else -> ContenidoWidget.Patrimonio(patrimonio(vista))
    }

    /** El mes en curso de [vista], con las mismas cifras que la tarjeta «Este mes» de Inicio. */
    fun esteMes(vista: Vista): CifrasEsteMes = delMes.getOrPut(vista) {
        Escritorio.esteMes(vista, Totales.delMes(movimientos, datos.cuentas, vista, mes), presupuestos, hoy)
    }

    /** El patrimonio de [vista], con la misma valoración que Inicio (con estimaciones). */
    fun patrimonio(vista: Vista): CifrasPatrimonio = patrimonio.getOrPut(vista) {
        Escritorio.patrimonio(vista, Panel.cifras(valoracion, datos.cuentas, vista, emptyMap()), historia)
    }
}
