package es.carteraconjunta.app.cartera

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.cartera.DatosDePartida
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Importar el CSV de Trade Republic desde cualquier sitio de la app (ver *CSV de Trade Republic* en docs/PLAN.md): el botón
 * de Cartera > Gestión, el de Movimientos > Por revisar o «Compartir» en la propia app de Trade Republic. Los tres dejan
 * aquí lo que piden y las preguntas (de quién es, qué cambia) salen encima de lo que se esté viendo.
 */

/** Lo que se quiere importar. */
internal sealed interface PeticionCsv {
    /** Un archivo que se elige después de decir de quién es. */
    data object Elegir : PeticionCsv

    /** Uno que ya ha llegado con «Compartir»; con [texto] null no se ha podido leer. No sale de la memoria del móvil. */
    class Recibido(val nombre: String, val texto: String?) : PeticionCsv
}

/** Lo pedido y si se está importando algo, para toda la app. */
internal class ImportacionCsv {
    val peticion = MutableStateFlow<PeticionCsv?>(null)
    val enMarcha = MutableStateFlow(false)
}

internal val AppConjunta.importacionCsv: ImportacionCsv
    get() = servicio("cartera.csv.peticion") { ImportacionCsv() }

/** Empieza a importar un CSV: pregunta de quién es y después abre el selector de archivos. */
fun AppConjunta.pedirCsv() {
    if (!importacionCsv.enMarcha.value) importacionCsv.peticion.value = PeticionCsv.Elegir
}

/**
 * Las preguntas de la importación, encima de la pantalla que haya debajo: de quién es el CSV, qué cambia y cómo ha ido. No
 * guarda nada hasta que se dice de quién es y, si cambia las participaciones de algún ETF, hasta que se confirma.
 */
@Composable
internal fun ImportarCsv(app: AppConjunta) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    val nombre = { p: Persona -> app.preferencias.nombre(p) }
    val peticion by app.importacionCsv.peticion.collectAsStateWithLifecycle()
    // Lo que rodea al selector de archivos se conserva aunque Android vuelva a crear la pantalla mientras está encima.
    var persona by rememberSaveable { mutableStateOf<Persona?>(null) }
    var aviso by rememberSaveable { mutableStateOf<String?>(null) }
    var porConfirmar by remember { mutableStateOf<PorConfirmar?>(null) }

    val importar = { de: Persona, leer: suspend () -> Pair<String, String?> ->
        app.importacionCsv.enMarcha.value = true
        alcance.launch {
            try {
                val (archivo, texto) = leer()
                when (val leido = prepararCsv(app, archivo, texto, de)) {
                    is LecturaCsv.Aviso -> aviso = leido.texto
                    // Si cambia las participaciones de algún ETF, primero se enseña qué y se pregunta; si no, se importa.
                    is LecturaCsv.Lista -> if (leido.preparada.propuesta.lineas.isNotEmpty()) {
                        porConfirmar = PorConfirmar(leido.preparada, app.db.cartera().fondos().associate { it.isin to it.name })
                    } else {
                        aviso = guardarCsv(app, leido.preparada, soloConceptos = false)
                    }
                }
            } finally {
                app.importacionCsv.enMarcha.value = false
            }
        }
    }
    val selector = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val de = persona
        if (uri != null && de != null) importar(de) { leerCsv(contexto, uri) }
    }

    peticion?.let { pedido ->
        val cerrar = { app.importacionCsv.peticion.value = null }
        DialogoPersonaCsv(nombre, alCerrar = cerrar) { p ->
            cerrar()
            persona = p
            when (pedido) {
                PeticionCsv.Elegir -> selector.launch(TIPOS_CSV)
                is PeticionCsv.Recibido -> importar(p) { pedido.nombre to pedido.texto }
            }
        }
    }

    porConfirmar?.let { listo ->
        val guardar = { soloConceptos: Boolean ->
            porConfirmar = null
            app.importacionCsv.enMarcha.value = true
            alcance.launch {
                try {
                    aviso = guardarCsv(app, listo.preparada, soloConceptos)
                } finally {
                    app.importacionCsv.enMarcha.value = false
                }
            }
        }
        DialogoConfirmarCsv(
            listo.preparada.propuesta,
            nombre,
            { isin -> listo.nombres[isin] ?: isin.orEmpty() },
            alCerrar = { porConfirmar = null },
            alSoloConceptos = { guardar(true) },
            alConfirmar = { guardar(false) },
        )
    }

    aviso?.let { DialogoResultado(it) { aviso = null } }
}

/** Un CSV leído que espera a que se confirme lo que hará, con los nombres de los ETF. */
private class PorConfirmar(val preparada: ImportadorCsv.Preparada, val nombres: Map<String, String>)

/** Lo leído de un CSV: un texto para el usuario (un error, o los datos de partida ya importados) o lo que haría. */
private sealed interface LecturaCsv {
    data class Aviso(val texto: String) : LecturaCsv
    class Lista(val preparada: ImportadorCsv.Preparada) : LecturaCsv
}

