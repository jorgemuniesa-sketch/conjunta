package es.carteraconjunta.app.bancos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.CuentaBanco
import es.carteraconjunta.core.banco.SesionBanco
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepositorioBancosTest {

    private val e = Entorno()
    private val dao = e.db.bancos()

    @After
    fun cerrar() = e.close()

    private fun sesion(id: String, banco: String = "Ibercaja") =
        SesionBanco(id, banco, "ES", Instant.parse("2027-03-31T10:00:00Z"), emptyList())

    private fun cuenta(uid: String, hash: String = "hash-inventado") =
        CuentaBanco(uid, hash, "ES0099990000110000004321", "Titular Inventado", "Cuenta de prueba", null, "EUR")

    private fun mov(id: String, centimos: Long, descripcion: String = "COMPRA", cuenta: String = "cta-1") = Movimiento(
        cuenta, id, LocalDate.of(2026, 9, 28), Dinero(centimos), descripcion, "TIENDA INVENTADA",
        OrigenMovimiento.BANCO, null, null, null,
    )

    @Test
    fun guardarDosVecesNoDuplicaNiReescribe() = runTest {
        val lista = listOf(mov("er:1", -4567), mov("er:2", 200000), mov("h:abc", -150))
        assertEquals(3, e.repo.guardarMovimientos("cta-1", lista))
        val antes = dao.movimientosDeCuenta("cta-1")
        assertEquals(0, e.repo.guardarMovimientos("cta-1", lista))
        val despues = dao.movimientosDeCuenta("cta-1")
        assertEquals(3, despues.size)
        // Sin cambios no se vuelve a sellar: no genera tráfico de sincronización.
        assertEquals(antes, despues)
        assertTrue(despues.all { it.source == "banco" && it.origen == Entorno.ORIGEN })
    }

    @Test
    fun unCambioDelBancoConservaCategoriaYPar() = runTest {
        e.repo.guardarMovimientos("cta-1", listOf(mov("er:1", -4567)))
        // El módulo de movimientos categoriza y enlaza un traspaso.
        val categorizado = dao.movimientosDeCuenta("cta-1").single().copy(category = "supermercado", categorySource = "manual", pairId = "par-1")
        dao.guardarMovimientos(listOf(categorizado))

        assertEquals(1, e.repo.guardarMovimientos("cta-1", listOf(mov("er:1", -4570, "COMPRA CORREGIDA"))))
        val fila = dao.movimientosDeCuenta("cta-1").single()
        assertEquals(-4570L, fila.amountCents)
        assertEquals("COMPRA CORREGIDA", fila.description)
        assertEquals("supermercado", fila.category)
        assertEquals("manual", fila.categorySource)
        assertEquals("par-1", fila.pairId)
        assertTrue(fila.actualizadoEn > categorizado.actualizadoEn)
    }

    @Test
    fun descripcionYContraparteVaciasDelBancoNoBorranLasDelCsv() = runTest {
        // Trade Republic: el banco solo da fecha e importe.
        val sinTexto = mov("tx:1", -5000, descripcion = "").copy(contraparte = null)
        assertEquals(1, e.repo.guardarMovimientos("cta-1", listOf(sinTexto)))
        // El CSV de Trade Republic completa el concepto y la contraparte.
        val completado = dao.movimientosDeCuenta("cta-1").single().copy(description = "Plan de inversión", counterparty = "ETF INVENTADO")
        dao.guardarMovimientos(listOf(completado))

        // La siguiente lectura vuelve a traerlo sin texto: no se toca.
        assertEquals(0, e.repo.guardarMovimientos("cta-1", listOf(sinTexto)))
        assertEquals(completado, dao.movimientosDeCuenta("cta-1").single())

        // Si el banco corrige el importe, se actualiza el importe y se conserva el texto.
        assertEquals(1, e.repo.guardarMovimientos("cta-1", listOf(sinTexto.copy(importe = Dinero(-5001)))))
        with(dao.movimientosDeCuenta("cta-1").single()) {
            assertEquals(-5001L, amountCents)
            assertEquals("Plan de inversión", description)
            assertEquals("ETF INVENTADO", counterparty)
        }

        // Si el banco sí trae texto, manda el del banco.
        e.repo.guardarMovimientos("cta-1", listOf(sinTexto.copy(importe = Dinero(-5001), descripcion = "TEXTO DEL BANCO", contraparte = "OTRA")))
        with(dao.movimientosDeCuenta("cta-1").single()) {
            assertEquals("TEXTO DEL BANCO", description)
            assertEquals("OTRA", counterparty)
        }
    }

    @Test
    fun respetaLosMovimientosBorrados() = runTest {
        e.repo.guardarMovimientos("cta-1", listOf(mov("er:1", -4567)))
        val borrado = dao.movimientosDeCuenta("cta-1").single().copy(borrado = true)
        dao.guardarMovimientos(listOf(borrado))
        assertEquals(0, e.repo.guardarMovimientos("cta-1", listOf(mov("er:1", -9999))))
        assertEquals(borrado, dao.movimientosDeCuenta("cta-1").single())
    }

    @Test
    fun muchosMovimientosEnUnaLecturaNoPasanDelLimiteDeSqlite() = runTest {
        val lista = (1..1500).map { mov("er:$it", -it.toLong()) }
        assertEquals(1500, e.repo.guardarMovimientos("cta-1", lista))
        assertEquals(0, e.repo.guardarMovimientos("cta-1", lista))
    }

    @Test
    fun reconectarEmparejaPorHashYConservaAliasYTitular() = runTest {
        val id = e.repo.guardarCuentaConectada(sesion("s-1"), cuenta("uid-1"), Persona.P1, listOf("Psu-Ip-Address"))
        assertEquals(RepositorioBancos.idDeHash("hash-inventado"), id)
        e.repo.cambiarAlias(id, "  Casa  ")
        e.repo.cambiarTitular(id, Titular.P2)
        e.repo.marcarEstado(id, EstadoCuenta.CADUCADA)

        val otra = e.repo.guardarCuentaConectada(sesion("s-2"), cuenta("uid-2"), Persona.P2, emptyList())
        assertEquals(id, otra)
        val filas = dao.leerCuentas()
        assertEquals(1, filas.size)
        with(filas.single()) {
            assertEquals("Casa", alias)
            assertEquals("p2", owner)
            assertEquals("p2", connectedBy)
            assertEquals("activa", status)
            assertEquals("4321", ibanLast4)
            assertEquals("Cuenta de prueba", name)
            assertEquals("[]", psuHeaders)
            assertEquals(Instant.parse("2027-03-31T10:00:00Z").toEpochMilli(), consentUntil)
        }
    }

    @Test
    fun titularPorDefecto() = runTest {
        val ibercaja = e.repo.guardarCuentaConectada(sesion("s-1"), cuenta("u-1", "h-1"), Persona.P1, emptyList())
        val tr = e.repo.guardarCuentaConectada(sesion("s-2", "Trade Republic"), cuenta("u-2", "h-2"), Persona.P2, emptyList())
        assertEquals("conjunta", dao.cuenta(ibercaja)!!.owner)
        assertEquals("p2", dao.cuenta(tr)!!.owner)
    }

    @Test
    fun aliasVacioQuitaElAliasYNoSeReescribeSiNoCambia() = runTest {
        val id = e.repo.guardarCuentaConectada(sesion("s-1"), cuenta("uid-1"), Persona.P1, emptyList())
        e.repo.cambiarAlias(id, "Casa")
        val antes = dao.cuenta(id)!!
        e.repo.cambiarAlias(id, "Casa")
        e.repo.cambiarTitular(id, Titular.CONJUNTA)
        assertEquals(antes, dao.cuenta(id))
        e.repo.cambiarAlias(id, "   ")
        assertNull(dao.cuenta(id)!!.alias)
    }

    @Test
    fun lasSesionesVanAlAlmacenCifradoConPrefijoSesion() {
        val sesion = SesionCuenta("id-secreto-inventado", Instant.parse("2027-03-31T10:00:00Z"), Persona.P1, "uid-1", "Ibercaja", "ES")
        e.sesiones.guardar("cta-1", sesion)
        assertEquals(setOf("sesion.cta-1"), e.secretos.claves())
        val leida = e.sesiones.leer("cta-1")!!
        assertEquals("id-secreto-inventado", leida.sessionId)
        assertEquals("uid-1", leida.uid)
        assertEquals(Persona.P1, leida.conectadaPor)
        assertTrue("id-secreto-inventado" !in leida.toString())
        // Viaja al otro móvil; la autorización pendiente, no.
        e.sesiones.guardarPendiente(AutorizacionPendiente("state-inventado", Persona.P1, "Ibercaja", "ES", emptyList(), 1))
        assertEquals(setOf("sesion.cta-1"), e.secretos.compartidos().keys)
    }
}
