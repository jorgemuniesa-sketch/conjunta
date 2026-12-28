package es.carteraconjunta.app.analisis

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.bancos.recordarMesSinLeer
import es.carteraconjunta.app.movimientos.DibujoDelMes
import es.carteraconjunta.app.movimientos.NombreVisible
import es.carteraconjunta.app.movimientos.RepartoPorCategoria
import es.carteraconjunta.app.movimientos.accionDe
import es.carteraconjunta.app.movimientos.fraseDelMes
import es.carteraconjunta.app.movimientos.fraseSinLeer
import es.carteraconjunta.app.movimientos.sinNada
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.AyudaPlegada
import es.carteraconjunta.app.ui.componentes.Cifra
import es.carteraconjunta.app.ui.componentes.Cifras
import es.carteraconjunta.app.ui.componentes.EntradaMenu
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.FilaMenu
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.Hueso
import es.carteraconjunta.app.ui.componentes.HuesoDeFila
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.Raya
import es.carteraconjunta.app.ui.componentes.Seccion
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.core.analisis.AnalisisMes
import es.carteraconjunta.core.analisis.CifraDelMes
import es.carteraconjunta.core.analisis.Comercio
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.pantallas.Disposicion
import es.carteraconjunta.core.pantallas.SeccionAnalisis
import java.time.YearMonth
import java.time.LocalDate

/**
 * El análisis de un mes, en una columna que se desplaza: el mes en una frase con su dibujo, en qué se ha ido, los topes, dónde
 * más se ha gastado, los últimos 12 meses y la entrada al año.
 *
 * Todo se toca: una cifra llama a [alVerCifra], una categoría a [alVerCategoria], un comercio a [alVerComercio] y la última
 * fila a [alVerAno]. [nombre] es el de la vista, para la frase.
 *
 * Las secciones salen en el orden de [disposicion] y sin las que la persona haya ocultado; las que no son de aquí (los
 * topes y los últimos 12 meses) las pinta [extra] en su sitio. Sin ninguna del análisis a la vista, no se calcula. Al
 * final, [personalizar] (el acceso para elegirlas).
 */
@Composable
fun PantallaAnalisis(
    app: AppConjunta,
    vista: Vista,
    mes: YearMonth,
    modifier: Modifier = Modifier,
    nombre: String = "",
    alVerCategoria: (Categoria) -> Unit = {},
    alVerComercio: (Comercio) -> Unit = {},
    alVerCifra: ((CifraDelMes) -> Unit)? = null,
    alVerAno: (() -> Unit)? = null,
    disposicion: Disposicion<SeccionAnalisis> = Disposicion.deFabrica(SeccionAnalisis.entries),
    extra: (@Composable (SeccionAnalisis) -> Unit)? = null,
    personalizar: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val visibles = disposicion.visibles
    val delAnalisis = visibles.filter { it in DEL_ANALISIS }
    val analisis = if (delAnalisis.isEmpty()) null else recordarAnalisis(app, vista, mes).value
    // Un mes en el que los bancos no se han leído: ni cifras ni topes, que darían todo por sin gastar.
    val sinLeerDesde = recordarMesSinLeer(app, vista, mes).takeIf { analisis?.resumen?.totales?.sinNada == true }
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Espacio.margen)
            .padding(top = Espacio.l, bottom = Espacio.xl),
        verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones),
    ) {
        visibles.forEach { seccion ->
            when {
                seccion == SeccionAnalisis.ANO -> if (alVerAno != null) EntradaAlAno(mes.year, alVerAno)
                seccion == SeccionAnalisis.PRESUPUESTOS && sinLeerDesde != null -> Unit
                seccion !in DEL_ANALISIS -> extra?.invoke(seccion)
                // Mientras se calcula, un solo «cargando» en el sitio de la primera sección del análisis.
                analisis == null -> if (seccion == delAnalisis.first()) CargandoAnalisis()
                else -> when (seccion) {
                    SeccionAnalisis.RESUMEN -> ResumenMensual(analisis, nombre = nombre, sinLeerDesde = sinLeerDesde, alVerCifra = alVerCifra)
                    SeccionAnalisis.CATEGORIAS -> RepartoPorCategoria(
                        titulo = stringResource(R.string.analisis_en_que_se_va),
                        porCategoria = analisis.resumen.totales.gastosPorCategoria,
                        alAbrir = alVerCategoria,
                        subtitulo = stringResource(R.string.analisis_en_que_se_va_ayuda).takeIf { analisis.resumen.mesesMedia > 0 },
                        deMedia = analisis.resumen.categorias.mapNotNull { c -> c.vsMedia?.let { c.categoria to it.referencia } }.toMap(),
                        bizumSinGasto = analisis.resumen.totales.bizumSinGasto,
                    )
                    SeccionAnalisis.COMERCIOS -> TopComercios(analisis.comercios, alVerComercio)
                    else -> Unit
                }
            }
        }
        personalizar?.invoke(this)
    }
}

/** Las secciones que salen del análisis del mes: si no se ve ninguna, no se calcula. */
private val DEL_ANALISIS = setOf(SeccionAnalisis.RESUMEN, SeccionAnalisis.CATEGORIAS, SeccionAnalisis.COMERCIOS)

/**
 * El mes en una frase, su dibujo frente a lo habitual y sus cifras. Con [alVerCifra], cada una se toca para ver de dónde
 * sale. En el mes en curso, la última fila dice a cuánto llegaría el gasto a fin de mes. De un mes sin leer ([sinLeerDesde],
 * el día de la última lectura) solo dice eso.
 */
