package es.carteraconjunta.core.sincronizacion

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/*
 * Buzón cifrado: los dos móviles se pasan los cambios por un servicio de internet sin tener que coincidir.
 * Las reglas están en docs/PLAN.md, apartado «Buzón cifrado». El servicio (carpeta buzon/) guarda un bloque cifrado
 * por móvil y no tiene la clave: aquí está todo lo que cifra, descifra y decide.
 */

/** Versión del formato de los bloques del buzón. Si cambia, los dos móviles tienen que actualizarse. */
const val VERSION_BUZON = 1

/** Límites del buzón. */
object LimitesBuzon {
    /** Lo más que ocupa un bloque cifrado: el máximo que admite el servicio. */
    const val MAXIMO_BLOQUE = 8 * 1024 * 1024

    /**
     * Lo más que ocupa el contenido de un bloque sin comprimir. Quien lo prepara no pasa de aquí y quien lo recibe no
     * descomprime más, para que un bloque preparado a mala fe no agote la memoria del móvil.
     */
    const val MAXIMO_DESCOMPRIMIDO = 32 * 1024 * 1024

    /** Orígenes distintos que se aceptan en una marca recibida: dos móviles dan dos, y alguno más si se cambió de móvil. */
    const val MAXIMO_ORIGENES = 16

    /**
     * Rato anterior a la marca del otro móvil que se vuelve a enviar en cada bloque. Una fila lleva la hora de cuando
     * se preparó, no la de cuando se guardó: un cálculo largo puede guardar filas con una hora anterior a la de otra
     * fila que ya viajó. Reenviar ese rato no cambia nada en el otro móvil y evita que se queden sin ir.
     */
    const val SOLAPE_MS = 5 * 60_000L
}

/**
 * Fallos al hablar con el servicio del buzón. Los textos son fijos y sin la causa original: un error de red puede
 * citar la dirección completa, que lleva el identificador del buzón.
 */
sealed class ErrorBuzon(mensaje: String) : Exception(mensaje) {
    /** Sin conexión, tiempo agotado o respuesta cortada. [tipo] es solo el nombre de la clase del error. */
    class Red(val tipo: String) : ErrorBuzon("No se pudo hablar con el buzón ($tipo)")

    /** El servicio no reconoce el token de este buzón. */
    class NoAutorizado : ErrorBuzon("El buzón no reconoce a este móvil")

    /** En el servicio no caben más buzones. */
    class Lleno : ErrorBuzon("En el buzón no caben más parejas de móviles")

    /** El bloque no cabe en el buzón. */
    class DemasiadoGrande(val bytes: Long) : ErrorBuzon("El bloque ocupa $bytes bytes y no cabe en el buzón")

    /** Cualquier otra respuesta que no se esperaba. */
    class Servicio(val codigo: Int) : ErrorBuzon("El buzón respondió $codigo")
}

/**
 * Lo que un móvil necesita para usar el buzón que comparte con el otro. Todo sale de la clave de emparejamiento y de
 * los identificadores de los dos móviles, así que los dos llegan a lo mismo sin decirse nada:
 *
 * - [idBuzon] y [token] se enseñan al servicio; no permiten descifrar nada.
 * - La clave de cifrado nunca sale del móvil. [toString] no muestra nada.
 *
 * Cada valor se deriva con HKDF y un texto distinto: conocer uno no ayuda a calcular otro ni la clave de emparejamiento.
 */
