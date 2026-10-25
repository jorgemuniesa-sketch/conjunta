package es.carteraconjunta.tester.logica

import java.text.Normalizer

/**
 * El filtro de acciones: el tester solo mira, navega, desplaza y abre detalles. Nunca escribe en un campo de texto
 * ni pulsa nada que pueda cambiar datos, ajustes, sesiones de banco o la sincronización de la app revisada.
 *
 * Se aplica en el código antes de cada pulsación, diga lo que diga Claude. Mejor bloquear de más que de menos: con la
 * app de verdad, lo que se pulse cambia los datos reales.
 */
object FiltroAcciones {

    /**
     * Palabras y frases que, en un botón, cambian algo. Se comparan sin tildes ni mayúsculas y por palabras enteras:
     * «Borrar objetivo» cae por «borrar», pero «Cuentas conectadas» no cae por «conectar».
     */
    val PELIGROSAS: List<String> = listOf(
        // Borrar y quitar
        "borrar", "borra", "eliminar", "elimina", "quitar", "quita", "vaciar", "limpiar", "descartar", "deshacer",
        "restablecer", "resetear", "reiniciar", "olvidar", "archivar", "ocultar", "desvincular", "dar de baja",
        // Bancos, sesiones y sincronización
        "conectar", "conecta", "reconectar", "desconectar", "desconecta", "autorizar", "autoriza", "renovar", "renueva",
        "vincular", "emparejar", "empareja", "desemparejar", "sincronizar", "sincroniza", "leer ahora", "actualizar",
        "actualiza", "reintentar", "probar", "cerrar sesion", "salir",
        // Guardar, crear y cambiar
        "guardar", "guarda", "aplicar", "aplica", "aceptar", "acepta", "confirmar", "confirma", "crear", "crea",
        "anadir", "anade", "agregar", "editar", "edita", "cambiar", "cambia", "renombrar", "mover", "subir", "bajar",
        "marcar", "desmarcar", "asignar", "categorizar", "recategorizar", "separar", "dividir", "juntar", "unir",
        "cuadrar", "pegar", "escribir", "activar", "desactivar", "permitir", "denegar", "conceder",
        // Copias, importar y exportar
        "restaurar", "restaura", "importar", "importa", "exportar", "exporta", "compartir", "enviar", "elegir el archivo",
        "volver a",
        // Dinero (la app solo lee, pero por si acaso)
        "pagar", "comprar", "vender", "transferir", "traspasar",
        // Salir de la app a ajustes del sistema
        "abrir ajustes", "abrir el ajuste", "abrir permisos", "abrir play store", "abrir bluetooth",
        "instalar", "desinstalar",
    )

    /** Respuestas de un diálogo de confirmación: se bloquean si son todo el texto del botón. */
    val CONFIRMACIONES: Set<String> = setOf("si", "ok", "vale", "hecho", "listo", "de acuerdo", "entendido", "elegir", "usar")

    /** Opciones de tema: elegir una cambia un ajuste de la app al momento. */
    private val OPCIONES_TEMA: List<String> = listOf("claro", "oscuro", "como el movil", "como el sistema", "automatico")

    /** Más palabras que esto en un texto de dentro de una tarjeta es una frase que describe, no un botón. */
    private const val PALABRAS_DE_BOTON = 4

    /** Por qué no se puede pulsar [e], o null si se puede. */
    fun motivoBloqueo(e: Elemento): String? {
        val n = e.nodo
        val arriba = e.pulsableArriba
        if (n.contrasena || arriba?.contrasena == true) return "es un campo de contraseña"
        // El rol y la marca pueden venir de un hijo (Compose los reparte): se miran ya juntados.
        if (e.esCampo || arriba?.esCampo == true) return "es un campo de texto: el tester nunca escribe"
        if (e.esInterruptor || arriba?.esInterruptor == true) return "es un interruptor o una casilla: cambiaría un ajuste"
        if (!n.activo) return "está inactivo"
        if (e.esRadio || arriba?.esRadio == true) {
            if (!e.radioEnFila) return "es una opción de una lista: elegirla cambiaría un dato o un ajuste"
            if (OPCIONES_TEMA.any { empiezaPor(normalizar(e.etiqueta), it) }) return "cambiaría el tema de la app"
        }
        // La etiqueta del propio elemento, su acción y la de lo pulsable que lo envuelve se miran enteras.
        val enteras = listOfNotNull(n.texto, n.descripcion, n.etiquetaAccion, arriba?.texto, arriba?.descripcion, arriba?.etiquetaAccion)
        // De los textos de dentro, solo los cortos (botones y etiquetas); las frases largas solo describen.
        val cortos = (e.textosDentro + listOf(e.etiqueta)).filter { normalizar(it).split(' ').size <= PALABRAS_DE_BOTON }
        for (t in enteras + cortos) {
            peligro(t)?.let { return "dice «${t.trim()}» ($it): cambiaría algo en la app" }
        }
        return null
    }

    /** La palabra peligrosa que hay en [texto], o null. */
    fun peligro(texto: String?): String? {
        if (texto.isNullOrBlank()) return null
        val norm = normalizar(texto)
        if (norm in CONFIRMACIONES) return norm
        val palabras = norm.split(' ').filter { it.isNotEmpty() }
        for (frase in PELIGROSAS) {
            val buscadas = frase.split(' ')
            for (i in 0..palabras.size - buscadas.size) {
                if (buscadas.indices.all { palabras[i + it] == buscadas[it] }) return frase
            }
        }
        return null
    }

    /** Minúsculas, sin tildes ni signos y con un solo espacio entre palabras. */
    fun normalizar(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()

    private fun empiezaPor(texto: String, prefijo: String) = texto == prefijo || texto.startsWith("$prefijo ")
}
