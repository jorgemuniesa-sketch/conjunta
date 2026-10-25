package es.carteraconjunta.app.notificaciones

import androidx.room.withTransaction
import es.carteraconjunta.app.datos.db.AjusteCompartidoE
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.notificaciones.Capturada
import es.carteraconjunta.core.notificaciones.Capturas
import es.carteraconjunta.core.notificaciones.ConceptoDeNotificacion
import es.carteraconjunta.core.notificaciones.ConceptoPuesto
import es.carteraconjunta.core.notificaciones.EmparejarNotificaciones
import es.carteraconjunta.core.notificaciones.FuenteNotificacion
import es.carteraconjunta.core.notificaciones.Lectura
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest
import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * Las notificaciones de Trade Republic y de Google Wallet de este móvil y los conceptos que ponen en los movimientos
 * (ver *Notificaciones de Trade Republic* en docs/PLAN.md).
 *
 * - Lo leído se guarda en [almacen], cifrado y solo en este móvil, hasta que se usa o pasan 60 días.
 * - [ponerConceptos] empareja lo guardado con los movimientos sin texto de la cuenta de Trade Republic de quien usa este
 *   móvil ([yo]) y les escribe el concepto en `movements.description`, que viaja al otro móvil con su sello. Además deja
 *   en `shared_settings` ([ConceptoPuesto]) de dónde salió: así el otro móvil lo enseña y, si una lectura del banco lo
 *   pisó antes de recibirlo, cualquiera de los dos lo vuelve a poner.
 * - Nunca cambia el identificador de un movimiento ni toca su categoría: quien llama recategoriza después.
 */
