package es.carteraconjunta.app.capturas

import android.Manifest
import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import es.carteraconjunta.app.R
import es.carteraconjunta.app.sincronizacion.Emparejados
import es.carteraconjunta.app.sincronizacion.EstadoSincronizacion
import es.carteraconjunta.app.sincronizacion.UltimaSincronizacion
import es.carteraconjunta.app.sincronizacion.Via
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.PantallaBloqueo
import es.carteraconjunta.app.ui.PantallaPrimerArranque
import es.carteraconjunta.app.ui.PantallaPrincipal
import es.carteraconjunta.app.ui.componentes.BarraProgreso
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.ChipOpcion
import es.carteraconjunta.app.ui.componentes.ChipVariacion
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.FilaDato
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.Portada
import es.carteraconjunta.app.ui.componentes.Segmentado
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TarjetaDestacada
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.math.BigDecimal
import java.util.Base64

/**
 * Las capturas del rediseño (ver docs/DISENO.md): Inicio entero (todas sus tarjetas a la vista) en las cuatro vistas, con
 * los importes tapados y con la letra al 130 %, el bloqueo, el primer arranque y una hoja con los componentes del
 * sistema. Inicio como viene de fábrica está en [CapturasInicioTest]. Cómo se ejecutan está en [CapturasBase]. Todas
 * las fotos empiezan por `dis-`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasRedisenoTest : CapturasBase() {

    /** Todos los primeros pasos hechos: Inicio sale solo con sus tarjetas. */
    private fun todoEnMarcha() {
        val ahora = System.currentTimeMillis()
        Persona.entries.forEach { app.secretos.guardarClaveBanco(it, APP_ID, claveInventada()) }
        app.secretos.guardarTokenEodhd("tokenInventadoCapturas123")
        Emparejados(app.secretos).guardar(
            Emparejado("movil-de-luis", ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() }))),
        )
        EstadoSincronizacion(app).guardar(UltimaSincronizacion(ahora - 2 * 60 * 60 * 1000, Via.WIFI, ok = true, enviados = 12, recibidos = 7))
        shadowOf(app as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        app.preferencias.ultimaExportacion = ahora - 12L * 24 * 60 * 60 * 1000
    }

    @Test
    fun inicio() {
        configurar()
        sembrar()
        todoEnMarcha()
        escena {
            esperar("MSCI World Acc")
            foto("dis-inicio", alta = true)
            pulsar("Ocultar importes")
            esperar("••••")
            foto("dis-inicio-oculto")
            pulsar("Mostrar importes")
            esperar("••••", falta = true)
            pulsar("Ana")
            esperar("Patrimonio · Ana")
            foto("dis-inicio-ana", alta = true)
            pulsar("Conjunta")
            // La conjunta no tiene cartera: Inicio no pinta nada de ella, ni un aviso.
            esperar("Patrimonio · Conjunta")
            foto("dis-inicio-conjunta", alta = true)
            pulsar("Total")
            esperar("Patrimonio · Total")
        }
    }

    @Test
    fun inicioConLetraGrande() {
        configurar()
        sembrar()
        todoEnMarcha()
        escena(contenido = { LetraGrande { PantallaPrincipal(app) } }) {
            esperar("MSCI World Acc")
            foto("dis-inicio-letra-130", alta = true)
        }
    }

    @Test
    fun interiores() {
        configurar()
        sembrar()
        todoEnMarcha()
        escena {
            esperar("MSCI World Acc")
            pulsar("Patrimonio · Total")
            esperar("El dinero de las cuentas más lo que vale la cartera", subcadena = true)
            foto("dis-patrimonio")
        }
    }

    @Test
    fun arranque() {
        escena(contenido = { PantallaBloqueo(sinBloqueoEnElMovil = false, alDesbloquear = {}, alAbrirSeguridad = {}) }) {
            esperar("Desbloquear")
            foto("dis-bloqueo")
        }
        escena(contenido = { PantallaBloqueo(sinBloqueoEnElMovil = true, alDesbloquear = {}, alAbrirSeguridad = {}) }) {
            esperar("Abrir ajustes de seguridad")
            foto("dis-bloqueo-sin-bloqueo")
        }
        escena(contenido = { PantallaPrimerArranque { _, _, _ -> } }) {
            esperar("Bienvenidos")
            foto("dis-primer-arranque", alta = true)
        }
    }

    @Test
    fun letra() {
        escena(contenido = { EscalaDeLetra() }) {
            esperar("La letra")
            foto("dis-letra", alta = true)
        }
        escena(contenido = { LetraGrande { EscalaDeLetra() } }) {
            esperar("La letra")
            foto("dis-letra-130", alta = true)
        }
    }

    @Test
    fun componentes() {
        escena(contenido = { Muestrario() }) {
            esperar("Componentes")
            foto("dis-componentes", alta = true)
        }
        escena(contenido = { Iconos() }) {
            esperar("Iconos")
            foto("dis-iconos")
        }
        escena(contenido = { LetraGrande { Muestrario() } }) {
            esperar("Componentes")
            foto("dis-componentes-letra-130", alta = true)
        }
    }
}

