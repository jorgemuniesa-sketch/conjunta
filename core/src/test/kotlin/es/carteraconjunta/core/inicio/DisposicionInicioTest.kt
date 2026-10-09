package es.carteraconjunta.core.inicio

import es.carteraconjunta.core.inicio.TarjetaInicio.CUENTAS
import es.carteraconjunta.core.inicio.TarjetaInicio.DESTACADOS
import es.carteraconjunta.core.inicio.TarjetaInicio.DETALLE
import es.carteraconjunta.core.inicio.TarjetaInicio.ESTE_MES
import es.carteraconjunta.core.inicio.TarjetaInicio.EVOLUCION
import es.carteraconjunta.core.inicio.TarjetaInicio.GANANCIA
import es.carteraconjunta.core.inicio.TarjetaInicio.MERCADO
import es.carteraconjunta.core.inicio.TarjetaInicio.OBJETIVOS
import es.carteraconjunta.core.inicio.TarjetaInicio.PATRIMONIO
import es.carteraconjunta.core.inicio.TarjetaInicio.PROXIMOS
import es.carteraconjunta.core.inicio.TarjetaInicio.REPARTO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DisposicionInicioTest {

    private val fabrica = DisposicionInicio.POR_DEFECTO

    @Test
    fun deFabricaSalenTodasEnSuOrden() {
        assertEquals(TarjetaInicio.entries, fabrica.visibles)
        assertEquals(fabrica, DisposicionInicio.deTexto(null))
        assertEquals(fabrica, DisposicionInicio.deTexto("  "))
    }

    @Test
    fun ocultarQuitaLaTarjetaPeroLeGuardaElSitio() {
        val sinEvolucion = fabrica.mostrar(EVOLUCION, false)
        assertFalse(sinEvolucion.estaVisible(EVOLUCION))
        assertEquals(TarjetaInicio.entries - EVOLUCION, sinEvolucion.visibles)
        assertEquals(fabrica.orden, sinEvolucion.orden)
        assertEquals(fabrica, sinEvolucion.mostrar(EVOLUCION, true))
        // Ocultar dos veces o mostrar la que ya se ve no cambia nada.
        assertEquals(sinEvolucion, sinEvolucion.mostrar(EVOLUCION, false))
        assertEquals(fabrica, fabrica.mostrar(REPARTO, true))
    }

    @Test
    fun subirYBajarCambianConLaVecinaYNoSeSalenDeLaLista() {
        val arriba = fabrica.subir(MERCADO)
        assertEquals(listOf(MERCADO, PATRIMONIO) + TarjetaInicio.entries.drop(2), arriba.orden)
        assertFalse(arriba.puedeSubir(MERCADO))
        assertEquals(arriba, arriba.subir(MERCADO))
        assertEquals(fabrica, arriba.bajar(MERCADO))

        assertFalse(fabrica.puedeBajar(DETALLE))
        assertEquals(fabrica, fabrica.bajar(DETALLE))
        assertTrue(fabrica.puedeBajar(PATRIMONIO))
        assertEquals(TarjetaInicio.entries.dropLast(2) + listOf(DETALLE, GANANCIA), fabrica.subir(DETALLE).orden)
    }

    @Test
    fun seGuardaComoTextoYVuelveIgual() {
        val mia = fabrica.subir(ESTE_MES).mostrar(GANANCIA, false).bajar(PATRIMONIO).mostrar(DETALLE, false)
        assertEquals("mercado,patrimonio,este_mes,destacados,proximos,cuentas,objetivos,evolucion,reparto,-ganancia,-detalle", mia.aTexto())
        assertEquals(mia, DisposicionInicio.deTexto(mia.aTexto()))
        assertEquals(fabrica, DisposicionInicio.deTexto(fabrica.aTexto()))
    }

    @Test
    fun unTextoRaroNoFallaYLasTarjetasNuevasEntranEnSuSitio() {
        // Ids que ya no existen, repetidos y con espacios.
        val leida = DisposicionInicio.deTexto(" detalle , tarjeta_antigua,-patrimonio,detalle,,-")
        assertEquals(DETALLE, leida.orden.first())
        assertEquals(setOf(PATRIMONIO), leida.ocultas)
        assertEquals(TarjetaInicio.entries.toSet(), leida.orden.toSet())

        // Guardado cuando solo había tres tarjetas: las que llegaron después entran detrás de su anterior de fábrica.
        val antigua = DisposicionInicio.deTexto("reparto,patrimonio,-evolucion")
        assertEquals(
            listOf(REPARTO, GANANCIA, DETALLE, PATRIMONIO, MERCADO, DESTACADOS, ESTE_MES, PROXIMOS, CUENTAS, OBJETIVOS, EVOLUCION),
            antigua.orden,
        )
        assertEquals(setOf(EVOLUCION), antigua.ocultas)
        assertTrue(antigua.estaVisible(ESTE_MES))

        // Lo que guardó la versión anterior, cuando las cuentas tenían su pestaña: la tarjeta nueva entra tras «Este mes».
        val sinCuentas = DisposicionInicio.deTexto("este_mes,patrimonio,-evolucion,reparto,ganancia,detalle")
        assertEquals(
            listOf(ESTE_MES, PROXIMOS, CUENTAS, OBJETIVOS, PATRIMONIO, MERCADO, DESTACADOS, EVOLUCION, REPARTO, GANANCIA, DETALLE),
            sinCuentas.orden,
        )
        assertTrue(sinCuentas.estaVisible(CUENTAS))
    }

    @Test
    fun laTarjetaDeLaCuentaConjuntaQueYaNoExisteSeSaltaSinMoverLasDemas() {
        // Guardado con la versión 2, que tenía la tarjeta «Cuenta conjunta» (aquí, oculta): ya no sale y lo demás sigue igual.
        val conLaVieja = DisposicionInicio.deTexto(
            "patrimonio,mercado,destacados,este_mes,proximos,cuentas,-conjunta,objetivos,evolucion,reparto,ganancia,detalle",
        )
        assertEquals(DisposicionInicio.POR_DEFECTO, conLaVieja)
        assertTrue(TarjetaInicio.entries.none { it.id == "conjunta" })
    }
}