class RepositorioNotificaciones(
    private val db: BaseDatos,
    private val almacen: AlmacenNotificaciones,
    private val yo: () -> Persona?,
    private val origen: () -> String,
    private val ahora: () -> Long,
) {
    private val turno = Mutex()

    /** Lo guardado en este móvil, y cada cambio. */
    val capturas: StateFlow<Capturas> get() = almacen.capturas

    /**
     * Apunta una notificación leída de [fuente]: siempre la hora (para enseñar la última leída) y, si se ha entendido o
     * tiene un importe que no se entiende, lo que hay que guardar. [claveAndroid] es la clave de la notificación en
     * Android: solo se guarda un resumen suyo, para no guardar dos veces la misma. [huella] es la del texto de la
     * notificación ([Capturas.huella]): con la misma clave, solo se junta con otra si el texto es el mismo.
     */
    fun anotar(fuente: FuenteNotificacion, claveAndroid: String, hora: Long, lectura: Lectura, huella: String? = null) {
        val clave = resumen(claveAndroid)
        almacen.cambiar { antes ->
            val leida = antes.limpiar(ahora()).leida(fuente, hora)
            when (lectura) {
                is Lectura.Entendida -> if (lectura.leida.tipo.mueveDinero) {
                    leida.anadir(Capturada.de(resumen("$claveAndroid|$hora"), clave, hora, lectura.leida, huella))
                } else {
                    leida
                }
                is Lectura.SinEntender -> leida.anadirSinEntender(lectura.texto, fuente, hora)
                Lectura.Ignorada -> leida
            }
        }
    }

    /** Borra la lista de notificaciones que no se han entendido. */
    fun borrarSinEntender() {
        almacen.cambiar { it.copy(sinEntender = emptyList()) }
    }

    /**
     * Pone los conceptos que faltan. Primero vuelve a poner los ya emparejados (de los dos móviles) en los movimientos
     * que se han quedado sin texto; después empareja lo guardado en este móvil con los movimientos sin texto de su cuenta
     * de Trade Republic. Devuelve cuántos movimientos ha escrito: si son más de cero, hay que recategorizar.
     */
    suspend fun ponerConceptos(): Int = turno.withLock {
        // Con las reglas de ahora, las que no se entendieron pueden entenderse ya.
        val guardadas = almacen.cambiar { it.limpiar(ahora()).releer() }
        val puestos = conceptosPuestos()
        var escritos = reaplicar(puestos)
        val persona = yo() ?: return@withLock escritos
        if (guardadas.entendidas.isEmpty()) return@withLock escritos

        val titular = Titular.de(persona).id
        val cuentas = db.bancos().leerCuentas().filter { Cuenta.esTradeRepublic(it.bank) && it.owner == titular }
        val ocupados = puestos.keys
        val libres = cuentas.flatMap { c ->
            db.bancos().movimientosDeCuenta(c.id).filter { sinTexto(it) && (it.accountId to it.id) !in ocupados }.mapNotNull(::libre)
        }
        val parejas = EmparejarNotificaciones.emparejar(guardadas.entendidas, libres)
        if (parejas.isEmpty()) return@withLock escritos

        val usadas = HashSet<String>()
        db.withTransaction {
            for (p in parejas) {
                if (escribir(p.capturada, p.movimiento.cuentaId, p.movimiento.id)) {
                    usadas += p.capturada.id
                    escritos++
                }
            }
        }
        almacen.cambiar { it.sinUsadas(usadas) }
        escritos
    }

    /**
     * Escribe el concepto de [capturada] en el movimiento [id] de [cuentaId] y deja de dónde salió, con su sello: como si
     * se hubieran emparejado solos. Se mira otra vez el movimiento, dentro de la transacción de quien llama: una lectura
     * del banco o el otro móvil pudo escribirlo. false si ya tiene texto o no está.
     */
    private suspend fun escribir(capturada: Capturada, cuentaId: String, id: String): Boolean {
        val leida = capturada.leida() ?: return false
        val actual = db.bancos().movimientos(cuentaId, listOf(id)).singleOrNull() ?: return false
        if (!sinTexto(actual)) return false
        val t = ahora()
        val o = origen()
        val descripcion = ConceptoDeNotificacion.de(leida)
        db.bancos().guardarMovimientos(listOf(actual.copy(description = descripcion, actualizadoEn = t, origen = o)))
        val puesto = ConceptoPuesto(descripcion, capturada.hora, leida.fuente.id, leida.tipo.id)
        db.ajustesCompartidos().guardar(AjusteCompartidoE(ConceptoPuesto.id(cuentaId, id), puesto.aTexto(), t, o))
        return true
    }

    /**
     * Las notificaciones de este móvil que esperan su movimiento y se pueden poner a mano en el movimiento sin texto [id] de
     * [cuentaId] ([EmparejarNotificaciones.candidatas]): solo si es de la cuenta de Trade Republic de quien usa este móvil
     * ([yo]), que es de donde son sus notificaciones. [capturas] es lo guardado ([capturas]); vacío si no toca.
     */
    suspend fun candidatas(capturas: Capturas, cuentaId: String, id: String): List<Capturada> {
        if (capturas.entendidas.isEmpty()) return emptyList()
        val libre = libreDeEsteMovil(cuentaId, id) ?: return emptyList()
        return EmparejarNotificaciones.candidatas(capturas.entendidas, libre)
    }

    /**
     * Pone a mano la notificación [capturadaId] en el movimiento sin texto [id] de [cuentaId]: queda igual que si se
     * hubieran emparejado solos (su concepto con su sello, que viaja al otro móvil, y de dónde salió) y la notificación
     * deja de esperar. false si ya no se puede: la notificación ya no espera, o el movimiento ya tiene texto o no es de la
     * cuenta de Trade Republic de este móvil. Quien llama recategoriza después.
     */
    suspend fun asignar(capturadaId: String, cuentaId: String, id: String): Boolean = turno.withLock {
        val capturada = almacen.capturas.value.entendidas.firstOrNull { it.id == capturadaId } ?: return@withLock false
        if (libreDeEsteMovil(cuentaId, id) == null) return@withLock false
        val escrito = db.withTransaction { escribir(capturada, cuentaId, id) }
        if (escrito) almacen.cambiar { it.sinUsadas(setOf(capturadaId)) }
        escrito
    }

    /** El movimiento [id] de [cuentaId] como libre para una notificación de este móvil, o null si no lo es. */
    private suspend fun libreDeEsteMovil(cuentaId: String, id: String): EmparejarNotificaciones.Libre? {
        val persona = yo() ?: return null
        val cuenta = db.bancos().cuenta(cuentaId)?.takeIf { !it.borrado } ?: return null
        if (!Cuenta.esTradeRepublic(cuenta.bank) || cuenta.owner != Titular.de(persona).id) return null
        val m = db.bancos().movimientos(cuentaId, listOf(id)).singleOrNull()?.takeIf(::sinTexto) ?: return null
        return libre(m)
    }

    /** Los conceptos puestos por notificaciones, por cuenta y movimiento. */
    private suspend fun conceptosPuestos(): Map<Pair<String, String>, ConceptoPuesto> =
        db.ajustesCompartidos().leer().asSequence()
            .filter { it.id.startsWith(ConceptoPuesto.PREFIJO) }
            .mapNotNull { fila ->
                val movimiento = ConceptoPuesto.movimientoDe(fila.id.removePrefix(ConceptoPuesto.PREFIJO)) ?: return@mapNotNull null
                ConceptoPuesto.deTexto(fila.value)?.let { movimiento to it }
            }
            .toMap()

    /**
     * Vuelve a poner el concepto de [puestos] en los movimientos que lo han perdido: el otro móvil leyó el banco antes de
     * recibirlo y su fila, sin texto y más reciente, ganó al juntarse. Lo que el banco o el CSV hayan escrito se respeta.
     */
    private suspend fun reaplicar(puestos: Map<Pair<String, String>, ConceptoPuesto>): Int {
        if (puestos.isEmpty()) return 0
        return db.withTransaction {
            val t = ahora()
            val o = origen()
            val cambios = puestos.entries.groupBy({ it.key.first }, { it.key.second to it.value }).flatMap { (cuenta, deLaCuenta) ->
                val porId = deLaCuenta.toMap()
                porId.keys.chunked(TROZO).flatMap { db.bancos().movimientos(cuenta, it) }
                    .filter { !it.borrado && sinTexto(it) }
                    .mapNotNull { m -> porId[m.id]?.let { m.copy(description = it.descripcion, actualizadoEn = t, origen = o) } }
            }
            if (cambios.isNotEmpty()) db.bancos().guardarMovimientos(cambios)
            cambios.size
        }
    }

    private fun libre(m: MovimientoE): EmparejarNotificaciones.Libre? = try {
        EmparejarNotificaciones.Libre(m.accountId, m.id, LocalDate.parse(m.date), m.amountCents)
    } catch (e: DateTimeParseException) {
        null
    }

    companion object {
        /** SQLite admite 999 variables por consulta. */
        private const val TROZO = 500

        /** Un movimiento vivo sin ningún texto: ni concepto, ni contraparte (los de Trade Republic llegan así). */
        fun sinTexto(m: MovimientoE): Boolean = !m.borrado && m.description.isBlank() && m.counterparty.isNullOrBlank()

        /**
         * Pasa los conceptos puestos de los movimientos que el banco ha dado de baja a los que los sustituyen (ver
         * `ConciliarLectura`): el nuevo hereda el concepto, y aquí también su origen. Lo llama la lectura del banco
         * dentro de su transacción. [herederos] va del movimiento nuevo al que sustituye.
         */
        suspend fun heredar(db: BaseDatos, origen: () -> String, ahora: () -> Long, cuentaId: String, herederos: Map<String, String>) {
            if (herederos.isEmpty()) return
            val dao = db.ajustesCompartidos()
            for ((nuevo, anterior) in herederos) {
                val fila = dao.buscar(ConceptoPuesto.id(cuentaId, anterior))?.takeIf { !it.borrado } ?: continue
                val t = ahora()
                val o = origen()
                dao.guardar(AjusteCompartidoE(ConceptoPuesto.id(cuentaId, nuevo), fila.value, t, o))
                dao.guardar(fila.copy(actualizadoEn = t, origen = o, borrado = true))
            }
        }

        /** Un resumen de una clave de Android: lo justo para reconocerla, sin guardarla. */
        private fun resumen(texto: String): String =
            MessageDigest.getInstance("SHA-256").digest(texto.toByteArray(Charsets.UTF_8)).take(12)
                .joinToString("") { "%02x".format(it) }
    }
}