@Composable
fun ResumenMensual(
    analisis: AnalisisMes,
    modifier: Modifier = Modifier,
    nombre: String = "",
    sinLeerDesde: LocalDate? = null,
    alVerCifra: ((CifraDelMes) -> Unit)? = null,
) {
    val t = analisis.resumen.totales
    val acumulado = analisis.acumulado
    fun abrir(cifra: CifraDelMes): (() -> Unit)? = alVerCifra?.let { { it(cifra) } }
    Tarjeta(modifier, separacion = Espacio.l) {
        if (sinLeerDesde != null) {
            Frase(fraseSinLeer(analisis.mes, sinLeerDesde))
            return@Tarjeta
        }
        Frase(fraseDelMes(analisis.vista, nombre, t.gastos, analisis.habitual, acumulado.actual.size, analisis.mes.takeUnless { analisis.enCurso }, t.gastosDeCategorias))
        if (t.gastos.centimos > 0) {
            val ver = accionDe(CifraDelMes.GASTOS)
            val alTocar = abrir(CifraDelMes.GASTOS)
            DibujoDelMes(
                acumulado,
                analisis.habitual,
                analisis.vista,
                if (alTocar == null) Modifier else Modifier.clickable(interactionSource = null, indication = null, onClickLabel = ver, role = Role.Button, onClick = alTocar),
            )
        }
        Cifras(
            listOfNotNull(
                Cifra(stringResource(R.string.mes_entra), importeEnPantalla(FormatoAnalisis.eurosRedondos(t.ingresos)), accion = accionDe(CifraDelMes.INGRESOS), alTocar = abrir(CifraDelMes.INGRESOS)),
                Cifra(
                    stringResource(R.string.analisis_ahorro),
                    importeEnPantalla(FormatoAnalisis.eurosRedondosConSigno(t.ahorro)),
                    // La parte de lo que entra que se ha ahorrado: con el mes a medias, o en negativo, no dice nada.
                    nota = analisis.resumen.tasaAhorro?.takeIf { !analisis.enCurso && it.signum() > 0 }?.let { stringResource(R.string.analisis_del_ingreso, FormatoAnalisis.entero(it)) },
                    accion = accionDe(CifraDelMes.AHORRO),
                    alTocar = abrir(CifraDelMes.AHORRO),
                ),
                Cifra(stringResource(R.string.movimientos_invertido), importeEnPantalla(FormatoAnalisis.eurosRedondos(t.invertido)), accion = accionDe(CifraDelMes.INVERTIDO), alTocar = abrir(CifraDelMes.INVERTIDO))
                    .takeIf { t.invertido.centimos > 0 },
            ),
        )
        val proyeccion = acumulado.proyeccion
        if (proyeccion != null && acumulado.actual.size < acumulado.diasMes) {
            Column {
                Frase(
                    stringResource(R.string.analisis_prevision_texto, importeEnPantalla(FormatoAnalisis.eurosRedondos(proyeccion.estimada))),
                    estilo = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
                )
                // Si mandan los recibos que faltan (la hipoteca del 28 a día 25), se dice, plegado tras su (i).
                proyeccion.porRecibos?.let { recibos ->
                    AyudaPlegada(
                        stringResource(R.string.analisis_prevision_recibos_ayuda),
                        etiqueta = stringResource(R.string.analisis_prevision_recibos, recibos.enPantalla()),
                    )
                }
            }
        }
    }
}

/** Los cinco comercios o personas donde más se ha gastado en el mes. Tocar uno abre sus movimientos ([alVer]). */
@Composable
fun TopComercios(comercios: List<Comercio>, alVer: (Comercio) -> Unit, modifier: Modifier = Modifier) {
    if (comercios.isEmpty()) return
    val verMovimientos = stringResource(R.string.analisis_ver_movimientos)
    Seccion(stringResource(R.string.analisis_comercios_titulo), modifier) {
        comercios.forEach { c ->
            FilaLibro(
                titulo = c.nombre.ifBlank { stringResource(R.string.analisis_sin_concepto) }.let(NombreVisible::de),
                importe = c.total.enPantalla(),
                detalle = listOfNotNull(c.categoria?.nombre, pluralStringResource(R.plurals.movimientos_cantidad, c.veces, c.veces)).joinToString(" · "),
                icono = { IconoCategoria(c.categoria) },
                accion = verMovimientos,
                alTocar = { alVer(c) },
            )
        }
    }
}

/** La fila que lleva del análisis de un mes a su año. */
@Composable
private fun EntradaAlAno(ano: Int, alVer: () -> Unit) {
    Tarjeta(relleno = 0.dp, separacion = 0.dp) {
        Raya()
        FilaMenu(EntradaMenu(stringResource(R.string.analisis_ano_titulo, ano), stringResource(R.string.analisis_ano_entrada), alAbrir = alVer))
    }
}

/** Lo que se ve mientras se calcula el análisis: la forma de lo que llega, nunca ceros ni un «no hay». */
@Composable
fun CargandoAnalisis(modifier: Modifier = Modifier) {
    Esqueleto(modifier, separacion = Espacio.l) {
        Hueso(Modifier.fillMaxWidth(0.9f).height(28.dp))
        Hueso(Modifier.fillMaxWidth(0.6f).height(28.dp))
        Hueso(Modifier.fillMaxWidth().height(150.dp))
        repeat(3) { HuesoDeFila() }
    }
}
