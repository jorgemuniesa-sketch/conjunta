package es.carteraconjunta.app.escritorio

import android.content.Context
import android.os.Build
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.annotation.IdRes
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.modelo.Vista
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlin.math.floor

/**
 * Cómo se pintan ahora los widgets: la [vista] de la app y su nombre, si van [bloqueado]s (sin ninguna cifra, ver
 * [VentanaCifras]), si el ojo de Inicio tapa los importes ([ocultos]: se quedan los tantos por ciento, como en Inicio) y
 * el momento en que se pintan, para decir «hoy» o «ayer».
 */
internal data class AspectoWidget(
    val vista: Vista,
    val nombreVista: String,
    val bloqueado: Boolean,
    val ocultos: Boolean,
    val ahora: ZonedDateTime = ZonedDateTime.now(AppConjunta.MADRID),
)

/**
 * Cómo se pinta cada widget en el escritorio, con `RemoteViews` y los layouts `escritorio_*`. Cada widget tiene un
 * diseño que se adapta: a partir de [ANCHO_AMPLIO] dp lleva más detalle a lo ancho, y lo que no cabe a lo alto se quita,
 * de lo menos a lo más importante. Desde Android 12 se da una versión por cada tamaño que el escritorio puede usar y él
 * elige la que toca; en Android 11, una en vertical y otra en horizontal.
 *
 * Los colores son recursos con su versión oscura (`values-night`): el escritorio los resuelve con el modo del móvil.
 */
internal object PintorEscritorio {

    /** A partir de este ancho (dp) el widget lleva su detalle a lo ancho. */
    const val ANCHO_AMPLIO = 200f

    /** Lo que se manda al escritorio para un widget de los [tamanos] (dp) que puede tener. */
    fun vistas(context: Context, contenido: ContenidoWidget, aspecto: AspectoWidget, tamanos: List<SizeF>): RemoteViews {
        val distintos = tamanos.distinct().take(MAX_TAMANOS).ifEmpty { listOf(porDefecto(contenido.tipo)) }
        fun una(tamano: SizeF) = paraTamano(context, contenido, aspecto, tamano)
        return when {
            distintos.size == 1 -> una(distintos.first())
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> RemoteViews(distintos.associateWith(::una))
            // Android 11: el primero es el de vertical y el segundo el de horizontal (ver Widgets.tamanosDe).
            else -> RemoteViews(una(distintos[1]), una(distintos[0]))
        }
    }

    /** El tamaño con el que se pinta un widget del que el escritorio aún no ha dicho cuánto mide: el de fábrica. */
    fun porDefecto(tipo: TipoWidget): SizeF = when (tipo) {
        TipoWidget.ESTE_MES -> SizeF(170f, 180f)
        TipoWidget.CUENTAS -> SizeF(260f, 180f)
        TipoWidget.CARTERA -> SizeF(340f, 180f)
    }

    /** El widget para un tamaño concreto (dp). Tocarlo abre la app en su pestaña. */
    fun paraTamano(context: Context, contenido: ContenidoWidget, aspecto: AspectoWidget, tamano: SizeF): RemoteViews {
        val vistas = when (contenido) {
            is ContenidoWidget.EsteMes -> esteMes(context, contenido.cifras, aspecto, tamano)
            is ContenidoWidget.Cuentas -> cuentas(context, contenido.cifras, aspecto, tamano)
            is ContenidoWidget.Cartera -> cartera(context, contenido.cifras, aspecto, tamano)
            is ContenidoWidget.Bloqueado -> bloqueado(context, contenido.tipo, aspecto, tamano)
            is ContenidoWidget.Vacio -> vacio(context, contenido, aspecto)
        }
        vistas.setOnClickPendingIntent(android.R.id.background, Widgets.alTocar(context, contenido.tipo))
        return vistas
    }

    // ---- «Este mes» ----

