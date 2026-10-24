package es.carteraconjunta.app.bancos

import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.core.banco.ErrorBanco
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Los motivos de una lectura de los bancos (los del historial de lecturas y los avisos de lecturas fallidas) se dicen
 * sin persona: «Se vuelve a intentar…», «Hay que revisarla…», «Se arregla sincronizando…». Ni «revisa» ni «volved»: no
 * piden algo a nadie en concreto, cuentan lo que pasó y lo que lo arregla.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MotivosLecturaVozTest {

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    /** Formas de pedir algo a alguien (tú o vosotros) que no caben en un motivo de lectura. */
    private val conPersona = Regex(
        """\b(revisa|revísala|revisad|revisadla|vuelve a conectar|volved|sincroniza|sincronizad|conecta|conectad|abre|abrid|tu|tus)\b""",
        RegexOption.IGNORE_CASE,
    )

    @Test
    fun losMotivosDeUnaLecturaVanSinPersona() {
        val motivos = R.string::class.java.fields.filter { it.name.startsWith("bancos_motivo_") }.map { app.getString(it.getInt(null)) }
        assertTrue(motivos.size > 10)
        val notas = listOf(
            LectorBancos.PERMISO_CADUCADO,
            LectorBancos.SIN_SESION_AJENA,
            LectorBancos.PERMISO_RENOVADO_EN_EL_OTRO,
            ErrorBanco.AplicacionNoValida(null, 401).message.orEmpty(),
            ErrorBanco.SesionCaducada(null, 401).message.orEmpty(),
        )
        (motivos + notas).forEach { texto -> assertTrue(texto, !conPersona.containsMatchIn(texto)) }
    }
}
