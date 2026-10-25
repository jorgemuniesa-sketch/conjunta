package es.carteraconjunta.tester.logica

import kotlinx.serialization.json.JsonObject

/** Hacia dónde se quiere ver más contenido. */
enum class Direccion(val clave: String) {
    ABAJO("abajo"), ARRIBA("arriba"), DERECHA("derecha"), IZQUIERDA("izquierda");

    companion object {
        fun desde(clave: String?): Direccion? = entries.firstOrNull { it.clave == clave?.trim()?.lowercase() }
    }
}

/** Lo que se ve en un momento: la imagen (o nada, si la pantalla está protegida) y el árbol. */
data class Captura(
    val paquete: String?,
    val jpegBase64: String?,
    val anchoImagen: Int,
    val altoImagen: Int,
    val anchoPantalla: Int,
    val altoPantalla: Int,
    val arbol: Nodo?,
    /** La captura no llegó porque la ventana usa FLAG_SECURE (o salió en negro por eso). */
    val protegida: Boolean = false,
)

/** El móvil, visto por el agente. Lo implementa el servicio de accesibilidad; en las pruebas, uno de mentira. */
interface Dispositivo {
    /** El paquete de la ventana activa, o null si no se sabe. */
    suspend fun paqueteDelante(): String?

    /** Si la persona está mirando el propio tester (entonces se espera, no se relanza nada). */
    fun testerDelante(): Boolean

    /** Abre la app [paquete] (solo una de las dos permitidas). Devuelve false si no está instalada. */
    suspend fun abrir(paquete: String): Boolean
    suspend fun capturar(): Captura
    suspend fun pulsar(e: Elemento): Boolean
    suspend fun desplazar(direccion: Direccion, zona: Elemento?): Boolean
    suspend fun atras(): Boolean
    suspend fun esperar(ms: Long)
}

data class Limites(val pasosMax: Int = 80, val tokensMax: Long = 1_500_000)

enum class Estado(val nombre: String) {
    PREPARANDO("Preparando"),
    TRABAJANDO("Revisando"),
    EN_PAUSA("En pausa"),
    INFORME("Escribiendo el informe"),
    TERMINADA("Terminada"),
    PARADA("Parada"),
    ERROR("Con error"),
}

data class Progreso(
    val estado: Estado,
    val paso: Int,
    val pasosMax: Int,
    val pantalla: String,
    val hallazgos: List<Hallazgo>,
    val tokens: Tokens,
    val mensaje: String,
)

/** Una línea del historial: lo que se hizo en un paso y cómo salió. */
data class PasoHecho(val paso: Int, val pantalla: String, val accion: String, val resultado: String)

/** El resultado de una revisión, que se guarda en el móvil. */
data class Resultado(
    val fecha: Long,
    val paquete: String,
    val pasos: Int,
    val pantallas: List<String>,
    val hallazgos: List<Hallazgo>,
    val informe: String,
    val promptArreglo: String,
    val tokens: Tokens,
    val motivoFin: String,
    /** El informe y el prompt los escribió Claude (true) o salen de la plantilla local (false). */
    val deClaude: Boolean,
    /** Las versiones armadas en el móvil, con todos los hallazgos, por si lo de Claude se corta. */
    val informeLocal: String = "",
    val promptLocal: String = "",
)

/**
 * El bucle de la revisión. En cada paso: comprueba que delante está la app elegida (si no, la vuelve a abrir), hace
 * la captura y el resumen del árbol, se los manda a Claude con el historial y ejecuta lo que pide, pasando antes cada
 * pulsación por [FiltroAcciones]. Lo hallado se queda en el agente aunque se pare a medias.
 *
 * Cada paso es una petición de un solo turno (captura + árbol + historial resumido), sin arrastrar la conversación:
 * así cada petición lleva una sola imagen y el gasto por paso no crece con el recorrido.
 */
