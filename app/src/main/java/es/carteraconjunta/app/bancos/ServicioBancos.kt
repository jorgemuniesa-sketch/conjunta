package es.carteraconjunta.app.bancos

import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.Reparaciones
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.CabecerasPsu
import es.carteraconjunta.core.banco.ClienteEnableBanking
import es.carteraconjunta.core.banco.ErrorBanco
import es.carteraconjunta.core.seguridad.SecretosIlegibles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale

/** El módulo de bancos de este proceso: repositorio, sesiones, lecturas y conexión. */
val AppConjunta.bancos: ServicioBancos
    get() = servicio("bancos.servicio") { ServicioBancos(this) }

/** Estado de la vuelta del banco, para la pantalla de [VueltaBancoActivity]. */
sealed interface EstadoConexion {
    data object Inactiva : EstadoConexion
    data object EnCurso : EstadoConexion
    class Hecha(val resultado: ConexionBancos.Resultado) : EstadoConexion
    class Fallo(val mensaje: String) : EstadoConexion
}

class ServicioBancos(private val app: AppConjunta) {

    val repo = RepositorioBancos(app.db, { app.preferencias.origen }, app::ahora, app.ajustesCompartidos)
    val sesiones by lazy { SesionesBanco(app.secretos) }

    /** Un cliente por persona y pasada, firmado con la clave de quien conectó el banco. */
    private val clientes: (Persona) -> ClienteEnableBanking? = { persona ->
        app.secretos.claveBanco(persona)?.let { (appId, clave) -> ClienteEnableBanking(appId, clave) }
    }

    /** Lo leído del banco se recategoriza aunque Android cierre la app a medias: lo termina el siguiente arranque. */
    private val apunte = object : ApunteRecalculo {
        override fun apuntar(): Long = Reparaciones.pedirRecalculo(app)
        override fun hecho(pedido: Long) = Reparaciones.recalculado(app, pedido)
    }

    private val lector by lazy {
        LectorBancos(
            repo, sesiones, clientes, app::ahora, yo = { app.preferencias.yo }, apunte = apunte,
            alCambiarMovimientos = app::alCambiarMovimientos, releerEntera = releerEntera,
        )
    }

    /** Una vez tras actualizar, cada cuenta se relee entera para rellenar la cuenta de la otra parte (`Reparaciones`). */
    private val releerEntera = object : LectorBancos.ReleerEntera {
        override fun falta(cuentaId: String) = Reparaciones.faltaReleer(app, cuentaId)
        override fun hecha(cuentaId: String) = Reparaciones.releida(app, cuentaId)
    }
    val conexion by lazy {
        ConexionBancos(repo, sesiones, clientes, app::ahora, apunte = apunte, alCambiarMovimientos = app::alCambiarMovimientos)
    }

    /** Lecturas y conexiones de una en una, aunque las lancen a la vez WorkManager y la pantalla. */
    private val turno = Mutex()

    private val _estadoConexion = MutableStateFlow<EstadoConexion>(EstadoConexion.Inactiva)
    val estadoConexion: StateFlow<EstadoConexion> = _estadoConexion

    suspend fun leerTodas(presencia: CabecerasPsu?, antiguedad: java.time.Duration? = null): LectorBancos.Resultado? = turno.withLock {
        try {
            lector.leerTodas(presencia, antiguedad = antiguedad)
        } catch (e: SecretosIlegibles) {
            repo.registrar(app.ahora(), false, e.message.orEmpty())
            null
        }
    }

    /** Lee solo la cuenta [cuentaId], en el mismo turno que las demás lecturas (ver [LectorBancos.leerCuenta]). */
    suspend fun leerCuenta(cuentaId: String, presencia: CabecerasPsu?): LectorBancos.Resultado? = turno.withLock {
        try {
            lector.leerCuenta(cuentaId, presencia)
        } catch (e: SecretosIlegibles) {
            repo.registrar(app.ahora(), false, e.message.orEmpty(), TIPO_EJECUCION_CUENTA)
            LectorBancos.Resultado(0, 1, 0, false, e.message.orEmpty(), listOfNotNull(e.message))
        }
    }

    /** Procesa la vuelta del banco en segundo plano: sigue aunque se cierre la pantalla. */
    fun completarConexion(url: String) {
        _estadoConexion.value = EstadoConexion.EnCurso
        app.ambito.launch {
            _estadoConexion.value = try {
                turno.withLock { EstadoConexion.Hecha(conexion.completar(url, cabecerasPresencia())) }
            } catch (e: ErrorBanco) {
                repo.registrar(app.ahora(), false, "No se pudo conectar el banco: ${e.message}")
                EstadoConexion.Fallo(e.message.orEmpty())
            } catch (e: SinClaveBanco) {
                EstadoConexion.Fallo(e.message.orEmpty())
            } catch (e: SecretosIlegibles) {
                EstadoConexion.Fallo(e.message.orEmpty())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Cualquier otro fallo: sin esto la pantalla se quedaría en «conectando» para siempre. Sin el mensaje
                // original, que podría citar datos de la respuesta del banco.
                EstadoConexion.Fallo("No se pudo terminar la conexión. Vuelve a intentarlo.")
            }
        }
    }

    fun olvidarConexion() {
        _estadoConexion.value = EstadoConexion.Inactiva
    }

    companion object {
        /**
         * Cabeceras de lectura con el usuario delante. La IP pública no se conoce y no se pregunta a ningún servicio
         * externo: si el banco la exige, [CabecerasPsu.paraBanco] no manda ninguna y la lectura cuenta como de fondo.
         */
        fun cabecerasPresencia(): CabecerasPsu = CabecerasPsu(
            userAgent = System.getProperty("http.agent")?.takeIf { it.isNotBlank() } ?: "CarteraConjunta (Android)",
            acceptLanguage = Locale.getDefault().toLanguageTag(),
        )
    }
}
