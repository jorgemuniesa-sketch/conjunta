package es.carteraconjunta.app.avisos

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.avisos.DatosDePrueba.Companion.DIA
import es.carteraconjunta.app.avisos.DatosDePrueba.Companion.MIERCOLES
import es.carteraconjunta.app.cartera.RepositorioPanel
import es.carteraconjunta.app.datos.Preferencias
import es.carteraconjunta.app.objetivos.RepositorioObjetivos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.ClavePrivada
import es.carteraconjunta.core.seguridad.AlmacenSecretos
import es.carteraconjunta.core.seguridad.CifradorAesGcm
import es.carteraconjunta.core.seguridad.Secretos
import es.carteraconjunta.core.seguridad.Soporte
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.objetivos.IconoObjetivo
import es.carteraconjunta.core.objetivos.Objetivo
import es.carteraconjunta.core.objetivos.QueCuenta
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.KeyPairGenerator
import java.time.LocalDate
import java.util.Base64
import java.util.zip.ZipInputStream
import javax.crypto.KeyGenerator

/** Exportar y restaurar: sin secretos, ida y vuelta sin perder nada y rechazo de archivos malos. Datos inventados. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CopiasTest {
    private val origen = DatosDePrueba()
    private val destino = DatosDePrueba()

    @After
    fun cerrar() {
        origen.close()
        destino.close()
    }

    private fun sembrar(d: DatosDePrueba) {
        d.insertar("people", mapOf("id" to "p1", "name" to "Ana Inventada", "actualizado_en" to 5L, "origen" to DatosDePrueba.ORIGEN, "borrado" to false))
        d.cuenta("c1", banco = "Ibercaja", permisoHasta = MIERCOLES + 30 * DIA, alias = "Nómina; casa")
        d.cuenta("c2", banco = "Trade Republic", titular = "conjunta", saldo = null, borrado = true)
        d.movimiento("c1", "m1", "2026-10-01", -1_234, "supermercado", descripcion = "=HYPERLINK(\"http://ejemplo.invalid\")")
        d.movimiento("c1", "m2", "2026-10-02", 250_000, "nomina", descripcion = "Nómina \"octubre\"\nlínea dos")
        d.movimiento("c1", "m3", "2026-10-03", -500, borrado = true)
        d.insertar(
            "funds",
            mapOf("isin" to "IE00B4L5Y983", "ticker" to "EUNL", "name" to "MSCI World inventado", "index_key" to "world", "ter" to "0.20", "actualizado_en" to 7L, "origen" to DatosDePrueba.ORIGEN, "borrado" to false),
        )
        d.insertar(
            "prices",
            mapOf("isin" to "IE00B4L5Y983", "date" to "2026-10-01", "price" to "101.2345", "source" to "eodhd", "actualizado_en" to 8L, "origen" to DatosDePrueba.ORIGEN, "borrado" to false),
        )
        d.insertar(
            "holdings",
            mapOf("person" to "p1", "isin" to "IE00B4L5Y983", "shares" to "12.5", "avg_price" to "80.10", "as_of" to "2026-01-01", "source" to "manual", "actualizado_en" to 9L, "origen" to DatosDePrueba.ORIGEN, "borrado" to false),
        )
        d.insertar(
            "snapshots",
            mapOf("date" to "2026-10-01", "portfolio_value_cents" to 1_000_000L, "invested_cents" to 900_000L, "p1_value_cents" to 1L, "p2_value_cents" to 2L, "cash_cents" to 3L, "estimated" to true),
        )
        d.ejecucion("bancos", MIERCOLES, ok = false, nota = "nota de error inventada")
        // Dos objetivos de ahorro: uno vivo, con fecha, y otro borrado, sin fecha y contando una cuenta.
        d.insertar("goals", objetivo("obj-1", "Entrada del piso", 6_000_000, "2028-06-30", "total", "todo", null, "casa", creado = 10, actualizado = 10))
        d.insertar("goals", objetivo("obj-2", "Colchón; \"seis\" meses", 1_200_000, null, "conjunta", "cuenta", "c1", "colchon", creado = 11, actualizado = 12, borrado = true))
    }

    private fun objetivo(
        id: String, nombre: String, centimos: Long, fecha: String?, vista: String, cuenta: String, cuentaId: String?, icono: String,
        creado: Long, actualizado: Long, borrado: Boolean = false,
    ) = mapOf(
        "id" to id, "name" to nombre, "target_cents" to centimos, "deadline" to fecha, "scope" to vista, "counts" to cuenta,
        "account_id" to cuentaId, "icon" to icono, "created_at" to creado, "actualizado_en" to actualizado,
        "origen" to DatosDePrueba.ORIGEN, "borrado" to borrado,
    )

    private fun exportar(d: DatosDePrueba, preferencias: Map<String, String> = mapOf("yo" to "p1")): ByteArray =
        ByteArrayOutputStream().also { Copias(d.db).exportar(it, preferencias, MIERCOLES) }.toByteArray()

    private fun entradas(zip: ByteArray): Map<String, String> = buildMap {
        ZipInputStream(ByteArrayInputStream(zip)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                put(e.name, z.readBytes().toString(Charsets.UTF_8))
            }
        }
    }

    private fun leer(bytes: ByteArray, d: DatosDePrueba = destino) = Copias(d.db).leer(ByteArrayInputStream(bytes), MIERCOLES)

    /** Todas las filas de todas las tablas que viajan en la exportación. */
    private fun volcado(d: DatosDePrueba): Map<String, List<List<Any?>>> =
        Copias(d.db).tablas().associateWith { t ->
            d.sql.query("SELECT * FROM `$t` ORDER BY 1, 2").use { c ->
                buildList {
                    while (c.moveToNext()) {
                        add((0 until c.columnCount).map { i -> if (c.isNull(i)) null else c.getString(i) })
                    }
                }
            }
        }

    @Test
    fun laExportacionNoLlevaNingunSecreto() {
        // Secretos falsos en un almacén como el de la app (archivo cifrado) y en las preferencias de otros módulos.
        val context = ApplicationProvider.getApplicationContext<Context>()
        val archivo = File(context.noBackupFilesDir, "secretos-prueba.bin")
        val clave = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val secretos = Secretos(AlmacenSecretos(CifradorAesGcm({ clave }), Archivo(archivo), { "movil-a" }, { 1L })) { "2026-10-07" }
        val rsa = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val pkcs8 = Base64.getEncoder().encodeToString(rsa.private.encoded)
        secretos.guardarClaveBanco(Persona.P1, "0a1b2c3d-0000-4000-8000-0123456789ab", ClavePrivada.dePkcs8Base64(pkcs8))
        secretos.guardarTokenEodhd("tokenEodhdInventadoXYZ123")
        secretos.guardar("sesion.ibercaja", "sesion-inventada-5f2a9c")
        secretos.guardar(AlmacenSecretos.LOCAL + "sinc.clave", "claveEmparejamientoInventadaQ1w2E3")
        sembrar(origen)

        val zip = exportar(origen)
        val todo = entradas(zip).values.joinToString("\n") + String(zip, Charsets.ISO_8859_1)
        for (secreto in listOf(pkcs8, pkcs8.take(40), "0a1b2c3d-0000-4000-8000-0123456789ab", "tokenEodhdInventadoXYZ123", "sesion-inventada-5f2a9c", "claveEmparejamientoInventadaQ1w2E3")) {
            assertFalse("La exportación contiene un secreto", todo.contains(secreto))
        }
        // Y sí lleva los datos.
        assertTrue(todo.contains("Ana Inventada"))
        assertFalse(entradas(zip).getValue(Copias.DATOS).contains("nota de error inventada"))
    }

    @Test
    fun jsonConTodasLasTablasYFilasBorradasYCsvLegibles() {
        sembrar(origen)
        val e = entradas(exportar(origen))
        val json = Json.parseToJsonElement(e.getValue(Copias.DATOS)).jsonObject
        assertEquals(Copias.FORMATO, (json["formato"] as JsonPrimitive).content)
        val tablas = json.getValue("tablas").jsonObject
        assertFalse(tablas.containsKey("sync_runs"))
        assertTrue(tablas.keys.containsAll(listOf("accounts", "movements", "funds", "prices", "holdings", "snapshots", "people", "category_rules", "goals")))
        assertEquals(3, (tablas.getValue("movements") as JsonObject).getValue("filas").jsonArray.size)
        assertEquals(2, (tablas.getValue("accounts") as JsonObject).getValue("filas").jsonArray.size)

        assertEquals(
            setOf("csv/movimientos.csv", "csv/cuentas.csv", "csv/fondos.csv", "csv/planes.csv", "csv/compras.csv", "csv/participaciones.csv", "csv/precios.csv"),
            e.keys - Copias.DATOS,
        )
        val csvMovimientos = e.getValue("csv/movimientos.csv")
        assertEquals(0xFEFF, csvMovimientos[0].code)
        val movimientos = csvMovimientos.drop(1).split("\r\n").filter { it.isNotEmpty() }
        assertEquals("fecha;banco;cuenta;titular;importe;concepto;contraparte;categoria;origen_categoria;origen", movimientos[0])
        // Sin el borrado, importe en euros con coma, y la fórmula neutralizada con un apóstrofo.
        assertEquals(3, movimientos.size)
        assertEquals("2026-10-01;Ibercaja;\"Nómina; casa\";p1;-12,34;\"'=HYPERLINK(\"\"http://ejemplo.invalid\"\")\";;supermercado;manual;banco", movimientos[1])
        assertTrue(movimientos[2].contains(";2500,00;\"Nómina \"\"octubre\"\"\nlínea dos\";"))
        assertTrue(e.getValue("csv/precios.csv").contains("IE00B4L5Y983;2026-10-01;101,2345;eodhd"))
        assertTrue(e.getValue("csv/cuentas.csv").contains(";1234,56;"))
        assertFalse(e.getValue("csv/cuentas.csv").contains("Trade Republic"))
    }

    @Test
    fun idaYVueltaSinPerderNada() {
        sembrar(origen)
        // El destino tenía otros datos: se sustituyen todos.
        destino.cuenta("vieja", banco = "Banco Viejo")
        destino.movimiento("vieja", "x", "2025-01-01", -1)
        destino.ejecucion("precios", MIERCOLES - DIA, ok = true)

        val exportacion = leer(exportar(origen, mapOf("yo" to "p1", "nombre_p1" to "Ana Inventada")))
        assertEquals(3, exportacion.filas("movements"))
        assertEquals(2, exportacion.vivas("movements"))
        assertEquals("Ana Inventada", exportacion.preferencias["nombre_p1"])
        Copias(destino.db).restaurar(exportacion)

        assertEquals(volcado(origen), volcado(destino))
        assertEquals(0, destino.contar("accounts", "id = 'vieja'"))
        // El registro de tareas de este móvil no se toca.
        assertEquals(1, destino.contar("sync_runs"))

        // Y exportar de nuevo da lo mismo.
        val otra = entradas(exportar(destino)).getValue(Copias.DATOS)
        assertEquals(entradas(exportar(origen)).getValue(Copias.DATOS), otra)
    }

    @Test
    fun conContrasenaVaCifradaYSoloSeAbreConElla() {
        sembrar(origen)
        val contrasena = "pino y salvia".toCharArray()
        val cifrada = ByteArrayOutputStream().also {
            Copias(origen.db).exportar(it, mapOf("yo" to "p1"), MIERCOLES, contrasena)
        }.toByteArray()
        // Ni es un ZIP ni deja leer nada: ni un concepto, ni un IBAN, ni un nombre.
        assertFalse(cifrada[0] == 'P'.code.toByte() && cifrada[1] == 'K'.code.toByte())
        val enClaro = String(cifrada, Charsets.ISO_8859_1)
        listOf("supermercado", "IE00B4L5Y983", "Ana Inventada", "datos.json").forEach { assertFalse(it, enClaro.contains(it)) }
        // La contraseña que se pasa no se toca (la borra quien la escribió).
        assertEquals("pino y salvia", String(contrasena))

        // Sin contraseña, se pide; con otra, se dice que no la abre; y nada cambia en el destino.
        destino.cuenta("mia")
        val antes = volcado(destino)
        try {
            leer(cifrada)
            fail("Tenía que pedir la contraseña")
        } catch (e: CopiaConContrasena) {
            assertFalse(e.incorrecta)
        }
        try {
            Copias(destino.db).leer(ByteArrayInputStream(cifrada), MIERCOLES, "pino y salvia!".toCharArray())
            fail("Otra contraseña no la abre")
        } catch (e: CopiaConContrasena) {
            assertTrue(e.incorrecta)
            assertEquals(Copias.CONTRASENA_INCORRECTA, e.message)
        }
        assertEquals(antes, volcado(destino))

        // Con la suya, se restaura igual que la que va sin contraseña.
        Copias(destino.db).restaurar(Copias(destino.db).leer(ByteArrayInputStream(cifrada), MIERCOLES, contrasena))
        assertEquals(volcado(origen), volcado(destino))
    }

    @Test
    fun unaCopiaCifradaCortadaSeRechaza() {
        sembrar(origen)
        val cifrada = ByteArrayOutputStream().also {
            Copias(origen.db).exportar(it, emptyMap(), MIERCOLES, "pino y salvia".toCharArray())
        }.toByteArray()
        // Caso: la copia se subió a medias a la nube. Con su contraseña no se vuelve a pedir otra (se seguiría probando
        // sin fin): se dice que el archivo está cortado y nada cambia aquí.
        destino.cuenta("mia")
        val antes = volcado(destino)
        try {
            Copias(destino.db).leer(ByteArrayInputStream(cifrada.copyOf(cifrada.size - 10)), MIERCOLES, "pino y salvia".toCharArray())
            fail("Cortada no se abre")
        } catch (e: ExportacionNoValida) {
            assertEquals(Copias.CIFRADA_DANADA, e.message)
        }
        // Con otra contraseña, aunque esté cortada, lo que se dice es que la contraseña no es.
        try {
            Copias(destino.db).leer(ByteArrayInputStream(cifrada.copyOf(cifrada.size - 10)), MIERCOLES, "otra contraseña".toCharArray())
            fail("Con otra contraseña no se abre")
        } catch (e: CopiaConContrasena) {
            assertTrue(e.incorrecta)
        }
        assertEquals(antes, volcado(destino))
        try {
            Copias(destino.db).leer(ByteArrayInputStream(cifrada.copyOf(20)), MIERCOLES, "pino y salvia".toCharArray())
            fail("Solo la cabecera no es una copia")
        } catch (e: ExportacionNoValida) {
            assertEquals(Copias.NO_VALIDA, e.message)
        }
    }

    @Test
    fun aceptaElJsonSuelto() {
        sembrar(origen)
        val json = entradas(exportar(origen)).getValue(Copias.DATOS).toByteArray()
        Copias(destino.db).restaurar(leer(json))
        assertEquals(volcado(origen), volcado(destino))
    }

    @Test
    fun rechazaArchivosCorruptosSinTocarNada() {
        sembrar(origen)
        destino.cuenta("mia")
        val antes = volcado(destino)
        val bueno = exportar(origen)
        val json = entradas(bueno).getValue(Copias.DATOS)
        val malos = listOf(
            ByteArray(0),
            "esto no es json".toByteArray(),
            byteArrayOf(0x50, 0x4B, 0x03, 0x04, 1, 2, 3),
            bueno.copyOf(bueno.size / 2),
            json.replace(Copias.FORMATO, "otra-cosa").toByteArray(),
            json.replaceFirst("\"movements\"", "\"movimientos_raros\"").toByteArray(),
            json.replace("\"amount_cents\"", "\"importe_raro\"").toByteArray(),
            json.replace("-1234", "\"mil\"").toByteArray(),
            json.substring(0, json.length - 10).toByteArray(),
        )
        for ((i, malo) in malos.withIndex()) {
            try {
                leer(malo)
                fail("El archivo malo $i se aceptó")
            } catch (e: ExportacionNoValida) {
                assertTrue(e.message!!.isNotBlank())
            }
        }
        assertEquals(antes, volcado(destino))
    }

    @Test
    fun unaExportacionDeUnEsquemaAnteriorSeRestauraSiSusTablasEncajan() {
        sembrar(origen)
        destino.cuenta("vieja", banco = "Banco Viejo")
        val esquema = origen.db.openHelper.writableDatabase.version
        val json = entradas(exportar(origen)).getValue(Copias.DATOS)
        assertTrue(json.contains("\"esquema\":$esquema"))

        // Como la de la versión anterior de la app, con las mismas tablas y columnas (el cambio fue solo de clave).
        val anterior = json.replace("\"esquema\":$esquema", "\"esquema\":${esquema - 1}")
        Copias(destino.db).restaurar(leer(anterior.toByteArray()))
        assertEquals(volcado(origen), volcado(destino))

        // Y a una a la que le falta una tabla que entonces no existía: esa tabla queda vacía.
        destino.insertar(
            "budgets",
            mapOf(
                "id" to "total::2026-09", "scope" to "total", "category" to "", "amount_cents" to 100_000L, "desde" to "2026-09",
                "actualizado_en" to 5L, "origen" to DatosDePrueba.ORIGEN, "borrado" to false,
            ),
        )
        val raiz = Json.parseToJsonElement(anterior).jsonObject
        val sinPresupuestos = JsonObject(raiz + ("tablas" to JsonObject(raiz.getValue("tablas").jsonObject - "budgets")))
        Copias(destino.db).restaurar(leer(sinPresupuestos.toString().toByteArray()))
        assertEquals(0, destino.contar("budgets"))
        assertEquals(volcado(origen).filterKeys { it != "budgets" }, volcado(destino).filterKeys { it != "budgets" })

        // Del esquema de ahora, en cambio, tienen que estar todas.
        val actualSinTabla = JsonObject(Json.parseToJsonElement(json).jsonObject + ("tablas" to JsonObject(raiz.getValue("tablas").jsonObject - "budgets")))
        try {
            leer(actualSinTabla.toString().toByteArray())
            fail()
        } catch (e: ExportacionNoValida) {
            assertEquals(Copias.OTRA_VERSION, e.message)
        }
    }

    @Test
    fun losObjetivosVanEnLaExportacionYSeRestauran() {
        sembrar(origen)
        // El destino tenía otro objetivo: restaurar lo sustituye.
        destino.insertar("goals", objetivo("obj-viejo", "De antes", 100, null, "p1", "cuentas", null, "meta", creado = 1, actualizado = 1))

        val zip = exportar(origen)
        val json = entradas(zip).getValue(Copias.DATOS)
        val enJson = Json.parseToJsonElement(json).jsonObject.getValue("tablas").jsonObject.getValue("goals").jsonObject
        assertEquals(2, enJson.getValue("filas").jsonArray.size)
        val exportacion = leer(zip)
        assertEquals(2, exportacion.filas("goals"))
        assertEquals(1, exportacion.vivas("goals"))
        Copias(destino.db).restaurar(exportacion)

        assertEquals(volcado(origen).getValue("goals"), volcado(destino).getValue("goals"))
        assertEquals(0, destino.contar("goals", "id = 'obj-viejo'"))
        // La app lo lee como el objetivo que era, y el borrado conserva su marca para que el borrado siga viajando.
        val repo = RepositorioObjetivos(destino.db, { DatosDePrueba.ORIGEN }, { MIERCOLES }, RepositorioPanel(destino.db, { DatosDePrueba.ORIGEN }, { MIERCOLES }))
        assertEquals(
            listOf(Objetivo("obj-1", "Entrada del piso", Dinero(6_000_000), LocalDate.of(2028, 6, 30), Vista.TOTAL, QueCuenta.TODO, null, IconoObjetivo.CASA, 10)),
            runBlocking { repo.objetivos.first() },
        )
        assertEquals(1, destino.contar("goals", "id = 'obj-2' AND borrado = 1 AND account_id = 'c1' AND deadline IS NULL"))

        // Una exportación de antes de los objetivos (esquema anterior, sin su tabla) se restaura y deja la tabla vacía.
        val esquema = origen.db.openHelper.writableDatabase.version
        val raiz = Json.parseToJsonElement(json.replace("\"esquema\":$esquema", "\"esquema\":${esquema - 1}")).jsonObject
        val sinObjetivos = JsonObject(raiz + ("tablas" to JsonObject(raiz.getValue("tablas").jsonObject - "goals")))
        Copias(destino.db).restaurar(leer(sinObjetivos.toString().toByteArray()))
        assertEquals(0, destino.contar("goals"))
        assertEquals(volcado(origen).filterKeys { it != "goals" }, volcado(destino).filterKeys { it != "goals" })

        // Del esquema de ahora, en cambio, la tabla tiene que venir.
        val deAhoraSinTabla = JsonObject(sinObjetivos + ("esquema" to JsonPrimitive(esquema)))
        try {
            leer(deAhoraSinTabla.toString().toByteArray())
            fail()
        } catch (e: ExportacionNoValida) {
            assertEquals(Copias.OTRA_VERSION, e.message)
        }
    }

    /** La exportación [json] sin las columnas [fuera] de [tabla], como la haría una versión de la app que no las tenía. */
    private fun sinColumnas(json: String, tabla: String, fuera: Set<String>): JsonObject {
        val raiz = Json.parseToJsonElement(json).jsonObject
        val tablas = raiz.getValue("tablas").jsonObject
        val t = tablas.getValue(tabla).jsonObject
        val columnas = t.getValue("columnas").jsonArray
        val quedan = columnas.indices.filter { (columnas[it] as JsonPrimitive).content !in fuera }
        val recortada = JsonObject(
            mapOf(
                "columnas" to JsonArray(quedan.map { columnas[it] }),
                "filas" to JsonArray(t.getValue("filas").jsonArray.map { fila -> JsonArray(quedan.map { fila.jsonArray[it] }) }),
            ),
        )
        return JsonObject(raiz + ("tablas" to JsonObject(tablas + (tabla to recortada))))
    }

    @Test
    fun unaExportacionDeAntesDeLosAjustesDeLasCuentasSeRestaura() {
        sembrar(origen)
        // En el móvil de origen alguien cambió después el alias: en la copia antigua ese sello no existía.
        origen.sql.execSQL("UPDATE accounts SET ajustes_en = 77, ajustes_origen = '${DatosDePrueba.ORIGEN}' WHERE id = 'c1'")
        destino.cuenta("vieja", banco = "Banco Viejo")
        val esquema = origen.db.openHelper.writableDatabase.version
        val json = entradas(exportar(origen)).getValue(Copias.DATOS)
        val ajustes = setOf("ajustes_en", "ajustes_origen")
        assertTrue(json.contains("\"ajustes_en\""))
        val sinAjustes = sinColumnas(json, "accounts", ajustes)

        // Del esquema de ahora tienen que estar todas las columnas.
        try {
            leer(sinAjustes.toString().toByteArray())
            fail()
        } catch (e: ExportacionNoValida) {
            assertEquals(Copias.OTRA_VERSION, e.message)
        }

        // De un esquema anterior, las cuentas se restauran y las columnas que faltan quedan en su valor de partida.
        val anterior = sinAjustes.toString().replace("\"esquema\":$esquema", "\"esquema\":${esquema - 1}")
        Copias(destino.db).restaurar(leer(anterior.toByteArray()))
        assertEquals(2, destino.contar("accounts"))
        assertEquals(2, destino.contar("accounts", "ajustes_en = 0 AND ajustes_origen = ''"))
        assertEquals(1, destino.contar("accounts", "id = 'c1' AND alias = 'Nómina; casa' AND balance_cents = 123456"))
        assertEquals(volcado(origen).filterKeys { it != "accounts" }, volcado(destino).filterKeys { it != "accounts" })

        // Pero ni de un esquema anterior puede faltar una columna que la tabla no sabe rellenar, ni sobrar una que no existe.
        val sinSaldo = sinColumnas(anterior, "accounts", ajustes + "status").toString().toByteArray()
        val conOtra = anterior.replace("\"psu_headers\"", "\"columna_rara\"").toByteArray()
        for (malo in listOf(sinSaldo, conOtra)) {
            try {
                leer(malo)
                fail()
            } catch (e: ExportacionNoValida) {
                assertEquals(Copias.OTRA_VERSION, e.message)
            }
        }
    }

    /**
     * Una copia de la versión 9, sin el sello aparte de la categoría: lo puesto a mano se sella con su fila al restaurar,
     * como al actualizar, para que al sincronizar siga ganando a lo automático del otro móvil. Una de la versión 10 se
     * restaura tal cual, con sus sellos.
     */
    @Test
    fun unaCopiaDeLaVersion9SellaLaCategoriaPuestaAMano() {
        sembrar(origen)
        // m1 y m2 llevan categoría puesta a mano (hora 1.000); m4, una automática, sin sello.
        origen.sql.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, source, category, category_source, " +
                "actualizado_en, origen, borrado) VALUES ('c1', 'm4', '2026-10-04', -900, 'COMPRA INVENTADA', 'banco', " +
                "'ocio', 'regla', 2000, '${DatosDePrueba.ORIGEN}', 0)",
        )
        val esquema = origen.db.openHelper.writableDatabase.version
        val json = entradas(exportar(origen)).getValue(Copias.DATOS)
        val sello = setOf("categoria_en", "categoria_origen")
        val anterior = sinColumnas(json, "movements", sello).toString().replace("\"esquema\":$esquema", "\"esquema\":${esquema - 1}")

        Copias(destino.db).restaurar(leer(anterior.toByteArray()))
        assertEquals(4, destino.contar("movements"))
        assertEquals(2, destino.contar("movements", "category_source = 'manual' AND categoria_en = 1000 AND categoria_origen = '${DatosDePrueba.ORIGEN}'"))
        assertEquals(1, destino.contar("movements", "id = 'm4' AND categoria_en = 0 AND categoria_origen = ''"))

        // De la versión 10, el sello que trae (aquí, ninguno) se respeta: no se vuelve a sellar.
        Copias(destino.db).restaurar(leer(json.toByteArray()))
        assertEquals(0, destino.contar("movements", "categoria_en != 0"))
    }

    @Test
    fun rechazaUnCambioDeAliasConFechaDelFuturo() {
        sembrar(origen)
        origen.sql.execSQL("UPDATE accounts SET ajustes_en = ${MIERCOLES + 2 * DIA}, ajustes_origen = '${DatosDePrueba.ORIGEN}' WHERE id = 'c1'")
        try {
            leer(exportar(origen))
            fail()
        } catch (e: ExportacionNoValida) {
            assertEquals(Copias.NO_VALIDA, e.message)
        }
    }

    @Test
    fun rechazaUnaVersionMasNueva() {
        sembrar(origen)
        val json = entradas(exportar(origen)).getValue(Copias.DATOS).replace("\"version\":1", "\"version\":2")
        try {
            leer(json.toByteArray())
            fail()
        } catch (e: ExportacionNoValida) {
            assertEquals(Copias.MAS_NUEVA, e.message)
        }
    }

    @Test
    fun rechazaFechasDeCambioDelFuturo() {
        sembrar(origen)
        val futuro = MIERCOLES + 2 * DIA
        origen.insertar("people", mapOf("id" to "p2", "name" to "Benito", "actualizado_en" to futuro, "origen" to DatosDePrueba.ORIGEN, "borrado" to false))
        try {
            leer(exportar(origen))
            fail()
        } catch (e: ExportacionNoValida) {
            assertEquals(Copias.NO_VALIDA, e.message)
        }
    }

    @Test
    fun unFalloAlAplicarNoDejaNadaAMedias() {
        sembrar(origen)
        destino.cuenta("mia")
        val antes = volcado(destino)
        val json = entradas(exportar(origen)).getValue(Copias.DATOS)
        // Dos movimientos con la misma clave: el segundo choca dentro de la transacción.
        val duplicado = json.replace("\"m2\"", "\"m1\"").toByteArray()
        val exportacion = leer(duplicado)
        try {
            Copias(destino.db).restaurar(exportacion)
            fail()
        } catch (e: ExportacionNoValida) {
            assertEquals(Copias.NO_SE_PUDO, e.message)
        }
        assertEquals(antes, volcado(destino))
    }

    @Test
    fun exportarBienApuntaCuandoFueYUnaExportacionFallidaNo() {
        val app = ApplicationProvider.getApplicationContext<AppConjunta>()
        assertEquals(0L, app.preferencias.ultimaExportacion)

        // Una salida que falla al escribir (sin sitio, archivo retirado): no se apunta nada.
        val rota = object : OutputStream() {
            override fun write(b: Int) = throw IOException("sin sitio")
        }
        assertTrue(runCatching { runBlocking { CopiasApp.exportarYApuntar(app, rota) } }.isFailure)
        assertEquals(0L, app.preferencias.ultimaExportacion)

        // Bien exportada: queda la hora, que es la que enseña la fila de Ajustes («Última exportación hace…»).
        val antes = System.currentTimeMillis()
        val salida = ByteArrayOutputStream()
        runBlocking { CopiasApp.exportarYApuntar(app, salida) }
        assertTrue(salida.size() > 0)
        assertTrue(Preferencias(app).ultimaExportacion >= antes)
    }

    @Test
    fun unaExportacionQueFallaNoDejaElArchivo() {
        // Caso: el móvil se queda sin sitio a medias. Antes quedaba un archivo cortado con nombre de copia, que al
        // restaurarlo meses después no se abría.
        val app = ApplicationProvider.getApplicationContext<AppConjunta>()
        var borrados = 0
        val borrar = { borrados++; Unit }
        val rota = object : OutputStream() {
            private var escritos = 0
            override fun write(b: Int) {
                if (++escritos > 100) throw IOException("sin sitio")
            }
        }
        assertFalse(runBlocking { CopiasApp.exportarA(app, { rota }, borrar) })
        assertEquals(1, borrados)
        // Con contraseña, igual (y la contraseña se puede seguir borrando: no se ha tocado).
        val conContrasena = "pino y salvia".toCharArray()
        assertFalse(runBlocking { CopiasApp.exportarA(app, { throw IOException("sin sitio") }, borrar, conContrasena) })
        assertEquals(2, borrados)
        // Si Android no da dónde escribir, el archivo vacío que creó el selector también se quita.
        assertFalse(runBlocking { CopiasApp.exportarA(app, { null }, borrar) })
        assertEquals(3, borrados)
        // Si no se puede quitar, no pasa nada más: se dice que no se pudo guardar.
        assertFalse(runBlocking { CopiasApp.exportarA(app, { null }, { throw SecurityException("sin permiso") }) })
        assertEquals(0L, app.preferencias.ultimaExportacion)

        // Bien exportada, no se quita nada.
        val salida = ByteArrayOutputStream()
        assertTrue(runBlocking { CopiasApp.exportarA(app, { salida }, borrar) })
        assertEquals(3, borrados)
        assertTrue(salida.size() > 0)
    }

    @Test
    fun alAbrirUnaCopiaSinPermisoSePideVolverAElegirla() {
        val app = ApplicationProvider.getApplicationContext<AppConjunta>()
        // Caso: Android cerró la app mientras se escribía la contraseña; al volver, el permiso sobre el archivo ya no está.
        assertEquals(CopiasApp.Apertura.SinPermiso, runBlocking { CopiasApp.abrir(app, { throw SecurityException("sin permiso") }) })
        // Lo demás, como siempre.
        val cifrada = ByteArrayOutputStream().also { runBlocking { CopiasApp.exportar(app, it, "pino y salvia".toCharArray()) } }.toByteArray()
        val pide = runBlocking { CopiasApp.abrir(app, { ByteArrayInputStream(cifrada) }) }
        assertFalse((pide as CopiasApp.Apertura.PideContrasena).incorrecta)
        val lista = runBlocking { CopiasApp.abrir(app, { ByteArrayInputStream(cifrada) }, "pino y salvia".toCharArray()) }
        assertTrue(lista is CopiasApp.Apertura.Lista)
        val mala = runBlocking { CopiasApp.abrir(app, { ByteArrayInputStream("no es una copia".toByteArray()) }) }
        assertEquals(Copias.NO_VALIDA, (mala as CopiasApp.Apertura.NoValida).mensaje)
        assertEquals(Copias.NO_VALIDA, (runBlocking { CopiasApp.abrir(app, { null }) } as CopiasApp.Apertura.NoValida).mensaje)
    }

    @Test
    fun csvNeutralizaFormulas() {
        assertEquals("'=1+1", CsvExportacion.celda("=1+1"))
        assertEquals("'+34 600", CsvExportacion.celda("+34 600"))
        assertEquals("'-2", CsvExportacion.celda("-2"))
        assertEquals("'@SUMA(A1)", CsvExportacion.celda("@SUMA(A1)"))
        assertEquals("'\tx", CsvExportacion.celda("\tx"))
        assertEquals("normal", CsvExportacion.celda("normal"))
        assertEquals("\"a;b\"", CsvExportacion.celda("a;b"))
    }

    private class Archivo(private val f: File) : Soporte {
        override fun leer() = if (f.exists()) f.readBytes() else null
        override fun escribir(datos: ByteArray) = f.writeBytes(datos)
        override fun borrar() { f.delete() }
    }
}