    private fun esteMes(context: Context, c: CifrasEsteMes, aspecto: AspectoWidget, tamano: SizeF): RemoteViews {
        val ancho = tamano.width >= ANCHO_AMPLIO
        val alto = tamano.height
        val v = RemoteViews(context.packageName, R.layout.escritorio_este_mes)
        val ocultos = aspecto.ocultos

        v.setTextViewText(R.id.escritorio_titulo, context.getString(R.string.escritorio_este_mes))
        v.cabecera(context.getString(R.string.escritorio_mes_y_vista, Escritorio.nombreMes(c.mes), aspecto.nombreVista), ancho, alto)
        // Con su signo y su color, como «Gastos» e «Ingresos» en la tarjeta «Este mes» de Inicio: la misma cifra se ve igual.
        v.setTextViewText(R.id.escritorio_cifra, if (ocultos) IMPORTE_TAPADO else Escritorio.gasto(c.gastado))
        v.colorDeTexto(context, R.id.escritorio_cifra, if (c.gastado.centimos > 0) R.color.escritorio_negativo else R.color.escritorio_texto)

        // Frente al mes pasado a estas alturas.
        val frente = c.frenteAlPasado
        // Muy bajo y estrecho no caben dos líneas: «2 % menos», sin el mes.
        val corta = !ancho && alto < ALTO_COMPARACION_LARGA
        val comparacion = frente?.let { textoComparacion(context, it, ocultos, corta) }
        v.visible(R.id.escritorio_comparacion, comparacion != null)
        v.visible(R.id.escritorio_barra, frente != null && alto >= (if (ancho) ALTO_BARRA_ANCHO else ALTO_BARRA))
        if (frente != null && comparacion != null) {
            v.setTextViewText(R.id.escritorio_comparacion_texto, comparacion)
            val color = when (frente.sentido) {
                1 -> R.color.escritorio_negativo
                -1 -> R.color.escritorio_positivo
                else -> R.color.escritorio_texto_suave
            }
            v.colorDeTexto(context, R.id.escritorio_comparacion_texto, color)
            v.visible(R.id.escritorio_comparacion_flecha, frente.sentido != 0)
            v.setImageViewResource(
                R.id.escritorio_comparacion_flecha,
                if (frente.sentido > 0) R.drawable.escritorio_flecha_subida else R.drawable.escritorio_flecha_bajada,
            )
            v.colorDeImagen(context, R.id.escritorio_comparacion_flecha, color)

            v.setProgressBar(R.id.escritorio_barra_progreso, MIL, frente.rellenoAhora, false)
            v.setInt(R.id.escritorio_barra_progreso, "setSecondaryProgress", frente.rellenoPasado)
            val marca = LineaEscritorio.marca(
                frente.rellenoPasado / MIL.toFloat(),
                (tamano.width - 2 * RELLENO_DP).coerceAtLeast(1f),
                ALTO_MARCA_DP,
                context.resources.displayMetrics.density,
            )
            if (marca != null) v.setImageViewBitmap(R.id.escritorio_barra_marca, marca)
        }
        val pie = textoPieMes(context, c, ocultos, ancho)
        // El importe no se parte entre dos líneas: el espacio antes de «€» no se corta.
        v.setTextViewText(R.id.escritorio_pie, pie.replace(" €", "\u00A0€"))
        // A lo ancho, la línea de lo previsto alarga la columna de la derecha: con ella, el pie necesita lo mismo que en
        // estrecho (a 4 × 2 salía cortado por abajo). Lo previsto importa más que el mes pasado, que ya dice la comparación.
        val altoPie = if (ancho && c.previsto == null) ALTO_PIE_ANCHO else ALTO_PIE
        v.visible(R.id.escritorio_pie, alto >= altoPie)
        v.visible(R.id.escritorio_cifra_etiqueta, alto >= (if (ancho) ALTO_ETIQUETA else ALTO_ETIQUETA_ESTRECHO))

        // A lo ancho, también lo que ha entrado y lo que queda.
        v.visible(R.id.escritorio_columna_derecha, ancho)
        v.setTextViewText(R.id.escritorio_ingresado, if (ocultos) IMPORTE_TAPADO else Escritorio.conSigno(c.ingresado))
        v.colorDeTexto(context, R.id.escritorio_ingresado, colorDeSigno(c.ingresado.centimos))
        v.setTextViewText(R.id.escritorio_ahorro, if (ocultos) IMPORTE_TAPADO else Escritorio.conMenos(Escritorio.conSigno(c.ahorro)))
        // Antes de cobrar, como en Inicio: un ahorro negativo que con lo que falta por entrar acaba en positivo va en tinta,
        // y debajo, lo previsto.
        val previsto = c.previsto
        v.colorDeTexto(
            context,
            R.id.escritorio_ahorro,
            if (previsto?.antesDeCobrar == true) R.color.escritorio_texto else colorDeSigno(c.ahorro.centimos),
        )
        val textoPrevisto = previsto?.let {
            context.getString(R.string.escritorio_ahorro_previsto, if (ocultos) IMPORTE_TAPADO else Escritorio.conMenos(Escritorio.conSigno(it.previsto)))
        }
        v.visible(R.id.escritorio_ahorro_previsto, textoPrevisto != null)
        if (textoPrevisto != null) v.setTextViewText(R.id.escritorio_ahorro_previsto, textoPrevisto.replace(" €", "\u00A0€"))

        val detalle = listOfNotNull(
            comparacion,
            pie.takeIf { frente != null && !ocultos },
            previsto?.takeIf { !ocultos }?.let { context.getString(R.string.escritorio_voz_previsto, Escritorio.conSigno(it.previsto)) },
        ).joinToString(". ")
        val voz = context.getString(
            R.string.escritorio_voz_este_mes,
            context.getString(R.string.escritorio_mes_y_vista, Escritorio.nombreMes(c.mes), aspecto.nombreVista),
            if (ocultos) context.getString(R.string.escritorio_voz_oculto) else c.gastado.formatear(),
            detalle.ifEmpty { pie },
        )
        v.setContentDescription(android.R.id.background, voz)
        return v
    }

