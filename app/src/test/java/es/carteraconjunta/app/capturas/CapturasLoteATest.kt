package es.carteraconjunta.app.capturas

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.movimientos.EsqueletoLista
import es.carteraconjunta.app.movimientos.nombreMes
import es.carteraconjunta.app.movimientos.notas
import es.carteraconjunta.app.ui.PantallaPrincipal
import es.carteraconjunta.core.etiquetas.IdMovimiento
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Las capturas del lote A del rediseño (ver docs/DISENO.md): la lista del mes con sus cabeceras de día, el detalle de un
 * movimiento en su hoja, elegir la categoría, el análisis, el buscador y sus filtros, las etiquetas, «Por revisar», las
 * palabras clave, una cifra del mes, el resumen del año, los presupuestos y el día a día. Las de la lista y el detalle,
 * también con la letra al 130 %. Todas las fotos empiezan por `a-`. Cómo se ejecutan, en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasLoteATest : CapturasBase() {

    /** Los datos de siempre, clasificados, con unas etiquetas y una nota inventadas. */
    private fun datos() {
        configurar()
        sembrar()
        runBlocking {
            app.alCambiarMovimientos()
            val todos = app.db.movimientos().movimientos().filter { !it.borrado }.sortedByDescending { it.date }
            fun ids(texto: String, cuantos: Int) = todos.filter { it.description == texto }.take(cuantos).map { IdMovimiento(it.accountId, it.id) }
            val notas = app.notas
            notas.etiquetarEnLote(ids("IKEA", 3) + ids("DECATHLON", 1), "#reforma salón")
            notas.etiquetarEnLote(ids("RENFE VIAJEROS", 2) + ids("BAR EL TUBO", 2), "escapada Bilbao")
            val cena = ids("RESTAURANTE CASA PASCUAL", 1).single()
            notas.anadirEtiqueta(cena.cuentaId, cena.id, "cumple Marta")
            notas.guardarNota(cena.cuentaId, cena.id, "Cena del cumpleaños de Marta, con sus padres.")
        }
    }

    @Test
    fun listaYDetalle() {
        datos()
        escena {
            pestana("Movimientos")
            esperar("Buscar")
            foto("a-lista", alta = true)
            arriba("Palabras clave", enLista = true)
            foto("a-lista-dias")
            pulsar("Restaurante Casa Pascual", enLista = true)
            esperar("Categoría")
            foto("a-detalle")
            pulsar("Categoría")
            esperar("Bizum")
            foto("a-detalle-categorias")
        }
        escena {
            pestana("Movimientos")
            pulsar("Traspaso a Cuenta de Casa", enLista = true)
            esperar("Es un traspaso con", subcadena = true)
            foto("a-detalle-traspaso")
        }
    }

    @Test
    fun conLetraGrande() {
        datos()
        escena(contenido = { LetraAl130 { PantallaPrincipal(app) } }) {
            pestana("Movimientos")
            esperar("Buscar")
            foto("a-lista-130")
            arriba("Palabras clave", enLista = true)
            foto("a-lista-dias-130")
            pulsar("Restaurante Casa Pascual", enLista = true)
            esperar("Categoría")
            foto("a-detalle-130")
        }
        escena(contenido = { LetraAl130 { PantallaPrincipal(app) } }) {
            pestana("Movimientos")
            pulsar("Análisis")
            esperar("Dónde más gastáis")
            foto("a-analisis-130")
        }
    }

    @Test
    fun analisisYCifras() {
        datos()
        escena {
            pestana("Movimientos")
            esperar("Buscar")
            pulsar("Mes anterior")
            pulsar("Análisis")
            esperar("Dónde más gastáis")
            foto("a-analisis", alta = true)
            pulsar("Hogar")
            esperar("IKEA", enLista = true)
            foto("a-categoria-del-mes", alta = true)
        }
        escena {
            pestana("Movimientos")
            esperar("Buscar")
            pulsar("Análisis")
            esperar("Dónde más gastáis")
            esperar("Gasto del día a día")
            pulsar("${AppConjunta.hoyMadridFecha().year}, mes a mes")
            esperar("Mes a mes")
            foto("a-resumen-anual", alta = true)
        }
        escena {
            esperar("Todo lo demás")
            pulsar("Ingresos")
            foto("a-cifra-ingresos", alta = true)
        }
    }

    @Test
    fun buscadorYEtiquetas() {
        datos()
        escena {
            pestana("Movimientos")
            pulsar("Buscar")
            esperar("Etiquetar", subcadena = true, enLista = true)
            foto("a-buscador", alta = true)
            pulsar("Más filtros")
            foto("a-buscador-filtros", alta = true)
        }
        escena {
            pestana("Movimientos")
            pulsar("Etiquetas")
            esperar("#reforma salón")
            foto("a-etiquetas", alta = true)
            pulsar("#reforma salón")
            esperar("Se han gastado", subcadena = true)
            foto("a-etiqueta", alta = true)
        }
        escena {
            pestana("Movimientos")
            pulsar("Restaurante Casa Pascual", enLista = true)
            esperar("Cena del cumpleaños", subcadena = true)
            arriba("Nota")
            foto("a-detalle-nota")
            pulsar("Añadir")
            esperar("En este movimiento")
            foto("a-detalle-etiquetas")
        }
    }

    @Test
    fun revisarReglasYPresupuestos() {
        datos()
        escena {
            pestana("Movimientos")
            pulsarLoQueContiene("sin saber de qué")
            esperar("Transferencia de Luis Gastos de Casa")
            foto("a-por-revisar", alta = true)
        }
        escena {
            pestana("Movimientos")
            pulsar("Palabras clave", enLista = true)
            esperar("mercadona")
            foto("a-palabras-clave")
        }
        escena {
            pestana("Movimientos")
            pulsar("Análisis")
            esperar("Dónde más gastáis")
            pulsar("Editar")
            esperar("Supermercado")
            foto("a-presupuestos", alta = true)
        }
        escena {
            pestana("Movimientos")
            pulsar("Análisis")
            esperar("Dónde más gastáis")
            esperar("Gasto del día a día")
            pulsar("Gasto del día a día")
            esperar("Por categoría")
            foto("a-dia-a-dia", alta = true)
        }
    }

    @Test
    fun elegirMesYBuscar() {
        datos()
        escena {
            pestana("Movimientos")
            esperar("Buscar")
            pulsar(nombreMes(YearMonth.from(AppConjunta.hoyMadridFecha())).substringBefore(" de "))
            foto("a-meses")
        }
        escena {
            pestana("Movimientos")
            pulsar("Palabras clave", enLista = true)
            esperar("mercadona")
            escribir(null, "gas")
            foto("a-palabras-buscadas")
        }
        escena {
            pestana("Movimientos")
            pulsar("Buscar")
            esperar("Etiquetar", subcadena = true, enLista = true)
            pulsar("Este mes")
            escribir(null, "zzz")
            esperar("Buscar en todas las fechas")
            foto("a-buscador-nada")
        }
    }

    @Test
    fun hojasYVacios() {
        datos()
        escena {
            pestana("Movimientos")
            pulsar("Análisis")
            esperar("Dónde más gastáis")
            pulsar("Editar")
            esperar("Supermercado")
            pulsar("Supermercado")
            esperar("Límite de Supermercado")
            foto("a-presupuesto-hoja")
        }
        escena {
            pestana("Movimientos")
            pulsar("Palabras clave", enLista = true)
            esperar("mercadona")
            pulsar("Añadir")
            esperar("Nueva palabra para Supermercado")
            foto("a-palabra-hoja")
        }
        escena {
            // Los datos inventados empiezan hace 13 meses: dos años atrás no hay nada, el mes en blanco.
            pestana("Movimientos")
            esperar("Buscar")
            repeat(25) { pulsar("Mes anterior") }
            esperar("Sin movimientos en", subcadena = true)
            foto("a-mes-en-blanco")
        }
    }

    @Test
    fun sinNadaYCargando() {
        configurar()
        escena {
            pestana("Movimientos")
            esperar("Aún no hay movimientos")
            foto("a-sin-movimientos")
        }
        escena(contenido = { Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { EsqueletoLista(Modifier.padding(16.dp)) } }) {
            esperar("Cargando…")
            foto("a-esqueleto-lista")
        }
    }

    /** Pulsa lo primero que se puede pulsar y lleva ese trozo de texto. */
    private fun pulsarLoQueContiene(texto: String) {
        val candidatos = pantalla.onAllNodes(hasText(texto, substring = true) and hasClickAction())
        pantalla.waitUntil(timeoutMillis = ESPERA_MS) {
            pantalla.mainClock.advanceTimeByFrame()
            candidatos.fetchSemanticsNodes().isNotEmpty()
        }
        candidatos.onFirst().performClick()
    }
}

/** La letra del móvil al 130 %, como la pone quien la tiene grande en Accesibilidad. */
@Composable
private fun LetraAl130(contenido: @Composable () -> Unit) {
    val densidad = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(densidad.density, fontScale = 1.3f)) { contenido() }
}
