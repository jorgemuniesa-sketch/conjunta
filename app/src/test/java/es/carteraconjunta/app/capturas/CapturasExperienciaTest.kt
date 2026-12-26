package es.carteraconjunta.app.capturas

import android.Manifest
import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import es.carteraconjunta.app.cartera.EsqueletoInicio
import es.carteraconjunta.app.datos.ModoTema
import es.carteraconjunta.app.sincronizacion.Emparejados
import es.carteraconjunta.app.sincronizacion.EstadoSincronizacion
import es.carteraconjunta.app.sincronizacion.PantallaTraerDelOtro
import es.carteraconjunta.app.sincronizacion.UltimaSincronizacion
import es.carteraconjunta.app.sincronizacion.Via
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.PantallaBloqueo
import es.carteraconjunta.app.ui.PantallaPrimerArranque
import es.carteraconjunta.app.ui.PantallaQuienEs
import es.carteraconjunta.app.ui.PantallaPrincipal
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.inicio.ActualizadorInicio
import es.carteraconjunta.app.ui.inicio.CLAVE_ACTUALIZADOR
import es.carteraconjunta.app.ui.inicio.FinPaso
import es.carteraconjunta.app.ui.inicio.actualizadorInicio
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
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
 * Las capturas del armazón de la app: el primer arranque y el bloqueo, Inicio como contenedor (primeros pasos, esqueleto,
 * frescura, importes ocultos, el resultado de actualizar), y Ajustes como menú con sus pantallas. Cómo se ejecutan está
 * en [CapturasBase]. Todas las fotos empiezan por `exp-`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasExperienciaTest : CapturasBase() {

    /** Deja hechos todos los primeros pasos: una clave de cada uno, la de precios, emparejado y con avisos. */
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

    @Test
    fun primerArranqueYBloqueo() {
        escena(contenido = { PantallaPrimerArranque { _, _, _ -> } }) {
            esperar("Bienvenidos")
            foto("exp-primer-arranque")
            escribir("Nombre de la persona 1", "Ana")
            escribir("Nombre de la persona 2", "Luis")
            pulsar("Ana")
            foto("exp-primer-arranque-relleno")
        }
        escena(contenido = { PantallaTraerDelOtro(app, alVolver = {}) }) {
            esperar("Traerlo del otro móvil")
            foto("exp-traer-del-otro")
        }
        escena(contenido = { PantallaQuienEs({ if (it == Persona.P1) "Ana" else "Luis" }, alElegir = {}) }) {
            esperar("Ya está todo aquí")
            pulsar("Luis")
            foto("exp-quien-es")
        }
        escena(contenido = { PantallaBloqueo(sinBloqueoEnElMovil = false, alDesbloquear = {}, alAbrirSeguridad = {}) }) {
            esperar("Desbloquear")
            foto("exp-bloqueo")
        }
        escena(contenido = { PantallaBloqueo(sinBloqueoEnElMovil = true, alDesbloquear = {}, alAbrirSeguridad = {}) }) {
            esperar("Abrir ajustes de seguridad")
            foto("exp-bloqueo-sin-bloqueo-en-el-movil")
        }
    }

    @Test
    fun esqueletos() {
        escena(contenido = { SobreElFondo { EsqueletoInicio() } }) {
            esperar("Cargando…")
            foto("exp-esqueleto-inicio")
        }
        escena(contenido = { SobreElFondo { Cargando() } }) {
            esperar("Cargando…")
            foto("exp-esqueleto-lista")
        }
    }

    @Test
    fun recienInstalada() {
        configurar()
        escena {
            esperar("Primeros pasos")
            foto("exp-inicio-vacio")
            pulsar("Ya lo haré")
            esperar("Aún no hay nada que enseñar")
            foto("exp-inicio-vacio-sin-pasos")
            pulsar("Ver los primeros pasos")
            esperar("Primeros pasos")
            // Cada paso lleva a donde se hace: la clave, a su pantalla de Ajustes.
            pulsar("Importad vuestra clave de Enable Banking")
            esperar("Clave de Ana")
            foto("exp-ajustes-claves-sin-claves")
            pulsar("Pegar")
            fotoDeDialogoConCampos("exp-ajustes-pegar-clave")
        }
        escena {
            pulsar("Conectad un banco")
            esperar("Conectad vuestros bancos")
            foto("exp-cuentas-vacio")
        }
        escena {
            pestana("Ajustes")
            esperar("Vosotros")
            foto("exp-ajustes-vacio", alta = true)
            pulsar("Primeros pasos")
            esperar("Activad los avisos")
            foto("exp-ajustes-primeros-pasos")
        }
    }

    @Test
    fun inicioAMedias() {
        // Con bancos y cartera, pero sin clave propia, sin emparejar y sin avisos: los pasos van los primeros.
        configurar()
        sembrar()
        escena {
            esperar("MSCI World Acc")
            foto("exp-inicio-con-pasos", alta = true)
        }
    }

    @Test
    fun inicio() {
        configurar()
        sembrar()
        todoEnMarcha()
        escena {
            // Cada pasada empieza con los importes a la vista, también las que se cortan en una foto alta.
            app.preferencias.ocultarImportes(false)
            esperar("MSCI World Acc")
            foto("exp-inicio", alta = true)
            pulsar("Ocultar importes")
            esperar("••••")
            foto("exp-inicio-oculto", alta = true)
            arriba("Evolución del patrimonio")
            foto("exp-inicio-oculto-evolucion")
            arriba("Reparto de la cartera")
            foto("exp-inicio-oculto-reparto")
            arriba("Ganancia o pérdida por ETF")
            foto("exp-inicio-oculto-ganancia")
            pulsar("Mostrar importes")
            esperar("••••", falta = true)
        }
        escena {
            // Lo mismo con la vista: una pasada cortada en la foto alta de otra vista no deja esa vista para la siguiente.
            app.preferencias.elegirVista(Vista.TOTAL)
            app.preferencias.ocultarImportes(false)
            esperar("MSCI World Acc")
            pulsar("Conjunta")
            // La conjunta no tiene cartera: Inicio no pinta nada de ella, ni un aviso.
            esperar("Patrimonio · Conjunta")
            foto("exp-inicio-conjunta", alta = true)
            pulsar("Luis")
            esperar("Patrimonio · Luis")
            foto("exp-inicio-luis", alta = true)
            pulsar("Total")
            esperar("Patrimonio · Total")
        }
    }

    @Test
    fun inicioActualizado() {
        configurar()
        sembrar()
        todoEnMarcha()
        // Un actualizador que contesta al momento, sin salir a ningún sitio.
        app.servicio(CLAVE_ACTUALIZADOR) { ActualizadorInicio({ true }, { FinPaso.HECHO }, { FinPaso.NADA }) }
        escena {
            esperar("MSCI World Acc")
            runBlocking { app.actualizadorInicio.actualizar() }
            esperar("Todo al día")
            foto("exp-inicio-actualizado")
        }
    }

    @Test
    fun personalizarEnUnMovilPequeno() {
        configurar()
        sembrar()
        todoEnMarcha()
        for (oscuro in listOf(false, true)) {
            montar(ALTO_PEQUENO, oscuro, { PantallaPrincipal(app) }) {
                Escena(it, oscuro, null).apply {
                    esperar("MSCI World Acc")
                    abrirPersonalizar()
                    foto("exp-inicio-personalizar-pequeno")
                }
            }
        }
        escena {
            esperar("MSCI World Acc")
            abrirPersonalizar()
            foto("exp-inicio-personalizar")
        }
    }

    /**
     * El botón está al final de una página larga: se va hasta él y se espera a que la pantalla pare antes de tocarlo (un
     * toque con la pantalla aún moviéndose solo la detiene).
     */
    private fun Escena.abrirPersonalizar() {
        arriba("Personalizar Inicio")
        arriba("Personalizar Inicio")
        pulsar("Personalizar Inicio")
        esperar("Volver a lo de fábrica")
    }

    @Test
    fun ajustes() {
        configurar()
        sembrar()
        todoEnMarcha()
        escena {
            pestana("Ajustes")
            esperar("Vosotros")
            foto("exp-ajustes", alta = true)
            pulsar("Nombres")
            esperar("Este móvil es de Ana.")
            foto("exp-ajustes-nombres")
            // Tocar la pestaña estando en ella vuelve al menú.
            pestana("Ajustes")
            pulsar("Apariencia")
            esperar("Ocultar los importes de Inicio")
            foto("exp-ajustes-apariencia")
            pestana("Ajustes")
            pulsar("Claves de los bancos")
            esperar("Clave de Ana")
            foto("exp-ajustes-claves")
            pestana("Ajustes")
            pulsar("Precios de los ETF")
            esperar("API token de EODHD")
            foto("exp-ajustes-precios")
            pestana("Ajustes")
            pulsar("Sincronizar")
            esperar("Sincronizar ahora")
            foto("exp-ajustes-sincronizar", alta = true)
            pestana("Ajustes")
            pulsar("Avisos")
            esperar("Mostrar el detalle con el móvil bloqueado")
            foto("exp-ajustes-avisos", alta = true)
            pestana("Ajustes")
            pulsar("Copias de los datos")
            esperar("Exportar datos")
            foto("exp-ajustes-copias", alta = true)
            pestana("Ajustes")
            pulsar("Cuentas")
            esperar("Saldo total")
            foto("exp-ajustes-cuentas")
            pestana("Ajustes")
            pulsar("Presupuestos")
            esperar("Sin límite", enLista = false)
            foto("exp-ajustes-presupuestos")
        }
    }

    @Test
    fun temaElegido() {
        configurar()
        sembrar()
        todoEnMarcha()
        // El tema elegido manda sobre el del móvil: las dos fotos salen oscuras.
        app.preferencias.elegirTema(ModoTema.OSCURO)
        escena {
            esperar("MSCI World Acc")
            foto("exp-tema-oscuro-elegido")
        }
        app.preferencias.elegirTema(ModoTema.CLARO)
        escena {
            pestana("Ajustes")
            pulsar("Apariencia")
            esperar("Ocultar los importes de Inicio")
            foto("exp-tema-claro-elegido")
        }
        app.preferencias.elegirTema(ModoTema.SISTEMA)
    }
}

/** Un móvil bajo, para ver que lo largo cabe y se desplaza. */
private const val ALTO_PEQUENO = 640

/** Un trozo de pantalla suelto sobre el fondo de la app, con el margen de una pestaña. */
@Composable
private fun SobreElFondo(contenido: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(Espacio.l)) { contenido() }
}
