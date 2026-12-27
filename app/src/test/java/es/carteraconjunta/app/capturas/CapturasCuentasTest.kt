package es.carteraconjunta.app.capturas

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.bancos.AutorizacionPendiente
import es.carteraconjunta.app.bancos.AvisoLectura
import es.carteraconjunta.app.bancos.DatosDelBanco
import es.carteraconjunta.app.bancos.EnCurso
import es.carteraconjunta.app.bancos.PantallaCuenta
import es.carteraconjunta.app.bancos.RepositorioBancos
import es.carteraconjunta.app.bancos.TIPO_EJECUCION
import es.carteraconjunta.app.bancos.TIPO_EJECUCION_CUENTA
import es.carteraconjunta.app.bancos.bancos
import es.carteraconjunta.app.datos.db.EjecucionE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.CuadreSaldo
import es.carteraconjunta.core.banco.SaldoLeido
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.app.AppConjunta
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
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
        esperar("Todo lo demás")
    }

    @Test
    fun listaDeCuentas() {
        conCuentas()
        escena {
            inicioListo()
            pulsar("Cuentas y conexiones")
            esperar("en 3 cuentas", subcadena = true)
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
            pulsar("Cuentas y conexiones")
            esperar("en 3 cuentas", subcadena = true)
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
            pulsar("Nombre", enLista = true)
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

    /**
     * Lo que dice el banco en la cuenta de Trade Republic: pagos con tarjeta con su tipo de comercio, un cajero y una
     * compra suelta de valores, sin concepto; y unos saldos leídos en los que el del día 3 ya no cuadra (falta un gasto
     * de 23,40 €).
     */
    private fun conDatosDelBanco() = runBlocking {
        val hoy = AppConjunta.hoyMadridFecha()
        val ahora = System.currentTimeMillis()
        fun mov(id: String, dias: Long, centimos: Long, mcc: String? = null, codigo: String? = null) = MovimientoE(
            DatosCapturas.BROKER, id, hoy.minusDays(dias).toString(), centimos, "", null, "banco", null, null, null, ahora,
            "movil-capturas", mcc = mcc, bankCode = codigo,
        )
        app.db.bancos().guardarMovimientos(
            listOf(
                mov("cap-banco-cena", 0, -3_850, "5812", "CCRD/POSD"),
                mov("cap-banco-super", 1, -4_212, "5411"),
                mov("cap-banco-cajero", 1, -6_000, "6011", "PMNT-CCRD-CWDL"),
                mov("cap-banco-gasolina", 2, -5_000, "5541"),
                mov("cap-banco-valores", 2, -15_000, codigo = "SECU: Compra de valores"),
                mov("cap-banco-intereses", 3, 312, codigo = "INTR: Interest"),
            ),
        )
        app.alCambiarMovimientos()
        val leidos = (6L downTo 0L).map { d ->
            SaldoLeido(hoy.minusDays(d), Dinero(126_408), Dinero(if (d >= 4) 50_000 else 47_660))
        }
        app.ajustesCompartidos.esperar()
        app.ajustesCompartidos.guardar(RepositorioBancos.ID_SALDOS + DatosCapturas.BROKER, CuadreSaldo.aTexto(leidos))
        app.ajustesCompartidos.asentar()
    }

    @Test
    fun unaCuentaConLoQueDiceElBanco() {
        conCuentas()
        conDatosDelBanco()
        escena {
            inicioListo()
            pulsar("Cuenta de efectivo")
            esperar("El saldo no cuadra con los movimientos", enLista = true)
            foto("cuenta-datos-del-banco", alta = true)
            esperar("Pago con tarjeta · Gasolineras", enLista = true)
            arriba("Últimos movimientos", enLista = true)
            foto("cuenta-movimientos-segun-el-banco")
        }
    }

    private fun movimiento(centimos: Long, mcc: String? = null, codigo: String? = null) = Movimiento(
        "tr", "m$centimos", LocalDate.parse("2026-09-30"), Dinero(centimos), "", null, OrigenMovimiento.BANCO,
        null, null, null, mcc = mcc, codigoBanco = codigo,
    )

    @Test
    fun datosDelBancoEnElDetalle() {
        configurar()
        val ejemplos = listOf(
            movimiento(-3_850, "5812", "CCRD/POSD"),
            movimiento(-6_000, "6011", "PMNT-CCRD-CWDL"),
            movimiento(-15_000, codigo = "SECU: Compra de valores"),
            movimiento(312, codigo = "INTR: Interest"),
            movimiento(1_299, "5411"),
            movimiento(-2_000, codigo = "017/02: LIQUIDACIÓN PERIÓDICA"),
        )
        escena(contenido = {
            Column(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(Espacio.l),
                verticalArrangement = Arrangement.spacedBy(Espacio.m),
            ) {
                Text("Según el banco, en el detalle", style = MaterialTheme.typography.titleLarge)
                Tarjeta(relleno = 0.dp, separacion = 0.dp) {
                    ejemplos.forEachIndexed { i, m ->
                        if (i > 0) HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        DatosDelBanco(m)
                    }
                }
            }
        }) {
            esperar("Pago con tarjeta · Restaurantes (MCC 5812)")
            foto("datos-del-banco")
        }
    }

    @Test
    fun leerAhoraUnaCuenta() {
        conCuentas()
        val casa = runBlocking { app.db.bancos().cuenta(DatosCapturas.CASA) }!!
        for ((nombre, enCurso, aviso) in listOf(
            Triple("cuenta-leyendo", EnCurso.LEYENDO_CUENTA, null),
            Triple("cuenta-leer-sin-red", EnCurso.CUENTA_ESPERANDO_RED, null),
            Triple("cuenta-leer-fallo", null, AvisoLectura(false, "El banco no permite más lecturas por ahora; se reintentará más tarde")),
        )) {
            escena(contenido = {
                PantallaCuenta(
                    app, casa, "Cuentas", {}, enCurso = enCurso, puedeLeer = enCurso == null, aMedias = null, alPegarVuelta = {},
                    alDescartarAMedias = {}, alLeerAhora = {}, avisoLectura = aviso, alReconectar = {}, alEditarAlias = {},
                    alCambiarTitular = {}, alCambiarSoloInversion = {},
                    modifier = Modifier.background(MaterialTheme.colorScheme.background),
                )
            }) {
                esperar("Leer ahora")
                foto(nombre)
            }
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
            pulsar("Conectad un banco")
            esperar("Conectad vuestros bancos")
            foto("cuentas-vacio-conexion-a-medias", alta = true)
        }
    }

    @Test
    fun historialDeLecturas() {
        conCuentas()
        runBlocking {
            val dao = app.db.bancos()
            val ahora = System.currentTimeMillis()
            val hora = 60 * 60 * 1000L
            val dia = 24 * hora
            val bien = "Leídas 3 de 3 cuentas; 2 movimientos nuevos o cambiados."
            listOf(
                EjecucionE(kind = TIPO_EJECUCION, startedAt = ahora - 30 * 60 * 1000L, ok = true, note = bien),
                EjecucionE(kind = TIPO_EJECUCION, startedAt = ahora - 4 * hora, ok = true, note = bien),
                EjecucionE(
                    kind = TIPO_EJECUCION, startedAt = ahora - dia, ok = false,
                    note = "Leídas 2 de 3 cuentas; 0 movimientos nuevos o cambiados.\nTrade Republic: No se pudo conectar con Enable Banking (tiempo agotado)",
                ),
                EjecucionE(kind = TIPO_EJECUCION, startedAt = ahora - dia - 3 * hora, ok = true, note = bien),
                EjecucionE(
                    kind = TIPO_EJECUCION_CUENTA, startedAt = ahora - 3 * dia, ok = false,
                    note = "Ibercaja ···7740: El banco no permite más lecturas por ahora; se reintentará más tarde",
                ),
                EjecucionE(
                    kind = TIPO_EJECUCION, startedAt = ahora - 5 * dia, ok = true,
                    note = "Leídas 3 de 3 cuentas; 0 movimientos nuevos o cambiados.\nTrade Republic: la copia del permiso en este móvil ha caducado; la lee el otro móvil",
                ),
            ).forEach { dao.registrar(it) }
        }
        escena {
            esperar("Todo lo demás")
            pulsar("Cuentas y conexiones")
            esperar("en 3 cuentas", subcadena = true)
            pulsar("Historial de lecturas", enLista = true)
            esperar("Cada cuenta")
            foto("cuentas-historial-lecturas", alta = true)
        }
    }
}
