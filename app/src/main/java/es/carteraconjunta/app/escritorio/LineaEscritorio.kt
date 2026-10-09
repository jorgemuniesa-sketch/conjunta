package es.carteraconjunta.app.escritorio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * La línea del widget «Cartera» (lo que harían 100 € en el último mes) y la marca de la barra de «Este mes», dibujada en un `Bitmap` de solo transparencia (`ALPHA_8`): el
 * color se lo pone la vista que la enseña (con `android:tint`), así ocupa la cuarta parte
 * que uno en color y se ve nítida a la densidad del móvil. Lo que viaja al escritorio tiene un límite de tamaño: por eso
 * no pasa de [MAX_ANCHO] × [MAX_ALTO] píxeles.
 *
 * Lo anterior al mes en curso va tenue y fino; el mes en curso, entero y con un degradado debajo, para que se vea de
 * un golpe lo que cuenta «este mes»; el día de partida del mes lleva un punto pequeño y hoy, uno más grande con un halo.
 * La curva pasa por todos los puntos sin pasarse de ellos (Fritsch–Carlson): no inventa picos que no hubo. Las cuentas
 * son de píxeles, no de dinero.
 */
internal object LineaEscritorio {

    const val MAX_ANCHO = 1_100
    const val MAX_ALTO = 220

    /**
     * [valores] son los del patrimonio de cada día, en céntimos y por orden; [inicioDelMes], el índice del cierre del mes
     * anterior (o -1 si la línea empieza después, y entonces es toda del mes). null con menos de dos puntos.
     */
    fun dibujar(valores: List<Long>, inicioDelMes: Int, anchoDp: Float, altoDp: Float, densidad: Float): Bitmap? {
        if (valores.size < 2 || anchoDp <= 0f || altoDp <= 0f) return null
        val escala = minOf(densidad, MAX_ANCHO / anchoDp, MAX_ALTO / altoDp)
        val ancho = (anchoDp * escala).roundToInt().coerceAtLeast(2)
        val alto = (altoDp * escala).roundToInt().coerceAtLeast(2)
        val bitmap = createBitmap(ancho, alto, Bitmap.Config.ALPHA_8)
        val lienzo = Canvas(bitmap)

        val grosor = GROSOR_DP * escala
        val halo = HALO_DP * escala
        // Sitio para el halo de hoy a la derecha y arriba, y para que el trazo no se corte abajo.
        val izquierda = grosor
        val derecha = ancho - halo
        val arriba = halo
        val abajo = alto - grosor * 1.5f

        val minimo = valores.min()
        val rango = valores.max() - minimo
        val ultimo = valores.lastIndex
        val xs = FloatArray(valores.size) { i -> izquierda + (derecha - izquierda) * i / ultimo }
        val ys = FloatArray(valores.size) { i ->
            if (rango == 0L) (arriba + abajo) / 2f else abajo - (abajo - arriba) * ((valores[i] - minimo).toFloat() / rango)
        }
        val tangentes = tangentes(xs, ys)
        val desde = inicioDelMes.coerceIn(0, ultimo)

        val trazo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        if (desde > 0) {
            trazo.strokeWidth = grosor * 0.8f
            trazo.alpha = ALFA_ANTES
            lienzo.drawPath(curva(xs, ys, tangentes, 0, desde), trazo)
        }

        // El degradado bajo el mes en curso, del tono de la línea a nada.
        val relleno = curva(xs, ys, tangentes, desde, ultimo).apply {
            lineTo(xs[ultimo], alto.toFloat())
            lineTo(xs[desde], alto.toFloat())
            close()
        }
        val cima = ys.slice(desde..ultimo).min()
        val degradado = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(0f, cima, 0f, alto.toFloat(), argb(ALFA_RELLENO), argb(0), Shader.TileMode.CLAMP)
        }
        lienzo.drawPath(relleno, degradado)

        trazo.strokeWidth = grosor
        trazo.alpha = 255
        lienzo.drawPath(curva(xs, ys, tangentes, desde, ultimo), trazo)

