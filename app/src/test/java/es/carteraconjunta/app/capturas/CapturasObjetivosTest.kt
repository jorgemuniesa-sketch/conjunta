package es.carteraconjunta.app.capturas

import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.objetivos.objetivos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.objetivos.IconoObjetivo
import es.carteraconjunta.core.objetivos.Objetivo
import es.carteraconjunta.core.objetivos.QueCuenta
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * Las capturas de los objetivos de ahorro: su sitio en Inicio, la lista (con objetivos y sin ellos) y el formulario.
 * Con los datos inventados de [DatosCapturas] y cuatro objetivos, también inventados. Cómo ejecutarlas, en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasObjetivosTest : CapturasBase() {

    /**
     * Cuatro objetivos de Ana y Luis: uno de los dos con fecha, uno conseguido en la cuenta de casa, uno de Ana sin fecha
     * y uno de Luis con una fecha a la que no llega.
     */
    private fun sembrarObjetivos(hoy: LocalDate = AppConjunta.hoyMadridFecha()) = runBlocking {
        // Las participaciones de partida son de cuando empiezan los datos, no de hoy: así las fotos de hace tres meses
        // valen para comparar, como en una pareja que lleva meses con la app.
        val hace = System.currentTimeMillis() - 200L * 24 * 60 * 60 * 1000
        app.db.openHelper.writableDatabase.execSQL("UPDATE holdings SET actualizado_en = $hace")
        val repo = app.objetivos
        repo.guardar(
            Objetivo("cap-piso", "Entrada del piso", Dinero(6_000_000), LocalDate.of(hoy.year + 2, 6, 30), Vista.TOTAL, QueCuenta.TODO, null, IconoObjetivo.CASA, 1),
        )
        repo.guardar(
            Objetivo("cap-colchon", "Colchón de la casa", Dinero(300_000), null, Vista.CONJUNTA, QueCuenta.CUENTA, DatosCapturas.CASA, IconoObjetivo.COLCHON, 2),
        )
        repo.guardar(Objetivo("cap-viaje", "Viaje a Japón", Dinero(800_000), null, Vista.P1, QueCuenta.CUENTAS, null, IconoObjetivo.VIAJE, 3))
        repo.guardar(
            Objetivo("cap-coche", "Coche de Luis", Dinero(1_200_000), hoy.plusMonths(8), Vista.P2, QueCuenta.TODO, null, IconoObjetivo.COCHE, 4),
        )
    }

    private fun Escena.enObjetivos() {
        esperar("Todo lo demás")
        pulsar("Objetivos de ahorro")
    }

    @Test
    fun sinObjetivos() {
        configurar()
        sembrar()
        escena {
            enObjetivos()
            esperar("Aún no hay objetivos")
            foto("objetivos-vacio")
            pulsar("Crear objetivo")
            esperar("Nuevo objetivo")
            foto("objetivos-nuevo", alta = true)
            pulsar("Guardar")
            foto("objetivos-nuevo-errores", alta = true)
        }
    }

    @Test
    fun conObjetivos() {
        configurar()
        sembrar()
        sembrarObjetivos()
        escena {
            esperar("Todo lo demás")
            arriba("Entrada del piso")
            foto("objetivos-inicio")
            enObjetivos()
            esperar("Añadir")
            foto("objetivos-lista", alta = true)
            pulsar("Editar")
            esperar("Editar objetivo")
            foto("objetivos-editar", alta = true)
            pulsar("Fecha límite")
            esperar("Aceptar")
            foto("objetivos-fecha")
        }
        escena {
            enObjetivos()
            esperar("Añadir")
            pulsar("Editar")
            esperar("Editar objetivo")
            pulsar("Borrar objetivo")
            esperar("Se borra en los dos móviles. El dinero no se toca.")
            foto("objetivos-borrar")
        }
    }
}
