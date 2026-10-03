package es.carteraconjunta.app.capturas

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import java.util.concurrent.TimeUnit
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.sincronizacion.Emparejados
import es.carteraconjunta.app.sincronizacion.EstadoSincronizacion
import es.carteraconjunta.app.sincronizacion.UltimaSincronizacion
import es.carteraconjunta.app.sincronizacion.Via
import es.carteraconjunta.app.ui.PantallaBloqueo
import es.carteraconjunta.app.ui.PantallaPrimerArranque
import es.carteraconjunta.app.ui.PantallaPrincipal
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.ClavePrivada
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.security.KeyPairGenerator
import java.util.Base64

/**
 * Las capturas de las pantallas principales de la app, con datos inventados ([DatosCapturas]). Lo común (montar, moverse,
 * fotografiar) está en [CapturasBase], donde se explica cómo ejecutarlas.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasTest : CapturasBase() {

    @Test
    fun primerArranqueYBloqueo() {
        escena(contenido = { PantallaPrimerArranque { _, _, _ -> } }) {
            esperar("Bienvenidos")
            foto("primer-arranque")
            escribir("Nombre de la persona 1", "Ana")
            escribir("Nombre de la persona 2", "Luis")
            pulsar("Ana")
            foto("primer-arranque-relleno")
        }
        escena(contenido = { PantallaBloqueo(sinBloqueoEnElMovil = false, alDesbloquear = {}, alAbrirSeguridad = {}) }) {
            esperar("Desbloquear")
            foto("bloqueo")
        }
        escena(contenido = { PantallaBloqueo(sinBloqueoEnElMovil = true, alDesbloquear = {}, alAbrirSeguridad = {}) }) {
            esperar("Abrir ajustes de seguridad")
            foto("bloqueo-sin-bloqueo-en-el-movil")
        }
    }

    @Test
    fun recienInstalada() {
        configurar()
        escena {
            esperar("Personalizar Inicio")
            foto("inicio-vacio", alta = true)
            pestana("Movimientos")
            esperar("Aún no hay movimientos")
            foto("movimientos-vacio")
            pestana("Cartera")
            esperar("Planes semanales")
            foto("cartera-vacia", alta = true)
            pestana("Inicio")
            pulsar("Gestionar")
            esperar("Conecta vuestros bancos")
            foto("cuentas-vacio")
        }
    }

    @Test
    fun inicio() {
        configurar()
        sembrar()
        escena {
            esperar("MSCI World Acc")
            foto("inicio", alta = true)
            arriba("Gestionar")
            foto("inicio-cuentas")
            arriba("Reparto de la cartera")
            foto("inicio-reparto")
            pulsar("Personalizar Inicio")
            esperar("Restablecer")
            foto("inicio-personalizar")
        }
        escena {
            esperar("MSCI World Acc")
            pulsar("Conjunta")
            esperar("La cuenta conjunta no tiene ETF.")
            foto("inicio-conjunta", alta = true)
            pulsar("Luis")
            esperar("Patrimonio · Luis")
            foto("inicio-luis", alta = true)
        }
    }

    @Test
    fun movimientos() {
        configurar()
        sembrar()
        escena {
            pestana("Movimientos")
            esperar("TRANSFERENCIA DE LUIS GASTOS DE CASA", enLista = true)
            foto("movimientos", alta = true)
            pulsar("TRANSFERENCIA DE LUIS GASTOS DE CASA", enLista = true)
            esperar("Volver a automática", falta = true)
            esperar("Categoría")
            foto("movimientos-cambiar-categoria")
        }
        escena {
            pestana("Movimientos")
            esperar("Buscar")
            pulsar("Mes anterior")
            esperar("NETFLIX.COM", enLista = true)
            foto("movimientos-mes-anterior", alta = true)
        }
        escena {
            pestana("Movimientos")
            pulsar("Análisis")
            esperar("Dónde más gastáis")
            foto("movimientos-analisis", alta = true)
            arriba("Gastos por categoría")
            foto("movimientos-analisis-categorias")
            arriba("Ritmo de gasto")
            foto("movimientos-analisis-ritmo")
        }
        escena {
            pestana("Movimientos")
            pulsar("Análisis")
            esperar("Dónde más gastáis")
            pulsar("Editar")
            esperar("Las categorías suman", subcadena = true)
            foto("movimientos-presupuestos", alta = true)
            pulsar("Supermercado")
            fotoDeDialogoConCampos("movimientos-presupuesto-limite")
        }
        escena {
            pestana("Movimientos")
            pulsar("Buscar")
            esperar("Buscar movimientos")
            pulsar("3 meses")
            escribir(null, "mercadona")
            esperar("MERCADONA AVDA. GOYA", enLista = true)
            foto("movimientos-buscador", alta = true)
            pulsar("Más filtros (1)")
            esperar("Ordenar por")
            foto("movimientos-buscador-filtros", alta = true)
        }
        escena {
            pestana("Movimientos")
            pulsar("Palabras clave")
            esperar("mercadona", enLista = true)
            foto("movimientos-palabras-clave", alta = true)
            pulsar("Añadir")
            fotoDeDialogoConCampos("movimientos-palabra-nueva")
        }
    }

    @Test
    fun cartera() {
        configurar()
        sembrar()
        escena {
            pestana("Cartera")
            esperar("Luis · MSCI World Acc")
            foto("cartera", alta = true)
            arriba("Compras deducidas")
            foto("cartera-compras")
            pulsar("Añadir")
            fotoDeDialogoConCampos("cartera-anadir-etf")
        }
        escena {
            pestana("Cartera")
            esperar("Luis · MSCI World Acc")
            pulsar("Añadir", indice = 2)
            fotoDeDialogoConCampos("cartera-participaciones-de-partida")
        }
        escena {
            pestana("Cartera")
            esperar("Luis · MSCI World Acc")
            pulsar("Importar los datos de partida")
            fotoDeDialogoConCampos("cartera-importar-datos-de-partida")
        }
        escena {
            pestana("Cartera")
            esperar("Luis · MSCI World Acc")
            pulsar("Importar CSV")
            esperar("¿De quién es el CSV?")
            foto("cartera-importar-csv")
        }
        escena {
            pestana("Cartera")
            esperar("Luis · MSCI World Acc")
            pulsar("Añadir", indice = 1)
            fotoDeDialogoConCampos("cartera-plan-nuevo")
        }
    }

    @Test
    fun carteraConPendientes() {
        configurar()
        sembrar()
        runBlocking {
            DatosCapturas.conPlanDetectado(app)
            DatosCapturas.conCompraSinAsignar(app)
        }
        escena {
            pestana("Cartera")
            esperar("Planes detectados")
            foto("cartera-con-pendientes", alta = true)
            arriba("Planes detectados")
            foto("cartera-plan-detectado")
            pulsar("Elegir ETF")
            esperar("¿Qué ETF compra este plan?")
            foto("cartera-plan-detectado-elegir-etf")
        }
        escena {
            pestana("Cartera")
            esperar("Asignar ETF")
            arriba("Compras deducidas")
            foto("cartera-compra-sin-asignar")
            pulsar("Asignar ETF")
            esperar("ETF de la compra", subcadena = true)
            foto("cartera-compra-sin-asignar-elegir-etf")
        }
        escena {
            esperar("Compras sin ETF asignado (a coste)")
            foto("inicio-con-compra-sin-asignar", alta = true)
        }
    }

    @Test
    fun cuentas() {
        configurar()
        sembrar()
        runBlocking { DatosCapturas.conPermisoPorCaducar(app) }
        app.secretos.guardarClaveBanco(Persona.P1, APP_ID, claveInventada())
        escena {
            esperar("Hay que renovar su permiso")
            arriba("Gestionar")
            foto("inicio-cuentas-permiso-por-caducar")
            pulsar("Gestionar")
            esperar("Saldo en cuentas")
            foto("cuentas", alta = true)
            esperar("Reconectar", enLista = true)
            arriba("Trade Republic · conectada por Luis")
            foto("cuentas-permiso-por-caducar")
        }
        escena {
            pulsar("Gestionar")
            esperar("Saldo en cuentas")
            pulsar("Conectar banco")
            esperar("¿Quién conecta?")
            foto("cuentas-conectar-banco")
        }
        escena {
            pulsar("Gestionar")
            esperar("Saldo en cuentas")
            pulsar("Cambiar alias")
            esperar("Alias")
            foto("cuentas-cambiar-alias")
        }
    }

    @Test
    fun ajustes() {
        configurar()
        sembrar()
        escena {
            pestana("Ajustes")
            esperar("Personas")
            foto("ajustes", alta = true)
            arriba("Sincronizar")
            foto("ajustes-sincronizacion-sin-emparejar")
            arriba("Avisos")
            foto("ajustes-avisos")
            arriba("Copias de los datos")
            foto("ajustes-copias")
            arriba("Bancos (Enable Banking)")
            foto("ajustes-bancos-sin-claves")
            pulsar("Pegar")
            esperar("Pegar la clave")
            foto("ajustes-pegar-clave")
        }
        escena {
            pestana("Ajustes")
            pulsar("Editar presupuestos")
            esperar("Sin límite", enLista = true)
            foto("ajustes-presupuestos", alta = true)
        }
    }

    @Test
    fun ajustesConTodoConfigurado() {
        configurar()
        sembrar()
        val ahora = System.currentTimeMillis()
        Persona.entries.forEach { app.secretos.guardarClaveBanco(it, APP_ID, claveInventada()) }
        app.secretos.guardarTokenEodhd("tokenInventadoCapturas123")
        Emparejados(app.secretos).guardar(Emparejado("movil-de-luis", ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() }))))
        EstadoSincronizacion(app).guardar(UltimaSincronizacion(ahora - 2 * 60 * 60 * 1000, Via.WIFI, ok = true, enviados = 12, recibidos = 7))
        escena {
            pestana("Ajustes")
            esperar("Personas")
            foto("ajustes-configurado", alta = true)
            arriba("Sincronizar")
            foto("ajustes-sincronizacion-emparejado")
            arriba("Bancos (Enable Banking)")
            foto("ajustes-bancos")
        }
    }
}
