package es.carteraconjunta.core.inicio

import es.carteraconjunta.core.inicio.TarjetaInicio.COLCHON
import es.carteraconjunta.core.inicio.TarjetaInicio.CONJUNTA
import es.carteraconjunta.core.inicio.TarjetaInicio.DESTACADOS
import es.carteraconjunta.core.inicio.TarjetaInicio.ESTE_MES
import es.carteraconjunta.core.inicio.TarjetaInicio.MERCADO
import es.carteraconjunta.core.inicio.TarjetaInicio.OBJETIVOS
import es.carteraconjunta.core.inicio.TarjetaInicio.PROXIMOS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DisposicionInicioTest {

    private val fabrica = DisposicionInicio.POR_DEFECTO

    /** Lo que trae oculto la app: se llega por el menú del final y se enseña desde Personalizar. */
    private val ocultasDeFabrica = setOf(CONJUNTA, COLCHON)

    @Test
    fun deFabricaInicioContestaALoQueSeQuiereSaberYLoDemasEstaOculto() {
        assertEquals(listOf(ESTE_MES, DESTACADOS, PROXIMOS, MERCADO, OBJETIVOS), fabrica.visibles)
        assertEquals(TarjetaInicio.entries, fabrica.orden)
        assertEquals(ocultasDeFabrica, fabrica.ocultas)
        assertTrue(fabrica.general.esDeFabrica)
        assertEquals(fabrica, DisposicionInicio.deTexto(null))
        assertEquals(fabrica, DisposicionInicio.deTexto("  "))
    }

    @Test
    fun ocultarQuitaLaTarjetaPeroLeGuardaElSitio() {
        val sinProximos = fabrica.mostrar(PROXIMOS, false)
        assertFalse(sinProximos.estaVisible(PROXIMOS))
        assertEquals(fabrica.visibles - PROXIMOS, sinProximos.visibles)
        assertEquals(fabrica.orden, sinProximos.orden)
        assertEquals(fabrica, sinProximos.mostrar(PROXIMOS, true))
        // Ocultar dos veces o mostrar la que ya se ve no cambia nada.
        assertEquals(sinProximos, sinProximos.mostrar(PROXIMOS, false))
        assertEquals(fabrica, fabrica.mostrar(ESTE_MES, true))
        // Una de las que vienen ocultas sale en su sitio al enseñarla.
        val conConjunta = fabrica.mostrar(CONJUNTA, true)
        assertEquals(fabrica.visibles + CONJUNTA, conConjunta.visibles)
        assertFalse(conConjunta.general.esDeFabrica)
    }

    @Test
    fun subirYBajarCambianConLaVecinaYNoSeSalenDeLaLista() {
        val arriba = fabrica.subir(DESTACADOS)
        assertEquals(listOf(DESTACADOS, ESTE_MES) + TarjetaInicio.entries.drop(2), arriba.orden)
        assertFalse(arriba.puedeSubir(DESTACADOS))
        assertEquals(arriba, arriba.subir(DESTACADOS))
        assertEquals(fabrica, arriba.bajar(DESTACADOS))

        assertFalse(fabrica.puedeBajar(COLCHON))
        assertEquals(fabrica, fabrica.bajar(COLCHON))
        assertTrue(fabrica.puedeBajar(ESTE_MES))
        assertEquals(TarjetaInicio.entries.dropLast(2) + listOf(COLCHON, CONJUNTA), fabrica.subir(COLCHON).orden)
    }

    @Test
    fun seGuardaComoTextoYVuelveIgual() {
        val mia = fabrica.subir(DESTACADOS).mostrar(COLCHON, true).bajar(ESTE_MES).mostrar(MERCADO, false)
        assertEquals("destacados,proximos,este_mes,-mercado,objetivos,-conjunta,colchon", mia.aTexto())
        assertEquals(mia, DisposicionInicio.deTexto(mia.aTexto()))
        assertEquals(fabrica, DisposicionInicio.deTexto(fabrica.aTexto()))
    }

    @Test
    fun unTextoRaroNoFallaYLasTarjetasNuevasEntranEnSuSitio() {
        // Ids que ya no existen (el patrimonio, que ahora va siempre arriba), repetidos y con espacios. Lo que no dice el texto entra como viene de fábrica.
        val leida = DisposicionInicio.deTexto(" colchon , patrimonio,evolucion,-este_mes,colchon,,-")
        assertEquals(COLCHON, leida.orden.first())
        assertTrue(leida.estaVisible(COLCHON))
        assertEquals(ocultasDeFabrica - COLCHON + ESTE_MES, leida.ocultas)
        assertEquals(TarjetaInicio.entries.toSet(), leida.orden.toSet())

        // Guardado cuando había menos: las que llegaron después entran detrás de su anterior de fábrica, a la vista u
        // ocultas como vengan de fábrica.
        val antigua = DisposicionInicio.deTexto("mercado,este_mes")
        assertEquals(listOf(MERCADO, OBJETIVOS, CONJUNTA, COLCHON, ESTE_MES, DESTACADOS, PROXIMOS), antigua.orden)
        assertEquals(ocultasDeFabrica, antigua.ocultas)
    }
}
