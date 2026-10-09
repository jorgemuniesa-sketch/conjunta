package es.carteraconjunta.app.escritorio

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.annotation.IdRes
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.componentes.IMPORTE_OCULTO
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.presupuestos.EstadoPresupuesto

/** Lo que se elige de cada widget: el nombre de su vista, como se dice en la app, y si sus importes van tapados. */
internal data class AspectoWidget(val nombreVista: String, val ocultos: Boolean)

/**
 * Cómo se pinta cada widget en el escritorio, con `RemoteViews` y los layouts `escritorio_*`. Hay un diseño estrecho
 * (dos columnas) y uno ancho (a partir de [ANCHO_DISEÑO_ANCHO] dp), y lo que no cabe a lo alto se quita, de lo menos a lo
 * más importante. Desde Android 12 se da una versión por cada tamaño que el escritorio puede usar y él elige la que
 * toca; en Android 11, una en vertical y otra en horizontal.
 *
 * Con los importes ocultos cada cifra es [IMPORTE_OCULTO] y se quedan los tantos por ciento y la forma de la línea, como
 * en las tarjetas de Inicio.
 */
internal object PintorEscritorio {

    /** A partir de este ancho (dp) el widget usa su diseño ancho. */
    const val ANCHO_DISEÑO_ANCHO = 200f

    /**
     * Lo que se manda al escritorio para un widget de los [tamanos] (dp) que puede tener. [alTocar] abre la app.
     * Las líneas del patrimonio se dibujan una vez por tamaño distinto.
     */
    fun vistas(
        context: Context,
        contenido: ContenidoWidget,
        aspecto: AspectoWidget,
        tamanos: List<SizeF>,
        alTocar: PendingIntent?,
    ): RemoteViews {
        val distintos = tamanos.distinct().take(MAX_TAMANOS).ifEmpty { listOf(porDefecto(contenido.tipo)) }
        val lineas = HashMap<Pair<Int, Int>, Bitmap?>()
        fun una(tamano: SizeF) = paraTamano(context, contenido, aspecto, tamano, alTocar, lineas)
        return when {
            distintos.size == 1 -> una(distintos.first())
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> RemoteViews(distintos.associateWith(::una))
            // Android 11: el primero es el de vertical y el segundo el de horizontal (ver tamanosDe).
            else -> RemoteViews(una(distintos[1]), una(distintos[0]))
        }
    }

    /** El tamaño con el que se pinta un widget del que el escritorio aún no ha dicho cuánto mide: el de fábrica. */
    fun porDefecto(tipo: TipoWidget): SizeF = when (tipo) {
        TipoWidget.ESTE_MES -> SizeF(130f, 220f)
        TipoWidget.PATRIMONIO -> SizeF(276f, 220f)
    }

    /** El widget para un tamaño concreto (dp). */
    fun paraTamano(
        context: Context,
        contenido: ContenidoWidget,
        aspecto: AspectoWidget,
        tamano: SizeF,
        alTocar: PendingIntent?,
        lineas: MutableMap<Pair<Int, Int>, Bitmap?> = HashMap(),
    ): RemoteViews {
        val vistas = when (contenido) {
            is ContenidoWidget.EsteMes -> esteMes(context, contenido.cifras, aspecto, tamano)
            is ContenidoWidget.Patrimonio -> patrimonio(context, contenido.cifras, aspecto, tamano, lineas)
            is ContenidoWidget.Vacio -> vacio(context, contenido)
        }
        if (alTocar != null) vistas.setOnClickPendingIntent(android.R.id.background, alTocar)
        return vistas
    }

    // ---- «Este mes» ----

