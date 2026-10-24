package es.carteraconjunta.core.inicio

import es.carteraconjunta.core.inicio.TarjetaInicio.COLCHON
import es.carteraconjunta.core.inicio.TarjetaInicio.CONJUNTA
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

    /** Lo que trae oculto la app: se enseña desde Personalizar. */
    private val ocultasDeFabrica = setOf(MERCADO, OBJETIVOS, COLCHON, EVOLUCION, REPARTO, GANANCIA, DETALLE)

    @Test
    fun deFabricaInicioEsCortoYLoDemasEstaEnSuSitioOculto() {
        // Lo que se mira cada día, con «Este mes» justo detrás del patrimonio.
        assertEquals(listOf(PATRIMONIO, ESTE_MES, DESTACADOS, PROXIMOS, CUENTAS, CONJUNTA), fabrica.visibles)
        assertEquals(TarjetaInicio.entries, fabrica.orden)
        assertEquals(ocultasDeFabrica, fabrica.ocultas)
        assertTrue(fabrica.general.esDeFabrica)
        assertEquals(fabrica, DisposicionInicio.deTexto(null))
        assertEquals(fabrica, DisposicionInicio.deTexto("  "))
    }

    @Test
    fun aQuienYaTieneSuInicioGuardadoNoSeLeCambiaNada() {
        // Lo que guardó la versión anterior con todas a la vista y en el orden de entonces: se queda tal cual.
        val todas = "patrimonio,mercado,destacados,este_mes,proximos,cuentas,conjunta,objetivos,colchon,evolucion,reparto,ganancia,detalle"
        val guardada = DisposicionInicio.deTexto(todas)
        assertEquals(listOf(PATRIMONIO, MERCADO, DESTACADOS, ESTE_MES, PROXIMOS, CUENTAS, CONJUNTA, OBJETIVOS, COLCHON, EVOLUCION, REPARTO, GANANCIA, DETALLE), guardada.visibles)
        assertTrue(guardada.ocultas.isEmpty())
        assertEquals(todas, guardada.aTexto())
        assertFalse(guardada.general.esDeFabrica)
    }

    @Test
    fun ocultarQuitaLaTarjetaPeroLeGuardaElSitio() {
        val sinCuentas = fabrica.mostrar(CUENTAS, false)
        assertFalse(sinCuentas.estaVisible(CUENTAS))
        assertEquals(fabrica.visibles - CUENTAS, sinCuentas.visibles)
        assertEquals(fabrica.orden, sinCuentas.orden)
        assertEquals(fabrica, sinCuentas.mostrar(CUENTAS, true))
        // Ocultar dos veces o mostrar la que ya se ve no cambia nada.
        assertEquals(sinCuentas, sinCuentas.mostrar(CUENTAS, false))
        assertEquals(fabrica, fabrica.mostrar(PATRIMONIO, true))
        // Una de las que vienen ocultas sale en su sitio al enseñarla.
        val conReparto = fabrica.mostrar(REPARTO, true)
        assertEquals(listOf(PATRIMONIO, ESTE_MES, DESTACADOS, PROXIMOS, CUENTAS, CONJUNTA, REPARTO), conReparto.visibles)
        assertFalse(conReparto.general.esDeFabrica)
    }

    @Test
    fun subirYBajarCambianConLaVecinaYNoSeSalenDeLaLista() {
        val arriba = fabrica.subir(ESTE_MES)
        assertEquals(listOf(ESTE_MES, PATRIMONIO) + TarjetaInicio.entries.drop(2), arriba.orden)
        assertFalse(arriba.puedeSubir(ESTE_MES))
        assertEquals(arriba, arriba.subir(ESTE_MES))
        assertEquals(fabrica, arriba.bajar(ESTE_MES))

        assertFalse(fabrica.puedeBajar(DETALLE))
        assertEquals(fabrica, fabrica.bajar(DETALLE))
        assertTrue(fabrica.puedeBajar(PATRIMONIO))
        assertEquals(TarjetaInicio.entries.dropLast(2) + listOf(DETALLE, GANANCIA), fabrica.subir(DETALLE).orden)
    }

    @Test
    fun seGuardaComoTextoYVuelveIgual() {
        val mia = fabrica.subir(ESTE_MES).mostrar(EVOLUCION, true).bajar(PATRIMONIO).mostrar(CUENTAS, false)
        assertEquals(
            "este_mes,destacados,patrimonio,proximos,-cuentas,conjunta,-mercado,-objetivos,-colchon,evolucion,-reparto,-ganancia,-detalle",
            mia.aTexto(),
        )
        assertEquals(mia, DisposicionInicio.deTexto(mia.aTexto()))
        assertEquals(fabrica, DisposicionInicio.deTexto(fabrica.aTexto()))
    }

    @Test
    fun unTextoRaroNoFallaYLasTarjetasNuevasEntranEnSuSitio() {
        // Ids que ya no existen, repetidos y con espacios. Lo que no dice el texto entra como viene de fábrica.
        val leida = DisposicionInicio.deTexto(" detalle , tarjeta_antigua,-patrimonio,detalle,,-")
        assertEquals(DETALLE, leida.orden.first())
        assertTrue(leida.estaVisible(DETALLE))
        assertEquals(ocultasDeFabrica - DETALLE + PATRIMONIO, leida.ocultas)
        assertEquals(TarjetaInicio.entries.toSet(), leida.orden.toSet())

        // Guardado cuando solo había tres tarjetas: las que llegaron después entran detrás de su anterior de fábrica, a la
        // vista u ocultas como vengan de fábrica.
        val antigua = DisposicionInicio.deTexto("reparto,patrimonio,-evolucion")
        assertEquals(
            listOf(REPARTO, GANANCIA, DETALLE, PATRIMONIO, ESTE_MES, DESTACADOS, PROXIMOS, CUENTAS, CONJUNTA, MERCADO, OBJETIVOS, COLCHON, EVOLUCION),
            antigua.orden,
        )
        assertEquals(setOf(EVOLUCION, GANANCIA, DETALLE, MERCADO, OBJETIVOS, COLCHON), antigua.ocultas)
        assertTrue(antigua.estaVisible(REPARTO))
        assertTrue(antigua.estaVisible(ESTE_MES))

        // Lo que guardó la versión de cuando las cuentas tenían su pestaña: la tarjeta nueva entra tras su anterior.
        val sinCuentas = DisposicionInicio.deTexto("este_mes,patrimonio,-evolucion,reparto,ganancia,detalle")
        assertEquals(
            listOf(ESTE_MES, DESTACADOS, PROXIMOS, CUENTAS, CONJUNTA, MERCADO, OBJETIVOS, COLCHON, PATRIMONIO, EVOLUCION, REPARTO, GANANCIA, DETALLE),
            sinCuentas.orden,
        )
        assertTrue(sinCuentas.estaVisible(CUENTAS))
        assertTrue(sinCuentas.estaVisible(REPARTO))
    }
}
