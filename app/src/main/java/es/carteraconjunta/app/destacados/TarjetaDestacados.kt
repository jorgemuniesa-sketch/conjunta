package es.carteraconjunta.app.destacados

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.movimientos.DestinoMovimientos
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.Entrar
import es.carteraconjunta.app.ui.componentes.FichaIcono
import es.carteraconjunta.app.ui.componentes.SEPARACION_ICONO
import es.carteraconjunta.app.ui.componentes.Seccion
import es.carteraconjunta.app.ui.componentes.VisualCategoria
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.analisis.CifraDelMes
import es.carteraconjunta.core.analisis.Destacado
import es.carteraconjunta.core.analisis.Destacados
import es.carteraconjunta.core.analisis.Gravedad
import es.carteraconjunta.core.inicio.TarjetaInicio
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import java.time.YearMonth

/**
 * La tarjeta «Destacado» con lo ya calculado de una vista: como mucho [Destacados.MAXIMO] hechos, cada uno con su
 * icono del color de lo que cuenta, su frase y sus cifras. Un destacado de gasto, de ingresos o de inversión se toca (con
 * su chevron) y lleva a esos movimientos en Movimientos ([destinoDe]) con [alAbrir]; los demás solo se leen. Sin nada
 * que destacar, no pinta nada.
 */
@Composable
internal fun DestacadosDeVista(datos: InicioDeVista, modifier: Modifier = Modifier, alAbrir: ((DestinoMovimientos) -> Unit)? = null) {
    val lista = datos.destacados.take(Destacados.MAXIMO)
    if (lista.isEmpty()) return
    Seccion(stringResource(R.string.destacados_titulo), modifier) {
        lista.forEach { d ->
            val destino = if (alAbrir == null) null else destinoDe(d, datos.prevision.mes)
            FilaDestacado(d, datos.cuentas, destino?.let { { alAbrir?.invoke(it) } })
        }
    }
}

/**
 * [destacados] sin lo que ya dice otra tarjeta de Inicio que está a la vista ([visibles]): con «Este mes», el gasto
 * frente a lo habitual (es su frase; si casi todo es de una categoría, se queda la categoría, que es el porqué), el
 * presupuesto del gasto total (su barra y su previsión van ahí) y lo invertido (su cifra); con «Próximos cargos», la
 * cuenta que se quedaría en negativo si su pie ya lo avisa ([enNegativoEnProximos], los ids de esas cuentas). Si la
 * tarjeta que lo dice está oculta, el destacado sí sale: es la única que lo cuenta.
 */
internal fun sinRepetir(destacados: List<Destacado>, visibles: Collection<TarjetaInicio>, enNegativoEnProximos: Set<String>): List<Destacado> {
    val conEsteMes = TarjetaInicio.ESTE_MES in visibles
    val conProximos = TarjetaInicio.PROXIMOS in visibles
    return destacados.mapNotNull { d -> if (conEsteMes && d is Destacado.RitmoDeGasto) d.sobreTodo else d }.filterNot { d ->
        when (d) {
            is Destacado.PresupuestoEnRiesgo -> conEsteMes && d.categoria == null
            is Destacado.PresupuestoSuperado -> conEsteMes && d.categoria == null
            is Destacado.Invertido -> conEsteMes
            is Destacado.SaldoNegativo -> conProximos && d.cuentaId in enNegativoEnProximos
            else -> false
        }
    }
}