class ClavesBuzon private constructor(
    val idBuzon: String,
    val token: String,
    private val cifrado: ByteArray,
    val idPropio: String,
    val idOtro: String,
) {
    /** Hueco del buzón donde este móvil deja su bloque: `a` el de identificador menor y `b` el otro. */
    val huecoPropio: String get() = if (idPropio < idOtro) "a" else "b"

    /** Hueco donde el otro móvil deja el suyo. */
    val huecoOtro: String get() = if (idPropio < idOtro) "b" else "a"

    internal fun claveCifrado() = SecretKeySpec(cifrado, "AES")

    override fun toString() = "ClavesBuzon(ocultas)"

    companion object {
        internal const val CONTEXTO = "cartera-conjunta buzon v1"

        fun derivar(clave: ClaveEmparejamiento, idPropio: String, idOtro: String): ClavesBuzon {
            require(IdMovil.valido(idPropio) && IdMovil.valido(idOtro) && idPropio != idOtro) {
                "Identificadores de móvil no válidos"
            }
            val menor = minOf(idPropio, idOtro)
            val mayor = maxOf(idPropio, idOtro)
            val sal = Cripto.sha256(Cripto.enmarcar(Cripto.texto(CONTEXTO), Cripto.texto(menor), Cripto.texto(mayor)))
            val ikm = clave.bytes()
            try {
                val base64 = Base64.getUrlEncoder().withoutPadding()
                return ClavesBuzon(
                    idBuzon = base64.encodeToString(Cripto.hkdf(ikm, sal, "$CONTEXTO id")),
                    token = base64.encodeToString(Cripto.hkdf(ikm, sal, "$CONTEXTO token")),
                    cifrado = Cripto.hkdf(ikm, sal, "$CONTEXTO cifrado"),
                    idPropio = idPropio,
                    idOtro = idOtro,
                )
            } finally {
                ikm.fill(0)
            }
        }
    }
}

/**
 * El bloque cifrado que se sube al buzón: un byte de versión, un nonce aleatorio de 12 bytes y el contenido cifrado
 * con AES-256-GCM. Los datos autenticados llevan el buzón, quién lo envía y para quién, así que un bloque alterado,
 * de otro buzón o devuelto a quien lo envió no se abre.
 */
internal object SobreBuzon {
    private const val TRANSFORMACION = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128
    private const val NONCE = 12

    /** Bytes que añade el sobre: versión, nonce y etiqueta de AES-GCM. */
    const val SOBRECARGA = 1 + NONCE + TAG_BITS / 8

    /** Cifra [contenido] como bloque de este móvil para el otro. */
    fun cerrar(claves: ClavesBuzon, contenido: ByteArray, aleatorio: SecureRandom): ByteArray {
        val nonce = Cripto.aleatorios(NONCE, aleatorio)
        val cifrador = Cipher.getInstance(TRANSFORMACION)
        cifrador.init(Cipher.ENCRYPT_MODE, claves.claveCifrado(), GCMParameterSpec(TAG_BITS, nonce))
        cifrador.updateAAD(autenticados(claves.idBuzon, emisor = claves.idPropio, receptor = claves.idOtro))
        return byteArrayOf(VERSION_BUZON.toByte()) + nonce + cifrador.doFinal(contenido)
    }

    /** Abre un bloque que el otro móvil dejó para este. */
    fun abrir(claves: ClavesBuzon, sobre: ByteArray): ByteArray {
        if (sobre.size < SOBRECARGA) throw ErrorSincronizacion.MensajeManipulado("bloque del buzón demasiado corto")
        val version = sobre[0].toInt() and 0xFF
        if (version != VERSION_BUZON) throw ErrorSincronizacion.VersionDistinta(VERSION_BUZON, version)
        try {
            val descifrador = Cipher.getInstance(TRANSFORMACION)
            descifrador.init(Cipher.DECRYPT_MODE, claves.claveCifrado(), GCMParameterSpec(TAG_BITS, sobre, 1, NONCE))
            descifrador.updateAAD(autenticados(claves.idBuzon, emisor = claves.idOtro, receptor = claves.idPropio))
            return descifrador.doFinal(sobre, 1 + NONCE, sobre.size - 1 - NONCE)
        } catch (e: GeneralSecurityException) {
            throw ErrorSincronizacion.MensajeManipulado("el bloque del buzón está alterado o no es del móvil emparejado")
        }
    }