/** El nombre y el texto del archivo elegido; el texto, null si no se puede leer o es demasiado grande. */
internal suspend fun leerCsv(contexto: Context, uri: Uri): Pair<String, String?> =
    withContext(Dispatchers.IO) { leerArchivo(contexto, uri) } ?: ("" to null)

/** Prepara lo que haría el CSV, sin guardar nada. El motivo de un error nunca lleva datos de las filas. */
private suspend fun prepararCsv(app: AppConjunta, archivo: String, texto: String?, persona: Persona): LecturaCsv {
    if (texto == null) return LecturaCsv.Aviso(app.getString(R.string.cartera_csv_ilegible))
    // El archivo de datos de partida también vale aquí: es el botón que cualquiera prueba primero con un CSV.
    if (DatosDePartida.loParece(texto)) return LecturaCsv.Aviso(importarPartida(app, texto, persona))
    return try {
        LecturaCsv.Lista(withContext(Dispatchers.IO) { app.importadorCsv.preparar(texto, persona, archivo) })
    } catch (e: IllegalArgumentException) {
        // Los mensajes del lector del CSV no llevan datos de las filas.
        LecturaCsv.Aviso(app.getString(R.string.cartera_csv_error, e.message.orEmpty()))
    } catch (e: RuntimeException) {
        // Cualquier otro fallo: solo el tipo, por si su mensaje llevara datos.
        LecturaCsv.Aviso(app.getString(R.string.cartera_csv_error, e.javaClass.simpleName))
    }
}

/** Guarda el CSV ya confirmado y recalcula categorías y compras. Devuelve el resumen para el usuario. */
private suspend fun guardarCsv(app: AppConjunta, preparada: ImportadorCsv.Preparada, soloConceptos: Boolean): String {
    val resumen = try {
        withContext(Dispatchers.IO) { app.importadorCsv.guardar(preparada, soloConceptos) }
    } catch (e: RuntimeException) {
        return app.getString(R.string.cartera_csv_error, e.javaClass.simpleName)
    }
    app.ambito.launch { app.alCambiarMovimientos() }
    return textoDelResumen(app, resumen)
}

/** Cómo ha ido: primero los movimientos que ya dicen de qué son y los ETF que cambian; después, las filas. */
internal fun textoDelResumen(app: Context, r: ResumenImportacion): String {
    val textos = app.resources
    val movimientos = if (r.movimientosCompletados == 0) {
        app.getString(R.string.cartera_csv_sin_completar)
    } else {
        textos.getQuantityString(R.plurals.cartera_csv_completados, r.movimientosCompletados, r.movimientosCompletados)
    }
    return listOfNotNull(
        app.getString(R.string.cartera_csv_hecho) + "\n",
        movimientos,
        textos.getQuantityString(R.plurals.cartera_csv_quedan, r.sinConcepto, r.sinConcepto).takeIf { r.sinConcepto > 0 },
        textos.getQuantityString(R.plurals.cartera_csv_etf, r.etf, r.etf).takeIf { r.etf > 0 },
        "\n" + app.getString(R.string.cartera_csv_filas, r.nuevas, r.repetidas),
        textos.getQuantityString(R.plurals.cartera_csv_ignoradas, r.ignoradas, r.ignoradas).takeIf { r.ignoradas > 0 },
        r.asOf?.let { app.getString(R.string.cartera_csv_ultima, Fechas.corta(it)) },
    ).joinToString("\n")
}

/**
 * Importa unos datos de partida que llegan por el botón del CSV. «yo» es la persona elegida para el CSV. Devuelve el
 * texto para el usuario: lo importado o qué líneas no valen (los motivos no llevan los datos de la línea).
 */
private suspend fun importarPartida(app: AppConjunta, texto: String, persona: Persona): String {
    val conocidos = app.db.cartera().fondos().mapTo(HashSet()) { it.isin }
    return when (val lectura = DatosDePartida.leer(texto, persona, conocidos)) {
        is DatosDePartida.Lectura.Valida -> {
            guardarPartida(app, lectura.datos)
            app.getString(R.string.cartera_partida_importado, loQueTrae(app.resources, lectura.datos))
        }
        is DatosDePartida.Lectura.Errores -> app.getString(R.string.cartera_partida_importar_error) + "\n\n" +
            lectura.porLinea.take(MAXIMO_ERRORES).joinToString("\n") { (linea, motivo) ->
                if (linea > 0) app.getString(R.string.cartera_partida_importar_linea, linea, motivo) else motivo
            }
    }
}

/** Guarda los datos ya validados (los ETF, la partida y los planes) y recalcula. */
internal suspend fun guardarPartida(app: AppConjunta, datos: DatosDePartida.Leidos) {
    app.cartera.importar(datos)
    app.alCambiarMovimientos()
}

private const val MAXIMO_ERRORES = 6
