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
import es.carteraconjunta.core.inversiones.ExtractoTradeRepublic
import es.carteraconjunta.core.pdf.LectorPdf
import es.carteraconjunta.core.pdf.PdfIlegible
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Importar lo que da Trade Republic, el extracto de cuenta en PDF o el CSV, desde cualquier sitio de la app (ver *CSV de
 * Trade Republic* y *Extracto en PDF* en docs/PLAN.md): el botón de Cartera > Gestión, el de Movimientos > Por revisar o
 * «Compartir» desde otra app. Los tres dejan aquí lo que piden y las preguntas (de quién es, qué cambia) salen encima de lo
 * que se esté viendo.
 */

/** Un archivo y lo que lleva; sin [datos] si no se ha podido leer o es demasiado grande. No sale de la memoria del móvil. */
internal class ArchivoElegido(val nombre: String, val datos: ByteArray?) {
    val esPdf: Boolean get() = datos != null && LectorPdf.loParece(datos)
    val texto: String? get() = datos?.toString(Charsets.UTF_8)
}

/** Lo que se quiere importar. */
internal sealed interface PeticionCsv {
    /** Unos archivos que se eligen después de decir de quién son. */
    data object Elegir : PeticionCsv

    /** Los que ya han llegado con «Compartir». */
    class Recibido(val archivos: List<ArchivoElegido>) : PeticionCsv
}

/** Lo pedido y si se está importando algo, para toda la app. */
internal class ImportacionCsv {
    val peticion = MutableStateFlow<PeticionCsv?>(null)
    val enMarcha = MutableStateFlow(false)
}

internal val AppConjunta.importacionCsv: ImportacionCsv
    get() = servicio("cartera.csv.peticion") { ImportacionCsv() }

/** Empieza a importar un extracto: pregunta de quién es y después abre el selector de archivos. */
fun AppConjunta.pedirCsv() {
    if (!importacionCsv.enMarcha.value) importacionCsv.peticion.value = PeticionCsv.Elegir
}

/**
 * Las preguntas de la importación, encima de la pantalla que haya debajo: de quién es el archivo, qué cambia y cómo ha ido.
 * No guarda nada hasta que se dice de quién es y, si es un CSV que cambia las participaciones de algún ETF, hasta que se
 * confirma. Con varios archivos sale un solo resumen al final.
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

    val seguir = { tanda: suspend () -> Tanda ->
        app.importacionCsv.enMarcha.value = true
        alcance.launch {
            try {
                when (val paso = procesar(app, tanda())) {
                    is Paso.Hecho -> aviso = paso.texto
                    is Paso.Pregunta -> porConfirmar = paso.porConfirmar
                }
            } finally {
                app.importacionCsv.enMarcha.value = false
            }
        }
    }
    val selector = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val de = persona
        if (uris.isNotEmpty() && de != null) seguir { Tanda(de, leerArchivos(contexto, uris)) }
    }

    peticion?.let { pedido ->
        val cerrar = { app.importacionCsv.peticion.value = null }
        DialogoPersonaCsv(nombre, alCerrar = cerrar) { p ->
            cerrar()
            persona = p
            when (pedido) {
                PeticionCsv.Elegir -> selector.launch(TIPOS_EXTRACTO)
                is PeticionCsv.Recibido -> seguir { Tanda(p, pedido.archivos) }
            }
        }
    }

    porConfirmar?.let { listo ->
        val contestar = { soloConceptos: Boolean? ->
            porConfirmar = null
            // Con «Cancelar» este archivo se deja y se sigue con los demás.
            seguir { if (soloConceptos == null) listo.tanda else listo.tanda.con(guardarCsv(app, listo.preparada, soloConceptos)) }
        }
        DialogoConfirmarCsv(
            listo.preparada.propuesta,
            nombre,
            { isin -> listo.nombres[isin] ?: isin.orEmpty() },
            alCerrar = { contestar(null) },
            alSoloConceptos = { contestar(true) },
            alConfirmar = { contestar(false) },
        )
    }

    aviso?.let { DialogoResultado(it) { aviso = null } }
}

/** Lo que queda por importar de una persona y lo que se dirá al final de lo ya importado. */
private class Tanda(val persona: Persona, val quedan: List<ArchivoElegido>, val textos: List<String> = emptyList()) {
    fun con(texto: String, quedan: List<ArchivoElegido> = this.quedan) = Tanda(persona, quedan, textos + texto)
}

/** Un CSV leído que espera a que se confirme lo que hará, con los nombres de los ETF, y lo que viene detrás. */
private class PorConfirmar(val preparada: ImportadorCsv.Preparada, val nombres: Map<String, String>, val tanda: Tanda)

/** Hasta dónde se llega sin preguntar: el final, con lo que hay que decir (nada si se canceló), o una pregunta. */
private sealed interface Paso {
    class Hecho(val texto: String?) : Paso
    class Pregunta(val porConfirmar: PorConfirmar) : Paso
}

