// @ts-check
/*
 * Pruebas del buzón. Sin `BUZON_URL` corren contra el servicio en memoria; con `BUZON_URL` las que no dependen del
 * reloj ni de límites pequeños corren contra un buzón en marcha. Todos los datos son inventados.
 */
import assert from "node:assert/strict";
import { test } from "node:test";
import { TROZO_BYTES } from "../src/servicio.mjs";
import { URL_REAL, aleatorio43, buzonLocal, cliente, relleno, sqliteDeNode } from "./ayudas.mjs";

const DatabaseSync = await sqliteDeNode();
const porRed = URL_REAL !== "";
const sinMotor = !porRed && DatabaseSync === null ? "esta versión de Node no trae SQLite" : false;
const soloLocal = porRed ? "necesita mover el reloj o límites pequeños" : sinMotor;

/** Un cliente nuevo: en local, con su propio buzón vacío. */
function nuevo(limites) {
  if (porRed) return { pedir: cliente((r) => fetch(r), URL_REAL), reloj: null };
  const local = buzonLocal(DatabaseSync, limites);
  return { pedir: cliente(local.pedir), reloj: local.reloj };
}

/** Deja el buzón de pruebas borrado, para no ocupar sitio en un servicio de verdad. */
async function limpiar(pedir, id, token) {
  await pedir("DELETE", `/v1/buzones/${id}`, { token });
}

const bytes = async (respuesta) => new Uint8Array(await respuesta.arrayBuffer());

test("la raíz dice que está en marcha y no cuenta nada más", { skip: sinMotor }, async () => {
  const { pedir } = nuevo();
  const r = await pedir("GET", "/");
  assert.equal(r.status, 200);
  assert.match(await r.text(), /en marcha/);
  assert.equal((await pedir("POST", "/")).status, 405);
});

test("la raíz dice qué es para que la app no la confunda con otra web", { skip: sinMotor }, async () => {
  const { pedir } = nuevo();
  const r = await pedir("GET", "/");
  assert.equal(r.status, 200);
  // Lo que mira la app (ClienteBuzon.probar): la cabecera y, en un servicio anterior a ella, el principio del texto.
  assert.equal(r.headers.get("X-Buzon-Servicio"), "cartera-conjunta");
  assert.equal(r.headers.get("X-Buzon-Version"), "1");
  assert.match(r.headers.get("Content-Type") ?? "", /^text\/plain/);
  const cuerpo = await r.text();
  assert.ok(cuerpo.startsWith("Buzón de Cartera conjunta"));
  // Para quien la abre en el navegador tras desplegar: dónde va esa dirección.
  assert.match(cuerpo, /Ajustes > Sincronizar > Por internet/);
  // No dice nada más: ni cuántos buzones hay ni nada de ninguno.
  assert.doesNotMatch(cuerpo, /\d/);
});

test("las demás respuestas también dicen qué servicio son, y nada de ningún buzón", { skip: sinMotor }, async () => {
  const { pedir } = nuevo();
  const [id, token] = [aleatorio43(), aleatorio43()];
  for (const r of [
    await pedir("GET", "/otra/ruta"),
    await pedir("GET", `/v1/buzones/${id}/a`),
    await pedir("GET", `/v1/buzones/${id}/a`, { token }),
  ]) {
    assert.equal(r.headers.get("X-Buzon-Servicio"), "cartera-conjunta");
    const cuerpo = await r.text();
    assert.ok(!cuerpo.includes(id));
    assert.ok(!cuerpo.includes(token));
  }
});

test("un móvil sube su bloque y el otro lo baja tal cual", { skip: sinMotor }, async () => {
  const { pedir } = nuevo();
  const [id, token] = [aleatorio43(), aleatorio43()];
  const bloque = relleno(5000, 3);

  const vacio = await pedir("GET", `/v1/buzones/${id}/a`, { token });
  assert.equal(vacio.status, 404);

  const subida = await pedir("PUT", `/v1/buzones/${id}/a`, { token, cuerpo: bloque });
  assert.equal(subida.status, 200);
  const etag = subida.headers.get("ETag");
  assert.match(etag ?? "", /^"[0-9a-f]{32}"$/);
  assert.deepEqual(await subida.json(), { etag: etag.slice(1, -1) });

  const bajada = await pedir("GET", `/v1/buzones/${id}/a`, { token });
  assert.equal(bajada.status, 200);
  assert.equal(bajada.headers.get("ETag"), etag);
  assert.equal(bajada.headers.get("X-Buzon-Etiqueta"), etag.slice(1, -1));
  assert.equal(bajada.headers.get("Cache-Control"), "no-store");
  assert.ok(Number(bajada.headers.get("X-Buzon-Subido")) > 0);
  assert.deepEqual(await bytes(bajada), bloque);

  // El hueco del otro móvil sigue vacío: cada uno tiene el suyo.
  assert.equal((await pedir("GET", `/v1/buzones/${id}/b`, { token })).status, 404);
  await limpiar(pedir, id, token);
});

