package es.carteraconjunta.app.objetivos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.destacados.fechaCorta
import es.carteraconjunta.app.destacados.nombreDeRecibo
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.core.colchon.Colchon
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
import java.math.BigDecimal

/**
 * El colchón de las cuatro vistas, vivo y calculado fuera del hilo de la pantalla. Mientras llega lo primero vale lo
 * último calculado ([RepositorioColchon.ultimo]) o null.
 */
@Composable
internal fun recordarColchon(app: AppConjunta): State<Map<Vista, Colchon>?> {
    val repo = app.colchon
    val calculo = LocalCalculo.current
    val flujo = remember(repo, calculo) { repo.estado().onEach { repo.ultimo = it }.flowOn(calculo) }
    return flujo.collectAsStateWithLifecycle(repo.ultimo)
}

/**
 * La tarjeta «Vuestro colchón» de Inicio: los meses cubiertos, grandes, con su barra hacia la meta; lo que cuesta vivir
 * un mes y lo que toca apartar al mes para los gastos de cada año, con el próximo. Tocarla abre su pantalla.
 */
@Composable
internal fun ColchonEnInicio(app: AppConjunta, vista: Vista, modifier: Modifier, alAbrir: () -> Unit) {
    val estado = recordarColchon(app).value
    val colchon = estado?.get(vista)
    Tarjeta(modifier, alTocar = alAbrir, separacion = Espacio.m) {
        CabeceraSeccion(
            stringResource(R.string.inicio_tarjeta_colchon),
            icono = R.drawable.ic_objetivo_colchon,
            accion = { TextButton(onClick = alAbrir) { Text(stringResource(R.string.colchon_ver)) } },
        )
        if (colchon == null) {
            Cargando()
            return@Tarjeta
        }
        val coste = colchon.coste
        val meses = colchon.mesesCubiertos
        if (coste == null || meses == null) {
            Text(
                pluralStringResource(R.plurals.colchon_aun_no_se_sabe, colchon.mesesQueFaltan, colchon.mesesQueFaltan),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                stringResource(R.string.colchon_hay_en_cuentas, colchon.liquido.enPantalla()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            MesesCubiertos(colchon, meses)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            FilaColchon(stringResource(R.string.colchon_cuesta_un_mes), coste.total.enPantalla())
        }
        val anuales = colchon.anuales
        val proximo = anuales.proximo
        if (proximo != null) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                FilaColchon(stringResource(R.string.colchon_para_los_anuales), stringResource(R.string.colchon_al_mes, anuales.alMes.enPantalla()))
                Text(
                    stringResource(R.string.colchon_proximo, nombreDeRecibo(proximo), fechaCorta(proximo.siguiente, colchon.hoy)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Los meses cubiertos, grandes, con la barra hacia la meta y lo que falta para ella o que se ha cumplido. */
@Composable
private fun MesesCubiertos(colchon: Colchon, meses: BigDecimal) {
    val cumplida = colchon.metaCumplida
    val color = if (cumplida) Conjunta.colores.positivo else MaterialTheme.colorScheme.primary
    Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
        Text(
            textoMeses(meses),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            stringResource(R.string.colchon_cubiertos),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    BarraColchon(fraccionDeMeta(meses, colchon.meta), color, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
    Text(
        textoMeta(colchon),
        style = MaterialTheme.typography.bodySmall,
        color = if (cumplida) Conjunta.colores.positivo else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Una barra fina y redondeada, la de los objetivos. */
@Composable
internal fun BarraColchon(fraccion: Float, color: Color, fondo: Color) {
    LinearProgressIndicator(
        progress = { fraccion },
        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
        color = color,
        trackColor = fondo,
        drawStopIndicator = {},
        gapSize = 0.dp,
    )
}

/** Una fila de la tarjeta: lo que es a la izquierda y la cifra a la derecha. */
@Composable
private fun FilaColchon(etiqueta: String, valor: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        Text(etiqueta, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(valor, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

// ---- Textos ----

/** `4,2 meses`; sin decimal si es justo («6 meses», «1 mes»). */
@Composable
internal fun textoMeses(meses: BigDecimal): String {
    val justo = meses.stripTrailingZeros().scale() <= 0
    val numero = if (justo) meses.setScale(0).toPlainString() else meses.toPlainString().replace('.', ',')
    val cantidad = if (justo && meses.compareTo(BigDecimal.ONE) == 0) 1 else 2
    return pluralStringResource(R.plurals.colchon_meses, cantidad, numero)
}

/** «Faltan 2.166,16 € para 6 meses» o «Meta de 6 meses cumplida». */
@Composable
internal fun textoMeta(colchon: Colchon): String {
    val falta = colchon.faltaParaLaMeta
    return if (falta == null || colchon.metaCumplida) {
        pluralStringResource(R.plurals.colchon_meta_cumplida, colchon.meta, colchon.meta)
    } else {
        pluralStringResource(R.plurals.colchon_faltan_para_meta, colchon.meta, colchon.meta, falta.enPantalla())
    }
}

/** Cuánto de la meta cubren [meses], de 0 a 1. */
internal fun fraccionDeMeta(meses: BigDecimal, meta: Int): Float =
    if (meta <= 0) 0f else meses.divide(BigDecimal(meta), 3, java.math.RoundingMode.DOWN).toFloat().coerceIn(0f, 1f)
