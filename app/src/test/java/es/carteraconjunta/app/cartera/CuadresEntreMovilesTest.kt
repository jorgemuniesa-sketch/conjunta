package es.carteraconjunta.app.cartera

import es.carteraconjunta.app.bancos.RepositorioBancos
import es.carteraconjunta.app.sincronizacion.Movil
import es.carteraconjunta.app.sincronizacion.ServicioDePrueba
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Base64

/**
 * Los cuadres con Trade Republic y el ajuste «solo para invertir» de una cuenta viajan entre los dos móviles: dos
 * móviles enteros, cada uno con su base de datos en memoria, que se ponen al día por el buzón cifrado. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CuadresEntreMovilesTest {

    private val a = Movil("movil-a")
    private val b = Movil("movil-b")
    private val servicio = ServicioDePrueba()
    private val clave = ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { (it * 11 + 1).toByte() }))

    private val enA = RepositorioCartera(a.db, { a.id }, { a.reloj++ })
    private val enB = RepositorioCartera(b.db, { b.id }, { b.reloj++ })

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

    /** Pasadas alternas por el buzón hasta que ninguno de los dos tiene nada que bajar ni que subir. */
    private fun porElBuzon() {
        repeat(6) {
            val ra = a.sincronizador.porBuzon(servicio)!!
            val rb = b.sincronizador.porBuzon(servicio)!!
            if (!ra.bajado && !ra.subido && !rb.bajado && !rb.subido) return
        }
        fail("Los móviles siguen subiendo o bajando bloques")
    }

    private fun cuenta(m: Movil, saldoCentimos: Long, actualizadoEn: Long) = m.insertar(
        "accounts",
        mapOf(
            "id" to "tr", "bank" to "Trade Republic", "country" to "ES", "name" to "Efectivo", "currency" to "EUR",
            "owner" to "p1", "connected_by" to "p1", "balance_cents" to saldoCentimos, "status" to "activa",
            "identification_hash" to "hash-tr", "actualizado_en" to actualizadoEn, "origen" to m.id, "borrado" to false,
            "ajustes_en" to 0L, "ajustes_origen" to "",
        ),
    )

    @Test
    fun unCuadreHechoEnUnMovilCuentaEnElOtro() = runBlocking {
        val cuadre = Cuadre(Persona.P1, "IE00B4L5Y983", LocalDate.of(2026, 10, 4), BigDecimal("147.1016"), BigDecimal("90.12"))
        enA.guardarCuadres(listOf(cuadre))
        assertTrue(enB.cuadres.first().isEmpty())

        porElBuzon()

        assertEquals(listOf(cuadre), enB.cuadres.first())
        assertEquals(a.volcar("share_checks"), b.volcar("share_checks"))

        // B lo corrige el mismo día (se equivocó de cifra) y después lo borra: A ve cada cambio.
        b.reloj = 5_000
        enB.guardarCuadres(listOf(cuadre.copy(participaciones = BigDecimal("147.2016"), precioMedio = null)))
        porElBuzon()
        val corregido = enA.cuadres.first().single()
        assertEquals(BigDecimal("147.2016"), corregido.participaciones)
        assertNull(corregido.precioMedio)

        b.reloj = 9_000
        enB.borrarCuadre(cuadre)
        porElBuzon()
        assertTrue(enA.cuadres.first().isEmpty())
        assertEquals(a.volcar("share_checks"), b.volcar("share_checks"))
    }

    @Test
    fun decirQueConLaCuentaTambienSePagaLlegaAunqueElOtroMovilLeaElBancoDespues() = runBlocking {
        cuenta(a, 150_000, 500)
        porElBuzon()
        assertNull(b.volcar("accounts").single()["invest_only"])

        // A dice que con esa cuenta también se paga; B, sin haberlo recibido, lee el banco más tarde.
        a.reloj = 2_000
        RepositorioBancos(a.db, { a.id }, { a.reloj++ }).cambiarSoloInversion("tr", false)
        cuenta(b, 180_000, 8_000)
        porElBuzon()

        // En los dos queda el saldo de la lectura más reciente y lo que dijo A sobre la cuenta.
        for (m in listOf(a, b)) {
            val fila = m.volcar("accounts").single()
            assertEquals(180_000L, fila["balance_cents"])
            assertEquals(0L, fila["invest_only"])
            assertEquals("movil-a", fila["ajustes_origen"])
        }
        assertEquals(a.volcar("accounts"), b.volcar("accounts"))
    }
}
