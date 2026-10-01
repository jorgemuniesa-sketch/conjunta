// Utilidades de respuesta para la API. Todas las respuestas de /api son JSON y no se guardan en caché.

const API_HEADERS: Readonly<Record<string, string>> = {
  "content-type": "application/json; charset=utf-8",
  "cache-control": "no-store",
  "x-content-type-options": "nosniff",
};

export function json(body: unknown, init: ResponseInit = {}): Response {
  const headers = new Headers(init.headers);
  for (const [name, value] of Object.entries(API_HEADERS)) {
    if (!headers.has(name)) headers.set(name, value);
  }
  return new Response(JSON.stringify(body), { ...init, headers });
}

/** Error de la API con un código estable que la interfaz traduce. */
export function apiError(status: number, error: string, headers?: HeadersInit): Response {
  return json({ error }, { status, headers });
}

export function methodNotAllowed(allowed: readonly string[]): Response {
  return apiError(405, "method_not_allowed", { allow: allowed.join(", ") });
}
