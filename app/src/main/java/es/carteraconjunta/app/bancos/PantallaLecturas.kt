package es.carteraconjunta.app.bancos

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.datos.db.EjecucionE
import es.carteraconjunta.app.movimientos.CabeceraDia
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.PantallaInterior
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.alineadoConPrimeraLinea
import es.carteraconjunta.core.banco.DiaDeLecturas
import es.carteraconjunta.core.banco.HistorialLecturas
import es.carteraconjunta.core.banco.LecturaDelHistorial
import es.carteraconjunta.core.banco.MotivoLectura
import es.carteraconjunta.core.banco.PasadaLectura
import es.carteraconjunta.core.banco.ProblemaLectura
import es.carteraconjunta.core.banco.noEsFallo
import java.time.Instant

/*
 * El historial de lecturas de los bancos (Ajustes > Cuentas > Historial de lecturas): cuándo ha leído este móvil los
 * bancos en los últimos 90 días y, si algo falló, por qué, en palabras. Va en la lista de cuentas y no en la pantalla de
 * cada una porque una lectura es de todas las cuentas a la vez: así se ve de un vistazo si fallan todas (la red, la
 * clave) o solo una (su permiso). Arriba, cada cuenta con su última lectura y sus fallos; debajo, día a día, las
 * lecturas que fueron bien en una fila y cada una con algo que decir en la suya.
 *
 * Sale de `sync_runs`, que es de este móvil y no viaja: las lecturas del otro móvil están en el suyo. Las notas de esa
 * tabla no llevan claves, tokens ni sesiones; aquí se enseña su motivo con palabras de la app ([HistorialLecturas]).
 */

/** La pantalla del historial. [cuentas] son las de la lista, para poner nombre a los avisos y contar sus fallos. */
@Composable
internal fun PantallaLecturas(app: AppConjunta, cuentas: List<CuentaE>, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    val ahora = ahoraVivo()
    // El principio de la ventana se fija al abrir la pantalla: con la pantalla abierta no se cae nada por el borde.
    val desde = remember { HistorialLecturas.desde(Instant.now()).toEpochMilli() }
    val filas by remember(desde) { app.bancos.repo.lecturasDesde(desde) }.collectAsStateWithLifecycle(null)
    ContenidoLecturas(filas, cuentas, ahora, alVolver, modifier)
}

/** Lo de dentro, con las filas ya leídas de `sync_runs` (null mientras llegan). */
@Composable
internal fun ContenidoLecturas(filas: List<EjecucionE>?, cuentas: List<CuentaE>, ahora: Long, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    val nombres = remember(cuentas) { cuentas.map(LectorBancos::nombreCuenta) }
    val dias = remember(filas, nombres) { filas?.let { f -> HistorialLecturas.porDias(f.map(::aPasada), nombres) } }
    PantallaInterior(
        volverA = stringResource(R.string.cuentas),
        alVolver = alVolver,
        modifier = modifier,
        titulo = stringResource(R.string.bancos_historial_titulo),
        descripcion = stringResource(R.string.bancos_historial_texto),
    ) {
        when {
            dias == null -> Cargando(compacto = true)
            dias.isEmpty() -> Tarjeta {
                EstadoVacio(
                    stringResource(R.string.bancos_historial_vacio_titulo),
                    stringResource(R.string.bancos_historial_vacio_texto),
                    icono = R.drawable.ic_calendario,
                    compacto = true,
                )
            }
            else -> {
                val lecturas = remember(dias) { dias.flatMap { it.sinNovedad + it.conAvisos } }
                if (cuentas.isNotEmpty()) CadaCuenta(cuentas, lecturas, ahora)
                // Las notas llaman a cada cuenta por su alias o su banco y sus últimas cifras; aquí se dice como en la lista.
                val visibles = remember(cuentas) { cuentas.associate { LectorBancos.nombreCuenta(it) to FormatoCuentas.nombre(it) } }
                dias.forEach { DiaDeLecturas(it, visibles) }
            }
        }
    }
}

private fun aPasada(e: EjecucionE) = PasadaLectura(Instant.ofEpochMilli(e.startedAt), e.ok, e.note, e.kind == TIPO_EJECUCION_CUENTA)

