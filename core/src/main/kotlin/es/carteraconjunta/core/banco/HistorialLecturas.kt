package es.carteraconjunta.core.banco

import es.carteraconjunta.core.Fechas
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Una pasada de lectura de los bancos como queda en `sync_runs` de este móvil: de todas las cuentas o de una sola. */
data class PasadaLectura(val momento: Instant, val ok: Boolean, val nota: String?, val deUnaCuenta: Boolean)

/** Por qué no se pudo leer una cuenta (o la pasada entera), para decirlo en palabras. */
enum class MotivoLectura {
    /** El permiso del banco caducó o se revocó: hay que volver a conectar la cuenta. */
    PERMISO_CADUCADO,

    /** La copia del permiso que tiene este móvil ya no vale, pero la cuenta la lee el otro móvil. No es un fallo. */
    COPIA_DEL_OTRO,

    /** El permiso se renovó en el otro móvil y la sesión nueva aún no ha llegado a este. No es un fallo. */
    PERMISO_RENOVADO,

    /** Este móvil no tiene la sesión de una cuenta suya. */
    SIN_SESION,

    /** Este móvil no tiene la sesión de la cuenta de la otra persona: la lee su móvil. No es un fallo. */
    SIN_SESION_AJENA,

    /** Falta en Ajustes la clave de Enable Banking de quien conectó la cuenta. */
    FALTA_CLAVE,

    /** El banco no deja más lecturas por ahora. */
    LIMITE_BANCO,

    /** Enable Banking rechaza la clave o la aplicación. */
    CLAVE_RECHAZADA,

    /** No se pudo conectar con Enable Banking (sin red, tiempo agotado). */
    SIN_RED,

    /** Quedaron páginas de movimientos sin leer: la siguiente pasada vuelve a pedir la cuenta entera. */
    PAGINAS_PENDIENTES,

    /** Se llegó al máximo de peticiones de la pasada: alguna cuenta quedó para la siguiente. */
    TOPE_PETICIONES,

    /** La pasada se cortó (Android paró la tarea o pasó de su tiempo): lo que faltaba se lee en la siguiente. */
    CORTADA,

    /** La pasada se cortó por un error inesperado de la app. Es un fallo: cuenta en las lecturas fallidas. */
    ERROR_INESPERADO,

    /** La respuesta de Enable Banking no tenía el formato esperado. */
    RESPUESTA_NO_VALIDA,

    /** Otro error de Enable Banking o del banco. */
    ERROR_BANCO,

    /** Un texto que esta versión no reconoce: se enseña tal cual. */
    OTRO,
}

/** Lo que se dice de una pasada sin ser un fallo suyo: la pasada siguiente sigue donde se quedó, o la cuenta la lee el otro móvil. */
val MotivoLectura.noEsFallo: Boolean
    get() = this in setOf(
        MotivoLectura.COPIA_DEL_OTRO, MotivoLectura.PERMISO_RENOVADO, MotivoLectura.SIN_SESION_AJENA,
        MotivoLectura.PAGINAS_PENDIENTES, MotivoLectura.TOPE_PETICIONES, MotivoLectura.CORTADA,
    )

/** Un problema de una pasada: de qué cuenta (null si es de la pasada entera), por qué y el texto que quedó apuntado. */
data class ProblemaLectura(val cuenta: String?, val motivo: MotivoLectura, val texto: String)

/** Una pasada ya leída: cuántas cuentas se leyeron, cuántos movimientos cambiaron y los problemas de cada cuenta. */
data class LecturaDelHistorial(
    val momento: Instant,
    val ok: Boolean,
    val deUnaCuenta: Boolean,
    val leidas: Int?,
    val total: Int?,
    val cambiados: Int?,
    val problemas: List<ProblemaLectura>,
) {
    /** Fue bien y no hay nada que contar de ella. */
    val sinNovedad: Boolean get() = ok && problemas.isEmpty()
}

