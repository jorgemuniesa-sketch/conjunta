package es.carteraconjunta.core.avisos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.Participaciones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Las reglas de *Estado de este móvil* y de sus avisos. Datos inventados. */
class EstadoDelMovilTest {

    private val madrid = ZoneId.of("Europe/Madrid")
    private val dia = 24L * 60 * 60 * 1000
    private fun hora(fecha: String, hhmm: String): Long =
        ZonedDateTime.of(LocalDate.parse(fecha), LocalTime.parse(hhmm), madrid).toInstant().toEpochMilli()

    @Test
    fun versionesSeComparanPorSusNumeros() {
        assertEquals(0, VersionApp.comparar("1.0.42", "1.0.42-prueba"))
        assertTrue(VersionApp.comparar("1.0.9", "1.0.10")!! < 0)
        assertTrue(VersionApp.comparar("1.1.0", "1.0.99")!! > 0)
        assertNull(VersionApp.comparar("1.0.42", null))
        assertNull(VersionApp.comparar("?", "1.0.1"))
    }

    @Test
    fun elNivelSinUsarEsElUltimoQueNoEsActiva() {
        // Android la pasa a «activa» al abrirla: lo que dice cómo la trata sin usarla es lo de antes.
        val cambios = listOf(3L to 40, 1L to 20, 5L to 10, 4L to 30)
        assertEquals(NivelUso.FRECUENTE, NivelUso.sinUsar(cambios))
        assertNull(NivelUso.sinUsar(listOf(1L to 10)))
        assertNull(NivelUso.sinUsar(emptyList()))
        assertEquals(NivelUso.RESTRINGIDA, NivelUso.deAndroid(45))
        assertTrue(NivelUso.OCASIONAL.retrasa)
        assertFalse(NivelUso.DIARIA.retrasa)
    }

    @Test
    fun unaCuentaSinLeerAvisaALosDosDias() {
        val ahora = hora("2026-10-20", "10:00")
        assertNull(ReglasEstado.diasSinLeer(ahora - dia, ahora))
        assertNull(ReglasEstado.diasSinLeer(ahora - 2 * dia + 1, ahora))
        assertEquals(2, ReglasEstado.diasSinLeer(ahora - 2 * dia, ahora))
        assertEquals(5, ReglasEstado.diasSinLeer(ahora - 5 * dia - 3, ahora))
        // Nunca leída: se lee al conectarla, no hay de cuándo contar.
        assertNull(ReglasEstado.diasSinLeer(null, ahora))
    }

    @Test
    fun lectorCalladoConPermisoTresDiasYDosMovimientosSinConcepto() {
        val ultima = hora("2026-10-16", "12:00")
        val ahora = hora("2026-10-20", "09:30")
        val sinConcepto = listOf(LocalDate.parse("2026-10-16"), LocalDate.parse("2026-10-17"), LocalDate.parse("2026-10-19"))
        val callado = ReglasEstado.lectorCallado(true, ultima, null, sinConcepto, ahora, madrid)!!
        assertEquals(3, callado.dias)
        // El del mismo día de la última leída no cuenta: pudo llegar antes que ella.
        assertEquals(2, callado.sinConcepto)

        // Sin permiso no se lee nada: eso lo dice su propia fila, no este aviso.
        assertNull(ReglasEstado.lectorCallado(false, ultima, null, sinConcepto, ahora, madrid))
        // Un movimiento suelto sin concepto puede no tener notificación.
        assertNull(ReglasEstado.lectorCallado(true, ultima, null, sinConcepto.take(2), ahora, madrid))
        // Con menos de tres días, aún no.
        assertNull(ReglasEstado.lectorCallado(true, ultima, null, sinConcepto, ultima + 2 * dia, madrid))
    }

    @Test
    fun lectorRecienActivadoCuentaDesdeQueSeActivo() {
        val ahora = hora("2026-10-20", "09:30")
        val movimientos = listOf(LocalDate.parse("2026-10-18"), LocalDate.parse("2026-10-19"))
        // Nunca ha leído ninguna y el permiso se vio dado ayer: aún no toca.
        assertNull(ReglasEstado.lectorCallado(true, null, ahora - dia, movimientos, ahora, madrid))
        // Ni uno ni otro: no se sabe de cuándo contar.
        assertNull(ReglasEstado.lectorCallado(true, null, null, movimientos, ahora, madrid))
        // Se activó hace 4 días y no ha leído ninguna.
        assertEquals(4, ReglasEstado.lectorCallado(true, null, ahora - 4 * dia, movimientos, ahora, madrid)?.dias)
    }

