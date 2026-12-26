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
 * Tirar para actualizar: las dos partes van en orden y de una en una, pedirlo dos veces no lanza dos, sin conexión no
 * se intenta nada y el resumen dice primero lo que más importa. Sin Android.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ActualizacionTest {

    private val hechas = mutableListOf<String>()

    private fun actualizador(
        hayRed: Boolean = true,
        bancos: suspend () -> FinPaso = { FinPaso.HECHO },
        precios: suspend () -> FinPaso = { FinPaso.NADA },
    ) = ActualizadorInicio(
        hayRed = { hayRed },
        bancos = { hechas += "bancos"; bancos() },
        precios = { hechas += "precios"; precios() },
    )

    @Test
    fun leeLosBancosYLosPreciosEnEseOrdenYDiceQueEstaAlDia() = runTest {
        val a = actualizador()
        assertEquals(EstadoActualizacion.Reposo, a.estado.value)

        assertEquals(ResultadoActualizar.AL_DIA, a.actualizar())

        assertEquals(listOf("bancos", "precios"), hechas)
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
        assertEquals(listOf("bancos", "precios"), hechas)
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
        val a = actualizador(bancos = { error("inesperado") }, precios = { FinPaso.HECHO })

        assertEquals(ResultadoActualizar.BANCOS_CON_FALLOS, a.actualizar())

        assertEquals(listOf("bancos", "precios"), hechas)
        assertEquals(EstadoActualizacion.Terminada(ResultadoActualizar.BANCOS_CON_FALLOS, 1), a.estado.value)
    }

    @Test
    fun sinCuentasNiPreciosPendientesNoHayNadaQueActualizar() {
        assertEquals(ResultadoActualizar.NADA_QUE_ACTUALIZAR, ResultadoActualizar.de(FinPaso.NADA, FinPaso.NADA))
    }

    @Test
    fun conQueUnaParteHagaSuTrabajoEstaAlDia() {
        assertEquals(ResultadoActualizar.AL_DIA, ResultadoActualizar.de(FinPaso.HECHO, FinPaso.NADA))
        assertEquals(ResultadoActualizar.AL_DIA, ResultadoActualizar.de(FinPaso.NADA, FinPaso.HECHO))
    }

    @Test
    fun unBancoQueNoSeLeeMandaSobreTodoLoDemas() {
        assertEquals(ResultadoActualizar.BANCOS_CON_FALLOS, ResultadoActualizar.de(FinPaso.FALLO, FinPaso.HECHO))
        assertEquals(ResultadoActualizar.BANCOS_CON_FALLOS, ResultadoActualizar.de(FinPaso.FALLO, FinPaso.SIGUE))
        assertEquals(ResultadoActualizar.BANCOS_CON_FALLOS, ResultadoActualizar.de(FinPaso.FALLO, FinPaso.SIN_RED))
    }

    @Test
    fun unosPreciosQueNoSeLeenNoEsEstarAlDia() {
        assertEquals(ResultadoActualizar.PRECIOS_CON_FALLOS, ResultadoActualizar.de(FinPaso.HECHO, FinPaso.FALLO))
        assertEquals(ResultadoActualizar.PRECIOS_CON_FALLOS, ResultadoActualizar.de(FinPaso.NADA, FinPaso.FALLO))
    }

    @Test
    fun laFaltaDeConexionDeLosBancosSeDiceAntesQueLoQueSigueEnMarcha() {
        assertEquals(ResultadoActualizar.SIN_CONEXION, ResultadoActualizar.de(FinPaso.SIN_RED, FinPaso.SIGUE))
        assertEquals(ResultadoActualizar.SIN_CONEXION, ResultadoActualizar.de(FinPaso.SIN_RED, FinPaso.HECHO))
    }

    @Test
    fun loQueTardaSigueEnSegundoPlano() {
        assertEquals(ResultadoActualizar.SIGUE_EN_SEGUNDO_PLANO, ResultadoActualizar.de(FinPaso.SIGUE, FinPaso.HECHO))
        assertEquals(ResultadoActualizar.SIGUE_EN_SEGUNDO_PLANO, ResultadoActualizar.de(FinPaso.HECHO, FinPaso.SIGUE))
        // Unos precios que esperan a la red o a un reintento llegan solos: no es «sin conexión».
        assertEquals(ResultadoActualizar.SIGUE_EN_SEGUNDO_PLANO, ResultadoActualizar.de(FinPaso.HECHO, FinPaso.SIN_RED))
    }
}
