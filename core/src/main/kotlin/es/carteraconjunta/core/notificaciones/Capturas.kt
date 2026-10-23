package es.carteraconjunta.core.notificaciones

import es.carteraconjunta.core.Dinero
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.math.BigDecimal
import kotlin.math.abs

/**
 * Lo que guarda un móvil de las notificaciones que ha leído, cifrado y solo en él: las entendidas que aún no tienen su
 * movimiento, las que no se han entendido (con su texto, para pasar su formato) y cuándo se leyó la última. De cada
 * notificación entendida, solo lo necesario ([Capturada]); nunca su texto.
 *
 * Se quitan las de más de [DIAS] días, las entendidas en cuanto se usan, y nunca hay más de [MAX_ENTENDIDAS] y
 * [MAX_SIN_ENTENDER] (se van las más antiguas).
 */
@Serializable
data class Capturas(
    val entendidas: List<Capturada> = emptyList(),
    @SerialName("sin_entender") val sinEntender: List<SinEntender> = emptyList(),
    /** Hora de la última notificación leída de Trade Republic o de Google Wallet (también las que no se guardan). */
    val ultima: Long? = null,
    /** De qué app era la última ([FuenteNotificacion.id]). */
    @SerialName("ultima_fuente") val ultimaFuente: String? = null,
    /**
     * Los [Capturada.id] de las ya puestas en su movimiento, las últimas [MAX_USADAS]: si Android vuelve a dar la misma
     * notificación (al reconectar el servicio, sigue en la barra), no se guarda otra vez ni va a otro movimiento.
     */
    val usadas: List<String> = emptyList(),
) {
    fun aTexto(): String = JSON.encodeToString(serializer(), this)

    /** Apunta que se ha leído una notificación de [fuente] a la hora [hora]. */
    fun leida(fuente: FuenteNotificacion, hora: Long): Capturas =
        if ((ultima ?: Long.MIN_VALUE) > hora) this else copy(ultima = hora, ultimaFuente = fuente.id)

    /**
     * Añade [nueva]. Si es la misma notificación que ya está, no cambia nada: la misma que Android vuelve a dar (mismo
     * [Capturada.id]) o, de un pago, la que la app actualiza (misma [Capturada.clave], mismo tipo, importe y comercio a
     * [MINUTOS_MISMO_PAGO] minutos o menos, y el mismo texto: la misma [Capturada.huella]). Dos pagos iguales seguidos
     * (dos cafés, dos viajes de metro) que la app avisa con la misma clave son dos si su texto cambia. Las de la cartera (planes, compras, ventas, redondeos) solo por su id:
     * Trade Republic avisa de cada plan que se ejecuta sustituyendo la notificación del anterior (la misma clave), y dos
     * planes del mismo importe que se ejecutan a la vez son dos movimientos. Si es el mismo pago que avisó la otra app (Trade Republic y Google Wallet avisan
     * los dos de un pago con Google Pay: mismo tipo, importe y moneda a [MINUTOS_MISMO_PAGO] minutos o menos), se queda
     * una sola, con el comercio de Trade Republic si lo dice y, si no, el de Google Wallet.
     */
    fun anadir(nueva: Capturada): Capturas {
        if (nueva.id in usadas || entendidas.any { it.id == nueva.id }) return this
        val deLaCartera = nueva.tipo in DE_LA_CARTERA
        if (!deLaCartera && entendidas.any { it.clave == nueva.clave && it.mismoImporte(nueva) && it.tipo == nueva.tipo &&
                it.comercio == nueva.comercio && it.huella != null && it.huella == nueva.huella &&
                abs(it.hora - nueva.hora) <= MINUTOS_MISMO_PAGO * 60_000L }
        ) {
            return this
        }
        // Una que ya se juntó con la de la otra app no se junta con otra más: dos cafés seguidos con Google Pay son dos.
        val gemela = entendidas.firstOrNull { !it.juntada && it.fuente != nueva.fuente && it.mismoImporte(nueva) && it.tipo == nueva.tipo &&
            abs(it.hora - nueva.hora) <= MINUTOS_MISMO_PAGO * 60_000L }
        if (gemela != null) {
            val deTr = listOf(gemela, nueva).firstOrNull { it.fuente == FuenteNotificacion.TRADE_REPUBLIC.id } ?: gemela
            val otra = if (deTr === gemela) nueva else gemela
            val unida = deTr.copy(comercio = deTr.comercio ?: otra.comercio, hora = minOf(deTr.hora, otra.hora), juntada = true)
            // La otra ya está dentro de esta: si Android la vuelve a dar, tampoco se guarda.
            return copy(entendidas = entendidas.map { if (it === gemela) unida else it }, usadas = (usadas + otra.id).distinct().takeLast(MAX_USADAS))
        }
        return copy(entendidas = (entendidas + nueva).sortedBy { it.hora }.takeLast(MAX_ENTENDIDAS))
    }

    fun anadirSinEntender(texto: String, fuente: FuenteNotificacion, hora: Long): Capturas {
        val recortado = texto.take(MAX_TEXTO)
        // La misma notificación otra vez (actualizada) no se repite.
        if (sinEntender.any { it.texto == recortado && abs(it.hora - hora) <= MINUTOS_MISMO_PAGO * 60_000L }) return this
        return copy(sinEntender = (sinEntender + SinEntender(hora, fuente.id, recortado)).sortedBy { it.hora }.takeLast(MAX_SIN_ENTENDER))
    }

    /**
     * Vuelve a leer las que no se entendieron con las reglas de ahora: al aprender un formato nuevo (una versión nueva de
     * la app), las que ya estaban guardadas pasan a esperar su movimiento como cualquier otra, sin que la notificación
     * tenga que volver a llegar. Las que siguen sin entenderse se quedan; las que ahora se ignoran, se van.
     */
    fun releer(): Capturas {
        if (sinEntender.isEmpty()) return this
        var resultado = copy(sinEntender = emptyList())
        val siguen = mutableListOf<SinEntender>()
        for (s in sinEntender) {
            val fuente = FuenteNotificacion.deId(s.fuente)
            when (val lectura = fuente?.let { LectorNotificaciones.leer(it, null, s.texto) }) {
                is Lectura.Entendida -> if (lectura.leida.tipo.mueveDinero) {
                    val id = "releida-" + resumen("${s.fuente}|${s.hora}|${s.texto}")
                    resultado = resultado.anadir(Capturada.de(id, id, s.hora, lectura.leida, huella(s.texto)))
                }
                Lectura.Ignorada -> Unit
                else -> siguen += s
            }
        }
        return resultado.copy(sinEntender = siguen)
    }

    /** Sin las de más de [DIAS] días respecto a [ahora]. */
    fun limpiar(ahora: Long): Capturas {
        val limite = ahora - DIAS * 86_400_000L
        return copy(entendidas = entendidas.filter { it.hora >= limite }, sinEntender = sinEntender.filter { it.hora >= limite })
    }

    /** Sin las entendidas con estos [ids] (ya puestas en su movimiento). */
    fun sinUsadas(ids: Set<String>): Capturas =
        if (ids.isEmpty()) this else copy(entendidas = entendidas.filterNot { it.id in ids }, usadas = (usadas + ids).distinct().takeLast(MAX_USADAS))

    companion object {
        const val DIAS = 60L
        const val MAX_ENTENDIDAS = 300
        const val MAX_SIN_ENTENDER = 30
        const val MAX_USADAS = 500
        const val MAX_TEXTO = 400
        const val MINUTOS_MISMO_PAGO = 10L

        /** Los tipos de las notificaciones de la cartera, que solo se reconocen repetidas por su id ([anadir]). */
        private val DE_LA_CARTERA = listOf(TipoNotificacion.PLAN, TipoNotificacion.COMPRA, TipoNotificacion.VENTA, TipoNotificacion.REDONDEO)
            .map { it.id }.toSet()

        private val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = false }

        /**
         * La huella del texto de una notificación (su título y su texto): un resumen con el que reconocer la misma
         * notificación otra vez sin guardar el texto, que no se puede sacar de ella.
         */
        fun huella(texto: String): String = resumen("huella|$texto")

        /** Un resumen corto y estable de un texto, para el id de una notificación que se vuelve a leer. */
        private fun resumen(texto: String): String =
            java.security.MessageDigest.getInstance("SHA-256").digest(texto.toByteArray(Charsets.UTF_8)).take(12)
                .joinToString("") { "%02x".format(it) }

        /** Lo guardado; vacío si no hay nada o no se entiende (una versión futura, un archivo dañado). */
        fun deTexto(texto: String?): Capturas =
            texto?.let { runCatching { JSON.decodeFromString(serializer(), it) }.getOrNull() } ?: Capturas()
    }
}

