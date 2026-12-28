package es.carteraconjunta.app.ui

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.capturas.KeystoreDePrueba
import es.carteraconjunta.app.datos.ModoTema
import es.carteraconjunta.app.datos.Preferencias
import es.carteraconjunta.app.sincronizacion.Emparejados
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.ClavePrivada
import es.carteraconjunta.core.seguridad.AlmacenSecretos
import es.carteraconjunta.core.seguridad.CifradorAesGcm
import es.carteraconjunta.core.seguridad.Secretos
import es.carteraconjunta.core.seguridad.Soporte
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.KeyPairGenerator
import java.util.Base64
import javax.crypto.spec.SecretKeySpec

/**
 * Ajustes como menú: cada fila dice cómo está lo suyo, abre su pantalla y desde ella se vuelve; no se ha perdido nada
 * de lo que había; las claves solo se ven como «guardada» y la pestaña protege la ventana. Datos y claves inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class PantallaAjustesTest {

    @get:Rule
    val pantalla = createAndroidComposeRule<ComponentActivity>()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Before
    fun preparar() {
        // Robolectric no trae el Keystore de Android: sin uno, la app no puede guardar ni leer secretos.
        KeystoreDePrueba.poner()
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
    }

    @After
    fun recoger() = KeystoreDePrueba.quitar()

    @Test
    fun recienInstaladaElMenuDiceLoQueFaltaEnCadaFila() {
        pantalla.setContent { TemaConjunta { PantallaAjustes(app) } }

        listOf("Vosotros", "De dónde sale lo que se ve", "Este móvil").forEach { esperar(it) }
        listOf(
            "Ana y Benito · este móvil es de Ana",
            "Sin bancos conectados",
            "Sin emparejar con el otro móvil",
            "Guardar o recuperar los datos",
            "Faltan la de los bancos y la de los precios",
            "Tema del móvil",
            "Desactivados",
            "Primeros pasos: 0 de 5",
            "Importad vuestra clave de Enable Banking",
        ).forEach { esperar(it) }
    }

    @Test
    fun elEstadoDeCadaFilaSigueALoQueHayEnElMovil() {
        val ahora = System.currentTimeMillis()
        val dia = 24L * 60 * 60 * 1000
        // Una cuenta con el permiso a seis días de caducar, las dos claves, emparejado, una exportación de hace doce días, tema oscuro e importes ocultos.
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES ('conjunta', 'Banco Inventado', 'ES', 'Cuenta inventada', NULL, " +
                "'EUR', 'conjunta', 'p1', NULL, 150000, NULL, ?, 'activa', NULL, 'hash-conjunta', NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(ahora + 6 * dia),
        )
        app.secretos.guardarClaveBanco(Persona.P1, APP_ID, claveInventada())
        app.secretos.guardarTokenEodhd(TOKEN)
        Emparejados(app.secretos).guardar(
            Emparejado("movil-de-benito", ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() }))),
        )
        app.preferencias.ultimaExportacion = ahora - 12 * dia
        app.preferencias.elegirTema(ModoTema.OSCURO)
        app.preferencias.ocultarImportes(true)

        pantalla.setContent { TemaConjunta { PantallaAjustes(app) } }

        listOf(
            "1 cuenta conectada · 1 permiso por renovar",
            "Emparejado con el móvil de Benito",
            "Última copia hace 12 días",
            "Bancos de Ana · precios de los ETF",
            "Tema oscuro · importes ocultos",
        ).forEach { esperar(it) }
        // Tiene clave, banco y pareja: de los cinco primeros pasos le quedan sus ETF y los avisos.
        esperar("Primeros pasos: 3 de 5")
        esperar("Añadid vuestros ETF")
    }

    @Test
    fun cadaFilaAbreSuPantallaConLoSuyoYLaVueltaDejaEnElMenu() {
        pantalla.setContent { TemaConjunta { PantallaAjustes(app) } }
        esperar("Vosotros")

        // Lo que había en cada sección de Ajustes sigue estando, ahora dentro de su pantalla.
        listOf(
            "Nombres" to listOf("Este móvil es de Ana."),
            "Cuentas y bancos" to listOf("Conectad vuestros bancos", "Conectar banco"),
            "Sincronizar" to listOf("Emparejar"),
            "Copias de los datos" to listOf("Guardar una copia"),
            "Claves" to listOf("Clave de Ana", "Clave de Benito", "Pegar el texto", "Pegad aquí la clave", "Guardar"),
            "Apariencia" to listOf("Como el móvil", "Claro", "Oscuro", "Ocultar los importes de Inicio"),
            "Avisos" to listOf("Mostrar el detalle"),
            "Primeros pasos: 0 de 5" to listOf("Importad vuestra clave de Enable Banking", "Activad los avisos"),
        ).forEach { (fila, dentro) ->
            // Algunas filas llegan cuando terminan de cargar (los primeros pasos): se espera a que estén.
            pantalla.waitUntil(10_000) { pantalla.onAllNodes(hasText(fila) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
            pantalla.onNode(hasText(fila) and hasClickAction()).performScrollTo().performClick()
            dentro.forEach { esperar(it) }
            pantalla.onNode(hasText("Ajustes") and hasClickAction()).performClick()
            esperar("Vosotros")
        }
    }

    @Test
    fun elTemaYOcultarLosImportesSeEligenEnAparienciaYSeRecuerdan() {
        pantalla.setContent { TemaConjunta { PantallaAjustes(app) } }
        esperar("Tema del móvil")
        pantalla.onNode(hasText("Apariencia") and hasClickAction()).performScrollTo().performClick()

        pantalla.onNodeWithText("Oscuro").performClick()
        assertEquals(ModoTema.OSCURO, Preferencias(app).tema.value)
        pantalla.onNodeWithText("Ocultar los importes de Inicio").performClick()
        assertTrue(Preferencias(app).importesOcultos.value)

        // El menú lo cuenta en su fila.
        pantalla.onNode(hasText("Ajustes") and hasClickAction()).performClick()
        esperar("Tema oscuro · importes ocultos")
    }

    @Test
    fun losNombresSeCambianEnSuPantallaYElMenuLosEnsena() {
        pantalla.setContent { TemaConjunta { PantallaAjustes(app) } }
        esperar("Vosotros")
        pantalla.onNode(hasText("Nombres") and hasClickAction()).performClick()

        pantalla.onNode(hasText("Benito") and hasSetTextAction()).performTextReplacement("Luis")
        assertEquals("Luis", app.preferencias.nombre(Persona.P2))

        pantalla.onNode(hasText("Ajustes") and hasClickAction()).performClick()
        esperar("Ana y Luis · este móvil es de Ana")
    }

    /** Un nombre vacío o igual que el del otro no se guarda, y se dice; cruzarlos sí se puede, aunque a medias sean iguales. */
    @Test
    fun losNombresVaciosOIgualesNoSeGuardanYSePuedenCruzar() {
        pantalla.setContent { TemaConjunta { PantallaAjustes(app) } }
        esperar("Vosotros")
        pantalla.onNode(hasText("Nombres") and hasClickAction()).performClick()
        fun campo(persona: String) = pantalla.onNode(hasText(persona) and hasSetTextAction())

        campo("Persona 1").performTextReplacement("")
        esperar("Falta el nombre. Mientras, sigue siendo «Ana».")
        assertEquals("Ana", app.preferencias.nombre(Persona.P1))

        campo("Persona 1").performTextReplacement("Benito")
        esperar("Los dos nombres son iguales: poned algo que los distinga.")
        assertEquals("Ana", app.preferencias.nombre(Persona.P1))

        campo("Persona 2").performTextReplacement("Ana")
        assertEquals("Benito", app.preferencias.nombre(Persona.P1))
        assertEquals("Ana", app.preferencias.nombre(Persona.P2))
    }

    @Test
    fun laClaveDePreciosSeGuardaNoSeVuelveAEnsenarYSeBorraConConfirmacion() {
        pantalla.setContent { TemaConjunta { PantallaAjustes(app) } }
        esperar("Vosotros")
        pantalla.onNode(hasText("Claves") and hasClickAction()).performScrollTo().performClick()
        esperar("Sin clave")

        pantalla.onNode(hasSetTextAction()).performTextInput(TOKEN)
        pantalla.onNodeWithText("Guardar").performClick()
        esperar("Guardada el " + Fechas.corta(AppConjunta.hoyMadrid()))
        assertEquals(TOKEN, app.secretos.tokenEodhd())
        // Guardada, la clave ya no está en la pantalla: ni en el campo ni en ningún texto.
        assertEquals(0, pantalla.onAllNodesWithText(TOKEN, substring = true).fetchSemanticsNodes().size)

        pantalla.onNodeWithText("Borrar").performClick()
        esperar("¿Borrar la clave?")
        // Cancelar no borra nada.
        pantalla.onNodeWithText("Cancelar").performClick()
        assertEquals(TOKEN, app.secretos.tokenEodhd())
        pantalla.onNodeWithText("Borrar").performClick()
        esperar("¿Borrar la clave?")
        pantalla.onNode(hasText("Borrar") and hasAnyAncestor(isDialog())).performClick()
        esperar("Sin clave")
        assertNull(app.secretos.tokenEodhd())
    }

    @Test
    fun lasClavesDeLosBancosSoloSeVenComoGuardadasYSeBorranConConfirmacion() {
        val clave = claveInventada()
        app.secretos.guardarClaveBanco(Persona.P1, APP_ID, clave)
        pantalla.setContent { TemaConjunta { PantallaAjustes(app) } }
        esperar("Bancos de Ana · falta la de los precios")
        pantalla.onNode(hasText("Claves") and hasClickAction()).performScrollTo().performClick()

        // De la clave se dice que está, desde cuándo y el principio del ID de su aplicación; nada más.
        esperar("Importada el ${Fechas.corta(AppConjunta.hoyMadrid())} · aplicación ${APP_ID.take(8)}…")
        esperar("Sin clave")
        assertEquals(0, pantalla.onAllNodesWithText(APP_ID, substring = true).fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("PRIVATE KEY", substring = true).fetchSemanticsNodes().size)
        // La que falta se importa; la que hay se cambia o se borra. Pegar vale para las dos.
        assertEquals(1, pantalla.onAllNodesWithText("Importar la clave").fetchSemanticsNodes().size)
        assertEquals(1, pantalla.onAllNodesWithText("Cambiar").fetchSemanticsNodes().size)
        assertEquals(1, pantalla.onAllNodesWithText("Pegar otra").fetchSemanticsNodes().size)
        assertEquals(1, pantalla.onAllNodesWithText("Pegar el texto").fetchSemanticsNodes().size)
        assertEquals(1, pantalla.onAllNodesWithText("Borrar").fetchSemanticsNodes().size)

        pantalla.onNodeWithText("Borrar").performClick()
        esperar("¿Borrar la clave?")
        pantalla.onNode(hasText("Borrar") and hasAnyAncestor(isDialog())).performClick()
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText("Sin clave").fetchSemanticsNodes().size == 3 }
        assertFalse(app.secretos.estadoClaveBanco(Persona.P1).presente)
    }

    @Test
    fun siLasClavesYaNoSePuedenLeerSeAvisaYSeDejaBorrarlas() {
        // Un almacén que no se descifra con la clave de este móvil (como tras restaurar el móvil sin su Keystore).
        val soporte = object : Soporte {
            var bloque: ByteArray? = ByteArray(64) { it.toByte() }
            override fun leer() = bloque
            override fun escribir(datos: ByteArray) { bloque = datos }
            override fun borrar() { bloque = null }
        }
        val clave = SecretKeySpec(ByteArray(32) { 7 }, "AES")
        val ilegibles = Secretos(AlmacenSecretos(CifradorAesGcm({ clave }), soporte)) { AppConjunta.hoyMadrid() }
        var seccion by mutableStateOf<SeccionAjustes?>(null)
        pantalla.setContent { TemaConjunta { PantallaAjustes(app, seccion, { seccion = it }, secretos = ilegibles) } }

        esperar("No se pueden leer las claves")
        assertEquals(1, pantalla.onAllNodesWithText("No se pueden leer").fetchSemanticsNodes().size)
        // El resto de Ajustes sigue a mano.
        esperar("Tema del móvil")

        // Dentro de la pantalla de las claves se dice lo mismo, en vez de dar por buenas unas claves que no se leen.
        pantalla.onNode(hasText("Claves") and hasClickAction()).performScrollTo().performClick()
        esperar("Borrar las claves guardadas")
        assertEquals(0, pantalla.onAllNodesWithText("Importar la clave").fetchSemanticsNodes().size)

        // Se lleva también los permisos de los bancos y el emparejamiento: antes de borrar, se pregunta.
        pantalla.onNodeWithText("Borrar las claves guardadas").performClick()
        esperar("¿Borrar las claves de este móvil?")
        assertNotNull(soporte.bloque)
        pantalla.onNodeWithText("Borrar").performClick()
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText("Importar la clave").fetchSemanticsNodes().size == 2 }
        assertNull(soporte.bloque)
        pantalla.onNode(hasText("Ajustes") and hasClickAction()).performClick()
        esperar("Faltan la de los bancos y la de los precios")
        assertEquals(0, pantalla.onAllNodesWithText("No se pueden leer las claves").fetchSemanticsNodes().size)
    }

    @Test
    fun elMenuLeeLasClavesFueraDelHiloDeLaPantalla() {
        // Un almacén vacío que apunta en qué hilo se lee: descifrarlo es lento y no debe parar la pantalla.
        val hilos = java.util.Collections.synchronizedList(mutableListOf<Boolean>())
        val soporte = object : Soporte {
            override fun leer(): ByteArray? {
                hilos += android.os.Looper.myLooper() == android.os.Looper.getMainLooper()
                return null
            }
            override fun escribir(datos: ByteArray) = Unit
            override fun borrar() = Unit
        }
        val clave = SecretKeySpec(ByteArray(32) { 7 }, "AES")
        val vacias = Secretos(AlmacenSecretos(CifradorAesGcm({ clave }), soporte)) { AppConjunta.hoyMadrid() }
        pantalla.setContent { TemaConjunta { PantallaAjustes(app, null, {}, secretos = vacias) } }

        esperar("Faltan la de los bancos y la de los precios")
        assertTrue("No se ha leído el almacén", hilos.isNotEmpty())
        assertFalse("Se ha leído en el hilo de la pantalla", hilos.any { it })
    }

    @Test
    fun ajustesProtegeLaVentanaMientrasEstaALaVista() {
        var enAjustes by mutableStateOf(true)
        pantalla.setContent { TemaConjunta { if (enAjustes) PantallaAjustes(app) } }
        esperar("Vosotros")
        assertTrue(ventanaProtegida())

        // También dentro de sus pantallas, que es donde están las claves.
        pantalla.onNode(hasText("Claves") and hasClickAction()).performScrollTo().performClick()
        esperar("Clave de Ana")
        assertTrue(ventanaProtegida())

        pantalla.runOnIdle { enAjustes = false }
        pantalla.waitForIdle()
        assertFalse(ventanaProtegida())
    }

    private fun ventanaProtegida(): Boolean =
        pantalla.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0

    /** Una clave RSA recién generada: no es de nadie ni abre nada. */
    private fun claveInventada(): ClavePrivada {
        val par = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        return ClavePrivada.dePkcs8Base64(Base64.getEncoder().encodeToString(par.private.encoded))
    }

    /** Espera a que haya en pantalla un texto: los estados del menú llegan de Room y del almacén cifrado. */
    private fun esperar(texto: String) = pantalla.esperarTexto(texto)

    private companion object {
        const val APP_ID = "0a1b2c3d-0000-4000-8000-0123456789ab"
        const val TOKEN = "tokenInventado123"
    }
}
