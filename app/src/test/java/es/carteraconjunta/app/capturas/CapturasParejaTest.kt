package es.carteraconjunta.app.capturas

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.pareja.PantallaConjunta
import es.carteraconjunta.app.pareja.pareja
import es.carteraconjunta.core.Persona
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Las capturas de la cuenta conjunta: la tarjeta de Inicio y su pantalla (lo que entra, lo que sale y lo que queda), con
 * los datos inventados de [DatosCapturas] (Ana traspasa cada mes desde su cuenta nómina; Luis manda una transferencia
 * desde un banco que la app no ve) y con lo que se siembra aquí para ver lo que falta por identificar. Cómo
 * ejecutarlas, en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasParejaTest : CapturasBase() {

    @Test
    fun tarjetaYPantalla() {
        configurar()
        sembrar()
        escena {
            esperar("MSCI World Acc")
            arriba("Cuenta conjunta")
            foto("pareja-inicio-tarjeta")
            pulsar("Cuenta conjunta")
            esperar("De dónde viene")
            foto("pareja", alta = true)
            pulsar("Este año")
            esperar("Queda en ", subcadena = true)
            foto("pareja-este-ano", alta = true)
            pulsar("12 meses")
            esperar("Queda en los últimos 12 meses")
            foto("pareja-doce-meses", alta = true)
            arriba("Mes a mes")
            foto("pareja-grafico")
            arriba("En qué se va")
            foto("pareja-en-que-se-va")
            arriba("Cómo se reconocen")
            foto("pareja-como-se-reconocen")
        }
        escena {
            // La vista elegida se recuerda de una pasada a otra: se espera algo que está en todas.
            esperar("Personalizar Inicio")
            pulsar("Conjunta")
            esperar("Patrimonio · Conjunta")
            foto("pareja-inicio-conjunta", alta = true)
            arriba("Cuenta conjunta")
            foto("pareja-inicio-tarjeta-conjunta")
            pulsar("Ocultar importes")
            esperar("••••", subcadena = true)
            arriba("Cuenta conjunta")
            foto("pareja-inicio-tarjeta-oculta")
            pulsar("Mostrar importes")
            esperar("••••", subcadena = true, falta = true)
        }
    }

    @Test
    fun conAportacionesSinIdentificar() {
        configurar()
        sembrar()
        conEntradasSueltas()
        escena {
            esperar("MSCI World Acc")
            arriba("Cuenta conjunta")
            foto("pareja-inicio-tarjeta-sin-identificar")
            pulsar("Cuenta conjunta")
            esperar("De dónde viene")
            foto("pareja-sin-identificar", alta = true)
            arriba("Aportaciones")
            foto("pareja-lista-sin-identificar")
            pulsar("Mostrar")
            esperar("Devolución o abono", subcadena = true)
            arriba(AYUDA_OTRAS_ENTRADAS)
            foto("pareja-otras-entradas")
            pulsar("TRANSFERENCIA RECIBIDA")
            esperar("¿De quién es?")
            foto("pareja-de-quien")
        }
    }

    @Test
    fun conPalabras() {
        configurar()
        sembrar()
        conEntradasSueltas()
        app.pareja.acuerdos.apply {
            anadirPalabra(Persona.P1, "Talleres del Ebro")
            anadirPalabra(Persona.P2, "gastos de casa")
            anadirPalabra(Persona.P2, "fontanería inventada")
        }
        escena {
            esperar("MSCI World Acc")
            pulsar("Cuenta conjunta")
            esperar("De dónde viene")
            pulsar("Este año")
            esperar("Queda en ", subcadena = true)
            foto("pareja-palabras", alta = true)
            arriba("Cómo se reconocen")
            foto("pareja-como-se-reconocen-con-palabras")
            pulsar("fontaneria inventada")
            esperar("Quitar")
            foto("pareja-quitar-palabra")
        }
        escena {
            esperar("MSCI World Acc")
            pulsar("Cuenta conjunta")
            esperar("De dónde viene")
            // Dos veces: el desplazamiento va animado y un toque dado mientras dura solo lo pararía.
            arriba("Cómo se reconocen")
            arriba("Cómo se reconocen")
            pulsar("Nueva palabra de Ana")
            fotoDeDialogoConCampos("pareja-palabra-nueva")
        }
    }

    @Test
    fun estadosVacios() {
        configurar()
        escena(contenido = { Suelta { PantallaConjunta(app, alVolver = {}) } }) {
            esperar("Aún no hay cuenta conjunta")
            foto("pareja-vacio-sin-conjunta")
        }
        runBlocking { app.db.bancos().guardarCuenta(cuentaDeCasa()) }
        escena(contenido = { Suelta { PantallaConjunta(app, alVolver = {}) } }) {
            esperar("Aún no ha entrado ni salido nada")
            foto("pareja-vacio-sin-movimiento", alta = true)
        }
    }

    /** La pantalla sola, sin la app alrededor, sobre el fondo del tema. */
    @Composable
    private fun Suelta(contenido: @Composable () -> Unit) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { contenido() }
    }

    /**
     * Lo que no se reconoce solo: una transferencia que no dice de quién es y un ingreso en efectivo; y lo que entra sin
     * ser de ninguno de los dos: unos intereses y la devolución de una compra.
     */
    private fun conEntradasSueltas() = runBlocking {
        val hoy = AppConjunta.hoyMadridFecha()
        val ahora = System.currentTimeMillis()
        fun mov(id: String, dias: Long, centimos: Long, texto: String, categoria: String) =
            MovimientoE(DatosCapturas.CASA, id, hoy.minusDays(dias).toString(), centimos, texto, null, "banco", categoria, "auto", null, ahora, ORIGEN)
        app.db.bancos().guardarMovimientos(
            listOf(
                mov("cap-pareja-suelta", 0, 30_000, "TRANSFERENCIA RECIBIDA", "otros_ingresos"),
                mov("cap-pareja-efectivo", 40, 12_000, "INGRESO EFECTIVO CAJERO", "efectivo"),
                mov("cap-pareja-interes", 1, 214, "LIQUIDACION INTERESES", "intereses"),
                mov("cap-pareja-abono", 1, 2_999, "DEVOLUCION AMAZON MARKETPLACE", "compras"),
            ),
        )
    }

    private fun cuentaDeCasa(): CuentaE {
        val ahora = System.currentTimeMillis()
        return CuentaE(
            DatosCapturas.CASA, "Ibercaja", "ES", "Cuenta de casa", "7740", "EUR", "conjunta", "p1", null, 348_215,
            AppConjunta.hoyMadrid(), null, "activa", ahora, "cap-hash-casa", null, ahora, ORIGEN,
        )
    }

    private companion object {
        const val ORIGEN = "movil-capturas"
        const val AYUDA_OTRAS_ENTRADAS =
            "Intereses, devoluciones y abonos: entran en la conjunta, pero no los pone ninguno de los dos. Si alguna es de uno de vosotros, tócala."
    }
}
