package es.carteraconjunta.app.capturas

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.bancos.PantallaCuentasInterior
import es.carteraconjunta.app.destacados.PantallaCalendario
import es.carteraconjunta.app.destacados.PantallaRecibos
import es.carteraconjunta.app.objetivos.PantallaColchon
import es.carteraconjunta.app.objetivos.PantallaObjetivos
import es.carteraconjunta.app.objetivos.objetivos
import es.carteraconjunta.app.pareja.PantallaConjunta
import es.carteraconjunta.app.patrimonio.PantallaPatrimonio
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.objetivos.IconoObjetivo
import es.carteraconjunta.core.objetivos.Objetivo
import es.carteraconjunta.core.objetivos.QueCuenta
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * Las pantallas interiores de Inicio (el lote C del rediseño: cuentas, una cuenta, patrimonio, cuenta conjunta,
 * objetivos, colchón, recibos y calendario) con la letra del móvil al 130 %, para comprobar que nada se corta ni se
 * monta. Con los datos inventados de [DatosCapturas]. Las fotos empiezan por `int-`. Cómo se ejecutan, en
 * [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasInterioresTest : CapturasBase() {

    private fun datos() {
        configurar()
        sembrar()
        runBlocking { DatosCapturas.conPermisoPorCaducar(app) }
        app.secretos.guardarClaveBanco(Persona.P1, APP_ID, claveInventada())
    }

    @Test
    fun cuentas() {
        datos()
        escena(contenido = { Grande { PantallaCuentasInterior(app, "Inicio", alVolver = {}) } }) {
            esperar("Saldo total")
            foto("int-cuentas-130", alta = true)
        }
        escena(contenido = { Grande { PantallaCuentasInterior(app, "Inicio", alVolver = {}, cuentaInicial = DatosCapturas.CASA) } }) {
            esperar("Leer ahora")
            esperar("Cómo ha ido el saldo", enLista = true)
            arriba("Cuenta de casa", enLista = true)
            foto("int-cuenta-130", alta = true)
        }
    }

    @Test
    fun patrimonioYConjunta() {
        datos()
        escena(contenido = { Grande { PantallaPatrimonio(app, alVolver = {}) } }) {
            esperar("Patrimonio · Total")
            esperar("Hoy, por tipo")
            foto("int-patrimonio-130", alta = true)
        }
        escena(contenido = { Grande { PantallaConjunta(app, alVolver = {}) } }) {
            esperar("De dónde viene")
            foto("int-conjunta-130", alta = true)
        }
    }

    @Test
    fun objetivosYColchon() {
        datos()
        val hoy = AppConjunta.hoyMadridFecha()
        runBlocking {
            app.objetivos.guardar(
                Objetivo("int-piso", "Entrada del piso", Dinero(6_000_000), LocalDate.of(hoy.year + 2, 6, 30), Vista.TOTAL, QueCuenta.TODO, null, IconoObjetivo.CASA, 1),
            )
            app.objetivos.guardar(
                Objetivo("int-colchon", "Colchón de la casa", Dinero(300_000), null, Vista.CONJUNTA, QueCuenta.CUENTA, DatosCapturas.CASA, IconoObjetivo.COLCHON, 2),
            )
        }
        escena(contenido = { Grande { PantallaObjetivos(app, alVolver = {}) } }) {
            esperar("Entrada del piso")
            foto("int-objetivos-130", alta = true)
        }
        escena(contenido = { Grande { PantallaColchon(app, alVolver = {}) } }) {
            esperar("Lo que cuesta vivir un mes")
            foto("int-colchon-130", alta = true)
        }
    }

    @Test
    fun recibosYCalendario() {
        datos()
        escena(contenido = { Grande { PantallaRecibos(app, alVolver = {}) } }) {
            esperar("Ver los próximos 60 días")
            foto("int-recibos-130", alta = true)
        }
        escena(contenido = { Grande { PantallaCalendario(app, alVolver = {}) } }) {
            esperar("Saldo previsto")
            foto("int-calendario-130", alta = true)
        }
    }

    /** La pantalla sobre el lienzo y con la letra del móvil al 130 %, como la pone quien la tiene grande. */
    @Composable
    private fun Grande(contenido: @Composable () -> Unit) {
        val densidad = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(densidad.density, fontScale = 1.3f)) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { contenido() }
        }
    }
}
