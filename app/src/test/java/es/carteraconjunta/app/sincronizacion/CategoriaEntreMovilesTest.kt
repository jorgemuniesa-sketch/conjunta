package es.carteraconjunta.app.sincronizacion

import es.carteraconjunta.app.bancos.RepositorioBancos
import es.carteraconjunta.app.datos.AjustesCompartidos
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.movimientos.RepositorioMovimientos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.CuentaBanco
import es.carteraconjunta.core.banco.LectorCuenta
import es.carteraconjunta.core.banco.SaldoCuenta
import es.carteraconjunta.core.banco.SesionBanco
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import es.carteraconjunta.core.sincronizacion.Rol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.util.Base64

/**
 * La categoría puesta a mano en un móvil no se pierde aunque el otro relea ese movimiento del banco (y lo recategorice)
 * antes de recibirla, y los saldos leídos por los dos antes de sincronizarse se juntan. Dos móviles enteros de la versión
 * 10 de la base de datos, con los repositorios de la app, que se sincronizan empiece quien empiece. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CategoriaEntreMovilesTest {

    private val a = Movil("movil-a")
    private val b = Movil("movil-b")
    private val clave = ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { (it * 3 + 1).toByte() }))
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Cada escritura lleva una hora distinta y creciente, como con el reloj de cambios de la app.
    private val ajustesA = AjustesCompartidos(a.db, ambito, { a.id }, { a.reloj++ })
    private val ajustesB = AjustesCompartidos(b.db, ambito, { b.id }, { b.reloj++ })
    private val bancosA = RepositorioBancos(a.db, { a.id }, { a.reloj++ }, ajustesA)
    private val bancosB = RepositorioBancos(b.db, { b.id }, { b.reloj++ }, ajustesB)
    private val movimientosA = RepositorioMovimientos(a.db, { a.id }, { a.reloj++ })
    private val movimientosB = RepositorioMovimientos(b.db, { b.id }, { b.reloj++ })
    private lateinit var cuenta: String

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

    private fun directa(iniciaA: Boolean) {
        val (ca, cb) = CanalEnCola.par(Int.MAX_VALUE)
        val (ra, rb) = enParalelo(
            { ca.cerrar(); cb.cerrar() },
            { a.sincronizador.sincronizar(ca, if (iniciaA) Rol.INICIADOR else Rol.RESPONDEDOR, Via.WIFI) },
            { b.sincronizador.sincronizar(cb, if (iniciaA) Rol.RESPONDEDOR else Rol.INICIADOR, Via.WIFI) },
        )
        ra.getOrThrow()
        rb.getOrThrow()
    }

    private fun compra(mcc: String? = null, texto: String = "COMPRA TARJ. ZARA GRAN VIA") = Movimiento(
        cuenta, "er:ZARA-1", LocalDate.parse("2026-10-01"), Dinero(-4_999), texto, null,
        OrigenMovimiento.BANCO, null, null, null, mcc = mcc,
    )

    private fun lectura(dia: String, centimos: Long, movimientos: List<Movimiento> = emptyList()) =
        LectorCuenta.Lectura(SaldoCuenta(Dinero(centimos), "EUR", "CLBD", LocalDate.parse(dia)), movimientos, 1, true)

    private suspend fun filaEn(m: Movil): MovimientoE = m.db.movimientos().movimientos().single()

    /** B conecta Ibercaja, la lee y la categoriza; los dos móviles se sincronizan. */
    private suspend fun conectadaEnBYSincronizada(iniciaA: Boolean) {
        val sesion = SesionBanco("sesion-inventada", "Ibercaja", "ES", Instant.parse("2027-03-31T10:00:00Z"), emptyList())
        val delBanco = CuentaBanco("uid-inventado", "hash-inventado", "ES0099990000110000004321", "Titular Inventado", "Cuenta de prueba", null, "EUR")
        cuenta = bancosB.guardarCuentaConectada(sesion, delBanco, Persona.P2, emptyList())
        bancosB.guardarMovimientos(cuenta, listOf(compra()))
        movimientosB.recalcular()
        directa(iniciaA)
        assertEquals(Categoria.ROPA.id, filaEn(a).category)
    }

    /** A pone «Viajes» a mano; B, que aún no lo sabe, relee el movimiento con un dato nuevo y recategoriza después. */
    private suspend fun aManoEnAYRelecturaEnB() {
        a.reloj = 10_000
        movimientosA.ponerManual(cuenta, "er:ZARA-1", Categoria.VIAJES)
        b.reloj = 20_000
        assertEquals(1, bancosB.guardarMovimientos(cuenta, listOf(compra(mcc = "5651"))))
        movimientosB.recalcular()
        assertEquals(Categoria.ROPA.id, filaEn(b).category)
        assertTrue(filaEn(b).actualizadoEn > filaEn(a).categoriaEn)
    }

    private suspend fun losDosTienenViajesYElDatoNuevoDelBanco() {
        for (m in listOf(a, b)) {
            val f = filaEn(m)
            assertEquals(m.id, Categoria.VIAJES.id, f.category)
            assertEquals(m.id, "manual", f.categorySource)
            assertEquals(m.id, "5651", f.mcc)
            assertEquals(m.id, a.id, f.categoriaOrigen)
            assertEquals(m.id, b.id, f.origen)
        }
        assertEquals(a.volcar("movements"), b.volcar("movements"))
        // El recálculo de cada móvil no lo toca.
        assertEquals(0, movimientosA.recalcular())
        assertEquals(0, movimientosB.recalcular())
    }

    @Test
    fun laCategoriaPuestaAManoNoSePierdeSiIniciaQuienLaPuso() = runBlocking {
        conectadaEnBYSincronizada(iniciaA = true)
        aManoEnAYRelecturaEnB()
        directa(iniciaA = true)
        losDosTienenViajesYElDatoNuevoDelBanco()
    }

    @Test
    fun laCategoriaPuestaAManoNoSePierdeSiIniciaQuienLeyoElBanco() = runBlocking {
        conectadaEnBYSincronizada(iniciaA = false)
        aManoEnAYRelecturaEnB()
        directa(iniciaA = false)
        losDosTienenViajesYElDatoNuevoDelBanco()
        // Otra sincronización, empezando el otro, no cambia nada.
        directa(iniciaA = true)
        losDosTienenViajesYElDatoNuevoDelBanco()
    }

    @Test
    fun quitarLoPuestoAManoTambienLlegaAlOtro() = runBlocking {
        conectadaEnBYSincronizada(iniciaA = true)
        aManoEnAYRelecturaEnB()
        directa(iniciaA = true)
        // B quita lo puesto a mano y recategoriza: vuelve a la automática en los dos.
        b.reloj = 30_000
        movimientosB.quitarManual(cuenta, "er:ZARA-1")
        movimientosB.recalcular()
        directa(iniciaA = true)
        movimientosA.recalcular()
        for (m in listOf(a, b)) {
            assertEquals(m.id, Categoria.ROPA.id, filaEn(m).category)
            assertTrue(m.id, filaEn(m).categorySource != "manual")
        }
        assertEquals(a.volcar("movements"), b.volcar("movements"))
    }

    /**
     * Caso del arreglo: A relee el movimiento con datos nuevos del banco y B, antes de sincronizar, lo recategoriza solo
     * (una palabra nueva) con su copia vieja. Antes el recálculo de B sellaba la fila con una hora más reciente, su copia
     * ganaba a la de A y se perdían el concepto y el tipo de comercio nuevos: un movimiento antiguo no se vuelve a leer.
     */
    private suspend fun relecturaEnAYRecalculoEnB(iniciaA: Boolean) {
        conectadaEnBYSincronizada(iniciaA)
        a.reloj = 10_000
        assertEquals(1, bancosA.guardarMovimientos(cuenta, listOf(compra(mcc = "5651", texto = "COMPRA TARJ. ZARA GRAN VIA MADRID"))))
        movimientosA.recalcular()
        b.reloj = 20_000
        movimientosB.ponerPalabra(Categoria.REGALOS, "zara")
        assertEquals(1, movimientosB.recalcular())
        directa(iniciaA)
        // Tras unir, cada móvil recalcula (alCambiarMovimientos) con los mismos datos.
        movimientosA.recalcular()
        movimientosB.recalcular()
        for (m in listOf(a, b)) {
            val f = filaEn(m)
            assertEquals(m.id, "COMPRA TARJ. ZARA GRAN VIA MADRID", f.description)
            assertEquals(m.id, "5651", f.mcc)
            assertEquals(m.id, a.id, f.origen)
            assertEquals(m.id, Categoria.REGALOS.id, f.category)
            assertEquals(m.id, "regla", f.categorySource)
        }
        assertEquals(a.volcar("movements"), b.volcar("movements"))
        assertEquals(0, movimientosA.recalcular())
        assertEquals(0, movimientosB.recalcular())
    }

    @Test
    fun elRecalculoDeUnMovilNoPisaLaRelecturaDelBancoDelOtroSiIniciaQuienLeyo() = runBlocking {
        relecturaEnAYRecalculoEnB(iniciaA = true)
    }

    @Test
    fun elRecalculoDeUnMovilNoPisaLaRelecturaDelBancoDelOtroSiIniciaQuienRecalculo() = runBlocking {
        relecturaEnAYRecalculoEnB(iniciaA = false)
        // Otra sincronización no cambia nada.
        directa(iniciaA = true)
        assertEquals(a.volcar("movements"), b.volcar("movements"))
    }

    @Test
    fun elTraspasoQueVeUnMovilAlLeerLaOtraPataQuedaIgualEnLosDos() = runBlocking {
        // B tiene la salida; A conecta la otra cuenta y lee la entrada. El par lo deduce cada móvil al recalcular.
        conectadaEnBYSincronizada(iniciaA = true)
        val sesion = SesionBanco("sesion-inventada-2", "Banco Inventado", "ES", Instant.parse("2027-03-31T10:00:00Z"), emptyList())
        val otra = CuentaBanco("uid-inventado-2", "hash-inventado-2", "ES0088880000220000008765", "Titular Inventado", "Otra cuenta", null, "EUR")
        b.reloj = 10_000
        bancosB.guardarMovimientos(
            cuenta,
            listOf(
                Movimiento(
                    cuenta, "er:TRASPASO-1", LocalDate.parse("2026-10-05"), Dinero(-20_000), "TRANSFERENCIA A LUIS", null,
                    OrigenMovimiento.BANCO, null, null, null, cuentaOtraParte = "ES00 8888 0000 2200 0000 8765",
                ),
            ),
        )
        movimientosB.recalcular()
        directa(iniciaA = true)
        movimientosA.recalcular()
        a.reloj = 20_000
        val cuenta2 = bancosA.guardarCuentaConectada(sesion, otra, Persona.P1, emptyList())
        bancosA.guardarMovimientos(
            cuenta2,
            listOf(
                Movimiento(
                    cuenta2, "er:TRASPASO-2", LocalDate.parse("2026-10-05"), Dinero(20_000), "TRANSFERENCIA DE ANA", null,
                    OrigenMovimiento.BANCO, null, null, null,
                ),
            ),
        )
        movimientosA.recalcular()
        directa(iniciaA = true)
        // Cada móvil recalcula tras unir (alCambiarMovimientos): B no recibe el par de A, lo deduce.
        movimientosA.recalcular()
        movimientosB.recalcular()
        for (m in listOf(a, b)) {
            val patas = m.db.movimientos().movimientos().filter { it.id.startsWith("er:TRASPASO") }
            assertEquals(m.id, 2, patas.size)
            assertTrue(m.id, patas.all { it.category == Categoria.TRASPASO.id && it.pairId != null })
            assertEquals(m.id, 1, patas.map { it.pairId }.distinct().size)
        }
        assertEquals(a.volcar("movements"), b.volcar("movements"))
    }

    @Test
    fun losSaldosLeidosPorLosDosAntesDeSincronizarseSeJuntan() = runBlocking {
        conectadaEnBYSincronizada(iniciaA = true)
        // Caso del arreglo: los dos leen la cuenta, cada uno un día, antes de juntarse. Antes una lista pisaba a la otra.
        a.reloj = 10_000
        bancosA.guardarLectura(cuenta, lectura("2026-10-02", 100_000))
        ajustesA.asentar()
        b.reloj = 20_000
        bancosB.guardarLectura(cuenta, lectura("2026-10-03", 100_000))
        ajustesB.asentar()
        directa(iniciaA = true)
        val dias = listOf(LocalDate.parse("2026-10-02"), LocalDate.parse("2026-10-03"))
        for (repo in listOf(bancosA, bancosB)) {
            val leidos = withTimeout(10_000) { repo.saldosLeidos(cuenta).first { it.size == 2 } }
            assertEquals(dias, leidos.map { it.fecha })
        }
        // Cada móvil apunta en su lista: no hay ninguna común que se pise.
        assertNull(ajustesA.esperar()[RepositorioBancos.ID_SALDOS + cuenta])
        assertEquals(
            setOf(RepositorioBancos.idSaldos(cuenta, a.id), RepositorioBancos.idSaldos(cuenta, b.id)),
            ajustesB.esperar().keys.filter { it.startsWith(RepositorioBancos.ID_SALDOS) }.toSet(),
        )
    }
}
