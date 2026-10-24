package es.carteraconjunta.app.cartera

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.cartera.FormularioPlan
import es.carteraconjunta.core.inversiones.ConceptoInversion
import es.carteraconjunta.core.inversiones.MotivoEtf
import es.carteraconjunta.core.modelo.Titular
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * Por qué una compra va a su ETF, dicho en una línea: en la lista de compras de Cartera, en la pantalla de un ETF y en el
 * detalle de un movimiento (que es del módulo de movimientos: lo engancha el integrador con estas dos funciones).
 */

/**
 * Por qué la compra va a su ETF: «Por el ISIN del concepto», «Por el plan de los lunes de 25 €», «Elegido a mano». null
 * si no hay nada que decir.
 */
@Composable
fun textoMotivoEtf(motivo: MotivoEtf): String? = when (motivo) {
    MotivoEtf.AMano -> stringResource(R.string.cartera_motivo_a_mano)
    MotivoEtf.SinAsignar -> stringResource(R.string.cartera_motivo_sin_asignar)
    MotivoEtf.Saveback -> stringResource(R.string.cartera_motivo_saveback)
    MotivoEtf.Redondeo -> stringResource(R.string.cartera_motivo_redondeo)
    is MotivoEtf.PorConcepto -> stringResource(
        when (motivo.via) {
            ConceptoInversion.Via.ISIN -> R.string.cartera_motivo_isin
            ConceptoInversion.Via.TICKER -> R.string.cartera_motivo_ticker
            ConceptoInversion.Via.NOMBRE -> R.string.cartera_motivo_nombre
        },
    )
    is MotivoEtf.PorPlan -> {
        val importe = motivo.plan.importe.formatear().replace(",00\u00A0€", "\u00A0€")
        if (motivo.plan.diaFijo) {
            stringResource(R.string.cartera_motivo_plan, FormularioPlan.cuando(motivo.plan.diaSemana), importe)
        } else {
            stringResource(R.string.cartera_motivo_plan_semanal, importe)
        }
    }
}

/**
 * Por qué la compra de la salida [movimientoId] de la cuenta [cuentaId] va a su ETF, para el detalle de un movimiento.
 * null si esa salida no es una compra de ETF (o la cuenta no es de Trade Republic de una persona). Lee de Room fuera del
 * hilo de la pantalla.
 */
suspend fun motivoDeCompra(app: AppConjunta, cuentaId: String, movimientoId: String): MotivoEtf? = withContext(Dispatchers.IO) {
    val dao = app.db.cartera()
    val cuenta = dao.leerCuentas().firstOrNull { it.id == cuentaId }?.aModelo() ?: return@withContext null
    if (!cuenta.esTradeRepublic || cuenta.titular == Titular.CONJUNTA) return@withContext null
    val persona = if (cuenta.titular == Titular.P1) Persona.P1 else Persona.P2
    val compra = dao.compra(persona.id, movimientoId)?.takeIf { !it.borrado }?.aModelo() ?: return@withContext null
    val movimiento = dao.movimientosDe(listOf(cuentaId)).firstOrNull { it.id == movimientoId }?.aModelo()
    val fondos = dao.fondos().map { it.aModelo() }
    val planes = dao.planesConBorrados().filterNot { it.borrado }.mapNotNull { it.aModelo() }
    MotivoEtf.de(compra, movimiento, fondos, planes)
}
