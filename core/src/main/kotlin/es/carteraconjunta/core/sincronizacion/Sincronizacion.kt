package es.carteraconjunta.core.sincronizacion

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.SecureRandom

/**
 * Lo que la sincronización necesita de los datos locales. La app lo implementa sobre Room y el almacén de secretos.
 * Se llama siempre desde el hilo de la sincronización.
 */
interface DatosSincronizacion {
    /**
     * Registros que el otro móvil quizá no tenga según [marca]. Puede devolver de más (por ejemplo, todo lo que tenga
     * `updated_at` mayor o igual que el menor valor de la marca, más lo de orígenes que no estén en ella): la
     * sincronización filtra con [MarcaDeAgua.necesita]. Nunca de menos.
     */
    fun registrosDesde(marca: MarcaDeAgua): Sequence<Registro>

    /** Versión local de una fila, o null si no existe. */
    fun leer(tabla: String, clave: String): Registro?

    /** Lo recibido hasta ahora de [idOtro]; vacía la primera vez. */
    fun marcaDeAgua(idOtro: String): MarcaDeAgua

    /** Todos los secretos que se comparten, por nombre. */
    fun secretos(): Map<String, Secreto>

    /**
     * Guarda de una vez, en una sola transacción, los [registros] que cambian, los [secretos] que cambian (los que
     * vienen con [Secreto.borrado] se borran) y la nueva [marca] de [idOtro]. Si falla, no debe quedar nada a medias:
     * la siguiente sincronización lo repite. Si las horas de los cambios no pueden ser, lanza
     * [ErrorSincronizacion.RelojMalPuesto] sin guardar nada.
     */
    fun aplicar(idOtro: String, registros: List<Registro>, secretos: Map<String, Secreto>, marca: MarcaDeAgua)

    /**
     * Hasta dónde puede avanzar el otro su marca de este móvil con lo que se le envía ahora: la hora con la que este móvil
     * sella sus cambios al empezar a enviar, menos lo que puede tardar en guardarse un cambio ya sellado. Se lee una vez,
     * antes de [registrosDesde]. null: sin tope, la marca llega a lo más reciente recibido.
     *
     * Hace falta porque [registrosDesde] lee tabla a tabla mientras envía y otra parte de la app puede guardar a la vez:
     * un cambio sellado antes que otro puede quedar en una tabla ya leída mientras el otro llega en una posterior. Con
     * la marca del otro en el más reciente, el primero no le llegaría nunca; con el tope, va en la siguiente.
     */
    fun corteDeEnvio(): Long? = null
}

/** Resumen de una sincronización, para `sync_runs` y la pantalla. No incluye contenido. */
data class ResultadoSincronizacion(
    val idOtro: String,
    val enviados: Int,
    val recibidos: Int,
    val cambiados: Int,
    val secretosCambiados: Int,
)

/** Mensajes dentro de la sesión cifrada. */
@Serializable
internal sealed class MensajeSesion {
    /**
     * [esquema] es la versión de la base de datos de quien lo envía (0 si no se dice: una app anterior a la versión 8, que
     * no la mandaba). Con versiones distintas no se pasan cambios.
     */
    @Serializable
    @SerialName("inicio")
    data class Inicio(val marca: MarcaDeAgua, val esquema: Int = 0) : MensajeSesion()

    /**
     * Solo si las versiones de la base de datos no coinciden, antes de cortar: el nombre de la versión de la app de quien
     * lo envía ([app], por ejemplo `1.0.120`), para decir en pantalla cuál tiene el otro móvil. Va aparte de [Inicio]
     * para que una app anterior, que no conoce este campo, siga entendiendo el inicio y diga que las versiones no son
     * la misma.
     */
    @Serializable
    @SerialName("version")
    data class Version(val app: String) : MensajeSesion()

    @Serializable
    @SerialName("lote")
    data class Lote(val registros: List<Registro>) : MensajeSesion()

    /**
     * Cierra el envío de cambios. Los secretos van en este apartado aparte, nunca mezclados con los registros. [hasta]
     * es hasta dónde puede avanzar quien lo recibe su marca de quien lo envía ([DatosSincronizacion.corteDeEnvio]); null,
     * sin tope.
     */
    @Serializable
    @SerialName("fin")
    data class Fin(val total: Int, val secretos: Map<String, Secreto>, val hasta: Long? = null) : MensajeSesion() {
        override fun toString() = "Fin(total=$total, secretos=${secretos.size})"
    }

