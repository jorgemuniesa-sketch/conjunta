package es.carteraconjunta.app.avisos

import android.content.Context
import androidx.core.content.edit
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.avisos.AvisoInteligente
import es.carteraconjunta.core.avisos.SaldoAvisado
import java.time.LocalDate
import java.time.YearMonth

/**
 * Lo que este móvil recuerda de los avisos inteligentes, en preferencias propias del módulo (no viaja ni va en las
 * copias):
 *
 * - **Hasta dónde se miró** ([marca]): el `rowid` del último movimiento que vio la revisión. Lo que está por encima ha
 *   llegado después. Sin marca (app recién instalada o copia restaurada), la siguiente revisión no avisa de nada.
 * - **Lo ya dicho**: la clave de cada aviso con la hora en que se dio, para no repetirlo. Se olvida a los [DIAS_RECUERDO]
 *   días, cuando ninguna regla puede volver a darlo; y del saldo en negativo, además, el saldo más bajo que se dijo,
 *   para saber si empeora.
 * - **El día**: cuántos avisos sueltos han salido hoy y las líneas del de «Y N avisos más» (lo que ya enseña esa
 *   notificación), para añadirle las siguientes. Se vacía al cambiar de día.
 */
class MemoriaInteligente(context: Context) {

    private val prefs = context.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE)

    /** El `rowid` hasta el que se miró; null si aún no se ha mirado nada. */
    var marca: Long?
        get() = if (prefs.contains(MARCA)) prefs.getLong(MARCA, 0L) else null
        set(valor) = prefs.edit(commit = true) { if (valor == null) remove(MARCA) else putLong(MARCA, valor) }

    /** Tras restaurar una copia: lo que hay ya estaba, y la siguiente revisión empieza de cero sin avisar. */
    fun olvidarMarca() {
        marca = null
    }

    /** Las claves ya dichas con la hora en que se dijeron. */
    fun dichas(): Map<String, Long> = leerPares(DICHAS).mapValues { it.value.toLongOrNull() ?: 0L }

    /** Del saldo en negativo de cada cuenta en [mes], lo que se dijo. */
    fun saldos(mes: YearMonth, cuentas: Collection<String>): Map<String, SaldoAvisado> {
        val dichas = dichas()
        val minimos = leerPares(SALDOS)
        return cuentas.mapNotNull { id ->
            val clave = AvisoInteligente.SaldoEnNegativo.claveDe(id, mes)
            if (clave !in dichas) return@mapNotNull null
            // Sin la cifra no se puede saber si empeora: mejor no volver a avisar ese mes.
            val minimo = minimos[clave]?.toLongOrNull()
            id to SaldoAvisado(Dinero(minimo ?: 0L), peorAvisado = minimo == null || clave + AvisoInteligente.SaldoEnNegativo.PEOR in dichas)
        }.toMap()
    }

    /**
     * Da por dichos [avisos] en [cuando]: sus claves, las que dejan dichas y, del primer aviso del saldo de una cuenta,
     * su saldo más bajo. Lo de hace más de [DIAS_RECUERDO] días se olvida.
     */
    fun recordar(avisos: List<AvisoInteligente>, cuando: Long) {
        if (avisos.isEmpty()) return
        val limite = cuando - DIAS_RECUERDO * DIA_MS
        val dichas = dichas().filterValues { it >= limite }.toMutableMap()
        avisos.forEach { a -> (listOf(a.clave) + a.tambien).forEach { dichas[it] = cuando } }
        val minimos = leerPares(SALDOS).filterKeys { it in dichas }.toMutableMap()
        avisos.filterIsInstance<AvisoInteligente.SaldoEnNegativo>().filter { !it.empeora }
            .forEach { minimos[it.clave] = it.minimo.centimos.toString() }
        prefs.edit(commit = true) {
            putStringSet(DICHAS, dichas.map { (k, v) -> k + SEPARADOR + v }.toSet())
            putStringSet(SALDOS, minimos.map { (k, v) -> k + SEPARADOR + v }.toSet())
        }
    }

    /** Lo que llevan los avisos de [hoy]: cuántos sueltos han salido y lo del de «Y N avisos más». */
    fun delDia(hoy: LocalDate): Dia {
        if (prefs.getString(DIA, null) != hoy.toString()) return Dia(0, 0, emptyList())
        val lineas = prefs.getString(LINEAS_MAS, null)?.split(SALTO)?.filter { it.isNotEmpty() }.orEmpty()
        return Dia(prefs.getInt(ENVIADOS, 0), prefs.getInt(ID_MAS, 0), lineas)
    }

    fun guardarDia(hoy: LocalDate, dia: Dia) = prefs.edit(commit = true) {
        putString(DIA, hoy.toString())
        putInt(ENVIADOS, dia.enviados)
        putInt(ID_MAS, dia.idMas)
        putString(LINEAS_MAS, dia.lineasMas.joinToString(SALTO))
    }

    /**
     * Suma [cuantos] a los avisos sueltos de [hoy]: los del estado del móvil (`RevisionAvisos`) gastan el mismo tope que
     * los inteligentes. Si a la vez corre una revisión inteligente, lo peor es un aviso de más ese día: la diaria
     * (`TrabajoAvisos`) hace las dos seguidas.
     */
    @Synchronized
    fun sumarEnviados(hoy: LocalDate, cuantos: Int) {
        if (cuantos <= 0) return
        val dia = delDia(hoy)
        guardarDia(hoy, dia.copy(enviados = dia.enviados + cuantos))
    }

    /** Un id de notificación para un aviso suelto: van rotando para que uno nuevo no tape a uno sin leer. */
    fun siguienteId(): Int {
        val n = prefs.getInt(SIGUIENTE_ID, 0)
        prefs.edit(commit = true) { putInt(SIGUIENTE_ID, (n + 1) % IDS) }
        return PRIMER_ID + n
    }

    private fun leerPares(clave: String): Map<String, String> =
        prefs.getStringSet(clave, null).orEmpty().mapNotNull { e ->
            val i = e.lastIndexOf(SEPARADOR)
            if (i <= 0) null else e.substring(0, i) to e.substring(i + 1)
        }.toMap()

    /**
     * Lo del día: [enviados] avisos sueltos, y el de «Y N avisos más» con su id ([idMas], 0 si hoy no ha salido) y sus
     * líneas, una por aviso que no cupo.
     */
    data class Dia(val enviados: Int, val idMas: Int, val lineasMas: List<String>)

    companion object {
        /** Días que se recuerda un aviso dado: más que un mes, porque el saldo y los presupuestos van por meses. */
        const val DIAS_RECUERDO = 62L

        /** Los ids de los avisos inteligentes: de 2000 a 2999, lejos de los de los demás avisos. */
        const val PRIMER_ID = 2_000
        private const val IDS = 1_000

        private const val ARCHIVO = "avisos_inteligentes_memoria"
        private const val MARCA = "marca"
        private const val DICHAS = "dichas"
        private const val SALDOS = "saldos"
        private const val DIA = "dia"
        private const val ENVIADOS = "enviados"
        private const val ID_MAS = "id_mas"
        private const val LINEAS_MAS = "lineas_mas"
        private const val SIGUIENTE_ID = "siguiente_id"
        private const val SEPARADOR = '\t'
        private const val SALTO = "\n"
        private const val DIA_MS = 24L * 60 * 60 * 1000
    }
}
