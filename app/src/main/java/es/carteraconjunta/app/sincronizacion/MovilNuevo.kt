package es.carteraconjunta.app.sincronizacion

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.componentes.PantallaInterior
import es.carteraconjunta.core.Persona
import kotlinx.coroutines.runBlocking
import java.text.Normalizer
import java.util.Locale

/**
 * Estrenar móvil: uno sin cuentas ni movimientos que se empareja con otro que ya lleva la app en marcha.
 *
 * Todo lo que se sincroniza lo gana lo más reciente, y en un móvil recién estrenado lo más reciente es lo que se acaba de
 * escribir para poder empezar: los nombres (quizá en otro orden, y entonces las cuentas de uno saldrían a nombre del otro) y
 * las claves que se probara a importar o a borrar. Por eso, al emparejarse, lo suyo cede ([ceder]) y, cuando ha llegado lo
 * del otro, se queda con sus nombres y comprueba de quién es este móvil ([acoger]).
 *
 * Los dos métodos leen y escriben la base de datos y el almacén de claves: desde un hilo de fondo.
 */
internal object MovilNuevo {

    /** Recién emparejado y antes de pasar nada. En un móvil con datos no hace nada. */
    fun ceder(app: AppConjunta) = runBlocking {
        if (!app.db.personas().movilVacio()) return@runBlocking
        app.db.personas().ceder()
        app.secretos.ceder()
        EstadoSincronizacion(app).esperandoLoDelOtro = true
    }

    /**
     * Antes de cada sincronización. Si este móvil se emparejó recién estrenado y aún no ha llegado nada del otro (se cortó a
     * medias), lo que se haya escrito desde entonces para poder empezar cede igual: si no, los nombres puestos en otro
     * orden cambiarían de dueño las cuentas del otro móvil. Las claves solo ceden mientras siga sin cuentas: con un banco
     * conectado aquí, su permiso es el más nuevo.
     */
    fun seguirCediendo(app: AppConjunta) = runBlocking {
        if (!EstadoSincronizacion(app).esperandoLoDelOtro) return@runBlocking
        app.db.personas().ceder()
        if (app.db.personas().movilVacio()) app.secretos.ceder()
    }

    /**
     * Tras una sincronización que ha ido bien: los nombres son los mismos en los dos móviles. Si este estaba recién
     * estrenado, además, se mira de quién es: quien dijo serlo al empezar, buscado por su nombre entre los que han llegado;
     * si no se le encuentra (o no se había dicho nada), se pregunta.
     */
    fun acoger(app: AppConjunta) = runBlocking {
        val nombres = app.db.personas().leer()
            .mapNotNull { f -> Persona.entries.firstOrNull { it.id == f.id }?.let { it to f.name } }
            .filter { it.second.isNotBlank() }
            .toMap()
        // El otro tampoco ha empezado: aún no hay nombres que acoger. Se mira en la siguiente.
        if (nombres.size < Persona.entries.size) return@runBlocking
        val preferencias = app.preferencias
        val estado = EstadoSincronizacion(app)
        if (estado.esperandoLoDelOtro) {
            val yo = preferencias.yo
            val soy = yo?.let { quien(preferencias.nombre(it), nombres) }
            // Primero se guarda lo que haya que preguntar: si la app se cierra aquí, al abrirla se pregunta igual.
            when {
                soy == null -> preferencias.preguntarQuien()
                soy != yo -> preferencias.elegirQuien(soy)
            }
            estado.esperandoLoDelOtro = false
        }
        for ((persona, nombre) in nombres) {
            if (preferencias.nombre(persona) != nombre) preferencias.guardarNombre(persona, nombre)
        }
    }

    /** Quién de [nombres] se llama [miNombre], sin mirar mayúsculas, acentos ni espacios; null si nadie o los dos. */
    fun quien(miNombre: String, nombres: Map<Persona, String>): Persona? =
        nombres.filterValues { normal(it) == normal(miNombre) }.keys.singleOrNull()

    private fun normal(nombre: String): String =
        Normalizer.normalize(nombre.trim(), Normalizer.Form.NFD).replace(ACENTOS, "").lowercase(Locale.ROOT)

    private val ACENTOS = Regex("\\p{Mn}+")
}

/**
 * Al estrenar un móvil, emparejarlo antes de escribir nada. Cuando llega todo, la app pasa sola a preguntar de quién es
 * este móvil ([es.carteraconjunta.app.datos.Preferencias.faltaQuien]).
 */
@Composable
internal fun PantallaTraerDelOtro(app: AppConjunta, alVolver: () -> Unit) {
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { relleno ->
        PantallaInterior(
            stringResource(R.string.sinc_traer_volver),
            {
                app.nearby.cancelar()
                alVolver()
            },
            Modifier.padding(relleno),
            titulo = stringResource(R.string.sinc_traer_titulo),
        ) {
            PantallaSincronizacion(app, soloEmparejar = true)
        }
    }
}
