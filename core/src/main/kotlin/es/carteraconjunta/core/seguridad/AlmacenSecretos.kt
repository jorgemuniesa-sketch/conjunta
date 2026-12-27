package es.carteraconjunta.core.seguridad

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import javax.crypto.AEADBadTagException

/** Dónde se guarda el bloque cifrado: un archivo privado de la app en el móvil, memoria en las pruebas. */
interface Soporte {
    fun leer(): ByteArray?
    fun escribir(datos: ByteArray)
    fun borrar()
}

/**
 * Un secreto con lo que necesita la unión entre móviles: cuándo cambió, en qué móvil y si se borró.
 * [toString] no muestra el valor.
 */
class EntradaSecreto(val valor: String, val actualizadoEn: Long, val origen: String, val borrado: Boolean) {
    override fun toString() = "EntradaSecreto(oculto, actualizadoEn=$actualizadoEn, origen=$origen, borrado=$borrado)"
    override fun equals(other: Any?) = other is EntradaSecreto && other.valor == valor &&
        other.actualizadoEn == actualizadoEn && other.origen == origen && other.borrado == borrado
    override fun hashCode() = listOf(valor, actualizadoEn, origen, borrado).hashCode()
}

/**
 * Secretos de la app (claves de Enable Banking, de EODHD, sesiones de banco y datos del emparejamiento), cifrados
 * como un solo bloque. Nunca se guardan en Room ni salen en logs: [toString] no muestra contenido.
 *
 * Borrar deja una marca para que el borrado llegue al otro móvil. Las claves que empiezan por [LOCAL] son solo de
 * este móvil (clave de emparejamiento, marcas de agua) y nunca se comparten.
 */
