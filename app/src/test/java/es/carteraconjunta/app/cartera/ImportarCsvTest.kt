package es.carteraconjunta.app.cartera

import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.MainActivity
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.esperarTexto
import es.carteraconjunta.core.Persona
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** Importar el extracto o el CSV compartidos desde Trade Republic: de quién es, qué cambia y cómo ha ido. Con datos inventados. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es-rES-w411dp-h1600dp")
class ImportarCsvTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    private val csv = """
        date,category,type,name,symbol,shares,price,amount,description,transaction_id,mcc_code
        2026-10-02,CASH,CARD_TRANSACTION,BAR INVENTADO,,,,-6.40,BAR INVENTADO,p-1,5812
        2026-10-05,TRADING,BUY,World inventado,IE00B4L5Y983,0.5,100,-50.00,Savings plan execution,p-2,
    """.trimIndent()

    @Before
    fun datos() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        val sql = app.db.openHelper.writableDatabase
        sql.execSQL(
            "INSERT INTO accounts (id, bank, country, name, currency, owner, connected_by, status, identification_hash, actualizado_en, origen, borrado) " +
                "VALUES ('tr', 'Trade Republic', 'DE', 'Efectivo', 'EUR', 'p1', 'p1', 'activa', 'hash-tr', 1, 'movil-a', 0)",
        )
        sql.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, source, actualizado_en, origen, borrado) " +
                "VALUES ('tr', 'm1', '2026-10-05', -640, '', 'banco', 1, 'movil-a', 0)",
        )
    }

    private fun recibido(vararg archivos: Pair<String, ByteArray?>) = PeticionCsv.Recibido(archivos.map { ArchivoElegido(it.first, it.second) })

    /** Los extractos inventados de las pruebas de `core` (`herramientas/extracto-de-prueba.py`). */
    private fun pdf(nombre: String) = File("../core/src/test/resources/extracto/$nombre.pdf").readBytes()

    private fun abrir() = pantalla.setContent { TemaConjunta { ImportarCsv(app) } }

    private fun esperar(texto: String) = pantalla.esperarTexto(texto)

    private fun concepto() = runBlocking { app.db.bancos().movimientos("tr", listOf("m1")) }.single()

    @Test
    fun loCompartidoPreguntaDeQuienEsYEnsenaLoQueCambia() {
        app.importacionCsv.peticion.value = recibido("transacciones.csv" to csv.toByteArray())
        abrir()
        esperar("¿De quién es el extracto?")
        // Mientras no se conteste no se ha tocado nada.
        assertEquals("", concepto().description)
        pantalla.onNode(hasText("Ana") and hasClickAction()).performClick()

        esperar("¿Importar el CSV de Ana?")
        assertEquals("", concepto().description)
        pantalla.onNodeWithText("Solo los pagos").performClick()
        pantalla.esperarTexto("1 movimiento ya dice de qué es.", subcadena = true)
        assertEquals("Pago con tarjeta · BAR INVENTADO", concepto().description)
        assertTrue(runBlocking { app.db.cartera().participaciones() }.isEmpty())
        // Y va solo a su categoría.
        pantalla.waitUntil(10_000) { concepto().category == "restaurantes" }
        assertNull(app.importacionCsv.peticion.value)
        assertEquals(false, app.importacionCsv.enMarcha.value)
    }

    @Test
    fun siNoSeContestaNoSeImportaNada() {
        app.importacionCsv.peticion.value = recibido("transacciones.csv" to csv.toByteArray())
        abrir()
        esperar("¿De quién es el extracto?")
        pantalla.onNodeWithText("Cancelar").performClick()
        pantalla.waitUntil(10_000) { app.importacionCsv.peticion.value == null }
        assertEquals("", concepto().description)
        assertEquals(0, runBlocking { app.db.cartera().operacionesCsv("p1") }.size)
    }

    @Test
    fun unArchivoQueNoSePuedeLeerLoDice() {
        app.importacionCsv.peticion.value = recibido("foto.bin" to null)
        abrir()
        esperar("¿De quién es el extracto?")
        pantalla.onNode(hasText("Ana") and hasClickAction()).performClick()
        esperar("No se puede leer el archivo o es demasiado grande para ser un extracto de Trade Republic.")
    }

    @Test
    fun elExtractoEnPdfPoneLosConceptosSinPreguntarPorLosEtf() {
        app.db.openHelper.writableDatabase.execSQL("UPDATE movements SET date = '2026-10-02' WHERE id = 'm1'")
        app.importacionCsv.peticion.value = recibido("extracto.pdf" to pdf("chromium-comprimido"))
        abrir()
        esperar("¿De quién es el extracto?")
        pantalla.onNode(hasText("Ana") and hasClickAction()).performClick()
        pantalla.esperarTexto("1 movimiento ya dice de qué es.", subcadena = true)
        pantalla.esperarTexto("Cuadra al céntimo con su saldo", subcadena = true)
        assertEquals("Pago con tarjeta · PANADERIA INVENTADA", concepto().description)
        assertTrue(runBlocking { app.db.cartera().participaciones() }.isEmpty())
    }

    /** Uno bueno, uno con contraseña, uno que no es un extracto y un CSV: cada uno dice lo suyo, en un solo aviso. */
    @Test
    fun conVariosArchivosSaleUnSoloResumen() {
        val vacio = "%PDF-1.4\n%%EOF".toByteArray()
        app.importacionCsv.peticion.value =
            recibido("transacciones.csv" to csv.toByteArray(), "octubre.pdf" to pdf("rc4"), "noviembre.pdf" to pdf("contrasena"), "foto.pdf" to vacio)
        abrir()
        esperar("¿De quién es el extracto?")
        pantalla.onNode(hasText("Ana") and hasClickAction()).performClick()
        // El CSV cambia un ETF: pregunta antes de seguir, y al cancelar se queda lo de los PDF.
        esperar("¿Importar el CSV de Ana?")
        pantalla.onNodeWithText("Cancelar").performClick()
        listOf("Extracto importado", "noviembre.pdf: pide una contraseña", "foto.pdf: no tiene texto que se pueda leer").forEach { pantalla.esperarTexto(it, subcadena = true) }
        assertEquals(33, runBlocking { app.db.cartera().operacionesCsv("p1") }.size)
    }

    /** Lo que otra app comparte: se lee, espera a la respuesta y se abre la app, que pide el desbloqueo. */
    private fun compartir(intent: Intent): PeticionCsv.Recibido {
        app.importacionCsv.peticion.value = null
        val actividad = Robolectric.buildActivity(CompartirCsvActivity::class.java, intent).create()
        // El archivo se lee en otro hilo y la respuesta vuelve al de la pantalla.
        val hasta = System.nanoTime() + 10_000_000_000
        while (app.importacionCsv.peticion.value == null && System.nanoTime() < hasta) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue(actividad.get().isFinishing)
        assertEquals(MainActivity::class.java.name, shadowOf(actividad.get()).nextStartedActivity.component?.className)
        return app.importacionCsv.peticion.value as PeticionCsv.Recibido
    }

    @Test
    fun compartirDesdeTradeRepublicLeeElArchivo() {
        val uri = Uri.parse("content://de.traderepublic.app.archivos/transacciones.csv")
        shadowOf(app.contentResolver).registerInputStream(uri, csv.byteInputStream())
        assertEquals(csv, compartir(Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri)).archivos.single().texto)
        shadowOf(app.contentResolver).registerInputStream(uri, csv.byteInputStream())
        assertEquals(csv, compartir(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "text/csv")).archivos.single().texto)
    }

    @Test
    fun sePuedenCompartirVariosPdfALaVez() {
        val uris = listOf("octubre", "noviembre").map { Uri.parse("content://archivos.del.movil/$it.pdf") }
        uris.forEach { shadowOf(app.contentResolver).registerInputStream(it, pdf("chromium-comprimido").inputStream()) }
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).setType("application/pdf").putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        assertEquals(listOf(true, true), compartir(intent).archivos.map { it.esPdf })
        // Y la app sale al compartir un PDF, uno o varios, y al abrirlo.
        listOf(Intent(Intent.ACTION_SEND).setType("application/pdf"), intent.setPackage(null), Intent(Intent.ACTION_VIEW).setDataAndType(uris[0], "application/pdf")).forEach { i ->
            assertTrue(app.packageManager.queryIntentActivities(i, 0).any { it.activityInfo.name == CompartirCsvActivity::class.java.name })
        }
    }

    @Test
    fun nadaPropioNiUnaRutaDelMovilSeLee() {
        val propio = File(app.filesDir, "secreto.csv").apply { writeText(csv) }
        assertNull(compartir(Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, Uri.fromFile(propio))).archivos.single().datos)
        val deLaApp = Uri.parse("content://${app.packageName}.algo/secreto.csv")
        shadowOf(app.contentResolver).registerInputStream(deLaApp, csv.byteInputStream())
        assertNull(compartir(Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, deLaApp)).archivos.single().datos)
        assertNull(compartir(Intent(Intent.ACTION_SEND).setType("text/csv")).archivos.single().datos)
    }
}
