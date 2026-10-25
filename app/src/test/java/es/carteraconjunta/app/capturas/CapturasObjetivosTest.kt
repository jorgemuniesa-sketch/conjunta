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
 * Las capturas de los objetivos de ahorro: la tarjeta de Inicio (con objetivos y sin ellos), la lista y el formulario.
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

    /**
     * Espera a que Inicio esté entero (sus tarjetas llegan de una en una y lo de debajo se mueve mientras tanto) y deja
     * a la vista la tarjeta de los objetivos, debajo de la de las cuentas.
     */
    private fun Escena.enInicio(textoDeLaTarjeta: String) {
        esperar("MSCI World Acc")
        esperar("Gasto total del mes")
        esperar(textoDeLaTarjeta)
        arriba("Gestionar")
    }

    @Test
    fun sinObjetivos() {
        configurar()
        sembrar()
        escena {
            enInicio("Ponedle nombre y cifra a lo que ahorráis.")
            foto("objetivos-inicio-invitacion")
            pulsar("Crear")
            esperar("Nuevo objetivo")
            foto("objetivos-nuevo", alta = true)
            pulsar("Guardar")
            esperar("Ponle un nombre")
            foto("objetivos-nuevo-errores", alta = true)
        }
        escena {
            enInicio("Ponedle nombre y cifra a lo que ahorráis.")
            pulsar("Ponedle nombre y cifra a lo que ahorráis.")
            esperar("Aún no hay objetivos")
            foto("objetivos-vacio")
        }
    }

    @Test
    fun conObjetivos() {
        configurar()
        sembrar()
        sembrarObjetivos()
        escena {
            enInicio("Ver todos")
            foto("objetivos-inicio")
            pulsar("Ver todos")
            esperar("Añadir")
            foto("objetivos-lista", alta = true)
            pulsar("Entrada del piso")
            esperar("Editar objetivo")
            foto("objetivos-editar", alta = true)
            pulsar("Cambiar")
            esperar("Aceptar")
            foto("objetivos-fecha")
        }
        escena {
            enInicio("Ver todos")
            pulsar("Ver todos")
            esperar("Añadir")
            pulsar("Colchón de la casa")
            esperar("Editar objetivo")
            foto("objetivos-editar-cuenta", alta = true)
            pulsar("Borrar objetivo")
            esperar("Se borra en los dos móviles. El dinero no se toca.")
            foto("objetivos-borrar")
        }
        escena {
            enInicio("Ver todos")
            pulsar("Luis")
            esperar("Patrimonio · Luis")
            esperar("Coche de Luis")
            arriba("Gestionar")
            foto("objetivos-inicio-luis")
            pulsar("Ana")
            esperar("Patrimonio · Ana")
            esperar("Viaje a Japón")
            arriba("Gestionar")
            foto("objetivos-inicio-ana")
            pulsar("Conjunta")
            esperar("Patrimonio · Conjunta")
            esperar("Colchón de la casa")
            // La conjunta no tiene la tarjeta «Cuentas» (su portada abre su cuenta): se deja arriba el objetivo.
            arriba("Colchón de la casa")
            foto("objetivos-inicio-conjunta")
            // La vista elegida se recuerda: se deja en el total para la siguiente pasada.
            pulsar("Total")
            esperar("Patrimonio · Total")
        }
    }
}
