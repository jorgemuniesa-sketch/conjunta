package es.carteraconjunta.core.sincronizacion

import es.carteraconjunta.core.sincronizacion.Cripto.enmarcar
import es.carteraconjunta.core.sincronizacion.Cripto.entero
import es.carteraconjunta.core.sincronizacion.Cripto.texto
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey

/**
 * Emparejamiento en persona de los dos móviles, con comparación de un código de 6 cifras.
 *
 * Protocolo (el iniciador es I y el respondedor R; pk son claves públicas ECDH P-256 efímeras y n nonces de 32 bytes):
 *
 * 1. I → R: `compromiso` = SHA-256(idI, pkI, nI). I se ata a su clave sin enseñarla.
 * 2. R → I: `revelacion` con idR, pkR y nR.
 * 3. I → R: `revelacion` con idI, pkI y nI. R comprueba que coinciden con el compromiso.
 * 4. Los dos calculan el código de 6 cifras a partir de todo lo público (ids, claves y nonces de los dos lados).
 *    Un atacante en medio tiene que fijar su clave ante R antes de ver nR y elegir la suya ante I antes de ver nI,
 *    así que no puede hacer que los dos códigos coincidan salvo por suerte (1 entre un millón). Sin el compromiso,
 *    podría probar claves hasta encontrar una que diera el mismo código en las dos pantallas.
 * 5. Las personas comparan los códigos. Si coinciden, cada móvil envía `confirmacion` con un MAC que demuestra que
 *    tiene el mismo secreto ECDH; si no, [cancelar] avisa al otro. Solo con las dos confirmaciones sale un [Emparejado].
 *
 * La clave de emparejamiento es HKDF(secreto ECDH, sal = resumen de lo público, "clave"): 32 bytes que solo conocen
 * los dos móviles. Nada se guarda aquí: si algo falla o se cancela, los secretos temporales se borran y la app no
 * recibe nada que guardar.
 *
 * Uso: en un hilo de fondo, [codigo] (bloquea hasta tener el código) y, según lo que diga la persona, [confirmar]
 * (bloquea hasta la confirmación del otro) o [cancelar]. No es seguro usar una instancia desde varios hilos a la vez;
 * para abortar algo que espera, la app cierra el transporte.
 */
