package es.carteraconjunta.tester.logica

/**
 * Textos que se arman en el móvil sin llamar a la API: lo que se manda en la última llamada y el informe y el prompt
 * de reserva, por si esa llamada falla o se para (así lo hallado nunca se pierde).
 */
object Informe {

    private fun ordenados(h: List<Hallazgo>) = h.sortedWith(compareBy({ it.gravedad.ordinal }, { it.pantalla }))

    private fun StringBuilder.hallazgo(h: Hallazgo, prefijo: String) {
        appendLine("$prefijo${h.titulo} — ${h.pantalla} · ${h.categoria.nombre}")
        if (h.detalle.isNotEmpty()) appendLine("  Qué se ve: ${h.detalle}")
        if (h.esperado.isNotEmpty()) appendLine("  Qué se espera: ${h.esperado}")
        if (h.sugerencia.isNotEmpty()) appendLine("  Sugerencia: ${h.sugerencia}")
    }

    /** Todo lo que necesita Claude para escribir el informe y el prompt de arreglo. */
    fun materialFinal(
        paquete: String,
        pasos: Int,
        pantallas: List<String>,
        hallazgos: List<Hallazgo>,
        motivoFin: String,
        historial: String,
    ): String = buildString {
        appendLine("Revisión de ${Paquetes.nombre(paquete)} ($paquete): $pasos pasos. Cómo acabó: $motivoFin.")
        appendLine("Pantallas visitadas: ${pantallas.joinToString(", ").ifEmpty { "ninguna" }}.")
        appendLine()
        appendLine("Hallazgos anotados durante el recorrido (${hallazgos.size}), en bruto:")
        ordenados(hallazgos).forEachIndexed { i, h ->
            hallazgo(h, "${i + 1}. [${h.gravedad.nombre}] ")
        }
        appendLine()
        appendLine("Historial resumido:")
        append(historial.trimEnd())
    }

    /** El informe de reserva: los hallazgos tal cual, por gravedad. */
    fun local(
        paquete: String,
        pasos: Int,
        pantallas: List<String>,
        hallazgos: List<Hallazgo>,
        motivoFin: String,
        tokens: Tokens,
    ): String = buildString {
        appendLine("Revisión de ${Paquetes.nombre(paquete)}")
        appendLine("$pasos pasos · ${hallazgos.size} hallazgos · ${tokens.total} tokens. Cómo acabó: $motivoFin.")
        if (pantallas.isNotEmpty()) appendLine("Pantallas vistas: ${pantallas.joinToString(", ")}.")
        if (hallazgos.isEmpty()) {
            appendLine()
            appendLine("No se anotó ningún hallazgo.")
        }
        Gravedad.entries.forEach { g ->
            val deEsta = ordenados(hallazgos).filter { it.gravedad == g }
            if (deEsta.isEmpty()) return@forEach
            appendLine()
            appendLine("${g.nombre} (${deEsta.size})")
            deEsta.forEach { hallazgo(it, "- ") }
        }
        appendLine()
        append("(Informe armado en el móvil con todo lo anotado.)")
    }

    /** El prompt de arreglo de reserva, con la misma forma que el que escribe Claude. */
    fun promptLocal(hallazgos: List<Hallazgo>): String = buildString {
        appendLine("Contexto: una revisión visual automática de «Cartera conjunta» (capturas y árbol de accesibilidad, en un Nothing con Android 16, con el tema que tuviera el móvil) ha dejado los hallazgos de abajo. Quiero que los arregles por fases.")
        appendLine()
        appendLine("Normas:")
        appendLine("- Respeta docs/DISENO.md («Pino y salvia») y CLAUDE.md: cada cambio en su módulo, textos en strings_<módulo>.xml, pruebas y capturas (CAPTURAS=1) para comprobar lo visual.")
        appendLine("- Antes de tocar nada, comprueba cada hallazgo en el código: alguno puede ser una mala lectura de la captura. Si no se reproduce, dilo y sáltalo.")
        appendLine("- Lo opinable (diseño, textos visibles, lo que ven o hacen los usuarios) propónmelo y pregúntame antes de hacerlo.")
        val fases = listOf(
            "Fase 1: lo crítico y lo alto" to setOf(Gravedad.CRITICA, Gravedad.ALTA),
            "Fase 2: lo medio" to setOf(Gravedad.MEDIA),
            "Fase 3: pulido" to setOf(Gravedad.BAJA),
        )
        val grupos = agrupar(hallazgos)
        var n = 0
        fases.forEach { (titulo, gravedades) ->
            val deEsta = grupos.filter { it.gravedad in gravedades }
            if (deEsta.isEmpty()) return@forEach
            appendLine()
            appendLine(titulo)
            deEsta.forEach { g ->
                n++
                val veces = if (g.hallazgos.size > 1) " (${g.hallazgos.size} veces)" else ""
                appendLine("A$n. [${g.gravedad.nombre} · ${g.categoria.nombre}] ${g.titulo}$veces")
                appendLine("   Pantallas: ${g.pantallas.joinToString(", ")}")
                g.detalle.takeIf { it.isNotEmpty() }?.let { appendLine("   Qué se ve: $it") }
                appendLine("   Qué se espera: ${g.esperado.ifEmpty { "(por definir)" }}")
                appendLine("   Hecho cuando: la captura de esas pantallas, en claro y en oscuro, lo muestra arreglado y hay prueba si aplica.")
                if (g.categoria == Categoria.MEJORAS || g.categoria == Categoria.TEXTOS) appendLine("   (opinable: proponer antes)")
            }
        }
        if (n == 0) {
            appendLine()
            appendLine("No hubo hallazgos.")
        }
    }

    /** Hallazgos del mismo tipo (misma categoría y mismo título) juntos, con todas sus pantallas. */
    data class Grupo(
        val gravedad: Gravedad,
        val categoria: Categoria,
        val titulo: String,
        val pantallas: List<String>,
        val detalle: String,
        val esperado: String,
        val hallazgos: List<Hallazgo>,
    )

    fun agrupar(hallazgos: List<Hallazgo>): List<Grupo> =
        hallazgos.groupBy { it.categoria to FiltroAcciones.normalizar(it.titulo) }.values.map { hs ->
            Grupo(
                gravedad = hs.minOf { it.gravedad },
                categoria = hs.first().categoria,
                titulo = hs.first().titulo,
                pantallas = hs.map { it.pantalla }.distinct(),
                detalle = hs.firstOrNull { it.detalle.isNotEmpty() }?.detalle.orEmpty(),
                esperado = hs.firstOrNull { it.esperado.isNotEmpty() }?.esperado
                    ?: hs.firstOrNull { it.sugerencia.isNotEmpty() }?.sugerencia.orEmpty(),
                hallazgos = hs,
            )
        }.sortedWith(compareBy({ it.gravedad.ordinal }, { it.pantallas.first() }))
}
