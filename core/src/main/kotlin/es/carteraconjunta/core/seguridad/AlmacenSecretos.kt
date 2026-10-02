package es.carteraconjunta.core.seguridad

import kotlinx.serialization.json.Json

/** Dónde se guarda el bloque cifrado: un archivo privado de la app en el móvil, memoria en las pruebas. */
interface Soporte {
    fun leer(): ByteArray?
    fun escribir(datos: ByteArray)
    fun borrar()
}

/**
 * Secretos de la app (claves de Enable Banking, de EODHD y sesiones de banco), cifrados como un solo bloque.
 * Nunca se guardan en Room ni salen en logs: [toString] no muestra contenido.
 */
class AlmacenSecretos(private val cifrador: Cifrador, private val soporte: Soporte) {

    private var cache: Map<String, String>? = null

    @Synchronized
    fun leer(clave: String): String? = cargar()[clave]

    @Synchronized
    fun guardar(valores: Map<String, String?>) {
        val nuevo = cargar().toMutableMap()
        for ((k, v) in valores) if (v == null) nuevo.remove(k) else nuevo[k] = v
        persistir(nuevo)
    }

    fun guardar(clave: String, valor: String?) = guardar(mapOf(clave to valor))

    @Synchronized
    fun borrarSiEmpiezaPor(prefijo: String) = persistir(cargar().filterKeys { !it.startsWith(prefijo) })

    @Synchronized
    fun claves(): Set<String> = cargar().keys

    private fun cargar(): Map<String, String> {
        cache?.let { return it }
        val bloque = soporte.leer() ?: return emptyMap<String, String>().also { cache = it }
        val texto = try {
            cifrador.descifrar(bloque).decodeToString()
        } catch (e: Exception) {
            // Sin el detalle del error: podría incluir datos. Si la clave del Keystore se perdió,
            // los secretos hay que volver a importarlos.
            throw SecretosIlegibles()
        }
        return json.decodeFromString<Map<String, String>>(texto).also { cache = it }
    }

    private fun persistir(mapa: Map<String, String>) {
        if (mapa.isEmpty()) soporte.borrar()
        else soporte.escribir(cifrador.cifrar(json.encodeToString(mapa).encodeToByteArray()))
        cache = mapa
    }

    /** Descarta todo, por ejemplo tras [SecretosIlegibles]. */
    @Synchronized
    fun borrarTodo() {
        soporte.borrar()
        cache = emptyMap()
    }

    override fun toString() = "AlmacenSecretos(oculto)"

    private companion object {
        val json = Json
    }
}

class SecretosIlegibles : Exception("No se pueden leer las claves guardadas; hay que volver a importarlas")
