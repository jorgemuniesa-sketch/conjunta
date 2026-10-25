package es.carteraconjunta.tester.logica

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** El filtro de acciones peligrosas y el de paquetes. */
class FiltrosTest {

    private val caja = Rect(0, 0, 200, 100)

    private fun boton(texto: String? = null, descripcion: String? = null, accion: String? = null, clase: String = "android.widget.Button") =
        Elemento(1, Nodo(caja, texto = texto, descripcion = descripcion, etiquetaAccion = accion, clase = clase, pulsable = true), "botón", texto ?: descripcion ?: "")

    private fun bloqueado(e: Elemento) = FiltroAcciones.motivoBloqueo(e) != null

    @Test
    fun bloqueaLasAccionesQueCambianAlgo() {
        val peligrosas = listOf(
            "Borrar", "Borrar objetivo", "BORRAR LA CLAVE", "Desemparejar este móvil", "Emparejar", "Restaurar",
            "Exportar o restaurar los datos", "Desconectar", "Quitar", "Quitar filtros", "Guardar", "Guardar el cuadre",
            "Añadir ETF", "Añade una nota", "Crear objetivo", "Cambiar la categoría", "Conectar banco", "Sincronizar ahora",
            "Leer ahora", "Actualizar", "Importar CSV", "Volver a emparejar", "Volver a lo de fábrica", "Activar avisos",
            "Pegar la clave", "Deshacer", "Ocultar importes", "Aceptar", "Vale", "Sí", "Hecho", "Listo", "Probar",
            "Abrir ajustes de batería", "Renovar el permiso", "Cerrar sesión",
        )
        peligrosas.forEach { assertTrue("debería bloquear «$it»", bloqueado(boton(it))) }
    }

    @Test
    fun dejaNavegarYAbrirDetalles() {
        val seguras = listOf(
            "Movimientos", "Inicio", "Cartera", "Ajustes", "Ver todos", "Ver movimientos", "Ver el detalle",
            "Volver al detalle", "Cuentas conectadas", "Conjunta", "Total", "Próximos cargos", "Recibos y suscripciones",
            "Cancelar", "Cerrar", "Atrás", "Desbloquear", "Vuestro patrimonio", "Cómo va la bolsa", "Octubre",
            "Supermercado · -45,20 €", "Ver los gastos del mes",
        )
        seguras.forEach { assertNull("no debería bloquear «$it»", FiltroAcciones.motivoBloqueo(boton(it))) }
    }

    @Test
    fun miraLaDescripcionYLaEtiquetaDeLaAccion() {
        // Un icono de papelera sin texto, solo con descripción.
        assertTrue(bloqueado(boton(descripcion = "Borrar")))
        // Una tarjeta cuyo onClickLabel dice lo que hace.
        assertTrue(bloqueado(boton(texto = "Supermercado", accion = "Cambiar la categoría")))
        assertFalse(bloqueado(boton(texto = "Supermercado", accion = "Ver el detalle")))
    }

    @Test
    fun miraLosBotonesDeDentroPeroNoLasFrasesLargas() {
        val tarjeta = Nodo(caja, pulsable = true)
        val conBoton = Elemento(1, tarjeta, "botón", "Ibercaja · Leer ahora", textosDentro = listOf("Ibercaja", "Leer ahora"))
        assertTrue(bloqueado(conBoton))
        val conFrase = Elemento(
            1, tarjeta, "botón", "Ibercaja",
            textosDentro = listOf("Ibercaja", "La sesión del banco se renueva sola y no hace falta guardar nada"),
        )
        assertFalse(bloqueado(conFrase))
    }

    @Test
    fun loDeDentroDeUnaTarjetaPeligrosaTambienCae() {
        val padre = Nodo(caja, descripcion = "Desemparejar", pulsable = true)
        val texto = Elemento(2, Nodo(caja, texto = "Pareja"), "texto", "Pareja", pulsableArriba = padre)
        assertTrue(bloqueado(texto))
    }

