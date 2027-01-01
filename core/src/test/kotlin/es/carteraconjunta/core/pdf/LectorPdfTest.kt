package es.carteraconjunta.core.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** El texto de un PDF y dónde está. Los extractos de mentira salen de `herramientas/extracto-de-prueba.py`. */
class LectorPdfTest {

    private fun archivo(nombre: String): ByteArray = javaClass.getResourceAsStream("/extracto/$nombre.pdf")!!.readBytes()

    private fun texto(paginas: List<PaginaPdf>) = paginas.flatMap { p -> p.lineas.map { l -> l.joinToString(" ") { it.texto } } }

    /** Un PDF hecho a mano con lo mínimo: una página, una fuente de las de siempre y [contenido]. */
    private fun aMano(contenido: String, fuente: String = "/Type /Font /Subtype /Type1 /BaseFont /Helvetica"): ByteArray = (
        "%PDF-1.4\n1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 /MediaBox [0 0 600 800] >>\nendobj\n" +
            "3 0 obj\n<< /Type /Page /Parent 2 0 R /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>\nendobj\n" +
            "4 0 obj\n<< /Length 6 0 R >>\nstream\n$contenido\nendstream\nendobj\n6 0 obj\n${contenido.length}\nendobj\n" +
            "5 0 obj\n<< $fuente >>\nendobj\ntrailer\n<< /Root 1 0 R >>\n%%EOF"
        ).toByteArray(Charsets.ISO_8859_1)

    @Test
    fun cadaPalabraDiceDondeEsta() {
        val p = LectorPdf.leer(aMano("BT /F1 10 Tf 50 700 Td (Hola mundo) Tj 200 0 Td (12,30) Tj 0 -20 Td [(A) -50 (b) -2000 (c)] TJ ET")).single()
        assertEquals(600.0, p.ancho, 0.0)
        assertEquals(listOf("Hola", "mundo", "12,30"), p.lineas[0].map { it.texto })
        assertEquals(50.0, p.lineas[0][0].x0, 0.01)
        assertEquals(100.0, p.lineas[0][0].y, 0.01)
        assertEquals(250.0, p.lineas[0][2].x0, 0.01)
        assertEquals(10.0, p.lineas[0][0].alto, 0.01)
        // Un salto pequeño entre letras es de la misma palabra; uno grande, otra.
        assertEquals(listOf("Ab", "c"), p.lineas[1].map { it.texto })
        assertEquals(120.0, p.lineas[1][0].y, 0.01)
    }

    @Test
    fun entiendeLosTextosEscritosDeOtrasFormas() {
        fun leido(contenido: String, fuente: String = "/Type /Font /Subtype /Type1 /BaseFont /Helvetica") = texto(LectorPdf.leer(aMano(contenido, fuente)))
        // Con la página del revés, como la escribe Chromium; en hexadecimal; con escapes y con letras acentuadas.
        assertEquals(listOf("Arriba", "Abajo"), leido("1 0 0 -1 0 800 cm BT /F1 10 Tf 1 0 0 -1 50 100 Tm (Arriba) Tj 1 0 0 -1 50 300 Tm <416261 6A6F> Tj ET"))
        assertEquals(listOf("a(b)c\\ñ€"), leido("BT /F1 10 Tf 50 700 Td (a\\(b\\)c\\\\\\361\\200) Tj ET"))
        assertEquals(listOf("uno", "dos", "tres"), leido("BT /F1 10 Tf 12 TL 50 700 Td (uno) Tj T* (dos) Tj (tres) ' ET"))
        // Letras cambiadas de sitio en la fuente, por su nombre.
        val cambiada = "/Type /Font /Subtype /Type1 /BaseFont /Otra /Encoding << /Differences [65 /eacute /Euro /uni00D1 /ntilde] >>"
        assertEquals(listOf("é€Ññ"), leido("BT /F1 10 Tf 50 700 Td (ABCD) Tj ET", cambiada))
        // Una imagen metida entre medias no es texto, y el que va en vertical por el margen no cuenta.
        assertEquals(listOf("sí"), leido("BI /W 1 /H 1 ID (Tj \u0001) EI BT /F1 10 Tf 50 700 Td (s\u00ED) Tj 0 1 -1 0 20 300 Tm (margen) Tj ET"))
    }

    @Test
    fun cifradoSinContrasenaSeLeeIgual() {
        val bien = texto(LectorPdf.leer(archivo("chromium-comprimido")))
        assertTrue(bien.any { it.startsWith("PANADERIA INVENTADA") })
        listOf("rc4", "aes128", "aes256").forEach { assertEquals(it, bien, texto(LectorPdf.leer(archivo(it)))) }
    }

    @Test
    fun loQueNoSePuedeLeerLoDice() {
        fun motivo(datos: ByteArray) = assertThrows(PdfIlegible::class.java) { LectorPdf.leer(datos) }.motivo
        assertEquals(PdfIlegible.Motivo.CON_CONTRASENA, motivo(archivo("contrasena")))
        assertEquals(PdfIlegible.Motivo.NO_ES_PDF, motivo("date,category,type".toByteArray()))
        assertEquals(PdfIlegible.Motivo.NO_ES_PDF, motivo(ByteArray(0)))
        assertEquals(PdfIlegible.Motivo.SIN_TEXTO, motivo("%PDF-1.4\n%%EOF".toByteArray()))
        // Solo un dibujo: un extracto escaneado.
        assertEquals(PdfIlegible.Motivo.SIN_TEXTO, motivo(aMano("0 0 100 100 re f")))
        assertTrue(LectorPdf.loParece(archivo("rc4")))
        assertFalse(LectorPdf.loParece("date,category".toByteArray()))
    }

    /** Una página que se contiene a sí misma o un objeto que apunta a sí mismo no lo dejan dando vueltas. */
    @Test
    fun losCirculosNoLoCuelgan() {
        val circular = (
            "%PDF-1.4\n1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n2 0 obj\n<< /Type /Pages /Kids [2 0 R 3 0 R] >>\nendobj\n" +
                "3 0 obj\n<< /Type /Page /Contents 4 0 R /MediaBox 7 0 R /Resources << /XObject << /X 4 0 R >> /Font << /F1 5 0 R >> >> >>\nendobj\n" +
                "4 0 obj\n<< /Subtype /Form /Length 60 >>\nstream\n/X Do /X Do BT /F1 9 Tf 20 700 Td (fin) Tj ET\nendstream\nendobj\n" +
                "5 0 obj\n<< /Type /Font /Subtype /Type1 >>\nendobj\n7 0 obj\n7 0 R\nendobj\ntrailer << /Root 1 0 R >>"
            ).toByteArray()
        assertTrue(texto(LectorPdf.leer(circular)).contains("fin"))
    }

    /** Un archivo roto da menos texto o un motivo, nunca otro error ni un bucle sin fin. */
    @Test(timeout = 120_000)
    fun unArchivoRotoNoRompeNada() {
        val azar = Random(3)
        val bueno = archivo("chromium-comprimido")
        val otro = archivo("wkhtmltopdf")
        repeat(300) { vez ->
            val datos = (if (vez % 2 == 0) bueno else otro).copyOf()
            repeat(azar.nextInt(1, 40)) { datos[azar.nextInt(datos.size)] = azar.nextInt(256).toByte() }
            val roto = if (azar.nextInt(4) == 0) datos.copyOf(azar.nextInt(datos.size)) else datos
            try {
                LectorPdf.leer(roto)
            } catch (_: PdfIlegible) {
                // Es lo que tiene que dar.
            }
        }
    }
}
