package es.carteraconjunta.app.ui.graficos

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import es.carteraconjunta.app.AppConjunta

/**
 * La clave de cada gráfica cuyo periodo se recuerda en este móvil ([es.carteraconjunta.app.datos.Preferencias.periodo]).
 * Una gráfica que sale en dos sitios (Cómo va la bolsa, en Inicio y en Cartera) es la misma y tiene una sola.
 */
object Graficas {
    /** La evolución de Inicio (patrimonio o cartera). */
    const val INICIO = "inicio"

    /** «Aportado y valor», en Cartera. */
    const val CARTERA = "cartera"

    /** El precio de un ETF: el mismo periodo para todos. */
    const val ETF = "etf"

    /** La evolución del patrimonio, en su pantalla. */
    const val PATRIMONIO = "patrimonio"

    /** Cómo va la bolsa. */
    const val MERCADO = "mercado"

    /** El plazo de «¿Y si seguimos así?». */
    const val PROYECCION = "proyeccion"

    /** El periodo de la cuenta conjunta (este mes, este año, 12 meses). */
    const val CUENTA_CONJUNTA = "cuenta_conjunta"
}

/**
 * El periodo de una gráfica que se recuerda en este móvil: el último que se eligió en ella, o [porDefecto] si nunca se
 * ha cambiado (o lo guardado ya no es ninguna de las [opciones]). Devuelve el periodo y cómo elegir otro, que queda
 * guardado al momento. No viaja al otro móvil. Sin [grafica] (o fuera de la app, en una vista previa) solo se recuerda
 * mientras la pantalla sigue viva, como antes.
 */
@Composable
fun <T : Any> recordarPeriodo(grafica: String?, opciones: List<T>, porDefecto: T, id: (T) -> String = { it.toString() }): Pair<T, (T) -> Unit> {
    val preferencias = (LocalContext.current.applicationContext as? AppConjunta)?.preferencias?.takeIf { grafica != null }
    if (preferencias == null || grafica == null) {
        var idElegido by rememberSaveable { mutableStateOf<String?>(null) }
        val elegido = idElegido?.let { g -> opciones.firstOrNull { id(it) == g } } ?: porDefecto
        return elegido to { nuevo: T -> idElegido = id(nuevo) }
    }
    var guardado by remember(grafica) { mutableStateOf(preferencias.periodo(grafica)) }
    val elegido = guardado?.let { g -> opciones.firstOrNull { id(it) == g } } ?: porDefecto
    return elegido to { nuevo: T ->
        val texto = id(nuevo)
        guardado = texto
        preferencias.guardarPeriodo(grafica, texto)
    }
}