    /**
     * «12 % más que en septiembre», «212,40 € menos que en septiembre» (sin tanto por ciento, porque el mes pasado no se
     * había gastado nada a estas alturas), «Lo mismo que en septiembre». Con los importes tapados solo el tanto por
     * ciento o, si no lo hay, «Más que en septiembre».
     */
    fun textoComparacion(context: Context, f: FrenteAlMesPasado, ocultos: Boolean, corta: Boolean = false): String {
        val mes = Escritorio.nombreMesMinuscula(f.mesPasado)
        if (f.sentido == 0) return context.getString(R.string.escritorio_igual_que, mes)
        val mas = f.sentido > 0
        val porcentaje = f.porcentaje
        return when {
            corta && porcentaje != null -> context.getString(
                if (mas) R.string.escritorio_mas_corto else R.string.escritorio_menos_corto,
                context.getString(R.string.escritorio_porcentaje, porcentaje),
            )
            porcentaje != null -> context.getString(
                if (mas) R.string.escritorio_mas_que else R.string.escritorio_menos_que,
                context.getString(R.string.escritorio_porcentaje, porcentaje),
                mes,
            )
            ocultos -> context.getString(if (mas) R.string.escritorio_mas_que_sin_cifra else R.string.escritorio_menos_que_sin_cifra, mes)
            else -> context.getString(
                if (mas) R.string.escritorio_mas_que else R.string.escritorio_menos_que,
                Dinero(Math.absExact(f.diferencia.centimos)).formatear(),
                mes,
            )
        }
    }

    /** «Septiembre a día 9: 1.648,20 €» (y, a lo ancho, «· entero: 1.950,00 €»), o que no hay con qué comparar. */
    fun textoPieMes(context: Context, c: CifrasEsteMes, ocultos: Boolean, ancho: Boolean): String {
        val f = c.frenteAlPasado ?: return context.getString(R.string.escritorio_sin_mes_pasado, Escritorio.nombreMesMinuscula(c.mes.minusMonths(1)))
        val mes = Escritorio.nombreMes(f.mesPasado)
        fun importe(d: Dinero) = if (ocultos) IMPORTE_TAPADO else d.formatear()
        return if (ancho) {
            context.getString(R.string.escritorio_pie_mes_entero, mes, f.hastaDia, importe(f.aEstasAlturas), importe(f.total))
        } else {
            context.getString(R.string.escritorio_pie_mes, mes, f.hastaDia, importe(f.aEstasAlturas))
        }
    }

