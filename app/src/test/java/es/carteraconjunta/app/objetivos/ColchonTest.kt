package es.carteraconjunta.app.objetivos

import es.carteraconjunta.app.datos.AjustesCompartidos
import es.carteraconjunta.app.movimientos.RepositorioMovimientos
import es.carteraconjunta.app.presupuestos.RecibosDeLaVista
import es.carteraconjunta.app.sincronizacion.Movil
import es.carteraconjunta.app.sincronizacion.ServicioDePrueba
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Base64

/**
 * «Vuestro colchón» en la app: lo calcula con los movimientos y los saldos de Room, y la meta es la misma en los dos
 * móviles. Dos móviles enteros que se pasan los cambios por el buzón cifrado. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ColchonTest {

    private val a = Movil("movil-a")
    private val b = Movil("movil-b")
    private val servicio = ServicioDePrueba()
    private val clave = ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { (it * 7 + 3).toByte() }))
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val hoy = LocalDate.of(2026, 10, 15)
    private var reloj = 100L

    private fun repositorio(m: Movil): RepositorioColchon {
        val ajustes = AjustesCompartidos(m.db, ambito, { m.id }, { reloj++ })
        val movimientos = RepositorioMovimientos(m.db, { m.id }, { reloj++ })
        return RepositorioColchon(movimientos, flowOf(Vista.entries.associateWith { RecibosDeLaVista(emptyList(), emptySet()) }), ajustes) { hoy }
    }

    private val enA by lazy { repositorio(a) }
    private val enB by lazy { repositorio(b) }

    @Before
    fun emparejar() {
        a.emparejados.guardar(Emparejado(b.id, clave))
        b.emparejados.guardar(Emparejado(a.id, clave))
    }

    @After
    fun cerrar() {
        ambito.cancel()
        a.cerrar()
        b.cerrar()
    }

    private fun porElBuzon() {
        repeat(6) {
            val ra = a.sincronizador.porBuzon(servicio)!!
            val rb = b.sincronizador.porBuzon(servicio)!!
            if (!ra.bajado && !ra.subido && !rb.bajado && !rb.subido) return
        }
        fail("Los móviles siguen subiendo o bajando bloques")
    }

    private fun cuenta(m: Movil, id: String, titular: String, saldo: Long?) = m.insertar(
        "accounts",
        mapOf(
            "id" to id, "bank" to "Banco Inventado", "country" to "ES", "name" to "Cuenta $id", "currency" to "EUR", "owner" to titular,
            "connected_by" to "p1", "balance_cents" to saldo, "balance_date" to saldo?.let { "2026-10-15" }, "status" to "activa",
            "identification_hash" to "hash-$id", "actualizado_en" to 1L, "origen" to m.id, "borrado" to false,
        ),
    )

    private fun gasto(m: Movil, cuenta: String, id: String, fecha: String, centimos: Long, categoria: String) = m.insertar(
        "movements",
        mapOf(
            "account_id" to cuenta, "id" to id, "date" to fecha, "amount_cents" to centimos, "description" to "COMPRA INVENTADA $id",
            "source" to "banco", "category" to categoria, "category_source" to "manual", "actualizado_en" to 1L, "origen" to m.id, "borrado" to false,
        ),
    )

    @Test
    fun cuentaLosMesesCubiertosConLosSaldosYLosGastosDeLaVista() = runBlocking {
        cuenta(a, "casa", "conjunta", 600_000)
        cuenta(a, "luis", "p2", null)
        // Julio, agosto y septiembre: 1.000, 1.200 y 1.100 € de gasto. La mediana, 1.100 €.
        gasto(a, "casa", "j", "2026-07-10", -100_000, "supermercado")
        gasto(a, "casa", "g", "2026-08-10", -120_000, "supermercado")
        gasto(a, "casa", "s", "2026-09-10", -110_000, "supermercado")
        gasto(a, "casa", "t", "2026-09-12", -50_000, "traspaso")

        val total = enA.estado().first().getValue(Vista.TOTAL)
        assertEquals(Dinero(110_000), total.coste!!.total)
        assertEquals(Dinero(600_000), total.liquido)
        assertEquals(1, total.cuentasSinSaldo)
        // 6.000 / 1.100 = 5,45… → 5,4 meses; para 6 faltan 600 €.
        assertEquals(BigDecimal("5.4"), total.mesesCubiertos)
        assertEquals(Dinero(60_000), total.faltaParaLaMeta)
        // Luis no tiene gastos ni saldo: aún no se sabe.
        assertNull(enA.estado().first().getValue(Vista.P2).coste)
    }

    @Test
    fun laMetaElegidaEnUnMovilEsLaDelOtro() = runBlocking {
        assertEquals(6, enA.meta.first())
        enA.elegirMeta(12)
        enA.elegirMeta(7)
        withTimeout(10_000) { enA.meta.first { it == 12 } }
        // Que se guarde antes de pasar los cambios.
        withTimeout(10_000) {
            while (a.sql.query("SELECT COUNT(*) FROM shared_settings WHERE id = '${RepositorioColchon.META}'").use { c -> c.moveToFirst(); c.getInt(0) } == 0) {
                kotlinx.coroutines.delay(20)
            }
        }
        a.reloj = reloj
        porElBuzon()
        withTimeout(10_000) { enB.meta.first { it == 12 } }
        assertEquals(12, enB.meta.first())
    }
}
