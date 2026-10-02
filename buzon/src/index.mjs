// @ts-check
/*
 * El buzón en Cloudflare: un Worker que pasa cada petición a un único Durable Object, que guarda los bloques cifrados
 * en su SQLite. Todo lo que decide el servicio está en `servicio.mjs`; aquí solo va el enganche con Cloudflare.
 */
import { DurableObject } from "cloudflare:workers";
import { crearAlmacen } from "./almacen.mjs";
import { LIMITES, manejar } from "./servicio.mjs";

export class Buzones extends DurableObject {
  /**
   * @param {DurableObjectState} ctx
   * @param {Record<string, unknown>} env
   */
  constructor(ctx, env) {
    super(ctx, env);
    const sql = ctx.storage.sql;
    this.almacen = crearAlmacen(
      // SQLite de Durable Objects quiere los bloques como ArrayBuffer y los devuelve igual.
      (consulta, ...valores) => sql.exec(consulta, ...valores.map(aArrayBuffer)).toArray(),
      (trabajo) => ctx.storage.transactionSync(trabajo),
    );
    this.limites = {
      maxBuzones: entero(env.MAX_BUZONES, LIMITES.maxBuzones),
      maxBytes: entero(env.MAX_BYTES, LIMITES.maxBytes),
      caducidadMs: entero(env.CADUCIDAD_DIAS, LIMITES.caducidadMs / 86_400_000) * 86_400_000,
    };
  }

  /** @param {Request} request */
  async fetch(request) {
    return manejar(request, this.almacen, { limites: this.limites });
  }
}

export default {
  /**
   * @param {Request} request
   * @param {{ BUZONES: DurableObjectNamespace }} env
   */
  async fetch(request, env) {
    // Un solo objeto para todos los buzones: son dos móviles y unas decenas de peticiones al día.
    return env.BUZONES.get(env.BUZONES.idFromName("buzones")).fetch(request);
  },
};

function aArrayBuffer(valor) {
  if (valor instanceof Uint8Array) return valor.buffer.slice(valor.byteOffset, valor.byteOffset + valor.byteLength);
  return valor;
}

/** Una variable del Worker como entero positivo, o [porDefecto] si falta o no vale. */
function entero(valor, porDefecto) {
  const n = Number(valor);
  return Number.isInteger(n) && n > 0 ? n : porDefecto;
}
