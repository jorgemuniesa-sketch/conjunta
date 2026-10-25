package es.carteraconjunta.app.cartera

import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.SavebackYRedondeos
import es.carteraconjunta.core.notificaciones.FuenteNotificacion
import es.carteraconjunta.core.notificaciones.NotificacionLeida
import es.carteraconjunta.core.notificaciones.TipoNotificacion
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.Instant

/*
 * El Saveback y los redondeos de Trade Republic a un ETF elegido (ver *Saveback y redondeos* en docs/PLAN.md). Las
 * cuentas son de core ([SavebackYRedondeos]); aquí, el ajuste de cada persona y apuntar cada Saveback que avisa Trade
 * Republic. Todo va en `shared_settings` con el prefijo `cartera.`: viaja al otro móvil, que deduce las mismas compras.
 */

/** El ETF al que cada persona lleva el Saveback y los redondeos, y cada cambio (de este móvil o del otro). */
internal val AppConjunta.destinoSaveback: Flow<Map<Persona, String>>
    get() = ajustesCompartidos.leidos.map { SavebackYRedondeos.etfs(it) }.distinctUntilChanged()

internal object SavebackApp {

    /**
     * Lleva el Saveback y los redondeos de [persona] a [isin], o deja de hacerlo con null, y vuelve a deducir las compras:
     * los Saveback ya apuntados desde el último dato real entran (o salen) de la cartera y los redondeos cambian de ETF.
     */
    suspend fun elegir(app: AppConjunta, persona: Persona, isin: String?) {
        val id = SavebackYRedondeos.idEtf(persona)
        if (isin == null) app.ajustesCompartidos.quitar(id) else app.ajustesCompartidos.guardar(id, isin)
        app.ajustesCompartidos.asentar()
        Inversiones.recalcular(app)
    }

    /**
     * Lo que hace la cartera con una notificación entendida de este móvil: si es un Saveback que Trade Republic dice haber
     * invertido, en euros, lo apunta como de quien usa el móvil (la notificación es de su Trade Republic), del día de
     * Madrid en que llegó. Se apunta aunque esa persona no haya elegido ETF: si lo elige más tarde, entra. Apuntar el
     * mismo dos veces no cambia nada. Lo llama el módulo de notificaciones al leer cada una.
     */
    suspend fun alLeerNotificacion(app: AppConjunta, leida: NotificacionLeida, hora: Long) {
        val saveback = deNotificacion(leida, hora, app.preferencias.yo) ?: return
        if (app.ajustesCompartidos.esperar()[saveback.id] != null) return
        app.ajustesCompartidos.guardar(saveback.id, saveback.importe.centimos.toString())
        app.ajustesCompartidos.asentar()
        app.alCambiarMovimientos()
    }

    /** El Saveback que apunta una notificación leída a [hora] en el móvil de [yo]; null si no hay que apuntar nada. */
    internal fun deNotificacion(leida: NotificacionLeida, hora: Long, yo: Persona?): SavebackYRedondeos.Saveback? {
        if (yo == null || leida.tipo != TipoNotificacion.SAVEBACK || leida.fuente != FuenteNotificacion.TRADE_REPUBLIC) return null
        if (leida.moneda != "EUR" || leida.importe.centimos <= 0) return null
        val fecha = Instant.ofEpochMilli(hora).atZone(AppConjunta.MADRID).toLocalDate()
        return SavebackYRedondeos.Saveback(yo, fecha, leida.importe)
    }
}
