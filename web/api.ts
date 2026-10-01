// Llamadas de la interfaz a la API del Worker.

export interface Health {
  ok: boolean;
  db: boolean;
  schema: string | null;
}

/**
 * GET a la API. `X-Requested-With` hace que Access conteste 401 en vez de redirigir
 * a la página de inicio de sesión cuando la sesión ha caducado.
 */
export async function getJson<T>(path: string): Promise<T> {
  const res = await fetch(path, {
    headers: { accept: "application/json", "x-requested-with": "fetch" },
    cache: "no-store",
  });
  if (!res.ok) throw new Error(`HTTP ${String(res.status)}`);
  return (await res.json()) as T;
}
