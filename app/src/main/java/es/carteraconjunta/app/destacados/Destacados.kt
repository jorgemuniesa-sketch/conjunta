package es.carteraconjunta.app.destacados

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.movimientos.DestinoMovimientos
import es.carteraconjunta.app.movimientos.IrAMovimientos
import es.carteraconjunta.app.movimientos.irAMovimientos
import es.carteraconjunta.app.ui.recordarDisposicion
import es.carteraconjunta.core.analisis.Previsto
import es.carteraconjunta.core.analisis.Recibo
import es.carteraconjunta.core.pantallas.PantallaPersonalizable
import es.carteraconjunta.core.modelo.Vista
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/*
 * Enganches del módulo de destacados con Inicio. Las firmas no se cambian: las usa `PantallaPanel`.
 *
 * Las dos tarjetas pintan lo que calcula [RepositorioDestacados] para las cuatro vistas, fuera del hilo de la pantalla
 * y una sola vez para las dos. Mientras llega lo primero no pintan nada: son tarjetas que pueden no tener nada que
 * decir, y un «Cargando…» que luego desaparece movería Inicio dos veces.
 */

/**
 * Lo que las dos tarjetas pintan de cada vista, o null mientras se calcula. Quien pinte Inicio puede recordarlo antes
 * de enseñar nada (como hace con las cifras del mes) para que las tarjetas salgan con todo lo demás.
 */
@Composable
fun recordarDestacadosDeInicio(app: AppConjunta): State<Map<Vista, InicioDeVista>?> =
    app.destacados.inicio.collectAsStateWithLifecycle()

/**
 * Tarjeta «Destacado» de Inicio: lo más importante del mes de [vista] dicho en una frase cada cosa, sin lo que ya
 * dice otra tarjeta de Inicio que se ve ([sinRepetir]). Si no hay nada que destacar, no pinta nada. Tocar un destacado de gasto, de ingresos o de inversión lleva a esos movimientos: lo
 * apunta para Movimientos ([IrAMovimientos]) y llama a [alAbrirMovimientos], que cambia de pestaña.
 */
@Composable
fun TarjetaDestacados(app: AppConjunta, vista: Vista, modifier: Modifier = Modifier, alAbrirMovimientos: (() -> Unit)? = null) {
    val inicio by recordarDestacadosDeInicio(app)
    val deVista = inicio?.get(vista) ?: return
    // Lo que ya dice otra tarjeta de Inicio que se ve no se repite aquí.
    val visibles = recordarDisposicion(app, PantallaPersonalizable.INICIO).visibles
    val datos = deVista.copy(destacados = sinRepetir(deVista.destacados, visibles, enNegativoEnProximos(deVista)))
    val alAbrir: ((DestinoMovimientos) -> Unit)? = alAbrirMovimientos?.let { abrir ->
        { destino ->
            app.irAMovimientos.pedir(destino)
            abrir()
        }
    }
    DestacadosDeVista(datos, modifier, alAbrir)
}

/**
 * Tarjeta «Próximos cargos» de Inicio: los recibos y suscripciones que quedan por llegar este mes en [vista], el
 * saldo que quedará y lo más bajo hasta la próxima nómina. Si no hay ninguno previsto, no pinta nada. «Calendario» apunta
 * que se quiere el calendario ([PedidoCalendario]) y llama a [alVerRecibos], que abre [PantallaRecibos]: ella lo recoge y se
 * abre en el calendario. Tocar un cargo hace lo mismo con su recibo ([PedidoRecibo]).
 */
@Composable
fun TarjetaProximosCargos(app: AppConjunta, vista: Vista, modifier: Modifier = Modifier, alVerRecibos: () -> Unit = {}) {
    val inicio by recordarDestacadosDeInicio(app)
    val datos = inicio?.get(vista) ?: return
    ProximosCargosDeVista(
        datos,
        modifier,
        alVerCalendario = {
            app.pedidoCalendario.pedir()
            alVerRecibos()
        },
        alVerRecibo = {
            app.pedidoRecibo.pedir(it.id)
            alVerRecibos()
        },
    )
}

/**
 * Pantalla interior de Inicio con todos los recibos y suscripciones de la vista elegida: lo que suman al mes y al año,
 * cada uno por secciones con su próxima fecha y si sube de precio o es nuevo, los que parecen cancelados y los que no
 * cuentan como recibos; tocar uno abre su detalle. [alVolver] vuelve a Inicio.
 */
@Composable
fun PantallaRecibos(app: AppConjunta, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    ContenidoRecibos(app, alVolver, modifier)
}

/**
 * Pantalla interior «Calendario»: lo que se espera que entre y salga en los próximos 60 días en las cuentas de la vista
 * elegida, mes a mes, con el saldo previsto de cada día y si llega a la próxima nómina. [alVolver] vuelve a la pantalla
 * desde la que se abrió, que se llama [volverA] (de fábrica, Inicio). Para abrirla desde Inicio basta con la tarjeta
 * «Próximos cargos» ([TarjetaProximosCargos]); esta función es para abrirla desde otro sitio (Movimientos).
 */
@Composable
fun PantallaCalendario(app: AppConjunta, alVolver: () -> Unit, modifier: Modifier = Modifier, volverA: String? = null) {
    ContenidoCalendario(app, volverA ?: stringResource(R.string.inicio), alVolver, modifier)
}

/**
 * Lo pedido desde la tarjeta «Próximos cargos»: abrir el calendario en vez de la lista de recibos. Se apunta antes de
 * abrir la pantalla de recibos, que lo recoge al entrar. Uno por app.
 */
class PedidoCalendario {
    private val pedido = AtomicBoolean(false)

    fun pedir() = pedido.set(true)

    /** Si se había pedido, y deja de estarlo. */
    fun tomar(): Boolean = pedido.getAndSet(false)
}

internal val AppConjunta.pedidoCalendario: PedidoCalendario
    get() = servicio("destacados.calendario") { PedidoCalendario() }

/** Lo pedido al tocar un cargo de «Próximos cargos»: abrir ese recibo. Como [PedidoCalendario], lo recoge la pantalla de recibos. */
class PedidoRecibo {
    private val pedido = AtomicReference<String?>(null)

    fun pedir(id: String) = pedido.set(id)

    /** El id del recibo pedido, si hay uno, y deja de estarlo. */
    fun tomar(): String? = pedido.getAndSet(null)
}

internal val AppConjunta.pedidoRecibo: PedidoRecibo
    get() = servicio("destacados.recibo") { PedidoRecibo() }

/** El recibo del que sale un [cargo] previsto: el de su cuenta, comercio y cadencia que se espera ese día. */
internal fun reciboDe(cargo: Previsto, recibos: List<Recibo>): Recibo? = recibos.filter {
    it.cuentaId == cargo.cuentaId && it.clave == cargo.clave && it.cadaMeses == cargo.cadaMeses && (it.clave.isNotEmpty() || it.importe == cargo.importe)
}.let { suyos -> suyos.firstOrNull { it.siguiente == cargo.fecha } ?: suyos.singleOrNull() }