    @Test
    fun nuncaCamposDeTextoNiInterruptores() {
        assertNotNull(FiltroAcciones.motivoBloqueo(Elemento(1, Nodo(caja, editable = true, pulsable = true), "campo", "Buscar")))
        assertNotNull(FiltroAcciones.motivoBloqueo(Elemento(1, Nodo(caja, contrasena = true, pulsable = true), "campo", "")))
        assertNotNull(FiltroAcciones.motivoBloqueo(Elemento(1, Nodo(caja, clase = "android.widget.EditText", pulsable = true), "campo", "Clave")))
        assertNotNull(FiltroAcciones.motivoBloqueo(Elemento(1, Nodo(caja, marcable = true, pulsable = true, clase = "android.widget.Switch"), "interruptor", "Avisos")))
        assertNotNull(FiltroAcciones.motivoBloqueo(Elemento(1, Nodo(caja, pulsable = true, clase = "android.widget.CheckBox"), "casilla", "Mostrar")))
        assertNotNull(FiltroAcciones.motivoBloqueo(Elemento(1, Nodo(caja, pulsable = true, activo = false), "botón", "Ver")))
        // Un texto dentro de un interruptor tampoco.
        val interruptor = Nodo(caja, marcable = true, pulsable = true)
        assertNotNull(FiltroAcciones.motivoBloqueo(Elemento(2, Nodo(caja, texto = "Avisos"), "texto", "Avisos", pulsableArriba = interruptor)))
    }

    @Test
    fun opcionesDeRadio() {
        val radio = Nodo(caja, pulsable = true, clase = "android.widget.RadioButton")
        // Una lista de opciones (categorías): cambiaría un dato.
        assertNotNull(FiltroAcciones.motivoBloqueo(Elemento(1, radio.copy(texto = "Supermercado"), "opción", "Supermercado", radioEnFila = false)))
        // Un control segmentado de vistas o periodos: solo cambia lo que se ve.
        assertNull(FiltroAcciones.motivoBloqueo(Elemento(1, radio.copy(texto = "Conjunta"), "opción", "Conjunta", radioEnFila = true)))
        assertNull(FiltroAcciones.motivoBloqueo(Elemento(1, radio.copy(texto = "12 meses"), "opción", "12 meses", radioEnFila = true)))
        // El tema de la app, aunque vaya en fila, no.
        assertNotNull(FiltroAcciones.motivoBloqueo(Elemento(1, radio.copy(texto = "Oscuro"), "opción", "Oscuro", radioEnFila = true)))
        assertNotNull(FiltroAcciones.motivoBloqueo(Elemento(1, radio.copy(texto = "Como el móvil"), "opción", "Como el móvil", radioEnFila = true)))
    }

    @Test
    fun normalizaTildesYSignos() {
        assertEquals("anadir etf", FiltroAcciones.normalizar("¡Añadir ETF!"))
        assertEquals("cerrar sesion", FiltroAcciones.peligro("Cerrar sesión"))
        assertNull(FiltroAcciones.peligro("Cuentas conectadas"))
        assertNull(FiltroAcciones.peligro(null))
    }

    @Test
    fun soloLosDosPaquetes() {
        assertTrue(Paquetes.permitido("es.carteraconjunta.app"))
        assertTrue(Paquetes.permitido("es.carteraconjunta.app.prueba"))
        assertFalse(Paquetes.permitido("es.carteraconjunta.tester"))
        assertFalse(Paquetes.permitido("com.android.settings"))
        assertFalse(Paquetes.permitido("es.carteraconjunta.app.otra"))
        assertFalse(Paquetes.permitido(null))

        assertTrue(Paquetes.esElElegido("es.carteraconjunta.app", "es.carteraconjunta.app"))
        assertFalse(Paquetes.esElElegido("es.carteraconjunta.app.prueba", "es.carteraconjunta.app"))
        assertFalse(Paquetes.esElElegido("com.android.settings", "com.android.settings"))
        assertFalse(Paquetes.esElElegido(null, "es.carteraconjunta.app"))
    }
}
