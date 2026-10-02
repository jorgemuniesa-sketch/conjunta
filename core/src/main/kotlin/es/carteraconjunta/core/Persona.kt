package es.carteraconjunta.core

/** Las dos personas de la app. El identificador se guarda tal cual (p1, p2) y no se cambia. */
enum class Persona(val id: String) {
    P1("p1"),
    P2("p2");

    val otra: Persona get() = if (this == P1) P2 else P1

    companion object {
        fun deId(id: String): Persona = entries.firstOrNull { it.id == id }
            ?: throw IllegalArgumentException("Persona desconocida: $id")
    }
}
