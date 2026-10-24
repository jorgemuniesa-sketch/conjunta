package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Texto
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Participaciones
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * El Saveback y los redondeos de Trade Republic, a un ETF que elige cada persona (ver *Saveback y redondeos* en
 * docs/PLAN.md). Está apagado hasta que alguien elige el ETF: sin él, el Saveback no entra en la cartera hasta cuadrar y
 * los redondeos se quedan sin asignar, como siempre.
 *
 * - **El ajuste** va en `shared_settings` ([idEtf]: `cartera.saveback.etf:p1` = ISIN) y viaja entre los móviles.
 * - **Cada Saveback invertido** lo apunta el móvil de su persona al leer la notificación de Trade Republic ([Saveback.id]:
 *   `cartera.saveback:p1:2026-11-02:1240`). El banco no lo ve: no sale dinero de la cuenta.
 * - **Su compra** ([compras]) tiene invertido 0 y las participaciones que compra su importe al cierre de Xetra de ese día
 *   (o el último anterior). Es dinero que regala Trade Republic, no dinero vuestro: lo que vale es ganancia. «Cómo va la
 *   bolsa» lo cuenta con lo aportado ([entrado]), porque no lo ha hecho el mercado.
 * - **Un redondeo** sí sale de la cuenta: es una compra normal, sin comisión, que va a ese ETF salvo que su concepto
 *   diga otro ([vaAlEtfElegido]).
 *
 * Funciones puras: los dos móviles llegan a las mismas compras con los mismos ajustes.
 */
object SavebackYRedondeos {

    /** Prefijo del ajuste de cada persona en `shared_settings`; el valor es el ISIN. Sin fila (o borrada), apagado. */
    const val PREFIJO_ETF = "cartera.saveback.etf:"

    /** Prefijo de cada Saveback invertido en `shared_settings`: `cartera.saveback:<persona>:<fecha>:<céntimos>`. */
    const val PREFIJO_SAVEBACK = "cartera.saveback:"

    /** El id de movimiento de la compra de un Saveback, que no tiene movimiento: `saveback:<fecha>:<céntimos>`. */
    const val PREFIJO_COMPRA = "saveback:"

    /**
     * Trade Republic invierte el Saveback una vez al mes: el mismo importe a menos de estos días es la misma notificación
     * dada otra vez (Android la repite al actualizarla), no otro Saveback.
     */
    const val DIAS_REPETIDO = 7L

    /** Un Saveback que Trade Republic dice haber invertido: de [persona], el día [fecha], por [importe]. */
    data class Saveback(val persona: Persona, val fecha: LocalDate, val importe: Dinero) {
        /** Su id en `shared_settings`. Lleva todo lo que se sabe: así apuntarlo dos veces no cambia nada. */
        val id: String get() = "$PREFIJO_SAVEBACK${persona.id}:$fecha:${importe.centimos}"

        /** El id de movimiento de su compra en `purchases`. */
        val compraId: String get() = "$PREFIJO_COMPRA$fecha:${importe.centimos}"
    }

    /** El id del ajuste de [persona] en `shared_settings`. */
    fun idEtf(persona: Persona): String = PREFIJO_ETF + persona.id

    /** El ETF elegido por cada persona, de los ajustes compartidos (id → valor). Quien no lo ha elegido no sale. */
    fun etfs(ajustes: Map<String, String>): Map<Persona, String> =
        Persona.entries.mapNotNull { p -> ajustes[idEtf(p)]?.trim()?.takeIf { it.isNotEmpty() }?.let { p to it } }.toMap()

    /** Los Saveback apuntados, de los ajustes compartidos (id → valor). Lo que no se entiende se ignora. */
    fun savebacks(ajustes: Map<String, String>): List<Saveback> = ajustes.keys.mapNotNull(::deId)

    /** El Saveback de un id de `shared_settings`; null si no es uno. */
    fun deId(id: String): Saveback? {
        if (!id.startsWith(PREFIJO_SAVEBACK)) return null
        val partes = id.removePrefix(PREFIJO_SAVEBACK).split(':')
        if (partes.size != 3) return null
        val persona = Persona.entries.firstOrNull { it.id == partes[0] } ?: return null
        val fecha = runCatching { LocalDate.parse(partes[1]) }.getOrNull() ?: return null
        val centimos = partes[2].toLongOrNull()?.takeIf { it > 0 } ?: return null
        return Saveback(persona, fecha, Dinero(centimos))
    }

