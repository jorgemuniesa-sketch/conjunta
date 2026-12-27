package es.carteraconjunta.app.datos

import android.content.Context
import androidx.core.content.edit
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/** Con qué tema se ve la app en este móvil: el del sistema, siempre claro o siempre oscuro. */
enum class ModoTema(val id: String) {
    SISTEMA("sistema"),
    CLARO("claro"),
    OSCURO("oscuro"),
}

/** Ajustes sin secretos: quién usa este móvil, cómo se llama cada uno y cómo quiere ver la app. */
class Preferencias(context: Context) {

    private val prefs = context.getSharedPreferences("preferencias", Context.MODE_PRIVATE)

    val configurada: Boolean get() = yo != null

    /** Identificador de este móvil para la unión de cambios entre los dos móviles. Se crea una vez. */
    val origen: String
        get() = prefs.getString("origen", null) ?: java.util.UUID.randomUUID().toString().also { nuevo ->
            prefs.edit(commit = true) { putString("origen", nuevo) }
        }

    /** De quién es este móvil; null si aún no se sabe (o si lo guardado no se entiende: no cierra la app). */
    val yo: Persona? get() = prefs.getString("yo", null)?.let { id -> Persona.entries.firstOrNull { it.id == id } }

    /** Qué tarjetas salen en Inicio y en qué orden (ver `DisposicionInicio`). Es de este móvil: no viaja al otro. */
    var disposicionInicio: String?
        get() = disposicion(PANTALLA_INICIO).value
        set(valor) = guardarDisposicion(PANTALLA_INICIO, valor)

    private val disposiciones = ConcurrentHashMap<String, MutableStateFlow<String?>>()

    private fun flujoDisposicion(pantalla: String): MutableStateFlow<String?> =
        disposiciones.getOrPut(pantalla) { MutableStateFlow(prefs.getString(claveDisposicion(pantalla), null)) }

    /**
     * Qué secciones salen en una pantalla y en qué orden, como lo guarda `Disposicion.aTexto` (null si nunca se ha
     * cambiado). [pantalla] es el id de `PantallaPersonalizable`. Quien la mira se entera de cada cambio, venga de la
     * propia pantalla o de Ajustes. Es de este móvil: no viaja al otro.
     */
    fun disposicion(pantalla: String): StateFlow<String?> = flujoDisposicion(pantalla).asStateFlow()

    fun guardarDisposicion(pantalla: String, texto: String?) {
        flujoDisposicion(pantalla).value = texto
        prefs.edit { putString(claveDisposicion(pantalla), texto) }
    }

    /**
     * El último periodo elegido en una gráfica (1M, 3M, 1A, Todo, el plazo de la proyección…), como lo guarda quien la
     * pinta; null si nunca se ha cambiado. [grafica] es su clave (`inicio`, `cartera`, `etf`…: ver `Graficas`). Es de
     * este móvil: no viaja al otro.
     */
    fun periodo(grafica: String): String? = prefs.getString(clavePeriodo(grafica), null)

    fun guardarPeriodo(grafica: String, valor: String) {
        prefs.edit { putString(clavePeriodo(grafica), valor) }
    }

    private val pestanaElegida = MutableStateFlow(prefs.getString(CLAVE_PESTANA_ENTRADA, null))

    /** El id de la pestaña con la que se abre la app (`PestanaEntrada`); null, la de fábrica. Es de este móvil. */
    val pestanaEntrada: StateFlow<String?> = pestanaElegida.asStateFlow()

    fun elegirPestanaEntrada(id: String) {
        pestanaElegida.value = id
        prefs.edit { putString(CLAVE_PESTANA_ENTRADA, id) }
    }

    /**
     * Si los avisos enseñan su detalle (banco, cuenta, importes) también con el móvil bloqueado. Apagado, que es lo
     * de fábrica, ahí solo se ve que hay un aviso (ver `Notificador`). Es de este móvil: no viaja al otro.
     */
    var avisosConDetalle: Boolean
        get() = prefs.getBoolean("avisos_detalle_bloqueado", false)
        set(valor) = prefs.edit { putBoolean("avisos_detalle_bloqueado", valor) }

    /** Lo último que guardó el reloj con el que se sellan los cambios (ver `RelojDeCambios`). No es un dato de nadie. */
    var relojDeCambios: Long
        get() = prefs.getLong("reloj_cambios", 0L)
        set(valor) = prefs.edit { putLong("reloj_cambios", valor) }

    /**
     * Cuándo se guardó la última exportación de los datos desde este móvil, en milisegundos; 0 si no se sabe. La apunta
     * quien exporta (Ajustes > Copias) y Ajustes la enseña en su menú. Es de este móvil: no viaja al otro.
     */
    var ultimaExportacion: Long
        get() = prefs.getLong("ultima_exportacion", 0L)
        set(valor) = prefs.edit { putLong("ultima_exportacion", valor) }

    private val temaElegido = MutableStateFlow(leerTema())

    /** El tema de la app en este móvil. Quien lo mira se entera de cada cambio. No viaja al otro. */
    val tema: StateFlow<ModoTema> = temaElegido.asStateFlow()

    /** Cambia el tema de la app y lo deja guardado. */
    fun elegirTema(nuevo: ModoTema) {
        temaElegido.value = nuevo
        prefs.edit { putString(CLAVE_TEMA, nuevo.id) }
    }

