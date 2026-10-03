package es.carteraconjunta.app.objetivos

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.objetivos.Estimacion
import es.carteraconjunta.core.objetivos.IconoObjetivo
import es.carteraconjunta.core.objetivos.Objetivo
import es.carteraconjunta.core.objetivos.Objetivos
import es.carteraconjunta.core.objetivos.ProgresoObjetivo
import es.carteraconjunta.core.objetivos.QueCuenta
import kotlinx.coroutines.flow.flowOn

/*
 * Lo que comparten la tarjeta de Inicio y la pantalla de objetivos: el estado, el dibujo y el color de cada objetivo,
 * la barra y los textos.
 */

/**
 * Cómo van los objetivos, calculado fuera del hilo de la pantalla. null solo hasta el primer cálculo: después se
 * pinta lo último que se supo mientras llega lo nuevo, para que al cambiar de vista en Inicio no parpadee nada.
 */
@Composable
internal fun recordarObjetivos(app: AppConjunta): State<EstadoObjetivos?> {
    val repo = app.objetivos
    val calculo = LocalCalculo.current
    val flujo = remember(repo, calculo) { repo.estado().flowOn(calculo) }
    return flujo.collectAsStateWithLifecycle(repo.ultimo)
}

@DrawableRes
internal fun dibujo(icono: IconoObjetivo): Int = when (icono) {
    IconoObjetivo.META -> R.drawable.ic_objetivo_meta
    IconoObjetivo.CASA -> R.drawable.ic_inicio
    IconoObjetivo.COLCHON -> R.drawable.ic_objetivo_colchon
    IconoObjetivo.VIAJE -> R.drawable.ic_objetivo_viaje
    IconoObjetivo.COCHE -> R.drawable.ic_cat_transporte
    IconoObjetivo.ESTUDIOS -> R.drawable.ic_objetivo_estudios
}

/** El color de cada dibujo: el de la marca para la meta y, para los demás, uno de las series de los gráficos. */
@Composable
@ReadOnlyComposable
internal fun colorDe(icono: IconoObjetivo): Color = when (icono) {
    IconoObjetivo.META -> MaterialTheme.colorScheme.primary
    IconoObjetivo.CASA -> Conjunta.colores.serie(1)
    IconoObjetivo.COLCHON -> Conjunta.colores.serie(4)
    IconoObjetivo.VIAJE -> Conjunta.colores.serie(2)
    IconoObjetivo.COCHE -> Conjunta.colores.serie(3)
    IconoObjetivo.ESTUDIOS -> Conjunta.colores.serie(5)
}

@Composable
internal fun nombreDe(icono: IconoObjetivo): String = stringResource(
    when (icono) {
        IconoObjetivo.META -> R.string.objetivos_icono_meta
        IconoObjetivo.CASA -> R.string.objetivos_icono_casa
        IconoObjetivo.COLCHON -> R.string.objetivos_icono_colchon
        IconoObjetivo.VIAJE -> R.string.objetivos_icono_viaje
        IconoObjetivo.COCHE -> R.string.objetivos_icono_coche
        IconoObjetivo.ESTUDIOS -> R.string.objetivos_icono_estudios
    },
)

/** El color con el que se pinta el progreso: el del objetivo y, cuando está conseguido, el positivo. */
@Composable
@ReadOnlyComposable
internal fun colorDelProgreso(progreso: ProgresoObjetivo): Color =
    if (progreso.cumplido) Conjunta.colores.positivo else colorDe(progreso.objetivo.icono)

/** La barra de un objetivo: se llena hasta lo conseguido y no pasa de llena. */
@Composable
internal fun BarraObjetivo(progreso: ProgresoObjetivo, modifier: Modifier = Modifier, alto: Dp = 8.dp) {
    val color = colorDelProgreso(progreso)
    LinearProgressIndicator(
        progress = { progreso.fraccion },
        modifier = modifier.fillMaxWidth().height(alto).clip(CircleShape),
        color = color,
        trackColor = color.copy(alpha = 0.18f),
        drawStopIndicator = {},
        gapSize = 0.dp,
    )
}

/** La marca de un objetivo conseguido: una marca de verificación y la palabra, en el color positivo. Sin más fiesta. */
@Composable
internal fun MarcaConseguido(modifier: Modifier = Modifier) {
    val c = Conjunta.colores
    Surface(color = c.positivoSuave, contentColor = c.positivo, shape = CircleShape, modifier = modifier) {
        Row(Modifier.padding(start = 6.dp, end = 10.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_check_circulo), contentDescription = null, modifier = Modifier.size(16.dp))
            Text(
                stringResource(R.string.objetivos_conseguido),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

internal fun nombreDeCuenta(cuenta: Cuenta): String = cuenta.alias?.takeIf { it.isNotBlank() } ?: cuenta.nombre

/** Lo que cuenta para el objetivo, en pocas palabras: «Todo el patrimonio», «Solo las cuentas» o el nombre de la cuenta. */
@Composable
internal fun textoQueCuenta(objetivo: Objetivo, cuentas: List<Cuenta>): String = when (objetivo.queCuenta) {
    QueCuenta.TODO -> stringResource(R.string.objetivos_cuenta_todo)
    QueCuenta.CUENTAS -> stringResource(R.string.objetivos_cuenta_cuentas)
    QueCuenta.CARTERA -> stringResource(R.string.objetivos_cuenta_cartera)
    QueCuenta.CUENTA -> cuentas.firstOrNull { it.id == objetivo.cuentaId }?.let(::nombreDeCuenta)
        ?: stringResource(R.string.objetivos_cuenta_perdida)
}

/**
 * A dónde lleva el ritmo de los últimos tres meses, en una frase. null si no hay nada que decir. A los dos se les
 * habla de vosotros; de un objetivo de una sola persona se habla sin sujeto, porque puede leerlo la otra.
 */
@Composable
internal fun textoRitmo(progreso: ProgresoObjetivo): String? {
    val ritmo = progreso.ritmo ?: return null
    val deLosDos = progreso.objetivo.vista == Vista.TOTAL || progreso.objetivo.vista == Vista.CONJUNTA
    val alMes = importeEnPantalla(ritmo.alMes.formatear())
    return when (val e = ritmo.estimacion) {
        is Estimacion.Llega -> stringResource(
            when {
                e.aTiempo == true && deLosDos -> R.string.objetivos_ritmo_a_tiempo_los_dos
                e.aTiempo == true -> R.string.objetivos_ritmo_a_tiempo
                deLosDos -> R.string.objetivos_ritmo_llega_los_dos
                else -> R.string.objetivos_ritmo_llega
            },
            alMes,
            Formato.mesLargo(e.mes),
        )
        is Estimacion.NoLlega -> stringResource(R.string.objetivos_ritmo_no_llega, alMes, importeEnPantalla(e.faltarian.formatear()))
        Estimacion.SinCrecer -> stringResource(R.string.objetivos_ritmo_sin_crecer)
        Estimacion.Lejos -> stringResource(R.string.objetivos_ritmo_lejos, alMes, Objetivos.ANOS_LEJOS)
    }
}
