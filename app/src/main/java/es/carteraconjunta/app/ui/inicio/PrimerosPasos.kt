package es.carteraconjunta.app.ui.inicio

/*
 * Los primeros pasos para dejar la app en marcha. Sin Android ni Compose, para probarlo con JUnit; cómo se pintan está
 * en `TarjetaPrimerosPasos.kt`.
 */

/** Cada paso, en el orden en que conviene darlo. */
enum class Paso {
    /** Tener en este móvil una clave de Enable Banking: importada aquí o recibida del otro móvil al emparejar. */
    CLAVE,

    /** Tener al menos una cuenta de banco conectada. */
    BANCO,

    /** Tener algún ETF dado de alta en Cartera. */
    CARTERA,

    /** Estar emparejado con el otro móvil. */
    EMPAREJAR,

    /** Tener activados los avisos. */
    AVISOS,
}

/** Qué pasos están ya [hechos] en este móvil. */
data class PrimerosPasos(val hechos: Set<Paso>) {

    val total: Int get() = Paso.entries.size

    /** true si no queda ninguno: entonces la tarjeta de Inicio y la fila de Ajustes desaparecen. */
    val completos: Boolean get() = hechos.containsAll(Paso.entries)

    fun hecho(paso: Paso): Boolean = paso in hechos

    /** El primero que queda por dar, o null si están todos. */
    val siguiente: Paso? get() = Paso.entries.firstOrNull { it !in hechos }

    companion object {
        /** Los pasos hechos según cómo está el móvil ahora. */
        fun de(conClave: Boolean, conBanco: Boolean, conCartera: Boolean, emparejado: Boolean, conAvisos: Boolean) = PrimerosPasos(
            buildSet {
                if (conClave) add(Paso.CLAVE)
                if (conBanco) add(Paso.BANCO)
                if (conCartera) add(Paso.CARTERA)
                if (emparejado) add(Paso.EMPAREJAR)
                if (conAvisos) add(Paso.AVISOS)
            },
        )
    }
}
