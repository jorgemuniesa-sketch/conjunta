package es.carteraconjunta.core.sincronizacion

import es.carteraconjunta.core.sincronizacion.Cripto.enmarcar
import es.carteraconjunta.core.sincronizacion.Cripto.entero
import es.carteraconjunta.core.sincronizacion.Cripto.texto
import java.security.KeyPair
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey

/**
 * Autenticación mutua al abrir una [SesionCifrada]. K es la clave de emparejamiento; e son claves ECDH efímeras.
 *
 * 1. I → R: `saludo` con idI, nI y eI. R busca K por idI; si no la tiene, rechaza ([ErrorSincronizacion.OtroMovilDesconocido]).
 * 2. R → I: `reto` con idR, nR, eR y macR = HMAC(kAuth, "respondedor", T).
 * 3. I comprueba macR y responde con `respuesta`: macI = HMAC(kAuth, "iniciador", T).
 * 4. R comprueba macI y envía `listo`, ya cifrado, para que I sepa que R lo aceptó.
 *
 * T es el resumen de todo lo intercambiado (versión, ids, nonces y claves efímeras) y kAuth = HKDF(K, sal = T).
 * Los nonces son nuevos en cada conexión, así que un MAC grabado de otra sesión no sirve; el papel va dentro del MAC
 * para que no se pueda devolver a un móvil su propio MAC. Quien no tiene K no puede calcular ninguno de los dos.
 *
 * Las claves de la sesión salen de HKDF(K ‖ ECDH(eI, eR), sal = T), una por sentido. Al mezclar el ECDH efímero, si
 * algún día se filtrara K, las sesiones grabadas antes seguirían sin poder descifrarse (secreto hacia delante).
 */
