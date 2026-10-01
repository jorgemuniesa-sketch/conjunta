import { exports } from "cloudflare:workers";
import { describe, expect, it } from "vitest";

const BASE = "https://cartera.example";

describe("cabeceras de seguridad de los archivos estáticos (public/_headers)", () => {
  it.each(["/", "/cuentas/123", "/app.css"])("%s lleva CSP y no se puede meter en un iframe", async (ruta) => {
    const res = await exports.default.fetch(`${BASE}${ruta}`, { headers: { "sec-fetch-mode": "navigate" } });
    expect(res.status).toBe(200);
    const csp = res.headers.get("content-security-policy") ?? "";
    expect(csp).toContain("default-src 'self'");
    expect(csp).toContain("script-src 'self'");
    expect(csp).toContain("frame-ancestors 'none'");
    expect(res.headers.get("x-frame-options")).toBe("DENY");
    expect(res.headers.get("x-content-type-options")).toBe("nosniff");
    expect(res.headers.get("referrer-policy")).toBe("no-referrer");
  });
});