    private fun autenticados(idBuzon: String, emisor: String, receptor: String) = Cripto.enmarcar(
        Cripto.texto("${ClavesBuzon.CONTEXTO} sobre"),
        Cripto.entero(VERSION_BUZON),
        Cripto.texto(idBuzon),
        Cripto.texto(emisor),
        Cripto.texto(receptor),
    )
}

/** Compresión de los bloques: los registros son JSON muy repetitivo y se quedan en una fracción de su tamaño. */
internal object Compresion {
    fun comprimir(datos: ByteArray): ByteArray {
        val salida = ByteArrayOutputStream()
        GZIPOutputStream(salida).use { it.write(datos) }
        return salida.toByteArray()
    }

    /** Descomprime sin pasar de [maximo] bytes. */
    fun descomprimir(datos: ByteArray, maximo: Int): ByteArray {
        val salida = ByteArrayOutputStream()
        try {
            GZIPInputStream(ByteArrayInputStream(datos)).use { entrada ->
                val trozo = ByteArray(64 * 1024)
                while (true) {
                    val leidos = entrada.read(trozo)
                    if (leidos < 0) break
                    if (salida.size() + leidos > maximo) {
                        throw ErrorSincronizacion.MensajeDemasiadoGrande(salida.size().toLong() + leidos, maximo)
                    }
                    salida.write(trozo, 0, leidos)
                }
            }
        } catch (e: IOException) {
            throw ErrorSincronizacion.ProtocoloInvalido("bloque del buzón ilegible")
        }
        return salida.toByteArray()
    }
}

/**
 * Lo que un móvil deja en el buzón para el otro:
 *
 * - [marca]: lo que quien lo envía ya ha recibido del otro. Con ella el otro sabe qué le falta.
 * - [base]: la marca del otro con la que se preparó este bloque. [registros] es todo lo que al otro le faltaba según
 *   [base], así que solo puede darlo por recibido entero si su marca de ahora cubre [base].
 * - [registros]: los cambios. Nunca claves ni sesiones: los secretos no pasan por el buzón.
 * - [esquema]: la versión de la base de datos de quien lo envía. Con versiones distintas una misma fila puede tener
 *   otra clave u otras columnas, así que el bloque solo se aplica si coincide con la de quien lo recibe.
 */
@Serializable
internal data class PaqueteBuzon(
    val de: String,
    val para: String,
    val marca: MarcaDeAgua,
    val base: MarcaDeAgua,
    val registros: List<Registro>,
    val esquema: Int = 0,
) {
    fun aBytes(): ByteArray = JSON.encodeToString(serializer(), this).toByteArray(Charsets.UTF_8)

    /** Comprueba que es para este móvil, del emparejado y de un tamaño razonable. */
    fun validar(idPropio: String, idOtro: String) {
        if (de != idOtro || para != idPropio) throw ErrorSincronizacion.ProtocoloInvalido("bloque del buzón de otro móvil")
        if (registros.size > Limites.MAXIMO_REGISTROS) {
            throw ErrorSincronizacion.ProtocoloInvalido("demasiados registros en un bloque del buzón")
        }
        for (m in listOf(marca, base)) {
            if (m.porOrigen.size > LimitesBuzon.MAXIMO_ORIGENES || !m.porOrigen.keys.all(IdMovil::valido)) {
                throw ErrorSincronizacion.ProtocoloInvalido("marca de agua no válida en un bloque del buzón")
            }
        }
        registros.forEach { it.validar() }
    }

    companion object {
        private val JSON = Json { ignoreUnknownKeys = true }

        /** Sin la causa: el error de JSON podría citar parte del contenido descifrado. */
        fun deBytes(bytes: ByteArray): PaqueteBuzon = try {
            JSON.decodeFromString(serializer(), bytes.toString(Charsets.UTF_8))
        } catch (e: Exception) {
            throw ErrorSincronizacion.ProtocoloInvalido("bloque del buzón ilegible")
        }
    }
}

