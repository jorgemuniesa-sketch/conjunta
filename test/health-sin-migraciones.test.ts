import { env, exports } from "cloudflare:workers";
import { expect, it } from "vitest";

// Archivo aparte: cada archivo de pruebas tiene su propia D1, así que borrar la tabla aquí no afecta a los demás.
it("GET /api/health sigue respondiendo si aún no hay migraciones aplicadas", async () => {
  await env.DB.exec("DROP TABLE d1_migrations");
  const res = await exports.default.fetch("https://cartera.example/api/health");
  expect(res.status).toBe(200);
  expect(await res.json()).toEqual({ ok: true, db: true, schema: null });
});
