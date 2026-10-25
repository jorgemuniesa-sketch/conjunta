package es.carteraconjunta.core.banco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** Notas inventadas como las que deja la lectura de los bancos, con cuentas de Ana y Luis. */
class HistorialLecturasTest {

    private val casa = "Cuenta de casa ···7740"
    private val broker = "Trade Republic ···1234"
    private val nombres = listOf(casa, broker)

    private fun pasada(momento: String, ok: Boolean, nota: String?, deUnaCuenta: Boolean = false) =
        PasadaLectura(Instant.parse(momento), ok, nota, deUnaCuenta)

    @Test
    fun unaPasadaSinProblemasSoloTieneElResumen() {
        val l = HistorialLecturas.leer(pasada("2026-10-16T07:14:00Z", true, "Leídas 2 de 2 cuentas; 5 movimientos nuevos o cambiados."), nombres)
        assertEquals(2, l.leidas)
        assertEquals(2, l.total)
        assertEquals(5, l.cambiados)
        assertTrue(l.problemas.isEmpty())
        assertTrue(l.sinNovedad)
    }

    @Test
    fun cadaAvisoEnSuLineaConSuCuentaYSuMotivo() {
        val nota = "Leídas 0 de 2 cuentas; 0 movimientos nuevos o cambiados.\n" +
            "$casa: El permiso del banco ha caducado o se ha revocado (EXPIRED_SESSION); hay que volver a conectarlo\n" +
            "$broker: No se pudo conectar con Enable Banking (tiempo agotado)"
        val l = HistorialLecturas.leer(pasada("2026-10-16T07:14:00Z", false, nota), nombres)
        assertEquals(
            listOf(
                ProblemaLectura(casa, MotivoLectura.PERMISO_CADUCADO, "El permiso del banco ha caducado o se ha revocado (EXPIRED_SESSION); hay que volver a conectarlo"),
                ProblemaLectura(broker, MotivoLectura.SIN_RED, "No se pudo conectar con Enable Banking (tiempo agotado)"),
            ),
            l.problemas,
        )
        assertFalse(l.sinNovedad)
    }

    @Test
    fun lasNotasAntiguasSeSeparanPorLosNombres() {
        // Antes los avisos iban seguidos, separados por un espacio, y el del tope de peticiones al final.
        val nota = "Leídas 1 de 2 cuentas; 3 movimientos nuevos o cambiados. $casa: El banco no permite más lecturas por ahora; " +
            "se reintentará más tarde $broker: quedaron páginas sin leer; la siguiente pasada vuelve a pedirla entera " +
            "Se llegó al máximo de 50 peticiones: 1 cuentas quedan para la siguiente pasada"
        val l = HistorialLecturas.leer(pasada("2026-10-16T07:14:00Z", false, nota), nombres)
        assertEquals(listOf(casa, broker, null), l.problemas.map { it.cuenta })
        assertEquals(
            listOf(MotivoLectura.LIMITE_BANCO, MotivoLectura.PAGINAS_PENDIENTES, MotivoLectura.TOPE_PETICIONES),
            l.problemas.map { it.motivo },
        )
        assertEquals("El banco no permite más lecturas por ahora; se reintentará más tarde", l.problemas[0].texto)
    }

    @Test
    fun unaCuentaQueYaNoSeLlamaAsiSigueSaliendoConSuNombreDeEntonces() {
        val nota = "Leídas 0 de 1 cuentas; 0 movimientos nuevos o cambiados.\nIbercaja ···0001: falta en Ajustes la clave de Enable Banking de la persona 1"
        val p = HistorialLecturas.leer(pasada("2026-10-16T07:14:00Z", false, nota), nombres).problemas.single()
        assertEquals("Ibercaja ···0001", p.cuenta)
        assertEquals(MotivoLectura.FALTA_CLAVE, p.motivo)
    }

