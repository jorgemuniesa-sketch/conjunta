package es.carteraconjunta.app.destacados

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.VisualCategoria
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.Destacado
import es.carteraconjunta.core.analisis.Destacados
import es.carteraconjunta.core.analisis.Gravedad
import es.carteraconjunta.core.modelo.Cuenta

/**
 * La tarjeta «Destacado» con lo ya calculado de una vista: como mucho [Destacados.MAXIMO] hechos, cada uno con su
 * icono del color de su gravedad, su frase y sus cifras. Toda la tarjeta lleva a Movimientos. Sin nada que destacar,
 * no pinta nada.
 */
@Composable
internal fun DestacadosDeVista(datos: InicioDeVista, modifier: Modifier = Modifier, alAbrirMovimientos: (() -> Unit)? = null) {
    val lista = datos.destacados.take(Destacados.MAXIMO)
    if (lista.isEmpty()) return
    val flecha: (@Composable () -> Unit)? = if (alAbrirMovimientos == null) {
        null
    } else {
        {
            Icon(
                painterResource(R.drawable.ic_chevron_derecha),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
    Tarjeta(modifier, alTocar = alAbrirMovimientos, separacion = Espacio.l) {
        CabeceraSeccion(stringResource(R.string.destacados_titulo), accion = flecha)
        lista.forEach { FilaDestacado(it, datos.cuentas) }
    }
}

@Composable
private fun FilaDestacado(destacado: Destacado, cuentas: Map<String, Cuenta>) {
    val texto = textoDe(destacado, cuentas)
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCirculo(
            iconoDe(destacado),
            colorDe(destacado.gravedad),
            tamano = 40.dp,
            // El color no es la única pista: el icono dice también de qué clase de noticia se trata.
            descripcion = stringResource(nombreDe(destacado.gravedad)),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(texto.titulo, style = MaterialTheme.typography.titleSmall)
            if (texto.detalle != null) {
                Text(texto.detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** La frase de un destacado: el hecho, y debajo las cifras que lo sostienen. */
internal data class TextoDestacado(val titulo: String, val detalle: String?)

/** Redacta [destacado] con sus datos. Los importes pasan por [enPantalla], para que se puedan ocultar. */
@Composable
@ReadOnlyComposable
internal fun textoDe(destacado: Destacado, cuentas: Map<String, Cuenta>): TextoDestacado = when (destacado) {
    is Destacado.SaldoNegativo -> {
        val cuenta = nombreDeCuenta(cuentas[destacado.cuentaId])
        when {
            !destacado.yaEnNegativo -> TextoDestacado(
                stringResource(R.string.destacados_saldo_negativo_titulo, cuenta),
                stringResource(R.string.destacados_saldo_negativo_detalle, destacado.dia.dayOfMonth, destacado.minimo.enFrase()),
            )
            destacado.minimo < destacado.saldoHoy -> TextoDestacado(
                stringResource(R.string.destacados_saldo_ya_negativo_titulo, cuenta),
                stringResource(R.string.destacados_saldo_ya_negativo_detalle_previsto, destacado.saldoHoy.enFrase(), destacado.minimo.enFrase()),
            )
            else -> TextoDestacado(
                stringResource(R.string.destacados_saldo_ya_negativo_titulo, cuenta),
                stringResource(R.string.destacados_saldo_ya_negativo_detalle, destacado.saldoHoy.enFrase()),
            )
        }
    }
    is Destacado.PresupuestoSuperado -> TextoDestacado(
        destacado.categoria?.let { stringResource(R.string.destacados_presupuesto_superado_titulo, it.nombre) }
            ?: stringResource(R.string.destacados_presupuesto_total_superado_titulo),
        stringResource(R.string.destacados_presupuesto_superado_detalle, destacado.gastado.enFrase(), destacado.limite.enFrase()),
    )
    is Destacado.PresupuestoEnRiesgo -> TextoDestacado(
        destacado.categoria?.let { stringResource(R.string.destacados_presupuesto_riesgo_titulo, it.nombre) }
            ?: stringResource(R.string.destacados_presupuesto_total_riesgo_titulo),
        stringResource(R.string.destacados_presupuesto_riesgo_detalle, destacado.prevision.enFrase(), destacado.limite.enFrase()),
    )
    is Destacado.IngresoRetrasado -> TextoDestacado(
        stringResource(
            R.string.destacados_ingreso_retrasado_titulo,
            FormatoDestacados.concepto(destacado.nombre) ?: stringResource(R.string.proximos_ingreso_sin_concepto),
        ),
        stringResource(R.string.destacados_ingreso_retrasado_detalle, destacado.dia.dayOfMonth, aproximado(destacado.importe.enFrase(), destacado.variable)),
    )
    is Destacado.RitmoDeGasto -> TextoDestacado(
        stringResource(
            if (destacado.diferencia.centimos > 0) R.string.destacados_ritmo_mas_titulo else R.string.destacados_ritmo_menos_titulo,
            porCiento(FormatoDestacados.enteros(destacado.porcentaje)),
        ),
        stringResource(R.string.destacados_ritmo_detalle, destacado.gastado.enFrase(), destacado.media.enFrase()),
    )
    is Destacado.CategoriaDesviada -> TextoDestacado(
        stringResource(
            if (destacado.diferencia.centimos > 0) R.string.destacados_categoria_mas_titulo else R.string.destacados_categoria_menos_titulo,
            destacado.categoria.nombre,
            FormatoDestacados.sinSigno(destacado.diferencia).enFrase(),
        ),
        stringResource(R.string.destacados_categoria_detalle, destacado.gastado.enFrase(), destacado.media.enFrase()),
    )
    is Destacado.ReciboMasCaro -> TextoDestacado(
        stringResource(
            R.string.destacados_recibo_titulo,
            FormatoDestacados.concepto(destacado.nombre) ?: stringResource(R.string.proximos_cargo_sin_concepto),
            porCiento(FormatoDestacados.enteros(destacado.porcentaje)),
        ),
        stringResource(R.string.destacados_recibo_detalle, destacado.importe.enFrase(), destacado.habitual.enFrase()),
    )
    is Destacado.ReciboSube -> TextoDestacado(
        stringResource(
            R.string.destacados_sube_titulo,
            FormatoDestacados.concepto(destacado.nombre) ?: stringResource(R.string.proximos_cargo_sin_concepto),
            destacado.ahora.enFrase(),
        ),
        if (destacado.cadaMeses == 1) {
            stringResource(R.string.destacados_sube_detalle_mes, destacado.diferencia.enFrase(), destacado.antes.enFrase())
        } else {
            stringResource(R.string.destacados_sube_detalle_ano, destacado.alAno.enFrase(), destacado.antes.enFrase())
        },
    )
    is Destacado.RecurrenteNuevo -> TextoDestacado(
        stringResource(
            R.string.destacados_nuevo_titulo,
            FormatoDestacados.concepto(destacado.nombre) ?: stringResource(R.string.proximos_cargo_sin_concepto),
        ),
        stringResource(R.string.destacados_nuevo_detalle, destacado.importe.enFrase(), destacado.alAno.enFrase()),
    )
    is Destacado.CierreDelMesAnterior -> {
        val mes = FormatoDestacados.mes(destacado.mes)
        val cifras = stringResource(R.string.destacados_cierre_detalle, destacado.ingresos.enFrase(), destacado.gastos.enFrase())
        val tasa = destacado.tasaAhorro
        when {
            destacado.ahorro.centimos > 0 -> TextoDestacado(
                stringResource(R.string.destacados_cierre_ahorro_titulo, mes, destacado.ahorro.enFrase()),
                if (tasa != null) stringResource(R.string.destacados_cierre_ahorro_detalle, porCiento(FormatoDestacados.enteros(tasa))) else cifras,
            )
            destacado.ahorro.centimos < 0 -> TextoDestacado(
                stringResource(R.string.destacados_cierre_negativo_titulo, mes, FormatoDestacados.sinSigno(destacado.ahorro).enFrase()),
                cifras,
            )
            else -> TextoDestacado(stringResource(R.string.destacados_cierre_igual_titulo, mes), cifras)
        }
    }
    is Destacado.GastoGrande -> TextoDestacado(
        stringResource(
            R.string.destacados_gasto_grande_titulo,
            FormatoDestacados.concepto(destacado.nombre) ?: stringResource(R.string.proximos_cargo_sin_concepto),
        ),
        stringResource(R.string.destacados_gasto_grande_detalle, destacado.importe.enFrase(), destacado.fecha.dayOfMonth),
    )
    is Destacado.Invertido -> TextoDestacado(
        stringResource(R.string.destacados_invertido_titulo, destacado.importe.enFrase()),
        if (destacado.mesAnterior.centimos > 0) stringResource(R.string.destacados_invertido_detalle, destacado.mesAnterior.enFrase()) else null,
    )
}

/** El importe como va dentro de una frase: se puede ocultar y no se parte entre la cifra y el símbolo del euro. */
@Composable
@ReadOnlyComposable
internal fun Dinero.enFrase(): String = enPantalla().replace(' ', FormatoDestacados.ESPACIO_FIJO)

@Composable
@ReadOnlyComposable
private fun porCiento(enteros: Int): String = stringResource(R.string.destacados_por_ciento, enteros)

/** El icono dice de qué va el destacado: la categoría si la tiene y, si no, su clase. */
@DrawableRes
internal fun iconoDe(destacado: Destacado): Int = when (destacado) {
    is Destacado.SaldoNegativo -> R.drawable.ic_error_circulo
    is Destacado.PresupuestoSuperado -> destacado.categoria?.let(VisualCategoria::icono) ?: R.drawable.ic_etiqueta
    is Destacado.PresupuestoEnRiesgo -> destacado.categoria?.let(VisualCategoria::icono) ?: R.drawable.ic_etiqueta
    is Destacado.IngresoRetrasado -> R.drawable.ic_calendario
    is Destacado.RitmoDeGasto -> if (destacado.diferencia.centimos > 0) R.drawable.ic_flecha_subida else R.drawable.ic_flecha_bajada
    is Destacado.CategoriaDesviada -> VisualCategoria.icono(destacado.categoria)
    is Destacado.ReciboMasCaro -> VisualCategoria.icono(destacado.categoria)
    is Destacado.ReciboSube -> VisualCategoria.icono(destacado.categoria)
    is Destacado.RecurrenteNuevo -> R.drawable.ic_refrescar
    is Destacado.CierreDelMesAnterior -> R.drawable.ic_calendario
    is Destacado.GastoGrande -> VisualCategoria.icono(destacado.categoria)
    is Destacado.Invertido -> R.drawable.ic_cat_inversion
}

/** El color de cada gravedad: rojo, ámbar y verde de la app, y azul para lo que solo es un dato. */
@Composable
@ReadOnlyComposable
internal fun colorDe(gravedad: Gravedad): Color = when (gravedad) {
    Gravedad.ALERTA -> Conjunta.colores.negativo
    Gravedad.AVISO -> Conjunta.colores.estimado
    Gravedad.BUENO -> Conjunta.colores.positivo
    Gravedad.NEUTRO -> Conjunta.colores.serie(1)
}

private fun nombreDe(gravedad: Gravedad): Int = when (gravedad) {
    Gravedad.ALERTA -> R.string.destacados_gravedad_alerta
    Gravedad.AVISO -> R.string.destacados_gravedad_aviso
    Gravedad.BUENO -> R.string.destacados_gravedad_bueno
    Gravedad.NEUTRO -> R.string.destacados_gravedad_neutro
}
