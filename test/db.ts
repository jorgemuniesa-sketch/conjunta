import { applyD1Migrations, reset } from "cloudflare:test";
import { env } from "cloudflare:workers";

/**
 * Deja la D1 vacía y con las migraciones aplicadas. Cada archivo de pruebas ya empieza así,
 * pero las pruebas de un mismo archivo comparten la base: úsalo en `beforeEach` cuando escriban datos.
 */
export async function resetDb(): Promise<void> {
  await reset();
  await applyD1Migrations(env.DB, env.TEST_MIGRATIONS);
}