/**
 * Una notificación entendida que espera a su movimiento. [id] la distingue (sale de la clave de Android y la hora);
 * [clave] es un resumen de la clave de la notificación en Android, para no guardar dos veces la misma; [huella], un
 * resumen de su texto ([Capturas.huella]), nunca el texto. Sin huella (guardadas con una versión anterior) no se juntan
 * con otra por la clave.
 */
@Serializable
data class Capturada(
    val id: String,
    val clave: String,
    val hora: Long,
    val fuente: String,
    val tipo: String,
    val centimos: Long,
    val moneda: String,
    val comercio: String? = null,
    val isin: String? = null,
    val participaciones: String? = null,
    val precio: String? = null,
    val huella: String? = null,
    /** Ya es la misma de Trade Republic y de Google Wallet juntas: no se junta con ninguna otra. */
    val juntada: Boolean = false,
) {
    fun mismoImporte(otra: Capturada) = centimos == otra.centimos && moneda == otra.moneda

    /** Lo leído, para escribir su concepto; null si se guardó con una versión que ya no se entiende. */
    fun leida(): NotificacionLeida? {
        val fuente = FuenteNotificacion.deId(fuente) ?: return null
        val tipo = TipoNotificacion.deId(tipo) ?: return null
        return NotificacionLeida(
            fuente, tipo, Dinero(centimos), moneda, comercio, isin,
            participaciones?.toBigDecimalOrNull(), precio?.toBigDecimalOrNull(),
        )
    }

    companion object {
        fun de(id: String, clave: String, hora: Long, n: NotificacionLeida, huella: String? = null) = Capturada(
            id = id, clave = clave, hora = hora, fuente = n.fuente.id, tipo = n.tipo.id, centimos = n.importe.centimos,
            moneda = n.moneda, comercio = n.comercio, isin = n.isin,
            participaciones = n.participaciones?.let(BigDecimal::toPlainString), precio = n.precio?.let(BigDecimal::toPlainString),
            huella = huella,
        )
    }
}

/** Una notificación que no se ha entendido: su texto (título y texto) se queda en el móvil para pasar su formato. */
@Serializable
data class SinEntender(val hora: Long, val fuente: String, val texto: String)
