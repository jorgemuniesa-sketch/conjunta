// @ts-check
/*
 * Dos formas de hablar con el buzón desde las pruebas, con la misma interfaz:
 * - local: llama a `manejar` con un SQLite en memoria (el de Node) y un reloj que las pruebas mueven;
 * - por red: llama a un buzón de verdad en `BUZON_URL` (por ejemplo, `wrangler dev`), para probarlo en el mismo
 *   motor que usa Cloudflare.
 */
import { randomBytes } from "node:crypto";
import { crearAlmacen } from "../src/almacen.mjs";
import { manejar } from "../src/servicio.mjs";

/** Dirección de un buzón en marcha, o vacío para probar en local. */
export const URL_REAL = (process.env.BUZON_URL ?? "").replace(/\/+$/, "");

/** 32 bytes aleatorios en Base64 para URL: la forma de un identificador de buzón o de un token. */
export function aleatorio43() {
  return randomBytes(32).toString("base64url");
}

/** SQLite de Node, si esta versión lo trae (Node 22.5 o posterior). */
export async function sqliteDeNode() {
  try {
    return (await import("node:sqlite")).DatabaseSync;
  } catch {
    return null;
  }
}

/**
 * Un buzón en memoria. `reloj.ahora` es la hora que ve el servicio.
 *
 * @param {new (ruta: string) => any} DatabaseSync
 * @param {Partial<typeof import("../src/servicio.mjs").LIMITES>} [limites]
 */
export function buzonLocal(DatabaseSync, limites = {}) {
  const db = new DatabaseSync(":memory:");
  const almacen = crearAlmacen(
    (sql, ...valores) => db.prepare(sql).all(...valores),
    (trabajo) => {
      db.exec("BEGIN");
      try {
        trabajo();
        db.exec("COMMIT");
      } catch (e) {
        db.exec("ROLLBACK");
        throw e;
      }
    },
  );
  const reloj = { ahora: Date.UTC(2026, 9, 2, 12, 0, 0) };
  return {
    reloj,
    almacen,
    /** @param {Request} request */
    pedir: (request) => manejar(request, almacen, { limites, ahora: () => reloj.ahora }),
  };
}

/**
 * Cliente de pruebas: `pedir(metodo, ruta, { token, cuerpo, cabeceras })`.
 *
 * @param {(request: Request) => Promise<Response>} enviar
 * @param {string} base
 */
export function cliente(enviar, base = "https://buzon.invalid") {
  return (metodo, ruta, { token, cuerpo, cabeceras } = {}) => {
    const headers = new Headers(cabeceras ?? {});
    if (token !== undefined) headers.set("Authorization", `Bearer ${token}`);
    return enviar(new Request(base + ruta, { method: metodo, headers, body: cuerpo }));
  };
}

/** Bytes de relleno reconocibles: cada posición depende de su índice y de [semilla]. */
export function relleno(n, semilla = 1) {
  const bytes = new Uint8Array(n);
  for (let i = 0; i < n; i++) bytes[i] = (i * 31 + semilla * 17 + (i >>> 8)) & 0xff;
  return bytes;
}