test("si nada ha cambiado, bajar con la etiqueta no trae el bloque", { skip: sinMotor }, async () => {
  const { pedir } = nuevo();
  const [id, token] = [aleatorio43(), aleatorio43()];
  const primera = await pedir("PUT", `/v1/buzones/${id}/b`, { token, cuerpo: relleno(100, 1) });
  const etag = primera.headers.get("ETag");

  const igual = await pedir("GET", `/v1/buzones/${id}/b`, { token, cabeceras: { "If-None-Match": etag } });
  assert.equal(igual.status, 304);
  assert.equal((await bytes(igual)).byteLength, 0);
  // También si la red ha marcado la etiqueta como débil o le ha quitado las comillas.
  for (const forma of [`W/${etag}`, etag.slice(1, -1)]) {
    const r = await pedir("GET", `/v1/buzones/${id}/b`, { token, cabeceras: { "If-None-Match": forma } });
    assert.equal(r.status, 304);
  }

  // Subir otra vez sustituye el bloque y cambia la etiqueta, aunque el contenido sea el mismo.
  const segunda = await pedir("PUT", `/v1/buzones/${id}/b`, { token, cuerpo: relleno(200, 2) });
  assert.notEqual(segunda.headers.get("ETag"), etag);
  const nueva = await pedir("GET", `/v1/buzones/${id}/b`, { token, cabeceras: { "If-None-Match": etag } });
  assert.equal(nueva.status, 200);
  assert.deepEqual(await bytes(nueva), relleno(200, 2));
  await limpiar(pedir, id, token);
});

test("un bloque de varios megas se guarda en trozos y vuelve entero", { skip: sinMotor }, async () => {
  const { pedir } = nuevo();
  const [id, token] = [aleatorio43(), aleatorio43()];
  const grande = relleno(2 * TROZO_BYTES + 12345, 7);
  assert.equal((await pedir("PUT", `/v1/buzones/${id}/a`, { token, cuerpo: grande })).status, 200);
  const bajada = await pedir("GET", `/v1/buzones/${id}/a`, { token });
  assert.equal(bajada.headers.get("Content-Length"), String(grande.byteLength));
  assert.deepEqual(await bytes(bajada), grande);

  // Uno más pequeño encima no deja restos del anterior.
  const justo = relleno(TROZO_BYTES, 9);
  assert.equal((await pedir("PUT", `/v1/buzones/${id}/a`, { token, cuerpo: justo })).status, 200);
  assert.deepEqual(await bytes(await pedir("GET", `/v1/buzones/${id}/a`, { token })), justo);
  await limpiar(pedir, id, token);
});

test("sin el token del buzón no se lee, no se escribe y no se borra", { skip: sinMotor }, async () => {
  const { pedir } = nuevo();
  const [id, token, otro] = [aleatorio43(), aleatorio43(), aleatorio43()];
  const bloque = relleno(64, 5);
  assert.equal((await pedir("PUT", `/v1/buzones/${id}/a`, { token, cuerpo: bloque })).status, 200);

  assert.equal((await pedir("GET", `/v1/buzones/${id}/a`)).status, 401);
  assert.equal((await pedir("GET", `/v1/buzones/${id}/a`, { token: "corto" })).status, 401);
  assert.equal((await pedir("GET", `/v1/buzones/${id}/a`, { token: otro })).status, 401);
  assert.equal((await pedir("PUT", `/v1/buzones/${id}/a`, { token: otro, cuerpo: relleno(8, 1) })).status, 401);
  assert.equal((await pedir("PUT", `/v1/buzones/${id}/b`, { token: otro, cuerpo: relleno(8, 1) })).status, 401);
  assert.equal((await pedir("DELETE", `/v1/buzones/${id}`, { token: otro })).status, 401);

  // Nada de lo anterior ha tocado el bloque.
  assert.deepEqual(await bytes(await pedir("GET", `/v1/buzones/${id}/a`, { token })), bloque);
  assert.equal((await pedir("GET", `/v1/buzones/${id}/b`, { token })).status, 404);
  await limpiar(pedir, id, token);
});

