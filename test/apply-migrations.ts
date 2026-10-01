import { applyD1Migrations } from "cloudflare:test";
import { env } from "cloudflare:workers";

// Cada archivo de pruebas empieza con la base de datos al día.
await applyD1Migrations(env.DB, env.TEST_MIGRATIONS);