    // ---- «Cuentas» ----

    private fun cuentas(context: Context, c: CifrasCuentas, aspecto: AspectoWidget, tamano: SizeF): RemoteViews {
        val ancho = tamano.width >= ANCHO_AMPLIO
        val alto = tamano.height
        val v = RemoteViews(context.packageName, if (ancho) R.layout.escritorio_cuentas else R.layout.escritorio_cuentas_estrecho)
        val ocultos = aspecto.ocultos
        fun importe(d: Dinero?) = when {
            d == null -> context.getString(R.string.escritorio_sin_saldo)
            ocultos -> IMPORTE_TAPADO
            else -> d.formatear()
        }

        v.setTextViewText(R.id.escritorio_titulo, context.getString(R.string.escritorio_cuentas))
        v.setTextViewText(R.id.escritorio_subtitulo, aspecto.nombreVista)
        // La suma: a lo ancho, a la derecha de la cabecera; estrecho, debajo y en grande.
        v.setTextViewText(R.id.escritorio_cifra, Escritorio.conMenos(importe(c.total)))

        val pieLeido = c.leidoDesde?.let { textoLeido(context, it, aspecto.ahora) }
        val conPie = alto >= ALTO_PIE_CUENTAS
        // Lo que queda para las filas: el alto menos el relleno, la cabecera (y la suma si va debajo), el pie y el margen.
        val disponible = alto - 2 * RELLENO_DP - ALTO_CABECERA_CUENTAS - (if (ancho) 0f else ALTO_CIFRA_CUENTAS) -
            (if (conPie) ALTO_PIE_LINEA else 0f) - MARGEN_FILAS
        val queQuieren = minOf(c.filas.size, FILAS.size)
        // El banco de cada cuenta, debajo de su nombre, solo a lo ancho y si caben así todas las que se van a ver.
        val conBanco = ancho && disponible >= queQuieren * ALTO_FILA_ANCHA
        val altoFila = when {
            !ancho -> ALTO_FILA_ESTRECHA
            conBanco -> ALTO_FILA_ANCHA
            else -> ALTO_FILA
        }
        val caben = floor(disponible / altoFila).toInt().coerceIn(0, FILAS.size)
        val mostradas = minOf(caben, c.filas.size)
        FILAS.forEachIndexed { i, fila ->
            val cuenta = c.filas.getOrNull(i)
            val ver = cuenta != null && i < mostradas
            v.visible(fila.raiz, ver)
            if (!ver) return@forEachIndexed
            v.setTextViewText(fila.nombre, cuenta.nombre)
            v.setTextViewText(fila.saldo, Escritorio.conMenos(importe(cuenta.saldo)))
            v.colorDeTexto(context, fila.saldo, if (cuenta.saldo == null) R.color.escritorio_texto_suave else R.color.escritorio_texto)
            // El diseño estrecho no lleva ni icono ni banco: el nombre va encima del saldo.
            if (ancho) {
                v.setTextViewText(
                    fila.banco,
                    cuenta.ultimas4?.let { context.getString(R.string.escritorio_banco_cifras, cuenta.banco, it) } ?: cuenta.banco,
                )
                v.visible(fila.banco, conBanco)
                v.setImageViewResource(fila.icono, if (cuenta.esBroker) R.drawable.ic_cat_inversion else R.drawable.ic_cuentas)
                v.setInt(fila.icono, "setBackgroundResource", if (cuenta.esBroker) R.drawable.escritorio_circulo_broker else R.drawable.escritorio_circulo_banco)
                v.colorDeImagen(context, fila.icono, if (cuenta.esBroker) R.color.escritorio_broker else R.color.escritorio_primario)
            }
            // Tocar una cuenta abre su pantalla.
            v.setOnClickPendingIntent(fila.raiz, Widgets.alTocar(context, TipoWidget.CUENTAS, CODIGO_FILAS + i, cuenta.id))
        }
        v.visible(R.id.escritorio_filas, mostradas > 0)

        // Si no caben todas, el pie dice cuántas faltan; si caben, de cuándo son los saldos.
        val quedan = c.filas.size - mostradas
        val pie = if (quedan > 0 && mostradas > 0) context.resources.getQuantityString(R.plurals.escritorio_mas_cuentas, quedan, quedan) else pieLeido
        v.visible(R.id.escritorio_pie, pie != null && conPie)
        if (pie != null) v.setTextViewText(R.id.escritorio_pie, pie)

        val partes = c.filas.joinToString(". ") { "${it.nombre}: ${importe(it.saldo)}" }
        val voz = context.getString(
            R.string.escritorio_voz_cuentas,
            aspecto.nombreVista,
            if (ocultos) context.getString(R.string.escritorio_voz_oculto) else c.total.formatear(),
            listOfNotNull(partes, pieLeido).joinToString(". "),
        )
        v.setContentDescription(android.R.id.background, voz)
        return v
    }