    @Test
    fun retrasoDeUnaTareaDiaria() {
        val ocho = LocalTime.of(8, 0)
        assertEquals(Duration.ofMinutes(4), ReglasEstado.retraso(hora("2026-10-20", "08:04"), ocho, madrid))
        assertEquals(Duration.ofHours(5).plusMinutes(40), ReglasEstado.retraso(hora("2026-10-20", "13:40"), ocho, madrid))
        // Un poco antes de su hora cuenta como a su hora; mucho antes es la de ayer, que llegó tardísimo.
        assertEquals(Duration.ZERO, ReglasEstado.retraso(hora("2026-10-20", "07:50"), ocho, madrid))
        assertEquals(Duration.ofHours(23), ReglasEstado.retraso(hora("2026-10-20", "07:00"), ocho, madrid))
        assertTrue(ReglasEstado.diariaParada(hora("2026-10-18", "08:00"), hora("2026-10-19", "20:01")))
        assertFalse(ReglasEstado.diariaParada(hora("2026-10-18", "08:00"), hora("2026-10-19", "19:59")))
    }

    @Test
    fun lasTareasDeFondoSeDicenConSuHora() {
        val ahora = hora("2026-10-22", "10:00")
        assertEquals("hoy a las 8:04", ReglasEstado.cuando(hora("2026-10-22", "08:04"), ahora, madrid))
        assertEquals("ayer a las 13:40", ReglasEstado.cuando(hora("2026-10-21", "13:40"), ahora, madrid))
        assertEquals("el lunes a la 1:05", ReglasEstado.cuando(hora("2026-10-19", "01:05"), ahora, madrid))
        assertEquals("el 3\u00A0oct", ReglasEstado.cuando(hora("2026-10-03", "08:00"), ahora, madrid))
        assertEquals("40\u00A0min", ReglasEstado.retrasoDicho(Duration.ofMinutes(40)))
        assertEquals("5\u00A0h y media", ReglasEstado.retrasoDicho(Duration.ofMinutes(5 * 60 + 40)))
        assertEquals("6\u00A0h", ReglasEstado.retrasoDicho(Duration.ofMinutes(5 * 60 + 50)))
    }

    private val isin = "IE00BK5BQT80"
    private fun compra(id: String, fecha: String, persona: Persona = Persona.P1) = Compra(
        id, persona, isin, "plan", LocalDate.parse(fecha), Dinero(5_000), BigDecimal("100"), LocalDate.parse(fecha),
        BigDecimal("0.5"), AsignacionCompra.PLAN,
    )
    private val partida = listOf(Participaciones(Persona.P1, isin, BigDecimal("10"), BigDecimal("90"), LocalDate.parse("2026-08-01"), OrigenParticipaciones.MANUAL))

    @Test
    fun carteraPorCuadrarALas4SemanasConCompras() {
        val compras = listOf(compra("a", "2026-08-05"), compra("b", "2026-08-12"), compra("c", "2026-08-19"), compra("l", "2026-08-12", Persona.P2))
        val hoy = LocalDate.parse("2026-08-29")
        val por = ReglasEstado.porCuadrar(Persona.P1, partida, compras, emptyList(), hoy, 28)!!
        assertEquals(LocalDate.parse("2026-08-01"), por.desde)
        assertEquals(28, por.dias)
        assertEquals(3, por.compras)
        // Un día antes, aún no.
        assertNull(ReglasEstado.porCuadrar(Persona.P1, partida, compras, emptyList(), hoy.minusDays(1), 28))
        // Sin compras desde el dato real no hay nada que cuadrar, por viejo que sea.
        assertNull(ReglasEstado.porCuadrar(Persona.P1, partida, emptyList(), emptyList(), hoy.plusDays(90), 28))
        // La otra persona no tiene nada: su móvil no avisa.
        assertNull(ReglasEstado.porCuadrar(Persona.P2, emptyList(), emptyList(), emptyList(), hoy, 28))
    }

    @Test
    fun unCuadreReciente() {
        val compras = listOf(compra("a", "2026-08-05"), compra("b", "2026-09-02"), compra("c", "2026-09-09"))
        val cuadre = listOf(Cuadre(Persona.P1, isin, LocalDate.parse("2026-08-30"), BigDecimal("10.5")))
        val hoy = LocalDate.parse("2026-09-20")
        assertNull(ReglasEstado.porCuadrar(Persona.P1, partida, compras, cuadre, hoy, 28))
        // A las cuatro semanas del cuadre, solo cuentan las compras de después de él.
        val tarde = ReglasEstado.porCuadrar(Persona.P1, partida, compras, cuadre, LocalDate.parse("2026-09-27"), 28)!!
        assertEquals(LocalDate.parse("2026-08-30"), tarde.desde)
        assertEquals(2, tarde.compras)
    }
}
