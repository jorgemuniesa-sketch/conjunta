package es.carteraconjunta.app.ui.inicio

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex

/*
 * Tirar para actualizar en Inicio: leer los bancos, los precios y pasar por el buzón cifrado, de uno en uno, y decir en
 * una línea cómo ha ido. Sin Android, para probarlo con JUnit; lo que hace cada parte en la app está en
 * `ActualizacionApp.kt`.
 */

/** Cómo ha terminado una de las tres partes. */
enum class FinPaso {
    /** Ha hecho su trabajo y ha ido bien. */
    HECHO,

    /** No había nada que hacer: sin cuentas, sin cierres pendientes o sin emparejar. */
    NADA,

    /** No ha podido salir a internet. */
    SIN_RED,

    /** Lo ha intentado y ha fallado. */
    FALLO,

    /** Sigue trabajando en segundo plano: ha tardado más de lo que se espera con la pantalla delante. */
    SIGUE,
}

/** Lo que se dice al terminar, en una línea. */
enum class ResultadoActualizar {
    AL_DIA,
    NADA_QUE_ACTUALIZAR,
    SIN_CONEXION,
    BANCOS_CON_FALLOS,
    SIGUE_EN_SEGUNDO_PLANO,
    BUZON_CON_FALLO,
    ;

    companion object {
        /**
         * El resumen de las tres partes. Manda lo que la persona tiene que saber primero: un banco que no se ha leído,
         * después la falta de conexión, después que aún no ha terminado, y solo al final el buzón, que se reintenta solo.
         */
        fun de(bancos: FinPaso, precios: FinPaso, buzon: FinPaso): ResultadoActualizar = when {
            bancos == FinPaso.FALLO -> BANCOS_CON_FALLOS
            bancos == FinPaso.SIN_RED || buzon == FinPaso.SIN_RED -> SIN_CONEXION
            // Unos precios que esperan (un reintento, la red) llegan solos: no es un fallo que contar.
            bancos == FinPaso.SIGUE || precios == FinPaso.SIGUE || precios == FinPaso.SIN_RED -> SIGUE_EN_SEGUNDO_PLANO
            buzon == FinPaso.FALLO -> BUZON_CON_FALLO
            bancos == FinPaso.HECHO || precios == FinPaso.HECHO || buzon == FinPaso.HECHO -> AL_DIA
            else -> NADA_QUE_ACTUALIZAR
        }
    }
}

/** En qué está la actualización que se pide tirando de Inicio. */
sealed interface EstadoActualizacion {
    data object Reposo : EstadoActualizacion
    data object EnCurso : EstadoActualizacion

    /** Ha terminado y aún no se ha dicho ([ActualizadorInicio.visto]). [numero] distingue una de la siguiente. */
    data class Terminada(val resultado: ResultadoActualizar, val numero: Int) : EstadoActualizacion
}

/**
 * Una actualización completa pedida por la persona. Solo hay una a la vez: quien la pide mientras otra está en marcha no
 * lanza nada nuevo. Cada parte ([bancos], [precios], [buzon]) se encarga de no repetir un trabajo que ya esté corriendo
 * por su cuenta. Sin conexión ([hayRed]) no se intenta nada.
 */
class ActualizadorInicio(
    private val hayRed: () -> Boolean,
    private val bancos: suspend () -> FinPaso,
    private val precios: suspend () -> FinPaso,
    private val buzon: suspend () -> FinPaso,
) {
    private val turno = Mutex()
    private var numero = 0
    private val actual = MutableStateFlow<EstadoActualizacion>(EstadoActualizacion.Reposo)

    val estado: StateFlow<EstadoActualizacion> = actual.asStateFlow()

    /**
     * Actualiza y devuelve cómo ha ido; null si ya había una actualización en marcha (esa sigue y dirá su resultado).
     * Primero los bancos, que traen los movimientos; después los precios; y al final el buzón, que así ya sube lo leído.
     */
    suspend fun actualizar(): ResultadoActualizar? {
        if (!turno.tryLock()) return null
        try {
            actual.value = EstadoActualizacion.EnCurso
            val resultado = if (!hayRed()) {
                ResultadoActualizar.SIN_CONEXION
            } else {
                ResultadoActualizar.de(parte(bancos), parte(precios), parte(buzon))
            }
            actual.value = EstadoActualizacion.Terminada(resultado, ++numero)
            return resultado
        } catch (e: CancellationException) {
            actual.value = EstadoActualizacion.Reposo
            throw e
        } finally {
            turno.unlock()
        }
    }

    /** El resultado ya se ha dicho: no se vuelve a enseñar. */
    fun visto() {
        if (actual.value is EstadoActualizacion.Terminada) actual.value = EstadoActualizacion.Reposo
    }

    /** Un fallo inesperado en una parte no deja la pantalla actualizando para siempre ni se lleva a las demás. */
    private suspend fun parte(trabajo: suspend () -> FinPaso): FinPaso = try {
        trabajo()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        FinPaso.FALLO
    }
}