class Agente(
    private val modelo: Modelo,
    private val dispositivo: Dispositivo,
    val paquete: String,
    private val limites: Limites,
    private val alProgresar: (Progreso) -> Unit = {},
    private val ahora: () -> Long = System::currentTimeMillis,
) {
    init {
        require(Paquetes.permitido(paquete)) { "Solo se pueden revisar ${Paquetes.PERMITIDOS}" }
    }

    private val _hallazgos = mutableListOf<Hallazgo>()
    private val historial = mutableListOf<PasoHecho>()
    private val pantallas = LinkedHashMap<String, Int>()
    val hallazgos: List<Hallazgo> get() = _hallazgos.toList()
    var tokens = Tokens(); private set
    var paso = 0; private set
    /** Por qué acabó el recorrido. El controlador lo cambia si acaba por un error. */
    var motivoFin = "Sin empezar"
    private var pantallaActual = "—"
    private var relanzamientos = 0
    private var esperasTransitorias = 0
    private var ultimoResultado = "Empieza la revisión."

    private fun avisar(estado: Estado, mensaje: String) =
        alProgresar(Progreso(estado, paso, limites.pasosMax, pantallaActual, hallazgos, tokens, mensaje))

    /** Recorre la app hasta que Claude termina, se llega a un límite o se cancela la corrutina. */
    suspend fun recorrer() {
        motivoFin = "Parada por el usuario"
        avisar(Estado.PREPARANDO, "Abriendo ${Paquetes.nombre(paquete)}…")
        if (!dispositivo.abrir(paquete)) {
            motivoFin = "${Paquetes.nombre(paquete)} no está instalada"
            throw ErrorApi(0, null, motivoFin, false)
        }
        dispositivo.esperar(2500)
        while (true) {
            if (paso >= limites.pasosMax) { motivoFin = "Se llegó al máximo de ${limites.pasosMax} pasos"; return }
            if (tokens.total >= limites.tokensMax) { motivoFin = "Se llegó al tope de ${limites.tokensMax} tokens"; return }

            if (dispositivo.testerDelante()) {
                avisar(Estado.EN_PAUSA, "En pausa mientras miras el tester. Vuelve a la app revisada para seguir.")
                dispositivo.esperar(1000)
                continue
            }
            val delante = dispositivo.paqueteDelante()
            // La huella del desbloqueo y otros diálogos del sistema van en la interfaz del sistema: se espera un poco
            // antes de volver a abrir la app, para no cortarlos.
            if (delante in TRANSITORIOS && esperasTransitorias < 10) {
                esperasTransitorias++
                avisar(Estado.TRABAJANDO, "Esperando a un diálogo del sistema (¿la huella?)…")
                dispositivo.esperar(2000)
                continue
            }
            if (!Paquetes.esElElegido(delante, paquete)) {
                esperasTransitorias = 0
                if (relanzamientos >= 15) { motivoFin = "La app se salió demasiadas veces"; return }
                relanzamientos++
                ultimoResultado = "La app se salió (delante estaba ${delante ?: "otra cosa"}); el tester la volvió a abrir."
                avisar(Estado.TRABAJANDO, "Volviendo a abrir ${Paquetes.nombre(paquete)}…")
                dispositivo.abrir(paquete)
                dispositivo.esperar(2500)
                continue
            }

            esperasTransitorias = 0
            val captura = dispositivo.capturar()
            if (!Paquetes.esElElegido(captura.paquete, paquete)) continue
            paso++
            avisar(Estado.TRABAJANDO, "Paso $paso: pensando…")
            val escala = if (captura.anchoPantalla > 0) captura.anchoImagen.toDouble() / captura.anchoPantalla else 1.0
            val resumen = Resumidor.resumir(captura.arbol, captura.anchoPantalla, captura.altoPantalla, escala)
            val peticion = peticionPaso(captura, resumen)
            val respuesta = modelo.enviar(peticion)
            tokens += respuesta.tokens

            if (procesar(respuesta, resumen)) { motivoFin = "Claude terminó el recorrido"; return }
            dispositivo.esperar(1500)
        }
    }

    /** Hace lo que pide la respuesta. Devuelve true si Claude terminó. */
    internal suspend fun procesar(respuesta: Respuesta, resumen: ResumenArbol): Boolean {
        var terminar = false
        var accionHecha = false
        val notas = mutableListOf<String>()
        for (ll in respuesta.llamadas) {
            when (ll.nombre) {
                Herramientas.ANOTAR -> {
                    val h = Hallazgo(
                        paso = paso,
                        pantalla = ll.texto("pantalla").ifEmpty { pantallaActual },
                        gravedad = Gravedad.desde(ll.texto("gravedad")),
                        categoria = Categoria.desde(ll.texto("categoria")),
                        titulo = ll.texto("titulo").ifEmpty { "(sin título)" },
                        detalle = ll.texto("detalle"),
                        esperado = ll.texto("esperado"),
                        sugerencia = ll.texto("sugerencia"),
                    )
                    _hallazgos += h
                    pantallaActual = h.pantalla
                }
                Herramientas.TERMINAR -> {
                    terminar = true
                    ll.texto("motivo").takeIf { it.isNotEmpty() }?.let { notas += "Termina: $it" }
                }
                in Herramientas.NAVEGACION -> {
                    if (accionHecha) {
                        notas += "Se ignoró «${ll.nombre}»: solo se hace una acción por paso."
                        continue
                    }
                    accionHecha = true
                    pantallaActual = ll.texto("pantalla").ifEmpty { pantallaActual }
                    pantallas[pantallaActual] = (pantallas[pantallaActual] ?: 0) + 1
                    val (accion, resultado) = ejecutar(ll, resumen)
                    historial += PasoHecho(paso, pantallaActual, accion, resultado)
                    ultimoResultado = "$accion → $resultado"
                }
                else -> notas += "Herramienta desconocida «${ll.nombre}»."
            }
        }
        if (!accionHecha && !terminar) {
            val porque = if (respuesta.motivoFin == "max_tokens") " (la respuesta se cortó por max_tokens)" else ""
            historial += PasoHecho(paso, pantallaActual, "ninguna acción$porque", "sigue en la misma pantalla")
            ultimoResultado = "No mandaste ninguna acción$porque. Manda una (pulsar, desplazar o atras) o terminar."
        }
        if (notas.isNotEmpty()) ultimoResultado += " " + notas.joinToString(" ")
        avisar(Estado.TRABAJANDO, ultimoResultado)
        return terminar
    }

    private suspend fun ejecutar(ll: Llamada, resumen: ResumenArbol): Pair<String, String> {
        // Justo antes de actuar, otra vez: solo sobre el paquete elegido.
        if (!Paquetes.esElElegido(dispositivo.paqueteDelante(), paquete)) {
            return ll.nombre to "no se hizo: la app revisada ya no está delante"
        }
        return when (ll.nombre) {
            Herramientas.PULSAR -> {
                val n = ll.entero("elemento")
                val e = n?.let { resumen.elemento(it) }
                    ?: return "pulsar [${n ?: "?"}]" to "no se hizo: ese número no está en la lista"
                val accion = "pulsar [${e.numero}] «${e.etiqueta}»"
                val bloqueo = FiltroAcciones.motivoBloqueo(e)
                when {
                    e.elegido && !e.nodo.pulsable -> accion to "no hace falta: ya está elegida (Compose quita la acción de pulsar a lo elegido)"
                    bloqueo != null -> accion to "BLOQUEADO por el tester: $bloqueo"
                    dispositivo.pulsar(e) -> accion to "hecho"
                    else -> accion to "no respondió a la pulsación"
                }
            }
            Herramientas.DESPLAZAR -> {
                val dir = Direccion.desde(ll.texto("direccion")) ?: Direccion.ABAJO
                val zona = ll.entero("elemento")?.let { resumen.elemento(it) }
                val accion = "desplazar ${dir.clave}" + (zona?.let { " [${it.numero}]" } ?: "")
                accion to if (dispositivo.desplazar(dir, zona)) "hecho" else "no se pudo desplazar (puede que ya esté al final)"
            }
            else -> "atras" to if (dispositivo.atras()) "hecho" else "no se pudo"
        }
    }

    internal fun peticionPaso(captura: Captura, resumen: ResumenArbol): JsonObject {
        val texto = buildString {
            appendLine("Paso $paso de ${limites.pasosMax} como mucho. Tokens gastados: ${tokens.total} de ${limites.tokensMax}.")
            appendLine("App revisada: ${Paquetes.nombre(paquete)} ($paquete).")
            if (captura.jpegBase64 != null) {
                appendLine("Pantalla de ${captura.anchoPantalla}×${captura.altoPantalla} px; la captura va reducida a ${captura.anchoImagen}×${captura.altoImagen} y las posiciones de abajo están en píxeles de la captura.")
            } else {
                appendLine("Pantalla de ${captura.anchoPantalla}×${captura.altoPantalla} px. Sin captura: " +
                    (if (captura.protegida) "esta pantalla usa FLAG_SECURE (es adrede, no es un fallo); revísala solo por la lista de elementos."
                    else "no se pudo hacer esta vez; revisa por la lista de elementos.") +
                    " Las posiciones de abajo están en píxeles de la pantalla.")
            }
            if (captura.protegida && captura.jpegBase64 != null) {
                appendLine("Esta pantalla usa FLAG_SECURE: si la captura sale en negro, es por eso y no es un fallo.")
            }
            appendLine()
            appendLine("Resultado de lo último: $ultimoResultado")
            appendLine()
            appendLine("Elementos visibles:")
            appendLine(resumen.texto)
            appendLine()
            append(historialResumido())
        }
        val contenido = buildList {
            captura.jpegBase64?.let { add(Bloque.ImagenJpeg(it)) }
            add(Bloque.Texto(texto))
        }
        return Peticiones.mensaje(Prompts.recorrido(paquete), contenido, Herramientas.RECORRIDO, maxTokens = 16_000)
    }

    /** Lo visto, lo anotado y los últimos pasos, en poco espacio. */
    internal fun historialResumido(maxPasos: Int = 25): String = buildString {
        appendLine("Pantallas vistas (veces): " + if (pantallas.isEmpty()) "ninguna aún" else pantallas.entries.joinToString(", ") { "${it.key} (${it.value})" })
        appendLine()
        appendLine("Hallazgos ya anotados (${_hallazgos.size}):")
        if (_hallazgos.isEmpty()) appendLine("ninguno aún")
        _hallazgos.forEach { appendLine("- [${it.gravedad.clave}] ${it.pantalla}: ${it.titulo}") }
        appendLine()
        val ultimos = historial.takeLast(maxPasos)
        appendLine("Últimos pasos" + if (historial.size > maxPasos) " (de ${historial.size}):" else ":")
        if (ultimos.isEmpty()) appendLine("ninguno aún")
        ultimos.forEach { appendLine("- Paso ${it.paso} · ${it.pantalla} · ${it.accion} → ${it.resultado}") }
    }

    /** Lo que ya escribió Claude en el cierre; se conserva aunque el cierre se pare a medias. */
    private var promptDeClaude: String? = null
    private var informeDeClaude: String? = null

    /**
     * El cierre, en dos llamadas en streaming para que ninguna arrastre a la otra: primero el prompt de arreglo y
     * luego el informe. Una respuesta cortada por `max_tokens` no se da por buena: se pide otra vez, más concisa; si
     * vuelve a cortarse, se queda con una línea visible al final. Si una llamada falla o se para, queda la versión
     * local de [Informe], que siempre lleva todos los hallazgos.
     */
    suspend fun cerrar(): Resultado {
        if (_hallazgos.isEmpty() && paso == 0) return resultadoLocal()
        val material = Informe.materialFinal(paquete, paso, pantallas.keys.toList(), _hallazgos, motivoFin, historialResumido(40))
        avisar(Estado.INFORME, "Escribiendo el prompt de arreglo…")
        promptDeClaude = entrega(Prompts.promptArreglo(paquete), material)
        avisar(Estado.INFORME, "Escribiendo el informe…")
        informeDeClaude = entrega(Prompts.informe(paquete), material)
        return resultadoLocal()
    }

    /** Una entrega de texto con hasta un reintento si se corta. Null si Claude no devolvió nada. */
    private suspend fun entrega(sistema: String, material: String): String? {
        var texto = ""
        for (intento in 1..2) {
            val contenido = if (intento == 1) material else material + "\n\n" + Prompts.MAS_CONCISO
            val r = modelo.enviar(
                Peticiones.mensaje(sistema, listOf(Bloque.Texto(contenido)), emptyList(), maxTokens = MAX_TOKENS_ENTREGA, enStreaming = true),
            )
            tokens += r.tokens
            texto = r.textos.joinToString("\n\n").trim()
            val cortada = r.motivoFin == "max_tokens"
            if (!cortada && texto.isNotEmpty()) return texto
            if (intento == 2 && cortada && texto.isNotEmpty()) return texto + "\n\n" + CORTADO
        }
        return texto.ifEmpty { null }
    }

    companion object {
        /** Lo que puede quedar delante un momento sin que la app se haya salido. */
        private val TRANSITORIOS = setOf(null, "com.android.systemui", "android")

        /** Tope de cada llamada final (pensamiento incluido). Opus 5.5 admite hasta 128K de salida; esto deja margen. */
        const val MAX_TOKENS_ENTREGA = 64_000

        const val CORTADO = "(cortado: faltan hallazgos; ver informe local)"
    }

    fun resultadoLocal(): Resultado {
        val informeLocal = Informe.local(paquete, paso, pantallas.keys.toList(), _hallazgos, motivoFin, tokens)
        val promptLocal = Informe.promptLocal(_hallazgos)
        return Resultado(
            fecha = ahora(),
            paquete = paquete,
            pasos = paso,
            pantallas = pantallas.keys.toList(),
            hallazgos = hallazgos,
            informe = informeDeClaude ?: informeLocal,
            promptArreglo = promptDeClaude ?: promptLocal,
            tokens = tokens,
            motivoFin = motivoFin,
            deClaude = informeDeClaude != null && promptDeClaude != null,
            informeLocal = informeLocal,
            promptLocal = promptLocal,
        )
    }
}