    /** «Saldos de hoy a las 9:40», «Saldos de ayer a las 20:10», «Saldos del 3 oct». */
    fun textoLeido(context: Context, leido: Instant, ahora: ZonedDateTime): String {
        val entonces = leido.atZone(AppConjunta.MADRID)
        val hoy = ahora.withZoneSameInstant(AppConjunta.MADRID).toLocalDate()
        val hora = (if (entonces.hour == 1) "a la " else "a las ") + entonces.hour + ":" + entonces.minute.toString().padStart(2, '0')
        return when (entonces.toLocalDate()) {
            hoy -> context.getString(R.string.escritorio_saldos_de, context.getString(R.string.escritorio_hoy) + " " + hora)
            hoy.minusDays(1) -> context.getString(R.string.escritorio_saldos_de, context.getString(R.string.escritorio_ayer) + " " + hora)
            else -> context.getString(R.string.escritorio_saldos_del, Formato.fecha(entonces.toLocalDate(), hoy))
        }
    }

    // ---- «Cartera» ----

    private fun cartera(context: Context, c: CifrasCartera, aspecto: AspectoWidget, tamano: SizeF): RemoteViews {
        val ancho = tamano.width >= ANCHO_AMPLIO
        val alto = tamano.height
        val v = RemoteViews(context.packageName, R.layout.escritorio_cartera)
        val ocultos = aspecto.ocultos

        v.setTextViewText(R.id.escritorio_titulo, context.getString(R.string.escritorio_cartera))
        val conSubtitulo = v.cabecera(aspecto.nombreVista, ancho, alto)
        v.setTextViewText(R.id.escritorio_cifra, if (ocultos) IMPORTE_TAPADO else c.valor.formatear())

        // La última sesión: «+86,12 € · +0,30 % ayer»; tapado, solo el tanto por ciento.
        val sesion = c.sesion?.let { textoSesion(context, it, ocultos, ancho, aspecto.ahora.toLocalDate()) }
        v.visible(R.id.escritorio_sesion, sesion != null)
        if (sesion != null) {
            v.setTextViewText(R.id.escritorio_sesion_texto, Escritorio.conMenos(sesion))
            val signo = c.sesion.rentabilidad.signum().takeIf { it != 0 } ?: java.lang.Long.signum(c.sesion.ganancia.centimos)
            v.visible(R.id.escritorio_sesion_flecha, signo != 0)
            v.setImageViewResource(R.id.escritorio_sesion_flecha, if (signo > 0) R.drawable.escritorio_flecha_subida else R.drawable.escritorio_flecha_bajada)
        }

        // Lo que hay de alto, de arriba abajo; lo que no cabe se quita: primero los ETF, después el pie y la línea.
        var queda = alto - 2 * RELLENO_DP - ALTO_CABECERA - (if (conSubtitulo) ALTO_SUBTITULO_DP else 0f) - ALTO_CIFRA_CARTERA -
            (if (sesion != null) ALTO_SESION else 0f)
        val conLinea = c.linea.size >= Escritorio.MINIMO_LINEA && queda >= ALTO_LINEA_TOTAL
        v.visible(R.id.escritorio_linea, conLinea)
        if (conLinea) {
            queda -= ALTO_LINEA_TOTAL
            val linea = LineaEscritorio.dibujar(
                c.linea,
                inicioDelMes = 0,
                anchoDp = (tamano.width - 2 * RELLENO_DP).coerceAtLeast(1f),
                altoDp = ALTO_LINEA_DP,
                densidad = context.resources.displayMetrics.density,
            )
            if (linea != null) v.setImageViewBitmap(R.id.escritorio_linea, linea) else v.visible(R.id.escritorio_linea, false)
        }
        val conPieLinea = conLinea && c.rentabilidadMes != null && queda >= ALTO_PIE_LINEA
        v.visible(R.id.escritorio_linea_pie, conPieLinea)
        if (conPieLinea) {
            queda -= ALTO_PIE_LINEA
            v.setTextViewText(R.id.escritorio_linea_pie, Escritorio.conMenos(context.getString(R.string.escritorio_ultimo_mes, Escritorio.porcentajeConSigno(c.rentabilidadMes))))
        }
        val etfs = if (conLinea) floor((queda - MARGEN_ETFS) / ALTO_FILA_ETF).toInt().coerceIn(0, ETFS.size) else 0
        val mostrados = minOf(etfs, c.etfs.size)
        v.visible(R.id.escritorio_etfs, mostrados > 0)
        ETFS.forEachIndexed { i, fila ->
            val etf = c.etfs.getOrNull(i)
            val ver = etf != null && i < mostrados
            v.visible(fila.raiz, ver)
            if (!ver) return@forEachIndexed
            v.setTextViewText(fila.nombre, etf.nombre)
            v.setTextViewText(fila.saldo, Escritorio.conMenos(textoEtf(context, etf, ocultos, ancho)))
        }

        val voz = context.getString(
            R.string.escritorio_voz_cartera,
            aspecto.nombreVista,
            if (ocultos) context.getString(R.string.escritorio_voz_oculto) else c.valor.formatear(),
            listOfNotNull(sesion, c.rentabilidadMes?.let { context.getString(R.string.escritorio_ultimo_mes, Escritorio.porcentajeConSigno(it)) })
                .joinToString(". "),
        )
        v.setContentDescription(android.R.id.background, voz)
        return v
    }