/** Cada cuenta en una fila: cuándo se leyó por última vez y cuántas veces ha fallado en este móvil. */
@Composable
private fun CadaCuenta(cuentas: List<CuentaE>, lecturas: List<LecturaDelHistorial>, ahora: Long) {
    Tarjeta(relleno = 0.dp, separacion = 0.dp) {
        CabeceraSeccion(
            stringResource(R.string.bancos_historial_cuentas),
            Modifier.padding(start = Espacio.relleno, end = Espacio.relleno, top = Espacio.relleno, bottom = Espacio.xs),
            icono = R.drawable.ic_cuentas,
            subtitulo = stringResource(R.string.bancos_historial_cuentas_ayuda),
        )
        cuentas.forEachIndexed { i, c ->
            if (i > 0) Separador(Modifier.padding(start = SANGRIA, end = Espacio.relleno))
            val fallos = remember(lecturas, c) { HistorialLecturas.fallosDe(LectorBancos.nombreCuenta(c), lecturas) }
            val limites = remember(lecturas, c) { HistorialLecturas.limitesDe(LectorBancos.nombreCuenta(c), lecturas) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(horizontal = Espacio.relleno, vertical = Espacio.m)
                    .semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Espacio.m),
            ) {
                IconoCuenta(c, tamano = 40.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(FormatoCuentas.nombre(c), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        c.lastSync?.let { stringResource(R.string.bancos_cuenta_leida, FormatoCuentas.hace(it, ahora)) }
                            ?: stringResource(R.string.bancos_nunca_leida),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // Las veces que el banco no dejó leerla por su límite de lecturas al día: dice si se lee de más.
                    if (limites > 0) {
                        Text(
                            pluralStringResource(R.plurals.bancos_historial_limites, limites, limites),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (fallos == 0) {
                    Text(stringResource(R.string.bancos_historial_sin_fallos), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                        Icon(painterResource(R.drawable.ic_error_circulo), contentDescription = null, tint = Conjunta.colores.atencion, modifier = Modifier.size(14.dp))
                        Text(
                            pluralStringResource(R.plurals.bancos_historial_fallos, fallos, fallos),
                            style = MaterialTheme.typography.bodySmall,
                            color = Conjunta.colores.atencion,
                        )
                    }
                }
            }
        }
    }
}

/** Un día: su cabecera y una tarjeta con las lecturas que tienen algo que decir, una a una, y las que fueron bien, juntas. */
@Composable
private fun DiaDeLecturas(dia: DiaDeLecturas, nombres: Map<String, String>) {
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        CabeceraDia(dia.fecha)
        Tarjeta(relleno = 0.dp, separacion = 0.dp) {
            // Primero lo que tiene algo que decir, de la más reciente a la más antigua; al final, las que fueron bien.
            dia.conAvisos.forEachIndexed { i, l ->
                if (i > 0) Separador(Modifier.padding(start = SANGRIA_FILA, end = Espacio.relleno))
                FilaConAvisos(l, nombres)
            }
            if (dia.sinNovedad.isNotEmpty()) {
                if (dia.conAvisos.isNotEmpty()) Separador(Modifier.padding(start = SANGRIA_FILA, end = Espacio.relleno))
                FilaSinNovedad(dia.sinNovedad)
            }
        }
    }
}

/** Las lecturas del día que fueron bien, en una fila: cuántas, a qué horas y cuántos movimientos trajeron. */
@Composable
private fun FilaSinNovedad(lecturas: List<LecturaDelHistorial>) {
    val ultima = HistorialLecturas.hora(lecturas.first().momento)
    val cuando = if (lecturas.size == 1) {
        stringResource(R.string.bancos_historial_bien_una, ultima)
    } else {
        stringResource(R.string.bancos_historial_bien_varias, ultima, HistorialLecturas.hora(lecturas.last().momento))
    }
    val movimientos = lecturas.sumOf { it.cambiados ?: 0 }
    Fila(R.drawable.ic_check_circulo, Conjunta.colores.positivo) {
        Text(pluralStringResource(R.plurals.bancos_historial_bien, lecturas.size, lecturas.size), style = MaterialTheme.typography.titleSmall)
        Text(
            listOfNotNull(cuando, pluralStringResource(R.plurals.bancos_historial_movimientos, movimientos, movimientos).takeIf { movimientos > 0 })
                .joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Una lectura con algo que decir: su hora, cuántas cuentas leyó y, cuenta a cuenta, qué pasó. */
@Composable
private fun FilaConAvisos(l: LecturaDelHistorial, nombres: Map<String, String>) {
    val hora = HistorialLecturas.hora(l.momento)
    val color = if (l.ok) MaterialTheme.colorScheme.onSurfaceVariant else Conjunta.colores.atencion
    Fila(if (l.ok) R.drawable.ic_info else R.drawable.ic_error_circulo, color) {
        val leidas = l.leidas
        val total = l.total
        val titulo = if (leidas != null && total != null) {
            pluralStringResource(R.plurals.bancos_historial_leidas, total, hora, leidas, total)
        } else {
            stringResource(R.string.bancos_historial_sin_leer, hora)
        }
        Text(titulo, style = MaterialTheme.typography.titleSmall)
        Text(
            listOfNotNull(
                stringResource(if (l.ok) R.string.bancos_historial_aviso else R.string.bancos_historial_fallo),
                stringResource(R.string.bancos_historial_una_cuenta).takeIf { l.deUnaCuenta },
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = color,
        )
        l.problemas.forEach { p -> Problema(p, p.cuenta?.let { nombres[it] ?: it }, l.ok) }
    }
}

/**
 * Lo que pasó con una cuenta (o con la lectura entera): su nombre, como en la lista si la cuenta sigue ahí, y el motivo
 * en palabras.
 */
@Composable
private fun Problema(p: ProblemaLectura, cuenta: String?, lecturaBuena: Boolean) {
    Column(Modifier.padding(top = Espacio.xs), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        cuenta?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
        Text(
            textoMotivo(p),
            style = MaterialTheme.typography.bodySmall,
            color = if (lecturaBuena || p.motivo.noEsFallo) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** El motivo dicho por la app; uno que esta versión no reconoce, con el texto que quedó apuntado. */
@Composable
private fun textoMotivo(p: ProblemaLectura): String =
    recursoMotivo(p.motivo)?.let { stringResource(it) } ?: p.texto.replaceFirstChar { it.uppercaseChar() }

/**
 * El texto de la app para cada motivo de una lectura (también para el aviso de lecturas fallidas); null si no lo
 * reconoce y hay que enseñar el texto que quedó apuntado.
 */
@StringRes
internal fun recursoMotivo(motivo: MotivoLectura): Int? = when (motivo) {
    MotivoLectura.PERMISO_CADUCADO -> R.string.bancos_motivo_permiso_caducado
    MotivoLectura.COPIA_DEL_OTRO -> R.string.bancos_motivo_copia_del_otro
    MotivoLectura.PERMISO_RENOVADO -> R.string.bancos_motivo_permiso_renovado
    MotivoLectura.SIN_SESION -> R.string.bancos_motivo_sin_sesion
    MotivoLectura.SIN_SESION_AJENA -> R.string.bancos_motivo_sin_sesion_ajena
    MotivoLectura.FALTA_CLAVE -> R.string.bancos_motivo_falta_clave
    MotivoLectura.LIMITE_BANCO -> R.string.bancos_motivo_limite_banco
    MotivoLectura.CLAVE_RECHAZADA -> R.string.bancos_motivo_clave_rechazada
    MotivoLectura.SIN_RED -> R.string.bancos_motivo_sin_red
    MotivoLectura.PAGINAS_PENDIENTES -> R.string.bancos_motivo_paginas
    MotivoLectura.TOPE_PETICIONES -> R.string.bancos_motivo_tope
    MotivoLectura.CORTADA -> R.string.bancos_motivo_cortada
    MotivoLectura.ERROR_INESPERADO -> R.string.bancos_motivo_error_inesperado
    MotivoLectura.RESPUESTA_NO_VALIDA -> R.string.bancos_motivo_respuesta
    MotivoLectura.ERROR_BANCO -> R.string.bancos_motivo_error_banco
    MotivoLectura.OTRO -> null
}

/** Una fila del historial: el icono de cómo fue, arriba y en la primera línea, y su texto debajo. */
@Composable
private fun Fila(@DrawableRes icono: Int, color: Color, contenido: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = Espacio.relleno, vertical = Espacio.m)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        Icon(
            painterResource(icono),
            contentDescription = null,
            tint = color,
            modifier = Modifier.alineadoConPrimeraLinea(MaterialTheme.typography.titleSmall, 20.dp).size(20.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) { contenido() }
    }
}

/** Donde empieza el texto de una fila con su cuenta (relleno, icono de 40 dp y su separación). */
private val SANGRIA = Espacio.relleno + 40.dp + Espacio.m

/** Donde empieza el texto de una fila del historial (relleno, icono de 20 dp y su separación). */
private val SANGRIA_FILA = Espacio.relleno + 20.dp + Espacio.m
