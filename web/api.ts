// Llamadas de la interfaz a la API del Worker.

export interface Health {
  ok: boolean;
  db: boolean;
  schema: string | null;
}

/** La API contestó con un estado de error (el servidor sí responde). */
export class HttpError extends Error {
  constructor(readonly status: number) {
    super(`HTTP ${String(status)}`);
    this.name = "HttpError";
  }
}

/**
 * GET a la API. `X-Requested-With: XMLHttpRequest` hace que Cloudflare Access conteste 401
 * en vez de redirigir a la página de inicio de sesión cuando la sesión ha caducado.
 */
export async function getJson<T>(path: string): Promise<T> {
  const res = await fetch(path, {
    headers: { accept: "application/json", "x-requested-with": "XMLHttpRequest" },
    cache: "no-store",
  });
  if (!res.ok) throw new HttpError(res.status);
  return (await res.json()) as T;
}
