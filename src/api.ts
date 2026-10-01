import { apiError, json, methodNotAllowed } from "./http";

export async function handleApi(request: Request, env: Env, url: URL): Promise<Response> {
  if (url.pathname === "/api/health") {
    if (request.method !== "GET") return methodNotAllowed(["GET"]);
    return health(env);
  }
  return apiError(404, "not_found");
}

/**
 * Comprueba que el Worker llega a D1 y dice cuál es la última migración aplicada,
 * para confirmar desde el móvil que el despliegue aplicó las migraciones.
 */
async function health(env: Env): Promise<Response> {
  try {
    await env.DB.prepare("SELECT 1").first();
  } catch (err) {
    console.error("health: D1 no responde:", errorMessage(err));
    return json({ ok: false, db: false, schema: null }, { status: 503 });
  }

  let schema: string | null = null;
  try {
    schema = await env.DB.prepare("SELECT name FROM d1_migrations ORDER BY id DESC LIMIT 1").first<string>("name");
  } catch (err) {
    // La tabla d1_migrations no existe hasta que se aplica la primera migración.
    console.warn("health: sin migraciones aplicadas:", errorMessage(err));
  }

  return json({ ok: true, db: true, schema });
}

function errorMessage(err: unknown): string {
  return err instanceof Error ? err.message : String(err);
}