internal class Saludo(
    private val canal: Canal,
    private val idPropio: String,
    private val claveDe: (String) -> ClaveEmparejamiento?,
    private val aleatorio: SecureRandom,
    private val version: Int,
    private val maximoMensaje: Int,
) {
    init {
        require(IdMovil.valido(idPropio)) { "Identificador de móvil no válido" }
        require(maximoMensaje >= Limites.MINIMO_MENSAJE) { "El máximo de mensaje es demasiado pequeño" }
    }

    private class Lado(val id: String, val nonce: ByteArray, val efimera: ByteArray)

    fun comoIniciador(): SesionCifrada {
        val par = Cripto.generarParEc(aleatorio)
        val yo = Lado(idPropio, Cripto.aleatorios(Cripto.NONCE_BYTES, aleatorio), par.public.encoded)
        canal.enviar(Plano.codificar(version, "saludo", "id" to yo.id, "n" to yo.nonce, "e" to yo.efimera))

        val reto = Plano.recibir(canal, version, "reto")
        val otro = leerLado(reto)
        val suMac = reto.bytes("mac", Cripto.MAC_BYTES..Cripto.MAC_BYTES)
        val k = claveDe(otro.id) ?: rechazar(Motivo.DESCONOCIDO)
        val suEfimera = validarEfimera(otro, par)
        val t = resumen(yo, otro)
        val kAuth = derivar(k, t, "autenticacion")
        try {
            if (!Cripto.iguales(suMac, mac(kAuth, Rol.RESPONDEDOR, t))) rechazar(Motivo.AUTENTICACION)
            canal.enviar(Plano.codificar(version, "respuesta", "mac" to mac(kAuth, Rol.INICIADOR, t)))
        } finally {
            kAuth.fill(0)
        }
        val sesion = crearSesion(k, par, suEfimera, otro.id, t, Rol.INICIADOR)

        // R solo envía `listo` si aceptó nuestro MAC; si no, llega un rechazo en claro.
        val primera = canal.recibir()
        if (primera.isNotEmpty() && primera[0] == '{'.code.toByte()) {
            Plano.leer(primera, version, "listo") // Lanza el error del rechazo.
            throw ErrorSincronizacion.ProtocoloInvalido("se esperaba la confirmación cifrada")
        }
        if (!Cripto.iguales(sesion.abrir(primera), LISTO)) throw ErrorSincronizacion.ProtocoloInvalido("confirmación inesperada")
        return sesion
    }

    fun comoRespondedor(): SesionCifrada {
        val saludo = Plano.recibir(canal, version, "saludo")
        val otro = leerLado(saludo)
        val k = claveDe(otro.id) ?: rechazar(Motivo.DESCONOCIDO)
        if (otro.id == idPropio) rechazar(Motivo.DESCONOCIDO)
        val par = Cripto.generarParEc(aleatorio)
        val suEfimera = validarEfimera(otro, par)
        val yo = Lado(idPropio, Cripto.aleatorios(Cripto.NONCE_BYTES, aleatorio), par.public.encoded)
        val t = resumen(otro, yo)
        val kAuth = derivar(k, t, "autenticacion")
        try {
            canal.enviar(
                Plano.codificar(
                    version, "reto",
                    "id" to yo.id, "n" to yo.nonce, "e" to yo.efimera, "mac" to mac(kAuth, Rol.RESPONDEDOR, t),
                ),
            )
            val suMac = Plano.recibir(canal, version, "respuesta").bytes("mac", Cripto.MAC_BYTES..Cripto.MAC_BYTES)
            if (!Cripto.iguales(suMac, mac(kAuth, Rol.INICIADOR, t))) rechazar(Motivo.AUTENTICACION)
        } finally {
            kAuth.fill(0)
        }
        val sesion = crearSesion(k, par, suEfimera, otro.id, t, Rol.RESPONDEDOR)
        sesion.enviar(LISTO)
        return sesion
    }

    private fun leerLado(mensaje: MensajePlano) = Lado(
        id = mensaje.id("id"),
        nonce = mensaje.bytes("n", Cripto.NONCE_BYTES..Cripto.NONCE_BYTES),
        efimera = mensaje.bytes("e", 1..Cripto.MAXIMO_PUBLICA),
    )

    /** Resumen de la conversación, siempre con el iniciador primero. */
    private fun resumen(i: Lado, r: Lado) = Cripto.sha256(
        enmarcar(texto(DOMINIO), entero(version), texto(i.id), i.nonce, i.efimera, texto(r.id), r.nonce, r.efimera),
    )

    private fun derivar(k: ClaveEmparejamiento, sal: ByteArray, uso: String): ByteArray {
        val bytes = k.bytes()
        try {
            return Cripto.hkdf(bytes, sal, "$DOMINIO $uso")
        } finally {
            bytes.fill(0)
        }
    }

    private fun mac(kAuth: ByteArray, de: Rol, t: ByteArray) = Cripto.hmac(kAuth, enmarcar(texto(de.name), t))

    /** La clave efímera del otro tiene que ser un punto válido de P-256 y no un reflejo de la nuestra. */
    private fun validarEfimera(otro: Lado, par: KeyPair): ECPublicKey {
        if (Cripto.iguales(otro.efimera, par.public.encoded)) throw ErrorSincronizacion.MensajeManipulado("mensaje reflejado")
        return Cripto.leerPublica(otro.efimera, par.public as ECPublicKey)
    }

    private fun crearSesion(
        k: ClaveEmparejamiento,
        par: KeyPair,
        suEfimera: ECPublicKey,
        idOtro: String,
        t: ByteArray,
        rol: Rol,
    ): SesionCifrada {
        val dh = Cripto.secretoCompartido(par.private, suEfimera)
        val kBytes = k.bytes()
        // K y el secreto ECDH miden 32 bytes cada uno: la concatenación no es ambigua.
        val ikm = kBytes + dh
        val deIniciador = Cripto.hkdf(ikm, t, "$DOMINIO iniciador a respondedor")
        val deRespondedor = Cripto.hkdf(ikm, t, "$DOMINIO respondedor a iniciador")
        try {
            val (envio, recepcion) = if (rol == Rol.INICIADOR) deIniciador to deRespondedor else deRespondedor to deIniciador
            // SesionCifrada copia las claves al crear sus SecretKeySpec: estas copias se pueden borrar.
            return SesionCifrada(canal, idOtro, envio, recepcion, t, maximoMensaje)
        } finally {
            for (b in listOf(dh, kBytes, ikm, deIniciador, deRespondedor)) b.fill(0)
        }
    }

    private fun rechazar(motivo: Motivo): Nothing {
        Plano.rechazar(canal, version, motivo)
        throw when (motivo) {
            Motivo.DESCONOCIDO -> ErrorSincronizacion.OtroMovilDesconocido()
            Motivo.AUTENTICACION -> ErrorSincronizacion.AutenticacionFallida()
            Motivo.VERSION -> ErrorSincronizacion.ProtocoloInvalido("versión")
            Motivo.CANCELADO -> ErrorSincronizacion.Cancelado()
        }
    }

    private companion object {
        const val DOMINIO = "cartera-conjunta sesion v1"
        val LISTO = "listo".toByteArray(Charsets.UTF_8)
    }
}