    /** «+86,12 € · +0,30 % hoy», «+0,30 % el viernes» (tapado o estrecho), «-0,12 % el 2 oct». */
    fun textoSesion(context: Context, s: CifrasCartera.Sesion, ocultos: Boolean, ancho: Boolean, hoy: LocalDate): String {
        val porcentaje = Escritorio.porcentajeConSigno(s.rentabilidad)
        val cifra = if (ancho && !ocultos) {
            context.getString(R.string.escritorio_cifra_y_porcentaje, Escritorio.conSigno(s.ganancia), porcentaje)
        } else {
            porcentaje
        }
        return context.getString(R.string.escritorio_sesion, cifra, cuando(context, s.dia, hoy))
    }

    /** «hoy», «ayer», «el viernes» (en la última semana) o «el 2 oct». */
    fun cuando(context: Context, dia: LocalDate, hoy: LocalDate): String = when {
        dia == hoy -> context.getString(R.string.escritorio_hoy)
        dia == hoy.minusDays(1) -> context.getString(R.string.escritorio_ayer)
        dia.isBefore(hoy) && dia.isAfter(hoy.minusDays(7)) -> context.getString(R.string.escritorio_el_dia, Fechas.DIAS[dia.dayOfWeek.value - 1])
        else -> context.getString(R.string.escritorio_el_dia, Formato.fecha(dia, hoy))
    }

    /** «+0,34 %» o, a lo ancho y a la vista, «+12,40 € · +0,34 %». */
    private fun textoEtf(context: Context, e: FilaEtfDia, ocultos: Boolean, ancho: Boolean): String {
        val porcentaje = e.variacion?.let(Escritorio::porcentajeConSigno)
        return when {
            ancho && !ocultos && porcentaje != null ->
                context.getString(R.string.escritorio_cifra_y_porcentaje, Escritorio.conSigno(e.ganancia), porcentaje)
            porcentaje != null -> porcentaje
            ocultos -> IMPORTE_TAPADO
            else -> Escritorio.conSigno(e.ganancia)
        }
    }