/** Lo que devuelve el buzón al pedir el bloque de un hueco. */
sealed class Bajada {
    /** El hueco está vacío o el buzón no existe. */
    object Vacio : Bajada()

    /** El bloque es el mismo que la última vez. */
    object SinCambios : Bajada()

    /** Un bloque nuevo. [etag] lo identifica para preguntar la próxima vez si ha cambiado. */
    class Nuevo(val sobre: ByteArray, val etag: String) : Bajada()
}

/** Cómo se llega al servicio del buzón. En la app es HTTP ([ClienteBuzon]); en las pruebas, memoria. */
interface TransporteBuzon {
    /** Pide el bloque de [hueco]. Con [etag], el servicio contesta [Bajada.SinCambios] si sigue siendo ese. */
    fun bajar(idBuzon: String, token: String, hueco: String, etag: String?): Bajada

    /** Deja [sobre] en [hueco], sustituyendo lo que hubiera. Devuelve la etiqueta del bloque guardado. */
    fun subir(idBuzon: String, token: String, hueco: String, sobre: ByteArray): String

    /**
     * Si al otro lado hay un buzón de esta app, sin enseñarle nada del buzón propio (ver [ClienteBuzon.probar]). No
     * lanza. Un servicio en memoria, el de las pruebas, lo es siempre.
     */
    fun probar(): PruebaBuzon = PruebaBuzon.EsElBuzon
}

/**
 * Lo que un móvil recuerda del buzón entre una pasada y la siguiente, para no bajar ni subir lo que no ha cambiado.
 * Vale para el buzón [idBuzon]: tras volver a emparejar el buzón es otro y esto se descarta.
 */
@Serializable
data class EstadoBuzon(
    val idBuzon: String,
    /** Etiqueta del último bloque del otro móvil que se bajó y se aplicó. */
    val etagOtro: String? = null,
    /** La marca del otro móvil en ese bloque: lo que él ya tiene. */
    val marcaOtro: MarcaDeAgua = MarcaDeAgua(),
    /** Resumen del contenido del último bloque propio que se subió. */
    val huellaSubida: String? = null,
    /** Etiqueta que el servicio dio a ese bloque. */
    val etagPropio: String? = null,
) {
    fun aTexto(): String = Json.encodeToString(serializer(), this)

    companion object {
        /** null si el texto no se entiende: se empieza de cero, que solo cuesta volver a bajar y subir. */
        fun deTexto(texto: String): EstadoBuzon? = try {
            Json.decodeFromString(serializer(), texto)
        } catch (e: Exception) {
            null
        }
    }
}

/** Dónde guarda la app el [EstadoBuzon]. */
interface AlmacenEstadoBuzon {
    fun leer(): EstadoBuzon?

    fun guardar(estado: EstadoBuzon)
}

/** Resumen de una pasada, para `sync_runs` y la pantalla. Sin contenido. */
data class ResultadoBuzon(
    val idOtro: String,
    /** Si había un bloque nuevo del otro móvil. */
    val bajado: Boolean,
    /** Registros que traía ese bloque. */
    val recibidos: Int,
    /** Los que cambiaron algo en este móvil. */
    val cambiados: Int,
    /** Si se subió un bloque propio nuevo. */
    val subido: Boolean,
    /** Registros que llevaba el bloque subido; 0 si no se subió. */
    val enviados: Int,
    /** Si en el buzón está el bloque del otro móvil: el otro ya pasa por este servicio. */
    val otroEnElBuzon: Boolean = false,
    /**
     * Cambios de este lado (de este móvil o llegados de otro) que el otro móvil aún no tiene, según la marca de su
     * último bloque. Ya van en el bloque propio: le llegarán en su siguiente pasada. Sin [otroEnElBuzon] no dice nada.
     */
    val alOtroLeFaltan: Int = 0,
)