/** Un destacado en una fila: el icono de lo que va, el hecho y las cifras que lo sostienen. */
@Composable
private fun FilaDestacado(destacado: Destacado, cuentas: Map<String, Cuenta>, alTocar: (() -> Unit)?) {
    val texto = textoDe(destacado, cuentas, remember { YearMonth.from(AppConjunta.hoyMadridFecha()) })
    Row(
        Modifier
            .fillMaxWidth()
            .then(
                if (alTocar == null) {
                    Modifier
                } else {
                    Modifier.clickable(onClickLabel = stringResource(R.string.destacados_ver_movimientos), role = Role.Button, onClick = alTocar)
                },
            )
            .heightIn(min = 56.dp)
            .padding(horizontal = Espacio.margen, vertical = 10.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // La descripción del icono dice de qué clase de noticia se trata.
        val gravedad = stringResource(nombreDe(destacado.gravedad))
        FichaIcono(iconoDe(destacado), bloqueDe(destacado), Modifier.semantics { contentDescription = gravedad })
        Column(Modifier.weight(1f).padding(start = SEPARACION_ICONO, end = Espacio.s), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(texto.titulo, style = MaterialTheme.typography.titleSmall)
            if (texto.detalle != null) {
                Text(texto.detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (alTocar != null) Entrar()
    }
}

/**
 * Adónde lleva tocar [destacado] en Movimientos, del mes [mes]: el gasto frente a la media y el presupuesto del mes, a
 * los gastos; una categoría, un presupuesto de una categoría, un recibo o un gasto grande, a los movimientos de su
 * categoría; lo invertido, a lo invertido; y el cierre del mes anterior, a cómo salió su ahorro. Un saldo en negativo o
 * un ingreso que no ha llegado no tienen movimientos que enseñar: null.
 */
internal fun destinoDe(destacado: Destacado, mes: YearMonth): DestinoMovimientos? {
    fun deCategoria(c: Categoria?) = if (c == null) DestinoMovimientos.Cifra(CifraDelMes.GASTOS, mes) else DestinoMovimientos.DeCategoria(c, mes)
    return when (destacado) {
        is Destacado.SaldoNegativo, is Destacado.IngresoRetrasado -> null
        is Destacado.PresupuestoSuperado -> deCategoria(destacado.categoria)
        is Destacado.PresupuestoEnRiesgo -> deCategoria(destacado.categoria)
        is Destacado.RitmoDeGasto -> DestinoMovimientos.Cifra(CifraDelMes.GASTOS, mes)
        is Destacado.CategoriaDesviada -> DestinoMovimientos.DeCategoria(destacado.categoria, mes)
        is Destacado.ReciboMasCaro -> deCategoria(destacado.categoria)
        is Destacado.ReciboSube -> deCategoria(destacado.categoria)
        is Destacado.RecurrenteNuevo -> deCategoria(destacado.categoria)
        is Destacado.GastoGrande -> deCategoria(destacado.categoria ?: Categoria.OTROS_GASTOS)
        is Destacado.CierreDelMesAnterior -> DestinoMovimientos.Cifra(CifraDelMes.AHORRO, destacado.mes)
        is Destacado.Invertido -> DestinoMovimientos.Cifra(CifraDelMes.INVERTIDO, mes)
    }
}

/** La frase de un destacado: el hecho, y debajo las cifras que lo sostienen. */
internal data class TextoDestacado(val titulo: String, val detalle: String?)

/** Redacta [destacado] con sus datos. Los importes pasan por [enPantalla], para que se puedan ocultar. */
@Composable
@ReadOnlyComposable
internal fun textoDe(destacado: Destacado, cuentas: Map<String, Cuenta>, mes: YearMonth? = null): TextoDestacado = when (destacado) {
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
        // Si se esperaba en otro mes (la nómina del 30, a día 2), con su fecha entera: «el día 30» se leería como el que viene.
        if (mes == null || YearMonth.from(destacado.dia) == mes) {
            stringResource(R.string.destacados_ingreso_retrasado_detalle, destacado.dia.dayOfMonth, aproximado(destacado.importe.enFrase(), destacado.variable))
        } else {
            stringResource(R.string.destacados_ingreso_retrasado_detalle_fecha, Fechas.corta(destacado.dia), aproximado(destacado.importe.enFrase(), destacado.variable))
        },
    )
    is Destacado.RitmoDeGasto -> TextoDestacado(
        stringResource(
            if (destacado.diferencia.centimos > 0) R.string.destacados_ritmo_mas_titulo else R.string.destacados_ritmo_menos_titulo,
            porCiento(FormatoDestacados.enteros(destacado.porcentaje)),
        ),
        destacado.sobreTodo?.let {
            stringResource(R.string.destacados_ritmo_detalle_categoria, destacado.gastado.enFrase(), destacado.habitual.enFrase(), it.categoria.nombre)
        } ?: stringResource(R.string.destacados_ritmo_detalle, destacado.gastado.enFrase(), destacado.habitual.enFrase()),
    )
    is Destacado.CategoriaDesviada -> TextoDestacado(
        stringResource(
            if (destacado.diferencia.centimos > 0) R.string.destacados_categoria_mas_titulo else R.string.destacados_categoria_menos_titulo,
            destacado.categoria.nombre,
            FormatoDestacados.sinSigno(destacado.diferencia).enFrase(),
        ),
        stringResource(R.string.destacados_categoria_detalle, destacado.gastado.enFrase(), destacado.habitual.enFrase()),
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

/** El bloque de la ficha: el de su categoría si la tiene; si no, el de lo que es: algo que mirar, algo bueno o un dato. */
@Composable
@ReadOnlyComposable
internal fun bloqueDe(destacado: Destacado): Color {
    val categoria = when (destacado) {
        is Destacado.PresupuestoSuperado -> destacado.categoria
        is Destacado.PresupuestoEnRiesgo -> destacado.categoria
        is Destacado.CategoriaDesviada -> destacado.categoria
        is Destacado.ReciboMasCaro -> destacado.categoria
        is Destacado.ReciboSube -> destacado.categoria
        is Destacado.GastoGrande -> destacado.categoria
        else -> null
    }
    val c = Conjunta.colores
    return categoria?.let(VisualCategoria::bloque) ?: when (destacado.gravedad) {
        Gravedad.ALERTA, Gravedad.AVISO -> c.serie(4)
        Gravedad.BUENO -> c.menta
        Gravedad.NEUTRO -> c.serie(6)
    }
}

private fun nombreDe(gravedad: Gravedad): Int = when (gravedad) {
    Gravedad.ALERTA -> R.string.destacados_gravedad_alerta
    Gravedad.AVISO -> R.string.destacados_gravedad_aviso
    Gravedad.BUENO -> R.string.destacados_gravedad_bueno
    Gravedad.NEUTRO -> R.string.destacados_gravedad_neutro
}