/** Las pasadas de un día, de la más reciente a la más antigua: las que fueron bien sin más y las que tienen algo que decir. */
data class DiaDeLecturas(val fecha: LocalDate, val sinNovedad: List<LecturaDelHistorial>, val conAvisos: List<LecturaDelHistorial>)

/**
 * El historial de lecturas de los bancos de este móvil (Ajustes > Cuentas > Historial de lecturas): cuándo se leyó y,
 * si algo falló, por qué, en palabras. Sale de las notas que deja la lectura de la app en `sync_runs`: un
 * resumen («Leídas 2 de 3 cuentas; 4 movimientos nuevos o cambiados.») y un aviso por línea con el nombre de la cuenta
 * delante («Ibercaja ···1234: el permiso ha caducado…»). Las notas antiguas llevan los avisos separados por espacios:
 * se separan por los nombres de las cuentas que se conocen. Las notas no llevan claves, tokens ni sesiones (ver
 * [ErrorBanco]), y aquí tampoco se añade nada.
 */
object HistorialLecturas {

    /** Los días que enseña el historial. */
    const val DIAS = 90L

    /** Las pasadas de más de un año se borran al leer los bancos. */
    const val DIAS_GUARDADOS = 365L

    private val RESUMEN = Regex("""^Leídas (\d+) de (\d+) cuentas; (\d+) movimientos nuevos o cambiados\.\s*""")
    private const val TOPE = "Se llegó al máximo"

    /** Desde cuándo enseña el historial a la hora [ahora]. */
    fun desde(ahora: Instant): Instant = ahora.minus(Duration.ofDays(DIAS))

    /** Lo que se borra al podar: lo de antes de este momento. */
    fun limitePoda(ahora: Instant): Instant = ahora.minus(Duration.ofDays(DIAS_GUARDADOS))

    /**
     * Lee una pasada. [nombres] son los nombres con que las notas llaman a las cuentas que hay hoy (alias o banco, con
     * sus últimas cifras): sirven para separar los avisos de las notas antiguas y para saber de qué cuenta es cada uno.
     */
    fun leer(pasada: PasadaLectura, nombres: Collection<String> = emptyList()): LecturaDelHistorial {
        val nota = pasada.nota.orEmpty().trim()
        val resumen = RESUMEN.find(nota)
        val resto = if (resumen != null) nota.substring(resumen.range.last + 1) else nota
        val problemas = avisos(resto, nombres).map { problema(it, nombres) }
        return LecturaDelHistorial(
            momento = pasada.momento,
            ok = pasada.ok,
            deUnaCuenta = pasada.deUnaCuenta,
            leidas = resumen?.groupValues?.get(1)?.toIntOrNull(),
            total = resumen?.groupValues?.get(2)?.toIntOrNull(),
            cambiados = resumen?.groupValues?.get(3)?.toIntOrNull(),
            problemas = problemas,
        )
    }

    /** Las pasadas agrupadas por día de Madrid, del día más reciente al más antiguo. */
    fun porDias(pasadas: List<PasadaLectura>, nombres: Collection<String> = emptyList(), zona: ZoneId = Fechas.MADRID): List<DiaDeLecturas> =
        pasadas.map { leer(it, nombres) }
            .sortedByDescending { it.momento }
            .groupBy { it.momento.atZone(zona).toLocalDate() }
            .map { (fecha, lecturas) ->
                val (bien, conAvisos) = lecturas.partition { it.sinNovedad }
                DiaDeLecturas(fecha, bien, conAvisos)
            }

    /** Cuántas pasadas fallaron por la cuenta que las notas llaman [nombre]. */
    fun fallosDe(nombre: String, lecturas: Iterable<LecturaDelHistorial>): Int =
        lecturas.count { l -> !l.ok && l.problemas.any { it.cuenta == nombre && !it.motivo.noEsFallo } }

    /** Cuántas pasadas fallaron. */
    fun fallos(lecturas: Iterable<LecturaDelHistorial>): Int = lecturas.count { !it.ok }