class AlmacenSecretos(
    private val cifrador: Cifrador,
    private val soporte: Soporte,
    private val origen: () -> String = { "" },
    private val ahora: () -> Long = System::currentTimeMillis,
    /** Lo que se espera antes de volver a intentar abrir el bloque: el Keystore a veces falla un instante. */
    private val esperaMs: Long = 200,
) {

    private var cache: Map<String, EntradaSecreto>? = null

    @Synchronized
    fun leer(clave: String): String? = cargar()[clave]?.takeUnless { it.borrado }?.valor

    @Synchronized
    fun guardar(valores: Map<String, String?>) {
        val nuevo = cargar().toMutableMap()
        val t = ahora()
        val o = origen()
        for ((k, v) in valores) {
            nuevo[k] = if (v == null) EntradaSecreto("", t, o, borrado = true) else EntradaSecreto(v, t, o, borrado = false)
        }
        persistir(nuevo)
    }

    fun guardar(clave: String, valor: String?) = guardar(mapOf(clave to valor))

    @Synchronized
    fun borrarSiEmpiezaPor(prefijo: String) =
        guardar(cargar().filter { (k, e) -> k.startsWith(prefijo) && !e.borrado }.mapValues { null })

    @Synchronized
    fun claves(): Set<String> = cargar().filterValues { !it.borrado }.keys

    /** Lo que se comparte con el otro móvil, borrados incluidos. */
    @Synchronized
    fun compartidos(): Map<String, EntradaSecreto> = cargar().filterKeys { !it.startsWith(LOCAL) }

    /** Guarda tal cual lo que llega del otro móvil (ya unido). Ignora claves locales. */
    @Synchronized
    fun aplicarCompartidos(entradas: Map<String, EntradaSecreto>) {
        persistir(cargar() + entradas.filterKeys { !it.startsWith(LOCAL) })
    }

    /**
     * Lo compartido de este móvil cede ante lo del otro: pasa a ser lo más antiguo y sus borrados dejan de contar. Para un
     * móvil recién estrenado que se empareja con uno que ya tiene las claves: lo que se probara a importar o a borrar en él
     * no puede llevarse por delante las del otro solo por ser más reciente. Lo que el otro no tenga se conserva.
     *
     * Pierde también ante una clave del otro sin hora (0, las importadas con las primeras versiones de la app): a igual hora
     * gana el origen menor, y el de lo cedido pasa a ir detrás de cualquier otro ([CEDIDO]).
     */
    @Synchronized
    fun ceder() {
        val actual = cargar()
        if (actual.keys.all { it.startsWith(LOCAL) }) return
        persistir(
            actual.filter { (k, e) -> k.startsWith(LOCAL) || !e.borrado }
                .mapValues { (k, e) -> if (k.startsWith(LOCAL)) e else cedida(e) },
        )
    }

    private fun cedida(e: EntradaSecreto): EntradaSecreto {
        val origen = if (e.origen.startsWith(CEDIDO)) e.origen else (CEDIDO + e.origen).take(LARGO_ORIGEN)
        return EntradaSecreto(e.valor, LO_MAS_ANTIGUO, origen, borrado = false)
    }

    private fun cargar(): Map<String, EntradaSecreto> {
        cache?.let { return it }
        val bloque = soporte.leer() ?: return emptyMap<String, EntradaSecreto>().also { cache = it }
        val texto = descifrar(bloque)
        return Json.parseToJsonElement(texto).jsonObject.mapValues { (_, v) -> leerEntrada(v) }.also { cache = it }
    }

    /**
     * El bloque descifrado. Un fallo pasajero del Keystore (recién encendido el móvil, por ejemplo) no puede parecer que
     * las claves se han perdido: se vuelve a intentar. Con otra clave que la que lo cifró no hay nada que reintentar.
     */
    private fun descifrar(bloque: ByteArray): String {
        repeat(INTENTOS) { intento ->
            try {
                return cifrador.descifrar(bloque).decodeToString()
            } catch (e: AEADBadTagException) {
                throw SecretosIlegibles()
            } catch (e: Exception) {
                if (intento < INTENTOS - 1) Thread.sleep(esperaMs)
            }
        }
        // Sin el detalle del error: podría incluir datos.
        throw SecretosIlegibles()
    }

    /** Admite el formato de la fase 2 (solo el valor) para no perder lo ya importado. */
    private fun leerEntrada(e: JsonElement): EntradaSecreto =
        if (e is JsonPrimitive) {
            EntradaSecreto(e.content, 0, "", false)
        } else {
            val o = e.jsonObject
            EntradaSecreto(
                o.getValue("v").jsonPrimitive.content,
                o.getValue("t").jsonPrimitive.long,
                o.getValue("o").jsonPrimitive.content,
                o.getValue("b").jsonPrimitive.boolean,
            )
        }

    private fun persistir(mapa: Map<String, EntradaSecreto>) {
        if (mapa.isEmpty()) {
            soporte.borrar()
        } else {
            val json = JsonObject(
                mapa.mapValues { (_, e) ->
                    buildJsonObject {
                        put("v", e.valor); put("t", e.actualizadoEn); put("o", e.origen); put("b", e.borrado)
                    }
                },
            )
            soporte.escribir(cifrador.cifrar(json.toString().encodeToByteArray()))
        }
        cache = mapa
    }

    /** Descarta todo, por ejemplo tras [SecretosIlegibles]. */
    @Synchronized
    fun borrarTodo() {
        soporte.borrar()
        cache = emptyMap()
    }

    override fun toString() = "AlmacenSecretos(oculto)"

    companion object {
        /** Prefijo de los secretos que nunca salen de este móvil. */
        const val LOCAL = "local."

        /** La hora de lo que [ceder] deja como lo más antiguo. */
        private const val LO_MAS_ANTIGUO = 0L

        /**
         * Delante del origen de lo que cede: los identificadores de los móviles son hexadecimales, así que va detrás de todos.
         * El origen sigue detrás para que las partes de una misma clave (su aplicación y su clave privada) vayan juntas.
         */
        private const val CEDIDO = "zz-"

        /** Lo más que mide el identificador de un móvil. */
        private const val LARGO_ORIGEN = 64

        /** Las veces que se intenta abrir el bloque antes de darlo por ilegible. */
        private const val INTENTOS = 3
    }
}

class SecretosIlegibles : Exception("No se pueden leer las claves guardadas; hay que volver a importarlas")