    @Test
    fun leerAhoraConElPermisoCaducadoNoTieneResumen() {
        val l = HistorialLecturas.leer(
            pasada("2026-10-16T07:14:00Z", false, "$casa: el permiso ha caducado; hay que volver a conectarla", deUnaCuenta = true),
            nombres,
        )
        assertNull(l.leidas)
        assertTrue(l.deUnaCuenta)
        assertEquals(ProblemaLectura(casa, MotivoLectura.PERMISO_CADUCADO, "el permiso ha caducado; hay que volver a conectarla"), l.problemas.single())
    }

    @Test
    fun losMotivosSeReconocenPorSuTexto() {
        val casos = mapOf(
            "la copia del permiso en este móvil ha caducado; la lee el otro móvil" to MotivoLectura.COPIA_DEL_OTRO,
            "no hay sesión en este móvil; se arregla sincronizando con el otro móvil o volviendo a conectarla" to MotivoLectura.SIN_SESION,
            "Enable Banking rechaza la clave o la aplicación (HTTP 401); hay que revisar la clave en Ajustes" to MotivoLectura.CLAVE_RECHAZADA,
            "Respuesta de Enable Banking no válida: saldo" to MotivoLectura.RESPUESTA_NO_VALIDA,
            "Error de Enable Banking (sin código, HTTP 500)" to MotivoLectura.ERROR_BANCO,
            "algo que esta versión no conoce" to MotivoLectura.OTRO,
        )
        casos.forEach { (texto, motivo) -> assertEquals(texto, motivo, HistorialLecturas.motivo(texto)) }
    }

    @Test
    fun porDiasDeMadridDelMasRecienteAlMasAntiguo() {
        val pasadas = listOf(
            pasada("2026-10-15T08:00:00Z", true, "Leídas 2 de 2 cuentas; 1 movimientos nuevos o cambiados."),
            // Las 23:30 en Madrid del día 15 (UTC+2): sigue siendo el 15, no el 16.
            pasada("2026-10-15T21:30:00Z", false, "Leídas 1 de 2 cuentas; 0 movimientos nuevos o cambiados.\n$broker: No se pudo conectar con Enable Banking (sin red)"),
            pasada("2026-10-16T05:10:00Z", true, "Leídas 2 de 2 cuentas; 0 movimientos nuevos o cambiados."),
            pasada("2026-10-15T12:00:00Z", true, "Leídas 2 de 2 cuentas; 0 movimientos nuevos o cambiados."),
        )
        val dias = HistorialLecturas.porDias(pasadas, nombres)
        assertEquals(listOf(LocalDate.parse("2026-10-16"), LocalDate.parse("2026-10-15")), dias.map { it.fecha })
        assertEquals(1, dias[0].sinNovedad.size)
        assertEquals(listOf("14:00", "10:00"), dias[1].sinNovedad.map { HistorialLecturas.hora(it.momento) })
        assertEquals(listOf("23:30"), dias[1].conAvisos.map { HistorialLecturas.hora(it.momento) })
    }

    @Test
    fun losFallosDeUnaCuentaNoCuentanLosDeLaCopiaDelOtroMovil() {
        val lecturas = listOf(
            pasada("2026-10-14T08:00:00Z", false, "Leídas 1 de 2 cuentas; 0 movimientos nuevos o cambiados.\n$broker: No se pudo conectar con Enable Banking (sin red)"),
            pasada("2026-10-15T08:00:00Z", false, "Leídas 1 de 2 cuentas; 0 movimientos nuevos o cambiados.\n$casa: no hay sesión en este móvil; se arregla sincronizando con el otro móvil o volviendo a conectarla"),
            pasada("2026-10-16T08:00:00Z", true, "Leídas 1 de 2 cuentas; 0 movimientos nuevos o cambiados.\n$broker: la copia del permiso en este móvil ha caducado; la lee el otro móvil"),
        ).map { HistorialLecturas.leer(it, nombres) }
        assertEquals(1, HistorialLecturas.fallosDe(broker, lecturas))
        assertEquals(1, HistorialLecturas.fallosDe(casa, lecturas))
        assertEquals(2, HistorialLecturas.fallos(lecturas))
        // La de la copia fue bien, pero tiene algo que decir: no va entre las que no tienen novedad.
        assertFalse(lecturas[2].sinNovedad)
    }

