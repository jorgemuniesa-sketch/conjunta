package es.carteraconjunta.tester.android

import android.content.Context
import android.content.pm.PackageManager
import es.carteraconjunta.tester.logica.Agente
import es.carteraconjunta.tester.logica.ClienteAnthropic
import es.carteraconjunta.tester.logica.ErrorApi
import es.carteraconjunta.tester.logica.Estado
import es.carteraconjunta.tester.logica.Paquetes
import es.carteraconjunta.tester.logica.Progreso
import es.carteraconjunta.tester.logica.Resultado
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Si la persona está mirando el tester (entonces la revisión espera en vez de volver a abrir la app revisada). */
object EstadoTester {
    @Volatile
    var visible: Boolean = false
}

/**
 * Pone en marcha y para la revisión. Vive en el proceso de la app, que el servicio de accesibilidad mantiene vivo
 * mientras está activado. Parar corta el recorrido (también la petición en curso) y pasa al informe con lo hallado;
 * parar otra vez se salta la última llamada y deja el informe armado en el móvil.
 */
object Controlador {
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val progreso = MutableStateFlow<Progreso?>(null)
    val enMarcha = MutableStateFlow(false)
    val ultimo = MutableStateFlow<Resultado?>(null)
    val servicioActivo = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)

    @Volatile private var recorrido: Job? = null
    @Volatile private var cierre: Job? = null

    fun instalada(context: Context, paquete: String): Boolean = try {
        context.packageManager.getPackageInfo(paquete, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    /** Empieza una revisión. Devuelve por qué no se puede, o null si ha empezado. */
    fun empezar(context: Context): String? {
        val ctx = context.applicationContext
        if (enMarcha.value) return "Ya hay una revisión en marcha."
        val servicio = ServicioRevisor.instancia ?: return "Activa antes el permiso de accesibilidad del tester."
        val clave = AlmacenClave(ctx)
        if (!clave.hay()) return "Pon antes la clave de Anthropic."
        val ajustes = Ajustes(ctx)
        val paquete = ajustes.paquete
        if (!instalada(ctx, paquete)) return "${Paquetes.nombre(paquete)} no está instalada en este móvil."
        servicio.limitarA(paquete)

        val cliente = ClienteAnthropic(
            clave = { clave.leer() },
            alReintentar = { msg -> progreso.update { it?.copy(mensaje = msg) } },
        )
        val agente = Agente(cliente, servicio, paquete, ajustes.limites, alProgresar = { p ->
            progreso.value = p
            Avisos.progreso(ctx, p)
        })
        error.value = null
        enMarcha.value = true
        ambito.launch {
            var fallo: ErrorApi? = null
            recorrido = launch {
                try {
                    if (paquete == Paquetes.PRUEBAS && ajustes.cargarDemo) {
                        servicio.cargarDemo()
                        delay(3000)
                    }
                    agente.recorrer()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ErrorApi) {
                    fallo = e
                    agente.motivoFin = "Error: ${e.mensajeUsuario}"
                } catch (e: Exception) {
                    fallo = ErrorApi(0, null, "Error inesperado: ${e.javaClass.simpleName}", false)
                    agente.motivoFin = "Error inesperado: ${e.javaClass.simpleName}"
                }
            }
            recorrido?.join()
            fallo?.let { error.value = it.mensajeUsuario }

            // Con la clave mala o sin saldo, las llamadas finales fallarían igual.
            val sinApi = fallo?.codigo in setOf(0, 401, 402, 403)
            if (!sinApi) {
                cierre = launch {
                    try {
                        agente.cerrar()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: ErrorApi) {
                        error.value = "No se pudo escribir el informe con Claude: ${e.mensajeUsuario} Queda el armado en el móvil."
                    } catch (e: Exception) {
                        error.value = "No se pudo escribir el informe con Claude (${e.javaClass.simpleName}). Queda el armado en el móvil."
                    }
                }
                cierre?.join()
            }
            // Lo que Claude haya llegado a escribir y, para lo que falte, la versión local.
            val resultado = agente.resultadoLocal()
            AlmacenRevisiones(ctx).guardar(resultado)
            ultimo.value = resultado
            val estado = when {
                fallo != null -> Estado.ERROR
                agente.motivoFin.startsWith("Parada") -> Estado.PARADA
                else -> Estado.TERMINADA
            }
            progreso.value = Progreso(estado, agente.paso, ajustes.pasosMax, "—", agente.hallazgos, resultado.tokens, agente.motivoFin)
            enMarcha.value = false
            recorrido = null
            cierre = null
            Avisos.terminada(ctx, resultado)
        }
        return null
    }

    /** Para el recorrido; si ya se está escribiendo el informe, para eso también. */
    fun parar() {
        val r = recorrido
        if (r != null && r.isActive) {
            r.cancel()
            return
        }
        cierre?.cancel()
    }

    /** Vuelve a poner delante la app revisada (desde el botón «Volver a la revisión»). */
    fun volverALaApp(context: Context) {
        val servicio = ServicioRevisor.instancia ?: return
        val paquete = Ajustes(context).paquete
        ambito.launch { servicio.abrir(paquete) }
    }
}