test("borrar el buzón quita los dos huecos y se puede repetir", { skip: sinMotor }, async () => {
  const { pedir } = nuevo();
  const [id, token] = [aleatorio43(), aleatorio43()];
  await pedir("PUT", `/v1/buzones/${id}/a`, { token, cuerpo: relleno(10, 1) });
  await pedir("PUT", `/v1/buzones/${id}/b`, { token, cuerpo: relleno(10, 2) });
  assert.equal((await pedir("DELETE", `/v1/buzones/${id}`, { token })).status, 204);
  assert.equal((await pedir("DELETE", `/v1/buzones/${id}`, { token })).status, 204);
  assert.equal((await pedir("GET", `/v1/buzones/${id}/a`, { token })).status, 404);
  assert.equal((await pedir("GET", `/v1/buzones/${id}/b`, { token })).status, 404);

  // Tras borrarlo, el mismo identificador se puede estrenar con otro token.
  const nuevoToken = aleatorio43();
  assert.equal((await pedir("PUT", `/v1/buzones/${id}/a`, { token: nuevoToken, cuerpo: relleno(10, 3) })).status, 200);
  assert.equal((await pedir("GET", `/v1/buzones/${id}/a`, { token })).status, 401);
  await limpiar(pedir, id, nuevoToken);
});

test("rutas, huecos, identificadores y métodos que no existen se rechazan", { skip: sinMotor }, async () => {
  const { pedir } = nuevo();
  const [id, token] = [aleatorio43(), aleatorio43()];
  assert.equal((await pedir("GET", "/otra", { token })).status, 404);
  assert.equal((await pedir("GET", `/v1/buzones/${id}/a/mas`, { token })).status, 404);
  assert.equal((await pedir("GET", `/v1/buzones/${id}/c`, { token })).status, 400);
  assert.equal((await pedir("GET", "/v1/buzones/corto/a", { token })).status, 400);
  assert.equal((await pedir("GET", `/v1/buzones/${id.slice(0, 42)}*/a`, { token })).status, 400);
  assert.equal((await pedir("POST", `/v1/buzones/${id}/a`, { token, cuerpo: relleno(4, 1) })).status, 405);
  assert.equal((await pedir("GET", `/v1/buzones/${id}`, { token })).status, 405);
  assert.equal((await pedir("PUT", `/v1/buzones/${id}/a`, { token, cuerpo: new Uint8Array(0) })).status, 400);
  // Nada de esto ha creado el buzón.
  assert.equal((await pedir("GET", `/v1/buzones/${id}/a`, { token })).status, 404);
});

test("un bloque mayor que el límite se rechaza y no pisa el anterior", { skip: sinMotor }, async () => {
  const limite = porRed ? 8 * 1024 * 1024 : 4096;
  const { pedir } = nuevo({ maxBytes: limite });
  const [id, token] = [aleatorio43(), aleatorio43()];
  const justo = relleno(limite, 4);
  assert.equal((await pedir("PUT", `/v1/buzones/${id}/a`, { token, cuerpo: justo })).status, 200);
  assert.equal((await pedir("PUT", `/v1/buzones/${id}/a`, { token, cuerpo: relleno(limite + 1, 6) })).status, 413);
  assert.deepEqual(await bytes(await pedir("GET", `/v1/buzones/${id}/a`, { token })), justo);
  await limpiar(pedir, id, token);
});

test("cuando no caben más buzones se rechazan los nuevos, no los que ya existen", { skip: soloLocal }, async () => {
  const { pedir } = nuevo({ maxBuzones: 2 });
  const buzones = [0, 1, 2].map(() => [aleatorio43(), aleatorio43()]);
  for (const [id, token] of buzones.slice(0, 2)) {
    assert.equal((await pedir("PUT", `/v1/buzones/${id}/a`, { token, cuerpo: relleno(10, 1) })).status, 200);
  }
  const [id3, token3] = buzones[2];
  const lleno = await pedir("PUT", `/v1/buzones/${id3}/a`, { token: token3, cuerpo: relleno(10, 1) });
  assert.equal(lleno.status, 507);
  assert.deepEqual(await lleno.json(), { error: "lleno" });
  assert.equal((await pedir("GET", `/v1/buzones/${id3}/a`, { token: token3 })).status, 404);

  // Los que ya existen siguen subiendo, y al borrar uno queda sitio.
  const [id1, token1] = buzones[0];
  assert.equal((await pedir("PUT", `/v1/buzones/${id1}/b`, { token: token1, cuerpo: relleno(10, 2) })).status, 200);
  assert.equal((await pedir("DELETE", `/v1/buzones/${id1}`, { token: token1 })).status, 204);
  assert.equal((await pedir("PUT", `/v1/buzones/${id3}/a`, { token: token3, cuerpo: relleno(10, 1) })).status, 200);
});