/** Lo que pone la app debajo de cada pantalla (el Scaffold): el texto en tinta del tema. */
@Composable
private fun EnTinta(contenido: @Composable () -> Unit) {
    CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface) { contenido() }
}

/** La letra del móvil al 130 %, como la pone quien la tiene grande en Accesibilidad. */
@Composable
private fun LetraGrande(contenido: @Composable () -> Unit) {
    val densidad = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(densidad.density, fontScale = 1.3f)) { contenido() }
}

/** Una hoja con los componentes del sistema, con datos inventados. */
@Composable
private fun Muestrario() = EnTinta {
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(Espacio.margen),
        verticalArrangement = Arrangement.spacedBy(Espacio.entreTarjetas),
    ) {
        BotonVolver("Inicio", {})
        Text("Componentes", style = MaterialTheme.typography.titleLarge)
        Portada("Patrimonio · Total", "128.450,37\u00A0€", alTocar = {}) {
            ChipVariacion(Dinero(512_340), BigDecimal("4.1"))
        }
        Segmentado(listOf("Ana", "Luis", "Conjunta", "Total"), 3, {})
        Tarjeta {
            CabeceraSeccion("Una tarjeta", icono = R.drawable.ic_grafico, subtitulo = "Con su subtítulo")
            FilaDato("Saldo hoy", "3.482,15\u00A0€")
            FilaDato("Lo más bajo", "-120,00\u00A0€", destacada = true)
            BarraProgreso(0.64f, MaterialTheme.colorScheme.primary)
            TextoImporte("1.710,90\u00A0€", estilo = MaterialTheme.typography.headlineMedium)
        }
        TarjetaDestacada {
            Text("Panel de tinta", style = MaterialTheme.typography.labelLarge)
            TextoImporte("28.656,41\u00A0€", estilo = MaterialTheme.typography.displaySmall)
            ChipVariacion(Dinero(-40_012), BigDecimal("-1.3"), sobreDestacado = true)
        }
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            ChipOpcion("Elegida", true, {})
            ChipOpcion("Sin elegir", false, {})
        }
        Tarjeta {
            Categoria.entries.chunked(8).forEach { fila ->
                androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                    fila.forEach { IconoCategoria(it, tamano = 36.dp) }
                }
            }
        }
        Tarjeta { EstadoVacio("Aún no hay nada", "Conectad un banco para ver aquí vuestras cuentas.", accion = "Conectar banco" to {}) }
        es.carteraconjunta.app.ui.componentes.GrupoMenu(
            "Un menú",
            listOf(
                es.carteraconjunta.app.ui.componentes.EntradaMenu("Bancos", "3 cuentas conectadas", R.drawable.ic_cuentas, alAbrir = {}),
                es.carteraconjunta.app.ui.componentes.EntradaMenu("Sincronizar", "El permiso caduca en 5 días", R.drawable.ic_info, atencion = true, alAbrir = {}),
            ),
        )
        Tarjeta {
            es.carteraconjunta.app.ui.componentes.FilaInterruptor("Ocultar los importes de Inicio", true, {}, ayuda = "Para abrir la app delante de otros.", icono = R.drawable.ic_importes_ocultos)
            es.carteraconjunta.app.ui.componentes.BandaAviso("Vuelve a dar permiso en Ibercaja antes del 20\u00A0oct.", titulo = "El permiso caduca pronto", accion = "Renovar" to {})
            es.carteraconjunta.app.ui.componentes.PastillaEnCurso("Leyendo los bancos…")
        }
        androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            androidx.compose.material3.Button(onClick = {}) { Text("Guardar") }
            androidx.compose.material3.OutlinedButton(onClick = {}) { Text("Cancelar") }
            androidx.compose.material3.TextButton(onClick = {}) { Text("Ver todo") }
        }
    }
}

