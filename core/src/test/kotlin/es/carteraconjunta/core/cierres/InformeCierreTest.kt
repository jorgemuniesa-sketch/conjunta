package es.carteraconjunta.core.cierres

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** El informe de un cierre: versión, hora, la traza con clases y métodos y los mensajes sin datos de los movimientos. */
class InformeCierreTest {

    private val hora = LocalDateTime.of(2026, 10, 12, 13, 42, 7).atZone(ZoneId.of("Europe/Madrid")).toInstant().toEpochMilli()

    private fun error(): Throwable {
        val causa = IllegalArgumentException("U_REGEX_RULE_SYNTAX near index 2:\n(?U)\\s+\n  ^")
        causa.stackTrace = arrayOf(StackTraceElement("java.util.regex.Pattern", "compileImpl", "Pattern.java", 1440))
        val error = ExceptionInInitializerError(causa)
        error.stackTrace = arrayOf(
            StackTraceElement("es.carteraconjunta.core.etiquetas.Etiquetas", "<clinit>", "Etiquetas.kt", 23),
            StackTraceElement("es.carteraconjunta.app.movimientos.NotaYEtiquetasKt", "TarjetaAnotacion", "NotaYEtiquetas.kt", 98),
        )
        return error
    }

    @Test
    fun llevaLaVersionLaHoraYLaTrazaConClasesYMetodos() {
        val texto = InformeCierre.de(error(), "Cartera conjunta 1.0.127", "Android 14 (API 34)", hora, "main")
        assertEquals(
            """
            Cartera conjunta 1.0.127
            Android 14 (API 34)
            2026-10-12 13:42:07 (hora de Madrid)
            Hilo: main

            java.lang.ExceptionInInitializerError
              en es.carteraconjunta.core.etiquetas.Etiquetas.<clinit>
              en es.carteraconjunta.app.movimientos.NotaYEtiquetasKt.TarjetaAnotacion

            Causa: java.lang.IllegalArgumentException: U_REGEX_RULE_SYNTAX near index 2:
              en java.util.regex.Pattern.compileImpl

            """.trimIndent(),
            texto,
        )
        // Ni archivos ni números de línea.
        assertFalse(texto.contains(".kt"))
        assertFalse(texto.contains("1440"))
    }

    @Test
    fun losMensajesNoLlevanTextoNiImportesDeMovimientos() {
        assertEquals("For input string: «…»", InformeCierre.limpiarMensaje("For input string: \"MERCADONA CALLE MAYOR\""))
        assertEquals(
            "Unexpected JSON token at offset #: Expected quotation mark «…», but had «…» instead at path: $",
            InformeCierre.limpiarMensaje(
                "Unexpected JSON token at offset 1234: Expected quotation mark '\"', but had 'x' instead at path: \$\n" +
                    "JSON input: {\"d\":\"Cena con Marta\",\"importe\":-4550}",
            ),
        )
        assertEquals("No hay «…» en la cuenta #", InformeCierre.limpiarMensaje("No hay «Cena con Marta» en la cuenta 12345678"))
        assertEquals("Range [20, 19) out of bounds for length 19", InformeCierre.limpiarMensaje("Range [20, 19) out of bounds for length 19"))
        assertNull(InformeCierre.limpiarMensaje(null))
        assertNull(InformeCierre.limpiarMensaje("  \n  "))
        val largo = InformeCierre.limpiarMensaje("x".repeat(500))!!
        assertTrue(largo.length <= InformeCierre.LARGO_MENSAJE + 1)
        assertTrue(largo.endsWith("…"))
    }

    @Test
    fun lasCausasEnBucleYLasTrazasLargasSeCortan() {
        val a = RuntimeException("a")
        val b = IllegalStateException("b", a)
        a.initCause(b)
        a.stackTrace = Array(100) { StackTraceElement("es.Clase", "metodo$it", null, -1) }
        val texto = InformeCierre.de(b, "app", "Android", hora, "DefaultDispatcher-worker-12345")
        assertEquals(1, Regex("Causa: java.lang.RuntimeException").findAll(texto).count())
        assertTrue(texto.contains("  … 60 más"))
        assertTrue(texto.contains("Hilo: DefaultDispatcher-worker-#"))
    }
}
