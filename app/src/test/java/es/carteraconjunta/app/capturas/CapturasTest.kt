package es.carteraconjunta.app.capturas

import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Las capturas que no son de un módulo en concreto, con datos inventados ([DatosCapturas]): la pestaña Movimientos de
 * siempre (la lista, el análisis, los presupuestos, el buscador y las palabras clave) y el aviso de Inicio de lo que
 * espera en Cartera. Lo demás lo fotografía cada módulo en su `Capturas<Modulo>Test`: el primer arranque, el bloqueo,
 * Inicio y Ajustes en `CapturasExperienciaTest`; las cuentas, la cartera, los movimientos nuevos, los destacados, la
 * cuenta conjunta y los objetivos, en la suya. Lo común (montar, moverse, fotografiar) está en [CapturasBase], donde se
 * explica cómo ejecutarlas.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasTest : CapturasBase() {

    @Test
    fun movimientosSinDatos() {
        configurar()
        escena {
            pestana("Movimientos")
            esperar("Aún no hay movimientos")
            foto("movimientos-vacio")
        }
    }

    @Test
    fun movimientos() {
        configurar()
        sembrar()
        escena {
            pestana("Movimientos")
            esperar("TRANSFERENCIA DE LUIS GASTOS DE CASA", enLista = true)
            foto("movimientos", alta = true)
        }
        escena {
            pestana("Movimientos")
            esperar("Buscar")
            pulsar("Mes anterior")
            esperar("NETFLIX.COM", enLista = true)
            foto("movimientos-mes-anterior", alta = true)
        }
        escena {
            pestana("Movimientos")
            pulsar("Análisis")
            esperar("Dónde más gastáis")
            foto("movimientos-analisis", alta = true)
            arriba("Gastos por categoría")
            foto("movimientos-analisis-categorias")
            arriba("Ritmo de gasto")
            foto("movimientos-analisis-ritmo")
        }
        escena {
            pestana("Movimientos")
            pulsar("Análisis")
            esperar("Dónde más gastáis")
            pulsar("Editar")
            esperar("Las categorías suman", subcadena = true)
            foto("movimientos-presupuestos", alta = true)
            pulsar("Supermercado")
            fotoDeDialogoConCampos("movimientos-presupuesto-limite")
        }
        escena {
            pestana("Movimientos")
            pulsar("Buscar")
            esperar("Buscar movimientos")
            pulsar("3 meses")
            escribir(null, "mercadona")
            esperar("MERCADONA AVDA. GOYA", enLista = true)
            foto("movimientos-buscador", alta = true)
            // Al ir hasta un resultado, la cabecera de la lista (que es perezosa) puede haber quedado fuera: se vuelve a ella.
            pulsar("Más filtros (1)", enLista = true)
            esperar("Ordenar por", enLista = true)
            foto("movimientos-buscador-filtros", alta = true)
        }
        escena {
            pestana("Movimientos")
            pulsar("Palabras clave")
            esperar("mercadona", enLista = true)
            foto("movimientos-palabras-clave", alta = true)
            pulsar("Añadir")
            fotoDeDialogoConCampos("movimientos-palabra-nueva")
        }
    }

    @Test
    fun inicioConPendientesDeCartera() {
        configurar()
        sembrar()
        runBlocking {
            DatosCapturas.conPlanDetectado(app)
            DatosCapturas.conCompraSinAsignar(app)
        }
        escena {
            esperar("Pendiente en Cartera")
            esperar("Compras sin ETF asignado (a coste)")
            foto("inicio-con-compra-sin-asignar", alta = true)
        }
    }
}
