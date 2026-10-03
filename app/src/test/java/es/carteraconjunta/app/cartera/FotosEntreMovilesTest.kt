package es.carteraconjunta.app.cartera

import es.carteraconjunta.app.datos.db.FotoE
import es.carteraconjunta.app.sincronizacion.Movil
import es.carteraconjunta.app.sincronizacion.ServicioDePrueba
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.util.Base64

/**
 * Las fotos diarias viajan entre los dos móviles: el que se instala después enseña la misma evolución que el primero,
 * y dos móviles con los mismos datos no se pisan la foto del día sin parar. Dos móviles enteros, cada uno con su base
 * de datos en memoria, que se ponen al día por el buzón cifrado. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FotosEntreMovilesTest {

    private val a = Movil("movil-a")
    private val b = Movil("movil-b")
    private val servicio = ServicioDePrueba()
    private val clave = ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { (it * 3 + 5).toByte() }))

    /** Viernes 2 de octubre de 2026 a mediodía en Madrid. */
    private val instante: Instant = Instant.parse("2026-10-02T10:00:00Z")
    private val enA = panel(a)
    private val enB = panel(b)

    private fun panel(m: Movil) = RepositorioPanel(m.db, { m.id }, { m.reloj++ }) { instante }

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
            "id" to "casa", "bank" to "Banco inventado", "country" to "ES", "name" to "Cuenta inventada", "currency" to "EUR",
            "owner" to "conjunta", "connected_by" to "p1", "balance_cents" to saldoCentimos, "status" to "activa",
            "identification_hash" to "hash-casa", "actualizado_en" to actualizadoEn, "origen" to m.id, "borrado" to false,
            "ajustes_en" to 0L, "ajustes_origen" to "",
        ),
    )

    private fun fechas(m: Movil) = m.volcar("snapshots").map { it["date"] }

    private fun mismaTabla() = assertEquals(a.volcar("snapshots"), b.volcar("snapshots"))

    @Test
    fun elMovilQueLlegaDespuesRecibeLaEvolucionDelPrimero() = runBlocking {
        // A lleva meses con la app: tiene fotos de antes de que viajaran, sin hora ni origen.
        a.sql.execSQL(
            "INSERT INTO snapshots (date, portfolio_value_cents, invested_cents, p1_value_cents, p2_value_cents, cash_cents, estimated) " +
                "VALUES ('2026-07-03', 1000000, 900000, 600000, 400000, 123456, 0), ('2026-08-03', 1100000, 950000, 650000, 450000, 100000, 1)",
        )
        cuenta(a, 150_000, 500)
        a.reloj = 2_000
        enA.hacerFoto()
        // Al hacer la de hoy, las antiguas quedan selladas como suyas: sin eso no saldrían nunca hacia el otro.
        assertEquals(listOf("movil-a", "movil-a", "movil-a"), a.volcar("snapshots").map { it["origen"] })
        assertEquals(emptyList<Any?>(), fechas(b))

        porElBuzon()

        assertEquals(listOf("2026-07-03", "2026-08-03", "2026-10-02"), fechas(b))
        mismaTabla()
        assertEquals(listOf(1_000_000L, 1_100_000L, 0L), enB.fotos.first().map { it.valorCartera.centimos })

        // B tiene ya los mismos datos: su foto de hoy sale con las mismas cifras y no escribe nada, así que no hay
        // nada que devolver y la foto sigue siendo la de A.
        b.reloj = 9_000
        enB.hacerFoto()
        assertEquals("movil-a", b.volcar("snapshots").last()["origen"])
        val subidas = servicio.subidas
        porElBuzon()
        assertEquals(subidas, servicio.subidas)
        mismaTabla()
    }

    @Test
    fun siLasCifrasCambianEnUnMovilLaFotoDelDiaEsLaMasReciente() = runBlocking {
        cuenta(a, 150_000, 500)
        a.reloj = 2_000
        enA.hacerFoto()
        porElBuzon()
        assertEquals(150_000L, b.volcar("snapshots").single()["cash_cents"])

        // B lee el banco más tarde y el saldo ha cambiado: rehace la foto de hoy y es la que queda en los dos.
        cuenta(b, 180_000, 8_000)
        b.reloj = 9_000
        enB.hacerFoto()
        porElBuzon()
        assertEquals(180_000L, a.volcar("snapshots").single()["cash_cents"])
        assertEquals("movil-b", a.volcar("snapshots").single()["origen"])
        mismaTabla()

        // A recalcula con la cuenta ya recibida: mismas cifras, nada que escribir.
        a.reloj = 12_000
        enA.hacerFoto()
        assertEquals("movil-b", a.volcar("snapshots").single()["origen"])
        assertEquals(listOf(FotoE("2026-10-02", 0, 0, 0, 0, 180_000, false, 9_001, "movil-b")), a.db.cartera().fotos().first())
    }
}
