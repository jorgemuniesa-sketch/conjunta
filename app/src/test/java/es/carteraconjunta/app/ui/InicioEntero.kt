package es.carteraconjunta.app.ui

import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.core.inicio.TarjetaInicio

/**
 * Inicio con todas sus tarjetas a la vista, en el orden de fábrica, como lo tendría quien las enseña todas en
 * Personalizar. De fábrica Inicio viene corto: las pruebas que recorren todas las tarjetas lo piden así.
 */
fun AppConjunta.inicioEntero() {
    preferencias.disposicionInicio = TarjetaInicio.entries.joinToString(",") { it.id }
}