    // ---- Bloqueado y sin nada todavía ----

    private fun bloqueado(context: Context, tipo: TipoWidget, aspecto: AspectoWidget, tamano: SizeF): RemoteViews {
        val destacado = tipo == TipoWidget.CARTERA
        val v = RemoteViews(context.packageName, if (destacado) R.layout.escritorio_bloqueado_destacado else R.layout.escritorio_bloqueado)
        val titulo = titulo(context, tipo)
        v.setTextViewText(R.id.escritorio_titulo, titulo)
        v.cabecera(aspecto.nombreVista, tamano.width >= ANCHO_AMPLIO, tamano.height)
        v.setTextViewText(R.id.escritorio_cifra, IMPORTE_TAPADO)
        v.setContentDescription(android.R.id.background, context.getString(R.string.escritorio_voz_bloqueado, titulo, aspecto.nombreVista))
        return v
    }

    private fun vacio(context: Context, contenido: ContenidoWidget.Vacio, aspecto: AspectoWidget): RemoteViews {
        val destacado = contenido.tipo == TipoWidget.CARTERA
        val v = RemoteViews(context.packageName, if (destacado) R.layout.escritorio_vacio_destacado else R.layout.escritorio_vacio)
        val titulo = titulo(context, contenido.tipo)
        val texto = when (contenido.motivo) {
            MotivoVacio.SIN_ESTRENAR -> context.getString(R.string.escritorio_vacio_sin_estrenar)
            MotivoVacio.SIN_CUENTAS -> context.getString(R.string.escritorio_vacio_sin_cuentas)
            MotivoVacio.SIN_CUENTAS_EN_LA_VISTA -> context.getString(R.string.escritorio_vacio_sin_cuentas_vista, aspecto.nombreVista)
            MotivoVacio.SIN_CARTERA -> context.getString(R.string.escritorio_vacio_sin_cartera)
        }
        v.setTextViewText(R.id.escritorio_titulo, titulo)
        v.setTextViewText(R.id.escritorio_vacio_texto, texto)
        v.setContentDescription(android.R.id.background, "$titulo. $texto")
        return v
    }

    private fun titulo(context: Context, tipo: TipoWidget): String = context.getString(
        when (tipo) {
            TipoWidget.ESTE_MES -> R.string.escritorio_este_mes
            TipoWidget.CUENTAS -> R.string.escritorio_cuentas
            TipoWidget.CARTERA -> R.string.escritorio_cartera
        },
    )

    // ---- Piezas ----

    /**
     * El subtítulo (la vista, o el mes y la vista): a lo ancho, a la derecha del título; estrecho, debajo si cabe.
     * Devuelve si ocupa una línea propia.
     */
    private fun RemoteViews.cabecera(subtitulo: String, ancho: Boolean, alto: Float): Boolean {
        setTextViewText(R.id.escritorio_subtitulo_derecha, subtitulo)
        setTextViewText(R.id.escritorio_subtitulo, subtitulo)
        val debajo = !ancho && alto >= ALTO_SUBTITULO
        visible(R.id.escritorio_subtitulo_derecha, ancho)
        visible(R.id.escritorio_subtitulo, debajo)
        return debajo
    }

    private fun RemoteViews.visible(@IdRes id: Int, visible: Boolean) = setViewVisibility(id, if (visible) View.VISIBLE else View.GONE)

    @ColorRes
    private fun colorDeSigno(centimos: Long): Int = when {
        centimos < 0 -> R.color.escritorio_negativo
        centimos > 0 -> R.color.escritorio_positivo
        else -> R.color.escritorio_texto
    }

    /**
     * El color de un texto desde un recurso. Desde Android 12 se resuelve en el escritorio, así sigue al modo claro u
     * oscuro aunque cambie después; en Android 11 se resuelve al pintar.
     */
    private fun RemoteViews.colorDeTexto(context: Context, @IdRes id: Int, @ColorRes color: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setColor(id, "setTextColor", color) else setTextColor(id, context.getColor(color))
    }