class Emparejamiento internal constructor(
    private val canal: Canal,
    private val rol: Rol,
    private val idPropio: String,
    private val aleatorio: SecureRandom,
    private val version: Int,
) {
    constructor(canal: Canal, rol: Rol, idPropio: String, aleatorio: SecureRandom = SecureRandom()) :
        this(canal, rol, idPropio, aleatorio, VERSION_PROTOCOLO)

    private enum class Estado { NUEVO, CODIGO, TERMINADO }

    private var estado = Estado.NUEVO
    private var idOtro: String? = null
    private var clave: ByteArray? = null
    private var claveConfirmacion: ByteArray? = null

    init {
        require(IdMovil.valido(idPropio)) { "Identificador de móvil no válido" }
    }

    /** Intercambia claves con el otro móvil y devuelve el código que hay que comparar en las dos pantallas. */
    fun codigo(): CodigoSas {
        check(estado == Estado.NUEVO) { "El emparejamiento ya ha empezado" }
        try {
            val par = Cripto.generarParEc(aleatorio)
            val miPublica = par.public.encoded
            val miNonce = Cripto.aleatorios(Cripto.NONCE_BYTES, aleatorio)
            val otro: Revelacion
            when (rol) {
                Rol.INICIADOR -> {
                    canal.enviar(Plano.codificar(version, "compromiso", "id" to idPropio, "c" to compromiso(idPropio, miPublica, miNonce)))
                    otro = leerRevelacion(Plano.recibir(canal, version, "revelacion"))
                    canal.enviar(revelacion(miPublica, miNonce))
                }
                Rol.RESPONDEDOR -> {
                    val mensaje = Plano.recibir(canal, version, "compromiso")
                    val idCompromiso = mensaje.id("id")
                    val suCompromiso = mensaje.bytes("c", Cripto.MAC_BYTES..Cripto.MAC_BYTES)
                    canal.enviar(revelacion(miPublica, miNonce))
                    otro = leerRevelacion(Plano.recibir(canal, version, "revelacion"))
                    // El otro ya no puede cambiar de clave: tiene que ser la que comprometió antes de ver la nuestra.
                    val calculado = compromiso(otro.id, otro.publica, otro.nonce)
                    if (otro.id != idCompromiso || !Cripto.iguales(calculado, suCompromiso)) {
                        throw ErrorSincronizacion.MensajeManipulado("la clave revelada no es la comprometida")
                    }
                }
            }
            if (otro.id == idPropio) throw ErrorSincronizacion.ProtocoloInvalido("los dos móviles tienen el mismo identificador")
            // Si el otro lado nos devuelve nuestra propia clave o nonce, es un reflejo: no hay otro móvil.
            if (Cripto.iguales(otro.publica, miPublica) || Cripto.iguales(otro.nonce, miNonce)) {
                throw ErrorSincronizacion.MensajeManipulado("mensaje reflejado")
            }
            val suPublica = Cripto.leerPublica(otro.publica, par.public as ECPublicKey)

            // Resumen de todo lo público, siempre en el mismo orden (primero el iniciador) en los dos móviles.
            val yo = Revelacion(idPropio, miPublica, miNonce)
            val (i, r) = if (rol == Rol.INICIADOR) yo to otro else otro to yo
            val resumen = Cripto.sha256(
                enmarcar(texto(DOMINIO), entero(version), texto(i.id), i.publica, i.nonce, texto(r.id), r.publica, r.nonce),
            )
            val compartido = Cripto.secretoCompartido(par.private, suPublica)
            clave = Cripto.hkdf(compartido, resumen, "$DOMINIO clave")
            claveConfirmacion = Cripto.hkdf(compartido, resumen, "$DOMINIO confirmacion")
            compartido.fill(0)
            idOtro = otro.id
            estado = Estado.CODIGO
            // El código sale solo de lo público: es lo que un atacante en medio no puede igualar en las dos pantallas.
            return CodigoSas(Cripto.seisCifras(Cripto.hkdf(resumen, ByteArray(0), "$DOMINIO codigo", 8)))
        } catch (e: ErrorSincronizacion) {
            // Se avisa al otro para que no se quede esperando una confirmación que no va a llegar.
            terminar()
            Plano.rechazar(canal, version, Motivo.CANCELADO)
            throw e
        } catch (e: Throwable) {
            terminar()
            throw e
        }
    }

    /**
     * La persona dice que los códigos coinciden. Bloquea hasta que el otro móvil confirme también.
     * Lanza [ErrorSincronizacion.Cancelado] si el otro canceló y [ErrorSincronizacion.AutenticacionFallida] si su
     * confirmación no cuadra (no tiene el mismo secreto).
     */
    fun confirmar(): Emparejado {
        check(estado == Estado.CODIGO) { "Primero hay que obtener el código" }
        try {
            val kc = checkNotNull(claveConfirmacion)
            canal.enviar(Plano.codificar(version, "confirmacion", "mac" to macConfirmacion(kc, rol)))
            val suMac = Plano.recibir(canal, version, "confirmacion").bytes("mac", Cripto.MAC_BYTES..Cripto.MAC_BYTES)
            val otroRol = if (rol == Rol.INICIADOR) Rol.RESPONDEDOR else Rol.INICIADOR
            if (!Cripto.iguales(suMac, macConfirmacion(kc, otroRol))) throw ErrorSincronizacion.AutenticacionFallida()
            return Emparejado(checkNotNull(idOtro), ClaveEmparejamiento.de(checkNotNull(clave)))
        } finally {
            terminar()
        }
    }

    /** La persona dice que no coinciden o se echa atrás: se avisa al otro móvil y se borra todo. */
    fun cancelar() {
        if (estado == Estado.TERMINADO) return
        terminar()
        Plano.rechazar(canal, version, Motivo.CANCELADO)
    }

    private fun terminar() {
        estado = Estado.TERMINADO
        clave?.fill(0)
        claveConfirmacion?.fill(0)
        clave = null
        claveConfirmacion = null
        idOtro = null
    }

    // El rol va dentro del MAC para que un atacante no pueda devolverle a un móvil su propia confirmación.
    private fun macConfirmacion(kc: ByteArray, de: Rol) = Cripto.hmac(kc, enmarcar(texto("$DOMINIO confirmo"), texto(de.name)))

    private fun revelacion(publica: ByteArray, nonce: ByteArray) =
        Plano.codificar(version, "revelacion", "id" to idPropio, "pk" to publica, "n" to nonce)

    private fun leerRevelacion(mensaje: MensajePlano) = Revelacion(
        id = mensaje.id("id"),
        publica = mensaje.bytes("pk", 1..Cripto.MAXIMO_PUBLICA),
        nonce = mensaje.bytes("n", Cripto.NONCE_BYTES..Cripto.NONCE_BYTES),
    )

    private fun compromiso(id: String, publica: ByteArray, nonce: ByteArray) =
        Cripto.sha256(enmarcar(texto("$DOMINIO compromiso"), texto(id), publica, nonce))

    override fun toString() = "Emparejamiento(rol=$rol, estado=$estado)"

    private class Revelacion(val id: String, val publica: ByteArray, val nonce: ByteArray)

    private companion object {
        const val DOMINIO = "cartera-conjunta emparejamiento v1"
    }
}