    private fun esteMes(context: Context, c: CifrasEsteMes, aspecto: AspectoWidget, tamano: SizeF): RemoteViews {
        val ancho = tamano.width >= ANCHO_DISEÑO_ANCHO
        val alto = tamano.height
        val v = RemoteViews(context.packageName, if (ancho) R.layout.escritorio_este_mes_ancho else R.layout.escritorio_este_mes_compacto)
        val ocultos = aspecto.ocultos
        fun importe(d: Dinero) = if (ocultos) IMPORTE_OCULTO else Escritorio.euros(d)

        val mesYVista = context.getString(R.string.escritorio_mes_y_vista, Escritorio.nombreMes(c.mes), aspecto.nombreVista)
        v.setTextViewText(R.id.escritorio_titulo, context.getString(R.string.escritorio_este_mes))
        v.setTextViewText(R.id.escritorio_subtitulo, mesYVista)
        v.setTextViewText(R.id.escritorio_cifra_etiqueta, context.getString(R.string.escritorio_gastado))
        v.setTextViewText(R.id.escritorio_cifra, importe(c.gastado))
        v.setTextViewText(R.id.escritorio_ingresado, importe(c.ingresado))
        v.setTextViewText(R.id.escritorio_ahorro, if (ocultos) IMPORTE_OCULTO else Escritorio.conSigno(c.ahorro))
        v.colorDeTexto(
            context,
            R.id.escritorio_ahorro,
            when {
                c.ahorro.centimos < 0 -> R.color.escritorio_negativo
                c.ahorro.centimos > 0 -> R.color.escritorio_positivo
                else -> R.color.escritorio_texto
            },
        )
        v.setTextViewText(R.id.escritorio_invertido, importe(c.invertido))
        // Lo invertido va aparte: solo sale, en el diseño ancho, el mes que hay algo.
        v.visible(R.id.escritorio_columna_invertido, ancho && c.invertido.centimos > 0)

        val barra = barraDe(c.barra)
        BARRAS.forEach { v.visible(it, it == barra) }
        v.setProgressBar(barra, 100, c.barra.relleno, false)
        val texto = textoBarra(context, c.barra, ocultos)
        v.setTextViewText(R.id.escritorio_barra_texto, texto)
        // El tanto por ciento del presupuesto a la derecha de la barra, del color de la barra; tapado, ya va en el texto.
        val presupuesto = (c.barra as? BarraDelMes.FrenteAlPresupuesto)?.progreso
        v.visible(R.id.escritorio_barra_porcentaje, presupuesto != null && !ocultos)
        if (presupuesto != null) {
            v.setTextViewText(R.id.escritorio_barra_porcentaje, context.getString(R.string.escritorio_porcentaje, presupuesto.porcentaje))
            v.colorDeTexto(context, R.id.escritorio_barra_porcentaje, colorDe(presupuesto.estado))
        }

        // Lo que no cabe a lo alto se quita: primero lo ingresado y el ahorro, después el texto de la barra.
        if (ancho) {
            v.visible(R.id.escritorio_detalle, alto >= ALTO_DETALLE_ANCHO)
            v.visible(R.id.escritorio_pie_barra, alto >= ALTO_PIE)
        } else {
            v.visible(R.id.escritorio_detalle, alto >= ALTO_DETALLE_COMPACTO)
            v.visible(R.id.escritorio_barra_texto, alto >= ALTO_PIE)
        }
        v.visible(R.id.escritorio_cifra_etiqueta, alto >= ALTO_ETIQUETA)

        val voz = if (ocultos) {
            context.getString(R.string.escritorio_voz_este_mes_oculto, Escritorio.nombreMes(c.mes), aspecto.nombreVista, texto)
        } else {
            context.getString(
                R.string.escritorio_voz_este_mes,
                Escritorio.nombreMes(c.mes),
                aspecto.nombreVista,
                Escritorio.euros(c.gastado),
                Escritorio.euros(c.ingresado),
                Escritorio.conSigno(c.ahorro),
                texto,
            )
        }
        v.setContentDescription(android.R.id.background, voz)
        return v
    }

    @IdRes
    private fun barraDe(barra: BarraDelMes): Int = when (barra) {
        is BarraDelMes.FrenteAlPresupuesto -> when (barra.progreso.estado) {
            EstadoPresupuesto.VERDE -> R.id.escritorio_barra_verde
            EstadoPresupuesto.AMBAR -> R.id.escritorio_barra_ambar
            EstadoPresupuesto.ROJO -> R.id.escritorio_barra_rojo
        }
        is BarraDelMes.FrenteALoIngresado -> if (barra.deMas.centimos > 0) R.id.escritorio_barra_rojo else R.id.escritorio_barra_neutra
        BarraDelMes.SinReferencia -> R.id.escritorio_barra_neutra
    }

    @ColorRes
    private fun colorDe(estado: EstadoPresupuesto): Int = when (estado) {
        EstadoPresupuesto.VERDE -> R.color.escritorio_verde
        EstadoPresupuesto.AMBAR -> R.color.escritorio_ambar
        EstadoPresupuesto.ROJO -> R.color.escritorio_rojo
    }

    /** «Quedan 312 € del presupuesto», «40 € por encima del presupuesto», «82 % de lo ingresado»… */
    fun textoBarra(context: Context, barra: BarraDelMes, ocultos: Boolean): String = when (barra) {
        is BarraDelMes.FrenteAlPresupuesto -> {
            val p = barra.progreso
            when {
                ocultos -> context.getString(R.string.escritorio_del_presupuesto, p.porcentaje)
                p.pasado -> context.getString(R.string.escritorio_pasado, Escritorio.euros(-p.restante))
                else -> context.getString(R.string.escritorio_quedan, Escritorio.euros(p.restante))
            }
        }
        is BarraDelMes.FrenteALoIngresado -> when {
            ocultos || barra.deMas.centimos <= 0 -> context.getString(R.string.escritorio_de_lo_ingresado, barra.porcentaje)
            else -> context.getString(R.string.escritorio_mas_que_ingresado, Escritorio.euros(barra.deMas))
        }
        BarraDelMes.SinReferencia -> context.getString(R.string.escritorio_sin_ingresos)
    }

