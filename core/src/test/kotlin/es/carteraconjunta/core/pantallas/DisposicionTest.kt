package es.carteraconjunta.core.pantallas

import es.carteraconjunta.core.inicio.DisposicionInicio
import es.carteraconjunta.core.inicio.TarjetaInicio
import es.carteraconjunta.core.pantallas.SeccionCartera.COSTE
import es.carteraconjunta.core.pantallas.SeccionCartera.CUADRE
import es.carteraconjunta.core.pantallas.SeccionCartera.ETF
import es.carteraconjunta.core.pantallas.SeccionCartera.GESTION
import es.carteraconjunta.core.pantallas.SeccionCartera.GRAFICO
import es.carteraconjunta.core.pantallas.SeccionCartera.MERCADO
import es.carteraconjunta.core.pantallas.SeccionCartera.PENDIENTE
import es.carteraconjunta.core.pantallas.SeccionCartera.PROYECCION
import es.carteraconjunta.core.pantallas.SeccionCartera.RESUMEN
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DisposicionTest {

    private val cartera = PantallaPersonalizable.CARTERA
    private val fabrica = cartera.deFabrica

    /** Una pantalla inventada de tres secciones, para ver cómo entran las que la app añada después. */
    private enum class Pieza(override val id: String, override val ocultable: Boolean = true) : SeccionPantalla {
        UNA("una"), FIJA("fija", ocultable = false), OTRA("otra"),
    }

    /** Otra inventada con una sección que la app trae oculta y otra que no se puede ocultar aunque lo diga. */
    private enum class ConOculta(override val id: String, override val ocultable: Boolean = true, override val visibleDeFabrica: Boolean = true) :
        SeccionPantalla {
        A("a"), B("b", visibleDeFabrica = false), C("c", ocultable = false, visibleDeFabrica = false),
    }

    @Test
    fun loQueLaAppTraeOcultoEstaEnSuSitioYVolverALoDeFabricaLoOculta() {
        val fabrica = Disposicion.deFabrica(ConOculta.entries)
        assertEquals(listOf(ConOculta.A, ConOculta.C), fabrica.visibles)
        assertEquals(setOf(ConOculta.B), fabrica.ocultas)
        assertTrue(fabrica.esDeFabrica)
        val conB = fabrica.mostrar(ConOculta.B, true)
        assertFalse(conB.esDeFabrica)
        assertEquals(fabrica, conB.deFabrica())
        // Lo guardado manda; lo que no estaba entra como viene de fábrica.
        assertEquals(ConOculta.entries, Disposicion.deTexto(ConOculta.entries, "a,b,c").visibles)
        assertEquals(setOf(ConOculta.B), Disposicion.deTexto(ConOculta.entries, "a,c").ocultas)
    }

    @Test
    fun deFabricaSalenTodasEnSuOrden() {
        assertEquals(SeccionCartera.entries, fabrica.visibles)
        assertTrue(fabrica.esDeFabrica)
        assertEquals(fabrica, cartera.deTexto(null))
        assertEquals(fabrica, cartera.deTexto(""))
        assertEquals(fabrica, cartera.deTexto("  "))
        // Cada pantalla, con todas sus secciones y cada id una sola vez.
        PantallaPersonalizable.TODAS.forEach { p ->
            assertEquals(p.id, p.secciones.filter { it.visibleDeFabrica }, p.deFabrica.visibles)
            assertTrue(p.id, p.deFabrica.esDeFabrica)
            assertEquals(p.id, p.secciones.size, p.secciones.map { it.id }.toSet().size)
            assertSame(p, PantallaPersonalizable.deId(p.id))
        }
        assertNull(PantallaPersonalizable.deId("pantalla_antigua"))
    }

    @Test
    fun ocultarQuitaLaSeccionPeroLeGuardaElSitio() {
        val sinCoste = fabrica.mostrar(COSTE, false)
        assertFalse(sinCoste.estaVisible(COSTE))
        assertFalse(sinCoste.esDeFabrica)
        assertEquals(SeccionCartera.entries - COSTE, sinCoste.visibles)
        assertEquals(fabrica.orden, sinCoste.orden)
        assertEquals(fabrica, sinCoste.mostrar(COSTE, true))
        // Ocultar dos veces o mostrar la que ya se ve no cambia nada.
        assertEquals(sinCoste, sinCoste.mostrar(COSTE, false))
        assertEquals(fabrica, fabrica.mostrar(ETF, true))
    }

    @Test
    fun loQueNoSePuedeOcultarSeMuevePeroSeVeSiempre() {
        assertFalse(PENDIENTE.ocultable)
        assertEquals(fabrica, fabrica.mostrar(PENDIENTE, false))
        // De fábrica va debajo del resumen; se puede subir por encima.
        assertEquals(listOf(RESUMEN, PENDIENTE), fabrica.orden.take(2))
        val arriba = fabrica.subir(PENDIENTE)
        assertEquals(listOf(PENDIENTE, RESUMEN), arriba.orden.take(2))
        // Ni un texto guardado a mano la oculta.
        val leida = cartera.deTexto("-pendiente,-resumen")
        assertTrue(leida.estaVisible(PENDIENTE))
        assertEquals(setOf(RESUMEN), leida.ocultas)
        assertFalse(SeccionMovimientos.LISTA.ocultable)
    }

    @Test
    fun subirYBajarCambianConLaVecinaYNoSeSalenDeLaLista() {
        val arriba = fabrica.subir(PENDIENTE)
        assertEquals(listOf(PENDIENTE, RESUMEN) + SeccionCartera.entries.drop(2), arriba.orden)
        assertFalse(arriba.puedeSubir(PENDIENTE))
        assertEquals(arriba, arriba.subir(PENDIENTE))
        assertEquals(fabrica, arriba.bajar(PENDIENTE))

        assertFalse(fabrica.puedeBajar(GESTION))
        assertEquals(fabrica, fabrica.bajar(GESTION))
        assertTrue(fabrica.puedeBajar(PENDIENTE))
        assertEquals(SeccionCartera.entries.dropLast(2) + listOf(GESTION, PROYECCION), fabrica.subir(GESTION).orden)
    }

    @Test
    fun seGuardaComoTextoYVuelveIgual() {
        val mia = fabrica.subir(ETF).mostrar(GRAFICO, false).subir(PENDIENTE).mostrar(GESTION, false)
        assertEquals("pendiente,resumen,etf,cuadre,mercado,-grafico,coste,proyeccion,-gestion", mia.aTexto())
        assertEquals(mia, cartera.deTexto(mia.aTexto()))
        assertEquals(fabrica, cartera.deTexto(fabrica.aTexto()))
        assertEquals(fabrica, mia.deFabrica())
        PantallaPersonalizable.TODAS.forEach { p -> assertEquals(p.deFabrica, p.deTexto(p.deFabrica.aTexto())) }
    }

    @Test
    fun unTextoRaroNoFallaYLasSeccionesNuevasEntranEnSuSitio() {
        // Ids que ya no existen, repetidos y con espacios.
        val leida = cartera.deTexto(" gestion , seccion_antigua,-resumen,gestion,,-")
        // Las que faltan entran detrás de su anterior de fábrica.
        assertEquals(listOf(GESTION, RESUMEN, PENDIENTE, CUADRE), leida.orden.take(4))
        assertEquals(setOf(RESUMEN), leida.ocultas)
        assertEquals(SeccionCartera.entries.toSet(), leida.orden.toSet())

        // Guardado cuando solo había tres secciones: las que llegaron después entran detrás de su anterior de fábrica.
        val antigua = cartera.deTexto("etf,pendiente,-coste")
        assertEquals(listOf(RESUMEN, ETF, MERCADO, GRAFICO, PENDIENTE, CUADRE, COSTE, PROYECCION, GESTION), antigua.orden)
        assertEquals(setOf(COSTE), antigua.ocultas)

        // La primera de fábrica, si falta, entra la primera.
        val sinUna = Disposicion.deTexto(Pieza.entries, "otra,-fija")
        assertEquals(listOf(Pieza.UNA, Pieza.OTRA, Pieza.FIJA), sinUna.orden)
        assertTrue(sinUna.ocultas.isEmpty())
    }

    @Test
    fun laPestanaDeEntradaEsInicioSiNoSeSabeOtra() {
        assertEquals(PestanaEntrada.INICIO, PestanaEntrada.deId(null))
        assertEquals(PestanaEntrada.INICIO, PestanaEntrada.deId("ajustes"))
        PestanaEntrada.entries.forEach { assertEquals(it, PestanaEntrada.deId(it.id)) }
    }

    @Test
    fun inicioEsUnaPantallaMasYGuardaLoMismoQueAntes() {
        val inicio = PantallaPersonalizable.INICIO
        val guardado = "este_mes,patrimonio,-evolucion,reparto,ganancia,detalle"
        // Lo mismo leído por la de Inicio y por la de cualquier pantalla, y el mismo texto al guardarlo.
        val general = inicio.deTexto(guardado)
        val deInicio = DisposicionInicio.deTexto(guardado)
        assertEquals(deInicio.orden, general.orden)
        assertEquals(deInicio.ocultas, general.ocultas)
        assertEquals(deInicio.aTexto(), general.aTexto())
        assertEquals(deInicio, DisposicionInicio.de(general))
        assertEquals(general, deInicio.general)
        assertEquals(DisposicionInicio.POR_DEFECTO.aTexto(), inicio.deFabrica.aTexto())
        assertEquals(TarjetaInicio.entries, inicio.secciones)
    }
}
