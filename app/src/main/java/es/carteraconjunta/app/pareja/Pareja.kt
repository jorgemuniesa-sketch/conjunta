package es.carteraconjunta.app.pareja

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.AjusteParejaE
import es.carteraconjunta.app.ui.recordarDisposicion
import es.carteraconjunta.core.inicio.TarjetaInicio
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.pantallas.PantallaPersonalizable
import es.carteraconjunta.core.presupuestos.ProgresoPresupuesto
import es.carteraconjunta.core.pareja.ResumenConjunta

/*
 * Enganches del módulo de la cuenta conjunta con Inicio. Las firmas no se cambian: las usa `PantallaPanel`.
 *
 * La cuenta conjunta se cuenta en bruto: lo que entra, lo que sale y lo que queda, con sus movimientos. No se dice de
 * quién es el dinero ni se compara a las dos personas.
 */

/** Lo que entra, sale y queda en las cuentas conjuntas, leído de Room. */
val AppConjunta.pareja: RepositorioPareja
    get() = servicio("pareja.repo") { RepositorioPareja(db, ambito) { AppConjunta.hoyMadridFecha() } }

/**
 * El resumen que pinta la tarjeta, o null mientras se calcula. Quien pinta Inicio lo recuerda antes de enseñar nada,
 * para que la tarjeta salga con todo lo demás.
 */
@Composable
fun recordarConjuntaDeInicio(app: AppConjunta): State<ResumenConjunta?> = app.pareja.resumen.collectAsStateWithLifecycle()

/**
 * Tarjeta «Cuenta conjunta» de Inicio: lo que ha entrado, salido y quedado este mes en las cuentas conjuntas. Solo
 * tiene sentido en las vistas conjunta y total; en las demás, o si no hay cuenta conjunta, no pinta nada. [alAbrir]
 * abre [PantallaConjunta].
 *
 * En la vista conjunta va en lugar de «Este mes» (que sin los traspasos solo diría que sale más de lo que entra) y lleva
 * su [presupuesto] del gasto total, si lo tiene. El saldo de hoy solo sale si la tarjeta de las cuentas, que ya lo
 * dice, está oculta.
 */
@Composable
fun TarjetaConjunta(
    app: AppConjunta,
    vista: Vista,
    modifier: Modifier = Modifier,
    alAbrir: () -> Unit,
    presupuesto: ProgresoPresupuesto? = null,
) {
    if (vista != Vista.CONJUNTA && vista != Vista.TOTAL) return
    // Mientras no se sabe si hay cuenta conjunta no se pinta nada: ni ceros ni un hueco que luego desaparezca.
    val resumen by recordarConjuntaDeInicio(app)
    val listo = resumen?.takeIf { it.hayConjunta } ?: return
    val conSaldo = !recordarDisposicion(app, PantallaPersonalizable.INICIO).estaVisible(TarjetaInicio.PATRIMONIO)
    TarjetaCuentaConjunta(listo, modifier, alAbrir, presupuesto = presupuesto, conSaldo = conSaldo)
}

/**
 * Pantalla interior de Inicio con la cuenta conjunta: lo que entra, lo que sale y lo que queda en el periodo, mes a mes
 * y por categoría, y todos sus movimientos. [alVolver] vuelve a Inicio.
 */
@Composable
fun PantallaConjunta(app: AppConjunta, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    ContenidoConjunta(app, alVolver, modifier)
}

/**
 * Tabla `pair_settings`. Sus filas de la versión 2 (palabras de cada uno, reparto y entradas asignadas a mano) ya no
 * las lee ninguna pantalla, pero la tabla se queda (el esquema no cambia): siguen viajando entre los móviles y en las
 * copias como cualquier otra fila, y por eso sigue aquí su DAO, que registra `BaseDatos`.
 */
@Dao
interface ParejaDao {

    @Query("SELECT * FROM pair_settings WHERE borrado = 0 ORDER BY actualizado_en, id")
    suspend fun leer(): List<AjusteParejaE>

    @Upsert
    suspend fun guardar(fila: AjusteParejaE)
}
