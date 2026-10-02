// @ts-check
/*
 * Lo que el buzón guarda, sobre SQLite. En Cloudflare es el SQLite de un Durable Object; en las pruebas, el de Node.
 *
 * `ejecutar(sql, ...valores)` devuelve las filas como objetos. Los bloques cifrados entran y salen como Uint8Array.
 */

/**
 * @typedef {{ token: string, creado: number, visto: number }} Buzon
 * @typedef {{ etag: string, bytes: number, subido: number }} Hueco
 * @typedef {ReturnType<typeof crearAlmacen>} Almacen
 */

/**
 * @param {(sql: string, ...valores: unknown[]) => Array<Record<string, any>>} ejecutar
 * @param {(trabajo: () => void) => void} transaccion Ejecuta [trabajo] entero o nada.
 */
export function crearAlmacen(ejecutar, transaccion) {
  ejecutar(
    "CREATE TABLE IF NOT EXISTS buzones (id TEXT PRIMARY KEY, token TEXT NOT NULL, creado INTEGER NOT NULL, visto INTEGER NOT NULL)",
  );
  ejecutar(
    "CREATE TABLE IF NOT EXISTS huecos (buzon TEXT NOT NULL, hueco TEXT NOT NULL, etag TEXT NOT NULL, bytes INTEGER NOT NULL, " +
      "subido INTEGER NOT NULL, PRIMARY KEY (buzon, hueco))",
  );
  ejecutar(
    "CREATE TABLE IF NOT EXISTS trozos (buzon TEXT NOT NULL, hueco TEXT NOT NULL, n INTEGER NOT NULL, datos BLOB NOT NULL, " +
      "PRIMARY KEY (buzon, hueco, n))",
  );

  return {
    transaccion,

    /** @returns {Buzon | null} */
    buzon(id) {
      const fila = ejecutar("SELECT token, creado, visto FROM buzones WHERE id = ?", id)[0];
      return fila ? { token: String(fila.token), creado: Number(fila.creado), visto: Number(fila.visto) } : null;
    },

    contarBuzones() {
      return Number(ejecutar("SELECT COUNT(*) AS n FROM buzones")[0].n);
    },

    crearBuzon(id, token, ahora) {
      ejecutar("INSERT INTO buzones (id, token, creado, visto) VALUES (?, ?, ?, ?)", id, token, ahora, ahora);
    },

    tocar(id, ahora) {
      ejecutar("UPDATE buzones SET visto = ? WHERE id = ?", ahora, id);
    },

    /** @returns {Hueco | null} */
    hueco(id, hueco) {
      const fila = ejecutar("SELECT etag, bytes, subido FROM huecos WHERE buzon = ? AND hueco = ?", id, hueco)[0];
      return fila ? { etag: String(fila.etag), bytes: Number(fila.bytes), subido: Number(fila.subido) } : null;
    },

    /** @returns {Uint8Array[]} */
    trozos(id, hueco) {
      return ejecutar("SELECT datos FROM trozos WHERE buzon = ? AND hueco = ? ORDER BY n", id, hueco).map(
        (fila) => new Uint8Array(fila.datos),
      );
    },

    /** Sustituye lo que hubiera en el hueco. @param {Uint8Array[]} trozos */
    guardarHueco(id, hueco, etag, trozos, bytes, ahora) {
      ejecutar("DELETE FROM trozos WHERE buzon = ? AND hueco = ?", id, hueco);
      trozos.forEach((datos, n) => {
        ejecutar("INSERT INTO trozos (buzon, hueco, n, datos) VALUES (?, ?, ?, ?)", id, hueco, n, datos);
      });
      ejecutar(
        "INSERT INTO huecos (buzon, hueco, etag, bytes, subido) VALUES (?, ?, ?, ?, ?) " +
          "ON CONFLICT (buzon, hueco) DO UPDATE SET etag = excluded.etag, bytes = excluded.bytes, subido = excluded.subido",
        id,
        hueco,
        etag,
        bytes,
        ahora,
      );
    },

    borrarBuzon(id) {
      ejecutar("DELETE FROM trozos WHERE buzon = ?", id);
      ejecutar("DELETE FROM huecos WHERE buzon = ?", id);
      ejecutar("DELETE FROM buzones WHERE id = ?", id);
    },

    /** Borra enteros los buzones que nadie ha usado desde [limite]. */
    borrarCaducados(limite) {
      ejecutar("DELETE FROM trozos WHERE buzon IN (SELECT id FROM buzones WHERE visto < ?)", limite);
      ejecutar("DELETE FROM huecos WHERE buzon IN (SELECT id FROM buzones WHERE visto < ?)", limite);
      ejecutar("DELETE FROM buzones WHERE visto < ?", limite);
    },
  };
}
