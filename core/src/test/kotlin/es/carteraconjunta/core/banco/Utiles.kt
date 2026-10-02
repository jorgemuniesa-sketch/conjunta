package es.carteraconjunta.core.banco

import java.security.KeyPair
import java.security.KeyPairGenerator
import java.util.Base64

/** Datos comunes de las pruebas del paquete: todo inventado. */
internal object Utiles {
    const val APP_ID = "0a1b2c3d-0000-4000-8000-0123456789ab"

    val par: KeyPair by lazy { KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair() }

    val clave: ClavePrivada by lazy { ClavePrivada.dePkcs8Base64(Base64.getEncoder().encodeToString(par.private.encoded)) }

    fun recurso(nombre: String): String =
        Utiles::class.java.getResource("/banco/$nombre")?.readText() ?: error("Falta el recurso $nombre")
}
