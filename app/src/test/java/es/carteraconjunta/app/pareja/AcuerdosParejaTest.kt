package es.carteraconjunta.app.pareja

import es.carteraconjunta.app.cartera.BaseDePrueba
import es.carteraconjunta.app.datos.db.AjusteParejaE
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.pareja.AsignacionManual
import es.carteraconjunta.core.pareja.ClaveMovimiento
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Los acuerdos de la pareja: palabras propias y aportaciones asignadas a mano, en `pair_settings`. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AcuerdosParejaTest {

    private val base = BaseDePrueba()
    // Al cerrar la base de datos, lo que aún estuviera leyendo puede fallar: no es un fallo de la prueba.
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> })
    private val nombres = mapOf(Persona.P1 to "Ana", Persona.P2 to "Luis")

    @After
    fun cerrar() {
        runBlocking { ambito.coroutineContext.job.cancelAndJoin() }
        base.close()
    }

    /** Como al volver a abrir la app: lee lo que haya guardado. */
    private fun abrir() = AcuerdosPareja(base.db, ambito, base.origen, base.ahora) { nombres.getValue(it) }

    private fun leidos(acuerdos: AcuerdosPareja): AjustesPareja = runBlocking { withTimeout(5_000) { acuerdos.esperar() } }

    private fun asentar(acuerdos: AcuerdosPareja) = runBlocking { withTimeout(5_000) { acuerdos.asentar() } }

    private fun filas(): List<AjusteParejaE> = runBlocking {
        base.db.query("SELECT id, value, actualizado_en, origen, borrado FROM pair_settings ORDER BY id", null).use { c ->
            buildList { while (c.moveToNext()) add(AjusteParejaE(c.getString(0), c.getString(1), c.getLong(2), c.getString(3), c.getInt(4) != 0)) }
        }
    }

    @Test
    fun deFabricaNoHayPalabrasNiAsignaciones() {
        val ajustes = leidos(abrir())
        assertEquals(emptyList<String>(), ajustes.palabrasDe(Persona.P1))
        assertEquals(emptyList<String>(), ajustes.palabrasDe(Persona.P2))
        assertTrue(ajustes.asignaciones.isEmpty())
        assertEquals(AjustesPareja.DE_FABRICA, ajustes)
    }

    @Test
    fun lasPalabrasSeGuardanSinMayusculasNiTildesYEnSuOrden() {
        val acuerdos = abrir()
        assertEquals(ResultadoPalabraPropia.ANADIDA, acuerdos.anadirPalabra(Persona.P1, "  Talleres del   EBRO "))
        assertEquals(ResultadoPalabraPropia.ANADIDA, acuerdos.anadirPalabra(Persona.P1, "Fontanería"))
        assertEquals(ResultadoPalabraPropia.ANADIDA, acuerdos.anadirPalabra(Persona.P2, "gastos de casa"))
        // Se ven al momento, sin esperar a que se guarden.
        assertEquals(listOf("talleres del ebro", "fontaneria"), acuerdos.ajustes.value.palabrasDe(Persona.P1))
        assertEquals(listOf("gastos de casa"), acuerdos.ajustes.value.palabrasDe(Persona.P2))
        // Y una vez guardadas siguen igual y en el mismo orden.
        asentar(acuerdos)
        assertEquals(listOf("talleres del ebro", "fontaneria"), acuerdos.ajustes.value.palabrasDe(Persona.P1))
        assertEquals(listOf("talleres del ebro", "fontaneria"), leidos(abrir()).palabrasDe(Persona.P1))
    }

    @Test
    fun unaPalabraVaciaRepetidaODeLaOtraPersonaNoSeAnade() {
        val acuerdos = abrir()
        assertEquals(ResultadoPalabraPropia.VACIA, acuerdos.anadirPalabra(Persona.P1, "   "))
        acuerdos.anadirPalabra(Persona.P1, "taller")
        assertEquals(ResultadoPalabraPropia.YA_ESTA, acuerdos.anadirPalabra(Persona.P1, "TALLER"))
        // Su nombre ya cuenta: no hace falta como palabra.
        assertEquals(ResultadoPalabraPropia.YA_ESTA, acuerdos.anadirPalabra(Persona.P1, "ana"))
        // Una palabra de las dos no distinguiría a nadie.
        assertEquals(ResultadoPalabraPropia.DE_LA_OTRA, acuerdos.anadirPalabra(Persona.P2, "Taller"))
        assertEquals(ResultadoPalabraPropia.DE_LA_OTRA, acuerdos.anadirPalabra(Persona.P2, "Ana"))
        assertEquals(listOf("taller"), acuerdos.ajustes.value.palabrasDe(Persona.P1))
        assertEquals(emptyList<String>(), acuerdos.ajustes.value.palabrasDe(Persona.P2))
    }

    @Test
    fun unaPalabraLargaSeCorta() {
        val acuerdos = abrir()
        acuerdos.anadirPalabra(Persona.P1, "a".repeat(60))
        assertEquals(listOf("a".repeat(AcuerdosPareja.LARGO_MAXIMO)), acuerdos.ajustes.value.palabrasDe(Persona.P1))
    }

    @Test
    fun unaPalabraSeQuitaConMarcaYSePuedeVolverAPoner() {
        val acuerdos = abrir()
        acuerdos.anadirPalabra(Persona.P2, "gastos de casa")
        acuerdos.anadirPalabra(Persona.P2, "luisito")
        acuerdos.quitarPalabra(Persona.P2, "gastos de casa")
        // Quitar una que no está, o de la otra persona, no cambia nada.
        acuerdos.quitarPalabra(Persona.P1, "luisito")
        acuerdos.quitarPalabra(Persona.P2, "otra")
        assertEquals(listOf("luisito"), acuerdos.ajustes.value.palabrasDe(Persona.P2))
        asentar(acuerdos)
        // Quitar es marcar: la fila sigue, para que el borrado viaje al otro móvil.
        assertEquals(listOf("palabra:gastos de casa" to true, "palabra:luisito" to false), filas().map { it.id to it.borrado })

        // La palabra quitada vale ahora para la otra persona, y es una sola fila.
        assertEquals(ResultadoPalabraPropia.ANADIDA, acuerdos.anadirPalabra(Persona.P1, "Gastos de casa"))
        asentar(acuerdos)
        assertEquals(listOf("gastos de casa"), leidos(abrir()).palabrasDe(Persona.P1))
        assertEquals(2, filas().size)
        assertEquals("p1", filas().first().value)
    }

    @Test
    fun lasAsignacionesSePonenSeCambianYSeQuitan() {
        val acuerdos = abrir()
        val una = ClaveMovimiento("casa", "m1")
        val otra = ClaveMovimiento("casa", "m2")
        acuerdos.asignar(una, AsignacionManual.P1)
        acuerdos.asignar(otra, AsignacionManual.NO_ES)
        acuerdos.asignar(una, AsignacionManual.P2)
        assertEquals(mapOf(una to AsignacionManual.P2, otra to AsignacionManual.NO_ES), acuerdos.ajustes.value.asignaciones)
        acuerdos.asignar(otra, null)
        assertEquals(mapOf(una to AsignacionManual.P2), acuerdos.ajustes.value.asignaciones)
        asentar(acuerdos)
        assertEquals(mapOf(una to AsignacionManual.P2), acuerdos.ajustes.value.asignaciones)
        assertEquals(mapOf(una to AsignacionManual.P2), leidos(abrir()).asignaciones)
    }

    @Test
    fun cadaEscrituraSellaLaHoraYElMovil() {
        val acuerdos = abrir()
        val clave = ClaveMovimiento("casa", "m1")
        base.reloj = 5_000
        acuerdos.asignar(clave, AsignacionManual.P1)
        acuerdos.asignar(clave, AsignacionManual.P2)
        // Lo que no cambia nada no se escribe.
        acuerdos.asignar(clave, AsignacionManual.P2)
        asentar(acuerdos)
        assertEquals(listOf(AjusteParejaE(AcuerdosPareja.idDe(clave), "p2", 5_001, "movil-a")), filas())
    }

    @Test
    fun laFilaDelRepartoDeLaVersionDosSeIgnoraYNoSeToca() {
        // Una fila del reparto acordado, que ya no existe, guardada por la versión 2 o llegada del otro móvil.
        val vieja = AjusteParejaE(AcuerdosPareja.REPARTO, "70", 3, "movil-b")
        runBlocking { base.db.pareja().guardar(vieja) }
        val acuerdos = abrir()
        assertEquals(AjustesPareja.DE_FABRICA, leidos(acuerdos))
        acuerdos.anadirPalabra(Persona.P1, "taller")
        acuerdos.asignar(ClaveMovimiento("casa", "m1"), AsignacionManual.P2)
        asentar(acuerdos)
        // Sigue en la tabla tal cual, para que viaje como cualquier otra fila: ni se borra ni se reescribe.
        assertEquals(vieja, filas().single { it.id == AcuerdosPareja.REPARTO })
        assertEquals(3, filas().size)
    }

    @Test
    fun todoSeRecuerdaAlVolverAAbrir() {
        // Los identificadores de los bancos pueden traer cualquier carácter.
        val rara = ClaveMovimiento("cuenta|1", "ref \"2026\"\n<x>&\u0001/:")
        abrir().apply {
            anadirPalabra(Persona.P1, "Talleres del Ebro")
            anadirPalabra(Persona.P2, "gastos de casa")
            asignar(ClaveMovimiento("casa", "m1"), AsignacionManual.P2)
            asignar(rara, AsignacionManual.NO_ES)
            asentar(this)
        }
        val ajustes = leidos(abrir())
        assertEquals(listOf("talleres del ebro"), ajustes.palabrasDe(Persona.P1))
        assertEquals(listOf("gastos de casa"), ajustes.palabrasDe(Persona.P2))
        assertEquals(
            mapOf(ClaveMovimiento("casa", "m1") to AsignacionManual.P2, rara to AsignacionManual.NO_ES),
            ajustes.asignaciones,
        )
    }

    @Test
    fun loGuardadoQueNoSeEntiendeSeSaltaSinTumbarNada() {
        val filas = listOf(
            AjusteParejaE("reparto", "33", 1, "movil-b"),
            AjusteParejaE("palabra:gastos", "p2", 2, "movil-b"),
            AjusteParejaE("palabra:", "p2", 3, "movil-b"),
            AjusteParejaE("palabra:Con Mayúsculas", "p1", 4, "movil-b"),
            AjusteParejaE("palabra:taller", "p3", 5, "movil-b"),
            AjusteParejaE("palabra:" + "a".repeat(41), "p1", 6, "movil-b"),
            AjusteParejaE("palabra:quitada", "p1", 7, "movil-b", borrado = true),
            AjusteParejaE(AcuerdosPareja.idDe(ClaveMovimiento("casa", "m1")), "p1", 8, "movil-b"),
            AjusteParejaE(AcuerdosPareja.idDe(ClaveMovimiento("casa", "m2")), "quien", 9, "movil-b"),
            AjusteParejaE("asignacion:[\"corta\"]", "p1", 10, "movil-b"),
            AjusteParejaE("asignacion:esto no es una lista", "p1", 11, "movil-b"),
            AjusteParejaE("otra cosa", "7", 12, "movil-b"),
        )
        val ajustes = AcuerdosPareja.deFilas(filas)
        assertEquals(emptyList<String>(), ajustes.palabrasDe(Persona.P1))
        assertEquals(listOf("gastos"), ajustes.palabrasDe(Persona.P2))
        assertEquals(mapOf(ClaveMovimiento("casa", "m1") to AsignacionManual.P1), ajustes.asignaciones)
    }

    @Test
    fun loQueLlegaDelOtroMovilSeVeSinVolverAAbrir() = runBlocking {
        val acuerdos = abrir()
        leidos(acuerdos)
        // Así escribe la sincronización: directamente en la tabla.
        base.db.pareja().guardar(AjusteParejaE("palabra:nerea", "p2", 9_000, "movil-b"))
        base.db.pareja().guardar(AjusteParejaE(AcuerdosPareja.idDe(ClaveMovimiento("casa", "m9")), "p1", 9_001, "movil-b"))
        val ajustes = withTimeout(5_000) { acuerdos.ajustes.first { it.asignaciones.isNotEmpty() && it.palabrasDe(Persona.P2).isNotEmpty() } }
        assertEquals(listOf("nerea"), ajustes.palabrasDe(Persona.P2))
        assertEquals(mapOf(ClaveMovimiento("casa", "m9") to AsignacionManual.P1), ajustes.asignaciones)
    }

    @Test
    fun lasReglasLlevanLosNombresLasPalabrasYLoAsignado() {
        val acuerdos = abrir()
        acuerdos.anadirPalabra(Persona.P2, "gastos de casa")
        acuerdos.asignar(ClaveMovimiento("casa", "m1"), AsignacionManual.P1)
        val reglas = acuerdos.ajustes.value.reglas(nombres)
        assertEquals(listOf("ana"), reglas.pistasDe(Persona.P1))
        assertEquals(listOf("luis", "gastos de casa"), reglas.pistasDe(Persona.P2))
        assertEquals(AsignacionManual.P1, reglas.asignaciones[ClaveMovimiento("casa", "m1")])
    }
}
