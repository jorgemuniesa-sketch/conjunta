package es.carteraconjunta.app

import android.app.Application
import es.carteraconjunta.app.datos.Preferencias
import es.carteraconjunta.app.datos.RepositorioCartera
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.seguridad.AlmacenAndroid
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.seguridad.PoliticaBloqueo
import es.carteraconjunta.core.seguridad.Secretos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

class AppConjunta : Application() {

    val preferencias by lazy { Preferencias(this) }
    val secretos by lazy { Secretos(AlmacenAndroid.crear(this)) { hoyMadrid() } }
    val db by lazy { BaseDatos.crear(this) }
    val cartera by lazy { RepositorioCartera(db, { preferencias.origen }, System::currentTimeMillis) }

    /** Trabajo que debe terminar aunque se cierre la pantalla que lo lanzó. */
    val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Vive con el proceso: si Android lo cierra, la app vuelve a pedir huella o PIN. */
    val bloqueo = PoliticaBloqueo()

    /** Los nombres se escriben en las preferencias (lectura inmediata) y en Room (viajan al otro móvil). */
    fun guardarNombre(persona: Persona, nombre: String) {
        preferencias.guardarNombre(persona, nombre)
        ambito.launch { cartera.guardarNombre(persona, nombre) }
    }

    fun sembrarNombres() {
        if (!preferencias.configurada) return
        ambito.launch { cartera.sembrarNombres(Persona.entries.associateWith(preferencias::nombre)) }
    }

    override fun onCreate() {
        super.onCreate()
        sembrarNombres()
    }

    companion object {
        private val MADRID: ZoneId = ZoneId.of("Europe/Madrid")
        fun hoyMadrid(): String = LocalDate.now(MADRID).toString()
        fun hoyMadridFecha(): LocalDate = LocalDate.now(MADRID)
    }
}
