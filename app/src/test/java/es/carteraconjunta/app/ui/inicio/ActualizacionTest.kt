package es.carteraconjunta.app.ui.inicio

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Tirar para actualizar: las tres partes van en orden y de una en una, pedirlo dos veces no lanza dos, sin conexión no
 * se intenta nada y el resumen dice primero lo que más importa. Sin Android.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ActualizacionTest {

    private val hechas = mutableListOf<String>()

    private fun actualizador(
        hayRed: Boolean = true,
        bancos: suspend () -> FinPaso = { FinPaso.HECHO },
        precios: suspend () -> FinPaso = { FinPaso.NADA },
        buzon: suspend () -> FinPaso = { FinPaso.NADA },
    ) = ActualizadorInicio(
        hayRed = { hayRed },
        bancos = { hechas += "bancos"; bancos() },
        precios = { hechas += "precios"; precios() },
        buzon = { hechas += "buzon"; buzon() },
    )

    @Test
    fun leeLosBancosLosPreciosYElBuzonEnEseOrdenYDiceQueEstaAlDia() = runTest {
        val a = actualizador()
        assertEquals(EstadoActualizacion.Reposo, a.estado.value)

        assertEquals(ResultadoActualizar.AL_DIA, a.actualizar())

        assertEquals(listOf("bancos", "precios", "buzon"), hechas)
        assertEquals(EstadoActualizacion.Terminada(ResultadoActualizar.AL_DIA, 1), a.estado.value)
    }

    @Test
    fun elResultadoSeQuedaHastaQueSeDaPorVistoYCadaVezLlevaSuNumero() = runTest {
        val a = actualizador()
        a.actualizar()
        a.visto()
        assertEquals(EstadoActualizacion.Reposo, a.estado.value)

        a.actualizar()
        assertEquals(EstadoActualizacion.Terminada(ResultadoActualizar.AL_DIA, 2), a.estado.value)
    }

    @Test
    fun pedirloOtraVezMientrasEstaEnMarchaNoLanzaNadaNuevo() = runTest {
        val puerta = CompletableDeferred<Unit>()
        val a = actualizador(bancos = { puerta.await(); FinPaso.HECHO })

        val primera = async { a.actualizar() }
        runCurrent()
        assertEquals(EstadoActualizacion.EnCurso, a.estado.value)
        // La segunda no espera ni repite: se queda con la que ya está en marcha.
        assertNull(a.actualizar())
        assertEquals(listOf("bancos"), hechas)

        puerta.complete(Unit)
        assertEquals(ResultadoActualizar.AL_DIA, primera.await())
        assertEquals(listOf("bancos", "precios", "buzon"), hechas)
        // Y al terminar se puede volver a pedir.
        assertEquals(ResultadoActualizar.AL_DIA, a.actualizar())
    }

    @Test
    fun sinConexionNoSeIntentaNadaYSeDice() = runTest {
        val a = actualizador(hayRed = false)

        assertEquals(ResultadoActualizar.SIN_CONEXION, a.actualizar())

        assertEquals(emptyList<String>(), hechas)
    }

    @Test
    fun unFalloInesperadoEnUnaParteNoDejaLaPantallaActualizandoNiSeLlevaALasDemas() = runTest {
        val a = actualizador(bancos = { error("inesperado") }, buzon = { FinPaso.HECHO })

        assertEquals(ResultadoActualizar.BANCOS_CON_FALLOS, a.actualizar())

        assertEquals(listOf("bancos", "precios", "buzon"), hechas)
        assertEquals(EstadoActualizacion.Terminada(ResultadoActualizar.BANCOS_CON_FALLOS, 1), a.estado.value)
    }

    @Test
    fun sinCuentasNiPreciosPendientesNiEmparejarNoHayNadaQueActualizar() {
        assertEquals(ResultadoActualizar.NADA_QUE_ACTUALIZAR, ResultadoActualizar.de(FinPaso.NADA, FinPaso.NADA, FinPaso.NADA))
    }

    @Test
    fun conQueUnaParteHagaSuTrabajoEstaAlDia() {
        assertEquals(ResultadoActualizar.AL_DIA, ResultadoActualizar.de(FinPaso.HECHO, FinPaso.NADA, FinPaso.NADA))
        assertEquals(ResultadoActualizar.AL_DIA, ResultadoActualizar.de(FinPaso.NADA, FinPaso.HECHO, FinPaso.NADA))
        assertEquals(ResultadoActualizar.AL_DIA, ResultadoActualizar.de(FinPaso.NADA, FinPaso.NADA, FinPaso.HECHO))
    }

    @Test
    fun unBancoQueNoSeLeeMandaSobreTodoLoDemas() {
        assertEquals(ResultadoActualizar.BANCOS_CON_FALLOS, ResultadoActualizar.de(FinPaso.FALLO, FinPaso.HECHO, FinPaso.HECHO))
        assertEquals(ResultadoActualizar.BANCOS_CON_FALLOS, ResultadoActualizar.de(FinPaso.FALLO, FinPaso.SIGUE, FinPaso.SIN_RED))
    }

    @Test
    fun laFaltaDeConexionDeLosBancosODelBuzonSeDiceAntesQueLoQueSigueEnMarcha() {
        assertEquals(ResultadoActualizar.SIN_CONEXION, ResultadoActualizar.de(FinPaso.SIN_RED, FinPaso.SIGUE, FinPaso.NADA))
        assertEquals(ResultadoActualizar.SIN_CONEXION, ResultadoActualizar.de(FinPaso.HECHO, FinPaso.HECHO, FinPaso.SIN_RED))
    }

    @Test
    fun loQueTardaSigueEnSegundoPlano() {
        assertEquals(ResultadoActualizar.SIGUE_EN_SEGUNDO_PLANO, ResultadoActualizar.de(FinPaso.SIGUE, FinPaso.NADA, FinPaso.HECHO))
        assertEquals(ResultadoActualizar.SIGUE_EN_SEGUNDO_PLANO, ResultadoActualizar.de(FinPaso.HECHO, FinPaso.SIGUE, FinPaso.NADA))
        // Unos precios que esperan a la red o a un reintento llegan solos: no es «sin conexión».
        assertEquals(ResultadoActualizar.SIGUE_EN_SEGUNDO_PLANO, ResultadoActualizar.de(FinPaso.HECHO, FinPaso.SIN_RED, FinPaso.NADA))
    }

    @Test
    fun elFalloDelBuzonSeDiceSoloSiLoDemasHaIdoBien() {
        assertEquals(ResultadoActualizar.BUZON_CON_FALLO, ResultadoActualizar.de(FinPaso.HECHO, FinPaso.NADA, FinPaso.FALLO))
        assertEquals(ResultadoActualizar.BANCOS_CON_FALLOS, ResultadoActualizar.de(FinPaso.FALLO, FinPaso.NADA, FinPaso.FALLO))
    }
}
