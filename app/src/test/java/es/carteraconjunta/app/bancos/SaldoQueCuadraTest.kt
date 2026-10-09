package es.carteraconjunta.app.bancos

import es.carteraconjunta.app.datos.AjustesCompartidos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.CuadreCuenta
import es.carteraconjunta.core.banco.CuadreSaldo
import es.carteraconjunta.core.banco.LectorCuenta
import es.carteraconjunta.core.banco.SaldoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Cada lectura completa con saldo contable apunta el saldo y lo que no explican los movimientos guardados; si un día
 * falta un movimiento, la cuenta deja de cuadrar. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SaldoQueCuadraTest {

    private val e = Entorno()
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ajustes = AjustesCompartidos(e.db, ambito, { Entorno.ORIGEN }, e.ahora)
    private val repo = RepositorioBancos(e.db, { Entorno.ORIGEN }, e.ahora, ajustes)
    private val cuenta = RepositorioBancos.idDeHash(Respuestas.HASH_IBERCAJA)

    @After
    fun cerrar() {
        ambito.cancel()
        e.close()
    }

    private fun mov(id: String, fecha: String, centimos: Long) = Movimiento(
        cuenta, "er:$id", LocalDate.parse(fecha), Dinero(centimos), "MOVIMIENTO $id", null, OrigenMovimiento.BANCO, null, null, null,
    )

    /** Una lectura del día [fecha] con el saldo [saldo] (de tipo [tipo]) y los movimientos [movs]. */
    private suspend fun leer(fecha: String, saldo: Long, movs: List<Movimiento>, tipo: String = "ITBD", completa: Boolean = true) {
        val dia = LocalDate.parse(fecha)
        repo.guardarLectura(
            cuenta,
            LectorCuenta.Lectura(SaldoCuenta(Dinero(saldo), "EUR", tipo, dia), movs, peticiones = 2, completa = completa),
        )
        ajustes.asentar()
    }

    private suspend fun cuadre() = CuadreSaldo.comprobar(repo.saldosLeidos(cuenta).first())

    @Test
    fun siUnDiaFaltaUnMovimientoLaCuentaDejaDeCuadrar() = runBlocking {
        e.conClave(Persona.P1)
        e.conectarIbercaja()
        // Lo que ya había (el historial de la conexión) da igual: cuenta lo que cambia de una lectura a otra.
        val base = dao().sumaHasta(cuenta, "2026-10-05")
        leer("2026-10-03", base + 100_000, emptyList())
        leer("2026-10-04", base + 100_000 - 1_500, listOf(mov("C", "2026-10-04", -1_500)))
        assertEquals(CuadreCuenta.Cuadra(LocalDate.parse("2026-10-03")), cuadre())

        // El 5 el banco cobra 40 € que la lista no trae nunca.
        leer("2026-10-05", base + 100_000 - 1_500 - 4_000, emptyList())
        leer("2026-10-06", base + 100_000 - 1_500 - 4_000, emptyList())
        assertEquals(CuadreCuenta.Descuadre(Dinero(-4_000), LocalDate.parse("2026-10-04"), LocalDate.parse("2026-10-05")), cuadre())

        // Si al final llega, vuelve a cuadrar.
        leer("2026-10-07", base + 100_000 - 5_500, listOf(mov("D", "2026-10-05", -4_000)))
        leer("2026-10-08", base + 100_000 - 5_500, emptyList())
        assertTrue(cuadre() is CuadreCuenta.Cuadra)
    }

    @Test
    fun soloApuntaSaldosContablesDeLecturasCompletas() = runBlocking {
        e.conClave(Persona.P1)
        e.conectarIbercaja()
        val antes = repo.saldosLeidos(cuenta).first()
        // Un saldo disponible (con lo pendiente o el descubierto) o una lectura cortada no se pueden cuadrar.
        leer("2026-10-03", 100_000, emptyList(), tipo = "ITAV")
        leer("2026-10-04", 100_000, emptyList(), completa = false)
        assertEquals(antes, repo.saldosLeidos(cuenta).first())
        leer("2026-10-05", 100_000, emptyList(), tipo = "CLBD")
        assertEquals(LocalDate.parse("2026-10-05"), repo.saldosLeidos(cuenta).first().last().fecha)
    }

    private fun dao() = e.db.bancos()
}
