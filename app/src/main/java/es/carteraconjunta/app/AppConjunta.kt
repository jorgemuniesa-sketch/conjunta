package es.carteraconjunta.app

import android.app.Application
import es.carteraconjunta.app.datos.Preferencias
import es.carteraconjunta.app.seguridad.AlmacenAndroid
import es.carteraconjunta.core.seguridad.PoliticaBloqueo
import es.carteraconjunta.core.seguridad.Secretos
import java.time.LocalDate
import java.time.ZoneId

class AppConjunta : Application() {

    val preferencias by lazy { Preferencias(this) }
    val secretos by lazy { Secretos(AlmacenAndroid.crear(this)) { hoyMadrid() } }

    /** Vive con el proceso: si Android lo cierra, la app vuelve a pedir huella o PIN. */
    val bloqueo = PoliticaBloqueo()

    companion object {
        private val MADRID: ZoneId = ZoneId.of("Europe/Madrid")
        fun hoyMadrid(): String = LocalDate.now(MADRID).toString()
    }
}
