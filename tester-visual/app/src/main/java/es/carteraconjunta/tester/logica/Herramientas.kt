package es.carteraconjunta.tester.logica

/** Las herramientas del recorrido y la de la entrega final. */
object Herramientas {
    const val PULSAR = "pulsar"
    const val DESPLAZAR = "desplazar"
    const val ATRAS = "atras"
    const val ANOTAR = "anotar"
    const val TERMINAR = "terminar"
    const val ENTREGAR = "entregar"

    val NAVEGACION = setOf(PULSAR, DESPLAZAR, ATRAS)

    private val pantalla = cadena("Nombre corto de la pantalla que se ve ahora, p. ej. «Inicio · vista Conjunta» o «Detalle de movimiento».")
    private val motivo = cadena("Para qué haces esto, en pocas palabras.")

    val RECORRIDO: List<Herramienta> = listOf(
        Herramienta(
            PULSAR,
            "Pulsa un elemento de la lista numerada de la pantalla actual para navegar o abrir un detalle. El tester bloquea " +
                "en el código los campos de texto, los interruptores y los botones que cambian algo; si lo bloquea, sigue con otra cosa.",
            esquema(
                listOf("elemento", "pantalla"),
                mapOf("elemento" to entero("Número del elemento, tal como sale entre corchetes en la lista."), "pantalla" to pantalla, "motivo" to motivo),
            ),
        ),
        Herramienta(
            DESPLAZAR,
            "Desplaza el contenido para ver más. «abajo» enseña lo que hay más abajo; «derecha», lo que hay a la derecha " +
                "(carruseles, pestañas deslizables). Sin elemento, se desplaza la zona desplazable más grande.",
            esquema(
                listOf("direccion", "pantalla"),
                mapOf(
                    "direccion" to cadena("Hacia dónde mover la vista.", listOf("abajo", "arriba", "derecha", "izquierda")),
                    "elemento" to entero("Opcional: número de la zona desplazable."),
                    "pantalla" to pantalla,
                    "motivo" to motivo,
                ),
            ),
        ),
        Herramienta(
            ATRAS,
            "Pulsa el botón Atrás del sistema para volver a la pantalla anterior o cerrar una hoja o un diálogo.",
            esquema(listOf("pantalla"), mapOf("pantalla" to pantalla, "motivo" to motivo)),
        ),
        Herramienta(
            ANOTAR,
            "Anota un hallazgo de la pantalla actual. Uno por llamada; puedes hacer varias en la misma respuesta, antes de la acción. " +
                "No repitas hallazgos ya anotados (salen en el historial).",
            esquema(
                listOf("pantalla", "gravedad", "categoria", "titulo", "detalle"),
                mapOf(
                    "pantalla" to pantalla,
                    "gravedad" to cadena(
                        "critica: impide usar algo o engaña con una cifra; alta: molesta mucho o confunde; media: se nota y resta calidad; baja: detalle o pulido.",
                        Gravedad.entries.map { it.clave },
                    ),
                    "categoria" to cadena("De qué va.", Categoria.entries.map { it.clave }),
                    "titulo" to cadena("Una línea: qué pasa."),
                    "detalle" to cadena("Qué se ve exactamente y dónde (elemento, zona, texto)."),
                    "esperado" to cadena("Qué debería verse o pasar."),
                    "sugerencia" to cadena("Cómo arreglarlo, en concreto."),
                ),
            ),
        ),
        Herramienta(
            TERMINAR,
            "Termina el recorrido cuando ya has visto todas las pantallas importantes.",
            esquema(listOf("motivo"), mapOf("motivo" to cadena("Por qué terminas y qué ha quedado sin ver, si algo."))),
        ),
    )

    val FINAL: List<Herramienta> = listOf(
        Herramienta(
            ENTREGAR,
            "Entrega el resultado final de la revisión: el informe para la persona y el prompt de arreglo para Claude Code.",
            esquema(
                listOf("informe", "prompt_arreglo"),
                mapOf(
                    "informe" to cadena("El informe legible de la revisión, en español, ordenado por gravedad. Texto plano con títulos sencillos."),
                    "prompt_arreglo" to cadena("El prompt de arreglo planificado, en español, listo para pegar en Claude Code."),
                ),
            ),
        ),
    )
}
