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
import es.carteraconjunta.app.destacados.PantallaCalendario
import es.carteraconjunta.app.pareja.PantallaConjunta
import es.carteraconjunta.app.ui.PantallaPrincipal
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Las capturas de las tres decisiones del dueño del 25 de octubre de 2026, con letra normal y al 130 %: lo habitual es
 * la mediana (el destacado de Inicio y el día a día del análisis); la tarjeta del saldo previsto del calendario con el
 * saldo de hoy y lo más bajo, y la leyenda de los días; y la línea bajo Traspaso e Inversión en «En qué se va» de la
 * cuenta conjunta. Datos inventados de [DatosCapturas]. Cómo ejecutarlas, en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasDecisionesTest : CapturasBase() {

    @Test
    fun loHabitual() {
        configurar()
        sembrar()
        for ((sufijo, letra) in LETRAS) {
            escena(contenido = { letra { PantallaPrincipal(app) } }) {
                esperar("Destacado")
                arriba("Destacado")
                foto("decision-habitual-inicio$sufijo")
                pestana("Movimientos")
                pulsar("Análisis")
                esperar("Gasto del día a día")
                pulsar("Gasto del día a día")
                esperar("Por categoría")
                foto("decision-habitual-dia-a-dia$sufijo", alta = true)
            }
        }
    }

    @Test
    fun calendario() {
        configurar()
        sembrar()
        for ((sufijo, letra) in LETRAS) {
            escena(contenido = { letra { Fondo { PantallaCalendario(app, alVolver = {}) } } }) {
                esperar("Calendario")
                esperar("Saldo previsto")
                foto("decision-calendario$sufijo", alta = true)
                pulsar("Conjunta")
                esperar("La conjunta", subcadena = true)
                foto("decision-calendario-conjunta$sufijo", alta = true)
            }
        }
    }

    @Test
    fun cuentaConjunta() {
        configurar()
        sembrar()
        // Este mes salen de la conjunta 1.000 € a la cuenta de la nómina y 500 € a un fondo: en bruto, salen.
        val hoy = AppConjunta.hoyMadridFecha().toString()
        val db = app.db.openHelper.writableDatabase
        fun mov(cuenta: String, id: String, centimos: Long, texto: String, categoria: String, par: String?) = db.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES (?, ?, ?, ?, ?, NULL, 'banco', ?, ?, ?, 1, 'movil-capturas', 0)",
            arrayOf<Any?>(cuenta, id, hoy, centimos, texto, categoria, if (par != null) "traspaso" else "auto", par),
        )
        mov(DatosCapturas.CASA, "dec-sale", -100_000, "TRASPASO A CUENTA NOMINA", "traspaso", "dec-par")
        mov(DatosCapturas.NOMINA, "dec-entra", 100_000, "TRASPASO A CUENTA NOMINA", "traspaso", "dec-par")
        mov(DatosCapturas.CASA, "dec-fondo", -50_000, "COMPRA FONDO INVENTADO", "inversion", null)
        for ((sufijo, letra) in LETRAS) {
            escena(contenido = { letra { Fondo { PantallaConjunta(app, alVolver = {}) } } }) {
                esperar("De dónde viene")
                esperar("En qué se va")
                arriba("En qué se va")
                foto("decision-conjunta-en-que-se-va$sufijo")
            }
        }
    }

    @Composable
    private fun Fondo(contenido: @Composable () -> Unit) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { contenido() }
    }

    private companion object {
        /** Cada foto con la letra del móvil normal y al 130 %, como la pone quien la tiene grande en Accesibilidad. */
        val LETRAS: List<Pair<String, @Composable (@Composable () -> Unit) -> Unit>> = listOf(
            "" to { contenido -> contenido() },
            "-letra-130" to { contenido -> LetraGrande(contenido) },
        )
    }
}

@Composable
private fun LetraGrande(contenido: @Composable () -> Unit) {
    val densidad = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(densidad.density, fontScale = 1.3f)) { contenido() }
}