    /**
     * Cuántas veces el banco no dejó leer la cuenta que las notas llaman [nombre] (su límite de lecturas al día). Con
     * pocas lecturas al día por cuenta, es lo que dice si se lee demasiado.
     */
    fun limitesDe(nombre: String, lecturas: Iterable<LecturaDelHistorial>): Int =
        lecturas.count { l -> l.problemas.any { it.cuenta == nombre && it.motivo == MotivoLectura.LIMITE_BANCO } }

    /** `9:05`, `21:40`: la hora de Madrid de una pasada. */
    fun hora(momento: Instant, zona: ZoneId = Fechas.MADRID): String {
        val t = momento.atZone(zona)
        return "${t.hour}:${t.minute.toString().padStart(2, '0')}"
    }

    /** Por qué falló, por el texto fijo que deja la lectura (los de [ErrorBanco] y los de la pasada). */
    fun motivo(texto: String): MotivoLectura {
        val t = texto.lowercase()
        return when {
            "la copia del permiso" in t -> MotivoLectura.COPIA_DEL_OTRO
            "se renovó en el otro móvil" in t -> MotivoLectura.PERMISO_RENOVADO
            "permiso ha caducado" in t || "permiso del banco ha caducado" in t -> MotivoLectura.PERMISO_CADUCADO
            "no hay sesión" in t && "la lee el otro móvil" in t -> MotivoLectura.SIN_SESION_AJENA
            "no hay sesión" in t -> MotivoLectura.SIN_SESION
            "falta en ajustes la clave" in t -> MotivoLectura.FALTA_CLAVE
            "no permite más lecturas" in t -> MotivoLectura.LIMITE_BANCO
            "rechaza la clave" in t -> MotivoLectura.CLAVE_RECHAZADA
            "no se pudo conectar" in t -> MotivoLectura.SIN_RED
            "páginas sin leer" in t -> MotivoLectura.PAGINAS_PENDIENTES
            "llegó al máximo" in t -> MotivoLectura.TOPE_PETICIONES
            "la pasada se cortó por un error inesperado" in t -> MotivoLectura.ERROR_INESPERADO
            "la pasada se cortó" in t -> MotivoLectura.CORTADA
            "no válida" in t -> MotivoLectura.RESPUESTA_NO_VALIDA
            "error de enable banking" in t -> MotivoLectura.ERROR_BANCO
            else -> MotivoLectura.OTRO
        }
    }

    /** Los avisos de la nota: uno por línea; en las notas antiguas, todos seguidos y separados por los nombres. */
    private fun avisos(resto: String, nombres: Collection<String>): List<String> =
        resto.lines().map { it.trim() }.filter { it.isNotEmpty() }.flatMap { separarPorNombres(it, nombres) }

    private fun separarPorNombres(linea: String, nombres: Collection<String>): List<String> {
        val cortes = sortedSetOf(0)
        for (marca in nombres.filter { it.isNotBlank() }.map { "$it: " } + TOPE) {
            var desde = 1
            while (true) {
                val i = linea.indexOf(marca, desde)
                if (i < 0) break
                if (linea[i - 1] == ' ') cortes += i
                desde = i + 1
            }
        }
        val lista = cortes.toList()
        return lista.mapIndexed { n, inicio -> linea.substring(inicio, lista.getOrNull(n + 1) ?: linea.length).trim() }
            .filter { it.isNotEmpty() }
    }

    private fun problema(aviso: String, nombres: Collection<String>): ProblemaLectura {
        if (aviso.startsWith(TOPE)) return ProblemaLectura(null, MotivoLectura.TOPE_PETICIONES, aviso)
        // El nombre más largo que encaje: un alias con «: » dentro no corta el aviso por la mitad.
        val nombre = nombres.filter { aviso.startsWith("$it: ") }.maxByOrNull { it.length }
            ?: aviso.substringBefore(": ", "").takeIf { it.isNotEmpty() }
        val texto = if (nombre != null) aviso.removePrefix("$nombre: ") else aviso
        return ProblemaLectura(nombre, motivo(texto), texto)
    }
}
