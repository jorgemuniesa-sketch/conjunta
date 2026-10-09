// @ts-check
/*
 * Buzón cifrado de Cartera conjunta: lo que hace el servicio, sin nada de Cloudflare dentro para poder probarlo
 * en cualquier sitio.
 *
 * Cada pareja de móviles tiene un buzón con dos huecos, uno por móvil. Un móvil sube a su hueco un único bloque ya
 * cifrado (el servicio no tiene la clave y no puede leerlo) y baja el del otro. Subir sustituye lo anterior: el buzón
 * nunca guarda más que el último bloque de cada móvil.
 *
 * El identificador del buzón y el token salen en los móviles de la clave de emparejamiento, que nunca llega aquí. El
 * servicio solo guarda un resumen del token, lo justo para comprobar que quien pide es uno de los dos móviles.
 *
 * No escribe logs ni guarda direcciones IP.
 */

/** Límites por defecto. Se pueden cambiar con variables del Worker (ver `wrangler.jsonc`). */
export const LIMITES = Object.freeze({
  /** Buzones que caben a la vez. Una pareja usa uno; el resto es margen para volver a emparejar. */
  maxBuzones: 8,
  /** Tamaño máximo de un bloque cifrado. */
  maxBytes: 8 * 1024 * 1024,
  /** Un buzón que nadie usa en este tiempo se borra entero. */
  caducidadMs: 90 * 24 * 60 * 60 * 1000,
});

/** 32 bytes en Base64 para URL, sin relleno: así llegan el identificador del buzón y el token. */
const FORMATO = /^[A-Za-z0-9_-]{43}$/;
const RUTA_BUZON = /^\/v1\/buzones\/([^/]+)$/;
const RUTA_HUECO = /^\/v1\/buzones\/([^/]+)\/([^/]+)$/;
const HUECOS = new Set(["a", "b"]);
const UNA_HORA_MS = 60 * 60 * 1000;

/**
 * Atiende una petición.
 *
 * @param {Request} request
 * @param {import("./almacen.mjs").Almacen} almacen
 * @param {{ limites?: Partial<typeof LIMITES>, ahora?: () => number }} [opciones]
 * @returns {Promise<Response>}
 */
export async function manejar(request, almacen, opciones = {}) {
  const respuesta = await atender(request, almacen, opciones);
  // Cloudflare no deja a medias el cuerpo de una petición ya respondida: lo que no se haya leído se lee y se tira.
  await vaciar(request);
  return respuesta;
}

async function atender(request, almacen, opciones) {
  const limites = { ...LIMITES, ...opciones.limites };
  const ahora = (opciones.ahora ?? Date.now)();
  try {
    const url = new URL(request.url);
    if (url.pathname === "/") {
      if (request.method !== "GET") return fallo(405, "metodo");
      return texto(200, RAIZ);
    }

    const deBuzon = RUTA_BUZON.exec(url.pathname);
    const deHueco = RUTA_HUECO.exec(url.pathname);
    if (!deBuzon && !deHueco) return fallo(404, "ruta");
    const id = (deHueco ?? deBuzon)[1];
    if (!FORMATO.test(id)) return fallo(400, "identificador");
    if (deHueco && !HUECOS.has(deHueco[2])) return fallo(400, "hueco");

    const token = leerToken(request);
    if (token === null) return fallo(401, "token");
    const resumen = await resumir(token);

    if (deBuzon) {
      if (request.method !== "DELETE") return fallo(405, "metodo");
      return borrar(almacen, id, resumen);
    }
    const hueco = deHueco[2];
    if (request.method === "GET") return bajar(request, almacen, id, hueco, resumen, ahora, limites);
    if (request.method === "PUT") return subir(request, almacen, id, hueco, resumen, ahora, limites);
    return fallo(405, "metodo");
  } catch (e) {
    // Sin detalles: un mensaje de error podría citar parte de la petición.
    return fallo(500, "interno");
  }
}

