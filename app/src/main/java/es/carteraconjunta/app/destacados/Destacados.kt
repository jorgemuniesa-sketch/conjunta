package es.carteraconjunta.app.destacados

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.movimientos.DestinoMovimientos
import es.carteraconjunta.app.movimientos.IrAMovimientos
import es.carteraconjunta.app.movimientos.irAMovimientos
import es.carteraconjunta.core.modelo.Vista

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
 * Tarjeta «Destacado» de Inicio: lo más importante del mes de [vista] dicho en una frase cada cosa. Si no hay nada
 * que destacar, no pinta nada. Tocar un destacado de gasto, de ingresos o de inversión lleva a esos movimientos: lo
 * apunta para Movimientos ([IrAMovimientos]) y llama a [alAbrirMovimientos], que cambia de pestaña.
 */
@Composable
fun TarjetaDestacados(app: AppConjunta, vista: Vista, modifier: Modifier = Modifier, alAbrirMovimientos: (() -> Unit)? = null) {
    val inicio by recordarDestacadosDeInicio(app)
    val datos = inicio?.get(vista) ?: return
    val alAbrir: ((DestinoMovimientos) -> Unit)? = alAbrirMovimientos?.let { abrir ->
        { destino ->
            app.irAMovimientos.pedir(destino)
            abrir()
        }
    }
    DestacadosDeVista(datos, modifier, alAbrir)
}

/**
 * Tarjeta «Próximos cargos» de Inicio: los recibos y suscripciones que quedan por llegar este mes en [vista] y el
 * saldo que quedará. Si no hay ninguno previsto, no pinta nada. Al pie, «Ver todos los recibos» llama a [alVerRecibos],
 * que abre [PantallaRecibos].
 */
@Composable
fun TarjetaProximosCargos(app: AppConjunta, vista: Vista, modifier: Modifier = Modifier, alVerRecibos: () -> Unit = {}) {
    val inicio by recordarDestacadosDeInicio(app)
    val datos = inicio?.get(vista) ?: return
    ProximosCargosDeVista(datos, modifier, alVerRecibos)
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
