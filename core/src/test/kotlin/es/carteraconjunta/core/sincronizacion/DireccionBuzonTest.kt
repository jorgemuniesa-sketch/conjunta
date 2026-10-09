package es.carteraconjunta.core.sincronizacion

import org.junit.Assert.assertEquals
import org.junit.Test

/** La dirección del buzón como la pega una persona. Direcciones inventadas. */
class DireccionBuzonTest {

    private fun valida(texto: String) = (DireccionBuzon.leer(texto) as? DireccionLeida.Valida)?.url

    private fun fallo(texto: String) = (DireccionBuzon.leer(texto) as? DireccionLeida.NoValida)?.fallo

    private val limpia = "https://cartera-conjunta-buzon.ana.workers.dev"

    @Test
    fun laDireccionLimpiaSeQuedaIgual() {
        assertEquals(limpia, valida(limpia))
        // Leerla otra vez no la cambia.
        assertEquals(limpia, valida(valida(limpia)!!))
    }

    @Test
    fun sinEsquemaSeLePoneHttps() {
        assertEquals(limpia, valida("cartera-conjunta-buzon.ana.workers.dev"))
        assertEquals(limpia, valida("//cartera-conjunta-buzon.ana.workers.dev"))
    }

    @Test
    fun seQuitanEspaciosBarrasRutasYLoDeAlrededor() {
        assertEquals(limpia, valida("  https://cartera-conjunta-buzon.ana.workers.dev/  "))
        assertEquals(limpia, valida("https://cartera-conjunta-buzon.ana.workers.dev///"))
        assertEquals(limpia, valida("https://cartera-conjunta-buzon.ana.workers.dev/v1/buzones/abc/a?x=1#y"))
        // Partida en dos líneas al copiarla, con un espacio sin separación o uno de anchura cero.
        assertEquals(limpia, valida("https://cartera-conjunta-buzon.\nana.workers.dev"))
        assertEquals(limpia, valida(" cartera-conjunta-buzon.ana​.workers.dev\t"))
        // Entre comillas o ángulos, o al final de una frase.
        assertEquals(limpia, valida("«https://cartera-conjunta-buzon.ana.workers.dev»"))
        assertEquals(limpia, valida("<https://cartera-conjunta-buzon.ana.workers.dev>"))
        assertEquals(limpia, valida("cartera-conjunta-buzon.ana.workers.dev."))
        assertEquals(limpia, valida("\"cartera-conjunta-buzon.ana.workers.dev\","))
    }

    @Test
    fun mayusculasYPuertoDeSiempre() {
        assertEquals(limpia, valida("HTTPS://Cartera-Conjunta-Buzon.ANA.workers.dev"))
        assertEquals(limpia, valida("https://cartera-conjunta-buzon.ana.workers.dev:443/"))
        // Un puerto que no es el de siempre se conserva.
        assertEquals("https://buzon.ejemplo.es:8443", valida("buzon.ejemplo.es:8443/v1"))
    }

    @Test
    fun soloHttps() {
        assertEquals(FalloDireccion.SIN_HTTPS, fallo("http://cartera-conjunta-buzon.ana.workers.dev"))
        assertEquals(FalloDireccion.SIN_HTTPS, fallo("HTTP://cartera-conjunta-buzon.ana.workers.dev"))
        assertEquals(FalloDireccion.SIN_HTTPS, fallo("ftp://cartera-conjunta-buzon.ana.workers.dev"))
    }

    @Test
    fun loQueNoEsUnaDireccionSeRechaza() {
        assertEquals(FalloDireccion.VACIA, fallo(""))
        assertEquals(FalloDireccion.VACIA, fallo("   \n "))
        assertEquals(FalloDireccion.VACIA, fallo("«»"))
        listOf(
            "hola",
            "localhost",
            "localhost:8787",
            "192.168.1.20",
            "https://192.168.1.20",
            "https://[::1]",
            "buzon.ejemplo.123",
            "https://buzon_raro.ejemplo.es",
            "https://-buzon.ejemplo.es",
            "https//buzon.ejemplo.es",
            "buzon.ejemplo.es:puerto",
            "jorge@ejemplo.es",
            "https://usuario:clave@buzon.ejemplo.es",
            "https://",
            "https://buzon." + "a".repeat(64) + ".es",
            "b".repeat(3000) + ".es",
        ).forEach { assertEquals(it, FalloDireccion.NO_ES_DIRECCION, fallo(it)) }
    }

    @Test
    fun unDominioConTildesQuedaEnSuFormaDeInternet() {
        assertEquals("https://xn--buzn-sqa.ejemplo.es", valida("buzón.ejemplo.es"))
    }

    @Test
    fun paraEnsenarlaSinEsquema() {
        assertEquals("cartera-conjunta-buzon.ana.workers.dev", DireccionBuzon.sinEsquema(limpia))
        assertEquals("buzon.ejemplo.es:8443", DireccionBuzon.sinEsquema("https://buzon.ejemplo.es:8443"))
    }
}
