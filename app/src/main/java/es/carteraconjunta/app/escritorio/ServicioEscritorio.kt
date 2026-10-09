package es.carteraconjunta.app.escritorio

import android.appwidget.AppWidgetManager
import android.util.SizeF
import android.widget.RemoteViews
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.cartera.panel
import es.carteraconjunta.app.movimientos.movimientos
import es.carteraconjunta.app.presupuestos.presupuestos
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeParseException
import java.util.concurrent.atomic.AtomicLong

/**
 * Pone al día los widgets de la pantalla de inicio: lee de Room lo que hace falta una sola vez, calcula fuera del hilo
 * principal las cifras de cada vista que se enseña (con las reglas de `core`, ver [CalculoEscritorio]) y manda a cada
 * widget lo suyo. Sin widgets no lee nada.
 *
 * Los pedidos se juntan: si llegan varios mientras se pinta, al acabar se pinta una sola vez más, con los datos de ese
 * momento. [hoy] es el día de Madrid; las pruebas pueden fijarlo.
 */
internal class ServicioEscritorio(
    private val app: AppConjunta,
    private val hoy: () -> LocalDate = { AppConjunta.hoyMadridFecha() },
) {
    private val candado = Mutex()
    private val ultimoPedido = AtomicLong()

    /** Pide pintar todos los widgets, sin esperar. El trabajo vive en el ámbito de la app, no en el de quien lo pide. */
    fun pedir(): Job {
        val este = ultimoPedido.incrementAndGet()
        return app.ambito.launch {
            candado.withLock {
                // Si detrás de este ya hay otro pedido, pintará él con datos más nuevos.
                if (ultimoPedido.get() == este) pintarTodos()
            }
        }
    }

    /** Pinta todos los widgets y espera a que estén pintados (el trabajo periódico). */
    suspend fun actualizarAhora() {
        ultimoPedido.incrementAndGet()
        candado.withLock { pintarTodos() }
    }

    private suspend fun pintarTodos() {
        val gestor = app.getSystemService(AppWidgetManager::class.java) ?: return
        val porTipo = TipoWidget.entries.associateWith { gestor.getAppWidgetIds(Widgets.componente(app, it)) ?: IntArray(0) }
        if (porTipo.values.all { it.isEmpty() }) return
        try {
            val calculo = leer()
            val ajustes = AjustesEscritorio(app)
            val ojo = app.preferencias.importesOcultos.value
            val vistas = withContext(Dispatchers.Default) {
                porTipo.flatMap { (tipo, ids) ->
                    ids.map { id -> id to construir(calculo, tipo, id, ajustes.vista(id), ojo || ajustes.ocultos(id), Widgets.tamanosDe(gestor, id)) }
                }
            }
            vistas.forEach { (id, remoto) -> gestor.updateAppWidget(id, remoto) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Si algo no se puede leer, cada widget se queda con lo último que enseñó: no se pinta nada a medias.
        }
    }

    /**
     * El widget [id] de [tipo] con la [vista] elegida (o, si aún no la hay, la de la app) y los importes [ocultos], para
     * los [tamanos] que puede tener.
     */
    fun construir(calculo: CalculoEscritorio, tipo: TipoWidget, id: Int, vista: Vista?, ocultos: Boolean, tamanos: List<SizeF>): RemoteViews {
        val suVista = vista ?: app.preferencias.vista.value
        val aspecto = AspectoWidget(nombreVista(suVista), ocultos)
        return PintorEscritorio.vistas(app, calculo.contenido(tipo, suVista), aspecto, tamanos, Widgets.alTocar(app, id, tipo))
    }

    /** Lo que leen los widgets, de una vez y fuera del hilo principal. */
    suspend fun leer(): CalculoEscritorio = withContext(Dispatchers.IO) {
        val dia = hoy()
        val mes = YearMonth.from(dia)
        val datos = app.panel.leerDatos()
        val desde = HistoriaPatrimonio.desdeMovimientos(dia, datos.cuentas)
        // Hasta el final del mes, como la tarjeta de Inicio: un apunte con fecha de más adelante en el mes también cuenta.
        val movimientos = app.movimientos.movimientosEntre(desde, maxOf(dia, mes.atEndOfMonth())).first()
        val presupuestos = app.presupuestos.presupuestos.first()
        val primeros = datos.cuentas.mapNotNull { c ->
            app.db.bancos().primerMovimiento(c.id).first()?.let(::fecha)?.let { c.id to it }
        }.toMap()
        CalculoEscritorio(dia, app.preferencias.configurada, datos, movimientos, presupuestos, primeros)
    }

    /** El nombre de la vista como lo dice la app: el de cada persona, «Conjunta» o «Total». */
    fun nombreVista(vista: Vista): String = when (vista) {
        Vista.P1 -> app.preferencias.nombre(Persona.P1)
        Vista.P2 -> app.preferencias.nombre(Persona.P2)
        Vista.CONJUNTA -> app.getString(R.string.diseno_vista_conjunta)
        Vista.TOTAL -> app.getString(R.string.diseno_vista_total)
    }

    private fun fecha(texto: String): LocalDate? = try {
        LocalDate.parse(texto)
    } catch (e: DateTimeParseException) {
        null
    }
}