    // ---- «Patrimonio» ----

    private fun patrimonio(
        context: Context,
        c: CifrasPatrimonio,
        aspecto: AspectoWidget,
        tamano: SizeF,
        lineas: MutableMap<Pair<Int, Int>, Bitmap?>,
    ): RemoteViews {
        val ancho = tamano.width >= ANCHO_DISEÑO_ANCHO
        val alto = tamano.height
        val v = RemoteViews(context.packageName, if (ancho) R.layout.escritorio_patrimonio_ancho else R.layout.escritorio_patrimonio_compacto)
        val ocultos = aspecto.ocultos

        v.setTextViewText(R.id.escritorio_titulo, context.getString(R.string.escritorio_patrimonio))
        v.setTextViewText(R.id.escritorio_subtitulo, aspecto.nombreVista)
        val cifra = if (ocultos) IMPORTE_OCULTO else Escritorio.euros(c.patrimonio)
        v.setTextViewText(R.id.escritorio_cifra, if (c.estimado) conMarcaDeEstimado(cifra) else cifra)

        // Cuánto ha cambiado desde el cierre del mes anterior; tapado, solo el tanto por ciento.
        val cambio = textoCambio(context, c, ocultos, conPorcentaje = ancho)
        v.visible(R.id.escritorio_cambio, cambio != null)
        if (cambio != null) {
            v.setTextViewText(R.id.escritorio_cambio, cambio)
            // La flecha dice hacia dónde va sin depender del color; lo que se queda en cero euros no lleva.
            val flecha = when (Escritorio.signo(c.cambioDelMes ?: Dinero.CERO)) {
                1 -> R.drawable.escritorio_flecha_subida
                -1 -> R.drawable.escritorio_flecha_bajada
                else -> 0
            }
            v.setTextViewCompoundDrawablesRelative(R.id.escritorio_cambio, flecha, 0, 0, 0)
        }

        // La línea, si cabe: del ancho del widget menos su relleno.
        val alturaLinea = if (ancho) ALTO_LINEA_ANCHO else ALTO_LINEA_COMPACTO
        val conLinea = c.evolucion.size >= 2 && alto >= (if (ancho) ALTO_CON_LINEA_ANCHO else ALTO_CON_LINEA_COMPACTO)
        val linea = if (!conLinea) {
            null
        } else {
            val anchoLinea = (tamano.width - 2 * RELLENO_DP).coerceAtLeast(1f)
            val clave = anchoLinea.toInt() to alturaLinea.toInt()
            lineas.getOrPut(clave) {
                LineaEscritorio.dibujar(
                    c.evolucion.map { it.valor.centimos },
                    c.inicioDelMes,
                    anchoLinea,
                    alturaLinea,
                    context.resources.displayMetrics.density,
                )
            }
        }
        v.visible(R.id.escritorio_linea, linea != null)
        if (linea != null) v.setImageViewBitmap(R.id.escritorio_linea, linea)

        // El reparto entre cartera y cuentas: en el estrecho, los tantos por ciento; en el ancho, los importes (o los
        // tantos por ciento si están tapados).
        val reparto = c.reparto
        v.visible(R.id.escritorio_barra_reparto, reparto != null && alto >= ALTO_REPARTO)
        v.visible(R.id.escritorio_leyenda, reparto != null && alto >= (if (ancho) ALTO_LEYENDA_ANCHO else ALTO_LEYENDA_COMPACTO))
        if (reparto != null) {
            v.setProgressBar(R.id.escritorio_barra_reparto, 100, reparto.cartera, false)
            val enImportes = ancho && !ocultos
            v.setTextViewText(
                R.id.escritorio_reparto_cartera,
                if (enImportes) Escritorio.euros(c.cartera) else context.getString(R.string.escritorio_porcentaje, reparto.cartera),
            )
            v.setTextViewText(
                R.id.escritorio_reparto_cuentas,
                if (enImportes) Escritorio.euros(c.cuentas) else context.getString(R.string.escritorio_porcentaje, reparto.cuentas),
            )
        }

        val partes = listOfNotNull(
            textoCambio(context, c, ocultos, conPorcentaje = true),
            reparto?.let { context.getString(R.string.escritorio_voz_reparto, it.cartera, it.cuentas) },
        ).joinToString(". ")
        val voz = when {
            ocultos -> context.getString(R.string.escritorio_voz_patrimonio_oculto, aspecto.nombreVista, partes)
            c.estimado -> context.getString(R.string.escritorio_voz_patrimonio_estimado, aspecto.nombreVista, Escritorio.euros(c.patrimonio), partes)
            else -> context.getString(R.string.escritorio_voz_patrimonio, aspecto.nombreVista, Escritorio.euros(c.patrimonio), partes)
        }
        v.setContentDescription(android.R.id.background, voz)
        return v
    }

