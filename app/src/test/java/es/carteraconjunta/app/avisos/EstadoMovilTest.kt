package es.carteraconjunta.app.avisos

import es.carteraconjunta.core.avisos.LectorCallado
import es.carteraconjunta.core.avisos.NivelUso
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalTime

/** Qué pide atención en *Estado de este móvil* y en qué orden. Datos inventados. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EstadoMovilTest {
    /** Martes 20 de octubre de 2026, 10:00 en Madrid. */
    private val ahora = Instant.parse("2026-10-20T08:00:00Z").toEpochMilli()
    private val hora = 60 * 60 * 1000L

    private val bien = EstadoMovil(
        ahora = ahora,
        sinOptimizar = true,
        fondoRestringido = false,
        nivel = NivelUso.DIARIA,
        conCuentas = true,
        lectura = ahora - 2 * hora,
        horaLectura = LocalTime.of(8, 0),
        emparejado = true,
        turno = TurnoWifi(ahora - hora, aTiempo = true),
        enCasa = ahora - 3 * hora,
        vpn = false,
        conTradeRepublic = true,
        permisoLector = true,
        lectorEnMarcha = true,
        ultimaNotificacion = ahora - hora,
        lectorCallado = null,
        versionEste = "1.0.42",
        versionOtro = "1.0.42",
        versionDistinta = false,
        otro = "Luis",
    )

    @Test
    fun todoEnOrden() {
        assertEquals(emptyList<Problema>(), bien.problemas)
    }

    @Test
    fun laBateriaOptimizadaSoloPideAtencionSiYaRetrasaAlgo() {
        val optimizada = bien.copy(sinOptimizar = false)
        assertEquals(emptyList<Problema>(), optimizada.problemas)
        assertEquals(listOf(Problema.BATERIA), optimizada.copy(nivel = NivelUso.OCASIONAL).problemas)
        // La lectura de las 8:00 llegó a las 13:40.
        val tarde = optimizada.copy(lectura = Instant.parse("2026-10-20T11:40:00Z").toEpochMilli(), ahora = ahora + 4 * hora)
        assertTrue(tarde.lecturaTarde)
        assertEquals(listOf(Problema.LECTURA_TARDE, Problema.BATERIA), tarde.problemas)
        // Sin restricción de batería, una lectura tarde se dice, pero no se culpa a la batería.
        assertEquals(listOf(Problema.LECTURA_TARDE), tarde.copy(sinOptimizar = true).problemas)
    }

    @Test
    fun unaLecturaQueLlevaDiasSinCorrerEstaParada() {
        val parada = bien.copy(lectura = ahora - 40 * hora)
        assertTrue(parada.lecturaParada)
        assertFalse(parada.lecturaTarde)
        assertEquals(listOf(Problema.LECTURA_PARADA), parada.problemas)
        // Sin cuentas no hay lectura que mirar.
        assertEquals(emptyList<Problema>(), parada.copy(conCuentas = false).problemas)
    }

    @Test
    fun loMasGravePrimero() {
        val mal = bien.copy(
            versionDistinta = true,
            vpn = true,
            enCasa = ahora - 48 * hora,
            fondoRestringido = true,
            lectorEnMarcha = false,
            turno = TurnoWifi(ahora - hora, aTiempo = false),
        )
        assertEquals(
            listOf(Problema.VERSION, Problema.VPN, Problema.RESTRINGIDA, Problema.LECTOR_PARADO, Problema.TURNO_TARDE),
            mal.problemas,
        )
        // Sin emparejar, ni la VPN ni los turnos de la wifi importan.
        assertEquals(listOf(Problema.VERSION, Problema.RESTRINGIDA, Problema.LECTOR_PARADO), mal.copy(emparejado = false).problemas)
    }

    @Test
    fun laVpnSoloSeCulpaSiNoOsEncontraisEnCasa() {
        // Caso: una VPN que deja pasar la red de casa, y os encontrasteis en la wifi hace 3 horas. No se dice nada.
        val conVpn = bien.copy(vpn = true)
        assertFalse(conVpn.vpnEstorba)
        assertEquals(emptyList<Problema>(), conVpn.problemas)
        // Dos días sin encontraros, o nunca: puede ser ella, y se dice.
        assertEquals(listOf(Problema.VPN), conVpn.copy(enCasa = ahora - 48 * hora).problemas)
        assertEquals(listOf(Problema.VPN), conVpn.copy(enCasa = 0).problemas)
        // Sin VPN, por mucho que lleve sin encontraros, no se culpa a ninguna.
        assertFalse(bien.copy(enCasa = 0).vpnEstorba)
    }

    @Test
    fun elLectorCalladoSoloCuentaSiElServicioEstaEnMarcha() {
        val callado = bien.copy(lectorCallado = LectorCallado(ahora - 96 * hora, 4, 3))
        assertEquals(listOf(Problema.LECTOR_CALLADO), callado.problemas)
        assertEquals(listOf(Problema.LECTOR_PARADO), callado.copy(lectorEnMarcha = false).problemas)
        assertTrue(Problema.LECTOR_CALLADO.deOtraFila)
    }
}