    /** El tinte de un icono desde un recurso, como [colorDeTexto]. */
    private fun RemoteViews.colorDeImagen(context: Context, @IdRes id: Int, @ColorRes color: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setColor(id, "setColorFilter", color) else setInt(id, "setColorFilter", context.getColor(color))
    }

    /** Los identificadores de una fila de cuenta o de ETF. En la de ETF, [saldo] es lo que ha hecho y no hay icono. */
    private data class Fila(@IdRes val raiz: Int, @IdRes val icono: Int, @IdRes val nombre: Int, @IdRes val banco: Int, @IdRes val saldo: Int)

    private val FILAS = listOf(
        Fila(R.id.escritorio_fila_1, R.id.escritorio_fila_1_icono, R.id.escritorio_fila_1_nombre, R.id.escritorio_fila_1_banco, R.id.escritorio_fila_1_saldo),
        Fila(R.id.escritorio_fila_2, R.id.escritorio_fila_2_icono, R.id.escritorio_fila_2_nombre, R.id.escritorio_fila_2_banco, R.id.escritorio_fila_2_saldo),
        Fila(R.id.escritorio_fila_3, R.id.escritorio_fila_3_icono, R.id.escritorio_fila_3_nombre, R.id.escritorio_fila_3_banco, R.id.escritorio_fila_3_saldo),
        Fila(R.id.escritorio_fila_4, R.id.escritorio_fila_4_icono, R.id.escritorio_fila_4_nombre, R.id.escritorio_fila_4_banco, R.id.escritorio_fila_4_saldo),
    )

    private val ETFS = listOf(
        Fila(R.id.escritorio_etf_1, 0, R.id.escritorio_etf_1_nombre, 0, R.id.escritorio_etf_1_variacion),
        Fila(R.id.escritorio_etf_2, 0, R.id.escritorio_etf_2_nombre, 0, R.id.escritorio_etf_2_variacion),
        Fila(R.id.escritorio_etf_3, 0, R.id.escritorio_etf_3_nombre, 0, R.id.escritorio_etf_3_variacion),
    )

    /** Lo que se enseña en lugar de un importe tapado, como en Inicio. */
    const val IMPORTE_TAPADO = "••••"

    /** El escritorio no acepta más tamaños por widget. */
    private const val MAX_TAMANOS = 16

    /** La barra de «Este mes» va de 0 a 1000. */
    private const val MIL = 1000

    /** Los códigos de los toques de las filas de cuentas: el del widget entero es el orden de su tipo. */
    private const val CODIGO_FILAS = 100

    /** El relleno de los widgets (`@dimen/escritorio_relleno`), en dp. */
    private const val RELLENO_DP = 16f

    // Las alturas (dp) a partir de las que cabe cada cosa, y lo que ocupa. Por debajo se quita.
    private const val ALTO_CABECERA = 20f
    private const val ALTO_SUBTITULO = 150f
    private const val ALTO_SUBTITULO_DP = 18f
    private const val ALTO_ETIQUETA = 120f
    private const val ALTO_ETIQUETA_ESTRECHO = 200f
    private const val ALTO_COMPARACION_LARGA = 140f
    private const val ALTO_BARRA = 160f
    private const val ALTO_BARRA_ANCHO = 130f
    private const val ALTO_PIE = 196f
    private const val ALTO_PIE_ANCHO = 160f
    private const val ALTO_MARCA_DP = 12f
    private const val ALTO_CABECERA_CUENTAS = 36f
    private const val ALTO_CIFRA_CUENTAS = 42f
    private const val ALTO_PIE_LINEA = 16f
    private const val ALTO_PIE_CUENTAS = 110f
    private const val MARGEN_FILAS = 6f
    private const val ALTO_FILA = 28f
    private const val ALTO_FILA_ANCHA = 38f
    private const val ALTO_FILA_ESTRECHA = 40f
    private const val ALTO_CIFRA_CARTERA = 44f
    private const val ALTO_SESION = 26f
    private const val ALTO_LINEA_DP = 40f
    private const val ALTO_LINEA_TOTAL = 50f
    private const val MARGEN_ETFS = 6f
    private const val ALTO_FILA_ETF = 20f
}
