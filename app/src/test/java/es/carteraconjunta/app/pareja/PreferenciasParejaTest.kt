package es.carteraconjunta.app.pareja

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.pareja.AsignacionManual
import es.carteraconjunta.core.pareja.ClaveMovimiento
import es.carteraconjunta.core.pareja.Reparto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Los ajustes de pareja de este móvil: palabras propias, reparto acordado y aportaciones asignadas a mano. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PreferenciasParejaTest {

    private val contexto = ApplicationProvider.getApplicationContext<Context>()
    private val nombres = mapOf(Persona.P1 to "Ana", Persona.P2 to "Luis")

    /** Como al volver a abrir la app: lee lo que haya guardado. */
    private fun abrir() = PreferenciasPareja(contexto) { nombres.getValue(it) }

    @Test
    fun deFabricaNoHayPalabrasNiAsignacionesYElRepartoEsAPartesIguales() {
        val ajustes = abrir().ajustes.value
        assertEquals(emptyList<String>(), ajustes.palabrasDe(Persona.P1))
        assertEquals(emptyList<String>(), ajustes.palabrasDe(Persona.P2))
        assertEquals(Reparto.A_PARTES_IGUALES, ajustes.reparto)
        assertTrue(ajustes.asignaciones.isEmpty())
    }

    @Test
    fun lasPalabrasSeGuardanSinMayusculasNiTildesYEnSuOrden() {
        val prefs = abrir()
        assertEquals(ResultadoPalabraPropia.ANADIDA, prefs.anadirPalabra(Persona.P1, "  Talleres del   EBRO "))
        assertEquals(ResultadoPalabraPropia.ANADIDA, prefs.anadirPalabra(Persona.P1, "Fontanería"))
        assertEquals(ResultadoPalabraPropia.ANADIDA, prefs.anadirPalabra(Persona.P2, "gastos de casa"))
        assertEquals(listOf("talleres del ebro", "fontaneria"), prefs.ajustes.value.palabrasDe(Persona.P1))
        assertEquals(listOf("gastos de casa"), prefs.ajustes.value.palabrasDe(Persona.P2))
    }

    @Test
    fun unaPalabraVaciaRepetidaODeLaOtraPersonaNoSeAnade() {
        val prefs = abrir()
        assertEquals(ResultadoPalabraPropia.VACIA, prefs.anadirPalabra(Persona.P1, "   "))
        prefs.anadirPalabra(Persona.P1, "taller")
        assertEquals(ResultadoPalabraPropia.YA_ESTA, prefs.anadirPalabra(Persona.P1, "TALLER"))
        // Su nombre ya cuenta: no hace falta como palabra.
        assertEquals(ResultadoPalabraPropia.YA_ESTA, prefs.anadirPalabra(Persona.P1, "ana"))
        // Una palabra de las dos no distinguiría a nadie.
        assertEquals(ResultadoPalabraPropia.DE_LA_OTRA, prefs.anadirPalabra(Persona.P2, "Taller"))
        assertEquals(ResultadoPalabraPropia.DE_LA_OTRA, prefs.anadirPalabra(Persona.P2, "Ana"))
        assertEquals(listOf("taller"), prefs.ajustes.value.palabrasDe(Persona.P1))
        assertEquals(emptyList<String>(), prefs.ajustes.value.palabrasDe(Persona.P2))
    }

    @Test
    fun unaPalabraLargaSeCorta() {
        val prefs = abrir()
        prefs.anadirPalabra(Persona.P1, "a".repeat(60))
        assertEquals(listOf("a".repeat(PreferenciasPareja.LARGO_MAXIMO)), prefs.ajustes.value.palabrasDe(Persona.P1))
    }

    @Test
    fun unaPalabraSeQuita() {
        val prefs = abrir()
        prefs.anadirPalabra(Persona.P2, "gastos de casa")
        prefs.anadirPalabra(Persona.P2, "luisito")
        prefs.quitarPalabra(Persona.P2, "gastos de casa")
        // Quitar una que no está, o de la otra persona, no cambia nada.
        prefs.quitarPalabra(Persona.P1, "luisito")
        prefs.quitarPalabra(Persona.P2, "otra")
        assertEquals(listOf("luisito"), prefs.ajustes.value.palabrasDe(Persona.P2))
    }

    @Test
    fun lasAsignacionesSePonenSeCambianYSeQuitan() {
        val prefs = abrir()
        val una = ClaveMovimiento("casa", "m1")
        val otra = ClaveMovimiento("casa", "m2")
        prefs.asignar(una, AsignacionManual.P1)
        prefs.asignar(otra, AsignacionManual.NO_ES)
        prefs.asignar(una, AsignacionManual.P2)
        assertEquals(mapOf(una to AsignacionManual.P2, otra to AsignacionManual.NO_ES), prefs.ajustes.value.asignaciones)
        prefs.asignar(otra, null)
        assertEquals(mapOf(una to AsignacionManual.P2), prefs.ajustes.value.asignaciones)
    }

    @Test
    fun todoSeRecuerdaAlVolverAAbrir() {
        // Los identificadores de los bancos pueden traer cualquier carácter.
        val rara = ClaveMovimiento("cuenta|1", "ref \"2026\"\n<x>&\u0001")
        abrir().apply {
            anadirPalabra(Persona.P1, "Talleres del Ebro")
            anadirPalabra(Persona.P2, "gastos de casa")
            cambiarReparto(Reparto(70))
            asignar(ClaveMovimiento("casa", "m1"), AsignacionManual.P2)
            asignar(rara, AsignacionManual.NO_ES)
        }
        val ajustes = abrir().ajustes.value
        assertEquals(listOf("talleres del ebro"), ajustes.palabrasDe(Persona.P1))
        assertEquals(listOf("gastos de casa"), ajustes.palabrasDe(Persona.P2))
        assertEquals(Reparto(70), ajustes.reparto)
        assertEquals(
            mapOf(ClaveMovimiento("casa", "m1") to AsignacionManual.P2, rara to AsignacionManual.NO_ES),
            ajustes.asignaciones,
        )
    }

    @Test
    fun loGuardadoQueNoSeEntiendeSeSaltaSinTumbarNada() {
        contexto.getSharedPreferences(PreferenciasPareja.ARCHIVO, Context.MODE_PRIVATE).edit()
            .putString("palabras_p1", "esto no es una lista")
            .putString("palabras_p2", "[\"Gastos\", \"\", \"gastos\"]")
            .putInt("reparto_p1", 33)
            .putString("asignaciones", "[[\"casa\",\"m1\",\"p1\"],[\"casa\",\"m2\",\"quien\"],[\"corta\"],7]")
            .commit()
        val ajustes = abrir().ajustes.value
        assertEquals(emptyList<String>(), ajustes.palabrasDe(Persona.P1))
        assertEquals(listOf("gastos"), ajustes.palabrasDe(Persona.P2))
        assertEquals(Reparto.A_PARTES_IGUALES, ajustes.reparto)
        assertEquals(mapOf(ClaveMovimiento("casa", "m1") to AsignacionManual.P1), ajustes.asignaciones)
    }

    @Test
    fun lasReglasLlevanLosNombresLasPalabrasYLoAsignado() {
        val prefs = abrir()
        prefs.anadirPalabra(Persona.P2, "gastos de casa")
        prefs.asignar(ClaveMovimiento("casa", "m1"), AsignacionManual.P1)
        val reglas = prefs.ajustes.value.reglas(nombres)
        assertEquals(listOf("ana"), reglas.pistasDe(Persona.P1))
        assertEquals(listOf("luis", "gastos de casa"), reglas.pistasDe(Persona.P2))
        assertEquals(AsignacionManual.P1, reglas.asignaciones[ClaveMovimiento("casa", "m1")])
    }
}
