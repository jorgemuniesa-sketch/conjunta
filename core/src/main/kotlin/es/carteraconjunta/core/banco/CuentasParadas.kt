package es.carteraconjunta.core.banco

import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.avisos.ReglasEstado
import es.carteraconjunta.core.modelo.EstadoCuenta
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/** Lo que hace falta de una cuenta para saber si se está leyendo. [enNotas] es como la llaman las notas de `sync_runs`. */
data class CuentaPorLeer(val id: String, val enNotas: String, val ultimaLectura: Instant?, val estado: EstadoCuenta)

/**
 * Una cuenta que lleva días sin leerse: lo último que se sabe de ella es de [desde]. [motivo] es por qué, si se sabe, y
 * [texto] lo que quedó apuntado, por si la app no reconoce el motivo. [ajena]: la tiene que leer el otro móvil.
 */
data class CuentaParada(val id: String, val desde: LocalDate, val motivo: MotivoLectura? = null, val texto: String? = null) {
    val ajena: Boolean get() = motivo == MotivoLectura.SIN_SESION_AJENA || motivo == MotivoLectura.COPIA_DEL_OTRO

    /** Se arregla solo o volviendo a intentarlo; lo demás hay que arreglarlo en la cuenta, en Ajustes o en el otro móvil. */
    val seReintenta: Boolean get() = motivo == null || motivo in REINTENTABLES

    private companion object {
        val REINTENTABLES = setOf(
            MotivoLectura.LIMITE_BANCO, MotivoLectura.SIN_RED, MotivoLectura.PAGINAS_PENDIENTES, MotivoLectura.TOPE_PETICIONES,
            MotivoLectura.CORTADA, MotivoLectura.ERROR_INESPERADO, MotivoLectura.RESPUESTA_NO_VALIDA, MotivoLectura.ERROR_BANCO,
        )
    }
}

/**
 * Cuándo faltan datos porque los bancos no se han leído. Sin esto, un mes del que no se sabe nada parece un mes en el que no
 * se ha gastado nada.
 */
object CuentasParadas {

    /**
     * Las cuentas que llevan [ReglasEstado.DIAS_CUENTA_SIN_LEER] días o más sin leerse, primero la que más. El motivo es el
     * de la última pasada de este móvil que habla de ella ([lecturas], en cualquier orden) desde su última lectura buena; una
     * caducada o rechazada lo dice su estado. Una cuenta que no se ha leído nunca no cuenta: se lee al conectarla.
     */
    fun de(cuentas: List<CuentaPorLeer>, lecturas: List<LecturaDelHistorial>, ahora: Instant): List<CuentaParada> {
        val recientes = lecturas.sortedByDescending { it.momento }
        return cuentas.mapNotNull { c ->
            val ultima = c.ultimaLectura ?: return@mapNotNull null
            if (!parada(ultima, ahora)) return@mapNotNull null
            val apuntado = recientes.asSequence()
                .takeWhile { it.momento.isAfter(ultima) }
                .firstNotNullOfOrNull { l -> l.problemas.firstOrNull { it.cuenta == c.enNotas } ?: l.problemas.firstOrNull { it.cuenta == null && !l.ok } }
            val motivo = when (c.estado) {
                EstadoCuenta.CADUCADA -> MotivoLectura.PERMISO_CADUCADO
                EstadoCuenta.ERROR -> MotivoLectura.CLAVE_RECHAZADA
                EstadoCuenta.ACTIVA -> apuntado?.motivo
            }
            CuentaParada(c.id, Fechas.deMadrid(ultima), motivo, apuntado?.texto?.takeIf { apuntado.motivo == motivo })
        }.sortedBy { it.desde }
    }

    /**
     * Si de [mes] no se sabe nada porque ninguna cuenta se ha leído desde que empezó, el día de la última lectura; null si se
     * ha leído alguna, si aún no hay ninguna lectura o si la última es de hace menos de [ReglasEstado.DIAS_CUENTA_SIN_LEER]
     * días (el día 1 por la mañana no se ha leído nada todavía, y es lo normal). [ultimas] son las de las cuentas de la vista.
     */
    fun mesSinLeer(ultimas: Collection<Instant?>, mes: YearMonth, ahora: Instant): LocalDate? {
        val ultima = ultimas.filterNotNull().maxOrNull() ?: return null
        return Fechas.deMadrid(ultima).takeIf { it < mes.atDay(1) && parada(ultima, ahora) }
    }

    private fun parada(ultima: Instant, ahora: Instant): Boolean = ReglasEstado.diasSinLeer(ultima.toEpochMilli(), ahora.toEpochMilli()) != null
}