test("un buzón que nadie usa caduca entero y deja sitio; el que se usa, no", { skip: soloLocal }, async () => {
  const DIA = 24 * 60 * 60 * 1000;
  const { pedir, reloj } = nuevo({ maxBuzones: 2, caducidadMs: 90 * DIA });
  const [viejo, tokenViejo] = [aleatorio43(), aleatorio43()];
  const [vivo, tokenVivo] = [aleatorio43(), aleatorio43()];
  await pedir("PUT", `/v1/buzones/${viejo}/a`, { token: tokenViejo, cuerpo: relleno(10, 1) });
  await pedir("PUT", `/v1/buzones/${vivo}/a`, { token: tokenVivo, cuerpo: relleno(10, 2) });

  // A los 60 días el vivo baja su bloque: bajar también cuenta como uso.
  reloj.ahora += 60 * DIA;
  assert.equal((await pedir("GET", `/v1/buzones/${vivo}/a`, { token: tokenVivo })).status, 200);

  // A los 100 días llega una pareja nueva: el viejo ha caducado y le deja el sitio.
  reloj.ahora += 40 * DIA;
  const [nuevoId, nuevoToken] = [aleatorio43(), aleatorio43()];
  assert.equal((await pedir("PUT", `/v1/buzones/${nuevoId}/a`, { token: nuevoToken, cuerpo: relleno(10, 3) })).status, 200);
  assert.equal((await pedir("GET", `/v1/buzones/${viejo}/a`, { token: tokenViejo })).status, 404);
  assert.deepEqual(await bytes(await pedir("GET", `/v1/buzones/${vivo}/a`, { token: tokenVivo })), relleno(10, 2));
});

test("un buzón caducado no revive al preguntar por él: se borra y hay que volver a subir", { skip: soloLocal }, async () => {
  const DIA = 24 * 60 * 60 * 1000;
  const local = buzonLocal(DatabaseSync, { caducidadMs: 90 * DIA });
  const pedir = cliente(local.pedir);
  const [id, token] = [aleatorio43(), aleatorio43()];
  await pedir("PUT", `/v1/buzones/${id}/a`, { token, cuerpo: relleno(10, 1) });
  await pedir("PUT", `/v1/buzones/${id}/b`, { token, cuerpo: relleno(10, 2) });

  local.reloj.ahora += 91 * DIA;
  // Sin el token no se borra nada, aunque esté caducado.
  assert.equal((await pedir("GET", `/v1/buzones/${id}/a`, { token: aleatorio43() })).status, 401);
  assert.ok(local.almacen.buzon(id));
  assert.equal((await pedir("GET", `/v1/buzones/${id}/a`, { token })).status, 404);
  assert.equal(local.almacen.buzon(id), null);
  assert.equal((await pedir("GET", `/v1/buzones/${id}/b`, { token })).status, 404);

  // El móvil vuelve a subir su bloque y el buzón existe otra vez, solo con ese hueco.
  assert.equal((await pedir("PUT", `/v1/buzones/${id}/a`, { token, cuerpo: relleno(10, 3) })).status, 200);
  assert.deepEqual(await bytes(await pedir("GET", `/v1/buzones/${id}/a`, { token })), relleno(10, 3));
  assert.equal((await pedir("GET", `/v1/buzones/${id}/b`, { token })).status, 404);
});

test("con el servicio lleno, un buzón nuevo se rechaza antes de cargar su bloque en memoria", { skip: soloLocal }, async () => {
  const local = buzonLocal(DatabaseSync, { maxBuzones: 1 });
  const pedir = cliente(local.pedir);
  const [id, token] = [aleatorio43(), aleatorio43()];
  assert.equal((await pedir("PUT", `/v1/buzones/${id}/a`, { token, cuerpo: relleno(10, 1) })).status, 200);

  // Un cuerpo que falla si alguien intenta guardarlo: el rechazo tiene que llegar antes.
  let leidos = 0;
  const cuerpo = new ReadableStream({
    pull(controlador) {
      leidos++;
      if (leidos > 3) controlador.close();
      else controlador.enqueue(relleno(1000, leidos));
    },
  });
  const peticion = new Request(`https://buzon.invalid/v1/buzones/${aleatorio43()}/a`, {
    method: "PUT",
    headers: { Authorization: `Bearer ${aleatorio43()}` },
    body: cuerpo,
    duplex: "half",
  });
  const respuesta = await local.pedir(peticion);
  assert.equal(respuesta.status, 507);
  assert.deepEqual(await respuesta.json(), { error: "lleno" });
  // El cuerpo se lee hasta el final para no dejar la petición a medias, pero no se guarda.
  assert.equal(peticion.bodyUsed, true);
  assert.equal(local.almacen.contarBuzones(), 1);
});

test("el servicio solo guarda un resumen del token, nunca el token", { skip: soloLocal }, async () => {
  const local = buzonLocal(DatabaseSync);
  const pedir = cliente(local.pedir);
  const [id, token] = [aleatorio43(), aleatorio43()];
  await pedir("PUT", `/v1/buzones/${id}/a`, { token, cuerpo: relleno(10, 1) });
  const guardado = local.almacen.buzon(id);
  assert.match(guardado.token, /^[0-9a-f]{64}$/);
  assert.ok(!guardado.token.includes(token));
});