        val punto = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        if (desde > 0) {
            punto.alpha = ALFA_ANTES
            lienzo.drawCircle(xs[desde], ys[desde], grosor * 1.1f, punto)
        }
        punto.alpha = ALFA_HALO
        lienzo.drawCircle(xs[ultimo], ys[ultimo], halo, punto)
        punto.alpha = 255
        lienzo.drawCircle(xs[ultimo], ys[ultimo], grosor * 1.6f, punto)
        return bitmap
    }

    /**
     * La marca del mes pasado a estas alturas sobre la barra de «Este mes»: una raya vertical redondeada en [fraccion]
     * del ancho (de 0 a 1), del alto entero. Como la línea, de solo transparencia: el color se lo pone la vista.
     */
    fun marca(fraccion: Float, anchoDp: Float, altoDp: Float, densidad: Float): Bitmap? {
        if (anchoDp <= 0f || altoDp <= 0f) return null
        val escala = minOf(densidad, MAX_ANCHO / anchoDp, MAX_ALTO / altoDp)
        val ancho = (anchoDp * escala).roundToInt().coerceAtLeast(2)
        val alto = (altoDp * escala).roundToInt().coerceAtLeast(2)
        val bitmap = createBitmap(ancho, alto, Bitmap.Config.ALPHA_8)
        val grosor = GROSOR_MARCA_DP * escala
        // Dentro de la barra aunque esté en un extremo.
        val x = (fraccion.coerceIn(0f, 1f) * ancho).coerceIn(grosor / 2f, ancho - grosor / 2f)
        val pincel = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        Canvas(bitmap).drawRoundRect(x - grosor / 2f, 0f, x + grosor / 2f, alto.toFloat(), grosor / 2f, grosor / 2f, pincel)
        return bitmap
    }

    /**
     * Las pendientes de una curva que pasa por todos los puntos sin salirse de ellos (Fritsch–Carlson): donde la serie
     * cambia de sentido, o se queda igual, la pendiente es cero y la curva no hace picos de más.
     */
    private fun tangentes(xs: FloatArray, ys: FloatArray): FloatArray {
        val n = xs.size
        val secantes = FloatArray(n - 1) { i -> (ys[i + 1] - ys[i]) / (xs[i + 1] - xs[i]) }
        val m = FloatArray(n)
        m[0] = secantes[0]
        m[n - 1] = secantes[n - 2]
        for (i in 1 until n - 1) {
            m[i] = if (secantes[i - 1] * secantes[i] <= 0f) 0f else (secantes[i - 1] + secantes[i]) / 2f
        }
        for (i in 0 until n - 1) {
            if (secantes[i] == 0f) {
                m[i] = 0f
                m[i + 1] = 0f
                continue
            }
            val a = m[i] / secantes[i]
            val b = m[i + 1] / secantes[i]
            val s = a * a + b * b
            if (s > 9f) {
                val t = 3f / sqrt(s)
                m[i] = t * a * secantes[i]
                m[i + 1] = t * b * secantes[i]
            }
        }
        return m
    }

    /** El trozo de curva del punto [desde] al [hasta], con sus controles de Bézier a un tercio de cada tramo. */
    private fun curva(xs: FloatArray, ys: FloatArray, m: FloatArray, desde: Int, hasta: Int): Path = Path().apply {
        moveTo(xs[desde], ys[desde])
        for (i in desde until hasta) {
            val tercio = (xs[i + 1] - xs[i]) / 3f
            cubicTo(xs[i] + tercio, ys[i] + m[i] * tercio, xs[i + 1] - tercio, ys[i + 1] - m[i + 1] * tercio, xs[i + 1], ys[i + 1])
        }
    }

    /** Un color con solo [alfa]: en un `Bitmap` de transparencia el tono no cuenta. */
    private fun argb(alfa: Int): Int = alfa shl 24

    private const val GROSOR_DP = 2f
    private const val GROSOR_MARCA_DP = 2.5f
    private const val HALO_DP = 6f
    private const val ALFA_ANTES = 115
    private const val ALFA_RELLENO = 80
    private const val ALFA_HALO = 70
}