    private val REDONDEO = Regex("redondeo|round ?-?ups?\\b|aufrund|aufgerundet")
    private val SAVEBACK = Regex("saveback")

    /**
     * Si el concepto de la salida [m] dice que es un redondeo o un Saveback: no es la ejecución de ningún plan (no es
     * candidata a plan detectado), no lleva comisión y, con el ajuste, va al ETF elegido salvo que el concepto diga otro.
     */
    fun vaAlEtfElegido(m: Movimiento): Boolean {
        val texto = texto(m)
        return texto.isNotEmpty() && (REDONDEO.containsMatchIn(texto) || SAVEBACK.containsMatchIn(texto))
    }

    private fun esSaveback(m: Movimiento): Boolean = SAVEBACK.containsMatchIn(texto(m))

    private fun texto(m: Movimiento): String = Texto.normalizar(listOfNotNull(m.descripcion, m.contraparte).joinToString(" "))

    /** Si la compra es la de un Saveback (no sale de ningún movimiento). */
    fun esSaveback(c: Compra): Boolean = c.movimientoId.startsWith(PREFIJO_COMPRA)

    /** Lo que regaló Trade Republic con el Saveback de [c], por el id de su compra; null si no es la de un Saveback. */
    fun importeDe(c: Compra): Dinero? {
        if (!esSaveback(c)) return null
        return c.movimientoId.substringAfterLast(':').toLongOrNull()?.takeIf { it > 0 }?.let(::Dinero)
    }

    /** Lo que entra en la cartera con [c]: su importe o, si es un Saveback, lo que regala Trade Republic. */
    fun entrado(c: Compra): Dinero = importeDe(c) ?: c.importe

    /**
     * Las compras de los [savebacks] de [persona] en el ETF [isin]: invertido 0, y las participaciones que compra el importe
     * al cierre de ese día (o el último anterior); sin ningún cierre, a coste (que es 0) hasta que llegue uno. No salen:
     * - los de antes del punto de partida de ese ETF o del mismo día ([ComprasAutomaticas.puntoDePartida]), que ya están
     *   en la partida;
     * - el mismo importe a menos de [DIAS_REPETIDO] días de otro ya contado (la misma notificación dada otra vez);
     * - los que el banco ya da como una salida que dice «Saveback» del mismo importe a 3 días o menos ([salidas], las de
     *   inversión de la persona): esa salida ya es su compra.
     */
    fun compras(
        persona: Persona,
        isin: String,
        savebacks: Iterable<Saveback>,
        salidas: List<Movimiento>,
        partida: Iterable<Participaciones>,
        precios: HistoricoPrecios,
    ): List<Compra> {
        val desde = ComprasAutomaticas.puntoDePartida(persona, isin, partida)
        val delBanco = salidas.filter { esSaveback(it) }
        val contados = ArrayList<Saveback>()
        for (s in savebacks.filter { it.persona == persona }.sortedWith(compareBy({ it.fecha }, { it.importe }))) {
            if (desde != null && !s.fecha.isAfter(desde)) continue
            if (contados.any { it.importe == s.importe && dias(it.fecha, s.fecha) < DIAS_REPETIDO }) continue
            if (delBanco.any { -it.importe == s.importe && dias(it.fecha, s.fecha) <= ComprasAutomaticas.DIAS_DESPLAZAMIENTO }) continue
            contados += s
        }
        return contados.map { s ->
            val cierre = precios.cierreEnOAntes(isin, s.fecha)?.takeIf { it.precio.signum() > 0 }
            Compra(
                movimientoId = s.compraId,
                persona = persona,
                isin = isin,
                planId = null,
                fecha = s.fecha,
                importe = Dinero.CERO,
                precio = cierre?.precio,
                fechaPrecio = cierre?.fecha,
                participaciones = cierre?.let { ComprasAutomaticas.participaciones(s.importe.aEuros(), it.precio) },
                asignadaPor = AsignacionCompra.PLAN,
            )
        }
    }

    private fun dias(a: LocalDate, b: LocalDate): Long = kotlin.math.abs(ChronoUnit.DAYS.between(a, b))
}
