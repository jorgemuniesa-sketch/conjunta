package es.carteraconjunta.app.cartera

import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.EjecucionE
import es.carteraconjunta.core.inversiones.FotoDiaria
import es.carteraconjunta.core.inversiones.HistoricoPrecios
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Foto
import es.carteraconjunta.core.modelo.Precio
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate

/**
 * Lecturas del panel y foto diaria (tabla `snapshots`). Cada móvil hace la suya y viaja al otro: de cada día se queda
 * la que se hizo más tarde, así los dos enseñan la misma evolución. [reloj] es la hora de verdad del móvil, de la que
 * sale la fecha de la foto; no vale [ahora], la hora con la que se sellan los cambios, que puede ir adelantada.
 */
class RepositorioPanel(
    private val db: BaseDatos,
    private val origen: () -> String,
    private val ahora: () -> Long,
    private val reloj: () -> Instant = { Instant.now() },
) {

    private val dao get() = db.cartera()

    val precios: Flow<List<Precio>> = dao.precios().map { filas -> filas.mapNotNull { it.aModelo() } }
    val compras: Flow<List<Compra>> = dao.compras().map { filas -> filas.mapNotNull { it.aModelo() } }
    val cuentas: Flow<List<Cuenta>> = dao.cuentas().map { filas -> filas.mapNotNull { it.aModelo() } }
    val fotos: Flow<List<Foto>> = dao.fotos().map { filas -> filas.map { it.aModelo() } }
    val cuadres: Flow<List<Cuadre>> = dao.cuadres().map { filas -> filas.mapNotNull { it.aModelo() } }

    /** Todo lo que pinta el panel, cada vez que cambia algo. */
    val datos: Flow<DatosPanel> = combine(
        combine(db.participaciones().todas().map { filas -> filas.mapNotNull { it.aModelo() } }, cuadres) { partida, cuadres -> partida to cuadres },
        compras,
        precios,
        cuentas,
        combine(fotos, db.fondos().todos()) { f, fondos -> f to fondos.associate { it.isin to it.name } },
    ) { (partida, cuadres), compras, precios, cuentas, (fotos, nombres) ->
        DatosPanel(partida, compras, precios, cuentas, fotos, nombres, cuadres)
    }

    suspend fun leerDatos(): DatosPanel = DatosPanel(
        partida = dao.participaciones().mapNotNull { it.aModelo() },
        compras = dao.leerCompras().mapNotNull { it.aModelo() },
        precios = dao.leerPrecios().mapNotNull { it.aModelo() },
        cuentas = dao.leerCuentas().mapNotNull { it.aModelo() },
        cuadres = dao.leerCuadres().mapNotNull { it.aModelo() },
    )

    suspend fun hayFoto(fecha: LocalDate): Boolean = dao.foto(fecha.toString())?.borrado == false

    /**
     * Foto de hoy con los datos de ahora. La fecha es la de Madrid en el momento de hacerla, no una calculada antes
     * por quien la pide: una tarea que se retrasa hasta pasada la medianoche, o un móvil en otra zona horaria, no
     * puede guardarla con la fecha de ayer ni con la de mañana. Repetirla el mismo día la sustituye, sin duplicar, y
     * si las cifras no han cambiado no se escribe, las hiciera este móvil o llegaran del otro: así dos móviles con los
     * mismos datos no se pisan la foto el uno al otro sin parar. Sin cartera ni cuentas todavía no se hace (null),
     * para que el gráfico no empiece con ceros.
     *
     * De paso sella como de este móvil las fotos de antes de que viajaran, que no tienen origen: sin eso no saldrían
     * nunca hacia el otro.
     */
    suspend fun hacerFoto(): Foto? {
        dao.sellarFotosSinOrigen(ahora(), origen())
        val datos = leerDatos()
        if (datos.partida.isEmpty() && datos.compras.isEmpty() && datos.cuentas.isEmpty()) return null
        val foto = Panel.foto(datos, reloj())
        val fila = foto.aFila()
        val guardada = dao.foto(fila.date)
        if (guardada == null || guardada.borrado || !guardada.mismasCifras(fila)) {
            dao.guardarFoto(fila.copy(actualizadoEn = ahora(), origen = origen()))
            dao.registrar(EjecucionE(kind = TIPO_FOTO, startedAt = ahora(), ok = true, note = null))
        }
        return foto
    }

    /**
     * Rehace las fotos ya hechas de los [dias] pasados con los cierres que han llegado después ([FotoDiaria.rehacer]): la
     * cartera se valora otra vez a su fecha y el efectivo de entonces se queda. Solo las de la última semana, que son las
     * que pueden haberse hecho sin su cierre; si no cambia nada, no se escribe.
     */
    suspend fun rehacerFotos(dias: Collection<LocalDate>) {
        val hoy = FotoDiaria.fecha(reloj())
        val pasados = dias.filter { it.isBefore(hoy) && !it.isBefore(hoy.minusDays(DIAS_REHACER)) }.toSortedSet()
        if (pasados.isEmpty()) return
        val datos = leerDatos()
        val historico = HistoricoPrecios(datos.precios)
        for (dia in pasados) {
            val guardada = dao.foto(dia.toString())?.takeIf { !it.borrado } ?: continue
            val fila = FotoDiaria.rehacer(guardada.aModelo(), datos.partida, datos.compras, historico, datos.cuadres).aFila()
            if (!guardada.mismasCifras(fila)) dao.guardarFoto(fila.copy(actualizadoEn = ahora(), origen = origen()))
        }
    }

    companion object {
        const val TIPO_FOTO = "foto"

        /** Hasta cuántos días atrás se rehace una foto al llegar un cierre. */
        const val DIAS_REHACER = 7L
    }
}