    @Serializable
    @SerialName("confirmacion")
    data class Confirmacion(val recibidos: Int) : MensajeSesion()

    /**
     * En lugar de lo que tocaba, justo antes de cortar: por qué no se guarda lo que ha mandado el otro ([RELOJ]), para que
     * él diga lo mismo. Una app anterior no lo conoce y corta igual, como si no hubiera llegado.
     */
    @Serializable
    @SerialName("rechazo")
    data class Rechazo(val motivo: String) : MensajeSesion() {
        companion object {
            const val RELOJ = "reloj"
        }
    }
}

/**
 * Una sincronización completa entre los dos móviles, en el orden:
 *
 * 1. Saludo y autenticación mutua ([SesionCifrada]).
 * 2. Cada uno envía su [MarcaDeAgua]: lo que ya ha recibido del otro, con la versión de su base de datos ([esquema]). Si
 *    no es la misma, no se pasa nada ([ErrorSincronizacion.VersionDistinta]): un móvil con la app anterior no entiende
 *    lo que guarda el nuevo (una categoría que no conoce, por ejemplo). Una app anterior a la versión 8 de la base de
 *    datos no manda versión ni entiende el campo: tampoco se pasa nada.
 * 3. El iniciador envía sus cambios en lotes y luego sus secretos; el respondedor los aplica.
 * 4. El respondedor envía los suyos (ya con lo recibido aplicado) y el iniciador los aplica.
 * 5. Confirmación: cada uno dice cuántos registros recibió y el otro lo comprueba.
 *
 * Todo es idempotente: si la conexión se corta a medias, la siguiente sincronización repite lo que falte sin duplicar.
 *
 * [alAutenticar] se llama una vez, en cuanto el otro lado ha demostrado ser el móvil emparejado y antes de pasar nada:
 * quien acepta conexiones de la red ([EscuchaLocal]) lo usa para dejar de tratar la conexión como la de un desconocido.
 */