function bajar(request, almacen, id, hueco, resumen, ahora, limites) {
  const buzon = almacen.buzon(id);
  if (!buzon) return fallo(404, "vacio");
  if (!iguales(buzon.token, resumen)) return fallo(401, "token");
  // Un buzón caducado ya no existe aunque nadie lo haya borrado todavía: se borra ahora en vez de darle otros 90 días
  // con unos bloques que nadie ha tocado en ese tiempo. Los móviles vuelven a subir los suyos.
  if (ahora - buzon.visto > limites.caducidadMs) {
    almacen.transaccion(() => almacen.borrarBuzon(id));
    return fallo(404, "vacio");
  }
  if (ahora - buzon.visto > UNA_HORA_MS) almacen.tocar(id, ahora);

  const guardado = almacen.hueco(id, hueco);
  if (!guardado) return fallo(404, "vacio");
  const cabeceras = { ...COMUNES, ...etiqueta(guardado.etag), "X-Buzon-Subido": String(guardado.subido) };
  if (sinComillas(request.headers.get("If-None-Match")) === guardado.etag) {
    return new Response(null, { status: 304, headers: cabeceras });
  }
  const cuerpo = unir(almacen.trozos(id, hueco), guardado.bytes);
  if (cuerpo === null) return fallo(500, "interno");
  return new Response(cuerpo, {
    status: 200,
    headers: { ...cabeceras, "Content-Type": "application/octet-stream", "Content-Length": String(cuerpo.byteLength) },
  });
}

async function subir(request, almacen, id, hueco, resumen, ahora, limites) {
  // Antes de leer el cuerpo: quien no tiene el token de un buzón que existe no hace trabajar al servicio.
  const previo = almacen.buzon(id);
  if (previo && !iguales(previo.token, resumen)) return fallo(401, "token");

  // Un buzón nuevo cuando ya no caben más se rechaza también antes de leer el cuerpo.
  if (!previo && sinSitio(almacen, ahora, limites)) return fallo(507, "lleno");

  const anunciado = Number(request.headers.get("Content-Length") ?? "0");
  if (Number.isFinite(anunciado) && anunciado > limites.maxBytes) return fallo(413, "grande");
  const cuerpo = await leerCuerpo(request, limites.maxBytes);
  if (cuerpo === null) return fallo(413, "grande");
  if (cuerpo.byteLength === 0) return fallo(400, "cuerpo");

  const etag = aleatorioHex(16);
  /** @type {Response | null} */
  let rechazo = null;
  almacen.transaccion(() => {
    almacen.borrarCaducados(ahora - limites.caducidadMs);
    // Se vuelve a mirar dentro de la transacción: mientras se leía el cuerpo pudo crearse, cambiar o caducar.
    const buzon = almacen.buzon(id);
    if (buzon && !iguales(buzon.token, resumen)) {
      rechazo = fallo(401, "token");
      return;
    }
    if (!buzon) {
      if (almacen.contarBuzones() >= limites.maxBuzones) {
        rechazo = fallo(507, "lleno");
        return;
      }
      almacen.crearBuzon(id, resumen, ahora);
    }
    almacen.guardarHueco(id, hueco, etag, trocear(cuerpo), cuerpo.byteLength, ahora);
    almacen.tocar(id, ahora);
  });
  if (rechazo) return rechazo;
  return new Response(JSON.stringify({ etag }), {
    status: 200,
    headers: { ...COMUNES, ...etiqueta(etag), "Content-Type": "application/json", "X-Buzon-Subido": String(ahora) },
  });
}

/** Si no cabe un buzón más, una vez quitados los que han caducado. */
function sinSitio(almacen, ahora, limites) {
  if (almacen.contarBuzones() < limites.maxBuzones) return false;
  almacen.transaccion(() => almacen.borrarCaducados(ahora - limites.caducidadMs));
  return almacen.contarBuzones() >= limites.maxBuzones;
}

function borrar(almacen, id, resumen) {
  const buzon = almacen.buzon(id);
  if (buzon) {
    if (!iguales(buzon.token, resumen)) return fallo(401, "token");
    almacen.transaccion(() => almacen.borrarBuzon(id));
  }
  // Borrar lo que no existe también es un éxito: así el móvil puede repetir sin miedo.
  return new Response(null, { status: 204, headers: COMUNES });
}

// ---- Piezas ----

/**
 * Con lo que el servicio dice qué es, en todas sus respuestas. Es lo que mira la app al probar una dirección antes de
 * guardarla (`ClienteBuzon.probar`): así no la confunde con cualquier otra web. No dice nada de ningún buzón.
 */
export const IDENTIDAD = Object.freeze({ "X-Buzon-Servicio": "cartera-conjunta", "X-Buzon-Version": "1" });

/**
 * Lo que enseña la raíz, también a quien la abre en el navegador tras desplegar el servicio. La app reconoce las
 * versiones que aún no llevaban [IDENTIDAD] por el principio de la primera línea: no se cambia.
 */
export const RAIZ =
  "Buzón de Cartera conjunta: en marcha.\n" +
  "Esta es la dirección que hay que poner en la app, en Ajustes > Sincronizar > Por internet.\n";

