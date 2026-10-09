package es.carteraconjunta.app.pareja

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import es.carteraconjunta.app.datos.db.AjusteParejaE

/*
 * Lo que queda del módulo de pareja. La app ya no cuenta quién pone qué en la cuenta conjunta: las vistas son solo
 * grupos de cuentas en bruto (persona 1, persona 2, conjunta y total), sin aportaciones, repartos ni comparaciones.
 *
 * La tabla `pair_settings` se queda en la base de datos (no se cambia el esquema): sus filas de la versión 2 (palabras
 * propias, reparto y asignaciones a mano) ya no se leen, pero siguen viajando entre los móviles y en las copias como
 * cualquier otra fila. Por eso sigue aquí su DAO, que registra `BaseDatos`.
 */

/** Tabla `pair_settings`. Ya no la lee ninguna pantalla; la sincronización y las copias la tratan como las demás. */
@Dao
interface ParejaDao {

    @Query("SELECT * FROM pair_settings WHERE borrado = 0 ORDER BY actualizado_en, id")
    suspend fun leer(): List<AjusteParejaE>

    @Upsert
    suspend fun guardar(fila: AjusteParejaE)
}