private val Int.dp get() = androidx.compose.ui.unit.Dp(this.toFloat())

/** Todos los iconos de la app, grandes, para revisar que van con el mismo trazo y la misma rejilla. */
@Composable
private fun Iconos() {
    val iconos = R.drawable::class.java.fields.filter { it.name.startsWith("ic_") && !it.name.startsWith("ic_launcher") }.sortedBy { it.name }
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(Espacio.margen),
        verticalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        Text("Iconos", style = MaterialTheme.typography.titleLarge)
        iconos.chunked(8).forEach { fila ->
            androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                fila.forEach {
                    androidx.compose.material3.Icon(
                        androidx.compose.ui.res.painterResource(it.getInt(null)),
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
        }
    }
}

/** La escala de letra del tema, cada estilo con su nombre y un ejemplo de la app (ver *Tipografía* en docs/DISENO.md). */
@Composable
private fun EscalaDeLetra() = EnTinta {
    val t = MaterialTheme.typography
    val secundaria = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(Espacio.margen),
        verticalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        Text("La letra", style = t.titleLarge)
        @Composable
        fun muestra(nombre: String, contenido: @Composable () -> Unit) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(nombre, style = t.labelSmall, color = secundaria)
                contenido()
            }
        }
        muestra("displayLarge · Inter Display 48") { TextoImporte("39.320,04\u00A0€", estilo = t.displayLarge) }
        muestra("displaySmall · 34") { TextoImporte("-28.656,41\u00A0€", estilo = t.displaySmall) }
        muestra("headlineMedium · 26") { TextoImporte("1.710,90\u00A0€", estilo = t.headlineMedium) }
        muestra("headlineSmall · 22") { TextoImporte("+1.052,89\u00A0€", estilo = t.headlineSmall, color = es.carteraconjunta.app.ui.Conjunta.colores.positivo) }
        muestra("titleLarge · 22") { Text("Vuestro patrimonio", style = t.titleLarge) }
        muestra("titleMedium · Inter 16") { Text("Cómo va la bolsa", style = t.titleMedium) }
        muestra("titleSmall · 14 medio") { Text("Naturgy Gas Recibo  ·  -66,09\u00A0€", style = t.titleSmall) }
        muestra("bodyLarge · 16") { Text("Todo se guarda en este móvil y solo se comparte, cifrado, con el otro móvil.", style = t.bodyLarge) }
        muestra("bodyMedium · 14") { Text("Lo invertido no es un gasto ni baja el ahorro. Wi-Fi, 2026-10-12, (-3,2\u00A0%).", style = t.bodyMedium) }
        muestra("bodySmall · 12,5") { Text("Previsión a fin de mes: 3.360,12\u00A0€ de 2.600,00\u00A0€", style = t.bodySmall, color = secundaria) }
        muestra("labelLarge · 14 medio") { Text("Ver movimientos", style = t.labelLarge, color = MaterialTheme.colorScheme.primary) }
        muestra("labelMedium · 12,5") { Text("Actualizado hace 35 min", style = t.labelMedium, color = secundaria) }
        muestra("labelSmall · 11,5") { Text("12\u00A0jul 2026 · 40\u00A0mil\u00A0€", style = t.labelSmall, color = secundaria) }
    }
}
