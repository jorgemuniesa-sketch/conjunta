package es.carteraconjunta.app.capturas

import android.Manifest
import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import es.carteraconjunta.app.sincronizacion.Emparejados
import es.carteraconjunta.app.sincronizacion.EstadoSincronizacion
import es.carteraconjunta.app.sincronizacion.UltimaSincronizacion
import es.carteraconjunta.app.sincronizacion.Via
import es.carteraconjunta.app.ui.PantallaPrincipal
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Base64

/**
 * Las capturas de Inicio y el resumen del mes (mejoras de octubre, ver docs/PLAN.md): Inicio como viene de fábrica en la
 * vista total y en la conjunta (donde «Cuenta conjunta» va en lugar de «Este mes»), «Este mes» antes de cobrar, el editor
 * con lo que viene oculto, las tarjetas de la cartera sin cifras repetidas, la letra al 130 %, la frase del gráfico del
 * patrimonio, la pantalla de un ETF con el mismo redondeo y los primeros pasos con su icono. Fotos `inicio-*`. Cómo se
 * ejecutan, en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasInicioTest : CapturasBase() {

    /** Todos los primeros pasos hechos: Inicio sale solo con sus tarjetas. */
    private fun todoEnMarcha() {
        val ahora = System.currentTimeMillis()
        Persona.entries.forEach { app.secretos.guardarClaveBanco(it, APP_ID, claveInventada()) }
        app.secretos.guardarTokenEodhd("tokenInventadoCapturas123")
        Emparejados(app.secretos).guardar(
            Emparejado("movil-de-luis", ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() }))),
        )
        EstadoSincronizacion(app).guardar(UltimaSincronizacion(ahora - 2 * 60 * 60 * 1000, Via.WIFI, ok = true, enviados = 12, recibidos = 7))
        shadowOf(app as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        app.preferencias.ultimaExportacion = ahora - 12L * 24 * 60 * 60 * 1000
    }

    /** Inicio como viene la app: sin nada guardado. */
    private fun deFabrica() {
        configurar()
        app.preferencias.disposicionInicio = null
        sembrar()
        todoEnMarcha()
    }

    /** Antes de cobrar, el ahorro negativo va en tinta también en Movimientos y en su análisis, como en «Este mes». */
    @Test
    fun ahorroAntesDeCobrarFueraDeInicio() {
        deFabrica()
        escena {
            esperar("Aún falta la nómina")
            pestana("Movimientos")
            esperar("Buscar")
            foto("movimientos-ahorro-antes-de-cobrar")
            pulsar("Análisis")
            esperar("Tasa de ahorro")
            arriba("Gastos del mes")
            foto("movimientos-analisis-antes-de-cobrar")
        }
    }

    @Test
    fun inicioDeFabrica() {
        deFabrica()
        escena {
            esperar("Personalizar Inicio")
            foto("inicio-fabrica", alta = true)
            arriba("Este mes")
            foto("inicio-este-mes")
            pulsar("Ana")
            esperar("Patrimonio · Ana")
            foto("inicio-fabrica-ana", alta = true)
            arriba("Este mes")
            foto("inicio-este-mes-ana")
            pulsar("Conjunta")
            esperar("Patrimonio · Conjunta")
            esperar("Cuenta conjunta")
            foto("inicio-fabrica-conjunta", alta = true)
            pulsar("Total")
            esperar("Patrimonio · Total")
            pulsar("Personalizar Inicio")
            esperar("Volver a lo de fábrica")
            foto("inicio-personalizar", alta = true)
        }
    }

    /**
     * «Este mes» antes de cobrar, con la frase del ahorro previsto (la nómina del 28 y la previsión de gasto del presupuesto)
     * y su (i) abierta, con la letra al 130 %: que la frase se lea entera y no parezca un enlace.
     */
    @Test
    fun esteMesAntesDeCobrarConLetraGrande() {
        val mes = java.time.YearMonth.of(2026, 10)
        val totales = es.carteraconjunta.core.categorias.TotalesMes(
            mes, es.carteraconjunta.core.Dinero(105_289), es.carteraconjunta.core.Dinero(248_567), es.carteraconjunta.core.Dinero(10_000), emptyMap(), emptyMap(),
        )
        val nomina = es.carteraconjunta.core.analisis.Previsto(
            es.carteraconjunta.core.analisis.ClasePrevisto.INGRESO, "ana", "NOMINA TALLERES INVENTADOS", "nomina talleres",
            es.carteraconjunta.core.modelo.Categoria.NOMINA, mes.atDay(28), es.carteraconjunta.core.Dinero(224_000), true, false, 1, false,
        )
        val prevision = es.carteraconjunta.core.analisis.PrevisionDelMes(
            es.carteraconjunta.core.modelo.Vista.TOTAL, mes, mes.atDay(23), emptyList(), listOf(nomina), emptyList(), emptyList(), emptyList(), emptyList(),
            gastoPrevisto = es.carteraconjunta.core.Dinero(280_000),
        )
        escena(contenido = {
            LetraAl130 {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(es.carteraconjunta.app.ui.Espacio.margen)) {
                    es.carteraconjunta.app.movimientos.TarjetaEsteMes(mes, totales, null, deLaVista = es.carteraconjunta.app.destacados.InicioDeVista(es.carteraconjunta.core.modelo.Vista.TOTAL, prevision, emptyList(), emptyMap()))
                }
            }
        }) {
            esperar("Cómo se prevé")
            foto("inicio-este-mes-previsto-letra-130")
            pulsar("Cómo se prevé")
            esperar("No es el saldo previsto", subcadena = true)
            foto("inicio-este-mes-previsto-ayuda-letra-130")
        }
    }

    @Test
    fun deFabricaConLetraGrande() {
        deFabrica()
        escena(contenido = { LetraAl130 { PantallaPrincipal(app) } }) {
            esperar("Personalizar Inicio")
            foto("inicio-fabrica-letra-130", alta = true)
        }
    }

    @Test
    fun pantallasConLetraGrande() {
        deFabrica()
        escena(contenido = { LetraAl130 { PantallaPrincipal(app) } }) {
            esperar("Personalizar Inicio")
            pulsar("Patrimonio · Total")
            esperar("Hoy, por tipo")
            foto("inicio-patrimonio-letra-130", alta = true)
        }
        escena(contenido = { LetraAl130 { PantallaPrincipal(app) } }) {
            esperar("Personalizar Inicio")
            pulsar("Cuenta conjunta")
            esperar("De dónde viene")
            foto("inicio-conjunta-letra-130", alta = true)
        }
        escena(contenido = { LetraAl130 { PantallaPrincipal(app) } }) {
            esperar("Personalizar Inicio")
            pestana("Cartera")
            esperar("Vuestros ETF")
            pulsar("MSCI World Acc")
            esperar("Precio medio")
            foto("inicio-etf-letra-130", alta = true)
        }
    }

    @Test
    fun laCarteraSinCifrasRepetidas() {
        configurar()
        sembrar()
        todoEnMarcha()
        escena {
            esperar("MSCI World Acc")
            arriba("Reparto de la cartera")
            foto("inicio-reparto")
            arriba("Ganancia o pérdida por ETF")
            foto("inicio-ganancia-y-por-etf")
            foto("inicio-entero", alta = true)
        }
        escena(contenido = { LetraAl130 { PantallaPrincipal(app) } }) {
            esperar("MSCI World Acc")
            foto("inicio-entero-letra-130", alta = true)
        }
    }

    @Test
    fun patrimonioEtfYPrimerosPasos() {
        deFabrica()
        escena {
            esperar("Personalizar Inicio")
            pulsar("Patrimonio · Total")
            arriba("Evolución")
            foto("inicio-patrimonio-evolucion")
        }
        escena {
            esperar("Personalizar Inicio")
            pestana("Cartera")
            esperar("Vuestros ETF")
            pulsar("MSCI World Acc")
            esperar("Participaciones")
            foto("inicio-etf", alta = true)
        }
    }

    @Test
    fun primerosPasos() {
        configurar()
        app.preferencias.disposicionInicio = null
        sembrar()
        escena {
            esperar("Primeros pasos")
            foto("inicio-primeros-pasos")
        }
    }
}

/** La letra del móvil al 130 %, como la pone quien la tiene grande en Accesibilidad. */
@Composable
private fun LetraAl130(contenido: @Composable () -> Unit) {
    val densidad = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(densidad.density, fontScale = 1.3f)) { contenido() }
}
