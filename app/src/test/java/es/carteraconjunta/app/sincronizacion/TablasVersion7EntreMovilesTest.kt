package es.carteraconjunta.app.sincronizacion

import es.carteraconjunta.app.datos.AjustesCompartidos
import es.carteraconjunta.app.datos.db.NotaMovimientoE
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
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
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64

/**
 * Las tablas de la versión 7 (notas de los movimientos y ajustes compartidos) viajan
 * entre los dos móviles por el buzón cifrado, con la misma unión que las demás: de cada fila gana el último cambio.
 * Dos móviles enteros, cada uno con su base de datos en memoria. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TablasVersion7EntreMovilesTest {

    private val a = Movil("movil-a")
    private val b = Movil("movil-b")
    private val servicio = ServicioDePrueba()
    private val clave = ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { (it * 7 + 3).toByte() }))
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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

    /** Pasadas alternas por el buzón hasta que ninguno de los dos tiene nada que bajar ni que subir. */
    private fun porElBuzon() {
        repeat(6) {
            val ra = a.sincronizador.porBuzon(servicio)!!
            val rb = b.sincronizador.porBuzon(servicio)!!
            if (!ra.bajado && !ra.subido && !rb.bajado && !rb.subido) return
        }
        fail("Los móviles siguen subiendo o bajando bloques")
    }

    @Test
    fun unaNotaViajaYGanaElUltimoCambio() = runBlocking {
        a.db.notas().guardar(NotaMovimientoE("cta-1", "m1", "Cena de cumpleaños", "cumpleaños", 10, a.id))
        porElBuzon()
        assertEquals("Cena de cumpleaños", b.db.notas().buscar("cta-1", "m1")!!.note)

        // En el otro móvil se cambia la nota: llega de vuelta.
        b.db.notas().guardar(NotaMovimientoE("cta-1", "m1", "Cena de cumpleaños de Marta", "cumpleaños\ncenas", 20, b.id))
        porElBuzon()
        assertEquals("cumpleaños\ncenas", a.db.notas().buscar("cta-1", "m1")!!.tags)

        // Y si se quita, se quita en los dos.
        a.db.notas().guardar(a.db.notas().buscar("cta-1", "m1")!!.copy(actualizadoEn = 30, origen = a.id, borrado = true))
        porElBuzon()
        assertEquals(emptyList<NotaMovimientoE>(), b.db.notas().leer())
    }

    @Test
    fun unAjusteCompartidoHechoEnUnMovilSeVeEnElOtro() = runBlocking {
        var reloj = 100L
        val enA = AjustesCompartidos(a.db, ambito, { a.id }, { reloj++ })
        val enB = AjustesCompartidos(b.db, ambito, { b.id }, { reloj++ })
        enA.esperar()
        enA.guardar("buzon.url", "https://buzon.ejemplo.workers.dev")
        enA.asentar()
        porElBuzon()
        withTimeout(10_000) { enB.valor("buzon.url").first { it == "https://buzon.ejemplo.workers.dev" } }

        enB.quitar("buzon.url")
        enB.asentar()
        porElBuzon()
        withTimeout(10_000) { enA.valor("buzon.url").first { it == null } }
        assertNull(enA.valores.value["buzon.url"])
    }
}
