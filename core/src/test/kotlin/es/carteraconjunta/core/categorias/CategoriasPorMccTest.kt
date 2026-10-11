package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.modelo.Categoria
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** La tabla de tipos de comercio (ISO 18245) a las categorías de la app. */
class CategoriasPorMccTest {

    private fun categoria(mcc: String) = CategoriasPorMcc.categoria(mcc)

    @Test
    fun `los tipos de comercio de cada dia van a su categoria`() {
        val esperado = mapOf(
            "5411" to Categoria.SUPERMERCADO, "5499" to Categoria.SUPERMERCADO, "5462" to Categoria.SUPERMERCADO,
            "5812" to Categoria.RESTAURANTES, "5813" to Categoria.RESTAURANTES, "5814" to Categoria.RESTAURANTES,
            "5541" to Categoria.COCHE, "5542" to Categoria.COCHE, "7523" to Categoria.COCHE,
            "4111" to Categoria.TRANSPORTE, "4121" to Categoria.TRANSPORTE, "4784" to Categoria.COCHE,
            "7538" to Categoria.COCHE, "4511" to Categoria.VIAJES,
            "4900" to Categoria.SUMINISTROS, "6513" to Categoria.VIVIENDA, "1711" to Categoria.HOGAR,
            "4814" to Categoria.TELEFONO, "4812" to Categoria.TELEFONO,
            "4899" to Categoria.SUSCRIPCIONES, "5815" to Categoria.SUSCRIPCIONES, "5817" to Categoria.SUSCRIPCIONES,
            "5818" to Categoria.SUSCRIPCIONES, "5968" to Categoria.SUSCRIPCIONES,
            "5311" to Categoria.COMPRAS, "5651" to Categoria.ROPA, "5732" to Categoria.COMPRAS,
            "5712" to Categoria.HOGAR, "5999" to Categoria.COMPRAS, "5942" to Categoria.OCIO,
            "5912" to Categoria.SALUD, "8011" to Categoria.SALUD, "8021" to Categoria.SALUD, "8043" to Categoria.SALUD,
            "6300" to Categoria.SEGUROS, "5960" to Categoria.SEGUROS,
            "9311" to Categoria.IMPUESTOS, "9222" to Categoria.IMPUESTOS, "9399" to Categoria.IMPUESTOS,
            "6011" to Categoria.EFECTIVO, "6010" to Categoria.EFECTIVO,
        )
        for ((mcc, c) in esperado) assertEquals(mcc, c, categoria(mcc))
    }

    @Test
    fun `cada uno con lo que es, en minusculas`() {
        assertEquals(TipoDeComercio("5411", "supermercados", Categoria.SUPERMERCADO), CategoriasPorMcc.tipo("5411"))
        assertEquals("aparcamientos", CategoriasPorMcc.tipo("7523")!!.descripcion)
        assertEquals("cajeros automáticos", CategoriasPorMcc.tipo("6011")!!.descripcion)
        assertEquals("veterinarios", CategoriasPorMcc.tipo("0742")!!.descripcion)
    }

    @Test
    fun `aerolineas, alquiler de coches y hoteles van por rangos`() {
        for (mcc in listOf("3000", "3058", "3350")) assertEquals(mcc, "aerolíneas", CategoriasPorMcc.tipo(mcc)!!.descripcion)
        assertEquals(Categoria.VIAJES, categoria("3001"))
        assertEquals("alquiler de coches", CategoriasPorMcc.tipo("3351")!!.descripcion)
        assertEquals(Categoria.VIAJES, categoria("3500"))
        assertEquals("hoteles y alojamientos", CategoriasPorMcc.tipo("3501")!!.descripcion)
        // Los hoteles no tienen categoría propia: van con los viajes, a transporte.
        assertEquals(Categoria.VIAJES, categoria("3999"))
    }

    @Test
    fun `lo que no es un gasto de nada en concreto se queda sin categoria pero se sabe que es`() {
        for (mcc in listOf("6012", "6051", "6211", "4829", "8641", "8111")) {
            assertTrue(mcc, CategoriasPorMcc.tipo(mcc) != null)
            assertNull(mcc, categoria(mcc))
        }
    }

    @Test
    fun `cada tipo de comercio va a su categoria propia`() {
        // Viajes y hoteles a viajes; cuidado personal, deporte y veterinario a los suyos; ocio a ocio; educación a
        // educación; gestoría a impuestos y tasas; ONG a regalos y donaciones.
        val esperadas = mapOf(
            "7011" to Categoria.VIAJES, "4722" to Categoria.VIAJES, "7230" to Categoria.CUIDADO_PERSONAL,
            "7997" to Categoria.DEPORTE, "0742" to Categoria.MASCOTAS, "7832" to Categoria.OCIO, "7995" to Categoria.OCIO,
            "8220" to Categoria.EDUCACION, "8351" to Categoria.EDUCACION, "8931" to Categoria.IMPUESTOS,
            "8398" to Categoria.REGALOS, "5992" to Categoria.REGALOS, "5995" to Categoria.MASCOTAS, "5977" to Categoria.CUIDADO_PERSONAL,
        )
        for ((mcc, categoria) in esperadas) assertEquals(mcc, categoria, categoria(mcc))
    }

    @Test
    fun `lo que no es un tipo de comercio conocido no da nada`() {
        for (mcc in listOf("1234", "0000", "9999", "541", "54111", "54A1", "", " 5411")) assertNull(mcc, CategoriasPorMcc.tipo(mcc))
        assertNull(CategoriasPorMcc.tipo(null))
    }

    @Test
    fun `la tabla no repite codigos ni da categorias que no son de gasto`() {
        val todos = CategoriasPorMcc.todos()
        assertEquals(todos.size, todos.map { it.mcc }.toSet().size)
        // Ni Bizum ni otros gastos: un tipo de comercio dice algo más.
        val deGasto = Categoria.DE_GASTO.toSet() - setOf(Categoria.BIZUM, Categoria.OTROS_GASTOS)
        for (t in todos) {
            assertTrue(t.mcc, t.categoria == null || t.categoria in deGasto)
            assertTrue(t.mcc, t.descripcion.isNotBlank() && t.descripcion == t.descripcion.trim())
            // En minúsculas, salvo las siglas.
            assertTrue(t.mcc, t.descripcion.first().isLowerCase() || t.descripcion.substringBefore(' ').all { it.isUpperCase() })
            assertEquals(t, CategoriasPorMcc.tipo(t.mcc))
        }
        assertTrue(todos.size > 1_000)
        // Todas las categorías de gasto tienen algún tipo de comercio, salvo las comisiones del banco, que no se pagan
        // con tarjeta.
        val usadas = todos.mapNotNull { it.categoria }.toSet()
        assertEquals(setOf(Categoria.COMISIONES), deGasto - usadas)
    }
}