class Sincronizacion(
    private val datos: DatosSincronizacion,
    private val idPropio: String,
    private val maximoMensaje: Int = Limites.MAXIMO_MENSAJE,
    private val aleatorio: SecureRandom = SecureRandom(),
    private val alAutenticar: () -> Unit = {},
    /** La versión de la base de datos de este móvil; la del otro tiene que ser la misma. */
    private val esquema: Int = 0,
    /** El nombre de la versión de la app de este móvil, que se dice al otro si las bases de datos no coinciden. */
    private val app: String = "",
) {
    init {
        require(IdMovil.valido(idPropio)) { "Identificador de móvil no válido" }
        require(maximoMensaje >= Limites.MINIMO_MENSAJE) { "El máximo de mensaje es demasiado pequeño" }
    }

    /** Sincroniza como quien abre la conexión. [claveDe] da la clave de emparejamiento de un móvil, o null. */
    fun comoIniciador(canal: Canal, claveDe: (String) -> ClaveEmparejamiento?): ResultadoSincronizacion =
        sincronizar(SesionCifrada.conectar(canal, idPropio, claveDe, maximoMensaje, aleatorio).also { alAutenticar() }, Rol.INICIADOR)

    /** Sincroniza como quien acepta la conexión. */
    fun comoRespondedor(canal: Canal, claveDe: (String) -> ClaveEmparejamiento?): ResultadoSincronizacion =
        sincronizar(SesionCifrada.aceptar(canal, idPropio, claveDe, maximoMensaje, aleatorio).also { alAutenticar() }, Rol.RESPONDEDOR)

    internal fun sincronizar(sesion: SesionCifrada, rol: Rol): ResultadoSincronizacion {
        val otro = sesion.idOtro
        val miMarca = datos.marcaDeAgua(otro)
        val suMarca: MarcaDeAgua
        if (rol == Rol.INICIADOR) {
            enviar(sesion, MensajeSesion.Inicio(miMarca, esquema))
            suMarca = mismoEsquema(sesion, recibir(sesion))
        } else {
            // Primero se contesta con la versión propia y después se comprueba la del otro: así el que empezó también
            // sabe que es cosa de la versión y lo dice, en vez de quedarse con que se cortó la conexión.
            val suInicio = recibir<MensajeSesion.Inicio>(sesion)
            enviar(sesion, MensajeSesion.Inicio(miMarca, esquema))
            suMarca = mismoEsquema(sesion, suInicio)
        }

        val enviados: Int
        val aplicado: Aplicado
        if (rol == Rol.INICIADOR) {
            enviados = enviarCambios(sesion, suMarca, otro)
            aplicado = aplicar(sesion, miMarca, recibirCambios(sesion))
        } else {
            aplicado = aplicar(sesion, miMarca, recibirCambios(sesion))
            enviados = enviarCambios(sesion, suMarca, otro)
        }

        // Confirmación: el otro tiene que haber recibido exactamente lo que enviamos.
        val confirmados: Int
        if (rol == Rol.INICIADOR) {
            enviar(sesion, MensajeSesion.Confirmacion(aplicado.recibidos))
            confirmados = recibir<MensajeSesion.Confirmacion>(sesion).recibidos
        } else {
            confirmados = recibir<MensajeSesion.Confirmacion>(sesion).recibidos
            enviar(sesion, MensajeSesion.Confirmacion(aplicado.recibidos))
        }
        if (confirmados != enviados) throw ErrorSincronizacion.ProtocoloInvalido("el otro móvil no recibió todos los cambios")
        return ResultadoSincronizacion(otro, enviados, aplicado.recibidos, aplicado.cambiados, aplicado.secretosCambiados)
    }

    /**
     * La marca del otro, si su base de datos es de la misma versión que la nuestra. Si no, antes de cortar cada uno dice
     * el nombre de la versión de su app ([MensajeSesion.Version]), para decirlo en pantalla. Una app anterior a la versión
     * 10 de la base de datos no lo manda: corta en cuanto ve la otra versión, y aquí se sigue sin saber cuál es.
     */
    private fun mismoEsquema(sesion: SesionCifrada, inicio: MensajeSesion.Inicio): MarcaDeAgua {
        if (inicio.esquema == esquema) return inicio.marca
        val suApp = if (inicio.esquema < ESQUEMA_CON_VERSION_APP) {
            null
        } else {
            try {
                enviar(sesion, MensajeSesion.Version(app.take(MAXIMO_VERSION_APP)))
                recibir<MensajeSesion.Version>(sesion).app.take(MAXIMO_VERSION_APP).takeIf { it.isNotBlank() }
            } catch (e: Exception) {
                // El otro cortó antes de decirla: la versión distinta es lo que importa.
                null
            }
        }
        throw ErrorSincronizacion.VersionDistinta(esquema, inicio.esquema, suApp)
    }

    private class Recibido(val registros: List<Registro>, val secretos: Map<String, Secreto>, val hasta: Long?)

    private class Aplicado(val recibidos: Int, val cambiados: Int, val secretosCambiados: Int)

    private fun enviarCambios(sesion: SesionCifrada, suMarca: MarcaDeAgua, otro: String): Int {
        // Margen para el envoltorio del lote: {"tipo":"lote","registros":[...]} y las comas.
        val limite = maximoMensaje - 64
        // Antes de leer nada: lo que se guarde mientras se lee y se envía queda por encima del corte.
        val corte = datos.corteDeEnvio()
        val lote = ArrayList<Registro>()
        var tamano = 0
        var total = 0
        for (r in Union.paraEnviar(datos.registrosDesde(suMarca), suMarca, otro)) {
            val bytes = json.encodeToString(Registro.serializer(), r).toByteArray(Charsets.UTF_8).size + 1
            if (bytes > limite) throw ErrorSincronizacion.MensajeDemasiadoGrande(bytes.toLong(), limite)
            if (tamano + bytes > limite) {
                enviar(sesion, MensajeSesion.Lote(lote.toList()))
                lote.clear()
                tamano = 0
            }
            lote += r
            tamano += bytes
            total++
        }
        if (lote.isNotEmpty()) enviar(sesion, MensajeSesion.Lote(lote))
        enviar(sesion, MensajeSesion.Fin(total, datos.secretos(), corte))
        return total
    }

    private fun recibirCambios(sesion: SesionCifrada): Recibido {
        val registros = ArrayList<Registro>()
        while (true) {
            when (val m = recibirMensaje(sesion)) {
                is MensajeSesion.Lote -> {
                    m.registros.forEach { it.validar() }
                    registros += m.registros
                    if (registros.size > Limites.MAXIMO_REGISTROS) {
                        throw ErrorSincronizacion.ProtocoloInvalido("demasiados registros en una sincronización")
                    }
                }
                is MensajeSesion.Fin -> {
                    if (m.total != registros.size) throw ErrorSincronizacion.ProtocoloInvalido("faltan registros")
                    validarSecretos(m.secretos)
                    return Recibido(registros, m.secretos, m.hasta)
                }
                else -> throw ErrorSincronizacion.ProtocoloInvalido("se esperaban cambios")
            }
        }
    }

    private fun aplicar(sesion: SesionCifrada, miMarca: MarcaDeAgua, recibido: Recibido): Aplicado {
        val otro = sesion.idOtro
        val cambios = Union.aplicar(recibido.registros, datos::leer)
        val secretos = Union.unirSecretos(datos.secretos(), recibido.secretos)
        try {
            datos.aplicar(otro, cambios, secretos, miMarca.avanzar(recibido.registros, otro, recibido.hasta))
        } catch (e: ErrorSincronizacion.RelojMalPuesto) {
            try {
                enviar(sesion, MensajeSesion.Rechazo(MensajeSesion.Rechazo.RELOJ))
            } catch (noLlega: Exception) {
                // El otro verá que se ha cortado; aquí lo que importa es la hora.
            }
            throw e
        }
        return Aplicado(recibido.registros.size, cambios.size, secretos.size)
    }

    private fun validarSecretos(secretos: Map<String, Secreto>) {
        if (secretos.size > MAXIMO_SECRETOS) throw ErrorSincronizacion.ProtocoloInvalido("demasiados secretos")
        for ((nombre, s) in secretos) {
            if (nombre.isEmpty() || nombre.length > 128 || s.valor.length > 64 * 1024 || !IdMovil.valido(s.origen)) {
                throw ErrorSincronizacion.ProtocoloInvalido("secreto con nombre, tamaño u origen no válidos")
            }
        }
    }

    private fun enviar(sesion: SesionCifrada, mensaje: MensajeSesion) {
        sesion.enviar(json.encodeToString(MensajeSesion.serializer(), mensaje).toByteArray(Charsets.UTF_8))
    }

    private inline fun <reified T : MensajeSesion> recibir(sesion: SesionCifrada): T =
        recibirMensaje(sesion) as? T ?: throw ErrorSincronizacion.ProtocoloInvalido("mensaje inesperado")

    private fun recibirMensaje(sesion: SesionCifrada): MensajeSesion {
        val bytes = sesion.recibir()
        // Sin la causa: el error de JSON podría citar parte del mensaje descifrado, y ahí viajan secretos.
        val mensaje = try {
            json.decodeFromString(MensajeSesion.serializer(), bytes.toString(Charsets.UTF_8))
        } catch (e: Exception) {
            throw ErrorSincronizacion.ProtocoloInvalido("mensaje cifrado ilegible")
        }
        if (mensaje is MensajeSesion.Rechazo) {
            throw if (mensaje.motivo == MensajeSesion.Rechazo.RELOJ) ErrorSincronizacion.RelojMalPuesto()
            else ErrorSincronizacion.ProtocoloInvalido("rechazo con motivo desconocido")
        }
        return mensaje
    }

    override fun toString() = "Sincronizacion(idPropio=$idPropio)"

    private companion object {
        const val MAXIMO_SECRETOS = 1000

        /** Desde esta versión de la base de datos, con versiones distintas cada móvil dice la de su app. */
        const val ESQUEMA_CON_VERSION_APP = 10

        /** Largo máximo del nombre de una versión de la app (`1.0.120`): lo que llegue de más no se enseña. */
        const val MAXIMO_VERSION_APP = 32
        val json = Json { classDiscriminator = "tipo" }
    }
}
