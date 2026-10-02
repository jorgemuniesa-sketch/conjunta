package es.carteraconjunta.app.sincronizacion

import es.carteraconjunta.app.bancos.RepositorioBancos
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.CuentaBanco
import es.carteraconjunta.core.banco.LectorCuenta
import es.carteraconjunta.core.banco.SaldoCuenta
import es.carteraconjunta.core.banco.SesionBanco
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import es.carteraconjunta.core.sincronizacion.MarcaDeAgua
import es.carteraconjunta.core.sincronizacion.Rol
import es.carteraconjunta.core.sincronizacion.Union
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.util.Base64

/**
 * El alias y el titular de una cuenta, cambiados en un móvil, no vuelven atrás aunque el otro lea el banco antes de
 * recibir el cambio. Dos móviles enteros (Room y secretos en memoria) con el repositorio de bancos de la app, por el
 * buzón y directamente, en los dos órdenes. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AliasDeCuentaTest {

    private val a = Movil("movil-a")
    private val b = Movil("movil-b")
    private val servicio = ServicioDePrueba()
    private val clave = ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { (it * 5 + 2).toByte() }))

    // Cada escritura lleva una hora distinta y creciente, como con el reloj de cambios de la app.
    private val bancosA = RepositorioBancos(a.db, { a.id }, { a.reloj++ })
    private val bancosB = RepositorioBancos(b.db, { b.id }, { b.reloj++ })
    private lateinit var cuenta: String

    @Before
    fun emparejar() {
        a.emparejados.guardar(Emparejado(b.id, clave))
        b.emparejados.guardar(Emparejado(a.id, clave))
    }

    @After
    fun cerrar() {
        a.cerrar()
        b.cerrar()
    }

    private fun pasaA() = a.sincronizador.porBuzon(servicio)!!

    private fun pasaB() = b.sincronizador.porBuzon(servicio)!!

    private fun hastaQuedarQuietos(maximo: Int = 8) {
        repeat(maximo) {
            val ra = pasaA()
            val rb = pasaB()
            if (!ra.bajado && !ra.subido && !rb.bajado && !rb.subido) return
        }
        fail("Tras $maximo rondas los móviles siguen subiendo o bajando bloques")
    }

    /** Sincronización directa (la de la wifi o la de estar juntos), iniciando A o B. */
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

    private fun lectura(centimos: Long) =
        LectorCuenta.Lectura(SaldoCuenta(Dinero(centimos), "EUR", "CLBD", LocalDate.of(2026, 10, 1)), emptyList(), 1, true)

    private suspend fun cuentaEn(m: Movil): CuentaE = m.db.bancos().cuenta(cuenta)!!

    /** B conecta la cuenta y la lee del banco. */
    private suspend fun conectarEnB() {
        val sesion = SesionBanco("sesion-inventada", "Ibercaja", "ES", Instant.parse("2027-03-31T10:00:00Z"), emptyList())
        val delBanco = CuentaBanco("uid-inventado", "hash-inventado", "ES0099990000110000004321", "Titular Inventado", "Cuenta de prueba", null, "EUR")
        cuenta = bancosB.guardarCuentaConectada(sesion, delBanco, Persona.P2, emptyList())
        bancosB.guardarLectura(cuenta, lectura(100_000))
    }

    /** A cambia el alias y el titular y B, que aún no lo ha recibido, lee después el banco. */
    private suspend fun aliasEnAYLecturaPosteriorEnB() {
        assertEquals(100_000L, cuentaEn(a).balanceCents)
        a.reloj = 10_000
        bancosA.cambiarAlias(cuenta, "Casa")
        bancosA.cambiarTitular(cuenta, Titular.P1)
        b.reloj = 20_000
        bancosB.guardarLectura(cuenta, lectura(250_000))
        assertNull(cuentaEn(b).alias)
        assertTrue(cuentaEn(b).actualizadoEn > cuentaEn(a).ajustesEn)
    }

    private suspend fun losDosAcabanConElAliasNuevoYElSaldoMasReciente() {
        for (m in listOf(a, b)) {
            val c = cuentaEn(m)
            assertEquals(m.id, "Casa", c.alias)
            assertEquals(m.id, "p1", c.owner)
            assertEquals(m.id, 250_000L, c.balanceCents)
            // Cada parte conserva la hora y el móvil de quien la cambió.
            assertEquals(m.id, b.id, c.origen)
            assertEquals(m.id, a.id, c.ajustesOrigen)
        }
        assertEquals(a.volcar("accounts"), b.volcar("accounts"))
    }

    @Test
    fun porElBuzonSiPasaPrimeroQuienCambioElAlias() = runTest {
        conectarEnB()
        hastaQuedarQuietos()
        aliasEnAYLecturaPosteriorEnB()
        pasaA()
        assertEquals(1, pasaB().cambiados)
        hastaQuedarQuietos()
        losDosAcabanConElAliasNuevoYElSaldoMasReciente()
    }

    @Test
    fun porElBuzonSiPasaPrimeroQuienLeyoElBanco() = runTest {
        conectarEnB()
        hastaQuedarQuietos()
        aliasEnAYLecturaPosteriorEnB()
        pasaB()
        assertEquals(1, pasaA().cambiados)
        // A recibe el saldo sin perder su alias. La fila es ahora «de B», y aun así el alias tiene que volver a B.
        assertEquals("Casa", cuentaEn(a).alias)
        assertEquals(250_000L, cuentaEn(a).balanceCents)
        assertEquals(b.id, cuentaEn(a).origen)
        hastaQuedarQuietos()
        losDosAcabanConElAliasNuevoYElSaldoMasReciente()

        // Otra ronda no cambia nada.
        assertEquals(0, pasaA().cambiados)
        assertEquals(0, pasaB().cambiados)
    }

    @Test
    fun directamenteSiIniciaQuienCambioElAlias() = runTest {
        conectarEnB()
        directa(iniciaA = true)
        aliasEnAYLecturaPosteriorEnB()
        directa(iniciaA = true)
        losDosAcabanConElAliasNuevoYElSaldoMasReciente()
    }

    @Test
    fun directamenteSiIniciaQuienLeyoElBanco() = runTest {
        conectarEnB()
        directa(iniciaA = false)
        aliasEnAYLecturaPosteriorEnB()
        directa(iniciaA = false)
        losDosAcabanConElAliasNuevoYElSaldoMasReciente()
        // Y mezclando después con el buzón tampoco cambia nada.
        hastaQuedarQuietos()
        losDosAcabanConElAliasNuevoYElSaldoMasReciente()
    }

    @Test
    fun cambiarElAliasNoPisaElSaldoQueElOtroLeyoAntesYAunNoHabiaLlegado() = runTest {
        conectarEnB()
        hastaQuedarQuietos()
        // Al revés: B lee el banco y A, con la fila antigua, cambia el alias después.
        b.reloj = 20_000
        bancosB.guardarLectura(cuenta, lectura(250_000))
        a.reloj = 30_000
        bancosA.cambiarAlias(cuenta, "Casa")
        bancosA.cambiarTitular(cuenta, Titular.P1)
        assertEquals(100_000L, cuentaEn(a).balanceCents)
        hastaQuedarQuietos()
        losDosAcabanConElAliasNuevoYElSaldoMasReciente()
    }

    @Test
    fun cambiarAliasOTitularSellaSoloLosAjustesYLoDemasLosConserva() = runTest {
        conectarEnB()
        val antes = cuentaEn(b)
        assertEquals(0L, antes.ajustesEn)
        assertEquals("", antes.ajustesOrigen)

        b.reloj = 5_000
        bancosB.cambiarAlias(cuenta, "  Casa  ")
        val conAlias = cuentaEn(b)
        assertEquals(antes.copy(alias = "Casa", ajustesEn = 5_000, ajustesOrigen = b.id), conAlias)
        // Sin cambio no se reescribe ni se vuelve a sellar.
        bancosB.cambiarAlias(cuenta, "Casa")
        bancosB.cambiarTitular(cuenta, Titular.CONJUNTA)
        assertEquals(conAlias, cuentaEn(b))
        bancosB.cambiarTitular(cuenta, Titular.P2)
        assertEquals(conAlias.copy(owner = "p2", ajustesEn = 5_001), cuentaEn(b))

        // Lo que viene del banco (lectura, estado, reconectar) no toca el alias, el titular ni su sello.
        bancosB.guardarLectura(cuenta, lectura(250_000))
        bancosB.marcarEstado(cuenta, EstadoCuenta.CADUCADA)
        val sesion = SesionBanco("otra-sesion-inventada", "Ibercaja", "ES", Instant.parse("2027-06-30T10:00:00Z"), emptyList())
        val delBanco = CuentaBanco("otro-uid-inventado", "hash-inventado", "ES0099990000110000004321", "Titular Inventado", "Cuenta de prueba", null, "EUR")
        assertEquals(cuenta, bancosB.guardarCuentaConectada(sesion, delBanco, Persona.P1, emptyList()))
        with(cuentaEn(b)) {
            assertEquals("Casa", alias)
            assertEquals("p2", owner)
            assertEquals(5_001L, ajustesEn)
            assertEquals(b.id, ajustesOrigen)
            assertEquals(250_000L, balanceCents)
            assertTrue(actualizadoEn > 5_001)
        }
    }

    @Test
    fun laFilaSeOfreceAlOtroPorSusAjustesAunqueSuMarcaCubraElResto() = runTest {
        conectarEnB()
        hastaQuedarQuietos()
        a.reloj = 10_000
        bancosA.cambiarAlias(cuenta, "Casa")
        // La marca de B ya cubre lo del banco (que hizo él): la fila sale igual, por el alias que cambió A.
        val marcaDeB = MarcaDeAgua(mapOf(b.id to 999_999L))
        val ofrecidas = a.datos.registrosDesde(marcaDeB).toList()
        assertEquals(listOf("accounts"), ofrecidas.map { it.tabla })
        assertEquals(ofrecidas, Union.paraEnviar(ofrecidas.asSequence(), marcaDeB, b.id))
        // Cuando la marca de B cubre también ese cambio, ya no se le envía.
        val yaLoTiene = MarcaDeAgua(mapOf(b.id to 999_999L, a.id to 10_001L))
        assertTrue(Union.paraEnviar(a.datos.registrosDesde(yaLoTiene), yaLoTiene, b.id).isEmpty())
    }
}
