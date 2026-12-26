package es.carteraconjunta.app.bancos

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.ClavePrivada
import es.carteraconjunta.core.banco.ClienteEnableBanking
import es.carteraconjunta.core.seguridad.AlmacenSecretos
import es.carteraconjunta.core.seguridad.CifradorAesGcm
import es.carteraconjunta.core.seguridad.Secretos
import es.carteraconjunta.core.seguridad.Soporte
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import java.security.KeyPairGenerator
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.KeyGenerator

/**
 * Todo lo que necesita una prueba del módulo: base de datos en memoria, almacén de secretos en memoria, un servidor
 * que hace de Enable Banking y los objetos del módulo apuntando a él. Datos inventados.
 */
internal class Entorno : AutoCloseable {
    val servidor = MockWebServer().apply { start() }
    val db: BaseDatos = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BaseDatos::class.java)
        .allowMainThreadQueries()
        .build()

    /** Reloj de core (JWT, "hoy" de las lecturas): fijo. */
    val reloj: Clock = Clock.fixed(Instant.parse("2026-10-02T08:00:00Z"), ZoneOffset.UTC)

    /** Hora de la app (`actualizado_en`, `last_sync`): avanza con cada llamada para ver qué se reescribe. */
    var t = reloj.millis()
    val ahora: () -> Long = { t++ }

    private val guardado = Memoria()
    val secretos = Secretos(AlmacenSecretos(CifradorAesGcm({ CLAVE_AES }), guardado, { ORIGEN }, ahora)) { "2026-10-02" }

    /** Lo mismo guardado, con una clave del Keystore que ya no es la que lo cifró: no se puede abrir. */
    fun secretosDeOtroMovil(): Secretos {
        val otra = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        return Secretos(AlmacenSecretos(CifradorAesGcm({ otra }), guardado, { ORIGEN }, ahora)) { "2026-10-02" }
    }
    val repo = RepositorioBancos(db, { ORIGEN }, ahora)
    val sesiones = SesionesBanco(secretos)
    var avisosDeCambio = 0

    val clientes: (Persona) -> ClienteEnableBanking? = { p ->
        secretos.claveBanco(p)?.let { (id, clave) -> ClienteEnableBanking(id, clave, servidor.url("/").toString(), reloj = reloj) }
    }
    val conexion = ConexionBancos(repo, sesiones, clientes, ahora, reloj) { avisosDeCambio++ }
    val lector = LectorBancos(repo, sesiones, clientes, ahora, reloj) { avisosDeCambio++ }

    fun conClave(persona: Persona) = secretos.guardarClaveBanco(persona, APP_ID, CLAVE_RSA)

    fun responder(cuerpo: String, codigo: Int = 200) =
        servidor.enqueue(MockResponse.Builder().code(codigo).body(cuerpo).build())

    fun recibida() = servidor.takeRequest()

    /** Conecta Ibercaja con [persona] y su historial (saldo y tres páginas). Devuelve el resultado. */
    suspend fun conectarIbercaja(persona: Persona = Persona.P1, sesion: String = Respuestas.SESION_IBERCAJA): ConexionBancos.Resultado {
        responder(Respuestas.ASPSPS_ES)
        responder(Respuestas.AUTH)
        conexion.iniciar(persona, BancoConocido.IBERCAJA)
        val state = sesiones.pendiente()!!.state
        responder(sesion)
        responder(Respuestas.SALDOS)
        responder(Respuestas.MOVIMIENTOS_P1)
        responder(Respuestas.MOVIMIENTOS_P2)
        responder(Respuestas.MOVIMIENTOS_P3)
        val r = conexion.completar("${ConexionBancos.ESQUEMA_VUELTA}?code=codigo-inventado&state=$state", presencia = null)
        vaciar()
        return r
    }

    /** Descarta las peticiones ya recibidas, para que la prueba mire solo las siguientes. */
    fun vaciar() {
        while (servidor.takeRequest(10, TimeUnit.MILLISECONDS) != null) Unit
    }

    override fun close() {
        db.close()
        servidor.close()
    }

    private class Memoria : Soporte {
        var datos: ByteArray? = null
        override fun leer() = datos
        override fun escribir(datos: ByteArray) { this.datos = datos }
        override fun borrar() { datos = null }
    }

    companion object {
        const val ORIGEN = "movil-a"
        const val APP_ID = "0a1b2c3d-0000-4000-8000-0123456789ab"
        val CLAVE_AES = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()!!
        val CLAVE_RSA: ClavePrivada by lazy {
            val par = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            ClavePrivada.dePkcs8Base64(Base64.getEncoder().encodeToString(par.private.encoded))
        }
    }
}
