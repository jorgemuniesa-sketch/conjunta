package es.carteraconjunta.app.bancos

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.BandaPendiente
import es.carteraconjunta.app.ui.componentes.vistaDe
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.CuentaParada
import es.carteraconjunta.core.banco.CuentaPorLeer
import es.carteraconjunta.core.banco.CuentasParadas
import es.carteraconjunta.core.banco.HistorialLecturas
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/*
 * Las cuentas que llevan días sin leerse: qué se dice de ellas y por qué. Lo que falta de un mes sin leer no es un cero.
 */

/** De todas las [cuentas], las que llevan días sin leerse, con el motivo de la última pasada de este móvil. null mientras llega. */
@Composable
internal fun recordarCuentasParadas(app: AppConjunta, cuentas: List<CuentaE>?): List<CuentaParada>? {
    val ahora = ahoraVivo()
    val desde = remember { HistorialLecturas.desde(Instant.now()).toEpochMilli() }
    val filas by remember(app, desde) { app.bancos.repo.lecturasDesde(desde) }.collectAsStateWithLifecycle(null)
    val leidas = filas
    if (cuentas == null || leidas == null) return null
    val nombres = remember(cuentas) { cuentas.map(LectorBancos::nombreCuenta) }
    val lecturas = remember(leidas, nombres) { leidas.map { HistorialLecturas.leer(aPasada(it), nombres) } }
    return remember(cuentas, lecturas, ahora) { CuentasParadas.de(cuentas.map(::porLeer), lecturas, Instant.ofEpochMilli(ahora)) }
}

private fun porLeer(c: CuentaE) = CuentaPorLeer(
    id = c.id,
    enNotas = LectorBancos.nombreCuenta(c),
    ultimaLectura = c.lastSync?.let(Instant::ofEpochMilli),
    estado = EstadoCuenta.entries.firstOrNull { it.id == c.status } ?: EstadoCuenta.ACTIVA,
)

/** Las de [vista]. */
internal fun List<CuentaE>.deVista(vista: Vista): List<CuentaE> =
    filter { c -> Titular.entries.firstOrNull { it.id == c.owner }?.let(vista::incluye) == true }

/**
 * La otra persona, si este móvil no tiene ninguna cuenta suya y sí de quien lo usa ([yo]): el total que se enseña no es el
 * de los dos. null si no falta nadie o si aún no hay cuentas de ninguna persona (de eso se ocupan los primeros pasos).
 */
internal fun quienFalta(cuentas: List<CuentaE>, yo: Persona?): Persona? {
    val estan = Persona.entries.filter { p -> cuentas.any { it.owner == Titular.de(p).id } }
    return Persona.entries.singleOrNull { it !in estan }?.takeIf { it != yo }
}

/**
 * Lo que dice Inicio, en el total y en la vista de [falta], cuando sus cuentas no han llegado a este móvil: que la cifra no
 * las lleva y cómo llegan. Lleva a la sincronización.
 */
@Composable
internal fun AvisoFaltaElOtro(falta: Persona, vista: Vista, emparejado: Boolean, nombre: (Persona) -> String, alSincronizar: () -> Unit) {
    if (vista != Vista.TOTAL && vista != vistaDe(Titular.de(falta))) return
    BandaPendiente(
        stringResource(R.string.bancos_falta_el_otro, nombre(falta)),
        listOfNotNull(
            stringResource(R.string.bancos_falta_el_otro_total).takeIf { vista == Vista.TOTAL },
            stringResource(if (emparejado) R.string.bancos_falta_el_otro_sincronizar else R.string.bancos_falta_el_otro_emparejar),
        ).joinToString(" "),
        alTocar = alSincronizar,
    )
}

/** Desde qué día no se sabe nada de [mes] en [vista], si no se ha leído ninguna de sus cuentas desde que empezó ([CuentasParadas.mesSinLeer]). */
internal fun mesSinLeer(cuentas: List<CuentaE>, vista: Vista, mes: YearMonth, ahora: Long = System.currentTimeMillis()): LocalDate? =
    CuentasParadas.mesSinLeer(cuentas.deVista(vista).map { c -> c.lastSync?.let(Instant::ofEpochMilli) }, mes, Instant.ofEpochMilli(ahora))

/** Como [mesSinLeer], con las cuentas de la app. */
@Composable
internal fun recordarMesSinLeer(app: AppConjunta, vista: Vista, mes: YearMonth): LocalDate? {
    val cuentas by recordarCuentasDeInicio(app)
    val ahora = ahoraVivo()
    return remember(cuentas, vista, mes, ahora) { cuentas?.let { mesSinLeer(it, vista, mes, ahora) } }
}

/** «20 nov», o con el año si no es de este. */
internal fun diaSinLeer(desde: LocalDate): String = Fechas.corta(desde, AppConjunta.hoyMadridFecha())

/**
 * El aviso de Inicio cuando hay cuentas que no se leen: cuáles, desde cuándo, por qué y el botón que lo arregla. Mientras se
 * leen lo dice, sin botón, para no mover la pantalla si al final van bien.
 */
@Composable
internal fun AvisoSinLeer(
    paradas: List<CuentaParada>,
    cuentas: List<CuentaE>,
    leyendo: Boolean,
    nombre: (Persona) -> String,
    alVerCuenta: (String?) -> Unit,
    alActualizar: () -> Unit,
) {
    if (paradas.isEmpty()) return
    val porId = remember(cuentas) { cuentas.associateBy { it.id } }
    val sola = paradas.singleOrNull()?.let { porId[it.id] }
    val dia = diaSinLeer(paradas.minOf { it.desde })
    val motivos = paradas.map { it.motivo }.distinct()
    val verCuenta = paradas.any { !it.seReintenta }
    BandaAviso(
        texto = when {
            leyendo -> stringResource(R.string.inicio_leyendo_bancos)
            motivos.size == 1 -> textoSinLeer(paradas.first(), porId[paradas.first().id], nombre)
            else -> stringResource(R.string.bancos_sin_leer_varios_motivos)
        },
        titulo = if (sola != null) {
            stringResource(R.string.bancos_sin_leer_una, FormatoCuentas.nombre(sola), dia)
        } else {
            pluralStringResource(R.plurals.bancos_sin_leer_varias, paradas.size, paradas.size, dia)
        },
        accion = when {
            leyendo -> null
            !verCuenta -> stringResource(R.string.bancos_actualizar) to alActualizar
            sola != null -> stringResource(R.string.bancos_sin_leer_ver_una) to { alVerCuenta(sola.id) }
            else -> stringResource(R.string.bancos_sin_leer_ver_varias) to { alVerCuenta(null) }
        },
    )
}

/** Por qué no se lee una cuenta y qué hacer. La que tenía que leer el otro móvil lleva su nombre: puede que ya no se use. */
@Composable
internal fun textoSinLeer(parada: CuentaParada, cuenta: CuentaE?, nombre: (Persona) -> String): String {
    val otro = Persona.entries.firstOrNull { it.id == cuenta?.connectedBy }
    return when {
        parada.ajena && otro != null -> stringResource(R.string.bancos_sin_leer_ajena, nombre(otro))
        parada.motivo == null -> stringResource(R.string.bancos_sin_leer_sin_motivo)
        else -> recursoMotivo(parada.motivo!!)?.let { stringResource(it) }
            ?: parada.texto?.replaceFirstChar { it.uppercaseChar() }
            ?: stringResource(R.string.bancos_sin_leer_sin_motivo)
    }
}
