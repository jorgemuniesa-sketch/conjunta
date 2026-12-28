package es.carteraconjunta.app.bancos

import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.CabecerasPsu
import es.carteraconjunta.core.banco.ClienteEnableBanking
import es.carteraconjunta.core.banco.ErrorBanco
import es.carteraconjunta.core.banco.LectorCuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.seguridad.SecretosIlegibles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * Una pasada de lectura de todas las cuentas: saldo y movimientos recientes de cada una, con la sesión de quien la
 * conectó. Se puede repetir sin duplicar nada (los movimientos se guardan por su id estable) y recupera los días que
 * se haya saltado. No pasa de [maxPeticiones] peticiones a Enable Banking: lo que no cabe queda para la siguiente.
 *
 * Una cuenta solo cuenta como leída (y avanza su `last_sync`) si su lectura llegó hasta la última página. Si se queda
 * sin páginas o falla a medias, la siguiente pasada vuelve a pedir la misma ventana, y como empieza por las cuentas que
 * llevan más tiempo sin leerse, esa va la primera y con todas las páginas.
 */
class LectorBancos(
    private val repo: RepositorioBancos,
    private val sesiones: SesionesBanco,
    private val clientes: (Persona) -> ClienteEnableBanking?,
    private val ahora: () -> Long,
    private val reloj: Clock = Clock.systemUTC(),
    /** De quién es este móvil, para saber qué cuentas le toca leer al otro. null si aún no se sabe. */
    private val yo: () -> Persona? = { null },
    /** Dónde se apunta, antes de guardar nada, que lo leído aún no se ha recategorizado. */
    private val apunte: ApunteRecalculo? = null,
    /** Cuentas que hay que releer enteras ([DIAS_MAXIMOS]) una vez, aunque se leyeran hace poco (ver `Reparaciones`). */
    private val releerEntera: ReleerEntera? = null,
    private val alCambiarMovimientos: suspend () -> Unit = {},
) {
    /** Lo que guarda qué cuentas hay que releer enteras una vez y cuáles ya se releyeron. */
    interface ReleerEntera {
        fun falta(cuentaId: String): Boolean
        fun hecha(cuentaId: String)
    }

    /**
     * Cómo fue una pasada. [avisos] son los problemas, cada uno con el nombre de su cuenta delante, como van en
     * [nota]; [problemas], los mismos sin el nombre, para decirlos en la pantalla de una cuenta.
     */
    class Resultado(
        val leidas: Int,
        val total: Int,
        val cambiados: Int,
        val ok: Boolean,
        val nota: String,
        val problemas: List<String> = emptyList(),
    )

    /**
     * [presencia] solo con el usuario delante (al abrir la app o tocar *Actualizar*). Con [antiguedad] (al abrir la app)
     * solo lee las cuentas que nadie ha leído en ese tiempo: `last_sync` viaja entre los móviles, así que una cuenta que
     * el otro móvil acaba de leer no se vuelve a pedir al banco. Devuelve null si no hay cuentas que leer; si las hay,
     * deja la pasada en `sync_runs`.
     */
    suspend fun leerTodas(presencia: CabecerasPsu?, maxPeticiones: Int = MAX_PETICIONES, antiguedad: Duration? = null): Resultado? =
        leer(presencia, maxPeticiones, soloCuenta = null, antiguedad = antiguedad)

    /**
     * Lee solo la cuenta [cuentaId] (*Leer ahora* en su pantalla), con las mismas reglas y el mismo tope de peticiones
     * que [leerTodas]. Queda en `sync_runs` con su propio tipo ([TIPO_EJECUCION_CUENTA]): no cuenta como la lectura de
     * todas, así que no retrasa la que hace la app al abrirse ni cambia los avisos de lecturas fallidas.
     *
     * null si la cuenta no existe. Si está caducada y este móvil no tiene una sesión renovada ([sesionRenovada]), no se
     * pide nada al banco, y el resultado lo dice en [Resultado.problemas].
     */
    suspend fun leerCuenta(cuentaId: String, presencia: CabecerasPsu?, maxPeticiones: Int = MAX_PETICIONES): Resultado? =
        leer(presencia, maxPeticiones, soloCuenta = cuentaId, antiguedad = null)

    private suspend fun leer(presencia: CabecerasPsu?, maxPeticiones: Int, soloCuenta: String?, antiguedad: Duration?): Resultado? {
        val inicio = ahora()
        val tipo = if (soloCuenta == null) TIPO_EJECUCION else TIPO_EJECUCION_CUENTA
        // Las que llevan más tiempo sin leerse, primero: si no caben todas, la siguiente pasada sigue por las demás.
        // Una cuenta sin sesión en este móvil se avisa aunque la lea el otro: hasta que los móviles se junten o
        // coincidan en casa no llega nada de ella.
        val quien = yo()
        fun ajena(c: CuentaE) = quien != null && c.connectedBy != quien.id
        val todas = repo.leerCuentas().filter { soloCuenta == null || it.id == soloCuenta }
        // Una cuenta caducada vuelve a leerse en cuanto este móvil tiene una sesión vigente más nueva que el permiso con
        // el que se marcó (la renovó el otro móvil y ha llegado al sincronizar).
        val instante = reloj.instant()
        fun leible(c: CuentaE) = c.status != EstadoCuenta.CADUCADA.id || sesionRenovada(c, sesiones.leer(c.id), instante)
        if (soloCuenta != null) {
            val sola = todas.singleOrNull() ?: return null
            if (!leible(sola)) {
                val nota = "${nombreCuenta(sola)}: $PERMISO_CADUCADO"
                repo.registrar(inicio, false, nota, tipo)
                return Resultado(0, 1, 0, false, nota, listOf(PERMISO_CADUCADO))
            }
        }
        val cuentas = todas
            .filter { leible(it) }
            .filter { c -> antiguedad == null || c.lastSync.let { it == null || inicio - it > antiguedad.toMillis() } }
            .sortedWith(compareBy(nullsFirst()) { it.lastSync })
        if (cuentas.isEmpty()) return null

        val usados = LinkedHashMap<Persona, ClienteEnableBanking?>()
        fun peticiones() = usados.values.sumOf { it?.peticiones ?: 0 }
        val avisos = mutableListOf<String>()
        val problemas = mutableListOf<String>()
        fun avisar(nombre: String, texto: String) {
            avisos += "$nombre: $texto"
            problemas += texto
        }
        var leidas = 0
        var cambiados = 0
        var fallos = 0
        var aplazadas = 0
        var cortada: String? = null
        var ilegibles = false

        // Antes de guardar nada: si Android cierra la app con media pasada guardada, el siguiente arranque recategoriza
        // lo que llegó (la pasada siguiente puede no traer nada nuevo y no lo haría).
        val pedido = apunte?.apuntar()
        try {
            suspend fun cadaCuenta() {
                for (c in cuentas) {
                    val nombre = nombreCuenta(c)
                    val sesion = sesiones.leer(c.id)
                    if (sesion == null) {
                        // La de la otra persona la lee su móvil: aquí se dice, pero no es un fallo de este.
                        if (ajena(c)) {
                            avisar(nombre, SIN_SESION_AJENA)
                        } else {
                            avisar(nombre, "no hay sesión en este móvil; se arregla sincronizando con el otro móvil o volviendo a conectarla")
                            fallos++
                        }
                        continue
                    }
                    if (!sesion.validaHasta.isAfter(instante)) {
                        // El estado de la cuenta viaja al otro móvil. Si la conectó la otra persona, la sesión de este
                        // móvil puede ser una copia antigua (ella ya la renovó en el suyo): aquí no se da la cuenta por
                        // caducada. Tampoco si la fila ya dice un permiso más largo que el de esta sesión: se renovó en
                        // el otro móvil y la sesión nueva aún no ha llegado.
                        when {
                            ajena(c) -> avisar(nombre, "la copia del permiso en este móvil ha caducado; la lee el otro móvil")
                            renovadaEnElOtro(c, sesion) -> avisar(nombre, PERMISO_RENOVADO_EN_EL_OTRO)
                            else -> {
                                repo.marcarEstado(c.id, EstadoCuenta.CADUCADA)
                                avisar(nombre, PERMISO_CADUCADO)
                                fallos++
                            }
                        }
                        continue
                    }
                    val cliente = usados.getOrPut(sesion.conectadaPor) { clientes(sesion.conectadaPor) }
                    if (cliente == null) {
                        val quienConecto = if (sesion.conectadaPor == Persona.P1) "la persona 1" else "la persona 2"
                        avisar(nombre, "falta en Ajustes la clave de Enable Banking de $quienConecto")
                        fallos++
                        continue
                    }
                    val requeridas = RepositorioBancos.cabeceras(c)
                    val conCabeceras = presencia?.paraBanco(requeridas).orEmpty().isNotEmpty()
                    // Una petición para el saldo, otra de más si el banco rechaza las cabeceras, y el resto para páginas.
                    val paginas = maxPeticiones - peticiones() - 1 - (if (conCabeceras) 1 else 0)
                    if (paginas < 1) {
                        aplazadas++
                        continue
                    }
                    try {
                        val lectura = withContext(Dispatchers.IO) {
                            LectorCuenta(cliente, reloj).leer(
                                cuentaId = c.id,
                                uid = sesion.uid,
                                dias = if (releerEntera?.falta(c.id) == true) DIAS_MAXIMOS else diasALeer(c.lastSync),
                                moneda = c.currency,
                                presencia = presencia,
                                cabecerasRequeridas = requeridas,
                                maxPaginas = minOf(paginas, ClienteEnableBanking.MAX_PAGINAS),
                            )
                        }
                        cambiados += repo.guardarLectura(c.id, lectura, sesion)
                        if (lectura.completa) {
                            releerEntera?.hecha(c.id)
                            leidas++
                        } else {
                            // Se quedó sin páginas (o sin peticiones de la pasada): lo que llegó se guarda, pero la cuenta
                            // no cuenta como leída y su `last_sync` no avanza. La siguiente pasada empieza por ella, con
                            // todas las páginas, y vuelve a pedir la misma ventana. No es un fallo.
                            avisar(nombre, "quedaron páginas sin leer; la siguiente pasada vuelve a pedirla entera")
                        }
                    } catch (e: ErrorBanco.SesionCaducada) {
                        when {
                            ajena(c) -> avisar(nombre, "la copia del permiso en este móvil ya no vale; la lee el otro móvil")
                            renovadaEnElOtro(c, sesion) -> avisar(nombre, PERMISO_RENOVADO_EN_EL_OTRO)
                            else -> {
                                repo.marcarEstado(c.id, EstadoCuenta.CADUCADA)
                                avisar(nombre, e.message.orEmpty())
                                fallos++
                            }
                        }
                    } catch (e: ErrorBanco.LimiteBanco) {
                        // Se queda activa: la siguiente pasada lo vuelve a intentar.
                        avisar(nombre, e.message.orEmpty())
                        fallos++
                    } catch (e: ErrorBanco.AplicacionNoValida) {
                        repo.marcarEstado(c.id, EstadoCuenta.ERROR)
                        avisar(nombre, e.message.orEmpty())
                        fallos++
                    } catch (e: ErrorBanco) {
                        avisar(nombre, e.message.orEmpty())
                        fallos++
                    }
                }
            }
            // Con un tope de tiempo de verdad (en Default, y no con el reloj de quien llama, que en las pruebas es virtual y
            // se adelanta mientras se espera al banco).
            val terminada = withContext(Dispatchers.Default) { withTimeoutOrNull(TOPE_PASADA.toMillis()) { cadaCuenta() } }
            if (terminada == null) cortada = "La pasada se cortó al llegar a ${TOPE_PASADA.toMinutes()} minutos; $SE_LEE_EN_LA_SIGUIENTE"
        } catch (e: CancellationException) {
            cortada = "La pasada se cortó porque Android paró la tarea; $SE_LEE_EN_LA_SIGUIENTE"
            throw e
        } catch (e: SecretosIlegibles) {
            // La apunta quien ha pedido la lectura, una sola vez y como fallo: aquí no se ha llegado a leer nada.
            ilegibles = true
            throw e
        } catch (e: Exception) {
            cortada = "La pasada se cortó por un error inesperado; $SE_LEE_EN_LA_SIGUIENTE"
            fallos++
            throw e
        } finally {
            withContext(NonCancellable) {
                // También si la pasada se corta a medias (se cancela o falla algo inesperado): lo ya guardado no se
                // queda sin categoría ni sin sus compras hasta la siguiente lectura. Cortada, se recalcula aunque no se
                // haya contado nada: el corte puede llegar justo después de guardar una cuenta y antes de sumarla, y la
                // siguiente pasada, sin nada nuevo que guardar, ya no recalcularía.
                if (cambiados > 0 || cortada != null) {
                    alCambiarMovimientos()
                } else if (pedido != null) {
                    apunte.hecho(pedido)
                }
                if (aplazadas > 0) {
                    avisos += "Se llegó al máximo de $maxPeticiones peticiones: $aplazadas cuentas quedan para la siguiente pasada"
                }
                cortada?.let { avisos += it }
                // La pasada queda siempre apuntada, también si Android la corta o se pasa de tiempo.
                if (!ilegibles) repo.registrar(inicio, fallos == 0, nota(leidas, cuentas.size, cambiados, avisos), tipo)
            }
        }
        // Las páginas que faltan, el tope de peticiones, el corte por tiempo y la cuenta de la otra persona sin sesión
        // aquí no son fallos: la pasada siguiente sigue donde se quedó (ver el aviso de lecturas fallidas).
        return Resultado(leidas, cuentas.size, cambiados, fallos == 0, nota(leidas, cuentas.size, cambiados, avisos), problemas)
    }

    /**
     * La nota de `sync_runs`: el resumen y un aviso por línea, con el nombre de su cuenta delante. Así el historial de
     * lecturas sabe de qué cuenta es cada uno (ver `HistorialLecturas`) aunque el nombre lleve espacios.
     */
    private fun nota(leidas: Int, total: Int, cambiados: Int, avisos: List<String>) =
        (listOf("Leídas $leidas de $total cuentas; $cambiados movimientos nuevos o cambiados.") + avisos).joinToString("\n")

    /**
     * Los últimos 10 días o, si hace más que no se lee la cuenta, desde la última lectura (hasta 90 días). Una cuenta que
     * nunca se ha leído entera (el historial de la conexión falló, se cortó o no le quedaron peticiones) pide los 90
     * días: con solo 10 se perdería para siempre lo que hay entre medias.
     */
    internal fun diasALeer(ultimaLectura: Long?): Int {
        if (ultimaLectura == null) return DIAS_MAXIMOS
        val transcurridos = Duration.ofMillis((ahora() - ultimaLectura).coerceAtLeast(0)).toDays().toInt() + 1
        return transcurridos.coerceIn(DIAS_LECTURA, DIAS_MAXIMOS)
    }

    companion object {
        /** Peticiones externas como mucho por pasada (CLAUDE.md). */
        const val MAX_PETICIONES = 50
        const val DIAS_LECTURA = 10

        /** Lo que suelen dar los bancos pasada la primera hora tras autorizar. */
        const val DIAS_MAXIMOS = 90

        const val PERMISO_CADUCADO = "el permiso ha caducado; hay que volver a conectarla"

        /** La cuenta de la otra persona sin sesión en este móvil: la lee el suyo. No es un fallo de este móvil. */
        const val SIN_SESION_AJENA = "no hay sesión en este móvil; la lee el otro móvil y sus movimientos llegan al sincronizar"

        /** La sesión de este móvil es anterior al permiso que dice la cuenta: se renovó en el otro y llega al sincronizar. */
        const val PERMISO_RENOVADO_EN_EL_OTRO = "el permiso se renovó en el otro móvil; la sesión nueva llega al sincronizar"

        /** Lo más que dura una pasada: WorkManager para una tarea a los 10 minutos y entonces no queda apuntada. */
        val TOPE_PASADA: Duration = Duration.ofMinutes(8)

        private const val SE_LEE_EN_LA_SIGUIENTE = "lo que faltaba se lee en la siguiente"

        /**
         * Si [sesion] es una sesión vigente más nueva que el permiso con el que se marcó caducada la cuenta [c]: llegó
         * del otro móvil (la renovó él) o se volvió a conectar. Con ella, la cuenta caducada se vuelve a leer.
         */
        fun sesionRenovada(c: CuentaE, sesion: SesionCuenta?, ahora: Instant): Boolean =
            sesion != null && sesion.validaHasta.isAfter(ahora) &&
                (c.consentUntil == null || sesion.validaHasta.toEpochMilli() > c.consentUntil)

        /** Si la fila de la cuenta dice un permiso más largo que el de [sesion]: el otro móvil ya lo renovó. */
        fun renovadaEnElOtro(c: CuentaE, sesion: SesionCuenta): Boolean =
            c.consentUntil != null && c.consentUntil > sesion.validaHasta.toEpochMilli()

        /** Nombre para notas y avisos: el alias o el banco, con las últimas cifras de la cuenta. Nunca el IBAN entero. */
        fun nombreCuenta(c: CuentaE): String =
            (c.alias ?: c.bank) + (c.ibanLast4?.let { " ···$it" } ?: "")
    }
}

/**
 * Dónde se apunta que hay movimientos del banco guardados que aún no se han recategorizado: [apuntar] antes de guardar
 * y [hecho] si al final no se guardó nada (si se guardó algo, `alCambiarMovimientos` lo da por hecho al terminar). En la
 * app es [es.carteraconjunta.app.datos.Reparaciones.pedirRecalculo].
 */
interface ApunteRecalculo {
    /** Apunta que hay que recalcular y devuelve el número de este pedido. */
    fun apuntar(): Long

    /** El pedido [pedido] ya no hace falta: no se guardó nada. */
    fun hecho(pedido: Long)
}