const COMUNES = Object.freeze({ "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff", ...IDENTIDAD });

/**
 * La etiqueta del bloque, dos veces: en `ETag`, que es donde se espera, y en una cabecera propia, por si algo entre el
 * servicio y el móvil toca la primera (hay redes que la convierten en «débil», con `W/` delante).
 */
function etiqueta(etag) {
  return { ETag: `"${etag}"`, "X-Buzon-Etiqueta": etag };
}

/** El valor de `If-None-Match` sin comillas ni marca de débil, o null. */
function sinComillas(valor) {
  if (!valor) return null;
  return valor.trim().replace(/^W\//, "").replace(/^"|"$/g, "");
}

/** Trozos de 1 MiB: SQLite en Durable Objects no admite valores de más de 2 MB. */
export const TROZO_BYTES = 1024 * 1024;

function fallo(estado, codigo) {
  return new Response(JSON.stringify({ error: codigo }), {
    status: estado,
    headers: { ...COMUNES, "Content-Type": "application/json" },
  });
}

function texto(estado, cuerpo) {
  return new Response(cuerpo, { status: estado, headers: { ...COMUNES, "Content-Type": "text/plain; charset=utf-8" } });
}

/** El token de `Authorization: Bearer …`, o null si falta o no tiene la forma esperada. */
function leerToken(request) {
  const cabecera = request.headers.get("Authorization") ?? "";
  if (!cabecera.startsWith("Bearer ")) return null;
  const token = cabecera.slice("Bearer ".length);
  return FORMATO.test(token) ? token : null;
}

/** SHA-256 del token en hexadecimal: es lo único del token que se guarda. */
async function resumir(token) {
  const bytes = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(token));
  return hex(new Uint8Array(bytes));
}

/** Comparación que tarda lo mismo acierte o no, para que el tiempo de respuesta no dé pistas. */
function iguales(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) return false;
  let diferencia = 0;
  for (let i = 0; i < a.length; i++) diferencia |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diferencia === 0;
}

function hex(bytes) {
  let salida = "";
  for (const b of bytes) salida += b.toString(16).padStart(2, "0");
  return salida;
}

function aleatorioHex(n) {
  return hex(crypto.getRandomValues(new Uint8Array(n)));
}

/** Lee y tira lo que quede del cuerpo de la petición. Nunca falla. */
async function vaciar(request) {
  try {
    if (!request.body || request.bodyUsed) return;
    const lector = request.body.getReader();
    for (;;) {
      const { done } = await lector.read();
      if (done) return;
    }
  } catch {
    // El cliente cortó o el cuerpo ya estaba leído: no hay nada más que hacer.
  }
}

/**
 * Lee el cuerpo sin fiarse de `Content-Length`. Si pasa de [maximo] deja de guardarlo, termina de leerlo para no
 * dejarlo a medias y devuelve null: nunca tiene en memoria más de [maximo] bytes.
 *
 * @param {Request} request
 * @param {number} maximo
 * @returns {Promise<Uint8Array | null>}
 */
async function leerCuerpo(request, maximo) {
  if (!request.body) return new Uint8Array(0);
  const lector = request.body.getReader();
  /** @type {Uint8Array[]} */
  let partes = [];
  let total = 0;
  for (;;) {
    const { done, value } = await lector.read();
    if (done) break;
    total += value.byteLength;
    if (total > maximo) partes = [];
    else partes.push(value);
  }
  if (total > maximo) return null;
  const todo = new Uint8Array(total);
  let posicion = 0;
  for (const parte of partes) {
    todo.set(parte, posicion);
    posicion += parte.byteLength;
  }
  return todo;
}

/** @param {Uint8Array} cuerpo */
function trocear(cuerpo) {
  const trozos = [];
  for (let desde = 0; desde < cuerpo.byteLength; desde += TROZO_BYTES) {
    trozos.push(cuerpo.subarray(desde, Math.min(desde + TROZO_BYTES, cuerpo.byteLength)));
  }
  return trozos;
}

/** Junta los trozos. Devuelve null si no suman lo que se guardó: antes un error que un bloque a medias. */
function unir(trozos, bytes) {
  const todo = new Uint8Array(bytes);
  let posicion = 0;
  for (const trozo of trozos) {
    if (posicion + trozo.byteLength > bytes) return null;
    todo.set(trozo, posicion);
    posicion += trozo.byteLength;
  }
  return posicion === bytes ? todo : null;
}