    /** Lo guardado con [elegirTema]. Sin nada guardado, o con un valor que esta versión no conoce, el del sistema. */
    private fun leerTema(): ModoTema {
        val guardado = prefs.getString(CLAVE_TEMA, null)
        return ModoTema.entries.firstOrNull { it.id == guardado } ?: ModoTema.SISTEMA
    }

    private val ocultos = MutableStateFlow(prefs.getBoolean(CLAVE_IMPORTES_OCULTOS, false))

    /**
     * Si los importes de Inicio van tapados, para abrir la app delante de otros. Se cambia con el ojo de la cabecera de
     * Inicio o en Ajustes > Apariencia, y se recuerda. Es de este móvil: no viaja al otro.
     */
    val importesOcultos: StateFlow<Boolean> = ocultos.asStateFlow()

    fun ocultarImportes(ocultar: Boolean) {
        ocultos.value = ocultar
        prefs.edit { putBoolean(CLAVE_IMPORTES_OCULTOS, ocultar) }
    }

    private val pasosCerrados = MutableStateFlow(prefs.getBoolean(CLAVE_PASOS_CERRADOS, false))

    /**
     * Si la persona ha cerrado la tarjeta «Primeros pasos» de Inicio («Ya lo haré»). Los pasos siguen en Ajustes
     * mientras quede alguno. Es de este móvil: no viaja al otro.
     */
    val primerosPasosCerrados: StateFlow<Boolean> = pasosCerrados.asStateFlow()

    fun cerrarPrimerosPasos(cerrados: Boolean) {
        pasosCerrados.value = cerrados
        prefs.edit { putBoolean(CLAVE_PASOS_CERRADOS, cerrados) }
    }

    private val vistaElegida = MutableStateFlow(leerVista())

    /**
     * La vista (total, conjunta o la de una persona) con la que se ve toda la app: es una sola para todas las pestañas
     * y se recuerda al volver a abrirla. Quien la mira se entera de cada cambio. Es de este móvil: no viaja al otro.
     */
    val vista: StateFlow<Vista> = vistaElegida.asStateFlow()

    /** Cambia la vista de toda la app y la deja guardada. */
    fun elegirVista(nueva: Vista) {
        vistaElegida.value = nueva
        prefs.edit { putString(CLAVE_VISTA, nueva.name.lowercase()) }
    }

    /** Lo guardado con [elegirVista]. Sin nada guardado, o con un valor que esta versión no conoce, la vista total. */
    private fun leerVista(): Vista {
        val guardada = prefs.getString(CLAVE_VISTA, null)
        return Vista.entries.firstOrNull { it.name.lowercase() == guardada } ?: Vista.TOTAL
    }

    fun nombre(persona: Persona): String =
        prefs.getString("nombre_${persona.id}", null) ?: if (persona == Persona.P1) "Persona 1" else "Persona 2"

    fun guardarPrimerArranque(yo: Persona, nombreP1: String, nombreP2: String) {
        prefs.edit {
            putString("yo", yo.id)
            putString("nombre_p1", nombreP1.trim())
            putString("nombre_p2", nombreP2.trim())
        }
    }

    private val sinDueno = MutableStateFlow(prefs.getBoolean(CLAVE_FALTA_QUIEN, false))

    /**
     * Si falta que la persona diga de quién es este móvil: ha llegado todo del otro al emparejar y con lo escrito aquí no se
     * sabe (ver `MovilNuevo`). Mientras, la app lo pregunta antes de nada.
     */
    val faltaQuien: StateFlow<Boolean> = sinDueno.asStateFlow()

    fun preguntarQuien() {
        prefs.edit { putBoolean(CLAVE_FALTA_QUIEN, true) }
        sinDueno.value = true
    }

    /** Este móvil es de [persona]. */
    fun elegirQuien(persona: Persona) {
        prefs.edit {
            putString("yo", persona.id)
            remove(CLAVE_FALTA_QUIEN)
        }
        sinDueno.value = false
    }

    fun guardarNombre(persona: Persona, nombre: String) {
        prefs.edit { putString("nombre_${persona.id}", nombre.trim()) }
    }

    private companion object {
        /** Se guarda el nombre de la vista en minúsculas: `p1`, `p2`, `conjunta` o `total`. */
        const val CLAVE_VISTA = "vista"

        /** `sistema`, `claro` u `oscuro`. */
        const val CLAVE_TEMA = "tema"
        const val CLAVE_IMPORTES_OCULTOS = "importes_ocultos"
        const val CLAVE_PASOS_CERRADOS = "primeros_pasos_cerrados"
        const val CLAVE_FALTA_QUIEN = "falta_quien"
        const val CLAVE_PESTANA_ENTRADA = "pestana_entrada"

        const val PANTALLA_INICIO = "inicio"

        /**
         * `secciones_inicio`, `secciones_cartera`… Lo ordenado antes de «Dos tintas» (`inicio_tarjetas`, `pantalla_<id>`) no se
         * lee: eran otras pantallas, con otras secciones, y aquí se empieza por lo de fábrica. La de un ETF y la de una cuenta
         * tienen las mismas de siempre y siguen en su clave: lo que cada persona ordenó en ellas no se pierde.
         */
        fun claveDisposicion(pantalla: String): String = if (pantalla in COMO_SIEMPRE) "pantalla_$pantalla" else "secciones_$pantalla"

        /** Los ids de `PantallaPersonalizable.ETF` y `CUENTA`. */
        val COMO_SIEMPRE = setOf("etf", "cuenta")

        /** `periodo_inicio`, `periodo_etf`…: una por gráfica. */
        fun clavePeriodo(grafica: String): String = "periodo_$grafica"
    }
}
