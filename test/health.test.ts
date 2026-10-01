import { env, exports } from "cloudflare:workers";
import { describe, expect, it } from "vitest";
import worker from "../src/index";

const BASE = "https://cartera.example";

describe("GET /api/health", () => {
  it("confirma la base de datos y la última migración aplicada", async () => {
    const res = await exports.default.fetch(`${BASE}/api/health`);
    expect(res.status).toBe(200);
    expect(res.headers.get("content-type")).toBe("application/json; charset=utf-8");
    expect(res.headers.get("cache-control")).toBe("no-store");
    expect(env.TEST_MIGRATIONS.length).toBeGreaterThan(0);
    expect(await res.json()).toEqual({ ok: true, db: true, schema: env.TEST_MIGRATIONS.at(-1)?.name });
  });

  it("contesta 503 sin detalles internos si D1 falla", async () => {
    const roto = {
      prepare() {
        throw new Error("D1_ERROR: fallo simulado");
      },
    } as unknown as D1Database;
    const res = await worker.fetch(new Request(`${BASE}/api/health`), { ...env, DB: roto });
    expect(res.status).toBe(503);
    expect(await res.json()).toEqual({ ok: false, db: false, schema: null });
  });

  it("rechaza otros métodos con 405 y la cabecera Allow", async () => {
    const res = await exports.default.fetch(`${BASE}/api/health`, { method: "POST" });
    expect(res.status).toBe(405);
    expect(res.headers.get("allow")).toBe("GET");
    expect(await res.json()).toEqual({ error: "method_not_allowed" });
  });
});

describe("rutas", () => {
  it("devuelve 404 en JSON para rutas de API desconocidas", async () => {
    const res = await exports.default.fetch(`${BASE}/api/no-existe`);
    expect(res.status).toBe(404);
    expect(res.headers.get("cache-control")).toBe("no-store");
    expect(await res.json()).toEqual({ error: "not_found" });
  });

  it("sirve la página de inicio de la app", async () => {
    const res = await exports.default.fetch(`${BASE}/`);
    expect(res.status).toBe(200);
    expect(await res.text()).toContain("<title>Cartera conjunta</title>");
  });
});
