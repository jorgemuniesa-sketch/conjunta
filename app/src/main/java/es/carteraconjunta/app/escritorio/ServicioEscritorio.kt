package es.carteraconjunta.app.escritorio

import android.appwidget.AppWidgetManager
import android.os.SystemClock
import android.util.SizeF
import android.widget.RemoteViews
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.cartera.panel
import es.carteraconjunta.app.destacados.destacados
import es.carteraconjunta.app.movimientos.movimientos
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.YearMonth
import java.time.ZonedDateTime

/**
 * Pone al día los widgets de la pantalla de inicio: lee de Room lo que hace falta una sola vez, calcula fuera del hilo
 * principal las cifras de la vista de la app (con las reglas de `core`, ver [CalculoEscritorio]) y manda a cada widget
 * lo suyo. Sin widgets no lee nada. Nunca sale a internet: solo pinta lo que ya hay en el móvil.
 *
 * Los pedidos se juntan: una lectura de bancos escribe muchas filas seguidas, y cada una pide pintar; se espera
 * [ESPERA_MS] y, si mientras tanto ha llegado otro pedido, pinta él, con los datos de ese momento.
 *
 * [ahora] es la hora de Madrid y [reloj], el monótono de [VentanaCifras]; las pruebas pueden fijarlos.
 */
internal class ServicioEscritorio(
    private val app: AppConjunta,
    private val ahora: () -> ZonedDateTime = { ZonedDateTime.now(AppConjunta.MADRID) },
    private val reloj: () -> Long = { SystemClock.elapsedRealtime() },
) {
    /** Cuándo pueden verse cifras (ver [VentanaCifras]). */
    val ventana = VentanaCifras()

    private val candado = Mutex()

    @Volatile
    private var ultimoPedido = 0L

    /**
     * Pide pintar todos los widgets, sin esperar. El trabajo vive en el ámbito de la app, no en el de quien lo pide.
     * [inmediato], sin juntarlo con otros (lo pide el propio escritorio y está esperando).
     */
    fun pedir(inmediato: Boolean = false): Job {
        val este = synchronized(this) { ++ultimoPedido }
        return app.ambito.launch {
            if (!inmediato) delay(ESPERA_MS)
            candado.withLock {
                // Si detrás de este ya hay otro pedido, pintará él con datos más nuevos.
                if (inmediato || ultimoPedido == este) pintarTodos()
            }
        }
    }

    /** Pinta todos los widgets y espera a que estén pintados (los trabajos de WorkManager y las pruebas). */
    suspend fun actualizarAhora() {
        synchronized(this) { ++ultimoPedido }
        candado.withLock { pintarTodos() }
    }

    /** Si ahora los widgets pueden enseñar cifras: lo dice [ventana] con el estado del bloqueo de la app. */
    fun cifrasVisibles(): Boolean = ventana.visibles(reloj(), desbloqueada = !app.bloqueo.bloqueada)

    private suspend fun pintarTodos() {
        val gestor = app.getSystemService(AppWidgetManager::class.java) ?: return
        val porTipo = Widgets.ids(app)
        if (porTipo.values.all { it.isEmpty() }) return
        try {
            val aspecto = aspecto()
            // Tapadas no hace falta leer nada: no se enseña ninguna cifra.
            val calculo = if (aspecto.bloqueado) null else leer()
            val vistas = withContext(Dispatchers.Default) {
                porTipo.flatMap { (tipo, ids) ->
                    ids.map { id -> id to construir(calculo, tipo, aspecto, Widgets.tamanosDe(gestor, id)) }
                }
            }
            vistas.forEach { (id, remoto) -> gestor.updateAppWidget(id, remoto) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Si algo no se puede leer, cada widget se queda con lo último que enseñó: no se pinta nada a medias.
        }
    }

    /** Cómo se pintan ahora: la vista de la app, si van tapadas por el bloqueo y si el ojo de Inicio tapa los importes. */
    fun aspecto(): AspectoWidget {
        val vista = app.preferencias.vista.value
        return AspectoWidget(
            vista = vista,
            nombreVista = nombreVista(vista),
            bloqueado = !cifrasVisibles(),
            ocultos = app.preferencias.importesOcultos.value,
            ahora = ahora(),
        )
    }

    /** Un widget de [tipo] para los [tamanos] que puede tener. Sin [calculo], tapado por el bloqueo. */
    fun construir(calculo: CalculoEscritorio?, tipo: TipoWidget, aspecto: AspectoWidget, tamanos: List<SizeF>): RemoteViews {
        val contenido = if (calculo == null || aspecto.bloqueado) {
            ContenidoWidget.Bloqueado(tipo)
        } else {
            calculo.contenido(tipo, aspecto.vista)
        }
        return PintorEscritorio.vistas(app, contenido, deLoQueSeVe(contenido, aspecto), tamanos)
    }

    /** La cartera de la conjunta es la total: el widget lo dice, con su nombre y con sus círculos. */
    private fun deLoQueSeVe(contenido: ContenidoWidget, aspecto: AspectoWidget): AspectoWidget {
        val suya = (contenido as? ContenidoWidget.Cartera)?.cifras?.vista ?: return aspecto
        return if (suya == aspecto.vista) aspecto else aspecto.copy(vista = suya, nombreVista = nombreVista(suya))
    }

    /** Lo que leen los widgets, de una vez y fuera del hilo principal. */
    suspend fun leer(): CalculoEscritorio = withContext(Dispatchers.IO) {
        val dia = ahora().withZoneSameInstant(AppConjunta.MADRID).toLocalDate()
        val mes = YearMonth.from(dia)
        val nombres = app.db.fondos().todos().first().associate { it.isin to it.name }
        val datos = app.panel.leerDatos().copy(nombres = nombres)
        // Del mes pasado entero al final de este, como la tarjeta de Inicio: un apunte con fecha de más adelante en el
        // mes también cuenta.
        val movimientos = app.movimientos.movimientosEntre(mes.minusMonths(1).atDay(1), mes.atEndOfMonth()).first()
        // Lo que falta por llegar este mes, la misma previsión de «Próximos cargos» en Inicio: «Este mes» cuenta con ella
        // para no dar en rojo un ahorro que solo espera a la nómina. Si no se puede leer, el widget sale sin ella.
        val previsiones = try {
            app.destacados.previsiones(dia)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyMap()
        }
        CalculoEscritorio(dia, app.preferencias.configurada, datos, movimientos, previsiones, ahora().toInstant())
    }

    /** El nombre de la vista como lo dice la app: el de cada persona, «Conjunta» o «Total». */
    fun nombreVista(vista: Vista): String = when (vista) {
        Vista.P1 -> app.preferencias.nombre(Persona.P1)
        Vista.P2 -> app.preferencias.nombre(Persona.P2)
        Vista.CONJUNTA -> app.getString(R.string.diseno_vista_conjunta)
        Vista.TOTAL -> app.getString(R.string.diseno_vista_total)
    }

    companion object {
        /** Lo que se espera a juntar los pedidos seguidos antes de pintar. */
        const val ESPERA_MS = 1_500L
    }
}
