package es.carteraconjunta.core.seguridad

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.ClavePrivada

/** Lo que la interfaz puede saber de una clave: si está y desde cuándo. Nunca su contenido. */
data class EstadoClave(val presente: Boolean, val desde: String?, val appId: String? = null)

/** Acceso con nombre a los secretos del [AlmacenSecretos]. */
class Secretos(private val almacen: AlmacenSecretos, private val hoy: () -> String) {

    fun guardarClaveBanco(persona: Persona, appId: String, clave: ClavePrivada) {
        almacen.guardar(
            mapOf(
                "eb.${persona.id}.app_id" to appId,
                "eb.${persona.id}.pkcs8" to clave.pkcs8Base64,
                "eb.${persona.id}.desde" to hoy(),
            ),
        )
    }

    fun borrarClaveBanco(persona: Persona) = almacen.borrarSiEmpiezaPor("eb.${persona.id}.")

    fun estadoClaveBanco(persona: Persona): EstadoClave {
        val pkcs8 = almacen.leer("eb.${persona.id}.pkcs8")
        return EstadoClave(pkcs8 != null, almacen.leer("eb.${persona.id}.desde"), almacen.leer("eb.${persona.id}.app_id"))
    }

    /** Solo para firmar peticiones a Enable Banking dentro del móvil. */
    fun claveBanco(persona: Persona): Pair<String, ClavePrivada>? {
        val appId = almacen.leer("eb.${persona.id}.app_id") ?: return null
        val pkcs8 = almacen.leer("eb.${persona.id}.pkcs8") ?: return null
        return appId to ClavePrivada.dePkcs8Base64(pkcs8)
    }

    fun guardarTokenEodhd(token: String) {
        val limpio = token.trim()
        require(TOKEN_EODHD.matches(limpio)) { "Eso no parece una clave de EODHD. Copiadla entera, sin espacios" }
        almacen.guardar(mapOf("eodhd.token" to limpio, "eodhd.desde" to hoy()))
    }

    fun borrarTokenEodhd() = almacen.borrarSiEmpiezaPor("eodhd.")

    fun estadoEodhd() = almacen.leer("eodhd.token").let { EstadoClave(it != null, almacen.leer("eodhd.desde")) }

    fun tokenEodhd(): String? = almacen.leer("eodhd.token")

    /**
     * Acceso genérico para los módulos de la app (sesiones de banco con prefijo `sesion.`, datos del emparejamiento
     * con prefijo [AlmacenSecretos.LOCAL]). Ningún valor se muestra ni se registra.
     */
    fun leer(clave: String): String? = almacen.leer(clave)

    fun guardar(clave: String, valor: String?) = almacen.guardar(clave, valor)

    fun guardar(valores: Map<String, String?>) = almacen.guardar(valores)

    fun claves(): Set<String> = almacen.claves()

    fun borrarPrefijo(prefijo: String) = almacen.borrarSiEmpiezaPor(prefijo)

    /** Para la sincronización: lo que viaja al otro móvil y cómo guardar lo que llega. */
    fun compartidos(): Map<String, EntradaSecreto> = almacen.compartidos()

    fun aplicarCompartidos(entradas: Map<String, EntradaSecreto>) = almacen.aplicarCompartidos(entradas)

    /** Lo de este móvil cede ante lo del otro al sincronizar: ver [AlmacenSecretos.ceder]. */
    fun ceder() = almacen.ceder()

    /** Tras [SecretosIlegibles]: descarta todo para poder volver a importar. */
    fun borrarTodo() = almacen.borrarTodo()

    override fun toString() = "Secretos(oculto)"

    private companion object {
        // Solo se rechaza lo que claramente no es un token: vacío, con espacios o desmesurado.
        val TOKEN_EODHD = Regex("\\S{4,200}")
    }
}