    /**
     * «+1.235 € · +2,6 % este mes» (sin el tanto por ciento si no cabe o no lo hay); tapado, «+2,6 % este mes». null si
     * el cambio no se sabe, o si está tapado y no hay tanto por ciento que dar.
     */
    fun textoCambio(context: Context, c: CifrasPatrimonio, ocultos: Boolean, conPorcentaje: Boolean): String? {
        val cambio = c.cambioDelMes ?: return null
        val porcentaje = c.porcentajeDelMes?.let(Escritorio::porcentajeConSigno)
        val cifra = when {
            ocultos -> porcentaje ?: return null
            conPorcentaje && porcentaje != null -> context.getString(R.string.escritorio_cifra_y_porcentaje, Escritorio.conSigno(cambio), porcentaje)
            else -> Escritorio.conSigno(cambio)
        }
        return context.getString(R.string.escritorio_este_mes_cambio, cifra)
    }

    /** «≈ 48.215 €», con la marca más pequeña: es una estimación porque lleva compras deducidas de Trade Republic. */
    private fun conMarcaDeEstimado(cifra: String): CharSequence = SpannableStringBuilder("≈ ").apply {
        setSpan(RelativeSizeSpan(0.6f), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        append(cifra)
    }

    // ---- Sin nada todavía ----

    private fun vacio(context: Context, contenido: ContenidoWidget.Vacio): RemoteViews {
        val layout = when (contenido.tipo) {
            TipoWidget.ESTE_MES -> R.layout.escritorio_vacio_este_mes
            TipoWidget.PATRIMONIO -> R.layout.escritorio_vacio_patrimonio
        }
        val v = RemoteViews(context.packageName, layout)
        val texto = context.getString(if (contenido.sinEstrenar) R.string.escritorio_vacio_sin_configurar else R.string.escritorio_vacio_sin_datos)
        v.setTextViewText(R.id.escritorio_vacio_titulo, context.getString(R.string.escritorio_vacio_titulo))
        v.setTextViewText(R.id.escritorio_vacio_texto, texto)
        v.setContentDescription(android.R.id.background, context.getString(R.string.escritorio_vacio_titulo) + ". " + texto)
        return v
    }

    // ---- Piezas ----

    private fun RemoteViews.visible(@IdRes id: Int, visible: Boolean) = setViewVisibility(id, if (visible) View.VISIBLE else View.GONE)

    /**
     * El color de un texto desde un recurso. Desde Android 12 se resuelve en el escritorio, así sigue al modo claro u
     * oscuro aunque cambie después; en Android 11 se resuelve al pintar.
     */
    private fun RemoteViews.colorDeTexto(context: Context, @IdRes id: Int, @ColorRes color: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setColor(id, "setTextColor", color)
        } else {
            setTextColor(id, context.getColor(color))
        }
    }

    private val BARRAS = listOf(R.id.escritorio_barra_verde, R.id.escritorio_barra_ambar, R.id.escritorio_barra_rojo, R.id.escritorio_barra_neutra)

    /** El escritorio no acepta más tamaños por widget. */
    private const val MAX_TAMANOS = 16

    /** El relleno de los widgets (`@dimen/escritorio_relleno`), en dp. */
    private const val RELLENO_DP = 16f

    // Las alturas (dp) a partir de las que cabe cada cosa. Por debajo se quita.
    private const val ALTO_ETIQUETA = 120f
    private const val ALTO_PIE = 128f
    private const val ALTO_DETALLE_COMPACTO = 176f
    private const val ALTO_DETALLE_ANCHO = 150f
    private const val ALTO_REPARTO = 124f
    private const val ALTO_LEYENDA_COMPACTO = 160f
    private const val ALTO_LEYENDA_ANCHO = 136f
    private const val ALTO_CON_LINEA_COMPACTO = 204f
    private const val ALTO_CON_LINEA_ANCHO = 176f
    private const val ALTO_LINEA_COMPACTO = 36f
    private const val ALTO_LINEA_ANCHO = 40f
}