    @Test
    fun loQueNoEsUnFalloDeLaPasadaSeDiceConSuMotivoYNoCuentaComoFallo() {
        val nota = "Leídas 1 de 2 cuentas; 0 movimientos nuevos o cambiados.\n" +
            "$casa: no hay sesión en este móvil; la lee el otro móvil y sus movimientos llegan al sincronizar\n" +
            "$broker: el permiso se renovó en el otro móvil; la sesión nueva llega al sincronizar\n" +
            "La pasada se cortó porque Android paró la tarea; lo que faltaba se lee en la siguiente"
        val l = HistorialLecturas.leer(pasada("2026-10-16T07:14:00Z", true, nota), nombres)
        assertEquals(
            listOf(MotivoLectura.SIN_SESION_AJENA, MotivoLectura.PERMISO_RENOVADO, MotivoLectura.CORTADA),
            l.problemas.map { it.motivo },
        )
        assertTrue(l.problemas.all { it.motivo.noEsFallo })
        assertEquals(listOf(casa, broker, null), l.problemas.map { it.cuenta })
        assertEquals(0, HistorialLecturas.fallosDe(casa, listOf(l)))
    }

    /** Una pasada cortada por un error de la app sí es un fallo, con su motivo, aunque empiece igual que un corte. */
    @Test
    fun unErrorInesperadoEsUnFalloConSuMotivo() {
        val nota = "Leídas 0 de 2 cuentas; 0 movimientos nuevos o cambiados.\n" +
            "La pasada se cortó por un error inesperado; lo que faltaba se lee en la siguiente"
        val l = HistorialLecturas.leer(pasada("2026-10-16T07:14:00Z", false, nota), nombres)
        assertEquals(MotivoLectura.ERROR_INESPERADO, l.problemas.single().motivo)
        assertFalse(l.problemas.single().motivo.noEsFallo)
        assertEquals(1, HistorialLecturas.fallos(listOf(l)))
        assertEquals(MotivoLectura.CORTADA, HistorialLecturas.motivo("La pasada se cortó porque Android paró la tarea; lo que faltaba se lee en la siguiente"))
    }

    @Test
    fun cuentaLasVecesQueElBancoNoDejoLeerCadaCuenta() {
        val limite = "El banco no permite más lecturas por ahora; se reintentará más tarde"
        val lecturas = listOf(
            pasada("2026-10-14T08:00:00Z", false, "Leídas 1 de 2 cuentas; 0 movimientos nuevos o cambiados.\n$casa: $limite"),
            pasada("2026-10-15T08:00:00Z", false, "Leídas 1 de 2 cuentas; 0 movimientos nuevos o cambiados.\n$casa: $limite"),
            pasada("2026-10-16T08:00:00Z", false, "Leídas 1 de 2 cuentas; 0 movimientos nuevos o cambiados.\n$broker: No se pudo conectar con Enable Banking (sin red)"),
        ).map { HistorialLecturas.leer(it, nombres) }
        assertEquals(2, HistorialLecturas.limitesDe(casa, lecturas))
        assertEquals(0, HistorialLecturas.limitesDe(broker, lecturas))
    }

    @Test
    fun laPodaEsDeUnAnoYElHistorialDe90Dias() {
        val ahora = Instant.parse("2026-10-16T10:00:00Z")
        assertEquals(Instant.parse("2025-10-16T10:00:00Z"), HistorialLecturas.limitePoda(ahora))
        assertEquals(Instant.parse("2026-07-18T10:00:00Z"), HistorialLecturas.desde(ahora))
    }
}
