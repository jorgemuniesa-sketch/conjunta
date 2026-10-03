package es.carteraconjunta.app.capturas

import es.carteraconjunta.app.bancos.AutorizacionPendiente
import es.carteraconjunta.app.bancos.bancos
import es.carteraconjunta.core.Persona
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Las capturas de las cuentas: la tarjeta de Inicio, la lista por titular y la pantalla de una cuenta, con los datos
 * inventados de [DatosCapturas] (tres cuentas, una con el permiso a punto de caducar). Cómo se ejecutan, en
 * [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasCuentasTest : CapturasBase() {

    private fun conCuentas() {
        configurar()
        sembrar()
        runBlocking { DatosCapturas.conPermisoPorCaducar(app) }
        app.secretos.guardarClaveBanco(Persona.P1, APP_ID, claveInventada())
    }

    /**
     * Inicio ya tiene todo en su sitio: el presupuesto del mes llega un poco después que el resto y empuja hacia abajo
     * la tarjeta de las cuentas. Hasta entonces, la posición de lo que se quiere pulsar no es la definitiva.
     */
    private fun Escena.inicioListo() {
        esperar("El permiso caduca en 6 días")
        esperar("Gasto total del mes")
    }

    @Test
    fun listaDeCuentas() {
        conCuentas()
        escena {
            inicioListo()
            arriba("Gestionar")
            foto("inicio-cuentas-permiso-por-caducar")
            pulsar("Gestionar")
            esperar("Saldo total")
            foto("cuentas", alta = true)
            pulsar("Conectar banco")
            esperar("¿Quién conecta?")
            foto("cuentas-conectar-banco")
        }
    }

    @Test
    fun unaCuenta() {
        conCuentas()
        escena {
            inicioListo()
            pulsar("Gestionar")
            esperar("Saldo total")
            pulsar("Cuenta de casa")
            // Primero, que ya esté la pantalla de la cuenta: hasta entonces la lista que se desplaza es la de cuentas.
            esperar("Leer ahora")
            esperar("Últimos movimientos", enLista = true)
            arriba("Cuenta de casa", enLista = true)
            foto("cuenta", alta = true)
            arriba("Este mes", enLista = true)
            foto("cuenta-mes-y-movimientos")
            arriba("Conexión con el banco", enLista = true)
            foto("cuenta-conexion-y-ajustes")
            pulsar("Cambiar alias", enLista = true)
            fotoDeDialogoConCampos("cuenta-cambiar-alias")
        }
    }

    @Test
    fun unaCuentaDesdeInicioConElPermisoPorCaducar() {
        conCuentas()
        // La cuenta de Trade Republic la conectó Luis: con su clave en este móvil, al reconectar ya va elegido.
        app.secretos.guardarClaveBanco(Persona.P2, APP_ID, claveInventada())
        escena {
            inicioListo()
            // Desde Inicio se abre la cuenta directamente, y se vuelve a Inicio.
            pulsar("Cuenta de efectivo")
            esperar("Reconectar")
            foto("cuenta-permiso-por-caducar", alta = true)
            pulsar("Reconectar")
            esperar("¿Quién conecta?")
            foto("cuenta-reconectar")
        }
    }

    @Test
    fun conexionAMediasYSinCuentas() {
        configurar()
        app.secretos.guardarClaveBanco(Persona.P1, APP_ID, claveInventada())
        // Una conexión empezada en el navegador que aún no ha vuelto a la app.
        app.bancos.sesiones.guardarPendiente(
            AutorizacionPendiente("estado-inventado", Persona.P1, "Ibercaja", "ES", emptyList(), System.currentTimeMillis() - 4 * 60_000),
        )
        escena {
            // Con la app aún vacía Inicio son los primeros pasos: el del banco lleva a la lista de cuentas.
            pulsar("Conecta un banco")
            esperar("Conecta vuestros bancos")
            foto("cuentas-vacio-conexion-a-medias", alta = true)
        }
    }
}