/**
 * Una pasada por el buzón: bajar el bloque del otro móvil si ha cambiado, unir sus registros y subir el propio si ha
 * cambiado. No hace falta que el otro móvil esté conectado ni cerca.
 *
 * Es idempotente: repetir una pasada, cortarla a medias o recibir un bloque antiguo no duplica ni pierde nada. La
 * unión es la misma que en la sincronización directa ([Union]) y la marca de agua es la misma, así que las dos formas
 * de sincronizar se pueden mezclar.
 *
 * Bajar y subir no dependen uno del otro: si el bloque del otro móvil no se puede aplicar (está hecho con otra versión
 * de la app, por ejemplo), el propio se sube igual y el fallo se lanza al final. Así el otro sigue recibiendo.
 */
class Buzon(
    private val datos: DatosSincronizacion,
    private val idPropio: String,
    private val transporte: TransporteBuzon,
    private val estados: AlmacenEstadoBuzon,
    private val aleatorio: SecureRandom = SecureRandom(),
    /** Ver [LimitesBuzon.SOLAPE_MS]. */
    private val solapeMs: Long = LimitesBuzon.SOLAPE_MS,
    /** Versión de la base de datos de este móvil: solo se aplican bloques hechos con la misma. */
    private val esquema: Int = 0,
) {
    init {
        require(IdMovil.valido(idPropio)) { "Identificador de móvil no válido" }
        require(solapeMs >= 0) { "El solape no puede ser negativo" }
    }

    /** [clave] es la clave de emparejamiento con [idOtro]. */
    fun pasada(idOtro: String, clave: ClaveEmparejamiento): ResultadoBuzon {
        val claves = ClavesBuzon.derivar(clave, idPropio, idOtro)
        var estado = estados.leer()?.takeIf { it.idBuzon == claves.idBuzon } ?: EstadoBuzon(claves.idBuzon)

        var bajado = false
        var recibidos = 0
        var cambiados = 0
        var falloAlRecibir: Exception? = null
        val bajada = transporte.bajar(claves.idBuzon, claves.token, claves.huecoOtro, estado.etagOtro)
        when (bajada) {
            is Bajada.SinCambios -> Unit
            // El otro aún no ha subido nada, o el buzón caducó o se borró.
            is Bajada.Vacio -> estado = estado.copy(etagOtro = null)
            is Bajada.Nuevo -> {
                try {
                    val paquete = abrir(claves, bajada.sobre)
                    // Uno de los dos móviles aún no ha actualizado la app: no se aplica nada hasta que lo haga.
                    if (paquete.esquema != esquema) throw ErrorSincronizacion.VersionDistinta(esquema, paquete.esquema)
                    val miMarca = datos.marcaDeAgua(idOtro)
                    val cambios = Union.aplicar(paquete.registros, datos::leer)
                    // El bloque trae todo lo que faltaba a partir de `base`. Si la marca de este móvil no llega a
                    // `base` (se reinstaló o se perdió), entre medias puede faltar algo: los registros se unen igual,
                    // pero la marca no avanza y el otro prepara el siguiente bloque con la marca que le llegue de aquí.
                    val nueva = if (miMarca.cubre(paquete.base)) miMarca.avanzar(paquete.registros) else miMarca
                    datos.aplicar(idOtro, cambios, emptyMap(), nueva)
                    estado = estado.copy(etagOtro = bajada.etag, marcaOtro = paquete.marca)
                    estados.guardar(estado)
                    bajado = true
                    recibidos = paquete.registros.size
                    cambiados = cambios.size
                } catch (e: Exception) {
                    // No se guarda su etiqueta: la siguiente pasada lo vuelve a intentar. Lo propio se sube igual.
                    falloAlRecibir = e
                }
            }
        }

        // Lo que al otro le falta según su última marca conocida, con un rato de solape, y siempre en el mismo orden
        // para que dos bloques con el mismo contenido tengan la misma huella.
        val marcaOtro = estado.marcaOtro
        val base = marcaOtro.retrasada(solapeMs).ordenada()
        val locales = datos.registrosDesde(base)
        // Una marca vacía es la de un móvil que empieza o que ha restaurado una copia: se le manda todo, también lo
        // que hizo él, porque puede haberlo perdido. En los demás casos lo suyo no se le devuelve.
        val pendientes = if (marcaOtro.porOrigen.isEmpty()) locales.toList() else Union.paraEnviar(locales, base, idOtro)
        val registros = pendientes.sortedWith(compareBy<Registro>({ it.tabla }, { it.clave }))
        if (registros.size > Limites.MAXIMO_REGISTROS) {
            throw ErrorSincronizacion.ProtocoloInvalido("demasiados registros para un bloque del buzón")
        }
        val contenido = PaqueteBuzon(idPropio, idOtro, datos.marcaDeAgua(idOtro).ordenada(), base, registros, esquema).aBytes()
        if (contenido.size > LimitesBuzon.MAXIMO_DESCOMPRIMIDO) throw ErrorBuzon.DemasiadoGrande(contenido.size.toLong())
        val huella = hex(Cripto.sha256(contenido))
        // Si el bloque del otro sigue igual, el buzón no se ha vaciado y el propio sigue ahí. Si no, el buzón pudo
        // caducar o borrarse entre medias: se comprueba que el propio sigue antes de dar por bueno no subirlo.
        val igualQueElSubido = huella == estado.huellaSubida
        val faltaElPropio = igualQueElSubido && bajada !is Bajada.SinCambios && !sigueElPropio(claves, estado)
        var subido = false
        if (!igualQueElSubido || faltaElPropio) {
            val sobre = SobreBuzon.cerrar(claves, Compresion.comprimir(contenido), aleatorio)
            if (sobre.size > LimitesBuzon.MAXIMO_BLOQUE) throw ErrorBuzon.DemasiadoGrande(sobre.size.toLong())
            val etag = transporte.subir(claves.idBuzon, claves.token, claves.huecoPropio, sobre)
            estado = estado.copy(huellaSubida = huella, etagPropio = etag)
            subido = true
        }
        estados.guardar(estado)
        falloAlRecibir?.let { throw it }
        // Lo que de verdad le falta al otro, sin el rato de solape: lo que su marca aún no cubre.
        val faltan = registros.count { r -> r.sellos().any { s -> s.origen != idOtro && marcaOtro.porOrigen[s.origen]?.let { s.hora > it } ?: true } }
        return ResultadoBuzon(
            idOtro, bajado, recibidos, cambiados, subido, if (subido) registros.size else 0,
            otroEnElBuzon = bajada !is Bajada.Vacio,
            alOtroLeFaltan = faltan,
        )
    }

    private fun abrir(claves: ClavesBuzon, sobre: ByteArray): PaqueteBuzon {
        if (sobre.size > LimitesBuzon.MAXIMO_BLOQUE) {
            throw ErrorSincronizacion.MensajeDemasiadoGrande(sobre.size.toLong(), LimitesBuzon.MAXIMO_BLOQUE)
        }
        val contenido = Compresion.descomprimir(SobreBuzon.abrir(claves, sobre), LimitesBuzon.MAXIMO_DESCOMPRIMIDO)
        return PaqueteBuzon.deBytes(contenido).also { it.validar(claves.idPropio, claves.idOtro) }
    }

    /** Si el servicio sigue teniendo el último bloque que subió este móvil. */
    private fun sigueElPropio(claves: ClavesBuzon, estado: EstadoBuzon): Boolean {
        val etag = estado.etagPropio ?: return false
        return transporte.bajar(claves.idBuzon, claves.token, claves.huecoPropio, etag) is Bajada.SinCambios
    }

    override fun toString() = "Buzon(idPropio=$idPropio)"

    private companion object {
        fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
    }
}
