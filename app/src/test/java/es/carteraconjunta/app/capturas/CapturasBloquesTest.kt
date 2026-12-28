package es.carteraconjunta.app.capturas

import android.Manifest
import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.sincronizacion.Emparejados
import es.carteraconjunta.app.sincronizacion.EstadoSincronizacion
import es.carteraconjunta.app.sincronizacion.UltimaSincronizacion
import es.carteraconjunta.app.sincronizacion.Via
import es.carteraconjunta.app.ui.PantallaBloqueo
import es.carteraconjunta.app.ui.PantallaPrincipal
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Base64

/**
 * Un paseo por la app entera como la ve quien la usa, con todo en marcha y datos inventados: las tres pestañas, sus
 * pantallas interiores y Ajustes. Es el muestrario del diseño «Bloques» (docs/DISENO.md): fotos `bloques-*`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasBloquesTest : CapturasBase() {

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

    private fun conTodo() {
        configurar()
        app.preferencias.disposicionInicio = null
        sembrar()
        todoEnMarcha()
    }

    @Test
    fun inicio() {
        conTodo()
        escena {
            esperar("Todo lo demás")
            foto("bloques-inicio-total", alta = true)
            pulsar("Ana")
            esperar("Dinero de Ana")
            foto("bloques-inicio-ana", alta = true)
            pulsar("Luis")
            esperar("Luis", subcadena = true)
            foto("bloques-inicio-luis")
            pulsar("Conjunta")
            esperar("Dinero en la conjunta")
            foto("bloques-inicio-conjunta", alta = true)
            pulsar("Total")
            pulsar("Ocultar importes")
            esperar("••••")
            foto("bloques-inicio-oculto")
            pulsar("Mostrar importes")
        }
    }

    /** Los bancos llevan 38 días sin leerse y del mes no hay nada: se dice qué falta, no que no se ha gastado. */
    @Test
    fun inicioSinLeer() {
        conTodo()
        runBlocking { DatosCapturas.sinLeer(app) }
        escena {
            esperar("Todo lo demás")
            foto("bloques-sin-leer-total")
            pulsar("Ana")
            esperar("Ver la cuenta")
            foto("bloques-sin-leer-ana")
            pulsar("Ver la cuenta")
            esperar("Reconectar")
            foto("bloques-sin-leer-cuenta")
        }
        escena {
            esperar("Todo lo demás")
            pestana("Movimientos")
            esperar("Buscar")
            foto("bloques-sin-leer-movimientos")
            pulsar("Análisis")
            foto("bloques-sin-leer-analisis")
        }
    }

    @Test
    fun inicioConLetraGrande() {
        conTodo()
        escena(contenido = { LetraAl130 { PantallaPrincipal(app) } }) {
            esperar("Todo lo demás")
            foto("bloques-inicio-letra-130", alta = true)
        }
    }

    @Test
    fun movimientos() {
        conTodo()
        escena {
            esperar("Todo lo demás")
            pestana("Movimientos")
            esperar("Buscar")
            foto("bloques-movimientos")
            pulsar("Análisis")
            esperar("Dónde más gastáis")
            esperar("Presupuestos")
            esperar("Gasto del día a día")
            foto("bloques-analisis", alta = true)
            pulsar("${AppConjunta.hoyMadridFecha().year}, mes a mes")
            esperar("Mes a mes")
            foto("bloques-ano", alta = true)
        }
    }

    @Test
    fun interioresDeMovimientos() {
        conTodo()
        for ((boton, nombre) in listOf("Etiquetas" to "etiquetas", "Palabras clave" to "palabras", "Buscar" to "buscador")) {
            escena {
                esperar("Todo lo demás")
                pestana("Movimientos")
                esperar("Buscar")
                pulsar(boton)
                foto("bloques-$nombre", alta = nombre != "buscador")
            }
        }
        escena {
            esperar("Todo lo demás")
            pestana("Movimientos")
            esperar("Buscar")
            pulsar("Análisis")
            esperar("En qué se va")
            pulsar("Supermercado")
            foto("bloques-categoria")
        }
        escena {
            esperar("Todo lo demás")
            pestana("Movimientos")
            esperar("Buscar")
            pulsar("Análisis")
            esperar("En qué se va")
            pulsar("Gasto del día a día")
            esperar("sin contar los recibos", subcadena = true)
            foto("bloques-dia-a-dia", alta = true)
        }
        escena {
            esperar("Todo lo demás")
            pestana("Movimientos")
            esperar("Buscar")
            pulsar("sin saber de qué son", subcadena = true)
            foto("bloques-por-revisar", alta = true)
        }
        escena {
            esperar("Todo lo demás")
            pestana("Movimientos")
            esperar("Buscar")
            pulsar("Cabify")
            foto("bloques-movimiento", alta = true)
        }
    }

    @Test
    fun cartera() {
        conTodo()
        escena {
            esperar("Todo lo demás")
            pestana("Cartera")
            esperar("MSCI World Acc")
            foto("bloques-cartera", alta = true)
            pulsar("Un mes")
            foto("bloques-cartera-periodo", alta = true)
            pulsar("MSCI World Acc")
            esperar("De cada uno")
            foto("bloques-etf", alta = true)
        }
        escena {
            esperar("Todo lo demás")
            pestana("Cartera")
            esperar("MSCI World Acc")
            pulsar("Participaciones por cuadrar")
            foto("bloques-cuadre", alta = true)
        }
    }

    @Test
    fun interiores() {
        conTodo()
        for ((boton, nombre) in listOf(
            "Calendario de cobros y pagos" to "calendario", "Recibos y suscripciones" to "recibos", "Cuenta conjunta" to "conjunta",
            "Vuestro patrimonio" to "patrimonio", "Objetivos de ahorro" to "objetivos", "Vuestro colchón" to "colchon", "Cuentas y bancos" to "cuentas",
        )) {
            escena {
                esperar("Todo lo demás")
                pulsar(boton)
                // La foto alta mide lo que hay: se espera a que lleguen los datos.
                when (nombre) {
                    "patrimonio" -> esperar("En qué está hoy")
                    "colchon" -> esperar("Lo que cuesta vivir un mes")
                }
                foto("bloques-$nombre", alta = true)
            }
        }
    }

    @Test
    fun fichas() {
        conTodo()
        escena {
            esperar("Todo lo demás")
            pulsar("Recibos y suscripciones")
            pulsar("Netflix.com")
            foto("bloques-recibo", alta = true)
        }
        escena {
            esperar("Todo lo demás")
            pulsar("Cuentas y bancos")
            pulsar("Cuenta nómina")
            esperar("Diferencia")
            foto("bloques-cuenta", alta = true)
        }
    }

    @Test
    fun ajustes() {
        conTodo()
        escena {
            esperar("Todo lo demás")
            pestana("Ajustes")
            esperar("Copias", subcadena = true)
            foto("bloques-ajustes", alta = true)
            pulsar("Sincronizar")
            foto("bloques-sincronizar", alta = true)
        }
    }

    @Test
    fun bloqueo() {
        escena(contenido = { PantallaBloqueo(sinBloqueoEnElMovil = false, alDesbloquear = {}, alAbrirSeguridad = {}) }) {
            esperar("Desbloquear")
            foto("bloques-bloqueo")
        }
        escena(contenido = { PantallaBloqueo(sinBloqueoEnElMovil = true, alDesbloquear = {}, alAbrirSeguridad = {}) }) {
            esperar("Abrir ajustes de seguridad")
            foto("bloques-bloqueo-sin-bloqueo")
        }
    }
}

@Composable
private fun LetraAl130(contenido: @Composable () -> Unit) {
    val densidad = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(densidad.density, 1.3f)) { contenido() }
}