/** Importa los archivos de la [tanda]: los PDF todos a la vez y después cada CSV, hasta que uno cambie algún ETF. */
private suspend fun procesar(app: AppConjunta, tanda: Tanda): Paso {
    val (pdf, otros) = tanda.quedan.partition { it.esPdf }
    var t = if (pdf.isEmpty()) tanda else tanda.con(importarExtractos(app, pdf, tanda.persona), otros)
    while (t.quedan.isNotEmpty()) {
        val archivo = t.quedan.first()
        val despues = t.quedan.drop(1)
        t = when (val leido = prepararCsv(app, archivo.nombre, withContext(Dispatchers.Default) { archivo.texto }, t.persona)) {
            is LecturaCsv.Aviso -> t.con(leido.texto, despues)
            // Si cambia las participaciones de algún ETF, primero se enseña qué y se pregunta; si no, se importa.
            is LecturaCsv.Lista -> if (leido.preparada.propuesta.lineas.isNotEmpty()) {
                val nombres = app.db.cartera().fondos().associate { it.isin to it.name }
                return Paso.Pregunta(PorConfirmar(leido.preparada, nombres, Tanda(t.persona, despues, t.textos)))
            } else {
                t.con(guardarCsv(app, leido.preparada, soloConceptos = false), despues)
            }
        }
    }
    return Paso.Hecho(t.textos.joinToString("\n\n").ifEmpty { null })
}

/** Lo leído de un CSV: un texto para el usuario (un error, o los datos de partida ya importados) o lo que haría. */
private sealed interface LecturaCsv {
    data class Aviso(val texto: String) : LecturaCsv
    class Lista(val preparada: ImportadorCsv.Preparada) : LecturaCsv
}

/** Los archivos elegidos o compartidos, con lo que llevan. */
internal suspend fun leerArchivos(contexto: Context, uris: List<Uri>): List<ArchivoElegido> =
    withContext(Dispatchers.IO) { uris.distinct().take(ImportadorCsv.MAX_ARCHIVOS).map { leerArchivo(contexto, it) } }

/**
 * Importa los extractos en PDF, todos juntos: los que valen se guardan y los que no dicen por qué. No preguntan nada porque
 * no cambian ningún ETF. Ningún motivo lleva nada de lo que dice el archivo.
 */
private suspend fun importarExtractos(app: AppConjunta, archivos: List<ArchivoElegido>, persona: Persona): String {
    val errores = mutableListOf<String>()
    val leidos = withContext(Dispatchers.Default) {
        archivos.mapNotNull { a ->
            fun mal(motivo: String) = null.also { errores += app.getString(R.string.cartera_pdf_error, a.nombre, motivo) }
            try {
                ImportadorCsv.Extracto(a.nombre, ExtractoTradeRepublic.leer(LectorPdf.leer(a.datos!!), persona))
            } catch (e: PdfIlegible) {
                mal(app.getString(motivoDelPdf(e.motivo)))
            } catch (e: NumberFormatException) {
                // Su mensaje lleva la cifra que no entiende.
                mal(e.javaClass.simpleName)
            } catch (e: IllegalArgumentException) {
                // Los mensajes del lector del extracto no llevan datos de las filas.
                mal(e.message.orEmpty())
            } catch (e: RuntimeException) {
                mal(e.javaClass.simpleName)
            }
        }
    }
    val hecho = if (leidos.isEmpty()) null else try {
        val resumen = withContext(Dispatchers.IO) { app.importadorCsv.guardarExtractos(persona, leidos) }
        app.ambito.launch { app.alCambiarMovimientos() }
        textoDelResumen(app, resumen, app.resources.getQuantityString(R.plurals.cartera_pdf_hecho, leidos.size, leidos.size))
    } catch (e: RuntimeException) {
        app.getString(R.string.cartera_csv_error, e.javaClass.simpleName)
    }
    return (listOfNotNull(hecho) + errores).joinToString("\n\n")
}

private fun motivoDelPdf(motivo: PdfIlegible.Motivo): Int = when (motivo) {
    PdfIlegible.Motivo.CON_CONTRASENA -> R.string.cartera_pdf_con_contrasena
    PdfIlegible.Motivo.SIN_TEXTO, PdfIlegible.Motivo.NO_ES_PDF -> R.string.cartera_pdf_sin_texto
    PdfIlegible.Motivo.DEMASIADO_GRANDE -> R.string.cartera_pdf_grande
}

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
internal fun textoDelResumen(app: Context, r: ResumenImportacion, titulo: String = app.getString(R.string.cartera_csv_hecho)): String {
    val textos = app.resources
    val movimientos = if (r.movimientosCompletados == 0) {
        app.getString(R.string.cartera_csv_sin_completar)
    } else {
        textos.getQuantityString(R.plurals.cartera_csv_completados, r.movimientosCompletados, r.movimientosCompletados)
    }
    return listOfNotNull(
        titulo + "\n",
        movimientos,
        textos.getQuantityString(R.plurals.cartera_csv_quedan, r.sinConcepto, r.sinConcepto).takeIf { r.sinConcepto > 0 },
        textos.getQuantityString(R.plurals.cartera_csv_etf, r.etf, r.etf).takeIf { r.etf > 0 },
        "\n" + app.getString(R.string.cartera_csv_filas, r.nuevas, r.repetidas),
        textos.getQuantityString(R.plurals.cartera_csv_ignoradas, r.ignoradas, r.ignoradas).takeIf { r.ignoradas > 0 },
        r.cuadra?.let { app.getString(if (it) R.string.cartera_pdf_cuadra else R.string.cartera_pdf_no_cuadra) },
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
